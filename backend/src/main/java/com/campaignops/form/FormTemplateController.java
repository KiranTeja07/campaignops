package com.campaignops.form;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campaignops.form.FormTemplateDtos.FormTemplateRequest;
import com.campaignops.form.FormTemplateDtos.FormTemplateView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/form-templates")
public class FormTemplateController {

    private final FormTemplateService service;

    public FormTemplateController(FormTemplateService service) {
        this.service = service;
    }

    @GetMapping
    public List<FormTemplateView> list() {
        return service.findAll().stream().map(FormTemplateView::of).toList();
    }

    @GetMapping("/{code}")
    public FormTemplateView get(@PathVariable String code) {
        return FormTemplateView.of(service.get(code));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public FormTemplateView create(@Valid @RequestBody FormTemplateRequest request) {
        return FormTemplateView.of(service.create(request));
    }

    @PutMapping("/{code}")
    @PreAuthorize("hasRole('ADMIN')")
    public FormTemplateView update(@PathVariable String code, @Valid @RequestBody FormTemplateRequest request) {
        return FormTemplateView.of(service.update(code, request));
    }
}
