package com.campaignops.rule;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.campaignops.campaign.Priority;
import com.campaignops.campaign.Region;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class ApprovalRuleDtos {

    private ApprovalRuleDtos() {
    }

    public record ApprovalRuleView(Long id, String name, String description, int stepOrder, String approverGroup,
                                   Set<String> campaignTypes, Set<Region> regions, Set<Priority> priorities,
                                   BigDecimal minBudget, BigDecimal maxBudget, boolean active, Instant updatedAt) {

        public static ApprovalRuleView of(ApprovalRule r) {
            return new ApprovalRuleView(r.getId(), r.getName(), r.getDescription(), r.getStepOrder(),
                    r.getApproverGroup(), new TreeSet<>(r.getCampaignTypes()),
                    enums(r.getRegions(), Region.class), enums(r.getPriorities(), Priority.class),
                    r.getMinBudget(), r.getMaxBudget(), r.isActive(), r.getUpdatedAt());
        }

        private static <E extends Enum<E>> Set<E> enums(Set<String> names, Class<E> type) {
            TreeSet<E> out = new TreeSet<>();
            names.forEach(n -> out.add(Enum.valueOf(type, n)));
            return out;
        }
    }

    public record ApprovalRuleRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @Min(1) @Max(10) int stepOrder,
            @NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,39}$", message = "must be UPPER_SNAKE_CASE") String approverGroup,
            Set<String> campaignTypes,
            Set<Region> regions,
            Set<Priority> priorities,
            @PositiveOrZero BigDecimal minBudget,
            @PositiveOrZero BigDecimal maxBudget,
            Boolean active) {
    }

    public record RoutingPreviewRequest(@NotBlank String typeCode, @PositiveOrZero BigDecimal budget,
                                        @NotNull Region region, @NotNull Priority priority) {
    }

    public record RoutingPreviewResponse(List<RouteStep> steps) {
    }
}
