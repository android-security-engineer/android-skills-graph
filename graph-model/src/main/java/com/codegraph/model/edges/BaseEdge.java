package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class BaseEdge {

    private final String type;
    private final String sourceId;
    private final String targetId;

    public BaseEdge(String type, String sourceId, String targetId) {
        this.type = type;
        this.sourceId = sourceId;
        this.targetId = targetId;
    }

    public String getType() { return type; }
    public String getSourceId() { return sourceId; }
    public String getTargetId() { return targetId; }

    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("type", type);
        return props;
    }
}
