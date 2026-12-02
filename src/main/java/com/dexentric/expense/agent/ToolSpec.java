package com.dexentric.expense.agent;

import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.user.Role;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Internal description of one tool: its argument fields, which roles may call it, and the code to run.
 * From this one object we build the public catalogue entry AND the strict argument check, so they cannot drift apart.
 */
public record ToolSpec(String name, String description, List<Field> fields, Set<Role> allowedRoles, Handler handler) {

    /** The code a tool runs once its arguments have been checked and converted to typed values. */
    public interface Handler {
        Object handle(AuthenticatedUser actor, Map<String, Object> args);
    }

    /** The JSON type of an argument. ID is a UUID written as a string. */
    public enum Type { STRING, NUMBER, ID }

    /**
     * One argument.
     * @param maxLength      for strings, the longest allowed length (null = no limit)
     * @param allowedValues  for strings, the only allowed values (null = any)
     * @param positive       for numbers, must be greater than zero
     */
    public record Field(String name, Type type, boolean required, String description,
                        Integer maxLength, List<String> allowedValues, boolean positive) {

        public static Field id(String name, String description) {
            return new Field(name, Type.ID, true, description, null, null, false);
        }

        public static Field text(String name, String description, boolean required, int maxLength) {
            return new Field(name, Type.STRING, required, description, maxLength, null, false);
        }

        public static Field choice(String name, String description, boolean required, List<String> values) {
            return new Field(name, Type.STRING, required, description, null, values, false);
        }

        public static Field amount(String name, String description) {
            return new Field(name, Type.NUMBER, true, description, null, null, true);
        }
    }

    /** Builds the JSON-Schema-style description that is sent to the caller in the catalogue. */
    public ToolDefinition definition() {
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new java.util.ArrayList<>();
        for (Field f : fields) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("description", f.description());
            switch (f.type()) {
                case STRING -> p.put("type", "string");
                case NUMBER -> {
                    p.put("type", "number");
                    if (f.positive()) {
                        p.put("exclusiveMinimum", 0);
                    }
                }
                case ID -> {
                    p.put("type", "string");
                    p.put("format", "uuid");
                }
            }
            if (f.maxLength() != null) {
                p.put("maxLength", f.maxLength());
            }
            if (f.allowedValues() != null) {
                p.put("enum", f.allowedValues());
            }
            properties.put(f.name(), p);
            if (f.required()) {
                required.add(f.name());
            }
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false); // unknown arguments are rejected
        return new ToolDefinition(name, description, schema);
    }
}
