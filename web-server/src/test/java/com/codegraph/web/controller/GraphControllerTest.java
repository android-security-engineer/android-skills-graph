package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.exception.GraphExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;

import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GraphControllerTest {

    private MockMvc mockMvc;

    @Mock
    private GraphStore repository;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        GraphController controller = new GraphController(repository);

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
        when(repository.getStats(null)).thenReturn(stats);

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
        when(repository.findNodeById("node-1")).thenReturn(Optional.of(node));

        mockMvc.perform(get("/api/v1/graph/nodes/detail").param("id", "node-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("node-1"));
    }

    @Test
    void getNode_nonexistentId_returns404() throws Exception {
        when(repository.findNodeById("missing")).thenReturn(Optional.empty());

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
        when(repository.findShortestPath("a", "b", null)).thenReturn(pathData);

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
        when(repository.findCallChain("skill-1", 5, null, null)).thenReturn(chain);

        mockMvc.perform(get("/api/v1/graph/nodes/callchain").param("id", "skill-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void search_returnsResults() throws Exception {
        when(repository.searchNodes("Review", 20, null)).thenReturn(List.of(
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
        when(repository.searchStrings("config", null, 50, 0)).thenReturn(result);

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
        when(repository.getStats(null)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats").param("summaryOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250));
    }

    @Test
    void renameNode_validRequest_returnsOk() throws Exception {
        when(repository.renameNode("node-1", "NewName")).thenReturn(true);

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
        when(repository.renameNode("missing", "NewName")).thenReturn(false);

        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"missing\",\"displayName\":\"NewName\"}"))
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
    void clearGraph_returnsOk() throws Exception {
        doNothing().when(repository).clearAll();

        mockMvc.perform(delete("/api/v1/graph/clear"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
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
        when(repository.findNeighbors("n1", 2)).thenReturn(data);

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
        when(repository.findReachabilityPaths("s1", "t1", 6, null)).thenReturn(data);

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
        when(repository.findFullGraph(100, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/full").param("limit", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void findNodesPaged_returnsPagedNodes() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "n1", "name", "SkillA", "type", "Skill")));
        data.put("total", 1);
        when(repository.findNodesPaged("Skill", null, "Skill", null, 20, 0)).thenReturn(data);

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
        when(repository.findCallers("n1", 3, null, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/callers").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.nodes").isArray())
            .andExpect(jsonPath("$.data.summary").value("1 caller found"));
    }

    @Test
    void annotateNode_validRequest_returnsOk() throws Exception {
        when(repository.annotateNode("node-1", "risk", "high")).thenReturn(true);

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
        when(repository.findMethodPatterns("crypto", null, 100)).thenReturn(List.of(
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
        when(repository.exportGraph("json", null, 5000)).thenReturn(data);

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
        when(repository.findSkillDependencies("skill-1", 3)).thenReturn(data);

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
        when(repository.findSkillConflicts("skill-1")).thenReturn(data);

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
        when(repository.findSkillComplements("skill-1")).thenReturn(data);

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
        when(repository.findSkillImpact("skill-1", 3)).thenReturn(data);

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
        when(repository.findSkillSubstitutes("skill-1")).thenReturn(data);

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
}
