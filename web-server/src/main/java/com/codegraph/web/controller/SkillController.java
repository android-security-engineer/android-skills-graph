package com.codegraph.web.controller;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.skillsgraph.importer.SkillImporter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Skills", description = "Skill knowledge graph operations")
@Validated
public class SkillController {

    private final GraphStore repository;
    private final SkillImporter importer;

    public SkillController(GraphStore repository, SkillImporter importer) {
        this.repository = repository;
        this.importer = importer;
    }

    @PostMapping("/import")
    @Operation(summary = "Import skill definitions from JSON/YAML file")
    public ResponseEntity<ApiResponse<Map<String, Object>>> importSkills(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String projectId) throws Exception {

        Path tempFile = Files.createTempFile("skills-import-", file.getOriginalFilename());
        file.transferTo(tempFile);

        try {
            SkillGraph graph = projectId != null
                ? importer.importFromFile(tempFile.toFile(), projectId)
                : importer.importFromFile(tempFile.toFile());

            List<BaseNode> nodes = graph.nodes();
            List<BaseEdge> edges = graph.edges();
            repository.importNodes(nodes, projectId);
            repository.importEdges(edges, projectId);

            Map<String, Object> result = Map.of(
                "projectName", graph.projectName(),
                "nodeCount", nodes.size(),
                "edgeCount", edges.size(),
                "importedAt", graph.importedAt()
            );

            return ResponseEntity.ok(ApiResponse.ok(result));
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    @GetMapping("/{skillId}/dependencies")
    @Operation(summary = "Find skill dependencies")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDependencies(
            @PathVariable String skillId,
            @RequestParam(defaultValue = "3") @Min(1) int maxDepth) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillDependencies(skillId, maxDepth)));
    }

    @GetMapping("/{skillId}/conflicts")
    @Operation(summary = "Find skills that conflict with this skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConflicts(
            @PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillConflicts(skillId)));
    }

    @GetMapping("/{skillId}/complements")
    @Operation(summary = "Find skills that complement this skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getComplements(
            @PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillComplements(skillId)));
    }

    @GetMapping("/coverage")
    @Operation(summary = "Analyze skill coverage across the graph")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCoverage(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillCoverage(projectId)));
    }

    @GetMapping("/category/{category}")
    @Operation(summary = "Find skills by category")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getByCategory(
            @PathVariable String category,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillsByCategory(category, projectId)));
    }

    @GetMapping("/{skillId}/impact")
    @Operation(summary = "Analyze impact radius of a skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getImpact(
            @PathVariable String skillId,
            @RequestParam(defaultValue = "5") @Min(1) int maxDepth) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillImpact(skillId, maxDepth)));
    }

    @GetMapping("/{skillId}/substitutes")
    @Operation(summary = "Find substitute skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSubstitutes(
            @PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillSubstitutes(skillId)));
    }

    @GetMapping("/analysis")
    @Operation(summary = "Full skill graph analysis")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeGraph(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillGraph(projectId)));
    }
}
