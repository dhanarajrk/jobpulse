package com.jobpulse.resume;

import java.util.Set;

public record Skill(String name, String category, String level, String evidence) {

    private static final Set<String> CATEGORIES =
            Set.of("language", "framework", "database", "cloud", "tool", "concept", "soft");
    private static final Set<String> LEVELS = Set.of("beginner", "intermediate", "advanced");

    public Skill {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A skill needs a name.");
        }
        if (!CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Unknown skill category: " + category);
        }
        if (!LEVELS.contains(level)) {
            throw new IllegalArgumentException("Unknown skill level: " + level);
        }
    }
}
