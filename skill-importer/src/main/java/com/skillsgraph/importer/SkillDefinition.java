package com.skillsgraph.importer;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record SkillDefinition(
    String id,
    String name,
    String description,
    String category,
    String version,
    @JsonProperty("trigger_pattern") String triggerPattern,
    String author,
    List<String> capabilities,
    List<ParamDefinition> parameters,
    List<RelationDefinition> relations,
    List<ConceptDefinition> concepts,
    List<ToolDefinition> tools
) {}
