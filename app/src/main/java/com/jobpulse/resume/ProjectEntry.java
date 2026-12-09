package com.jobpulse.resume;

import java.util.List;

public record ProjectEntry(String name, List<String> techStack, String summary, List<String> bullets) {

    public ProjectEntry {
        techStack = techStack == null ? List.of() : List.copyOf(techStack);
        bullets = bullets == null ? List.of() : List.copyOf(bullets);
    }
}
