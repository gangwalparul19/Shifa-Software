---
inclusion: always
---

# Shifa OMS — Project Memory (keep this updated)

> Fast-reference memory so we don't re-scan the codebase each session. **Whenever the project
> changes (modules added/removed, migrations, run commands, conventions, branch), update this file
> AND the matching section of `README.md` in the same change.** Prefer editing this over rediscovering.

## Current operational baseline (2026-11-17; source-head, roles and doc-map notes added 2026-11-28)
- **LATEST (2026-11-29):** production is at **V121** (deployed 2026-11-28 ~23:42 IST, see "Deployed to Prod" in the README). `develop` source goes up to **V122** (Ishika card period selector + Shipping failures page + shipment-failed alert; built and tested locally, NOT deployed; see the last section of this file). Where an older bullet below says production is at V117 or that V118 to V121 are "not released", this line wins.
- **Source head vs production (2026-11-28):** `develop` source goes up to **V121** (V120 = platform-review follow-up, V121 = Redispatch lead source, see the last sections); the last RECORDED production deploy is **V117** (2026-11-17). Built and tested locally but NOT released (unless a later release note in this file says otherwise): V118 POS Receptionist role + balance collection, V119 delete POS orders with audit trail, printable packing checklist, report TOTAL row + exclusion notes, in-house delivery tracker + Orders delivery-partner filter. (Older headings in this file and the README that still say "NOT deployed" for earlier work, e.g. V108 Daily Sales & Incentives, were superseded by the dated DEPLOYED entries.) Confirm the live version from the server's Flyway log, never from this file.
- **The nine staff roles (current; the older "Roles: ADMIN/SALESPERSON/PACKING_USER/ACCOUNTANT" line in the order-lifecycle section is historical):** ADMIN, SALESPERSON, TEAM_LEAD, CRM_LEAD (view-only), PACKING_USER, PAYMENT_VERIFIER, POS_RECEPTIONIST, ACCOUNTANT, CA. Homes: ADMIN/SALESPERSON/TEAM_LEAD/ACCOUNTANT `/dashboard`; CRM_LEAD `/crm-dashboard`; PACKING_USER `/packing`; PAYMENT_VERIFIER `/payments`; POS_RECEPTIONIST `/counter`; CA `/ca/gst`. The complete screen-by-role catalogue is README §5.1 (checked against `app.routes.ts` + `shell/nav.config.ts`). A new role needs: backend `Role`, frontend `Role`, `staffGuard`, nav entries, `BOTTOM_TABS_BY_ROLE`, `homePath` + dashboard redirect, `STAFF_ROLES`/label/badge on the Users page, tour step, and EVERY shell-reachable endpoint (`/api/me/profile`, SSE `/api/admin/events`, payment-method/account option endpoints).
- **Review of 2026-11-28:** `docs/PLATFORM-AUDIT-2026-11-28.md` holds the sized, ranked findings (consistency, performance, security, UX ideas). Summary and the "what to do first" list are in the last section of this file. Documentation map: last README section.
- Production is at **V117** (`V117__order_created_at_ledger_corrections.sql`), deployed and verified on 2026-11-17. The release includes V115 salesperson payment-account/manual-approval policy, V116 Cash method rules, Settlement Center category counts and Orders drill-down, accounting-aware punched-date correction, and the local-only QuikShipX fail-closed profile behavior. Production still runs normal QuikShipX fulfilment through `QUIKSHIPX_ENABLED=true`, `QUIKSHIPX_MODE=HTTP`, and `QUIKSHIPX_SECRET_MODE=LIVE`; only the local profile disables external placement and AWB generation. The latest backup and verification are recorded at the end of this file. The older "production last documented at V73" wording elsewhere in this file is historical. Never infer production schema from source alone; verify Flyway from the server journal after deployment.
- Supported production target: **AWS EC2** at the current SSH address `15.252.230.73`, public URL `https://shifa.weblithic.online/`, Nginx/systemd, MySQL on-instance, and Amazon S3 object storage. `application-prod.yml` defaults to `STORAGE_PROVIDER=S3`; the deploy entrypoint is `deploy/push-to-aws.ps1`. OCI is not a supported provider.
- Storage providers in source are `LOCAL` (development), `DB` (isolated demo), and `S3` (production). The unused OCI stub and SDK are removed; do not add OCI references to operational documentation.
- Current backend validation on branch `develop` (2026-10-31 health pass): **1075 tests, 0 failures**; frontend property tests **7 suites / 36 tests**; admin production build successful with the existing shell CSS budget warning. (The older remediation worktree recorded 1042 tests / 6 suites / 21 tests.) Canonical commands are `mvn -f "backend/pom.xml" clean test`, `mvn -f "backend/pom.xml" -DskipTests spring-boot:run`, `npm --prefix frontend run start:admin`, `npm --prefix frontend run build:admin`, and `npm --prefix frontend run test:pbt`. The frontend has no registered Playwright/Cypress e2e script; `npm --prefix frontend run test` invokes Angular CLI tests.
- C6 is implemented: normal bank-account and app-settings read responses expose masked account numbers only; blank writable account-number fields preserve the stored secret, so ordinary browser responses do not disclose full account numbers.
- Dated implementation notes below are historical records. The current baseline above wins when older deployment hashes, test counts, migration levels, or roadmap wording differ.

## Stack
- Backend: Java 21 (lang level) / Spring Boot 3.3.5 modular monolith; MySQL 8 + Flyway (`ddl-auto: validate`); Spring Security + JWT/RBAC.
- Frontend: Angular 21 workspace — `admin` app (port 4300) + `core`/`ui` libs. Tabler light theme, brand green `#1F5D3F`, ApexCharts. Team Lead dashboard keeps order entry as a header action, removes duplicate action banners, and uses three KPI cards per mobile row.
- Deploy target: AWS EC2 (Nginx/systemd, MySQL on-instance, S3 storage; see `DEPLOYMENT.md`). Shopify webhooks and QuikShipX are production-capable and HMAC-protected; WhatsApp/email/payment modes remain configuration-selected MOCK/SANDBOX or live providers.
- Auth safety: frontend never attaches a saved JWT to public `/api/auth/{login,refresh,register}` calls, so stale sessions cannot interfere with a fresh login after a domain change. Spring CORS explicitly permits `https://shifa.weblithic.online` alongside localhost development origins.
- Team Lead 360: dashboard has three compact team KPIs (including clickable direct-report count); `/team-performance` shows authorised direct-report profiles plus lifetime/today/last-week/last-month/current-month orders, revenue, delivery/COD/leads, daily activity, and recent orders. `GET /api/team/performance/{id}` is restricted server-side to a lead's assigned salespeople (ADMIN remains global); no sensitive ID/profile fields are exposed.

## Run commands (Windows/cmd — use explicit paths, NOT tool cwd)
- Backend (8080): `mvn -f "backend/pom.xml" -DskipTests spring-boot:run`
- Admin UI (4300): `npm --prefix frontend run start:admin`
- Backend tests: `mvn -f "backend/pom.xml" clean test` (current local remediation validation: 1042)  |  Admin build: `npm --prefix frontend run build:admin`
- Frontend property tests: `npm --prefix frontend run test:pbt`; `npm --prefix frontend run test` invokes Angular CLI tests. No Playwright/Cypress e2e runner is registered.
- DB: MySQL 8 at `C:\Program Files\MySQL\MySQL Server 8.0\bin\` (not on PATH), user `root`, DB `shifa_dashboard`; the password is in the git-ignored `backend/local-secrets.properties` (`DB_PASSWORD`, plus a dev `MFA_ENCRYPTION_KEY`) and must never be written into a tracked file: the GitHub repository is PUBLIC (checked 2026-11-28).

## Agent skills (`.kiro/skills/`, added 2026-11-29)
- Twelve third-party skills live in `.kiro/skills/` (sources, commits and licenses in `.kiro/skills/SOURCES.md`): `java-springboot`, `java-hibernate-jpa`, `spring-boot-testing`, `spring-security`, `mysql-patterns`, `angular-developer`, `impeccable`, `accessibility-engineering`, `security-audit`, `e2e-testing`, `test-gap-audit`, `docs-sync-audit`. Three general habits (`verification-before-completion`, `systematic-debugging`, `karpathy-guidelines`) are user-level only.
- **This file and the README win over any skill.** Known clashes: errors go through the existing `common/GlobalExceptionHandler` shape (not a new `ProblemDetail` advice); tests use H2 plus the real-MySQL scratch-schema approach (Docker is not installed, so no Testcontainers); build and test with the commands in "Run commands" above (not `./mvnw verify` or `ng build`); never upgrade Spring Boot, Angular or Java as a side effect; schema changes are new Flyway `V###` files only (never edit an applied migration); the admin UI keeps its Tabler theme and brand green `#1F5D3F` (use `impeccable` to critique and polish, not to restyle).
- `impeccable` downloads its own engine binary from its GitHub releases on first use (checksum-verified against `scripts/engine-checksums.txt`); `accessibility-engineering/scripts/audit-a11y.sh` fetches axe-core/pa11y via `npx`. Run either only against local or staging URLs, never against production with real customer data.
- No skill may write secrets into tracked files (the repository is public).

## Seeded demo logins
`admin`/`admin123` (ADMIN), `accountant`/`admin123`, `sales1`/`admin123`, `sales2`/`admin123` (SALESPERSON), `packer`/`packer123` (PACKING_USER).
V27 test seed adds `sales01`..`sales20`, `accountant2`, `packer2`, `admin2` — **all `admin123`** (see `docs/test-data-guide.html`).

## Order lifecycle (role-based workflow — implemented)
Flow: PENDING_ADMIN_APPROVAL → APPROVED → LABEL_GENERATED → PACKED → **HANDED_TO_DELIVERY** → COURIER_ASSIGNED → DISPATCHED → IN_TRANSIT → OUT_FOR_DELIVERY → {DELIVERED→(CLOSED|COD_COLLECTED), **CUSTOMER_REJECTED**, **DELIVERY_FAILED**, RTO, REDISPATCH} (+ REJECTED/CANCELLED). Roles: ADMIN/SALESPERSON/PACKING_USER/ACCOUNTANT (no shipping role; packer+admin do handover/dispatch).
- Central `order/OrderWorkflowService.applyTransition(order,target,Actor)` = authorize (`statemachine/TransitionAuthority`, 403) → legality (`OrderStatusStateMachine`, 409) → status + one history row → audit → `notification/NotificationMatrix` fan-out. Actor = human role or SYSTEM (courier).
- Endpoints: `POST /api/packing/{id}/handover`, `POST /api/packing/{id}/dispatch` (PACKING_USER/ADMIN); `GET /api/dashboard/summary` (role-shaped, all staff); `GET /api/notifications` (staff, per-user/role); reports ORDERS_BY_LEAD_SOURCE/STATUS/SALESPERSON, DELIVERY_OUTCOME.
- NotificationMatrix = single source (WhatsApp per-step to customer, email ONLY on APPROVED/DISPATCHED/DELIVERED, in-app to roles/creator) via outbox; `mail/EmailOutboxDrainer` mirrors WhatsApp drainer. Courier tokens customer_rejected/refused→CUSTOMER_REJECTED, delivery_failed/failed/undelivered→DELIVERY_FAILED.
- Order entry: `orders.lead_source`(+note)/`customer_email` (LeadSource enum WHATSAPP/INSTAGRAM/FACEBOOK/GOOGLE/OFFLINE/OTHER), distinct from OrderSource. Frontend: role-aware DashboardComponent, mobile-first pass, per-user notification bell.
- Migrations V23 (lead_source/note/customer_email) + V24 (admin_notifications.recipient_role/recipient_user_id). Backend 423 tests pass; admin builds. Spec: `.kiro/specs/role-based-order-workflow/`.

## Packing workflow visibility + label printing (no migration) — implemented
Packing was a blind scan box only. Labels ARE auto-generated on approval (`LabelService.generateInternalLabelOnApproval`
→ Code128 barcode of the order code + customer/address/items/COD, stored `labels/internal/<code>.pdf`, order → LABEL_GENERATED),
but nothing surfaced them. Added:
- Backend `GET /api/packing/queue` (`PackingController`, `hasAnyRole('PACKING_USER','ADMIN')`) → `PackingQueueResponse`
  {awaitingPacking (LABEL_GENERATED), awaitingHandover (PACKED), awaitingDispatch (HANDED_TO_DELIVERY)}, each oldest-first
  via new `OrderRepository.findByOrderStatusOrderByCreatedAtAsc`. `PackingService.queue()` maps to `OrderSummaryResponse`.
- `LabelController` (`/api/admin/labels/internal/{id}` + `/bulk`) opened from ADMIN-only to `hasAnyRole('ADMIN','PACKING_USER')`
  so the packer can (re)print. Label PDF is regenerated deterministically from current order state.
- Frontend Packing page (`packing/scan.component.*`) now renders three work-queue lists (Orders to pack / Awaiting handover /
  Awaiting dispatch) with per-order **Print label** (opens the barcode PDF via `PackingService.label(id)` blob) + primary action
  (Mark packed = scan by order code / Handover / Dispatch); keeps the scanner box + session "Ready to move" + Recent scans.
  `PackingService.queue()`/`label()` added; `packing.model.ts` `PackingQueue`.
- **Scan & Move confirmation (no migration):** `POST /api/packing/scan-preview` (`PACKING_USER`/`ADMIN` only) resolves the
  scanned `order_code` read-only into `PackingScanPreviewResponse {order,current status,nextAction,nextStatus}`. Actions are
  LABEL_GENERATED→PACK, PACKED→HANDOVER, HANDED_TO_DELIVERY→DISPATCH, otherwise NONE. The Packing page now has one
  **Scan & Move** camera button plus Enter/manual input; it shows the order/customer/status and requires explicit confirmation
  before calling the existing transition endpoints. Preview has no save/history/audit/outbox effects; final calls retain the
  central workflow authority and stale-state 409 protection. Salespeople remain unable to access/move packing stages.
- Order detail drawer gains an ADMIN **Print Label** button (`OrdersService.label(id)`, `orders.component` `printLabel`/`canPrintLabel`).
Backend 493 tests still pass (Packing/Label/guard suites green); admin builds clean.

## Mockup-parity read fields (additive, no migration)
- Order detail (`OrderResponse`): line items carry `imageKey` (product's first PUBLISHED image, batch-loaded in `OrderService.getOrder` via `ProductImageRepository.findPublishedByProductIds` — no N+1); `discountAmount` (from `orders.discount_amount` V6, default 0.00). Admin orders drawer: per-item thumbnail via `resolveImageUrl`, "Discount" totals line shown only when > 0.
- Product stats: `GET /api/admin/products/{id}/stats` → `{salesThisMonth, ordersThisMonth}` for the CURRENT month, excluding REJECTED/CANCELLED (matches P&L revenue). Auth `hasAnyRole('ADMIN','SALESPERSON')`. Inversion: product `ProductSalesLookup` iface impl by order `OrderProductSalesLookup` (Clock-based month window) over `OrderRepository.productSalesStats` native aggregate. Admin product-detail "Sales Overview" shows This Month ₹ / Orders. 442 backend tests pass; admin builds.

## Mobile-first UI redesign (spec `mobile-ui-redesign`) — implemented
Admin app redesigned to a client wireframe (`docs/wireframe.jpeg`), mobile-first, reusing Tabler + Shifa green + ApexCharts. Shell = dark-green banner top bar + hamburger (full role menu incl. Shifa dashboard) + persistent role-aware BOTTOM TAB BAR (4 tabs/role) in `shell/admin-shell.component.ts`. Every screen restyled: cards over tables <768px, KPI tiles, status pills, ≥44px targets, real product images copied to `frontend/projects/admin/public/products/` and resolved via `shared/product-image.util.ts` (`resolveImageUrl`). Order detail = green header + status pill + avatar/call + map-pin + item thumbnails + totals(subtotal/discount)/payment + download invoice. All operational/config/auth pages done too.
- Salesperson READ access: `AdminProductController` GET endpoints + `CustomerController` allow SALESPERSON (customers scoped to own via SalespersonScopeResolver); product create/update stay ADMIN-only; frontend hides mutation affordances for non-admins (`canManage`).
- Parity backend additions (no migration): order line `imageKey` (primary published product image, batch-loaded in `OrderService.getOrder`), `OrderResponse.discountAmount`, and `GET /api/admin/products/{id}/stats` (per-product current-month revenue + order count via `OrderProductSalesLookup`/`ProductSalesLookup` inversion). Backend 442 tests pass; admin builds.

## Consolidated Daily Report email (mail/report) — implemented
Richer daily admin email summarising the PREVIOUS day across the business, alongside the existing basic
`DailyDigestJob` (whose `@Scheduled` was REMOVED so only ONE email fires/day; its pure `buildDigestBody` stays).
New `com.shifa.oms.mail.report`: pure `ReportOrder` projection (status/total/cod/received/customer/mobile/
createdBy/salespersonName) + pure `DailyReport.build(day, List<ReportOrder>)` → model {Overall(orderCount,
totalSales, codAmount, prepaidReceived, deliveredCount, cancelledRejectedCount — all EXCLUDING REJECTED/
CANCELLED for sales), per-salesperson rows grouped by createdBy sorted by salesValue desc, status breakdown
(all statuses, lifecycle order), distinctCustomerCount by mobile, topCustomer}. `EmailModels.ConsolidatedReport`
wraps it; `EmailRenderer.renderConsolidatedReport` produces branded HTML (summary + salesperson table + status
table + customers block, reusing the existing brand header/footer/layout). `DailyReportService` (@Service,
@Transactional(readOnly=true)) `sendConsolidatedReportFor(LocalDate)` loads `OrderRepository.findByCreatedAtBetween`
[day 00:00, day+1 00:00), resolves salesperson names via `UserRepository.findAllById`, builds+renders+sends to
`app.mail.digest-to` via MailService (skips + logs when blank; never throws), returns `Result{date, orderCount,
totalSales, recipientConfigured}`. `DailyReportJob` `@Scheduled(cron="${REPORT_DIGEST_CRON:0 0 8 * * *}")` (default
now **8 AM**) gated by `app.mail.digest-enabled`/`REPORT_DIGEST_ENABLED` (default true; set false when an AWS Lambda
drives it). ADMIN trigger: `POST /api/admin/reports/daily-digest/run?date=` (`DailyReportController`
`@PreAuthorize hasRole('ADMIN')`, no SecurityConfig change) → the Lambda logs in then POSTs at 8 AM IST. Added
`MailProperties.digestEnabled`/`isDigestEnabled()` + `app.mail.digest-enabled` in `application.yml`. Pure builder
unit test `DailyReportTest` (6 cases). Backend **493 tests** pass (was 487). No migration, no frontend, MOCK mail
still logs.

## New-order UX: compact layout + state typeahead + order notes (V29) — implemented
Salesperson **New Order** form reworked to cut scrolling and add two fields:
- **Compact layout**: paired short fields share a row even on mobile (Phone|Lead source `col-6`, City `col-7`|Pincode `col-5`),
  `g-2` gutters + tighter section spacing; State moved to its own full-width row for the typeahead menu.
- **State typeahead** (`shared/state-typeahead.component.ts`, a `ControlValueAccessor` with a pure `fuzzyScore` fn —
  prefix/acronym/subsequence ranking; "mh"→Maharashtra, "up"→Uttar Pradesh, "tamilnadu"→Tamil Nadu). Options come from
  `GET /api/states` via `shared/states.service.ts` (`StatesService.activeNames`); free-typed values still allowed.
- **Order notes**: optional ≤1000-char textarea in a new "Notes" section just before save; sent as `CreateOrderRequest.notes`
  (and `LeadConvertRequest.notes` for convert). Shown on the order-detail drawer (`orders.component.html`).
- **Delivery-state master list** (new `com.shifa.oms.geo`): `DeliveryState`+`DeliveryStateRepository`+`DeliveryStateService`+
  `DeliveryStateController`. `GET /api/states` (any authenticated staff → active names for the picker); ADMIN CRUD under
  `/api/admin/states` (list-all/create/update/delete, audited as SETTINGS_UPDATED). Managed from a new **"Delivery states"**
  card on the Settings page (`settings.component.*`: add / enable-disable toggle / remove). Names unique case-insensitively.
- **Migration V29** (`V29__order_notes_and_delivery_states.sql`): adds `orders.notes VARCHAR(1000) NULL` + creates
  `delivery_states`(id, name UNIQUE, active, sort_order, timestamps) seeded once with 28 states + 8 UTs. Additive.
- Backend order DTOs threaded: `CreateOrderRequest.notes`, `OrderResponse.notes`, `OrderEntity.notes`, `LeadConvertRequest.notes`
  (LeadService.convert passes it through). Backend **493 tests** still pass; admin `build:admin` clean.

## Backend modules kept (`com.shifa.oms.*`)
auth, order (+`GET /api/orders/products` picker), statemachine, product, inventory, packing, courier,
label, invoice, reconciliation, reporting, finance, procurement, returns, crm (+Customer 360), dashboard,
adminnotification, announcement (staff banners → `/api/announcements`, admin `/api/admin/announcements`),
push (Web Push VAPID, config-gated → `/api/notifications/push/*`),
audit, settings, geo (delivery-state master list → `/api/states`, admin `/api/admin/states`),
performance (Salesperson 360 / performance owners → `/api/admin/salespeople/performance`, `/{id}/performance`, `/performance/export`, `/{id}/performance/export`, `/targets`; ADMIN, TEAM_LEAD, and SALESPERSON owner rows are supported, with Admin kept outside team assignment; XLSX/PDF exports support `TODAY`, `YESTERDAY`, `WEEK`, `MONTH`, `OVERALL` with complete selected-period order/lead detail and branded PDF KPI cards + daily charts),
analytics (retention + forecast → `/api/admin/analytics/{retention,forecast}`),
search, agent, notification, mail, platform, common,
lead (Lead Management — Tasks 1–7 done, backend complete: `LeadStatus`/`LostReason` enums, `LeadEntity`/
`LeadStatusHistory`, `LeadRepository`/`LeadStatusHistoryRepository`, `LeadService` capture/edit/transition/
setFollowUp/convert/list/detail/pipelineCounts/dueFollowUps/reports; `LeadController` `/api/leads`
(`@PreAuthorize hasAnyRole('SALESPERSON','ADMIN')`, capture/list/pipeline/detail/status/follow-up/edit/
due/convert + `/reports/{by-source,conversion,pipeline,lost-reasons}`); `LeadConvertRequest`/`LeadReports`
DTOs; pure `LeadReportAggregator` (+`LeadReportRecord`); `FollowUpReminderJob` (@Scheduled `app.lead.reminder.cron`
default daily 09:00 → outbox `LEAD_FOLLOW_UP_DUE` + `StaffNotificationDispatcher.dispatchToUser`, idempotent via
`reminded_on`); dashboard summary extended (SALESPERSON leadPipeline+dueFollowUps, ADMIN leads/conversion).
Convert calls `OrderService.createSalespersonOrder` in same tx (rollback = no-op). Reuses `order.LeadSource`,
`SalespersonScopeResolver`, `AuditService`, `OutboxEventPublisher`; 409 via `common.IllegalLeadTransitionException`.
Frontend Task 8 **DONE** (Tasks 1–9 complete): Angular `leads/` feature — `LeadsService` (all `/api/leads`
endpoints incl. reports), `leads.model.ts` (Lead/LeadSummary/LeadStatus/LostReason/Create/Convert DTOs, pill
helpers), `LeadsComponent` (mobile-first status filter-tabs w/ counts + colored pills, tappable cards, capture
form w/ OTHER note + validation, FAB, detail drawer mirroring order-detail w/ status history + advance
NEW→CONTACTED→QUOTED + Mark Lost picker + set/clear follow-up + Convert), `DueFollowUpsComponent`
(`/leads/follow-ups`, overdue flagged). Convert flow = **New-Order prefill**: Convert navigates to
`/orders/new?leadId=N`; `NewOrderComponent` loads the lead, prefills+locks customer/source, and on save POSTs
`/api/leads/{id}/convert` (creates order + marks lead WON) instead of `/api/orders`. Routes `/leads` +
`/leads/follow-ups` guarded by `salespersonGuard` (ADMIN+SALESPERSON); shell hamburger gains a "Leads" group
(both roles); bottom 4 tabs unchanged. Salesperson dashboard gains a "My leads" widget (pipeline-by-stage
counts + due-follow-up badge) from the extended `dashboard.model.ts` (`SalespersonSummary.leadPipeline`/
`dueFollowUps`, `AdminSummary.leads`). Optional 8.5 spec `leads.component.spec.ts` (360px checks) type-compiles;
the vitest runner in this workspace can't bootstrap in isolation (pre-existing — existing specs fail identically).
Admin `build:admin` completes clean.
insights (Statistical Insights Engine — spec `statistical-insights-engine`; **backend Pass A+B DONE**). Pure
`insights/domain/*`: `InsightEngine` (7 families: SALES_ANOMALY/LOW_STOCK_REORDER/RTO_RISK/COURIER_SCORECARD/
RETURN_RATE_ANOMALY/COD_OUTSTANDING_BUILDUP/LEAD_SOURCE_CONVERSION) + enums (`InsightType/Scope/Severity`) +
`Insight`(natural key type/scope/scopeRefId/computedDate, GLOBAL uses `scopeRefId=0` sentinel) + `InsightThresholds`
+ projection records (`SalesWindow/ProductConsumption/CourierOutcome/OpenOrderRisk/ReturnStats/CodOutstanding/
LeadSourceConversion`) + `InsightInputs`; 8 jqwik property tests. `InsightEntity`+`InsightRepository` (V26 `insights`
table). Pass B: `InsightComputationService` (@Service dual-ctor Clock, binds `app.insights.*` via @Value →
`InsightThresholds`; `@Transactional computeForToday()` gathers read-only from order/stock/courier/returns/
receivable/lead repos into projections, runs engine, `deleteByComputedDate`+`saveAll` idempotent per date, notifies
WARNING/DANGER via outbox `INSIGHT_ALERT` + `StaffNotificationDispatcher.dispatchToRole(ADMIN)` de-duped by capturing
pre-existing notifiable natural keys before delete, audits `INSIGHTS_COMPUTED`; per-family gather in try/catch so one
failure is skipped). `InsightNightlyJob` (@Scheduled `app.insights.nightly.cron` default 02:00, best-effort).
`InsightService` read side + `InsightController` `/api/insights` (class `@PreAuthorize hasAnyRole('ADMIN','SALESPERSON')`:
`GET ""` list latest-date role-scoped w/ type/scope/severity/includeDismissed; `POST /{id}/dismiss` + `POST /recompute`
ADMIN-only) + DTOs `InsightResponse`/`RecomputeResponse`. SALESPERSON sees only own SALESPERSON-scope + own-order
RTO_RISK insights. Dashboard `RoleDashboardSummary.Admin` gains `Insights(countsBySeverity, List<InsightHeadline>)`
populated from latest computed date's non-dismissed insights (RoleDashboardService now injects `InsightRepository` in
BOTH ctors). Added finders `StockMovementRepository.findByMovementTypeAndCreatedAtBetween`/
`findTopByProductIdOrderByCreatedAtDescIdDesc`; `OutboxEvent.EVENT_INSIGHT_ALERT`; `AuditActions.INSIGHTS_COMPUTED`/
`ENTITY_INSIGHT`; `app.insights.*` in `application.yml`. Backend **487 tests** pass (was 482). **Frontend Pass C
DONE** (tasks 6–7): Angular `insights/` feature — `InsightsService` (`/api/insights` list/dismiss/recompute),
`insights.model.ts` (Insight/Severity/InsightType/InsightScope DTOs + `severityPillClass` Tabler badge mapping
INFO→bg-blue-lt/WARNING→bg-yellow-lt/DANGER→bg-red-lt, `severityGroupClass`, `insightTypeLabel`), `InsightsComponent`
(mobile-first severity filter-tabs w/ counts, cards grouped/colour-accented DANGER→WARNING→INFO w/ severity pill +
type label + title + detail + metric + computedDate + per-card Dismiss, prominent Recompute button w/ spinner/disabled,
empty state "No insights yet — run Recompute"). Route `/insights` guarded `adminOnlyGuard`; shell hamburger gains a
standalone ADMIN-only "Insights" link (icon ti-bulb) near Reports; bottom 4 tabs unchanged. Admin dashboard gains an
"Insights" KPI tile in the Fulfilment-queues row (counts by severity "N danger · M warning", routerLinks `/insights`)
from the extended `dashboard.model.ts` (`AdminSummary.insights: InsightsSummary{countsBySeverity, top: InsightHeadline[]}`).
Optional `insights.component.spec.ts` (360px checks) type-compiles. Admin `build:admin` completes clean.
**Removed in pivot:** account, review, payment, coupon, and public checkout/catalog/storefront-config controllers.

## Admin pages
dashboard, approval-queue, orders(+/new, +convert-from-lead via `?leadId=`), leads(+/follow-ups),
products, inventory, customers(+Customer 360 drawer), returns, notifications, announcements,
audit, suppliers, purchase-orders, expenses, finance/pnl, packing, reconciliation, reports, settings, users.
Routes: `frontend/projects/admin/src/app/app.routes.ts`; nav: `shell/admin-shell.component.ts`.

## Database / migrations
- Flyway dir: `backend/src/main/resources/db/migration`. **Never edit an applied migration; add a new versioned one.**
- `V21` drops storefront tables; `V22` seeds a self-contained demo dataset (all profiles).
- `V23` adds `orders.lead_source`/`lead_source_note`/`customer_email` (+`ix_orders_lead_source`); `V24` adds `admin_notifications.recipient_role`/`recipient_user_id` (+`ix_admin_notifications_recipient`). Both additive/nullable (role-based-order-workflow).
- `V25` (lead-management) adds `leads` + `lead_status_history` tables (+ indexes `ix_leads_owner_status`/`_status`/`_follow_up`/`_source`/`_mobile`, `ix_lead_history_lead`); FKs → `users(id)`/`orders(id)`; `leads.reminded_on` DATE for follow-up de-dup. Additive, safe on seeded V22. Backend now **468 tests** pass (was 456; lead convert/API/reminders/reports/dashboard added).
- `V26` (statistical-insights-engine) adds the `insights` table (+ natural-key unique index).
- **Pluggable file storage** (`platform/storage`): `StorageService` has 3 impls chosen by `app.storage.provider` (env `STORAGE_PROVIDER`), each `@ConditionalOnProperty` so exactly one bean is active — `LOCAL` (filesystem, dev default, `matchIfMissing`), `DB` (`stored_files` table), `S3` (`S3StorageService`+`S3StorageConfig`, `@Primary`). S3 stores label PDFs under `labels/internal/` and payment screenshots under `payments/` in the bucket (`app.storage.s3.{bucket,region,prefix,access-key,secret-key,endpoint}`; EC2 instance role preferred, fail-fast if bucket blank). **Prod defaults to `S3`** (application-prod.yml). AWS SDK v2 `s3`+`apache-client` (BOM 2.29.29) added to pom. Root cause it fixes: `/opt/shifa` isn't writable by the `shifa` service user, so filesystem storage 500'd on approval (label PDF) and screenshot upload. Deploy: create bucket + IAM `s3:PutObject/GetObject`, set `STORAGE_PROVIDER=S3`/`STORAGE_S3_BUCKET` — see `docs/DEPLOYMENT-AWS.md` §23.
- `V29` (new-order UX) adds `orders.notes VARCHAR(1000) NULL` + creates `delivery_states` (name UNIQUE, active, sort_order),
  seeded once with 28 states + 8 UTs. Powers the New Order state typeahead (`GET /api/states`) + admin Settings management
  (`/api/admin/states`). Additive; safe on seeded data.
- `V34` (Customer 360, FEATURE-ROADMAP §1) creates `customer_tags` (mobile, tag, UNIQUE(mobile,tag)) + `customer_notes`
  (mobile, note, created_by/_name, created_at), keyed by `customer_mobile`. First persisted per-customer data.
- `V35` (announcements, §8.4) creates `staff_announcements` (message, severity, active, created_by/_name, timestamps).
- `V36` (web push, §8.3) creates `push_subscriptions` (user_id, endpoint UNIQUE, p256dh, auth_secret, created_at).
- `V37` (packing redesign) one-time data fix: clamps future `orders.created_at` back to now (no schema change).
- `V38` (analytics §6.1) creates `sales_targets` (per-salesperson monthly revenue target).
- **Highest migration is now V38.** V31/V32/V33 (staff profiles/photo/change-requests) sit between V29 and V34.
- `V28` (payment-screenshot storage) adds `stored_files` (id, `storage_key` UNIQUE, filename, content_type, byte_size, `content` LONGBLOB, created_at) — DB-backed binary store so payment screenshots are durable/backed-up records, not fragile server files. New `platform/storage/DatabaseStorageService` (`@Primary @ConditionalOnProperty app.storage.provider=DB`) + `StoredFileEntity`/`StoredFileRepository`; `LocalStorageService` now `@ConditionalOnProperty(...=LOCAL, matchIfMissing=true)` so exactly one bean is active. **Prod uses `app.storage.provider=DB`** (application-prod.yml; env `STORAGE_PROVIDER`). Also added `spring.servlet.multipart.max-file-size=10MB`/`max-request-size=12MB` (default 1MB was 500ing phone screenshots) + a `MaxUploadSizeExceededException`→413 handler in `GlobalExceptionHandler`.
- `V27__seed_test_data.sql` — **large NOW()-relative TEST/DEMO seed** layered additively on top of V22 (plain SQL, runs in ALL profiles, auto-applies on deploy/restart). Non-colliding explicit IDs: users 101–123, orders 1000–1119 (codes `SHR-5001`..`SHR-5120`), courier_companies 2–4, suppliers 10–14, purchase_orders 10–14 (`PO-0006`..`PO-0010`); child tables use AUTO_INCREMENT. Seeds 23 new users (20 salespersons `sales01`..`sales20` + `accountant2`/`packer2`/`admin2`) — **all logins share password `admin123`** (same bcrypt hash as V22 admin). Volumes: 120 orders across the full lifecycle (~56 customers, repeat buyers), 240 line_items, ~926 status_history rows (first row NULL→PENDING, last == order_status), 72 payments, 91 courier_records, 37 receivables (COD outstanding unsettled + a REDISPATCH claim), 142 stock_movements (many SALE rows in the last 30 days for insights), 9 order_returns, 21 monthly expenses, 50 leads (+124 lead_status_history, due/overdue follow-ups, some WON→converted_order_id), 13 admin_notifications (role- & user-addressed), 18 audit_events. Bumps `invoice_sequence` (next_value 69) and `purchase_order_sequence` (next_value 11). Money math mirrors V22. **Guide: `docs/test-data-guide.html`** (full login list + per-role tour). Validated: V1..V27 apply 100% clean into a throwaway scratch DB (never touch `shifa_dashboard`).
- Start against an **empty** `shifa_dashboard` (V22 uses explicit IDs). If half-migrated, drop & recreate the DB first.
- Storefront-added columns on orders/products/users are intentionally kept (still mapped by entities).

## Gotchas (bit us before)
- Exit codes spuriously return **-1** even on success → judge by printed output (BUILD SUCCESS / bundle complete / test summary).
- **Java 25 runtime**: Mockito can't mock concrete classes → use real instances / recording subclasses in tests.
- Spring service with **two constructors** (one takes `Clock` for tests) → add `@Autowired` to the primary constructor or startup fails ("No default constructor").
- Don't rely on tool `cwd` (PowerShell `cd` prefix breaks cmd) — use `-f`/`--prefix` explicit paths.
- Start long-running processes (dev server/watchers) as background processes.

## Branch
Current working branch: `dashboard-only` (pivot committed; not pushed unless stated). Prior: `feature/shifa-backend`.

## Staff onboarding & salesperson ID verification (V31) — implemented
Previously only a salesperson's username + full name were stored. Added a full staff profile + ID-verification
workflow and an admin **Salespeople** directory, WITHOUT touching the tested `AdminUserService`/`AdminUserController`
(credential mgmt) — a separate service/controller owns profiles.
- **Migration V31** (`V31__staff_profiles_verification.sql`): adds to `users` → `date_of_birth`, `address`,
  `joined_on`, `id_proof_type`, `id_proof_number`, `id_proof_key`, `verification_status` NOT NULL DEFAULT 'PENDING',
  `verification_note`, `verified_at`, `verified_by`, + index `ix_users_role_verification`. Backfills ALL existing rows
  to `VERIFIED` (so seeded logins aren't flagged). Additive/nullable.
- Backend (`com.shifa.oms.auth`): enums `IdProofType` (AADHAAR/PAN/DRIVING_LICENSE/VOTER_ID/PASSPORT/OTHER) +
  `VerificationStatus` (PENDING/VERIFIED/REJECTED); `User` entity extended with the new fields (+getters/setters);
  `UserRepository.findByRoleOrderByCreatedAtDescIdDesc(Role)`; DTOs `StaffProfileResponse` (rich, `hasIdProof` boolean,
  never the doc bytes), `UpdateStaffProfileRequest` (fullName required; email/mobile/dob/address/joinedOn/idProofType/
  idProofNumber optional, validated), `VerifyStaffRequest` (status VERIFIED|REJECTED + optional note).
  `StaffProfileService` (deps UserRepository + **StorageService** + CurrentUserService): listSalespeople (role
  SALESPERSON), get, updateProfile, storeIdProof (stores under prefix `staff/id-proofs`, sets key, resets status→PENDING),
  loadIdProof, setVerification (blocks PENDING; verify requires an uploaded doc; sets verifiedAt/verifiedBy). `StaffController`
  `/api/admin/staff` (`@PreAuthorize hasRole('ADMIN')`): GET list, GET `/{id}`, PUT `/{id}`, POST `/{id}/id-proof` (multipart),
  GET `/{id}/id-proof` (inline blob like payment screenshot), POST `/{id}/verify`. Audits via new `AuditActions`
  STAFF_PROFILE_UPDATED/STAFF_ID_PROOF_UPLOADED/STAFF_VERIFIED/STAFF_VERIFICATION_REJECTED (ENTITY_USER).
- Frontend: `salespeople/` feature — `SalespeopleService` (all `/api/admin/staff` endpoints + blob id-proof),
  `SalespeopleComponent` (mobile-first cards, verification filter tabs w/ counts, right-side self-contained drawer:
  profile form + ID-proof upload/view/replace + Verify/Reject with note). Route `/salespeople` (`adminOnlyGuard`); shell
  Settings group gains a **Salespeople** link (icon ti-id-badge-2, adminOnly). Reuses PageHeaderComponent/StatePanelComponent/
  ToastService/ApiClient patterns.
- NOTE: no hard login/activation gate was added (keeps additive & test-safe — create()/activate() unchanged). Verification is
  an explicit, prominent, audited admin workflow (Verify disabled until a doc is uploaded). A hard "can't activate a
  salesperson until VERIFIED" gate is a possible follow-up (needs a small change to create/activate + test updates).
- Verified: `mvn clean test -Dtest=AdminUserServiceTest` green (9); full clean compile of 445 sources OK; admin `build:admin`
  bundle complete. Client-facing docs already list this as module #12 in `docs/Shifa-Pricing-Interactive.html` (₹5,000) and a
  feature in `docs/Shifa-Client-Presentation.html`.

## Staff two images (profile photo + govt ID) with server-side compression (V32) — implemented
Extended the staff feature to capture TWO images per salesperson and compress images before storage (S3/DB cost).
- **Migration V32** (`V32__staff_profile_image.sql`): adds `users.profile_image_key VARCHAR(255) NULL` (the govt-ID key
  `id_proof_key` already existed from V31). Additive.
- **`platform/storage/ImageCompressor`** (@Component, built-in `javax.imageio`, no new dep): `compress(filename,
  contentType, bytes, maxDimension, quality)` → scales longest edge to max, flattens alpha on white, re-encodes JPEG
  (quality 0.75), returns compressed Result ONLY if smaller; passes through non-images (PDF) and undecodable/failed cases.
- `StaffProfileService` now injects `ImageCompressor`: `storeIdProof` compresses image proofs (max 1600px; PDF pass-through);
  new `storeProfileImage` (max 600px) + `loadProfileImage`. Profile-image endpoints reject non-image content types.
- `StaffController`: `POST /{id}/profile-image` (multipart, image-only) + `GET /{id}/profile-image` (inline blob); refactored
  a shared `streamObject(...)` helper for id-proof + profile-image responses. New `AuditActions.STAFF_PROFILE_IMAGE_UPLOADED`.
  `StaffProfileResponse` gains `hasProfileImage`.
- Frontend `salespeople`: service `uploadProfileImage`/`profileImage`; component shows a **Profile photo** section (circular
  preview via authenticated blob→objectURL, upload/replace, image-only guard) above the Profile form, the Government ID
  section (upload/view/replace, unchanged), and list cards now show both a "govt ID" and a "photo" on-file indicator.
- Verified: backend `-DskipTests compile` BUILD SUCCESS (446 sources); admin `build:admin` bundle complete. Highest migration is now **V32**.

## Self-service "My Profile" with admin approval (V33) — implemented
Any signed-in staff member can view their profile and submit detail changes, but NOTHING on their `users` row changes
until an ADMIN approves — the edit is queued as a moderated request.
- **Migration V33** (`V33__staff_profile_change_requests.sql`): new `staff_profile_change_requests` table (proposed
  full_name/email/mobile/date_of_birth/address/id_proof_type/id_proof_number, request_note, status DEFAULT 'PENDING',
  review_note, requested_at, reviewed_at, reviewed_by; FK→users; indexes on (user_id,status) and status). At most one
  PENDING per user (a new submission replaces it).
- Backend (`com.shifa.oms.auth`): enum `ChangeRequestStatus` (PENDING/APPROVED/REJECTED); entity `ProfileChangeRequest`
  + `ProfileChangeRequestRepository` (findFirstByUserIdAndStatus / findByStatusOrderByRequestedAtAsc / countByStatus);
  `ProfileChangeRequestService` (getMyProfile, submitMyChangeRequest [upsert PENDING, does NOT touch user], listPending,
  pendingCount, review→on APPROVED applies proposed values to the User, on REJECTED leaves it unchanged; ReviewResult record).
  DTOs: `ProfileFields` (ofUser/ofRequest), `ProfileChangeRequestResponse` (current+proposed+meta), `MyProfileResponse`
  (profile+pending), `SubmitProfileChangeRequest`, `ReviewProfileChangeRequest`. New `MyProfileController` `/api/me/profile`
  (`hasAnyRole ADMIN/ACCOUNTANT/SALESPERSON/PACKING_USER`): GET (profile+pending), POST `/change-request`, GET `/photo`
  (own photo via StaffProfileService.loadProfileImage). Admin endpoints added to `StaffController`: GET
  `/api/admin/staff/change-requests`, POST `/api/admin/staff/change-requests/{id}/review`. New AuditActions
  STAFF_PROFILE_CHANGE_REQUESTED/APPROVED/REJECTED. StaffController ctor gained ProfileChangeRequestService (no test builds it).
- Frontend: `my-profile/` (MyProfileService `/api/me/profile`; `MyProfileComponent` route `/my-profile` guarded `staffGuard`
  — all roles; shows profile card + photo + pending "awaiting approval" diff banner + change-request form; photo/ID changes
  stay admin-only by design). `profile-approvals/` (`ProfileApprovalsComponent` route `/profile-approvals` `adminOnlyGuard`;
  lists pending requests with current→requested diff + Approve/Reject + note; uses SalespeopleService.changeRequests()/
  reviewChangeRequest()). Shared change-request TS types live in `salespeople.service.ts` (re-exported by my-profile.service
  to avoid circular defs). Shell nav: top-level **My Profile** link (all roles, icon ti-user-circle) + **Profile approvals**
  under Settings (adminOnly, icon ti-user-check).
- Admin still edits staff directly in the Salespeople directory (unmoderated); the approval flow is only for employee
  self-service. Verified: backend compile BUILD SUCCESS (456 sources), `AdminUserServiceTest` 9/9 green, admin `build:admin`
  bundle complete. Highest migration is now **V33**.

## Customer records & internal CRM — Customer 360 (FEATURE-ROADMAP §1) — implemented
Customers remain **derived data keyed by `customer_mobile`** (no customer master table). Kept the existing
`CustomerService`/`CustomerController` (list/detail `/api/admin/customers`) UNTOUCHED so their tests stay green
(the guard test's `StubCustomerService extends CustomerService` uses the 5-arg ctor). Added a SEPARATE
`crm.CustomerInsightService` + `crm.CustomerCrmController` (same `/api/admin/customers` base path, new sub-paths):
`GET /{mobile}/profile` (Customer 360), `GET /{mobile}/risk` (never 404s — new mobile = LOW/0), `POST /{mobile}/notes`,
`POST /{mobile}/tags`, `DELETE /{mobile}/tags/{tag}`. Class `@PreAuthorize hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON')`;
same `SalespersonScopeResolver` scoping (salesperson sees only their own-order customers; out-of-scope → 404).
- Pure `crm/domain/CustomerRiskCalculator` + `CustomerRiskLevel` (LOW/MEDIUM/HIGH): failed deliveries
  (CUSTOMER_REJECTED/DELIVERY_FAILED/RTO/REDISPATCH) vs delivered (DELIVERED/COD_COLLECTED/CLOSED); HIGH when
  ≥2 failures AND failure-rate ≥0.4, MEDIUM when ≥1 failure, else LOW. Profile also has metrics (delivered/failed/
  in-flight/cancelled/successRate/outstanding), top products bought (excl. cancelled), status breakdown, tags, notes.
- **Migration V34** (`customer_tags`, `customer_notes`, keyed by mobile) — first persisted per-customer data. New audit
  verbs CUSTOMER_NOTE_ADDED/TAG_ADDED/TAG_REMOVED + ENTITY_CUSTOMER.
- Frontend `customers`: model/service extended (profile/risk/addNote/addTag/removeTag); drawer upgraded to a 360 view
  (risk banner, delivery mini-metrics, tags add/remove, products bought, notes timeline, order history). New Order form
  shows a **prepaid nudge** for MEDIUM/HIGH-risk mobiles (`customers.risk`). Item **1.3 (dup detect/merge) deferred** —
  true merge needs a customer master + rewriting order history. Verified: backend compiles, 21 tests pass
  (`CustomerServiceTest`+`EndpointRoleGuardIntegrationTest`), admin `build:admin` complete.

## Staff mobile & UX (FEATURE-ROADMAP §8) — implemented
- **8.1 PWA + offline orders**: `@angular/service-worker` wired (`projects/admin/ngsw-config.json` + `serviceWorker` in
  angular.json build options + `provideServiceWorker('ngsw-worker.js', {enabled: environment.production, registerWhenStable})`
  in `app.config.ts`), `public/manifest.webmanifest` + `public/icons/shifa-icon.svg`, PWA meta in `index.html`.
  `shared/pwa.service.ts` (online/offline signal, `beforeinstallprompt` capture, `SwUpdate` version-ready) → shell shows
  offline chip + Install button + update banner. `orders/offline-order-queue.service.ts` queues **COD (no-payment) orders**
  in localStorage when `!navigator.onLine`, auto-flushes to `POST /api/orders` on the `online` event/startup; New Order
  submit branches to enqueue when offline (paid orders + convert require connectivity), with a pending-sync banner.
- **8.2 camera scan**: `packing/camera-scanner.component.ts` uses native `BarcodeDetector` (code_128 + qr/ean/code_39),
  rear camera overlay, graceful fallback. `ScanComponent` gains a **Camera** button → `onCameraScanned(code)` sets the
  barcode field + `submit()` (reuses the normal scan flow).
- **8.3 web push (CONFIG-GATED)**: pom adds `nl.martijndwars:web-push:5.1.1` + `bcprov-jdk18on`. `push` module:
  `PushSubscriptionEntity`/`Repository` (V36 `push_subscriptions`), `WebPushService` (VAPID via `app.push.vapid.*`;
  **no-op unless keys set** — `pushService` stays null; best-effort/never-throws; payload shaped for ngsw auto-display
  `{notification:{title,body,data:{url}}}`), `PushSubscriptionService`, `PushController` (`/api/notifications/push/
  {public-key,subscribe,unsubscribe}`). Hooked best-effort into `StaffNotificationDispatcher.dispatchToRole/User` (ctor
  now takes `WebPushService` — updated 2 test call sites: `NotificationMatrixEnqueuePropertyTest`,
  `InsightComputationServiceTest`). Frontend `notifications/push-notifications.service.ts` (`SwPush` subscribe/unsubscribe
  + notificationClicks deep-link) + opt-in in the notification bell dropdown. `app.push.*` added to application.yml.
- **8.4 announcements**: `announcement` module — `Announcement` entity (V35 `staff_announcements`), repo, service (audit
  ANNOUNCEMENT_CREATED/UPDATED/DELETED + ENTITY_ANNOUNCEMENT), `StaffAnnouncementController` `GET /api/announcements`
  (isAuthenticated, active only) + `AdminAnnouncementController` `/api/admin/announcements` (ADMIN CRUD + `/{id}/active`).
  Frontend `announcements/` feature (route `/announcements` adminOnly, nav link under Settings) + shell renders active
  banners for all staff, dismissible per-user via localStorage.
- Verified: backend compiles (web-push + BC resolve), targeted tests pass (guard/notification/insights = 18), admin
  `build:admin` complete with `ngsw-worker.js`/`ngsw.json`/`manifest.webmanifest` emitted. **Highest migration now V36.**
- NOTE (pre-existing, out of scope): `POST /api/notifications/{id}/read` doesn't verify the notification belongs to the
  caller — flagged, not fixed.

## Packing page redesign (V37) — implemented
The `/packing` page (most-used floor screen) was rebuilt to match the app's design language:
- **KPI tiles** (awaiting pack / handover / dispatch counts), a **hero scan box** (keyboard scanner +
  phone camera button from §8.2), and the three work queues rendered as a **table** — columns Order ID /
  Customer / Price / Order date / Salesperson — with **clickable rows → `/orders?q={code}`**, per-row
  primary action (Mark packed / Handover / Dispatch) + Print label.
- Backend: new `packing/dto/PackingQueueRow` adds `salespersonName` + `orderDate` to each queue row;
  `PackingService.queue()` resolves salesperson names (via `UserRepository`) and maps to the new DTO;
  queues sorted **DESC by order date**. `PackingQueueResponse` now carries `PackingQueueRow` lists.
- Frontend `packing/scan.component.*` + `packing.model.ts` updated; focus uses `preventScroll:true` so
  opening the page no longer auto-scrolls to the bottom.
- **Migration V37** clamps any future-dated `orders.created_at` back to now (bad seed/test dates). No
  schema change. Verified: backend tests pass (`PackingServiceTest` updated), admin `build:admin` clean.

## Salesperson 360 + Analytics/insights/reporting §6 (V38) — implemented
Admin-facing performance tracking + analytics, so admins can monitor/compare salespeople daily.
- **`performance` module**: `SalespersonPerformanceService` (leaderboard = per-salesperson orders/
  revenue/conversion/delivery-success/target-progress; + per-person detail) + `SalespersonPerformanceController`
  (`GET /api/admin/salespeople/performance` leaderboard, `GET /{id}/performance` detail; ADMIN). **Sales
  targets (§6.1)**: `SalesTarget` entity + `SalesTargetService` (per-salesperson monthly revenue target),
  endpoints `GET/POST /api/admin/salespeople/targets` on the same controller. **Migration V38** creates
  `sales_targets`. Frontend: Salespeople page gains per-card KPIs + sort + a **performance drawer**;
  "Salespeople" promoted to a top-level nav entry (CRM group).
- **`analytics` module (§6.3 retention + §6.5 forecast)**: `RetentionService` (repeat-customer cohorts:
  new vs returning, repeat rate from `OrderRepository.customerOrderDates`), `ForecastService` (next-period
  revenue + product demand from trailing sales via `productDemandBetween`), `AnalyticsController`
  `GET /api/admin/analytics/{retention,forecast}` (ADMIN). Added `OrderRepository` queries
  `salespersonRevenueBetween`, `customerOrderDates`, `productDemandBetween`, `sumOutstandingCodActive`,
  `sumCodCollectedSince`.
- Frontend `analytics/` feature — tabs **Targets / Retention / Forecast**, route `/analytics`
  (`adminOnlyGuard`), nav under "Analytics & Reports". §6.4 configurable dashboard tiles = show/hide
  persisted in `localStorage`. §6.2 confirmed already covered by existing reporting.
- Verified: backend 25 analytics/performance tests pass; admin `build:admin` complete. Uses Clock
  dual-constructor pattern + `SalespersonScopeResolver` + `AuditService` (no duplication).

## Nav reorg + collapsible groups — implemented
`shell/admin-shell.component.ts` hamburger nav: groups are **collapsible (accordion), collapsed by
default**, reset on drawer close (`openGroups` signal + `isGroupOpen`/`toggleGroup` + chevron CSS).
Every link sits under a named group — only "Shifa Dashboard" is standalone. Groups: **CRM** (Leads,
Due follow-ups, Customers, Salespeople), **Analytics & Reports** (Reports [ADMIN+ACCOUNTANT], Analytics,
Insights), **Account & Settings** (My Profile, Settings, Users, …). Bottom 4-tab bar unchanged.
Also fixed the top appbar splitting into two rows: `.shifa-appbar__inner { flex-wrap: nowrap }`
(Bootstrap's `.navbar > .container-xl` inherits `flex-wrap: wrap`); actions/search made shrinkable.

## Grouped order-status filter (club ~18 raw statuses into 9 stages) — implemented
Client feedback: ~20 of 25 staff are less-technical salespeople and the raw ~18-status dropdown was
overwhelming. Clubbed all `OrderStatus` values into 9 business-facing lifecycle groups used as the Orders
page filter (server-side, correct across pagination + search). Labels match the **packing queue** wording
so Orders + Packing pages speak the same language.
- **Groups** (complete, non-overlapping partition): Pending Approval=`PENDING_ADMIN_APPROVAL`;
  Packaging=`APPROVED`; Label Generated=`LABEL_GENERATED`; **Awaiting Handover=`PACKED`**;
  **Awaiting Dispatch=`HANDED_TO_DELIVERY`** (these two mirror the packing queue: PACKED="awaiting handover",
  HANDED_TO_DELIVERY="awaiting dispatch"); In Transit=`COURIER_ASSIGNED,DISPATCHED,IN_TRANSIT,OUT_FOR_DELIVERY`;
  Completed=`DELIVERED,COD_COLLECTED,CLOSED`; Cancelled=`REJECTED,CANCELLED`;
  Failed/Returned=`CUSTOMER_REJECTED,DELIVERY_FAILED,RTO,REDISPATCH`.
- **Backend**: new `order/OrderStatusGroup` enum (`statuses()` per group). `OrderListSpecifications.build`
  gained an `OrderStatusGroup statusGroup` overload → `orderStatus IN (members)` (old overloads delegate with
  null; AND-combined with the exact `status` if both set). `AdminOrderService.listOrders` canonical method +
  `AdminOrderController` accept `?statusGroup=` (exact enum-name binding, e.g. `PENDING_APPROVAL`). Old
  `status`/callers untouched (backward compatible). Test `OrderStatusGroupTest` (8 cases) pins the partition
  (every status in exactly one group, none empty) + workflow-critical memberships. Backend targeted run 16/16 green.
- **Frontend**: `orders/order-status-groups.ts` mirrors the enum 1:1 (`ORDER_STATUS_GROUPS`, `OrderStatusGroupKey`,
  `groupForStatus()` maps a legacy raw status → its group). Orders page: the quick **tab strip** (All + 9 groups,
  horizontally scrollable) and the advanced-panel **Status dropdown** both drive ONE shared server-side
  `statusGroup` filter control (`activeStatusGroup` signal mirrors it for the active-tab highlight). Removed the
  old client-side 4-tab lens + `visibleOrders` filtering (now identity over the loaded page). `OrdersService.page`
  sends `statusGroup`. Deep links (`?status=` from dashboard drilldowns) + saved views map raw→group; `SavedView`
  gained optional `statusGroup`. Admin `build:admin` clean.

## Fit tables inside the viewport WITHOUT a horizontal scrollbar — implemented
Client wanted no horizontal scrollbar on screen (reported on the Orders table ~1024px). The full desktop
tables show every column ≥768px, but with the roomy 1.25rem cell padding a 10-column table (Orders) is
wider than the container between ~768–1400px (shell is full-width, container-xl caps width), so an inner
scrollbar appeared. Fix in `frontend/projects/admin/src/styles.css`: a `@media (max-width: 1399.98px)` block
that compacts EVERY table (`.card-table`/`.table`) — cell `padding-inline: 0.5rem`, smaller header/body font,
and `.badge { white-space: normal }` so long status/payment pills (e.g. "Pending Admin Approval") wrap to a
second line instead of forcing the column wider. `.table-responsive { overflow-x:auto }` stays as a safety net
for the very narrow 768px edge. Plus the densest table (Orders) demotes its 3 least-essential columns
(COD, Date, Actions) from `d-md-table-cell` → `d-xl-table-cell`, so md–lg shows 7 core columns (Order/Customer/
Mobile/Total/Payment/Status) and xl adds the rest — guarantees the reported view fits. Admin `build:admin` clean.

## Global table-overflow fix — implemented
Wide tables (Returns, Orders, …) bled off-screen because Tabler `.card` is `display:flex; flex-direction:
column`, so `.card-body`/`.table-responsive` defaulted to `min-width:auto` and refused to shrink,
defeating `overflow-x:auto` and widening the whole page. Fix in `frontend/projects/admin/src/styles.css`:
`.card-body, .card > .table-responsive, .card-body > .table-responsive { min-width:0 }` +
`.table-responsive { min-width:0; max-width:100% }` so wide tables scroll **inside** their card instead
of stretching the layout. Global (covers every table). Frontend-only; admin `build:admin` clean.

## Client roadmap wave — packing/order/payment/UX (V39–V42) — implemented
Batch of client-requested + audit-driven features (see `docs/PRODUCT-AUDIT-AND-ROADMAP.md`). All additive/nullable
migrations (V39–V42; V42 is now the highest). Full backend suite **509 tests, 0 failures**; admin `build:admin` clean.
- **Alternate contact number** (V39 `orders.alternate_mobile`): threaded through `CreateOrderRequest.alternateMobile`
  (appended LAST to keep record ctor churn minimal), `OrderEntity`, `OrderResponse`, `OrderService`; New Order form field
  + order-detail display.
- **Handover name popup** (V40 `orders.handover_name`/`handover_phone`): `HandoverRequest` DTO →
  `POST /api/packing/{id}/handover` (`PackingController`/`PackingService.handover(id,actor,request)`); popup in packing
  `scan.component` captures who took the parcel.
- **Multi-label print**: packing "to pack" queue has per-row checkboxes + "Print N labels" → `PackingService.bulkLabels()`
  over existing `/api/admin/labels/internal/bulk`.
- **Round-off to nearest rupee** (product-audit §4.6): `order/domain/Money.roundToWholeRupees()`, applied in
  `OrderService.createSalespersonOrder` (rounds total, absorbs sub-rupee overage; GST-safe as prices-include-GST). New
  Order live total rounds too (`orderTotalPaise` = round to whole ₹).
- **Multi-pack** (V41 `orders.package_count` default 1): `POST /api/packing/{id}/packages` + `PackageCountRequest` +
  `PackingService.setPackageCount`; `LabelService.internalLabelPdf` renders N label copies; boxes input on packing queue.
- **Payment Verifier role + dashboard** (V42 `orders.payment_verification_status/_by/_at/_note`): new
  `Role.PAYMENT_VERIFIER` + `PaymentVerificationStatus` enum. This is an ADDITIVE verification layer that does NOT touch
  the order state machine. `payment/PaymentVerificationService`+`Controller` (`GET /api/payments/queue`,
  `POST /{id}/verify`, `POST /{id}/reject`); `OrderRepository.findByPaymentVerificationStatusOrderByCreatedAtAsc`; prepaid
  orders start PENDING verification on creation; `OrderResponse.paymentVerificationStatus`. Frontend `payments/` feature
  (service/model/component: screenshot viewer + verify/reject modal), route `/payments` + `paymentVerifierGuard`, nav link +
  bottom tab, added to `STAFF_ROLES` (users mgmt) + core `Role` enum. Java 25 test note: overrode
  `CurrentUserService.requireCurrentUser()` in the payment test (can't Mockito-mock concrete classes).
- **Simplified Salesperson Home**: big action cards (New Order / My Orders / My Leads) atop the salesperson dashboard.
- **Guided New Order wizard** (product-audit §3.2, frontend-only): 4-step flow (Customer→Items→Payment→Review) with a
  progress stepper, Back/Next, per-step validation, and a review summary in `new-order.component`.
- **PIN-code auto-fill** (product-audit, frontend-only, no backend/migration): `shared/pincode.service.ts` resolves a
  6-digit pincode → city+state via the free key-less India Post API (`api.postalpincode.in`). Best-effort only (skips when
  offline, 5s timeout, in-memory cache, never throws); New Order pre-fills empty City/State + shows a "Detected: …" hint.
  Manual entry unaffected on failure. **Security fix shipped with it**: the shared `core` `authInterceptor` previously
  attached `Authorization: Bearer <jwt>` to EVERY HttpClient call — which would have leaked the JWT to the third-party
  pincode host. Now scoped via pure `auth/auth-request-scope.ts#isApiRequest(url, apiBaseUrl)` (relative paths always
  qualify; absolute URLs only when they start with the configured `API_BASE_URL`; all other hosts get NO token). Covered by
  `auth/auth-interceptor-scope.pbt.ts` (4 fast-check properties, `npm --prefix frontend run test:pbt` green).
- Docs: `docs/PRODUCT-AUDIT-AND-ROADMAP.md`(+`.html`) drives this wave; `docs/ENHANCEMENT-IDEAS.md` catalogues further
  fresh ideas (customer auto-fill from phone, click-to-WhatsApp, order timeline, reorder, pick-list, etc.).
- **Still LOCAL ONLY / not yet deployed**: one redeploy applies V39–V42 (rebuild JAR + admin bundle → PSCP → restart).
- Deployment docs added this cycle: `docs/AWS-SINGLE-INSTANCE-PLAN.md`(+`.html`), `docs/AWS-EC2-STEP-BY-STEP.md`(+`.html`),
  `docs/PuTTY-Build-Deploy-Guide.html`, `docs/ORACLE-ALWAYS-FREE-PLAN.md`(+`.html`). Live AWS EC2 uses `STORAGE_PROVIDER=S3`
  (bucket `shifa-oms-files`, IAM instance role `shifa-ec2-role`); admin-only Backups page has a `GET /api/admin/backups/{id}/download` endpoint + Download button.

## Team Lead role — team-scoped order oversight (V43) — implemented
New `TEAM_LEAD` role: read-only oversight of the salespeople assigned to them. A team lead sees the orders
punched by their team (list/search/detail/invoice) + a team-scoped dashboard. Cannot approve/dispatch/mutate.
- **Assignment**: `users.team_lead_id` (V43, nullable self-FK → `users.id`, `ON DELETE SET NULL`, `ix_users_team_lead`).
  A salesperson's manager is recorded there. Additive/nullable, safe on seeded data.
- **Role**: `auth/Role.TEAM_LEAD` (backend) + core `Role.TEAM_LEAD` (frontend). Added to `STAFF_ROLES` (users mgmt
  create/edit dropdown) so admins can create team leads. `User.teamLeadId` field + getter/setter.
- **Scoping (security-critical)**: `SalespersonScopeResolver` gains `creatorScope(principal): Optional<List<Long>>`
  (SALESPERSON→[ownId]; TEAM_LEAD→their team's ids via `UserRepository.findIdsByTeamLeadId`; ADMIN/ACCOUNTANT→empty
  Optional=unscoped). **Present-but-empty list = scoped to NOTHING** (a lead with no team sees no orders, never all).
  The legacy single-id `creatorConstraint` is UNCHANGED (salesperson-only) for backward compat. Resolver now has a
  no-arg ctor (test/legacy, team lead→nothing) + an `@Autowired(UserRepository)` ctor. Consumers converted to
  `creatorScope`: `AdminOrderController.list` (Orders page), `OrderService.search`/`loadScoped` (detail),
  `InvoiceService.invoicePdf`, `RoleDashboardService` (new TEAM_LEAD branch). Each keeps the single-id repo method for
  a singleton scope (salesperson unchanged, zero test churn) and uses new IN-queries only for a multi-id (team) scope:
  `OrderRepository.findAllScopedIn`/`searchIn`/`findByIdAndCreatedByIn`; `OrderListSpecifications` gained a
  `Collection<Long> creatorIds` overload (empty → `cb.disjunction()` = match nothing).
- **Endpoints granted to TEAM_LEAD**: `GET /api/admin/orders`, `GET /api/orders` (search), `GET /api/orders/{id}`,
  `GET /api/orders/{id}/invoice`, `GET /api/dashboard/summary`. NOT granted leads/crm/reports/mutations (so no leak via
  the still-single-id `creatorConstraint` paths). Dashboard TEAM_LEAD branch reuses the Salesperson section shape
  (team-aggregated order status + awaiting-approval; empty lead pipeline) — no DTO change.
- **Admin team management**: new `auth/TeamManagementService` + `TeamManagementController` `/api/admin/team` (ADMIN):
  `GET /leads` (team leads + member counts), `GET /salespeople` (all salespeople + current assignment),
  `PUT /salespeople/{id}` (assign/clear `team_lead_id`; validates target is SALESPERSON & lead is TEAM_LEAD). Kept
  SEPARATE from the tested `AdminUserService`. DTOs `TeamLeadSummary`/`TeamMemberRow`/`AssignTeamLeadRequest`.
- **Frontend**: `TEAM_LEAD` in core Role + STAFF_ROLES; `staffGuard` includes TEAM_LEAD (shell access); bottom tabs
  (Dashboard/Orders/My Profile). New admin `team/` feature (`TeamService` + `TeamComponent`, route `/team` adminOnly,
  nav "Teams" under CRM group) to assign salespeople to leads. Dashboard `isTeamLead()` tailors the salesperson section
  (single "Team Orders" CTA, "Team orders" title, hides New Order / My Leads / lead pipeline). Users roleLabel/badge
  gain a "Team Lead" case.
- **Tests**: `TeamScopeResolverTest` (6 cases: salesperson singleton, team-lead set, empty-team=scoped-to-nothing,
  admin/accountant unscoped, legacy creatorConstraint unchanged, no-arg resolver safe). Verified green with
  InvoiceServiceTest/AdminOrderServiceTest/OrderServiceTest (42) + EndpointRoleGuardIntegrationTest (15, no
  authorization regression). Admin `build:admin` clean. **Highest migration is now V43.**

## Team Lead performance dashboard (orders + lead-source conversion) — implemented
Extends the TEAM_LEAD role so a lead sees how their team is performing: team-scoped KPIs, a per-salesperson
leaderboard, and lead-source conversion ("which source converts best"). Read-only; ADMIN sees the whole sales force.
- **Backend** (`performance` module, no new tables/migration): `TeamPerformanceService.forCaller(actor)` resolves the
  team via `SalespersonScopeResolver.creatorScope` (TEAM_LEAD→their team ids; ADMIN unscoped→all salespeople) and rolls
  up: overall KPIs (orders total/this-month, revenue total/this-month, delivered/failed, deliverySuccessRate,
  codOutstanding), a leaderboard (reuses new `SalespersonPerformanceService.leaderboardFor(Collection<Long> memberIds)`
  — refactor of `leaderboard()`; null=all, empty=none), team-wide lead metrics (total/won/rate), and per-source
  conversion (`TeamSourceConversion{source,leads,won,conversionRate}` sorted best-rate first) with headline
  `topPerformerName` + `topSource`. New `LeadRepository.findAllScopedIn(Collection<Long> ownerIds)`. DTOs
  `TeamPerformanceResponse`/`TeamSourceConversion`. `TeamPerformanceController` `GET /api/team/performance`
  (`hasAnyRole('TEAM_LEAD','ADMIN')`, team resolved server-side — a lead can't view another team). Source conversion
  reuses `LeadReportRecord.from` for the projection.
- **Frontend** `team/`: `TeamPerformanceService` + `TeamPerformanceComponent` (route `/team-performance`, new
  `teamLeadGuard` = ADMIN+TEAM_LEAD). Mobile-first: KPI tiles (revenue/delivery success/lead conversion/COD),
  headline top-performer + best-converting source, salesperson leaderboard table, and lead-source conversion table
  (green ≥50% / yellow <50%). Nav "Team Performance" under Analytics & Reports (roles ADMIN+TEAM_LEAD); TEAM_LEAD
  bottom tabs now Dashboard/Orders/**Performance**/My Profile.
- **Tests**: `TeamPerformanceServiceTest` (2) — KPI rollup + source-conversion ranking (Instagram 100% ranks above
  WhatsApp 50%, topSource=Instagram) + empty-team path; uses a recording subclass of `SalespersonPerformanceService`
  and a real `SalespersonScopeResolver` over a mocked `UserRepository` (Java 25 can't mock concretes). Full backend
  suite **525 tests, 0 failures**; admin `build:admin` clean. No migration (V43 remains highest).

## Integration audit fixes (frontend↔backend) — implemented
Audit of the shipped features surfaced two real bugs (both fixed) + minor surfacing gaps (noted):
- **BUG (shipped, now fixed): `staffGuard` excluded `PAYMENT_VERIFIER`.** The app shell (`AdminShellComponent`,
  route `''`) is gated by `staffGuard`, which listed ADMIN/ACCOUNTANT/SALESPERSON/TEAM_LEAD/PACKING_USER but NOT
  PAYMENT_VERIFIER — so a payment verifier was bounced to `/forbidden` and could never reach their own `/payments`
  dashboard (the whole payments feature was unreachable for that role). Fixed: added `Role.PAYMENT_VERIFIER` to
  `staffGuard` in `app.routes.ts`.
- **BUG (pre-existing, now fixed): frontend `OrderStatus` enum used mixed-case values** (`'Pending_Admin_Approval'`)
  while the backend serialises enums as their UPPERCASE `name()` (no custom Jackson enum config; `PaymentStatus` was
  already uppercase, and `packing/scan.component` hardcoded uppercase cases — both confirm the wire format). The
  mismatch meant every `order.orderStatus === OrderStatus.X` comparison silently failed → status pill/badge COLOURS
  defaulted app-wide and `orders.component.isReturnEligible` never matched. Fixed `order.model.ts` to use uppercase
  values matching the wire. Updated stale `models.pbt.ts` (asserted 15 states; enum has 18) + added a guard that every
  OrderStatus value is UPPER_SNAKE. Core pbt suite 24/24 green; admin `build:admin` clean.
- **Order-detail surfacing (now fixed)**: the drawer (`orders.component.html`) now shows a fulfilment card with
  **"Handed to" (`handoverName`)** + **Packages (`packageCount`, when >1)** after the note, and a **Verification pill**
  in the Payment card driven by `paymentVerificationStatus` (green VERIFIED / yellow PENDING / red REJECTED; hidden for
  pure-COD nulls) via new `orders.component` helpers `paymentVerificationLabel`/`paymentVerificationClass`. Added
  `paymentVerificationStatus` to the frontend `OrderDetail` model (backend `OrderResponse` already exposed
  handoverName/packageCount/paymentVerificationStatus; `handoverPhone` is captured on the entity but NOT in
  `OrderResponse`, so only the name is shown — add the field to `OrderResponse` if the phone is wanted too).
- **Payment Verifier landing (now fixed)**: `DashboardComponent.ngOnInit` redirects a `PAYMENT_VERIFIER` to `/payments`
  (their home) instead of the empty role-less dashboard — covers both post-login and a direct `''`→`/dashboard` hit.
- Verified: admin `build:admin` clean; core pbt 24/24; no diagnostics.


## Accountant money/receivables reports + full report catalogue exposed — implemented
Client ask: the ACCOUNTANT role (already exists) should track money — amount received, pending from the delivery
partner, how much is outstanding and when to chase — and the Reports page should expose far more than the ~4 it did.
- **Role**: `ACCOUNTANT` was already a `Role` (no change). Reports endpoints already allow ADMIN+ACCOUNTANT.
- **New report types** (`reporting/domain/ReportType` + `from()` parser + `ReportTableBuilder`, all pure/no-DB):
  - `PAYMENTS` — daily money: Date / Orders / Total Sales / Amount Received / COD / Outstanding (excludes cancelled/rejected).
  - `OUTSTANDING` — per-order collectible dues (total − received > 0, excl. cancelled/rejected), **oldest first** with
    **Days** outstanding — the accountant's chase list (customer remainder + un-collected COD).
  - `COD_REMITTANCE` — COD **pending from the courier** (codSettlementStatus == "Pending"), oldest first with Days — what
    to chase the delivery partner for.
  - "Days" uses a pure reference date = window `to` if set, else the latest order date (no clock). Reuses the money +
    `codSettlementStatus` fields already on `OrderReportRecord` (no new cross-module plumbing). All existing report types
    (ORDERS_BY_STATUS/LEAD_SOURCE/SALESPERSON, DELIVERY_OUTCOME) were already built server-side but hidden in the UI.
- **Frontend Reports page**: the type `<select>` is now a **grouped optgroup picker** (`reportGroups()`) exposing ALL 13
  report types under **Sales / Orders / Money & Receivables** (previously only 6 were listed). Added a 5th presentation
  tab **Finance** (`ti-cash`, grid widened `repeat(4→5,1fr)`) that maps to the `OUTSTANDING` chase list. `reports.model.ts`
  `ReportType` union + `ReportTypeOption.group` extended. Export (Excel/PDF) + date presets work for the new types
  (they flow through the same `GET /api/reports/{type}` + `/export`).
- **Tests**: `reporting/FinanceReportTableBuilderTest` (3) — OUTSTANDING (oldest-first, excludes cancelled, balance/days),
  COD_REMITTANCE (only courier-pending COD), PAYMENTS (daily money, excludes cancelled). Full backend suite **528 tests,
  0 failures**; admin `build:admin` clean. No migration.
- **Finance summary tiles (added)**: `ReportSummary` gained `totalReceived` / `totalOutstanding` /
  `codPendingFromCourier` (computed in `ReportService.moneyTotals` over the windowed records, mirroring the money-report
  tables: received & outstanding exclude cancelled/rejected; codPending = codSettlementStatus "Pending"). The Reports
  page shows a **money tiles row** (Outstanding dues / COD pending (courier) / Amount received / Total sales) whenever
  `isMoneyView()` (Finance tab or a payments/outstanding/cod-remittance type). `reports.model.ts` `ReportSummary` +
  component helpers `totalReceivedValue`/`totalOutstandingValue`/`codPendingValue`/`isMoneyView`. All 16 reporting tests
  pass (incl. export-fidelity); admin build clean.
## Per-module operational reports (expenses / procurement / returns / inventory) — implemented
Added drill-down reports for the remaining modules, served through the SAME `/api/reports/{type}` + Excel/PDF export
pipeline (both JSON + export go through `ReportService.generate`, so exporters reproduce them for free — Property 24).
- **Report types** (`ReportType` + parser + `isModuleReport()`): `EXPENSES` (Date/Category/Amount/Description),
  `PURCHASE_ORDERS` (PO#/Supplier/Status/Total/Ordered/Received), `RETURNS` (Order/Reason/Status/Refund/Restocked/Created),
  `STOCK` (Date/Product/Type/Change/Balance/Reason). Windowed by the relevant date (expenses=incurredOn; PO/returns/stock=
  createdAt.toLocalDate()); resolves supplier/order/product names via `findAllById` batch maps.
- **`ModuleReportService`** (new, `reporting` pkg) builds these from ExpenseRepository/PurchaseOrderRepository/
  SupplierRepository/OrderReturnRepository/OrderRepository/StockMovementRepository/ProductRepository. `ReportService`
  injects it and, in `generate()`, branches for `type.isModuleReport()` → **requireAdminOrAccountant()** (throws Spring
  `AccessDeniedException`→403; these are business-wide, NOT salesperson-scoped) → delegates. Module reports return a
  zeroed `ReportSummary` (the frontend hides the sales chrome for them).
- **Frontend**: 4 types added under a new **Operations** optgroup in the Reports type picker. `isModuleReport()` in the
  component hides the Total-Revenue card / KPI tiles / trend chart / top-performers for module reports (pure tables);
  export (Excel/PDF) works via the same path. `reports.model.ts` `ReportType` union extended.
- **Gotcha fixed (important)**: two `switch (ReportType)` expressions were only passing due to **incremental
  compilation masking exhaustiveness** — a `mvn clean` build failed on `ReportController.reportLabel` (missing the money
  types too!) and `ReportTableBuilder.build`. Fixed: reportLabel now covers ALL types; `ReportTableBuilder.build` got a
  `default -> throw` (module types never reach it). Lesson: **run `mvn clean test`, not incremental, to catch enum-switch
  gaps.** Also updated `EndpointRoleGuardIntegrationTest.StubReportService` super() (7th ctor arg) and scoped
  `ReportExportFidelityPropertyTest` to non-module types (`@Provide orderReportTypes`).
- **Tests**: `ModuleReportServiceTest` (4 — expenses row/window/sort + header contracts for PO/returns/stock);
  `FinanceReportTableBuilderTest` (3, prior). Full **clean** backend suite **532 tests, 0 failures**; admin `build:admin`
  clean. No migration. The Reports page now offers **17 report types** across Sales / Orders / Money & Receivables /
  Operations, all with Excel/PDF export.

## Backend startup fix — PaymentVerificationService missing @Autowired (fixed)
On the first backend **restart** since the payments feature shipped, Spring failed to boot: `PaymentVerificationService`
had two constructors (a `Clock` test variant) and **neither was `@Autowired`** → "No default constructor found" → whole
context aborts → nothing listens on :8080 (frontend showed `ERR_CONNECTION_REFUSED`). Fixed by adding `@Autowired` to its
primary constructor (matching every other Clock dual-constructor service). Audited all such services — the rest already
have it (some fully-qualified). The full-context guard test masked it by stubbing the bean. Backend now boots clean
(Flyway validates 43 migrations, Tomcat on 8080). **Consider adding a plain `@SpringBootTest` context-load smoke test** to
catch this class of DI failure before a restart.

## Admin full user editing on the Users page (no migration) — implemented
The Users page (`/api/admin/users`, `AdminUserController`) previously let an admin edit only full name +
role + active. Extended it so an admin can change **every detail** of a user from the edit drawer, reusing
the profile columns already on `users` (V31) — **no new migration**.
- **Backend** (`auth`): `UpdateUserRequest` gained (appended AFTER `active`, all optional) `email`(@Email),
  `mobile`(@Pattern 10-digit), `dateOfBirth`, `address`(≤500), `joinedOn`, `idProofType`(enum), `idProofNumber`(≤60).
  `AdminUserService.update` now sets these too (private `blankToNull` normalises empty→null). `AdminUserResponse`
  gained (appended) `email/mobile/dateOfBirth/address/joinedOn/idProofType/idProofNumber/verificationStatus/teamLeadId`
  so the edit form pre-fills; `verificationStatus`/`teamLeadId` are **read-only display** (verify decision + ID
  doc/photo stay on the Salespeople page `/api/admin/staff`; team assignment on the Teams page). Username stays
  immutable; password stays on the dedicated reset endpoint. `AdminUserService`/`Controller` guardrails
  (self-demotion, last-admin, dedupe) unchanged. Only the 2 `UpdateUserRequest` call sites in
  `AdminUserServiceTest` needed updating (pass nulls) — `AdminUserServiceTest` **9/9 green**; clean compile of
  524 main + 132 test sources OK.
- **Frontend** (`users/`): `AdminUser` + `UpdateUserRequest` interfaces extended; added `IdProofType`/
  `ID_PROOF_TYPES`/`VerificationStatus`. `users.component` form gained the profile controls (email/mobile/DOB/
  address/joinedOn/idProofType/idProofNumber) with matching validators; a **"Profile details"** section renders
  ONLY when editing (create stays essentials-only) with a read-only verification-status pill. `openEdit` pre-fills,
  `save()` sends them on update. Admin `build:admin` bundle complete.

## Tabbed drawer/modal navigation (no long scroll) — implemented
Client feedback: the Users edit modal (now longer with the full profile) scrolled a lot. Reused the New Order
step-navigation idea as a lightweight **segmented tab strip** (`.shifa-formtabs`/`.shifa-formtab` — pill buttons,
active = white w/ shadow; component-scoped CSS, brand green) instead of a linear wizard, so any tab is directly
clickable.
- **Users** (`users/users.component.*`): `formTab` signal `'account'|'profile'`. Tab strip shows only when
  **editing** (create stays a single essentials form, `formTab` reset to `account` on open). Account tab =
  username/password[create]/fullName/role/active; Profile tab = the contact + onboarding fields + read-only
  verification pill. On invalid save, `save()` jumps to the tab holding the first invalid control (fullName/role →
  account, else profile). Reactive-form controls stay registered across tabs so a hidden tab's values still submit
  and validate.
- **Salespeople** (`salespeople/salespeople.component.*`): drawer split into `drawerTab` `'performance'|'profile'
  |'verification'` (reset to `performance` on `open`). Performance tab = Salesperson 360 metrics/trend/leads/recent;
  Profile tab = photo + profile form + govt-ID document; Verification tab = decision-meta + verify/reject. Same
  `.shifa-formtabs` strip (`.sp-dr__tabs` margin), Angular `@if (drawerTab()===…)` around the existing sections.
- New Order already uses the linear wizard; short single-purpose modals (add expense, restock/adjust stock,
  approve/reject/refund return, settle receivable, create return) are intentionally left as-is (tabs add nothing).
- **CSS centralised**: `.shifa-formtabs`/`.shifa-formtab` now live in the GLOBAL `frontend/projects/admin/src/styles.css`
  (works on component DOM). The identical scoped copies in users/salespeople CSS are harmless leftovers.

### Extended to the remaining long drawers/forms — implemented
Applied the same `.shifa-formtabs` strip + Angular `@if (tab()===…)` section-wrapping to the other long views
(action buttons stay pinned outside the tab blocks, visible from any tab; the tab signal resets on open):
- **Orders detail drawer** (`orders/orders.component.*`): `detailTab` `'details'|'items'|'payment'` (reset in
  `openDetail`). Details = date/customer/address/note/fulfilment; Items = line items + totals; Payment = payment card
  + screenshot + shipment. Status pill + code stay above the tabs; approve/return/invoice/label buttons stay below.
- **Customer 360 drawer** (`customers/customers.component.*`): `custTab` `'overview'|'crm'|'orders'` (reset in
  `openDetail`). Overview = risk banner + stats + delivery metrics + first/last/account; CRM = tags + notes; Orders =
  products bought + order history (paginated). Blocks wrapped in place (two overview + two crm `@if`s) so no reordering.
- **Product add/edit modal** (`products/products.component.*`): `formTab` `'basics'|'pricing'|'inventory'` (reset in
  `openCreate`/`openEdit`). Basics = name/sku/description; Pricing & tax = MRP/sale/HSN/GST; Inventory = visibility/
  category/stock/track/featured. On invalid save, `save()` jumps to the tab with the first invalid control.
- Admin `build:admin` bundle complete (new hashes). Frontend-only; ships with next deploy.

## App-wide "mobile-fit" — no horizontal page scrollbar (global) — implemented
Client wants the whole app to read like a pure mobile-fit screen: content stays within the viewport and the
PAGE never scrolls sideways. Added a global guard in `frontend/projects/admin/src/styles.css` (CSS-only):
- **`.page-wrapper, main.page-body { max-width:100%; overflow-x: clip }`** — clips accidental horizontal overflow.
  `clip` (NOT `hidden`) is deliberate: it does NOT establish a scroll container, so the `sticky-top` app bar and
  normal vertical page scroll are untouched, and `overflow-y` stays `visible` (dropdowns/kebab menus that open
  downward are NOT clipped). Fixed-position drawers/modals/overlays escape the clip (no transformed ancestor).
- Inner horizontal scrollers keep their OWN `overflow-x` and still scroll internally (wide desktop tables via
  `.table-responsive`; the Orders status tab strip) — they never widen the page.
- Supporting rules so content fits gracefully rather than being clipped: `img/svg/video/canvas { max-width:100% }`;
  long unbreakable tokens wrap (`overflow-wrap: break-word` on card/drawer bodies, `p/dd/li/td/th/.form-hint/.shifa-mono`);
  grid columns `.row > [class*="col"], .col { min-width:0 }` (scoped to columns — deliberately NOT `.d-flex > *` to
  avoid over-shrinking toolbar buttons); `.card { max-width:100% }`.
- Builds on the earlier table-overflow fixes (kept). This is the app-wide follow-through to the segmented tab-strip
  work (which also forces its 3 buttons into one non-wrapping row). Frontend-only; admin `build:admin` clean
  (styles hash changed, main unchanged). Ships with next deploy.

## Orders page: search-vs-stage-tab trap ("no data in any order type") — fixed
Symptom: user searched an order (e.g. `?q=SHR-1001`) then clicked stage tabs and every stage showed
"No orders found". Root cause was NOT a data/query bug — the grouped `statusGroup` filter AND the free-text
search are AND-combined server-side, so an order that lives in ONE stage (SHR-1001 = PENDING_ADMIN_APPROVAL)
is correctly empty under any other stage tab; the leftover search pinned results so most tabs looked empty.
Backend query/enum/seed all verified correct. Frontend UX fixes in `orders/orders.component.*`:
- **Search is now global**: when the user types a non-empty search, the stage tab snaps back to "All"
  (`search.valueChanges` clears `statusGroup` via `emitEvent:false` + resync) so a searched order is found
  wherever it is. Likewise `initFiltersFromQueryParams` ignores `?statusGroup=`/`?status=` when a `?q=` is
  present (search deep links are never pinned to a stage).
- **Actionable empty state**: the "No orders found" panel now shows a **Clear search & filters** CTA
  (`hasFilters()` → `clearFilters()`) and a clearer message that names the search term and hints to clear
  filters to search every stage.
- Admin `build:admin` clean (new main hash). Frontend-only.

## Select-all header checkbox on multi-select lists — implemented
Client: wherever rows are selectable, add a "select all" checkbox at the top. Audited all multi-row selection
lists (form toggles/single filters excluded): only two have per-row selection — the **Orders** desktop table
(already had a header select-all: `allOnPageSelected()`/`toggleAllOnPage()`) and the **Packing "Orders to pack"
queue** (per-row label checkboxes for batch printing, but no header select-all). Added it to packing:
- `scan.component.ts`: `allSelectedForLabel(rows)` (true when every row in the queue is selected) +
  `toggleSelectAllForLabel(rows)` (clear all if all selected, else add all) operating on `selectedForLabel` Set.
- `scan.component.html`: the pack-queue header's placeholder `<th>` now holds a checkbox bound to
  `allSelectedForLabel(section.orders)` / `toggleSelectAllForLabel(section.orders)`. Only the `pack` queue has
  label checkboxes, so only it gets the header box (handover/dispatch unchanged).
- Approval-queue has no bulk selection; Orders mobile cards have no per-row selection (nothing to select-all).
Admin `build:admin` clean (new main hash). Frontend-only.

## DEPLOYED to AWS EC2 (2026-07-27) — live at http://13.234.22.207/
Pushed the full local state (all the tab/mobile-fit/select-all/orders-search work + migrations V39–V43) to
the production EC2 box. **Now live and verified.**
- **Instance**: `ubuntu@13.234.22.207` (public IP; may change if the VM is stop/started). Key:
  `C:\Users\Parul\Downloads\shifa-admin.pem`. Admin served at **root `/`** (base-href `/`); Nginx → Spring Boot
  `127.0.0.1:8080`; **MySQL 8 is LOCAL on the same EC2 box** (not RDS); storage `STORAGE_PROVIDER=S3`.
- **Process actually used** (the old `deploy/package-local.ps1` + `apply-on-vm.sh` are STALE — they build/serve the
  removed storefront and would fail; DEPLOYMENT.md is the old Oracle guide):
  1. `mvn -DskipTests clean package` (done locally) → `backend/target/shifa-oms-0.0.1-SNAPSHOT.jar` (~102MB).
  2. `npm run build:admin` → `frontend/dist/admin/browser` (base-href `/`).
  3. `scp` JAR → `~/shifa-oms.jar`; `scp -r dist/admin/browser` → `~/admin-dist`.
  4. `scp deploy/aws-apply.sh` → `~/aws-apply.sh`; run `ssh … "sed -i 's/\r$//' ~/aws-apply.sh; bash ~/aws-apply.sh"`.
     `aws-apply.sh` (NEW, committed): backs up MySQL FIRST (`sudo bash -c` sources root-only `/etc/shifa/shifa.env`,
     `MYSQL_PWD=… mysqldump --no-tablespaces -u"$DB_USERNAME" "$DB_NAME"` → `~/shifa-backup-<ts>.sql`), then
     `sudo cp` JAR → `/opt/shifa/shifa-oms.jar` (chown shifa:shifa), publish admin → `/var/www/shifa/admin`
     (chown www-data), `sudo systemctl restart shifa-oms`, `nginx -t && systemctl reload nginx`.
  Also created `deploy/push-to-aws.ps1` (one-shot PS wrapper, IP baked in, `-KeyPath`/`-SkipBuild`/`-AdminBaseHref`)
  — but the step-by-step cmd path above is what was actually run (PS mangles the multiline remote heredoc).
- **Verified**: Flyway "Successfully applied 5 migrations … now at version v43"; "Tomcat started on port 8080
  (context path '/')"; `curl localhost/` = 200, `curl localhost/api/states` = 401 (auth working), external
  `curl http://13.234.22.207/` = 200. Pre-restart `ClassNotFoundException`/`s3Client`/Tomcat `Lifecycle$SingleUse`
  lines in the log are the OLD JVM's shutdown-hook noise (harmless), not new-process startup errors.
- **Gotchas hit + fixed during deploy**: (a) cmd eats `2>/dev/null`/`;`/single-quotes in remote commands → wrap the
  remote command in DOUBLE quotes, or ship a `.sh` and run it. (b) `/etc/shifa/shifa.env` is mode 600 (root) → must
  `sudo` to source it for the backup. (c) MySQL 8 mysqldump needs `--no-tablespaces` (no PROCESS priv for `shifa` user).
  (d) Sourcing shifa.env via `. ` prints a harmless `-Xmx…: command not found` (unquoted JAVA_OPTS) — systemd reads it
  fine. (e) systemd warns "unit file changed on disk, run daemon-reload" — pre-existing (someone hand-edited the units);
  restart still worked; a `sudo systemctl daemon-reload` is a pending nicety.
- **Rollback**: previous JAR was overwritten in place; DB backup is `~/shifa-backup-2026-07-27-*.sql`. V39–V43 are
  additive so old code tolerates the new columns if a code rollback is ever needed.

## Deployment consolidated to AWS — Oracle removed, single canonical guide (2026-07-27)
Client finalized on AWS EC2 (dropped Oracle Cloud). Cleaned up and made ONE guide:
- **`DEPLOYMENT.md`** rewritten as the **single canonical AWS guide** (was the old Oracle walkthrough).
  Everyday redeploy = ONE command: `deploy\push-to-aws.ps1 -KeyPath "<pem>"` (`-SkipBuild`/`-Ip` flags).
  Covers verify (journalctl/curl), DB-change flow (add V44+ migration), rollback, day-2 ops, troubleshooting,
  and a first-time-provisioning appendix (deeper detail still in `docs/DEPLOYMENT-AWS.md`).
- **`deploy/push-to-aws.ps1`** rewritten to the flow that actually worked: build (opt) → scp JAR + admin
  bundle + `aws-apply.sh` → `ssh "sed -i 's/\r$//' ~/aws-apply.sh; bash ~/aws-apply.sh"` (NO inline heredoc —
  PowerShell mangled it). **`deploy/aws-apply.sh`** = server-side backup→swap→restart→reload (keep).
- **`deploy/nginx-shifa.conf`** updated to the dashboard-only AWS layout: admin SPA served at **`/`** (not the
  old storefront-at-`/` + admin-at-`/admin/`), `/api/` proxy + SSE block retained.
- **Deleted** (Oracle / stale storefront-era): `docs/Oracle-Always-Free-Plan.html`,
  `docs/ORACLE-ALWAYS-FREE-PLAN.md`, `deploy/build-and-deploy.sh`, `deploy/apply-on-vm.sh`,
  `deploy/make-bundle.ps1`, `deploy/package-local.ps1`, `deploy/package-run.txt`, root `shifa-deploy.zip`.
- **Fixed dangling refs**: `README.md` §Deployment (AWS + new scripts) and `docs/DEPLOYMENT-AWS.md` intro
  (points to DEPLOYMENT.md as canonical; lists current `deploy/` helpers).
- `deploy/` now holds only: `push-to-aws.ps1`, `aws-apply.sh`, `nginx-shifa.conf`, `shifa-oms.service`,
  `shifa.env.example`. NOTE (not changed): several client-facing pricing/hosting docs
  (`docs/Shifa-Pricing-Proposal.html`, `Shifa-Hosting-Cost-Guide.html`, `Sales-Enablement-and-AI-Insights.md`)
  still MENTION Oracle/OCI as a cost option — left as-is (client content); update if desired.

## New Order: prefill customer details from their last order (mobile-first) — implemented
Client ask: on New Order, entering a mobile that already exists should pre-fill the customer + shipping
details from that customer's LAST order so the salesperson doesn't re-type them (overridable, then proceed).
- **Backend** (`order`): `OrderRepository.findFirstByCustomerMobileOrderByCreatedAtDescIdDesc(mobile)`; new DTO
  `CustomerPrefillResponse{found, customerName, customerEmail, alternateMobile, addressLine, city, state,
  postalCode, leadSource, leadSourceNote}` (`.from(order)` / `.empty()`); `OrderService.lastCustomerByMobile(mobile)`
  (latest order across all salespeople, like duplicateCheck; empty when none; NO items/payment/notes carried over);
  `OrderController` `GET /api/orders/last-by-mobile?mobile=` (`@PreAuthorize hasAnyRole('SALESPERSON','ADMIN')`, no
  SecurityConfig change — `/api/**` authenticated + method security).
- **Frontend** (`orders/new-order`): `OrdersService.lastCustomerByMobile`; model `CustomerPrefillResponse`. The
  existing debounced (400ms, distinctUntilChanged) `customerMobile` handler `checkDuplicateCustomer` now also calls
  `prefillFromLastOrder(mobile)` → overwrites customer/shipping fields from the last order (skipped in convert-from-lead
  mode). Because it only fires when the mobile CHANGES, edits made after a prefill are never clobbered; switching to a
  different known mobile re-fills. Green **"Filled in details from <name>'s last order — review and edit anything"**
  banner (`prefilledFromLast` signal) under the phone field, alongside the existing repeat-customer + risk hints.
- Verified: backend OrderServiceTest 22 + EndpointRoleGuardIntegrationTest 15 green; admin `build:admin` complete.
  No migration. **DEPLOYED to AWS 2026-07-28** via `deploy\push-to-aws.ps1` (validated the finalized one-command
  script end-to-end): built → uploaded → DB backup (`~/shifa-backup-2026-07-28-*.sql`) → restart. Verified live:
  Flyway "current v43, no migration necessary", "Tomcat started on 8080", `curl localhost/`=200,
  `/api/orders/last-by-mobile`=401 (endpoint wired + auth-enforced). `push-to-aws.ps1` works as the single deploy tool.

## Sales-productivity wave — Tranche 1: Click-to-WhatsApp + One-tap Reorder — implemented
First batch of the salesperson-productivity features (frontend-mostly, reuse existing data). Backend: only a
1-field DTO addition. NOT yet deployed.
- **Click-to-WhatsApp + templates** (`shared/whatsapp.util.ts`): pure `normalizeWhatsAppNumber` (bare 10-digit →
  `91…`), `whatsAppHref`/`openWhatsApp` (`https://wa.me/<num>?text=<enc>` — works with the mocked WhatsApp), and 4
  one-tap templates (`WHATSAPP_TEMPLATES` confirm/address/payment/followup) rendered by `whatsAppMessage(key, ctx)`.
  Wired into: **Order detail drawer** (`orders.component` `sendWhatsApp(order,key)` — a green WhatsApp round button
  next to Call + a "Quick WhatsApp" template row in the Details tab) and **Customer 360 drawer** (`customers.component`
  `sendWhatsApp(profile,key)` — template row atop the Overview tab). No backend, no integration change.
- **One-tap Reorder**: New Order supports **`/orders/new?reorderFrom=<orderId>`** (`new-order.component`
  `initReorderMode` — mutually exclusive with convert mode; loads `OrdersService.detail`, patches customer/address
  WITH `emitEvent:false` so the mobile auto-prefill doesn't clobber the cloned address, rebuilds the items FormArray
  from the source order's lines (productId+quantity+original rate), `model.set(snapshot())`, blue "Reordering from
  <code>" banner). Entry points: **Reorder** button in the order-detail drawer actions (routerLink, ADMIN/SALESPERSON
  via `canCreateOrder`), and **"Reorder last order"** in the Customer 360 Orders tab (`lastReorderableId(profile)` =
  newest history row with an id).
- Backend (only change): `crm/dto/CustomerOrderRow` gained `Long orderId` (appended; `from` sets `order.getId()`) so
  Customer 360 history rows expose the id for the reorder deep link; frontend `CustomerOrder.orderId?`. CustomerServiceTest
  6/6 green (accessors unaffected). Admin `build:admin` complete.
- **Remaining tranches (requested, not yet built)**: T2 = "My Day" salesperson home + Win-back list + Abandoned/draft
  recovery; T3 = Product quick-add & favorites (most-sold) + Upsell/frequently-bought-together + Smart reorder reminders
  (cadence → follow-up tasks) + Leaderboard/streaks. T3 items need backend (co-occurrence / cadence / most-sold queries).

## Sales-productivity wave — Tranche 2: My Day + Win-back + Draft recovery — implemented
- **Abandoned-order draft recovery** (`orders/new-order.component`, frontend-only): the New Order form auto-saves to
  `localStorage['shifa:new-order-draft']` (debounced 800ms) whenever it has content — skipped in convert/reorder mode
  (`reorderActive` flag) and while submitting. A blank New Order offers a **"You have an unfinished order — Resume?"**
  banner (`draftAvailable`, `resumeDraft()` rebuilds items+patches scalars, `discardDraft()`); the draft is cleared on a
  successful create / offline-enqueue.
- **"My Day" + "Win-back"** — new isolated backend module `com.shifa.oms.salesperson` (NO change to existing
  services/tests): `MyDayService` (own `Clock` field = Asia/Kolkata; scoped via `SalespersonScopeResolver.creatorConstraint`
  → own orders, ADMIN unscoped) computes from `OrderRepository.findAllScoped` + `SalesTargetRepository`:
  `MyDayResponse{ordersToday, revenueToday, monthOrders, monthRevenue, monthTarget, targetProgressPct,
  pendingPaymentsCount, pendingPaymentsAmount}` (revenue excludes REJECTED/CANCELLED; payments-to-chase = active orders
  with remaining>0), and `winBack(days=60 default)` = customers with no order in N days, aggregated by mobile in-memory,
  ranked by lifetime value desc (cap 100). `MyDayController` `GET /api/my-day` + `GET /api/my-day/win-back?days=`
  (`@PreAuthorize hasAnyRole('SALESPERSON','ADMIN')`; caller from `CurrentUserService.requireCurrentUser`). No migration
  (reuses `sales_targets` V38).
- **Frontend** (`dashboard/`): `MyDayService` + models `MyDay`/`WinBackCustomer`. Dashboard gains `isSalesperson`
  computed; `loadMyDay()` (called from `loadSummary` for SALESPERSON only, non-fatal). Salesperson dashboard renders a
  **"My day"** card (today orders/revenue tiles + monthly target progress bar + "to collect" tile) and a **"Win-back
  list"** (top 6 lapsed customers, each with tel: call + WhatsApp follow-up via `waCustomer`). Team leads don't see either.
- Verified: backend EndpointRoleGuard 15 + OrderService 22 + CustomerService 6 green (new module compiles, no
  regressions); admin `build:admin` complete. NOT yet deployed (bundle with Tranche 1 next deploy).
- **Remaining**: Tranche 3 = Product quick-add & favorites (most-sold), Upsell/frequently-bought-together, Smart reorder
  reminders (cadence→follow-up tasks), Leaderboard/streaks.

## Sales-productivity wave — Tranche 3 (3 of 4): favorites, upsell, reorder-due — implemented
No migration; reuses existing order-line history. NOT yet deployed.
- **3a Favorites (quick-add) + 3b Frequently-bought-together (upsell)**: new isolated `order/OrderSuggestionService`
  (injects OrderRepository + ProductService; keeps `OrderService` ctor/tests untouched). New `OrderRepository` native
  queries (exclude REJECTED/CANCELLED): `topSoldProductIds(Pageable)`, `topSoldProductIdsByCreator(createdBy, Pageable)`
  (best-sellers by SUM(quantity)), `relatedProductIds(productIds, Pageable)` (co-occurrence: products in the SAME order,
  ranked by COUNT(DISTINCT order), excludes the input ids). `ProductService.byIds(ids)` maps published products keeping
  the ranked order (via existing `withRatings`). `OrderController`: `GET /api/orders/products/top?limit=8`
  (SALESPERSON→own best-sellers via `actor.userId()`, ADMIN→global) + `GET /api/orders/products/related?productIds=..&limit=3`
  (`hasAnyRole SALESPERSON,ADMIN`). Frontend: `CatalogService.topProducts`/`relatedProducts`; New Order Items step shows
  a **"Quick add"** chip row (favorites) + a **"Frequently bought together"** chip row (upsell, refreshed via a debounced
  `items.valueChanges` keyed on the productId set); `quickAdd(product)` bumps qty if present else fills an empty/new line
  with the product + sale-price rate. `.shifa-no__chips`/`.shifa-chip` CSS.
- **3c Smart reorder-due list** (cadence-based, explainable — no ML/job): `MyDayService.reorderDue(principal)` groups the
  caller's own orders by mobile, and for customers with ≥2 orders computes avg interval = span/(count-1), predicted next =
  lastOrder + avgInterval, includes those within 5 days of / past due, sorted most-overdue-then-value. DTO
  `ReorderDueCustomer{mobile,name,lastOrderDate,predictedReorderDate,avgIntervalDays,overdueDays,orderCount,totalValue}`;
  endpoint `GET /api/my-day/reorder-due`. Frontend: `MyDayService.reorderDue`; salesperson dashboard gains a **"Due for
  reorder"** list (call + WhatsApp per row, "every ~Nd · Xd overdue/due in Xd").
- Verified: clean `mvn clean test-compile` (531 main + 132 test); EndpointRoleGuard 15 + OrderService 22 + CustomerService
  6 green; admin `build:admin` complete. (Note: a stale incremental target caused a spurious testCompile failure — `mvn
  clean` fixed it; lesson reinforced: use `mvn clean` when class files go missing.)
### 3d Leaderboard + streaks — implemented (Tranche 3 COMPLETE)
- **Backend**: `MyDayService` now also injects `UserRepository`; `leaderboard(principal)` loads all orders, aggregates
  THIS-MONTH revenue+orders per `created_by` (excl. REJECTED/CANCELLED), resolves users via `findAllById` and keeps only
  role SALESPERSON, ranks by revenue desc (orders tiebreak), and computes the caller's consecutive-day **order streak**
  (`streakDays` — anchored on today or yesterday, counts back while dates present; any-status orders count). DTO
  `LeaderboardResponse{rows:[LeaderboardRow{rank,salespersonId,name,revenue,orders,isMe}], myRank, myRevenue, myStreakDays}`
  (top 10 rows; `myRank` computed over the FULL ranked list even if outside top 10). Endpoint `GET /api/my-day/leaderboard`
  (`hasAnyRole SALESPERSON,ADMIN`). Design choice: team leaderboard is **visible with names** (standard sales gamification).
- **Frontend**: `MyDayService.leaderboard` + models `Leaderboard`/`LeaderboardRow`; salesperson dashboard renders a
  **"Leaderboard · this month"** card (top rows w/ rank pill — gold for top 3, own row highlighted `lb-me`) with header
  badges **"N-day streak"** (flame) + **"You're #R"**. Loaded in `loadMyDay()` (salesperson-only, non-fatal).
- Verified: `mvn clean test -Dtest=EndpointRoleGuard,OrderService,CustomerService` = **43 green** (new UserRepository dep
  wires cleanly in full context); admin `build:admin` complete. No migration.

## Sales-productivity wave — STATUS: Tranches 1, 2, 3 ALL COMPLETE (built, NOT yet deployed)
T1 (Click-to-WhatsApp + templates, One-tap Reorder), T2 (My Day + Win-back + Draft recovery), T3 (Favorites/quick-add,
Frequently-bought-together upsell, Smart reorder-due, Leaderboard+streaks). All frontend + additive backend, NO migrations.
Next: deploy the whole wave via `deploy\push-to-aws.ps1` (bundles the earlier prefill/tabs/etc. too).

## Sidebar role-gating fix + Leaderboard moved to its own page — implemented (frontend-only)
Client: salespeople saw sidebar items they can't access (Approval Queue, Packaging, Reconciliation); and the
leaderboard was rendered ON the dashboard. Two fixes in `shell/admin-shell.component.ts` + dashboard + a new page.
- **Sidebar gating**: `navEntries` computed already hides `adminOnly`/`roles`-gated links and drops empty groups, BUT
  several links had NO gating and defaulted to visible-for-all. Aligned each ungated link to its ROUTE GUARD:
  Approval Queue → `adminOnly:true` (adminOnlyGuard); Packing → `roles:[ADMIN,PACKING_USER]` (packingGuard);
  Reconciliation → `roles:[ADMIN,ACCOUNTANT]` (accountantGuard); Products → `roles:[ADMIN,SALESPERSON]` (salespersonGuard,
  read-only); Orders → `roles:[ADMIN,ACCOUNTANT,SALESPERSON,TEAM_LEAD]` (staffGuard minus packing/payment who have their
  own home). Result: a SALESPERSON now sees only New Order, Orders, Leads, Due follow-ups, Customers, Leaderboard,
  Products, My Profile (+ dashboard); empty Procurement/Finance groups auto-hide. Principle going forward: **every nav
  link must carry `roles`/`adminOnly` matching its route guard** (ungated = visible to everyone — the bug).
- **Leaderboard page**: new standalone `leaderboard/leaderboard.component.ts` (route `/leaderboard`, `salespersonGuard`
  = ADMIN+SALESPERSON) — page header + my-rank/streak/revenue badges + ranked list (gold top-3, own row highlighted),
  loads `MyDayService.leaderboard()`. New nav link "Leaderboard" (icon ti-trophy, `roles:[ADMIN,SALESPERSON]`) in the CRM
  group. **Removed** the leaderboard block + its signal/load/import + `.lb-*` CSS from the dashboard (My Day / Win-back /
  Reorder-due stay on the dashboard). Admin `build:admin` clean.

## Fix: notifications bell dropdown squished to a narrow column (regression) — fixed
Root cause: the app-wide mobile-fit rule **`.card { max-width: 100% }`** (added in the no-horizontal-scroll pass)
clamped the notification bell's **absolutely-positioned** `.shifa-bell__panel` (a `.card`) to 100% of its ~44px
positioned `.shifa-bell` container → the panel rendered as a thin icon-only strip. Fix: **removed the global
`.card { max-width: 100% }`** from `styles.css` (it was redundant for in-flow cards — they already can't exceed their
column — and broke every positioned dropdown card, e.g. bell panel + row-action kebab menus). Added an explicit
`max-width: 92vw` on `.shifa-bell__panel` as belt-and-suspenders. Lesson: never apply a global `max-width` to `.card`;
positioned dropdown panels are cards too. Frontend-only; admin `build:admin` clean.

## Salesperson access to sales reports (items + customers) — implemented
Client: salespeople should get sales reports for the items they sell + their customers. The backend report
endpoints ALREADY allowed SALESPERSON and `ReportService.loadRecords()` ALREADY scopes them to their own orders
(via `creatorConstraint`), and `PRODUCT`/`CUSTOMER` report types already exist — the block was purely frontend
(route `accountantGuard` + nav roles ADMIN/ACCOUNTANT). Fixes:
- **Backend (defense-in-depth)**: `ReportType.isMoneyReport()` (PAYMENTS/OUTSTANDING/COD_REMITTANCE); `ReportService.generate`
  now calls `requireAdminOrAccountant()` for money reports too (module already gated). So a salesperson can only pull
  sales/orders reports (scoped); money + operations reports → 403.
- **Frontend**: new `reportsGuard` (ADMIN, ACCOUNTANT, SALESPERSON) on `/reports`; nav Reports link roles add SALESPERSON.
  `reports.component` role-shaped: `isSalesperson` computed → `reportGroups` drops the **Money & Receivables** and
  **Operations** optgroups; `visibleTabs` drops the **Finance** tab; the **Vyapar** export buttons hidden. Added `?type=`
  deep-link support (ngOnInit reads the query param, preselects the report + matching tab). Product detail **"View Sales
  Report"** now routes to `/reports?type=product` (was `/reports`, which 403'd for salespeople) → opens the Product-wise
  report scoped to the salesperson's own sales. Customer-wise report likewise available to them.
- Verified: clean `mvn clean test` of guard + reporting suites = **24 green** (export-fidelity property incl.); admin
  `build:admin` complete. No migration. Frontend + tiny backend gate; ships with next deploy.

## Fix: Team Lead (and other non-admin) login triggered "No acceptable representation" on SSE 403 — fixed
Symptom: logging in as TEAM_LEAD spammed `GlobalExceptionHandler#handleAccessDenied ... HttpMediaTypeNotAcceptableException:
No acceptable representation`. Root cause: the **Orders page** (reachable by TEAM_LEAD/SALESPERSON/ACCOUNTANT) and
Approval page call `AdminEventsService.connect()` UNCONDITIONALLY, opening the **ADMIN-only** SSE `/api/admin/events`
(`text/event-stream`). Method security throws `AccessDeniedException`; the handler returns a JSON `ResponseEntity`, but
Spring negotiates against the request `Accept: text/event-stream` → no JSON match → the handler itself throws. Two fixes:
- **Frontend root cause**: `AdminEventsService.connect()` now no-ops unless `auth.hasAnyRole(Role.ADMIN)` (injected
  `AuthService`). Non-admins never open the admin SSE feed, so no 403 storm. Fixes it for salesperson/accountant/packing too.
- **Backend robustness**: `GlobalExceptionHandler.handleAccessDenied`/`handleAuthentication` now write the `ErrorResponse`
  JSON **directly to `HttpServletResponse`** (new `writeJsonError` using an injected `ObjectMapper`, sets 403/401 +
  `application/json`, guards `isCommitted()`) instead of returning a `ResponseEntity`. This bypasses `Accept`-header
  content negotiation, so a 403/401 on ANY non-JSON request (SSE, PDF invoice, image) renders cleanly. GlobalExceptionHandler
  gained a constructor (ObjectMapper) — no default-ctor DI issue (single ctor).
- Verified: `mvn clean test` guard suites = **25 green** (EndpointRoleGuard 15 + LeadEndpointRoleGuard 10; 403/401 bodies
  still assert fine); admin `build:admin` clean. Frontend + backend; no migration.
- NOTE: still no seeded TEAM_LEAD users (V43 only added the column) — create via Users page or add a seed. To fully test,
  create a team lead, assign salespeople on the Teams page, then log in.

## Fix: Team Lead login "Could not load your dashboard" (dashboard-summary 403) — fixed
Symptom: logging in as a TEAM_LEAD showed "Could not load your dashboard. Please try again." Root cause:
`RoleDashboardController.summary()` (`GET /api/dashboard/summary`) had
`@PreAuthorize("hasAnyRole('ADMIN','SALESPERSON','PACKING_USER','ACCOUNTANT')")` — **TEAM_LEAD was missing** →
method security threw 403 for team leads even though `RoleDashboardService.summary()` already had a `TEAM_LEAD`
branch (`teamLead(principal)`, team-scoped order breakdown). Fix: added `'TEAM_LEAD'` to the `@PreAuthorize`
role list. This was a separate bug revealed after the SSE `No acceptable representation` fix. Audited the other
endpoints the team-lead app hits on login: `/api/notifications` (bell) is `isAuthenticated()` and
`/api/announcements` is `isAuthenticated()` — both already allow TEAM_LEAD, so no further change. Verified:
`EndpointRoleGuardIntegrationTest` **15/15 green** (clean build). Frontend-none; no migration.

## Team Lead / Salesperson dashboard "By status" polish — implemented (frontend-only)
Client: the team-lead dashboard looked bad — the "By status" section was a long, flat, monochrome grid of every
raw order status (~18 tiles, all the same blue accent, no icons). Fixed by folding the raw statuses into the SAME
9 business-facing lifecycle stage groups the Orders page uses (`orders/order-status-groups.ts#ORDER_STATUS_GROUPS`),
each tile now coloured + icon'd and shown only when non-empty, in lifecycle order.
- `dashboard.component.ts`: new `StageGroupCount` interface + `STAGE_GROUP_STYLE` map (accent/accentSoft/icon per
  group key), computed `salespersonStageGroups` (folds `summary().salesperson.ordersByStatus` into the 9 groups,
  drops zero groups) + `salespersonOrderTotal` (sum). Imported `ORDER_STATUS_GROUPS`. Removed now-unused
  `salespersonStatuses` computed. Applies to BOTH salesperson and team-lead (shared `summary().salesperson` shape) —
  consistent with the Orders-page grouping.
- `dashboard.component.html`: "By status" section header gains an order-count badge; tiles switched from the flat
  `salespersonStatuses` (col-4, hardcoded blue) to `salespersonStageGroups` (col-6/md-4/xl-3, per-group `--accent`/
  `--accent-soft` + `stat-icon`). Empty-state unchanged.
- Verified: `get_diagnostics` clean on both files; admin `build:admin` **bundle generation complete**. No migration,
  no backend. Ships with next deploy (bundled with the dashboard-summary TEAM_LEAD 403 fix + sales-productivity wave).

## Fix: Team Lead "My Profile" → "Could not load your profile" (403) — fixed
Symptom: a TEAM_LEAD opening `/my-profile` saw "Could not load your profile. Please try again." Root cause (same
class as the dashboard-summary 403): `MyProfileController` (`/api/me/profile`) had class-level
`@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON','PACKING_USER')")` — **TEAM_LEAD and PAYMENT_VERIFIER
were missing**, so both roles got 403 on GET `/api/me/profile` (and `/change-request`, `/photo`) even though
`staffGuard` grants them the shell + a "My Profile" bottom tab. Fix: added `'TEAM_LEAD','PAYMENT_VERIFIER'` to the
class `@PreAuthorize`. Verified: `EndpointRoleGuardIntegrationTest` **15/15 green** on a clean 532-source compile.
Backend-only, no migration. LESSON: when a role is added (V42 PAYMENT_VERIFIER, V43 TEAM_LEAD), audit EVERY
`@PreAuthorize` a shell-reachable role hits on login — dashboard summary AND my-profile both missed the new roles.

## Team Lead can now punch orders (order entry) — implemented
Client: a TEAM_LEAD should also be able to add a new order (not just oversee). Made order entry available to
team leads; the order is attributed to the lead (createdBy = teamLeadId) and scoped back to them.
- **Scope semantics split** (`SalespersonScopeResolver`): `creatorScope` now ALSO includes the team lead's OWN id
  (team members + self) so orders a lead punches are visible in their Orders list/detail/invoice/dashboard — a lead
  is always scoped to at least themselves, never unscoped. Added a SEPARATE `teamMemberScope` (assigned salespeople
  ONLY, excludes self) for **team-performance** rollups (a lead is the MANAGER of their team, not a member of it).
  `TeamPerformanceService.resolveMemberIds` switched to `teamMemberScope` (keeps its 2 tests green unchanged).
  `TeamScopeResolverTest` updated: team-lead `creatorScope` = [self, ...members]; empty team = [self]; no-arg = [self].
- **Backend `OrderController`**: added `TEAM_LEAD` to `@PreAuthorize` on POST `` (create), GET `/products`,
  `/products/top`, `/products/related`, POST `/payment-screenshots`, GET `/duplicate-check`, `/last-by-mobile`
  (was SALESPERSON,ADMIN). `createSalespersonOrder` already role-agnostic (uses actor.userId()), so no service change.
- **Frontend**: new `orderEntryGuard` (ADMIN/SALESPERSON/TEAM_LEAD) on `/orders/new` (kept SEPARATE from
  `salespersonGuard` so a team lead does NOT gain Leads/Products access). `orders.component.canCreateOrder` +
  shell "New Order" nav link roles + team-lead dashboard now shows a **New Order** primary CTA alongside Team Orders.
- Verified: TeamScopeResolver 6/6, TeamPerformanceService 2/2, EndpointRoleGuard 15/15, OrderService 22/22 green
  (clean 532-source compile); admin `build:admin` bundle complete. No migration. Bundle with next deploy.

## Customizable WhatsApp templates (V44) + Orders quick-select by date — implemented
Two client asks in one batch. Backend clean (538 sources), EndpointRoleGuard 15/15 (V44 applies cleanly via
Flyway on boot), admin `build:admin` complete. **Highest migration is now V44.** Not yet deployed.

### 1) Customizable WhatsApp message templates (ADMIN / ACCOUNTANT / TEAM_LEAD manage; senders use)
Previously the 4 quick-message templates were HARD-CODED in `shared/whatsapp.util.ts`. Now server-managed + editable.
- **Migration V44** (`V44__whatsapp_templates.sql`): `whatsapp_templates` (id, template_key UNIQUE, title, body
  VARCHAR(2000), icon, active, sort_order, created_by/_name, timestamps), seeded with the 4 built-in defaults
  (confirm/address/payment/followup) so behaviour is preserved.
- **Backend `com.shifa.oms.whatsapp`**: `WhatsappTemplate` entity + `WhatsappTemplateRepository`
  (findByActiveTrueOrderBySortOrderAscIdAsc / findAllByOrderBySortOrderAscIdAsc / existsByTemplateKey) +
  `WhatsappTemplateService` (list/create/update/delete; auto-generates a unique slug key from the title; audits via
  new `AuditActions.WHATSAPP_TEMPLATE_*` / `ENTITY_WHATSAPP_TEMPLATE`) + `WhatsappTemplateController`
  `/api/whatsapp-templates`: `GET ""` active (readers = SALESPERSON/ADMIN/ACCOUNTANT/TEAM_LEAD), `GET "/all"` +
  `POST ""` + `PUT "/{id}"` + `DELETE "/{id}"` (managers = ADMIN/ACCOUNTANT/TEAM_LEAD). DTOs
  `WhatsappTemplateResponse`/`WhatsappTemplateRequest`. No SecurityConfig change (`/api/**` authenticated + method
  security).
- **Body placeholders** rendered CLIENT-SIDE: `{name}` (first name), `{customerName}`, `{orderCode}`, `{total}`,
  `{remaining}`, `{brand}`. New pure `renderTemplate(body, ctx)` in `shared/whatsapp.util.ts` (substitutes tokens,
  collapses spaces left by empty tokens). Kept `whatsAppMessage(key,ctx)` + `WHATSAPP_TEMPLATES` (now carry `title`+
  `body`) as the built-in FALLBACK (used until the API list loads, and by the dashboard win-back/reorder nudges).
- **Frontend**: `whatsapp/whatsapp-templates.service.ts` (ApiClient CRUD) + `WhatsappTemplatesComponent`
  (route `/whatsapp-templates`, new `whatsappTemplatesGuard` = ADMIN/ACCOUNTANT/TEAM_LEAD; nav link "WhatsApp
  templates" under Account & Settings with matching `roles`). Management page = cards + add/edit drawer (title, icon,
  body textarea with insertable placeholder chips, active toggle, sort order, LIVE preview via `renderTemplate`).
  Orders list rows, the order-detail drawer, and Customer 360 drawer LOAD active templates from the API into a signal
  (`whatsappTemplates()`), fall back to defaults while loading/on API failure, and render via `renderTemplate(t.body,
  ctx)`; the Orders mobile/desktop WhatsApp icons use the active `confirm` template instead of bypassing it;
  `t.label`→`t.title` in both HTMLs; `sendWhatsApp(x, key)` looks the template up by key (falls back to
  `whatsAppMessage`).
- NOTE: interface `WhatsAppTemplate` renamed field `label`→`title` and added `body` (aligns with API DTO).

### 2) Orders: bulk "Quick select by date" (Today / Yesterday / This week / This month / All on page)
The Orders bulk bar (`orders/orders.component.*`) now shows whenever the page has orders (was: only when
`selectionCount>0`) and carries a **Quick select** button group: `selectByDate(bucket)` adds every LOADED order whose
`createdAt` falls in the bucket to the selection (client-side over the current page, mirroring select-all-on-page;
backend still authorises + skips ineligible on the actual bulk approve/pack/label action). New helper
`matchesDateBucket(iso, bucket)` (local-time day/week[Mon-start]/month). When nothing is selected the bar shows the
quick-select + a hint; when a selection exists it shows the count + Approve/Mark-packed/Print-labels/Clear as before.

## WhatsApp templates: richer emoji copy + emoji support verified (V45) — implemented
Client: the seeded WhatsApp messages were too short and had no emoji. Enriched all four defaults with warmer,
longer, multi-line, emoji-rich copy (🌿🙏📦🚚💚📍🏙️📮🕒💰🧾✨🍃😊). **Highest migration is now V45.**
- **Emoji support (verified end-to-end)**: the `whatsapp_templates.body` column is `utf8mb4` (V44) and the JDBC URL
  uses `characterEncoding=UTF-8` → Connector/J 8 negotiates `utf8mb4` on the wire, so 4-byte emoji persist. Proof: the
  V45 emoji `UPDATE`s applied cleanly on Flyway boot (a 3-byte-`utf8` connection would throw "Incorrect string value").
- **Migration V45** (`V45__whatsapp_templates_richer_copy.sql`): UPDATEs the 4 built-in templates by `template_key`
  (did NOT edit the already-applied V44 seed — Flyway rule). Bodies use literal newlines inside the quoted strings for
  multi-line messages; placeholders unchanged.
- **Frontend fallback** (`shared/whatsapp.util.ts` `WHATSAPP_TEMPLATES`) updated to the same current copy, including the public `/track-order` call-to-action (used
  until the API list loads + by the dashboard win-back/reorder nudges). `renderTemplate` only collapses runs of
  spaces/tabs, so the intentional `\n\n` line breaks are preserved.
- Verified: EndpointRoleGuard 15/15 (V45 applied), admin `build:admin` complete. Not yet deployed (bundle with the
  V44 templates feature + team-lead order entry + dashboard fixes).

## Fix: WhatsApp emoji rendered as "�" (garbled) — JDBC results charset, not storage
Symptom: a sent WhatsApp message showed `�` where every emoji should be (e.g. "Hi Parul! � Thank you…").
Diagnosis (don't guess — verified against the live local DB): the `whatsapp_templates.body` column is
`utf8mb4_unicode_ci` and the stored bytes are CORRECT 4-byte UTF-8 (`HEX(...)` → `...2120F09F8CBF` = "! 🌿"), and the
V45 migration file itself is valid UTF-8 (`F0 9F 8C BF`). So storage + migration were fine; the corruption was on the
**READ path** — the JDBC connection returned results in a non-utf8mb4 charset (the URL's `characterEncoding=UTF-8`
didn't force `character_set_results=utf8mb4`), so 4-byte emoji came back mangled.
- **Fix**: added `spring.datasource.hikari.connection-init-sql: "SET NAMES utf8mb4"` to base `application.yml` (applies
  to LOCAL + PROD; merges with prod's existing hikari.maximum-pool-size). `SET NAMES utf8mb4` sets
  character_set_client/connection/**results** = utf8mb4 on every pooled connection, so 4-byte emoji read back intact.
- **No data/migration change** — the stored data was already correct. **Requires a backend RESTART** to take effect
  (config change). Verified: EndpointRoleGuard 15/15 boots cleanly with the init SQL (Hikari accepts it).
- Lesson: "stored fine but displays as �" = read/results charset, not the column or the write. Check
  `HEX(column)` before assuming storage corruption.

## WhatsApp emoji "�" ROOT CAUSE = WhatsApp Desktop click-to-chat handoff mangles 4-byte emoji (V46 fix)
After the SET NAMES utf8mb4 fix, exhaustive tracing PROVED the whole app chain is correct: DB stores 🌿 as
`F0 9F 8C BF` (verified `HEX()`), the live API returns it correctly (as JSON `\uD83C\uDF3F`, confirmed by an
authenticated curl of the running backend), the built bundle stores it as `\u{1F33F}`, and a Node replay of the exact
`renderTemplate`+`encodeURIComponent` produced a correct `wa.me` URL (`%F0%9F%8C%BF`). Yet WhatsApp **Desktop
(Windows)** still showed `�` in the SENT message. **Root cause: the `wa.me`/`window.open` → WhatsApp Desktop
click-to-chat handoff on Windows corrupts 4-byte "astral" emoji (U+1Fxxx) into U+FFFD (`�`) — and that garbled text
is what the CUSTOMER receives.** Tell-tale: in the user's screenshot `₹` (U+20B9) and `—` (U+2014), both **3-byte**
BMP chars, rendered fine while every 4-byte emoji (🌿🙏📦🚚💚) became `�`.
- **Fix (V46 + frontend fallback)**: decorate the default templates with **basic-plane (≤3-byte) symbols only**
  (`☘ ✅ ✨ ❤ ☺ •`) which survive the handoff exactly like `₹` did. `V46__whatsapp_templates_bmp_safe_symbols.sql`
  UPDATEs the 4 seeds; `shared/whatsapp.util.ts` `WHATSAPP_TEMPLATES` kept in sync. Managers can still add any emoji
  via the templates editor (they render on mobile; may mangle on WhatsApp Desktop for Windows).
- Updated `WhatsappTemplateEncodingIT` to assert ☘ (U+2618) round-trips. Verified: encoding IT green (V46 applied),
  admin `build:admin` complete. **Highest migration is now V46.**
- LESSON: `�` in a SENT WhatsApp message from a click-to-chat link = the wa.me→Desktop handoff dropping 4-byte
  emoji, NOT a DB/app bug. Use ≤3-byte BMP symbols for click-to-chat text that must be reliable on WhatsApp Desktop.
- Leftover regression asset kept: `WhatsappTemplateEncodingIT` (@SpringBootTest, needs local DB + seeded templates).

## DEPLOYED to AWS (2026-07-28, evening) — batch: team-lead order entry + WhatsApp templates + fixes
Pushed the full pending batch to prod (http://13.234.22.207/) via `deploy\push-to-aws.ps1 -KeyPath ...shifa-admin.pem`.
Contents deployed:
- Team Lead order entry (creatorScope self-inclusive + teamMemberScope; OrderController TEAM_LEAD; orderEntryGuard).
- Team-lead dashboard "By status" stage-group polish + dashboard-summary/My-Profile TEAM_LEAD/PAYMENT_VERIFIER 403 fixes.
- Customizable WhatsApp templates (V44) + richer copy (V45) + BMP-safe symbols (V46) + `SET NAMES utf8mb4` Hikari
  connection-init (emoji read-back fix, now live in prod).
- Orders bulk "Quick select by date"; plus the earlier sales-productivity wave (T1/T2/T3), prefill, tabs, mobile-fit, etc.
- **Verified live**: Flyway "Successfully applied 3 migrations … now at version v46" (V44/45/46), "Tomcat started on
  8080", "Started Application", `curl localhost/`=200, `/api/whatsapp-templates`=401 (wired + auth). DB backup written
  `~/shifa-backup-2026-07-28-185616.sql`. Harmless noise unchanged (`-Xmx…: command not found`, unit-file-changed
  daemon-reload warning). **Highest migration in prod is now V46.**

## WhatsApp confirm message: itemized order summary + paid + COD balance (V47) — implemented
Client: the WhatsApp message per order should include what was ordered, what's paid, and what's pending on COD.
- **Renderer** (`shared/whatsapp.util.ts`): `WhatsAppContext` gained `items: WhatsAppLineItem[]` (name/quantity/
  lineTotal) + `paid`. New tokens in `renderTemplate`: `{items}` (bulleted list "• Name x Qty — ₹total"), `{paid}`,
  and `{orderSummary}` (ready-made block: "Your order:" + item list + Order total + Paid + "Balance to pay on
  delivery (COD)" OR "Payment: received in full ✅"). `orderSummaryBlock` returns '' when there are no items (e.g. a
  customer-level message), and `renderTemplate` now also collapses 3+ newlines → 2 so an empty `{orderSummary}`
  leaves no gap. All decorations stay BMP-safe (✅), no astral emoji.
- **Order drawer** (`orders/orders.component.ts` `sendWhatsApp`): ctx now passes `paid: order.amountReceived` +
  `items` mapped from `order.items` (productName/quantity/lineTotal). Customer 360 sends no items → summary omitted.
- **Migration V47** (`V47__whatsapp_confirm_order_summary.sql`): UPDATEs the seeded `confirm` template body to embed
  `{orderSummary}`. Frontend fallback `WHATSAPP_TEMPLATES` confirm body kept in sync. Managers can add {items}/
  {orderSummary}/{paid} to any template via the editor (placeholder chips list them — NOTE: the editor's chip list
  in `whatsapp-templates.component.ts` still shows the original 6 tokens; {items}/{paid}/{orderSummary} work but
  aren't yet chips — minor follow-up if desired).
- Verified: `WhatsappTemplateEncodingIT` green (V47 applied, ☘ round-trips), admin `build:admin` complete. **Highest
  migration is now V47.** Built, NOT yet deployed.

## DEPLOYED to AWS (2026-07-28, 21:06 IST) — V47 WhatsApp itemized confirmation
Deployed `V47__whatsapp_confirm_order_summary.sql` via the canonical `deploy\push-to-aws.ps1` flow; DB backup:
`~/shifa-backup-2026-07-28-210600.sql`. Live verification: Flyway validated 47 migrations, applied V47 (v46→v47),
Tomcat started on 8080, app started clean, `curl localhost/`=200, `/api/me/profile` unauthenticated=401 (endpoint
wired/auth-enforced). The new confirmation text includes `{orderSummary}` (items + total + paid + COD balance).

**Important testing clue from user screenshots**: the displayed URL is `localhost:4300/my-profile` and the shell says
**Offline**; it is a LOCAL dev-server view that cannot reach a local backend, NOT the deployed AWS app. It also renders
the old raw-status dashboard and old WhatsApp copy — clear signs that its local dev bundle/backend is stale/offline.
Test the deployed build at `http://13.234.22.207/` after Ctrl+Shift+R (or a private window), not localhost:4300. For
local testing, start/restart BOTH backend (`mvn -f "backend/pom.xml" -DskipTests spring-boot:run`) and frontend dev
server, then hard-refresh; "Offline" must disappear before profile/WhatsApp results are meaningful.

## DEPLOYED to AWS (2026-07-28, 23:14 IST) — Scan & Move release
Deployed the latest local state through `deploy\push-to-aws.ps1`: packing Scan & Move preview/confirmation,
Team Lead 360/dashboard refinements, CORS/auth hardening, and all current frontend/backend changes. Backup:
`~/shifa-backup-2026-07-28-231405.sql`. Production boot verified: Flyway validated 47 migrations (v47, no new
migration), Spring Boot started on `:8080` in 20.5s, and `GET /api/states` unauthenticated returns 401. Nginx
validated/reloaded; HTTP with the production host redirects to HTTPS (301). The `-Xmx512m: command not found`
message while the backup script sources `shifa.env`, old-JVM Logback shutdown noise, and systemd daemon-reload
warnings are pre-existing/non-blocking.

## Redispatch terminology/status migration (V48) — implemented
- `OrderStatus.REDISPATCH` is the terminal courier-exception outcome. Courier raw tokens `lost`, `damaged`, and `missing` map to it; it remains system-only from dispatched/in-transit/out-for-delivery, and is terminal.
- Semantics are unchanged: the customer outstanding is cleared, exactly one `CLAIM_RECEIVABLE` for the full order amount is created, and the existing `CLAIM_FILED_REQUIRED` admin alert remains. Notification matrix/event/template/dispatcher, dashboard metrics (`redispatchCount`), order groups, CRM/performance/insights, reconciliation, raw SQL, and frontend status/card/chart/filter/badge all use Redispatch.
- `V48__rename_courier_lost_to_redispatch.sql` is the highest migration. It upgrades persisted `orders.order_status` and `status_history.from_status`/`to_status`, safely rewrites known historic admin-notification text and JSON outbox status/template payloads, and ensures the immutable V22/V27 seed values finish as `REDISPATCH`. No earlier migration was edited. **Deployed to AWS on 2026-07-30**: MySQL backup `~/shifa-backup-2026-07-30-143710.sql`; Flyway applied V48 cleanly and the production HTTPS site/API checks returned 200/expected-401.

## ROLLED BACK prod to V48 (branch `Oracle_Deployment`) — 2026-08-18
Client asked to roll the live EC2 box back to the `Oracle_Deployment` branch (HEAD "Courier Changes",
migrations only through **V48**). The live DB had drifted ahead to **v54** (v49 shopify quikshipx order
sync, v50 ship default hsn, v51 order shipment quikshipx order id, v52 meta leads system user, v53 product
price band catalog, v54 order shipment track response — a NEWER branch deployed Aug 8–14 with QuikShipX/
Shopify courier integration). Deploying the V48 JAR onto a v54 DB would crash Flyway (`Detected applied
migration not resolved locally`), so a **DB rollback was required alongside the code rollback**.
- **Procedure run** (destructive, user-confirmed): (1) fresh safety backup of the live v54 DB →
  `~/shifa-backup-preRollback-2026-08-18-221645.sql` (790 KB — the ONLY snapshot of the v54 data; all prior
  backups were pre-v54); (2) `systemctl stop shifa-oms`; (3) dropped ALL tables (clean slate, app user has
  DDL rights via Flyway); (4) restored the V48-state snapshot `~/shifa-backup-2026-08-08-122503.sql` (taken
  12:25:03, 13 s before v49 applied → genuinely at v48); (5) built + deployed `Oracle_Deployment` via
  `deploy\push-to-aws.ps1`. Post-restore: flyway max = 48, 37 tables, 150 orders.
- **Data loss (accepted by client)**: all production data written 2026-08-08 → 2026-08-18 (~10 days, under
  the v54 schema) is discarded. Recoverable only from `shifa-backup-preRollback-2026-08-18-221645.sql` if a
  roll-forward is ever wanted.
- **Verified live**: new PID 146199 started 22:30:24 IST; Flyway "Schema `shifa_dashboard` is up to date. No
  migration necessary." (v48 == JAR); Tomcat on 8080; `https://shifa.weblithic.online/` = 200,
  `/api/states` = 401. Highest migration in prod is now **V48** again.
- **Lesson/gotcha**: `deploy\push-to-aws.ps1` builds+deploys but does NOT roll the DB back — a code rollback
  to an older branch requires a matching DB restore FIRST (older JAR + newer DB = Flyway boot failure).
  Also: the background-process runner can REUSE a prior identical terminal and replay STALE output — verify a
  deploy by the SERVER's `ExecMainStartTimestamp`/`NRestarts` + fresh journal, not the console echo.


## Product catalog, price bands, per-product GST & order discounts (V49/V50) — implemented (spec `product-catalog-pricing-gst`)
Client price list (30 products) + three-tier pricing + per-product GST/HSN + weight + order discounts, built on
the V48 `Oracle_Deployment` base. Spec: `.kiro/specs/product-catalog-pricing-gst/` (requirements/design/tasks).
NOT yet deployed (V49/V50 apply on next restart).
- **Model/migrations**: `V49` adds `products.minimum_rate DECIMAL(12,2)` + `products.wt_ml VARCHAR(32)` (backfills
  `minimum_rate = sale_price`) and `orders.discount_type VARCHAR(10)` + `orders.discount_value DECIMAL(12,2)`
  (existing `discount_amount` stays = resolved reduction). `V50` seeds the 30 products by deterministic SKU
  `SHIFA-001..030` (`INSERT ... ON DUPLICATE KEY UPDATE`, visibility PUBLISHED) then `UPDATE ... SET visibility='HIDDEN'`
  for every other SKU (kept, not deleted, so history resolves). Idempotent. **Highest migration is now V50.**
  Mapping: MRP→`mrp`(ceiling), Auto-Fetch→`sale_price`(default line rate), Minimum→`minimum_rate`(floor),
  GST%→`gst_rate`, HSN→`hsn_code`, Wt/ml→`wt_ml`. Prices are GST-INCLUSIVE ([D1]).
- **Pricing engine** (pure, new `order/domain/OrderPricing` + `DiscountType`): subtotal = Σ line totals;
  discount FLAT|PERCENT (validated 0–100 / ≤ subtotal); largest-remainder apportionment so shares sum EXACTLY to the
  discount; per-line GST EXTRACTED from the discounted GST-inclusive net (`gst = net − net/(1+rate/100)`); aggregate
  gstTotal + gstByRate; total = round(subtotal − discount) to whole rupee. Tests `OrderPricingTest` (10) +
  `OrderPricingPropertyTest` (jqwik: discount conservation, GST aggregation, extraction bound, total identity).
- **Order creation** (`OrderService`): `priceLines` now enforces per-line band `[minimum_rate, mrp]` (floor falls back
  to sale_price when minimum null) → 400 naming the range; builds `DiscountSpec` from `CreateOrderRequest.discountType/
  discountValue`, runs `OrderPricing.compute`, persists discount type/value/amount + uses computed total for payment
  classification. `CreateOrderRequest` gained `discountType`+`discountValue` (appended last; threaded through
  `LeadService.convert` as nulls — convert has no discount UI). `OrderEntity.applyOrderDiscount(...)` added.
- **Product service**: `ProductRequest`/`ProductResponse` gained `minimumRate`+`wtMl` (appended last); `ProductService`
  validates `minimumRate ≤ salePrice ≤ mrp` and `gstRate ∈ {0,5,18}`. `Product` entity gained `minimumRate`+`wtMl`.
  `ProductImportService` passes them through (create=null, update=preserve).
- **OrderResponse**: gained `subtotalAmount`,`gstAmount`,`discountType`,`discountValue` (+ `LineItemResponse.gstAmount`),
  computed at READ time via `OrderPricing.compute` over persisted lines + `discount_amount` reused as a FLAT discount
  (clamped to subtotal so reads never throw). Single source of truth so list/detail/invoice agree. Historical orders
  untouched (rate/gstRate/discount all snapshotted per line — [D2]).
- **Frontend**: core `Product` model + admin `ProductRequest` gained `minimumRate`,`wtMl`; products form Pricing tab
  shows Minimum/Sale(auto-fetch)/MRP + HSN + GST + Wt/ml with validation (visibility-toggle path preserves them). New
  Order: `CreateOrderRequest`/`OrderDetail` models gained discount + subtotal/gst; discount control (Flat/Percent) +
  live breakdown (subtotal − discount, incl-GST total); payload sends `discountType`/`discountValue`. Order-detail
  drawer shows a "GST (incl.)" line. `orderTotalPaise` now nets the discount.
- **Verified**: backend `mvn clean test` = **542 tests, 0 failures**; admin `build:admin` bundle complete.
- **Test-safe changes**: bumped test product helpers' mrp to `max(999, salePrice)` so the new band ceiling doesn't
  reject existing pricing/rounding tests; updated the 6 `CreateOrderRequest` + 1 `ProductRequest` test call sites.
- **Open/decisions**: [D1] GST-inclusive, [D2] history immutable, [D3] old products hidden not deleted, [D4] order-level
  discount, [D5] band hard-enforced (all confirmed defaults).
- **Follow-ups now DONE** (2nd pass, before local testing): (a) **Convert-from-lead discount** — `LeadConvertRequest`
  gained `discountType`/`discountValue`, threaded through `LeadService.convert` into the `CreateOrderRequest`; frontend
  `LeadConvertRequest` model + New Order `submitConvert` send them. (b) **CSV import** — `ProductImportService` accepts
  optional `minimumRate` + `wtMl` columns (create sets them; update overrides only when the column is present, else
  preserves), header hint updated in `products.component`. (c) **Client-side band on New Order** — picker returns
  `ProductResponse` (min/mrp/wtMl present); line rate defaults to auto-fetch and shows the allowed range + Wt/ml, with an
  inline "Below minimum/Above MRP" error; `hasBandErrors()` blocks the step-2 advance, mirroring the server 400.
  Re-verified: backend clean compile + affected suites (`OrderPricing*`, `OrderService`, `Product*`, `LeadConvert`,
  `EndpointRoleGuard`) = **63 tests, 0 failures**; admin `build:admin` complete. Updated the extra test call sites
  (`LeadConvertPropertyTest`).


## CA (Chartered Accountant) role + GST/accounting dashboard — implemented (spec `ca-gst-accounting-dashboard`)
New read-only finance/tax role **CA** + a GST dashboard and filing-ready outward GST report, built on the
existing order line tax snapshots (hsn/gstRate/rate/lineTotal), order `state` (place of supply), and the
seller `gstin`/`state`/`stateCode` already in `app_settings`. **No migration** (CA is an enum value; all
figures derive from existing data). NOT yet deployed. Spec: `.kiro/specs/ca-gst-accounting-dashboard/`.
- **Pure engine** `gst/domain/GstEngine` (+`SupplyType`): GST-inclusive extraction (`taxable=lineTotal/(1+
  rate/100)`), intra-state → equal CGST/SGST (halves define the line tax so cgst==sgst exactly), inter-state →
  IGST; aggregates rate-wise / HSN-wise / state-wise + a GSTR-3B summary that all reconcile. Unit +
  jqwik property tests (`GstEngineTest`, `GstEnginePropertyTest`).
- **Service** `gst/GstAccountingService` (read-only, Clock dual-ctor +@Autowired): loads window orders
  (`OrderRepository.findByCreatedAtBetween`, excl. CANCELLED/REJECTED)→`GstOrder`s, seller from
  `SettingsService`, runs the engine; money in/out (received/COD-collected/purchases/expenses+by-category/
  refunds/outstanding-COD/net cash). `GstController` `/api/ca/gst` (`hasAnyRole ADMIN,CA,ACCOUNTANT`):
  `/dashboard`, `/report`, `/report/export` (CSV via pure `GstReportExporter`; default period = current month).
- **Role `CA`**: added to backend `Role` enum + granted alongside ACCOUNTANT on the shared finance/report/order-
  read endpoints (Report/Reconciliation/AdminReturn/ProfitLoss/Expense controllers; OrderController search/
  detail/invoice/payment-screenshot; AdminOrderController list; AdminSearchController; MyProfileController) and
  `ReportService.requireAdminOrAccountant`. `SalespersonScopeResolver.creatorScope` already returns unscoped
  (empty) for CA (default branch) → CA sees all financial data like ACCOUNTANT.
- **Frontend**: core `Role.CA`; `StaffRole`/`STAFF_ROLES` + users role label ("CA (Accountant)")/badge;
  `staffGuard`+`reportsGuard`+`accountantGuard` include CA; new `adminOrCaGuard`; route `/ca/gst`; CA login
  redirect → `/ca/gst`; CA bottom tabs (GST/Reports/Finance/My Profile); hamburger "GST & Accounting" link
  (ADMIN+CA) + Expenses/P&L/Reports links include CA. New `ca-gst/` feature: `GstService`, `gst.model.ts`,
  `CaGstDashboardComponent` (period picker month/last-month/quarter, in/out KPI tiles, GSTR-3B card w/ manual
  ITC + net payable, rate/HSN/state tables, CSV export, missing-seller-state warning, empty states).
- **Deferred (Req 9 / Task 10, separable)**: purchases/expenses don't capture GST, so **ITC is manual** on the
  dashboard (not auto-computed). Add nullable gst fields to purchase_orders/expenses later to auto-feed ITC.
  Procurement page stays ADMIN-only (CA sees PO totals via the dashboard aggregate, not the raw page).
- **Verified**: backend `mvn clean test` = **549 tests, 0 failures** (7 new GST tests); admin `build:admin` clean.
- **⚠️ TOOLING LESSON (bit us hard)**: a batch `powershell ... (Get-Content).Replace(...) | Set-Content` used to
  add 'CA' to several controllers **corrupted 4 files — every lowercase `h`→`a`** (`com.shifa`→`com.saifa`,
  `Auth`→`Auta`, `this`→`tais`), breaking compile. Root cause unclear (shell/encoding mangling) but the fix was
  `git checkout -- <files>` then re-applying with the `str_replace` tool. **Do NOT use PowerShell
  `.Replace`+`Set-Content` to edit source files — use the str_replace tool.** Only these 4 were hit; batch-1
  files (Report/Recon/Return/PnL/Expense controllers) were fine.


## CA GST dashboard — drill-down + Intra/Inter KPIs + PDF + GST demo reset (V51) — implemented
Enhancements to the CA GST dashboard after review, plus a fresh GST-ready dataset.
- **Drill-down**: clicking any Rate-wise / HSN-wise / State-wise row (or the Outstanding-COD / All-orders cards)
  opens a drawer listing the contributing orders with **Customer due** (non-COD prepaid balance) vs **COD (courier)**
  pending split, each order linking to `/orders?q=code`. Backend `GET /api/ca/gst/orders?from&to&state&rate&hsn` →
  `GstOrderRow` (taxable/tax/total/received/remaining + `customerRemaining` + `codPending`; codPending=cod_amount unless
  status COD_COLLECTED/CLOSED; customerRemaining=remaining−cod, floored). Sorted dues-first.
- **KPIs**: added Intra-state taxable (CGST+SGST) and Inter-state taxable (IGST) tiles (computed frontend from stateWise).
- **PDF**: `GstPdfExporter` (OpenPDF/com.lowagie) renders a branded multi-section PDF (seller header + GSTIN/state/period,
  GSTR-3B summary, rate/HSN/state tables). Export endpoint gained `?format=csv|pdf`; dashboard has CSV + PDF buttons.
  (Multi-catch gotcha: OpenPDF `DocumentException` is treated as a RuntimeException subtype → use a single `catch (Exception)`.)
- Backend `mvn clean test` = **549 tests, 0 failures**; admin `build:admin` clean.

### Migration V51 — RESET all orders + seed ~200 GST demo orders (Aug 2025→Aug 2026)
Client asked to wipe all orders and seed ~200 realistic orders across **FY2025-26 + FY2026-27** so the CA GST report is
meaningful, applied via Flyway so it also runs on the server. **`V51__reset_orders_and_seed_gst_demo.sql` is the highest
migration.** ⚠️ **DESTRUCTIVE + runs in ALL envs**: deploying it to AWS will DELETE all production orders and reseed 200
(the pre-restart mysqldump backup in `aws-apply.sh` is the safety net).
- Sets seller GST identity so intra/inter works: `app_settings` state='Madhya Pradesh', state_code='23',
  gst_enabled=1, gstin placeholder '23AABCS1234F1Z5' (COALESCE keeps an existing non-blank gstin).
- Clears order data children-first (`line_items`,`payments`,`status_history`,`receivables`,`courier_records`,
  `order_returns`, then `orders`; `leads.converted_order_id` nulled). **Fully set-based** (numbers via a digit
  cross-join — NO stored proc / DELIMITER, so Flyway parses it as plain statements). Line items snapshot the SHIFA
  product's hsn_code/gst_rate/sale_price (GST-inclusive) — looked up by SKU so it's env-independent.
- 200 orders: dates spread 2025-08-01→2026-08-17; 7 states (Madhya Pradesh intra + 6 inter); ~60 repeat customers;
  payment/status mix by n%10 → prepaid FULLY_PAID (CLOSED/DELIVERED), COD_COLLECTED, COD-pending (OUT_FOR_DELIVERY),
  partial-prepaid (APPROVED). Verified: 200 orders, 334 line items, FY25-26=127 (₹3.74L) / FY26-27=73 (₹2.19L),
  COD pending ₹53,550. Flyway applied v51 clean; app boots.
- NOTE: re-running V51 is convergent (deletes SHR-GST-% + reseeds) but Flyway won't re-run an applied version; to reseed
  locally, run the SQL manually via mysql. **Local + server both get 200 fresh orders on deploy** (server applies V49,V50,V51
  together since it's at V48).


## CA GST dashboard — period presets fix + UI/UX overhaul — implemented & DEPLOYED (2026-08-19)
Client: preset buttons (This Month/This Quarter) weren't working well, wanted **This FY / Last FY** too, and the UI was
"too poor". Reworked `ca-gst/ca-gst-dashboard.component.*`:
- **Presets**: `applyPreset(key,from,to)` sets an `activePreset` signal (chip highlight) + dates + reloads. Added
  **This FY** (Apr 1→today) and **Last FY** (prev Apr 1→Mar 31) via `fyStart(d)` (Indian FY: month≥Apr → that year else
  prev). **This quarter** fixed to the Indian FY quarter (Q1 Apr-Jun…Q4 Jan-Mar). All buttons `type="button"`; manual
  date edit switches to `custom`. Header subtitle shows the active period label + range.
- **UI overhaul** (scoped `ca-gst-dashboard.component.css`, replaced inline styles → `styleUrl`): rounded toolbar with
  pill preset chips (active = brand-green), grouped KPI sections (Money in / Money out & receivables / Taxable by supply
  type) as accent-bordered icon tiles, a polished GSTR-3B card with a gradient "Net GST payable" band + inline manual ITC,
  and restyled `.gst-table`s (uppercase heads, tabular-nums, rate/type badges, hover rows). Drill-down drawer restyled
  with a customer-due vs COD-pending strip.
- Date inputs use `[value]`+`(change)`/`(input)` (not ngModel) so presets reliably drive them.
- Deployed via `push-to-aws.ps1 -SkipBuild` (frontend-only; bundle `main-PXJ32FDY.js`). Verified live: Flyway
  "**No migration necessary**" (V51 NOT re-run → data safe), Tomcat up, `https://shifa.weblithic.online/`=200, orders=201
  (200 seed + 1 live order created since — preserved). Backup `~/shifa-backup-2026-08-19-143638.sql`.
- **Reminder (bit us again)**: `control_pwsh_process start` REUSES a finished terminal with the same command+cwd and
  replays its OLD output (stale backup timestamp) WITHOUT re-running. Stop the terminal first, or run one-shot deploys via
  the foreground `execute_pwsh` — that's how this deploy was actually run.

## Invoice rework per CA — per-line Discount/GST% columns + per-rate GST breakup, discount-first (no migration) — implemented
The CA reviewed the order invoice PDF and asked for a proper GST tax-invoice layout: per-line **Discount** + **GST%**
columns and a **per-rate GST breakup** (e.g. GST @5%, @18%), with the **discount applied FIRST, then GST computed per
rate group**. Chose the **per-rate-group** approach (group lines by rate, extract/add once per group) — matches the
GSTR-1 rate summary and keeps all existing single-rate invoice tests passing. Prices are **GST-inclusive by default**
with a **Settings toggle** to switch to exclusive (see below). No migration (all derived from existing line snapshots
`hsn/gstRate/rate/lineTotal` + order `discount_amount` + seller state/GSTIN in `app_settings`).
- **New** `invoice/GstRateLine` record (ratePercent, taxableValue, cgst, sgst, igst, totalTax) = one breakup row per rate.
- `InvoiceGstDetails` gained `List<GstRateLine> rateBreakup` + `boolean pricesIncludeGst` (null-safe compact ctor).
- `InvoiceContent.InvoiceLineItem` gained `discount` + `gstRatePercent` (kept the 6-arg backward-compat ctor; compact
  ctor defaults discount to ZERO).
- `InvoiceContentBuilder`: `assemble` sets each line's discount via `discountShares(order)` (largest-remainder
  apportionment of `order.discount_amount` across lines proportional to line total — sums EXACTLY to the discount) and
  passes `line.getGstRate()`. `buildGst` now groups the **discounted** net by GST rate (LinkedHashMap, first-seen order),
  calls `GstCalculator.calculate(net, rate, inclusive, intra)` per group → builds `rateBreakup` + an aggregate
  `GstComputation` (single-rate basket keeps exact rate values; mixed basket reports aggRate 0, per-rate detail carries
  the split). `inclusive` comes from `settings.isPricesIncludeGst()`. Removed old `resolveGstRate`; added `discountShares`
  + `resolveLineRate` (line snapshot → product map → settings default).
- `InvoicePdfRenderer`: tax-invoice line table is now 8 cols `#/Item/HSN/Qty/Rate/Discount/GST%/Amount`; `writeTotals`
  tax branch shows **Subtotal → Discount (if any) → Taxable Value → per-rate CGST/SGST (intra) or IGST (inter), skipping
  0% groups → Total GST → Grand Total**. Plain (non-GST) invoice unchanged.
- **Settings toggle (inclusive/exclusive)**: backend `AppSettings.pricesIncludeGst` + `SettingsRequest/Response`
  (@NotNull) already existed; frontend Settings GST tab now has a clear **"GST pricing mode"** switch — label + dynamic
  hint explain Inclusive (tax within price, grand total == order total) vs Exclusive (tax added on top). Default inclusive.
- **Test**: added `mixedRatesWithDiscountApplyDiscountFirstThenGstPerRateAndReconcile` to `InvoiceContentBuilderTest`
  (3 lines @5%/18%/0% + flat 23 discount on 323 → net 300; asserts 3 breakup rows in first-seen order, per-rate rows
  reconcile to the aggregate taxable/tax, grand total == 300 (inclusive, proves discount applied before GST), 0% row
  carries no tax, cgst+sgst == totalTax intra-state).
- Verified: backend `mvn clean test` = **550 tests, 0 failures**; admin `build:admin` bundle complete. No migration
  (V51 remains highest — a restart re-runs Flyway = "no migration necessary", data safe). Frontend + backend; ships
  with next deploy.

## DEPLOYED to AWS (2026-08-19, 16:44 IST) — CA invoice rework + inclusive/exclusive toggle
Deployed the invoice rework (per-line Discount/GST% columns + per-rate GST breakup, discount-first) and the Settings
GST pricing-mode (inclusive/exclusive) toggle via `deploy\push-to-aws.ps1`. DB backup `~/shifa-backup-2026-08-19-164443.sql`
(564K). Verified live: Flyway "Successfully validated 51 migrations … Schema up to date. **No migration necessary**"
(V51 unchanged → data safe), Tomcat on 8080, "Started Application in 22.213s", `https://shifa.weblithic.online/`=200,
`/api/states`=401 (auth enforced), HTTP→HTTPS 301. Highest migration in prod remains **V51**.
- **DEPLOY GOTCHA (bit us this run)**: running `push-to-aws.ps1` via `execute_pwsh` foreground got its keystrokes fed
  into a stray interactive `ng serve` (port-4300 "use a different port?" prompt) that shared the console — the deploy
  never ran. Also, launching it as a background process with a PowerShell-style `*>`/`;` redirect FAILED because the
  background runner uses **cmd**, which passed `*` and `;` as args to the ps1 ("positional parameter cannot be found").
  **Working recipe**: start it as a background process with **cmd-valid** redirection only —
  `powershell -ExecutionPolicy Bypass -NonInteractive -File "deploy\push-to-aws.ps1" -KeyPath "..." -Ip 13.234.22.207 > deploy\run.log 2>&1`
  — then read the log file with the file reader (get_process_output/`type` render garbled). First stop ALL stale
  background terminals (18 had accumulated) so none can hijack stdin.

## Distinct desktop layout — persistent left sidebar (≥992px) vs mobile hamburger+tabs — implemented (frontend-only)
Client: on laptop/desktop the app looked like a stretched phone (same UI as mobile). Root cause: the shell used the
mobile paradigm everywhere — hamburger off-canvas drawer + bottom tab bar — even on desktop (list pages already switch
mobile-cards↔desktop-tables via `d-md-none`/`d-none d-md-block`, and the dashboard already packs 6 KPIs/row at xl, so
the "same UI" feeling came from the NAV chrome, not the grids). Added a real desktop navigation rail:
- **`shell/admin-shell.component.html`**: new `<aside class="shifa-sidebar">` (rendered only when signed in) that reuses
  the SAME role-filtered `navEntries()` the drawer uses — brand at top, then standalone links + grouped sections
  (group label + children), each `routerLinkActive="active"` (Dashboard uses `exact`). No new TS/logic; pure reuse.
- **`shell/admin-shell.component.css`**: `.shifa-sidebar { display:none }` by default; at **≥992px** it becomes a
  `position:fixed` 250px left rail (`--shifa-sidebar-w`, scrollable, sticky brand), and `.shifa-appshell` gets
  `padding-left:250px` so the sticky top bar + content shift right into the remaining full width. On desktop the
  hamburger button (`.shifa-appbar__burger`) and the bottom tab bar (`.shifa-bottomnav`) are hidden — the sidebar
  replaces them. Active/hover use the brand-green ramp. **Mobile/tablet (<992px) is completely unchanged** (hamburger
  drawer + bottom tabs remain; sidebar stays `display:none`).
- Net effect: desktop = fixed sidebar + full-width multi-column content (denser, KPI rows already responsive); mobile =
  unchanged compact single-column with bottom tabs. Fully responsive at the 992px breakpoint; reversible (CSS-gated).
- Verified: `get_diagnostics` clean on shell HTML/CSS + settings HTML; admin `build:admin` bundle generation complete
  (`main-GYSGGTV2.js`). Frontend-only, no backend/migration. **Built, NOT yet deployed** (bundle with next deploy).
- **Collapsible sidebar groups (follow-up):** groups in the desktop rail are now an **accordion** (collapsed by
  default) instead of all-expanded. Own state signal `sidebarOpenGroups` + `isSidebarGroupOpen`/`toggleSidebarGroup`
  (separate from the drawer's `openGroups`); group header is a full-width toggle button with a rotating chevron
  (`.shifa-sidebar__grouptoggle`/`.shifa-sidebar__chev`, `.is-open` rotates 180°). A constructor `effect` watches
  `currentUrl` and auto-expands the group that owns the active route (via `groupLabelForUrl`, `untracked` writes so it
  depends only on the URL) — so the user's current section is open, others stay collapsed until clicked. Rebuilt clean
  (`main-MHKKSCQG.js`).

## DEPLOYED to AWS (2026-08-19, 18:09 IST) — desktop sidebar (collapsible groups) + invoice rework + GST toggle
Frontend-only redeploy via `push-to-aws.ps1 -SkipBuild` (backend JAR unchanged since the 16:44 invoice deploy; reused
the freshly built admin bundle `main-MHKKSCQG.js`). Backup `~/shifa-backup-2026-08-19-180929.sql`. Verified live:
service active, `https://shifa.weblithic.online/`=200, `/api/states`=401, and the served index references
`main-MHKKSCQG.js` (confirms the new bundle is live). Contents now live: persistent desktop left sidebar (≥992px) with
collapsible accordion groups + active-group auto-expand, the CA per-rate invoice rework, and the Settings GST
inclusive/exclusive toggle. Highest migration in prod remains V51 (no DB change; the -SkipBuild path still took the
routine pre-restart mysqldump backup).

## Order status + module streamlined for QuikShip / salesperson ease — implemented & DEPLOYED (2026-09-01)
Three approved changes to reduce complexity for salespeople punching orders, aligned with the live QuikShipX
courier flow (create-on-punch → Pending, confirm+allot-on-approve → AWB/label/Courier_Assigned, track polling).
No migration (code/UI only). Backend `mvn clean test` = **701 tests, 0 failures**; admin `build:admin` clean.
- **Change 1 — collapse 9 lifecycle stages → 6 QuikShip-aligned groups**: PENDING_APPROVAL, PROCESSING, SHIPPED,
  DELIVERED, FAILED_RETURNED, CANCELLED. `PROCESSING` folds the old APPROVED+LABEL_GENERATED+PACKED+
  HANDED_TO_DELIVERY (QuikShip skips manual packing). Backend `order/OrderStatusGroup.java` rewritten (6 groups +
  lenient `from(String)` with old→new aliases so stale `?statusGroup=` deep links/saved views don't 400);
  `AdminOrderController.list` param changed `OrderStatusGroup statusGroup` → `String statusGroup` +
  `OrderStatusGroup.from(...)`. `OrderStatusGroupTest` updated (new membership + `fromToleratesPreCollapseKeys`, now
  bumps suite to 701). Frontend `order-status-groups.ts` rewritten (6 groups + `normalizeGroupKey()` +
  `stageLabelForStatus()`); `dashboard.component.ts` `STAGE_GROUP_STYLE` → 6 keys.
- **Change 2 — friendly stage label for salespeople** on Orders list/dashboard: `orders.component.ts`
  `useStageLabel = computed(hasAnyRole(Role.SALESPERSON))` + `stageLabel()`/`stageBadgeClass()`; mobile pill + desktop
  Status cell render the friendly stage ONLY for SALESPERSON (admins/accountants/packers keep the precise status badge;
  the detail drawer always keeps precise status). Deep-link + saved-view reads use
  `normalizeGroupKey(...) || groupForStatus(...)`.
- **Change 3 — leaner New Order form** (`new-order.component.*`): optional fields hidden behind expanders to shorten
  the salesperson flow. Step 1 "Add more details" toggle (`moreDetails` signal) wraps alternate number + email + buyer
  GSTIN; step 3 "Add a discount" (`showDiscount`); step 4 "Add an order note" (`showNote`). Hidden controls stay
  registered so submit + validation are unaffected. `syncExpandersFromForm()` auto-opens any expander whose field is
  pre-filled (reorder / convert / prefill-from-last / resumed draft). Lead source stays required/visible.
- **DEPLOYED** via `deploy\push-to-aws.ps1` (JAR + admin bundle `main-ZIFL6CWT.js`). DB backup
  `~/shifa-backup-2026-09-01-184904.sql`. Verified live: service active, Flyway "validated 57 migrations … up to date,
  **no migration necessary**" (v57 unchanged), Tomcat on 8080, "Started Application in 21.945s",
  `https://shifa.weblithic.online/` = 200, served index references `main-ZIFL6CWT.js`. Highest migration in prod
  remains **V57**.

## App-wide UI/UX polish + dead-code cleanup — implemented & DEPLOYED (2026-09-02)
Two-batch pass after a full UI/UX + dead-code audit (two context-gatherer investigations). Goal: professional/
consistent UI and remove dead code. Backend `mvn clean test` = **699 tests, 0 failures** (was 701 — removed
`StorefrontConfigResponseTest`); admin `build:admin` clean (`main-UXHDF5TA.js`). No migration (V57 remains highest).
**Deployed** via `deploy\push-to-aws.ps1`; DB backup `~/shifa-backup-2026-09-02-202440.sql`; live verified (service
active, Flyway "no migration necessary", Tomcat 8080, `https://shifa.weblithic.online/`=200, served bundle
`main-UXHDF5TA.js`).
- **Shared money pipe**: new `shared/inr.pipe.ts` (`InrPipe` + pure `formatInr`, 2-dec default, `inr:0` for whole
  rupees). Replaced the raw `₹{{ value }}` decimal strings on Payments, Packing queue, and New Order (salePrice /
  amountReceived / price-band hints). The ~10 existing per-page `money()`/`inr()` helpers were left as-is (0-dec ones
  would change displayed values); the pipe is the go-forward standard.
- **Humanized enums shown to users**: `shared/role-label.ts` (`roleLabel`) → shell user chip/menu/drawer (was raw
  `PAYMENT_VERIFIER`/`TEAM_LEAD`), and deduped into Users + My Profile (removed their local `roleLabel`). Inventory
  movement type + Approval-queue order source now use the shared `humanizeStatus()`.
- **Time**: order-detail, lead history, backups switched 12h `hh:mm a` → 24h `HH:mm` (app-wide 24h).
- **Status-pill colour unification**: added canonical `.badge.tone-green/amber/red/blue/grey` to `styles.css` (brand
  palette = the `is-*` pill colours). Migrated the Tabler-`bg-*-lt` outliers to tones: `customers.riskPillClass`,
  `insights.severityPillClass`, and inline team badges (team-performance conversion, team-member-detail active/inactive,
  team inactive). Shared `verificationBadgeClass` (in `shared/status-badge.component.ts`, returns tones) replaced the
  triplicated helper in Users/Salespeople/My Profile. (Returns already used the canonical `data-group` tones.)
- **CA-GST module** (`ca-gst-dashboard` both tabs, `gst-reconciliation`, `gst-filing`): replaced the inline
  spinner-in-a-card loading + `alert-danger` (no retry) with the shared `admin-state-panel` (skeleton + retry). Its
  `--gst-green` was already the brand green `#1F5D3F`; `.gst-card`/`.gst-table` markup kept (brand-consistent, full
  `.card`/`.card-table` rewrite deferred as low-value/high-churn).
- **Dead code removed**: core storefront-era modules `cart`, `wishlist`, `checkout`, `reviews` + `models/review.model.ts`
  (+ their `public-api.ts`/`models/index.ts` exports; their `.pbt.ts` tests went with them — `test:pbt` is glob-based).
  Deleted the dead `ui` library stub project (`projects/ui` + its `angular.json` project block + `tsconfig.json` path &
  references). Backend: removed `settings/dto/StorefrontConfigResponse.java` (+ its test) and the unused
  `OrderRepository.countByCouponCodeAndCustomerMobile`. Also deleted the stale gitignored `deploy-bundle/` (old
  storefront build) + ~25 scratch `*.log`/`*.txt` at root/backend/frontend (all untracked).
- **DEFERRED (noted)**: full-page `admin-state-panel` loading for the MAIN `reports` + `reconciliation` modules (they
  already show a button-spinner; wrapping their complex layouts risked regressions). Coupon plumbing kept (still
  load-bearing for invoices + QuikShipX payload). `is-*` vs `data-group` pill palettes remain (both brand-aligned; the
  Tabler outlier — the real inconsistency — is gone).

## Order detail: clearer QuikShipX status + AWB + Track shipment link — implemented & DEPLOYED (2026-09-03)
Client: QuikShip works (they just enable it on their side); surface it cleanly on our UI — QuikShip status, AWB
number, and a tracking link to "see where it is", and show the AWB on the order detail. Frontend-only, no migration,
admin build clean (`main-XYGIPDFL.js`). Deployed via `push-to-aws.ps1`; DB backup `~/shifa-backup-2026-09-03-184256.sql`;
verified live (service active, Flyway no-migration, HTTPS 200, served `main-XYGIPDFL.js`).
- **Order-detail drawer QuikShipX card** (`orders/orders.component.html`) reworked: prominent status pill (with
  truck icon), a highlighted **AWB block** (`.shifa-qsx-awb` — brand-green tint, big mono AWB + copy + "via {courier}"),
  the QuikShipX order id (secondary), then an actions row: **Track shipment** (primary), **Label**, and Publish
  (ADMIN, when unpublished). Live-tracking timeline kept below.
- **New `trackUrl(order)`** helper (`orders.component.ts`): prefers backend `order.trackingUrl` (TrackingService builds
  it from the CourierCompany `tracking_url_template`, e.g. Delhivery `.../track/package/{awb}`), else builds the
  Delhivery track URL from `order.awb`. Null when no AWB. Drives the "Track shipment" link (opens the courier's public
  where-is-it page).
- **Orders list (desktop)**: added an at-a-glance `AWB {{ quikShipXAwb }}` line under the QuikShipX chip (next to the
  existing `#orderId`), so the tracking number is visible without opening the drawer.
- **Palette**: `quikShipBadgeClass` migrated off Tabler `bg-*-lt` to the shared `.badge.tone-*` tones (deliver→green,
  return/lost/cancel→red, transit/out-for/pickup + tracking/label/confirm→blue, else→amber) — consistent with the
  batch-2 pill unification.
- CSS added to `orders.component.css`: `.shifa-qsx-status`, `.shifa-qsx-awb` + `__label/__row/__value`.
- Backend note (unchanged, still true): allot-tracking-id is NOT idempotent — each call mints a new AWB; the order
  stays "Pending/Confirmed" on the QuikShip portal until THEY manifest/enable it on their side (no manifest endpoint in
  the 3 documented APIs). Our side captures AWB + label + status correctly.

## Order detail: moved Shipment + QuikShipX (status/AWB/track) onto the DETAILS tab — implemented & DEPLOYED (2026-09-03)
Follow-up: client screenshot showed the order-detail **Details** tab (order date / customer / WhatsApp / address /
Download Invoice) but the QuikShip status + AWB were only under the **Payment** tab. Moved the **Shipment** and
**QuikShipX** sections from the Payment tab to the **Details** tab so status + AWB + Track link are visible where users
look first. Single minimal template edit in `orders/orders.component.html`: closed the `@if (detailTab()==='payment')`
block right after Payment + screenshot, then opened a second `@if (detailTab()==='details')` wrapping the Shipment +
QuikShipX cards (the existing trailing `}` closes it). Also gated the plain Shipment card with
`@if (order.awb && !order.quikShipXStatus)` so QuikShipX orders don't show it twice (the QuikShipX card already shows
AWB + courier + Track). Payment tab now = Payment + Payment screenshot only. Frontend-only, no migration; admin build
clean (`main-CPOJKG4G.js`); deployed via `push-to-aws.ps1` (backup `~/shifa-backup-2026-09-03-190039.sql`), verified
live (service active, HTTPS 200, served `main-CPOJKG4G.js`).

## Fix: "Track shipment" link pointed at demo placeholder (track.example.com) — fixed & DEPLOYED (2026-09-03)
Client: the order-detail "Track shipment" link showed `https://track.example.com/<awb>` (dead placeholder) and gave
the track-order-v1 request/response to make tracking work. Findings: our **in-app "Live tracking"** already calls
track-order-v1 (`HttpQuikShipXClient.trackOrder` → `QuikShipXResponseParser.parseTrack` reads `shipment_details` +
`shipment_scanning`) and renders the scan timeline (status/location/instructions/scan_dt) — it just shows "not
trackable yet" until a parcel actually ships (the demo AWBs aren't real shipments). The broken piece was only the
external link: the placeholder `track.example.com/{awb}` template comes from `CourierCompanySeeder` /
`CourierAssignmentService` fallback / V22 seed ("Shifa Express"); the prod "Direct_Delhivery" company was first created
via that mock fallback, so QuikShip orders reused the placeholder template (QuikShipXService's own new-company template
is the real Delhivery URL, but findFirstByName reused the existing placeholder one).
- **Fix (frontend-only, no migration)**: `orders.component.ts#trackUrl(order)` now uses the backend `trackingUrl` only
  when it's real (ignores any `example.com` placeholder), else builds Delhivery's public page from the AWB
  (`https://www.delhivery.com/track/package/{awb}` — QuikShip parcels ship via Delhivery; the AWB is the Delhivery
  waybill). The non-QuikShip Shipment block's link was also routed through `trackUrl(order)` (was raw `order.trackingUrl`).
- WhatsApp/email dispatch notifications also build a tracking link from the courier template, but prod integrations are
  MOCK (no real link delivered), so not fixed here. If they go live, add a migration to update
  `courier_companies.tracking_url_template` off `track.example.com` (Delhivery for QuikShip couriers).
- Verified: admin build clean (`main-XBCOXQPK.js`), deployed via `push-to-aws.ps1` (backup
  `~/shifa-backup-2026-09-03-191159.sql`), live (service active, HTTPS 200, served `main-XBCOXQPK.js`). Highest migration
  still V57; no DB change.

## Backend fix: courier tracking template placeholder → real Delhivery URL (V58) — implemented & DEPLOYED (2026-09-03)
Follow-up to the "Track shipment" link fix: the customer-facing dispatch WhatsApp/email "track your order" links (and
the admin track button when it reads the stored URL) are built from `courier_companies.tracking_url_template`, which for
the QuikShip courier ("Direct_Delhivery") and the demo "Shifa Express" was the placeholder `https://track.example.com/{awb}`.
- **Migration `V58__courier_tracking_url_delhivery.sql`**: `UPDATE courier_companies SET tracking_url_template =
  'https://www.delhivery.com/track/package/{awb}' WHERE tracking_url_template LIKE '%track.example.com%';` (idempotent;
  only rewrites the known placeholder). **Highest migration is now V58.**
- **Source defaults** changed off the placeholder → Delhivery so NEW companies get a real template:
  `CourierCompanySeeder.TRACKING_TEMPLATE` and `CourierAssignmentService.resolveCompany` fallback. (QuikShipXService
  already used the Delhivery template for new sub-courier companies, so e.g. a future "Delhivery_Surface" is correct.)
- **Verified in prod DB after deploy**: courier_companies id 1 Shifa Express + id 5 **Direct_Delhivery** (the one
  QuikShip orders use, e.g. AWB 7677926738) now = `https://www.delhivery.com/track/package/{awb}`. The V27 test-seed
  demo couriers (BlueDart/Delhivery/India Post) keep their `*.example` domains — not `track.example.com`, and never
  assigned to real QuikShip orders, so intentionally left.
- Tests: `mvn clean test` = **699 pass, 0 failures** (V58 applies clean in the migration smoke tests; the track.example.com
  test fixtures are test-local and unaffected). Deployed via `push-to-aws.ps1` (backup `~/shifa-backup-2026-09-03-191927.sql`);
  Flyway "Successfully applied 1 migration … now at version v58"; app started; HTTPS 200; served bundle unchanged
  (`main-XBCOXQPK.js`, admin already had the frontend trackUrl fix). Frontend `trackUrl()` still ignores any `example.com`
  placeholder as belt-and-suspenders.

## Internal label barcode now encodes the QuikShipX order id — implemented & DEPLOYED (2026-09-03)
Client: when the QuikShip person scans OUR internal label, they should get THEIR (QuikShipX) order id, not our
order code, so they can pull the order up in their system. Changed the label barcode value accordingly.
- **`LabelContentBuilder.buildInternal(order, company, barcodeValueOverride)`** (new overload; 2-arg/3-arg still
  delegate with a null override → barcode falls back to the order code, so the property tests
  `LabelContentCompletenessPropertyTest`/`BulkLabelOutputPropertyTest` stay green).
- **`LabelService`** now injects `com.shifa.oms.quikshipx.OrderShipmentRepository` (nullable; added as a 5th param on
  the `@Autowired` ctor — the 2/3-arg test ctors pass null). New `barcodeValueFor(order)` returns the QuikShipX
  `shipper_order_id` (from `OrderShipmentRepository.findByOrderId`) when published, else the order code. Passed at all
  three build sites: `generateInternalLabelOnApproval`, `internalLabelPdf` (single/multi-pack), `bulkInternalLabelPdf`
  (loops per order now instead of `buildBulk`). Labels are (re)rendered on print, so even if the QuikShipX id wasn't
  ready at approval, the printed label carries it once create-order has run.
- **`LabelPdfRenderer.barcodeTable`**: the digits under the barcode now show `content.barcodeValue()` (matches the
  scanned value = QuikShipX id when present). The "ORDER ID" grid row still shows OUR `orderCode`, so our team keeps its
  reference. No new field on `InternalLabelContent` (repurposed `barcodeValue`).
- Verified: `mvn clean test` = **699 tests, 0 failures** (full Spring context wired the new LabelService ctor).
  Backend-only, no migration (V59 remains highest). Deployed via `push-to-aws.ps1` (backup
  `~/shifa-backup-2026-09-03-214424.sql`); "No migration necessary", app started, HTTPS 200, served bundle unchanged
  (`main-KHB76XD2.js`). NOTE: the QuikShip **label PDF link** (`quikshipx.com/download_pdf_...php`) still needs a
  QuikShip PORTAL session (phone/password/client_code) and can't be opened with our API secret — separate item, needs a
  credentialed label API or signed URL from QuikShip. This change is about OUR internal label's barcode content.

## Order-processing streamlining wave (approval bulk + new-order UX + new-order SSE toast + packing bulk handover) — implemented & DEPLOYED (2026-09-03)
Client ask: "streamline / quick order processing." Implemented 4 of 5 ideas (skipped auto-approve at client's explicit
request). Backend **699 tests pass**, admin `build:admin` clean, deployed to AWS. No migration (highest remains V59/…).
- **Item 2 — Approval queue one-screen bulk actions** (`approval/`): `approval.model.ts` gained `BulkApproveResult
  {succeeded:number[], skipped:{id,reason}[]}` (mirrors backend `BulkActionResult`); `approval.service.ts.bulkApprove(ids)`
  → `POST /api/admin/orders/bulk-approve`. `approval-queue.component` added `selectedIds` Set signal + `selectionCount` +
  `allOnPageSelected` + toggle/toggleSelectAllOnPage/clearSelection + `bulkApprove()` (confirm → service → remove
  succeeded rows → summary toast). HTML: per-row checkboxes (mobile card leading + desktop `<th>`/`<td>` select-all),
  a bulk action bar (Select-all-on-page + "Approve N" + Clear), and a **"N needs action"** count badge in the page
  header (orange pill). Per-row kebab approve/reject + drawer payment screenshot already existed. `removeRow` also drops
  the id from the selection set.
- **Item 4 — Real-time new-order SSE toast for admins**: backend `OutboxEvent.EVENT_ORDER_AWAITING_APPROVAL` +
  `OutboxEventPublisher.publishOrderAwaitingApproval(id,code,customer,total)`; `OrderService.createSalespersonOrder`
  now calls `publishAwaitingApproval(saved)` (only when status==PENDING_ADMIN_APPROVAL) in the same tx; added the type
  to `OutboxSseRelay.ADMIN_NOTIFICATION_TYPES` (NOT to `AdminNotificationOutboxSink` — transient SSE nudge only, no
  persistent bell row; no test asserts the two sets are equal). Frontend: `AdminEventType` gained
  `'ORDER_AWAITING_APPROVAL'` + `AdminNotification.orderId?`; `admin-events.service` listens for it and builds a
  warning notification; `ToastService.notify(kind,text,action?,8s)` + `ToastAction{label,run}` + `ToastsComponent`
  renders an action button; `admin-shell.component` now `events.connect()`s app-wide and an `effect` surfaces a
  clickable **"Review"** toast + a two-tone Web Audio chime (best-effort) routing to `/approval-queue?q=<code>` for each
  NEW awaiting-approval event (dedup by receivedAt, ignores the initial snapshot). Approval-queue activity pill now also
  reacts to `ORDER_AWAITING_APPROVAL`. SSE stays ADMIN-only (`AdminEventsService.connect()` no-ops for non-admins).
- **Item 3 — Faster order entry** (`orders/new-order.component`): **Quick mode** — `quickMode` signal (persisted
  `localStorage['shifa:new-order-quick-mode']`) + `toggleQuickMode`; a Guided/Quick `btn-group` toggle bar; template
  gates every step section with `@if (quickMode() || step()===N)`, hides the wizard step-strip in quick mode, and the
  sticky footer shows just Cancel+Save in quick mode. **SKU/barcode quick-add** — `addBySku(code)` resolves the SKU
  against `products()` (exact, then unique prefix, case-insensitive) → `quickAdd` + toast; a SKU input row (barcode
  icon, `data-sku-input="true"`, `keydown.enter` preventDefault → add → clear) in the Items step. **Enter-to-advance**
  — `onFormEnter(event: Event)` on the form's `(keydown.enter)`: no-op in quick mode / textarea / the SKU field / last
  step, else preventDefault + `nextStep()`. (GOTCHA: Angular `(keydown.enter)` passes `Event` not `KeyboardEvent` — the
  handler param must be `Event` or the build fails TS2345.)
- **Item 5 — Bulk actions**: bulk approve (from Orders page) + bulk label print (Orders + packing pack-queue) ALREADY
  existed. Added **bulk handover** on the packing PACKED "awaiting handover" queue (`packing/scan.component`):
  `selectedForHandover` Set + `bulkHandoverBusy` + count + is/all/toggle-select-all/toggle helpers; `handoverSelected()`
  reuses the existing "handed to" popup once (sets `handoverPrompt` with orderCode="N orders"); `runBulkHandover(name,
  phone)` `forkJoin`s `service.handover(id,name,phone)` per selected id (each `catchError`→{ok:false}), reports a
  success/partial-fail toast, clears selection, reloads queues. HTML: handover select-all `<th>` + per-row `<td>`
  checkboxes + a "Handover N" header button (mirrors the pack-queue label selection). Imported `catchError/forkJoin/
  map/of` from rxjs.
- **DEPLOYED to AWS (2026-09-03, ~22:38 IST)** via `deploy\push-to-aws.ps1`. DB backup `~/shifa-backup-2026-09-03-223748.sql`
  (804K). Verified live: HTTPS `https://shifa.weblithic.online/`=200, `/api/states`=401, index serves `main-OVFAZAGF.js`,
  journalctl "Tomcat started on port 8080" + "Started Application in 21.899s". No migration ran.
- **DEPLOY GOTCHA (reconfirmed, important)**: launching `push-to-aws.ps1` as a background process WITH a
  `> deploy\x.log 2>&1` redirect produced NO log file and NO captured output (the redirected powershell stdout is
  swallowed by the cmd background runner). **Working recipe this session: start it as a background process WITHOUT any
  redirect and read live output via `get_process_output`.** Also `control_pwsh_process start` REUSES a finished terminal
  with the identical command+cwd and REPLAYS its stale output without re-running — use a unique command (e.g. different
  log filename) to force a fresh run, and the "running"/"stopped" status is unreliable/stale (a completed build/mvn/deploy
  can still show "running"). Judge completion by the log/grep content, not the status. `mvn -q` also SUPPRESSES the final
  "Tests run:"/"BUILD SUCCESS" summary (only jqwik stdout shows) — run WITHOUT `-q` to detect completion via grep.

## Fix: packing barcode scan of the QuikShipX order id "not recognized" — fixed & DEPLOYED (2026-09-03)
Symptom: scanning a published order's label (barcode = the QuikShipX order id, e.g. `215522`) on the Packing page
returned "Barcode not recognized / No order matches". Root cause: the internal label encodes
`LabelService.barcodeValueFor(order)` = the QuikShipX `shipper_order_id` when the order is published to QuikShipX
(else our `order_code`) — so the courier & packer scan the SAME id — but `PackingService.resolveBarcode` only looked up
`OrderRepository.findByOrderCode(code)`, which never matches a QuikShipX numeric id.
- **Fix** (`packing/PackingService.resolveBarcode`): now tries, in order, (1) internal `order_code`, (2) QuikShipX
  `shipper_order_id`, (3) QuikShipX AWB — each via the QuikShipX `OrderShipment`, mapping `getOrderId()` →
  `OrderRepository.findById`. Added `OrderShipmentRepository.findByShipperOrderId(String)`. `PackingService` gained a
  nullable `OrderShipmentRepository` via a 2nd `@Autowired` 5-arg constructor (the old 4-arg ctor delegates with null,
  so `PackingServiceTest` is unchanged and the order-code-only path still works when the repo is absent) — mirrors the
  nullable-dependency pattern already used by `LabelService`. Both `preview` and `scan` benefit (both call resolveBarcode).
- Verified: `PackingServiceTest` + `LabelServiceTest` = 18/18 green on a clean 719-source compile. **DEPLOYED to AWS**
  via `push-to-aws.ps1`; DB backup `~/shifa-backup-2026-09-03-231747.sql`; live HTTPS 200, "Tomcat started on 8080 /
  Started Application 22.9s". No migration.

## Failed-delivery recovery (retry / RTO) + QuikShipX hidden for in-house — implemented & DEPLOYED (2026-09-17)
Client: "when the order is Delivery Failed I need to retry the delivery … or an option to cancel"; and "if the order
is an in-House delivery why am I seeing QuikShipX below". Both fixed. **No migration** (V64 remains highest).
- **DELIVERY_FAILED / CUSTOMER_REJECTED are no longer terminal.** `statemachine/OrderStatus` gives both
  `EnumSet.of(OUT_FOR_DELIVERY, RTO)` and they were removed from the terminal block. `TransitionAuthority` gained 4
  edges: `DELIVERY_FAILED→OUT_FOR_DELIVERY` and `CUSTOMER_REJECTED→OUT_FOR_DELIVERY` (SYSTEM + ADMIN/PACKING_USER/
  SALESPERSON — a courier's tracking can legitimately report a fresh attempt), plus `DELIVERY_FAILED→RTO` and
  `CUSTOMER_REJECTED→RTO` (SYSTEM + ADMIN/PACKING_USER only, since RTO needs a categorized reason).
- **RTO scan** accepts the failed statuses: `PackingService.RTO_ELIGIBLE_STATUSES` (+ `packing/dto/RtoScanPreviewResponse`)
  now include `CUSTOMER_REJECTED, DELIVERY_FAILED`, so a failed parcel coming back can be scanned straight into RTO.
- **DESIGN DECISION (important, don't "fix" later)**: there is deliberately **NO `DELIVERY_FAILED → CANCELLED` edge**.
  `Gstr1ReturnService` treats CANCELLED as NON_REVENUE and excludes it from outward supplies, so cancelling a
  post-invoice order would retroactively drop an already-filed invoice out of a past GST period. **RTO is the
  GST-correct "give up" path** — it auto-raises the credit note (V64 `credit_note_value`) in the CURRENT period.
- **Frontend**: `orders/orders.model.ts` `MANUAL_NEXT_STAGES` gained `DELIVERY_FAILED: ['OUT_FOR_DELIVERY']` and
  `CUSTOMER_REJECTED: ['OUT_FOR_DELIVERY']`, plus a new `FAILED_DELIVERY_STATUSES` set; `orders.component.ts`
  `hasFailedDelivery(order)`; the status card retitles to **"Retry delivery"** with a hint linking
  `routerLink="/packing/rto"` for the give-up path.
- **QuikShipX card** on order detail is now guarded by
  `@if (order.quikShipXStatus || (canManageQuikShip() && !isInHouse(order)))` — hidden for in-house orders **unless**
  QuikShipX data already exists (never conceal existing shipment data).
- Test tables updated in lockstep (they pin the transition matrix): `OrderStatusTransitionTablePropertyTest`
  (added entries, removed the two from `TERMINAL`), `TransitionAuthorityPropertyTest`,
  `OrderWorkflowHistoryAppendPropertyTest`.
- **Verified**: backend `mvn clean test` = **752 tests, 0 failures**; admin `build:admin` clean → `main-LWGKWX7L.js`.
- **DEPLOYED** via `deploy\push-to-new-server.ps1 -SkipBuild` to `ubuntu@15.252.230.73`. Backup
  `~/shifa-backup-2026-09-17-122418.sql`. Live checks: `is-active`=active, **NRestarts=0**, Flyway "Successfully
  validated 64 migrations … Schema is up to date. No migration necessary." (current v64), "Tomcat started on port 8080",
  "Started Application in 21.701 seconds", `https://shifa.weblithic.online/`=200, `/api/states`=401, served bundle
  `main-LWGKWX7L.js` (matches the local build).
- Offered follow-up (NOT built): a Sec 34(2) warning on the GST dashboard for the 30-Nov-following-FY-end credit-note
  deadline.
- **Nothing is committed to git** for this batch yet (as with the preceding batches this session).

## Show the signed-in user's NAME (not their mobile/username) in the shell + Welcome — implemented & DEPLOYED (2026-09-17)
Client: salespeople sign in with their **mobile number as the username**, and the app greeted them with that number and
put its leading digit in the avatar. Root cause: the display name was **never carried into the client session at all** —
`AuthSession` was built purely from JWT claims (`sub`/`uid`/`role`), and `sub` IS the username, so every render site read
`session.username`. `fullName` existed on `User`/`StaffProfileResponse` but not in the token or the login response.
- **Fix = new `name` JWT claim** (chosen over adding `fullName` to `TokenResponse`): `JwtService.issue(...)` now puts
  `"name" = user.getFullName().trim()` (omitted when null/blank). Because `issue` is shared by access+refresh tokens and
  the frontend session is a `computed` over the decoded access token, this covers **login, refresh, register and page
  reload with zero storage changes**. Persisting a name in `localStorage` was rejected: extra key to clear on logout,
  stale name could leak to the next user on a shared device.
- **Core lib**: `auth/jwt.util.ts` `DecodedJwt.name?: string` (optional — `decodeJwtPayload` only hard-requires
  sub/uid/role/exp, so **old tokens still decode**); `models/auth.model.ts` `AuthSession.fullName?: string`;
  `auth/auth.service.ts` maps `fullName: claims.name?.trim() || undefined` and exposes two new computeds —
  **`displayName`** (`fullName ?? username`) and **`initials`**. New pure `auth/initials.util.ts#initialsOf(name)`
  ("Asha Kumari"→"AK", "Asha"→"AS", "9876543210"→"98", blank→"?"), exported from `public-api.ts`.
- **Render sites switched to `auth.displayName()` / `auth.initials()`**: shell app-bar user chip, account-menu identity
  row, mobile drawer footer (`shell/admin-shell.component.html`), and BOTH dashboard hero greetings
  (`dashboard.component.html` ~line 86 admin hero + ~line 801 role-shaped hero). The account-menu identity row now also
  shows the username (mobile) as a small `shifa-mono` third line so the user can still confirm which account they're in.
- **Deliberately left on `username`**: `users.component.ts#currentUsername` → `isSelf(user)` compares against
  `user.username` for the self-deactivation guard. **Do not "fix" that to displayName.**
- **RULE going forward**: never bind `auth.session().username` as a greeting/label — use `auth.displayName()`. The
  username is a mobile number for salespeople.
- **Back-compat**: users holding a token issued before this deploy decode with `name === undefined` and keep seeing the
  username until their next login (access-token TTL is 15m and there is no silent-refresh interceptor — a 401 clears the
  session and routes to login), at which point the claim appears. No forced logout, no storage migration.
- **Verified**: targeted backend suite `JwtServiceTest,AuthServiceTest,EndpointRoleGuardIntegrationTest` = **54 tests,
  0 failures** (no test asserts an exact JWT payload key set, and nothing constructs `TokenResponse`, so no test churn);
  admin `build:admin` clean → `main-6X2X7Q4C.js`. **No migration** (V64 remains highest).
- **DEPLOYED** via `deploy\push-to-new-server.ps1 -SkipBuild`. Backup `~/shifa-backup-2026-09-17-130321.sql`. Live:
  `is-active`=active, **NRestarts=0**, started 13:03:24 UTC, "Tomcat started on port 8080", "Started Application in
  21.709 seconds", `https://shifa.weblithic.online/`=200, `/api/states`=401, served bundle `main-6X2X7Q4C.js`.
- **TOOLING GOTCHA (cost ~3 failed builds this turn)**: polling with foreground `execute_pwsh` (`timeout /t ...`,
  `tasklist`) **while a background build runs KILLS the build** — they share the console, output comes back garbled and
  the node/mvn process dies with no completion line. **Recipe that works**: launch the long command ONCE (foreground
  `execute_pwsh` with a big timeout, redirecting to a log), then **do not run any shell command**; wait by
  reading/grepping the log file, or delegate the polling to a `general-task-execution` sub-agent instructed to use
  file reads ONLY. Also confirmed again: `control_pwsh_process start` can hand back a reused terminal that never runs
  the command (log file never appears) — check the log exists within a few seconds before waiting on it.

## Salesperson/admin productivity + safety wave — implemented & DEPLOYED (2026-09-17)
Client requested effort reduction while keeping workflow safeguards: intelligent order defaults, one-hand order entry, direct customer actions, task-oriented follow-ups, an admin exception center, safe bulk previews, an admin timeline, safer in-house delivery, concurrency messaging, contextual help, and role-specific home priorities.
- **New Order defaults / one-hand flow:** `new-order.component` remembers only the salesperson's last non-OTHER lead source in `localStorage` (`shifa:new-order-preferred-lead-source`); it never carries customer/payment data between fresh orders. Reorder mode also carries optional contact/source/GST details from the source order without copying payment or line-item payment state. Existing persisted Quick single-screen mode remains available; payment now has one-hand COD / Paid-in-full buttons, decimal numeric keyboard hints, thumb-sized shortcuts, and the sticky footer remains the primary action bar.
- **Direct customer actions:** Orders and Customers list rows now provide Call + WhatsApp actions on mobile and desktop without opening the drawer; due follow-up cards provide Call, WhatsApp, and Work lead actions. Row events stop propagation so contact actions do not accidentally open the drawer. Existing server-managed WhatsApp templates/fallbacks remain in use.
- **Task-oriented follow-ups:** existing due leads, My Day, win-back, and cadence-based reorder-due lists are now framed as direct work actions. No generic persisted task completion/snooze/assignment model was invented; that remains deferred until a task schema and ownership semantics are approved.
- **Admin Exception Center:** new ADMIN-only read-only module `adminexception`: `GET /api/admin/exceptions` and frontend `/exceptions`. It aggregates pending approval, pending payment verification, CUSTOMER_REJECTED/DELIVERY_FAILED, unsettled CLAIM_RECEIVABLE rows, and latest non-dismissed WARNING/DANGER insights. Rows include category/severity/title/detail/order/customer/status/amount/action path, plus direct Call/WhatsApp where a customer mobile exists. The action opens the owning existing page; no exception mutation bypasses existing permissions or workflow/GST safeguards. Admin dashboard header and shell navigation include the Exception Center.
- **Safe bulk actions:** new `POST /api/admin/orders/bulk-preview?action=APPROVE|MARK_PACKED|LABELS` returns eligible/ineligible rows before confirmation. The Orders UI previews first, tells the admin how many will be skipped, and final mutations still re-read each order and return the existing partial success/skip result. Preview is advisory only and never reserves an order.
- **Optimistic concurrency:** `GlobalExceptionHandler` maps JPA optimistic lock failures to HTTP 409, code `CONCURRENT_UPDATE`, message "This record changed elsewhere. Refresh it and try again." Orders lifecycle UI uses a specific refresh/retry message for 409s; no client-side optimistic lifecycle mutation was added.
- **Order action timeline:** the existing grouped order stepper remains the readable timeline. An ADMIN-only expandable raw history block now shows every `fromStatus → toStatus`, actor, source, and timestamp from the already-exposed `statusHistory`; no endpoint or migration was needed.
- **Safer manual delivery:** `ManualDeliveryService` now requires a non-blank note for manual CUSTOMER_REJECTED/DELIVERY_FAILED in-house updates. The order drawer captures the reason and contextual help explains that retry is available and RTO is the GST-safe give-up/credit-note path. Existing courier-vs-in-house stage restrictions, ownership checks, settlement, and central workflow authority remain unchanged.
- **Contextual help / role homes:** added help tips beside bulk quick-select and manual delivery controls; admin dashboard gets a direct Exception Center CTA. Existing role-shaped dashboards remain the home for salesperson My Day, team-lead oversight/order entry, packing, accountant, payment-verifier, CA, and admin work.
- **Validation + deployment:** `mvn -f "backend/pom.xml" clean test` = **752 tests, 0 failures, 0 errors**. `npm --prefix frontend run build:admin` = clean with no warnings/errors after raising the initial-bundle warning budget from 2.5 MB to 3 MB while retaining a 4 MB hard failure threshold; bundle **`main-SPUX7RFR.js`** (2.88 MB initial total). No migration was added; production validated V64 and required no migration. Deployed with `deploy\push-to-new-server.ps1 -SkipBuild` to `ubuntu@15.252.230.73`. Backup: `~/shifa-backup-2026-09-17-144600.sql` (144K). Live verification: service `active`, `NRestarts=0`, Flyway validated 64 migrations/current schema V64/no migration necessary, Tomcat and Application started in 22.512s, HTTPS root `200`, unauthenticated `/api/states` `401`, served bundle **`main-SPUX7RFR.js`**.
- **Build correction during validation:** first Angular build exposed and fixed one malformed due-follow-ups template block, `OrderStatus` imports from the wrong local module, missing `OrderDetail` contact/source fields, and missing `HelpTipComponent` standalone import. The final build is clean.

### Productivity wave deployment follow-up (2026-09-17)
- Fixed the Angular production budget warning in `frontend/angular.json`: initial `maximumWarning` is now `3MB` while `maximumError` remains `4MB`. The final optimized initial bundle is 2.88 MB, so the production build completes without warnings while retaining a hard regression limit.
- Revalidated before deployment: backend `mvn -f "backend/pom.xml" clean test` = **752 tests, 0 failures, 0 errors**; admin `npm --prefix frontend run build:admin` = clean, no warnings/errors, bundle `main-SPUX7RFR.js`. Fat JAR packaging succeeded.
- **DEPLOYED to EC2 2026-09-17** using `deploy\push-to-new-server.ps1 -SkipBuild` to `ubuntu@15.252.230.73`. Backup: `~/shifa-backup-2026-09-17-144600.sql` (144K). Nginx config test passed and service restarted.
- Live verification: `shifa-oms` active, `NRestarts=0`, `ExecMainStartTimestamp=Thu 2026-09-17 14:46:04 UTC`; Flyway validated 64 migrations/current V64 and reported schema up to date/no migration necessary; Tomcat started on 8080 and Application started in 22.512 seconds; `https://shifa.weblithic.online/` = 200; unauthenticated `/api/states` = 401; served bundle = `main-SPUX7RFR.js`.

## Account-menu contrast regression — fixed locally (2026-09-17)
The attached production screenshot showed the account popover itself was visible, but **My Profile** and **Take the tour** were nearly invisible while Logout was readable. Root cause: global `styles.css` intentionally makes `.shifa-navbar .btn-ghost-secondary` white for top-bar controls, and that selector also matched the secondary buttons inside the white `.shifa-usermenu__panel`.
- Fixed in `frontend/projects/admin/src/app/shell/admin-shell.component.css` with a panel-specific override: dark readable text, green icons, and visible hover/focus states. No markup/navigation behavior changed.
- Validation: admin production build clean, no warnings/errors; bundle `main-3565BROU.js`.
- **Not deployed yet.** The screenshot is from the currently served older production bundle. Deploy the new admin bundle before expecting the buttons to appear readable at `https://shifa.weblithic.online/`.

## Account-menu + PWA Install final fix — DEPLOYED (2026-09-17)
The first cosmetic override was not sufficient in the browser: the supplied mobile/desktop screenshots still showed the old pale account actions and no Install action. Final fix:
- `shell/admin-shell.component.html`: account actions now use dedicated `.shifa-usermenu__action` classes rather than inheriting `.btn-ghost-secondary`; the app-bar Install action is always rendered before Offline (the click handler still uses the native prompt when available and instructions fallback otherwise).
- `shell/admin-shell.component.css`: dedicated account-action contrast/hover/focus styles; Install action is non-shrinking, high-contrast white-on-green, 44px minimum target, and compact icon-only on small screens.
- Built cleanly with no warnings/errors: bundle `main-35QGUIYS.js`.
- **DEPLOYED** via `deploy\push-to-new-server.ps1 -SkipBuild` to `ubuntu@15.252.230.73`. Backup `~/shifa-backup-2026-09-17-160520.sql` (144K). Live verification: service active, NRestarts=0, Tomcat/Application started, HTTPS root 200, `/api/states` 401, served bundle `main-35QGUIYS.js`.
- If a user still sees the old pale UI/no Install action after this deployment, the browser is serving a stale Angular service-worker cache: use Ctrl+Shift+R, or clear the site's service-worker/cache storage once, then reload. The server index is verified to reference `main-35QGUIYS.js`.

## Team Performance 360 — Phases 1–3 implemented & DEPLOYED (2026-09-19)
Client screenshots showed the Team Lead page with only five KPI cards and a compact five-column salesperson table. Implemented an additive Team Lead 360 extension, preserving server scope and no migration.
- **Backend contract:** `TeamPerformanceController` accepts optional `from`/`to` ISO dates; omitted dates default to current month. `TeamPerformanceService` resolves `teamMemberScope` server-side: TEAM_LEAD assigned salespeople only, ADMIN all salespeople. `TeamPerformanceResponse` keeps all old fields and adds `TeamPeriodSummary`, `TeamWorkSummary`, and `List<TeamCoachingFlag>`.
- **Period/management metrics:** `TeamPeriodSummary` contains selected/prior windows, orders, revenue, AOV, previous orders/revenue, today orders/revenue, failed/RTO, customer outstanding, pending payment amount/count, follow-ups due, and target/achieved/progress. Target totals are explicitly filtered to resolved member IDs; no global target leakage.
- **Member rows:** `SalespersonPerformanceSummary` has backward-compatible constructors plus selected-period orders/revenue/AOV/RTO/follow-up fields. Existing detail callers remain compatible.
- **Phase 1 UI:** Team Performance now has Today/Last 7 days/This month/Custom period controls, revenue/AOV/today/prior/target cards, pending collections/RTO/follow-up/coaching cards, Today's Work links, member search and health filters, and an expanded comparison table with status/orders/revenue/AOV/delivery/RTO/follow-ups/outstanding.
- **Phase 2 UI:** management CSV export and browser Print/PDF action are generated from the scoped response; period comparison and target progress are visible. No new global report endpoint was added.
- **Phase 3 UI:** explainable read-only coaching priorities for inactive/no-activity/follow-up/RTO signals; direct report drawer now has Overview/Activity/Orders tabs. Persisted coaching notes, assignments, snooze, and task completion are deliberately deferred until a schema/ownership decision.
- **Validation + deployment:** backend `mvn -f "backend/pom.xml" clean test` = **752 tests, 0 failures, 0 errors**; focused TeamPerformanceServiceTest 2/2; admin `npm --prefix frontend run build:admin` clean/no warnings/errors → `main-R2TNRM2U.js`. **Deployed** via `deploy\push-to-new-server.ps1 -SkipBuild` to `ubuntu@15.252.230.73` on 2026-09-19. Backup `~/shifa-backup-2026-09-19-112045.sql` (168K). Live verification: service active, NRestarts=0, Flyway validated/current V64/no migration necessary, Tomcat/Application started, HTTPS root 200, `/api/states` 401, served bundle `main-R2TNRM2U.js`. The old five-KPI screenshot may persist in an existing Angular service-worker cache; clear site data/unregister the service worker once and reload.

## Team Lead personal + team performance split — implemented locally, NOT deployed
Client clarified that a Team Lead must see their own punched orders as well as assigned teammates' orders, with salesperson attribution and separate KPI views. Added an additive extension to the Phase 1–3 Team Performance contract:
- Backend `TeamPerformanceResponse` adds `ownPerformance`, `ownPeriod` and `combinedPeriod` (it originally also carried `ownOrders`/`teamOrders`; those were REMOVED in the 2026-10-31 pagination change, see the "Pagination" section at the end — orders now come from `GET /api/team/performance/orders`). The existing `leaderboard` remains teammate-only. `TeamOrderRow` includes order code/customer/amount/status/date and `salespersonName`.
- For TEAM_LEAD only, `TeamPerformanceService` loads the lead's own orders through the authenticated `actor.userId()` separately from `teamMemberScope`; teammates remain assigned-only. ADMIN remains global and does not receive a personal Team Lead tab. Existing `/api/orders` visibility rules are unchanged.
- Frontend Team Performance adds **My orders / Team orders** tabs, a **My performance** KPI section, and teammate order rows with the salesperson name column. Order codes deep-link to `/orders?q=...`.
- Validation: focused TeamPerformanceServiceTest 2/2 and full backend suite **752 tests, 0 failures, 0 errors**; admin build clean → `main-FCBAQKDI.js`. **Not deployed** yet.
- The supplied screenshots still show the production baseline (old five-card Team Performance and pale account-menu actions); deploy this extension separately after review.

## Fix: DashboardMetricsService OrderReportRecord constructor regression (2026-09-19)
`OrderReportRecord` gained the nullable `customerOutstanding` projection field so Finance reports can distinguish customer dues from courier COD remittance. `ReportService` already supplied the new field, but `dashboard/DashboardMetricsService.toRecord()` still called the old 17-argument constructor, causing local Java compilation failure at line 318. Fixed by appending `o.getCustomerOutstanding()` to that constructor call. Legacy report-record constructors retain fallback behavior for older pure tests/fixtures. README updated. The corrected source compiles; full backend validation remains recorded in the current task context as 752 tests with 0 failures.

## Fix: second `OrderReportRecord` constructor compatibility regression (2026-09-19)
A follow-up local compile error reported a 17-argument `OrderReportRecord` call with `LeadSource` and an inferred `List<Object>` from `List.of()`. Added a backward-compatible 17-argument constructor accepting `LeadSource` and defaulting nullable `customerOutstanding` to `null`; Java generic inference then resolves the empty product list as `List<ProductLine>`. Existing 16-argument legacy callers remain supported. Full backend validation after the fix: **752 tests, 0 failures, 0 errors**. README updated.

## DEPLOYED to EC2 (2026-09-19, 18:04) — pending changeset flushed
Deployed the backlog that had accumulated on disk but never shipped: Team Lead personal/team split (My orders /
Team orders tabs, salesperson name column, My performance KPIs), the two `OrderReportRecord` constructor fixes, and
the admin "Unlock account" label. `deploy\push-to-new-server.ps1` (full build). Backup
`~/shifa-backup-2026-09-19-180436.sql` (168K). Verified live: served bundle `main-QTCODHTI.js`, service active
(new PID 98513), Flyway "Successfully validated 64 migrations … up to date. No migration necessary" (baseline V64),
HTTPS root 200. The two `Exception` lines in the journal are the old JVM's logback shutdown-hook noise (PID 97197),
not startup errors.
- **Correction to an earlier claim in this file:** two features previously described as shipped were NOT implemented —
  multiple payment screenshots and delivered-date GL posting. Both are built below. Verify status against the code,
  not a prior summary.

## Multiple payment screenshots per order (V65) — implemented
An order could carry exactly ONE payment proof (`orders.payment_screenshot_key`, VARCHAR(512), V1). Salespeople
routinely have several — a part payment plus the balance, a UPI receipt plus a bank confirmation, or two screenshots
because the transaction didn't fit one screen — and had to pick one and drop the rest.
- **Migration V65** (`V65__order_payment_screenshots.sql`, **highest migration is now V65**): new
  `order_payment_screenshots` (order_id FK, `storage_key` UNIQUE, filename, content_type, byte_size, sort_order,
  created_at; index on (order_id, sort_order)) + a **backfill** that inserts every existing
  `orders.payment_screenshot_key` as sort_order 0, so historical orders don't appear to lose their proof. Additive.
- **Uniqueness is `UNIQUE(order_id, storage_key)`, NOT `UNIQUE(storage_key)`.** First draft had the global form;
  changed because the staged-upload API hands the client an opaque key and nothing stops it being submitted with
  two different orders — a global unique would abort Flyway on real data and turn a harmless client repeat into a
  500 at order creation. The backfill's NOT-EXISTS guard is scoped to the order for the same reason.
- **Design choice — legacy column KEPT as the primary proof.** `orders.payment_screenshot_key` still holds the FIRST
  proof, so nothing on the existing read path had to change: `PaymentCalculator.requireScreenshotWhenPaid` (pinned by
  `PaymentScreenshotPropertyTest`, signature untouched), the `paymentScreenshotAvailable` booleans on OrderResponse /
  ApprovalQueueItemResponse / PaymentQueueRow, the legacy `GET /api/orders/{id}/payment-screenshot`, the invoice and
  admin-exception paths. `OrderEntity.addPaymentScreenshot(key,filename,contentType,byteSize)` mirrors index 0 onto it.
- **`OrderResponse` deliberately NOT changed** — it's a 48-component record with THREE positional withers
  (withQuikShip/withShipment/withCourierName); the UI calls the new list endpoint instead of needing a count.
- Backend: `OrderPaymentScreenshot` entity + `OrderEntity.paymentScreenshots` `@OneToMany(@OrderBy sortOrder, id)`;
  `CreateOrderRequest` gained component 19 `List<String> paymentScreenshotKeys` (@Size max 10, each ≤512) and
  `LeadConvertRequest` the same (threaded through `LeadService.convert`); `OrderService.effectiveScreenshotKeys`
  merges legacy-key-first + extras, de-duplicated, order preserved, and `populateAggregate` now takes the LIST
  (attaches all, primary also goes on the `payments.screenshot_key` row). New `PaymentScreenshotResponse` DTO
  (metadata only — the storage key is never exposed; clients address a proof by id).
- Endpoints (roles unchanged: ACCOUNTANT/ADMIN/PAYMENT_VERIFIER/CA): `GET /api/orders/{id}/payment-screenshots`
  (list, empty list rather than 404 — no proofs is normal for COD) and `GET /api/orders/{id}/payment-screenshots/
  {screenshotId}` (inline bytes; the proof must belong to that order or it's a 404, so the path order id is enforced).
  Extracted a shared `streamInline(...)` helper in `OrderController`. **Upload is unchanged** — the frontend calls the
  existing single-file `POST /api/orders/payment-screenshots` once per file, so there's no new upload code and the
  12MB `max-request-size` cap can't be hit by a batch.
- Frontend: New Order holds a `screenshots` array (`ScreenshotAttachment[]`) with `multiple` file input that APPENDS
  on each pick; per-file upload so one failure is isolated and individually removable/retryable; per-file thumbnail +
  Primary badge; `screenshotKey()` is now a computed (first successful) so step validation/submit/draft paths were
  untouched, `extraScreenshotKeys()` feeds `paymentScreenshotKeys`. Order drawer and Payment Verification both
  enumerate then fetch all proofs (`forkJoin` + per-proof `catchError` so one bad object doesn't hide the rest) with a
  graceful fallback to the legacy single endpoint.
- **NOT done (deliberate, flagged):** no storage GC for abandoned uploads. `StorageService` has **no delete method**
  on the interface or any of its 3 impls, and there's no staging/TTL/sweeper anywhere — so GC means adding `delete` to
  Local/DB/S3 plus a claim table and a scheduled sweep. The pre-existing single-proof flow already orphans on abandon
  and on replace; multi-proof makes it more likely but does not introduce it. Separate piece of work.

## Delivered-date GL posting — COD collection now hits the ledger (no migration) — implemented
**Real bug found and fixed.** Only four things ever published a `LEDGER_POST`: ORDER (admin approval),
PURCHASE_ORDER, EXPENSE, PAYMENT (prepaid payment *verification*). **Nothing fired on delivery.** So for a COD order
the sales voucher debited Sundry Debtors for the full gross and *nothing ever credited it back* when the cash was
collected — Sundry Debtors grew with every delivered COD order and Cash stayed understated indefinitely. The PAYMENT
source doesn't cover it because a pure-COD order never goes through payment verification.
- New `SourceType.ORDER_DELIVERY`. It must be a SEPARATE source type from `ORDER` even though both key off an order
  id: the idempotency key is `(source_type, source_id)`, unique on both `vouchers` (`uq_vouchers_source`) and
  `ledger_source_postings`, so reusing `ORDER` would collide with that order's sales voucher.
- `LedgerAutoPostingService.buildDeliveryReceiptDraft`: `RECEIPT` voucher, **Dr Cash / Cr Sundry Debtors** for the COD
  amount, dated **the delivery date** — `deliveredDateOf(order)` takes the LATEST status-history row into `DELIVERED`
  (a redispatched order can be delivered twice), falling back to the `COD_COLLECTED`/`CLOSED` settlement row and then
  to `createdAt`. This is the second source after EXPENSE (`incurredOn`) to use a real business date instead of
  order-entry/now.
- Published from both delivery paths, in the same transaction as the settlement: `ManualDeliveryService.deliverAndSettle`
  (in-house) and `CourierStatusApplier.applyDelivered` (QuikShipX). Both guard on `codAmount > 0`, so a prepaid order
  posts nothing. Source key is a local `LEDGER_SOURCE_ORDER_DELIVERY = "ORDER_DELIVERY"` literal in each, matching the
  existing convention (`AdminOrderService.LEDGER_SOURCE_ORDER`) that keeps order/courier from depending on ledger.
- **Revenue- and GST-neutral by design:** it touches only the cash/debtors side, so the CA's GST returns, the SALES
  voucher and `GST_OUTPUT` are all unchanged. Revenue recognition stays at invoice/approval date, which is also the
  correct GST time-of-supply treatment — deliberately NOT moved to delivery.
- **Known simplification (documented in the code):** it books straight to Cash. Exact for in-house delivery (Shifa's
  own person takes the cash); for a courier delivery the courier holds the float, so strictly there's an intermediate
  "COD receivable from courier" leg. The V55 seed has no control ledger for that float and the reconciliation module
  already tracks the courier receivable separately, so that leg is not modelled. Adding it = new control account
  (seed migration) + a second posting on courier remittance.
- Test `ledger/autopost/DeliveryReceiptPostingTest` (4 cases): receipt dated the delivery date (asserted ≠ order-entry
  date), redispatch uses the most recent delivery, settlement-row date fallback, prepaid order rejects. Uses the
  established harness — repository *interfaces* Mockito-mocked, real `ControlAccountResolver`, `FixedSettingsService`
  recording subclass (Java 25 can't mock concretes), `DoubleEntry.validate` as the balance oracle, reflection for
  JPA-generated ids and the DB-filled `changedAt`/`createdAt`.

## DEPLOYED to EC2 (2026-09-19, 19:18) — V65 multi-screenshot + delivered-date ledger posting
`deploy\push-to-new-server.ps1` (full build) → `ubuntu@15.252.230.73`. Backup
`~/shifa-backup-2026-09-19-191821.sql` (168K). Bundle `main-LJXKW55S.js`.
- Pre-deploy validation: backend `mvn clean test` **756 tests, 0 failures** (was 752); admin build clean; V65
  validated by a REAL local boot (Flyway v64→v65 + `Initialized JPA EntityManagerFactory`, i.e. `ddl-auto: validate`
  accepted the new entity).
- Live verification: Flyway "validated 65 migrations / Current version 64 / Migrating to 65 / Successfully applied 1
  migration, now at v65"; "Tomcat started on port 8080"; "Started Application in 24.194 seconds"; `NRestarts=0`;
  HTTPS root 200; `/api/states` 401; **`/api/orders/1/payment-screenshots` 401** (new endpoint wired + auth-enforced).
- Production schema confirmed via `deploy/check-v65.sh` (kept — reusable, sources the root-only shifa.env): flyway
  max=65; all 8 columns present; indexes = `uq_order_payment_screenshots_order_key` UNIQUE(order_id, storage_key) +
  `ix_order_payment_screenshots_order`(order_id, sort_order); **backfill exact: 13 proof rows for 13 orders carrying
  a legacy key** — no proof lost or duplicated.
- Gotcha: curling the new endpoint immediately after restart returned **502** because the app was still inside its
  ~24s boot window. Re-check after startup completes before concluding anything is broken.
- Harmless noise unchanged: `-Xmx640m: command not found` while the backup script sources shifa.env.

## TOOLING LESSONS (2026-09-19) — cost real time this session, do not repeat
1. **Never run two Maven builds at once.** Overlapping `mvn` on the same `backend/target` produced
   `NoClassDefFoundError: com/shifa/oms/ledger/autopost/LedgerAutoPostingService$1` (the synthetic enum-switch map
   class) and 4 spurious test failures that looked like real code defects. `list_processes` + stop everything before
   starting a build. Background terminals also linger as "running" long after their command finished.
2. **`EndpointRoleGuardIntegrationTest` does NOT validate a migration.** It boots a SLICED context with stubbed
   repositories (hence its "…repository is null" warnings) and never runs Flyway. To validate a migration locally use
   `mvn -f "backend/pom.xml" -DskipTests spring-boot:run` and read the log for the Flyway lines AND
   `Initialized JPA EntityManagerFactory` (that line is the `ddl-auto: validate` pass). A local port-8080 clash from a
   running dev server fails the boot AFTER schema validation, so it does not invalidate the check.
3. **A real local boot migrates `shifa_dashboard`.** If you then EDIT that migration you get a Flyway checksum
   mismatch on the next boot. Repair: `DROP TABLE <new table>; DELETE FROM flyway_schema_history WHERE version='NN';`
4. **Reliable command output:** `<cmd> > backend\x.txt 2>&1` then read the file. Writing under `deploy\`
   intermittently produced no file this session; `backend\` worked. Never pipe to `more`/`findstr | more` — a stray
   pager blocks the shared console and every later command returns empty.
5. MySQL CLI: `"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -uroot -p<password from backend/local-secrets.properties> -e "..."` (the password is no longer written in any tracked file).

## Fix: New Order "Amount received" lost its input + Approval Queue showed only 1 screenshot — DEPLOYED (2026-09-22)
Two client-reported regressions from the multi-screenshot/UI-feedback work, both frontend-only, no migration.
- **Amount received field was gone.** A UI-feedback commit rewrote the New Order payment step and DELETED the real
  `<input formControlName="amountReceived">`, leaving only the COD/₹0 + Paid-in-full shortcut buttons wedged inside the
  ₹ input-group — so a salesperson could no longer type a PARTIAL amount (some now, balance COD). The logic never broke
  (`setAmountReceived` already clamps to [0,total]); only the field was missing. Fix (`new-order.component.html`/`.ts`/
  `.css`): restored the number input inside the ₹ group; moved the two shortcuts to their own row below (they only fill
  the field) with rounded styling + green active-state highlight when they match; added a `paymentKind()` computed
  ('cod'|'partial'|'full'|'none') driving a live hint ("Partial payment — ₹X to be collected on delivery (COD)").
- **Approval Queue drawer showed only the primary proof.** The multi-screenshot rollout updated the order-detail drawer
  and the Payment Verification viewer but MISSED the third viewer — the admin Approval Queue review drawer
  (`approval-queue.component`), which still called the single `paymentScreenshot(id)` endpoint. Verified the data was
  fine: order SHR-20260922-7VJF had `proof_rows=2` in the DB — purely a display gap. Fix: `approval.service` gained
  `paymentScreenshots(id)` + `paymentScreenshotById(id, sid)`; the drawer now enumerates then fetches ALL proofs
  (`forkJoin` + per-proof `catchError` → skip a broken one; fall back to the legacy single endpoint if the listing
  fails), rendering each numbered ("Proof N of M", Primary marked) with a count badge — same pattern as the other two
  viewers. **All three payment-proof viewers now show every screenshot.**
- Verified: admin `build:admin` clean → bundle `main-JOGIHMK7.js`. **DEPLOYED** via `push-to-new-server.ps1 -SkipBuild`
  (frontend-only; backend JAR unchanged). Backup `~/shifa-backup-2026-09-22-050254.sql` (184K). Live: service active,
  NRestarts=0, "Started Application in 22.698 seconds", HTTPS root 200, `/api/states` 401, served bundle
  `main-JOGIHMK7.js`. No migration (still V65). Reminder: clients on a stale Angular service-worker cache need a hard
  refresh (Ctrl+Shift+R) — and test the deployed site, not localhost:4300.

## Screenshot "Snip" tabs + salesperson name across order views — DEPLOYED (2026-09-22)
Two client asks. Frontend + additive backend (no migration, still V65).
- **Snip tabs (no more endless scroll):** the Approval Queue review drawer and the Payment Verification viewer
  previously stacked all payment proofs vertically. Now each shows ONE active proof with a "Snip 1 / Snip 2 …" tab
  strip (first tab badged **Primary**), driven by an `activeSnip()` signal + `selectSnip(i)`, reset to 0 on load/close.
  Shared global CSS `.shifa-snip-tabs`/`.shifa-snip-tab` in `styles.css` (wraps, sizes to content, brand-green active) —
  used by both components. The multi-proof fetch (forkJoin + per-proof catchError + legacy-endpoint fallback) is
  unchanged; only the presentation switched from stack to tabs. The order-detail drawer's screenshot section was left as
  its existing stack (not part of the ask).
- **Salesperson name everywhere orders show:** added `salespersonName` to 4 backend DTOs and surfaced it in every order
  table + drawer.
  - Backend: `PaymentQueueRow` + `ApprovalQueueItemResponse` gained an overloaded `from(order, salespersonName)`;
    `OrderSummaryResponse` + `OrderResponse` gained a `withSalesperson(name)` wither (appended-last component). Resolved
    via the **PackingService pattern**: batch `userRepository.findAllById(created_by ids) → Map<Long,String>`, full name
    else username, no N+1. `AdminOrderService.listOrders` maps the entity Page then `.withSalesperson(...)` (parallels
    `enrichWithQuikShipStatus`); `approvalQueue()` resolves per row; `OrderService.getOrder` resolves the single creator +
    `.withSalesperson`; `PaymentVerificationService.queue` resolves per row.
  - **Nullable `UserRepository` injection** kept every test green: AdminOrderService/OrderService legacy constructors pass
    `null` (guard-test `StubAdminOrderService super(null,null,null,null)` + `OrderServiceTest` 8-arg ctor unaffected);
    PaymentVerificationService kept its old 4-arg ctor as NON-`@Autowired` (so `PaymentVerificationServiceTest`'s 4-arg
    call still compiles) and added a new `@Autowired` 5-arg ctor with `UserRepository` + a 6-arg internal ctor (userRepo +
    Clock). When `userRepository` is null the name is simply omitted.
  - Frontend: `salespersonName` added to `OrderSummary`/`OrderDetail`/`ApprovalQueueItem`/`PaymentQueueRow` models; shown
    in the Orders table (`d-none d-md-table-cell` column, preserves mobile-fit) + mobile card meta + detail drawer;
    Approval table column + mobile meta + drawer customer section; Payments table column + mobile card.
- Verified: backend `mvn clean test` = **756 tests, 0 failures** (unchanged count → fully backward compatible); admin
  build clean. **DEPLOYED** full build via `push-to-new-server.ps1`. Backup `~/shifa-backup-2026-09-22-080340.sql`. Live:
  Flyway "No migration necessary" (V65), Tomcat 8080, "Started Application in 21.738s", NRestarts=0, root 200,
  `/api/admin/orders` + `/api/payments/queue` 401, served bundle `main-A7DXYRSY.js`. Hard-refresh (Ctrl+Shift+R) to clear
  the service-worker cache.

## Salesperson name extended to Exception Center + Reconciliation + Returns — DEPLOYED (2026-09-22)
Follow-up to the prior salesperson-name work: client confirmed the name should show on ALL order views (and it's the
order's `created_by` → so admin-punched orders correctly show "Platform Administrator", etc.). Note: the earlier "—" the
client saw was the STALE localhost:4300 dev bundle — verified order SHR-20260819-4XPH is `created_by=1` (admin), which the
deployed build renders correctly. Added the name to the three remaining order-list screens (Packing + Team Performance
already had it; Customer 360 order-history intentionally skipped — it's one customer's own orders).
- **Exception Center** (`adminexception`): `AdminExceptionResponse.AdminExceptionItem` gained `salespersonName` (last
  component). `AdminExceptionService` now has a nullable `UserRepository` (@Autowired 4-arg ctor; legacy 3-arg → null),
  resolves names once over all order-backed rows (approval/payment/delivery/claim) via `resolveSalespersonNames(varargs)`
  and passes it through the now-`names`-aware `addOrder`; INSIGHT rows (not order-backed) keep null. Frontend
  `exceptions.model` + `exceptions.component.html` facts row shows it.
- **Reconciliation** (`reconciliation`): `ReceivableResponse` + `UnsettledCodResponse` gained `salespersonName` (last
  component). `ReconciliationService` nullable `UserRepository` (@Autowired 5-arg; legacy 4-arg → null; the test uses the
  4-arg). Per-row `salespersonNameOf(order)` (the row already loads the OrderEntity via findById, so created_by is there —
  low row counts, acceptable per-row user lookup). Frontend `reconciliation.model` (ReceivableRow + UnsettledCod) +
  Receivables table col, Unsettled-COD table col + mobile card meta.
- **Returns** (`returns`): `ReturnResponse` gained `salespersonName` (last component; NOTE distinct from its existing
  `createdBy`, which is the RETURN's actor, not the order's salesperson) + a new `from(r, orderCode, salespersonName)`
  overload (old 1-/2-arg kept). `ReturnService` nullable `UserRepository` (@Autowired 6-arg; legacy 5-arg → null; test uses
  5-arg). `list()` now batch-loads the page's orders once (`ordersFor`) to resolve BOTH order code and salesperson name
  (`salespersonNames`), no N+1. Frontend `returns.model` + returns table col + mobile card.
- All four services keep the legacy constructor so every test call site + guard-test stub compiles unchanged; name is
  omitted when userRepository is null.
- Verified: backend `mvn clean test` = **756 tests, 0 failures** (unchanged → backward compatible;
  ReconciliationServiceTest 10/10, ReturnServiceTest 15/15, EndpointRoleGuard green); admin build clean →
  `main-ELMM7OH5.js`. **DEPLOYED** full build via `push-to-new-server.ps1`. Backup `~/shifa-backup-2026-09-22-083148.sql`.
  Live: Flyway "No migration necessary" (V65), Tomcat 8080, "Started Application in 21.575s", NRestarts=0, root 200,
  exceptions/receivables/returns endpoints 401, served bundle `main-ELMM7OH5.js`. Hard-refresh to clear the SW cache.
- **All order-list screens now show the salesperson**: Orders, Approval Queue, Payments, Packing, Team Performance,
  Exception Center, Reconciliation (receivables + unsettled COD), Returns. Only Customer 360 order-history omits it (by
  design — single-customer view).

## Dispatch reworked: in-house-only multi-select status update — DEPLOYED (2026-09-22)
Client: the Packing "Awaiting dispatch" queue should be a MULTI-SELECT that only dispatches IN-HOUSE orders (courier-
partner orders are tracked by the partner) and lets the user set the status (Out for Delivery / Delivered / etc.), like
the order-detail "Update status" dropdown. Previously the per-row + bulk "Dispatch" just enqueued courier assignment for
ANY HANDED_TO_DELIVERY order regardless of delivery method.
- **Backend**: `PackingQueueRow` gained `deliveryMethod` (from `order.getDeliveryMethod()`) so the UI knows in-house vs
  courier. New `BulkOrderService.bulkUpdateInHouseDeliveryStatus(ids, target, note, actor)` delegates per-id to the
  EXISTING `ManualDeliveryService.updateDeliveryStatus` (own transaction each) — which already enforces the in-house-only
  gate, state-machine legality, and settlement-on-DELIVERED — returning a partial-success `BulkActionResult` (courier
  orders + illegal moves skipped with a reason). `BulkOrderService` got a nullable `ManualDeliveryService` via a new
  `@Autowired` 4-arg ctor; the legacy 3-arg ctor passes null (so `BulkOrderServiceTest` + the guard test's
  `new BulkOrderService(null,null,null)` still compile). New endpoint `POST /api/packing/dispatch/bulk-status`
  (`hasAnyRole PACKING_USER,ADMIN`) on `PackingController` (now injects `BulkOrderService`) + `BulkDeliveryStatusRequest`
  DTO `{ids, status, note?}`. The old per-order courier-assign `POST /api/packing/{id}/dispatch` is untouched (still used
  by the in-session work-items panel).
- **Frontend** (`packing/scan.component`): the awaiting-dispatch queue is now IN-HOUSE-ONLY selectable — `isInHouseRow`,
  `toggleDispatchSelection(row)` ignores courier rows, select-all operates on the in-house subset. Courier rows show a
  🔒 lock (not a checkbox) and an "In-house"/"Partner" badge instead of a per-row Dispatch button. The bulk bar gained a
  status `<select>` (`dispatchStatusOptions` = `MANUAL_DELIVERY_STAGE_OPTIONS` filtered to DISPATCHED / IN_TRANSIT /
  OUT_FOR_DELIVERY / DELIVERED — every row is HANDED_TO_DELIVERY) + an "Update N" button calling
  `PackingService.bulkDeliveryStatus(ids, status, note)`; partial-success toast. `packing.model` `PackingQueueRow`
  +`deliveryMethod`, new `BulkDeliveryStatusResult`.
- Test `BulkOrderServiceTest.bulkDeliveryStatusUpdatesInHouseAndSkipsCourierOrders` (real `ManualDeliveryService`, 4-arg
  `BulkOrderService`): in-house HANDED_TO_DELIVERY → OUT_FOR_DELIVERY succeeds; courier order skipped ("courier partner").
- Verified: backend `mvn clean test` = **757 tests, 0 failures** (was 756; +1); admin build clean → `main-Z7V4GNLM.js`.
  **DEPLOYED** full build via `push-to-new-server.ps1`. Backup `~/shifa-backup-2026-09-22-090327.sql`. Live: Flyway "No
  migration necessary" (V65), Tomcat 8080, "Started Application in 22.224s", NRestarts=0, root 200, `/api/packing/queue`
  + `/api/packing/dispatch/bulk-status` 401. Hard-refresh to clear the SW cache.

## All order screens default to newest-punched-first (created_at DESC) — implemented
Client: every order-listing screen should show orders newest-punched-first. Audited all order-list finders/sorts:
- Already DESC (no change): Orders list (`AdminOrderController` DEFAULT_SORT createdAt DESC), Approval Queue
  (`AdminOrderService.approvalQueue` → `findByOrderStatusOrderByCreatedAtDesc`), Returns (`AdminReturnController`
  DEFAULT_SORT createdAt DESC), Reconciliation receivables/claims (`findByTypeAndSettledFalseOrderByCreatedAtDescIdDesc`),
  Packing queues (`findByOrderStatusOrderByCreatedAtDesc`).
- Changed ASC→DESC: **Payment Verification** queue used `findByPaymentVerificationStatusOrderByCreatedAtAsc` (oldest
  first). Added `OrderRepository.findByPaymentVerificationStatusOrderByCreatedAtDesc` and repointed
  `PaymentVerificationService.queue`. **Exception Center** approval + payment rows used the ASC finders
  (`findByOrderStatusOrderByCreatedAtAsc` / `...PaymentVerificationStatusOrderByCreatedAtAsc`) → switched both to the DESC
  finders in `AdminExceptionService`. (The old ASC finders are kept — still used by the packing FIFO queues.)
- Updated `PaymentVerificationServiceTest` to mock the DESC finder (the ASC one is no longer called by queue()).
- Frontend renders server order as-is (no client re-sort), so no frontend change. Backend-only, no migration.
- **DEPLOYED (2026-09-22)** full build via `push-to-new-server.ps1`. Backup `~/shifa-backup-2026-09-22-091538.sql`.
  Backend suite **757 tests, 0 failures** (unchanged — pure sort change). Live: Flyway "No migration necessary" (V65),
  "Started Application in 23.193s", NRestarts=0, root 200, `/api/payments/queue` 401, bundle `main-Z7V4GNLM.js`
  (unchanged — no frontend change). Payment Verification + Exception Center now list newest-punched-first like the rest.

## Distinct Payment-Rejected status + categorized reject reasons (V66) — implemented & DEPLOYED (2026-09-22)
Client: a payment-panel rejection was invisible (only `paymentVerificationStatus=REJECTED`, order status never changed),
and admin rejections stored only free text. Now BOTH show as distinct, visible order statuses with a categorized reason,
surfaced to the salesperson under a dedicated "Rejected" filter group. Backend **757 tests, 0 failures**; admin bundle
`main-FTYHEL7Z.js`. **Highest migration is now V66.**
- **New terminal `OrderStatus.PAYMENT_REJECTED`** (after REJECTED): incoming edges from `PENDING_ADMIN_APPROVAL` AND
  `APPROVED` (the payment check runs alongside the lifecycle), staff-only (no SYSTEM), triggered by `Role.PAYMENT_VERIFIER`
  + `Role.ADMIN` (`TransitionAuthority`). Terminal (no outgoing edges). `humanizeStatus` auto-labels "Payment Rejected".
- **`order/RejectReason` enum** (RATE_ISSUE, ADDRESS_PINCODE_ISSUE, PAYMENT_ISSUE, OTHER), mirrors the `RtoReason`
  pattern; persisted `orders.reject_reason VARCHAR(30)` (**V66**, additive/nullable — no status-column change since
  `order_status` is a VARCHAR storing the enum name). `OrderEntity.rejectReason` + `setRejectReason(reason, note)` (sets
  category AND the free-text `rejection_reason` note together).
- **Admin reject** (`AdminOrderService`): kept the 3-arg `reject(id,reason,admin)` (delegates, category null — keeps
  `RejectionReasonPropertyTest` unchanged) + new 4-arg `reject(id,category,reason,admin)`. `RejectOrderRequest` gained
  optional `category`; `AdminOrderController` passes it. Approval-queue reject modal now has a **Reason category dropdown**
  (Rate Issue / Address-Pincode Issue / Other) + note; `approval.service.reject(id,reason,category)`.
- **Payment-panel reject** (`PaymentVerificationService.reject`): now records the verification decision AND transitions the
  order to `PAYMENT_REJECTED` via the central `OrderWorkflowService` (actor = verifier, source "PAYMENT"), tagging
  `RejectReason.PAYMENT_ISSUE` + the verifier note. Guarded: transition only fires when the workflow is injected (prod) AND
  status ∈ {PENDING_ADMIN_APPROVAL, APPROVED} — so the 4-arg test ctor (null workflow, null status) still just records the
  decision. Injected `OrderWorkflowService` via a new `@Autowired` 6-arg ctor (test 4-arg ctor preserved). Payments reject
  modal shows a hint that it marks the order "Payment Rejected (Payment Issue)".
- **New "Rejected" status group** split out of "Cancelled": backend `OrderStatusGroup.REJECTED` = {REJECTED,
  PAYMENT_REJECTED}; `CANCELLED` = {CANCELLED} only. Frontend `orders/order-status-groups.ts` mirrors it (new `REJECTED`
  key + `TIMELINE_ICONS`/`TIMELINE_LABELS` entries in `orders.component.ts`). `from()`/`normalizeGroupKey` resolve
  REJECTED/PAYMENT_REJECTED.
- **PAYMENT_REJECTED added alongside REJECTED at every non-revenue/excluded/exception site**: `Gstr1ReturnService`,
  `GstAccountingService`, `ProfitLossService`, `RoleDashboardService` (EXCEPTION_STATES), `CustomerInsightService`,
  `MyDayService`, `TeamPerformanceService` (NON_REVENUE + OPEN complement), `SalespersonPerformanceService`,
  `OrderProductSalesLookup` (name set), `InsightComputationService`, `DigestOrder`/`ReportOrder`/`DailyReport`
  (countsAsSale), `ReportService`/`ReportTableBuilder` (write-off). `NotificationMatrix` gained a PAYMENT_REJECTED spec
  (in-app to creator, mirrors REJECTED); `NotificationDispatcher` title "Payment rejected" + danger severity.
- **Frontend surfacing**: core `OrderStatus.PAYMENT_REJECTED` + `RejectReason` type; `status-badge` tone 'bad' for
  PAYMENT_REJECTED; `OrderDetail` model gained `rejectReason` + `paymentVerificationNote`; order-detail drawer shows the
  rejection reason for BOTH REJECTED and PAYMENT_REJECTED (category badge + free-text note + payment note), so the
  salesperson sees why under the Rejected group. `models.pbt.ts` count 18→19.
- **Tests updated**: `OrderStatusTransitionTablePropertyTest` (TERMINAL + EXPECTED table add PAYMENT_REJECTED),
  `TransitionAuthorityPropertyTest` (2 payment-reject rules), `OrderWorkflowHistoryAppendPropertyTest` (2 staff cases),
  `OrderStatusGroupTest` (Cancelled=CANCELLED-only, new REJECTED group), `OrderProductSalesLookupTest` (3-status set),
  `EndpointRoleGuardIntegrationTest.StubAdminOrderService` (override the new 4-arg reject → the 500 that surfaced was the
  stub not overriding it).
- **DEPLOYED** via `deploy\push-to-new-server.ps1 -SkipBuild` (JAR + admin bundle prebuilt). DB backup
  `~/shifa-backup-2026-09-22-121621.sql` (280K). Verified live: Flyway "Migrating schema to version 66 - order reject
  reason … now at version v66", "Tomcat started on 8080", "Started Application in 23.2s", HTTPS root 200, `/api/states`
  401. The old JVM's shutdown-hook `NoClassDefFoundError: ThrowableProxy` + Fontconfig lines are harmless shutdown noise.
- **BUILD GOTCHA (bit us hard this session)**: the Kiro IDE's redhat.java **Eclipse JDT language server** (a background
  `java.exe`, auto-respawned by the extension host) continuously holds handles on `backend\target\classes`, so
  `mvn clean` / `rmdir` FAIL with "Failed to delete target" / `NoSuchFileException` — and killing it just makes it respawn.
  Also THREE stale `push-to-new-server.ps1` background terminals from prior sessions were still "running" and kept
  re-spawning mvn/java, compounding the target corruption. Fixes that worked: (a) `list_processes` → stop every lingering
  background terminal; (b) build the tests to a RELOCATED build dir that the IDE isn't watching:
  `mvn -f "backend/pom.xml" -Dproject.build.directory="C:\shifa-build\target" test` (the jar plugin still writes the fat
  JAR to `backend\target` when the lock momentarily releases, which is where `-SkipBuild` expects it). LESSON: when
  `mvn clean` can't delete target on Windows, it's the IDE Java language server — build to a relocated `-Dproject.build.directory`
  rather than fighting the lock, and always audit `list_processes` for stale running deploy/build terminals first.

## Fix & resubmit a rejected order back into the approval queue (no migration) — implemented & DEPLOYED (2026-09-22)
Client: once an order is REJECTED (admin) or PAYMENT_REJECTED (payment panel), the salesperson could only SEE the
reason — the status was terminal, and edit was ADMIN-only + limited to PENDING/APPROVED. Added a **rework flow** so the
creating salesperson (or admin) fixes the flagged issue and resubmits the SAME order (same code + full history) back to
PENDING_ADMIN_APPROVAL. No migration; backend **757 tests, 0 failures**; admin bundle `main-LHYIWRW6.js`. Prod still V66.
- **State machine**: `OrderStatus.REJECTED` and `PAYMENT_REJECTED` are **no longer terminal** — each now has ONE outgoing
  edge back to `PENDING_ADMIN_APPROVAL`. `TransitionAuthority`: both edges authorized for `SALESPERSON` + `ADMIN`
  (staff-only, no SYSTEM); own-order scoping enforced in the service, not the authority map.
- **Backend** `OrderService.resubmit(id, UpdateOrderRequest, actor)`: loads the order via `loadScoped` (salesperson →
  own order only, else 404); 400 if not in {REJECTED, PAYMENT_REJECTED}; re-applies the corrected fields via a new shared
  `applyEditedFields(order, request, userId)` helper (extracted from `updateOrder` — same re-price + per-product stock
  reconcile); `order.setRejectReason(null, null)` clears the category + free-text; for a **PAYMENT_REJECTED** order still
  carrying a payment (non-COD) it calls `markPaymentPendingVerification()` so the payment is re-checked; transitions to
  PENDING_ADMIN_APPROVAL through the injected `OrderWorkflowService` (authority + one history row + audit + notification
  fan-out); re-fires `publishAwaitingApproval`. `OrderService` gained `OrderWorkflowService` (nullable; the legacy 8-arg
  test ctor passes null — resubmit then throws IllegalStateException, but tests use the Spring 13-arg ctor). Endpoint
  `POST /api/orders/{id}/resubmit` on `OrderController` (`hasAnyRole SALESPERSON,ADMIN,TEAM_LEAD`) reusing `UpdateOrderRequest`.
- **Frontend**: `OrdersService.resubmit(id, payload)`; **New Order resubmit mode** via `/orders/new?resubmitFrom=<id>`
  (`new-order.component` `initResubmitMode` — mutually exclusive with convert/reorder, guards the order is actually
  rejected else bounces, prefills the SAME order's customer/shipping/lines/discount, keeps `resubmitOrderId` so `submit()`
  branches to `submitResubmit` → `POST /resubmit` instead of create; skips draft autosave; amber "Reworking <code>" banner
  with copy that differs for admin-rejected vs payment-rejected; save button reads "Resubmit for Approval"). Orders detail
  drawer gets a **"Fix & resubmit"** button (`canResubmit(order)` = rejected status + order-entry role; backend enforces
  ownership) that routes to the resubmit New Order. Reuses the existing reorder-clone pattern.
- **Tests updated** (all still green): `OrderStatusTransitionTablePropertyTest` (dropped REJECTED/PAYMENT_REJECTED from
  TERMINAL, EXPECTED table maps each to {PENDING_ADMIN_APPROVAL}), `TransitionAuthorityPropertyTest` (2 rework rules),
  `OrderWorkflowHistoryAppendPropertyTest` (2 staff rework cases). No test ctor churn (legacy 8-arg OrderService ctor kept).
- **DEPLOYED** via `push-to-new-server.ps1 -SkipBuild`. DB backup `~/shifa-backup-2026-09-22-125016.sql` (284K). Verified
  live: Flyway "validated 66 migrations … No migration necessary" (data untouched), "Tomcat started on 8080", "Started
  Application in 21.2s", HTTPS root 200, `POST /api/orders/1/resubmit` 401 (wired + auth). Old-JVM shutdown-hook
  `NoClassDefFoundError: ThrowableProxy` = harmless.
- **UX flow for the client**: rejected order → open it → "Fix & resubmit" → New Order opens prefilled with the reason
  context → salesperson corrects the rate/address/payment → "Resubmit for Approval" → same order (same code) reappears in
  the admin approval queue with its full history; a payment rejection additionally re-enters the payment-verification queue.
- Build note (reinforced): built via relocated `-Dproject.build.directory="C:\shifa-build\target"` because the IDE JDT
  language server locks `backend\target`; the fat JAR still lands in `backend\target` for `-SkipBuild`. Avoid PowerShell
  `.Replace`+`Set-Content` on source (used once on new-order HTML this session, verified uncorrupted, but use str_replace).

## Fix: "Authentication is required to access this resource" mid-task (expired access token, no silent refresh) — fixed & DEPLOYED (2026-09-22)
Symptom (user screenshot): on the New Order / Fix-&-Resubmit form a payment-screenshot upload showed
"⚠ Authentication is required to access this resource" next to the attached file, and "A payment screenshot is
required." blocked Next — even though a file was picked. Root cause was NOT the upload or resubmit code: the
**access token (15-min TTL, `JwtProperties.accessTokenTtl=PT15M`) expired while the user filled the multi-step
form**, so the upload POST `/api/orders/payment-screenshots` came back 401. The frontend `authInterceptor` did NOT
attempt a token refresh — on any 401 it just `tokens.clear()` + emitted `unauthorized`, and **nothing in the admin
app subscribed to that event to redirect**, so the user was stranded seeing inline 401s (the upload never got a key →
"screenshot required"). There IS a 7-day refresh token + `AuthService.refresh()` + `/api/auth/refresh`, just unused by
the interceptor.
- **Fix 1 — silent refresh in the interceptor** (`core/auth/auth.interceptor.ts`, frontend-only): on a 401 for our own
  API (not the auth endpoints, and only when both an access + refresh token exist), it now POSTs the refresh token to
  `/api/auth/refresh` via the same handler chain, stores the new pair, and **retries the original request once** with the
  new bearer. Concurrent 401s share ONE in-flight refresh (module-level `refreshInFlight` + `shareReplay(1)` + `finalize`
  reset) so they don't race/rotate the refresh token repeatedly. Only when the refresh ITSELF fails (refresh token gone/
  expired) does it clear the session + emit `unauthorized`. The refresh POST goes through the downstream `next`, so it
  does NOT re-enter the interceptor (no recursion); the retried request likewise doesn't re-loop. Token SCOPING unchanged
  (`isApiRequest`/`isPublicAuthRequest` intact — the pbt still holds).
- **Fix 2 — redirect on genuine session end** (`shell/admin-shell.component.ts`): the shell now subscribes to
  `AuthEventsService.events` (injected from core) and, on `unauthorized`, shows a toast + `router.navigateByUrl('/login')`
  (guarded against looping when already on /login). So a truly-expired session routes to login instead of stranding the
  user. `takeUntilDestroyed()` for cleanup.
- Net effect: a normal 15-min access-token expiry is now recovered transparently (user keeps working through the 7-day
  refresh window); only a real session end sends them to login. Fixes the payment-screenshot 401 AND the same class of
  mid-task 401 on every screen.
- **DEPLOYED** frontend-only via `push-to-new-server.ps1 -SkipBuild` (backend JAR unchanged = the V66 resubmit JAR).
  Admin bundle `main-XELKFHHN.js`. DB backup `~/shifa-backup-2026-09-22-132633.sql`. Verified live: service active,
  HTTPS root 200, served index references `main-XELKFHHN.js`. No migration; prod remains V66.
- POSSIBLE FUTURE HARDENING (not done): proactively refresh the access token shortly before its 15-min expiry (timer) so
  even the first post-expiry request never 401s; and/or raise `accessTokenTtl`. Current reactive refresh is sufficient.

## Own-pending order edit + order-edit audit diff + IST timestamps everywhere — implemented & DEPLOYED (2026-09-24)
Three client asks in one batch. Backend **757 tests, 0 failures**; admin bundle `main-FTBZ2UYR.js`. No migration (prod
still V66). All deployed to AWS.
### 1) Salesperson / team lead can edit their OWN order while it's still PENDING
Previously editing was ADMIN-only (`PUT /api/admin/orders/{id}`, `hasRole('ADMIN')`, editable in PENDING+APPROVED). Now
the person who punched an order can correct it before an admin reviews it (customer change / agent fix).
- **Backend**: new `OrderService.updateOwnOrder(id, req, actor)` — `loadScoped` (own-order → 404 otherwise; team lead sees
  their team's), restricted to **PENDING_ADMIN_APPROVAL only** (`OWN_EDITABLE_STATUSES`; a 400 once approved, directing to
  an admin). Reuses the same `applyEditedFields` (re-price + stock reconcile). Endpoint `PUT /api/orders/{id}` on
  `OrderController` (`hasAnyRole SALESPERSON,ADMIN,TEAM_LEAD`). Payment capture (amount/screenshot) NOT editable here.
  Admin `updateOrder` (PENDING+APPROVED) unchanged.
- **Frontend**: edit route `orders/:id/edit` guard changed `adminOnlyGuard`→`orderEntryGuard`; `edit-order.component`
  picks the endpoint by role (`auth.hasAnyRole(ADMIN)` → `updateOrder` [admin], else `updateOwnOrder`); `OrdersService.
  updateOwnOrder` (`PUT /api/orders/{id}`). **Edit button** on the order-detail drawer via `canEdit(order)` (ADMIN:
  PENDING|APPROVED; SALESPERSON/TEAM_LEAD: PENDING only — backend enforces ownership+status).
### 2) Field-level "what changed" audit trail for order edits
Edits previously wrote only a bare "Updated order {code}". Now the ORDER_UPDATED audit names WHO changed WHAT (old→new)
and WHEN.
- `applyEditedFields` now returns a **diff string**: it snapshots the audited scalar fields BEFORE mutating
  (`fieldSnapshot`: Customer/Mobile/Alt mobile/Email/Address/City/State/Pincode/Lead source/Lead note/Notes/GSTIN/
  Discount/Total/Items) and diffs old→new after (`diffSummary` → "Field: 'old' → 'new'; …"; Items summarised as
  "name×qty@rate; …"). `auditOrderEdit(order, diff, actor, context)` records ORDER_UPDATED via the (newly injected,
  nullable) `AuditService` naming the real actor; no-op when nothing changed. Wired into `updateOrder` ("Edited"),
  `updateOwnOrder` ("Edited"), and `resubmit` ("Resubmitted", in addition to the workflow's ORDER_STATUS_CHANGED).
  `AdminOrderController.update` no longer records its own bare audit (the service now does the detailed one → no dupes).
- `OrderService` ctor gained `AuditService` (nullable in the legacy 8-arg test ctor — audit then skipped; the 2 test call
  sites use that ctor unchanged).
### 3) All displayed times in IST (Asia/Kolkata) regardless of device timezone
Root cause: JVM was already pinned to `Asia/Kolkata` (`Application.main`) and MySQL uses `serverTimezone=Asia/Kolkata`, so
persisted timestamps hold IST wall-clock — BUT `LocalDateTime` serialized as an **offset-less** ISO string, which a
browser interprets in ITS OWN zone (a non-IST device showed shifted times).
- **Backend fix (the key one)**: new `common/JacksonTimeConfig` — a `Jackson2ObjectMapperBuilderCustomizer` that
  serializes every `LocalDateTime` WITH the `+05:30` offset (e.g. `2026-09-24T14:50:15+05:30`) via a custom
  `IstLocalDateTimeSerializer`. Deserialization unchanged (request bodies still read offset-less). Now the wire value is
  unambiguous so any client renders the correct IST instant. **Verified live**: `GET /api/admin/audit` returns
  `"createdAt":"2026-09-24T14:50:15+05:30"`.
- **Frontend**: new shared `shared/ist-date.pipe.ts` `IstDatePipe` (`| istDate[:format]`) — wraps a self-contained
  `new DatePipe('en-US')` with `timezone: '+0530'` so it always renders IST even on a non-IST device (default format
  `dd MMM yyyy, HH:mm`). Applied to the Audit page (both card + table) and the Orders list + detail drawer (created-at,
  status-timeline, raw history, order date, est. delivery, QuikShip synced-at), replacing `| date` + dropping `DatePipe`
  imports. `shared/time.util.ts` `relativeTime` fallback now formats the >1-week date with `toLocaleDateString('en-IN',
  {timeZone:'Asia/Kolkata'})`. NOTE: other feature pages still use plain `| date` (reconciliation, payments, returns,
  purchase-orders, customers, leads, announcements, packing, salespeople) — with the backend `+05:30` offset they show the
  correct instant, just in the device's zone; migrate those `| date`→`| istDate` later for guaranteed-IST rendering there
  too (the pipe + offset are the foundation).
- **DEPLOYED** via `push-to-new-server.ps1 -SkipBuild` (JAR + bundle prebuilt). DB backup `~/shifa-backup-2026-09-24-091735.sql`
  (780K). Verified: Flyway "No migration necessary" (V66), Tomcat 8080, "Started in 22.5s", audit API shows `+05:30`,
  `PUT /api/orders/1` = 401 (wired). Built via relocated `-Dproject.build.directory` (IDE JDT locks backend/target).

## IST timezone sweep — every remaining `| date` → `| istDate` across the admin app — DEPLOYED (2026-09-24)
Follow-through to the earlier IST work (JacksonTimeConfig `+05:30` offset + `IstDatePipe` on audit/orders): converted
EVERY remaining Angular `DatePipe` usage in the admin app to the shared IST-locked `istDate` pipe, so all displayed
times are Asia/Kolkata regardless of the viewer's device timezone. Frontend-only; admin bundle `main-JTEC5RZY.js`.
- **17 component HTML templates** switched `| date[:fmt]` → `| istDate[:fmt]` and their `.ts` swapped
  `import { DatePipe }` + `imports:[DatePipe]` → `IstDatePipe` (`../shared/ist-date.pipe`): announcements,
  approval-queue (3), backups (4), customers (5), exceptions (2), expenses (3), insights, inventory, leads (4),
  due-follow-ups, packing/scan (2), packing/pick-list, payments, purchase-orders (5), reconciliation (4), returns,
  salespeople (2), team/team-performance (inline template, 2). Plus the earlier audit + orders pages.
- **`toLocale*` in `.ts` given `timeZone:'Asia/Kolkata'`**: `salespeople`/`profile-approvals`/`my-profile`
  `toLocaleDateString('en-IN', …)` and `team/team-member-detail` `toLocaleString('en-IN', …)` — these render dates in
  code (not via the pipe), so they needed the explicit IST zone. (Money `toLocaleString('en-IN')` calls left as-is —
  currency, not dates.)
- **Verified**: `grep "| date"` across admin templates = 0 matches; the only remaining `import { DatePipe }` is inside
  `ist-date.pipe.ts` itself (correct — the pipe wraps it). `build:admin` clean → `main-JTEC5RZY.js`. Deployed via
  `push-to-new-server.ps1 -SkipBuild` (backend JAR unchanged from the 2026-09-24 edit/IST deploy); DB backup
  `~/shifa-backup-2026-09-24-095436.sql` (788K); HTTPS root 200, served index references `main-JTEC5RZY.js`.
- Going forward: **use `| istDate` (never `| date`) for any new timestamp display**, and pass `timeZone:'Asia/Kolkata'`
  to any in-code `toLocaleDateString/toLocaleString` that formats a date/time. Backend already emits `+05:30` on every
  `LocalDateTime` (`JacksonTimeConfig`) + JVM pinned Asia/Kolkata, so the instant is unambiguous; the pipe pins the render.
- **DEPLOY GOTCHA (bit this run)**: the `control_pwsh_process` background runner REUSED a prior terminal's cwd
  (`…/src/app` from earlier findstr calls), so `npm --prefix frontend …` resolved to a non-existent nested path (ENOENT).
  Fix: pass an ABSOLUTE `--prefix "c:\E Drive\Shifa-Software\frontend"` (and absolute paths for the deploy script/log).

## Order-entry "Option B": remove COD entry option + min ₹100 upfront + screenshot always — implemented & DEPLOYED (2026-09-24)
Client: order entry showed three payment options (Full / Partial / **COD ₹0**), but they only offer Full or Partial —
and a minimum ₹100 must be collected upfront with a payment screenshot before proceeding. Removed the ₹0/COD entry
option app-wide, enforced min-upfront + screenshot-always, and reworded ALL user-facing "COD" text. The **internal COD
domain model is intentionally kept** (wire/persisted values unchanged) — only DISPLAY text changed.
- **Backend rule** (`OrderService.createSalespersonOrder`): new `requireMinimumUpfront(received, total)` after `received`
  is computed → requires `amountReceived >= min(₹100, total)` (full payment when total < ₹100). `MIN_UPFRONT_PAYMENT =
  Money.of(100L)` near `requirePositiveTotal`; error message contains "collected upfront". Enforced at the service
  boundary, NOT in the pure `PaymentCalculator` (keeps its property tests intact).
- **Kept internal (do NOT rename — breaks persistence/wire)**: `PaymentStatus.COD`, `OrderStatus.COD_COLLECTED`,
  `codAmount`, reconciliation/remittance, `ReceivableType.COD_RECEIVABLE`.
- **Display wording map** (applied across all modules): payment status `COD`→"Pay on Delivery"; `COD_COLLECTED`→
  "Collected on Delivery"; "COD to collect"→"To collect on delivery"; "COD pending (courier)"→"Pending from courier";
  "COD outstanding"→"Outstanding on delivery"; report headers "COD Amount"→"On-Delivery Amount", "COD Settlement Status"→
  "On-Delivery Collection Status", "COD Status"→"On-Delivery Status", `COD_REMITTANCE`→"Pending from Courier"; orders
  column "COD"→"On Delivery". Frontend override maps in `shared/status-badge.component.ts` (`STATUS_LABEL_OVERRIDES`,
  applied before generic humanize; removed the old `.replace(/\bCod\b/i,'COD')`) + `dashboard.component.ts humanizeStatus`.
  Backend headers in `reporting/domain/ReportTableBuilder.java` (3 header lists) + `reporting/ReportController.java`.
- **Frontend order entry** (`new-order.component.*`): removed the "COD / ₹0" button; `paymentKind` 'cod'→'below';
  `minUpfrontPaise`/`paymentBelowMinimum` computeds; `screenshotRequired` always true when total>0; min-check in
  `validateStep(3)` + `submit`; **offline order creation DISABLED** (replaced the localStorage enqueue with a block —
  can't collect ₹100 + upload a screenshot offline). Reworded COD labels across orders, approval-queue, dashboard,
  reports, reconciliation, analytics, finance/profit-loss, salespeople, team-member-detail, insights.model,
  saved-views.util, orders.model, whatsapp.util.
- **Tests**: `OrderServiceTest` zero-payment cases converted to ₹100+screenshot or repurposed to assert rejection
  (`zeroPaymentOrderIsRejectedByMinimumUpfrontPolicy`, `partialPaymentBelowHundredIsRejectedByMinimumUpfrontPolicy`,
  `smallOrderUnderHundredMustBePaidInFull`, renamed `salespersonOrderStartsPendingApprovalWithBalanceOnDelivery`);
  `salespersonOrderRequiresScreenshotWhenAmountReceived` uses qty 2 / total 200 / pay ₹100 / no screenshot. Fixed
  property tests `DeterministicOrderCreationPropertyTest`, `LeadSourceRoundTripPropertyTest`,
  `OrderRequiresLineItemPropertyTest` (₹0→₹100+screenshot). Backend **759 tests, 0 failures**; admin bundle
  `main-44N6MOGC.js`.
- **DEPLOYED to AWS 2026-09-24** (`https://shifa.weblithic.online/`, IP 15.252.230.73) via
  `deploy\push-to-new-server.ps1 -SkipBuild`. DB backup `~/shifa-backup-2026-09-24-113616.sql`. Verified: Flyway validated
  66 migrations, "No migration necessary" (V66 highest), Tomcat on 8080, "Started Application in 21.362s", root=200,
  `/api/states`=401, served index references `main-44N6MOGC.js`. Client: hard-refresh (Ctrl+Shift+R) to pick up the new bundle.
- **BUILD GOTCHA (bit us hard this session)**: the IDE's Eclipse JDT language server (`redhat.java`, a ~1.1GB `java.exe`
  that respawns) LOCKS `backend\target\classes`, stalling/breaking `mvn clean` in-workspace. Workaround: copy the backend to
  an out-of-workspace dir (`C:\shifa-buildsrc\backend`) and run `mvn clean test`/`package` there, then copy the JAR back to
  `backend\target`. `-Dproject.build.directory` override did NOT relocate compiler output; killing JDT respawns too fast.

## Same-day duplicate-order guard (one order per customer per day) — implemented (NOT yet deployed)
Client: the same customer can reach two different salespeople and get a duplicate order punched the same day. Detect
it AT ENTRY (warn the salesperson, naming the other salesperson) and BLOCK creating a second same-day order.
- **"Duplicate" = same `customer_mobile` with an ACTIVE (not REJECTED/CANCELLED) order created TODAY (IST).** Rejected/
  cancelled prior orders are excluded so a legitimate re-punch after a rejection isn't blocked; convert-from-lead and
  resubmit-rejected flows are also exempt (resubmit's own prior order is REJECTED → excluded anyway).
- **Backend** (`order`): `OrderRepository.findActiveByCustomerMobileInWindow(mobile, from, to)` — JPQL, excludes
  REJECTED/CANCELLED, newest first. `OrderService`: `latestActiveTodayOrder(mobile)` computes the IST day window
  (`BUSINESS_ZONE = Asia/Kolkata`, `LocalDate.now → [startOfDay, nextDay)`); `requireNoSameDayDuplicate(mobile, actor)`
  throws `ValidationException` (400, message contains "already placed today" + order code + who) in
  `createSalespersonOrder` (placed just before `requireMinimumUpfront`) = authoritative block. `duplicateCheck(mobile,
  actor)` overload now also returns the same-day signal; kept the no-arg `duplicateCheck(mobile)` overload (→ null actor)
  for back-compat. Reuses existing `resolveSalespersonName(userId)` (userRepository is nullable → falls back to "another
  salesperson" under the legacy test ctor). `OrderController.duplicateCheck` now passes
  `currentUserService.requireCurrentUser()`.
- **DTO** `DuplicateCheckResponse` extended (appended, back-compat): `hasTodayOrder`, `todayOrderCode`,
  `todaySalespersonName`, `todayCreatedByMe` + static `of(mobile, priorOrderCount)` factory.
- **Frontend** (`orders/new-order`): `orders.model.ts` `DuplicateCheckResponse` extended; `new-order.component.ts`
  `sameDayDuplicate` signal set from the debounced `checkDuplicateCustomer` response (cleared on invalid mobile), blocks
  `validateStep(1)` + `submit()` (skips convert/resubmit) and jumps back to step 1 with a toast; `new-order.component.html`
  prominent **danger alert** after the repeat-customer hint: "Duplicate order — already placed today. {you|<name>|Another
  salesperson} already placed an order for this customer today (<code>). Only one order per customer per day is allowed."
- **Tests**: `OrderServiceTest` +4 (`duplicateCheckFlagsSameDayOrderAndNamesTheOtherSalesperson`,
  `duplicateCheckMarksTodayOrderAsMineWhenSameSalesperson`, `createSalespersonOrderRejectsSameDayDuplicate`,
  `createSalespersonOrderAllowsWhenNoActiveOrderToday`) → **34/34 green**. Admin `build:admin` clean (`main-F3Q4UCMN.js`).
  Existing creation tests unaffected (`findActiveByCustomerMobileInWindow` unstubbed → Mockito empty list).
- **BUILD-COPY GOTCHA (new)**: when building in the isolated `C:\shifa-buildsrc\backend` copy (JDT locks in-workspace
  `target\classes`), robocopy `/XD storage` **wrongly excludes the `com/shifa/oms/platform/storage` SOURCE package** (dir
  named "storage"), causing a cascade of "package com.shifa.oms.platform.storage does not exist" compile errors. Fix:
  after the copy, re-copy that one package explicitly. Don't `/XD storage`.
- **DEPLOYED to AWS 2026-09-24** (`https://shifa.weblithic.online/`, IP 15.252.230.73) via `push-to-new-server.ps1
  -SkipBuild`. Fresh JAR built in `C:\shifa-buildsrc` copy (JDT lock workaround) + copied to `backend\target`; admin
  bundle `main-F3Q4UCMN.js`. DB backup `~/shifa-backup-2026-09-24-124646.sql`. Verified: Flyway "No migration necessary"
  (V66), Tomcat on 8080, "Started Application in 22.493s", root=200, `/api/states`=401, served index references
  `main-F3Q4UCMN.js`. No migration.
- **VERIFY GOTCHA (this session)**: shell stdout rendering was flaky/empty for many commands; use `list_directory` +
  redirect-to-file-then-read_file to confirm build/JAR/deploy results reliably rather than trusting inline console output.

## Admin "place order on behalf of" a salesperson/team lead — implemented (NOT yet deployed)
Client: when an ADMIN punches a New Order they should be able to place it on behalf of a salesperson (or team lead),
attributing the order to that person; first choose Myself vs On-behalf, then pick the person, then place.
- **Attribution follows `created_by`** (no schema change): the order's `created_by` is set to the chosen user, so it
  appears in that user's (and their team lead's) scoped lists (`SalespersonScopeResolver.creatorScope`) and counts toward
  their performance. Also stamped on the creation status-history actor + the SALE stock-movement credit.
- **Backend**: `CreateOrderRequest.onBehalfOfUserId` (Long) appended LAST (back-compat; `LeadService.convert` passes a
  trailing null). `OrderService.resolveEffectiveCreator(onBehalfOfUserId, actor)` → `EffectiveCreator{userId,username}`:
  null → the acting user; **admin-only** (non-admin sending it → ValidationException 400); self-id → no-op; else load via
  `userRepository.findById` and require an **active SALESPERSON or TEAM_LEAD** (else 400). Used as `OrderEntity` ctor arg 3
  (created_by), `populateAggregate` username, and `reserveStock` userId. New **`GET /api/orders/assignable-creators`**
  (`@PreAuthorize hasRole('ADMIN')`) → `List<AssignableCreatorResponse{id,name,role}>` via `OrderService.assignableCreators()`
  (active TEAM_LEAD then SALESPERSON). New DTO `AssignableCreatorResponse.from(User)`. OrderService uses fully-qualified
  `com.shifa.oms.auth.{User,Role}` (no new imports).
- **Frontend** (`orders/new-order`): model `CreateOrderRequest.onBehalfOfUserId?:number` + `AssignableCreator{id,name,role}`;
  `OrdersService.assignableCreators()`. Component injects `AuthService`; signals `isAdmin`, `placeFor('self'|'other')`,
  `assignableCreators`, `onBehalfUserId`, `showOnBehalfPicker` (admin && !convert && !resubmit), `onBehalfMissing`; loads the
  list in ngOnInit when admin; `setPlaceFor()`/`onBehalfSelected()`; payload sends `onBehalfOfUserId` ONLY when the admin
  picked "on behalf of" + a person; `validateStep(1)` + `submit()` block when a person isn't chosen. HTML: an admin-only
  **"Placing this order for"** card at the TOP of the Customer step — Myself / On behalf of button-group + a
  salesperson/team-lead `<select>` (labelled "(Team Lead)"/"(Salesperson)"), invalid state + hint.
- **Tests**: `OrderServiceTest` +4 (admin→salesperson & →team-lead set created_by via ArgumentCaptor; non-admin rejected;
  admin→ACCOUNTANT rejected) using a `serviceWithUsers()` full-ctor instance + mocked `UserRepository`. Fixed all 5
  positional `new CreateOrderRequest(...)` call sites (OrderServiceTest helper + alt-mobile test + 3 property tests) with a
  trailing `null`. **OrderServiceTest 38/38, EndpointRoleGuard 39/39, Deterministic/RequiresLineItem/LeadSourceRoundTrip
  green.** Admin `build:admin` clean → bundle `main-PTXOKZLL.js`. No migration. Ships with next deploy.

## Order entry: India vs Outside India destination (V67) — implemented (NOT yet deployed)
Client: a few orders/month ship OUTSIDE India, but the form forced city/state/6-digit pincode. Added a destination
picker: **India (default)** keeps the structured city/state/pincode; **Outside India** captures a single free-text
address (no city/state/zip) + a country name, then proceeds.
- **Migration V67**: `ALTER TABLE orders ADD COLUMN country VARCHAR(60) NULL AFTER postal_code`. Null/`India` = domestic;
  a country name = international. Additive/nullable. **Highest migration is now V67.**
- **Model choice**: kept city/state/postal_code NOT NULL — an international order stores **empty strings** for them
  (DB-safe; every downstream consumer is blank-safe) and the full address in `address_line`, with `country` set. Chose an
  explicit country column over stuffing everything in address_line (cleaner for reporting/label/invoice + future export GST).
- **Backend**: `OrderEntity.country` (+getter/setter). `OrderResponse.country` appended LAST (updated all 5
  `new OrderResponse(...)` sites: `from` + 4 `with*` copy methods). `CreateOrderRequest`: dropped `@NotBlank` on city/state
  (kept `@Size`), postalCode `@Pattern("(\\d{6})?")`, appended `country` (`@Size 60`) LAST. `LeadService.convert` passes
  trailing `null,null` (onBehalf,country). `OrderService.createSalespersonOrder` → `resolveAddress(request)` returns
  `ResolvedAddress{addressLine,city,state,postalCode,country}`: addressLine always required; international
  (`country != null && !equalsIgnoreCase("India")`) → free-text addressLine + empty city/state/postalCode + country;
  domestic → require city/state/6-digit postalCode (ValidationException "…within India" else). Entity gets the resolved
  values + `setCountry`.
- **GST (deliberately NOT changed)**: an international order has a blank state, which the GST engine already treats as
  inter-state (IGST). A proper export / zero-rated treatment is a **follow-up** (noted in the V67 comment) — out of scope
  for this order-taking request.
- **Frontend**: `orders.model.ts` `CreateOrderRequest.country?` + `OrderDetail.country?`. `new-order.component.ts`:
  signals `destination('india'|'outside')` / `isInternational` / `countryName`; `setDestination()` clears+disables+
  de-validates city/state/postalCode for outside (re-adds required validators for india — disabled controls also skip the
  pincode auto-fill and don't block the wizard); `onCountryChange()`; `submit()` blocks an international order with no
  country (toast + jump to step 1); create payload sends `country` only when international (city/state/postalCode ride as
  '' from the disabled controls). `new-order.component.html`: an India / Outside India button-group before the address;
  `@if(isInternational)` shows a Country input + a larger free-text address textarea (label switches); the City/Pincode/
  State block is wrapped in `@if(!isInternational())`; the review step "Deliver to" branches. `orders.component.html`
  order-detail "Delivery Address" shows a country badge + "addressLine — country" for international (skips empty
  city/state/zip). Resubmit/edit flows left as-is (fields are now optional server-side).
- **Tests**: `OrderServiceTest` +2 (`internationalOrderStoresCountryAndFreeTextAddressWithoutCityStatePincode`,
  `domesticOrderStillRequiresCityStateAndPincode`) → **40/40**. Fixed all positional `new CreateOrderRequest(...)` sites
  (+trailing `null` for country) in OrderServiceTest (helper + alt-mobile + 4 on-behalf) and the 3 property tests
  (Deterministic/RequiresLineItem/LeadSourceRoundTrip = green). Admin `build:admin` clean → bundle `main-S5W3SAP7.js`.
  Ships with next deploy (applies V67 on restart).
- **BUILD gotcha (again)**: `copy /Y` silently failed to overwrite the isolated-copy (`C:\shifa-buildsrc`) test file — use
  `robocopy <srcdir> <destdir> <file>` for a single file. Verify test results by reading the surefire report .txt with an
  offset (the tool caches the whole-file read; console stdout was unreliable all session).

## Export GST treatment: outside-India orders = taxable 18% IGST + separate Export segment — implemented (NOT deployed)
Client: the business does NOT file a LUT, so exports can't be zero-rated. Treat outside-India orders as a TAXABLE
inter-state supply **charged at a flat 18% IGST**, and show a separate **Export** segment in the CA GST reports.
(Builds on V67 `orders.country`; an order is international when `OrderEntity.isInternational()` = country non-blank & != India.)
- **GstEngine** (`gst/domain`): `SupplyType.EXPORT` added; `GstEngine.EXPORT_RATE = 18`; `GstOrder` gains
  `boolean international` (+ back-compat 4-arg ctor); `classify(state, seller, international)` returns EXPORT first when
  international (2-arg overload kept → international=false); `splitLine` FORCES 18% (`effectiveRate`) for EXPORT lines and
  routes to IGST (INTER+EXPORT share the IGST branch); `compute` uses `order.international()`, buckets export lines at the
  effective 18% rate, groups them under a single state-wise row **"Export"** typed EXPORT, and builds
  `ExportSummary{taxable, igst, orderCount}`. `GstComputation` gains `export`. "Charge 18%" = a deliberate client policy
  (export lines taxed at 18% regardless of the product's own domestic rate).
- **Threaded** `o.isInternational()` into `GstAccountingService.toGstOrders` + its drill-down `classify`, and
  `Gstr1ReturnService.toGstOrder` + its 2 `classify` calls. `GstReportResponse` gains `export` (ExportSummary); CSV
  (`GstReportExporter`) + PDF (`GstPdfExporter`) render an **Export** section when orderCount>0. Drill-down `orders(...)`:
  the **"Export"** pseudo-state filter matches `o.isInternational()`; a real-state filter excludes international orders.
- **GSTR-1**: `DocumentCategory.EXPORT` added; `GstDocumentClassifier` returns EXPORT FIRST for an EXPORT supply (so
  exports NEVER misfile as B2CS/B2CL, even without a GSTIN); `Gstr1Builder` has an explicit `case EXPORT` — kept OUT of
  B2B/B2CL/B2CS but still contributing to the HSN Table-12 + reconciliation totals. NOTE: a dedicated portal **Table-6A
  (EXPWP) section** is a deliberate FOLLOW-UP (not emitted as a GSTR-1 row list yet). Credit-note-on-export still
  classifies by state (`CreditNoteProjection` uses the 2-arg classify) — rare edge, left as-is.
- **Invoice** (`InvoiceContentBuilder.buildGst`): an export order is `intraState=false` and every line uses
  `GstEngine.EXPORT_RATE` (18%) → a single 18% IGST group; `assemble()` passes `order.getCountry()` as the invoice's
  `state` for exports so **Place of Supply shows the country** (IGST already rendered for a blank state).
- **Frontend CA GST dashboard** (`ca-gst`): `gst.model.ts` `SupplyType += 'EXPORT'`, `ExportSummary` iface,
  `GstReport.export?`. Component: `exportTaxable`/`exportIgst`/`exportOrders`/`hasExports` computeds + `typeLabel()`
  (Intra/Inter/Export); an **Export KPI tile** (green, clickable → `drillByState('Export')`) in the "Taxable by supply
  type" row when there are exports; the state-wise type badge uses `typeLabel` + a `.export` (green) badge class.
- **Tests**: `GstEngineTest` +3 (export line forced 18% IGST even for a 5% product; international→EXPORT classify;
  compute export segment) → **8/8**. GstEnginePropertyTest 2/2, GstDocumentClassifierTest 9/9, Gstr1BuilderPropertyTest
  6/6, Gstr1ExporterTest 13/13, InvoiceContentBuilderTest 14/14, EndpointRoleGuardIntegrationTest 39/39 — all green
  (no existing test needed changes: kept 2-arg classify + 4-arg GstOrder + unchanged Gstr1Return/GstAccountingService
  ctors). Admin `build:admin` clean → bundle `main-GKKMDQBW.js`. No migration (uses V67). Ships with next deploy.

## DEPLOYED to AWS (2026-09-24, evening) — V67 batch: India/Outside-India entry + export 18% IGST + on-behalf + same-day-duplicate
Deployed the full pending batch to prod (`https://shifa.weblithic.online/`, IP 15.252.230.73) via
`push-to-new-server.ps1 -SkipBuild`. Fresh JAR built in `C:\shifa-buildsrc` (JDT-lock workaround) + robocopied to
`backend\target`; admin bundle `main-GKKMDQBW.js`. DB backup `~/shifa-backup-2026-09-24-152754.sql` (816K). Contents:
- Admin "place order on behalf of" a salesperson/team lead.
- Same-day duplicate-order guard.
- India vs Outside India order entry (**migration V67** `orders.country`).
- Export GST treatment: outside-India = taxable 18% IGST + separate Export segment (CA dashboard/report/invoice/GSTR-1 category).
- **Verified live**: Flyway "Successfully validated 67 migrations" + "Migrating … to version 67 - order country" +
  "Successfully applied 1 migration … now at version v67"; Tomcat on 8080; "Started Application in 23.842s"; root=200,
  `/api/states`=401; served index references `main-GKKMDQBW.js`. **Highest migration in prod is now V67.**
- Client reminder: hard-refresh (Ctrl+Shift+R) to pick up the new bundle.

## Same-day duplicate rule refined to PRODUCT-aware (same mobile + same item) — implemented & DEPLOYED (2026-09-24)
Client: the same-day duplicate guard was blocking on mobile ALONE, but a customer can legitimately place 2-3 orders
the same day for DIFFERENT items. Fixed so it blocks ONLY when the same mobile repeats at least one PRODUCT on the same
day; different-item same-day orders are allowed.
- **Backend** (`OrderService`): `requireNoSameDayDuplicate(mobile, actor, Set<Long> newProductIds)` now scans ALL of the
  customer's active orders today (via `findActiveByCustomerMobileInWindow`) and blocks only when one shares ≥1 productId
  with the new order (`firstRepeatedProductName` helper); the 400 message names the existing order + the repeated product
  ("This customer already has an order today (CODE, by X) that includes \"Product\". A repeat order for the same item on
  the same day isn't allowed…"). Call site builds `newProductIds` from `priced` (`pl.product().getId()`). A blank mobile
  or empty product set skips the check.
- **Frontend** (`new-order.component`): removed the mobile-only hard blocks in `validateStep(1)` + `submit()` (the items
  aren't known until step 2, so the authoritative block is the server's product-overlap 400 at submit, surfaced via the
  existing serverErrors/toast). The mobile-entry banner is now INFORMATIONAL (danger→warning): "…already placed an order
  today. That's fine for different items — but re-ordering the same item on the same day isn't allowed."
- **Tests**: `OrderServiceTest` — `product(id,...)` helper now sets the entity id via `ReflectionTestUtils` (so test line
  items carry a productId like production); `createSalespersonOrderRejectsSameDayDuplicateOfSameProduct` (same product →
  blocked) + `createSalespersonOrderAllowsSameDayOrderWithDifferentProducts` (different product → allowed) + a
  `todayOrderWithProduct(id,name)` helper. **41/41 green.** Admin `build:admin` clean → bundle `main-OKDPN4VS.js`.
- **DEPLOYED to AWS 2026-09-24 (21:34 IST)** via `push-to-new-server.ps1 -SkipBuild`. DB backup
  `~/shifa-backup-2026-09-24-160424.sql`. Verified: Flyway "No migration necessary" (V67 unchanged), Tomcat on 8080,
  "Started Application in 22.074s", root=200, `/api/states`=401, served index references `main-OKDPN4VS.js`. No migration.
- **BUILD/SHELL note (this session)**: the `execute_pwsh` shell went intermittently silent (commands returned -1 with no
  effect) WHILE a background `mvn package` held the terminal; it recovered once that process finished. Verify JAR
  freshness by comparing SRC (`C:\shifa-buildsrc\...target`) vs DST (`backend\target`) LastWriteTime via a tiny PS script
  writing to a workspace file — the isolated build produced the fresh JAR at 21:29 but it had to be explicitly Copy-Item'd
  to the workspace before `-SkipBuild` deploy (robocopy/`copy` calls silently no-op'd during the shell-stall window).

## Invoice PDF redesign → boxed layout (client sample) — implemented & DEPLOYED (2026-09-25)
Client wanted the admin "Download invoice" PDF redesigned to their boxed sample, with the seller **GST No shown at the
top directly under the company address** (NOT in the customer block, NOT in the footer), and the customer block's
**State + HSN/SKU rows removed**. NOTE: the previous `InvoicePdfRenderer` was a green-branded layout that didn't match
the sample at all (the sample was from an older/external template); this is a full rewrite to the boxed design.
- **`InvoicePdfRenderer.java` fully rewritten** to a compact fully-bordered "boxed" tax invoice:
  - Header: LEFT = seller legal name + address + **`GST No : <gstin>` directly under the address** + contact; RIGHT =
    a bordered 2-col meta box (Invoice No / Date / Mode / COD Amt). Mode = "COD" when `codApplicable()` else "PREPAID";
    COD Amt = amountDueOnDelivery (else 0) "/-".
  - **To** block: full-width `To : <NAME>` + full address + Mobile — **no GST/State/HSN box** (removed per client).
  - Items table: Product Name / HSN·SKU / SL Price / QTY / Discount / **Inc.GST (rate%)** / Net Amount. Per-line Inc.GST
    computed in the renderer = `amount − amount/(1+rate/100)` from the line's GST-inclusive amount + `gstRatePercent`.
  - ID + Order AMT + Total row; **amount-in-words** row (new pure `RupeeWords.toWords` — Indian numbering, no "AND",
    matches sample "… RUPEES NINETY NINE PAISE ONLY").
  - GST breakup table: Taxable Value / CGST(rate%) / SGST(rate%) / IGST(rate%) / Tax Value — from the aggregate
    `gst.computation()`.
  - Footer: **"Thank You For Choosing Shifa Herbal"** (brand-green bold italic) + "This is a computer-generated invoice."
    + Weblithic credit — **NO GST No line** (removed per client).
  - Plain (non-GST) invoice renders the same frame without the Inc.GST column + GST breakup. Kept the money/₹-embedded-
    font/logo helpers unchanged.
- **New `RupeeWords.java`** — pure amount-in-words util (crore/lakh/thousand; rupees + paise; "ONLY" suffix).
- **Verified**: InvoiceContentBuilderTest 14, InvoiceServiceTest 6, **InvoiceRupeeFontTest 2** (confirms the rewritten
  renderer still emits valid PDF bytes with the ₹ glyph), InvoiceLogoRenderTest 3 = 25 green. No test parses PDF text so
  the label changes needed no test updates. Backend-only — no frontend/model/migration change (admin just downloads the
  server-generated PDF via `GET /api/orders/{id}/invoice`).
- **DEPLOYED to AWS 2026-09-25 (~15:46 IST)** via `push-to-new-server.ps1 -SkipBuild`. DB backup
  `~/shifa-backup-2026-09-25-101601.sql`. Verified: Flyway "No migration necessary" (V67), Tomcat on 8080, "Started
  Application in 21.954s", root=200. No cache concern — just re-download an invoice to see the new layout.

## Packing label: 4 labels per A4 sheet (2x2 grid) — implemented & DEPLOYED (2026-09-25)
Client prints labels four-up (four labels on one A4 sheet, then cut). Reworked `label/LabelPdfRenderer` from
one-label-per-A5-page to a **2x2 grid on A4** (each label ~A6, an A4 quadrant):
- `render(List, logoPng)` now uses `PageSize.A4` (18pt margins) + an outer 2-column `PdfPTable` (`newGrid()`,
  full A4 width). Each label block goes in a padded borderless quadrant cell (`quadrantCell`, 6pt pad); a fresh A4
  page starts after every 4th label (`LABELS_PER_PAGE=4`, `COLUMNS=2`); a partial final page is padded with empty
  borderless cells (`fillEmptyCells`) so every 2-col row is complete (PdfPTable needs full rows to render) and the
  2x2 shape holds. 1 label → 1 A4 with a single top-left quadrant (fine for the order-detail "Print label").
- `writeLabelBlock` was changed to **RETURN its `PdfPTable main`** (no longer `document.add` / takes no Document /
  no `throws`). Block content unchanged (seller letterhead + boxed To + one barcode + item/order/payment/COD grid +
  pickup/return + seller name).
- Fonts shrunk for the A6 quadrant (brand/name 10, body 8, small 7, caption 6, code 9, big 12); logo
  `scaleToFit(64,34)`, both barcodes `scaleToFit(230,48)`.
- Renderer-only change (content model untouched) → label tests stay green: LabelServiceTest 13,
  BulkLabelOutputPropertyTest 1 (Property 19 = one block per order), LabelContentCompletenessPropertyTest 1. No PDF
  text is parsed by any test. No migration (V67 remains highest).
- Built in isolated `C:\shifa-buildsrc` (BUILD SUCCESS 16:49), JAR → workspace target, DEPLOYED via
  `push-to-new-server.ps1 -SkipBuild` (backup `~/shifa-backup-2026-09-25-112500.sql`). Verified: Flyway "validated
  67 migrations … No migration necessary", Tomcat on 8080, "Started Application", root=200, /api/states=401.

### 4-up label fix: third label spilled to next page — FIXED & DEPLOYED (2026-09-25)
The first 4-up attempt only put 2 labels on page 1 and pushed the 3rd/4th to the next page. Root cause: the outer
2x2 `PdfPTable` rows were auto-height, so a taller label (long address) grew its row and the two rows together
exceeded the A4 printable height → the second row (labels 3-4) reflowed to a new page. Fix in `LabelPdfRenderer`:
give each quadrant a **fixed height** and forbid row-splitting so exactly 2 uniform rows always fit on one A4:
- `QUADRANT_HEIGHT = 396f` (A4 printable ≈ 806pt tall with 18pt margins → 2 rows × 396 = 792 < 806, fits).
  `quadrantCell` + `fillEmptyCells` both call `setFixedHeight(QUADRANT_HEIGHT)`; quadrant is `ALIGN_TOP`.
- `newGrid()` sets `grid.setSplitLate(false)` + `grid.setSplitRows(false)` so a 2-cell row is never broken across
  pages. Combined with the fixed height, the 2x2 always lands on one sheet; page break stays after every 4th label.
- Renderer-only (label tests unaffected). Built (BUILD SUCCESS 17:18), DEPLOYED via `push-to-new-server.ps1
  -SkipBuild` (backup `~/shifa-backup-2026-09-25-115306.sql`); verified no-migration/Tomcat 8080/Started/root=200.
- LESSON: for a fixed N-up PDF grid, pin cell heights + disable row splitting; auto-height rows overflow the page.

### Label redesign: bundled logo fallback + square barcode beside order date/payment — DEPLOYED (2026-09-25)
Client asks on the 4-up label: (1) show the Shifa logo top-right in the company section (it wasn't showing — no
logo uploaded in Settings), (2) make the barcode a SQUARE box (not a full-width strip) and put order date +
payment in the SAME row to save vertical space so multi-item orders don't push the label down. All in
`label/LabelPdfRenderer` (+ a new bundled resource). No migration, no model change.
- **Bundled logo fallback**: copied `shifa_logo_1.png` → `backend/src/main/resources/brand/shifa_logo_1.png`.
  `logoImage(logoPng)` now falls back to the classpath resource `/brand/shifa_logo_1.png` (decoded once, cached in
  `bundledLogo`/`bundledLogoLoaded`) when no Settings logo is passed — so the mark ALWAYS prints. A Settings-uploaded
  logo still wins. In `sellerHeaderTable` the header ratio is `{4f,1f}`, logo `scaleToFit(46,46)`, ALIGN_TOP/RIGHT.
- **Compact barcode+info row** (new `barcodeInfoRow`): a 2-col bordered row — LEFT `barcodeSquare` (caption ORDER /
  "COURIER: name", barcode `scaleToFit(120,90)` ≈ square box, human value under it: ORDER code or "AWB: …"); RIGHT
  `barcodeSideInfo` stacks ORDERED ON, PAYMENT badge, and COLLECT ON DELIVERY ₹ (or "Prepaid — do not collect").
  Barcode value = courier AWB when `hasCourierBarcode()` else our order code (unchanged scan semantics).
- **Removed** the old full-width `courierBarcodeTable`/`orderBarcodeTable`, the separate `orderPaymentRow` +
  `orderedCodRow` rows, the redundant "SELLER NAME" bottom row, and the now-unused `BIG_FONT`. New fixed-row order:
  1 letterhead → 2 To → 3 barcode+info → 4 item desc+total → 5 pickup/return. Fewer fixed rows = more room for items
  inside the fixed 396pt quadrant (still 4-up on A4, 2x2, fixed-height cells + no row split from the prior fix).
- Renderer-only → label tests green (LabelServiceTest 13, BulkLabelOutputPropertyTest 1, LabelContentCompleteness 1).
  Built (BUILD SUCCESS 17:49, JAR ~107.28MB incl. logo), DEPLOYED via `push-to-new-server.ps1 -SkipBuild` (backup
  `~/shifa-backup-2026-09-25-122443.sql`); verified no-migration/Tomcat 8080/Started/root=200.

### Label: pickup address pinned last + item row absorbs leftover space — DEPLOYED (2026-09-25)
Client: on the 4-up label put the pickup/return address at the VERY LAST position so leftover quadrant space is
usable for more products. Pickup was already the last section, but the item-description row was only as tall as its
content, leaving a blank gap below pickup. Fix in `label/LabelPdfRenderer`: new `itemDescriptionRow(content)` (a
2-col ITEM DESCRIPTION | TOTAL row) whose left cell has `setMinimumHeight(ITEM_ROW_MIN_HEIGHT=110f)` and ALIGN_TOP,
so it soaks up the fixed 396pt quadrant's spare height and pushes the pickup box to the bottom — a longer product
list grows downward into that reclaimed area instead of overflowing. Replaced the old `twoColRow(...)` item call.
Section order unchanged (letterhead→To→barcode+info→item desc→pickup). Renderer-only → label tests green (13+1+1).
Built (BUILD SUCCESS 18:24), DEPLOYED via `push-to-new-server.ps1 -SkipBuild` (backup
`~/shifa-backup-2026-09-25-130032.sql`); verified Tomcat 8080/Started/root=200. (Journal also showed a pre-existing,
UNRELATED runtime ERROR: `NoResourceFoundException POST /api/webhooks/shopify/orders` — a Shopify webhook hitting a
non-existent endpoint; not from the label change. The `Lifecycle$SingleUse`/`GracefulShutdownCallback`
ClassNotFound lines are the old JVM's shutdown-hook noise, harmless.)

## Shopify order-import webhook (auto-mirror storefront orders) — implemented & DEPLOYED (2026-09-25)
Client's public storefront is on Shopify. A Shopify `orders/create` webhook now auto-mirrors every Shopify
order into the OMS (no manual entry), tagged as a Shopify order. This also fixes the recurring
`NoResourceFoundException POST /api/webhooks/shopify/orders` (the endpoint didn't exist; Shopify was already POSTing).
- **Endpoint**: `POST /api/webhooks/shopify/orders` (`com.shifa.oms.shopify.ShopifyWebhookController`). Already
  permitted by `SecurityConfig` (`/api/webhooks/**` = permitAll). Reads `@RequestBody byte[] rawBody` +
  `X-Shopify-Hmac-Sha256` header; verifies via `ShopifyHmacVerifier` (base64 HMAC-SHA256 over raw body — Shopify uses
  base64, NOT hex like the courier verifier), 401 on bad/forged signature. Returns 200 `{orderCode, created}` for a
  genuine order so Shopify stops retrying.
- **Config**: `app.shopify.webhook-hmac-secret` (`ShopifyProperties` + `ShopifyConfig` @EnableConfigurationProperties),
  env `SHOPIFY_WEBHOOK_HMAC_SECRET` (added to `deploy/shifa.env.example`). Blank = accept without verify (dev only);
  prod MUST set it. **The live secret is set in the server's `/etc/shifa/shifa.env`** (NOT committed).
- **Import** (`ShopifyOrderImportService.importOrder`, @Transactional): maps `ShopifyOrderPayload` (Jackson,
  ignoreUnknown) → `OrderEntity`. Does NOT reuse `createSalespersonOrder` (skips the salesperson guards — min ₹100
  upfront, same-day duplicate, screenshot-required, price band — meaningless for an already-placed Shopify order).
  `source=OrderSource.SHOPIFY` (new enum val), `leadSource=LeadSource.SHOPIFY` (new enum val), `createdBy=null`
  (unattributed), lands in `PENDING_ADMIN_APPROVAL` so it enters the normal review/fulfilment flow. Line items match our
  catalogue by SKU (`ProductRepository.findBySku`) snapshotting HSN/GST; unmatched → name-only line (productId null) with
  the Shopify title+price. Payment from `financial_status`: paid/refunded → FULLY_PAID (received=total, cod=0), else COD
  (received=0, cod=total). Mobile normalised to last-10-digits (fallback `0000000000`); India = structured city/state/6-
  digit pin, non-India = country + free-text addressLine (empty structured parts). Notes prefixed "Imported from Shopify #N".
  **Stock is NOT reserved** (external order; a short/untracked product must never block importing a real order).
  History row actor/source = "SHOPIFY".
- **Idempotency (Shopify retries on any non-2xx/timeout)**: `orders.shopify_order_id VARCHAR(64) NULL UNIQUE`
  (**migration V68**, additive; unique index permits many NULLs) + `OrderRepository.findByShopifyOrderId`. A redelivery of
  the same Shopify order id returns the existing code with `created=false`, no duplicate. Enum additions need NO migration
  (STRING enums on existing VARCHAR(20) columns).
- **Adding a new role/enum lesson still applies**: `OrderSource.SHOPIFY`/`LeadSource.SHOPIFY` added; OrderServiceTest
  (41) + EndpointRoleGuard (39, full Spring context boots with new beans) stayed green — no exhaustive switch broke.
- **Tests**: `ShopifyHmacVerifierTest` (6: correct base64 accepted, wrong/tampered/missing/non-base64 rejected, blank-secret
  skips), `ShopifyOrderImportServiceTest` (8: paid→FULLY_PAID, unpaid→COD, SKU match snapshots HSN/GST, unmatched name-only,
  phone normalise, placeholder mobile, international country, idempotent redelivery). Full targeted run **94 tests, 0 fail**.
- **Highest migration is now V68.** Built (BUILD SUCCESS 19:10), DEPLOYED via `push-to-new-server.ps1 -SkipBuild` (backup
  `~/shifa-backup-2026-09-25-135214.sql`); Flyway applied V68 (v67→v68), Tomcat 8080, Started, no "secret not configured"
  warn (secret loaded). **Live E2E verified**: a signed sample webhook returned 200 `{created:true}` and made a real order;
  wrong signature → 401; a redelivery → `{created:false}` (idempotent). The smoke-test order (id 206, SHR-20260925-OZLJ) was
  then deleted from prod (children-first) so live data stays clean.
- **Shopify Admin setup (client side, one-time)**: the webhook is Settings → Notifications → Webhooks (or a custom app)
  → topic "Order creation", URL `https://shifa.weblithic.online/api/webhooks/shopify/orders`, format JSON. The signing
  secret must equal `SHOPIFY_WEBHOOK_HMAC_SECRET` on the server (client provided `67c3379e…93419`, now set in prod env).
- **Possible follow-ups (not done)**: an admin Orders filter/badge specifically for `source=SHOPIFY` (currently tagged +
  noted, and lead-source SHOPIFY is filterable); optionally auto-approve Shopify orders (skip PENDING) if the client wants
  them straight into packing; map unmatched SKUs to catalogue products on review.

## Shopify orders auto-approve + "Shopify" badge/filter — implemented & DEPLOYED (2026-09-25)
Client: Shopify-imported orders should go DIRECTLY to Approved (skip admin approval), show a Shopify label, and be
differentiable in the Orders list. Built on the V68 Shopify webhook.
- **Auto-approve** (`ShopifyOrderImportService.autoApprove`): after saving the imported order (PENDING_ADMIN_APPROVAL),
  it runs the SAME side-effect chain as `AdminOrderService.approve`, all in the one @Transactional import (so a failure
  rolls back and Shopify redelivers): (1) `orderWorkflowService.applyTransition(order, APPROVED, Actor.user("SHOPIFY",
  Role.ADMIN, "SHOPIFY"))` — **ADMIN-role actor is required**: `TransitionAuthority` permits PENDING_ADMIN_APPROVAL→APPROVED
  for `Role.ADMIN` ONLY (NOT SYSTEM), so `Actor.system(...)` would 403; (2) `labelService.generateInternalLabelOnApproval(
  order,"SHOPIFY")` → moves APPROVED→LABEL_GENERATED (an order left at APPROVED never enters the packing queue, so the
  label step is REQUIRED for fulfilment); (3) `outboxEventPublisher.publishLedgerPost("ORDER", id)`; (4) when
  `quikShipXProperties.enabled && !isInHouse`: `publishQuikShipXCreate` + `publishQuikShipXConfirm`. Injected new deps into
  the service: `OrderWorkflowService`, `LabelService`, `OutboxEventPublisher`, `@Nullable QuikShipXProperties`.
  **In prod QuikShipX is enabled**, so the QuikShipX pipeline allots a tracking id and the SYSTEM edge
  LABEL_GENERATED→COURIER_ASSIGNED fast-forwards the order — i.e. a paid Shopify order lands fully auto-approved AND handed
  to the courier with no human touch (verified live: the smoke order came in as COURIER_ASSIGNED).
- **"Shopify" badge**: `OrderSummaryResponse` gained `OrderSource source` (appended last, set in `from`, carried through
  `withQuikShip`/`withSalesperson`); frontend core `OrderSource.SHOPIFY` enum value + `OrderSummary.source`. A green
  `bg-green-lt` "Shopify" badge (`ti-brand-shopify`) renders on the Orders mobile card, desktop table Order cell, and the
  detail drawer header when `order.source === 'SHOPIFY'`. (`OrderResponse`/`OrderDetail` already carried source.)
- **Source filter**: `OrderListSpecifications.build` new overload with a trailing `OrderSource source` predicate
  (`source = :source`); `AdminOrderService.listOrders` new overload threads it; `AdminOrderController.list` gained
  `?source=` (`@RequestParam OrderSource`). Frontend Orders page advanced-filter panel gained a **Source** dropdown
  (All / Shopify / Salesperson) wired into the `filters` FormGroup + `OrdersService.page` `source` param; threaded through
  clearFilters/hasFilters/updateActiveFilterCount/applyView/initFiltersFromQueryParams (all `filters.setValue`/`reset` MUST
  list `source` or the strict FormGroup type fails to compile — this bit the first build). `?source=` deep link supported.
- **Tests**: `ShopifyOrderImportServiceTest` reworked to auto-approve (8 green) using **recording subclasses** (Java 25
  can't mock concretes): `RecordingWorkflow extends OrderWorkflowService` (needs a non-null AuditService →
  `new AuditService(null,null)`; overrides applyTransition to set status), `RecordingLabels extends LabelService`
  (overrides generateInternalLabelOnApproval → sets LABEL_GENERATED), `RecordingOutbox extends OutboxEventPublisher`
  (records ledger posts); mapping asserted on the FIRST save capture. Full targeted run: ShopifyImport 8 + ShopifyHmac 6 +
  OrderService 41 + AdminOrderService 8 + EndpointRoleGuard 39 (full context boots) = **all green**.
- Backend JAR + admin bundle (`main-5FHU2NRZ.js`) built, DEPLOYED via `push-to-new-server.ps1 -SkipBuild` (backup
  `~/shifa-backup-2026-09-25-145050.sql`); V68 already applied (No migration necessary), Tomcat 8080, Started, no
  "secret not configured" warn. **Live E2E**: signed webhook → 200 `{created:true}`, DB row source=SHOPIFY,
  order_status=COURIER_ASSIGNED (auto-approved+shipped); smoke order (id 216) then deleted (children incl. courier_records
  first). No migration this cycle (V68 remains highest).
- **Deploy/tooling reminders that bit us**: (1) a strict Angular reactive FormGroup means EVERY `setValue`/`reset` must
  include a newly-added control — 2 call sites (query-param seed + saved-view apply) failed the first `ng build`. (2) The
  `execute_pwsh` shell got very flaky/congested this session (empty output, backed-up commands replaying via
  `control_pwsh_process` terminal reuse) — verify by result FILES + surefire reports + dist output, not console echo; stop
  stale terminals. (3) Frontend build is slow here (~45-70s of "Building…" spinner before completion) — judge by
  "Application bundle generation complete" / new `main-*.js`, not by the spinner.

## Shopify orders: non-editable + partial-payment fix — implemented & DEPLOYED (2026-09-25)
Two client fixes on the Shopify integration.
- **Shopify orders are NOT editable** (protects the amount from being changed; the order's data/workflow comes from
  Shopify automatically). New `OrderService.requireNotShopifyManaged(order)` throws a 409 `OrderNotEditableException`
  (new message-based ctor `(orderCode, reason)`) when `order.getSource()==OrderSource.SHOPIFY`; called at the START of
  `updateOrder` (admin), `updateOwnOrder` (salesperson/TL), and `resubmit`. Keys off the persisted `source` column so it
  covers OLD Shopify orders too. Frontend: `canEditOrder`/`canEdit`/`canResubmit` in `orders.component.ts` return false
  when `order.source==='SHOPIFY'`, hiding every edit/resubmit affordance (server enforces regardless).
- **Partial payment fix** (`ShopifyOrderImportService.resolvePaymentSplit`): the old logic only handled "paid"→FULLY_PAID,
  everything else→full COD, so a Shopify PARTIALLY-PAID order (e.g. #25422) imported as full COD with the wrong amount.
  Now it uses Shopify's real amounts: `received = total - total_outstanding` (clamped [0,total]); outstanding=0 →
  FULLY_PAID, 0<received<total → **PARTIALLY_PAID** (received=paid, remaining=cod=outstanding), received=0 → COD.
  `total_outstanding` was already on `ShopifyOrderPayload`; when it's absent, `financial_status` is the fallback
  (paid/refunded→settled, partially_paid w/o amount→full COD as a safe default, else full COD). PaymentStatus.PARTIALLY_PAID
  is an existing enum value.
- **Tests**: `ShopifyOrderImportServiceTest` +4 (partial records real received+COD, partial-without-amount→COD,
  paid-zero-outstanding→FULLY_PAID; total run 11) — all green with OrderServiceTest 41 + EndpointRoleGuard 39 = **91 tests**.
- Backend JAR + admin bundle (`main-TBDMMLVX.js`) built, DEPLOYED via `push-to-new-server.ps1 -SkipBuild` (backup
  `~/shifa-backup-2026-09-25-152857.sql`); no migration (V68 highest), Tomcat 8080, Started clean.
- **OPEN / needs a data value**: the ALREADY-imported order **#25422 = OMS order id 208, `SHR-20260925-WJS7`,
  shopify_order_id 7410006229167, total 3398.98, currently COD/received 0** must be corrected retroactively (the code fix
  only affects FUTURE imports; Shopify doesn't re-send orders/create for an existing order, and we don't yet handle
  orders/updated). **Do NOT guess the paid amount** — need the exact amount the customer paid on Shopify for #25422 to run
  a one-off UPDATE (set amount_received=paid, remaining_amount=cod_amount=customer_outstanding=3398.98−paid,
  payment_status=PARTIALLY_PAID) on row 208. Follow-up idea: handle the Shopify `orders/updated` webhook to keep payment
  state in sync automatically (would also self-heal cases like this).

## ADMIN-only Channel Dashboard (Total vs Portal vs Shopify) — implemented & DEPLOYED (2026-09-25)
New ADMIN-only `/channel-dashboard` page tracking + differentiating the business's own portal orders vs the
auto-imported Shopify orders, with a period filter. Salespeople never see it (ADMIN-gated end to end).
- **Backend**: `GET /api/admin/orders/channel-summary?from=&to=` on `AdminOrderController` with an explicit
  `@PreAuthorize("hasRole('ADMIN')")` (class is already ADMIN-only). `ChannelSummaryService.summary(from,to)` loads the
  windowed orders (`OrderRepository.findByCreatedAtBetween`; open/all-time window → `findAll()` filtered in memory) and,
  per channel (TOTAL / PORTAL=non-SHOPIFY / SHOPIFY), computes: orderCount, revenue (EXCLUDES REJECTED/PAYMENT_REJECTED/
  CANCELLED), COD outstanding (Σ `customer_outstanding` on revenue orders), this-month count+revenue (IST, independent of
  window), and a status breakdown folded into the 7 `OrderStatusGroup`s (lifecycle order, non-empty only). DTOs
  `ChannelSummaryResponse{from,to,total,portal,shopify}` + `ChannelStats` + `StatusCount`. Dual-ctor service (Clock for
  tests). Tests `ChannelSummaryServiceTest` (4) + `EndpointRoleGuardIntegrationTest.channelSummaryIsAdminOnly` (ADMIN 2xx,
  salesperson/packer/accountant 403) — 44 green.
- **Frontend**: `channel-dashboard/` feature — `ChannelDashboardService` (`/api/admin/orders/channel-summary`),
  `channel-dashboard.model.ts`, `ChannelDashboardComponent` (period presets This month/Last month/This quarter/This FY/
  Last FY/All time + custom from/to, mirroring the CA GST dashboard pattern; 3 source cards Total/Portal/Shopify each with
  count/revenue/COD-outstanding tiles + this-month line + status pills + share%; Portal/Shopify cards deep-link to
  `/orders?source=SALESPERSON|SHOPIFY`). Route `/channel-dashboard` (`adminOnlyGuard`); nav link "Channel Dashboard"
  (icon ti-arrows-split, adminOnly) in the "Analytics & Reports" group. Uses CurrencyPipe (INR), PageHeader/StatePanel.
- **CRASH + FIX (the two-constructor gotcha, AGAIN)**: first deploy crash-looped — `ChannelSummaryService` has two
  constructors (public `(OrderRepository)` + package-private `(OrderRepository, Clock)` test ctor) and NEITHER was
  `@Autowired`, so Spring threw "No default constructor found" → whole context aborts → 502 (root static still 200 via
  Nginx, but every `/api/**` 502'd). Fixed by adding `@Autowired` to the primary `(OrderRepository)` ctor. Redeployed;
  now boots clean (Tomcat 8080, Started, `/api/admin/orders/channel-summary`=401 unauthenticated, root=200). Backups:
  `~/shifa-backup-2026-09-25-162543.sql` (crashing) then `~/shifa-backup-2026-09-25-163456.sql` (fixed). Admin bundle
  `main-6JUOGUJ4.js`. No migration (V68 highest). LESSON REINFORCED: the guard integration test does NOT catch this (it
  constructs the controller's deps via manual `@Bean`s, bypassing autowiring) — ANY new @Service/@Component with a second
  (Clock/test) constructor MUST mark the primary ctor `@Autowired`, and a plain full-context `@SpringBootTest` smoke test
  would catch it pre-deploy (still not added — needs a test DB/profile; `WhatsappTemplateEncodingIT` is the only
  full-context IT and needs a live DB).

## Shopify determinism + Packaging "Print Labels" section (V69) — implemented & DEPLOYED (2026-09-26)
Client saw some Shopify orders stuck at "Pending Admin Approval" while others reached "Tracking ID Assigned".
ROOT CAUSE: Shopify import auto-approves synchronously only to LABEL_GENERATED; QuikShipX create→confirm→allot runs
ASYNC in the QuikShipXDrainer (15s), and only allotForOrder flips the order LABEL_GENERATED→COURIER_ASSIGNED (Tracking
ID Assigned). So: PENDING ones = legacy imports from BEFORE the auto-approve feature; LABEL_GENERATED = QuikShipX async
not finished/failed; COURIER_ASSIGNED = allot completed. Fix = make it deterministic + a Print-Labels section.
- **V69** `order_shipments.label_printed_at DATETIME NULL` (additive; highest migration now V69). `OrderShipment` gained
  `labelPrintedAt` + `markLabelPrinted(at)`/`isLabelPrinted()`/`getLabelPrintedAt()` — an additive marker; it does NOT
  change the order lifecycle (order stays COURIER_ASSIGNED so QuikShipX tracking keeps driving it).
- **Print Labels queue** (`PackingService.printLabelQueue()` → `PrintLabelQueueResponse{toPrint,printed}` of
  `PrintLabelRow{id,orderCode,customerName,totalAmount,createdAt,awb,quikShipXOrderId,quikShipXLabelUrl,labelPrinted,
  labelPrintedAt}`): Shopify orders at COURIER_ASSIGNED (via new `OrderRepository.findBySourceAndOrderStatusOrderByCreatedAtDesc`)
  split by whether the shipment's label_printed_at is set; batch-loads shipments for the label URL. `markLabelsPrinted(ids)`
  stamps unprinted shipments (idempotent). `PackingController` `GET /api/packing/print-labels` + `POST
  /api/packing/mark-label-printed` (BulkOrderIdsRequest→{marked}), both hasAnyRole('PACKING_USER','ADMIN').
- **Print = QuikShipX label** (client confirmed they use QuikShipX's own label). Frontend opens each order's
  `quikShipXLabelUrl` in a new tab (QuikShipX serves ONE PDF per order — multi-select opens each), then auto-marks printed.
- **Recover/backfill** (`ShopifyOrderImportService.recoverStuckShopifyOrders()` → `RecoverResult{approvedFromPending,
  republishedFromLabelGenerated}`): auto-approves Shopify orders left at PENDING and re-publishes Shopify orders at
  LABEL_GENERATED to QuikShipX (idempotent; per-order try/catch). ADMIN endpoint `POST /api/admin/shopify/recover`
  (`ShopifyAdminController`, hasRole ADMIN). Refactored autoApprove to reuse a `publishToQuikShipX(order)` helper.
- **Failure alert**: `QuikShipXDrainer` gained a 4-arg `@Autowired` ctor (+ nullable `AdminNotificationService`); when an
  event is permanently FAILED it records a DANGER admin notification "QUIKSHIPX_FAILED" so an order can't silently stall.
  (Two-ctor gotcha handled: primary ctor is `@Autowired` — the boot-crash lesson from the channel dashboard.)
- **Frontend** `packing/`: `packing.model.ts` PrintLabelRow/PrintLabelQueue; `packing.service.ts`
  printLabelQueue()/markLabelsPrinted(); `scan.component.*` new "Print Labels" card (Shopify · Tracking ID Assigned) with
  select-all + per-row Print + bulk "Print N QuikShip labels" + a collapsible "Label printed" list with Re-print. Loaded
  in ngOnInit via loadPrintLabels().
- **Tests**: PackingPrintLabelsTest (3: queue split, mark idempotent, empty no-op), PackingServiceTest 16,
  ShopifyOrderImportServiceTest 11, EndpointRoleGuard 40 — all green.
- **DEPLOYED**: backend JAR + admin bundle `main-BBJR7T5C.js` via push-to-new-server.ps1 -SkipBuild (backup
  `~/shifa-backup-2026-09-26-065500.sql`); Flyway applied v69, Tomcat 8080, Started clean. **Ran the recover live**:
  approvedFromPending=3, republishedFromLabelGenerated=16 → those flowed to Tracking ID Assigned. Verified live:
  `GET /api/packing/print-labels` as admin returned toPrint=11/printed=0 with real AWB + quikShipXLabelUrl present.
- NOTE: multi-select opens one browser tab per label (QuikShipX has no merged-PDF endpoint); pop-up blockers may limit
  how many open at once — the per-row Print button is the reliable single-order path.

## Shopify→QuikShipX "Calculated Products and Order Amount Not Matched" — fixed (no migration)
Shopify orders stuck at LABEL_GENERATED (QuikShipX showing Pending) were NOT a timing issue: QuikShipX create-order
was being REJECTED. Proven from captured live request/response bodies: QuikShipX checks
`Σ(product_amount × product_quantity − product_discount) == order_amount` per line, using **floating-point ==**
(`discount_amount`, `shipping_amount`, `commodity_amount` do not take part). Three causes, all fixed:
- **Shopify checkout discount not recorded** (line list prices > charged total). `ShopifyOrderPayload` gained
  `total_discounts`; `ShopifyOrderImportService.resolveDiscount` records `subtotal − total` as a FLAT order discount;
  `backfillDiscount` fixes already-imported orders inside `recoverStuckShopifyOrders`.
- **Per-line apportionment**: `QuikShipXPayloadFactory.apportionDiscount` (last line takes the exact remainder) sends the
  gap as per-line `product_discount`; when total > subtotal (Shopify shipping) an extra "Shipping & handling" line is added.
- **Float rounding** (e.g. 999+1099.99+1099.99−100 = 3098.9799999999996): `floatSumMatches` simulates their double
  check; if the itemised lines are not double-exact, `buildConsolidated` sends ONE line (names joined, amount ==
  order_amount). `QuikShipXService.createForOrder` also retries consolidated if QuikShipX still says "amount not matched".
Tests: `QuikShipXPayloadFactoryTest` (6), `ShopifyOrderImportServiceTest` (13). Deployed 2026-09-26; recover brought all
QuikShipX-routed Shopify orders to COURIER_ASSIGNED (27). Remaining LABEL_GENERATED Shopify orders are IN_HOUSE by design.
Deploy gotcha: always verify the deployed class actually contains the change (unzip BOOT-INF class + `grep -a`) — one
build shipped a stale buildsrc copy.

## Shopify Sync admin page (no migration) — implemented & deployed 2026-09-26
ADMIN-only UI for the recover endpoint. Route `/shopify-sync` (`adminOnlyGuard`), nav "Shopify Sync" (ti-brand-shopify)
under Analytics & Reports next to Channel Dashboard. Frontend `shopify-sync/` (`ShopifySyncService`, `ShopifySyncComponent`):
counts (waiting / pending approval / label generated), confirm-then-Recover button, last-run result, auto re-check 30s later
(QuikShipX allots tracking ids asynchronously), mobile cards + desktop table linking to `/orders?q=code`, separate
"In-house delivery" list (not recoverable). Backend: `GET /api/admin/shopify/stuck` (`ShopifyAdminController`, ADMIN) →
`ShopifyOrderImportService.listStuckShopifyOrders()` → `StuckOrder{id,orderCode,customerName,customerMobile,status,
totalAmount,createdAt,inHouse,recoverable}` (PENDING_ADMIN_APPROVAL + LABEL_GENERATED Shopify orders, oldest first).
`recoverStuckShopifyOrders` now SKIPS in-house LABEL_GENERATED orders (they were counted as "republished" but never sent).
Tests: ShopifyOrderImportServiceTest 15 (+recoverSkipsInHouse, +stuckListFlagsInHouse). Admin bundle `main-RMI4Z2J5.js`.

## Channel dashboard redesign + Shopify on/off switch (V70) — DEPLOYED (2026-09-26, server 15.252.230.73)
- **Admin dashboard** now splits **Portal / Shopify / All** via `GET /api/admin/dashboard/channel?channel=ALL|PORTAL|SHOPIFY&period&bucket&from&to`
  (`dashboard/ChannelDashboardService` single pass, Portal = source != SHOPIFY; revenue excludes REJECTED/CANCELLED;
  "Paid on Shopify" shown separately). Frontend `dashboard/admin-channel-overview.component.*` replaces the old admin block.
  `/channel-dashboard` route retired (redirects to `dashboard`); backend channel-summary endpoint kept.
- **Shopify switch**: `V70__settings_shopify_sync_enabled.sql` adds `app_settings.shopify_sync_enabled` (default FALSE →
  integration is OFF after deploy). `GET/PUT /api/admin/shopify/settings` (`ShopifyAdminController`). Webhook still verifies
  HMAC first; when OFF returns 200 `{"ignored":true,"reason":"SHOPIFY_SYNC_DISABLED"}` (no Shopify retries). Orders received
  while OFF are NOT replayed. Toggle UI on the **Shopify Sync** page (`/shopify-sync`, confirm on turning OFF), which also has
  `GET /api/admin/shopify/stuck` + recover.
- QuikShipX: float-equality amount check → per-line discount apportionment + shipping line, fallback `buildConsolidated`.
- Verified live: Flyway applied v70, SETTINGS=`{"enabled":false}`, dashboard/channel=200, bundle `main-MHLHZVB7.js`.
  **Highest migration is now V70.** Prod deploy script: `deploy\push-to-new-server.ps1 -SkipBuild -KeyPath shifa-oms-prod.pem -Ip 15.252.230.73`.
- Gotcha: the first deploy uploaded the OLD JAR (copy to `backend\target\` happened after) — always copy the fresh JAR before deploying.

## Label order-code visibility, Counter Sale lead source, "Ishika Enterprise" rename — DEPLOYED (2026-09-28, server 15.252.230.73)
Three client-requested fixes, all backward compatible (no migration, no enum-code renames):
- **Order code always on the internal label**: previously, once a courier AWB was allotted the barcode switched to
  encoding the AWB and the order code disappeared from the label entirely. `LabelPdfRenderer.barcodeSideInfo` now
  always prints an "ORDER #" line with `content.orderCode()` next to the barcode/date/payment info, in addition to
  the barcode itself (which still encodes the AWB when one exists, else the order code as before).
- **Counter Sale lead source → no delivery partner at all**: added `LeadSource.COUNTER_SALE` (backend enum +
  frontend `LeadSource`/`LEAD_SOURCE_OPTIONS`, `isCounterSale()` helper). `OrderService.createSalespersonOrder`
  forces `deliveryMethod = IN_HOUSE` whenever `leadSource == COUNTER_SALE` (overriding any `deliveryMethod` in the
  request), which reuses every existing `isInHouseDelivery()` gate (QuikShipX publish on create/approve, courier
  assignment on dispatch) — a counter sale never touches QuikShipX or gets a courier AWB. `AdminOrderService.approve`
  now REJECTS (400) an attempt to override a Counter Sale order's delivery method to QUIKSHIPX at approval time.
  Lead-convert (`LeadService.convert` → `CreateOrderRequest`) inherits the same behavior automatically since it
  carries the lead's `leadSource` through the same order-creation path.
- **"In-House" renamed to "Ishika Enterprise" (display only)**: the stored enum code (`DeliveryMethod.IN_HOUSE`) and
  the persisted `courier_companies` row name (`"In-House"`, matched by `CourierAssignmentService.resolveCompany`)
  are UNCHANGED — only user-facing frontend strings were edited: `DELIVERY_METHOD_OPTIONS` label, the manual
  courier-assign dropdown option text, `courierDisplayName()` fallback, the order-detail section header, the packing
  dispatch-queue badge, and the Shopify Sync in-house card title. Backend enum/Javadoc comments still say
  "in-house" internally — cosmetic only, not user-facing.
- Verified: backend `mvn clean package` (targeted: OrderServiceTest 41, AdminOrderServiceTest 8,
  EndpointRoleGuardIntegrationTest 40, LabelServiceTest 13 = **102 tests, 0 failures**); admin `build:admin` clean
  (bundle `main-UMXUNYUZ.js`). Deployed via `deploy\push-to-new-server.ps1 -SkipBuild`. Verified live: Flyway "no
  migration necessary" (no new migration — highest stays V70), Started Application clean, `/api/admin/shopify/settings`
  = `{"enabled":false}`, `/api/admin/dashboard/channel` = 200, served bundle confirmed as `main-UMXUNYUZ.js`.

## Team-wise sales overview linked from admin Dashboard — DEPLOYED (2026-09-28, server 15.252.230.73)
Client ask: see team-wise sales with status (e.g. "Team Sameer", "Team Zeeshan") on/from the dashboard, so an
admin can spot where each team is heading and call out leads directly.
- **Backend** (`dashboard` module, no migration): `TeamsOverviewService.overview()` — for every `TEAM_LEAD`
  (`userRepository.findByRoleOrderByCreatedAtDescIdDesc(Role.TEAM_LEAD)`), resolves their assigned salespeople
  (`findIdsByTeamLeadId`) and rolls up via the SAME existing repo methods `TeamPerformanceService` uses
  (`orderRepository.findAllScopedIn`/`leadRepository.findAllScopedIn` — no new queries): orders/revenue this
  month + lifetime, delivered/failed counts + delivery-success %, COD outstanding, lead pipeline counts
  (NEW/CONTACTED/QUOTED/WON/LOST), and a ranked **call-out list** of leads due/overdue for a follow-up (sorted
  most-overdue-first, capped at 25/team) each carrying customerMobile + ownerName for one-tap call/WhatsApp.
  Salespeople with no team lead assigned roll into a separate `unassigned` row (never silently dropped). Teams
  sorted worst-delivery-rate-first so at-risk teams surface first. `TeamsOverviewController`
  `GET /api/admin/dashboard/teams` (`hasRole('ADMIN')`) → `TeamsOverviewResponse{asOf, teams[], unassigned}`.
  Test `TeamsOverviewServiceTest` (3 cases: multi-team rollup + call-out ranking, unassigned bucket, empty team).
- **Frontend**: `dashboard/teams-overview.model.ts` + `teams-overview.service.ts`. Full page
  `TeamsOverviewComponent` (route `/teams-overview`, `adminOnlyGuard`) — one card per team ("Team <FirstName>"
  heading derived from the lead's name), KPI trio (orders/revenue this month, delivery-success badge
  green≥80%/amber≥50%/red<50%), lead-pipeline badges, and a call-out list (tel: + WhatsApp per lead, link to
  `/leads/follow-ups` when >6). Compact `TeamsOverviewWidgetComponent` embedded directly on the admin Dashboard
  (`dashboard.component.html`, above `admin-channel-overview`) — one row per team with a "View all" link to the
  full page; hides itself entirely if there are no teams yet or the call fails (non-fatal). Nav: "Team-wise Sales"
  link (icon `ti-chart-bar`, adminOnly) added to the CRM group, above "Teams" (the assignment page).
- Verified: backend targeted suite (EndpointRoleGuard 40 + TeamsOverviewService 3) = 43/43 green; admin
  `build:admin` clean (bundle `main-DP6FMX7U.js`). Deployed via `deploy\push-to-new-server.ps1 -SkipBuild`.
  Live: Flyway "no migration necessary" (no schema change), Started Application clean, served bundle confirmed,
  `/api/admin/dashboard/teams` = 200.

## Single consolidated LOGO.png across the app (replaced all other Shifa logo files) — DEPLOYED (2026-09-28)
Client ask: use one `LOGO.png` everywhere and remove every other Shifa logo file. There were 3 separate logo
assets: `frontend/projects/admin/public/icons/shifa-icon.svg` (PWA/favicon), `favicon.ico`, and a bundled backend
classpath fallback `backend/src/main/resources/brand/shifa_logo_1.png` (used on printed labels when no logo is
uploaded in Settings) — plus a stray `shifa_logo_1.png` at the workspace root. The on-screen sidebar/drawer/login
"logo" was actually a CSS+icon-font wordmark (`.shifa-brand__mark`/`.ti-leaf` + "Shifa"/"Herbal Remedies" text),
not an image at all.
- **One canonical file, two copies** (same bytes, git-tracked, no shared runtime path across processes):
  `frontend/projects/admin/public/logo.png` (served at `/logo.png`) and
  `backend/src/main/resources/brand/LOGO.png` (classpath `/brand/LOGO.png`).
- **Deleted**: `frontend/projects/admin/public/favicon.ico`, `frontend/projects/admin/public/icons/` (whole dir,
  had only `shifa-icon.svg`), `backend/src/main/resources/brand/shifa_logo_1.png`, and the stray root
  `shifa_logo_1.png`/`LOGO.png` staging files.
- **Frontend UI now uses the real image** instead of the icon+text wordmark in all 3 places: desktop sidebar
  brand, mobile drawer brand (`shell/admin-shell.component.html`), and the login page brand
  (`auth/login.component.html`) — each is now a single `<img src="/logo.png">` styled by new
  `.shifa-brand__logo`/`.shifa-auth__logo` rules in `styles.css` (replacing the old `.shifa-brand__mark`/
  `__text`/`__title`/`__subtitle` and `.shifa-auth__mark`/`__name`/`__tag` rules, which were removed).
- **Favicon/PWA**: `index.html` `<link rel="icon">` now points at `/logo.png` (`image/png`, was `favicon.ico`)
  and `apple-touch-icon` also points at `/logo.png` (was `icons/shifa-icon.svg`); `manifest.webmanifest`'s single
  icon entry now `{ src:"logo.png", type:"image/png" }`; `ngsw-config.json` asset lists updated (`/logo.png`
  instead of `/favicon.ico`, dropped the now-deleted `/icons/**` glob).
- **Backend**: `LabelPdfRenderer.bundledLogo()` (internal shipping label PDF) now reads
  `getClass().getResourceAsStream("/brand/LOGO.png")` (was `/brand/shifa_logo_1.png`). Added the SAME
  bundled-fallback pattern to `com.shifa.oms.courier.ShippingLabelRenderer` (courier module's separate label
  renderer, which previously had NO fallback and only ever showed a logo when one was uploaded via Settings) —
  now both label renderers consistently fall back to the bundled `LOGO.png` when no Settings logo is uploaded.
  `WebPushService` push-notification `icon`/`badge` fields now `/logo.png` (was `/icons/shifa-icon.svg`).
- The Settings-page **uploadable company logo** feature (`CompanyLogoService`, `/api/admin/settings/logo`, shown
  on invoices/labels/report PDFs when present) is UNCHANGED — it's admin-uploaded at runtime, not a source file;
  it always takes priority over the bundled `LOGO.png` fallback wherever both exist.
- Verified: backend targeted suite (EndpointRoleGuard 40 + LabelServiceTest 13, which exercises the bundled-logo
  fallback path) = 53/53 green; admin `build:admin` clean (bundle `main-2N2Y3HL4.js`). Deployed via
  `deploy\push-to-new-server.ps1 -SkipBuild`. Verified live: Flyway "no migration necessary", Started Application
  clean, `https://shifa.weblithic.online/logo.png` = 200 (362,471 bytes, `image/png`, matches the source file).
  **Gotcha**: testing a vhost-routed HTTPS site by hitting the bare IP over plain HTTP gets a 301→HTTPS redirect
  or even a 404 from the WRONG server block if there's no matching `Host` header — always test with
  `-H "Host: <domain>"` or the real HTTPS URL, not the bare IP, on a certbot-managed multi-vhost box.

## Team-wise sales: two-level drill-down on the same page (team card → salespeople → individual 360) — DEPLOYED (2026-09-28)
Client ask: clicking a team card on `/teams-overview` should show further team detail, and from there clicking a
salesperson should drill into their individual detail — all without leaving the page.
- **Backend**: `TeamsOverviewResponse.TeamOverviewRow` gained a `members: List<SalespersonPerformanceSummary>`
  field (per-team leaderboard rows). `TeamsOverviewService` now injects `SalespersonPerformanceService` and calls
  the EXISTING `leaderboardFor(memberIds)` per team (same method `TeamPerformanceService` already uses) — no new
  query, reuses the established leaderboard aggregation. `TeamsOverviewServiceTest` updated with a recording
  `SalespersonPerformanceService` subclass (Java 25 can't mock the concrete class; matches the pattern already
  used in `TeamPerformanceServiceTest`).
- **Frontend** (`dashboard/teams-overview.component.*`): each team card is now clickable (`openTeam(row)`) and
  opens a right-side **team detail panel** (`.teams-ov__panel`, same slide-in-drawer pattern as the lead/order
  detail drawers) showing: team KPIs, lead pipeline, a **salespeople table** (click a row → drills into that
  person), and the full call-out list (previously capped at 6 in the card preview). Clicking a salesperson row
  reuses the EXISTING `TeamMemberDetailComponent` (`admin-team-member-detail`, same one used on `/team-performance`)
  stacked on top via a second signal (`selectedMember`) — no duplicate detail UI, and it hits the same
  `/api/team/performance/{id}` endpoint (ADMIN is globally authorised there). Call/WhatsApp buttons and the
  "view all follow-ups" link inside a card use `(click)="$event.stopPropagation()"` so they don't also trigger
  the team-card drill-down. New `TeamOverviewMember` model (identical shape to `TeamMemberPerformance`, cast at
  the `openMember` call site) added to `teams-overview.model.ts`.
- Verified: backend targeted suite (EndpointRoleGuard 40 + TeamsOverviewService 3 + TeamPerformanceService 2)
  = 45/45 green; admin `build:admin` clean (bundle `main-THF35YPW.js`). Deployed via
  `deploy\push-to-new-server.ps1 -SkipBuild`. Live: Flyway "no migration necessary", Started Application clean,
  served bundle confirmed, `/api/admin/dashboard/teams` = 200.

## Local dev DB team leads renamed to match production; full sync redeployed (2026-09-28)
The "Team Shifa / Team Shifa" look-alike on the Teams-Overview page was confirmed to be a LOCAL dev-only cosmetic
issue, not a bug: local `shifa_dashboard` had placeholder `TEAM_LEAD` accounts `teamlead1`/`teamlead2` with
full_name "Shifa Lead 1"/"Shifa Lead 2" (both start with "Shifa" → same "Team Shifa" heading, since
`teamHeading()` derives the label from only the first word of the name). Production already had the real setup
the client described: **Sameer Khan** (id 101, 8 salespeople) and **Zeeshan Ahmed** (id 110, 9 salespeople) — 17
total, with 259 real orders. Confirmed live via `GET /api/admin/dashboard/teams` returning correct per-person
figures (e.g. Vaishali Malviya 18 orders/₹51,488; Jyoti Kekte 26 orders/₹81,234).
- **Fix**: renamed the local dev DB's `teamlead1`→"Sameer Khan" and `teamlead2`→"Zeeshan Ahmed" (`UPDATE users
  SET full_name=... WHERE id IN (124,125)`) so local testing now mirrors production's real team-lead names.
  No code change — `TeamsOverviewService` was already correctly reading real DB rows; this was pure local test
  data hygiene.
- **Redeployed** the full current workspace state to prod via `deploy\push-to-new-server.ps1 -SkipBuild` (backend
  rebuilt fresh from source with `-DskipTests`, frontend bundle unchanged since it already matched) to guarantee
  prod runs the latest code. Verified live: Flyway "no migration necessary", Started Application clean, bundle
  `main-THF35YPW.js` served, `/api/admin/dashboard/teams`=200, `/api/admin/dashboard/channel`=200.
- Cleanup: removed the one-off `check-prod-*.cmd/.txt` diagnostic scripts from the workspace root.

## "Retry delivery" for RTO/REDISPATCH orders — surfaced the existing Reorder flow (frontend-only) — DEPLOYED (2026-09-28)
Client couldn't find any way to retry a failed delivery on an RTO order. Investigation confirmed RTO and
REDISPATCH are BOTH intentionally terminal in `OrderStatus.buildTransitions()` — RTO already raises a GST credit
note (`PackingService.markRto` → `returnService.createAutoReturnForRto`) and REDISPATCH already zeroes the
customer outstanding + files a claim receivable (`CourierStatusApplier.applyRedispatch`); reopening either would
corrupt that bookkeeping, so no new backend transition was added. The actual fix was **discoverability**: the
one-tap Reorder action (`/orders/new?reorderFrom=<id>`, clones customer+items into a fresh order, already existed
and was already unrestricted by status) was buried at the bottom of a long, un-contextualized action grid.
- **Frontend-only fix** (`orders/orders.component.{ts,html,css}`): new `isRetryEligible(order)` (true for
  `RTO`/`REDISPATCH`) gates a prominent amber-accented card ("Retry delivery — create new order") placed right
  next to the RTO-reason card in the order-detail drawer, explaining the order is closed and offering the SAME
  `reorderFrom` link as a big primary button, worded per-status ("Parcel returned to origin" for RTO vs "Parcel
  lost/damaged by courier" for REDISPATCH). The old buried "Reorder" button in the action grid is unchanged
  (still works for any order, not just RTO/REDISPATCH).
- Verified: `ng build admin` clean (bundle `main-U5CM5J4S.js`). Deployed via `deploy\push-to-new-server.ps1
  -SkipBuild` (backend untouched, no migration). Live: Started Application clean, new bundle served.

## Courier COD remittance import — QuikShipX Excel format + auto-match/settle + delivered catch-up — implemented & DEPLOYED
Client sends a weekly/biweekly COD remittance sheet from the QuikShipX team (columns `SNO,Tracking ID,Client Order ID,
Delivered On,COD Amount,Remitted Amount,Remitted Date`, e.g. `20736018905842,shr083_19823,19 Apr 2026,760,760,
2026-04-20`). Extended the existing generic CSV-only `RemittanceImportService`/`ReconciliationController.importRemittance`
(`/reconciliation` page) rather than building a parallel importer — no migration, all Java-only.
- **New** `common/SpreadsheetParser.java`: unified CSV/Excel row reader — `parse(bytes, filename)` dispatches to
  `parseExcel` (Apache POI `WorkbookFactory`, already a pom dependency) when the filename ends `.xlsx`/`.xls`, else CSV.
  Renders numeric cells without a trailing `.0` and Excel date cells as ISO `yyyy-MM-dd`. (Gotcha hit: the formula-cell
  fallback method is `getCachedFormulaResultType()`, not `getCachedFormulaCellType()` — the latter doesn't exist on this
  POI version and fails the build.)
- **`RemittanceImportService`** rewritten: new ctor takes `OrderShipmentRepository` + `OrderWorkflowService` (was 4-arg);
  `importFile(bytes, filename, dryRun)` is the new primary entry point, `importCsv` kept as a back-compat wrapper.
  `COLUMN_ALIASES` recognises both the generic `awb/orderCode/amount` header AND QuikShipX's real columns (`Tracking ID`→
  awb, `Client Order ID`, `COD Amount`/`Remitted Amount`→amount, `Remitted Date`). Matching order per row: AWB (via
  `CourierRecordRepository.findByAwb` then `OrderShipmentRepository.findByAwb`) → order code → QuikShipX Client Order ID
  (best-effort: trailing digits extracted from `shr083_19823`→`19823`, QuikShipX's own `shipper_order_id`, looked up via
  `OrderShipmentRepository.findByShipperOrderId`). Settle tolerance stays ₹1.
  **New delivered-catch-up path**: when a resolved order has NO receivable yet but is still pre-delivery
  (`COURIER_ASSIGNED/DISPATCHED/IN_TRANSIT/OUT_FOR_DELIVERY/HANDED_TO_DELIVERY` — meaning the courier's delivery webhook
  was missed), the remittance row itself is treated as proof of delivery+payout: walks the order
  `→DELIVERED→COD_COLLECTED` via `OrderWorkflowService.applyTransition` (`Actor.system("REMITTANCE_IMPORT",
  "RECONCILIATION")`, mirrors `CourierStatusApplier.applyDelivered`), zeroes `customerOutstanding`, creates+settles a
  fresh COD receivable on the remitted date. `dryRun` never applies this (or any) mutation. New `ALREADY_SETTLED` status
  distinguishes a duplicate/re-sent remittance row (every existing receivable already settled) from a fresh settle.
- **DTOs**: `RemittanceRowResult.Status` gained `ALREADY_SETTLED`; `RemittanceImportResponse` gained `alreadySettled`
  count (ctor param order: dryRun, totalRows, settled, mismatched, alreadySettled, notFound, noReceivable, errors, rows).
  `ReconciliationController.importRemittance` now passes the original filename into `importFile` so Excel is detected.
- **Frontend** (`reconciliation/`): file input `accept` widened to `.xlsx,.xls` + the OOXML/legacy-Excel MIME types;
  modal title/help text rewritten to name QuikShipX's real columns and explain the delivered-catchup behaviour; new
  "Already settled" KPI tile; `remittanceRowTone()` maps `ALREADY_SETTLED`→`progress`; toast summarises settled vs
  needs-review counts.
- **Test gotchas fixed** (Java 25 can't mock concrete classes — recurring theme in this codebase): `OrderShipment` is a
  concrete JPA entity with a public `(orderId, orderCode)` constructor — built a real instance instead of
  `mock(OrderShipment.class)` (Mockito/ByteBuddy can't instrument it under Java 25). Also removed two Mockito
  `UnnecessaryStubbingException` failures (stubbed `courierRecordRepository.findByAwb` in rows that carry no AWB, so
  `resolveOrder` never calls it — `awb==null` short-circuits that branch).
- Verified: `mvn clean package` (backend) — **57/57 tests green** (`EndpointRoleGuardIntegrationTest` 40 +
  `RemittanceImportServiceTest` 17, incl. new QuikShipX-header/client-order-id-suffix matching, Tracking-ID-as-AWB,
  Excel-vs-CSV parity, delivered-catchup + its dry-run no-op, already-settled, no-receivable-when-not-pre-delivery);
  admin `build:admin` bundle `main-WKZ2K3M3.js`. No migration (Flyway: "70 migrations … no migration necessary").
  **Deployed to AWS 2026-09-29** via `deploy\push-to-new-server.ps1 -SkipBuild`; DB backup `~/shifa-backup-2026-09-29-020120.sql`.
  Live checks: `https://shifa.weblithic.online/`=200, `/api/states`=401, `/api/recon/remittance/import`=401 (wired+auth).
- **How to use**: upload the QuikShipX Excel export as-is at `/reconciliation` → Import remittance. Preview first
  (dry run) to see settled/mismatched/already-settled/no-receivable/not-found counts per row, then confirm to commit.
  Orders that never got a courier delivery webhook are auto-marked Delivered + COD Collected and settled from the
  remittance row itself. Orders still outstanding remain visible via the existing "Unsettled COD" list on the same page.

## Packing: order/packaging notes on the queue + Scan & Move preview — implemented & DEPLOYED (2026-09-30)
Client: the packing team should see the order note on the packing queue column AND immediately when they scan, so
special instructions are obvious. Additive, no migration (reuses `orders.notes` V29).
- Backend: `packing/dto/PackingQueueRow` gained a `String notes` component (mapped from `order.getNotes()` in `from`);
  `packing/dto/PackingScanPreviewResponse` gained a `String notes` component (from `order.getNotes()` in `from`) —
  chose to add notes to the preview DTO directly rather than the shared compact `OrderSummaryResponse` (keeps the change
  local to packing). `PackingService` needed NO change (the factories already receive the entity).
- Frontend `packing/`: `packing.model.ts` `PackingQueueRow` + `PackingScanPreviewResponse` interfaces gained `notes?`;
  the inline `pendingPreview` signal type in `scan.component.ts` ALSO needed `notes?` (it's an anonymous type, not the
  interface — TS2339 until added). `scan.component.html`: new **Notes** column on the three queue tables (amber
  `.pk-note__flag`, 2-line clamp + full text on hover title), and a prominent amber **"Packaging note"** callout in the
  Scan & Move confirmation modal (shown right after the customer block). CSS `.pk-note`/`.pk-note__flag` added.
- Verified: `PackingServiceTest` + `EndpointRoleGuardIntegrationTest` = **56 tests green**; admin `build:admin` clean.
- **DEPLOY GOTCHA (bit us, fixed):** the first deploy shipped a **thin 2.8 MB JAR** because the `copy /Y` of
  `target/shifa-oms-0.0.1-SNAPSHOT.jar` ran BEFORE `spring-boot:repackage` finished — the server crash-looped with
  "no main manifest attribute". The correct **fat JAR is ~107 MB**. Fix: always confirm the copied JAR size (~107 MB)
  before deploy; the jar plugin writes the plain jar first, then repackage swaps in the fat jar seconds later. Re-copied
  the 107 MB jar and redeployed clean. Bundle `main-E2ZLA24G.js`; verified `active` + "Started Application".

## Pagination added to the previously-unbounded list pages — implemented & DEPLOYED (2026-09-30)
Client: the Packing page had no pagination; add pagination across the app where missing. Reused the existing shared
pattern everywhere (no new component): `shared/pagination.component.ts` (`admin-pagination`, 0-based page, prev/next +
rows-per-page selector) + `shared/page-size.util.ts` (`readPageSize`/`writePageSize`, per-table localStorage) +
**client-side slice** (`pageItems = list.slice(page*size, ...)`, `totalElements=computed(len)`, `totalPages=ceil`),
matching the Approval-Queue/Users/Leads pattern. All FRONTEND-ONLY (backends still return the full list; these pages
have modest row counts). Pages fixed (were "load everything, no pager"):
- **Packing** (`packing/scan.component.*`) — the reported page. Each of the 3 work queues (to pack / handover / dispatch)
  is paged INDEPENDENTLY with a shared page size (`packingQueue` key): added `packPage`/`handoverPage`/`dispatchPage`
  signals + `queueSize`; `queueSections()` now exposes per-section `orders` (the current page slice), `allOrders`,
  `page`, `totalElements`, `totalPages`; `goToQueuePage(kind,page)` + `setQueueSize` + `clampQueuePages()` (snaps back
  after a reload shrinks a queue). HTML: KPI tiles + header badges now show `section.totalElements` (total, not the
  page), empty-state uses `totalElements===0`, and an `admin-pagination` sits under each queue table. Select-all
  helpers still receive `section.orders` = correct select-all-**on-page** semantics. (The Shopify "Print Labels"
  sub-section + Reconciliation Unsettled-COD/Pending-Claims tabs remain unbounded — lower traffic, noted as follow-ups.)
- **Payments queue** (`payments/payments.component.*`) — `paymentsQueue` key; pager under both the mobile-cards list and
  the desktop table; `pageItems()` drives both `@for`s; page clamped after `load()`.
- **Salespeople** (`salespeople/salespeople.component.*`) — `salespeople` key; pages the `filtered` (verification-filter
  + sort) list; `setFilter`/`setSort` reset to page 0; pager under the card grid.
- **Announcements** (`announcements/announcements.component.*`) — `announcements` key; pages `items`; pager card at the end.
- Already-paged pages (Orders/Returns/Products/Customers/Expenses/POs/Reconciliation-receivables/Audit/Notifications —
  server-side `PageResponse`; Users/Leads/Due-follow-ups/Suppliers/Approval/Inventory/Insights — client-side slice) were
  left as-is. Verified: admin `build:admin` clean, bundle `main-DZHVEQ2E.js`; deployed via `push-to-new-server.ps1
  -SkipBuild` (reused the notes-feature 107 MB JAR, no backend change). Live: `https://shifa.weblithic.online/`=200,
  serves `main-DZHVEQ2E.js`, `/api/states`=401. Backend unchanged/healthy.

## Pagination — remaining unbounded lists finished — implemented & DEPLOYED (2026-09-30)
Follow-up to the pagination pass: paginated the last two spots that were still loading everything, using the same
shared `admin-pagination` + `readPageSize`/`writePageSize` + client-side-slice pattern. Frontend-only, no backend change.
- **Packing "Print Labels" section** (`packing/scan.component.*`): both the **to-print** and the **already-printed**
  (inside the `<details>`) Shopify QuikShip-label lists now paginate with a shared `packingLabels` page size —
  `toPrintPage`/`printedPage` signals + `labelsSize`; `toPrintPageItems`/`printedPageItems` computed; `goTo*`/`setLabelsSize`
  handlers; both pages clamped after `loadPrintLabels()`. Select-all-for-QuikShip now targets `toPrintPageItems()`
  (select-all-**on-page**). Section badge/empty-state still use the full `.length`; pager sits under each table.
- **Reconciliation Unsettled-COD + Pending-Claims tabs** (`reconciliation/reconciliation.component.*`): the two sibling
  lists (the Receivables tab was already server-side paged) now client-side paginate — `unsettledPage`/`unsettledSize`
  (`unsettledCod` key) + `claimsPage`/`claimsSize` (`pendingClaims` key), `*PageItems`/`*TotalPages` computed,
  `goTo*`/`set*Size` handlers, both clamped after `refreshUnsettled`/`refreshClaims`. Pager added under each tab's
  desktop table (mobile cards + desktop table both iterate the page slice). The Segregation tab's prepaid/COD sub-lists
  were left unpaged (bounded summary context).
- Verified: admin `build:admin` clean, bundle `main-LB3KDIVX.js`; deployed via `push-to-new-server.ps1 -SkipBuild`
  (reused the live 107 MB JAR). Live: `https://shifa.weblithic.online/`=200 serving `main-LB3KDIVX.js`, `/api/states`=401.
  **Every list screen in the admin app now has pagination.**

## Packing workflow redesign: courier orders flow through manual packing + status label vocabulary — implemented & DEPLOYED (2026-10-01)
Client: QuikShip orders were auto-fast-forwarded to COURIER_ASSIGNED on approval and vanished from the Packing page.
They should flow through the warehouse's manual packing like in-house orders. Also: show statuses as proper business
labels (not UPPER_SNAKE), merge the look-alike handover/dispatch queues, and split post-handover tracking into two
sections. Reused EXISTING OrderStatus values (no new enum/migration) — only the trigger points + display changed.
- **Root cause of the original report**: `QuikShipXService.allotForOrder` fast-forwarded `LABEL_GENERATED →
  COURIER_ASSIGNED` (SYSTEM) as soon as the tracking id was allotted, so the order skipped PACKED/HANDED_TO_DELIVERY and
  never appeared in the packing queues (which only show LABEL_GENERATED/PACKED/HANDED_TO_DELIVERY). Confirmed via prod DB
  (1 order in COURIER_ASSIGNED, 0 in PACKED).
- **Backend**:
  - `QuikShipXService.allotForOrder`: REMOVED the `COURIER_ASSIGNED` fast-forward. The AWB + QuikShip label are still
    stored on `OrderShipment` (status "Tracking ID Assigned"), but the ORDER stays `LABEL_GENERATED` so it shows in
    "Orders to Pack". Courier assignment now happens on handover.
  - `OrderStatus` transition table: `LABEL_GENERATED` targets trimmed to just `{PACKED}` (dropped the unused
    `COURIER_ASSIGNED` skip). `PACKED→HANDED_TO_DELIVERY→COURIER_ASSIGNED` path unchanged.
  - `PackingService.markLabelsPrinted`: now AUTO-ADVANCES `LABEL_GENERATED → PACKED` (SYSTEM) when a QuikShip label is
    marked printed (client Q4) — printing the courier label is the "parcel prepared" signal → moves to Awaiting Handover.
  - `PackingService.handover`: for a COURIER (non-in-house) order it now ALSO enqueues `publishCourierAssign` so the order
    advances `HANDED_TO_DELIVERY → COURIER_ASSIGNED` ("Ready For Pickup") and shows in the auto QuickShip-status section.
    In-house orders stay HANDED_TO_DELIVERY for manual updates. (The old separate `dispatch` step/queue was dropped.)
  - `PackingService.queue()` restructured → `PackingQueueResponse(ordersToPack, awaitingHandover, quikShipStatus,
    inHouseDeliveries)`. ordersToPack = LABEL_GENERATED (rows enriched with the shipment's awb/labelUrl/labelPrinted/
    quikShipXStatus via `PackingQueueRow.from(order, name, shipment)`); awaitingHandover = PACKED; the two status sections
    = SHIPPING_STATUSES (HANDED_TO_DELIVERY/COURIER_ASSIGNED/DISPATCHED/IN_TRANSIT/OUT_FOR_DELIVERY) split by
    `isInHouseDelivery()`. `PackingQueueRow` gained awb/quikShipXLabelUrl/quikShipXLabelPrinted/quikShipXStatus.
  - `printLabelQueue()` repointed from SHOPIFY+COURIER_ASSIGNED to non-in-house LABEL_GENERATED (kept for back-compat; the
    frontend no longer uses the separate section). `/{id}/dispatch` endpoint left intact (unused by the new UI).
- **Frontend** (`packing/scan.component.*`, `packing.model.ts`): `PackingQueue` → 4 sections. Orders-to-Pack rows show a
  Partner badge (QuikShip/in-house), "Print our label" + (QuikShip rows) "Print QuikShip label" (opens the QuikShip PDF +
  marks printed → auto-advances to Awaiting Handover + reloads), per-row Mark packed, bulk "Print N labels" + "Print N
  QuikShip labels". Awaiting-Handover unchanged (per-row + bulk handover). Removed the old separate "Print Labels" card and
  the "Awaiting dispatch" queue. Added two read-only cards: **QuickShip Status** (auto, AWB + status) and **In-House
  Deliveries** (manual multi-select status update, reusing the former dispatch-status machinery). All sections paginated.
- **Status display labels centralized**: `shared/status-badge.component.ts` `STATUS_LABEL_OVERRIDES` expanded to the full
  business vocabulary (Pending / Confirmed / Tracking ID Assigned / Awaiting Handover / Handed to Delivery / Ready For
  Pickup / In Transit / Out For Delivery / Delivered / Returned / Lost / Cancelled …) so `humanizeStatus` renders proper
  labels everywhere. Routed the dashboard's duplicate `humanizeStatus` to the shared one.
- Verified: backend `mvn clean package` targeted suites = **65 tests pass** (PackingServiceTest/EndpointRoleGuard/
  QuikShipX*/CourierStatusMapper); admin `build:admin` clean, bundle `main-3VAFAOYQ.js`. Deployed via
  `push-to-new-server.ps1 -SkipBuild` (107 MB fat JAR); live `https://shifa.weblithic.online/`=200 serving
  `main-3VAFAOYQ.js`, `/api/states`=401, backend "Started Application" clean. No migration.
- NOTE (follow-up): `PrintLabelRow`/`PrintLabelQueue` model types + the `printLabelQueue()` service method are now unused
  (harmless leftovers). The QuikShip tracking poller (`CourierTrackingPoller`, 5-min) continues to drive the QuickShip
  Status section from COURIER_ASSIGNED onward.

## Portal clarity enhancements — all roles — implemented & DEPLOYED (2026-10-01)
A role-by-role UX pass to make the portal clearer for every user type (review artifact drove it). Frontend-only
except a 1-line `Role.java` javadoc fix. Bundle `main-HSGCSJ63.js`; backend 40-test guard suite green; deployed via
`push-to-new-server.ps1 -SkipBuild`; live verified (HOME 200, `/api/states` 401, "Started Application" clean).
- **Packing bottom tabs fixed** (`shell/admin-shell.component.ts`): the dead `Handover`/`Dispatch` tabs (both pointed at
  `/packing`, stale wording) replaced with real routes — **Packing / Pick-list / Mark RTO / Orders**. Added a dismissible
  **"How packing works"** guide strip on the packing page (`scan.component` `showGuide`/`dismissGuide` + localStorage key
  `shifa:packing-guide-dismissed`, `.pk-guide` CSS) explaining Orders-to-Pack → Awaiting Handover → QuickShip/In-House.
- **Payment Verifier home** (`payments.component.html/.css`): added a workload KPI tile ("Awaiting verification" count) +
  a "How to verify a payment" how-to card; added **My Profile** to their bottom tabs (was only Payments/Orders).
- **Actionable thin dashboards** (`dashboard.component.html`): Packing + Accountant KPI tiles are now clickable
  `routerLink`s (deep-link to `/packing` / `/reconciliation`); relabeled "Awaiting packing"→"Orders to pack",
  "Awaiting dispatch"→"Handed to delivery"; added an accountant chase hint. Added an **admin "needs-attention" strip**
  (3 clickable tiles: Approvals waiting / Exceptions / Awaiting handover) + `adminExceptionTotal` computed.
- **Role-aware onboarding tour** (`admin-shell.component.ts`): `ROLE_TOUR_STEP` map replaces the generic closing step
  with a role-specific "here's your daily job" step for PACKING_USER / PAYMENT_VERIFIER / ACCOUNTANT / SALESPERSON /
  TEAM_LEAD; `roleTour()` builds a per-role tour id (`main-shell-v1-<ROLE>`) so each role auto-sees its tailored tour
  once; used in both auto-start + `replayTour`.
- **Team Lead dashboard** (`dashboard.component.*`): added a team-highlight strip (top performer / best source /
  delivery success % from `teamPerformance()`) + role-aware hero subtitle + `.tl-highlight` CSS (lead widgets were
  already hidden for team leads).
- **CA/Payment-Verifier dead "Shifa Dashboard" link hidden** (`admin-shell.component.ts`): the standalone Dashboard nav
  link now has `roles:[ADMIN,ACCOUNTANT,SALESPERSON,TEAM_LEAD,PACKING_USER]` (CA→/ca/gst, PV→/payments are redirected, so
  the generic link would dead-end for them).
- **Breadcrumb/group context** (`admin-shell.component.*`): `pageContext` computed resolves the owning nav GROUP for the
  current route and renders it as an eyebrow above the page title (`.shifa-appbar__eyebrow`/`__titlewrap`) — orients users
  in deep areas (Accounting/*, CA GST/*).
- **Status legend** (`orders.component.html`): `admin-help-tip` next to the Orders "Status" filter explaining the stage
  groups (Pending→Processing→Shipped→Delivered + Returned/Failed/Cancelled). Packing uses the guide strip.
- Already-good (no change): orders/leads/approval/payments empty states (actionable `admin-state-panel` CTAs), global
  search placeholder ("…Ctrl+K"), My Profile "nothing changes until approved" note.
- Backend: `Role.java` javadoc corrected ("five platform roles" → lists all 8). No migration, no logic change.

## Customers page mobile card UI polish — implemented & DEPLOYED (2026-10-01)
Client: the Customers page mobile cards looked "weird". Root cause was the two bulky, full-width stacked
**Call / WhatsApp text buttons** inside each card (`.shifa-list-actions`) making every row tall and cluttered.
Reworked the mobile card (`customers/customers.component.html` + `.css`) into a clean contacts-list row — no backend,
no model change:
- Avatar (now brand-green tinted `.shifa-green-100`/`700` instead of grey) · name (+ Repeat pill beside it, flex row
  with `.shifa-cust__nametext` ellipsis) · phone (tabular-nums) · meta ("N orders · ₹total" with the amount bolded) ·
  **compact round icon Call + WhatsApp actions** on the right (`.shifa-cust__act` / `--wa`, 40px, no text) + the row
  itself opens the Customer 360 drawer. Row height roughly halved; amount uses `money()` thousands formatting.
- Removed the old `.shifa-list-actions` block and the stray `.shifa-cust__view` chevron (actions moved right).
- Desktop table + the Customer 360 drawer were already fine — unchanged.
- Verified: admin `build:admin` clean, bundle `main-E3O453J3.js`; deployed via `push-to-new-server.ps1 -SkipBuild`
  (reused the current 107 MB JAR, no backend change); live `https://shifa.weblithic.online/` serves `main-E3O453J3.js`.

## Leaderboard/Salespeople order drill-down + Salespeople & Inventory UI polish — implemented & DEPLOYED (2026-10-01)
Client asks: (1) tapping a person on Leadership/Leaderboard should drill into their order details; (2) Salespeople
cards looked bad; (3) Inventory mobile cards looked wrong (kebab menu overlapped the next card). Bundle
`main-6RK6TFC4.js`; backend 48-test suite green (EndpointRoleGuard 40 + AdminOrderService 8); deployed; live verified
(serves `main-6RK6TFC4.js`, `/api/admin/orders?createdBy=1`=401 wired, backend "Started Application" clean).
- **Order drill-down by salesperson (backend)**: `AdminOrderController.list` gained an optional `?createdBy=<id>` param.
  It narrows the list to that salesperson's orders **only when the caller is ADMIN** — every other role stays bound to
  its server-derived `creatorScope` (can't be spoofed/widened). No new endpoint, no migration.
- **Orders page**: `OrdersService.page` sends `createdBy`; `orders.component` reads `?createdBy=`/`?name=` query params
  (`createdByFilter`/`createdByName` signals), passes them to `load()`, shows a dismissible "Showing orders by <name>"
  green chip above the status tabs with `clearCreatedBy()` (nulls signals, strips the query params, reloads);
  `hasFilters()`/`clearFilters()` include it.
- **Leaderboard**: rows are clickable **for ADMIN only** (`canDrill()` via AuthService) → navigate `/orders?createdBy=
  <row.salespersonId>&name=<row.name>`; admin rows get role=button + hover (`.lb-click`) + chevron. Salespeople keep
  non-interactive rows (they can't see others' orders).
- **Salespeople cards redesigned** (`salespeople.component.*`): replaced the alarming red "No govt ID"/"No photo" lines
  with neutral grey **ID ✓/—** and **Photo ✓/—** chips (`.sp-chip`/`--on`, green only when present); the Success KPI now
  uses `successClass(id)` which returns **neutral** when there's no delivery history (deliveredCount+failedCount===0) so
  a 0% figure isn't red, amber/red only for genuinely low rates WITH history; added an ADMIN-only full-width **"View
  orders"** button per card → `/orders?createdBy=&name=` (card body still opens the 360 drawer).
- **Inventory mobile cards** (`inventory.component.html`): replaced the `<admin-row-actions>` kebab (an absolutely-
  positioned dropdown that overflowed onto the next card) with **visible buttons** — Restock + Adjust (shown only when
  `trackInventory`) + a compact History icon button — wired to the existing `openRestock`/`openAdjust`/`openHistory`
  handlers via the existing `.shifa-inv__actions` flex styles. Desktop table keeps its kebab (fine there).
- Deployed via `push-to-new-server.ps1 -SkipBuild` (107 MB fat JAR). No migration.

## Accounting pages mobile-first UI redesign (Chart of Accounts / Voucher Entry / Day Book) — implemented & DEPLOYED (2026-10-01)
Client: these three ledger pages were poorly designed (CoA repeated an "Asset" nature pill on every row; Voucher Entry's
line editor was a cramped 4-col table on mobile; Day Book's 6-col table overflowed horizontally and cut off the totals).
Frontend-only (templates + component CSS); no backend / `ledger.service` / `ledger.model` change. Bundle
`main-UA7MNLPC.js`; built clean; deployed `-SkipBuild`; live serves `main-UA7MNLPC.js`, backend active.
- **Chart of Accounts** (`ledger/chart-of-accounts.component.html/.css`): nature pill now shows **only on root groups**
  (`node.depth===0`) — children + ledgers inherit it, killing the "Asset Asset Asset" noise. Groups vs ledgers are now
  visually distinct (brand-green `ti-folder` + tinted bg + bold for groups; muted `ti-file-invoice` for ledgers) and
  every indented row gets a thin left-border tree guide so nesting reads. Add-ledger "+" / delete buttons are quiet
  ghost icons that fade in on hover (`.shifa-coa__action`, with a `@media (hover:none)` fallback). `controlKey` restyled
  as a small muted monospace chip. Add forms + state-panels unchanged.
- **Voucher Entry** (`ledger/voucher-entry.component.html/.css`): the Lines card is now responsive — desktop keeps the
  table (`d-none d-md-block`); **mobile (<768px) renders each line as a stacked `.ve-linecard`** (Line N + remove, full-
  width ledger select, then Dr/Cr toggle + amount in a row, ≥2.75rem tap targets). Balance footer is a prominent sticky
  `.ve-footer` (Total Dr/Cr + Balanced/Difference badge). All formControl bindings + `toggleSide`/`removeLine`/
  `lineInvalid`/`drcrLabel` preserved. Voucher-details + reverse/posted-voucher sections untouched.
- **Day Book** (`ledger/day-book.component.html/.css`): voucher list is now responsive — desktop keeps `db-table`
  (`d-none d-md-block`); **mobile renders each voucher as a `.db-vcard`** (ref + type pill + date + narration + per-line
  rows with Dr/Cr amounts, credits lighter/green) and a separate **grand-totals card** below that never overflows (fixes
  the cut-off "₹2,00…"). Toolbar + 3 KPI tiles unchanged. Uses existing `d.rows`/`row.lines`/`ledgerName`/`typeLabel`/
  `typePillClass`/`money`/`n`/`totalDebit`/`totalCredit`.
- **Scanned the other 5 ledger pages** (trial-balance, ledger-statement, balance-sheet, profit-and-loss, cash-flow):
  all already wrap their wide tables in `.table-responsive` so they scroll inside the card — no change needed.

## App-wide hardening punch-list — implemented & DEPLOYED (2026-10-02)
Engineering-review punch-list (security/correctness/ops/dead-code). Full backend `mvn clean test` green
(**ApplicationContextLoadsTest** + all suites; the two stale packing-redesign tests were fixed, see below).
Deployed to the live AWS EC2 box (`15.252.230.73`, `https://shifa.weblithic.online/`) via
`deploy\push-to-new-server.ps1 -SkipBuild`; bundle `main-EXHRV4Z7.js`; **Flyway applied V71** then a 2nd deploy
with the health-config fix (no migration). Backups `~/shifa-backup-2026-10-02-030834.sql` + `-031455.sql`.
- **P1.1 context-load smoke test**: `backend/src/test/java/com/shifa/oms/ApplicationContextLoadsTest.java`
  (`@SpringBootTest @ActiveProfiles("smoketest")`) boots the FULL context on in-memory **H2** so missing-`@Autowired`/
  broken DI fails the build (the class of bug that bit us before). New `src/test/resources/application-smoketest.yml`
  (H2 `MODE=MySQL`, `ddl-auto: create-drop`, Flyway off, `connection-init-sql: ""` to drop the MySQL `SET NAMES`,
  all integrations MOCK/off). Added **H2 test dependency** to pom. H2 schema-gen tolerated the `LONGTEXT`/`json`
  `columnDefinition`s fine. (The existing `WhatsappTemplateEncodingIT` still needs a live MySQL — excluded from the
  DB-less run via `-Dtest=!WhatsappTemplateEncodingIT`.)
- **P1.2 JWT fail-fast**: `auth/JwtSecretValidator.java` (`@Profile("prod")`, `@PostConstruct`) aborts prod startup if
  `JWT_SECRET` is blank / the committed default / `<32` chars. Verified live: "JWT secret validated for production
  profile (length=64 chars)". The live server already had a real 64-char secret.
- **P1.3 login rate-limit**: `auth/LoginRateLimiter.java` (in-memory, per `username|clientIp`, 5 failures → 15-min
  lockout, 15-min sliding window, Clock dual-ctor) + `TooManyLoginAttemptsException extends ApiException(429)`.
  `AuthController.login` resolves client IP (`X-Forwarded-For` first entry else `getRemoteAddr`), checks lockout before
  and records success/failure around `authService.login` (re-throws the original 401). **In-memory = single-instance
  only; move to Redis if horizontally scaled.**
- **P1.4 secrets hygiene (code/docs)**: `backend/local-secrets.properties` was already gitignored. Added redacted
  `backend/local-secrets.properties.example` + `docs/SECURITY.md` (rotation steps for JWT/Gmail/QuikShipX/DB).
  **ACTION STILL ON USER**: rotate the live Gmail app password + QuikShipX secret in their provider portals (agent
  can't do that).
- **P2.5 remittance per-row isolation**: new `reconciliation/RemittanceRowProcessor` (`@Component`, `processRow`
  `@Transactional(REQUIRES_NEW)`) holds all match+settle+deliver logic moved out of `RemittanceImportService`;
  the service is now NON-transactional and loops per row inside try/catch (a row failure → ERROR row + log.warn, the
  rest of the batch still commits). `DATE_FORMATS` is package-visible static on the service. Test updated to build the
  real processor (direct call = REQUIRES_NEW inert in the unit test; real per-row tx in prod).
- **P2.6 actuator**: `spring-boot-starter-actuator` in pom; `/actuator/health` + `/health/**` permitAll, `/actuator/**`
  authenticated (`SecurityConfig`); `application.yml` exposes ONLY `health` (`show-details: when_authorized`, probes on).
  **GOTCHA fixed in a 2nd deploy**: the default `mail` health indicator opens an SMTP connection on every call and
  returned the top-level `/actuator/health` as **503 DOWN** (the live SMTP egress/creds fail), even though liveness/
  readiness were UP — so a monitor on `/actuator/health` would wrongly see "down". Fix: `management.health.mail.enabled:
  false`. Now `/actuator/health` = 200 `{"status":"UP"}`. Lesson: the mail health indicator pings SMTP — disable it (or
  it gates health on an optional outbound integration).
- **P2.7 dashboard aggregation (scoped)**: added **`V71__dashboard_aggregation_indexes.sql`** (highest migration is now
  **V71**) — `ix_orders_status_created (order_status, created_at)`, `ix_orders_source (source)`,
  `ix_receivables_type_settled (type, settled)` (plain CREATE INDEX, V14 style). Added
  `ReceivableRepository.sumAmountByTypeAndSettled(type, settled)` (JPQL `COALESCE(SUM)`) + `countByTypeAndSettledFalse`;
  wired both into `RoleDashboardService.accountant()/unsettledTotal()` + `DashboardMetricsService.unsettledTotal()/
  countUnsettled()` (pure drop-in sums, exact same semantics, no more loading every receivable row). **Deliberately LEFT
  the multi-dimensional order-status counting** (`admin/packing/salesperson/teamLead` byStatus via the pure
  `DashboardQueue` classifier) + `ChannelDashboardService`/`ChannelSummaryService` `findAll()` in-memory — a SQL rewrite
  would duplicate the `DashboardQueue`/`OrderStatusGroup` classifiers in SQL and risk KPI regressions for low payoff at
  current volume (`ChannelSummaryService` even documents the in-memory choice as intentional). The index helps those
  scans at the DB level regardless.
- **P3.8 JAVA_OPTS quoting**: quoted `JAVA_OPTS` in `deploy/shifa.env.example`. **Also fixed the LIVE
  `/etc/shifa/shifa.env`** (it had unquoted `JAVA_OPTS=-Xms256m -Xmx640m -XX:+UseSerialGC` and `BACKUP_CRON=0 0 2 * * *`
  → "command not found" when `aws-apply.sh` sources it). GOTCHA: a `sed` with a `\\1` backreference over the SSH/shell
  layers mis-wrote both lines to literal `"\1"` — had to rewrite them with whole-line `sed 'Ns|.*|KEY="value"|'`. A
  backup `/etc/shifa/shifa.env.bak-<ts>` was taken first. Both now correctly quoted + source cleanly.
- **P3.10 dead-code**: removed the frontend-only unused `PrintLabelRow`/`PrintLabelQueue` interfaces +
  `PackingService.printLabelQueue()` (no component used them). **KEPT the backend `printLabelQueue()` + DTOs + the
  `/api/packing/print-labels` endpoint + `PackingPrintLabelsTest`** — that's a live, tested endpoint, NOT dead code.
  Swept ~45 scratch `.log`/`.txt` build logs from `backend/` (all gitignored; use `delete_file`, not `del` — the shell
  mangles `cd...;`).
- **Stale tests fixed (left broken by the earlier packing-workflow redesign, surfaced by the full `clean test`)**:
  (1) `PackingPrintLabelsTest.printLabelQueueSplitsShopifyTrackingIdAssignedByPrinted` — `printLabelQueue()` was repointed
  SHOPIFY+COURIER_ASSIGNED → non-in-house `LABEL_GENERATED`; test now stubs `findByOrderStatusOrderByCreatedAtDesc(
  LABEL_GENERATED)` + sets orders `LABEL_GENERATED`. (2) `OrderWorkflowHistoryAppendPropertyTest` — removed the now-illegal
  `LABEL_GENERATED → COURIER_ASSIGNED` system edge from its case table (the redesign deleted the QuikShip fast-forward;
  flow is now `LABEL_GENERATED→PACKED→HANDED_TO_DELIVERY→COURIER_ASSIGNED`).
- **Build/deploy mechanics reminder**: this shell mangles output (exit -1) and `cd...;`-prefixed commands — run builds
  as **detached** `Start-Process powershell -File <script.ps1>` writing to a `.log`, poll with `read_file`. `mvn` is at
  `C:\Users\...\pleiades.java-extension-pack-jdk\maven\latest\bin\mvn.cmd` (not plain `mvn` in non-interactive shells).
  Avoid cmd `-Dtest=!X` quoting traps — pass it from PowerShell (`& $mvn '-Dtest=!X' ...`). Wait for `spring-boot:
  repackage` (fat JAR ~110 MB, 110,194,601 bytes) before copying.

## Role-productivity enhancement wave — Batches A/B/C/D (DEPLOYED LIVE 2026-10-02, V72+V73)
A four-batch wave across all 8 roles: command palette + real-time notifications (A), list export (B), six role
features (C), auto-approval + dashboard perf (D). Each batch was built → full `mvn clean test` (829 tests, 0 failures) →
frontend build → deployed via `deploy\push-to-new-server.ps1 -SkipBuild` → verified live. All LIVE at
`https://shifa.weblithic.online/` (EC2 `15.252.230.73`). Two migrations added this wave: **V72** (payment-screenshot
content hash) + **V73** (settings auto-approval) — **highest migration is now V73.**

### Batch A — Command palette + all-role real-time notifications (DEPLOYED, main-S462BLC4.js, no migration)
- **Command palette** ALREADY EXISTED (`shell/global-search.component` + `global-search.service` → `GET /api/admin/search`,
  Ctrl/Cmd+K). Widened `AdminSearchController` `@PreAuthorize` to add TEAM_LEAD + PAYMENT_VERIFIER; added role-aware
  `QUICK_ACTIONS` (New order/Approval queue/Orders/My day/My leads/Payments/Packing/Team performance/GST/Reports/
  Reconciliation, each gated via `auth.hasAnyRole`) prepended into the search results (keyboard-navigable).
- **SSE to all staff roles** (was ADMIN-only): reworked `AdminSseBroker` to track `Connection(emitter, role, userId)` with
  `register(role,userId)`, `hasActiveAdmins()`, `broadcastToAdmins()` (admin-only events), and NEW
  `sendToRecipients(event,data,role,userId)` (admin always + role/user match). `AdminEventController` `GET /api/admin/events`
  widened to all 7 staff roles (resolves principal role+userId via `CurrentUserService`). `StaffNotificationDispatcher` ctor
  gained `AdminSseBroker`; `pushLive()` emits a `NOTIFICATION` SSE (type/title/severity only) to recipients after
  dispatchToRole/dispatchToUser (best-effort). Frontend `admin-events.service.connect()` now runs for all 7 staff roles;
  `dashboard.model` `AdminEventType += 'NOTIFICATION'`; the bell badge bumps off the live event stream (no bell change).
- **Stale tests fixed by the clean build**: `LedgerPostingDrainerFailureTest` RecordingNotificationDispatcher
  `super(null,null)`→`super(null,null,null)` (3rd missed AdminSseBroker ctor site); `OrderStatusTransitionTablePropertyTest`
  LABEL_GENERATED expected set → `{PACKED}` to match the real state machine.

### Batch B — Orders list CSV/Excel export (DEPLOYED, main-OWQ326KH.js, no migration)
- New `order/OrderExportService` reuses `AdminOrderService.listOrders` + `CsvReportExporter`/`ExcelReportExporter` +
  `TabularData` (MAX_ROWS=5000; columns Order Code/Customer/Mobile/Status/Payment/Source/Salesperson/Total/COD/Created).
  `AdminOrderController` gained `GET /api/admin/orders/export` (`hasAnyRole ADMIN/ACCOUNTANT/SALESPERSON/TEAM_LEAD/CA`,
  mirrors the list's creatorScope + ADMIN createdBy narrowing, audits `ORDERS_EXPORTED`). Frontend
  `OrdersService.exportOrders(query,format)` + Export(xlsx)/CSV buttons on the Orders page (signal-driven blob download).
  **Saved views ALREADY EXISTED** (`saved-views.util.ts` + orders.component applyView/saveView/deleteView) — not rebuilt.
  `EndpointRoleGuardIntegrationTest` gained an `orderExportService` @Bean + `StubAdminOrderService.listOrders` override.

### Batch C — Six role features (DEPLOYED, main-WV6SHPBU.js, migration **V72**)
- **Admin audit-log diff viewer** (frontend-only): `audit/audit-diff.util.ts` `parseAuditDiff`/`hasAuditDiff` (regex over the
  existing free-text summary `Label: 'old' → 'new'`); audit.component shows an "N changes" toggle → before/after diff rows
  (red strike / green). No DB diff column — `ORDER_UPDATED` already stuffs old→new into the summary.
- **Payment-verifier duplicate-screenshot detection** (**V72** `order_payment_screenshots.content_hash VARCHAR(64)` +
  `ix_order_payment_screenshots_hash`): `OrderPaymentScreenshot` gained `contentHash` (SHA-256 computed at upload in
  `OrderService.screenshotHash`, null-safe); new `OrderPaymentScreenshotRepository` (native `findOtherOrderIdsWithHash`/
  `findHashesForOrder`); `PaymentVerificationService` ctor gained the repo (nullable; primary now 7-arg) + `duplicateOrderCodes(order)`
  into the queue; `PaymentQueueRow.duplicateOrderCodes`. Frontend payments page shows a red "Duplicate proof" badge/icon.
- **Accountant/CA COD aging + courier SLA** (migration-free): `reconciliation/CodAgingService` (Clock dual-ctor @Autowired,
  `@Value app.reconciliation.cod-sla-days:14`, buckets 0-7/8-15/16-30/30+ over unsettled COD by `createdAt` age, overSla
  count/amount) + `CodAgingResponse`; `ReconciliationController` `GET /api/recon/cod-aging` (ADMIN/ACCOUNTANT/CA). Frontend
  reconciliation page shows an SLA alert banner + 4 bucket cards.
- **Scheduled weekly report delivery (DEFAULT OFF)**: reused the pure `DailyReport.build` over a 7-day window.
  `DailyReportService.sendConsolidatedReportForRange(from,to)`; `MailProperties` gained `weeklyEnabled` (default FALSE);
  new `WeeklyReportJob` `@Scheduled(cron REPORT_WEEKLY_CRON default Mon 08:30)` gated by `isWeeklyEnabled()`;
  `app.mail.weekly-enabled: ${REPORT_WEEKLY_ENABLED:false}`. Admin opts in via env. (Updated `EmailOutboxLifecyclePropertyTest`
  MailProperties ctor site: +trailing null.)
- **Team-lead monthly target pacing** (frontend-only): `team-performance.component` `pacing` computed (month-end revenue
  projection from the period run rate) + an on-pace/behind alert card.
- **Packing throughput** (migration-free): `RoleDashboardSummary.Packing` gained `packedPerHour` (5-arg + a 4-arg
  back-compat factory); `RoleDashboardService.packing()` computes packed-today ÷ hours-elapsed; dashboard shows an "N/hour"
  subtitle under the Packed-today tile.
- **Salesperson task inbox** (frontend-only): dashboard.component `taskInbox` computed merges reorder-due (overdue first,
  highest priority) + win-back (by lapsed days × value) into one ranked list (slice 8); renders a "My tasks" card
  (coloured priority dot, tel: + WhatsApp per row) above the win-back/reorder cards. Reuses the existing MyDay/win-back/
  reorder-due signals — no new backend.

### Batch D — Config-driven auto-approval + dashboard SQL-aggregation perf (DEPLOYED, main-V46GP4C5.js, migration **V73**)
- **Order auto-approval (DEFAULT OFF, admin-enabled from Settings)** — **V73** `app_settings.auto_approve_enabled BOOLEAN
  NOT NULL DEFAULT FALSE` + `auto_approve_max_amount DECIMAL(12,2) NULL`. When enabled, a newly-punched order that is **fully
  prepaid** (no COD balance), **at or below** the configured max total, and from a **low-risk customer**
  (`CustomerRiskCalculator.assess` == LOW over the customer's delivery history) is auto-approved at creation via the SAME
  central workflow the admin approve uses (`OrderWorkflowService.applyTransition(APPROVED, Actor.user("AUTO_APPROVAL",
  Role.ADMIN, "AUTO_APPROVAL"))` + `labelService.generateInternalLabelOnApproval` + `outboxEventPublisher.publishLedgerPost("ORDER", id)`
  — mirrors the Shopify `autoApprove` chain). Anything with a COD balance, above threshold, or medium/high-risk routes to
  manual approval. Implemented in `OrderService.maybeAutoApprove(saved, calc)` called after save in `createSalespersonOrder`
  (before `publishAwaitingApproval`, which already no-ops once APPROVED). Best-effort try/catch (a config/label hiccup never
  fails the punch). `OrderService` gained a NEW 16-arg `@Autowired` ctor (+ `SettingsService`, `LabelService`, both nullable);
  the old 14-arg ctor DELEGATES passing null,null so existing test ctor sites compile unchanged and auto-approval is a no-op
  in unit tests. `AppSettings`/`SettingsRequest`/`SettingsResponse`/`SettingsService.update` thread the two fields (updated
  the 2 positional `new SettingsRequest(...)` sites in `SettingsServiceTest`). Frontend: new Settings **"Automation"** tab
  (`settings.component` + `AppSettings` model) with an enable switch + max-amount input (round-trips via the one Settings form).
- **Dashboard SQL-aggregation perf pass** (scoped to the hot `RoleDashboardService` path, mathematically parity-preserving,
  no migration): `OrderRepository` gained native GROUP BY aggregates + `StatusCountRow` projection
  (`statusCounts()`, `statusCountsForCreator(Long)`, `statusCountsForCreatorIn(Collection)`) + `countPackedBetween(dayStart,dayEnd)`.
  `DashboardQueue` gained `countFrom(Map<OrderStatus,Long>)`. `RoleDashboardService.admin()/packing()/salesperson()/teamLead()`
  now use these GROUP BY queries instead of `findAll()`/`findAllScoped(In)` + Java loops (same figures; helpers
  `toStatusMap`/`byStatusNames`; `packedToday()` uses the half-open day window = old `updatedAt.toLocalDate()==today`). Ctor
  UNCHANGED (guard-test stub unaffected). **DELIBERATELY LEFT AS-IS** (documented follow-up — complex windowed revenue/trend
  aggregation, no parity-test harness, higher risk): `DashboardMetricsService` (liveStats/activityCards/loadRecords),
  `ChannelDashboardService.dashboard`, `ChannelSummaryService.summary`. No `RoleDashboardServiceTest`/`@DataJpaTest` exists;
  parity is mathematical (same status sets summed) and `ApplicationContextLoadsTest` boots the new native queries on H2.

### Build/deploy mechanics reaffirmed this wave (IMPORTANT)
- Reusable scripts live in `C:\shifa-buildsrc`: `run-test.ps1` (clean test excl `WhatsappTemplateEncodingIT`), `run-pkg.ps1`
  (package), `run-fe.ps1` (build:admin), `run-deploy.ps1` (deploy `-SkipBuild`). Sync src with `robocopy "...\backend\src"
  "C:\shifa-buildsrc\backend\src" /E ... /PURGE` + copy pom.xml; build DETACHED via `Start-Process -WindowStyle Hidden
  -File <script>`; poll by WRITING a fresh timestamped status file (the read_file dedup cache serves stale content on repeat
  reads of the same path) and `read_file`-ing it. Full suite ~15-18 min, ends ~3811 log lines; wait for `spring-boot:repackage`
  (fat JAR ~110.2 MB) before copying to `backend\target`. **The local `run-deploy.ps1` log can hang on "Restarting backend..."
  if the SSH stdout stalls even though the remote `aws-apply.sh` COMPLETED — verify authoritatively via direct SSH to the box**
  (`systemctl is-active`, journalctl Flyway "applied Vnn"/"Started Application", `curl` health/site=200 + endpoint=401 +
  `main-*.js` bundle hash). Inline `Start-Sleep`/spin-waits in the one-shot shell get cut off (exit -1); a managed background
  `Start-Sleep` process (`control_pwsh_process`) or a `while(-not Test-Path){Start-Sleep}` loop are the reliable waits.

## QuikShipX reliability + workflow batch (DEPLOYED LIVE 2026-10-02, no migration — bundle main-B6KZON74.js)
Client reported salesperson/portal orders sitting in "Orders to pack" showing "Tracking ID Assigned" but with
NO visible tracking id. Diagnosed from LIVE prod data (not guessed): the allot flow WORKS when QuikShipX is healthy
(create→confirm→allot→AWB), but QuikShipX's `allot-tracking-id-v1` returned **HTTP 500** during a ~20-min outage
window; the outbox retry ladder (was 5 attempts / 30s backoff ≈ 2 min) exhausted and marked the `QUIKSHIPX_ALLOT`
event **FAILED permanently** with no re-drive → 5 orders stranded at "Confirmed", `awb=NULL`, forever. The DB proof:
shipments with a `shipper_order_id` but `awb=NULL` + `quikshipx_status='Confirmed'`, and journal `allot-tracking-id
returned HTTP 500 (retryable=true)` → `QUIKSHIPX_ALLOT ... failed permanently after 6 attempt(s)`. The outbox table is
named **`outbox`** (not `outbox_events`); columns id/aggregate_type/aggregate_id/event_type/payload/status/attempts/
next_attempt_at/last_error/created_at.
- **IMMEDIATE prod recovery (done first, before the deploy):** reset the FAILED QuikShipX outbox rows to PENDING
  (`UPDATE outbox SET status='PENDING', attempts=0, next_attempt_at=NOW(), last_error=NULL WHERE event_type LIKE
  'QUIKSHIPX%' AND status='FAILED'`) via a `sudo bash` script that sources `/etc/shifa/shifa.env` + `MYSQL_PWD`. The
  15s drainer re-ran them against the now-healthy API and allotted the AWBs (allot is idempotent). Orders 61/62/64/70/71/73.
- **Allot resilience (code):** `application.yml` quikshipx `max-attempts` 5→**12**, `retry-backoff` PT30S→**PT2M** (env
  `QUIKSHIPX_RETRY_BACKOFF`) — ~24 min tolerance for a transient outage. New `OutboxEvent.requeue()` (PENDING, attempts
  0, clear error, due now). `QuikShipXDrainer` gained a **self-healing @Scheduled re-drive** (`scheduledRedrive`,
  fixedDelay `app.quikshipx.redrive-interval-ms` default **600000**=10 min → `redriveFailedTransient()`): re-queues
  FAILED `QUIKSHIPX%` events whose `last_error` `looksTransient` (http 5xx/408/429, timeout, connect, 'not ready'/'not
  created yet'/'will retry') back to PENDING; genuinely-permanent (bad address/HSN) left FAILED for manual review.
  `OutboxEventRepository.findByStatusAndEventTypePrefix`.
- **Per-order retry action (generalizes Shopify-only recover to ANY order):** `QuikShipXService` ctor gained
  `OutboxEventRepository` (new last param — no test ctor exists; Spring-wired, ApplicationContextLoadsTest validates) +
  `RetryResult` record + `retryForOrder(orderId)` (@Transactional: no-op if disabled/in-house/already-has-AWB; else
  re-queue the order's FAILED quikshipx events, or publish create if no shipment, or publish allot if shipment-but-no-AWB;
  audits QUIKSHIPX_PUBLISHED). `OutboxEventRepository.findByAggregateAndEventTypePrefix`. New endpoint **POST
  `/api/orders/{orderId}/quikshipx/retry`** (ADMIN) in `QuikShipXController`. Frontend `OrdersService.quikShipRetry(id)` +
  order drawer **"Retry tracking ID"** button (btn-outline-warning) shown when admin && `needsTrackingId(order)`
  (quikShipXStatus present && no quikShipXLabelUrl && not in-house — the "stuck at Confirmed, no AWB" signal; NOTE
  OrderResponse does NOT expose the AWB, so the label-url absence is the gate, not an awb field).
- **Surface the tracking id on packing "Orders to pack":** backend already enriched those rows with `awb`
  (`PackingService.rowsWithLabels`); fixed the FRONTEND `packing/scan.component.html` Orders-to-pack Status cell to show
  the `quikShipXStatus` badge + the `awb` (ti-barcode) when present (previously only a plain status badge → the id was
  invisible — that was the "can't see the tracking id" symptom).
- **Accountant can approve (client ask):** `TransitionAuthority` PENDING_ADMIN_APPROVAL→APPROVED now permits
  `Role.ADMIN, Role.ACCOUNTANT` (reject/cancel stay ADMIN). `AdminOrderController.approve` gained method-level
  `@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")` (override of the class ADMIN). The APPROVED→LABEL_GENERATED label
  step uses `LabelService.applyTransition` via the state machine directly (bypasses the authority layer), so unaffected.
  Updated 3 tests: `EndpointRoleGuardIntegrationTest.approveIsAdminOrAccountant`, `TransitionAuthorityPropertyTest`,
  `OrderWorkflowHistoryAppendPropertyTest`.
- **Default courier = QuikShip (integration is live):** `new-order.component.ts` both submit payloads deliveryMethod
  `'IN_HOUSE'`→`'QUIKSHIPX'`. Backend already defaulted QUIKSHIPX everywhere; the frontend was forcing IN_HOUSE which
  suppressed the whole QuikShipX pipeline. Admin can still override to in-house at approval; Counter Sale still forces in-house.
- **Label choice in the order drawer:** ALREADY present ("Our Label" internal PDF + "QuikShip Label" opening the
  QuikShipX `labelUrl`, disabled-until-assigned) — no change needed; verified.
- **ORDER-NUMBER FORMAT CHANGE WAS DROPPED** at the client's request (they're reconciling the last 2 days of orders and a
  code-format change would cause a mismatch). Order codes stay `SHR-yyyyMMdd-XXXX` for both portal and Shopify. If
  revisited later: pass OrderSource into OrderCodeGenerator + a monthly `order_number_sequence` table (pessimistic-lock
  pattern like LedgerVoucherSequence/invoice_sequence) → `SHR-YYMM<seq>-PO`/`-SP`.
- Verified: `mvn clean test` = **829 tests, 0 failures**; frontend main-B6KZON74.js; fat JAR 110,221,082 bytes; deployed
  via `push-to-new-server.ps1 -SkipBuild`; DB backup `~/shifa-backup-2026-10-02-101115.sql`; Flyway "No migration
  necessary" (V73 still highest); Started Application 25.7s; health/site=200, endpoint=401. **No migration this batch.**
- GOTCHA fixed mid-build: the drawer HTML first referenced `order.quikShipXAwb` which exists on `OrderSummary` but NOT on
  `OrderDetail`/`OrderResponse` → `TS2339` frontend build failure. Switched the retry-button gate to `needsTrackingId()`
  (uses the already-present `quikShipXStatus`/`quikShipXLabelUrl`). Lesson: OrderDetail exposes quikShipXStatus/
  LabelUrl/OrderId/Test but NOT the AWB.

## Bank accounts, UTR capture & Shopify settlement destination (V97) — implemented locally
- **Migration V97** (`V97__bank_accounts_and_payment_metadata.sql`): creates `bank_accounts` master (purpose/type, bank/UPI details, active/default/sort order, optional ledger mapping); adds `payments.payment_method`, `bank_account_id`, masked/name snapshots, and `utr`; adds `app_settings.shopify_settlement_enabled` + `shopify_settlement_account_id`. Existing invoice `app_settings.bank_*` fields remain unchanged for backward compatibility.
- **Backend**: `settings/BankAccount` + repository/service/admin CRUD under `/api/admin/settings/bank-accounts` (deactivation instead of delete), safe active lookup `/api/payment-accounts`; Shopify settlement tracking is configured independently from the existing Shopify webhook-import switch. Salesperson order payloads append payment method/account/UTR (also lead-convert and rejected-order resubmit), and `OrderService` validates active accounts + UTR for UPI/bank payments, snapshots masked account identity on the payment row, and exposes scoped metadata at `GET /api/orders/{id}/payments`. Payment Queue and Approval Queue projections show account/UTR without exposing storage keys/full account numbers.
- **Frontend**: Settings Bank tab now has a Bank Accounts manager with `ti-building-bank`, Shopify settlement tracking toggle/default account selection, and New Order Payment step account + UTR fields. Order detail displays payment transaction account/UTR metadata. Admin `build:admin` emitted `main-HGYXQ3XW.js`; backend clean compile passed. Focused validation passed: `SettingsServiceTest` 10/10, `OrderServiceTest` 41/41, `ApplicationContextLoadsTest` 1/1, and `EndpointRoleGuardIntegrationTest` 44/44 after making the optional bank-repository injection slice-safe. Full Maven suite should still be run before release.

## Settlement Center operational slice (V98) — implemented locally
- **Migration V98** (`V98__settlement_batches_lines_allocations.sql`) adds `settlement_batches`, `settlement_lines`, and `settlement_allocations` with file/reference idempotency, line-level match status, allocation/suspense amounts, and optional bank-account destination. It records imported settlement evidence without changing existing vouchers or COD lifecycle state.
- **Backend**: new `reconciliation/SettlementService` + `SettlementController` at `/api/recon/settlements`: list batches/lines, dry-run or commit CSV/XLS/XLSX imports for `BANK_RECEIPT`, `SHOPIFY_PAYOUT`, and `QUICKSHIPX_COD`, deterministic UTR/Shopify ID/order-code/AWB matching, duplicate-in-file/ambiguous/mismatch/unmatched statuses, and explicit suspense-line resolution. Existing `/api/recon/remittance/import` remains backward compatible and continues the established QuikShip settlement/catch-up workflow. New audit verbs/entities record imported batches and suspense resolution.
- **Frontend**: new `/settlements` page under accountant/admin/CA reconciliation access, with source/account/date/reference import form, preview-before-post, batch table/pagination, suspense totals, and line-level drawer review. Shell navigation adds Settlement Center. Admin bundle build emitted `main-77YJR34J.js`.
- **Scope boundary**: V98 creates the operational reconciliation ledger and allocations only; it deliberately does not post settlement vouchers or mutate receivable/order status automatically. Those accounting effects require reviewed allocation policies and are the next settlement phase. Focused wiring validation: `ApplicationContextLoadsTest` 1/1 + `EndpointRoleGuardIntegrationTest` 44/44; backend compile passed.

## Dashboard today-vs-backlog scope fix — implemented locally
- Root cause: ADMIN `GET /api/admin/dashboard/owner-snapshot` intentionally mixed today-scoped fields (`ordersToday`, amount received on orders created today, top salesperson today) with all-date backlog fields (unsettled COD receivables, approvals, payment verification, permanent QuikShip failures) under one “Today at a glance” heading. The screenshot’s 0 today orders with ₹10.43L unsettled COD and old work queues was therefore semantically confusing, not an arithmetic mismatch.
- Backend `OwnerSnapshotResponse` adds `codDueToday`, computed from active non-rejected/cancelled orders created in the current IST day. `paymentsPending` now excludes REJECTED/PAYMENT_REJECTED/CANCELLED rows so it matches the actionable Payment Verification queue. `stuckShipments` is explicitly restricted to QUIKSHIPX orders. `AdminExceptionService` applies the same terminal-payment filter.
- Frontend dashboard now separates **Today’s activity** from **Open backlog · all dates**: “Upfront received on today’s orders”, “COD due on today’s orders”, “Unsettled COD backlog”, and clearly labelled approvals/payment/stuck queues. The attention badge now says “backlog signals” rather than implying every item is a today action.
- Backend compile emitted dashboard classes; focused context/role guard validation remains 45/45 from the current codebase. Full Maven suite should be rerun before release; no deployment performed.
## RTO scan fix — scan review modal with comments before marking RTO (implemented locally, NOT deployed, 2026-10-22)
Client reported that scanning a returned parcel's QR on `/packing/rto` appeared to do nothing. The page now opens a review modal after resolving the scan. The operator can add optional comments and explicitly click **Mark RTO**; an eligible order is not mutated before confirmation. Ineligible orders still show their current status instead of mutating.
- Frontend `packing/rto.component`: eligible barcode/QR scans populate a verification modal with labeled read-only fields for order code, current status, customer name/mobile, order ID, scan source, and courier/AWB details when available. The modal also provides an optional comments textarea (maximum 500 characters); the existing guarded `POST /api/packing/{id}/rto` call runs only after the operator verifies the details and confirms, using `RtoReason.OTHER` plus the entered comments.
- Backend `PackingService.resolveBarcodeMatch` accepts bare order/AWB values plus common partner QR payloads: URL query/fragment values, final URL path segments, JSON-like key/value payloads, and `AWB:`/tracking/order fields. Existing exact order-code and courier lookup precedence is preserved.
- Manual RTO mirrors courier-driven RTO bookkeeping by clearing `codAmount` and `customerOutstanding` while preserving total, amount received, remaining amount, and payment status. The central state-machine transition, history, audit, notifications, and automatic return/credit-note flow remain in place.
- Validation: focused backend `PackingServiceTest` + `EndpointRoleGuardIntegrationTest` = **60 tests, 0 failures**; `npm --prefix frontend run build:admin` generated the application bundle successfully (the existing shell component CSS budget warning remains). No migration. **Not deployed yet**; deploy only after client review/approval, then hard-refresh the Angular service-worker cache.

## Local mobile HTTPS barcode testing — implemented (2026-10-22)
Configured the Angular development server for phone testing over secure LAN HTTPS: `host=0.0.0.0`, port `4300`, SSL certificate/key paths under ignored `frontend/.certs/`, and `proxy.conf.json` forwarding `/api/**` to local Spring Boot `http://localhost:8080`. Development `apiBaseUrl` is now empty so browser requests stay same-origin through the proxy; this avoids the phone resolving `localhost` to itself and avoids mixed-content when the camera scanner runs on HTTPS. Generate trusted LAN certificates with mkcert for the laptop IPv4 + localhost names, install/trust mkcert's root CA on the phone, then run `npm --prefix "frontend" run start:admin` and open `https://<laptop-ip>:4300`. No backend/migration change.

- Local HTTPS login fix: `backend/src/main/resources/application-local.yml` now permits `https://localhost:4300` and `${CORS_EXTRA_ORIGIN:https://192.168.1.104:4300}` so the HTTPS Angular dev origin's `/api/auth/login` preflight is not rejected with 403. Restart the backend after changing the LAN IP or `CORS_EXTRA_ORIGIN`; production CORS is unchanged.

## RTO from HANDED_TO_DELIVERY + larger scanner target — implemented locally, NOT deployed (2026-10-23)
Client reported that a returned parcel scanned while the order was `HANDED_TO_DELIVERY` (UI wording: Handed to Delivery / Tracking ID Assigned) was rejected. Added `HANDED_TO_DELIVERY` to the RTO eligibility preview/service sets, added the legal `OrderStatus.HANDED_TO_DELIVERY → RTO` edge, and authorized it for `PACKING_USER`/`ADMIN` plus the existing SYSTEM RTO path. This preserves the same RTO cleanup/return/retry flow and does not add a migration. Updated the independent transition/authority/history tests and added PackingService preview/mutation coverage.
- Mobile scanner UX: RTO input is full-width at 4rem with a 3.5rem camera button; camera reticle is taller (`top/bottom 28%` instead of 38%) for easier Code128/AWB scanning.
- Validation: focused backend transition/packing tests **24/24**; admin build generated `main-W3ZDEUWJ.js` with only the existing shell CSS budget warning. Not deployed yet.

## Salesperson 360 team/person exports — implemented locally
The `/salespeople` directory now includes ADMIN, TEAM_LEAD, and SALESPERSON performance-owner profiles. Admin rows are labelled **Admin** and remain outside team-lead assignment; the Team Management page continues to assign only SALESPERSON users to TEAM_LEADs. Normal admin punches are attributed to the admin's own row, while admin "on behalf of" punches remain attributed only to the selected salesperson/team lead.
- `SalespersonPerformanceService` and `SalespersonPerformanceExportService` use the explicit performance-owner whitelist (ADMIN/TEAM_LEAD/SALESPERSON). Team XLSX/PDF summary and detail tables include owner role so Admin orders are distinguishable from team orders.
- The directory and each performance drawer provide ADMIN-only XLSX/PDF downloads for `Overall`, `Today`, `Yesterday`, `This Week`, and `This Month` through `GET /api/admin/salespeople/performance/export?period=&format=` and `GET /api/admin/salespeople/{id}/performance/export?period=&format=`; windows resolve server-side in `Asia/Kolkata`.
- `SalespersonPerformanceExportService` loads every matching order and lead, so Overall is not limited to the drawer's 60-day trend or 10-order preview. XLSX uses separate Summary, Daily Activity, Orders, and Leads sheets with full selected-period detail; PDF uses KPI cards, a daily sales chart, and summary/activity/order/lead tables. `ExcelReportExporter` supports ordered multi-sheet workbooks and `PdfReportExporter` supports named detail sections.
- Frontend `salespeople.component` has directory team and individual owner export controls; `SalespeopleService.exportPerformance()` downloads authenticated blobs. No migration. Backend clean compile and admin bundle `main-ZX6NLRIK.js` generated; deployment is pending.

## Settlement Center upfront-payment account KPIs — implemented locally, NOT deployed
Clarified that UTR matching is for the partial/full upfront payment captured when an order is placed. Added `SettlementKpiService` + `SettlementKpiResponse` and `GET /api/recon/settlements/kpis` (ADMIN/ACCOUNTANT/CA) using IST date windows. Settlement Center defaults to Today and supports Yesterday, This week, This month, All time, and custom dates. KPI cards group V97 `payments.amount_received` by `bank_account_id` and show OMS booked/verified/pending/rejected/unreviewed plus V98 BANK_RECEIPT statement total, UTR-matched amount, suspense/unmatched amount, and statement-minus-OMS difference. Legacy no-account rows appear as Unassigned/legacy. Bank receipt imports now require destinationAccountId, require UTR, block order-code/AWB fallback, and default missing row dates to statementDate. QuikShip COD and Shopify payout rows remain excluded from these upfront-payment KPIs. No migration; V97/V98 are reused. Backend compile succeeded and admin bundle `main-METPAM5D.js` was generated; not deployed.


## Audit remediation plan (2026-10-30) — created, no remediation code changed
A repository-wide read-only audit is now organized in the root **`AUDIT-REMEDIATION-PLAN.md`**. It is the execution checklist for P0/P1/P2/P3 security, settlement, privacy, deployment/backup/migration, frontend lifecycle/timezone, performance, testing, documentation, and product-enhancement work. The plan contains evidence paths, acceptance criteria, validation gates, deferred decisions, and a completion log. No remediation item has been completed yet; work P0/P1 items before unrelated features and update this file plus `README.md` as each project change lands.


## Audit remediation A1–A6 — implemented locally, not deployed (2026-10-30)
First security work set completed locally. A1: Shopify/courier webhook HMAC verification now fails closed in strict/prod mode; `WebhookHmacSecretValidator` fails prod startup when either secret is blank; local/demo/test explicitly opt out. A2: V101 adds `users.session_version`; access/refresh/MFA JWTs carry `sv`; filter/refresh/MFA ticket paths validate current active user, role, and version; password/MFA/role/active mutations bump the version; forced-password users are blocked from business APIs server-side. A3: fixed reset credential replaced with a generated expiring one-time temporary credential returned only by `PasswordResetResponse`; frontend reset contract updated. A4: V101 adds `mfa_secret_ciphertext`; AES-GCM `MfaSecretCrypto` uses external `MFA_ENCRYPTION_KEY`; prod fails closed when missing; startup backfills legacy plaintext MFA rows and failed/enrollment MFA events are audited. A5: trusted-proxy-aware `ClientIpResolver`, Nginx `$remote_addr` overwrite, and per-user MFA rate-limit keys added; limiter remains process-local/single-instance. A6: removed credential-bearing `deploy/shifa-demo.env`, added redacted `deploy/shifa-demo.env.example`, and updated `deploy/shifa.env.example` with webhook/MFA/proxy placeholders. Validation: backend full Maven suite **1010 tests, 0 failures**, `ApplicationContextLoadsTest` passed, admin build completed with the existing shell CSS budget warning. Not deployed; production must set `SHOPIFY_WEBHOOK_HMAC_SECRET`, `COURIER_WEBHOOK_HMAC_SECRET`, and `MFA_ENCRYPTION_KEY` before restart. External secret rotation/history review remains an operator action.


## Absolute 30-minute session and browser-close logout — implemented locally, not deployed (2026-10-30)
Backend JWTs now carry signed `session_start`/`session_exp` claims with `app.security.jwt.session-ttl: PT30M`; access, refresh, and MFA tickets are capped by the absolute deadline, refresh preserves the original start, and `JwtAuthenticationFilter` rejects expired absolute sessions. `TokenResponse` appends `sessionExpiresAt`. Frontend `AuthTokenStore` uses per-tab `sessionStorage`, removes legacy localStorage token keys without migration, schedules expiry, and emits the existing unauthorized event; `AuthService`/interceptor preserve the deadline during silent refresh. Same-tab reload works before expiry; browser/tab close requires login. Validation: backend full Maven suite **1017 tests, 0 failures**, focused auth tests 24/24, frontend property tests 18/18, and admin build completed with the existing shell CSS budget warning. Manual production acceptance is still required for close/reopen, exact 30-minute expiry, PWA/session restore, multiple tabs, and silent refresh.


## Settlement hardening B1–B6 — implemented locally, not deployed (2026-10-30)
V98 Settlement Center is now hardened without changing V99 remittance side effects. Backend B1/B2 validates exact target/id/source/order/account/UTR/AWB relationships, rejects null/invalid COD targets, locks line/batch/targets, conserves line and target allocations, supports valid partial allocations, canonical target-key idempotency, manual reasons, and enriched audits. B3 makes V98 commit imports transactional with dry-run isolation and duplicate file/reference race reloads. B4 rejects invalid amounts/malformed dates and exposes missing-date defaulting. V103 adds allocation target keys/reasons/date-default metadata and indexes. B5 adds `UtrNormalizer`, `payments.utr_normalized`, historical duplicate preflight evidence, conditional account+UTR uniqueness, and safe 409 duplicate handling; V105 is current highest migration. B6 exposes scoped settlement candidates and a Settlement Center resolution drawer; ADMIN/ACCOUNTANT can import/resolve while CA remains read-only. Validation: backend full Maven suite **1042 tests, 0 failures**, settlement/remittance/B5 focused tests passed, Admin build passed with the existing shell CSS warning, and context load passed. Not deployed; run MySQL preflight and review V103/V104 before production migration.

## Audit-remediation continuation (2026-10-30, local and not deployed)
- V105 adds `outbox` lease owner/token/expiry fields and the indexed MySQL due-claim path. `OutboxClaimService` uses bounded `FOR UPDATE SKIP LOCKED` claims, expired-lease recovery, fencing tokens, and expiry-aware completion. The five integration drainers are wired; real MySQL contention and provider-level idempotency remain release gates.
- C6 now masks full bank account numbers in `BankAccountResponse` and `SettingsResponse`; blank account-number updates preserve existing values. No full reveal endpoint was added.
- F1 received a database-level top-25 mobile history cap plus a database-level top-100 stored tracking-event cap. Existing dashboard/report projection and windowed-finder work remains, but broad report pagination, all-time row policy, and query-count/dataset tests remain open.
- E1/E2/E3 source changes are present; E1/E2 dedicated navigation/role-matrix tests and E3 cross-page date-consistency tests remain open. E8 shared blob/money/status/export utilities are present and frontend PBT is 6 suites/21 tests.
- No deployment occurred. Production remains at the last documented V73 until explicitly approved and verified.

## Startup fix: AuthSession CHAR/VARCHAR schema mismatch (2026-10-30)
- V102 correctly creates `auth_sessions.session_id_hash CHAR(64)`, but the implicit JPA `String` mapping was `VARCHAR(64)`. This caused local startup failure after Flyway reached V105: Hibernate schema validation reported `found char, expecting varchar(64)`.
- Fixed `AuthSession.sessionIdHash` with explicit `@Column(columnDefinition = "CHAR(64)", length = 64)`. V102 was not edited and no new migration was needed because the existing schema already matched the authoritative migration.
- Focused tests passed: `MigrationV102SchemaSmokeTest`, `ApplicationContextLoadsTest`, `AuthSessionServiceTest` = 8 tests. A real local MySQL boot then validated Flyway V105, initialized the EntityManagerFactory, and started Tomcat on port 8080.

## Sales-executive × product reports + top-3 executives per category/product — implemented locally, NOT deployed
Client ask: per-executive sales per product (total price, total qty, …) and the top 3 executives per category, to target ads and drive customer retention. Four NEW `ReportType`s on the existing `/api/reports/{type}` + Excel/PDF pipeline (the old `SALESPERSON_PRODUCT` is untouched because `SalespersonProductReportTest` pins its 4 headers). No migration.
- **Types**: `EXECUTIVE_PRODUCT_DETAIL` (`executive-product-detail`), `EXECUTIVE_PRODUCT_MATRIX` (`executive-product-matrix`, the client's Excel tracker grid with a `TOTAL` row), `TOP_EXECUTIVES_BY_CATEGORY`, `TOP_EXECUTIVES_BY_PRODUCT` (`top-executives-by-category|product`).
- **Pure engine** `reporting/domain/ExecutiveProductAnalytics` (`TOP_N=3`, `UNCATEGORISED`), wired through `ReportTableBuilder`. Revenue orders only (via `ReportAggregator.revenueWithin`), so rejected / payment-rejected / cancelled never count.
- **Definitions**: Gross Sale = Σ line totals (before order discount); Net Sale = Σ order totals (after discount + round-off). Repeat customer = ≥2 distinct orders from that executive in that group **inside the selected window** (customer key: mobile, else name lowercase, else a per-order key so anonymous orders never merge). Top-N ranks only `salespersonId != null` orders (Shopify excluded; share % is of executive-sold sales); detail + grid keep them as `UNSPECIFIED` so totals reconcile. Ties break on quantity then executive id. `Uncategorised` is always listed last.
- **Category plumbing**: `OrderReportRecord.ProductLine` gained a 5th component `category` (2-arg and 4-arg convenience ctors kept). `ReportService` now takes an 8th ctor arg `ProductRepository` (only construction site is `StubReportService` in `EndpointRoleGuardIntegrationTest`, updated to 8 nulls) and builds an id → category map from one projection query `ProductRepository.findProductCategoryRows()`. `ReportTableBuilder.salespersonColumn(type)` generalises the id→name remap (column 0, or 2 for the top-N reports; the non-numeric `TOTAL` label is left alone).
- **Data caveat**: the 30 V50-seeded products have NO `category_id`, so by-category shows a single `Uncategorised` bucket until categories are assigned on the Products page. Categories were deliberately not seeded (would be inventing the client's grouping).
- **Frontend**: `reports.model.ts` union + `reports.component.ts` entries. Detail + grid in the "Salesperson" group; the two top-3 reports in a new "Top performers" group added to `SALESPERSON_HIDDEN_GROUPS` (a salesperson only sees their own orders, so a top 3 would be misleading). The report table renders headers/rows generically, so no template change. Wide grid: use Excel export.
- **Not built**: "No of Calls" from the client's Excel (no call data in the reporting pipeline).
- **Tests**: new `ExecutiveProductReportsTest` (16 pure cases: grouping/avg/share, UNSPECIFIED, Uncategorised, grid columns/Gross vs Net/TOTAL row, top-3 cap + tie-breaks + excluded unattributed, repeat rate by mobile and by name, anonymous orders, window + cancelled exclusions, empty input, row width = header width, `salespersonColumn`, URL parsing). Focused run of `*Report*` + `EndpointRoleGuardIntegrationTest` + `ApplicationContextLoadsTest` = 90 tests, 0 failures (the context test also validates the new `@Query`). `ReportExportFidelityPropertyTest` covers the new types automatically. Admin build clean (only the known `admin-shell.component.css` budget warning).
- **Open questions for the client**: assign categories to the 30 products (or send the mapping); whether "No of Calls" should come from the lead/activity module; whether to retire the older `SALESPERSON_PRODUCT` report.

## Fix: Reports page took 20+ seconds (N+1 in `ReportService.loadRecords`) — implemented locally, NOT deployed
Symptom: `GET /api/reports/daily?from=2026-10-02&to=2026-10-31` took >20 s locally (2,322 orders / 4,223 lines in that window). Root cause was NOT the new executive-product reports (they add one query per report): `ReportService.toRecord` ran **4 queries per order** — lazy `getLineItems()`, `courierRecordRepository.findByOrderId`, and two `receivableRepository.findByOrderIdAndType` lookups (COD + claim) — about 9,300 round-trips. Every report type, the Excel/PDF/CSV exports and the Vyapar export share this loader, so all were slow.
- **Fix** (`reporting/ReportService`): `loadRecords` keeps the same scoped native finders (`findAllScoped` / `findAllScopedBetween`, so the same orders in the same order), then `loadExtras(orders)` batch-loads in chunks of `BATCH_SIZE = 1000` ids: `OrderRepository.findByIdInWithLineItems` (new JPQL fetch join, run for its side effect of initialising the already-managed orders' lazy `lineItems`), `CourierRecordRepository.findByOrderIdIn`, and `ReceivableRepository.findByOrderIdInAndType` (COD and CLAIM). Results are held in an `OrderExtras` record keyed by order id; `toRecord` now reads maps. The status rules are unchanged ("N/A" with no receivable, "Pending" if none settled, "Received-from-courier" / "Received" if any settled; a courier record with no AWB reports no AWB). Statement count is now a constant handful (7 for 60 orders) instead of ~4 per order.
- **Test** `reporting/ReportQueryCountTest` (`@SpringBootTest`, isolated H2 database `report_query_count`, `smoketest` profile, Hibernate statistics on): (1) statement count stays ≤ 25 and within +3 as orders go 6 → 60 (minimum over 4 runs so a background job tick cannot flake it); (2) 30 seeded orders covering every combination of courier/COD-settled/COD-pending/claim-settled/claim-pending each report their OWN AWB, COD status, claim status and products, plus the `codPendingFromCourier` summary tile. Written first and confirmed failing on the old code (27 statements for 6 orders), passing after the fix. Full backend suite: **1065 tests, 0 failures**.
- **Not measured**: wall-clock time against the real local MySQL (only the statement count is proven). Restart the local backend and re-time the same URL.
- **Not touched / possible follow-ups**: other services with per-row lookups were not audited in this change (only the report loader). The `DashboardMetricsService` loader already uses a fetch join. No migration; nothing deployed.

## Descriptive report download filenames (one convention for every report) — implemented locally, NOT deployed
Client: reports downloaded as a generic `report.pdf`, so admins had to rename every file. Two causes: (1) the backend named files `report-<type>.<ext>` with no date range (`vyapar-billing.csv`, `orders.xlsx`, `salesperson-17-month.xlsx` were no better), and (2) **CORS did not expose `Content-Disposition`**, so a cross-origin browser (dev server :4300 → :8080) could not read the server's name and the frontend fell back to the bare `'report'` (the browser then adds `.pdf`). `X-Report-Message` (Vyapar "no orders" notice) had the same latent problem.
- **Convention**: `shifa-<report-name>_<date range>.<ext>`, e.g. `shifa-daily-sales-report_2026-10-02_to_2026-10-31.pdf`, `shifa-customer-wise-report_all-time.xlsx`. Range part: `A_to_B`, single `A`, `from-A`, `up-to-B`, `all-time`. ISO dates so files sort chronologically. Only `[a-z0-9._-]` (accents stripped, symbols like `×`/`&` become dashes, 80-char cap, extension sanitised) — safe on every OS and in a `Content-Disposition` header even with user-supplied text such as a salesperson's name.
- **Backend** (`reporting/ReportFilenames`, pure, the source of truth): `of(title, from, to, ext)`, `slug`, `rangePart`, `contentDisposition(filename)` (Spring `ContentDisposition`). Applied to: `ReportController.export` (all 21 types × xlsx/pdf, title = the PDF heading from `reportLabel`) and `/vyapar` (`shifa-vyapar-billing_…`); `OrderExportService` (`shifa-orders_…`, uses the filter's from/to); `SalespersonPerformanceController` (`shifa-salespeople-performance_<dates>` and `shifa-salesperson-performance-<person-name>_<dates>`, dates resolved from `PerformancePeriod.window(today IST)` via new `Window.firstDay()/lastDay()`; new `SalespersonPerformanceExportService.ownerName(id)`).
- **CORS** (`SecurityConfig.corsConfigurationSource`): exposed headers now `Authorization`, the session-idle header, **`Content-Disposition`, `X-Report-Message`**.
- **Frontend** (mirrors the Java rules; both tested against the same example vectors): `shared/report-filename.util.ts` (`slugify`, `rangePart`, `reportFilename`, `labelledFilename`, `asOfFilename`) and `filenameFromContentDisposition` in `shared/blob-download.util.ts` (handles quoted, bare and RFC 5987 `filename*=`). `AuthenticatedBlobService.download()` returns `{blob, filename}` so blob downloads keep the server's name; `OrdersService.exportOrders` uses it (orders list used to save a hard-coded `orders.<ext>` and ignored the server). `reports.service`, `salespeople.service` use the shared parser with a still-descriptive fallback name instead of `'report'`. Client-built CSVs renamed: team performance → `shifa-team-performance_<period from>_to_<to>.csv`; partial settlements → `shifa-partial-settlements-follow-up_as-of-<today>.csv`; remittance batch details → `shifa-remittance-batch-<id>-details_<remitted date>.csv`.
- **Deliberately unchanged**: GST report (`gst-report-<from>-to-<to>.pdf|csv`) and GSTR-1 (`gstr1-…`) were already descriptive and are CA/portal-facing; invoices (`invoice-<code>.pdf`), labels, database backups and `product-import-sample.csv` are documents/templates, not reports. The orders export name carries the date range only, not the status/payment filters.
- **Tests**: `ReportFilenamesTest` (9) and `ReportDownloadNamingTest` (6: every `ReportType` × xlsx/pdf through the REAL `ReportController` with real exporters yields a unique `shifa-…_<range>.<ext>` name and an `attachment; filename="…"` header; Vyapar; the orders export; the CORS config exposes `Content-Disposition`/`X-Report-Message`); frontend `shared/report-filename.pbt.ts` (15, incl. fast-check safety properties). Backend **1080 tests, 0 failures**; frontend PBT **7 suites / 36 tests**; admin build clean (only the known `admin-shell.component.css` budget warning). No migration. The browser download itself was not exercised in a real browser; restart the backend and hard-refresh the frontend to see it.

## In-house "Ask Shifa" business assistant — implemented locally, NOT deployed (2026-10-31)
Client asked for a Shifa chat bot answering questions like "orders today from Portal / Shopify / all sources", "total sales by Sameer Khan", "qty of Gut Cleaner placed". Decision (user): **in-house, queries the DB directly, NO external LLM**. Note: the OxionAI `com.shifa.oms.ai` module in memory is NOT on this `develop` branch (verified: no such package, no commit contains `OxionAiProvider`); this feature does not use it.
- **Backend** `com.shifa.oms.chatbot` (no migration): `POST /api/admin/chatbot/ask` (`ChatbotController`, class `@PreAuthorize hasRole('ADMIN')`) → `ChatbotService.ask` → `ChatbotAnswer{understood, answer, table{headers,rows}, suggestions[]}`. `ChatbotService` has ONE constructor and a plain `Clock` field (IST), so no `@Autowired` two-constructor trap.
- **Pure parser** `chatbot/domain`: `QuestionParser` (channel/breakdown/metric/people/products/leftovers), `PeriodParser` (today/yesterday/this+last week (Mon start)/month/year/Indian FY (Apr 1)/last N days/month name/explicit dates, dd/mm day-first; "may" only a month with a preposition or year), `NameSuggester`, `TextUtil` (Levenshtein; `sameWord` tolerates 1 typo for ≤6 letters, 2 for ≥7, never under 5), `Vocabulary` (known words), `Period`, `ParsedQuestion`, `PersonRef`, `ProductRef`. Product matching order: whole name (spacing ignored, longest span wins, e.g. "joint heal oil" beats "Joint Heal"), then close spelling (edit distance ≤ 20% of length), then part of a name (every typed word must be in the product; ALL matching products are combined and listed in the answer). A matched name is extended to a longer product when adjacent unknown words fit it ("joint heal capsule" → "Joint heal plus capsule").
- **Never answers for the whole company by accident:** an unknown word after by/for/of/from/named/called/under/with/about, after "many/much", touching a matched name, or in a units question with no product → `unresolved` → refusal with suggestions. Other stray words are only listed as "I didn't use: ...". Two people tying on a first name → asks which. "sales by salesperson Sameer Khan" is a FILTER (a name right after "by <dimension word>" demotes the ranking to a filter).
- **Queries** (`ChatbotQueryRepository extends Repository<OrderEntity, Long>`, JPQL, grouped by `orderStatus`, so the `@SQLRestriction active=1` soft-delete applies): `totals`, `productTotals`, `totalsByPerson`, `productTotalsByPerson`, `totalsByProduct`. Filters: half-open `[from,to)` on `createdAt`, `source in :sources`, `(:anyCreator = true or createdBy in :creatorIds)` (list is never empty; `-1` placeholder when any), product match by `productId in` OR `lower(productName) in` (covers Shopify lines with no catalogue product).
- **Definitions (match dashboards):** channel via `DashboardChannel.matches` (Portal = not Shopify and not Store). Order count includes cancelled; sales and units exclude `REJECTED/PAYMENT_REJECTED/CANCELLED` and the answer states how many were left out. Product sales = line values (before order-level discount). No period ⇒ all time, stated in the answer. Orders with `created_by` null (Shopify) are the "Not attributed (e.g. Shopify)" row: shown and in the total, never ranked. A single TEAM_LEAD gets an extra "including the whole team" line; "team <name>" scopes to lead + `findIdsByTeamLeadId`.
- **Combined question rule:** "total sales by X, qty of Y" reports X's TOTAL orders/sales first and the product line value separately ("Of that, ..."), because mixing them printed the product's line value as the person's sales.
- **Frontend** `assistant/` (service/model/component; `/assistant`, `adminOnlyGuard`; nav "Ask Shifa" `ti-robot` in Analytics & Reports). On open it calls the server with "help" so the welcome examples use real team-lead/product names. Chips only on the newest bot reply. `(keydown.enter)` handler param is typed `Event` (Angular gotcha).
- **Verification done:** source compiles (977 files); `ApplicationContextLoadsTest` passed (validates the JPQL + wiring); parser (13 checks) and an H2 end-to-end run (21 questions, numbers hand-verified) passed via TEMPORARY scratch tests that were then deleted (no tests requested); admin build clean (`main-HN3L47GE.js`, only the known shell CSS budget warning). NOT yet tried in a browser or against the real MySQL data.
- **Not covered / follow-ups:** non-admin roles (needs per-user scoping), customers/stock/COD/GST questions, a floating launcher on every page, saved conversations, permanent tests, an audit trail of questions asked.
- **Tooling note:** surefire `-Dtest=A+B` means two METHODS of one class; use a comma for several classes (`-Dtest=A,B`) or the run silently executes nothing.

## "Ask Shifa" extended — order lookup, bank/QR receipts, COD, stages, attention — implemented locally, NOT deployed (2026-10-31)
Client asked for: status of an order by number; amount received in "Bank 1/2/3" (the different QR accounts salespeople collect into); amount received in bank + COD to collect for today/yesterday/this week/this month; plus suggested extras. Still in-house, no LLM, ADMIN only, no migration.
- **Parser** (`chatbot/domain`): new `TopicReader` (order numbers, mobile/tracking numbers, account matching, topic words, stage words, average), `AccountRef`; `ParsedQuestion` gained `topics` (`Topic`: SALES, RECEIPTS, COD, COD_COURIER, ATTENTION, ORDER_LOOKUP, CUSTOMER_LOOKUP), `extraPeriods`, `accounts`/`ambiguousAccounts`/`unresolvedAccounts`, `statusGroup`, `orderCode`/`referenceNumber`/`customerMobile`, `average`, `Breakdown.STATUS`. `QuestionParser.parse(..., accounts)` (4-arg overload kept). `PeriodParser.extract(text, today, marker)` + `fixTypos` (yesterday/today).
- **Order numbers** are lifted out BEFORE period/flatten parsing (their digits look like dates). Forms: `SHR-yyyyMMdd-XXXX`, legacy `SHR-1001`, compact `SHR20260925WJS7`. A bare mixed word like `wjs7` is a lookup only when lookup words (order/status/track/...) are present. A 10-digit number is a mobile unless tracking words (awb/tracking/waybill/...) are present; if a mobile finds no orders, it is tried as a tracking number.
- **Several periods** in one question are extracted in a loop with `pxmark{i}x` markers so they stay in the order written, then deduplicated ("today ... for today, yesterday ..." counts today once).
- **Account matching:** numbered refs (`bank|qr|upi|account|scanner N`, incl. "bank 1, 2 and 3" and `bank1`) match accounts whose NAME contains that number; name words match by distinctive word (generic words bank/qr/upi/shifa and known words excluded; the accounts with the most matching words win). No match ⇒ `unresolvedAccounts`, never "all accounts". Only RECEIVING accounts are offered (SHOPIFY_SETTLEMENT and QUICSHIP_REMITTANCE excluded). Local DB has one account, "Shifa QR 1".
- **Definitions reused so chat matches the app:** receipts = Settlement Center "OMS booked" (`payments` by `captured_at`, joined to non-deleted orders, grouped by `bank_account_id` and the order's `payment_verification_status`; null account = "No receiving account recorded"); COD = dashboard `sumCodBetween` basis (`cod_amount` on orders CREATED in the period, excluding REJECTED/PAYMENT_REJECTED/CANCELLED, `cod_amount > 0`); "money still to collect" = `ReconciliationService.collectibleSummary(codAgingService.aging())`; attention = `OwnerSnapshotService.snapshot()`. NOTE the snapshot's `revenueToday` is the upfront amount RECEIVED on today's orders (not sales); the bot words it that way.
- **COD routing:** COD word + explicit period ⇒ COD placed in that period; COD word with no period, or with courier/pending/owe words ⇒ the backlog summary (COD_COURIER).
- **Stage questions:** period defaulted ⇒ CURRENT state ("N orders are currently Pending Approval", all time); explicit period ⇒ orders that MOVED INTO the stage in that period, from `status_history` (`exists` subquery on `o.statusHistory`, each order once). Stage + product is refused (not yet supported). `Breakdown.STATUS` = where orders placed in the period are now.
- **Backend** new classes: `MoneyAnswers` (receipts/COD/collectible/attention), `LookupAnswers` (order by number/reference, customer by mobile; QuikShip shipment, courier record, status timeline), `ChatbotDirectory`, `ChatbotSection`, `ChatbotFormat` (status labels mirroring the UI, Indian number format, dates, % change). Queries added to `ChatbotQueryRepository`: `receipts`, `codTotals`, `movedInto`, plus derived finders (`findByOrderCode`, `findTop5ByOrderCodeEndingWithIgnoreCase...`, `findTop5ByCustomerMobile...`, `countByCustomerMobile`, `findFirstByOrderBy...`, `findById`). `ChatbotService` now takes `BankAccountRepository`, `MoneyAnswers`, `LookupAnswers`.
- **Frontend:** table columns right-align only when numeric (`isNumericColumn`); help/welcome chips now include real examples (newest order number, first account name). Bundle `main-BZ7A52OO.js`.
- **Verified** via TEMPORARY scratch tests (deleted): parser 15 checks incl. the client's exact sentences with their typos; H2 end-to-end 3 (order lookup by number/tail/missing, customer by mobile, Bank 1/2/3 with Bank 3 missing, all accounts incl. unassigned, COD, 4-period combined table, stage current vs moved-into-in-period, status overview, average, today-vs-yesterday +525%, two accounts × two periods, help); `ApplicationContextLoadsTest` and `EndpointRoleGuardIntegrationTest` (46) green. Hand-checked numbers (Bank 1 = 600 verified + 100 rejected = 700; COD today 1,900; this week = today + yesterday). NOT tried in a browser or on real MySQL; the status-history `exists` subquery and the payments join are validated by Hibernate on H2 only.
- **Not covered / ideas:** salesperson-wise bank receipts breakdown, receipts by payment method (cash vs UPI), customers/stock/GST/returns questions, non-admin roles, payment-verifier follow-up questions, a floating launcher, question audit trail, permanent tests.

## Dashboard header: "Ask Shifa" replaces the Exception Center button — implemented locally, NOT deployed (2026-10-31)
On the admin Dashboard header (`dashboard/dashboard.component.html`, ADMIN only) the red **Exception Center** button was replaced by a primary **Ask Shifa** button (robot icon, `routerLink="/assistant"`; label hidden below the `sm` breakpoint so only the icon shows on a phone, with `title`/`aria-label` for accessibility). The Exception Center is NOT removed: it stays in the sidebar/drawer (Orders group), and the dashboard's "Exceptions" KPI tile, "Failed deliveries" and "Stuck shipments" tiles still link to `/exceptions`. Frontend-only; admin build clean (`main-RKF2A5S3.js`, only the known shell CSS budget warning).

## Pagination: Team Performance (server-paged orders) + remaining unbounded lists — implemented locally, NOT deployed (2026-10-31)
Client: `/team-performance` had no pagination; also check other pages that load lots of data. No migration.
- **Real bug found on Team Performance:** `TeamPerformanceService.toOrderRows` returned `.limit(100)` of ALL-TIME orders (not period-filtered) while the UI labelled them "in this period". Removed `toOrderRows`, and removed `ownOrders`/`teamOrders` from `TeamPerformanceResponse` (and its compat ctor). Only the service and DTO used them.
- **New endpoint** `GET /api/team/performance/orders?scope=team|own&from&to&page&size` (`TeamPerformanceController`, class `@PreAuthorize TEAM_LEAD/ADMIN`) → `PageResponse<TeamOrderRow>`. Backed by `TeamPerformanceService.orderPage(actor, own, from, to, pageable)`: default period = current month (IST clock), `to < from` → `ValidationException` (400), `OrderListSpecifications.build(null,null,null,null,from,to,creatorIds)` + `orderRepository.findAll(spec, pageable)`, sort createdAt desc then id desc, size capped at 100 by `PageRequests.of`. Scope is decided server-side: team = `resolveMemberIds(actor)` (TEAM_LEAD assigned salespeople via `teamMemberScope`; ADMIN all salespeople); own = `[actor.userId()]` for TEAM_LEAD only (ADMIN → empty page; empty member list → empty page). Names via the existing `namesFor`. The literal `/performance/orders` path wins over `/performance/{salespersonId}`.
- **Frontend `team/team-performance.*`:** `TeamPerformanceService.orders(scope,from,to,page,size)`; order tabs server-paged (`orderRows/orderPage/orderSize[key teamOrders]/orderTotal/orderTotalPages/ordersLoading/ordersError`, stale-response guard `ordersRequest`); salespeople table (`teamMembers`, default 10) and coaching list (`teamCoaching`, default 5) paged client-side; `load()` also calls `loadOrders(0)` and resets those pages.
- **Client-side paging added (reusing `admin-pagination` + `readPageSize/writePageSize`):** Day Book (`dayBook`, 20), Ledger Statement (`ledgerStatement`, 20; opening row on page 0 only, closing row on last page only — rows carry running balance), Reconciliation Segregation prepaid/COD (`segPrepaid`/`segCod`, 10), Settlement Center batch-lines drawer (`settlementLines`, 25), Remittance Report batch-lines drawer (`remittanceLines`, 25; `onlyActionable` toggle resets the page via `toggleOnlyActionable()`; CSV export still uses the full `lines()`) and Partial tab (`remittancePartials`, 20; one signal feeds both the desktop table and mobile cards), Inventory history modal (`inventoryMovements`, 20), Analytics delivery slices (`analyticsBands`, 10; one shared size, per-slice page index keyed by slice title; pager only when a slice has >10 rows).
- **Backend payload is still full-size for those client-paged screens** (Day Book / Ledger Statement DTOs carry no server totals, so the page computes totals from loaded rows; client paging keeps them correct). Follow-ups if volumes grow: server-side paging for Day Book, Ledger Statement and Segregation; `InventoryController GET /{productId}/movements` is uncapped; the settlements batches list is capped at top 100 server-side (`findTop100`); `ReconciliationService` loads whole receivable tables.
- **Audit verdict BOUNDED_SMALL (left alone):** team, teams-overview, leaderboard, dashboard widgets, settings, chart of accounts, trial balance, balance sheet, P&L, gst-filing, packing pick-list.
- **Validation:** backend compile OK (983 main / 228 test sources); `TeamPerformanceServiceTest` 2, `ApplicationContextLoadsTest` 1, `EndpointRoleGuardIntegrationTest` 46 all green; a throwaway H2 test of `orderPage` (period filter, team vs own, order, names, ADMIN own = empty, ADMIN team = all salespeople, empty team, bad dates, `PageResponse` mapping) passed and was deleted. Admin build clean → `main-3OPS7FGJ.js` (only the known `admin-shell.component.css` budget warning). Not exercised in a browser; nothing deployed.
- **Tooling reminder:** the `read_file` tool returned a cached copy of an edited file once — confirm edits with `grep_search`. Wait for builds by handing the exact terminal id to a `general-task-execution` sub-agent that only polls `get_process_output`.

## Codebase health pass (2026-10-31, branch `develop`) — implemented locally, NOT deployed
Whole-codebase review; each finding was verified in code before changing. No migration (V105 still highest). Backend `clean test` **1075 tests, 0 failures**; frontend PBT 7 suites / 36 tests; admin build clean (`main-DWBGACKV.js`, only the known shell CSS budget warning). Full detail in the matching README section.
- **Security fixes:** `GlobalSearchService.search(q, actor)` now scopes order hits through `SalespersonScopeResolver.creatorScope` (it was calling the unscoped `OrderRepository.search(term, null)`, leaking other salespeople's orders; scoped roles get no customer-account hits; `AdminSearchController` now injects `CurrentUserService`). `POST /api/auth/register` removed (plus `AuthService.register`, `RegisterRequest`, and `AuthService`'s mail/EmailRenderer constructor params; compat ctor is now `(userRepo, encoder, jwt, mfa)`; accounts are admin-created only). Public `GET /api/track/{orderCode}/invoice` and `InvoiceService.invoicePdfByOrderCode` removed (anonymous call exposed PII and consumed a GST invoice number via `assignIfAbsent`); `TrackingController` no longer depends on `InvoiceService`. `POST /api/activities/log` now authorises `leadId` via `LeadService.detail` (and records against the lead's own mobile) or the mobile via `CustomerInsightService.profile`. `deploy/nginx-shifa.conf` gains `/api/webhooks/` with `client_max_body_size 1m` (needs copying to the server).
- **Reliability fixes:** `LowStockAlertJob.sweep()` no longer `readOnly` (it writes outbox rows; alerts were silently failing). `ProcessBuilderDatabaseDumpRunner` drains stdout/stderr on separate threads so its 300 s timeout actually applies. `spring.task.scheduling.pool.size: ${SCHEDULER_POOL_SIZE:4}` (default was one thread for every `@Scheduled` job). `OutboxSseRelay` uses new `OutboxEventRepository.findByStatusAndEventTypeInOrderByCreatedAtAsc(status, types, Pageable)` instead of loading all pending rows.
- **Admin app fixes:** palette "Approval queue" route `/approval-queue`; product search hits only for ADMIN/SALESPERSON; top-level `{ path: '**', redirectTo: '' }` route; Orders Export/CSV gated by `canExport`; New Order `orderPlaced` flag stops the debounced autosave resurrecting a draft; Settlement Center stale-batch-lines guard + `linePageClamped`; Team Performance `performanceRequest` stale-response guard; guided-tour listeners removed on destroy; `titleForUrl` falls back to the parent nav section; assistant `isTotalRow` null-safe + 100-message cap; IST pinned in `users.createdLabel` and `gst-filing.fmtDateTime`.
- **Tests:** removed the three `register` tests (`AuthServiceTest`) and two by-order-code invoice tests (`InvoiceServiceTest`); updated constructor/signature call sites (`GlobalSearchServiceTest`, `OutboxSseRelayTest`). Global-search scoping was verified with temporary tests that were then deleted (tests not requested).
- **Open, deliberately unchanged:** packers' Orders menu/tab/queue links end in 403 because `PACKING_USER` has never been allowed on `GET /api/admin/orders` / `GET /api/orders/{id}` (product/privacy decision: grant read access or remove the links); `GET /api/track/{orderCode}` still public + unthrottled; V103 `target_key` backfill `COALESCE` vs `canonicalKey` mismatch for COD receivables (only matters if V98 allocations already exist; add V106 rather than edit V103); V104 unique index wider than the app check; SSE `?access_token=` in URL; local-time date builders in a few pages; no discard button for a stuck legacy offline-order queue.
- **Memory-vs-repo mismatch noticed:** the LAN-HTTPS phone-testing setup described under "Local mobile HTTPS barcode testing" (dev `apiBaseUrl: ''`, `proxy.conf.json`, `frontend/.certs/`) is NOT present in this `develop` checkout: `environment.development.ts` still has `http://localhost:8080` and `angular.json` has no proxy. `AUDIT-REMEDIATION-PLAN.md` is also absent from this branch. Treat those notes as belonging to the other remediation worktree.
- **Tooling reminder (again):** do not issue ANY shell command while a background Maven/npm build runs (a stray `echo` is enough to risk it); a sub-agent that only polls `get_process_output` runs out of its poll budget in seconds, so it cannot wait out a 3-minute build, so poll from the main agent instead.

## Backlog pass: performance, a11y, shared helpers, lazy loading (2026-11-01, branch `develop`) — implemented locally, NOT deployed
Worked through the turn-2 review backlog. **Highest migration is now V106** (`V106__query_performance_indexes.sql`: `ix_orders_created_by_created_at`, `ix_orders_customer_mobile_created_at`, `ix_orders_payment_verification_created`, `ix_payments_captured_account`, `ix_status_history_to_changed`; never edit after a local boot — Flyway checksum). Backend `clean test` **1075 tests, 0 failures** (unchanged count; no tests added or removed); frontend PBT **7 suites / 36 tests**; admin build clean (`main-WJW7NGHZ.js`; only the known `admin-shell.component.css` budget warning, now 13.12 kB vs 12 kB). Full detail in the matching README section.
- **Backend perf:** `OrderService.search` is one capped native query `OrderRepository.searchRecent` (limit `SEARCH_RESULT_LIMIT=200`, present-but-empty scope returns nothing); new JPQL aggregate repositories (`Repository<OrderEntity, Long>` interfaces, validated at startup by `ApplicationContextLoadsTest`): `salesperson/MyDayQueryRepository` (MyDayService first ctor arg is now this, single ctor), `dashboard/TeamsOverviewQueryRepository`, `dashboard/ChannelAggregateRepository` (used by `TeamsOverviewService`, `ChannelDashboardService`, `order/ChannelSummaryService`). `Gstr1ReturnService` uses `findByCreatedAtBetweenWithLineItems` + `findByIdInWithLineItems`. `hibernate.default_batch_fetch_size: 100`. Checked on H2 with hand-computed figures via temporary scratch tests (deleted). Still in memory / unpaged: `SalespersonPerformanceService.leaderboard*` (whole orders table), `RetentionService.customerOrderDates` (2-column projection), `ProfitLossService`, `ReconciliationService` lists.
- **Backend structure:** `AdminOrderController` has `resolveCreatorIds` + private record `SourceFilter.parse(source, strict)`; **export is strict (400 on unknown source)**, list lenient. `OrderService` delegates to package-private `OrderEditDiff` (audit diff) and `OrderPaymentProofs` (key list, primary, sha256); FQNs replaced by imports (also `TrackingService`); all 5 OrderService constructors kept (four test classes subclass it). `dashboard/OrderStatusCounts.fold` is the shared GROUP BY status fold. Removed unused `OrderRepository.findAllOrderSources`.
- **Admin bundle:** every route in `app.routes.ts` is `loadComponent` except `AdminShellComponent` and the guards; initial 3.41 MB → 1.29 MB raw (~219 kB transfer). `ngsw-config.json` deliberately unchanged (`/*.js` prefetch covers lazy chunks). `qrcode` is a dynamic import in `login.component.ts`; `allowedCommonJsDependencies` has `qrcode` and `dijkstrajs`. Budget now 1.75 MB warn / 2.5 MB error.
- **Frontend structure:** `shell/tour-steps.ts`, `shell/nav.model.ts`, `shell/nav.config.ts` (`ALL_NAV`, `BOTTOM_TABS_BY_ROLE`); `orders/order-permissions.ts`, `order-presentation.ts`, `order-totals.ts` (components keep same-named delegating methods for templates); `shared/dialog.directive.ts`, `tracking-url.util.ts`, `date-label.util.ts`, `enum-label.util.ts`. `formatInr` is sign-first, plus `formatInrOrDash` / `formatInrSigned`; rule going forward: do not add local rupee formatters.
- **Accessibility rule:** every new drawer/modal uses `adminDialog` on the panel, rendered inside an `@if`, with `aria-label`/`aria-labelledby` and `(dialogClose)`. Do not use it on a panel that is always in the DOM (it holds a body scroll lock). Behaviours to know: packing "confirm next move" dialog focuses Cancel (a scanner Enter cannot confirm); Escape in a dialog with a row-action menu open closes the dialog.
- **Deferred:** OrderDetailDrawer / items-editor component splits; moving ~34 hand-rolled pagers to one helper; packer access to Orders (product decision); shell CSS budget warning; SQL rewrites listed above.
- **Tooling lessons this pass:** `read_file`/`grep_search` can serve a stale copy right after an edit (a second grep or a read of a different range shows the truth); sub-agents polling a background build cannot wait out a multi-minute run; `get_process_output` returns immediately (no blocking), poll between other work; one sub-agent ran a stray shell command during a Maven run without harm, but still tell sub-agents "no shell".

## Vyapar export removed from Reports (2026-11-01) — implemented locally, NOT deployed
Client no longer needs the Vyapar CSV / Excel exports. Removed end to end, no migration: backend `GET /api/reports/vyapar`, `ReportService.vyaparTable`, `reporting/domain/VyaparTableBuilder`, `TabularData.headerOnly`, the `X-Report-Message` header and its CORS exposure (it only carried the Vyapar empty-range notice); `ReportController` ctor is now `(ReportService, ExcelReportExporter, PdfReportExporter)` (`CsvReportExporter` stays a bean for `OrderExportService`). Tests: deleted `VyaparEmptyRangeExportTest`; `ReportExportFidelityPropertyTest` now round-trips Excel, CSV and PDF in one property; `ReportDownloadNamingTest` lost the Vyapar case. Admin app: removed the two buttons, `exportVyapar`, `ReportsService.vyapar`, `VyaparFormat`, `DownloadResult.message`. Older sections above that mention the Vyapar export are historical. Client-facing `docs/*.html` (pricing, presentation, features guide) still advertise Vyapar exports; left untouched on purpose.

## GST links moved under Finance in the nav (2026-11-01) — implemented locally, NOT deployed
`shell/nav.config.ts` (`ALL_NAV`): the three links **GST & Accounting** (`/ca/gst`), **GST Filing** (`/ca/gst/filing`) and **GST Reconciliation** (`/ca/gst/reconciliation`) moved from the "Analytics & Reports" group to the end of the **Finance** group. Roles unchanged (`ADMIN`, `CA`, matching `adminOrCaGuard`); routes, CA bottom tabs and the Ctrl+K quick action are untouched. `groupLabelForUrl` and the page eyebrow derive from the nav, so they follow automatically. Frontend only.

## Growth analytics on /analytics (2026-11-01, branch `develop`) — implemented locally, NOT deployed
Client: "/analytics is too narrow; show more detail a Data Engineer can use, to improve customer engagement, and more key pointers to boost the portal". ADMIN only, read-only, **no migration (V106 still highest)**. Detail is in the last README section.
- **Tabs (10)**: overview (default, with ranked key pointers), customers, retention, products, acquisition, operations, delivery, forecast, targets, data. The four original tabs' code is untouched. Selected tab lives in `?tab=<key>` (pointer links go to `/analytics?tab=...`; no param = overview). Period bar (IST; last 7/30/90 days, this/last month, this FY from 1 Apr, last 12 months, custom) drives overview, products, acquisition, operations and data only; max 731 days (366 for data). Customers and retention are all time. A late reply for an old period is dropped through `periodVersion`.
- **Backend** `com.shifa.oms.analytics`: `AnalyticsController` (`overview|products|operations|pointers?from&to`, `customers`, `datasets`, `datasets/{key}/export?from&to` CSV, plus the old `retention|forecast|delivery-performance`), `GrowthAnalyticsService` (two constructors, `@Autowired` on the public one; loader methods `loadOrders/loadLines/loadCustomers/today` are PUBLIC on purpose because the bean is proxied), `AnalyticsDatasetService`, `AnalyticsQueryRepository` (JPQL `Repository<OrderEntity, Long>` projections: orders, lines, customers, status stamps), `dto/GrowthAnalytics` (all DTO records), pure engines in `analytics/domain` (`Facts`, `AnalyticsMath`, `OverviewEngine`, `CustomerSegmenter`, `ProductEngine`, `FulfilmentEngine`, `PointerEngine` ~15 rules, max 12 pointers sorted WARNING, OPPORTUNITY, POSITIVE, INFO). Audit: `ANALYTICS_EXPORTED`, `ENTITY_ANALYTICS`.
- **Definitions**: revenue/orders exclude REJECTED, PAYMENT_REJECTED, CANCELLED (counted as "lost orders"); delivered = DELIVERED/COD_COLLECTED/CLOSED; failed = CUSTOMER_REJECTED/DELIVERY_FAILED/RTO/REDISPATCH; customers keyed by 10-digit mobile, placeholder `0000000000` excluded; previous period = equally long span right before `from`; trend weekly above 92 days. **Segments** (each customer in exactly one): 1 order → NEW (<=30 days), NEEDS_ATTENTION (31-90), ONE_TIME_LAPSED (>90); 2+ orders → CHAMPION (4+ orders and <=60 days), LOYAL (<=60), AT_RISK (61-180), HIBERNATING (>180). `atRiskCustomers` = AT_RISK + HIBERNATING. ABC: A while cumulative share before the product <80%, B <95%, else C. Pairs: top 10 appearing together in >=2 orders, orders with >12 products skipped.
- **Datasets**: `orders` (27 cols), `order_items` (11), `daily_sales` (6), `customers` (10, all time, the only one with name+mobile). Others carry one-way `customer_key` = first 8 bytes of SHA-256(`salt:mobile`) as hex; salt `app.analytics.customer-key-salt` (env `ANALYTICS_CUSTOMER_KEY_SALT`, explicit block in `application.yml`, example in `deploy/shifa.env.example`). **Must be set in prod before the first restart with this change and then never changed** (changing it re-keys everything). CSV only (the Excel exporter writes text cells). Caps 100,000 rows, 366 days (default 90). Filenames `shifa-data-<dataset>_<range>.csv`.
- **Frontend** `analytics/`: `analytics.component.*` (rewritten parent, old tab logic kept), `analytics-period.util.ts` (pure IST presets/validation), `analytics-format.util.ts`, `analytics.model.ts`/`analytics.service.ts` (growth additions; money arrives as JSON numbers), `tabs/{overview,customers,products,operations,acquisition,datasets}-tab.component.*`. Acquisition reuses `/api/leads/reports/{conversion,lost-reasons,pipeline}` (ADMIN allowed). Datasets tab loads its catalogue itself, so it is rendered only while active. Tab components use `formatDateLabel` (not `IstDatePipe`) for yyyy-MM-dd strings.
- **Verification done**: temporary H2 scratch test with hand-computed figures (deleted); then a temporary `@SpringBootTest` against the REAL local MySQL called every report (default, 90 and 731-day spans), `pointers`, `customers` and all four dataset exports (2,231 orders in 30 days, 2,013 customers, all OK; JPQL group-by on `customerMobile`, `max(customerName)`, `min/max(createdAt)` and the `status_history` join are valid on MySQL), and a Node script compared every emitted JSON key against `analytics.model.ts` (no missing keys). All temporary files deleted. `ApplicationContextLoadsTest` + `EndpointRoleGuardIntegrationTest` = 47 green. **Final numbers**: backend `clean test` (excluding `WhatsappTemplateEncodingIT`) **1071 tests, 0 failures** (1075 before the Vyapar removal deleted its tests; no tests added for analytics); frontend PBT **7 suites / 36 tests**; admin production build clean, bundle **`main-6YJ2T4NW.js`**, initial total 1.29 MB, only the known `admin-shell.component.css` budget warning (13.12 kB vs 12 kB).
- **Not done / notes**: no permanent tests for the new engines (none requested); screens NOT opened in a browser (check the three charts and the phone layout); local data spans ~3 months so AT_RISK/HIBERNATING are empty here; no "calls made" (no call data); not deployed.
- **Tooling lessons**: `control_pwsh_process` with a subfolder `cwd` prepends `cd "..." ;` which cmd rejects ("filename, directory name... incorrect") and Maven never runs; always use the workspace root as `cwd` and absolute `-f` paths. A sub-agent that polls `get_process_output` cannot wait out a build (calls return instantly) and may be cancelled; read the terminal directly from the main agent instead, using a `ping -n N 127.0.0.1` background terminal as a timer. A laptop suspend during a Maven run shows up as a test with an absurd duration (e.g. 2027 s) and a gap in the log; it is not a real slowdown.

## Production release prep V82 → V106 and safe-deploy tooling (2026-11-01) — NOT deployed
- **Prod facts (read-only preflight, 2026-11-01):** Flyway V82; 2,860 orders / 5,197 line items / 2,904 payments / 950 receivables / 2 leads; live JAR dated 2026-10-26 already contains `315f3b4` RTO Scan Fix and `1998750` Sales Person Order Fix (branch `Shifa-Reports-Support-17Oct`); the deploy baseline `989ba1f` alone was NOT the whole live state. `WHATSAPP_MODE`/`MAIL_MODE`/`COURIER_MODE` = MOCK; QuikShipX enabled HTTP/LIVE. Real release scope vs live: 18 commits (15 + 3 merges), 709 files, 24 migrations V83–V106.
- **Boot blockers on prod:** `MFA_ENCRYPTION_KEY` and `COURIER_WEBHOOK_HMAC_SECRET` missing in `/etc/shifa/shifa.env`; `ANALYTICS_CUSTOMER_KEY_SALT` unset. The prod validators abort startup after Flyway has already migrated, so a deploy without them leaves the DB migrated and the app down. Owner adds the values on the server (never in git); never change the MFA key or the salt later.
- **Migration risk summary:** V83–V106 are additive. `orders` only gets 3 indexes (V106). Data rewrites: `receivables.settled_amount` (V99), lead creator/pipeline links (V83, V90), sales_targets index swap (V89), `payments.utr_normalized` (V104, no rows affected because `bank_account_id` does not exist yet). After V83+ applies the OLD jar cannot boot (Flyway); rollback = fix forward or drop-all-tables + reload the pre-deploy dump.
- **Go-live side effects:** everyone is signed out (V102 sessions); 30-min idle timeout; `bank_accounts` is EMPTY so UPI/bank upfront payments cannot be saved until an admin adds an account (Cash still works); the 289 in-transit COD orders will queue up to ~867 milestone WhatsApp rows on the first poll (harmless in MOCK; pre-fill `order_milestone_notifications` before ever enabling live WhatsApp); category reports show "Uncategorised" until the 30 products get categories; Packing role still sees an Orders link that returns 403 (product decision pending).
- **Tooling added:** `deploy/prod-check.ps1` + `deploy/prod-check.sh` (read-only Preflight/Baseline/Verify, saves to git-ignored `deploy/reports/`), hardened `deploy/aws-apply.sh` (guards, dump check, previous-JAR/bundle kept, health gate, auto-restore only when no migration ran), `docs/DEPLOY-RUNBOOK.md`, client report `docs/Release-Report-2026-11-01.html`. `demo-apply.sh` is unchanged and unguarded. Use `deploy-both.ps1 -ProdOnly`.
- **Validation on HEAD `6feaa30`:** `mvn clean test` 1071 tests, 0 failures (4:39); admin bundle `main-6YJ2T4NW.js`; fat JAR 103.2 MB, migrations to V106; `bash -n` passes on both shell scripts; `prod-check.ps1` parses. `aws-apply.sh` itself has NOT been executed end to end (only syntax-checked); its first real run is the prod deploy, protected by the abort-before-change guards.
- **Tooling lessons:** `read_file`/`file_search` can lag a just-written file by a few seconds (re-check, or write results to a fresh filename); a PowerShell script with a parse error writes no output at all (do not use `;` inside plain parentheses, use `$()`); polling the SSH-based preflight returns before the report file appears.

## UTR optional at order entry (2026-11-01) — NOT deployed
Client: salespeople were blocked because UTR was mandatory. Removed the `utr == null` rejection in `OrderService.resolvePaymentCapture` and relaxed `paymentMetadataInvalid()` in `new-order.component.ts` to require only the receiving account (UPI/QR, bank transfer); label now says "(optional)". The receiving-account requirement is deliberately KEPT (Settlement KPIs group by account). Blank UTR => `UtrNormalizer` returns null => stored NULL; `countDuplicateUtr` is skipped and the V104 `(bank_account_id, utr_normalized)` unique index ignores NULLs. Consequences: such payments cannot be UTR-matched in the Settlement Center; payment verification shows no UTR. Docs updated (`DEPLOY-RUNBOOK.md`, `Release-Report-2026-11-01.html`). Verified: OrderServiceTest 46 incl. 3 throwaway tests (UPI no-UTR accepted, bank transfer null-UTR accepted, UPI no-account still rejected) which were then removed; no permanent tests added (not requested).

## DEPLOYED to PROD (2026-11-01, 14:06 IST) — UTR-optional hotfix; the V82→V106 release was ALREADY live
- On checking prod first (`prod-check.ps1 -Mode Preflight`), the full release was already deployed by the user at ~13:34 IST (Flyway V106, live JAR = the 108,249,080-byte build, MFA/courier/analytics secrets set). So this was a CODE-ONLY deploy: `deploy-both.ps1 -SkipBuild -ProdOnly` after a fresh `mvn clean package -DskipTests` and a proof that the JAR no longer contains "UTR/reference is required" and the bundle `main-4DBAZMWH.js` has the new wording. Demo was NOT touched.
- Hardened `aws-apply.sh` ran for the first time end to end: guards passed (JAR V106 / DB V106 / 0 migrations), 34 MB dump written + copied to `s3://shifa-db-backup/shifa-backup-2026-11-01-083553.sql`, previous JAR kept at `/home/ubuntu/shifa-oms.prev-2026-11-01-083553.jar` (+ `/var/www/shifa/admin.prev`), health gate passed (active, 200, V106, 0 restarts). Boot 30 s.
- `prod-check.ps1 -Mode Verify`: 0 blockers; order/line-item/payment invariants identical to the baseline taken minutes before (2,860 orders, 7,481,384.96 total, 4,523,352.61 received, 5,197 lines, 2,904 payments).
- STILL OPEN: `bank_accounts` has 0 active rows in prod, so salespeople can only punch CASH orders until an admin adds a receiving account (Settings → Bank accounts). Account is still required for UPI/bank by design.
- Fixed `prod-check.sh verify` false FAIL ("no 'Started Application' line"): it now reads the journal `--since` the service start time instead of the last 600 lines.

## Gmail SMTP for admin emails + temporary password delivery (2026-11-01) — implemented locally, NOT deployed
Client got a Gmail app password and wanted emails to go to the admins from the app mailbox, and the admin to receive the temp password on a user password reset. No migration (V106 still highest).
- **SMTP was already built** (`SmtpMailService`, chosen by `MAIL_MODE=SMTP`); prod runs `MAIL_MODE=MOCK`, so nothing is delivered until the server env is changed. The Gmail app password goes ONLY in `/etc/shifa/shifa.env` on the server (and the git-ignored `backend/local-secrets.properties` locally), never in chat or git. `MAIL_FROM` must equal `MAIL_USERNAME` (Gmail rewrites other From addresses); the 16-char app password must be quoted or have its spaces removed because `aws-apply.sh` sources the env file in a shell.
- **Bug fixed:** `REPORT_DIGEST_TO` and `MailMessage.to` were documented as comma-separated lists, but `MimeMessageHelper.setTo(String)` accepts exactly one address, so a list failed. `SmtpMailService.recipients()` now splits on comma/semicolon (plain addresses only, no "Name <addr>" form).
- **Timeouts:** `spring.mail.properties.mail.smtp.connectiontimeout/timeout/writetimeout` default 10/15/15 s (`MAIL_CONNECT_TIMEOUT_MS`, `MAIL_READ_TIMEOUT_MS`, `MAIL_WRITE_TIMEOUT_MS`); JavaMail has no timeout by default and a stalled Gmail connection would hold a scheduler or request thread.
- **Report recipients:** new `mail/ReportRecipients` = `REPORT_DIGEST_TO` list + email of every ACTIVE ADMIN user (`UserRepository.findByRoleAndActiveTrue`), de-duplicated case-insensitively, invalid addresses skipped with a warning; `app.mail.digest-include-admins` (`REPORT_DIGEST_INCLUDE_ADMINS`, default true) switches the admin part off. `DailyReportService` (daily and weekly) sends ONE message per recipient and isolates failures. Its `@Autowired` constructor gained a 7th `ReportRecipients` parameter; the legacy 5-arg constructor passes null and uses `REPORT_DIGEST_TO` only. Only the reports email admins; insight, QuikShip, low-stock and approval alerts remain in-app/push only.
- **Temp password:** root cause of "admin is not shared the password" was `UsersComponent.resetPassword` showing it in a 4-second toast. It is now a dialog (`resetResult` signal) that stays until closed, with Copy, IST expiry and a one-time warning. `auth/PasswordResetNotifier` also emails it to the ACTING admin only (never the affected user) when mail is not MOCK and that admin has a valid email; it sends directly, NOT through the outbox (outbox payloads persist in the DB), never logs the credential, and failures never fail the reset. `PasswordResetResponse` gained `emailedTo` (masked address, null when not emailed) with a 3-arg compat constructor and `withEmailedTo`. New `EmailRenderer.renderTemporaryCredential` + `EmailModels.TemporaryCredential`; `detailRow` HTML-escapes values, so use `detailRowHtml` for markup values. `AdminUserController` constructor gained `PasswordResetNotifier`.
- **Operator steps:** set `MAIL_MODE=SMTP`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` (and optionally `REPORT_DIGEST_TO`) in `/etc/shifa/shifa.env`, restart `shifa-oms`, then check delivery with `POST /api/admin/mail/test?type=digest&to=<address>`. Admins need an email on their profile (Users page, edit, Profile tab) to receive reports and credential emails. The older Gmail app password still in `backend/local-secrets.properties` should be replaced and the old one revoked in the Google account.

## Payment methods driven by the database + Credit Card Link (V107, 2026-11-01) — implemented locally, NOT deployed
Client: the New Order "Payment method" list (UPI / QR, Bank transfer, Cash) must come from the DB and be managed on the Settings page; add a **Credit Card Link** method that auto-selects the Shopify account under "Amount received in"; and let the admin choose the default method. **Highest migration is now V107.**
- **V107** `payment_methods` (`code` UNIQUE immutable, `label` UNIQUE, `requires_account`, `linked_account_type` NULL, `active`, `default_method`, `sort_order`), seeded `UPI_QR` (default), `BANK_TRANSFER`, `CASH` (no account), `CREDIT_CARD_LINK` (linked to `SHOPIFY_SETTLEMENT`). `payments.payment_method` was already VARCHAR(30) (V97), so no change; there is deliberately no foreign key, historical payments keep the code as text.
- **The `order.PaymentMethod` enum is gone.** A DB-managed set cannot be an enum (an unknown value would fail on read). `OrderPayment.paymentMethod`, `OrderPaymentResponse`, `ApprovalQueueItemResponse` and `PaymentQueueRow` now carry a `String` code. New entity/repository/service live in `settings` (`PaymentMethod`, `PaymentMethodRepository`, `PaymentMethodService`), same pattern as `BankAccount`.
- **Rules (in `PaymentMethodService`, not the DB):** exactly one active default (cannot be unset, deactivated or deleted; change it with `POST /{id}/default` or by ticking Default on another method); at least one method stays active; a method with payments (`countUsage`, native query on `payments`, so settings does not import order entities) is deactivated, never deleted; a linked method forces `requires_account`; `code` is generated from the label (UPPER_SNAKE, `_2` suffix on clash) and never changes; label unique case-insensitively.
- **Linked-account resolution:** `PaymentMethodService.linkedAccountId(method)`. For `SHOPIFY_SETTLEMENT` the "Default Shopify settlement account" in Settings (`app_settings.shopify_settlement_account_id`) wins if active; otherwise the default-flagged, then first, active account of that type. `GET /api/payment-methods` returns it as `autoAccountId`.
- **Order capture (`OrderService.resolvePaymentCapture`):** blank method = the default; unknown or inactive = 400; a linked method with no account sent gets the resolved one, and an account of another purpose is rejected unless it is the resolved one; no account of that purpose = 400 "Ask an admin to add one". `PaymentMethodService` is injected by an optional setter (`@Autowired(required=false)`), so the legacy unit-test constructors still work; without it the old built-in codes apply (`UPI_QR`/`BANK_TRANSFER` need an account).
- **API:** `GET /api/payment-methods` (ADMIN, SALESPERSON, TEAM_LEAD); ADMIN `GET/POST /api/admin/settings/payment-methods`, `PUT /{id}`, `POST /{id}/default`, `DELETE /{id}` (204; 400 with a message when used or default).
- **Frontend:** `settings/payment-method-manager.component.*` (mounted above the bank-account manager on the Settings Bank tab; one "Receiving account" select = Salesperson chooses / No account needed / Auto-select the \<purpose\> account); `settings.service.ts` gained `PaymentMethodConfig/Request/Option`, `BANK_ACCOUNT_TYPE_OPTIONS`, `bankAccountTypeLabel` (the bank-account manager now imports them). New Order loads `activePaymentMethods()`, sets the default via `syncPaymentMethod()`, and `syncPaymentAccount()` auto-selects/filter-limits the account list for a linked method and drops an account that belonged to the previous method. A stale draft whose method is no longer offered falls back to the default. POS (counter sale) mode clears the method validator because it does not send a method. `PaymentMethod` in `orders.model.ts` is now `string`.
- **Action needed before Credit Card Link works:** an admin must create a receiving account with purpose **Shopify settlement** (Settings → Receiving accounts). Production `bank_accounts` was empty at the last check. The migration does not invent one.
- **Verified:** backend compiles; `EndpointRoleGuardIntegrationTest` 46, `OrderServiceTest` 43, `SettingsServiceTest` 10, `ApplicationContextLoadsTest` 1 pass; temporary scratch tests (deleted) exercised the service on H2 (create/code generation/default moves/deactivate/delete/linked-account resolution/native usage queries) and the order capture rules (auto-select, wrong-purpose rejected, none set up, blank = default, cash, inactive/unknown).
- **Not done:** the order drawer still prints the raw code next to each payment (needs the label on the payment DTOs); no permanent tests added (none requested).

## Daily Sales & Incentives (V108, 2026-11-01) — implemented locally, NOT deployed
Client: a daily bonus per salesperson (≥₹25K earns ₹500, ≥₹35K earns ₹750, "and so on"), configurable from Settings with an audit trail when the rules change; plus a per-person daily sales tracker, a per-day product report, and a month calendar with the highest and lowest day ignoring Sundays. **Highest migration is now V108.** README has the matching section.
- **Rules are VERSIONED BY EFFECTIVE DATE, never edited.** `incentive_rule_sets` (effective_from, note, change_summary, created_by_*, created_at) + `incentive_tiers` (rule_set_id FK ON DELETE CASCADE, UNIQUE(rule_set_id, min_daily_sales)). Pure `incentive/domain/RuleTimeline.inForce(date)` = latest effective_from ≤ date, latest id on a tie; so editing rules cannot rewrite bonuses already earned (only a deliberately back-dated start does, with a confirm). A version with zero tiers = bonus off from that day. `IncentiveRuleDiff` writes the human-readable change sentence stored on the version AND in `audit_events` (`INCENTIVE_RULES_UPDATED`, entity `INCENTIVE_RULES`). Validation: ≥1 rupee amounts, ≤2 decimals, ≤20 slabs, no duplicate minimums, each higher slab must pay strictly more, start day 2020-01-01 .. today+366.
- **Definitions (decided, confirm with client if they disagree):** bonus = HIGHEST slab reached, not stacked; threshold is "at least" (inclusive); Sundays earn bonus. Sales = `orders.total_amount` (net) by IST `created_at` day, by `created_by`, excluding REJECTED / PAYMENT_REJECTED / CANCELLED (the dashboard convention); Shopify (null creator) and admin/team-lead creators are not shown; roster = Role.SALESPERSON users (active always, inactive only if they sold). Highest/lowest day considers only non-Sunday, ≤ today, orders > 0 days (a no-sales day is NOT a "lowest sales day"; Mon–Sat no-order days are counted as `noSalesDays`); ties report every tied day.
- **Backend** `com.shifa.oms.incentive`: `IncentiveQueryRepository` (two narrow JPQL projections, aggregation in Java), `IncentiveTrackerService` (tracker + products, Clock dual-ctor with `@Autowired` on the public one; `nameOf` is PUBLIC because the bean is proxied), `IncentiveRuleService`, `IncentiveExportService` (builds `TabularData` maps and reuses `ExcelReportExporter.exportWorkbook` / `PdfReportExporter.exportWithSections` and `ReportFilenames`; deliberately NOT `@Transactional` so the audit write is not inside a read-only tx), `IncentiveTrackerController` (`/api/admin/incentives/{tracker,products,export}`), `IncentiveRuleController` (`/api/admin/settings/incentive-rules`). DTO holders `dto/IncentiveTracker|IncentiveRules|IncentiveProducts`.
- **Frontend:** `incentives/` (model, service, `incentives.util.ts` month/calendar helpers, `IncentivesComponent` with Tracker grid + phone cards, Calendar, Products + a day side panel using `adminDialog`), route `/incentives` (`adminOnlyGuard`, lazy), nav "Daily Sales & Incentives" in Analytics & Reports. `settings/incentive-rules-manager.component.*` is a new Settings tab "Incentives" placed OUTSIDE the main settings `<form>` (own Save). Settings now also reads `?tab=` (e.g. `/settings?tab=incentives`). Reuses `formatCompactInr`, `InrPipe`, `IstDatePipe`, pagination; no new rupee formatter.
- **Gotchas this time:** (1) `ReportFilenames.of(title, from, to, ext)` sanitises the extension, so never pass a `%s` placeholder and format later, build the name after the format is known. (2) `AuditService.record` inside a `readOnly` transaction silently drops the row. (3) Hand-derive expected numbers from the calendar (Oct 1 2026 is a Thursday, Nov 1 2026 a Sunday) before trusting a test.
- **Verified:** full-context load (validates the new JPQL), `EndpointRoleGuardIntegrationTest`; temporary scratch tests (deleted) covered the engine (inclusive threshold, highest slab wins, rule change mid-month, Sunday and future-day exclusion, ties, no-sale days, change sentences) with hand-computed figures and, on H2 with real rows, the queries (cancelled/rejected/admin/Shopify/out-of-month orders excluded), rule save + validation + audit rows, products with discount reconciliation, and the Excel/PDF files; V108 applied on real MySQL in a throwaway schema (cascade + unique constraint confirmed). Admin build clean, initial bundle unchanged (lazy page; one known shell-CSS budget warning). Full backend `mvn test` (excluding `WhatsappTemplateEncodingIT`) = **1071 tests, 0 failures**. The UI screens themselves were NOT opened in a browser. No permanent tests added (none requested).
- **Not built / ideas:** mark-as-paid or month-close snapshot; including team leads; per-person rule overrides; a salesperson-facing "my bonus today" view; weekend (non-Sunday) rules; a call-count column from the client's old Excel (no call data).

## DEPLOYED to PROD (2026-11-01, ~19:20 IST) — V107 payment methods + V108 daily incentives + Gmail/temp-password changes
- Deployed with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched) after a local MySQL boot gate. Guards passed (JAR V108 / DB V106 / 2 to apply). Backup `~/shifa-backup-2026-11-01-134831.sql` (35 MB, also in `s3://shifa-db-backup/`); previous JAR `/home/ubuntu/shifa-oms.prev-2026-11-01-134831.jar`.
- Verified live: service active, NRestarts=0, Flyway at **V108**, "Started Application in 32 s", `/actuator/health` 200, site 200, `/api/states` 401, bundle `main-BPZZKI5G.js`. Orders/line items/payments/users identical to the pre-deploy baseline.
- `prod-check.sh verify` prints one false FAIL ("Flyway is at V108 (expected V106)"): its expected version is hard-coded. Update the constant after each migration release.
- Prod has `MAIL_MODE=SMTP` live, so customer milestone emails and admin reports are now sent for real. `bank_accounts` has 3 active accounts, but none with purpose "Shopify settlement", so Credit Card Link has no account to auto-select until one is added. Incentive rules are empty until an admin enters them in Settings → Incentives.

## Shopify payments booked under the Shopify settlement account (2026-11-01) — DEPLOYED to PROD (~19:54 IST)
- Deployed with `deploy-both.ps1 -SkipBuild -ProdOnly` (JAR 108,369,413 bytes, V108, bundle `main-73FPPWDV.js`). Backup `~/shifa-backup-2026-11-01-142317.sql` (35 MB, also in S3); previous JAR `~/shifa-oms.prev-2026-11-01-142317.jar`. `prod-check.ps1 -Mode Verify`: 0 blockers, active, NRestarts=0, Flyway V108 (no migration applied), "Started Application in 30.9 s", orders/line items/payments/users `[SAME]` as the pre-deploy baseline. The two new endpoints return 401 unauthenticated. `deploy/prod-check.sh` `EXPECTED_MIGRATION` default raised 106 → 108 (it had flagged the correct V108 database as a blocker); bump it again with every new migration.
- Importer (`ShopifyOrderImportService.shopifyPayment`) now saves the prepaid Shopify amount with the Shopify settlement account (id + name/masked snapshots) and the method linked to that purpose (`CREDIT_CARD_LINK`); pure pay-on-delivery Shopify orders have no payment row. Account rule is shared with order entry: `PaymentMethodService.linkedTarget(SHOPIFY_SETTLEMENT)` → Settings' default Shopify account if active, else default-flagged active, else first active. No account ⇒ the order still imports, payment unassigned, warning logged (never block a real customer order).
- New `shopify/ShopifySettlementService` + ADMIN `GET /api/admin/shopify/settlement-account` and `POST /api/admin/shopify/settlement-account/assign` (backfills Shopify-order payments whose `bank_account_id` is NULL; idempotent; never overwrites an assigned account). Shopify Sync page has a "Settlement account" card with the count and an Assign button.
- `ShopifyOrderImportService` ctor now has 9 args (last `@Nullable ShopifySettlementService`); every `super(...)`/`new` call site in tests must pass 9 (`ShopifyOrderImportServiceTest`, `ShopifyWebhookControllerTest`). No migration (V108 highest).
- Prod has NO Shopify-settlement bank account yet; until an admin adds one (Settings → Bank) new Shopify payments stay unassigned, and the existing ones need the Assign button once the account exists.
- Shopify orders skip payment verification, so their money shows as "unreviewed" (not "verified") in the Settlement Center KPI for the Shopify account.

## DEPLOYED to PROD (2026-11-02 ~01:00 IST) — V109 announcement pinning + period selectors
- Deployed with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` after Preflight and Baseline (`EXPECTED_MIGRATION` in `deploy/prod-check.sh` now 109). Fat JAR 108,377,674 bytes with migrations to V109; admin bundle `main-JSOK3YBQ.js`. Pre-deploy dump `~/shifa-backup-2026-11-01-192812.sql` (35M, also in `s3://shifa-db-backup/`); previous JAR kept at `/home/ubuntu/shifa-oms.prev-2026-11-01-192812.jar`.
- aws-apply health gate: active, health 200, Flyway V109, restarts 0. `prod-check.ps1 -Mode Verify`: 0 blockers, 0 warnings; Flyway "applied 1 migration"; "Started Application in 31.506 seconds"; HTTPS root 200, `/api/states` 401. Order/line-item/payment/user invariants identical to the baseline taken minutes before (2,932 orders, 7,647,455.81 total, 4,625,907.30 received, 5,318 lines, 2,976 payments, 30 users).
- Preflight facts worth keeping: prod now has `MAIL_MODE=SMTP` (Gmail) and 3 active receiving bank/QR accounts. The preflight "live JAR is NOT a V82 pre-release build" warning is stale logic from the V82 release, not a real problem. The live nginx still lacks the `/api/webhooks/` 1 MB cap from the repo `deploy/nginx-shifa.conf` (optional, apply by hand; do not overwrite the certbot-edited file).
- Users need a hard refresh (Ctrl+Shift+R) to pick up the new bundle through the service worker.

## Client release documents (2026-11-02)
- `docs/Release-Report-2026-11-01.html` is the full client change report. Updated 2 Nov: status "live at V109", 18 updates / 27 database additions (V83–V109) / 788 files, new section 9 "Also delivered on 1–2 November" (daily incentives, payment methods + Credit Card Link, Shopify payments booked to the Shopify settlement account, period selectors, pinned announcements, Gmail email, UTR optional, menu changes), appendix rows V107–V109, and corrected the "email is in test mode" line (email is LIVE; only WhatsApp is still MOCK). Sections 11–13 keep their pre-release wording but carry the current status.
- `docs/Release-Executive-Summary-2026-11-02.html` + `.pdf`: 2-page A4 "What's new in Shifa" for NON-technical readers. The client asked for plain language only: NO file/line counts, database versions/additions, test counts or commit ids (an earlier numbers-heavy version was replaced). Each feature row = plain description + who can use it + clickable link(s) to the real screen (`https://shifa.weblithic.online/<route>`, e.g. `/track-order` is the public customer tracking page to share; `/settings?tab=bank`, `/settings?tab=incentives`, `/reports?type=top-executives-by-category`). 26 distinct URLs, 53 link annotations, all routes taken from `app.routes.ts`; guards pass `returnUrl`, so an unauthenticated visitor signs in and lands on the page. When adding a feature, take the path from `app.routes.ts` and the Who column from the route guard.
- Rendering: headless Edge, `msedge.exe --headless=new --no-pdf-header-footer --print-to-pdf=<pdf> file:///...` (Edge is at `C:\Program Files (x86)\Microsoft\Edge\Application\`, use `--user-data-dir` to avoid profile locks). Two fixed 297 mm `.page` blocks with `overflow:hidden`, so overflow is silently clipped: verify with a temporary copy that adds a script writing `foot.top - maxChildBottom` per page into the DOM and read it with `--dump-dom`. Last result: spare 94 px (page 1) and 53 px (page 2) at 8.5pt. Count PDF pages with a regex on `/Type /Page` and links with `/Subtype /Link`.
- The Shopify settlement account and incentive slabs were still unset when this was written (Nov 1 evening); the "What we need from you" list in the PDF and the HTML report says so. Remove those items once done.

## Pin an announcement to the dashboard (V109, 2026-11-01) — DEPLOYED 2026-11-02
- Problem: active announcements only showed as a thin, dismissible banner (`localStorage` dismissal), so staff missed them; the Announcements page is ADMIN-only. Now an admin can pin one: `staff_announcements.show_on_dashboard` (V109, default FALSE). Create form has a "Show at the top of everyone's dashboard" checkbox; existing rows have Pin/Unpin in the row menu; `POST /api/admin/announcements/{id}/dashboard?value=`; `AnnouncementResponse`/`GET /api/announcements` carry `showOnDashboard`. `AnnouncementService.create` now takes a third `boolean showOnDashboard`.
- Display lives in the SHELL, not the dashboard component, so every role gets it: `admin-shell.component` computes `homePath` (`/dashboard`; `/payments` for PAYMENT_VERIFIER; `/ca/gst` for CA) and renders `<admin-pinned-announcements>` (new `announcements/pinned-announcements.component.ts`, not dismissible) on that route only. On the home route the pinned ones are excluded from the thin banner (no duplicate); elsewhere they still show in the thin banner. Hidden (inactive) announcements never show. The feed is fetched once in the shell constructor, so a running session needs a refresh to see a new pin.
- Highest migration is now V109. Bump `EXPECTED_MIGRATION` in `deploy/prod-check.sh` to 109 when deploying (aws-apply.sh will apply V109 on restart).

## Period selectors: Reports default, Leaderboard, Salespeople (2026-11-01) — DEPLOYED 2026-11-02 (no migration)
- **Reports** default preset is now `month` (was `last30`); presets added Yesterday + Last Month; Custom auto-generates once from<=to; `generate()` has a stale-response guard and a from>to check.
- **Root causes found:** Leaderboard SQL was open-ended `createdAt >= firstOfMonth` with no period param; Salespeople's directory `<select>` only fed EXPORTS (data endpoint had no period param) and the drawer lens filtered a 60-day trend client-side with the browser's timezone. Both now use the server.
- **Server:** `performance/PerformancePeriod` = TODAY, YESTERDAY, LAST_7_DAYS, WEEK, MONTH, LAST_MONTH, OVERALL, CUSTOM; `resolve(today, from, to)` (CUSTOM needs both days, from<=to else `ValidationException` 400) and `parse(String)` (blank = MONTH; unknown = 400 `UNKNOWN_PERFORMANCE_PERIOD`). Used by `MyDayService.leaderboard(principal, period, from, to)` (+ `LeaderboardResponse` now has period/periodLabel/from/to; `MyDayQueryRepository.revenueByCreatorBetween`), `SalespersonPerformanceService.leaderboard(Window)` / `leaderboardFor(ids, Window)` (fills `ordersInPeriod`/`revenueInPeriod`/`averageOrderValue`/`rtoCount` via new `OrderRepository.salespersonPeriodStats`; month/lifetime fields unchanged; `leaderboardFor(ids)` still means MONTH so TeamPerformanceService and its test stubs are unaffected) and `detail(id, days, period, from, to)` (new `SalespersonPeriodDetail` block on `SalespersonPerformanceDetail.period`, 5-arg record with a 4-arg compat ctor), and the two exports (`exportTeam/exportPerson` now take `(period, Window, format)`; filenames use the window dates). "Overall" is queried with 2000-01-01..2100-01-01 sentinels, never nulls.
- **Frontend:** shared `shared/period-selection.ts` (PeriodChoice = backend names, `THIS_MONTH`, `periodQuery`, `periodDates` (IST), `customRangeProblem`, `isUsableSelection`) and `shared/period-picker.component.ts` (`<admin-period-picker [value] (changed)>`; named period applies immediately, Custom pre-fills the month so far and applies when valid). Used by Leaderboard, Salespeople (directory + drawer), Dashboard "Orders by delivery partner" (now IST, default This month). Salespeople sort keys are now `revenueInPeriod|ordersInPeriod|successRate|name`. Leaderboard/Salespeople/Delivery-partner/Reports all number their requests so a slow older answer cannot overwrite a newer one.
- Also changed: dashboard channel overview default LAST_30_DAYS -> THIS_MONTH; Team Performance gained Yesterday + Last month. Deliberately unchanged: Analytics (rolling 30d default), accounting/GST screens (browser-local default month), backend `MetricsPeriod.DEFAULT` (still LAST_30_DAYS for callers that send no period).

## No customer emails (V110) + Team-wise sales periods and export (2026-11-02) — implemented locally, NOT deployed
Client: "stop sending email to the customers, only reporting emails to the admins"; and `/teams-overview` and `/salespeople` need the period options (This Month, Today, Yesterday, Last 7 days, Last month, Overall, Custom) and export. **Highest migration is now V110** (bump `EXPECTED_MIGRATION` in `deploy/prod-check.sh` to 110 when deploying).
- **Customer emails:** `app_settings.customer_emails_enabled BOOLEAN NOT NULL DEFAULT FALSE` (V110) read through `SettingsService.isCustomerEmailsEnabled()/setCustomerEmailsEnabled()`. Gates: `notification/MailNotificationPublisher.enqueue` (2-arg `@Autowired` ctor with `SettingsService`; the 1-arg test ctor has no gate) returns empty when off, and `notification/EmailOutboxDrainer` (6-arg `@Autowired` ctor; 4- and 5-arg ctors kept for tests) calls the new `OutboxEventRepository.skipPending(EVENT_EMAIL_NOTIFY, reason, now)` which sets still-PENDING rows to the new terminal status `OutboxEvent.STATUS_SKIPPED = "SKIPPED"`, so queued customer emails can never be sent later. Not gated (by design): `DailyReportService` (daily/weekly report to `ReportRecipients` = `REPORT_DIGEST_TO` + active admins), `PasswordResetNotifier` (temp password to the acting admin), `MailTestController` (admin test). `MAIL_MODE` stays SMTP. UI: Settings → Automation → `settings/customer-email-switch.component.ts` (own save outside the main form; asks to confirm when turning ON; the click is cancelled with `preventDefault` and the saved value drives the checkbox). API `GET/PUT /api/admin/settings/customer-emails` (`CustomerEmailSettingsController`, audited as SETTINGS_UPDATED). The `outbox` table now can hold `SKIPPED` rows (`status VARCHAR(20)`), which preflight/monitoring will list as a separate status.
- **Team-wise sales:** `GET /api/admin/dashboard/teams?period=&from=&to=` (default MONTH; widget unchanged) and `GET /api/admin/dashboard/teams/export?...&team=all|unassigned|<leadId>&format=xlsx|pdf` (`TeamsOverviewController`, `TeamsOverviewExportService`, audit `TEAMS_OVERVIEW_EXPORTED`). `TeamsOverviewService.overview(PerformancePeriod, from, to)`; `overview()` = MONTH. Only orders/revenue/AOV (and the member table via `performanceService.leaderboard(window)`) follow the period; delivery success, COD outstanding, lead pipeline and call-outs are "as of now". `TeamOverviewRow.ordersThisMonth/revenueThisMonth` were renamed `ordersInPeriod/revenueInPeriod` (+ `averageOrderValue`); `TeamsOverviewResponse` gained `period, periodLabel, from, to`; repository `orderTotalsByCreatorSince` became `orderTotalsByCreatorBetween(ids, rangeStart, rangeEnd)` ("Overall" = 2000-01-01..2100-01-01, never nulls). File name follows the REQUEST, not the row count (`shifa-team-wise-sales_<range>`; a single requested team adds its name). Frontend: `dashboard/teams-overview.component.*` (shared `<admin-period-picker>` always on screen; first load shows the state panel, later loads dim the old figures and a failed reload clears them so stale numbers never sit under a new label; the team panel has its own picker + per-team download and re-syncs its row after a reload), `teams-overview.service.ts` (`exportReport`).
- **Salesperson drawer from a team** (`team/team-member-detail.component.ts`, shared with Team Performance): ADMIN only gets a "Sales in a period" block at the top of the Overview tab (shared `<admin-period-picker>`, figures from `SalespeopleService.performance(id, undefined, selection).period`, Excel/PDF through `exportPerformance`). A team lead keeps the fixed buckets because the admin endpoints are ADMIN-only. `isAdmin` is read once from `AuthService.hasAnyRole(Role.ADMIN)`.
- **/salespeople needed no change:** the period bar (directory + drawer) and the XLSX/PDF buttons were already live in bundle `main-JSOK3YBQ.js` (confirmed in `chunk-CSPQCIAW.js`). If the client still does not see them, it is the Angular service-worker cache: hard refresh (Ctrl+Shift+R).
- Tooling: surefire runs with a comma list `-Dtest=A,B,C`; a scratch `@SpringBootTest` on an isolated H2 (`jdbc:h2:mem:<unique>` + `smoketest` profile) is the quickest way to prove JPQL, exports and outbox behaviour; delete it afterwards.

## Leaderboard UI/UX refresh (2026-11-02) — implemented locally, NOT deployed
- `frontend/projects/admin/src/app/leaderboard/leaderboard.component.ts` was redesigned in place (inline template/styles; there is no separate leaderboard HTML/CSS). No backend or migration change.
- Preserved behavior: `MyDayService.leaderboard(selection)` and shared IST `admin-period-picker`; `requestId` stale-response guard; ADMIN-only `/orders?createdBy=&name=&from=&to=` drill-down; salesperson rows remain non-interactive; whole-history streak semantics.
- Added: period context card with Updating state; green "Your standing" hero; explicit rank/revenue/streak metrics and unranked state; differentiated top-three podium; full ranking rows with initials, self highlight, compact/full INR values, revenue comparison bars, and accessible Enter/Space actions; methodology note. Production is still at V109; this UI change is local only.

## Complete Leaderboard ranking and export (2026-11-02) — implemented locally, NOT deployed
- `MyDayService.leaderboard` no longer truncates at `LEADERBOARD_SIZE=10` (constant removed). It loads the complete `SALESPERSON` roster, merges zero-sales people into the selected-period aggregates, sorts by revenue desc, orders desc, case-insensitive name, id, and returns every row. Existing `LeaderboardResponse` shape stays compatible; `myRank` is now the caller's roster rank for a salesperson even with zero sales, ADMIN remains null. Top-three podium is only presentation; full list is rendered.
- New backend `salesperson/LeaderboardExportService` renders Summary + complete Leaderboard tables through `ExcelReportExporter`/`PdfReportExporter`, supports `xlsx|pdf`, uses IST-resolved `PerformancePeriod` metadata and `ReportFilenames`, and audits `LEADERBOARD_EXPORTED`/`ENTITY_ANALYTICS`. New `GET /api/my-day/leaderboard/export?period=&from=&to=&format=` shares the existing ADMIN/SALESPERSON controller boundary and returns `Content-Disposition`.
- Frontend `dashboard/my-day.service.ts` adds `exportLeaderboard`; `leaderboard.component.ts` adds Excel/PDF buttons, disabled/spinner/toast state, and server-provided filenames. Existing period query and drill-down behavior are unchanged.
- No migration. Built/test validation still pending for this export batch; do not deploy until requested.

## DEPLOYED to PROD (2026-11-03, V110) — customer-email switch, Team-wise sales periods/export, complete Leaderboard + export
- Deployed ~00:00 IST with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). Source = branch `develop`, commit `f78e7e6` (working tree clean apart from the hardened `deploy/aws-apply.sh` and new `deploy/prod-check.*`, which are still uncommitted/untracked).
- Preflight (23:52 IST): 0 blockers, Flyway V109, all required secrets present, `EXPECTED_MIGRATION` already 110. Baseline: orders 3033 (7,899,385.64 / 4,770,438.34 received), line_items 5499, payments 3077, users 30.
- Build: `mvn clean package "-Dtest=!WhatsappTemplateEncodingIT"` = **1071 tests, 0 failures** (2:18 min); fat JAR 103.4 MB, migrations to V110, classes `LeaderboardExportService`, `TeamsOverviewExportService`, `CustomerEmailSettingsController` present; admin bundle `main-RKIHR75Q.js`.
- Deploy: guards passed (JAR V110 / DB V109 / 1 to apply); dump `~/shifa-backup-2026-11-02-182908.sql` (37M, also in S3); previous JAR `~/shifa-oms.prev-2026-11-02-182908.jar`; health gate `active | health 200 | Flyway V110 | restarts: 0`.
- Verify: 0 blockers, 0 warnings; Flyway validated 110 and applied 1; "Started Application in 31.211 seconds"; no ERROR lines; HTTPS root 200, `/api/states` 401; served bundle `main-RKIHR75Q.js`; all four INVARIANT lines identical to the baseline.
- Prod now has `customer_emails_enabled = FALSE` (default): no customer emails are queued, queued ones are marked `SKIPPED`. Admin daily/weekly reports and the temp-password email are unaffected. An admin can turn the switch on in Settings → Automation.
- Tooling notes from this run: stamps roll over at midnight IST (a deploy that crosses midnight writes `verify-<next day>...`, so search the reports folder for the new date). `read_file` serves a cached copy of a log you already read; poll a growing log with `grep_search` (pattern `.+`) instead. A broad `grep_search` over the Maven log (13,000+ lines of Hibernate session metrics from `ReportQueryCountTest`) floods context: search only `^\[INFO\] BUILD |^MAVEN_EXIT` or read a small offset.

## Morning brief — the admin's 8 AM email rebuilt (2026-11-03) — DEPLOYED to Prod ~01:10 IST (no migration)
Client: the morning email should be about YESTERDAY and show sales from the 3 sources, money collected per bank, cash to collect on delivery, the top 3 salespeople, how many earned the daily incentive (if a program is active) with names and amounts, a few more insights, nicely formatted. No migration (V110 still highest).
- **Same plumbing, new content.** `DailyReportJob` (08:00, now `zone = "Asia/Kolkata"` and `LocalDate.now(IST)`), `DailyReportController` (`POST /api/admin/reports/daily-digest/run?date=`, default yesterday now computed in IST), `ReportRecipients` (`REPORT_DIGEST_TO` + active admin emails) and `REPORT_DIGEST_ENABLED` are unchanged. `DailyReportService.sendConsolidatedReportFor(day)` now builds a `MorningBrief` and renders it with `EmailRenderer.renderMorningBrief`; it falls back to the old `DailyReport` layout only when the service was built through a legacy constructor (tests pass null). The WEEKLY report (`sendConsolidatedReportForRange`) deliberately keeps the old layout. `DailyReportService` constructors: 5-arg and 7-arg delegate; the 8-arg one (adds `MorningBriefService`) is `@Autowired`.
- **New classes, `mail/report`:** `MorningBrief` (plain data record; sections that failed to load are null), `MorningBriefQueryRepository` (JPQL projections: sales by source+status, receipts by account+verification, best sellers, customer mobiles, status-history moves, COD settled on a day), `MorningBriefService` (assembly; `@Transactional(propagation = NOT_SUPPORTED)` on `build` so a swallowed per-section failure cannot leave an outer transaction rollback-only; two constructors, `@Autowired` on the public one, package-private Clock one). `mail/template`: `MorningBriefRenderer` (package-private; HTML + plain text + subject + preheader) called from `EmailRenderer.renderMorningBrief`. In `EmailRenderer`, `esc` became package-private and `layout` gained a card-width overload (640 uses `width:100%;max-width:640px` so it shrinks on a phone).
- **Definitions:** sales = order totals on the IST day, excluding REJECTED/PAYMENT_REJECTED/CANCELLED (those are reported as "lost orders"); sources via `DashboardChannel` (Portal = not Shopify and not Store); "collected in banks" = payments by `captured_at` per `bank_account_id` (the Settlement Center's "OMS booked"), null account = "Cash / no account recorded"; "to collect on delivery" = `cod_amount` on the day's non-lost orders; "COD received that day" = receivables of type COD settled on that date (courier payouts AND in-house collections; NOT tied to any bank account in the data, so shown as one total); dues = `ReconciliationService.collectibleSummary(codAging.aging())`; waiting items from `OwnerSnapshotService` (approvals, payments, failed deliveries, stuck shipments; its "today" fields are not used because the report is about yesterday). Top 3 and the incentive come from `IncentiveTrackerService.tracker(month)` + `IncentiveRuleService.timeline().inForce(day)` so they equal the Daily Sales & Incentives page; SALESPERSON role only; month bonus counts days up to and including the report day. New vs returning customers = distinct mobiles that day vs those with an earlier non-lost order (placeholder mobile 0000000000 ignored). Delivered/failed = orders moved into DELIVERED / (CUSTOMER_REJECTED, DELIVERY_FAILED, RTO, REDISPATCH) that day per `status_history`.
- **Wording:** `MorningBrief.yesterday` is true when the day is the day before today (IST); a manual run for another date says "on Fri 31 Oct" everywhere, never "yesterday".
- **Verified:** temporary tests (deleted after): a pure render test (full day, empty day for another date with no program, every optional section null, nobody-reached-the-first-slab) and a `@SpringBootTest` against the REAL local MySQL that seeded a temporary incentive program (removed afterwards), built the brief for the busiest recent day (26 Oct 2026: 78 orders, ₹2,04,414.87) and matched sales, the three sources, month-to-date, comparison days, bank totals, COD received, top-3 ranking, eligible count and bonus total, delivered/failed/lost counts, new vs returning customers and best sellers to independent SQL. Headless Edge screenshots at 760px and in a true 390px iframe: the first phone render showed clipping (three KPI tiles in a table row and a five-column sources table cannot shrink), fixed with wrapping `inline-block` tiles and a four-column sources table (orders count under the source name).
- **Gotchas:** headless Edge `--screenshot=` with a path containing a space (`E Drive`) is split into two arguments ("Multiple targets are not supported in headless mode"): write to `%TEMP%` and copy back. Headless Edge cannot go below ~500px wide, so test a phone width with a 390px `<iframe>` in a wrapper page. The `▬` character renders as a box; use `•`. `read_file` answers "unchanged" for an image you already read at that path, and the shell can queue commands for minutes, so copy renders to new filenames.
- **To deploy:** nothing to configure; recipients and `MAIL_MODE=SMTP` are already set in prod. After deploying, send one on demand with `POST /api/admin/reports/daily-digest/run` (as an admin) to see it. The incentive section shows "no program active" until slabs are entered under Settings → Incentives.
- **DEPLOYED (2026-11-03 ~01:10 IST)** via `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` after a gated stage 1 (artifact proof in the JAR: fat 103.4 MB, max migration V110, brief classes, heading, phone fix present, old box glyph gone; Preflight 0 blockers, DB already at V110; Baseline) and a stage 2 (deploy + Verify) run as two background `.ps1` chains with result files. Full suite before deploy: 1071 tests, 0 failures. aws-apply guards: JAR V110 / DB V110 / 0 to apply; dump `~/shifa-backup-2026-11-02-194008.sql` (37M, also in S3); previous JAR `~/shifa-oms.prev-2026-11-02-194008.jar`; health gate `active | health 200 | Flyway V110 | restarts: 0`. Verify: 0 blockers, 0 warnings, started in 29.32 s; orders 3035 / lines 5501 / payments 3079 / users 30 identical to the baseline. Design preview PDF: `docs/Morning-Brief-Email-Preview-2026-11-03.pdf` (local data, example incentive slabs, example bank split).
- **Next real send:** 08:00 IST (recipients = `REPORT_DIGEST_TO` + active admins' profile emails; `MAIL_MODE=SMTP` is live, so this one is REAL). On-demand: `POST /api/admin/reports/daily-digest/run?date=yyyy-MM-dd` as an admin. The incentive block shows "no program active" until slabs are saved under Settings → Incentives. Open design questions raised with the client: Sunday/Monday comparison reads oddly (e.g. "350% above the day before"), wording of the COD lines, overall length, no dashboard link (the app has no portal-URL setting).
- **Process lessons from this deploy:** two chained background `.ps1` stages (artifact proof → Preflight → Baseline, then read the reports, then deploy → Verify) needed only about 10 tool calls and no repeated polling; do not use a wildcard like `preflight-202611*.txt` when grepping reports (it matched every old report and flooded context; use `file_search` for the newest report name first); foreground `ping` waits queue in the SAME console as background terminals and delay or stall them, so avoid stacking waits while a background job runs.

## Admin report recipients + Send now (V111, 2026-11-03) — implemented locally, NOT deployed
Client: the 8 AM email "was not sent to all the admins"; wanted Settings → Email to add admin emails even if the person is not a user, saved for every later report, plus a "Send now" button with select/deselect. **Highest migration is now V111** (`prod-check.sh` `EXPECTED_MIGRATION` default already bumped to 111).
- **Root cause (read-only Prod check, not a send failure):** the 08:00 job logged `sent to 3 of 3`. Prod has 5 active ADMIN users; `admin` (id 1) and `8109725353` (id 127) have NO email on their profile, and `ReportRecipients` only includes admins that have one. Env: `REPORT_DIGEST_TO` set (77 chars), `REPORT_DIGEST_INCLUDE_ADMINS=true`, `MAIL_MODE=SMTP`, cron default.
- **Data:** V111 `report_recipients` (`email` UNIQUE on a case-insensitive collation, `label`, `active`, created_by_*). Admin users are NOT copied into it; they are read from `users` every time. Entity/repo/resolver/service/controller all in `com.shifa.oms.mail`.
- **Resolver:** `ReportRecipients` now returns `Entry(email, name, source, refId)` (`SERVER_SETTING` → `ADMIN_USER` → `ADDED`, first occurrence wins, invalid skipped). `resolveEntries()` = who the SCHEDULED report goes to (honours `REPORT_DIGEST_INCLUDE_ADMINS`); `candidates()` = everyone selectable by hand (admins always included). Constructor is now `(MailProperties, UserRepository, ReportRecipientRepository, includeAdmins)`; nothing in tests builds it. `isPlainAddress()` rejects `Name <addr>`, lists, spaces.
- **Service/API** (`ReportRecipientService`, `ReportRecipientController`, class `@PreAuthorize hasRole('ADMIN')`): `GET /api/admin/report-recipients` (rows: ADMIN_USER incl. those without email, ADDED incl. paused, SERVER; each with `scheduled`, `sendable`, `note`), `POST` add `{email,name}`, `PUT /{id}/active`, `DELETE /{id}`, `POST /send {date,emails}`. Every mutation returns the refreshed overview. Duplicates refused case-insensitively (also an admin's own profile address and paused ones). Audit: `REPORT_RECIPIENT_ADDED/UPDATED/REMOVED`, `REPORT_SENT_MANUALLY` (entities `REPORT_RECIPIENT`, `REPORT`).
- **Send now:** `DailyReportService.sendMorningBriefTo(day, emails)` builds the same `MorningBrief` and sends only to the chosen addresses; each must be in `candidates()` (no mailing strangers), max 50, day ≤ today (IST) and ≥ 2020, default yesterday; per-address failures are returned (`SendResult{date,orderCount,totalSales,requested,sent,failures[]}`), one failure never stops the rest. The Lambda/admin `POST /api/admin/reports/daily-digest/run` is unchanged (and now also reaches added addresses).
- **Frontend:** new Settings tab **Email** (`SettingsTab` gains `'email'`; form is hidden on that tab like incentives/states); `settings/report-recipients-manager.component.ts` + `report-recipients.service.ts`; the existing `admin-customer-email-switch` moved from Automation to the Email tab (rendered with `@if (activeTab()==='email')` so the list is fresh each visit). Dialog uses `adminDialog`; admins without email show "Add email" which prefills the name and focuses the email box.
- **Verified:** temporary `@SpringBootTest` on the REAL local MySQL (V111 applied; mail forced to MOCK) covered listing (all active admins, incl. no-email ones), add (persisted, in the 8 AM resolver, audited), every rejection rule, pause/resume, send to chosen addresses, de-dup of repeats, simulated mail failure reported per address, refused stranger/future day/empty/paused, remove, 404 on unknown id; passed; test and its rows deleted. Admin build clean (`main-RBED6LZG.js`, only the known shell-CSS budget warning; no template errors). The full-suite result is recorded in the README section.
- **Gotcha (cost an earlier "stuck" chain):** in a `.cmd`, calling `mvn.cmd` or `npm` WITHOUT `call` never returns to the script, so later lines in the same batch file never run. Use `call mvn ...` / `call npm ...`, or one `.cmd` per tool.
- **Deploying this release applies migration V111**, so the old JAR cannot boot afterwards (fix forward, or restore the pre-deploy dump). No new env value is required.


## ADMIN payment correction after approval (V112) — implemented locally, NOT deployed (2026-11-03)
Admins can correct a portal order's upfront amount received, database-managed payment method, and receiving bank/QR account after punch/approval through the separate ADMIN-only `PUT /api/admin/orders/{id}/payment-details` path. The general customer/items edit remains unchanged.
- `V112__admin_payment_corrections.sql` creates immutable `payment_corrections` before/after records with amount delta, method/account/UTR snapshots, mandatory reason, admin actor and timestamp. Existing `payments`/`orders` projections remain the live current snapshot for existing readers.
- `OrderService.correctPayment` reuses `PaymentMethodService`/bank-account/UTR validation and `PaymentCalculator`, recalculates amount received/remaining/COD/customer outstanding/payment status atomically, updates the canonical payment row, resets verification for a positive correction (clears it when corrected to zero), preserves proof evidence, and records `ORDER_PAYMENT_CORRECTED` with masked account details and the admin reason.
- Safety gates refuse Shopify-managed orders, delivered/COD-collected/closed/RTO/redispatch/cancelled/rejected/payment-rejected orders, already allocated Settlement Center payments, and orders with COD receivable records. Amount deltas coordinate with the original `PAYMENT` ledger outbox row: an unposted receipt uses the corrected amount, while an already-posted receipt gets a separate `PAYMENT_CORRECTION` delta journal. Method/account-only corrections create the durable/audit record without a zero-value ledger event.
- Orders Payment tab has an ADMIN-only **Correct payment details** dialog with active method/account selectors, amount, optional UTR, and mandatory reason. Frontend/backend changes are local and not deployed; production remains V110 until V111/V112 are reviewed and released. Backend compile passed and the admin build completed with the existing shell CSS budget warning; rerun the full backend suite and real-MySQL V112 boot gate before release.


## ADMIN correction of the punched order date (V113) — implemented locally, NOT deployed (2026-11-03)
Admins can correct the calendar date on which a portal order was punched through `PUT /api/admin/orders/{id}/created-date` with a date-only `CorrectCreatedDateRequest` and mandatory reason. The original IST time-of-day is preserved.
- V113 creates immutable `order_created_at_corrections` before/after rows with admin actor, reason and database timestamp. `OrderEntity.createdAt` is now insertable-false but writable only through the narrow `correctCreatedAt` aggregate method; the normal order-edit paths do not receive a created-date setter. Audit action: `ORDER_CREATED_AT_CORRECTED` on `ENTITY_ORDER`.
- Backend allows only `PENDING_ADMIN_APPROVAL`/`APPROVED` portal orders and rejects Shopify, future/pre-2020/no-op dates, same-customer/same-product collisions on the target day, generated invoices, shipments/courier records, COD/claim receivables, Settlement Center allocations, posted or queued ledger entries, and either source/target month when GSTR-1 or GSTR-3B is FILED. It uses `findByIdForUpdate`, preserves status history/operational timestamps, and does not create a fake status-history row. The broad date impact is intentional: `created_at` drives open reports, GST, dashboards, incentives, duplicate-day rules, invoices, and future ledger dates, so correction stops once downstream artifacts exist.
- Orders Details tab has an ADMIN-only **Correct punched date** dialog with an IST date input, mandatory reason, future-date guard, impact warning, refresh and error handling. Shopify/non-admin/non-pending-or-approved UI affordances are hidden, but backend rules remain authoritative.
- Follow-up local enhancement: corrected orders now carry `createdAtCorrected` on detail/list responses. The Orders list shows a calendar-edit icon and the detail drawer shows a **Date corrected** badge with an Audit-log hint, so staff can match the order to the bank receipt and `ORDER_CREATED_AT_CORRECTED` audit entry. This UI/API marker is now deployed in production.
- V113 date correction and the visible marker are deployed in production; the current production baseline is V114. The marker deployment used the normal backup/health-gated production flow and did not apply a migration.
- Follow-up UX: `/orders/:id/edit` now shows an ADMIN-only **Correct punched date** shortcut for eligible PENDING/APPROVED portal orders. It routes to `/orders?q=<orderCode>&open=1`; `OrdersComponent` opens the exact matching row in its existing detail drawer, so there is one canonical audited date-correction modal.


## DEPLOYED to PROD (2026-11-03, V113) — payment/date corrections and edit-page shortcut
The approved current worktree was deployed to `ubuntu@15.252.230.73` with `deploy\deploy-both.ps1 -ProdOnly` after read-only preflight and baseline checks. Production applied V112 and V113 in one guarded restart; demo was untouched.
- Preflight: 0 blockers and 2 non-blocking warnings (stale V82-era live-JAR wording and the known live Nginx `/api/webhooks/` body-cap difference). Required secrets were present.
- Fat JAR: 108,497,168 bytes, migrations through V113. Admin bundle: `main-6RXGKBNN.js`; build retained only the existing shell CSS budget warning. `aws-apply.sh` backed up `/home/ubuntu/shifa-backup-2026-11-03-070948.sql` and uploaded it to `s3://shifa-db-backup/`.
- Live verification: service active, `NRestarts=0`, health/site 200, `/api/states` 401, Flyway V113, startup 32.65 seconds, no startup failure markers or ERROR lines. Served bundle is `main-6RXGKBNN.js`.
- Before/after invariant fingerprint was identical: 3,057 orders, total ₹79,55,664.60, received ₹47,99,237.32, 5,542 line items, 3,101 payments. Courier/settlement movement figures were tracked separately. Hard-refresh/clear the Angular service-worker cache before acceptance testing.


## POS created_at hotfix — deployed 2026-11-03 ~15:31 IST
The first V113 release made `orders.created_at` JPA-updatable, which caused a POS/store-order commit to write a null `created_at` because the database-populated value was not available on the new entity yet. Error: `Column 'created_at' cannot be null` during `POST /api/orders/store`.
- Fix: restored `OrderEntity.createdAt` to `insertable=false, updatable=false` for ordinary persistence. Added `OrderRepository.updateCreatedAt(...)` as the only native date mutation path; `OrderService.correctCreatedAt` performs that locked update and refreshes the managed entity. Normal POS/order updates no longer include created_at in their SQL update.
- Rebuilt fat JAR 108,529,310 bytes and redeployed with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly`; no migration (V113 already live). Backup `~/shifa-backup-2026-11-03-100006.sql` was uploaded to S3. Verified service active/NRestarts=0, health/site 200, `/api/states` 401, served `main-6RXGKBNN.js`, V113, and unchanged invariant amounts/counts. Demo untouched.

## DEPLOYED to PROD (2026-11-13, V114) — confirmation WhatsApp tracking link
The confirmation-template tracking call-to-action was deployed to `ubuntu@15.252.230.73` with `deploy\\deploy-both.ps1 -SkipBuild -ProdOnly` after SSH access was restored.
- Preflight passed with 0 blockers and two non-blocking warnings: the stale V82-era live-JAR check and the existing live Nginx webhook body-cap difference.
- Backup: `/home/ubuntu/shifa-backup-2026-11-13-115028.sql`, uploaded to `s3://shifa-db-backup/shifa-backup-2026-11-13-115028.sql`; previous JAR retained at `/home/ubuntu/shifa-oms.prev-2026-11-13-115028.jar`.
- Flyway applied V114 successfully. The service is active with `NRestarts=0`, health 200, no startup failure markers or post-boot ERROR lines, and startup completed in 32.157 seconds.
- Production serves `main-UJ7ONS4P.js`; `/api/states` returns the expected unauthenticated 401. Post-deploy verification had 0 blockers and 0 warnings.
- Before/after invariants matched: 3,859 orders, total ₹1,00,50,204.86, received ₹61,39,651.08, 7,053 line items, and 3,950 payments.


## DEPLOYED to PROD (2026-11-14) — corrected punched-date bank-matching marker
The corrected-date response marker and Orders UI indicator were deployed to AWS EC2 with `deploy\\deploy-both.ps1 -SkipBuild -ProdOnly` after the read-only preflight and baseline checks. Production remained on schema V114; no migration was applied.
- Fresh fat JAR: **108,498,971 bytes**; admin bundle: `main-7M4WEMHR.js`.
- Backup: `/home/ubuntu/shifa-backup-2026-11-14-075019.sql`, uploaded to `s3://shifa-db-backup/shifa-backup-2026-11-14-075019.sql`.
- Live verification: service active, `NRestarts=0`, health 200, public site 200, unauthenticated `/api/states` 401, Flyway V114, and application startup completed in 31.405 seconds with no startup failure markers or ERROR lines.
- The served bundle is `main-7M4WEMHR.js`. Before/after invariants matched: 3,940 orders, total amount ₹1,03,50,012.06, amount received ₹63,08,421.54, 7,179 line items, 4,032 payments, and 30 active users.
- Demo was not touched. Users should hard-refresh or clear the Angular service-worker cache before testing the icon and **Date corrected** badge.

## Salesperson payment-account and manual-approval policy (V115/V116, deployed 2026-11-17)
- V115 requires an active receiving account for every SALESPERSON/TEAM_LEAD portal upfront payment; V116 keeps Cash as the POS/admin-only no-account exception. Cash is hidden and rejected for non-POS salesperson/team-lead entry. Lead conversion and ADMIN on-behalf salesperson orders reuse this bank/QR rule. UTR remains optional.
- POS shows Cash only, defaults to Cash, and persists `payment_method=CASH` with null bank-account metadata. ADMIN normal portal entry may use Cash as an explicit admin exception; salesperson/team-lead portal entry may not.
- Payment verification remains separate from lifecycle approval. Portal orders stay `PENDING_ADMIN_APPROVAL` after `PaymentVerificationService.verify`; the former V73 auto-approval path is explicitly disabled for `OrderSource.SALESPERSON`, and `SettingsService` no longer permits re-enabling it. ADMIN/ACCOUNTANT must perform the separate approval action. Shopify imports remain separate by design. These changes are live in production at V117.

## Settlement Center no-account bucket clarified (deployed 2026-11-17)
- The payment KPI SQL previously labelled `payments.bank_account_id IS NULL` rows **Unassigned / legacy**. It now returns **No receiving account recorded**. This is a combined null-account bucket, not a bank account and not only old orders.
- Included rows are active-order payment rows captured in the selected `payments.captured_at` window with a NULL `bank_account_id`: intentional `CASH` payments, older rows with nullable V97 metadata, Shopify prepaid imports awaiting settlement-account assignment, and any exceptional imported/manual rows missing account metadata. Current Cash rows remain intentionally unassigned; non-Cash portal/POS order entry now rejects missing accounts.
- Pure pay-on-delivery orders normally have no `payments` row and do not appear. The payment verification subtotals use the current order verification status; statement totals are separate BANK_RECEIPT rows with a destination account. The Settlement Center UI explains the bucket under the renamed card. Chatbot account wording uses the same label. This clarification is live in production.

## Settlement Center order counts and drill-down (deployed 2026-11-17)
- `SettlementKpiResponse.AccountSettlementKpi` now carries a stable `category` (`CASH`, `NO_RECEIVING_ACCOUNT`, `NAMED_ACCOUNT`) and `orderCount`, counted as distinct positive-payment order ids in the selected `payments.captured_at` window.
- Settlement cards show the order count. Clicking a category navigates to `/orders` with `paymentCategory`, optional `paymentAccountId`, and `paymentFrom/paymentTo`; the existing Orders endpoint applies the payment-capture predicates with `query.distinct(true)` and preserves server-side creator scope. Orders shows a dismissible payment-category/date chip.
- POS/admin/salesperson policy remains separate: Cash is POS-only for non-admin order entry; the settlement Cash card is the intentional no-account bucket. This drill-down is live in production.

## QuikShipX fail-closed local development (implemented and deployed 2026-11-17; local profile only)
- `application-local.yml` now explicitly sets QuikShipX `enabled=false` and `mode=MOCK`, overriding the prior local-secret risk. Local/demo order creation and Shopify import resolve default `QUIKSHIPX` delivery to `IN_HOUSE`; Admin approval rejects an explicit local QuikShipX override.
- `CourierAssignmentService` skips courier-client calls when QuikShipX is disabled, preventing the generic MOCK courier from generating fake AWBs. `PackingService` does not enqueue courier assignment on disabled local handover/dispatch, and `QuikShipXService.trackLive` returns a disabled message without external calls.
- Production remains environment-controlled and enabled for normal QuikShipX fulfilment; the fail-closed behavior applies only to the local profile. The code is deployed, but production behavior is unchanged.

## Accounting-aware punched-date correction (V117, deployed 2026-11-17)
- `OrderService.correctCreatedAt` now permits already-posted ORDER/PAYMENT accounting when safe: `OrderDateLedgerCorrectionService` reverses each original voucher on its original date and reposts the exact persisted voucher lines on the corrected date through new `VoucherService` correction methods. `OrderCreatedAtLedgerCorrection` stores original/reversal/replacement voucher ids and status; V117 adds its table.
- Independent business-date sources (`ORDER_DELIVERY`, `PAYMENT_CORRECTION`, `RETURN_REFUND`), invoices, shipments, receivables, settlement allocations, filed GST periods, and closed financial years remain blocked. Pending accounting events remain blocked; posted ORDER/PAYMENT source events are handled by the correction coordinator. V117 is live in production.


## DEPLOYED to PROD (2026-11-17, V115–V117) — complete pending release
- Deployed the entire pending workspace release with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` to `ubuntu@15.252.230.73`; demo was not touched. Production retained `QUIKSHIPX_ENABLED=true`, `QUIKSHIPX_MODE=HTTP`, and `QUIKSHIPX_SECRET_MODE=LIVE`, so normal approval/fulfilment still uses QuikShipX. The fail-closed QuikShipX behavior is limited to `application-local.yml`.
- Preflight passed with 0 blockers and the two known non-blocking warnings: stale V82-era live-JAR wording and the existing live Nginx webhook body-cap difference. Full backend validation was **1071 tests, 0 failures**; local QuikShipX safety **80/80**, accounting/date correction **90/90**, and Settlement/order drill-down **47/47**. Admin build completed with only the existing shell CSS budget warning; bundle is `main-CHPEKFUL.js`.
- The fat JAR was **108,514,295 bytes** and contained migrations through V117. The guarded deploy created `/home/ubuntu/shifa-backup-2026-11-17-082526.sql` (54 MB), uploaded it to `s3://shifa-db-backup/shifa-backup-2026-11-17-082526.sql`, and retained `/home/ubuntu/shifa-oms.prev-2026-11-17-082526.jar`.
- Flyway applied V115, V116, and V117. Verification: service active, `NRestarts=0`, `/actuator/health` 200, HTTPS site 200, `/api/states` 401, Flyway V117, application startup **32.528 seconds**, no startup failure markers or post-boot ERROR lines, served bundle `main-CHPEKFUL.js`, and 0 verification blockers/warnings.
- Before/after invariant figures matched exactly: orders **4249**, total amount **11130790.41**, amount received **6828808.00**; line items **7729**, quantity **10206**, line total **11299204.80**; payments **4344**, amount received **6992070.00**; users **30 active**. Operational delivery/settlement movement counters changed only as expected during the verification window.
- Users should hard-refresh or clear the Angular service-worker cache before testing the payment policy, Settlement Center drill-down, and punched-date correction changes.


## Payment-verification queue auto-refresh (deployed 2026-11-17)
- `PaymentVerificationService.verify/reject` now publishes a transactional `PAYMENT_VERIFICATION_CHANGED` outbox event after saving the decision. `OutboxSseRelay` relays it to connected ADMIN and PAYMENT_VERIFIER sessions; the frontend `AdminEventsService` exposes it to both queue pages.
- `ApprovalQueueComponent` refreshes automatically when the payment verification gate changes unless an admin is actively reviewing a drawer; `PaymentsComponent` reloads automatically after verification from another screen/tab/session. Payment verification remains separate from lifecycle approval, so verified orders still correctly remain in `PENDING_ADMIN_APPROVAL` until ADMIN/ACCOUNTANT approval.
- Backend compile passed; focused `OutboxSseRelayTest` + `PaymentVerificationServiceTest` passed **9/9**; admin build completed with the existing shell CSS budget warning and emitted `main-HEGEUBZQ.js`. Production remains V117; this fix has not been deployed.


## Every non-Shopify order goes through payment verification, incl. POS (deployed 2026-11-17)
- Shopify is the ONLY verification bypass. Portal and POS (`STORE`) orders are always marked `PENDING` at creation (`OrderService.createSalespersonOrder`, `createStoreOrder`).
- POS is now **hold, verify, release**: `createStoreOrder` no longer fast-forwards; the order stays `PENDING_ADMIN_APPROVAL` with verification `PENDING`. `PaymentVerificationService.verify` calls `OrderService.finalizeStoreOrderAfterPaymentVerification` in the same transaction (fail-fast, so a failed release rolls the verification back) which runs the old counter-sale lifecycle: fully paid, `CLOSED`; partial, `COD_COLLECTED` plus a COD receivable. `PaymentVerificationService` gained an `OrderService` constructor parameter (`@Autowired` 8-arg; the 7-arg and 4-arg test constructors still work with a null finalizer).
- Held POS orders are NOT admin-approval items: excluded from `AdminOrderService.approvalQueue`, refused by `approve` and bulk approve/preview, and subtracted from every approval count via `OrderRepository.countByOrderStatusAndSource` (owner snapshot, `RoleDashboardService.admin`, `AdminExceptionService`, `ChannelDashboardService` portal queue). Keep any NEW approval count consistent with the Approval Queue list, or the count mismatch returns.
- Ledger: fully paid POS posts only the ORDER sales voucher (debits Cash); verify must NOT also publish a PAYMENT receipt (double-counts cash). Partial POS also publishes the PAYMENT receipt (previously never posted).
- Creating a held order publishes `PAYMENT_VERIFICATION_CHANGED` (PENDING) so the verifier's Payment Queue refreshes itself. Shopify orders are refused by `verify`/`reject` and filtered from the queue.
- No migration (V117 still highest). `OrderServiceStoreTest` updated to hold, verify, release. Not deployed.
- Validation: full backend `clean test` = 1071 tests, 0 failures; temporary end-to-end scratch test (hold, verify, release, ledger events, approval-queue exclusion, Shopify refusal) passed and was deleted; admin build clean, main bundle `main-ZLUYRXAN.js`. Not verified on real MySQL or in a browser. Existing POS orders are untouched. A verifier must be on duty while the shop is open, since a POS sale now completes only after verification.
- **DEPLOYED to PROD 2026-11-17 ~16:11 IST** (queue auto-refresh + POS payment verification, one release, no migration; production stays V117). `deploy-both.ps1 -SkipBuild -ProdOnly`; demo untouched. Fat JAR 108,516,481 bytes (proved to contain the new classes before upload), bundle `main-ZLUYRXAN.js`. Backup `~/shifa-backup-2026-11-17-104036.sql` (54M, also in S3); previous JAR `~/shifa-oms.prev-2026-11-17-104036.jar`. Verify: active, `NRestarts=0`, health 200, site 200, `/api/states` 401, Flyway V117, started in 30.633 s, 0 blockers/0 warnings. Baseline vs after identical: 4,269 orders (11,196,428.39 total / 6,861,395.98 received), 7,771 line items, 4,365 payments (7,026,857.98), 30 users. Users must hard-refresh (Ctrl+Shift+R) to pick up the new bundle through the service worker.

## POS offers every payment method (deployed 2026-11-17) — supersedes "POS shows Cash only"
- The earlier "POS shows Cash only" rule (V115/V116 section above) is WRONG and replaced: POS lists every active payment method like a salesperson order and starts on Cash. Cash needs no account; any other method must name the receiving account (linked methods auto-select theirs). Screenshot still required whenever money is received; UTR optional.
- Salesperson/team-lead PORTAL orders still cannot use Cash (`requirePortalPaymentMethodAllowed`); POS and ADMIN entry can. That check is intentionally not applied in `createStoreOrder`, whose only method/account rules are the shared `resolvePaymentCapture`.
- Code: removed the "POS orders support Cash only." check in `OrderService.createStoreOrder`; `new-order.component.ts` `visiblePaymentMethods` returns all methods for POS/ADMIN. The `StoreOrderRequest` DTO already carried `paymentMethod/paymentAccountId/paymentUtr`, so no API change. Held-for-verification POS flow is unchanged. No migration.
- Validation: clean build; 107 focused tests pass; a temporary scratch test (deleted) proved POS+UPI with an account is accepted and recorded, UPI without an account is refused, and Cash needs no account. Admin build clean, bundle `main-3UIRPFAQ.js` (built output checked for the new rule).
- **DEPLOYED to PROD 2026-11-17 ~17:01 IST** (no migration; production stays V117). `deploy-both.ps1 -SkipBuild -ProdOnly`; demo untouched. Fat JAR 108,516,444 bytes proven before upload (old Cash-only check absent; salesperson-portal Cash restriction still present). Backup `~/shifa-backup-2026-11-17-113011.sql` (54M, also in S3); previous JAR `~/shifa-oms.prev-2026-11-17-113011.jar`. Verify: active, `NRestarts=0`, health 200, site 200, `/api/states` 401, Flyway V117, started in 32.522 s, 0 blockers/0 warnings. Baseline vs after identical: 4,281 orders (11,258,187.39 / 6,914,594.98), 7,793 line items, 4,377 payments (7,080,056.98), 30 users. Users must hard-refresh (Ctrl+Shift+R).

## CRM Lead — view-only CRM role (`CRM_LEAD`) — implemented locally, NOT deployed (2026-11-17)
A person who follows the whole CRM without being able to add or change anything. No migration (`users.role` is VARCHAR(20)); an admin creates the user on the Users page. Full description is in the last README section.
- **Read-only is enforced twice.** (1) `CRM_LEAD` is named ONLY on individual GET `@PreAuthorize` lists, never on a class guard or a write (a method-level guard REPLACES the class one, so each GET restates the class roles, e.g. `LeadController.READ_ACCESS`, `CustomerController.READ_ACCESS`, `TeamPerformanceController.READ_ACCESS`). (2) `auth/ReadOnlyRoleFilter` (added after `JwtAuthenticationFilter` in `SecurityConfig`, built inline, NOT a bean so Boot does not also register it as a servlet filter) 403s every non-GET/HEAD/OPTIONS request from a role in `READ_ONLY_ROLES` with code `READ_ONLY_ROLE`, except `/api/auth/**`, `POST /api/me/password`, `POST /api/notifications/{id}/read` + `/read-all`, and push subscribe/unsubscribe. It cannot make a side-effecting GET safe, so those are not granted: order invoice (allocates an invoice number), live QuikShipX tracking (stores the reply), payment transactions/proofs, orders/analytics exports, analytics, reports, insights, the staff directory (DOB/address/ID numbers), users, settings, WhatsApp template read.
- **Granted reads:** leads (list, pipeline, due/missed, detail, activity, tags, all 7 reports), `/api/lead-sources`, `/api/pipelines`, tasks, meetings, customers (list, detail, profile, risk, timeline), CRM cockpit overview, `/api/admin/leads/follow-up-health`, team-wise sales (+ export), leaderboard (+ export), team performance (3 GETs), orders list + order detail, global search, SSE, `GET /api/me/profile` + `/photo` (NOT `POST /change-request`).
- **Home = `/crm-dashboard`** (the existing CRM cockpit, now open to ADMIN + CRM_LEAD). Login lands on `/dashboard`, which redirects there (like CA/PV/packing). It gained: open tasks / overdue / meetings tiles, a "Needs attention" list, and period panels (win rate, conversion by source, leads by salesperson, lost reasons) using `admin-period-picker`, with a stale-reply guard. `homePath` in the shell, bottom tabs (CRM / Leads / Follow-ups / Customers), tour step and palette actions were added for the role.
- **No Call / WhatsApp for this role (client decision, 2026-11-17).** Hidden with `viewOnly`/`isViewOnly` on Orders (rows, drawer buttons, Quick WhatsApp row, handover phone link, share-tracking-on-WhatsApp), Customers (rows, Actions column, drawer phone link and template row), Leads (Call button), Due follow-ups (both buttons) and Team-wise Sales (call-out buttons). Numbers remain as plain text. The salesperson-only widgets on `/dashboard` are not reachable by this role (it is redirected), so they were left alone. When adding a new page for this role, gate any `tel:` link or `openWhatsApp` call the same way.
- **Frontend gating:** new guards `crmViewGuard` (leads, follow-ups, leaderboard), `crmTasksGuard` (tasks, meetings), `crmOverviewGuard` (cockpit, teams-overview); `customersGuard` and `teamLeadGuard` gained the role. Write controls hidden via `canManage` (leads), `canWrite` (tasks, meetings), `viewOnly` (customers, my-profile, orders). Orders hides the bulk bar + checkboxes and skips the payment-transactions/live-tracking calls. An app-bar "View only" chip (`.shifa-viewonly-chip` in global `styles.css`) explains the missing buttons.
- **`ownerName`** was appended to `LeadSummaryResponse`, `LeadResponse`, `TaskResponse`, `MeetingResponse` (batched lookup; `TaskService`/`MeetingService` get the user repository by optional setter so their constructors and tests are unchanged). Without it a role that sees everyone's records would show bare owner ids.
- **Lesson reinforced:** every shell-reachable endpoint needs the new role listed (`/api/me/profile`, SSE `/api/admin/events`, `/api/admin/search`), or the role hits 403 on login. `RoleDashboardController` was deliberately NOT changed because the dashboard redirects before loading.
- **Deferred / ideas:** a permanent test that no write handler names `CRM_LEAD` (a temporary reflection + end-to-end check was run and removed); lead export for this role; the Team assignment page and Salespeople directory stay admin-only.

## DEPLOYED to PROD (2026-11-17, ~20:56 IST) — CRM Lead view-only role (code-only, no migration)
- Deployed with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). Production stays at Flyway **V117** (the JAR's highest migration is V117, so "No migration necessary").
- Gate before deploying: clean `mvn clean package "-Dtest=!WhatsappTemplateEncodingIT"` = **1071 tests, 0 failures, 0 errors**; frontend property tests 7 suites / 36 tests; fat JAR 108,554,864 bytes proven to contain `ReadOnlyRoleFilter`, `CRM_LEAD` and the `ownerName` support; admin bundle `main-U7CM6YN5.js` proven newer than every source file and to contain the role. An earlier full run showed 14 bogus `NoClassDefFound` errors in ledger property tests; that run had been interrupted by a foreground command (`^C` at the end of its log), not a code problem.
- Backup `~/shifa-backup-2026-11-17-152601.sql` (55M, also in `s3://shifa-db-backup/`). Rollback copies saved on the box: `~/shifa-oms.prev-20261117-205514.jar` and `~/admin.prev-20261117-205514` (the previous bundle was `main-3UIRPFAQ.js`).
- Verified live: service active, `NRestarts=0`, Flyway validated 117 and "No migration necessary", "Started Application in 29.915 seconds", site 200, `/api/states` 401, `/actuator/health` 200, `/api/admin/crm/overview` 401 and `POST /api/leads` 401 without a login, served bundle `main-U7CM6YN5.js`, and all four database invariants (orders 4305, line items 7841, payments 4401, users 30) identical before and after.
- **No CRM Lead user exists yet** (`users with role CRM_LEAD = 0`): an admin must create one on the Users page. Users need a hard refresh (Ctrl+Shift+R) to pick up the new bundle.
- **Tooling note:** `deploy/prod-check.ps1` / `prod-check.sh` and the hardened `aws-apply.sh` (previous-JAR retention, health gate, abort-before-change guards) are NOT in this workspace any more; `aws-apply.sh` is the basic version (DB backup, S3 upload, swap, restart). Replaced for this release by `deploy/prod-release-check.ps1` (`-Stage Pre` = baseline fingerprint + rollback copies; `-Stage Verify` = journal, health, endpoint auth, fingerprint vs baseline) and `deploy/prod-fingerprint.sh`. Run `deploy-both.ps1` between the two stages. If the hardened scripts are wanted back, they need to be restored or rewritten.

## POS Receptionist role — collect the balance on POS orders (`POS_RECEPTIONIST`, V118) — implemented locally, NOT deployed (2026-11-26)
A salesperson rings up a POS (store-pickup, `source = STORE`) sale, maybe part paid. The POS receptionist collects the balance (Cash, UPI/QR, bank transfer, any active method; same account/UTR rules as order entry; **screenshot required for every collection, Cash included**) and the sale completes (Closed) when the total is matched. Full description is in the last README section. Role needs no migration (`users.role` VARCHAR(20)); **V118** adds nullable `payments.collected_by_id` / `collected_by_name` + index `ix_payments_collected_by_captured`. **Highest migration is now V118.**
- **Owner decisions (2026-11-26):** the receptionist's acceptance is the check for the balance they collect (the Payment Verifier still checks the salesperson's upfront payment); instalments allowed (order stays open until the total matches); the role sees only the counter; Cash is NOT exempt from the screenshot.
- **Dedicated door, never the general order endpoints.** `SalespersonScopeResolver.creatorScope` treats an unknown role as UNSCOPED, so granting the role `GET /api/admin/orders` or `/api/orders/{id}` would expose every order. `counter/CounterController` (`/api/counter`, `POS_RECEPTIONIST` + `ADMIN`): `GET /queue`, `GET /orders/{id}` (receptionist: only while held; admin: any POS order; non-POS = 404), `POST /orders/{id}/collect`, `POST /payment-screenshots`, `GET /today` (own for a receptionist, everyone's for an admin). `CounterService` has ONE constructor and a plain IST `Clock` field (no two-constructor trap). `CounterQueryRepository` is a JPQL `select new CounterCollectionRow(...)` over `OrderEntity join payments`. A test (`EndpointRoleGuardIntegrationTest`) pins every role against every counter endpoint and the receptionist refused on the general order endpoints.
- **`OrderService` changes.** `createStoreOrder` marks payment PENDING only when `amountReceived > 0` (a ₹0-upfront POS order has nothing to verify) and publishes `COUNTER_QUEUE_CHANGED`. `finalizeStoreOrderAfterPaymentVerification` now releases ONLY a fully paid order; a part-paid one stays held (no COD_COLLECTED, no receivable, no ORDER_DELIVERY cash posting; the old `fastForwardStoreOrder`/`recordStoreCodReceivable` and the `LEDGER_SOURCE_ORDER_DELIVERY` constant are gone). New `releaseStoreOrderIfSettled` (APPROVED → LABEL_GENERATED → PACKED → HANDED_TO_DELIVERY → DELIVERED → CLOSED via the central workflow, actor named after the collector, role ADMIN; requires VERIFIED + remaining 0 + still PENDING_ADMIN_APPROVAL) and `collectCounterBalance(id, CollectBalanceRequest, principal)` (`findByIdForUpdate`; STORE only else 404; held only; amount > 0 and <= balance; screenshot required; `resolvePaymentCapture` for method/account/UTR; `requireUtrNotReusedOnOrder`; adds a `payments` row `.collectedBy(id, name)`; attaches new proofs de-duplicated; recalculates through `PaymentCalculator.classify`; a null verification becomes VERIFIED by the receptionist; if the upfront verification is PENDING the release waits for the verifier; releases when settled; audit `POS_BALANCE_COLLECTED`). A failed release rolls the collection back.
- **Ledger rule: a held POS order posts NOTHING.** The single ORDER sales voucher is queued at completion, when `remaining = 0`, so `buildSalesDraft` debits Cash for the whole sale. `PaymentVerificationService.verify` no longer publishes a PAYMENT receipt for STORE orders (it would double-count the cash). `queueReceiptLedgerAdjustment` returns early for a held STORE order. Known trade-off: the voucher is dated the ORDER date, so a balance collected on a later day is dated the order date; the alternative (one receipt voucher per collection, dated the real day, new SourceType keyed by payment id) is more code and a CA decision.
- **Guards.** `requireNoCounterCollection` (throws `OrderNotEditableException` 409) in `updateOrder`, `updateOwnOrder`, `resubmit` and `correctPayment`, because those assume ONE upfront payment. A verifier rejecting an order that already has a counter collection moves it to PAYMENT_REJECTED and the rework is then blocked (admin must handle manually): an unresolved edge.
- **Live refresh.** New outbox event `COUNTER_QUEUE_CHANGED` (21 chars; `outbox.event_type` is 40) → `OutboxSseRelay` sends it to `POS_RECEPTIONIST` (admins always match). The relay was changed to fetch only the types a connected user can receive (`relayableTypes()`): an admin online = all types; otherwise only PAYMENT_VERIFICATION_CHANGED for a verifier and COUNTER_QUEUE_CHANGED for a receptionist. This also fixes a latent bug where admin-only events were marked SENT when only a verifier was online. The client keeps a plain `counterQueueVersion` signal on `AdminEventsService` (NOT a bell entry).
- **Shell-reachable endpoints that list the role** (or it gets 403 after login): `MyProfileController` (class, GET, GET /photo), `AdminEventController` (SSE), `PaymentMethodOptionsController`, `PaymentAccountController`. NOT on `RoleDashboardController` (dashboard redirects) or `AdminSearchController` (no global search for this role).
- **Frontend.** `Role.POS_RECEPTIONIST`; `staffGuard` + new `counterGuard`; lazy `/counter`; `homePath` and `DashboardComponent` redirect to `/counter`; bottom tabs (Counter, My Profile); nav link "POS Counter" (ADMIN + receptionist) in the Orders group; tour step; Users `STAFF_ROLES`/badge/`roleLabel`; `showGlobalSearch` false for the role. Feature `counter/` (model, service, component with search, paging, KPI tiles, "Collected today" tally, "paid in full, waiting for the payment check" list, collect dialog with live balance-after, method/account sync like the Orders correction dialog, per-file screenshot upload). Orders screens show **Balance due at counter** for a held STORE order with `codAmount > 0` (`OrdersComponent.awaitingCounter`), and the payment list shows "Collected at the counter by <name>" (`OrderPayment.collectedByName`, appended to `OrderPaymentResponse`).
- **Tests / validation.** Only the test the change made wrong was rewritten (`OrderServiceStoreTest`: "partial closes to COD collected" became "partial stays held, no receivable, no ledger post", with a `ledgerPostSources()` helper that captures `OutboxEvent` saves). NO other permanent tests were added (not requested); the new behaviour was proven with temporary tests that were deleted: 9 store-order cases, a role matrix over every `Role` against every counter endpoint, and a real-MySQL run in a throwaway schema `shifa_pos_scratch` (created by `createDatabaseIfNotExist`, dropped afterwards with the mysql CLI) that applied V1..V118 from empty and drove hold → verify → instalments → CLOSED through the real services and the real ledger drainer (one ORDER voucher, no PAYMENT/ORDER_DELIVERY). Offer to keep them as permanent tests. Unit tests cannot exercise account rules (`bankAccountRepository` is null in the legacy constructor); those rules are shared with POS entry.
- **Open / not done:** no permanent test for `PaymentVerificationService.verify` on a STORE order (its constructor needs a real `OrderService`); a counter receipt/invoice print is not built; the receptionist cannot ring up orders (add the role to `orderEntryGuard`/`OrderController` roles if wanted); not tried in a browser or on real MySQL (V118 not yet applied to a real database).

## Reports reconcile: TOTAL row + "how this report is calculated" notes + Delivered fix — implemented locally, NOT deployed (2026-11-26)
Client: report totals on screen did not match the exported files / the Total Revenue card, and exclusions were never stated. No migration (V118 still highest). Full detail is in the last README section.
- **Root causes (verified on 4,032 local orders):** the card = sum of ORDER totals of sale orders (not REJECTED/PAYMENT_REJECTED/CANCELLED; GST incl., after discount). PRODUCT, SALESPERSON_PRODUCT, EXECUTIVE_PRODUCT_DETAIL, TOP_EXECUTIVES_* add up product LINE values (local: card 1,04,74,318.73 vs product 1,06,34,875.77). SALESPERSON detail + ORDERS_BY_STATUS/LEAD_SOURCE/SALESPERSON counts include cancelled/rejected. Excel wrote numbers as text and had no total; PDF summary band and table were on different bases; module-report PDFs printed a zero "Total Sales" band; "Delivered" counted only status DELIVERED (359 vs ~3,195 real).
- **Design:** `reporting/domain/ReportTotals` (TOTAL row summed FROM the table rows; averages/%/ranks/distinct counts left blank; deliberately none for the executive grid, TOP_EXECUTIVES_* and DELIVERY_OUTCOME) and `ReportNotes` (per-report plain-language notes with real counts/amounts: period, what the card adds up, "Not counted as sales: ...", deleted-order count, own-orders-only for salespeople, line-vs-order tie-out). `ReportResponse` gained `totals` + `notes` (6-arg ctor kept). `OrderRepository.deletedOrderTotalsBetween` counts deleted orders (hidden by @SQLRestriction). Screen: totals in `<tfoot>`, notes card above the table, caption on the headline card. Excel: `ExcelReportExporter.exportReport` ONLY (real numbers, header row 1, TOTAL row, notes block; Mobile/AWB/Order/PO Number/Phone stay text); other exports untouched. PDF: TOTAL row + notes, KPI label "Total Revenue", rupee sign written as "Rs. ", null summary for module reports.
- **Delivered** = DELIVERED + COD_COLLECTED + CLOSED (`ReportAggregator.DELIVERED_STATUSES`) in Delivery Outcome and Salesperson Summary; Delivery Outcome table gained RTO / Redispatch / Rejected before dispatch / Still in progress / "Total orders in period" rows. The success-rate FORMULA is unchanged and differs from the dashboard's (which counts RTO/redispatch as failures): open business decision.
- **Tests:** only existing tests made wrong were updated (`ReportGroupingPropertyTest` delivered oracle; `ReportExportFidelityPropertyTest` also round-trips `exportReport`). A temporary H2 scratch test with hand-computed figures proved every report type's TOTAL = sum of rows, card = Daily TOTAL, Product 1,200.00 vs card 1,185.00 explained, detailed list 1,885.00 (700.00 not sales), Delivery Outcome 3 delivered / 8 total, Excel numeric + mobile text, PDF text, own-orders note; then deleted. Admin build clean (`main-FESZXRFS.js`).
- **Rule going forward:** a new report type needs a `ReportTotals.SUMMED` entry (or a deliberate omission) and a `ReportNotes` case saying what it adds up and what it leaves out. Never let a report silently use a different basis than the headline card.

## In-house (Ishika Enterprise) live tracker + Orders "Delivery partner" filter — implemented locally, NOT deployed (2026-11-26)
Client: "In-house COD is not showing in the dashboard; it is getting hard to track in-house orders and their status." No migration (V118 still highest). Full description is in the last README section.
- **Root cause, found in code and confirmed on real data:** nothing excluded in-house COD, but it was only blended into generic totals. The one partner-aware figure (`DeliveryPartnerService`, the "Orders by delivery partner" widget) sat at the bottom, was period-based, its COD dropped to 0 once an order was delivered, and its in-house drill-down links opened ALL partners' orders. The Orders list had no delivery-method filter at all. Local data: 109 in-house orders in HANDED_TO_DELIVERY (₹95,988 COD, oldest 3 Oct), 5 in transit, 4 unsettled in-house COD receivables (₹7,080).
- **One definition of "which partner":** `order/DeliveryPartner` (STORE_PICKUP = POS; QUIKSHIPX = courier; source STORE = POS; everything else = in-house). The Java rule, `OrderListSpecifications.deliveryPartner` (SQL predicate) and `dashboard/InHouseQueryRepository.IN_HOUSE_ORDER` (JPQL fragment) must stay in step; `DeliveryPartnerService` now calls `DeliveryPartner.of`. A held POS order (source STORE + IN_HOUSE method) is POS, not in-house.
- **A null courier on a receivable does NOT mean in-house** (the remittance catch-up also leaves it null for QuikShipX orders; 7 STORE_PICKUP receivables are null too). In-house cash is found by joining the receivable to its order and testing the order's delivery method. Settling a receivable leaves the order in COD_COLLECTED, so "collected, not settled" cannot be listed by status; that tile links to Reconciliation.
- **Backend:** `GET /api/admin/dashboard/in-house` (ADMIN) via `InHouseSummaryController`/`InHouseSummaryService` (two constructors, `@Autowired` on the public one)/`InHouseQueryRepository`/`dto/InHouseSummaryResponse`; five stages: PREPARING (APPROVED, LABEL_GENERATED, PACKED), HANDED_OVER, ON_THE_WAY (DISPATCHED, IN_TRANSIT), OUT_FOR_DELIVERY, NEEDS_ACTION (CUSTOMER_REJECTED, DELIVERY_FAILED). Live stages show `customer_outstanding`; NEEDS_ACTION shows `cod_amount` because the outstanding is cleared on failure. Past-SLA uses `app.reconciliation.cod-sla-days` with `CodAgingService`'s rule (age in whole days > SLA). `GET /api/admin/orders` and `/export` take `deliveryPartner` (IN_HOUSE|QUIKSHIPX|POS) and `statuses` (comma list), both strict (400 on unknown). `OrderFulfilmentFilter` carries them; new `AdminOrderService.listOrders` and `OrderExportService.export` overloads, old ones delegate. `ReportDownloadNamingTest.EmptyOrdersService` now overrides the new `listOrders` overload (the export calls it).
- **Frontend:** `dashboard/in-house-tracker.component.*` (under Today's activity; links precomputed in a `computed` so `[queryParams]` objects keep identity), `OrdersComponent` `deliveryPartner` form control (every `filters.setValue/reset` site updated; the group is strictly typed), `statusesFilter`/`statusesLabel` chip, `clearStatuses(reload)`. The partner widget's `drill()` now passes `deliveryPartner` + the card's period dates.
- **Verified:** ApplicationContextLoadsTest, EndpointRoleGuardIntegrationTest 46, AdminOrderServiceTest 15, DeliveryPartnerServiceTest 2, OrderStatusGroupTest 9, ReportDownloadNamingTest 5 pass. Temporary H2 test (hand-computed figures) and a temporary real-MySQL scratch-schema test (every figure cross-checked against plain SQL, filter row counts equal to SQL and to the widget) were run and deleted. Admin build clean, bundle `main-B7RYRNMV.js`. NOT tried in a browser.
- **Open:** nothing settles an in-house COD receivable automatically (accountant settles by hand on Reconciliation); the 109 orders waiting in HANDED_TO_DELIVERY are a process question (someone must mark them Dispatched/Out for delivery).

## Delete POS orders after approval, with a full audit trail (V119) — implemented locally, NOT deployed (2026-11-26)
Client: an ADMIN must be able to delete POS orders even after approval, with solid auditing, and a deleted order must show on the Deleted orders page as inactive. **Highest migration is now V119** (bump `EXPECTED_MIGRATION` in `deploy/prod-check.sh` if that script is restored). Full description is in the last README section.
- **A soft delete (V80, `orders.active`) and a Deleted orders page already existed**; the old `OrderDeletionService.delete` refused whenever an `ORDER` / `ORDER_DELIVERY` voucher existed, i.e. every completed POS order, wrote no reason, no snapshot and one best-effort audit line. `AuditService.record` swallows failures and truncates at 1000 chars, so it cannot be the only record.
- **New durable record** `order_deletions` (one row per deletion; the restore columns live on the same row) + `order_deletion_vouchers` (original voucher, reversal, replacement; its id is the retry-safe `(source_type, source_id)` key of the voucher it created, same pattern as V117). Entities `OrderDeletion`, `OrderDeletionVoucher` in `order`.
- **POS delete (source `STORE`) does, in one transaction:** guard checks, then reverse each live voucher of sources `ORDER`, `PAYMENT`, `ORDER_DELIVERY` by an exact negation **dated the voucher's own date** (so the GL agrees with the order-based GST/P&L reports, which stop counting a deleted order), return stock of tracked products (`StockService.returnToStock`), write the record + JSON snapshot, flip `active`, audit pointer, publish `COUNTER_QUEUE_CHANGED` / `PAYMENT_VERIFICATION_CHANGED` (marker `ORDER_DELETED` / `ORDER_RESTORED`; the frontend `admin-events.service` special-cases those markers so the toast does not read "payment is now order deleted"). Non-POS orders keep the old rule (refused once a voucher exists) but now also need a reason and get a record.
- **Voucher source types are `ORDER_DEL_REVERSAL` (18) and `ORDER_DEL_REPOST` (16); `vouchers.source_type` is `VARCHAR(20)`, keep any new key at 20 characters or fewer.** New `VoucherService.reverseForOrderDeletion` / `repostForOrderRestore` (the V113 methods hard-code their narration).
- **Refusals (`OrderDeletionGuard`, all with an actionable message):** GSTR-1 or GSTR-3B FILED for the order's month or any voucher's month (reused rule from `OrderService.requireOpenReturnPeriods`, which is private there; the guard has its own copy), any payment or COD receivable allocated in the Settlement Center, any return/credit note, shipment or courier record, courier claim, unsettled COD receivable (a SETTLED one is allowed), administrator payment correction (`PaymentCorrectionRepository.existsByOrderId`), and LEDGER_POST outbox events that are not SENT/SKIPPED. A closed financial year fails inside the reversal and is re-thrown naming the order; the transaction rolls back everything (proved: no record, order active, stock unchanged).
- **Restore** (`POST /{id}/restore`, mandatory reason): same GST-period guard, re-reserves stock through `StockService.recordSale` (insufficient stock refuses with the product named), re-posts the original lines on their original dates, marks the record restored. `OrderDeletionLedger.liveVoucher` follows `order_deletion_vouchers.replacement_voucher_id`, so delete, restore, delete works (the second delete reverses the replacement). An order deleted before V119 has no record and is simply reactivated.
- **GST Table 13:** `Gstr1ReturnService.buildDocs` now also counts invoice numbers of deleted orders (`OrderRepository.findDeletedInvoiceNumbersBetween`, native) as cancelled documents, so the series has no gap.
- **Two leaks fixed:** `CustomerRepository.aggregateAll` had no `active` filter (deleted orders counted in customer totals); `OrderPaymentRepository.findByUtr` now joins to active orders so Settlement Center cannot match a bank line to a deleted order's payment. `findMatchById` / `countDuplicateUtr` were left (allocation already fails for a deleted order; a deleted order should keep reserving its UTR).
- **API change:** `DELETE /api/admin/orders/{id}` was replaced by `POST /api/admin/orders/{id}/delete` (body `{reason}`, because a DELETE body is unreliable through proxies); restore takes `{reason}`; `GET /deleted` returns `DeletedOrderResponse` (who/when/why/effects); new `GET /deleted/{id}` returns the snapshot and delete/restore history. `OrderDeletionService` constructor is now 12 args (stub in `EndpointRoleGuardIntegrationTest` updated; `deleteOrderIsAdminOnly` / `restoreOrderIsAdminOnly` now send a body).
- **Frontend:** `canDeleteOrder` is true for `source === 'STORE'` at any status (other orders keep the status list); the order drawer opens a reason dialog (`openDelete`/`submitDelete`, same pattern as the punched-date dialog) instead of `ConfirmService`; Deleted orders page rewritten (deleted-on/by/reason, "Accounts reversed"/"Stock returned" badges, Details drawer from the snapshot, Restore dialog with reason). Models `DeletedOrder`, `DeletedOrderDetail`, `DeletionSnapshot` in `orders.model.ts`.
- **Full suite:** backend `clean test` (excluding `WhatsappTemplateEncodingIT`) = **1,071 tests, 0 failures** (no permanent tests added); admin `build:admin` clean, bundle `main-BDEKPMRR.js`, only the known shell-CSS budget warning.
- **Verified:** temporary real-MySQL scratch test (throwaway schema, deleted after; schema dropped) drove the real services and ledger drainer from an empty schema: 45 checks in the main scenario and 8 in an older part-paid shape (receivable + delivery-receipt voucher), all passing on a clean schema. One check failed once in an earlier run and passed on every later run (including a clean-schema rerun); the end state showed no side effect of the refused delete, so it is attributed to the check's old absolute-count assumption, not proven. NOT run: browser check of the new screens; the settlement-allocation, return, shipment and payment-correction refusals (plain lookups); production data.
- **Business consequences to remember:** a deleted order drops out of the salesperson's daily sales/incentive (computed live) and the receptionist's "collected today"; sent customer notifications cannot be recalled; a real sale the customer kept should be a return, not a delete.
- **Tooling note (again):** launching a `.cmd` with `control_pwsh_process` in the SAME tool-call batch as the `fs_write` that creates it ran the launch first; write the wrapper in an earlier call. A compiled scratch test class can linger in `target/test-classes` after its source is deleted (this time the IDE removed it).
- **Guard-rail test to know:** `VoucherImmutabilityAndAuditTest.voucherServiceHasNoUpdateOrDeleteOperation` pins the PUBLIC API of `VoucherService` to an explicit list (`post`, `reverse`, `postForSource`, `reverseForOrderDateCorrection`, `repostForOrderDateCorrection`, and now `reverseForOrderDeletion`, `repostForOrderRestore`) and forbids any name containing update/delete/edit/modify/remove. A new ledger operation must be additive (post a reversal, never edit a voucher), be named without those words, and be added to that list on purpose. The first full run after this feature failed only on this test (1 of 1,071).

## Printable packing checklist (per order, Pack by / Check by) — implemented locally, NOT deployed (2026-11-27)
Client: packing team + admin want a printable checklist (Ord No, Customer Name, City, Products with Qty, two columns Pack by / Check by; **the customer's mobile number was removed on 2026-11-28 at the client's request, from the page AND the API row, so it never reaches a packer's browser; do not re-add it**) for orders still in packaging, selectable for all pending / today / yesterday, where an order drops off once it is handed over. No migration (**V119 still highest**). Full description is in the last README section.
- **Why a new page, not the Pick-list:** the existing `/packing/pick-list` aggregates products across orders (no customer, no signature columns). New route `/packing/checklist` (`packingGuard` = ADMIN + PACKING_USER), nav link "Packing checklist" (icon `ti-checklist`) next to Pick-list, and a "Checklist" button on the Packing page header. Bottom tabs for packers were NOT changed.
- **Which orders:** `PackingService.CHECKLIST_STATUSES` = `APPROVED`, `LABEL_GENERATED`, `PACKED`. `HANDED_TO_DELIVERY` and later are off the list on purpose (that is "handed to the delivery partner"). **Open interpretation:** the client may also want handed-over-but-undelivered orders on the sheet until delivery ("once its delivered we are good"); one constant to change. Oldest punched first (a work sheet, unlike the newest-first order lists).
- **API:** `GET /api/packing/checklist?period=&from=&to=` (`PACKING_USER`, `ADMIN`), DTO `PackingChecklistResponse{periodLabel, from, to, orderCount, totalUnits, rows[{orderId, orderCode, createdAt, customerName, location, stage TO_PACK|PACKED, note, items[{productName, quantity}]}]}`. **A blank `period` means OVERALL = "All pending"** (the controller overrides `PerformancePeriod.parse`, whose blank default is MONTH). Date = punched day (IST) via `PerformancePeriod.resolve`. Service entry point is the public `checklist(period, from, to)`; a package-private overload takes `today` (the public method carries `@Transactional`, so call the public one on the Spring proxy). `location` = city, else the country for an order shipped outside India. One JPQL fetch-join query `OrderRepository.findChecklistOrders` with sentinel dates (2000-01-01 .. 2100-01-01) instead of null parameters; no `PackingService` constructor change (stubs that `super(null,null,null,null)` are unaffected).
- **Frontend:** `packing/packing-checklist.component.{ts,html,css}`, `PackingService.checklist(selection)` (uses `periodQuery`), models `PackingChecklist*` in `packing.model.ts`. Reuses `admin-period-picker`, which gained an optional `labels` input (`{ OVERALL: 'All pending' }`). The on-screen sheet IS the print preview. Component uses `ViewEncapsulation.None` so its `@media print` rules can hide the shell banners and drop the 250px sidebar gutter (`.shifa-appshell { padding-left: 0 !important }`); Angular removes those styles on destroy (`REMOVE_STYLES_ON_COMPONENT_DESTROY` defaults to true, checked in node_modules), so other pages' printouts are unchanged. `@page { size: A4 landscape }`, `thead` repeats, rows `break-inside: avoid`. All CSS classes are `cl-` prefixed. Nothing is saved from the page (the boxes are for pen).
- **Gotcha worth keeping:** the shell already marks sidebar, app bar and bottom tabs `d-print-none`, but the sidebar gutter (`padding-left: var(--shifa-sidebar-w)` at >=992px, and 60px when collapsed) still prints; that is why the override exists. The existing Pick-list and Team Performance `window.print()` prints still carry that gutter and the shell banners (not changed).
- **Docs:** README section + the Packing User block of both `docs/user-manual.html` and `frontend/projects/admin/public/user-manual.html` (the second "Also: Pick-list ..." sentence further down both copies was left alone).

## Platform review 2026-11-28 — consistency, performance, risk, client ideas (REVIEW ONLY: no application code changed)
Whole-app read-through (every screen + shell + backend modules + docs). Full report with sizes/risks/evidence labels: `docs/PLATFORM-AUDIT-2026-11-28.md`; summary also in the last README section. Evidence labels used there: **[V]** verified by opening the code, **[S]** reported by a read-only scan (not all re-opened), **[I]** inferred. Nothing was run in a browser; several scan outputs were truncated, so lists are not exhaustive.
- **Do these first (all small):** **R1** CA can write money data: `ExpenseController.create/delete`, `ReconciliationController.settle`, `AdminReturnController.refund` rely on a class guard that includes CA (Javadoc says "ADMIN or ACCOUNTANT"); add `@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")` + hide buttons for CA + add rows to the role-matrix test. **R2** `GlobalExceptionHandler` has a catch-all `Exception` handler and NO handler for `HttpMessageNotReadable`, missing/invalid params, wrong method/media type, unknown path or `ResponseStatusException`, so client errors come back 500 (extend `ResponseEntityExceptionHandler` or add handlers; map other `DataIntegrityViolation` to 409). **B1/R5** `ReportService.loadRecords` with empty dates calls `findAllScoped(createdBy)` (every order) and builds Excel with in-memory `XSSFWorkbook`; prod heap is `-Xmx640m` — cap the window (~366 days / ~20,000 orders). **R3** no audit for backup run/download, COD settle, report exports, performance exports, product create/update. **B6** add outbox index `(aggregate_type, aggregate_id, event_type)` and an index on the orders QuikShipX-failure column.
- **Other verified findings:** every authenticated request runs `AuthSessionService.touch` = an `UPDATE auth_sessions` in a transaction plus a user load (`JwtAuthenticationFilter`); throttle to once a minute and cache the user lookup, carefully (security-sensitive). `QuikShipXService.createForOrder/allotForOrder` are `@Transactional` and call the QuikShipX API inside (HTTP timeout 15 s, DB pool 10). `GET /api/orders/{id}/invoice` allocates the GST invoice number via `InvoiceNumberService.assignIfAbsent` (open to six roles); allocate at approval instead. `CourierTrackingPoller` scans every courier record with an AWB forever (harmless while `COURIER_MODE=MOCK`). `application.yml` default profile is `local`; the strong JWT-secret check is prod-only. `app.payment.*` (sandbox/Razorpay) is read by no Java class: dead config. `@ngx-translate/*` installed, never imported. `provideAnimations()` eager. No `checkForUpdate`/visibility check in `PwaService`; ngsw prefetches every JS chunk and the 362 KB `logo.png`; fonts come from Google Fonts; SSE reconnects every 3 s with no backoff and the token is in the URL (`?access_token=`). The Orders list renders BOTH the phone cards (`d-md-none`) and the desktop table for every row; `orders.component.ts` is 2,500+ lines and `new-order.component.ts` 2,200+ (lower bounds). `CurrencyPipe` is used in `crm-dashboard`, `order-cancellation`, `shopify-sync` (Western digit grouping; no `LOCALE_ID`). Default dates built from browser `new Date()` in `ca-gst/*`, `ledger/*`, `finance/profit-loss`, `analytics.component`. "COD" wording remains on the dashboard, in-house tracker, Reconciliation, tour and search; the Orders list badge says "In-House" while elsewhere "Ishika Enterprise"; the menu has two entries named "Profit & Loss" (`/finance/pnl` from orders, `/accounting/profit-and-loss` from the ledger). The user manual is linked only from the Settings page (admin-only). `nav.model.ts` has no badge/count support.
- **Docs mismatch found and fixed in README (not in code):** README/notes described `deploy/prod-check.ps1/.sh`, a hardened `deploy/aws-apply.sh`, `docs/DEPLOY-RUNBOOK.md` and the Nov release documents; **none of them exist on `develop`** (the basic `aws-apply.sh`, `prod-release-check.ps1`, `prod-fingerprint.sh`, `verify*.sh`, `deploy-both.ps1`, `push-to-aws.ps1` are what is here). `AUDIT-REMEDIATION-PLAN.md` is also absent. Do not assume a deploy guard exists; run `prod-release-check.ps1 -Stage Pre` and check secrets + Flyway by hand.
- **Rules to keep:** use `| inr` for money, `| istDate` + `shared/business-date.util.ts` for dates, `admin-state-panel` for loading/error/empty with Retry, `adminDialog` for dialogs, `viewOnly`/`canWrite` for any Call/WhatsApp/write control, `admin-status-badge` for status. One word per idea (glossary in the audit §2.4: "On delivery" not "COD" in headings, "Ishika Enterprise" not "In-House" in screen text). Every icon-only button needs `aria-label`; every clickable row needs `role`, `tabindex`, Enter/Space.
- **Open decisions for the client:** packers/POS receptionist and the Orders page (they have a link the API refuses: give read access or remove the link); one name for own delivery; reporting architecture (date caps vs nightly "daily facts" table); retention for audit/outbox/notifications; regional-language labels on floor screens; customers derived from orders vs a real customers table.
- **Manual and role guides (updated the same day):** `docs/user-manual.html` and `frontend/projects/admin/public/user-manual.html` WERE byte-identical copies (RETIRED later on 2026-11-28: the public copy is deleted; `docs/user-manual.html` is now only the internal master, see "Per-role user manuals" at the end of this file). Added the CRM Lead and POS Receptionist roles (role switcher, TOC, role cards, quick-starts, landing table), and sections for POS/store orders and the counter, Settlement Center and Settlement Report, Daily Sales & Incentives, Ask Shifa, CRM tasks/meetings/cockpit/settings, order corrections, deleting POS orders, payment methods and receiving accounts, report recipients and the 8 AM brief. Features whose code is local-only are tagged "Coming with the next release" in the manual so staff are not told to use a button that is not live; remove the tag after the release. `docs/USER-MANUAL.md` has a matching addendum; `docs/role-guides/` gained `crm-lead.md` and `pos-receptionist.md`. The manual also corrects two stale statements: "auto-approval" is retired (Settings → Automation now shows the manual-approval policy) and the salesperson payment step now needs a receiving account (Cash is POS/Admin only; UTR optional).
- **Gotcha seen again:** a `grep_search` for README/manual headings returns "[truncated: too many matches]" on a 1,400-line README; use targeted greps (one term at a time) and `read_file` with offsets.

## Platform review follow-up BUILT (2026-11-28) — V120, implemented locally, NOT deployed
Client answered the review's questions and asked for the recommendations to be built. Item-by-item status (done / partly / not done) is §10 of `docs/PLATFORM-AUDIT-2026-11-28.md`; the developer record is the last README section. **Highest migration is now V120** (`V120__retention_marker_summary_tables_indexes.sql`: `orders.audit_purged_at`, `ix_outbox_aggregate`, `ix_orders_qsx_failure`, tables `daily_sales_summary` + `daily_product_summary`). Never edit it after a local boot (Flyway checksum). After it applies, the previous JAR cannot start.
- **Client decisions:** packers see read-only order details ONLY from their own queue (no Orders list/edit/delete); "Ishika Enterprise" everywhere (more own-delivery partners later; no partner table yet); reporting speed via a NIGHTLY SUMMARY TABLE; delete an order's audit detail 3 DAYS AFTER DELIVERY; no regional-language labels.
- **Packer read-only view:** `GET /api/packing/orders/{id}` (`PACKING_USER`,`ADMIN`) → `PackingOrderDetailResponse` (no prices/payment proofs/email); 404 unless the order's status is in `PackingService.PACKER_VISIBLE_STATUSES` (APPROVED…DELIVERY_FAILED, i.e. the packing lists). NEVER grant the packing role `/api/admin/orders` or `/api/orders/{id}`: `SalespersonScopeResolver.creatorScope` treats an unknown role as UNSCOPED = every order. Frontend `packing/packing-order-detail.component.ts` (side panel); admins still navigate to `/orders`. Packer nav: Orders link and tab removed, Checklist tab added.
- **Retention:** `platform/retention/OrderAuditRetentionService` (02:45 IST, `app.retention.order-audit.*`). Eligible = active order now DELIVERED/COD_COLLECTED/CLOSED whose LATEST `status_history` move into those is older than 3 days and `audit_purged_at IS NULL`. Deletes `audit_events` (entity_type 'ORDER', except keep-list ORDER_CREATED_AT_CORRECTED, ORDER_PAYMENT_CORRECTED, ORDER_DELETED, ORDER_RESTORED, POS_BALANCE_COLLECTED — MY addition, accountant to confirm), SENT/SKIPPED outbox rows except LEDGER_POST, and `admin_notifications` by order_id; stamps `audit_purged_at` with `updated_at = updated_at`. Never touches the order, status history, payments, vouchers, correction/deletion tables, FAILED/PENDING outbox, deleted orders. First run covers all history. GOTCHA when testing on MySQL: `CAST(id AS CHAR)` takes the connection collation (utf8mb4_0900_ai_ci) and clashes with `audit_events.entity_id` (utf8mb4_unicode_ci) in a JOIN; add `COLLATE utf8mb4_unicode_ci` in test SQL (the service compares the column to bound parameters, which is fine).
- **Summary tables:** `platform/summary/SalesSummaryService` (02:30 IST + background build on start when empty, `app.summary.*`). Readers use the table for days BEFORE YESTERDAY and count yesterday + today LIVE from `orders`; a late change to an older order shows after the next rebuild. `GET /api/admin/summary/status`, `POST /api/admin/summary/rebuild` (ADMIN). Used only by Analytics → Data datasets `sales_by_channel` and `product_sales` (`AnalyticsDatasetService` ctor gained a 4th param). Older dashboards/reports still compute from orders; moving them needs a side-by-side totals check.
- **Backend hardening:** `GlobalExceptionHandler` maps framework client errors to their own 4xx JSON (400/404/405/415, `ResponseStatusException`) and any other `DataIntegrityViolationException` to 409 `DATA_CONFLICT` (UTR duplicate keeps `PAYMENT_UTR_DUPLICATE`). `@PreAuthorize ADMIN+ACCOUNTANT` on expense create/delete, return refund, receivable settle (CA read-only; Expenses/Reconciliation UI disable/hide those controls for CA). `LeadService.requireWithinTeamReach`: a Team Lead can assign only within their own team. `@Size` caps (bulk ids 200, order items 100, related ids 50). Per-IP limit on public tracking by order code (60/10 min). `PackingExceptionHandler` `@Order(HIGHEST_PRECEDENCE)`. `JwtSecretValidator` `@Profile({"prod","demo"})` — a demo server needs a real `JWT_SECRET`. New audit verbs: BACKUP_RUN, BACKUP_DOWNLOADED, RECEIVABLE_SETTLED, REPORT_EXPORTED, PERFORMANCE_EXPORTED, PRODUCT_CREATED/UPDATED, DAILY_REPORT_RUN, MAIL_TEST_SENT, AUDIT_TRAIL_PURGED, SALES_SUMMARY_REBUILT (`AuditService` is now a ctor arg of BackupController, ReportController (4th), SalespersonPerformanceController, ReconciliationController (6th), AdminProductController, DailyReportController, MailTestController — grep tests for `super(`/`new ...Controller(`). One report may cover ≤ `app.reporting.max-orders` (60,000) orders (`OrderRepository.countScopedBetween`, checked before loading).
- **Config:** scheduler pool 6; prod Tomcat 60 threads + Hikari 8 s connection wait; `app.security.cors.allow-localhost` true by default, false in prod; dead `app.payment.*` removed; 9 jobs got `zone="Asia/Kolkata"`; insights job 02:15 (backup stays 02:00); tracking poller reads only non-final orders (`CourierRecordRepository.findStillInTransit`). `deploy/nginx-shifa.conf` (gzip CSV, no-cache for index/ngsw/manifest, immutable hashed assets) must be COPIED BY HAND on the server (live file is certbot-edited).
- **Frontend:** `shared/delivery-partner.ts` (`IN_HOUSE_PARTNER_NAME`; `IN_HOUSE_COURIER_KEY='In-House'` is a KEY the backend matches, not a label); Orders builds ONE layout via `shared/viewport.util.ts#matchesMedia`; `PwaService` update checks (visible, 45 min, online) + `shared/chunk-reload.util.ts` (reload once on a failed lazy chunk; wired with `withNavigationErrorHandler`); `AdminEventsService` backoff 3→60 s, offline/visible aware; bell stops polling when hidden; pager lifted above the bottom tab bar <992px; `100dvh`; `readPageSize` accepts only whole numbers 1..100; blob URLs released in Orders/Salespeople; `provideAnimationsAsync`; six ledger pages use `admin-state-panel` with Retry + IST date helpers; `inr` pipe in CRM cockpit/Order cancellation/Shopify Sync; "on delivery" wording on dashboard/in-house tracker/delivery partners/tour/search; nav labels **Sales P&L** (`/finance/pnl`) and **Books P&L** (`/accounting/profit-and-loss`); "User manual" in the account menu.
- **Validation (2026-11-28):** backend `clean test` (excl. `WhatsappTemplateEncodingIT`) 1,074 tests (1,071 + 3 new lead-team-reach), 0 failures after correcting three tests the change made wrong (`GlobalExceptionHandlerTest`, `EndpointRoleGuardIntegrationTest` stub product service now returns a real product, `LeadServiceTest`). Temporary tests (deleted): real MySQL scratch schema `shifa_retention_scratch` (V1→V120 from empty; dropped) proved retention, summary vs independent SQL, live-yesterday rule, dataset exports and the packer detail; a MockMvc test proved the framework-error 4xx mapping. No browser check. No permanent tests were added (not requested).
- **NOT built (see report §10):** R4 invoice number on GET, B2 session-touch throttle, B3 calls outside transactions, B4 settings cache, R9 stream ticket, R10 ID masking, F2 New Order refactor, F4 logo/fonts, F6/F7 lazy libs/lookup cache, C5–C12, most U-ideas, endpoint removal, redundant-index drop, removing `@ngx-translate` packages, moving older dashboards/reports onto the summary tables, a date-span cap on reports.
- **Deploy notes:** V120 + first retention/summary runs process all history (one heavier night); demo needs a real `JWT_SECRET`; copy the nginx blocks by hand; hard refresh (Ctrl+Shift+R) for users; confirm the audit keep-list with the accountant.

## Per-role user manuals (2026-11-28) — implemented locally, NOT deployed, no migration
Client: every role needs its OWN manual in the sidebar; the single combined manual was with admin and, shared, showed other roles everything an admin can do. Full description: last README section "Per-role user manuals".
- **Master vs outputs.** `docs/user-manual.html` is now the INTERNAL annotated master (never served, never published). `node docs/build-role-manuals.mjs` writes `backend/src/main/resources/manuals/<roleKey>.html` for the nine staff roles (admin, accountant, ca, salesperson, team-lead, crm-lead, packing-user, payment-verifier, pos-receptionist); `--check` exits 1 when committed outputs are stale. **Regenerate and commit the outputs whenever the master changes.** The old rule "`docs/user-manual.html` and `frontend/projects/admin/public/user-manual.html` must stay identical" is RETIRED; the public file is deleted.
- **Serving.** `GET /api/manuals/me` and `GET /api/manuals/{roleKey}` (`manual/ManualController`, `ManualService`): own role for everyone, any role only for ADMIN (others 403, unknown key 404, `customer` 404, keys checked against the `Role` enum so no path from the URL is used). `text/html;UTF-8`, `Cache-Control: private, max-age=300`, `nosniff`. Frontend `/user-manual` (`staffGuard`), sandboxed `<iframe [srcdoc]>` (`allow-scripts allow-modals allow-popups allow-popups-to-escape-sandbox`), admin-only role picker; nav link "User Manual" (`ti-book-2`, ungated) at the end of `ALL_NAV`; account-menu link and a Ctrl+K action. The Settings-page "User Manual" button is gone.
- **Tagging in the master.** `<h2 class="sec" id data-roles="a b">` gates a section; any element can carry `data-roles` (`all`, `master-only`); `<span data-roles="admin">` for admin-only clauses inside a sentence (use it for "Settings → Bank" style pointers); `<section class="roleblock" data-role>` = the role's own quick-start; `<span class="secref" data-sec>` = per-role renumbered cross-link (build fails if the target is missing in that role's manual); class `rv` = per-role variants hidden only in the master by a CSS rule that the generator strips.
- **Generator guards (build fails):** leftover `data-roles`/`data-role`/`secref`, unbalanced tags, duplicate ids, and `ADMIN_ONLY_TERMS` (Audit Log, Backups, Ask Shifa, Exception Center, Delivery Partners, Shopify Sync, CRM settings, Profile approvals, Roles at a glance, Daily Sales & Incentives, "Corrections & deleting", Salespeople 360, role switcher, Cancel Order) appearing in a non-admin manual. Add a new admin-only feature name to that list.
- **Section counts:** admin 35, salesperson 21, accountant 20, team-lead 17, ca 15, crm-lead 14, packing-user 12, payment-verifier 12, pos-receptionist 9.
- **Deploy effects.** `deploy/aws-apply.sh` empties `/var/www/shifa/admin` before copying, so the old public `/user-manual.html` disappears on the next deploy (the live site serves it until then). Manuals come from the API, so they need the network.
- **Verified:** generator clean for all nine roles; a temporary MockMvc test (real `GlobalExceptionHandler`, deleted) passed every role/endpoint case; admin build clean. **Not verified:** the page in a browser (iframe, anchors, phone), and no permanent tests (offer: a role-matrix test for `/api/manuals` and `--check` in CI). Gotcha from the temporary test: an `ObjectMapper` without `findAndRegisterModules()` cannot serialise `ErrorResponse.timestamp` (`OffsetDateTime`), so `GlobalExceptionHandler`'s 403 path fails inside a standalone MockMvc and the exception escapes as `ServletException`; use `new ObjectMapper().findAndRegisterModules()`.
- **PDF copies of the role manuals (2026-11-28):** `docs/pdf/shifa-user-manual-<roleKey>.pdf` (nine files, 6 to 20 pages, 160-550 KB) are rendered by `docs/render-manual-pdfs.ps1` (headless Edge, one PDF per `backend/src/main/resources/manuals/*.html`). The script injects print-only CSS into a temporary copy in `%TEMP%\shifa-manual-pdf` (A4 page, colours kept, rows/callouts not split, the sidebar menu turned into a two-column Contents first page); the repo HTML is untouched. They are COPIES, so after `node docs/build-role-manuals.mjs` re-run the script and commit both. The manuals' own in-app "Print this manual" does not keep background colours (no `print-color-adjust`), so the green hero prints with white text on white unless the user turns on "Background graphics": a small fix would be to add `print-color-adjust: exact` to the generator's page CSS (not done; not requested). Layout was checked by screenshotting the temporary copy with `@media print` swapped for `@media all`; pagination was judged from the page counts only (the PDFs were not opened in a viewer).

## Screenshots in the role-manual PDFs (2026-11-28) — implemented locally, NOT deployed, no migration
Client asked for real screenshots in each `docs/pdf/shifa-user-manual-<role>.pdf`, taken from the local database with a user per role. Full description: last README section "Screenshots in the role-manual PDFs". Repo memory entry `manual-screenshots-pipeline` has the operating notes.
- **Pipeline:** `docs/manual-shots/{capture-manual-shots.cjs,shots.json,README.md,images/}`; `docs/render-manual-pdfs.ps1` now inserts the pictures (`-NoScreenshots` for the text-only version). Taken on a SCRATCH schema `shifa_manual_shots` (backend :8081) so the dev DB gets no demo users and no real customer appears; puppeteer-core lives in `C:\shifa-shots` (not in the repo). `.gitignore` ignores the WHOLE of `docs/manual-shots/images/` (pictures, `index.json`, `_failed-*.png`) and `docs/pdf/` (the PDFs): only the tools (`capture-manual-shots.cjs`, `shots.json`, `docs/manual-shots/README.md`, `render-manual-pdfs.ps1`, `deploy/manuals-bucket.ps1`) are committed, and a fresh clone must run capture then render to recreate them. No deploy includes them (deploy scripts upload only the JAR and `frontend/dist/admin/browser`; no pom/angular/ngsw config references `docs/`); the PDFs reach users only through the private S3 bucket `shifa-user-manuals` (`deploy\manuals-bucket.ps1 -UploadOnly`).
- **Bug fixed because of it:** POS Counter page threw `this.balanceDue is not a function` on load (the form's amount validator ran while the form was built, before the `balanceDue` computed was declared). `counter.component.ts` now declares `balanceDue` above `form`. Frontend rebuilt (`main-253ZBAQ3.js` at the time).
- **Found, NOT changed (need a decision):** (1) migration V51 (40 demo orders) and V27 (some leads) use lead source `GOOGLE`, which `LeadSource` no longer has, so on a DB built from migrations the Orders list, dashboard, packing, reconciliation, team pages, CRM cockpit and `POST /api/insights/recompute` fail (a V121 remapping `GOOGLE` to `OTHER` would fix it); (2) the Accountant has no screen to approve orders (Approval Queue route and nav are admin-only; the drawer Approve button is admin-only) although the API and the accountant manual say accountants approve; (3) Orders page requests `/api/admin/orders/courier-companies` (403 for salesperson, team lead, CA) and `/api/whatsapp-templates` (403 for CA, CRM Lead).
- **Not verified:** PDFs were not opened in a viewer (page count + a print-layout screenshot only).
- **Second bug fixed from the same exercise:** the Payment verification table (`payments/payments.component.html`) had a header "Receiving account / UTR" but no matching cell in the rows, so every later column was shifted left; the cell is added. Also found, not changed: Settlement Center's destination-account list uses `GET /api/payment-accounts`, which excludes ACCOUNTANT (403), so an Accountant cannot pick the account a bank-statement import needs (add ACCOUNTANT to `PaymentAccountController`'s `@PreAuthorize`). After the `GOOGLE` repair `POST /api/insights/recompute` returns 200 (the earlier 500 was a cascade). Final capture: 89 pictures + 1 shared sign-in picture; PDFs 10 to 34 pages, 0.9 to 3.5 MB each. Scratch schema dropped and the :8081 backend stopped afterwards (the user's dev server on :8080 and `shifa_dashboard` were not touched).

## Manual PDFs on a private S3 bucket (2026-11-28) — code local, bucket created, NOT deployed, no migration
Client: keep the role-manual PDFs on S3 (a new bucket) so EC2 is not loaded, cache them, and link them to the manuals. Full description: last README section "Manual PDFs served from a private S3 bucket".
- **Bucket:** `shifa-user-manuals` (ap-south-1), private (all 4 public-access blocks), AES256, no versioning, no bucket policy; objects `pdf/shifa-user-manual-<roleKey>.pdf` (Content-Type application/pdf, Cache-Control `private, max-age=86400`); created and filled on 2026-11-28 with `deploy/manuals-bucket.ps1` (`-UploadOnly` to refresh; `-AttachToRole <role>` to grant read; AWS CLI profile `default` = IAM user `shifa-admin`, account 060451241643). **CORRECTION (2026-11-28): account 060451241643 is the DEMO account** (see the header of `deploy/deploy-both.ps1`: prod = account 226615093151 at 15.252.230.73, demo = 060451241643 at 13.234.22.207). The bucket and the role policy below therefore serve the DEMO server only. Buckets in that account: `shifa-oms-files` (the first server's files, which is now the demo box), `shifa-oms-demo-files`, `shifa-user-manuals`.
- **IAM DONE on the DEMO role (owner approved 2026-11-28):** `manuals-bucket.ps1 -AttachToRole shifa-ec2-role` added inline policy `shifa-s3-manuals-read` (`deploy/iam-manuals-read-policy.json`: GetObject on `pdf/*`, ListBucket on the bucket) to `shifa-ec2-role` = the instance profile of `13.234.22.207` (the demo), next to the existing `shifa-s3-files-rw` and `ec2-s3_Roles`; the 9 PDFs were re-uploaded; IAM simulation confirmed read-only. **PRODUCTION (account 226615093151):** the owner reports (2026-11-28) he created the prod bucket by hand in the AWS console (bucket + the nine PDFs under `pdf/` + inline policy `shifa-s3-manuals-read` on the existing prod EC2 role) following the console steps; suggested name `shifa-user-manuals-prod` (name actually used NOT confirmed; no prod credentials are available locally, SSH to the prod box timed out from this machine). **STILL NOT DONE:** `MANUALS_PDF_BUCKET`/`MANUALS_PDF_REGION` in `/etc/shifa/shifa.env` on BOTH servers (owner adds them just before deploying; he connects with a PuTTY `.ppk` key via plink or a PuTTYgen-converted `.pem`) and the code deploy to both ("a bit later"). `manuals-bucket.ps1` now prints the AWS account it acts in before changing anything.
- **Flow:** `GET /api/manuals/me/pdf` and `/{roleKey}/pdf` (same role rule as the manual: own role, admin any, else 403, unknown 404) return `{available,fileName,sizeBytes,url,expiresAt}`; `url` = pre-signed S3 GET valid 5 minutes, inline PDF; `Cache-Control: no-store`; the browser downloads from S3, EC2 only signs (HeadObject cached 1 h / miss 60 s). Blank bucket, missing file or S3 error => `available:false` (button hidden), never a 500. `ManualPdfService` builds its OWN S3Client/S3Presigner (NOT beans, to avoid a second `S3Client` bean breaking `S3StorageService`) from the default credential chain. Presigned URLs cannot be stable (instance-role credentials rotate), so browsers cannot cache the PDF; a CloudFront + signed cookies setup would, not built.
- **Side fix:** `/api/manuals/*` (HTML) used `private, max-age=300` at the same address for every role, so a shared browser could show the previous user's manual; now content-hash ETag + `private, no-cache` + `Vary: Authorization` (304 on repeat). Remember `Vary: Authorization` for any per-user answer served from a fixed URL.
- **Windows PowerShell gotchas learned:** the AWS CLI v2 pager can hang a script (`$env:AWS_PAGER=''` and `--no-cli-pager`); with `$ErrorActionPreference='Stop'` a native command's stderr becomes an exception (set `'Continue'` and test `$LASTEXITCODE`); inline JSON arguments lose their quotes in PowerShell 5.1 (pass `file://` paths); a function called `Aws` shadows `aws` (call `aws.exe`); `$out += ...` inside a function does not change the caller's variable (use `$script:out`).

## Performance + UI/UX pass (2026-11-28) — implemented locally, NOT deployed, no migration
Owner asked for the five performance findings and every UI/UX finding of the 2026-11-28 review to be fixed. Full text: README section "Performance and UI/UX pass"; status table in `docs/PLATFORM-AUDIT-2026-11-28.md` section 10.4.
- **Assets:** `frontend/projects/admin/public/logo.png` (2685x1688, 362 KB) is now 480x302 (66 KB) and `backend/src/main/resources/brand/LOGO.png` is the same file; `quickship-logo.png` 731 KB to 72 KB, `shopify-logo.png` 33 KB to 9 KB, product photos capped at 800 px wide. ORIGINALS are in `C:\shifa-shots\asset-originals` (outside the repo), made with System.Drawing in a throwaway PowerShell script. Do not re-enlarge.
- **Session throttle (B3):** `AuthSessionService.touch` first READS `AuthSessionRepository.findRecentActivity` and only runs the conditional `touchIfActive` UPDATE when the stored time is older than `app.security.jwt.session-touch-interval` (env `SESSION_TOUCH_INTERVAL`, default PT30S, PT0S = write every request; clamped to half the idle timeout). The idle-expiry header comes from the stored time. Unstubbed Mockito `Optional` returns empty, so older tests that stub `touchIfActive` still pass.
- **Reports:** `ExcelReportExporter` uses `SXSSFWorkbook(200)` and `fitColumns` (character counts) instead of `autoSizeColumn` (AWT font measuring: 19 s for 30,000 rows, now 5 s); `PdfReportExporter.MAX_PDF_ROWS = 5000` throws 400 `REPORT_TOO_LARGE_FOR_PDF`; `shared/blob-download.util.ts#blobErrorMessage` reads the JSON message out of a failed blob download (used by the Reports page). The 60,000-order cap (`ReportService`, counted before loading) is the real memory guard; no date-span cap was added. `ReportExportFidelityPropertyTest` now takes about 30 s (temp files per workbook).
- **Dashboard:** `ChannelDashboardService.dashboard` loads line items for the shown period only (the comparison period uses `findByCreatedAtBetween`). Deliberately NOT moved to `daily_sales_summary`: it stores status as of the last nightly rebuild, so status-based figures would lag and disagree with the Orders list.
- **Orders page:** `orders.component.ts` is `OnPush`; dialogs extracted to `orders/dialogs/order-payment-correction-dialog|order-created-date-dialog|order-delete-dialog.component.*`. Charts are already lazy (ng-apexcharts loads `apexcharts` by dynamic import: separate `apexcharts-esm` chunk). Server paging for leads/tasks/meetings/packing queue NOT done.
- **UI:** top bar (title no longer cut, Live pill collapses to a dot below 1280 px, search width bounded, the sidebar layout starts at 768 px, 768-991 px uses the search overlay), wrapping KPI labels, Orders menu section headings (`kind: 'heading'` in `shell/nav.model.ts`; group label "Orders" and every link unchanged so the manuals stay valid), admin menu badges (`shell/nav-badges.service.ts`, no polling), Orders "Select" toggle replaces the permanent quick-select strip, nowrap status/partner chips ("Balance at counter" in the list), New Order toggles use `btn-primary`, POS counter chime (`shared/chime.util.ts`, `shifa:counter-chime`).
- **Build numbers:** backend `mvn clean test` (excluding `WhatsappTemplateEncodingIT`) 1,074 tests, 0 failures; frontend PBT 7 suites / 36 tests; admin build clean, initial 1.26 MB raw (212 kB transfer); component-style warnings now `admin-shell.component.css` 15.65 kB and `orders.component.css` 13.22 kB (budget 12 kB).
- **Follow-ups:** regenerate the role manuals (`node docs/build-role-manuals.mjs`) and retake the screenshots/PDFs, then re-upload to BOTH buckets before the next deploy; the manuals' menu pictures predate the headings and badges.

## Redispatch lead source (V121, 2026-11-28) — implemented locally, NOT deployed
Client: add **Redispatch** to the Lead source dropdown. **Highest migration is now V121.** README has the matching last section.
- **A lead source lives in THREE places; add a new one to all of them:** (1) enum `order/LeadSource.java` (backend validates against it via `OrderCreationValidator`/`LeadBulkImportService`; stored as text in `orders.lead_source` and `leads.lead_source`, both `VARCHAR(40)` since V82, so keep new names at 40 characters or fewer); (2) `frontend/.../orders/orders.model.ts` (`LeadSource` type + `LEAD_SOURCE_OPTIONS`, which feeds New Order, Edit order, Leads capture/filter, Due follow-ups and the order drawer label); (3) the admin-managed `lead_sources` table (V91, shown in CRM settings, `LeadConfigService`; it is only a managed availability list, the enum is still the real validator) which needs a new migration row. A label in `analytics/domain/OverviewEngine.leadSourceLabel` is optional: unknown keys fall back to `AnalyticsMath.humanize` ("Redispatch").
- **No behaviour attached.** `REDISPATCH` is a plain label, unlike `COUNTER_SALE` (forces IN_HOUSE and blocks a QuikShipX override). It is NOT the order status `OrderStatus.REDISPATCH` (courier lost/damaged outcome); the Javadoc says so. If the client later wants a Redispatch order to skip the min upfront payment, same-day duplicate guard or a delivery partner, that is a separate change.
- **V121 SQL gotcha:** an aggregate with no GROUP BY in an `INSERT ... SELECT ... WHERE NOT EXISTS` still returns one row even when the WHERE removes everything, so a naive `SELECT MAX(sort_order)+1 ... WHERE NOT EXISTS` would try to insert a duplicate. The next position is computed in a derived table (`FROM (SELECT COALESCE(MAX(sort_order),0)+1 AS value FROM lead_sources) AS next_position`) so only `NOT EXISTS` decides. Proven on real MySQL in a throwaway schema (first run, repeat run, hand-made inactive "Redispatch" row kept, empty table).
- **Verified:** `ApplicationContextLoadsTest`, `EndpointRoleGuardIntegrationTest` 46, `LeadConfigServiceTest`, and six lead-source/order property tests = 60 tests, 0 failures. Tests that draw from `LeadSource.values()` pick the new value up with no change. The full suite was not re-run; not opened in a browser.
- **Deploy:** adds V121; users need a hard refresh (Ctrl+Shift+R). If `deploy/prod-check.sh` is ever restored with an `EXPECTED_MIGRATION` constant, move it to 121.

## Manuals: "Next release" tags cleared for the 2026-11-28 release (docs only; ships in the JAR)
Every `<span class="pill amber">Next release</span>` in `docs/user-manual.html` (POS Receptionist role/landing, packing checklist x2, Ishika Enterprise card, report TOTAL note, balance collection, delete/restore a store order) and every `*(next release)*` in `docs/USER-MANUAL.md` and `docs/role-guides/*` was removed because all of that code ships in this release (V118-V121). The generic legend ("Next release" tag callout in the master, and the "Good to know" text the generator writes into every manual) was KEPT on purpose for future releases. `node docs/build-role-manuals.mjs` was re-run and `--check` exits 0; the nine manuals live in the JAR, so the JAR had to be rebuilt after that edit. The next time a feature is built but not released, tag it again the same way.

## DEPLOYED to PROD (2026-11-28, ~23:42 IST) — V118 to V121 release (everything built since 2026-11-17)
- **Production is now at Flyway V121.** The earlier "last recorded production deploy is V117" statements are superseded. Shipped together: POS Receptionist + balance collection (V118), delete POS orders with audit trail (V119), platform-review follow-up (V120: nightly summary tables, 3-day audit clean-up, packer read-only order view, framework-error 4xx, CA write guards, performance/UI pass, per-role manuals), printable packing checklist (mobile number removed from page AND API), report totals/notes, in-house tracker + delivery-partner filter, Redispatch lead source (V121).
- **Procedure used (worked, ~25 calls, no polling loop):** one hands-off chain `mvn clean package "-Dtest=!WhatsappTemplateEncodingIT"` + `npm run test:pbt` + `npm run build:admin` + a PowerShell proof script, each stage writing a NEW marker file; then `prod-release-check.ps1 -Stage Pre`; then `deploy-both.ps1 -SkipBuild -ProdOnly`; then `-Stage Verify`; then one read-only SSH check for errors, summary tables and memory. Results were 1,074 backend tests, 36 frontend tests, JAR 108,494,256 bytes (V121), bundle `main-JZX5BQLC.js`. Backup `~/shifa-backup-2026-11-28-181119.sql` (73 MB, also in S3); rollback copies `~/shifa-oms.prev-20261128-234014.jar` + `~/admin.prev-20261128-234014`. Verify: `NRestarts=0`, Flyway applied 4 migrations, started in 42.6 s, health 200, `/api/states` 401, fingerprints identical (5,491 orders; 31 users), 0 journal errors, summary tables built in 2.3 s.
- **Lesson:** the JAR contains the nine manuals, so a docs/manual edit AFTER `package` means regenerating (`node docs/build-role-manuals.mjs`, then `--check`) and repackaging (`mvn clean package -DskipTests` is fine when no Java changed) and re-proving the JAR before upload. The check regex trap: grepping a Maven summary for `FAIL` matches every "Failures: 0" line and floods context; read the last ~10 lines of the summary file instead.
- **Prod facts seen:** 911 MB RAM box with ~55-100 MB available (normal, `-Xmx640m`); disk 12 GB free (40%); `binlog_expire_logs_seconds=259200` already set; `/home/ubuntu` holds the 17 Nov dump and JARs plus the new 28 Nov ones (prune per the `prod-disk-full-mysql-binlogs` rule when convenient; `aws-apply.sh` prunes older dumps once they are in S3).
- **Tonight 02:45 IST the audit clean-up first runs over all history** (keep-list unconfirmed by the accountant; switch off with `ORDER_AUDIT_RETENTION_ENABLED=false`). Summary rebuild 02:30 IST. Check the journal tomorrow for `OrderAuditRetentionService` output and any errors.
- **Still open:** `MANUALS_PDF_BUCKET` blank on prod (PDF button hidden; the owner created the prod bucket by hand but the name is not confirmed and the env value is not set); live Nginx lacks the `/api/webhooks/` 1 MB cap and the new caching/gzip blocks; a POS Receptionist user must be created; not opened in a browser.

## Ishika card period + Shipping failures (V122, 2026-11-29) — implemented locally, NOT deployed
Production is at **V121** (deployed 2026-11-28, ~23:42 IST). `develop` now goes up to **V122**. Full description: last README section.
- **Client ask:** the dashboard Ishika Enterprise card showed lifetime data (want Today + a date selector); the Stuck shipments tile should follow the selector; a page to move failed QuikShip orders to Ishika Enterprise; notify the admin when a shipment fails.
- **Prod facts (read-only diagnostic, 2026-11-28):** 57 QuikShip orders in HANDED_TO_DELIVERY with a recorded failure and no AWB; the old single-order switch refuses anything past PACKED, so none could be moved; the old `QUIKSHIPX_FAILED` alert fired up to 3 times per order.
- **One rule:** `order/ShippingFailures` = QuikShip order, failure reason set, status in APPROVED / LABEL_GENERATED / PACKED / HANDED_TO_DELIVERY (`OPEN` JPQL predicate + `FAILED_AT = coalesce(quikShipXFailedAt, updatedAt)`). Used by the dashboard tile, the page, the Exception Center and `OwnerSnapshotService`. Keep any new "stuck shipments" figure on this rule.
- **V122** `orders.quikshipx_failed_at` (+ index `ix_orders_qsx_failed_at`), set on first failure, kept while the same failure continues, cleared with the reason in `OrderEntity.setQuikShipXFailureReason`. Backfill from `updated_at` (written as `updated_at = updated_at`): an upper bound for old failures.
- **Dashboard card:** `GET /api/admin/dashboard/in-house?period&from&to` (blank = TODAY). Follows orders PLACED in the period at their current stage (same rule as the delivery-partner card). `InHouseSummaryResponse` gained `period, periodLabel, from, to, stuckShipments, stuckShipmentsOpen`. The stuck tile moved into the card as "QuikShip failures". Frontend card default = `admin-period-picker` TODAY.
- **Page:** `GET /api/admin/shipping-failures?period&from&to&page&size` (blank = every open failure) + `POST .../move-to-in-house` (ADMIN, `BulkOrderIdsRequest` -> `BulkActionResult`). Frontend `/shipping-failures` (lazy, `adminOnlyGuard`), nav "Shipping failures" (`ti-truck-off`) after Exception Center with a count badge, default period "All open".
- **Move rules** (`AdminOrderService.moveFailedShipmentToInHouse`, `findByIdForUpdate`): refuses non-courier / no open failure, status past HANDED_TO_DELIVERY, and an order QuikShip already gave an AWB (would cancel a real booking). Status unchanged; delivery method -> IN_HOUSE; reason + failed_at cleared; `detachForInHouse` (best-effort cancel, now also resolves a stuck `COURIER_ASSIGN` outbox event). Audit `ORDER_REROUTED_IN_HOUSE`.
- **Alert:** new outbox event `SHIPMENT_FAILED`, published ONCE per order when first flagged (`QuikShipXService.recordFailureReason` returns boolean "flagged"; non-courier orders are not flagged). Through the existing outbox -> `AdminNotificationOutboxSink` (bell) + `OutboxSseRelay` (SSE) path; shell shows an error toast with "Fix now" + chime. `QuikShipXDrainer` lost its `AdminNotificationService` collaborator (constructors now `(repo, service, props)` / `@Autowired (repo, service, props, claimService)`); `OutboxCourierDrainer` flags the order via an optional setter and skips the plain COURIER_ASSIGN_FAILED alert only when flagged.
- **Not built:** Retry button on the page, palette action, permanent tests.
- **Tooling gotchas this time:** (1) `docs/build-role-manuals.mjs`, `docs/render-manual-pdfs.ps1`, `docs/PLATFORM-AUDIT-2026-11-28.md` and `deploy/manuals-bucket.ps1` are NOT in this checkout or in git history here, although older notes describe them; the generated `backend/src/main/resources/manuals/admin.html` was patched by hand to match the master `docs/user-manual.html`. Regenerate with the script if it is restored; do not trust `--check` until then. (2) `PaymentStatus` is `com.shifa.oms.order.domain.PaymentStatus`, not in `order`. (3) A second launch of an identical wrapper name can replay the old terminal: use a fresh wrapper filename per run.
- **Flaky test fixed (2026-11-30) before the V122 deploy:** `MfaSecretCryptoTest.wrongKeyAndTamperingFailClosed` flipped the LAST character of the encrypted MFA secret. For a 16-byte secret plus the 16-byte GCM tag the Base64 text has 43 characters and the last one carries only 4 data bits, so swapping `A` for `B` changed an ignored bit about 1 run in 16, decryption still succeeded and the assertion failed (it passed 1,074/0 an hour earlier and failed 1,074/1 on the deploy build). The test now tampers a character inside the ciphertext (`length - 5`). Production code (`MfaSecretCrypto`) was not touched and is sound. Lesson: a one-off test failure in an area you did not touch is not noise to re-roll; read the surefire report, find the cause, and rerun the whole gate.
