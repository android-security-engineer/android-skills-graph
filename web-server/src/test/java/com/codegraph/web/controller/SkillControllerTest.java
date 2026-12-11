package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.exception.GraphExceptionHandler;
import com.codegraph.web.service.ImportTaskService;
import com.codegraph.web.service.ProjectScope;
import com.skillsgraph.importer.SkillImporter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SkillControllerTest {

    // Every omitted projectId resolves to this default (see ProjectScope).
    private static final String DEFAULT_PID = "android-knowledge-graph";

    private MockMvc mockMvc;

    @Mock
    private GraphStore repository;

    @Mock
    private SkillImporter importer;

    @Mock
    private ImportTaskService taskService;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        SkillController controller = new SkillController(repository, importer, taskService, new ProjectScope(DEFAULT_PID, false));

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        MethodValidationPostProcessor processor = new MethodValidationPostProcessor();
        processor.setValidator(validator);
        processor.afterPropertiesSet();

        Object validatedController = processor.postProcessAfterInitialization(controller, "skillController");

        mockMvc = MockMvcBuilders.standaloneSetup(validatedController)
                .setControllerAdvice(new GraphExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @Test
    void getDependencies_returnsDependencies() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of());
        data.put("edges", List.of());
        data.put("totalDependencies", 0);
        data.put("summary", "No dependencies");
        when(repository.findSkillDependencies("skill-1", 3, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/dependencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalDependencies").value(0));
    }

    @Test
    void getConflicts_returnsConflicts() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conflicts", List.of());
        data.put("total", 0L);
        data.put("summary", "No conflicts");
        when(repository.findSkillConflicts("skill-1", DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/conflicts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getComplements_returnsComplements() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("complements", List.of());
        data.put("total", 0L);
        data.put("summary", "No complements");
        when(repository.findSkillComplements("skill-1", DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/complements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getCoverage_returnsCoverage() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skills", List.of());
        data.put("totalSkills", 0);
        data.put("summary", "No skills");
        when(repository.analyzeSkillCoverage(DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/coverage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getByCategory_returnsSkills() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skills", List.of());
        data.put("category", "testing");
        data.put("total", 0);
        when(repository.findSkillsByCategory("testing", DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/category/testing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getImpact_returnsImpact() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("affectedByType", List.of());
        data.put("totalAffectedNodes", 0);
        data.put("riskLevel", "low");
        when(repository.findSkillImpact("skill-1", 5, DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/impact"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSubstitutes_returnsSubstitutes() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("substitutes", List.of());
        data.put("sharedParents", List.of());
        data.put("total", 0L);
        when(repository.findSkillSubstitutes("skill-1", DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/substitutes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void analyzeGraph_returnsAnalysis() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalNodes", 10);
        data.put("totalEdges", 5);
        data.put("categories", Map.of("testing", 3L));
        when(repository.analyzeSkillGraph(DEFAULT_PID)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalNodes").value(10));
    }

    @Test
    void getDependencies_withProjectId_passesProjectId() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of());
        data.put("edges", List.of());
        data.put("totalDependencies", 0);
        when(repository.findSkillDependencies("skill-1", 3, "proj-1")).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/dependencies")
                        .param("projectId", "proj-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getImpact_withMaxDepth_passesDepth() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("affectedByType", List.of());
        data.put("totalAffectedNodes", 0);
        data.put("riskLevel", "low");
        when(repository.findSkillImpact("skill-1", 10, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/skill-1/impact")
                        .param("maxDepth", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getImportStatus_existingJob_returnsStatus() throws Exception {
        ImportJob job = new ImportJob();
        job.setId("job-1");
        job.setStatus(ImportJob.ImportStatus.COMPLETED);
        when(taskService.getJobStatus("job-1")).thenReturn(job);

        mockMvc.perform(get("/api/v1/skills/import/job-1/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("job-1"));
    }

    @Test
    void getImportStatus_missingJob_returns404() throws Exception {
        when(taskService.getJobStatus("missing")).thenReturn(null);

        mockMvc.perform(get("/api/v1/skills/import/missing/status"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getCoverage_withProjectId_passesProjectId() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skills", List.of());
        data.put("totalSkills", 0);
        when(repository.analyzeSkillCoverage("proj-1")).thenReturn(data);

        mockMvc.perform(get("/api/v1/skills/coverage")
                        .param("projectId", "proj-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
