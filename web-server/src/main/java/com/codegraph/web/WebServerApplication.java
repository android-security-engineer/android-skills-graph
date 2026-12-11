package com.codegraph.web;

import com.codegraph.store.GraphRepository;
import com.codegraph.store.Neo4jClient;
import com.skillsgraph.importer.SkillImporter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(basePackages = "com.codegraph.web.repository")
public class WebServerApplication {

    @Value("${neo4j.uri:bolt://localhost:7687}")
    private String neo4jUri;

    @Value("${neo4j.user:neo4j}")
    private String neo4jUser;

    @Value("${neo4j.password:codegraph123}")
    private String neo4jPassword;

    public static void main(String[] args) {
        SpringApplication.run(WebServerApplication.class, args);
    }

    @Bean
    public Neo4jClient neo4jClient() {
        return new Neo4jClient(neo4jUri, neo4jUser, neo4jPassword);
    }

    @Bean
    public GraphRepository graphRepository(Neo4jClient client) {
        return new GraphRepository(client);
    }

    // SkillImporter lives in the com.skillsgraph.importer package, which is outside
    // this application's component-scan root (com.codegraph.web), so register it explicitly.
    @Bean
    public SkillImporter skillImporter() {
        return new SkillImporter();
    }
}
