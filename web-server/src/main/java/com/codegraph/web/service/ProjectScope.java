package com.codegraph.web.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves the effective project scope for API requests.
 *
 * <p>All controllers treat {@code projectId} as optional for backward compatibility, but an
 * omitted scope historically fell back to a "global" unscoped view over the whole Neo4j instance.
 * On a shared instance that leaks into other projects' data (and, for writes, can fabricate
 * unscoped {@code CodeNode}s). This resolver channels every request to a default knowledge base
 * ({@code skillsgraph.default-project-id}, default {@code android-knowledge-graph}) so an omitted
 * scope can never touch OR create global nodes.
 *
 * <p>{@code skillsgraph.strict-scope} (default {@code false}) additionally makes write operations
 * reject an omitted {@code projectId} with a 400 instead of silently using the default.
 */
@Component
public class ProjectScope {

    private final String defaultProjectId;
    private final boolean strictScope;

    public ProjectScope(@Value("${skillsgraph.default-project-id:android-knowledge-graph}") String defaultProjectId,
                        @Value("${skillsgraph.strict-scope:false}") boolean strictScope) {
        this.defaultProjectId = defaultProjectId;
        this.strictScope = strictScope;
    }

    /** Effective scope for read operations: the given {@code projectId}, else the default. */
    public String resolve(String projectId) {
        return (projectId != null && !projectId.isBlank()) ? projectId : defaultProjectId;
    }

    /** Effective scope for write operations: refuses an omitted scope when {@code strict-scope} is on. */
    public String requireWriteScope(String projectId) {
        if (projectId != null && !projectId.isBlank()) {
            return projectId;
        }
        if (strictScope) {
            throw new IllegalArgumentException("projectId is required for this write operation (skillsgraph.strict-scope=true)");
        }
        return defaultProjectId;
    }

    public String defaultProjectId() {
        return defaultProjectId;
    }
}