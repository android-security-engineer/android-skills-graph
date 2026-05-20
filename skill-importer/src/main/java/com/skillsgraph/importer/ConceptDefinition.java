package com.skillsgraph.importer;

public record ConceptDefinition(
    String id,
    String name,
    String description,
    String domain
) {}