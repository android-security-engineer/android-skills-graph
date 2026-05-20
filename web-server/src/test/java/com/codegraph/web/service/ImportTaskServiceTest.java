package com.codegraph.web.service;

import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.repository.ImportJobRepository;
import com.skillsgraph.importer.SkillImporter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.File;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportTaskServiceTest {

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ListOperations<String, String> listOps;

    @Mock
    private ImportJobRepository jobRepo;

    @Mock
    private GraphStore graphStore;

    @Mock
    private SkillImporter importer;

    private ImportTaskService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(redis.opsForList()).thenReturn(listOps);
        service = new ImportTaskService(redis, jobRepo, graphStore, importer);
    }

    @Test
    void submitImport_createsJobAndPushesToRedis() {
        ImportJob savedJob = new ImportJob("proj-1", "test.json");
        when(jobRepo.save(any(ImportJob.class))).thenReturn(savedJob);
        when(listOps.rightPush(anyString(), anyString())).thenReturn(1L);

        ImportJob result = service.submitImport("proj-1", "/tmp/test.json");

        assertNotNull(result);
        verify(jobRepo).save(any(ImportJob.class));
        verify(listOps).rightPush(eq("skillsgraph:import:queue"), anyString());
    }

    @Test
    void submitImport_pushesJobIdAndFilePath() {
        ImportJob savedJob = new ImportJob("proj-1", "skills.json");
        when(jobRepo.save(any(ImportJob.class))).thenReturn(savedJob);
        when(listOps.rightPush(anyString(), anyString())).thenReturn(1L);

        service.submitImport("proj-1", "/data/skills.json");

        verify(listOps).rightPush(eq("skillsgraph:import:queue"), argThat(msg ->
            msg.contains("/data/skills.json")
        ));
    }

    @Test
    void getJobStatus_existingJob_returnsJob() {
        ImportJob job = new ImportJob("proj-1", "test.json");
        when(jobRepo.findById("job-1")).thenReturn(Optional.of(job));

        ImportJob result = service.getJobStatus("job-1");

        assertNotNull(result);
        assertEquals("proj-1", result.getProjectId());
    }

    @Test
    void getJobStatus_missingJob_returnsNull() {
        when(jobRepo.findById("missing")).thenReturn(Optional.empty());

        ImportJob result = service.getJobStatus("missing");

        assertNull(result);
    }

    @Test
    void destroy_shutsDownWithoutError() {
        assertDoesNotThrow(() -> service.destroy());
    }

    @Test
    void submitImport_nullProjectId_usesNullProject() {
        ImportJob savedJob = new ImportJob(null, "test.json");
        when(jobRepo.save(any(ImportJob.class))).thenReturn(savedJob);
        when(listOps.rightPush(anyString(), anyString())).thenReturn(1L);

        ImportJob result = service.submitImport(null, "/tmp/test.json");

        assertNotNull(result);
        verify(jobRepo).save(any(ImportJob.class));
    }
}
