package com.skillsgraph.importer;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ToolDefinition(
    String id,
    String name,
    String description,
    @JsonProperty("tool_type") String toolType
) {}