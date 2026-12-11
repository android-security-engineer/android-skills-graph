package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.service.ImportTaskService;
import com.codegraph.web.service.ProjectScope;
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
import java.util.Map;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Skills", description = "Skill knowledge graph operations")
@Validated
public class SkillController {

    private final GraphStore repository;
    private final SkillImporter importer;
    private final ImportTaskService taskService;
    private final ProjectScope scope;

    public SkillController(GraphStore repository, SkillImporter importer, ImportTaskService taskService, ProjectScope scope) {
        this.repository = repository;
        this.importer = importer;
        this.taskService = taskService;
        this.scope = scope;
    }

    @PostMapping("/import")
    @Operation(summary = "Import skills asynchronously — returns jobId")
    public ResponseEntity<ApiResponse<Map<String, Object>>> importSkills(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String projectId) throws Exception {
        Path uploadDir = Path.of(System.getProperty("skillsgraph.upload-dir", "/tmp/skills-uploads"));
        Files.createDirectories(uploadDir);
        Path dest = uploadDir.resolve(System.currentTimeMillis() + "_" + file.getOriginalFilename());
        file.transferTo(dest);
        ImportJob job = taskService.submitImport(scope.resolve(projectId), dest.toString());
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
            "jobId", job.getId(), "status", job.getStatus().name(),
            "message", "Poll /api/v1/skills/import/" + job.getId() + "/status"
        )));
    }

    @GetMapping("/import/{jobId}/status")
    @Operation(summary = "Get import job status")
    public ResponseEntity<ApiResponse<ImportJob>> getImportStatus(@PathVariable String jobId) {
        ImportJob job = taskService.getJobStatus(jobId);
        if (job == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(ApiResponse.ok(job));
    }

    @GetMapping("/{skillId}/dependencies")
    @Operation(summary = "Find skill dependencies")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDependencies(
            @PathVariable String skillId, @RequestParam(defaultValue = "3") @Min(1) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillDependencies(skillId, maxDepth, scope.resolve(projectId))));
    }

    @GetMapping("/{skillId}/conflicts")
    @Operation(summary = "Find conflicting skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConflicts(
            @PathVariable String skillId, @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillConflicts(skillId, scope.resolve(projectId))));
    }

    @GetMapping("/{skillId}/complements")
    @Operation(summary = "Find complementing skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getComplements(
            @PathVariable String skillId, @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillComplements(skillId, scope.resolve(projectId))));
    }

    @GetMapping("/coverage")
    @Operation(summary = "Analyze skill coverage")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCoverage(@RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillCoverage(scope.resolve(projectId))));
    }

    @GetMapping("/category/{category}")
    @Operation(summary = "Find skills by category")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getByCategory(
            @PathVariable String category, @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillsByCategory(category, scope.resolve(projectId))));
    }

    @GetMapping("/{skillId}/impact")
    @Operation(summary = "Analyze skill impact")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getImpact(
            @PathVariable String skillId, @RequestParam(defaultValue = "5") @Min(1) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillImpact(skillId, maxDepth, scope.resolve(projectId))));
    }

    @GetMapping("/{skillId}/substitutes")
    @Operation(summary = "Find substitute skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSubstitutes(
            @PathVariable String skillId, @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillSubstitutes(skillId, scope.resolve(projectId))));
    }

    @GetMapping("/analysis")
    @Operation(summary = "Full skill graph analysis")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeGraph(@RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillGraph(scope.resolve(projectId))));
    }
}
