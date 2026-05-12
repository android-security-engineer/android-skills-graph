package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliClassNode extends BaseNode {

    private final String descriptor;
    private final String superDescriptor;
    private final List<String> interfaceDescriptors;
    private final List<String> accessFlags;

    public SmaliClassNode(String descriptor, String superDescriptor,
                          List<String> interfaceDescriptors, List<String> accessFlags) {
        super("SmaliClass:smali:" + descriptor, "SmaliClass", "smali",
              extractClassName(descriptor), null, null);
        this.descriptor = descriptor;
        this.superDescriptor = superDescriptor;
        this.interfaceDescriptors = interfaceDescriptors != null ? interfaceDescriptors : List.of();
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
    }

    private static String extractClassName(String descriptor) {
        if (descriptor == null) return "";
        String inner = descriptor.substring(1, descriptor.endsWith(";") ? descriptor.length() - 1 : descriptor.length());
        String[] parts = inner.split("/");
        return parts[parts.length - 1];
    }

    public String getDescriptor() { return descriptor; }
    public String getSuperDescriptor() { return superDescriptor; }
    public List<String> getInterfaceDescriptors() { return interfaceDescriptors; }
    public List<String> getAccessFlags() { return accessFlags; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("descriptor", descriptor);
        if (superDescriptor != null) props.put("superDescriptor", superDescriptor);
        props.put("accessFlags", String.join(",", accessFlags));
        return props;
    }
}
