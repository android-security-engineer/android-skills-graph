package com.skillsgraph.importer;

record RelationDefinition(
    String type,
    String target,
    String description,
    String strength
) {}
