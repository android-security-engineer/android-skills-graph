package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class ActivityNode extends BaseNode {

    private final boolean isLauncher;
    private final String smaliClassFqn;
    private final List<String> intentActions;

    public ActivityNode(String name, String fullName, boolean isLauncher, List<String> intentActions) {
        super("Activity:apk:" + fullName, "Activity", "apk", name, null, null);
        this.isLauncher = isLauncher;
        this.smaliClassFqn = "L" + fullName.replace('.', '/') + ";";
        this.intentActions = intentActions != null ? intentActions : List.of();
    }

    public boolean isLauncher() { return isLauncher; }
    public String getSmaliClassFqn() { return smaliClassFqn; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("isLauncher", isLauncher);
        props.put("smaliClassFqn", smaliClassFqn);
        return props;
    }
}
