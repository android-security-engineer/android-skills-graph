package com.skillsgraph.importer;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A skill relation in the import format. When {@code targetProject} is set (and differs from the
 * project being imported), the relation is treated as a <em>cross-knowledge-base</em> reference:
 * the importer routes it to {@link com.codegraph.model.SkillGraph#crossKbLinks()} instead of
 * emitting an in-graph edge, so the {@code target} is expected to live in {@code targetProject}.
 */
record RelationDefinition(
    String type,
    String target,
    String description,
    String strength,
    @JsonProperty("target_project") String targetProject
) {}
