package com.campaignops.rule;

/** One approval a campaign needs: steps run in ascending {@code stepOrder}; equal orders run in parallel. */
public record RouteStep(int stepOrder, String approverGroup, String ruleName) {
}
