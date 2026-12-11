package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.entity.Project;
import com.codegraph.web.exception.GraphExceptionHandler;
import com.codegraph.web.repository.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private GraphStore graphStore;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        ProjectController controller = new ProjectController(projectRepository, graphStore);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GraphExceptionHandler())
                .build();
    }

    @Test
    void listProjects_returnsAllProjects() throws Exception {
        Project p1 = new Project("Project A", "Description A");
        Project p2 = new Project("Project B", "Description B");
        when(projectRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(p1, p2));

        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void listProjects_empty_returnsEmptyArray() throws Exception {
        when(projectRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void createProject_validBody_returnsCreated() throws Exception {
        Project saved = new Project("New Project", "A test project");
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Project\",\"description\":\"A test project\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value("New Project"));
    }

    @Test
    void createProject_defaultName_returnsUntitled() throws Exception {
        Project saved = new Project("Untitled", null);
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value("Untitled"));
    }

    @Test
    void getProject_existingId_returnsProject() throws Exception {
        Project p = new Project("Test", "Desc");
        when(projectRepository.findById("proj-1")).thenReturn(Optional.of(p));

        mockMvc.perform(get("/api/v1/projects/proj-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value("Test"));
    }

    @Test
    void getProject_nonexistentId_returns404() throws Exception {
        when(projectRepository.findById("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/projects/missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteProject_existingId_returnsOk() throws Exception {
        when(projectRepository.existsById("proj-1")).thenReturn(true);
        when(graphStore.deleteProject("proj-1")).thenReturn(true);
        doNothing().when(projectRepository).deleteById("proj-1");

        mockMvc.perform(delete("/api/v1/projects/proj-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void deleteProject_nonexistentId_returns404() throws Exception {
        when(projectRepository.existsById("missing")).thenReturn(false);

        mockMvc.perform(delete("/api/v1/projects/missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteProject_callsGraphStoreDelete() throws Exception {
        when(projectRepository.existsById("proj-1")).thenReturn(true);
        when(graphStore.deleteProject("proj-1")).thenReturn(true);
        doNothing().when(projectRepository).deleteById("proj-1");

        mockMvc.perform(delete("/api/v1/projects/proj-1"));

        verify(graphStore).deleteProject("proj-1");
        verify(projectRepository).deleteById("proj-1");
    }

    @Test
    void createProject_upsertsKnowledgeBaseHub() throws Exception {
        Project saved = new Project("New Project", "A test project");
        when(projectRepository.save(any(Project.class))).thenReturn(saved);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Project\",\"description\":\"A test project\"}"))
                .andExpect(status().isOk());

        // The Neo4j hub must be upserted with the JPA project's id (shared identity).
        verify(graphStore).upsertKnowledgeBase(eq(saved.getId()), eq("New Project"), eq("A test project"));
    }

    @Test
    void linkKnowledgeBases_validBody_returnsRelation() throws Exception {
        when(graphStore.linkKnowledgeBases(eq("kb-a"), eq("kb-b"), eq("EXTENDS"), any()))
                .thenReturn(java.util.Map.of(
                        "sourceId", "kb-a", "targetId", "kb-b", "relType", "EXTENDS"));

        mockMvc.perform(post("/api/v1/projects/kb-a/relations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"target\":\"kb-b\",\"type\":\"EXTENDS\",\"description\":\"a extends b\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.relType").value("EXTENDS"));

        verify(graphStore).linkKnowledgeBases("kb-a", "kb-b", "EXTENDS", "a extends b");
    }

    @Test
    void linkKnowledgeBases_missingTarget_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/projects/kb-a/relations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"EXTENDS\"}"))
                .andExpect(status().isBadRequest());

        verify(graphStore, never()).linkKnowledgeBases(any(), any(), any(), any());
    }

    @Test
    void getKnowledgeBaseRelations_returnsList() throws Exception {
        when(graphStore.getKnowledgeBaseRelations("kb-a")).thenReturn(List.of(
                java.util.Map.of("direction", "outgoing", "type", "EXTENDS", "otherId", "kb-b")));

        mockMvc.perform(get("/api/v1/projects/kb-a/relations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].otherId").value("kb-b"));
    }

    @Test
    void unlinkKnowledgeBases_existing_returnsOk() throws Exception {
        when(graphStore.unlinkKnowledgeBases("kb-a", "kb-b", null)).thenReturn(true);

        mockMvc.perform(delete("/api/v1/projects/kb-a/relations/kb-b"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void unlinkKnowledgeBases_nonexistent_returns404() throws Exception {
        when(graphStore.unlinkKnowledgeBases("kb-a", "kb-b", "EXTENDS")).thenReturn(false);

        mockMvc.perform(delete("/api/v1/projects/kb-a/relations/kb-b").param("type", "EXTENDS"))
                .andExpect(status().isNotFound());
    }
}
