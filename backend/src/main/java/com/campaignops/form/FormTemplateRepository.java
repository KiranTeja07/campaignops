package com.campaignops.form;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FormTemplateRepository extends JpaRepository<FormTemplate, Long> {

    Optional<FormTemplate> findByCode(String code);

    boolean existsByCode(String code);

    List<FormTemplate> findAllByOrderByName();
}
