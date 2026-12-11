package com.jobpulse.common.skills;

import java.util.List;

/** One canonical skill from the dictionary, with the spellings it is written as. */
public record SkillEntry(String name, String category, List<String> aliases) {

    public SkillEntry {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }
}
