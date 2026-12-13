package com.jobpulse.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;

/** Shared JSON handling for the providers: envelope-safe mapper and fence-tolerant parsing. */
final class AiJson {

    private AiJson() {
    }

    static ObjectMapper mapper(ObjectMapper base) {
        return base.copy()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(DeserializationFeature.ACCEPT_FLOAT_AS_INT, true);
    }

    static <T> T parse(String content, Class<T> type, ObjectMapper mapper) {
        if (content == null || content.isBlank()) {
            throw new InvalidAiResponseException("The provider returned an empty answer.");
        }
        String json = content.strip();
        if (json.startsWith("```")) {
            int firstLine = json.indexOf('\n');
            json = firstLine < 0 ? json : json.substring(firstLine + 1);
            if (json.endsWith("```")) {
                json = json.substring(0, json.length() - 3);
            }
            json = json.strip();
        }
        try {
            com.fasterxml.jackson.databind.JsonNode tree = mapper.readTree(json);
            normalize(tree);
            return mapper.treeToValue(tree, type);
        } catch (JsonMappingException e) {
            // Field path only: Jackson messages can embed the offending resume-derived value.
            throw new InvalidAiResponseException(
                    "The provider did not return a valid profile at " + fieldPath(e) + ".");
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new InvalidAiResponseException("The provider did not return a valid profile.");
        }
    }

    // Models habitually return skills as plain strings ("Java") and numbers with units ("24 months").
    // Normalize those shapes to the binding target instead of rejecting the whole profile.
    private static void normalize(com.fasterxml.jackson.databind.JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isArray()) {
            node.forEach(AiJson::normalize);
            return;
        }
        if (!node.isObject()) {
            return;
        }
        com.fasterxml.jackson.databind.node.ObjectNode obj = (com.fasterxml.jackson.databind.node.ObjectNode) node;
        normalizeSkills(obj);
        for (String field : List.of("techStack", "targetTitles", "searchKeywords", "preferredLocations")) {
            splitStringList(obj, field, ",");
        }
        splitStringList(obj, "bullets", "\n");
        for (String field : List.of("totalExperienceMonths", "months", "startYear", "endYear")) {
            leadingInt(obj, field);
        }
        obj.elements().forEachRemaining(AiJson::normalize);
    }

    // Skill's constructor rejects unknown category/level values, so AI output is sanitized here:
    // plain strings become {name}, unknown categories/levels map to safe defaults, nameless entries drop.
    private static void normalizeSkills(com.fasterxml.jackson.databind.node.ObjectNode obj) {
        com.fasterxml.jackson.databind.JsonNode skills = obj.get("skills");
        if (skills == null || !skills.isArray()) {
            return;
        }
        com.fasterxml.jackson.databind.node.ArrayNode cleaned =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        for (com.fasterxml.jackson.databind.JsonNode element : skills) {
            String name = element.isTextual() ? element.asText()
                    : element.isObject() ? element.path("name").asText("") : "";
            if (name == null || name.isBlank()) {
                continue;
            }
            com.fasterxml.jackson.databind.node.ObjectNode skill =
                    com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
            skill.put("name", name.strip());
            skill.put("category", validCategory(
                    element.isObject() ? element.path("category").asText(null) : null));
            skill.put("level", validLevel(element.isObject() ? element.path("level").asText(null) : null));
            skill.put("evidence", element.isObject() ? element.path("evidence").asText("") : "");
            cleaned.add(skill);
        }
        obj.set("skills", cleaned);
    }

    private static String validCategory(String raw) {
        if (raw == null) {
            return "concept";
        }
        return switch (raw.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "language", "languages", "programming language", "programming languages" -> "language";
            case "framework", "frameworks" -> "framework";
            case "database", "databases", "data" -> "database";
            case "cloud" -> "cloud";
            case "tool", "tools", "devops" -> "tool";
            case "soft", "soft skill", "soft skills" -> "soft";
            default -> "concept";
        };
    }

    private static String validLevel(String raw) {
        if (raw == null) {
            return "intermediate";
        }
        return switch (raw.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "advanced", "expert", "proficient", "experienced", "senior" -> "advanced";
            case "beginner", "basic", "entry level", "entry-level" -> "beginner";
            default -> "intermediate";
        };
    }

    private static void splitStringList(com.fasterxml.jackson.databind.node.ObjectNode obj, String field,
            String separator) {
        com.fasterxml.jackson.databind.JsonNode value = obj.get(field);
        if (value == null || !value.isTextual()) {
            return;
        }
        com.fasterxml.jackson.databind.node.ArrayNode array =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        for (String part : value.asText().split(java.util.regex.Pattern.quote(separator))) {
            if (!part.isBlank()) {
                array.add(part.strip());
            }
        }
        obj.set(field, array);
    }

    private static void leadingInt(com.fasterxml.jackson.databind.node.ObjectNode obj, String field) {
        com.fasterxml.jackson.databind.JsonNode value = obj.get(field);
        if (value == null || !value.isTextual()) {
            return;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("-?\\d+").matcher(value.asText());
        if (matcher.find()) {
            obj.put(field, Integer.parseInt(matcher.group()));
        }
    }

    private static String fieldPath(JsonMappingException e) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference ref : e.getPath()) {
            if (ref.getFieldName() != null) {
                if (path.length() > 0) {
                    path.append('.');
                }
                path.append(ref.getFieldName());
            } else if (ref.getIndex() >= 0) {
                path.append('[').append(ref.getIndex()).append(']');
            }
        }
        return path.length() == 0 ? "<root>" : path.toString();
    }
}
