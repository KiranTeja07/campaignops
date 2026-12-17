package com.campaignops.form;

public enum FieldType {
    TEXT,
    TEXTAREA,
    NUMBER,
    DATE,
    EMAIL,
    SELECT,
    MULTISELECT,
    CHECKBOX;

    public boolean hasOptions() {
        return this == SELECT || this == MULTISELECT;
    }
}
