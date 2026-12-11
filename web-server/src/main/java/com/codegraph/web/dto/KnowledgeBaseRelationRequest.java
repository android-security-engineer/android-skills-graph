package com.codegraph.web.dto;

/**
 * Request body for creating a relationship between two knowledge bases (projects).
 * {@code target} is the other knowledge base's id; the path supplies the source.
 * {@code type} is the relationship type (e.g. {@code EXTENDS}, {@code DEPENDS_ON});
 * null/blank falls back to {@code RELATES_TO}.
 */
public record KnowledgeBaseRelationRequest(String target, String type, String description) {
}
