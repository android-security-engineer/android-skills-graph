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
        doNothing().when(graphStore).deleteProject("proj-1");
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
        doNothing().when(graphStore).deleteProject("proj-1");
        doNothing().when(projectRepository).deleteById("proj-1");

        mockMvc.perform(delete("/api/v1/projects/proj-1"));

        verify(graphStore).deleteProject("proj-1");
        verify(projectRepository).deleteById("proj-1");
    }
}
