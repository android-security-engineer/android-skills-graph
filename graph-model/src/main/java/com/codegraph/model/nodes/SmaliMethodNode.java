package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliMethodNode extends BaseNode {

    private final String classDescriptor;
    private final String signature;
    private final String returnType;
    private final List<String> parameterTypes;
    private final List<String> accessFlags;
    private final boolean isNative;
    private final boolean isAbstract;

    public SmaliMethodNode(String classDescriptor, String methodName,
                           String returnType, List<String> parameterTypes,
                           List<String> accessFlags, String signature) {
        super("SmaliMethod:smali:" + classDescriptor + "->" + methodName + signature,
              "SmaliMethod", "smali", methodName, null, null);
        this.classDescriptor = classDescriptor;
        this.signature = signature;
        this.returnType = returnType;
        this.parameterTypes = parameterTypes != null ? parameterTypes : List.of();
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
        this.isNative = accessFlags != null && accessFlags.contains("native");
        this.isAbstract = accessFlags != null && accessFlags.contains("abstract");
    }

    public String getClassDescriptor() { return classDescriptor; }
    public String getSignature() { return signature; }
    public String getReturnType() { return returnType; }
    public List<String> getParameterTypes() { return parameterTypes; }
    public List<String> getAccessFlags() { return accessFlags; }
    public boolean isNative() { return isNative; }
    public boolean isAbstract() { return isAbstract; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("classDescriptor", classDescriptor);
        props.put("signature", signature);
        props.put("returnType", returnType);
        props.put("accessFlags", String.join(",", accessFlags));
        props.put("isNative", isNative);
        props.put("isAbstract", isAbstract);
        return props;
    }
}
