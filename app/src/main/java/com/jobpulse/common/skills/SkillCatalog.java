package com.jobpulse.common.skills;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** The skill dictionary loaded once from {@code skill-aliases.json}. */
@Component
public class SkillCatalog {

    private final List<SkillEntry> entries;
    private final Map<String, SkillEntry> byAlias;

    public SkillCatalog(ObjectMapper objectMapper) {
        JsonNode root = read(objectMapper);
        List<SkillEntry> loaded = new ArrayList<>();
        Map<String, SkillEntry> aliases = new HashMap<>();
        for (JsonNode node : root) {
            List<String> aliasList = new ArrayList<>();
            node.path("aliases").forEach(alias -> aliasList.add(alias.asText()));
            SkillEntry entry = new SkillEntry(node.get("name").asText(), node.get("category").asText(), aliasList);
            loaded.add(entry);
            aliases.put(key(entry.name()), entry);
            for (String alias : entry.aliases()) {
                aliases.put(key(alias), entry);
            }
        }
        this.entries = List.copyOf(loaded);
        this.byAlias = Map.copyOf(aliases);
    }

    public List<SkillEntry> entries() {
        return entries;
    }

    public Optional<SkillEntry> find(String raw) {
        return raw == null ? Optional.empty() : Optional.ofNullable(byAlias.get(key(raw)));
    }

    private static JsonNode read(ObjectMapper objectMapper) {
        try (InputStream in = new ClassPathResource("skill-aliases.json").getInputStream()) {
            return objectMapper.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("skill-aliases.json could not be read", e);
        }
    }

    static String key(String raw) {
        return raw.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
