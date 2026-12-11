package com.codegraph.web.service;

import com.codegraph.model.CrossKbLink;
import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.repository.ImportJobRepository;
import com.skillsgraph.importer.SkillImporter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class ImportTaskService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ImportTaskService.class);
    private static final String QUEUE_KEY = "skillsgraph:import:queue";

    private final StringRedisTemplate redis;
    private final ImportJobRepository jobRepo;
    private final GraphStore graphStore;
    private final SkillImporter importer;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    public ImportTaskService(StringRedisTemplate redis, ImportJobRepository jobRepo,
                             GraphStore graphStore, SkillImporter importer) {
        this.redis = redis;
        this.jobRepo = jobRepo;
        this.graphStore = graphStore;
        this.importer = importer;
        startConsumer();
    }

    public ImportJob submitImport(String projectId, String filePath) {
        ImportJob job = jobRepo.save(new ImportJob(projectId, new File(filePath).getName()));
        redis.opsForList().rightPush(QUEUE_KEY, job.getId() + ":" + filePath);
        return job;
    }

    public ImportJob getJobStatus(String jobId) {
        return jobRepo.findById(jobId).orElse(null);
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
        try { executor.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    private void startConsumer() {
        executor.submit(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    String msg = redis.opsForList().leftPop(QUEUE_KEY);
                    if (msg == null) { Thread.sleep(1000); continue; }
                    String[] parts = msg.split(":", 2);
                    processImport(parts[0], parts[1]);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    log.error("Consumer error: {}", e.getMessage());
                }
            }
        });
    }

    private void processImport(String jobId, String filePath) {
        ImportJob job = jobRepo.findById(jobId).orElse(null);
        if (job == null) return;
        job.setStatus(ImportJob.ImportStatus.RUNNING);
        jobRepo.save(job);
        try {
            SkillGraph graph = job.getProjectId() != null
                ? importer.importFromFile(new File(filePath), job.getProjectId())
                : importer.importFromFile(new File(filePath));
            graphStore.importNodes(graph.nodes(), job.getProjectId());
            graphStore.importEdges(graph.edges(), job.getProjectId());
            materializeCrossKbLinks(job.getProjectId(), graph);
            job.setStatus(ImportJob.ImportStatus.COMPLETED);
            job.setNodeCount(graph.nodes().size());
            job.setEdgeCount(graph.edges().size());
        } catch (Exception e) {
            log.error("Import {} failed: {}", jobId, e.getMessage());
            job.setStatus(ImportJob.ImportStatus.FAILED);
            job.setErrorMessage(e.getMessage());
        }
        job.setCompletedAt(Instant.now());
        jobRepo.save(job);
    }

    /**
     * Materialises any cross-KB links the import declared (relations with a {@code target_project}).
     * Both endpoints must already exist — a link to a node in a not-yet-imported KB is skipped, not
     * an error, so import order across knowledge bases is forgiving.
     */
    private void materializeCrossKbLinks(String sourceProjectId, SkillGraph graph) {
        if (graph.crossKbLinks() == null || graph.crossKbLinks().isEmpty()) return;
        int created = 0;
        for (CrossKbLink link : graph.crossKbLinks()) {
            var result = graphStore.linkNodesAcrossKnowledgeBases(
                sourceProjectId, link.sourceId(),
                link.targetProjectId(), link.targetId(),
                link.type(), link.description());
            if (result != null) {
                created++;
            } else {
                log.warn("Cross-KB link skipped (endpoint missing): {} -[{}]-> {}:{}",
                    link.sourceId(), link.type(), link.targetProjectId(), link.targetId());
            }
        }
        if (created > 0) {
            log.info("Materialised {}/{} cross-KB links for project '{}'",
                created, graph.crossKbLinks().size(), sourceProjectId);
        }
    }
}
