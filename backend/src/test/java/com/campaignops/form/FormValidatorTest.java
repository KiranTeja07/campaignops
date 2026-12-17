package com.campaignops.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.campaignops.common.FieldViolation;

class FormValidatorTest {

    private final FormValidator validator = new FormValidator();

    private final FormTemplate promo = new FormTemplate("PROMOTION", "Promotion", null, List.of(
            new FormField("discountType", "Discount type", FieldType.SELECT, true,
                    List.of("Percentage", "Flat amount"), null, null, null, null, null, null),
            new FormField("discountValue", "Discount value", FieldType.NUMBER, true, null, 1d, 100d, null, null, null, null),
            new FormField("couponCode", "Coupon code", FieldType.TEXT, true, null, null, null, 16, "^[A-Z0-9]{4,16}$", null, null),
            new FormField("channels", "Channels", FieldType.MULTISELECT, false, List.of("Web", "App"), null, null, null, null, null, null),
            new FormField("contact", "Contact", FieldType.EMAIL, false, null, null, null, null, null, null, null),
            new FormField("launch", "Launch date", FieldType.DATE, false, null, null, null, null, null, null, null),
            new FormField("stackable", "Stackable", FieldType.CHECKBOX, false, null, null, null, null, null, null, null)));

    @Test
    void validCompleteFormHasNoViolations() {
        Map<String, Object> data = Map.of("discountType", "Percentage", "discountValue", 25, "couponCode", "SPRING25",
                "channels", List.of("Web"), "contact", "promo@example.com", "launch", "2027-03-01", "stackable", false);
        assertThat(validator.validate(promo, data, true)).isEmpty();
    }

    @Test
    void draftsMayOmitRequiredFieldsButSubmissionsMayNot() {
        Map<String, Object> partial = Map.of("discountType", "Percentage");
        assertThat(validator.validate(promo, partial, false)).isEmpty();
        assertThat(fields(validator.validate(promo, partial, true)))
                .containsExactly("formData.discountValue", "formData.couponCode");
    }

    @Test
    void blankStringsAndEmptyListsCountAsMissing() {
        Map<String, Object> data = new HashMap<>(Map.of("discountType", "Percentage", "discountValue", 5));
        data.put("couponCode", "   ");
        assertThat(fields(validator.validate(promo, data, true))).containsExactly("formData.couponCode");
    }

    @Test
    void typeAndConstraintViolationsAreReportedPerField() {
        Map<String, Object> data = Map.of(
                "discountType", "Free stuff",
                "discountValue", 150,
                "couponCode", "lowercase",
                "channels", List.of("Web", "Fax"),
                "contact", "not-an-email",
                "launch", "next tuesday",
                "stackable", "yes");
        List<FieldViolation> violations = validator.validate(promo, data, true);
        assertThat(fields(violations)).containsExactly("formData.discountType", "formData.discountValue",
                "formData.couponCode", "formData.channels", "formData.contact", "formData.launch", "formData.stackable");
        assertThat(violations.get(1).message()).isEqualTo("Discount value must be at most 100");
    }

    @Test
    void numericStringsAreAcceptedForNumberFields() {
        Map<String, Object> data = Map.of("discountType", "Percentage", "discountValue", "12.5", "couponCode", "ABCD");
        assertThat(validator.validate(promo, data, true)).isEmpty();
    }

    @Test
    void unknownKeysAreRejected() {
        Map<String, Object> data = Map.of("discountType", "Percentage", "hackerField", "x");
        assertThat(fields(validator.validate(promo, data, false))).containsExactly("formData.hackerField");
    }

    @Test
    void templateDefinitionChecksCatchAuthoringMistakes() {
        List<FormField> bad = List.of(
                new FormField("a", "A", FieldType.TEXT, false, null, null, null, null, "[unclosed", null, null),
                new FormField("a", "A again", FieldType.SELECT, false, List.of(), null, null, null, null, null, null),
                new FormField("n", "N", FieldType.NUMBER, false, null, 10d, 1d, null, null, null, null));
        assertThat(fields(validator.validateDefinition(bad)))
                .containsExactly("fields[0].pattern", "fields[1].key", "fields[1].options", "fields[2].min");
        assertThat(fields(validator.validateDefinition(List.of()))).containsExactly("fields");
    }

    private static List<String> fields(List<FieldViolation> violations) {
        return violations.stream().map(FieldViolation::field).toList();
    }
}
