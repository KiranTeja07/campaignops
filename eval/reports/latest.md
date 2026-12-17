# CampaignOps evaluation report

- Generated: 2026-12-17T14:25:27.869353Z
- Target: embedded (H2, in-process messaging)
- Result: **PASSED**

## Quality gates

| Metric | Threshold | Actual | Result |
|---|---|---|---|
| routingAccuracy | >= 1.0 | 1.0 | pass |
| workflowStepConformance | >= 1.0 | 1.0 | pass |
| auditCompleteness | >= 1.0 | 1.0 | pass |
| notificationPrecision | >= 1.0 | 1.0 | pass |
| notificationRecall | >= 1.0 | 1.0 | pass |
| listLatencyP95Ms | <= 200.0 | 22.07 | pass |
| transitionLatencyP95Ms | <= 250.0 | 45.831 | pass |
| notificationDeliveryP95Ms | <= 3000.0 | 950.343 | pass |

## All metrics

| Metric | Value |
|---|---|
| routingAccuracy | 1.0 |
| workflowStepConformance | 1.0 |
| workflowScenarioPassRate | 1.0 |
| auditCompleteness | 1.0 |
| auditChainIntegrity | 1.0 |
| notificationPrecision | 1.0 |
| notificationRecall | 1.0 |
| listLatencyP95Ms | 22.07 |
| transitionLatencyP95Ms | 45.831 |
| notificationDeliveryP95Ms | 950.343 |

## Latency (ms)

| Route | Count | p50 | p95 | p99 | Max |
|---|---|---|---|---|---|
| GET /api/approvals/inbox | 50 | 13.976 | 23.695 | 44.584 | 44.584 |
| GET /api/campaigns | 100 | 14.644 | 22.07 | 24.754 | 26.42 |
| GET /api/campaigns/{id} | 99 | 15.842 | 27.854 | 44.607 | 44.607 |
| GET /api/campaigns/{id}/audit | 10 | 12.75 | 39.081 | 39.081 | 39.081 |
| POST /api/approval-rules/preview | 30 | 11.489 | 15.505 | 34.629 | 34.629 |
| POST /api/campaigns | 10 | 28.157 | 99.371 | 99.371 | 99.371 |
| POST /api/campaigns/{id}/transitions | 49 | 27.54 | 45.831 | 80.097 | 80.097 |

Notification delivery (last transition until every expected notification is visible): p50 136.424 ms, p95 950.343 ms over 8 scenarios.

## Routing

30 of 30 cases routed exactly as labelled.

## Workflow scenarios

| ID | Scenario | Steps | Audit | Notifications | Result |
|---|---|---|---|---|---|
| W01 | Single approver, full lifecycle | ok | ok | ok | pass |
| W02 | Sequential then parallel approvals; step 2 cannot jump the queue | ok | ok | ok | pass |
| W03 | Rejection needs a comment; reopen and resubmit starts round 2 | ok | ok | ok | pass |
| W04 | Segregation of duties: approver cannot approve own campaign | ok | ok | ok | pass |
| W05 | Illegal transitions are refused and leave no trace | ok | ok | ok | pass |
| W06 | Incomplete dynamic form cannot be submitted | ok | ok | ok | pass |
| W07 | Three-step executive path; admin starts on behalf of owner | ok | ok | ok | pass |
| W08 | Cancelling mid-approval notifies pending and past approvers | ok | ok | ok | pass |
| W09 | Approvers outside the routed groups are refused | ok | ok | ok | pass |
| W10 | Progress bounds and owner-only completion | ok | ok | ok | pass |
