package com.campaignops.rule;

import java.math.BigDecimal;

import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.Priority;
import com.campaignops.campaign.Region;

public record RoutingInput(String typeCode, BigDecimal budget, Region region, Priority priority) {

    public static RoutingInput of(Campaign c) {
        return new RoutingInput(c.getTypeCode(), c.getBudget(), c.getRegion(), c.getPriority());
    }
}
