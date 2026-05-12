package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class NativeExportNode extends BaseNode {

    private final String symbolName;
    private final String address;
    private final String soFilePath;

    public NativeExportNode(String symbolName, String address, String soFilePath) {
        super("NativeExport:native:" + soFilePath + "!" + symbolName,
              "NativeExport", "native", symbolName, null, soFilePath);
        this.symbolName = symbolName;
        this.address = address;
        this.soFilePath = soFilePath;
    }

    public String getSymbolName() { return symbolName; }
    public String getAddress() { return address; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("symbolName", symbolName);
        props.put("address", address);
        return props;
    }
}
