package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class StringConstNode extends BaseNode {

    private final String value;
    private final String usedInMethod;

    public StringConstNode(String value, String usedInMethod) {
        super("StringConst:smali:" + value.hashCode() + ":" + usedInMethod,
              "StringConst", "smali", truncate(value, 80), null, null);
        this.value = value;
        this.usedInMethod = usedInMethod;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    public String getValue() { return value; }
    public String getUsedInMethod() { return usedInMethod; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("value", value);
        props.put("usedInMethod", usedInMethod);
        return props;
    }
}
