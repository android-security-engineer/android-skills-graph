package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ToolNode extends BaseNode {
    private final String description;
    private final String toolType;

    public ToolNode(String id, String name, String description, String toolType) {
        super(id, "Tool", "skill", name, null, null);
        this.description = description;
        this.toolType = toolType;
    }

    public String getDescription() { return description; }
    public String getToolType() { return toolType; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("toolType", toolType);
        return props;
    }
}
