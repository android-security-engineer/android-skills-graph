package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private static final Logger log = LoggerFactory.getLogger(ProjectController.class);
    private final GraphRepository repository;

    public ProjectController(GraphRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> listProjects() {
        try {
            return ApiResponse.ok(repository.listProjects());
        } catch (Exception e) {
            log.warn("Failed to list projects: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> createProject(@RequestBody Map<String, String> body) {
        try {
            String name = body.getOrDefault("name", "Untitled Project");
            String description = body.getOrDefault("description", "");
            Map<String, Object> project = repository.createProject(name, description);
            return ApiResponse.ok(project);
        } catch (Exception e) {
            log.warn("Failed to create project: {}", e.getMessage());
            return ApiResponse.error("Failed to create project: " + e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getProject(@PathVariable String id) {
        try {
            Map<String, Object> project = repository.getProject(id);
            if (project != null) {
                return ApiResponse.ok(project);
            }
            return ApiResponse.error("Project not found: " + id);
        } catch (Exception e) {
            log.warn("Failed to get project: {}", e.getMessage());
            return ApiResponse.error("Failed to get project: " + e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public ApiResponse<String> deleteProject(@PathVariable String id) {
        try {
            boolean deleted = repository.deleteProject(id);
            if (deleted) {
                return ApiResponse.ok("Project deleted");
            }
            return ApiResponse.error("Failed to delete project: " + id);
        } catch (Exception e) {
            log.warn("Failed to delete project: {}", e.getMessage());
            return ApiResponse.error("Failed to delete project: " + e.getMessage());
        }
    }
}
