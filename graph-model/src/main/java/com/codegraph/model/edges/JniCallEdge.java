package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class JniCallEdge extends BaseEdge {

    private final String jniSymbolName;
    private final String bindingType;

    public JniCallEdge(String sourceId, String targetId, String jniSymbolName, String bindingType) {
        super("JNI_CALL", sourceId, targetId);
        this.jniSymbolName = jniSymbolName;
        this.bindingType = bindingType;
    }

    public String getJniSymbolName() { return jniSymbolName; }
    public String getBindingType() { return bindingType; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("jniSymbolName", jniSymbolName);
        props.put("bindingType", bindingType);
        return props;
    }
}
