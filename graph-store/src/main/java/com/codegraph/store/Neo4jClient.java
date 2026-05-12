package com.codegraph.store;

import org.neo4j.driver.*;
import java.util.concurrent.TimeUnit;

public class Neo4jClient implements AutoCloseable {

    private final Driver driver;
    private final String database;

    public Neo4jClient(String uri, String username, String password) {
        this(uri, username, password, "neo4j");
    }

    public Neo4jClient(String uri, String username, String password, String database) {
        this.driver = GraphDatabase.driver(uri, AuthTokens.basic(username, password),
            Config.builder()
                .withConnectionTimeout(3, TimeUnit.SECONDS)
                .withMaxTransactionRetryTime(3, TimeUnit.SECONDS)
                .build());
        this.database = database;
    }

    public Session session() {
        return driver.session(SessionConfig.forDatabase(database));
    }

    public boolean verifyConnectivity() {
        try {
            driver.verifyConnectivity();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void close() {
        driver.close();
    }
}
