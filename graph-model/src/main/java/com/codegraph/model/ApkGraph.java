package com.codegraph.model;

import com.codegraph.model.edges.BaseEdge;
import java.util.List;

public record ApkGraph(
    String apkName,
    List<BaseNode> nodes,
    List<BaseEdge> edges,
    String parsedAt
) {}
