package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class NativeFunctionNode extends BaseNode {

    private final String address;
    private final String soFilePath;
    private final boolean isExported;
    private final String architecture;

    public NativeFunctionNode(String name, String address, String soFilePath,
                              boolean isExported, String architecture) {
        super("NativeFunction:native:" + soFilePath + "!" + name + "@" + address,
              "NativeFunction", "native", name, null, soFilePath);
        this.address = address;
        this.soFilePath = soFilePath;
        this.isExported = isExported;
        this.architecture = architecture;
    }

    public String getAddress() { return address; }
    public String getSoFilePath() { return soFilePath; }
    public boolean isExported() { return isExported; }
    public String getArchitecture() { return architecture; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("address", address);
        props.put("isExported", isExported);
        props.put("architecture", architecture);
        return props;
    }
}
