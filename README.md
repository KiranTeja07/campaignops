# CampaignOps: enterprise campaign management platform

[![CI](https://github.com/KiranTeja07/campaignops/actions/workflows/ci.yml/badge.svg)](https://github.com/KiranTeja07/campaignops/actions/workflows/ci.yml)

CampaignOps handles marketing campaign requests from first draft to completion. Requesters fill in a **dynamic form** for the campaign type. The system then **routes the request to approver groups using configurable rules** and moves it through a multi-stage workflow (Draft → Submitted → Approved → In progress → Completed). Every action lands in an **append-only audit trail**, and stage changes send **notifications through Kafka**.

**Stack:** Angular 19 (TypeScript, Reactive Forms, Router, RxJS) · Java 17, Spring Boot 3.5, Spring Security (JWT) · PostgreSQL 16 · Apache Kafka (transactional outbox) · Docker, Kubernetes (kustomize), AWS (EKS, RDS, MSK, ECR, ALB, Secrets Manager) · GitHub Actions.

## Demo

A requester submits a dynamic-form request, two approver groups sign off in order, the owner runs it to completion, and an admin previews the routing rules. Every step lands in the audit trail.

![CampaignOps demo](docs/demo/campaignops-demo.gif)

▶ [Full-speed video with captions (MP4, 72 s)](docs/demo/campaignops-demo.mp4). To re-record it, run `DEMO=1 npx playwright test demo` in `frontend/` against a freshly seeded stack.

## Screenshots

| Campaigns | New request with live approval route |
|---|---|
| ![Campaign list](docs/screenshots/campaign-list.png) | ![Campaign form](docs/screenshots/campaign-form.png) |
| **Campaign detail: workflow, approvals, audit** | **Approvals inbox and notifications** |
| ![Campaign detail](docs/screenshots/campaign-detail.png) | ![Approvals inbox](docs/screenshots/approvals-inbox.png) |

## What it does

| Capability | How |
|---|---|
| Campaign list with status, owner, dates, progress | Server-side filtering, sorting and paging (JPA Specifications). The UI debounces the search box and uses `switchMap`, so stale responses are discarded. |
| Dynamic request forms | Admins define campaign types as typed field lists (text, number, date, email, select, multi-select, checkbox, plus min/max, length and regex rules). The UI builds a Reactive Form from that definition. The server validates against the same definition. Drafts may be incomplete; submissions may not. |
| Multi-stage workflow | A pure state machine plus a policy layer (owner-only submit, segregation of duties, group membership). Reject needs a comment; reopen starts a new approval round. |
| Rule-based routing | Rules match on type, region, priority and budget band (empty means "any"). Steps run in order and groups on the same step approve in parallel. Admins can preview the route for any input, and requesters see it live while filling in the form. |
| Audit history | Every transition and edit is recorded in the same transaction as the change, with actor, from/to status, comment and details. A PostgreSQL trigger rejects UPDATE and DELETE on the audit table. |
| Notifications | Workflow events go to a transactional outbox, a relay publishes them to Kafka, and an idempotent consumer writes per-user notifications. Failures retry, then go to a dead-letter topic. The UI polls an unread badge. |

## Architecture

```mermaid
flowchart LR
  subgraph Browser
    UI[Angular SPA]
  end
  UI -- "/api (JWT)" --> NGINX[nginx]
  NGINX --> API[Spring Boot API]
  API -- "state change + audit + outbox<br/>(one transaction)" --> PG[(PostgreSQL)]
  RELAY[Outbox relay] -- poll --> PG
  RELAY -- "key = campaignId" --> K[[Kafka: campaign.workflow.events]]
  K --> CONS[Notification consumer]
  CONS -- "idempotent insert<br/>unique(event_id, recipient)" --> PG
  K -. "after 3 retries" .-> DLT[[campaign.workflow.events.DLT]]
```

```mermaid
stateDiagram-v2
  [*] --> DRAFT
  DRAFT --> SUBMITTED: submit (owner)
  SUBMITTED --> SUBMITTED: approve (step not final)
  SUBMITTED --> APPROVED: last approval / no matching rule
  SUBMITTED --> REJECTED: reject (comment required)
  REJECTED --> DRAFT: reopen (owner)
  APPROVED --> IN_PROGRESS: start
  IN_PROGRESS --> IN_PROGRESS: update progress
  IN_PROGRESS --> COMPLETED: complete
  DRAFT --> CANCELLED
  SUBMITTED --> CANCELLED
  APPROVED --> CANCELLED
  IN_PROGRESS --> CANCELLED
```

### Design decisions

- **Transactional outbox, not dual writes.** The campaign update, audit rows and outbox event commit together, so a Kafka outage cannot lose a notification or send one for a rolled-back change. Delivery is at-least-once; the consumer is idempotent through a unique `(event_id, recipient)` constraint. Events are keyed by campaign ID so each campaign's events stay in order.
- **Messaging mode is a switch.** With `MESSAGING_MODE=IN_PROCESS` (the default for local runs and tests), the same relay delivers events in-process, so you can run the app with only a JVM. Docker Compose, Kubernetes and AWS use `KAFKA`.
- **Concurrency.** Workflow transitions take a pessimistic row lock, so two approvers acting at once can't both "complete" a step. Draft edits use optimistic locking (`@Version`, sent by the UI) and return `409 Concurrent modification` instead of losing an update.
- **Routing is a pure function.** `ApprovalRouter.route(rules, input)` has no I/O. It is unit-tested and also drives the preview endpoint, so a preview always matches what submission does.
- **Authorization lives in the domain, not only in URLs.** `WorkflowPolicy` decides who may act: approvers can't decide their own campaigns, and only members of the currently active group can approve. The API returns `availableActions` so the UI never guesses.
- **Errors use RFC 7807 Problem Details**, with field-level `errors[]` that the UI maps back onto the matching form controls, including dynamic ones (`formData.subjectLine`).
- **Operational basics.** Liveness and readiness probes, Prometheus metrics (transitions by action, outbox published/failed and event lag, notifications created), ECS-formatted JSON logs in production, graceful shutdown, non-root read-only containers.

## Tests and evaluation

| Layer | What | Count |
|---|---|---|
| Backend unit | State machine, router, form validator, workflow policy | 22 |
| Backend integration | MockMvc over the full Spring context: security, campaign API, workflow; Kafka path on EmbeddedKafka; PostgreSQL via Testcontainers (jsonb and the append-only trigger) | 26 |
| Frontend unit | Services (HttpTestingController), interceptor, dynamic forms, components (list, detail, form, login, stepper) | 43 (≈88% lines) |
| End-to-end | Playwright against the running stack: full lifecycle across 4 users, rejection and rework, role guards | 5 |
| **Evaluation** | Re-runnable, dataset-driven quality gates (below) | 30 routing cases + 10 workflow scenarios |

### Evaluation harness

`eval/` holds labelled datasets and thresholds. The runner drives the real HTTP API and reports:

- **Routing accuracy** and per-group precision and recall over 30 labelled cases (`eval/datasets/routing-cases.json`).
- **Workflow conformance:** 10 multi-actor scenarios (`workflow-scenarios.json`) checking every step's HTTP status and resulting state, including refusals such as self-approval, out-of-turn approval and incomplete forms.
- **Audit completeness and chain integrity:** each scenario's audit trail must match exactly and link from/to statuses without gaps.
- **Notification precision and recall:** expected recipient and type pairs per scenario, compared as a multiset.
- **Latency p50/p95/p99** per endpoint, plus end-to-end notification delivery time.

```bash
cd backend
mvn -Peval test                                       # embedded app (H2), writes eval/reports/latest.{md,json}
mvn -Peval test -Deval.baseUrl=http://localhost:8080  # any running, seeded deployment
```

The build fails if any gate in `eval/thresholds.json` is missed. Latest baseline ([full report](eval/reports/latest.md)):

| Metric | Threshold | Result |
|---|---|---|
| Routing accuracy | 1.00 | **1.00** (30/30) |
| Workflow step conformance | 1.00 | **1.00** (10/10 scenarios) |
| Audit completeness | 1.00 | **1.00** |
| Notification precision / recall | 1.00 / 1.00 | **1.00 / 1.00** |
| List p95 | ≤ 200 ms | ≈ 22 ms |
| Transition p95 | ≤ 250 ms | ≈ 46 ms |
| Notification delivery p95 | ≤ 3000 ms | ≈ 0.95 s |

## Running it

### Option 1: Docker Compose (PostgreSQL + Kafka + API + UI)

```bash
docker compose up --build
# UI  http://localhost:3000     API docs  http://localhost:8080/swagger-ui.html
```

### Option 2: Local development (JDK 17, Maven, Node 20)

```bash
cd backend && mvn spring-boot:run      # H2 in-memory, in-process messaging, demo data
cd frontend && npm ci && npm start     # http://localhost:4200, proxies /api to :8080
```

If your machine's Maven settings point at a private mirror, use the included Maven Central settings: `mvn -s .mvn/central-settings.xml ...`.

Point the API at PostgreSQL and Kafka with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS` and `MESSAGING_MODE=KAFKA`.

### Tests

```bash
cd backend && mvn verify               # unit + integration (Testcontainers tests need Docker)
cd frontend && npm run test:ci         # Karma, headless Chrome, coverage
cd frontend && npm run e2e             # Playwright; needs the API and `npm start` running
```

### Option 3: Kubernetes

```bash
kubectl apply -k deploy/k8s/base       # namespace, PostgreSQL, Kafka, API (HPA, PDB), UI, ingress
```

The base targets a local cluster (kind or minikube with ingress-nginx; add `campaignops.local` to your hosts file).

### Option 4: AWS

`deploy/k8s/overlays/aws` swaps the in-cluster database and broker for **RDS PostgreSQL** and **Amazon MSK** (TLS). It pulls credentials from **Secrets Manager** through External Secrets (IRSA), uses **ECR** images and exposes the app through an **ALB** with ACM TLS. `deploy/aws/setup.sh` provisions all of it (EKS via `deploy/aws/eksctl-cluster.yaml`, ECR, RDS, MSK, the secret) and applies the overlay:

```bash
AWS_REGION=ap-south-1 APP_DOMAIN=campaignops.example.com ./deploy/aws/setup.sh
```

CI (`.github/workflows/ci.yml`) runs the backend tests, the evaluation gates (report published to the job summary), frontend tests and build, the Playwright journeys against a live stack, kustomize and kubeconform validation of both overlays, and Docker image builds (pushed to GHCR on `main`).

## Demo accounts

Password for all accounts: `password123`.

| User | Role | Approver group |
|---|---|---|
| `alice`, `ravi` | Requester | |
| `bob` | Requester + approver | MARKETING |
| `maria` | Approver | MARKETING |
| `carol` | Approver | FINANCE |
| `dave` | Approver | LEGAL |
| `erin` | Approver | EXECUTIVE |
| `admin` | Admin + requester | |

Seeded rules: MARKETING reviews everything (step 1). FINANCE reviews budgets ≥ 50k (step 2). LEGAL reviews EU campaigns and promotions (step 2). EXECUTIVE signs off budgets ≥ 250k or CRITICAL priority (step 3). Nine sample campaigns cover every status.

## API

| Method | Path | Notes |
|---|---|---|
| POST | `/api/auth/login` | Returns a JWT plus the user profile |
| GET | `/api/campaigns` | `status[]`, `type`, `region`, `owner`, `q`, `page`, `size`, `sort`, `dir` |
| POST / PUT | `/api/campaigns`, `/api/campaigns/{id}` | Create and edit drafts (owner only, version-checked) |
| GET | `/api/campaigns/{id}` | Includes approvals, `availableActions`, `editable` |
| POST | `/api/campaigns/{id}/transitions` | `{action, comment?, progress?}` |
| GET | `/api/campaigns/{id}/audit` | Full history |
| GET | `/api/approvals/inbox` | Tasks currently waiting on the caller's groups |
| GET | `/api/dashboard/summary` | Counts by status, my pending approvals |
| CRUD | `/api/approval-rules`, `/api/form-templates` | Admin; `POST /api/approval-rules/preview` is open to all users |
| GET/POST | `/api/notifications`, `/unread-count`, `/{id}/read`, `/read-all` | |

OpenAPI: `/v3/api-docs`, Swagger UI: `/swagger-ui.html`. Metrics: `/actuator/prometheus`.

## Repository layout

```
backend/    Spring Boot API (domain packages: campaign, workflow, rule, form, audit, events, notification, security)
frontend/   Angular SPA (core services, feature pages, shared components) + Playwright e2e
eval/       Datasets, thresholds and the latest evaluation report
deploy/     Kubernetes base + AWS overlay, eksctl config, AWS provisioning script
docs/       Screenshots
```

## Known trade-offs

- With several API replicas, each runs the outbox relay. That's safe, because the consumer is idempotent, but it can publish duplicates. `SELECT … FOR UPDATE SKIP LOCKED` or a leader lock would remove the duplicates.
- Notifications use polling (every 15 s). Server-Sent Events would make them instant without changing the backend's event flow.
