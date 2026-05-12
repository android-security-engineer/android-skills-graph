package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.List;
import java.util.Map;

public class SkillNode extends BaseNode {
    private final String description;
    private final String category;
    private final String version;
    private final List<String> parameters;
    private final List<String> capabilities;
    private final String triggerPattern;
    private final String author;

    public SkillNode(String id, String name, String description, String category,
                     String version, List<String> parameters, List<String> capabilities,
                     String triggerPattern, String author) {
        super(id, "Skill", "skill", name, null, null);
        this.description = description;
        this.category = category;
        this.version = version;
        this.parameters = parameters;
        this.capabilities = capabilities;
        this.triggerPattern = triggerPattern;
        this.author = author;
    }

    public String getDescription() { return description; }
    public String getCategory() { return category; }
    public String getVersion() { return version; }
    public List<String> getParameters() { return parameters; }
    public List<String> getCapabilities() { return capabilities; }
    public String getTriggerPattern() { return triggerPattern; }
    public String getAuthor() { return author; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("category", category);
        props.put("version", version);
        props.put("parameters", parameters);
        props.put("capabilities", capabilities);
        props.put("triggerPattern", triggerPattern);
        props.put("author", author);
        return props;
    }
}
