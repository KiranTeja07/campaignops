package com.campaignops.form;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One field of a dynamic campaign form. {@code min}/{@code max} bound NUMBER values;
 * {@code maxLength} and {@code pattern} apply to text-like fields.
 */
public record FormField(
        @NotBlank @Pattern(regexp = "^[a-z][a-zA-Z0-9]{0,39}$", message = "must be camelCase, starting with a letter")
        String key,
        @NotBlank @Size(max = 80) String label,
        @NotNull FieldType type,
        boolean required,
        List<String> options,
        Double min,
        Double max,
        Integer maxLength,
        String pattern,
        String placeholder,
        String helpText) {

    public List<String> optionsOrEmpty() {
        return options == null ? List.of() : options;
    }
}
