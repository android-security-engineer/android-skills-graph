package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class SmaliInvokeEdge extends BaseEdge {

    private final String invokeType;
    private final int lineNumber;

    public SmaliInvokeEdge(String sourceId, String targetId, String invokeType, int lineNumber) {
        super(invokeType, sourceId, targetId);
        this.invokeType = invokeType;
        this.lineNumber = lineNumber;
    }

    public String getInvokeType() { return invokeType; }
    public int getLineNumber() { return lineNumber; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("invokeType", invokeType);
        props.put("lineNumber", lineNumber);
        return props;
    }
}
