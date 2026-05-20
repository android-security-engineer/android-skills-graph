package com.codegraph.store;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Neo4jClientTest {

    @Test
    void constructor_withDefaultDb_createsClient() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        assertNotNull(client);
        assertDoesNotThrow(client::close);
    }

    @Test
    void constructor_withCustomDb_createsClient() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test", "customdb");
        assertNotNull(client);
        assertDoesNotThrow(client::close);
    }

    @Test
    void verifyConnectivity_invalidHost_returnsFalse() {
        var client = new Neo4jClient("bolt://invalid-host:7687", "neo4j", "wrong");
        assertFalse(client.verifyConnectivity());
        client.close();
    }

    @Test
    void session_returnsNonNullSession() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        var session = client.session();
        assertNotNull(session);
        assertDoesNotThrow(session::close);
        client.close();
    }

    @Test
    void close_doesNotThrowWhenCalledOnce() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        assertDoesNotThrow(client::close);
    }

    @Test
    void close_doesNotThrowWhenCalledMultipleTimes() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        assertDoesNotThrow(client::close);
        assertDoesNotThrow(client::close);
    }
}
