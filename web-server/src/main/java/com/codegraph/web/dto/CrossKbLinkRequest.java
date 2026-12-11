package com.codegraph.web.dto;

/**
 * Request body for linking two nodes that live in different knowledge bases.
 * Both endpoints must already exist; the link is tagged {@code crossKb=true} and is
 * excluded from single-KB edge statistics. {@code type} null/blank falls back to
 * {@code RELATES_TO}.
 */
public record CrossKbLinkRequest(String sourceProjectId, String sourceId,
                                 String targetProjectId, String targetId,
                                 String type, String description) {
}
