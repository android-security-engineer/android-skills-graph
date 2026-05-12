package com.codegraph.web.exception;

public class GraphException extends RuntimeException {
    private final String errorCode;

    public GraphException(String message) {
        super(message);
        this.errorCode = "GRAPH_ERROR";
    }

    public GraphException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public GraphException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = "GRAPH_ERROR";
    }

    public String getErrorCode() {
        return errorCode;
    }
}
