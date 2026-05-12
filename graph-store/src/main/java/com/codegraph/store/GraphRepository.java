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

    public Map<String, Object> createProject(String name, String apkName) {
        log.info("Creating project: {}", name);
        String projectId = "project-" + UUID.randomUUID().toString().substring(0, 8);
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run(
                    "CREATE (p:Project {id: $id, name: $name, apkName: $apkName, createdAt: datetime(), nodeCount: 0, edgeCount: 0})",
                    Map.of("id", projectId, "name", name, "apkName", apkName != null ? apkName : "")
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

    public Map<String, Object> findStringBackrefs(String value, String projectId) {
        StringBuilder cypher = new StringBuilder(
            "MATCH (s:CodeNode {type: 'StringConst'})-[r]-(m:CodeNode {type: 'SmaliMethod'}) " +
            "WHERE s.value CONTAINS $value"
        );
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("value", value);
        if (projectId != null && !projectId.isEmpty()) {
            cypher.append(" AND m.projectId = $projectId");
            params.put("projectId", projectId);
        }
        cypher.append(" RETURN collect(DISTINCT properties(m)) AS methods, count(DISTINCT m) AS total");
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher.toString(), params);
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> methods = r.get("methods").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("methods", methods);
                    response.put("total", total);
                    response.put("summary", "String \"" + value + "\" is referenced by " + total + " method(s)");
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("methods", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No references found for string \"" + value + "\"");
                return empty;
            });
        }
    }

    public Map<String, Object> findNodeScope(String nodeId, String projectId) {
        try (Session session = client.session()) {
            // 1. Get the node itself
            Map<String, Object> node = session.executeRead(tx -> {
                var result = tx.run("MATCH (n:CodeNode {id: $id}) RETURN properties(n) AS props",
                    Map.of("id", nodeId));
                if (result.hasNext()) {
                    return result.next().get("props").asMap();
                }
                return null;
            });
            if (node == null) {
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("summary", "Node not found: " + nodeId);
                return empty;
            }

            String nodeType = String.valueOf(node.getOrDefault("type", "Unknown"));
            Map<String, Object> scope = new LinkedHashMap<>();
            scope.put("node", node);

            // 2. Outgoing relationships
            String outCypher = "MATCH (n:CodeNode {id: $id})-[r]->(target:CodeNode) " +
                "RETURN collect(DISTINCT {edgeType: r.type, targetId: target.id, targetType: target.type, targetName: target.name}) AS outgoing";
            List<Map<String, Object>> outgoing = session.executeRead(tx -> {
                var result = tx.run(outCypher, Map.of("id", nodeId));
                if (result.hasNext()) {
                    return result.next().get("outgoing").asList(v -> v.asMap());
                }
                return List.of();
            });
            scope.put("outgoingCalls", outgoing);

            // 3. Incoming relationships
            String inCypher = "MATCH (source:CodeNode)-[r]->(n:CodeNode {id: $id}) " +
                "RETURN collect(DISTINCT {edgeType: r.type, sourceId: source.id, sourceType: source.type, sourceName: source.name}) AS incoming";
            List<Map<String, Object>> incoming = session.executeRead(tx -> {
                var result = tx.run(inCypher, Map.of("id", nodeId));
                if (result.hasNext()) {
                    return result.next().get("incoming").asList(v -> v.asMap());
                }
                return List.of();
            });
            scope.put("incomingCalls", incoming);

            // 4. If it's a class, get contained members
            if ("SmaliClass".equals(nodeType)) {
                String membersCypher = "MATCH (n:CodeNode {id: $id})<-[:CONTAINS]-(member:CodeNode) " +
                    "RETURN collect(DISTINCT {id: member.id, type: member.type, name: member.name}) AS members";
                List<Map<String, Object>> members = session.executeRead(tx -> {
                    var result = tx.run(membersCypher, Map.of("id", nodeId));
                    if (result.hasNext()) {
                        return result.next().get("members").asList(v -> v.asMap());
                    }
                    return List.of();
                });
                scope.put("members", members);
            }

            // 5. Build summary
            String nodeName = String.valueOf(node.getOrDefault("name", nodeId));
            StringBuilder summary = new StringBuilder();
            summary.append(nodeType).append(" ").append(nodeName);
            summary.append(" has ").append(outgoing.size()).append(" outgoing and ").append(incoming.size()).append(" incoming connections");
            if (scope.containsKey("members")) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> members = (List<Map<String, Object>>) scope.get("members");
                summary.append(", contains ").append(members.size()).append(" members");
            }
            scope.put("summary", summary.toString());

            return scope;
        }
    }

    public Map<String, Object> analyzePermissions(List<String> nodeIds, String projectId) {
        String cypher = "MATCH (n:CodeNode) WHERE n.id IN $ids " +
            "RETURN collect(DISTINCT properties(n)) AS nodes";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("ids", nodeIds);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                if (result.hasNext()) {
                    nodes = result.next().get("nodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> findings = AndroidPermissionMapping.analyze(nodes);
                Set<String> uniquePerms = AndroidPermissionMapping.collectUniquePermissions(findings);
                String riskLevel = uniquePerms.size() >= 5 ? "high" : uniquePerms.size() >= 2 ? "medium" : "low";

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("findings", findings);
                response.put("uniquePermissions", new ArrayList<>(uniquePerms));
                response.put("totalPermissions", uniquePerms.size());
                response.put("riskLevel", riskLevel);
                response.put("summary", "Found " + findings.size() + " permission-sensitive nodes requiring " + uniquePerms.size() + " unique Android permission(s)");
                return response;
            });
        }
    }

    public Map<String, Object> analyzeChainSemantics(String startNodeId, int maxDepth, String projectId) {
        String cypher = "MATCH (start:CodeNode {id: $startId}) " +
            "MATCH path = (start)-[*1.." + Math.min(maxDepth, 10) + "]->(neighbor:CodeNode) " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes " +
            "UNWIND pathNodes AS pn " +
            "RETURN collect(DISTINCT pn) AS allNodes";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("startId", startNodeId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                if (result.hasNext()) {
                    allNodes = result.next().get("allNodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> labeledChain = SemanticAnalyzer.labelNodes(allNodes);
                Set<String> tags = SemanticAnalyzer.collectTags(labeledChain);
                String riskLevel = SemanticAnalyzer.assessRisk(labeledChain);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("chain", labeledChain);
                response.put("tags", new ArrayList<>(tags));
                response.put("riskLevel", riskLevel);
                response.put("totalNodes", labeledChain.size());
                response.put("summary", "Call chain from " + startNodeId + " contains " + labeledChain.size() +
                    " nodes, tagged: " + String.join(", ", tags) + ", risk: " + riskLevel);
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

    public Map<String, Object> findEntryPoints(String projectId) {
        String cypher =
            "MATCH (manifest:CodeNode) WHERE manifest.type = 'AndroidManifestNode' " +
            (projectId != null ? "AND manifest.projectId = $projectId " : "") +
            "MATCH (manifest)-[:DECLARES]->(component:CodeNode) " +
            "OPTIONAL MATCH (component)-[*1..3]->(callee:CodeNode) " +
            "WITH component, collect(DISTINCT {id: callee.id, name: callee.name, type: callee.type}) AS reachable " +
            "RETURN component.id AS id, component.name AS name, component.type AS type, " +
            "component.displayName AS displayName, component.isLauncher AS isLauncher, " +
            "component.actions AS actions, size(reachable) AS reachableCount, reachable " +
            "ORDER BY component.type, component.name";

        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> entryPoints = new ArrayList<>();
                Map<String, Integer> countByType = new LinkedHashMap<>();
                Set<String> launcherIds = new HashSet<>();

                while (result.hasNext()) {
                    var record = result.next();
                    Map<String, Object> ep = new LinkedHashMap<>();
                    ep.put("id", record.get("id").asString(""));
                    ep.put("name", record.get("name").asString(""));
                    ep.put("type", record.get("type").asString(""));
                    ep.put("displayName", record.get("displayName").isNull() ? null : record.get("displayName").asString(""));
                    boolean isLauncher = !record.get("isLauncher").isNull() && record.get("isLauncher").asBoolean();
                    ep.put("isLauncher", isLauncher);
                    if (isLauncher) launcherIds.add(record.get("id").asString(""));

                    List<Object> actions = record.get("actions").isNull()
                        ? List.of()
                        : record.get("actions").asList(v -> v.asString());
                    ep.put("actions", actions);

                    int reachableCount = record.get("reachableCount").asInt(0);
                    ep.put("reachableCount", reachableCount);

                    List<Map<String, Object>> reachable = record.get("reachable").isNull()
                        ? List.of()
                        : record.get("reachable").asList(v -> {
                            Map<String, Object> m = new LinkedHashMap<>();
                            org.neo4j.driver.Value vv = (org.neo4j.driver.Value) v;
                            m.put("id", vv.get("id").asString(""));
                            m.put("name", vv.get("name").asString(""));
                            m.put("type", vv.get("type").asString(""));
                            return m;
                        });
                    ep.put("reachable", reachable);

                    entryPoints.add(ep);
                    String t = record.get("type").asString("unknown");
                    countByType.merge(t, 1, Integer::sum);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("entryPoints", entryPoints);
                response.put("totalEntryPoints", entryPoints.size());
                response.put("launcherCount", launcherIds.size());
                response.put("countByType", countByType);
                response.put("summary", "Found " + entryPoints.size() + " entry point(s): " +
                    countByType.entrySet().stream().map(e -> e.getValue() + " " + e.getKey()).reduce((a, b) -> a + ", " + b).orElse("none") +
                    ", " + launcherIds.size() + " launcher activity(s)");
                return response;
            });
        }
    }

    public Map<String, Object> assessSecurity(String projectId) {
        log.info("Running security assessment for project: {}", projectId);
        String cypher = "MATCH (n:CodeNode) WHERE n.type IN ['SmaliMethod', 'SmaliClass', 'StringConst'] " +
            (projectId != null ? "AND n.projectId = $projectId " : "") +
            "RETURN collect(DISTINCT properties(n)) AS nodes";
        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                if (result.hasNext()) {
                    nodes = result.next().get("nodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> findings = SecurityAnalyzer.analyze(nodes);
                Map<String, Object> riskAssessment = SecurityAnalyzer.assessRisk(findings);
                Set<String> categories = SecurityAnalyzer.collectCategories(findings);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("findings", findings);
                response.put("riskLevel", riskAssessment.get("riskLevel"));
                response.put("highSeverityCount", riskAssessment.get("highSeverityCount"));
                response.put("mediumSeverityCount", riskAssessment.get("mediumSeverityCount"));
                response.put("totalFindings", findings.size());
                response.put("categories", new ArrayList<>(categories));
                response.put("totalScanned", nodes.size());
                response.put("summary", "Security assessment: " + riskAssessment.get("riskLevel") +
                    " risk, " + findings.size() + " finding(s) across " + categories.size() +
                    " categories from " + nodes.size() + " scanned nodes");
                return response;
            });
        }
    }

    public Map<String, Object> detectFrameworkPatterns(String projectId) {
        String cypher = "MATCH (n:CodeNode) WHERE n.type IN ['SmaliMethod', 'SmaliClass'] " +
            (projectId != null ? "AND n.projectId = $projectId " : "") +
            "RETURN collect(DISTINCT properties(n)) AS nodes";
        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                if (result.hasNext()) {
                    nodes = result.next().get("nodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> frameworks = PatternKnowledgeBase.detectFrameworks(nodes);
                Map<String, Object> antiAnalysis = PatternKnowledgeBase.getAntiAnalysisTechniques(frameworks);
                Set<String> categories = PatternKnowledgeBase.collectCategories(frameworks);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("frameworks", frameworks);
                response.put("totalFrameworks", frameworks.size());
                response.put("categories", new ArrayList<>(categories));
                response.put("antiAnalysis", antiAnalysis);
                response.put("summary", "Detected " + frameworks.size() + " framework(s) in " +
                    categories.size() + " categories, anti-analysis protection: " +
                    antiAnalysis.get("protectionLevel"));
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> traceDataFlow(String sourceNodeId, String fieldName, int maxDepth, String projectId) {
        try (Session session = client.session()) {
            List<Map<String, Object>> flows = session.executeRead(tx -> {
                String projectFilter = projectId != null ? " AND source.projectId = $projectId" : "";
                String cypher = """
                    MATCH path = (source:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(target:CodeNode)
                    WHERE source.name CONTAINS $fieldName%s
                    WITH path, source, target, relationships(path) AS rels
                    LIMIT 50
                    RETURN source.name AS sourceName, source.type AS sourceType, source.id AS sourceId,
                           target.name AS targetName, target.type AS targetType, target.id AS targetId,
                           [r IN rels | type(r)] AS edgeTypes,
                           length(path) AS pathLength,
                           [n IN nodes(path) | {id: n.id, name: n.name, type: n.type}] AS chain
                    ORDER BY pathLength ASC
                    """.formatted(maxDepth, projectFilter);

                var result = tx.run(cypher, Map.of(
                    "fieldName", fieldName,
                    "projectId", projectId != null ? projectId : ""
                ));

                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> flow = new LinkedHashMap<>();
                    flow.put("sourceName", record.get("sourceName").asString(""));
                    flow.put("sourceType", record.get("sourceType").asString(""));
                    flow.put("sourceId", record.get("sourceId").asString(""));
                    flow.put("targetName", record.get("targetName").asString(""));
                    flow.put("targetType", record.get("targetType").asString(""));
                    flow.put("targetId", record.get("targetId").asString(""));
                    flow.put("edgeTypes", record.get("edgeTypes").asList());
                    flow.put("pathLength", record.get("pathLength").asInt());
                    flow.put("chain", record.get("chain").asList());
                    list.add(flow);
                }
                return list;
            });

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("flows", flows);
            data.put("totalFlows", flows.size());
            data.put("fieldName", fieldName);
            data.put("maxDepth", maxDepth);

            Set<String> uniqueTargets = new HashSet<>();
            for (Map<String, Object> f : flows) {
                uniqueTargets.add(String.valueOf(f.get("targetId")));
            }
            data.put("uniqueTargets", uniqueTargets.size());

            data.put("summary", "Data flow from '" + fieldName + "': " + flows.size()
                + " flow paths found, reaching " + uniqueTargets.size() + " unique targets");
            return data;
        } catch (Exception e) {
            log.error("Data flow analysis failed for field '{}': {}", fieldName, e.getMessage(), e);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("flows", List.of());
            data.put("totalFlows", 0);
            data.put("fieldName", fieldName);
            data.put("summary", "Data flow analysis failed: " + e.getMessage());
            return data;
        }
    }

    public Map<String, Object> findCrossProjectDiff(String projectA, String projectB) {
        String cypherA = "MATCH (n:CodeNode) WHERE n.projectId = $projectId " +
            "RETURN collect(DISTINCT n.name) AS names, count(n) AS nodeCount, " +
            "count(DISTINCT n.type) AS typeCount";
        String edgeCypherA = "MATCH ()-[r]->() WHERE startNode(r).projectId = $projectId OR endNode(r).projectId = $projectId " +
            "RETURN count(r) AS edgeCount";

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var rA = tx.run(cypherA, Map.of("projectId", projectA));
                var rB = tx.run(cypherA, Map.of("projectId", projectB));
                var eA = tx.run(edgeCypherA, Map.of("projectId", projectA));
                var eB = tx.run(edgeCypherA, Map.of("projectId", projectB));

                Set<String> namesA = rA.hasNext() ? new HashSet<>(rA.next().get("names").asList(v -> v.asString())) : Set.of();
                Set<String> namesB = rB.hasNext() ? new HashSet<>(rB.next().get("names").asList(v -> v.asString())) : Set.of();
                long edgesA = eA.hasNext() ? eA.next().get("edgeCount").asLong() : 0;
                long edgesB = eB.hasNext() ? eB.next().get("edgeCount").asLong() : 0;

                Set<String> added = new LinkedHashSet<>(namesB);
                added.removeAll(namesA);
                Set<String> removed = new LinkedHashSet<>(namesA);
                removed.removeAll(namesB);
                Set<String> common = new LinkedHashSet<>(namesA);
                common.retainAll(namesB);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("projectA", projectA);
                response.put("projectB", projectB);
                response.put("statsA", Map.of("nodes", namesA.size(), "edges", edgesA));
                response.put("statsB", Map.of("nodes", namesB.size(), "edges", edgesB));
                response.put("added", new ArrayList<>(added));
                response.put("removed", new ArrayList<>(removed));
                response.put("common", common.size());
                response.put("totalAdded", added.size());
                response.put("totalRemoved", removed.size());
                response.put("summary", "Diff: " + added.size() + " added, " + removed.size() + " removed, " +
                    common.size() + " common nodes between projects");
                return response;
            });
        }
    }

    // ==================== Round 18: Advanced RE Chain Analysis ====================

    @Override
    public Map<String, Object> traceTaintFlow(String sourceId, List<String> sinkTypes, int maxDepth, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND source.projectId = $projectId" : "";

                String sinkPattern = sinkTypes != null && !sinkTypes.isEmpty()
                    ? sinkTypes.stream().reduce((a, b) -> a + "|" + b).orElse("exec|write|doFinal|insert|execSQL|Log\\.")
                    : "exec|write|openConnection|enqueue|doFinal|insert|execSQL|Log\\.";

                String cypher = """
                    MATCH path = (source:CodeNode {id: $sourceId})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(sink:CodeNode)
                    WHERE sink.name =~ $sinkPattern%s
                    WITH path, sink, relationships(path) AS rels
                    LIMIT 100
                    RETURN source.id AS sourceId, source.name AS sourceName,
                           sink.id AS sinkId, sink.name AS sinkName,
                           [r IN rels | type(r)] AS edgeTypes,
                           length(path) AS pathLength,
                           [n IN nodes(path) | {id: n.id, name: n.name, type: n.type}] AS chain
                    ORDER BY pathLength ASC
                    """.formatted(maxDepth, projectFilter);

                Map<String, Object> params = new LinkedHashMap<>();
                params.put("sourceId", sourceId);
                params.put("sinkPattern", ".*(" + sinkPattern + ").*");
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                var result = tx.run(cypher, params);
                List<Map<String, Object>> flows = new ArrayList<>();
                while (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> flow = new LinkedHashMap<>();
                    flow.put("sourceId", record.get("sourceId").asString(""));
                    flow.put("sourceName", record.get("sourceName").asString(""));
                    flow.put("sinkId", record.get("sinkId").asString(""));
                    flow.put("sinkName", record.get("sinkName").asString(""));
                    flow.put("edgeTypes", record.get("edgeTypes").asList());
                    flow.put("pathLength", record.get("pathLength").asInt());
                    flow.put("chain", record.get("chain").asList());
                    flow.put("severity", TaintAnalyzer.assessFlowSeverity(
                        record.get("sourceName").asString(""), record.get("sinkName").asString("")));
                    flows.add(flow);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("sourceId", sourceId);
                data.put("flows", flows);
                data.put("totalFlows", flows.size());
                data.put("summary", "Taint analysis: " + flows.size() + " taint flow(s) from source to dangerous sinks");
                return data;
            });
        } catch (Exception e) {
            log.error("Taint analysis failed: {}", e.getMessage(), e);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("sourceId", sourceId);
            data.put("flows", List.of());
            data.put("totalFlows", 0);
            data.put("summary", "Taint analysis failed: " + e.getMessage());
            return data;
        }
    }

    @Override
    public Map<String, Object> findClassHierarchy(String classId, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("classId", classId);
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Supertypes (upward inheritance chain)
                List<Map<String, Object>> supertypes = new ArrayList<>();
                var superResult = tx.run(
                    "MATCH (c:CodeNode {id: $classId})-[:SMALI_EXTENDS*1..10]->(super:CodeNode)%s RETURN DISTINCT super.id AS id, super.name AS name, super.type AS type".formatted(projectFilter),
                    params);
                while (superResult.hasNext()) {
                    Record r = superResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    m.put("type", r.get("type").asString(""));
                    supertypes.add(m);
                }

                // Subtypes (downward inheritance chain)
                List<Map<String, Object>> subtypes = new ArrayList<>();
                var subResult = tx.run(
                    "MATCH (sub:CodeNode)-[:SMALI_EXTENDS*1..10]->(c:CodeNode {id: $classId})%s RETURN DISTINCT sub.id AS id, sub.name AS name, sub.type AS type".formatted(projectFilter),
                    params);
                while (subResult.hasNext()) {
                    Record r = subResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    m.put("type", r.get("type").asString(""));
                    subtypes.add(m);
                }

                // Interfaces
                List<Map<String, Object>> interfaces = new ArrayList<>();
                var ifaceResult = tx.run(
                    "MATCH (c:CodeNode {id: $classId})-[:SMALI_IMPLEMENTS]->(iface:CodeNode)%s RETURN DISTINCT iface.id AS id, iface.name AS name".formatted(projectFilter),
                    params);
                while (ifaceResult.hasNext()) {
                    Record r = ifaceResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    interfaces.add(m);
                }

                // Implementors
                List<Map<String, Object>> implementors = new ArrayList<>();
                var implResult = tx.run(
                    "MATCH (impl:CodeNode)-[:SMALI_IMPLEMENTS]->(iface:CodeNode {id: $classId})%s RETURN DISTINCT impl.id AS id, impl.name AS name".formatted(projectFilter),
                    params);
                while (implResult.hasNext()) {
                    Record r = implResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    implementors.add(m);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("classId", classId);
                data.put("supertypes", supertypes);
                data.put("subtypes", subtypes);
                data.put("interfaces", interfaces);
                data.put("implementors", implementors);
                data.put("summary", "Class hierarchy: " + supertypes.size() + " supertype(s), " +
                    subtypes.size() + " subtype(s), " + interfaces.size() + " interface(s), " +
                    implementors.size() + " implementor(s)");
                return data;
            });
        }
    }

    @Override
    public Map<String, Object> findOverrideChain(String methodId, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("methodId", methodId);
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Get method name for matching
                var methodResult = tx.run("MATCH (m:CodeNode {id: $methodId}) RETURN m.name AS name", params);
                String methodName = methodResult.hasNext() ? methodResult.next().get("name").asString("") : "";
                String shortName = methodName.contains("(") ? methodName.split("\\(")[0] : methodName;

                // Find methods with same name in related classes via inheritance
                List<Map<String, Object>> overrides = new ArrayList<>();
                String overrideCypher = """
                    MATCH (method:CodeNode {id: $methodId})<-[:CONTAINS]-(class:CodeNode)-[:SMALI_EXTENDS*0..5]->(parent:CodeNode)
                    MATCH (parent)-[:CONTAINS]->(parentMethod:CodeNode {type: 'SmaliMethod'})
                    WHERE parentMethod.name STARTS WITH $shortName%s
                    RETURN DISTINCT parentMethod.id AS id, parentMethod.name AS name, parent.name AS className
                    """.formatted(projectFilter);
                var overrideResult = tx.run(overrideCypher,
                    new LinkedHashMap<>(Map.of("methodId", methodId, "shortName", shortName)) {{
                        if (projectId != null && !projectId.isEmpty()) put("projectId", projectId);
                    }});
                while (overrideResult.hasNext()) {
                    Record r = overrideResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    m.put("className", r.get("className").asString(""));
                    overrides.add(m);
                }

                // Find methods in subclasses that override this method
                List<Map<String, Object>> overriddenBy = new ArrayList<>();
                String overriddenCypher = """
                    MATCH (method:CodeNode {id: $methodId})<-[:CONTAINS]-(class:CodeNode)<-[:SMALI_EXTENDS*1..5]-(child:CodeNode)
                    MATCH (child)-[:CONTAINS]->(childMethod:CodeNode {type: 'SmaliMethod'})
                    WHERE childMethod.name STARTS WITH $shortName%s
                    RETURN DISTINCT childMethod.id AS id, childMethod.name AS name, child.name AS className
                    """.formatted(projectFilter);
                var overriddenResult = tx.run(overriddenCypher,
                    new LinkedHashMap<>(Map.of("methodId", methodId, "shortName", shortName)) {{
                        if (projectId != null && !projectId.isEmpty()) put("projectId", projectId);
                    }});
                while (overriddenResult.hasNext()) {
                    Record r = overriddenResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    m.put("className", r.get("className").asString(""));
                    overriddenBy.add(m);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("methodId", methodId);
                data.put("methodName", methodName);
                data.put("overrides", overrides);
                data.put("overriddenBy", overriddenBy);
                data.put("summary", "Override chain for '" + shortName + "': " +
                    overrides.size() + " parent override(s), " + overriddenBy.size() + " subclass override(s)");
                return data;
            });
        }
    }

    @Override
    public Map<String, Object> resolveVirtualDispatch(String methodId, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND impl.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("methodId", methodId);
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                var methodResult = tx.run("MATCH (m:CodeNode {id: $methodId}) RETURN m.name AS name", params);
                String methodName = methodResult.hasNext() ? methodResult.next().get("name").asString("") : "";
                String shortName = methodName.contains("(") ? methodName.split("\\(")[0] : methodName;

                String dispatchCypher = """
                    MATCH (ifaceMethod:CodeNode {id: $methodId})<-[:CONTAINS]-(iface:CodeNode)
                    MATCH (impl:CodeNode)-[:SMALI_IMPLEMENTS]->(iface)
                    MATCH (impl)-[:CONTAINS]->(implMethod:CodeNode {type: 'SmaliMethod'})
                    WHERE implMethod.name STARTS WITH $shortName%s
                    RETURN DISTINCT implMethod.id AS id, implMethod.name AS name,
                           impl.name AS className, impl.id AS classId
                    """.formatted(projectFilter);

                var result = tx.run(dispatchCypher,
                    new LinkedHashMap<>(Map.of("methodId", methodId, "shortName", shortName)) {{
                        if (projectId != null && !projectId.isEmpty()) put("projectId", projectId);
                    }});
                List<Map<String, Object>> implementations = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString(""));
                    m.put("name", r.get("name").asString(""));
                    m.put("className", r.get("className").asString(""));
                    m.put("classId", r.get("classId").asString(""));
                    implementations.add(m);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("methodId", methodId);
                data.put("methodName", methodName);
                data.put("implementations", implementations);
                data.put("implementationCount", implementations.size());
                data.put("summary", "Virtual dispatch for '" + shortName + "': " +
                    implementations.size() + " concrete implementation(s) found");
                return data;
            });
        }
    }

    @Override
    public Map<String, Object> analyzeIcc(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND caller.projectId = $projectId" : "";
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Find ICC method calls
                List<Map<String, Object>> intentFlows = new ArrayList<>();
                String iccCypher = """
                    MATCH (caller:CodeNode)-[r:INVOKE_VIRTUAL|INVOKE_STATIC]->(iccMethod:CodeNode)
                    WHERE iccMethod.name IN [
                        'startActivity', 'startActivityForResult', 'startService',
                        'startForegroundService', 'bindService', 'sendBroadcast',
                        'sendOrderedBroadcast'
                    ]%s
                    RETURN caller.id AS callerId, caller.name AS callerName,
                           iccMethod.id AS methodId, iccMethod.name AS methodName,
                           type(r) AS edgeType
                    """.formatted(projectFilter);
                var iccResult = tx.run(iccCypher, params);
                while (iccResult.hasNext()) {
                    Record r = iccResult.next();
                    Map<String, Object> flow = new LinkedHashMap<>();
                    flow.put("callerId", r.get("callerId").asString(""));
                    flow.put("callerName", r.get("callerName").asString(""));
                    flow.put("methodId", r.get("methodId").asString(""));
                    flow.put("methodName", r.get("methodName").asString(""));
                    flow.put("edgeType", r.get("edgeType").asString(""));
                    flow.put("componentType", IccAnalyzer.getComponentType(r.get("methodName").asString("")));
                    intentFlows.add(flow);
                }

                // Find exported components
                List<Map<String, Object>> exportedComponents = new ArrayList<>();
                String exportedCypher = """
                    MATCH (n:CodeNode)
                    WHERE n.type IN ['Activity', 'Service', 'Receiver', 'Provider']%s
                    AND (n.exported = true OR n.exported = 'true' OR n.hasIntentFilter = true OR n.hasIntentFilter = 'true')
                    RETURN n.id AS id, n.name AS name, n.type AS type
                    """.formatted(projectFilter);
                var exportedResult = tx.run(exportedCypher, params);
                while (exportedResult.hasNext()) {
                    Record r = exportedResult.next();
                    Map<String, Object> comp = new LinkedHashMap<>();
                    comp.put("id", r.get("id").asString(""));
                    comp.put("name", r.get("name").asString(""));
                    comp.put("type", r.get("type").asString(""));
                    exportedComponents.add(comp);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("intentFlows", intentFlows);
                data.put("exportedComponents", exportedComponents);
                data.put("totalFlows", intentFlows.size());
                data.put("totalExported", exportedComponents.size());
                data.put("summary", "ICC analysis: " + intentFlows.size() + " Intent flow(s), " +
                    exportedComponents.size() + " exported component(s)");
                return data;
            });
        }
    }

    @Override
    public Map<String, Object> findFeatureChain(String templateName, String projectId, int maxDepth) {
        var templateOpt = FeatureChainAnalyzer.findTemplate(templateName);
        if (templateOpt.isEmpty()) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("error", "Unknown template: " + templateName);
            data.put("availableTemplates", FeatureChainAnalyzer.getTemplates().stream()
                .map(t -> t.name()).toList());
            data.put("summary", "Unknown feature chain template");
            return data;
        }
        var template = templateOpt.get();
        String entryRegex = FeatureChainAnalyzer.buildEntryRegex(template);
        String exitRegex = FeatureChainAnalyzer.buildExitRegex(template);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND entry.projectId = $projectId" : "";
                String cypher = """
                    MATCH path = (entry:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(exit:CodeNode)
                    WHERE entry.name =~ $entryPattern
                    AND exit.name =~ $exitPattern%s
                    WITH path, entry, exit, relationships(path) AS rels
                    LIMIT 50
                    RETURN entry.id AS entryId, entry.name AS entryName,
                           exit.id AS exitId, exit.name AS exitName,
                           length(path) AS pathLength,
                           [n IN nodes(path) | {id: n.id, name: n.name, type: n.type}] AS chain
                    ORDER BY pathLength ASC
                    """.formatted(maxDepth, projectFilter);

                Map<String, Object> params = new LinkedHashMap<>();
                params.put("entryPattern", entryRegex);
                params.put("exitPattern", exitRegex);
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                var result = tx.run(cypher, params);
                List<Map<String, Object>> chains = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> chain = new LinkedHashMap<>();
                    chain.put("entryId", r.get("entryId").asString(""));
                    chain.put("entryName", r.get("entryName").asString(""));
                    chain.put("exitId", r.get("exitId").asString(""));
                    chain.put("exitName", r.get("exitName").asString(""));
                    chain.put("pathLength", r.get("pathLength").asInt());
                    chain.put("chain", r.get("chain").asList());
                    chains.add(chain);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("template", templateName);
                data.put("templateDescription", template.description());
                data.put("chains", chains);
                data.put("totalChains", chains.size());
                data.put("summary", "Feature chain '" + templateName + "': " + chains.size() +
                    " chain(s) found (depth ≤ " + maxDepth + ")");
                return data;
            });
        } catch (Exception e) {
            log.error("Feature chain analysis failed for '{}': {}", templateName, e.getMessage(), e);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("template", templateName);
            data.put("chains", List.of());
            data.put("totalChains", 0);
            data.put("summary", "Feature chain analysis failed: " + e.getMessage());
            return data;
        }
    }

    @Override
    public Map<String, Object> analyzeObfuscation(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Get all method/class names
                List<String> allNames = new ArrayList<>();
                var namesResult = tx.run(
                    "MATCH (n:CodeNode) WHERE n.type IN ['SmaliClass', 'SmaliMethod']%s RETURN n.name AS name".formatted(projectFilter),
                    params);
                while (namesResult.hasNext()) {
                    allNames.add(namesResult.next().get("name").asString(""));
                }

                String obfType = ObfuscationAnalyzer.detectObfuscationType(allNames);

                // Find obfuscated nodes and try to infer their purpose
                List<Map<String, Object>> inferredNames = new ArrayList<>();
                var obfResult = tx.run("""
                    MATCH (n:CodeNode) WHERE n.type = 'SmaliMethod'%s
                    RETURN n.id AS id, n.name AS name
                    LIMIT 200
                    """.formatted(projectFilter), params);
                while (obfResult.hasNext()) {
                    Record r = obfResult.next();
                    String nodeId = r.get("id").asString("");
                    String nodeName = r.get("name").asString("");
                    if (ObfuscationAnalyzer.isObfuscated(nodeName)) {
                        // Get call targets for inference
                        List<String> callTargets = new ArrayList<>();
                        var targetsResult = tx.run(
                            "MATCH (m:CodeNode {id: $id})-[:INVOKE_VIRTUAL|INVOKE_STATIC]->(t:CodeNode) RETURN t.name AS name LIMIT 10",
                            Map.of("id", nodeId));
                        while (targetsResult.hasNext()) {
                            callTargets.add(targetsResult.next().get("name").asString(""));
                        }
                        Map<String, Object> inferred = ObfuscationAnalyzer.inferFromCallTargets(nodeId, nodeName, callTargets);
                        inferredNames.add(inferred);
                    }
                }

                long obfuscatedCount = allNames.stream().filter(ObfuscationAnalyzer::isObfuscated).count();

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("obfuscationType", obfType);
                data.put("totalNodes", allNames.size());
                data.put("obfuscatedCount", obfuscatedCount);
                data.put("obfuscationRatio", allNames.isEmpty() ? 0.0 : String.format("%.2f", (double) obfuscatedCount / allNames.size()));
                data.put("inferredNames", inferredNames);
                data.put("totalInferred", inferredNames.size());
                data.put("summary", "Obfuscation: " + obfType + " detected, " + obfuscatedCount +
                    "/" + allNames.size() + " names obfuscated, " + inferredNames.size() + " name(s) inferred");
                return data;
            });
        }
    }

    @Override
    public Map<String, Object> inferNodePurpose(String nodeId, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                // Get node info
                var nodeResult = tx.run("MATCH (n:CodeNode {id: $id}) RETURN n.id AS id, n.name AS name, n.type AS type",
                    Map.of("id", nodeId));
                if (!nodeResult.hasNext()) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("error", "Node not found: " + nodeId);
                    return data;
                }
                Record nodeRecord = nodeResult.next();
                String nodeName = nodeRecord.get("name").asString("");

                // Get outgoing call targets
                List<String> callTargets = new ArrayList<>();
                var targetsResult = tx.run(
                    "MATCH (m:CodeNode {id: $id})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT]->(t:CodeNode) RETURN t.name AS name LIMIT 20",
                    Map.of("id", nodeId));
                while (targetsResult.hasNext()) {
                    callTargets.add(targetsResult.next().get("name").asString(""));
                }

                // Get callers for context
                List<String> callers = new ArrayList<>();
                var callersResult = tx.run(
                    "MATCH (c:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC]->(m:CodeNode {id: $id}) RETURN c.name AS name LIMIT 10",
                    Map.of("id", nodeId));
                while (callersResult.hasNext()) {
                    callers.add(callersResult.next().get("name").asString(""));
                }

                Map<String, Object> inference = ObfuscationAnalyzer.inferFromCallTargets(nodeId, nodeName, callTargets);
                inference.put("callTargets", callTargets);
                inference.put("callers", callers);
                inference.put("isObfuscated", ObfuscationAnalyzer.isObfuscated(nodeName));
                return inference;
            });
        }
    }

    @Override
    public Map<String, Object> detectDeadCode(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Get all methods
                Set<String> allMethodIds = new HashSet<>();
                var allResult = tx.run(
                    "MATCH (m:CodeNode {type: 'SmaliMethod'})%s RETURN m.id AS id, m.name AS name".formatted(projectFilter),
                    params);
                List<Map<String, Object>> allMethods = new ArrayList<>();
                while (allResult.hasNext()) {
                    Record r = allResult.next();
                    String id = r.get("id").asString("");
                    allMethodIds.add(id);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", id);
                    m.put("name", r.get("name").asString(""));
                    allMethods.add(m);
                }

                // Get reachable methods from entry points
                Set<String> reachableIds = new HashSet<>();
                var reachableResult = tx.run("""
                    MATCH (entry:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE|CONTAINS*1..20]->(method:CodeNode {type: 'SmaliMethod'})
                    WHERE entry.type IN ['AndroidManifestNode', 'SmaliMethod']%s
                    RETURN DISTINCT method.id AS id
                    """.formatted(projectFilter), params);
                while (reachableResult.hasNext()) {
                    reachableIds.add(reachableResult.next().get("id").asString(""));
                }

                // Dead methods = all - reachable
                List<Map<String, Object>> deadMethods = new ArrayList<>();
                for (Map<String, Object> method : allMethods) {
                    if (!reachableIds.contains(method.get("id"))) {
                        method.put("suspicion", DeadCodeAnalyzer.assessSuspicion(String.valueOf(method.get("name"))));
                        deadMethods.add(method);
                    }
                }

                // Reflection targets
                List<Map<String, Object>> reflectionTargets = new ArrayList<>();
                var reflResult = tx.run("""
                    MATCH (caller:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC]->(reflect:CodeNode)
                    WHERE reflect.name IN ['forName', 'loadClass', 'getDeclaredMethod']%s
                    RETURN caller.id AS callerId, caller.name AS callerName
                    """.formatted(projectFilter), params);
                while (reflResult.hasNext()) {
                    Record r = reflResult.next();
                    Map<String, Object> t = new LinkedHashMap<>();
                    t.put("callerId", r.get("callerId").asString(""));
                    t.put("callerName", r.get("callerName").asString(""));
                    reflectionTargets.add(t);
                }

                Map<String, Object> data = DeadCodeAnalyzer.buildDeadCodeReport(
                    allMethodIds.size(), reachableIds.size(), deadMethods, reflectionTargets);
                return data;
            });
        }
    }

    // ==================== Round 19: Deep Chain Analysis ====================

    @Override
    public Map<String, Object> analyzeCryptoChains(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> cryptoNodes = new ArrayList<>();
                var result = tx.run("""
                    MATCH (n:CodeNode) WHERE n.type = 'SmaliMethod'
                    AND (n.name CONTAINS 'Cipher' OR n.name CONTAINS 'doFinal'
                         OR n.name CONTAINS 'SecretKeySpec' OR n.name CONTAINS 'MessageDigest'
                         OR n.name CONTAINS 'getInstance' OR n.name CONTAINS 'KeyGenerator'
                         OR n.name CONTAINS 'encrypt' OR n.name CONTAINS 'decrypt')%s
                    RETURN n.id AS id, n.name AS name
                    """.formatted(projectFilter), params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String name = r.get("name").asString("");
                    String algo = CryptoChainAnalyzer.detectAlgorithm(name);
                    String keySrc = CryptoChainAnalyzer.detectKeySource(name);
                    List<String> weaknesses = CryptoChainAnalyzer.detectWeaknesses(algo, name);
                    String severity = CryptoChainAnalyzer.assessSeverity(weaknesses);

                    Map<String, Object> chain = new LinkedHashMap<>();
                    chain.put("nodeId", r.get("id").asString(""));
                    chain.put("nodeName", name);
                    chain.put("algorithm", algo);
                    chain.put("keySource", keySrc);
                    chain.put("operations", List.of(name));
                    chain.put("weaknesses", weaknesses);
                    chain.put("severity", severity);
                    cryptoNodes.add(chain);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("chains", cryptoNodes);
                data.putAll(CryptoChainAnalyzer.buildCryptoSummary(cryptoNodes));
                return data;
            });
        } catch (Exception e) {
            log.error("Crypto chain analysis failed", e);
            return Map.of("chains", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeNetworkEndpoints(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> endpoints = new ArrayList<>();
                var urlResult = tx.run("""
                    MATCH (n:CodeNode) WHERE n.name CONTAINS 'http://'
                       OR n.name CONTAINS 'https://' OR n.name CONTAINS '.com/'
                       OR n.name CONTAINS '.cn/' OR n.name CONTAINS '.io/'%s
                    RETURN n.id AS id, n.name AS name, n.type AS type
                    """.formatted(projectFilter), params);
                while (urlResult.hasNext()) {
                    Record r = urlResult.next();
                    String name = r.get("name").asString("");
                    List<String> urls = NetworkChainAnalyzer.extractUrls(name);
                    for (String url : urls) {
                        boolean secure = NetworkChainAnalyzer.isSecure(url);
                        boolean sensitive = NetworkChainAnalyzer.isSensitiveEndpoint(url);
                        Map<String, Object> ep = new LinkedHashMap<>();
                        ep.put("url", url);
                        ep.put("protocol", url.startsWith("https") ? "https" : "http");
                        ep.put("nodeId", r.get("id").asString(""));
                        ep.put("nodeType", r.get("type").asString(""));
                        ep.put("isSecure", secure);
                        ep.put("isSensitive", sensitive);
                        ep.put("riskLevel", NetworkChainAnalyzer.assessRisk(url, secure, sensitive));
                        endpoints.add(ep);
                    }
                }

                // Detect network framework usage
                var fwResult = tx.run("""
                    MATCH (n:CodeNode) WHERE n.name CONTAINS 'OkHttpClient'
                       OR n.name CONTAINS 'Retrofit' OR n.name CONTAINS 'HttpURLConnection'
                       OR n.name CONTAINS 'Volley'%s
                    RETURN n.id AS id, n.name AS name
                    """.formatted(projectFilter), params);
                List<Map<String, Object>> frameworks = new ArrayList<>();
                while (fwResult.hasNext()) {
                    Record r = fwResult.next();
                    String name = r.get("name").asString("");
                    Map<String, Object> fw = new LinkedHashMap<>();
                    fw.put("nodeId", r.get("id").asString(""));
                    fw.put("nodeName", name);
                    fw.put("framework", NetworkChainAnalyzer.detectFramework(name));
                    frameworks.add(fw);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("endpoints", endpoints);
                data.put("frameworks", frameworks);
                data.putAll(NetworkChainAnalyzer.buildNetworkSummary(endpoints));
                return data;
            });
        } catch (Exception e) {
            log.error("Network endpoint analysis failed", e);
            return Map.of("endpoints", List.of(), "frameworks", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> semanticDiff(String projectA, String projectB) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var namesAResult = tx.run("MATCH (n:CodeNode) WHERE n.projectId = $pid RETURN collect(DISTINCT n.name) AS names",
                    Map.of("pid", projectA));
                var namesBResult = tx.run("MATCH (n:CodeNode) WHERE n.projectId = $pid RETURN collect(DISTINCT n.name) AS names",
                    Map.of("pid", projectB));
                Set<String> namesA = namesAResult.hasNext() ? new HashSet<>(namesAResult.next().get("names").asList(v -> v.asString())) : Set.of();
                Set<String> namesB = namesBResult.hasNext() ? new HashSet<>(namesBResult.next().get("names").asList(v -> v.asString())) : Set.of();

                // Network changes
                Set<String> urlsA = new HashSet<>();
                for (String n : namesA) urlsA.addAll(NetworkChainAnalyzer.extractUrls(n));
                Set<String> urlsB = new HashSet<>();
                for (String n : namesB) urlsB.addAll(NetworkChainAnalyzer.extractUrls(n));
                List<SemanticDiffAnalyzer.SemanticChange> networkChanges =
                    SemanticDiffAnalyzer.analyzeNetworkChanges(urlsA, urlsB);

                // Build all changes
                List<SemanticDiffAnalyzer.SemanticChange> allChanges = new ArrayList<>(networkChanges);
                Set<String> added = new LinkedHashSet<>(namesB);
                added.removeAll(namesA);
                Set<String> removed = new LinkedHashSet<>(namesA);
                removed.removeAll(namesB);
                for (String n : added) allChanges.add(new SemanticDiffAnalyzer.SemanticChange("code", "added", n, null, null, "medium"));
                for (String n : removed) allChanges.add(new SemanticDiffAnalyzer.SemanticChange("code", "removed", n, null, null, "medium"));

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("projectA", projectA);
                data.put("projectB", projectB);
                data.put("changes", allChanges.stream().map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("category", c.category());
                    m.put("changeType", c.changeType());
                    m.put("itemName", c.itemName());
                    m.put("impact", c.impact());
                    return m;
                }).toList());
                data.put("networkChanges", networkChanges.stream().map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("changeType", c.changeType());
                    m.put("itemName", c.itemName());
                    m.put("impact", c.impact());
                    return m;
                }).toList());
                data.put("codeAdded", added.size());
                data.put("codeRemoved", removed.size());
                data.putAll(SemanticDiffAnalyzer.buildDiffSummary(allChanges));
                return data;
            });
        } catch (Exception e) {
            log.error("Semantic diff failed", e);
            return Map.of("changes", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> generateAnalysisReport(String projectId) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("projectId", projectId);
        report.put("generatedAt", java.time.Instant.now().toString());

        try { report.put("stats", getStats(projectId)); }
        catch (Exception e) { report.put("stats", Map.of("error", e.getMessage())); }

        try { report.put("entryPoints", findEntryPoints(projectId)); }
        catch (Exception e) { report.put("entryPoints", Map.of("error", e.getMessage())); }

        try { report.put("security", assessSecurity(projectId)); }
        catch (Exception e) { report.put("security", Map.of("error", e.getMessage())); }

        try { report.put("frameworks", detectFrameworkPatterns(projectId)); }
        catch (Exception e) { report.put("frameworks", Map.of("error", e.getMessage())); }

        try { report.put("cryptoChains", analyzeCryptoChains(projectId)); }
        catch (Exception e) { report.put("cryptoChains", Map.of("error", e.getMessage())); }

        try { report.put("networkEndpoints", analyzeNetworkEndpoints(projectId)); }
        catch (Exception e) { report.put("networkEndpoints", Map.of("error", e.getMessage())); }

        try { report.put("icc", analyzeIcc(projectId)); }
        catch (Exception e) { report.put("icc", Map.of("error", e.getMessage())); }

        try { report.put("obfuscation", analyzeObfuscation(projectId)); }
        catch (Exception e) { report.put("obfuscation", Map.of("error", e.getMessage())); }

        try { report.put("deadCode", detectDeadCode(projectId)); }
        catch (Exception e) { report.put("deadCode", Map.of("error", e.getMessage())); }

        // Round 20
        try { report.put("antiRE", analyzeAntiRE(projectId)); }
        catch (Exception e) { report.put("antiRE", Map.of("error", e.getMessage())); }

        try { report.put("attackSurface", analyzeAttackSurface(projectId)); }
        catch (Exception e) { report.put("attackSurface", Map.of("error", e.getMessage())); }

        try { report.put("stringIntelligence", analyzeStringIntelligence(projectId, 50)); }
        catch (Exception e) { report.put("stringIntelligence", Map.of("error", e.getMessage())); }

        // Round 21
        try { report.put("malwareScan", scanMalware(projectId)); }
        catch (Exception e) { report.put("malwareScan", Map.of("error", e.getMessage())); }

        try { report.put("configSecurity", auditConfigSecurity(projectId)); }
        catch (Exception e) { report.put("configSecurity", Map.of("error", e.getMessage())); }

        try { report.put("libraryVulnerabilities", scanLibraryVulnerabilities(projectId)); }
        catch (Exception e) { report.put("libraryVulnerabilities", Map.of("error", e.getMessage())); }

        // Round 22
        try { report.put("secrets", extractSecrets(projectId)); }
        catch (Exception e) { report.put("secrets", Map.of("error", e.getMessage())); }

        try { report.put("codeSimilarity", detectCodeSimilarity(projectId, 0.6)); }
        catch (Exception e) { report.put("codeSimilarity", Map.of("error", e.getMessage())); }

        try { report.put("instructionPatterns", analyzeInstructionPatterns(projectId)); }
        catch (Exception e) { report.put("instructionPatterns", Map.of("error", e.getMessage())); }

        // Round 23
        try { report.put("backgroundTasks", analyzeBackgroundTasks(projectId)); }
        catch (Exception e) { report.put("backgroundTasks", Map.of("error", e.getMessage())); }

        try { report.put("permissionFlow", analyzePermissionFlow(projectId)); }
        catch (Exception e) { report.put("permissionFlow", Map.of("error", e.getMessage())); }

        try { report.put("dataStructures", analyzeDataStructures(projectId)); }
        catch (Exception e) { report.put("dataStructures", Map.of("error", e.getMessage())); }

        report.put("summary", "Comprehensive analysis report generated with " +
            report.keySet().size() + " analysis sections");
        return report;
    }

    // ==================== Round 20: RE Defense & Attack Surface ====================

    @Override
    public Map<String, Object> analyzeAntiRE(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> defenses = new ArrayList<>();
                var result = tx.run("""
                    MATCH (n:CodeNode) WHERE n.type = 'SmaliMethod'
                    AND (n.name CONTAINS 'Debugger' OR n.name CONTAINS 'ptrace'
                         OR n.name CONTAINS 'frida' OR n.name CONTAINS 'Xposed'
                         OR n.name CONTAINS 'substrate' OR n.name CONTAINS 'Superuser'
                         OR n.name CONTAINS '/su' OR n.name CONTAINS 'Magisk'
                         OR n.name CONTAINS 'SafetyNet' OR n.name CONTAINS 'isRoot'
                         OR n.name CONTAINS 'emulator' OR n.name CONTAINS 'FINGERPRINT'
                         OR n.name CONTAINS 'TrustManager' OR n.name CONTAINS 'CertificatePinner'
                         OR n.name CONTAINS 'HostnameVerifier' OR n.name CONTAINS 'getPackageInfo'
                         OR n.name CONTAINS 'CRC' OR n.name CONTAINS 'tamper'
                         OR n.name CONTAINS 'integrity')%s
                    RETURN n.id AS id, n.name AS name
                    """.formatted(projectFilter), params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String name = r.get("name").asString("");
                    String category = AntiREAnalyzer.classifyTechnique(name);
                    String bypass = AntiREAnalyzer.findBypassHint(category, name);

                    Map<String, Object> defense = new LinkedHashMap<>();
                    defense.put("nodeId", r.get("id").asString(""));
                    defense.put("nodeName", name);
                    defense.put("category", category);
                    defense.put("bypassHint", bypass);
                    defenses.add(defense);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("defenses", defenses);
                data.putAll(AntiREAnalyzer.buildSummary(defenses));
                return data;
            });
        } catch (Exception e) {
            log.error("Anti-RE analysis failed", e);
            return Map.of("defenses", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeAttackSurface(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> components = new ArrayList<>();
                var result = tx.run("""
                    MATCH (n:CodeNode) WHERE (n.type = 'ActivityNode'
                       OR n.name CONTAINS 'Activity' OR n.name CONTAINS 'Service'
                       OR n.name CONTAINS 'ContentProvider' OR n.name CONTAINS 'Receiver'
                       OR n.name CONTAINS 'BroadcastReceiver')%s
                    RETURN n.id AS id, n.name AS name, n.type AS type,
                           n.isLauncher AS isLauncher, n.actions AS actions
                    """.formatted(projectFilter), params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String name = r.get("name").asString("");
                    String compType = ComponentExportAnalyzer.detectComponentType(name);

                    Map<String, Object> comp = new LinkedHashMap<>();
                    comp.put("nodeId", r.get("id").asString(""));
                    comp.put("nodeName", name);
                    comp.put("nodeType", r.get("type").asString(""));
                    comp.put("componentType", compType);
                    comp.put("isLauncher", r.get("isLauncher").asBoolean(false));
                    comp.put("hasIntentFilter", !r.get("actions").isNull());

                    String risk = ComponentExportAnalyzer.assessComponentRisk(compType, comp);
                    comp.put("riskLevel", risk);
                    comp.put("attackVectors", ComponentExportAnalyzer.identifyAttackVectors(compType, comp));
                    components.add(comp);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("components", components);
                data.putAll(ComponentExportAnalyzer.buildAttackSurfaceSummary(components));
                return data;
            });
        } catch (Exception e) {
            log.error("Attack surface analysis failed", e);
            return Map.of("components", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeStringIntelligence(String projectId, int limit) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> classified = new ArrayList<>();
                var result = tx.run("""
                    MATCH (n:CodeNode) WHERE n.type = 'StringConstNode'%s
                    RETURN n.id AS id, n.name AS name
                    LIMIT %d
                    """.formatted(projectFilter, Math.min(limit, 500)), params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String value = r.get("name").asString("");
                    String category = StringIntelligenceAnalyzer.classifyString(value);
                    String risk = StringIntelligenceAnalyzer.assessRisk(category, value);

                    Map<String, Object> str = new LinkedHashMap<>();
                    str.put("nodeId", r.get("id").asString(""));
                    str.put("value", value);
                    str.put("category", category);
                    str.put("risk", risk);
                    classified.add(str);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("strings", classified);
                data.putAll(StringIntelligenceAnalyzer.buildStringSummary(classified));
                return data;
            });
        } catch (Exception e) {
            log.error("String intelligence analysis failed", e);
            return Map.of("strings", List.of(), "error", e.getMessage());
        }
    }

    // ==================== Round 21: Malware Config Library ====================

    @Override
    public Map<String, Object> scanMalware(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }

                List<Map<String, Object>> families = MalwarePatternAnalyzer.matchFamilies(nodeNames);
                List<Map<String, Object>> behaviors = MalwarePatternAnalyzer.detectBehaviors(nodeNames);

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("familyMatches", families);
                data.put("behavioralIndicators", behaviors);
                data.putAll(MalwarePatternAnalyzer.buildScanSummary(families, behaviors));
                return data;
            });
        } catch (Exception e) {
            log.error("Malware scan failed", e);
            return Map.of("familyMatches", List.of(), "behavioralIndicators", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> auditConfigSecurity(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }

                List<Map<String, Object>> findings = ConfigSecurityAnalyzer.auditConfig(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("findings", findings);
                data.putAll(ConfigSecurityAnalyzer.buildConfigSummary(findings));
                return data;
            });
        } catch (Exception e) {
            log.error("Config security audit failed", e);
            return Map.of("findings", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> scanLibraryVulnerabilities(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }

                List<Map<String, Object>> libraries = LibraryCVEAnalyzer.identifyLibraries(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("libraries", libraries);
                data.putAll(LibraryCVEAnalyzer.buildLibSummary(libraries));
                return data;
            });
        } catch (Exception e) {
            log.error("Library vulnerability scan failed", e);
            return Map.of("libraries", List.of(), "error", e.getMessage());
        }
    }

    // ==================== Round 22: Secret Similarity Impact Instruction ====================

    @Override
    public Map<String, Object> extractSecrets(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<Map<String, Object>> allSecrets = new ArrayList<>();
                var result = tx.run("""
                    MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s
                    RETURN n.id AS id, n.name AS name
                    """.formatted(projectFilter), params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String nodeName = r.get("name").asString("");
                    List<Map<String, Object>> found = SecretExtractor.extractSecrets(nodeName, nodeName);
                    for (Map<String, Object> s : found) {
                        s.put("nodeId", r.get("id").asString(""));
                    }
                    allSecrets.addAll(found);
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("secrets", allSecrets);
                data.putAll(SecretExtractor.buildSecretSummary(allSecrets));
                return data;
            });
        } catch (Exception e) {
            log.error("Secret extraction failed", e);
            return Map.of("secrets", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> detectCodeSimilarity(String projectId, double threshold) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND m.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                List<CodeSimilarityAnalyzer.MethodSignature> signatures = new ArrayList<>();
                var methodResult = tx.run("""
                    MATCH (m:CodeNode {type: 'SmaliMethod'})%s
                    RETURN m.id AS id, m.name AS name
                    """.formatted(projectFilter), params);
                while (methodResult.hasNext()) {
                    Record r = methodResult.next();
                    String methodId = r.get("id").asString("");
                    String methodName = r.get("name").asString("");

                    Set<String> targets = new HashSet<>();
                    var targetResult = tx.run(
                        "MATCH (m:CodeNode {id: $id})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE]->(t:CodeNode) RETURN t.name AS name LIMIT 20",
                        Map.of("id", methodId));
                    while (targetResult.hasNext()) {
                        targets.add(targetResult.next().get("name").asString(""));
                    }

                    if (!targets.isEmpty()) {
                        signatures.add(new CodeSimilarityAnalyzer.MethodSignature(methodId, methodName, targets));
                    }
                }

                List<Map<String, Object>> pairs = CodeSimilarityAnalyzer.findSimilarPairs(signatures, threshold);

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("pairs", pairs);
                data.put("totalMethodsAnalyzed", signatures.size());
                data.putAll(CodeSimilarityAnalyzer.buildSimilaritySummary(pairs));
                return data;
            });
        } catch (Exception e) {
            log.error("Code similarity detection failed", e);
            return Map.of("pairs", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeImpact(String nodeId, String projectId, int maxDepth) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND caller.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("nodeId", nodeId);
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                int safeDepth = Math.min(maxDepth, 10);

                // Direct callers
                List<Map<String, Object>> directCallers = new ArrayList<>();
                var directResult = tx.run("""
                    MATCH (caller:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE]->(target:CodeNode {id: $nodeId})%s
                    RETURN caller.id AS id, caller.name AS name, caller.type AS type
                    """.formatted(projectFilter), params);
                while (directResult.hasNext()) {
                    Record r = directResult.next();
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("id", r.get("id").asString(""));
                    c.put("name", r.get("name").asString(""));
                    c.put("type", r.get("type").asString(""));
                    directCallers.add(c);
                }

                // Transitive callers
                List<Map<String, Object>> transitiveCallers = new ArrayList<>(directCallers);
                Set<String> seenIds = new HashSet<>();
                directCallers.forEach(c -> seenIds.add(String.valueOf(c.get("id"))));
                seenIds.add(nodeId);

                var transResult = tx.run("""
                    MATCH (caller:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(target:CodeNode {id: $nodeId})%s
                    RETURN DISTINCT caller.id AS id, caller.name AS name, caller.type AS type
                    """.formatted(safeDepth, projectFilter), params);
                while (transResult.hasNext()) {
                    Record r = transResult.next();
                    String id = r.get("id").asString("");
                    if (seenIds.add(id)) {
                        Map<String, Object> c = new LinkedHashMap<>();
                        c.put("id", id);
                        c.put("name", r.get("name").asString(""));
                        c.put("type", r.get("type").asString(""));
                        transitiveCallers.add(c);
                    }
                }

                // Affected entry points
                List<Map<String, Object>> affectedEntryPoints = new ArrayList<>();
                if (!seenIds.isEmpty()) {
                    var epResult = tx.run("""
                        MATCH (manifest:CodeNode {type: 'AndroidManifestNode'})-[:DECLARES]->(component:CodeNode)
                        MATCH (component)-[*1..10]->(affected:CodeNode)
                        WHERE affected.id IN $ids
                        RETURN DISTINCT component.id AS id, component.name AS name, component.type AS type
                        """,
                        Map.of("ids", new ArrayList<>(seenIds)));
                    while (epResult.hasNext()) {
                        Record r = epResult.next();
                        Map<String, Object> ep = new LinkedHashMap<>();
                        ep.put("id", r.get("id").asString(""));
                        ep.put("name", r.get("name").asString(""));
                        ep.put("type", r.get("type").asString(""));
                        affectedEntryPoints.add(ep);
                    }
                }

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("directCallers", directCallers);
                data.put("transitiveCallers", transitiveCallers);
                data.put("affectedEntryPoints", affectedEntryPoints);
                data.putAll(ImpactAnalyzer.buildImpactSummary(nodeId, directCallers, transitiveCallers, affectedEntryPoints));
                return data;
            });
        } catch (Exception e) {
            log.error("Impact analysis failed for {}", nodeId, e);
            return Map.of("nodeId", nodeId, "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeInstructionPatterns(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }

                List<Map<String, Object>> patterns = InstructionPatternAnalyzer.detectPatterns(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("patterns", patterns);
                data.putAll(InstructionPatternAnalyzer.buildInstructionSummary(patterns));
                return data;
            });
        } catch (Exception e) {
            log.error("Instruction pattern analysis failed", e);
            return Map.of("patterns", List.of(), "error", e.getMessage());
        }
    }

    // ==================== Round 23: Background Permission Datastructure Report ====================

    @Override
    public Map<String, Object> analyzeBackgroundTasks(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> tasks = BackgroundTaskAnalyzer.detectTasks(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("tasks", tasks);
                data.putAll(BackgroundTaskAnalyzer.buildSummary(tasks));
                return data;
            });
        } catch (Exception e) {
            log.error("Background task analysis failed", e);
            return Map.of("tasks", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzePermissionFlow(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> checks = PermissionFlowAnalyzer.findPermissionChecks(nodeNames);
                List<Map<String, Object>> apis = PermissionFlowAnalyzer.findProtectedApis(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("checks", checks);
                data.put("protectedApis", apis);
                data.putAll(PermissionFlowAnalyzer.buildPermissionSummary(checks, apis));
                return data;
            });
        } catch (Exception e) {
            log.error("Permission flow analysis failed", e);
            return Map.of("checks", List.of(), "protectedApis", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeDataStructures(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> structures = DataStructureTracker.detectStructures(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("structures", structures);
                data.putAll(DataStructureTracker.buildSummary(structures));
                return data;
            });
        } catch (Exception e) {
            log.error("Data structure analysis failed", e);
            return Map.of("structures", List.of(), "error", e.getMessage());
        }
    }

    // ==================== Round 24: Resource JNI Manifest ControlFlow ====================

    @Override
    public Map<String, Object> analyzeResourceRefs(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> resources = ResourceReferenceAnalyzer.findResourceRefs(nodeNames);
                List<Map<String, Object>> suspicious = ResourceReferenceAnalyzer.findSuspicious(resources);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("resources", resources);
                data.put("suspiciousResources", suspicious);
                data.putAll(ResourceReferenceAnalyzer.buildSummary(resources, suspicious));
                return data;
            });
        } catch (Exception e) {
            log.error("Resource reference analysis failed", e);
            return Map.of("resources", List.of(), "suspiciousResources", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeJniInteraction(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> nativeMethods = JniInteractionAnalyzer.findNativeMethods(nodeNames);
                List<Map<String, Object>> bridges = JniInteractionAnalyzer.findJniBridges(nodeNames);
                List<Map<String, Object>> dynamicRegs = JniInteractionAnalyzer.findDynamicRegistrations(nodeNames);
                List<Map<String, Object>> callbacks = JniInteractionAnalyzer.findCallbacks(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("nativeMethods", nativeMethods);
                data.put("jniBridges", bridges);
                data.put("dynamicRegistrations", dynamicRegs);
                data.put("callbacks", callbacks);
                data.putAll(JniInteractionAnalyzer.buildSummary(nativeMethods, bridges, dynamicRegs, callbacks));
                return data;
            });
        } catch (Exception e) {
            log.error("JNI interaction analysis failed", e);
            return Map.of("nativeMethods", List.of(), "jniBridges", List.of(),
                "dynamicRegistrations", List.of(), "callbacks", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeManifestDeep(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> components = ManifestDeepAnalyzer.analyzeComponents(nodeNames);
                List<Map<String, Object>> gaps = ManifestDeepAnalyzer.findPermissionGaps(nodeNames);
                List<Map<String, Object>> affinity = ManifestDeepAnalyzer.findTaskAffinityIssues(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("components", components);
                data.put("permissionGaps", gaps);
                data.put("taskAffinityIssues", affinity);
                data.putAll(ManifestDeepAnalyzer.buildSummary(components, gaps, affinity));
                return data;
            });
        } catch (Exception e) {
            log.error("Manifest deep analysis failed", e);
            return Map.of("components", List.of(), "permissionGaps", List.of(),
                "taskAffinityIssues", List.of(), "error", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> analyzeControlFlowFeatures(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
                Set<String> nodeNames = new HashSet<>();
                var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                    .formatted(projectFilter), params);
                while (result.hasNext()) {
                    nodeNames.add(result.next().get("name").asString(""));
                }
                List<Map<String, Object>> securityChecks = ControlFlowFeatureAnalyzer.detectSecurityChecks(nodeNames);
                List<Map<String, Object>> conditionalGates = ControlFlowFeatureAnalyzer.detectConditionalGates(nodeNames);
                List<Map<String, Object>> tryCatchOps = ControlFlowFeatureAnalyzer.detectTryCatchSensitiveOps(nodeNames);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("securityChecks", securityChecks);
                data.put("conditionalGates", conditionalGates);
                data.put("tryCatchSensitiveOps", tryCatchOps);
                data.putAll(ControlFlowFeatureAnalyzer.buildSummary(securityChecks, conditionalGates, tryCatchOps));
                return data;
            });
        } catch (Exception e) {
            log.error("Control flow feature analysis failed", e);
            return Map.of("securityChecks", List.of(), "conditionalGates", List.of(),
                "tryCatchSensitiveOps", List.of(), "error", e.getMessage());
        }
    }
}
