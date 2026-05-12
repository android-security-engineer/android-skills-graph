package com.codegraph.web.exception;

public class DatabaseUnavailableException extends GraphException {
    public DatabaseUnavailableException(Throwable cause) {
        super("Database unavailable: " + cause.getMessage(), cause);
    }
}
