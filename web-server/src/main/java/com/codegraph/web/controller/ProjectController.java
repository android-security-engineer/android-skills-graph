package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.dto.KnowledgeBaseRelationRequest;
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
        // Mirror the project as a first-class Neo4j knowledge-base hub sharing the same
        // id, so it can own content (CONTAINS) and participate in inter-KB relations.
        repository.upsertKnowledgeBase(project.getId(), name, description);
        return ResponseEntity.ok(ApiResponse.ok(project));
    }

    @PostMapping("/{projectId}/relations")
    @Operation(summary = "Relate two knowledge bases",
        description = "Create a typed relationship from this knowledge base to another.")
    public ResponseEntity<ApiResponse<Map<String, Object>>> linkKnowledgeBases(
            @PathVariable String projectId,
            @RequestBody KnowledgeBaseRelationRequest request) {
        if (request == null || request.target() == null || request.target().isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("target is required"));
        }
        Map<String, Object> relation = repository.linkKnowledgeBases(
            projectId, request.target(), request.type(), request.description());
        return ResponseEntity.ok(ApiResponse.ok(relation));
    }

    @GetMapping("/{projectId}/relations")
    @Operation(summary = "List knowledge-base relations",
        description = "Return all relationships (both directions) for this knowledge base.")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getKnowledgeBaseRelations(
            @PathVariable String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.getKnowledgeBaseRelations(projectId)));
    }

    @DeleteMapping("/{projectId}/relations/{targetId}")
    @Operation(summary = "Remove a knowledge-base relation",
        description = "Delete relationships between this knowledge base and another (optionally of one type).")
    public ResponseEntity<ApiResponse<String>> unlinkKnowledgeBases(
            @PathVariable String projectId,
            @PathVariable String targetId,
            @RequestParam(required = false) String type) {
        boolean removed = repository.unlinkKnowledgeBases(projectId, targetId, type);
        if (!removed) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(ApiResponse.ok("Unlinked " + projectId + " ↔ " + targetId));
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
