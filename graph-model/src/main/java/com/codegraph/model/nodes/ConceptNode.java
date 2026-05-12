package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ConceptNode extends BaseNode {
    private final String description;
    private final String domain;

    public ConceptNode(String id, String name, String description, String domain) {
        super(id, "Concept", "skill", name, null, null);
        this.description = description;
        this.domain = domain;
    }

    public String getDescription() { return description; }
    public String getDomain() { return domain; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("domain", domain);
        return props;
    }
}
