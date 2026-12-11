package com.skillsgraph.importer;

import com.codegraph.model.BaseNode;
import com.codegraph.model.CrossKbLink;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.SkillGraph;
import com.codegraph.model.edges.SkillRelationEdge;
import com.codegraph.model.nodes.CategoryNode;
import com.codegraph.model.nodes.ConceptNode;
import com.codegraph.model.nodes.ParameterNode;
import com.codegraph.model.nodes.SkillNode;
import com.codegraph.model.nodes.ToolNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SkillImporter {

    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());

    public SkillGraph importFromFile(File file) throws IOException {
        List<SkillDefinition> definitions = parseFile(file);
        return buildGraph(definitions, file.getName());
    }

    public SkillGraph importFromFile(File file, String projectId) throws IOException {
        List<SkillDefinition> definitions = parseFile(file);
        return buildGraph(definitions, projectId);
    }

    private List<SkillDefinition> parseFile(File file) throws IOException {
        String name = file.getName().toLowerCase();
        ObjectMapper mapper = name.endsWith(".yaml") || name.endsWith(".yml") ? yamlMapper : jsonMapper;
        return mapper.readValue(file,
            mapper.getTypeFactory().constructCollectionType(List.class, SkillDefinition.class));
    }

    private SkillGraph buildGraph(List<SkillDefinition> definitions, String projectName) {
        List<BaseNode> nodes = new ArrayList<>();
        List<BaseEdge> edges = new ArrayList<>();
        List<CrossKbLink> crossKbLinks = new ArrayList<>();
        Map<String, String> categoryCache = new LinkedHashMap<>();

        for (SkillDefinition def : definitions) {
            List<String> errors = SkillSchemaValidator.validate(def);
            if (!errors.isEmpty()) {
                throw new IllegalArgumentException(
                    "Invalid skill definition '" + def.id() + "': " + String.join(", ", errors));
            }

            List<String> paramNames = def.parameters() != null
                ? def.parameters().stream().map(ParamDefinition::name).toList()
                : List.of();

            SkillNode skillNode = new SkillNode(
                "Skill:skill:" + def.id(),
                def.name(),
                def.description(),
                def.category(),
                def.version() != null ? def.version() : "1.0.0",
                paramNames,
                def.capabilities() != null ? def.capabilities() : List.of(),
                def.triggerPattern(),
                def.author()
            );
            nodes.add(skillNode);

            if (def.category() != null && !categoryCache.containsKey(def.category())) {
                CategoryNode catNode = new CategoryNode(
                    "Category:skill:" + def.category(),
                    def.category(),
                    def.category() + " skills",
                    null
                );
                nodes.add(catNode);
                categoryCache.put(def.category(), catNode.getId());
                edges.add(new SkillRelationEdge("BELONGS_TO", skillNode.getId(), catNode.getId(), null, null));
            } else if (def.category() != null) {
                edges.add(new SkillRelationEdge("BELONGS_TO", skillNode.getId(),
                    categoryCache.get(def.category()), null, null));
            }

            if (def.parameters() != null) {
                for (ParamDefinition param : def.parameters()) {
                    ParameterNode paramNode = new ParameterNode(
                        "Parameter:skill:" + def.id() + ":" + param.name(),
                        param.name(),
                        param.type() != null ? param.type() : "string",
                        param.required(),
                        param.defaultValue(),
                        param.description()
                    );
                    nodes.add(paramNode);
                    edges.add(new SkillRelationEdge("REQUIRES_PARAM", skillNode.getId(),
                        paramNode.getId(), param.description(), null));
                }
            }

            if (def.relations() != null) {
                for (RelationDefinition rel : def.relations()) {
                    String targetId = rel.target().contains(":")
                        ? rel.target()
                        : "Skill:skill:" + rel.target();
                    String targetProject = rel.targetProject();
                    boolean crossKb = targetProject != null && !targetProject.isBlank()
                        && !targetProject.equals(projectName);
                    if (crossKb) {
                        // Target lives in another knowledge base — declare a cross-KB link instead
                        // of an in-graph edge; it is materialised after import (both ends must exist).
                        crossKbLinks.add(new CrossKbLink(
                            skillNode.getId(),
                            targetProject,
                            targetId,
                            rel.type(),
                            rel.description()
                        ));
                    } else {
                        edges.add(new SkillRelationEdge(
                            rel.type(),
                            skillNode.getId(),
                            targetId,
                            rel.description(),
                            rel.strength()
                        ));
                    }
                }
            }

            if (def.concepts() != null) {
                for (ConceptDefinition concept : def.concepts()) {
                    ConceptNode conceptNode = new ConceptNode(
                        "Concept:skill:" + concept.id(),
                        concept.name(),
                        concept.description() != null ? concept.description() : "",
                        concept.domain() != null ? concept.domain() : "general"
                    );
                    nodes.add(conceptNode);
                    edges.add(new SkillRelationEdge("IMPLEMENTS", skillNode.getId(),
                        conceptNode.getId(), null, null));
                }
            }

            if (def.tools() != null) {
                for (ToolDefinition tool : def.tools()) {
                    ToolNode toolNode = new ToolNode(
                        "Tool:skill:" + tool.id(),
                        tool.name(),
                        tool.description() != null ? tool.description() : "",
                        tool.toolType() != null ? tool.toolType() : "custom"
                    );
                    nodes.add(toolNode);
                    edges.add(new SkillRelationEdge("USES_TOOL", skillNode.getId(),
                        toolNode.getId(), null, null));
                }
            }
        }

        return new SkillGraph(projectName, nodes, edges, crossKbLinks,
            java.time.Instant.now().toString());
    }
}
