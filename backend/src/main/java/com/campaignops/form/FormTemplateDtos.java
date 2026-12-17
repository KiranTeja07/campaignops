package com.campaignops.form;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class FormTemplateDtos {

    private FormTemplateDtos() {
    }

    public record FormTemplateView(Long id, String code, String name, String description,
                                   List<FormField> fields, boolean active, int version, Instant updatedAt) {

        public static FormTemplateView of(FormTemplate t) {
            return new FormTemplateView(t.getId(), t.getCode(), t.getName(), t.getDescription(),
                    t.getFields(), t.isActive(), t.getVersion(), t.getUpdatedAt());
        }
    }

    public record FormTemplateRequest(
            @NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,39}$", message = "must be UPPER_SNAKE_CASE") String code,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            @NotEmpty List<@Valid FormField> fields,
            Boolean active) {
    }
}
