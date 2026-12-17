package com.campaignops.rule;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

import com.campaignops.common.StringSetConverter;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Routes a campaign to {@link #approverGroup} at {@link #stepOrder} when every non-empty condition
 * matches. Empty condition sets mean "any"; {@code minBudget} is inclusive and {@code maxBudget} exclusive.
 */
@Entity
@Table(name = "approval_rules")
public class ApprovalRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Column(name = "approver_group", nullable = false, length = 40)
    private String approverGroup;

    @Convert(converter = StringSetConverter.class)
    @Column(name = "campaign_types", length = 300)
    private Set<String> campaignTypes = new LinkedHashSet<>();

    @Convert(converter = StringSetConverter.class)
    @Column(name = "regions", length = 200)
    private Set<String> regions = new LinkedHashSet<>();

    @Convert(converter = StringSetConverter.class)
    @Column(name = "priorities", length = 200)
    private Set<String> priorities = new LinkedHashSet<>();

    @Column(name = "min_budget", precision = 14, scale = 2)
    private BigDecimal minBudget;

    @Column(name = "max_budget", precision = 14, scale = 2)
    private BigDecimal maxBudget;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected ApprovalRule() {
    }

    public ApprovalRule(String name, int stepOrder, String approverGroup) {
        this.name = name;
        this.stepOrder = stepOrder;
        this.approverGroup = approverGroup;
    }

    public ApprovalRule apply(String name, String description, int stepOrder, String approverGroup,
                              Set<String> campaignTypes, Set<String> regions, Set<String> priorities,
                              BigDecimal minBudget, BigDecimal maxBudget, boolean active) {
        this.name = name;
        this.description = description;
        this.stepOrder = stepOrder;
        this.approverGroup = approverGroup;
        this.campaignTypes = copy(campaignTypes);
        this.regions = copy(regions);
        this.priorities = copy(priorities);
        this.minBudget = minBudget;
        this.maxBudget = maxBudget;
        this.active = active;
        this.updatedAt = Instant.now();
        return this;
    }

    public boolean matches(RoutingInput input) {
        if (!active) {
            return false;
        }
        if (!campaignTypes.isEmpty() && !campaignTypes.contains(input.typeCode())) {
            return false;
        }
        if (!regions.isEmpty() && (input.region() == null || !regions.contains(input.region().name()))) {
            return false;
        }
        if (!priorities.isEmpty() && (input.priority() == null || !priorities.contains(input.priority().name()))) {
            return false;
        }
        BigDecimal budget = input.budget() == null ? BigDecimal.ZERO : input.budget();
        if (minBudget != null && budget.compareTo(minBudget) < 0) {
            return false;
        }
        return maxBudget == null || budget.compareTo(maxBudget) < 0;
    }

    private static Set<String> copy(Set<String> values) {
        return values == null ? new LinkedHashSet<>() : new LinkedHashSet<>(values);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public int getStepOrder() {
        return stepOrder;
    }

    public String getApproverGroup() {
        return approverGroup;
    }

    public Set<String> getCampaignTypes() {
        return Set.copyOf(campaignTypes);
    }

    public Set<String> getRegions() {
        return Set.copyOf(regions);
    }

    public Set<String> getPriorities() {
        return Set.copyOf(priorities);
    }

    public BigDecimal getMinBudget() {
        return minBudget;
    }

    public BigDecimal getMaxBudget() {
        return maxBudget;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
