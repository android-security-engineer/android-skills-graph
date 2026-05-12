package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class CategoryNode extends BaseNode {
    private final String description;
    private final String parentCategory;

    public CategoryNode(String id, String name, String description, String parentCategory) {
        super(id, "Category", "skill", name, null, null);
        this.description = description;
        this.parentCategory = parentCategory;
    }

    public String getDescription() { return description; }
    public String getParentCategory() { return parentCategory; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("parentCategory", parentCategory);
        return props;
    }
}
