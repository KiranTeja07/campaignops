package com.campaignops.common;

import java.util.List;

public class ValidationFailedException extends RuntimeException {

    private final transient List<FieldViolation> violations;

    public ValidationFailedException(String message, List<FieldViolation> violations) {
        super(message);
        this.violations = List.copyOf(violations);
    }

    public ValidationFailedException(String field, String message) {
        this(message, List.of(new FieldViolation(field, message)));
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }
}
