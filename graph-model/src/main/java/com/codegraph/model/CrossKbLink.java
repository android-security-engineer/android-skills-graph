package com.codegraph.model;

/**
 * A declaration that an imported node should be linked to a node living in a
 * <em>different</em> knowledge base (project). Unlike a {@link com.codegraph.model.edges.BaseEdge},
 * which is MERGEd inside one project, a {@code CrossKbLink} is materialised after import via
 * {@code linkNodesAcrossKnowledgeBases} — both endpoints must already exist, else the link is
 * skipped. This is how the import/seed format expresses the graph's cross-KB layer.
 *
 * @param sourceId        full namespaced id of the source node (in the project being imported)
 * @param targetProjectId the knowledge base that owns the target node
 * @param targetId        full namespaced id of the target node (in {@code targetProjectId})
 * @param type            relationship type (native Neo4j type, sanitized downstream)
 * @param description     optional human-readable description
 */
public record CrossKbLink(
    String sourceId,
    String targetProjectId,
    String targetId,
    String type,
    String description
) {}
