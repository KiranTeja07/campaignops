package com.campaignops.form;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.springframework.stereotype.Component;

import com.campaignops.common.FieldViolation;

/**
 * Validates dynamic form values against a {@link FormTemplate}. Drafts may be incomplete, so
 * required-field checks are only enforced when {@code enforceRequired} is set (on submission).
 * Field keys in violations are prefixed with {@code formData.} to match the request payload.
 */
@Component
public class FormValidator {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public List<FieldViolation> validate(FormTemplate template, Map<String, Object> data, boolean enforceRequired) {
        Map<String, Object> values = data == null ? Map.of() : data;
        List<FieldViolation> violations = new ArrayList<>();
        Set<String> knownKeys = new HashSet<>();

        for (FormField field : template.getFields()) {
            knownKeys.add(field.key());
            Object value = values.get(field.key());
            if (isEmpty(value)) {
                if (enforceRequired && field.required()) {
                    violations.add(violation(field, "is required"));
                }
                continue;
            }
            String error = checkValue(field, value);
            if (error != null) {
                violations.add(violation(field, error));
            }
        }

        values.keySet().stream()
                .filter(key -> !knownKeys.contains(key))
                .sorted()
                .forEach(key -> violations.add(new FieldViolation("formData." + key,
                        "is not a field of the " + template.getCode() + " form")));
        return violations;
    }

    /** Checks that an admin-authored template is internally consistent. */
    public List<FieldViolation> validateDefinition(List<FormField> fields) {
        List<FieldViolation> violations = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            FormField f = fields.get(i);
            String path = "fields[" + i + "]";
            if (!keys.add(f.key())) {
                violations.add(new FieldViolation(path + ".key", "duplicate key '" + f.key() + "'"));
            }
            if (f.type().hasOptions() && f.optionsOrEmpty().isEmpty()) {
                violations.add(new FieldViolation(path + ".options", "at least one option is required"));
            }
            if (f.min() != null && f.max() != null && f.min() > f.max()) {
                violations.add(new FieldViolation(path + ".min", "must not exceed max"));
            }
            if (f.pattern() != null && !f.pattern().isBlank()) {
                try {
                    Pattern.compile(f.pattern());
                } catch (PatternSyntaxException e) {
                    violations.add(new FieldViolation(path + ".pattern", "is not a valid regular expression"));
                }
            }
        }
        if (fields.isEmpty()) {
            violations.add(new FieldViolation("fields", "a template needs at least one field"));
        }
        return violations;
    }

    private String checkValue(FormField field, Object value) {
        return switch (field.type()) {
            case TEXT, TEXTAREA -> checkText(field, value);
            case EMAIL -> !(value instanceof String s) || !EMAIL.matcher(s).matches()
                    ? "must be a valid email address" : checkText(field, value);
            case NUMBER -> checkNumber(field, value);
            case DATE -> checkDate(value);
            case CHECKBOX -> value instanceof Boolean ? null : "must be true or false";
            case SELECT -> value instanceof String s && field.optionsOrEmpty().contains(s)
                    ? null : "must be one of " + field.optionsOrEmpty();
            case MULTISELECT -> checkMultiSelect(field, value);
        };
    }

    private String checkText(FormField field, Object value) {
        if (!(value instanceof String s)) {
            return "must be text";
        }
        if (field.maxLength() != null && s.length() > field.maxLength()) {
            return "must be at most " + field.maxLength() + " characters";
        }
        if (field.pattern() != null && !field.pattern().isBlank() && !s.matches(field.pattern())) {
            return "has an invalid format";
        }
        return null;
    }

    private String checkNumber(FormField field, Object value) {
        BigDecimal number;
        try {
            number = value instanceof Number n ? new BigDecimal(n.toString()) : new BigDecimal(value.toString());
        } catch (NumberFormatException e) {
            return "must be a number";
        }
        if (field.min() != null && number.compareTo(BigDecimal.valueOf(field.min())) < 0) {
            return "must be at least " + formatBound(field.min());
        }
        if (field.max() != null && number.compareTo(BigDecimal.valueOf(field.max())) > 0) {
            return "must be at most " + formatBound(field.max());
        }
        return null;
    }

    private String checkDate(Object value) {
        if (!(value instanceof String s)) {
            return "must be a date (yyyy-MM-dd)";
        }
        try {
            LocalDate.parse(s);
            return null;
        } catch (DateTimeParseException e) {
            return "must be a date (yyyy-MM-dd)";
        }
    }

    private String checkMultiSelect(FormField field, Object value) {
        if (!(value instanceof Collection<?> selected)) {
            return "must be a list of options";
        }
        for (Object item : selected) {
            if (!(item instanceof String s) || !field.optionsOrEmpty().contains(s)) {
                return "contains an unknown option '" + item + "'";
            }
        }
        return null;
    }

    private static boolean isEmpty(Object value) {
        return value == null
                || (value instanceof String s && s.isBlank())
                || (value instanceof Collection<?> c && c.isEmpty());
    }

    private static FieldViolation violation(FormField field, String message) {
        return new FieldViolation("formData." + field.key(), field.label() + " " + message);
    }

    private static String formatBound(double bound) {
        return bound == Math.rint(bound) ? String.valueOf((long) bound) : String.valueOf(bound);
    }
}
