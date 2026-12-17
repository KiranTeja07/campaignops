package com.campaignops.form;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.common.FieldViolation;
import com.campaignops.common.NotFoundException;
import com.campaignops.common.ValidationFailedException;
import com.campaignops.form.FormTemplateDtos.FormTemplateRequest;

@Service
@Transactional(readOnly = true)
public class FormTemplateService {

    private final FormTemplateRepository templates;
    private final FormValidator validator;

    public FormTemplateService(FormTemplateRepository templates, FormValidator validator) {
        this.templates = templates;
        this.validator = validator;
    }

    public List<FormTemplate> findAll() {
        return templates.findAllByOrderByName();
    }

    public Map<String, FormTemplate> byCode() {
        return templates.findAll().stream().collect(Collectors.toMap(FormTemplate::getCode, Function.identity()));
    }

    public FormTemplate get(String code) {
        return templates.findByCode(code).orElseThrow(() -> new NotFoundException("Form template", code));
    }

    @Transactional
    public FormTemplate create(FormTemplateRequest request) {
        if (templates.existsByCode(request.code())) {
            throw new ValidationFailedException("code", "A template with code " + request.code() + " already exists");
        }
        assertValidDefinition(request.fields());
        return templates.save(new FormTemplate(request.code(), request.name(), request.description(), request.fields()));
    }

    @Transactional
    public FormTemplate update(String code, FormTemplateRequest request) {
        FormTemplate template = get(code);
        if (!code.equals(request.code())) {
            throw new ValidationFailedException("code", "Template code cannot be changed");
        }
        assertValidDefinition(request.fields());
        template.update(request.name(), request.description(), request.fields(),
                request.active() == null || request.active());
        return template;
    }

    private void assertValidDefinition(List<FormField> fields) {
        List<FieldViolation> violations = validator.validateDefinition(fields);
        if (!violations.isEmpty()) {
            throw new ValidationFailedException("Form template definition is invalid", violations);
        }
    }
}
