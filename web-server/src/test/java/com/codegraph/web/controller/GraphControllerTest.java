package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.exception.GraphExceptionHandler;
import jakarta.validation.ConstraintViolationException;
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

        // Set up validation with MethodValidationPostProcessor so @Validated + @Min/@Max works
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        MethodValidationPostProcessor processor = new MethodValidationPostProcessor();
        processor.setValidator(validator);
        processor.afterPropertiesSet();

        // Create a validated proxy of the controller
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
        stats.put("nodesByType", Map.of("SmaliClass", 20, "SmaliMethod", 80));
        stats.put("edgesByType", Map.of("INVOKE", 200, "CONTAINS", 50));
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
        Map<String, Object> node = Map.of("id", "node-1", "name", "MainActivity", "type", "SmaliClass");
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
        pathData.put("found", false);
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
        when(repository.findCallChain("method-1", 5, null, null)).thenReturn(chain);

        mockMvc.perform(get("/api/v1/graph/nodes/callchain").param("id", "method-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void search_returnsResults() throws Exception {
        when(repository.searchNodes("Login", 20, null)).thenReturn(List.of(
                Map.of("id", "n1", "name", "LoginActivity", "type", "SmaliClass")
        ));

        mockMvc.perform(get("/api/v1/graph/search").param("q", "Login"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void searchStrings_returnsStrings() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("strings", List.of());
        result.put("total", 0L);
        when(repository.searchStrings("https", null, 50, 0)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/strings").param("query", "https"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getStats_summaryOnly_returnsOnlySummaryFields() throws Exception {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalNodes", 100);
        stats.put("totalEdges", 250);
        stats.put("nodesByType", Map.of("SmaliClass", 20));
        stats.put("edgesByType", Map.of("INVOKE", 200));
        when(repository.getStats(null)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats").param("summaryOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250));
    }

    @Test
    void getPermissionAnalysis_splitsIds() throws Exception {
        Map<String, Object> result = Map.of("findings", List.of(), "uniquePermissions", List.of(), "totalPermissions", 0);
        when(repository.analyzePermissions(anyList(), eq(null))).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/chain/permissions").param("ids", "a,b,c"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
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
        when(repository.getStats(null)).thenReturn(Map.of("totalNodes", 10, "totalEdges", 20));
        when(repository.searchNodes("test", 20, null)).thenReturn(List.of());

        mockMvc.perform(post("/api/v1/graph/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"queries\":[{\"type\":\"stats\",\"params\":{\"projectId\":null}},{\"type\":\"search\",\"params\":{\"q\":\"test\",\"limit\":20}}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.summary").exists());
    }

    @Test
    void getEntryPoints_returnsEntryPointData() throws Exception {
        Map<String, Object> ep = Map.of("entryPoints", List.of(), "totalEntryPoints", 0, "launcherCount", 0, "countByType", Map.of());
        when(repository.findEntryPoints(null)).thenReturn(ep);

        mockMvc.perform(get("/api/v1/graph/entrypoints"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSecurityAssessment_returnsAssessmentData() throws Exception {
        Map<String, Object> sec = Map.of("findings", List.of(), "riskLevel", "clean", "totalFindings", 0);
        when(repository.assessSecurity(null)).thenReturn(sec);

        mockMvc.perform(get("/api/v1/graph/security/assessment"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.riskLevel").value("clean"));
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
    void getScope_returnsScope() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("node", Map.of("id", "n1", "name", "TestClass"));
        data.put("summary", "TestClass has 5 methods");
        when(repository.findNodeScope("n1", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/scope").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.node.id").value("n1"));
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
    void getSemantics_returnsChain() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("chain", List.of());
        data.put("tags", List.of("network"));
        data.put("riskLevel", "low");
        data.put("totalNodes", 0);
        data.put("summary", "Semantic analysis complete");
        when(repository.analyzeChainSemantics("n1", 5, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/semantics").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tags").isArray());
    }

    @Test
    void getStringBackrefs_returnsMethods() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("methods", List.of());
        data.put("total", 0);
        data.put("summary", "No methods found");
        when(repository.findStringBackrefs("https://example.com", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/strings/backref").param("value", "https://example.com"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void searchStrings_returnsStrings_new() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("strings", List.of());
        data.put("total", 0);
        when(repository.searchStrings("password", null, 50, 0)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/strings").param("query", "password"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void getSecurityAssessment_returnsAssessment() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("findings", List.of());
        data.put("riskLevel", "clean");
        data.put("totalFindings", 0);
        data.put("summary", "No issues found");
        when(repository.assessSecurity(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/security/assessment"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riskLevel").value("clean"));
    }

    @Test
    void getEntryPoints_returnsEntryPoints() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entryPoints", List.of());
        data.put("totalEntryPoints", 0);
        data.put("summary", "No entry points");
        when(repository.findEntryPoints(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/entrypoints"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalEntryPoints").value(0));
    }

    @Test
    void getPermissionAnalysis_returnsPermissions() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("findings", List.of());
        data.put("uniquePermissions", List.of());
        data.put("riskLevel", "low");
        data.put("summary", "No permissions");
        when(repository.analyzePermissions(anyList(), eq(null))).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/chain/permissions").param("ids", "n1,n2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riskLevel").value("low"));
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
    void traceDataFlow_returnsFlows() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("flows", List.of());
        data.put("totalFlows", 0);
        data.put("fieldName", "token");
        data.put("summary", "No flows found");
        when(repository.traceDataFlow("n1", "token", 5, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/dataflow")
                .param("sourceId", "n1").param("fieldName", "token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalFlows").value(0));
    }

    @Test
    void findNodesPaged_returnsPagedNodes() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "n1", "name", "MethodA", "type", "SmaliMethod")));
        data.put("total", 1);
        when(repository.findNodesPaged("SmaliMethod", "DEX", "Method", null, 20, 0)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes")
                .param("type", "SmaliMethod")
                .param("layer", "DEX")
                .param("search", "Method"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void getCallers_returnsCallers() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "c1", "name", "CallerMethod")));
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
    void getCrossProjectDiff_returnsDiff() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("added", List.of(Map.of("id", "a1")));
        data.put("removed", List.of(Map.of("id", "r1")));
        data.put("common", List.of());
        data.put("totalAdded", 1);
        data.put("totalRemoved", 1);
        data.put("summary", "Diff complete");
        when(repository.findCrossProjectDiff("proj-a", "proj-b")).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/diff")
                .param("projectA", "proj-a")
                .param("projectB", "proj-b"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.totalAdded").value(1))
            .andExpect(jsonPath("$.data.totalRemoved").value(1));
    }

    @Test
    void detectFrameworkPatterns_returnsFrameworks() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("frameworks", List.of(Map.of("name", "OkHttp")));
        data.put("totalFrameworks", 1);
        data.put("summary", "1 framework detected");
        when(repository.detectFrameworkPatterns(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/patterns/detect"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.totalFrameworks").value(1));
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
}
