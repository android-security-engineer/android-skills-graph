package com.codegraph.model;

import java.util.Map;

public abstract class BaseNode {

    private final String id;
    private final String type;
    private final String layer;
    private final String name;
    private final String originalName;
    private final String filePath;

    protected BaseNode(String id, String type, String layer, String name, String originalName, String filePath) {
        this.id = id;
        this.type = type;
        this.layer = layer;
        this.name = name;
        this.originalName = originalName;
        this.filePath = filePath;
    }

    public String getId() { return id; }
    public String getType() { return type; }
    public String getLayer() { return layer; }
    public String getName() { return name; }
    public String getOriginalName() { return originalName; }
    public String getFilePath() { return filePath; }

    public abstract Map<String, Object> toProperties();
}
