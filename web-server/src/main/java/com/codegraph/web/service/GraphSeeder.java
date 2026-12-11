package com.codegraph.web.service;

import com.codegraph.model.CrossKbLink;
import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skillsgraph.importer.SkillImporter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Loads a bundled knowledge-graph dataset (Android development + reverse-engineering)
 * into the graph on startup, so the application ships with a usable graph out of the box.
 *
 * <p>Disabled by default. Enable with {@code app.seed.enabled=true}. Imports are idempotent
 * (nodes/edges are MERGEd by id), and the seeder skips when the target project already
 * contains nodes unless {@code app.seed.force=true}.
 *
 * <p>In addition to the skill-library seed (parsed by {@link SkillImporter}), a <b>second,
 * version-timeline seed</b> (the {@code android-api-version.json} resource) is loaded through
 * the product's own fine-grained write CRUD — {@link GraphStore#upsertNode}/{@link GraphStore#upsertEdge}
 * — rather than the importer, because its entries are Version/Api nodes that the importer's
 * SkillNode-only grammar cannot express. This dogfoods the public write path and keeps the
 * {@code strength}→{@code weight} normalisation for free. It is idempotent (MERGE on
 * {@code (projectId, id)}) and gated by its own {@code app.seed.api-version.*} knobs.
 */
