package com.codegraph.store;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Neo4jClientTest {

    @Test
    void constructorCreatesClient() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        assertNotNull(client);
        assertDoesNotThrow(client::close);
    }

    @Test
    void verifyConnectivityReturnsFalseForInvalidHost() {
        var client = new Neo4jClient("bolt://invalid-host:7687", "neo4j", "wrong");
        assertFalse(client.verifyConnectivity());
        client.close();
    }
}
