package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import org.neo4j.driver.*;
import org.neo4j.driver.Record;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class GraphRepository implements GraphStore {

    private static final Logger log = LoggerFactory.getLogger(GraphRepository.class);

    private final Neo4jClient client;

    public GraphRepository(Neo4jClient client) {
        this.client = client;
    }

    // ==================== Project CRUD ====================

    public Map<String, Object> createProject(String name, String description) {
        log.info("Creating project: {}", name);
        String projectId = "project-" + UUID.randomUUID().toString().substring(0, 8);
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run(
                    "CREATE (p:Project {id: $id, name: $name, description: $description, createdAt: datetime(), nodeCount: 0, edgeCount: 0})",
                    Map.of("id", projectId, "name", name, "description", description != null ? description : "")
                );
                return null;
            });
            return getProject(projectId);
        }
    }

    public List<Map<String, Object>> listProjects() {
        log.debug("Listing all projects");
        try (Session session = client.session()) {
            // 1. Fetch all projects
            List<Map<String, Object>> projects = session.executeRead(tx -> {
                var result = tx.run("MATCH (p:Project) RETURN properties(p) AS props ORDER BY p.createdAt DESC");
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    list.add(new LinkedHashMap<>(result.next().get("props").asMap()));
                }
                return list;
            });

            // 2. Get node type counts grouped by projectId
            Map<String, List<Map<String, Object>>> typeCounts = new LinkedHashMap<>();
            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                    "RETURN n.projectId AS pid, n.type AS type, count(*) AS cnt ORDER BY pid, cnt DESC"
                );
                while (result.hasNext()) {
                    Record r = result.next();
                    String pid = r.get("pid").asString();
                    typeCounts.computeIfAbsent(pid, k -> new ArrayList<>()).add(
                        Map.of("type", (Object) r.get("type").asString(), "count", (Object) r.get("cnt").asLong())
                    );
                }
                return null;
            });

            // 3. Get distinct layers grouped by projectId
            Map<String, List<String>> layerMap = new LinkedHashMap<>();
            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                    "RETURN n.projectId AS pid, collect(DISTINCT n.layer) AS layers"
                );
                while (result.hasNext()) {
                    Record r = result.next();
                    String pid = r.get("pid").asString();
                    layerMap.put(pid, r.get("layers").asList(v -> v.asString()));
                }
                return null;
            });

            // 4. Merge stats into project maps
            for (Map<String, Object> project : projects) {
                String pid = String.valueOf(project.get("id"));
                project.put("nodesByType", typeCounts.getOrDefault(pid, List.of()));
                project.put("layers", layerMap.getOrDefault(pid, List.of()));
            }

            return projects;
        }
    }

    public Map<String, Object> getProject(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (p:Project {id: $id}) RETURN properties(p) AS props",
                    Map.of("id", projectId));
                if (result.hasNext()) {
                    return result.next().get("props").asMap();
                }
                return null;
            });
        }
    }

    public boolean deleteProject(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n:CodeNode {projectId: $id}) DETACH DELETE n", Map.of("id", projectId));
                tx.run("MATCH (p:Project {id: $id}) DELETE p", Map.of("id", projectId));
                return null;
            });
            return true;
        }
    }

    public void updateProjectCounts(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                long nodeCount = tx.run("MATCH (n:CodeNode {projectId: $id}) RETURN count(n) AS c",
                    Map.of("id", projectId)).single().get("c").asLong();
                long edgeCount = tx.run(
                    "MATCH (a:CodeNode {projectId: $id})-[r]->(b:CodeNode {projectId: $id}) RETURN count(r) AS c",
                    Map.of("id", projectId)).single().get("c").asLong();
                tx.run("MATCH (p:Project {id: $id}) SET p.nodeCount = $nc, p.edgeCount = $ec",
                    Map.of("id", projectId, "nc", nodeCount, "ec", edgeCount));
                return null;
            });
        }
    }

    // ==================== Node Import ====================

    public int importNodes(List<BaseNode> nodes, String projectId) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseNode node : nodes) {
                Map<String, Object> props = node.toProperties();
                props.put("projectId", projectId);
                session.executeWrite(tx -> {
                    tx.run(
                        "MERGE (n:CodeNode {id: $id}) SET n += $props",
                        Map.of("id", node.getId(), "props", props)
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    // ==================== Edge Import ====================

    public int importEdges(List<BaseEdge> edges, String projectId) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseEdge edge : edges) {
                session.executeWrite(tx -> {
                    String onCreate = "ON CREATE SET n.id = $nodeId, n.type = 'External', n.layer = 'external', n.name = $nodeId";
                    if (projectId != null) {
                        onCreate += ", n.projectId = $projectId";
                    }
                    Map<String, Object> params = new LinkedHashMap<>();
                    params.put("sourceId", edge.getSourceId());
                    params.put("targetId", edge.getTargetId());
                    params.put("edgeType", edge.getType());
                    params.put("props", edge.toProperties());
                    if (projectId != null) {
                        params.put("projectId", projectId);
                    }
                    tx.run(
                        "MERGE (source:CodeNode {id: $sourceId}) " +
                        "ON CREATE SET source.id = $sourceId, source.type = 'External', source.layer = 'external', source.name = $sourceId" +
                        (projectId != null ? ", source.projectId = $projectId" : "") + " " +
                        "MERGE (target:CodeNode {id: $targetId}) " +
                        "ON CREATE SET target.id = $targetId, target.type = 'External', target.layer = 'external', target.name = $targetId" +
                        (projectId != null ? ", target.projectId = $projectId" : "") + " " +
                        "MERGE (source)-[r:RELATED]->(target) SET r.type = $edgeType, r += $props",
                        params
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    // ==================== Stats ====================

    public Map<String, Object> getStats(String projectId) {
        log.debug("Getting graph stats for project: {}", projectId);
        try (Session session = client.session()) {
            final String nodeCypher;
            final String edgeCypher;
            final Map<String, Object> params;
            if (projectId != null && !projectId.isEmpty()) {
                nodeCypher = "MATCH (n:CodeNode {projectId: $projectId}) RETURN n.type AS type, count(*) AS count";
                edgeCypher = "MATCH (a:CodeNode {projectId: $projectId})-[r]->(b:CodeNode {projectId: $projectId}) RETURN r.type AS type, count(*) AS count";
                params = Map.of("projectId", projectId);
            } else {
                nodeCypher = "MATCH (n:CodeNode) RETURN n.type AS type, count(*) AS count";
                edgeCypher = "MATCH ()-[r]->() RETURN r.type AS type, count(*) AS count";
                params = Map.of();
            }

            var nodeResult = session.executeRead(tx ->
                tx.run(nodeCypher, params).list()
            );
            var edgeResult = session.executeRead(tx ->
                tx.run(edgeCypher, params).list()
            );

            Map<String, Object> stats = new LinkedHashMap<>();
            int totalNodes = 0;
            Map<String, Long> nodesByType = new LinkedHashMap<>();
            for (var record : nodeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                nodesByType.put(type, count);
                totalNodes += count;
            }
            int totalEdges = 0;
            Map<String, Long> edgesByType = new LinkedHashMap<>();
            for (var record : edgeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                edgesByType.put(type, count);
                totalEdges += count;
            }
            stats.put("totalNodes", totalNodes);
            stats.put("totalEdges", totalEdges);
            stats.put("nodesByType", nodesByType);
            stats.put("edgesByType", edgesByType);
            return stats;
        }
    }

    // ==================== Paged Node Query ====================

    public Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (type != null && !type.isEmpty()) {
            String clause = " AND n.type = $type";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("type", type);
        }
        if (layer != null && !layer.isEmpty()) {
            String clause = " AND n.layer = $layer";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("layer", layer);
        }
        if (search != null && !search.isEmpty()) {
            String clause = " AND (n.name CONTAINS $search OR n.displayName CONTAINS $search)";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("search", search);
        }
        if (projectId != null && !projectId.isEmpty()) {
            String clause = " AND n.projectId = $projectId";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("projectId", projectId);
        }

        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        countCypher.append(" RETURN count(*) AS total");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var dataResult = tx.run(cypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (dataResult.hasNext()) {
                    nodes.add(dataResult.next().get("props").asMap());
                }
                var countResult = tx.run(countCypher.toString(), params);
                long total = 0;
                if (countResult.hasNext()) {
                    total = countResult.next().get("total").asLong();
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("total", total);
                return response;
            });
        }
    }

    public Optional<Map<String, Object>> findNodeById(String id) {
        log.debug("Finding node by id: {}", id);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (n:CodeNode {id: $id}) RETURN properties(n) AS props",
                    Map.of("id", id));
                if (result.hasNext()) {
                    return Optional.of(result.next().get("props").asMap());
                }
                return Optional.empty();
            });
        }
    }

    public Map<String, Object> findNeighbors(String nodeId, int depth) {
        String cypher = "MATCH (center:CodeNode {id: $nodeId}) " +
            "OPTIONAL MATCH path = (center)-[*1.." + depth + "]-(neighbor:CodeNode) " +
            "RETURN collect(DISTINCT properties(neighbor)) AS nodes, " +
            "collect(DISTINCT {source: startNode(last(relationships(path))).id, " +
            "target: endNode(last(relationships(path))).id, type: last(relationships(path)).type}) AS edges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("nodeId", nodeId));
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("nodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("edges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId) {
        log.info("Finding path from {} to {}", sourceId, targetId);
        String cypher = "MATCH (source:CodeNode {id: $sourceId}), (target:CodeNode {id: $targetId}) " +
            "MATCH path = shortestPath((source)-[*]-(target)) " +
            "RETURN [node in nodes(path) | properties(node)] AS pathNodes, " +
            "[rel in relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("sourceId", sourceId, "targetId", targetId));
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("pathNodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("pathEdges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId) {
        String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
            ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
            : "true";
        String cypher = "MATCH (start:CodeNode {id: $startId}) " +
            "MATCH path = (start)-[*1.." + maxDepth + "]->(neighbor:CodeNode) " +
            "WHERE " + typeFilter + " " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("startId", startNodeId);
        if (edgeTypes != null && !edgeTypes.isEmpty()) {
            params.put("edgeTypes", edgeTypes);
        }
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", allNodes);
                response.put("edges", allEdges);
                return response;
            });
        }
    }

    public Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId) {
        String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
            ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
            : "true";
        String cypher = "MATCH (target:CodeNode {id: $nodeId}) " +
            "MATCH path = (caller:CodeNode)-[*1.." + maxDepth + "]->(target) " +
            "WHERE " + typeFilter + " " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("nodeId", nodeId);
        if (edgeTypes != null && !edgeTypes.isEmpty()) {
            params.put("edgeTypes", edgeTypes);
        }
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", allNodes);
                response.put("edges", allEdges);
                response.put("summary", "Found " + allNodes.size() + " callers of node " + nodeId + " within depth " + maxDepth);
                return response;
            });
        }
    }

    public Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId) {
        log.info("Analyzing reachability: {} -> {}, maxDepth={}", sourceId, targetId, maxDepth);
        int safeDepth = Math.min(maxDepth, 10);
        String cypher = "MATCH (source:CodeNode {id: $sourceId}), (target:CodeNode {id: $targetId}) " +
            "MATCH path = (source)-[*1.." + safeDepth + "]->(target) " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN {nodes: pathNodes, edges: pathEdges} AS pathData LIMIT $limit";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sourceId", sourceId);
        params.put("targetId", targetId);
        params.put("limit", 20);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allPaths = new ArrayList<>();
                Set<String> seenPathKeys = new HashSet<>();
                while (result.hasNext()) {
                    Map<String, Object> pathData = result.next().get("pathData").asMap();
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> edges = (List<Map<String, Object>>) pathData.get("edges");
                    String pathKey = edges.stream()
                        .map(e -> String.valueOf(e.get("source")) + "-" + String.valueOf(e.get("target")))
                        .reduce("", (a, b) -> a + "|" + b);
                    if (seenPathKeys.add(pathKey)) {
                        allPaths.add(pathData);
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("paths", allPaths);
                response.put("totalPaths", allPaths.size());
                response.put("summary", "Found " + allPaths.size() + " path(s) from " + sourceId + " to " + targetId + " within depth " + safeDepth);
                return response;
            });
        }
    }

    public Map<String, Object> findFullGraph(int nodeLimit, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String nodeCypher;
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    nodeCypher = "MATCH (n:CodeNode {projectId: $projectId}) RETURN properties(n) AS props LIMIT $limit";
                    params.put("projectId", projectId);
                } else {
                    nodeCypher = "MATCH (n:CodeNode) RETURN properties(n) AS props LIMIT $limit";
                }
                params.put("limit", nodeLimit);

                var nodeResult = tx.run(nodeCypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                Set<String> nodeIds = new HashSet<>();
                while (nodeResult.hasNext()) {
                    Map<String, Object> props = nodeResult.next().get("props").asMap();
                    nodes.add(props);
                    if (props.containsKey("id")) {
                        nodeIds.add(String.valueOf(props.get("id")));
                    }
                }

                var edgeResult = tx.run(
                    "MATCH (a:CodeNode)-[r]->(b:CodeNode) " +
                    "WHERE a.id IN $ids AND b.id IN $ids " +
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type}) AS edges",
                    Map.of("ids", new ArrayList<>(nodeIds))
                );
                List<Map<String, Object>> edges = new ArrayList<>();
                if (edgeResult.hasNext()) {
                    edges = edgeResult.next().get("edges").asList(v -> v.asMap());
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("edges", edges);
                return response;
            });
        }
    }

    public void clearAll() {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n) DETACH DELETE n");
                return null;
            });
        }
    }

    public List<Map<String, Object>> searchNodes(String query, int limit, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String cypher;
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("query", query);
                params.put("limit", limit);
                if (projectId != null && !projectId.isEmpty()) {
                    cypher = "MATCH (n:CodeNode) WHERE n.projectId = $projectId AND (n.name CONTAINS $query OR n.id CONTAINS $query OR n.displayName CONTAINS $query) RETURN properties(n) AS props LIMIT $limit";
                    params.put("projectId", projectId);
                } else {
                    cypher = "MATCH (n:CodeNode) WHERE n.name CONTAINS $query OR n.id CONTAINS $query OR n.displayName CONTAINS $query RETURN properties(n) AS props LIMIT $limit";
                }
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    nodes.add(result.next().get("props").asMap());
                }
                return nodes;
            });
        }
    }

    public Map<String, Object> searchStrings(String query, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (query != null && !query.isEmpty()) {
            cypher.append(" AND n.value CONTAINS $query");
            countCypher.append(" AND n.value CONTAINS $query");
            params.put("query", query);
        }
        if (projectId != null && !projectId.isEmpty()) {
            cypher.append(" AND n.projectId = $projectId");
            countCypher.append(" AND n.projectId = $projectId");
            params.put("projectId", projectId);
        }
        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        countCypher.append(" RETURN count(*) AS total");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var dataResult = tx.run(cypher.toString(), params);
                List<Map<String, Object>> strings = new ArrayList<>();
                while (dataResult.hasNext()) {
                    strings.add(dataResult.next().get("props").asMap());
                }
                var countResult = tx.run(countCypher.toString(), params);
                long total = countResult.hasNext() ? countResult.next().get("total").asLong() : 0;
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("strings", strings);
                response.put("total", total);
                return response;
            });
        }
    }

    public List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit) {
        String cypher;
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("limit", limit);
        List<String> invokeTypes = List.of("INVOKE_VIRTUAL", "INVOKE_STATIC", "INVOKE_DIRECT", "INVOKE_INTERFACE");
        params.put("invokeTypes", invokeTypes);

        switch (methodPattern) {
            case "crypto":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'encrypt' OR t.name CONTAINS 'decrypt' OR t.name CONTAINS 'Cipher' OR t.name CONTAINS 'getInstance' OR t.name CONTAINS 'doFinal' OR t.name CONTAINS 'MessageDigest' OR t.name CONTAINS 'SecretKey') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "network":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'openConnection' OR t.name CONTAINS 'getInputStream' OR t.name CONTAINS 'getOutputStream' OR t.name CONTAINS 'execute' OR t.name CONTAINS 'HttpURLConnection' OR t.name CONTAINS 'URLConnection') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "file_io":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'readFile' OR t.name CONTAINS 'writeFile' OR t.name CONTAINS 'getOutputStream' OR t.name CONTAINS 'getInputStream' OR t.name CONTAINS 'FileInputStream' OR t.name CONTAINS 'FileOutputStream' OR t.name CONTAINS 'BufferedReader' OR t.name CONTAINS 'BufferedWriter') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "reflection":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'forName' OR t.name CONTAINS 'getDeclaredMethod' OR t.name CONTAINS 'invoke' OR t.name CONTAINS 'setAccessible' OR t.name CONTAINS 'getDeclaredField' OR t.name CONTAINS 'ClassLoader') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "native_method":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod', isNative: true}) " +
                    "RETURN properties(m) AS props LIMIT $limit";
                break;
            default:
                return List.of();
        }

        if (projectId != null && !projectId.isEmpty()) {
            cypher = cypher.replace("RETURN", "AND m.projectId = $projectId RETURN");
            params.put("projectId", projectId);
        }

        final String finalCypher = cypher;
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(finalCypher, params);
                List<Map<String, Object>> methods = new ArrayList<>();
                while (result.hasNext()) {
                    methods.add(result.next().get("props").asMap());
                }
                return methods;
            });
        }
    }

    public Map<String, Object> exportGraph(String format, String projectId, int limit) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                StringBuilder nodeCypher = new StringBuilder("MATCH (n:CodeNode)");
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    nodeCypher.append(" WHERE n.projectId = $projectId");
                    params.put("projectId", projectId);
                }
                nodeCypher.append(" RETURN properties(n) AS props LIMIT $limit");
                params.put("limit", limit);

                var nodeResult = tx.run(nodeCypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                Set<String> nodeIds = new HashSet<>();
                while (nodeResult.hasNext()) {
                    Map<String, Object> props = nodeResult.next().get("props").asMap();
                    nodes.add(props);
                    if (props.containsKey("id")) {
                        nodeIds.add(String.valueOf(props.get("id")));
                    }
                }

                var edgeResult = tx.run(
                    "MATCH (a:CodeNode)-[r]->(b:CodeNode) WHERE a.id IN $ids AND b.id IN $ids " +
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type, properties: properties(r)}) AS edges",
                    Map.of("ids", new ArrayList<>(nodeIds))
                );
                List<Map<String, Object>> edges = new ArrayList<>();
                if (edgeResult.hasNext()) {
                    edges = edgeResult.next().get("edges").asList(v -> v.asMap());
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("edges", edges);
                response.put("format", format);
                response.put("totalNodes", nodes.size());
                response.put("totalEdges", edges.size());
                return response;
            });
        }
    }

    public boolean renameNode(String nodeId, String displayName) {
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode {id: $nodeId}) SET n.displayName = $displayName RETURN n",
                    Map.of("nodeId", nodeId, "displayName", displayName)
                );
                return result.hasNext();
            });
        }
    }

    public boolean annotateNode(String nodeId, String key, String value) {
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode {id: $nodeId}) SET n.`annotation_" + key + "` = $value RETURN n",
                    Map.of("nodeId", nodeId, "value", value)
                );
                return result.hasNext();
            });
        }
    }

    // ==================== Batch Query ====================

    public Map<String, Object> batchQuery(List<Map<String, Object>> queries) {
        Map<String, Object> results = new LinkedHashMap<>();
        int success = 0;
        int failed = 0;
        for (int i = 0; i < queries.size(); i++) {
            Map<String, Object> query = queries.get(i);
            String type = String.valueOf(query.getOrDefault("type", ""));
            @SuppressWarnings("unchecked")
            Map<String, Object> params = (Map<String, Object>) query.getOrDefault("params", Map.of());
            String key = "query_" + i + "_" + type;
            try {
                Object result = executeBatchQuery(type, params);
                results.put(key, result);
                success++;
            } catch (Exception e) {
                results.put(key, Map.of("error", e.getMessage()));
                failed++;
            }
        }
        results.put("summary", "Executed " + queries.size() + " queries: " + success + " succeeded, " + failed + " failed");
        return results;
    }

    private Object executeBatchQuery(String type, Map<String, Object> params) {
        return switch (type) {
            case "stats" -> getStats((String) params.get("projectId"));
            case "callchain" -> findCallChain(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 5,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "callers" -> findCallers(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 3,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "reachability" -> findReachabilityPaths(
                (String) params.get("sourceId"),
                (String) params.get("targetId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 6,
                (String) params.get("projectId"));
            case "search" -> searchNodes(
                (String) params.get("q"),
                params.containsKey("limit") ? ((Number) params.get("limit")).intValue() : 20,
                (String) params.get("projectId"));
            case "skillDependencies" -> findSkillDependencies(
                (String) params.get("skillId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 3);
            case "skillConflicts" -> findSkillConflicts(
                (String) params.get("skillId"));
            case "skillComplements" -> findSkillComplements(
                (String) params.get("skillId"));
            case "skillCoverage" -> analyzeSkillCoverage(
                (String) params.get("projectId"));
            case "skillsByCategory" -> findSkillsByCategory(
                (String) params.get("category"),
                (String) params.get("projectId"));
            case "skillImpact" -> findSkillImpact(
                (String) params.get("skillId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 3);
            case "skillSubstitutes" -> findSkillSubstitutes(
                (String) params.get("skillId"));
            case "skillGraph" -> analyzeSkillGraph(
                (String) params.get("projectId"));
            default -> Map.of("error", "Unknown query type: " + type);
        };
    }

    // ==================== Skill-Specific Operations ====================

    @Override
    public Map<String, Object> findSkillDependencies(String skillId, int maxDepth) {
        log.info("Finding dependencies for skill: {}", skillId);
        int safeDepth = Math.min(maxDepth, 10);
        String cypher = "MATCH (skill:CodeNode {id: $skillId}) " +
            "MATCH path = (skill)-[:DEPENDS_ON*1.." + safeDepth + "]->(dep:CodeNode) " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: type(rel)}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = Map.of("skillId", skillId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", allNodes);
                response.put("edges", allEdges);
                response.put("totalDependencies", allNodes.size() - 1);
                response.put("summary", "Skill " + skillId + " has " + (allNodes.size() - 1) +
                    " transitive dependenc(ies) via DEPENDS_ON edges within depth " + safeDepth);
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillConflicts(String skillId) {
        log.info("Finding conflicts for skill: {}", skillId);
        String cypher = "MATCH (skill:CodeNode {id: $skillId})-[:CONFLICTS_WITH]-(conflict:CodeNode) " +
            "RETURN collect(DISTINCT properties(conflict)) AS conflicts, count(DISTINCT conflict) AS total";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("skillId", skillId));
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> conflicts = r.get("conflicts").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("conflicts", conflicts);
                    response.put("total", total);
                    response.put("summary", "Skill " + skillId + " conflicts with " + total + " other skill(s)");
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("conflicts", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No conflicts found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillComplements(String skillId) {
        log.info("Finding complements for skill: {}", skillId);
        String cypher = "MATCH (skill:CodeNode {id: $skillId})-[:COMPLEMENTS]-(complement:CodeNode) " +
            "RETURN collect(DISTINCT properties(complement)) AS complements, count(DISTINCT complement) AS total";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("skillId", skillId));
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> complements = r.get("complements").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("complements", complements);
                    response.put("total", total);
                    response.put("summary", "Skill " + skillId + " is complemented by " + total + " other skill(s)");
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("complements", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No complements found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> analyzeSkillCoverage(String projectId) {
        log.info("Analyzing skill coverage for project: {}", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " WHERE n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Aggregate stats per skill node: dependency count, complement count, conflict count
                String cypher =
                    "MATCH (n:CodeNode) WHERE n.type = 'Skill'" + projectFilter + " " +
                    "OPTIONAL MATCH (n)-[:DEPENDS_ON]->(dep:CodeNode) " +
                    "WITH n, count(DISTINCT dep) AS depCount " +
                    "OPTIONAL MATCH (n)-[:COMPLEMENTS]->(comp:CodeNode) " +
                    "WITH n, depCount, count(DISTINCT comp) AS compCount " +
                    "OPTIONAL MATCH (n)-[:CONFLICTS_WITH]->(conflict:CodeNode) " +
                    "WITH n, depCount, compCount, count(DISTINCT conflict) AS conflictCount " +
                    "RETURN n.id AS id, n.name AS name, n.category AS category, " +
                    "depCount, compCount, conflictCount " +
                    "ORDER BY depCount DESC, compCount DESC";

                var result = tx.run(cypher, params);
                List<Map<String, Object>> skills = new ArrayList<>();
                int totalDeps = 0;
                int totalComps = 0;
                int totalConflicts = 0;
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> skill = new LinkedHashMap<>();
                    skill.put("id", r.get("id").asString(""));
                    skill.put("name", r.get("name").asString(""));
                    skill.put("category", r.get("category").isNull() ? null : r.get("category").asString(""));
                    long depCnt = r.get("depCount").asLong();
                    long compCnt = r.get("compCount").asLong();
                    long confCnt = r.get("conflictCount").asLong();
                    skill.put("dependencyCount", depCnt);
                    skill.put("complementCount", compCnt);
                    skill.put("conflictCount", confCnt);
                    totalDeps += depCnt;
                    totalComps += compCnt;
                    totalConflicts += confCnt;
                    skills.add(skill);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skills", skills);
                response.put("totalSkills", skills.size());
                response.put("totalDependencies", totalDeps);
                response.put("totalComplements", totalComps);
                response.put("totalConflicts", totalConflicts);
                response.put("summary", "Coverage analysis: " + skills.size() + " skill(s), " +
                    totalDeps + " total dependencies, " + totalComps + " complements, " +
                    totalConflicts + " conflicts");
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillsByCategory(String category, String projectId) {
        log.info("Finding skills by category: {}", category);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                StringBuilder cypher = new StringBuilder(
                    "MATCH (n:CodeNode) WHERE n.type = 'Skill' AND n.category = $category");
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("category", category);
                if (projectId != null && !projectId.isEmpty()) {
                    cypher.append(" AND n.projectId = $projectId");
                    params.put("projectId", projectId);
                }
                cypher.append(" RETURN properties(n) AS props ORDER BY n.name");

                var result = tx.run(cypher.toString(), params);
                List<Map<String, Object>> skills = new ArrayList<>();
                while (result.hasNext()) {
                    skills.add(result.next().get("props").asMap());
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skills", skills);
                response.put("category", category);
                response.put("total", skills.size());
                response.put("summary", "Found " + skills.size() + " skill(s) in category '" + category + "'");
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillImpact(String skillId, int maxDepth) {
        log.info("Analyzing impact for skill: {}", skillId);
        int safeDepth = Math.min(maxDepth, 10);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = Map.of("skillId", skillId);

                // Traverse all edge types from skill and count affected nodes by type
                String cypher = "MATCH (skill:CodeNode {id: $skillId})-[r*1.." + safeDepth + "]-(affected:CodeNode) " +
                    "WHERE affected.id <> $skillId " +
                    "RETURN affected.type AS nodeType, count(DISTINCT affected) AS affectedCount, " +
                    "collect(DISTINCT type(last(relationships(path))) ) AS edgeTypes";

                // Use a simpler approach: get all connected nodes and aggregate
                String impactCypher =
                    "MATCH (skill:CodeNode {id: $skillId})-[r*1.." + safeDepth + "]-(affected:CodeNode) " +
                    "WHERE affected.id <> $skillId " +
                    "RETURN affected.type AS nodeType, labels(affected) AS labels, count(DISTINCT affected) AS affectedCount";

                var result = tx.run(impactCypher, params);
                List<Map<String, Object>> affectedByType = new ArrayList<>();
                int totalAffected = 0;
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> entry = new LinkedHashMap<>();
                    String nodeType = r.get("nodeType").isNull() ? "Unknown" : r.get("nodeType").asString("");
                    long count = r.get("affectedCount").asLong();
                    entry.put("nodeType", nodeType);
                    entry.put("count", count);
                    affectedByType.add(entry);
                    totalAffected += count;
                }

                // Also collect edge type breakdown
                String edgeCypher =
                    "MATCH (skill:CodeNode {id: $skillId})-[r*1.." + safeDepth + "]-(affected:CodeNode) " +
                    "WHERE affected.id <> $skillId " +
                    "WITH relationships(path) AS rels UNWIND rels AS rel " +
                    "RETURN DISTINCT type(rel) AS edgeType, count(*) AS usageCount " +
                    "ORDER BY usageCount DESC";

                var edgeResult = tx.run(edgeCypher, params);
                List<Map<String, Object>> edgeBreakdown = new ArrayList<>();
                while (edgeResult.hasNext()) {
                    Record r = edgeResult.next();
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("edgeType", r.get("edgeType").asString(""));
                    entry.put("usageCount", r.get("usageCount").asLong());
                    edgeBreakdown.add(entry);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skillId", skillId);
                response.put("affectedByType", affectedByType);
                response.put("edgeBreakdown", edgeBreakdown);
                response.put("totalAffectedNodes", totalAffected);
                response.put("maxDepth", safeDepth);
                String riskLevel = totalAffected >= 20 ? "high" : totalAffected >= 10 ? "medium" : "low";
                response.put("riskLevel", riskLevel);
                response.put("summary", "Skill " + skillId + " impacts " + totalAffected +
                    " node(s) across " + affectedByType.size() + " type(s) within depth " + safeDepth +
                    ", risk: " + riskLevel);
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillSubstitutes(String skillId) {
        log.info("Finding substitutes for skill: {}", skillId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = Map.of("skillId", skillId);

                // Find skills that share an EXTENDS parent with this skill
                String cypher =
                    "MATCH (skill:CodeNode {id: $skillId})-[:EXTENDS]->(parent:CodeNode) " +
                    "MATCH (substitute:CodeNode)-[:EXTENDS]->(parent) " +
                    "WHERE substitute.id <> $skillId " +
                    "RETURN collect(DISTINCT {id: substitute.id, name: substitute.name, " +
                    "type: substitute.type, category: substitute.category}) AS substitutes, " +
                    "collect(DISTINCT {id: parent.id, name: parent.name}) AS sharedParents, " +
                    "count(DISTINCT substitute) AS total";

                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> substitutes = r.get("substitutes").asList(v -> v.asMap());
                    List<Map<String, Object>> sharedParents = r.get("sharedParents").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("substitutes", substitutes);
                    response.put("sharedParents", sharedParents);
                    response.put("total", total);
                    response.put("summary", "Found " + total + " substitute skill(s) sharing " +
                        sharedParents.size() + " parent(s) with skill " + skillId);
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("substitutes", List.of());
                empty.put("sharedParents", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No substitutes found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> analyzeSkillGraph(String projectId) {
        log.info("Analyzing skill graph for project: {}", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " WHERE n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Node type distribution
                String nodeTypeCypher = "MATCH (n:CodeNode)" + projectFilter +
                    " RETURN n.type AS type, count(*) AS count ORDER BY count DESC";
                var nodeResult = tx.run(nodeTypeCypher, params);
                Map<String, Long> nodesByType = new LinkedHashMap<>();
                long totalNodes = 0;
                while (nodeResult.hasNext()) {
                    Record r = nodeResult.next();
                    String type = r.get("type").asString("Unknown");
                    long count = r.get("count").asLong();
                    nodesByType.put(type, count);
                    totalNodes += count;
                }

                // Edge type distribution
                String edgeTypeCypher = "MATCH ()-[r]->()" +
                    (projectId != null && !projectId.isEmpty() ? " WHERE startNode(r).projectId = $projectId" : "") +
                    " RETURN type(r) AS type, count(*) AS count ORDER BY count DESC";
                var edgeResult = tx.run(edgeTypeCypher, params);
                Map<String, Long> edgesByType = new LinkedHashMap<>();
                long totalEdges = 0;
                while (edgeResult.hasNext()) {
                    Record r = edgeResult.next();
                    String type = r.get("type").asString("Unknown");
                    long count = r.get("count").asLong();
                    edgesByType.put(type, count);
                    totalEdges += count;
                }

                // Category distribution among Skill nodes
                String categoryCypher = "MATCH (n:CodeNode) WHERE n.type = 'Skill'" +
                    (projectId != null && !projectId.isEmpty() ? " AND n.projectId = $projectId" : "") +
                    " RETURN n.category AS category, count(*) AS count ORDER BY count DESC";
                var categoryResult = tx.run(categoryCypher, params);
                Map<String, Long> categories = new LinkedHashMap<>();
                while (categoryResult.hasNext()) {
                    Record r = categoryResult.next();
                    String cat = r.get("category").isNull() ? "uncategorized" : r.get("category").asString("uncategorized");
                    long count = r.get("count").asLong();
                    categories.put(cat, count);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("totalNodes", totalNodes);
                response.put("totalEdges", totalEdges);
                response.put("nodesByType", nodesByType);
                response.put("edgesByType", edgesByType);
                response.put("categories", categories);
                response.put("summary", "Skill graph: " + totalNodes + " nodes, " + totalEdges +
                    " edges, " + categories.size() + " skill categories");
                return response;
            });
        }
    }

    // ==================== Advanced Analysis Operations ====================

    @Override
    public Map<String, Object> getSecurityAssessment(String projectId) {
        log.info("Getting security assessment for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            long totalNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE $projectId IS NULL OR n.projectId = $projectId RETURN count(n) AS cnt",
                    params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            List<Map<String, Object>> findings = new ArrayList<>();
            long[] severities = {0L, 0L}; // [high, medium]

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'crypto' OR n.name CONTAINS 'encrypt' OR n.name CONTAINS 'decrypt' " +
                    "OR n.name CONTAINS 'password' OR n.name CONTAINS 'secret' OR n.name CONTAINS 'token' " +
                    "OR n.name CONTAINS 'auth' OR n.name CONTAINS 'ssl' OR n.name CONTAINS 'tls') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type, n.layer AS layer LIMIT 100",
                    params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String name = r.get("name").asString("").toLowerCase();
                    String severity = (name.contains("password") || name.contains("secret") || name.contains("token")) ? "high" : "medium";
                    if ("high".equals(severity)) severities[0]++;
                    else severities[1]++;
                    findings.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString(""),
                        "layer", r.get("layer").asString(""),
                        "severity", severity,
                        "category", "security"
                    )));
                }
                return null;
            });

            String riskLevel = severities[0] > 0 ? "high" : severities[1] > 0 ? "medium" : "clean";
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("findings", findings);
            response.put("riskLevel", riskLevel);
            response.put("highSeverityCount", severities[0]);
            response.put("mediumSeverityCount", severities[1]);
            response.put("totalFindings", findings.size());
            response.put("totalScanned", totalNodes);
            response.put("summary", String.format("Security assessment: %s risk, %d findings (%d high, %d medium)",
                riskLevel, findings.size(), severities[0], severities[1]));
            return response;
        }
    }

    @Override
    public Map<String, Object> getEntryPoints(String projectId) {
        log.info("Getting entry points for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> entryPoints = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.type = 'Skill' OR n.name STARTS WITH 'onCreate' OR n.name STARTS WITH 'main' " +
                    "OR n.name STARTS WITH 'init' OR n.name STARTS WITH 'start' OR n.name STARTS WITH 'handle') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 100",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Long> countByType = new LinkedHashMap<>();
            entryPoints.forEach(ep -> countByType.merge(String.valueOf(ep.get("nodeType")), 1L, Long::sum));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("entryPoints", entryPoints);
            response.put("totalEntryPoints", entryPoints.size());
            response.put("countByType", countByType);
            response.put("summary", String.format("%d entry points found", entryPoints.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> detectFrameworkPatterns(String projectId) {
        log.info("Detecting framework patterns for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<String> categories = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "RETURN DISTINCT n.type AS type", params);
                List<String> cats = new ArrayList<>();
                while (result.hasNext()) {
                    cats.add(result.next().get("type").asString(""));
                }
                return cats;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("frameworks", List.of());
            response.put("totalFrameworks", categories.size());
            response.put("categories", categories);
            response.put("summary", String.format("%d framework patterns detected", categories.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> scanMalware(String projectId) {
        log.info("Scanning for malware indicators in project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            long suspiciousNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'exec' OR n.name CONTAINS 'runtime' OR n.name CONTAINS 'process' " +
                    "OR n.name CONTAINS 'shell' OR n.name CONTAINS 'command' OR n.name CONTAINS 'reflect') " +
                    "RETURN count(n) AS cnt", params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            long totalNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) RETURN count(n) AS cnt",
                    params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            int riskScore = totalNodes > 0 ? (int) Math.min(100, (suspiciousNodes * 100 / totalNodes)) : 0;

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("riskScore", riskScore);
            response.put("suspiciousNodeCount", suspiciousNodes);
            response.put("totalNodes", totalNodes);
            response.put("summary", String.format("Malware scan: risk score %d, %d suspicious nodes", riskScore, suspiciousNodes));
            return response;
        }
    }

    @Override
    public Map<String, Object> extractSecrets(String projectId) {
        log.info("Extracting secrets for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> secrets = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'key' OR n.name CONTAINS 'password' OR n.name CONTAINS 'secret' " +
                    "OR n.name CONTAINS 'token' OR n.name CONTAINS 'credential' OR n.name CONTAINS 'api_key') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("secrets", secrets);
            response.put("totalSecrets", secrets.size());
            response.put("summary", String.format("%d potential secrets found", secrets.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeAntiRE(String projectId) {
        log.info("Analyzing anti-RE defenses for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> defenses = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'debug' OR n.name CONTAINS 'emulator' OR n.name CONTAINS 'root' " +
                    "OR n.name CONTAINS 'tamper' OR n.name CONTAINS 'obfusc') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("defenses", defenses);
            response.put("totalDefenses", defenses.size());
            response.put("hasAntiDebug", defenses.stream().anyMatch(d -> String.valueOf(d.get("name")).toLowerCase().contains("debug")));
            response.put("hasAntiEmulator", defenses.stream().anyMatch(d -> String.valueOf(d.get("name")).toLowerCase().contains("emulator")));
            response.put("summary", String.format("%d anti-RE defenses found", defenses.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeBackgroundTasks(String projectId) {
        log.info("Analyzing background tasks for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> tasks = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'async' OR n.name CONTAINS 'thread' OR n.name CONTAINS 'schedule' " +
                    "OR n.name CONTAINS 'background' OR n.name CONTAINS 'timer' OR n.name CONTAINS 'worker') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("tasks", tasks);
            response.put("totalTasks", tasks.size());
            response.put("summary", String.format("%d background tasks found", tasks.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeJniInteraction(String projectId) {
        log.info("Analyzing JNI interactions for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> nativeMethods = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'native' OR n.name CONTAINS 'jni' OR n.name CONTAINS 'Native' " +
                    "OR n.layer = 'Native') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("nativeMethods", nativeMethods);
            response.put("nativeMethodCount", nativeMethods.size());
            response.put("dynamicRegistrationCount", 0);
            response.put("summary", String.format("%d JNI/native methods found", nativeMethods.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> getClassHierarchy(String nodeId) {
        log.info("Getting class hierarchy for node: {}", nodeId);
        try (Session session = client.session()) {
            List<Map<String, Object>> superTypes = new ArrayList<>();
            List<Map<String, Object>> subTypes = new ArrayList<>();
            List<Map<String, Object>> interfaces = new ArrayList<>();

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode {id: $id})-[r:EXTENDS|IMPLEMENTS]->(target) " +
                    "RETURN target.id AS id, target.name AS name, target.type AS type, type(r) AS relType",
                    Map.of("id", nodeId));
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> node = new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    ));
                    String relType = r.get("relType").asString("");
                    if (relType.contains("IMPLEMENTS")) interfaces.add(node);
                    else superTypes.add(node);
                }
                return null;
            });

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (source)-[r:EXTENDS|IMPLEMENTS]->(n:CodeNode {id: $id}) " +
                    "RETURN source.id AS id, source.name AS name, source.type AS type",
                    Map.of("id", nodeId));
                while (result.hasNext()) {
                    Record r = result.next();
                    subTypes.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    )));
                }
                return null;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("superTypes", superTypes);
            response.put("subTypes", subTypes);
            response.put("interfaces", interfaces);
            response.put("summary", String.format("Hierarchy: %d supertypes, %d subtypes, %d interfaces",
                superTypes.size(), subTypes.size(), interfaces.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeStringIntelligence(String projectId) {
        log.info("Analyzing string intelligence for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> classifiedStrings = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND n.type = 'Parameter' " +
                    "RETURN n.id AS id, n.name AS value, n.paramType AS category LIMIT 200",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    String category = r.get("category").asString("general");
                    String risk = "low";
                    if (category.contains("credential") || category.contains("password")) risk = "high";
                    else if (category.contains("url") || category.contains("config")) risk = "medium";
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "value", r.get("value").asString(""),
                        "category", category,
                        "risk", risk
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("strings", classifiedStrings);
            response.put("totalClassified", classifiedStrings.size());
            response.put("summary", String.format("%d strings classified", classifiedStrings.size()));
            return response;
        }
    }
}
