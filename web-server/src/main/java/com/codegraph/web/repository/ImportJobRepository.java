package com.codegraph.web.repository;

import com.codegraph.web.entity.ImportJob;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ImportJobRepository extends JpaRepository<ImportJob, String> {
    List<ImportJob> findByProjectIdOrderByCreatedAtDesc(String projectId);
}
