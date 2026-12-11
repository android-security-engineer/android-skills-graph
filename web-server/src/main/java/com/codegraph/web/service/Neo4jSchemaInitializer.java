package com.codegraph.web.service;

import com.codegraph.store.GraphStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * Ensures the Neo4j graph schema (composite {@code (projectId, id)} uniqueness
 * constraint, supporting indexes, per-type secondary labels) is in place on
 * startup, before any data is seeded or imported.
 *
 * <p>Runs at {@link Ordered#HIGHEST_PRECEDENCE} so it executes ahead of
 * {@link GraphSeeder}. Schema provisioning is idempotent (all statements use
 * {@code IF NOT EXISTS}); if Neo4j is unreachable the failure is logged and
 * startup continues, mirroring the seeder's defensive behaviour.
 */
@Component
public class Neo4jSchemaInitializer implements ApplicationRunner, Ordered {

    private static final Logger log = LoggerFactory.getLogger(Neo4jSchemaInitializer.class);

    private final GraphStore graphStore;

    public Neo4jSchemaInitializer(GraphStore graphStore) {
        this.graphStore = graphStore;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            graphStore.ensureSchema();
        } catch (Exception e) {
            log.warn("Schema initialization failed (continuing startup): {}", e.getMessage());
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
