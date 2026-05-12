package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ParameterNode extends BaseNode {
    private final String paramType;
    private final boolean required;
    private final String defaultValue;
    private final String description;

    public ParameterNode(String id, String name, String paramType, boolean required,
                         String defaultValue, String description) {
        super(id, "Parameter", "skill", name, null, null);
        this.paramType = paramType;
        this.required = required;
        this.defaultValue = defaultValue;
        this.description = description;
    }

    public String getParamType() { return paramType; }
    public boolean isRequired() { return required; }
    public String getDefaultValue() { return defaultValue; }
    public String getDescription() { return description; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("paramType", paramType);
        props.put("required", required);
        props.put("defaultValue", defaultValue);
        props.put("description", description);
        return props;
    }
}
