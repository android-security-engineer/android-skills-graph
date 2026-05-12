package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class StringRefEdge extends BaseEdge {

    private final int codeOffset;

    public StringRefEdge(String sourceId, String targetId, int codeOffset) {
        super("USES_STRING", sourceId, targetId);
        this.codeOffset = codeOffset;
    }

    public int getCodeOffset() { return codeOffset; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("codeOffset", codeOffset);
        return props;
    }
}
