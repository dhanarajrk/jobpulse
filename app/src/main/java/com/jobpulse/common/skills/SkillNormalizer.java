package com.jobpulse.common.skills;

import org.springframework.stereotype.Component;

/** Maps a written skill name ("Springboot", "NodeJS") to its canonical name. */
@Component
public class SkillNormalizer {

    private final SkillCatalog catalog;

    public SkillNormalizer(SkillCatalog catalog) {
        this.catalog = catalog;
    }

    public String normalize(String raw) {
        return catalog.find(raw).map(SkillEntry::name).orElse(null);
    }
}
