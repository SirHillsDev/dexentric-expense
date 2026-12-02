package com.dexentric.expense.agent;

import com.dexentric.expense.agent.ToolSpec.Field;
import com.dexentric.expense.common.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Checks tool arguments before anything runs. Tool inputs come from an AI model, so they are untrusted.
 * Rejects unknown fields, missing required fields, wrong types, and out-of-range values.
 * Collects every problem and returns them together in one 400.
 */
@Component
public class ArgumentValidator {

    /** Returns the arguments converted to typed values (UUID, BigDecimal, String). Throws 400 if any check fails. */
    public Map<String, Object> validate(ToolSpec tool, Map<String, Object> raw) {
        List<String> errors = new ArrayList<>();
        Set<String> known = tool.fields().stream().map(Field::name).collect(Collectors.toSet());

        for (String key : raw.keySet()) {
            if (!known.contains(key)) {
                errors.add("unknown argument '" + key + "'");
            }
        }

        Map<String, Object> typed = new LinkedHashMap<>();
        for (Field field : tool.fields()) {
            Object value = raw.get(field.name());
            if (value == null) {
                if (field.required()) {
                    errors.add("missing required argument '" + field.name() + "'");
                }
                continue; // optional and absent: nothing to check
            }
            Object converted = convert(field, value, errors);
            if (converted != null) {
                typed.put(field.name(), converted);
            }
        }

        if (!errors.isEmpty()) {
            throw new BadRequestException(String.join("; ", errors));
        }
        return typed;
    }

    // Checks one value against its field spec. Adds a message to errors and returns null if it is wrong.
    private Object convert(Field field, Object value, List<String> errors) {
        switch (field.type()) {
            case ID -> {
                if (value instanceof String s) {
                    try {
                        return UUID.fromString(s);
                    } catch (IllegalArgumentException e) {
                        errors.add("'" + field.name() + "' must be a UUID");
                        return null;
                    }
                }
                errors.add("'" + field.name() + "' must be a UUID string");
                return null;
            }
            case NUMBER -> {
                // Boolean and String are not Number, so they are rejected here.
                if (!(value instanceof Number n)) {
                    errors.add("'" + field.name() + "' must be a number");
                    return null;
                }
                BigDecimal number = new BigDecimal(n.toString());
                if (field.positive() && number.signum() <= 0) {
                    errors.add("'" + field.name() + "' must be greater than zero");
                    return null;
                }
                return number;
            }
            case STRING -> {
                if (!(value instanceof String s)) {
                    errors.add("'" + field.name() + "' must be a string");
                    return null;
                }
                if (field.required() && s.isBlank()) {
                    errors.add("'" + field.name() + "' must not be blank");
                    return null;
                }
                if (field.maxLength() != null && s.length() > field.maxLength()) {
                    errors.add("'" + field.name() + "' must be at most " + field.maxLength() + " characters");
                    return null;
                }
                if (field.allowedValues() != null && !field.allowedValues().contains(s)) {
                    errors.add("'" + field.name() + "' must be one of: " + String.join(", ", field.allowedValues()));
                    return null;
                }
                return s;
            }
        }
        return null;
    }
}
