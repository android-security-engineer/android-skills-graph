#!/usr/bin/env python3
"""Render the Skills Knowledge Graph product feature tree and inject it into README.md.

This script is the single source of truth for the product's "what can it do" map. From one
nested data structure it emits two synchronized views, written into README.md between the
``<!-- FEATURE_TREE:START -->`` / ``<!-- FEATURE_TREE:END -->`` markers:

  1. A Mermaid ``mindmap`` block — GitHub renders it as a real, tree-shaped mind map.
  2. A Unicode tree (``├──`` / ``└──``) in a fenced code block — readable in any markdown
     viewer, terminal, or diff, even where Mermaid is unavailable.

Keeping both in code (not hand-edited markdown) means the README's feature map can never
silently drift from reality — refresh it by re-running the script, and gate it in CI with
``--check``.

Usage:
    python3 scripts/feature_tree.py            # print the generated block to stdout (preview)
    python3 scripts/feature_tree.py --write    # inject/update the block in README.md
    python3 scripts/feature_tree.py --check     # exit 1 if README.md is out of date (CI guard)
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = "Skills Knowledge Graph"

# The feature tree. A node is either a bare string (leaf) or an (label, [children]) tuple.
# Grouped by capability domain; kept faithful to the actual code (CLAUDE.md is authoritative),
# NOT the stale "APK reverse-engineering" framing in the old README prose.
TREE = (
    ROOT,
    [
        (
            "🧩 Graph Data Modeling",
            [
                ("Node types (5)", ["Skill", "Category", "Tool", "Concept", "Parameter"]),
                (
                    "Edge types (8)",
                    [
                        "DEPENDS_ON / EXTENDS / IMPLEMENTS",
                        "USES_TOOL / BELONGS_TO / REQUIRES_PARAM",
                        "CONFLICTS_WITH / COMPLEMENTS (symmetric)",
                    ],
                ),
                (
                    "Relation semantics",
                    [
                        "Directional vs symmetric (RelationSemantics)",
                        "Strength to numeric weight 0..1 (RelationStrength)",
                        "Weighted transitive pathStrength (decay)",
                    ],
                ),
                (
                    "Knowledge-base layer",
                    [
                        "Project hub + CONTAINS ownership",
                        "KB to KB relations",
                        "Cross-KB node links",
                        "projectId isolation (anti-leak traversal)",
                    ],
                ),
            ],
        ),
        (
            "🔍 Graph Query & Traversal",
            [
                "Stats, node browsing & search",
                "Neighbors / call chain / callers",
                "Shortest path / reachability / hierarchy",
                "Full graph / export / batch query",
            ],
        ),
        (
            "🛠️ Skill Relation Analysis",
            [
                "Dependencies / conflicts / complements",
                "Substitutes / impact analysis",
                "Coverage & category breakdown",
                "Weighted dependency strength",
            ],
        ),
        (
            "🛡️ Security & RE Analysis",
            [
                "Malware scan / secret extraction",
                "Anti-RE & framework detection",
                "Entry points / JNI interaction / background",
                "Security assessment & coverage",
            ],
        ),
        (
            "📚 Knowledge Base Management",
            [
                "CRUD + async import (JSON/YAML)",
                "KB relations & cross-KB links",
                "Import-time cross_project links",
            ],
        ),
        (
            "🔌 Integration & UI",
            [
                ("REST API", ["3 controllers @ /api/v1", "ApiResponse envelope", "Swagger UI"]),
                ("MCP Server", ["26 tools proxying REST", "Claude / agent integration"]),
                ("Web Frontend", ["35 pages", "AntV G6 graph visualization"]),
            ],
        ),
        (
            "🤖 Bundled Dataset",
            [
                "Android RE knowledge graph (~145 nodes, 68 skills)",
                "Dev + reverse-engineering domains",
                "Auto-seeding on startup",
            ],
        ),
    ],
)

START = "<!-- FEATURE_TREE:START -->"
END = "<!-- FEATURE_TREE:END -->"


def as_node(x):
    """Normalize a leaf string or (label, children) tuple into a (label, children) pair."""
    if isinstance(x, str):
        return x, []
    label, children = x
    return label, children


def mermaid_label(s: str) -> str:
    """Make a label safe for a Mermaid mindmap node.

    Bare parentheses are shape syntax in Mermaid and break the parser, so ``(5)`` becomes
    ``x5`` and other parens are dropped. A spaced `` / `` separator reads as a middot, but
    path slashes (``/api/v1``) are kept intact.
    """
    s = re.sub(r"\((\d+)\)", r"x\1", s)     # "(5)" -> "x5"
    s = s.replace("(", "").replace(")", "")  # drop any remaining parens
    s = s.replace(" / ", " · ")              # separator slashes -> middot; path slashes kept
    return re.sub(r"\s+", " ", s).strip()


def render_mermaid(node) -> str:
    label, children = as_node(node)
    lines = ["mindmap", f"  root(({label}))"]
    for child in children:
        _mermaid_rec(child, 2, lines)
    return "\n".join(lines)


def _mermaid_rec(node, depth, lines):
    label, children = as_node(node)
    lines.append("  " * depth + mermaid_label(label))
    for child in children:
        _mermaid_rec(child, depth + 1, lines)


def render_unicode(node) -> str:
    label, children = as_node(node)
    lines = [label]
    kids = [as_node(c) for c in children]
    for i, child in enumerate(kids):
        _unicode_rec(child, "", i == len(kids) - 1, lines)
    return "\n".join(lines)


def _unicode_rec(node, prefix, last, lines):
    label, children = node
    lines.append(prefix + ("└── " if last else "├── ") + label)
    kids = [as_node(c) for c in children]
    extension = "    " if last else "│   "
    for i, child in enumerate(kids):
        _unicode_rec(child, prefix + extension, i == len(kids) - 1, lines)


def build_block() -> str:
    mermaid = render_mermaid(TREE)
    unicode_tree = render_unicode(TREE)
    return (
        f"{START}\n"
        "<!-- Generated by scripts/feature_tree.py — do not edit by hand; re-run the script to refresh. -->\n\n"
        "```mermaid\n"
        f"{mermaid}\n"
        "```\n\n"
        "<details>\n"
        "<summary>📋 Feature tree (text view)</summary>\n\n"
        "```text\n"
        f"{unicode_tree}\n"
        "```\n\n"
        "</details>\n"
        f"{END}"
    )


def inject(text: str) -> str:
    """Return README text with the feature-tree block inserted or refreshed."""
    block = build_block()
    if START in text and END in text:
        pattern = re.escape(START) + r".*?" + re.escape(END)
        return re.sub(pattern, lambda _: block, text, flags=re.S)

    # No markers yet: replace the existing "## ... Features ..." section wholesale (it is stale),
    # running up to the next "## " heading.
    section = "## ✨ Features\n\n" + block + "\n"
    m = re.search(r"\n## [^\n]*Features[^\n]*\n.*?(?=\n## )", text, flags=re.S)
    if m:
        return text[: m.start() + 1] + section + text[m.end():]
    return text.rstrip() + "\n\n" + section


def main() -> None:
    parser = argparse.ArgumentParser(description="Render the product feature tree into README.md")
    parser.add_argument("--write", action="store_true", help="inject/update the block in README.md")
    parser.add_argument("--check", action="store_true", help="exit 1 if README.md is out of date")
    args = parser.parse_args()

    readme = Path(__file__).resolve().parent.parent / "README.md"
    text = readme.read_text(encoding="utf-8")
    updated = inject(text)

    if args.check:
        if updated != text:
            print("README.md feature tree is out of date — run: python3 scripts/feature_tree.py --write")
            sys.exit(1)
        print("README.md feature tree is up to date.")
        return

    if args.write:
        readme.write_text(updated, encoding="utf-8")
        print(f"Updated {readme}")
    else:
        print(build_block())


if __name__ == "__main__":
    main()
