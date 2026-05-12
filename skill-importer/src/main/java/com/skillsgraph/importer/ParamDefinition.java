package com.skillsgraph.importer;

import com.fasterxml.jackson.annotation.JsonProperty;

record ParamDefinition(
    String name,
    String type,
    boolean required,
    @JsonProperty("default_value") String defaultValue,
    String description
) {}
