package com.campaignops.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.campaignops.campaign.Priority;
import com.campaignops.campaign.Region;

class ApprovalRouterTest {

    private final ApprovalRouter router = new ApprovalRouter();

    private final List<ApprovalRule> rules = List.of(
            rule("Marketing", 1, "MARKETING", Set.of(), Set.of(), Set.of(), null, null),
            rule("Finance 50k+", 2, "FINANCE", Set.of(), Set.of(), Set.of(), "50000", null),
            rule("Legal EU", 2, "LEGAL", Set.of(), Set.of("EU"), Set.of(), null, null),
            rule("Legal promotions", 2, "LEGAL", Set.of("PROMOTION"), Set.of(), Set.of(), null, null),
            rule("Exec 250k+", 3, "EXECUTIVE", Set.of(), Set.of(), Set.of(), "250000", null),
            rule("Exec critical", 3, "EXECUTIVE", Set.of(), Set.of(), Set.of("CRITICAL"), null, null));

    @Test
    void smallCampaignOnlyNeedsMarketing() {
        assertThat(groups(route("EMAIL", "10000", Region.NA, Priority.LOW))).containsExactly("MARKETING");
    }

    @Test
    void budgetThresholdIsInclusive() {
        assertThat(groups(route("EMAIL", "49999.99", Region.NA, Priority.LOW))).containsExactly("MARKETING");
        assertThat(groups(route("EMAIL", "50000", Region.NA, Priority.LOW))).containsExactly("MARKETING", "FINANCE");
    }

    @Test
    void parallelStepsAreOrderedByGroupName() {
        List<RouteStep> steps = route("PROMOTION", "120000", Region.EU, Priority.HIGH);
        assertThat(steps).extracting(RouteStep::stepOrder).containsExactly(1, 2, 2);
        assertThat(groups(steps)).containsExactly("MARKETING", "FINANCE", "LEGAL");
    }

    @Test
    void groupMatchedByTwoRulesIsAskedOnceAtTheEarliestStep() {
        List<RouteStep> steps = route("PROMOTION", "1000", Region.EU, Priority.CRITICAL);
        assertThat(groups(steps)).containsExactly("MARKETING", "LEGAL", "EXECUTIVE");
        assertThat(steps.get(1).ruleName()).isEqualTo("Legal EU");
    }

    @Test
    void criticalOrHugeBudgetAddsExecutiveStep() {
        assertThat(groups(route("EVENT", "300000", Region.NA, Priority.MEDIUM)))
                .containsExactly("MARKETING", "FINANCE", "EXECUTIVE");
        assertThat(groups(route("EVENT", "100", Region.APAC, Priority.CRITICAL)))
                .containsExactly("MARKETING", "EXECUTIVE");
    }

    @Test
    void maxBudgetIsExclusiveAndInactiveRulesAreIgnored() {
        ApprovalRule band = rule("Mid band", 1, "OPS", Set.of(), Set.of(), Set.of(), "1000", "5000");
        ApprovalRule inactive = rule("Off", 1, "NOBODY", Set.of(), Set.of(), Set.of(), null, null);
        inactive.apply("Off", null, 1, "NOBODY", Set.of(), Set.of(), Set.of(), null, null, false);

        assertThat(groups(router.route(List.of(band, inactive), input("EMAIL", "4999.99")))).containsExactly("OPS");
        assertThat(router.route(List.of(band, inactive), input("EMAIL", "5000"))).isEmpty();
    }

    @Test
    void noMatchingRuleMeansNoApprovalsNeeded() {
        ApprovalRule onlyEu = rule("EU only", 1, "LEGAL", Set.of(), Set.of("EU"), Set.of(), null, null);
        assertThat(router.route(List.of(onlyEu), new RoutingInput("EMAIL", BigDecimal.ONE, Region.NA, Priority.LOW)))
                .isEmpty();
    }

    @Test
    void nullBudgetIsTreatedAsZero() {
        assertThat(groups(router.route(rules, new RoutingInput("EMAIL", null, Region.NA, Priority.LOW))))
                .containsExactly("MARKETING");
    }

    private List<RouteStep> route(String type, String budget, Region region, Priority priority) {
        return router.route(rules, new RoutingInput(type, new BigDecimal(budget), region, priority));
    }

    private static RoutingInput input(String type, String budget) {
        return new RoutingInput(type, new BigDecimal(budget), Region.NA, Priority.LOW);
    }

    private static List<String> groups(List<RouteStep> steps) {
        return steps.stream().map(RouteStep::approverGroup).toList();
    }

    static ApprovalRule rule(String name, int step, String group, Set<String> types, Set<String> regions,
                             Set<String> priorities, String min, String max) {
        return new ApprovalRule(name, step, group).apply(name, null, step, group, types, regions, priorities,
                min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), true);
    }
}
