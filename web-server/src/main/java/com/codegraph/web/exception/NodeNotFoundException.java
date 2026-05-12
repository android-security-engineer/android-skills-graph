package com.codegraph.web.exception;

public class NodeNotFoundException extends GraphException {
    private final String nodeId;

    public NodeNotFoundException(String nodeId) {
        super("Node not found: " + nodeId, "NODE_NOT_FOUND");
        this.nodeId = nodeId;
    }

    public String getNodeId() {
        return nodeId;
    }
}
