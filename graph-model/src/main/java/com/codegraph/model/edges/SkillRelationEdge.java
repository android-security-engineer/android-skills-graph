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
        // Canonical numeric weight in [0,1] derived from the heterogeneous strength string
        // (numeric "0.8" or ordinal "strong"/"medium"/"weak"). Omitted when strength is
        // absent/unparseable — the original strength string is always kept above for display.
        Double weight = RelationStrength.normalize(strength);
        if (weight != null) {
            props.put("weight", weight);
        }
        return props;
    }
}