@Component
public class GraphSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphSeeder.class);

    private final GraphStore graphStore;
    private final SkillImporter importer;
    private final ObjectMapper objectMapper;

    @Value("${app.seed.enabled:false}")
    private boolean enabled;

    @Value("${app.seed.force:false}")
    private boolean force;

    @Value("${app.seed.project-id:android-knowledge-graph}")
    private String projectId;

    @Value("${app.seed.resource:seed/android-knowledge-graph.json}")
    private String resourcePath;

    @Value("${app.seed.api-version.enabled:true}")
    private boolean apiVersionEnabled;

    @Value("${app.seed.api-version.project-id:android-system-api}")
    private String apiVersionProjectId;

    @Value("${app.seed.api-version.resource:seed/android-api-version.json}")
    private String apiVersionResourcePath;

    public GraphSeeder(GraphStore graphStore, SkillImporter importer, ObjectMapper objectMapper) {
        this.graphStore = graphStore;
        this.importer = importer;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.debug("Graph seeding disabled (set app.seed.enabled=true to enable)");
            return;
        }
        // Each library seeds independently: the skill library's "already has nodes → skip"
        // branch must NOT short-circuit the version-timeline seed that follows it.
        seedMainLibrary();
        seedApiVersionLibrary();
    }

    /**
     * Loads the bundled skill knowledge graph (Android development + reverse-engineering).
     * Skips when the project already contains nodes unless {@code app.seed.force=true};
     * failures are logged and swallowed so startup continues.
     */
    private void seedMainLibrary() {
        try {
            if (!force) {
                Object total = graphStore.getStats(projectId).get("totalNodes");
                if (total instanceof Number n && n.intValue() > 0) {
                    log.info("Project '{}' already has {} nodes, skipping seed (use app.seed.force=true to re-import)",
                        projectId, n.intValue());
                    return;
                }
            }
            File file = copyResourceToTempFile(resourcePath);
            SkillGraph graph = importer.importFromFile(file, projectId);
            int nodes = graphStore.importNodes(graph.nodes(), projectId);
            int edges = graphStore.importEdges(graph.edges(), projectId);
            int crossLinks = materializeCrossKbLinks(projectId, graph);
            file.delete();
            log.info("Seeded knowledge graph '{}' from {}: {} nodes, {} edges, {} cross-KB links",
                projectId, resourcePath, nodes, edges, crossLinks);
        } catch (Exception e) {
            log.warn("Knowledge-graph seeding failed (continuing startup): {}", e.getMessage());
        }
    }

    /**
     * Loads the version-timeline library (Version/Api nodes + DEFINED_IN/EVOLVED_FROM edges)
     * into its own knowledge base via the product's fine-grained write CRUD. Independent of the
     * {@code app.seed.enabled} gate: the skill-library seed may be disabled while the version
     * timeline still ships (it is what the ApiEvolution frontend renders), though in practice both
     * are on in the bundled stack.
     */
    private void seedApiVersionLibrary() {
        if (!apiVersionEnabled) {
            log.debug("Version-timeline seeding disabled (set app.seed.api-version.enabled=true to enable)");
            return;
        }
        File file = null;
        try {
            file = copyResourceToTempFile(apiVersionResourcePath);
            List<Map<String, Object>> entries = objectMapper.readValue(file,
                objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));
            int nodeCount = 0;
            int edgeCount = 0;
            for (Map<String, Object> entry : entries) {
                Object sourceId = entry.get("sourceId");
                Object targetId = entry.get("targetId");
                if (sourceId != null || targetId != null) {
                    // Edge entry. Strip the structural keys — the repository derives the native
                    // relationship type and (projectId, id) matching from its own arguments; only
                    // business properties (description, strength→weight, …) belong in the edge props.
                    Map<String, Object> props = filterProps(entry, "sourceId", "targetId", "type", "projectId");
                    Map<String, Object> edge = graphStore.upsertEdge(
                        apiVersionProjectId,
                        String.valueOf(sourceId),
                        String.valueOf(targetId),
                        String.valueOf(entry.get("type")),
                        props);
                    if (edge == null) {
                        log.warn("Version-timeline edge skipped (endpoint missing): {} -[{}]-> {}",
                            sourceId, entry.get("type"), targetId);
                    } else {
                        edgeCount++;
                    }
                } else {
                    // Node entry. id is authoritative from the entry; type selects the secondary
                    // label (Version/Api). Replace the structural id/type keys so they don't double-up.
                    Object id = entry.get("id");
                    if (id == null) {
                        log.warn("Version-timeline entry skipped (no id and no sourceId): {}", entry);
                        continue;
                    }
                    Map<String, Object> props = filterProps(entry, "id", "type", "projectId");
                    graphStore.upsertNode(
                        apiVersionProjectId,
                        String.valueOf(id),
                        String.valueOf(entry.get("type")),
                        props);
                    nodeCount++;
                }
            }
            log.info("Seeded version-timeline library '{}' from {}: {} nodes, {} edges",
                apiVersionProjectId, apiVersionResourcePath, nodeCount, edgeCount);
        } catch (Exception e) {
            log.warn("Version-timeline seeding failed (continuing startup): {}", e.getMessage());
        } finally {
            if (file != null) {
                file.delete();
            }
        }
    }

    /** Copies {@code path} from the classpath to a temp file for parsing. */
    private File copyResourceToTempFile(String path) throws Exception {
        ClassPathResource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new IllegalStateException("Seed resource not found on classpath: " + path);
        }
        String suffix = path.endsWith(".yaml") || path.endsWith(".yml") ? ".yaml" : ".json";
        File temp = File.createTempFile("akg-seed-", suffix);
        try (InputStream in = resource.getInputStream()) {
            Files.copy(in, temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return temp;
    }

    /** Returns a new map containing {@code source} minus the given structural keys. */
    private static Map<String, Object> filterProps(Map<String, Object> source, String... keysToDrop) {
        Map<String, Object> props = new LinkedHashMap<>(source);
        for (String key : keysToDrop) {
            props.remove(key);
        }
        return props;
    }

    /**
     * Materialises cross-KB links declared by the seed (relations carrying a {@code target_project}).
     * Endpoints must already exist; links to a not-yet-seeded KB are skipped, not fatal. Returns the
     * number actually created.
     */
    private int materializeCrossKbLinks(String sourceProjectId, SkillGraph graph) {
        if (graph.crossKbLinks() == null || graph.crossKbLinks().isEmpty()) return 0;
        int created = 0;
        for (CrossKbLink link : graph.crossKbLinks()) {
            var result = graphStore.linkNodesAcrossKnowledgeBases(
                sourceProjectId, link.sourceId(),
                link.targetProjectId(), link.targetId(),
                link.type(), link.description());
            if (result != null) {
                created++;
            } else {
                log.warn("Seed cross-KB link skipped (endpoint missing): {} -[{}]-> {}:{}",
                    link.sourceId(), link.type(), link.targetProjectId(), link.targetId());
            }
        }
        return created;
    }
}
