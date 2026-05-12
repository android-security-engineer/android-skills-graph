package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.entity.Project;
import com.codegraph.web.repository.ProjectRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects", description = "Project management")
public class ProjectController {

    private final ProjectRepository projectRepository;
    private final GraphStore repository;

    public ProjectController(ProjectRepository projectRepository, GraphStore repository) {
        this.projectRepository = projectRepository;
        this.repository = repository;
    }

    @GetMapping
    @Operation(summary = "List all projects")
    public ResponseEntity<ApiResponse<List<Project>>> listProjects() {
        return ResponseEntity.ok(ApiResponse.ok(projectRepository.findAllByOrderByCreatedAtDesc()));
    }

    @PostMapping
    @Operation(summary = "Create a new project")
    public ResponseEntity<ApiResponse<Project>> createProject(@RequestBody Map<String, String> body) {
        String name = body.getOrDefault("name", "Untitled");
        String description = body.getOrDefault("description", null);
        Project project = projectRepository.save(new Project(name, description));
        return ResponseEntity.ok(ApiResponse.ok(project));
    }

    @GetMapping("/{projectId}")
    @Operation(summary = "Get project details")
    public ResponseEntity<ApiResponse<Project>> getProject(@PathVariable String projectId) {
        return projectRepository.findById(projectId)
            .map(p -> ResponseEntity.ok(ApiResponse.ok(p)))
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{projectId}")
    @Operation(summary = "Delete a project")
    public ResponseEntity<ApiResponse<String>> deleteProject(@PathVariable String projectId) {
        if (projectRepository.existsById(projectId)) {
            repository.deleteProject(projectId);
            projectRepository.deleteById(projectId);
            return ResponseEntity.ok(ApiResponse.ok("Deleted: " + projectId));
        }
        return ResponseEntity.notFound().build();
    }
}
