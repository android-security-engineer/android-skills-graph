package com.codegraph.model.edges;

import com.codegraph.model.edges.BaseEdge;
import java.util.Map;

public class SkillRelationEdge extends BaseEdge {
    private final String description;
    private final String strength;

    public SkillRelationEdge(String type, String sourceId, String targetId,
                             String description, String strength) {
        super(type, sourceId, targetId);
        this.description = description;
        this.strength = strength;
    }

    public String getDescription() { return description; }
    public String getStrength() { return strength; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("type", getType());
        props.put("description", description);
        props.put("strength", strength);
        return props;
    }
}
