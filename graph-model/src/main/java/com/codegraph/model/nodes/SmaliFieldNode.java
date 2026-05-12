package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliFieldNode extends BaseNode {

    private final String classDescriptor;
    private final String fieldType;
    private final List<String> accessFlags;
    private final String initialValue;

    public SmaliFieldNode(String classDescriptor, String fieldName,
                          String fieldType, List<String> accessFlags, String initialValue) {
        super("SmaliField:smali:" + classDescriptor + "->" + fieldName + ":" + fieldType,
              "SmaliField", "smali", fieldName, null, null);
        this.classDescriptor = classDescriptor;
        this.fieldType = fieldType;
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
        this.initialValue = initialValue;
    }

    public String getClassDescriptor() { return classDescriptor; }
    public String getFieldType() { return fieldType; }
    public List<String> getAccessFlags() { return accessFlags; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("classDescriptor", classDescriptor);
        props.put("fieldType", fieldType);
        props.put("accessFlags", String.join(",", accessFlags));
        return props;
    }
}
