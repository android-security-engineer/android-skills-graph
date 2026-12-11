package com.codegraph.model;

import com.codegraph.model.edges.BaseEdge;
import java.util.List;

public record SkillGraph(
    String projectName,
    List<BaseNode> nodes,
    List<BaseEdge> edges,
    List<CrossKbLink> crossKbLinks,
    String importedAt
) {}
