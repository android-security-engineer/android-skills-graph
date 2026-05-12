package com.skillsgraph.importer;

import java.util.ArrayList;
import java.util.List;

public class SkillSchemaValidator {

    public static List<String> validate(SkillDefinition def) {
        List<String> errors = new ArrayList<>();
        if (def.id() == null || def.id().isBlank()) {
            errors.add("Skill id is required");
        }
        if (def.name() == null || def.name().isBlank()) {
            errors.add("Skill name is required");
        }
        if (def.category() == null || def.category().isBlank()) {
            errors.add("Skill category is required");
        }
        if (def.relations() != null) {
            for (RelationDefinition rel : def.relations()) {
                if (rel.type() == null || rel.type().isBlank()) {
                    errors.add("Relation type is required for relation in skill: " + def.id());
                }
                if (rel.target() == null || rel.target().isBlank()) {
                    errors.add("Relation target is required for relation in skill: " + def.id());
                }
            }
        }
        return errors;
    }
}
