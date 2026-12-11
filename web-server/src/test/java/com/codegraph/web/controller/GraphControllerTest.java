package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.exception.GraphExceptionHandler;
import com.codegraph.web.service.ProjectScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GraphControllerTest {

    // Every omitted projectId resolves to this default (see ProjectScope), so stubs that once used
    // null now match this constant.
    private static final String DEFAULT_PID = "android-knowledge-graph";

    private MockMvc mockMvc;

    @Mock
    private GraphStore repository;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        GraphController controller = new GraphController(repository, new ProjectScope(DEFAULT_PID, false));

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        MethodValidationPostProcessor processor = new MethodValidationPostProcessor();
        processor.setValidator(validator);
        processor.afterPropertiesSet();

        Object validatedController = processor.postProcessAfterInitialization(controller, "graphController");

        mockMvc = MockMvcBuilders.standaloneSetup(validatedController)
                .setControllerAdvice(new GraphExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @Test
    void getStats_returnsGraphStatistics() throws Exception {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalNodes", 100);
        stats.put("totalEdges", 250);
        stats.put("nodesByType", Map.of("Skill", 20, "Tool", 80));
        stats.put("edgesByType", Map.of("DEPENDS_ON", 200, "COMPLEMENTS", 50));
        when(repository.getStats(DEFAULT_PID)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250))
                .andExpect(jsonPath("$.data.summary").exists());
    }

    @Test
    void getNode_existingId_returnsNode() throws Exception {
        Map<String, Object> node = Map.of("id", "node-1", "name", "CodeReviewSkill", "type", "Skill");
        when(repository.findNodeById("node-1", DEFAULT_PID)).thenReturn(Optional.of(node));

        mockMvc.perform(get("/api/v1/graph/nodes/detail").param("id", "node-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("node-1"));
    }

    @Test
    void getNode_nonexistentId_returns404() throws Exception {
        when(repository.findNodeById("missing", DEFAULT_PID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/graph/nodes/detail").param("id", "missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Node not found: missing"));
    }

    @Test
    void findPath_returnsPathData() throws Exception {
        Map<String, Object> pathData = new LinkedHashMap<>();
        pathData.put("nodes", List.of());
        pathData.put("edges", List.of());
        when(repository.findShortestPath("a", "b", DEFAULT_PID)).thenReturn(pathData);

        mockMvc.perform(get("/api/v1/graph/nodes/path")
                        .param("sourceId", "a")
                        .param("targetId", "b"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getCallChain_returnsChain() throws Exception {
        Map<String, Object> chain = new LinkedHashMap<>();
        chain.put("nodes", List.of());
        chain.put("edges", List.of());
        when(repository.findCallChain("skill-1", 5, null, DEFAULT_PID)).thenReturn(chain);

        mockMvc.perform(get("/api/v1/graph/nodes/callchain").param("id", "skill-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void search_returnsResults() throws Exception {
        when(repository.searchNodes("Review", 20, DEFAULT_PID)).thenReturn(List.of(
                Map.of("id", "n1", "name", "CodeReviewSkill", "type", "Skill")
        ));

        mockMvc.perform(get("/api/v1/graph/search").param("q", "Review"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void searchStrings_returnsStrings() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("strings", List.of());
        result.put("total", 0L);
        when(repository.searchStrings("config", DEFAULT_PID, 50, 0)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/strings").param("query", "config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getStats_summaryOnly_returnsOnlySummaryFields() throws Exception {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalNodes", 100);
        stats.put("totalEdges", 250);
        stats.put("nodesByType", Map.of("Skill", 20));
        stats.put("edgesByType", Map.of("DEPENDS_ON", 200));
        when(repository.getStats(DEFAULT_PID)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats").param("summaryOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250));
    }

    @Test
    void renameNode_validRequest_returnsOk() throws Exception {
        when(repository.renameNode("node-1", "NewName", DEFAULT_PID)).thenReturn(true);

        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"node-1\",\"displayName\":\"NewName\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void renameNode_missingNodeId_returnsError() throws Exception {
        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"NewName\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void renameNode_nodeNotFound_returns404() throws Exception {
        when(repository.renameNode("missing", "NewName", DEFAULT_PID)).thenReturn(false);

        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"missing\",\"displayName\":\"NewName\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createNode_validRequest_returnsCreatedNode() throws Exception {
        when(repository.upsertNode(eq("kb1"), eq("n-new"), eq("Skill"), any()))
            .thenReturn(Map.of("id", "n-new", "name", "New Skill", "projectId", "kb1"));

        mockMvc.perform(post("/api/v1/graph/nodes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"n-new\",\"type\":\"Skill\",\"projectId\":\"kb1\",\"name\":\"New Skill\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("n-new"));
    }

    @Test
    void createNode_missingId_returnsError() throws Exception {
        mockMvc.perform(post("/api/v1/graph/nodes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Skill\",\"name\":\"No Id\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void deleteNode_existing_returnsOk() throws Exception {
        when(repository.deleteNode("kb1", "n-1")).thenReturn(true);

        mockMvc.perform(delete("/api/v1/graph/nodes/n-1").param("projectId", "kb1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void deleteNode_missing_returns404() throws Exception {
        when(repository.deleteNode(DEFAULT_PID, "gone")).thenReturn(false);

        mockMvc.perform(delete("/api/v1/graph/nodes/gone"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createEdge_validRequest_returnsEdge() throws Exception {
        when(repository.upsertEdge(eq("kb1"), eq("a"), eq("b"), eq("DEPENDS_ON"), any()))
            .thenReturn(Map.of("type", "DEPENDS_ON", "weight", 1.0));

        mockMvc.perform(post("/api/v1/graph/edges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceId\":\"a\",\"targetId\":\"b\",\"type\":\"DEPENDS_ON\",\"projectId\":\"kb1\",\"strength\":\"strong\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.weight").value(1.0));
    }

    @Test
    void createEdge_missingEndpoint_returns404() throws Exception {
        when(repository.upsertEdge(any(), eq("a"), eq("ghost"), eq("DEPENDS_ON"), any()))
            .thenReturn(null);

        mockMvc.perform(post("/api/v1/graph/edges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceId\":\"a\",\"targetId\":\"ghost\",\"type\":\"DEPENDS_ON\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createEdge_missingFields_returnsError() throws Exception {
        mockMvc.perform(post("/api/v1/graph/edges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceId\":\"a\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void deleteEdge_existing_returnsOk() throws Exception {
        when(repository.deleteEdge("kb1", "a", "b", "DEPENDS_ON")).thenReturn(true);

        mockMvc.perform(delete("/api/v1/graph/edges")
                        .param("sourceId", "a").param("targetId", "b")
                        .param("type", "DEPENDS_ON").param("projectId", "kb1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void deleteEdge_missing_returns404() throws Exception {
        when(repository.deleteEdge(DEFAULT_PID, "a", "b", "DEPENDS_ON")).thenReturn(false);

        mockMvc.perform(delete("/api/v1/graph/edges")
                        .param("sourceId", "a").param("targetId", "b").param("type", "DEPENDS_ON"))
                .andExpect(status().isNotFound());
    }

    @Test
    void batchQuery_executesMultipleQueries() throws Exception {
        when(repository.batchQuery(any())).thenReturn(Map.of(
            "query_0_stats", Map.of("totalNodes", 10, "totalEdges", 20),
            "query_1_search", List.of(),
            "summary", "Executed 2 queries: 2 succeeded, 0 failed"
        ));

        mockMvc.perform(post("/api/v1/graph/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"queries\":[{\"type\":\"stats\",\"params\":{\"projectId\":null}},{\"type\":\"search\",\"params\":{\"q\":\"test\",\"limit\":20}}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.summary").exists());
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchQuery_omittedProjectId_scopedToDefaultKnowledgeBase() throws Exception {
        // A sub-query without projectId must NOT fall through to the repository's global view —
        // the controller injects the default KB into every sub-query's params.
        when(repository.batchQuery(any())).thenReturn(Map.of("summary", "ok"));

        mockMvc.perform(post("/api/v1/graph/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"queries\":[{\"type\":\"stats\"},{\"type\":\"search\",\"params\":{\"q\":\"frida\"}}]}"))
                .andExpect(status().isOk());

        ArgumentCaptor<List<Map<String, Object>>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).batchQuery(captor.capture());
        List<Map<String, Object>> queries = captor.getValue();
        assertEquals(2, queries.size());
        // Sub-query with NO params object at all still gets a params map with the default scope.
        assertEquals(DEFAULT_PID, ((Map<String, Object>) queries.get(0).get("params")).get("projectId"));
        assertEquals(DEFAULT_PID, ((Map<String, Object>) queries.get(1).get("params")).get("projectId"));
        assertEquals("frida", ((Map<String, Object>) queries.get(1).get("params")).get("q"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchQuery_explicitProjectId_isPreserved() throws Exception {
        when(repository.batchQuery(any())).thenReturn(Map.of("summary", "ok"));

        mockMvc.perform(post("/api/v1/graph/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"queries\":[{\"type\":\"skillCoverage\",\"params\":{\"projectId\":\"other-kb\"}}]}"))
                .andExpect(status().isOk());

        ArgumentCaptor<List<Map<String, Object>>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).batchQuery(captor.capture());
        assertEquals("other-kb",
            ((Map<String, Object>) captor.getValue().get(0).get("params")).get("projectId"));
    }

    @Test
    void clearGraph_returnsOk() throws Exception {
        doNothing().when(repository).clearProject(DEFAULT_PID);

        mockMvc.perform(delete("/api/v1/graph/clear").param("projectId", DEFAULT_PID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void clearGraph_missingProjectId_returnsBadRequest() throws Exception {
        mockMvc.perform(delete("/api/v1/graph/clear"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void health_returnsOk() throws Exception {
        when(repository.getStats(any())).thenReturn(Map.of("totalNodes", 100, "totalEdges", 200));

        mockMvc.perform(get("/api/v1/graph/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.neo4j").value("UP"));
    }

    @Test
    void getNeighbors_returnsNeighbors() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "n1", "name", "Node1")));
        data.put("edges", List.of());
        when(repository.findNeighbors("n1", 2, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/neighbors").param("id", "n1").param("depth", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void getReachability_returnsPaths() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paths", List.of());
        data.put("totalPaths", 0);
        data.put("summary", "No paths found");
        when(repository.findReachabilityPaths("s1", "t1", 6, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/reachability")
                .param("sourceId", "s1").param("targetId", "t1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalPaths").value(0));
    }

    @Test
    void getFullGraph_returnsGraph() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of());
        data.put("edges", List.of());
        when(repository.findFullGraph(100, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/full").param("limit", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void findNodesPaged_returnsPagedNodes() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "n1", "name", "SkillA", "type", "Skill")));
        data.put("total", 1);
        when(repository.findNodesPaged("Skill", null, "Skill", DEFAULT_PID, 20, 0)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes")
                .param("type", "Skill")
                .param("search", "Skill"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void getCallers_returnsCallers() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "c1", "name", "CallerSkill")));
        data.put("edges", List.of());
        data.put("summary", "1 caller found");
        when(repository.findCallers("n1", 3, null, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/callers").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.nodes").isArray())
            .andExpect(jsonPath("$.data.summary").value("1 caller found"));
    }

    @Test
    void annotateNode_validRequest_returnsOk() throws Exception {
        when(repository.annotateNode("node-1", "risk", "high", DEFAULT_PID)).thenReturn(true);

        mockMvc.perform(put("/api/v1/graph/nodes/annotate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nodeId\":\"node-1\",\"key\":\"risk\",\"value\":\"high\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").value("Annotation saved"));
    }

    @Test
    void annotateNode_missingNodeId_returnsError() throws Exception {
        mockMvc.perform(put("/api/v1/graph/nodes/annotate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"key\":\"risk\",\"value\":\"high\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void findMethodPatterns_returnsPatternResults() throws Exception {
        when(repository.findMethodPatterns("crypto", DEFAULT_PID, 100)).thenReturn(List.of(
            Map.of("id", "p1", "name", "encryptMethod", "pattern", "crypto")
        ));

        mockMvc.perform(get("/api/v1/graph/patterns/crypto"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void exportGraph_returnsExportData() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("format", "json");
        data.put("nodes", List.of());
        data.put("edges", List.of());
        data.put("totalNodes", 0);
        data.put("totalEdges", 0);
        when(repository.exportGraph("json", DEFAULT_PID, 5000)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/export").param("format", "json"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.format").value("json"));
    }

    @Test
    void findCallChain_depthExceedsMax_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/nodes/callchain")
                .param("id", "test-id")
                .param("depth", "100"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void findCallChain_negativeDepth_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/nodes/callchain")
                .param("id", "test-id")
                .param("depth", "-1"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void listNodes_exceedsMaxLimit_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/nodes")
                .param("limit", "9999"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void listNodes_negativeOffset_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/nodes")
                .param("offset", "-5"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void getSkillDependencies_returnsDependencies() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of());
        data.put("edges", List.of());
        data.put("totalDependencies", 0);
        data.put("summary", "No dependencies");
        when(repository.findSkillDependencies("skill-1", 3, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/skill-1/dependencies"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillConflicts_returnsConflicts() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conflicts", List.of());
        data.put("total", 0L);
        data.put("summary", "No conflicts");
        when(repository.findSkillConflicts("skill-1", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/skill-1/conflicts"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillComplements_returnsComplements() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("complements", List.of());
        data.put("total", 0L);
        data.put("summary", "No complements");
        when(repository.findSkillComplements("skill-1", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/skill-1/complements"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillCoverage_returnsCoverage() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skills", List.of());
        data.put("totalSkills", 0);
        data.put("summary", "No skills");
        when(repository.analyzeSkillCoverage(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/coverage"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillsByCategory_returnsSkills() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skills", List.of());
        data.put("category", "testing");
        data.put("total", 0);
        when(repository.findSkillsByCategory("testing", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/category/testing"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillImpact_returnsImpact() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("affectedByType", List.of());
        data.put("totalAffectedNodes", 0);
        data.put("riskLevel", "low");
        when(repository.findSkillImpact("skill-1", 3, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/skill-1/impact"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillSubstitutes_returnsSubstitutes() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("substitutes", List.of());
        data.put("sharedParents", List.of());
        data.put("total", 0L);
        when(repository.findSkillSubstitutes("skill-1", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/skill-1/substitutes"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSkillGraph_returnsGraphAnalysis() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalNodes", 10);
        data.put("totalEdges", 5);
        data.put("categories", Map.of("testing", 3L));
        when(repository.analyzeSkillGraph(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/skills/graph"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void crossLink_validBody_returnsLink() throws Exception {
        when(repository.nodeExists("kb-a", "n1")).thenReturn(true);
        when(repository.nodeExists("kb-b", "n2")).thenReturn(true);
        when(repository.linkNodesAcrossKnowledgeBases("kb-a", "n1", "kb-b", "n2", "RELATES_TO", "x"))
            .thenReturn(Map.of("relType", "RELATES_TO", "crossKb", true));

        mockMvc.perform(post("/api/v1/graph/nodes/cross-link")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceProjectId\":\"kb-a\",\"sourceId\":\"n1\"," +
                    "\"targetProjectId\":\"kb-b\",\"targetId\":\"n2\",\"type\":\"RELATES_TO\",\"description\":\"x\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.crossKb").value(true));
    }

    @Test
    void crossLink_missingSourceNode_returns404() throws Exception {
        when(repository.nodeExists("kb-a", "ghost")).thenReturn(false);

        mockMvc.perform(post("/api/v1/graph/nodes/cross-link")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceProjectId\":\"kb-a\",\"sourceId\":\"ghost\"," +
                    "\"targetProjectId\":\"kb-b\",\"targetId\":\"n2\"}"))
            .andExpect(status().isNotFound());

        verify(repository, never()).linkNodesAcrossKnowledgeBases(any(), any(), any(), any(), any(), any());
    }

    @Test
    void crossLink_missingFields_returnsError() throws Exception {
        mockMvc.perform(post("/api/v1/graph/nodes/cross-link")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceProjectId\":\"kb-a\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(false));

        verify(repository, never()).nodeExists(any(), any());
    }

    @Test
    void crossKbLinks_returnsLinks() throws Exception {
        when(repository.getCrossKbLinks("kb-a")).thenReturn(List.of(
            Map.of("direction", "outgoing", "relType", "RELATES_TO", "otherId", "n2", "otherProjectId", "kb-b")));

        mockMvc.perform(get("/api/v1/graph/cross-kb-links").param("projectId", "kb-a"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.links[0].otherProjectId").value("kb-b"));
    }

    // ==================== strict-scope: writes with an omitted projectId are rejected ====================

    /**
     * Builds a controller wired with {@code strict-scope=true}: write operations without a
     * projectId are rejected with 400 instead of silently falling back to the default KB.
     */
    private MockMvc strictMockMvc() {
        GraphController controller = new GraphController(repository, new ProjectScope(DEFAULT_PID, true));
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GraphExceptionHandler())
                .build();
    }

    @Test
    void strictScope_writeEndpoints_omittedProjectId_rejectedWith400() throws Exception {
        MockMvc strict = strictMockMvc();

        // PUT /nodes/rename
        strict.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"n1\",\"displayName\":\"X\"}"))
                .andExpect(status().isBadRequest());
        // PUT /nodes/annotate
        strict.perform(put("/api/v1/graph/nodes/annotate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"n1\",\"key\":\"risk\",\"value\":\"high\"}"))
                .andExpect(status().isBadRequest());
        // POST /nodes (upsert)
        strict.perform(post("/api/v1/graph/nodes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"n1\",\"type\":\"Skill\"}"))
                .andExpect(status().isBadRequest());
        // DELETE /nodes/{id}
        strict.perform(delete("/api/v1/graph/nodes/n1"))
                .andExpect(status().isBadRequest());
        // POST /edges (upsert)
        strict.perform(post("/api/v1/graph/edges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceId\":\"a\",\"targetId\":\"b\",\"type\":\"DEPENDS_ON\"}"))
                .andExpect(status().isBadRequest());
        // DELETE /edges
        strict.perform(delete("/api/v1/graph/edges")
                        .param("sourceId", "a").param("targetId", "b").param("type", "DEPENDS_ON"))
                .andExpect(status().isBadRequest());

        // None of the rejected writes may have reached the repository.
        verifyNoInteractions(repository);
    }

    @Test
    void strictScope_writeWithExplicitProjectId_stillAllowed() throws Exception {
        MockMvc strict = strictMockMvc();
        when(repository.upsertNode(eq("my-kb"), eq("n1"), eq("Skill"), any())).thenReturn(Map.of("id", "n1"));

        strict.perform(post("/api/v1/graph/nodes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"n1\",\"type\":\"Skill\",\"projectId\":\"my-kb\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(repository).upsertNode(eq("my-kb"), eq("n1"), eq("Skill"), any());
    }

    // ==================== Version timeline endpoints ====================

    @Test
    void listVersions_returnsVersionsOldestFirst() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("versions", List.of(
                Map.of("id", "Version:android:v14", "name", "Android API 14", "version", "14",
                        "product", "android", "releasedAt", "2011-10-18"),
                Map.of("id", "Version:android:v15", "name", "Android API 15", "version", "15",
                        "product", "android", "releasedAt", "2011-12-09")));
        result.put("total", 2);
        result.put("summary", "2 version(s) tracked in project " + DEFAULT_PID);
        when(repository.listVersions(DEFAULT_PID)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.versions[0].version").value("14"))
                .andExpect(jsonPath("$.data.versions[1].id").value("Version:android:v15"))
                .andExpect(jsonPath("$.data.summary").exists());

        verify(repository).listVersions(DEFAULT_PID);
    }

    @Test
    void listVersionApis_returnsThatVersionsSurface() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("version", Map.of("id", "Version:android:v15", "version", "15", "name", "Android API 15"));
        Map<String, Object> onCreate = new LinkedHashMap<>();
        onCreate.put("id", "Api:android:Activity.onCreate@v15");
        onCreate.put("stableKey", "android.app.Activity.onCreate");
        onCreate.put("name", "Activity.onCreate");
        onCreate.put("signature", "(Bundle savedInstanceState) → void");
        onCreate.put("apiSince", "14");
        onCreate.put("deprecatedIn", null); // genuinely optional — Map.of would NPE on null
        result.put("apis", List.of(onCreate));
        result.put("total", 1);
        result.put("summary", "Android API 15 defines 1 API(s)");
        when(repository.listVersionApis("Version:android:v15", DEFAULT_PID)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/version-apis").param("versionId", "Version:android:v15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.version.version").value("15"))
                .andExpect(jsonPath("$.data.apis[0].stableKey").value("android.app.Activity.onCreate"))
                .andExpect(jsonPath("$.data.total").value(1));

        verify(repository).listVersionApis("Version:android:v15", DEFAULT_PID);
    }

    @Test
    void listVersionApis_missingVersionId_rejectedWith400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/version-apis"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void getApiTimeline_returnsEvolutionChain() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("stableKey", "android.app.Activity.startActivityForResult");
        result.put("nodes", List.of(
                Map.of("id", "Api:android:startActivityForResult@v14", "version", "14",
                        "signature", "(Intent requestCode) → void", "apiSince", "1"),
                Map.of("id", "Api:android:startActivityForResult@v30", "version", "30",
                        "signature", "(Intent requestCode) → void", "apiSince", "1", "deprecatedIn", "30")));
        result.put("edges", List.of(
                Map.of("from", "Api:android:startActivityForResult@v14",
                        "to", "Api:android:startActivityForResult@v30",
                        "description", "Deprecated in favor of registerForActivityResult")));
        result.put("totalVersions", 2);
        result.put("summary", "android.app.Activity.startActivityForResult tracked across 2 version(s)");
        when(repository.getApiTimeline("android.app.Activity.startActivityForResult", DEFAULT_PID)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/api-timeline")
                        .param("stableKey", "android.app.Activity.startActivityForResult"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalVersions").value(2))
                .andExpect(jsonPath("$.data.nodes[0].version").value("14"))
                .andExpect(jsonPath("$.data.edges[0].from").value("Api:android:startActivityForResult@v14"))
                .andExpect(jsonPath("$.data.edges[0].to").value("Api:android:startActivityForResult@v30"));

        verify(repository).getApiTimeline("android.app.Activity.startActivityForResult", DEFAULT_PID);
    }

    @Test
    void getApiTimeline_missingStableKey_rejectedWith400() throws Exception {
        mockMvc.perform(get("/api/v1/graph/api-timeline"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }
}
