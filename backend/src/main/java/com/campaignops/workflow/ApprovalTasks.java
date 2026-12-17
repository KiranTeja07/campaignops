package com.campaignops.workflow;

import java.util.Collection;
import java.util.List;
import java.util.OptionalInt;

public final class ApprovalTasks {

    private ApprovalTasks() {
    }

    /** Pending tasks at the lowest pending step: the approvals that can be decided right now. */
    public static List<ApprovalTask> active(Collection<ApprovalTask> roundTasks) {
        OptionalInt step = roundTasks.stream()
                .filter(ApprovalTask::isPending)
                .mapToInt(ApprovalTask::getStepOrder)
                .min();
        if (step.isEmpty()) {
            return List.of();
        }
        return roundTasks.stream()
                .filter(t -> t.isPending() && t.getStepOrder() == step.getAsInt())
                .toList();
    }

    public static List<String> groups(Collection<ApprovalTask> tasks) {
        return tasks.stream().map(ApprovalTask::getApproverGroup).distinct().sorted().toList();
    }
}
