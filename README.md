# Shifa Herbal Remedies — Order Management System (OMS)

Internal **admin dashboard + order management platform** for Shifa Herbal Remedies. The public
storefront was retired (the store now runs on **Shopify**); this project is now a **dashboard-only**
back office: staff manage products, salespeople punch orders, and the order lifecycle (approval →
packing → courier → delivery → settlement) is tracked end to end.

> New to the repo? This README is the single source of truth for architecture, how to run things,
> and the important gotchas. Read it before scanning the codebase. A condensed "memory" for fast
> context lives in `.kiro/steering/project-memory.md` and is kept in sync with this file.

> **Current baseline (2026-11-17):** **Production is at V117** (`V117__order_created_at_ledger_corrections.sql`), deployed and verified on the AWS server on 2026-11-17. This release includes the V115 salesperson payment-account/manual-approval policy, V116 Cash method rules, Settlement Center category counts and Orders drill-down, accounting-aware punched-date correction, and the local-only QuikShipX fail-closed profile behavior. Production still runs normal QuikShipX fulfilment through `QUIKSHIPX_ENABLED=true`, `QUIKSHIPX_MODE=HTTP`, and `QUIKSHIPX_SECRET_MODE=LIVE`; only the local profile disables external QuikShipX placement and AWB generation. See the deployment notes at the end of this file. Older sections that say "production last documented at V73" or "not deployed" are historical. The supported production target is AWS EC2 (`15.252.230.73` SSH) with the canonical HTTPS URL `https://shifa.weblithic.online/` and Amazon S3 storage (`application-prod.yml` defaults to `STORAGE_PROVIDER=S3`). The unused OCI stub/SDK are removed. Current validation is **1071 backend tests, 0 failures** (full `clean package`, excluding `WhatsappTemplateEncodingIT` which needs a live MySQL), admin production build successful with the existing shell CSS budget warning, and frontend property tests **7 suites / 36 tests**. Dated deployment/build notes below are historical records; use the current baseline and `DEPLOYMENT.md` for operations.

> **Production is now at V121 (deployed 2026-11-28, ~23:42 IST; see "Deployed to Prod" in the last section).** The paragraph below was written before that release and is kept as the record of what it contained.
>
> **Source head after that deploy:** `develop` goes up to **migration V122** (the Shipping failures page and the period selector on the Ishika Enterprise dashboard card, see "Ishika card period + Shipping failures" in the last section). It is built and tested locally and **not deployed**.
>
> **Source head vs production (2026-11-28, before the release):** the code on `develop` goes up to **migration V121** (V121 = the Redispatch lead source, see the last section). The last recorded production deploy was **V117** (2026-11-17), so everything newer was **built and tested locally but not released** until the 2026-11-28 release: the **POS Receptionist** role and balance collection (V118), **deleting POS orders with a full audit trail** (V119), **the platform-review follow-up** (V120: nightly summary tables, the 3-day audit clean-up, a read-only order view for packers, framework-error handling, the CA write guards and more; see the last section), the **printable packing checklist**, the **report totals and exclusion notes**, and the **in-house delivery tracker and Orders delivery-partner filter**. Some older sections further down still say "not deployed" for work that later shipped (for example Daily Sales & Incentives, V108, which the project memory records as deployed on 2026-11-01); the dated deploy notes win over those headings. Always confirm what production runs from the server's Flyway log, never from this file or the source. A full review of consistency, performance and risk is in [`docs/PLATFORM-AUDIT-2026-11-28.md`](docs/PLATFORM-AUDIT-2026-11-28.md); the summary is in the last section of this README.


| Layer      | Technology                                                                 |
|------------|----------------------------------------------------------------------------|
| Backend    | Java 21 (language level), Spring Boot 3.3.5 — modular monolith             |
| Persistence| MySQL 8, Spring Data JPA (Hibernate), Flyway migrations (`ddl-auto: validate`) |
| Security   | Spring Security + JWT (access/refresh), role-based (`@PreAuthorize`); public login/refresh/register calls are bearer-free and CORS permits the production admin origin `https://shifa.weblithic.online` |
| Frontend   | Angular 21 workspace — `admin` app + shared `core` & `ui` libraries         |
| Admin UI   | Tabler light theme (`@tabler/core`), Inter fonts, brand green `#1F5D3F`, ApexCharts |
| Docs / PDF | Apache POI (Excel), OpenPDF (invoices/labels), ZXing (barcodes)             |
| Cloud      | AWS EC2 (Ubuntu + self-hosted MySQL 8), Nginx/systemd, Amazon S3 file storage |

Integrations are configuration-driven: Shopify webhooks and QuikShipX courier flows are production-capable and HMAC-protected; WhatsApp, email, and payment modes remain selectable between MOCK/SANDBOX and live providers.

---

## 2. Repository Layout

```
Shifa-Software/
├─ backend/                     # Spring Boot modular monolith
│  ├─ src/main/java/com/shifa/oms/   # feature modules (see §4)
│  ├─ src/main/resources/
│  │  ├─ application.yml              # base config
│  │  ├─ application-local.yml        # local profile (MySQL localhost, shifa_dashboard)
│  │  ├─ application-prod.yml         # prod profile (env-driven)
│  │  └─ db/migration/                # Flyway V1..V122 (see §6)
│  └─ pom.xml
├─ frontend/                    # Angular 21 workspace
│  ├─ angular.json                    # projects: admin, core, ui
│  ├─ package.json                    # npm scripts (see §3)
│  └─ projects/
│     ├─ admin/                       # the admin dashboard app (port 4300)
│     ├─ core/                        # shared services/models (ApiClient, guards, Role)
│     └─ ui/                          # shared UI component library
├─ .kiro/                       # Kiro specs, steering (project-memory.md) and agent skills
│  └─ skills/                         # third-party agent skills; sources/licenses in SOURCES.md
├─ deploy/                      # AWS deployment assets (nginx, systemd, env example, scripts)
├─ DEPLOYMENT.md                # canonical AWS EC2 deployment guide
├─ ROADMAP.md                   # feature backlog / future enhancements
└─ README.md                    # you are here
```

---

## 3. Running Locally

**Prerequisites:** JDK 21+ (Java 25 runtime works — see §8 gotchas), Maven, Node 20+, MySQL 8
running on `localhost:3306`, and a database named `shifa_dashboard`.

Create the DB (empty — Flyway builds the schema on first run):
```sql
CREATE DATABASE shifa_dashboard CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### Backend (port 8080)
```
mvn -f "backend/pom.xml" -DskipTests spring-boot:run
```
- Default profile is `local` (MySQL user `root`, DB `shifa_dashboard`). The password is NOT in the repository: copy
  `backend/local-secrets.properties.example` to `backend/local-secrets.properties` (git-ignored) and set `DB_PASSWORD` there, or set the
  `DB_PASSWORD` environment variable. This repository is public, so no real password, key or token may be written into any tracked file.
- On startup Flyway applies V1..V27 and local `@Profile("local")` seeders top up demo data
  (they no-op because V22 already seeds it). V27 adds a large NOW()-relative test dataset on top.

### Admin UI (port 4300)
```
npm --prefix frontend run start:admin
```
Then open http://localhost:4300/.

### Seeded logins (demo data)
| Username     | Password    | Role          |
|--------------|-------------|---------------|
| `admin`      | `admin123`  | ADMIN         |
| `accountant` | `admin123`  | ACCOUNTANT    |
| `sales1`     | `admin123`  | SALESPERSON   |
| `sales2`     | `admin123`  | SALESPERSON   |
| `packer`     | `packer123` | PACKING_USER  |

**V27 test data (large seed):** 20 more salespersons `sales01`..`sales20`, plus `accountant2`,
`packer2`, `admin2` — **all with password `admin123`**. See `docs/test-data-guide.html` for the full
login list and a per-role navigation tour.

### Useful npm scripts (`frontend/`)
- `start:admin` — serve the admin app (dev, watch)
- `build:admin` — production build (`dist/admin`)
- `build:core`, `build:ui` — build the shared libraries
- `test` — Angular CLI unit-test runner (`ng test`); `test:pbt` — Jest/fast-check property tests. No Playwright/Cypress e2e runner is registered in this workspace.

---

## 4. Backend Modules (`com.shifa.oms.*`)

Modular monolith — one package per bounded context. Kept modules after the dashboard-only pivot:

| Module            | Responsibility / key endpoints |
|-------------------|--------------------------------|
| `auth`            | JWT login/refresh, users, RBAC, `SecurityConfig`, seeders. `/api/auth`, `/api/admin/users` |
| `order`           | Salesperson order entry + search + detail + invoice; order-entry product picker. `/api/orders` (incl. `GET /api/orders/products`) |
| `statemachine`    | `OrderStatus` lifecycle + legal transitions (INITIAL/PENDING_ADMIN_APPROVAL → … → DELIVERED/COD_COLLECTED/RTO/etc.) |
| `product`         | Admin product CRUD + categories + CSV import; per-product monthly sales stats. `/api/admin/products` (+ `GET /{id}/stats`), `/api/admin/categories` |
| `inventory`       | Stock levels + movements (RESTOCK/SALE/RETURN/ADJUSTMENT). `/api/admin/inventory` |
| `packing`         | Barcode Scan & Move preview/confirmation + handover (name/phone) + multi-pack + bulk labels. `/api/packing` (incl. `/scan-preview`, `/{id}/handover`, `/{id}/packages`) |
| `payment`         | **Payment verification** (PAYMENT_VERIFIER): review prepaid screenshots, verify/reject. `/api/payments/queue`, `/api/payments/{id}/verify`, `/api/payments/{id}/reject` |
| `courier`         | Courier assignment (mock), tracking, webhooks, shipping labels. `/api/track`, `/api/webhooks/courier`, `/api/admin/labels/shipping` |
| `label`           | Internal label PDFs. `/api/admin/labels/internal` |
| `invoice`         | Per-order invoice PDF (plain + GST tax invoice) + invoice numbering |
| `reconciliation`  | COD/settlement, receivables. `/api/recon` |
| `reporting`       | 17 report views — Sales, Orders, **Money & Receivables** (PAYMENTS, OUTSTANDING dues, COD_REMITTANCE) and **Operations** (EXPENSES, PURCHASE_ORDERS, RETURNS, STOCK; ADMIN/ACCOUNTANT only) — with Excel / PDF exports. `/api/reports/{type}` |
| `finance`         | Expenses + Profit & Loss. `/api/admin/expenses`, `/api/admin/finance` |
| `procurement`     | Suppliers + purchase orders. `/api/admin/suppliers`, `/api/admin/purchase-orders` |
| `returns`         | Order returns/refunds. `/api/admin/returns` |
| `crm`             | Customer records derived from orders + **Customer 360**: list/detail (`/api/admin/customers`), profile/risk/tags/notes (`/{mobile}/profile`, `/{mobile}/risk`, `/{mobile}/notes`, `/{mobile}/tags`) |
| `performance`     | **Salesperson 360 / performance owners**: leaderboard + per-owner performance detail + monthly sales targets. The owner directory includes ADMIN (shown as **Admin**), TEAM_LEAD, and SALESPERSON rows; admins stay outside team assignment. Complete XLSX/PDF exports support (`TODAY`, `YESTERDAY`, `WEEK`, `MONTH`, `OVERALL`) with selected-period orders/leads and owner-role labels. `/api/admin/salespeople/performance`, `/api/admin/salespeople/{id}/performance`, `/api/admin/salespeople/performance/export`, `/api/admin/salespeople/{id}/performance/export`, `/api/admin/salespeople/targets`. **Team-lead performance** (team KPIs + leaderboard + lead-source conversion): `GET /api/team/performance` (TEAM_LEAD+ADMIN) |
| `analytics`       | Customer **retention** cohorts, revenue/demand **forecast** and delivery performance, plus **growth analytics** (overview, customer segments, product performance, operations, ranked key pointers) and CSV **data downloads**. ADMIN only. `/api/admin/analytics/{retention,forecast,delivery-performance,overview,customers,products,operations,pointers,datasets}` and `/api/admin/analytics/datasets/{key}/export` |
| `announcement`    | Staff announcement banners. `GET /api/announcements` (staff), admin CRUD `/api/admin/announcements` |
| `push`            | Browser Web Push (VAPID, config-gated). `/api/notifications/push/{public-key,subscribe,unsubscribe}` |
| `dashboard`       | Metrics + SSE event stream. `/api/admin/metrics`, `/api/admin/events` |
| `adminexception`  | Admin-only read-only Exception Center aggregating approval, payment, failed-delivery, QuikShip failure, courier-claim, and urgent-insight work items. `/api/admin/exceptions` |
| `adminnotification`| Durable staff alerts (role/user-addressed). `/api/notifications` (staff), `/api/admin/notifications` |
| `audit`           | "Who did what" audit trail. `/api/admin/audit` |
| `settings`        | Company + GST + invoice settings (GST on/off). `/api/admin/settings` |
| `geo`             | Delivery-state master list for the order-entry typeahead. `GET /api/states` (staff), admin CRUD `/api/admin/states` |
| `search`          | Global admin search. `/api/admin/search` |
| `agent`           | Salesperson lookup helpers. `/api/agent` |
| `notification`    | WhatsApp/outbox notifications (mock), transactional outbox drainer |
| `mail`            | SMTP/mock email. `/api/admin/mail` |
| `platform`        | Cross-cutting: `LOCAL`/`DB`/`S3` storage, backups, outbox infrastructure. Production `application-prod.yml` defaults to AWS S3; there is no OCI provider. `/api/admin/backups` |
| `common`          | Shared errors, paging, `GlobalExceptionHandler` |

**Modules added after the table above was written** (each has its own section later in this file):

| Module | Responsibility / key endpoints |
|--------|--------------------------------|
| `lead` | Leads pipeline: capture, status moves, follow-ups, convert to order, reports. `/api/leads` (SALESPERSON, ADMIN; CRM_LEAD reads) |
| `pipeline` | CRM pipelines and stages. `GET /api/pipelines` (active), admin CRUD `/api/admin/pipelines` (ADMIN, or a delegated `MANAGE_PIPELINES` grant) |
| `crmsettings` | CRM defaults (the **CRM settings** screen). `/api/admin/crm-settings` |
| `permission` | Delegated CRM permissions: an admin can grant a non-admin a specific CRM capability. `/api/me/crm-permissions`, admin `/api/admin/crm-permissions` |
| `task`, `meeting` | CRM to-dos and scheduled customer meetings, scoped own/team/all. `/api/tasks`, `/api/meetings` |
| `activity` | Customer/lead activity timeline (calls, notes, WhatsApp). `POST /api/activities/log`, `GET /api/admin/customers/{mobile}/activity` |
| `crmcockpit` | The CRM cockpit overview (open tasks, overdue, meetings, win rate, conversion by source). `/api/admin/crm/overview` |
| `salesperson` | "My Day", win-back and reorder-due lists, leaderboard + export. `/api/my-day/*` |
| `incentive` | **Daily Sales & Incentives**: tracker, calendar, product report, versioned bonus rules. `/api/admin/incentives/*`, `/api/admin/settings/incentive-rules` |
| `counter` | **POS Receptionist** counter: queue, collect balance, collected-today. `/api/counter/*` (POS_RECEPTIONIST, ADMIN) |
| `chatbot` | **Ask Shifa**, the in-house business assistant (no external AI). `POST /api/admin/chatbot/ask` |
| `insights` | Statistical insights engine (sales anomalies, low stock, RTO risk, courier scorecard, …). `/api/insights` |
| `gst` | CA GST dashboard, GSTR-1/3B, filing calendar and reconciliation. `/api/ca/gst/*` |
| `ledger` | Double-entry general ledger: chart of accounts, vouchers, day book, trial balance, statements. `/api/accounting/*` |
| `quikshipx` | QuikShipX courier integration (create, confirm, allot tracking id, cancel, track, retry). `/api/orders/{id}/quikshipx/*` |
| `shopify` | Shopify order webhook (signature-checked), auto-approve, sync/recover, settlement-account switch. `/api/webhooks/shopify/orders`, `/api/admin/shopify/*` |
| `whatsapp` | Server-managed WhatsApp message templates. `/api/whatsapp-templates` |

**Removed in the dashboard-only pivot:** `account` (customer login/cart/wishlist/addresses),
`review` (product reviews + moderation), `payment` (online payment sandbox), `coupon` (discount
codes), and the public `CheckoutController` / `CatalogController` / `CatalogCategoryController` /
`StorefrontConfigController`.

### Order entry note
Salespeople create orders via `POST /api/orders` (customer details are captured by the salesperson).
The order-entry product picker uses `GET /api/orders/products` (published products, `?q=` filter),
scoped to `SALESPERSON`/`ADMIN` — this replaced the retired public catalog endpoint. The New Order
form is a compact, mobile-first layout (paired fields per row) with a **fuzzy state typeahead** fed by
`GET /api/states` (states managed on the Settings "Delivery states" card) and an optional free-text
**order note** (`orders.notes`, ≤1000 chars) saved with the order and shown on the order detail.

The form is now a **guided 4-step wizard** (Customer → Items → Payment → Review) with a progress
stepper and per-step validation, plus these order-entry conveniences: an optional **alternate contact
number** (`orders.alternate_mobile`), **PIN-code auto-fill** (typing a 6-digit pincode pre-fills empty
City/State from the free key-less India Post API — best-effort, degrades to manual entry when offline),
and the running/created total **rounded to the nearest whole rupee** (`Money.roundToWholeRupees`, e.g.
₹2679.99 → ₹2680; GST-safe as prices already include GST).

The form remembers the salesperson's last non-OTHER lead source as a safe preference, keeps customer/payment
values isolated between orders, and supports a persisted **Quick** single-screen mode with thumb-sized quantity
steppers, decimal numeric keyboards, required upfront-payment shortcuts, sticky actions, draft recovery, and
server-side last-order prefill. Reorder mode also carries forward the previous order's contact/source/GST details
without copying payment or line-item state. Offline creation is intentionally disabled because every new order now
requires upfront collection and a payment screenshot.

The Orders **list** filters by a **grouped status selector** (both a quick tab strip and the advanced-panel
dropdown) instead of raw statuses: `OrderStatusGroup` exposes 6 QuikShip-aligned stages — Pending Approval,
Processing, Shipped, Delivered, Failed/Returned, and Cancelled. Filtering is server-side via
`GET /api/admin/orders?statusGroup=…`; aliases keep older saved views/deep links working.

---

## 5. Admin App Pages (`frontend/projects/admin/src/app`)

Routing in `app.routes.ts`, shell/nav in `shell/admin-shell.component.ts` (menu model in `shell/nav.config.ts`).
Guards enforce roles (`staffGuard`, `adminOnlyGuard`, `adminOrCaGuard`, `salespersonGuard`, `orderEntryGuard`,
`crmViewGuard`, `crmTasksGuard`, `crmOverviewGuard`, `reportsGuard`, `accountantGuard`, `accountingGuard`,
`customersGuard`, `whatsappTemplatesGuard`, `packingGuard`, `paymentVerifierGuard`, `counterGuard`,
`teamLeadGuard`). The complete screen list with roles is in **§5.1** below.

| Route | Page | Access |
|-------|------|--------|
| `/dashboard` | KPIs, sparklines, welcome hero | all staff |
| `/approval-queue` | Approve/reject pending orders | ADMIN |
| `/exceptions` | Unified admin work list for approval, payment, delivery, claim, and urgent insight exceptions | ADMIN |
| `/orders`, `/orders/new` | Orders list / new order entry | staff / SALESPERSON+ADMIN |
| `/products` | Catalog (manage: ADMIN) | ADMIN + SALESPERSON (read-only) |
| `/inventory` | Stock | ADMIN |
| `/customers` | CRM + Customer 360 drawer (metrics, delivery-risk, tags, notes, order history; SALESPERSON sees only their own) | ADMIN + ACCOUNTANT + SALESPERSON |
| `/returns` | Returns/refunds | ADMIN+ACCOUNTANT |
| `/notifications`, `/audit` | Alerts / audit log | ADMIN |
| `/announcements` | Post/hide/delete staff announcement banners | ADMIN |
| `/suppliers`, `/purchase-orders` | Procurement | ADMIN |
| `/expenses`, `/finance/pnl` | Finance | ADMIN+ACCOUNTANT |
| `/packing` | Orders-to-pack, awaiting handover, QuickShip status, and in-house delivery queues; Scan & Move, label printing, handover, pagination | PACKING_USER+ADMIN |
| `/payments` | Payment verification dashboard — review prepaid screenshots, verify/reject | PAYMENT_VERIFIER+ADMIN |
| `/team` | Assign salespeople to a team lead (drives team-scoped order visibility) | ADMIN |
| `/team-performance` | Team performance rollup — clickable Salespeople KPI, team-scoped salesperson list, and profile/performance drill-down (lifetime, today, last week/month, delivery/COD/leads, daily activity, recent orders). The orders list, salespeople table and coaching list are all paginated | TEAM_LEAD+ADMIN |
| `/reconciliation` | COD settlement | ADMIN+ACCOUNTANT |
| `/reports` | Grouped report catalogue (Sales / Orders / Money & Receivables / **Operations**: expenses, purchase orders, returns, stock) — incl. a **Finance** tab: outstanding dues chase list, COD pending from courier, daily payments; Excel/PDF export | ADMIN+ACCOUNTANT |
| `/analytics` | Ten tabs: Overview (with ranked key pointers), Customers, Retention, Products, Acquisition, Operations, Delivery, Forecast, Targets & Incentives, Data (CSV downloads). `?tab=` selects a tab | ADMIN |
| `/settings`, `/users` | Config + staff users | ADMIN |
| `/salespeople` | Salesperson 360 performance-owner directory: onboarding/ID verification plus Admin, Team Lead, and Salesperson KPIs, sorting, per-owner performance drawers, and monthly targets. Admin owners stay outside team assignment. Team and individual XLSX/PDF exports support Overall, Today, Yesterday, This Week, and This Month; XLSX contains full selected-period details and PDF contains KPI cards, graphs/charts, and detail tables | ADMIN |

The shell hamburger nav groups links under **collapsible, collapsed-by-default named groups** (accordion): only
"Shifa Dashboard" is standalone; the rest sit under **CRM** (Leads, Due follow-ups, Customers, Salespeople),
**Analytics & Reports** (Reports, Analytics, Insights), and **Account & Settings** (My Profile, Settings, Users,
…). The role-aware bottom tab bar is unchanged.

The table above is the original set of pages. The **complete, current catalogue** is in §5.1. `/channel-dashboard` is
retained only as a redirect to `/dashboard`; any unknown address redirects home (and a signed-out visitor then lands
on the sign-in page).

### 5.1 Roles and the complete screen catalogue (checked against `app.routes.ts` and `shell/nav.config.ts`, 2026-11-28)

**The nine staff roles** (`auth/Role`, mirrored in the frontend `Role` enum). A role decides the menu, the home
screen, and what the API allows. Bottom tabs are the four most-used destinations on a phone.

| Role | Does | Home after sign-in | Phone bottom tabs | Sees |
|------|------|--------------------|-------------------|------|
| `ADMIN` | Runs the business: approvals, configuration, fulfilment, finance | `/dashboard` | Approvals · Orders · Products · Reports | everything |
| `SALESPERSON` | Takes orders, works leads and own customers | `/dashboard` (My Day) | New Order · Orders · Customers · Products | own orders, leads, customers |
| `TEAM_LEAD` | Oversees assigned salespeople; can also punch orders | `/dashboard` | Dashboard · Orders · Performance · My Profile | own + assigned team's orders |
| `CRM_LEAD` | **View-only** follower of the whole CRM | `/crm-dashboard` | CRM · Leads · Follow-ups · Customers | all leads, tasks, meetings, customers, orders, leaderboard, team figures; **no writes, no Call/WhatsApp buttons** |
| `PACKING_USER` | Packs, labels, hands over, RTO scan | `/packing` | Packing · Pick-list · Mark RTO · Orders | warehouse queues |
| `PAYMENT_VERIFIER` | Checks payment screenshots | `/payments` | Payments · Orders · My Profile | payment queue |
| `POS_RECEPTIONIST` | Collects the balance on store (POS) orders | `/counter` | Counter · My Profile | **only the counter** (never the general order endpoints) |
| `ACCOUNTANT` | Money, COD, expenses, ledger; may approve orders | `/dashboard` | Reconcile · Reports · Expenses · Orders | finance screens, all orders |
| `CA` | GST and accounting, read-only on operations | `/ca/gst` | GST · Reports · Finance · My Profile | finance + GST screens |

Legend for the next table: **A** Admin, **AC** Accountant, **S** Salesperson, **TL** Team Lead, **CRM** CRM Lead,
**PK** Packing User, **PV** Payment Verifier, **POS** POS Receptionist, **CA** Chartered Accountant.

| Menu group | Screen | Route | Roles |
|-----------|--------|-------|-------|
| Home | Dashboard | `/dashboard` | A, AC, S, TL (the others are redirected to their own home) |
| Orders | New Order / **Store Order (POS)** | `/orders/new`, `/orders/new?pos=1` | A, S, TL |
| Orders | Edit order | `/orders/:id/edit` | A, S, TL |
| Orders | Approval Queue | `/approval-queue` | A |
| Orders | Exception Center | `/exceptions` | A |
| Orders | Payments (verification) | `/payments` | A, PV |
| Orders | **POS Counter** | `/counter` | A, POS |
| Orders | Orders | `/orders` | route: all nine roles; menu: A, AC, S, TL, CRM, PK, PV |
| Orders | Cancel Order | `/order-cancellation` | A |
| Orders | Deleted orders | `/deleted-orders` | A |
| Orders | Packing · Pick-list · **Packing checklist** · Mark RTO | `/packing`, `/packing/pick-list`, `/packing/checklist`, `/packing/rto` | A, PK |
| Orders | Returns | `/returns` | A, AC, CA |
| CRM | Leads · Due follow-ups | `/leads`, `/leads/follow-ups` | A, S, CRM |
| CRM | Tasks · Meetings | `/tasks`, `/meetings` | A, S, TL, CRM |
| CRM | CRM cockpit | `/crm-dashboard` | A, CRM |
| CRM | Customers | `/customers` | A, AC, S, CRM |
| CRM | Leaderboard | `/leaderboard` | A, S, CRM |
| CRM | Salespeople · Teams | `/salespeople`, `/team` | A |
| CRM | Team-wise Sales | `/teams-overview` | A, CRM |
| Catalog | Products | `/products` | A, S (read-only) |
| Catalog | Inventory | `/inventory` | A |
| Procurement | Suppliers · Purchase Orders | `/suppliers`, `/purchase-orders` | A |
| Analytics & Reports | Reports | `/reports` | A, AC, S (own orders only), CA |
| Analytics & Reports | Analytics (10 tabs) · **Daily Sales & Incentives** · Delivery Partners · Shopify Sync · **Ask Shifa** · Insights | `/analytics`, `/incentives`, `/delivery-partners`, `/shopify-sync`, `/assistant`, `/insights` | A |
| Analytics & Reports | Team Performance | `/team-performance` | A, TL, CRM |
| Finance | Expenses · Profit & Loss (from orders) · Reconciliation · Settlement Report · **Settlement Center** | `/expenses`, `/finance/pnl`, `/reconciliation`, `/remittance-report`, `/settlements` | A, AC, CA |
| Finance | GST & Accounting · GST Filing · GST Reconciliation | `/ca/gst`, `/ca/gst/filing`, `/ca/gst/reconciliation` | A, CA |
| Accounting | Chart of Accounts · Voucher Entry · Day Book · Trial Balance · Ledger Statement · Balance Sheet · Profit & Loss (from books) · Cash Flow | `/accounting/*` | A, AC, CA (CA cannot post) |
| Account & Settings | My Profile | `/my-profile` | everyone |
| Account & Settings | Users · Profile approvals · Settings · CRM settings · Notifications · Announcements · Audit Log · Backups | `/users`, `/profile-approvals`, `/settings`, `/crm-settings`, `/notifications`, `/announcements`, `/audit`, `/backups` | A |
| Account & Settings | WhatsApp templates | `/whatsapp-templates` | A, AC, TL |
| Account & Settings | User Manual (the manual written for your own role; admin can preview any role) | `/user-manual` | everyone |
| Public (no sign-in) | Customer order tracking | `/track-order`, `/track/:token` | anyone |

**Settings tabs** (`/settings`, `?tab=` selects one): **GST & Invoice**, **Company** (incl. logo), **Bank** (payment
methods, receiving bank/QR accounts, Shopify settlement account), **Automation** (order approval policy: manual
approval is mandatory for portal orders; the old auto-approval switch is retired), **Email** (report recipients,
"Send now", customer-email switch), **Incentives** (daily bonus slabs and their history), **States** (delivery
states list). **CRM settings** tabs: Pipelines, Tags, Sources, Defaults, Permissions.

**Two different "Profit & Loss" pages exist on purpose:** Finance → **Sales P&L** (`/finance/pnl`) is computed from
orders and expenses; Accounting → **Books P&L** (`/accounting/profit-and-loss`) is computed from posted ledger
vouchers. They can legitimately differ. (Both used to be called "Profit & Loss"; renamed after the platform review.)

### Mobile-first UI redesign (spec `mobile-ui-redesign`)
The admin app was redesigned mobile-first to a client wireframe (`docs/wireframe.jpeg`), reusing the
Tabler theme + Shifa green + ApexCharts. The shell is a **solid dark-green banner top bar + a
top-bar hamburger (full role-filtered menu, incl. the Shifa dashboard) + a persistent role-aware
bottom tab bar** carrying the four most-used destinations per role (Salesperson: New Order/Orders/
Customers/Products; Packer: Packing/Handover/Dispatch/Orders; Accountant: Reconcile/Reports/Expenses/
Orders; Admin: Approvals/Orders/Products/Reports). Every screen is single-column at 360px, uses
cards over wide tables below 768px, KPI tiles (green icon chip + value + delta), colored status
pills, ≥44px touch targets, real product images (served from `admin/public/products/`), and the
order/product detail + all operational/config/auth pages follow the same language. The Team Lead dashboard keeps **New Order** as a compact header action, removes duplicate Team Orders action banners, and renders KPI cards three-up on mobile. Presentation-only
— it reuses existing endpoints (plus the additive `GET /api/admin/products/{id}/stats` and the order
line `imageKey` / `discountAmount` fields).

### Customer records & internal CRM (FEATURE-ROADMAP §1)
The `/customers` drawer is a **Customer 360**: derived delivery-reliability **risk score**
(LOW/MEDIUM/HIGH from delivered vs failed/RTO/rejected history), metrics (delivered / failed /
in-flight / outstanding), products bought, status breakdown, staff-managed **segment tags** and a
**notes timeline**, alongside the order history. Backed by a separate `CustomerInsightService` +
`CustomerCrmController` (the original list/detail `CustomerService`/`CustomerController` are unchanged),
persisted via `V34` (`customer_tags`, `customer_notes`). The New Order form shows a **prepaid nudge**
when a MEDIUM/HIGH-risk customer's mobile is entered (`GET /api/admin/customers/{mobile}/risk`).
Salesperson scoping applies throughout (a salesperson only sees customers from their own orders).

### Staff mobile & UX (FEATURE-ROADMAP §8)
- **Installable PWA + connectivity status (8.1)** — Angular service worker (`ngsw-config.json`),
  `manifest.webmanifest`, install/update prompts, and an offline chip. New order creation is intentionally
  blocked offline because the current policy requires upfront collection and a payment screenshot; no offline
  order queue is active.
- **Phone-camera barcode scan (8.2)** — `CameraScannerComponent` uses the native `BarcodeDetector`
  (Code 128) so the packer can scan the internal label with a phone camera; a **Camera** button on
  `/packing` feeds the decoded order code into the existing scan flow (graceful fallback when unsupported).
- **Web push (8.3, config-gated)** — VAPID push via `nl.martijndwars:web-push`, **no-op unless
  `app.push.vapid.*` keys are set**. `push_subscriptions` (`V36`), `PushController`, and a best-effort
  hook off `StaffNotificationDispatcher`; the frontend opt-in lives in the notification bell (`SwPush`),
  and notification taps deep-link to the order.
- **Staff announcement banners (8.4)** — admins post notices at `/announcements` (`staff_announcements`,
  `V35`); every signed-in staff member sees active banners in the shell (dismissible per-user).

### Packing page redesign
The `/packing` page (the most-used floor screen) was rebuilt to match the rest of the app: KPI tiles
(awaiting pack / handover / dispatch), a hero **Scan & Move** control that opens the phone camera, and a
manual/handheld input that submits on Enter. `POST /api/packing/scan-preview` resolves the order code without
mutation and returns the current status plus the server-derived next action (Pack / Handover / Dispatch / none);
the packer then explicitly confirms the move, while the final request still enforces role/state checks and detects
concurrent changes. The work queues are rendered as a **table** (Order ID / Customer / Price / Order date / Salesperson)
with **clickable rows → `/orders?q={code}`** and per-row primary action + Print label. The queue DTO gained salesperson
name + order date (`PackingQueueRow`), rows are **DESC by order date**, and focus uses `preventScroll` so opening the
page no longer jumps to the bottom.

### Analytics, insights & reporting (FEATURE-ROADMAP §6)
`/analytics` (ADMIN) is backed by the `performance` + `analytics` modules. The original tabs are below; the growth tabs added on 2026-11-01 are described in the last section of this file:
- **Sales targets (6.1)** — per-salesperson monthly targets (`sales_targets`, `V38`) with achieved vs
  target progress, set/edit from the tab and surfaced on Salesperson 360.
- **Retention (6.3)** — repeat-customer cohorts (new vs returning, repeat rate) from order history.
- **Forecast (6.5)** — next-period revenue + product-demand projection from trailing sales.
- Dashboard tiles are user-configurable (show/hide, persisted in `localStorage`, 6.4).
**Salesperson 360 / performance owners** (leaderboard + per-owner KPIs: orders, revenue, conversion, delivery success,
target progress) lives on the `/salespeople` page so admins can track and compare team performance. The
page includes Admin owners alongside Team Leads and Salespeople; admins remain outside team assignment.
The directory and each salesperson's Performance drawer can export the selected period (`Overall`,
`Today`, `Yesterday`, `This Week`, or `This Month`) as XLSX or PDF. XLSX uses separate Summary,
Daily Activity, Orders, and Leads sheets and includes every matching order; PDF includes branded KPI
cards, a daily sales chart, and the selected-period detail tables. Period boundaries are resolved
server-side in Asia/Kolkata so exports do not depend on the administrator's browser timezone. Normal admin punches
appear under the Admin owner; orders punched on behalf of a salesperson or Team Lead remain attributed
only to that selected owner.

### Salesperson/admin productivity and safety wave (no migration)
The current wave reduces taps for salespeople and gives admins a single, safer work queue:
- **Direct customer actions:** Orders and Customers list rows provide one-tap Call and WhatsApp actions on mobile and desktop; due follow-up cards provide Call, WhatsApp, and Work lead actions. The Orders-list WhatsApp icons and order-detail Quick WhatsApp actions use the active server-managed templates, with the built-in text only as a fallback while templates load or when the API is unavailable.
- **Task-oriented follow-ups:** the existing My Day, due-follow-up, win-back, and reorder-due data is presented as actionable work without inventing a persisted task-completion model. Persisted assignment/snooze/completion remains deferred until a task schema is approved.
- **Admin Exception Center:** `GET /api/admin/exceptions` and `/exceptions` combine pending approvals, payment verification, failed/refused deliveries, recorded QuikShip failures across portal and Shopify orders, unsettled courier claims, and non-dismissed WARNING/DANGER insights. The admin dashboard's **Stuck shipments** KPI opens the filtered **QuikShip failures** view with the exact same all-source failure population, while Shopify Sync remains dedicated to Shopify recovery. The center now has category/source filter chips, visible matching counts, responsive exception rows, and persistent client-side pagination. It is ADMIN-only and read-only; actions open the owning page so existing authorization, confirmation, workflow, and GST safeguards still apply.
- **Safe bulk actions:** `POST /api/admin/orders/bulk-preview?action=APPROVE|MARK_PACKED|LABELS` returns eligible/ineligible rows before confirmation. Final bulk operations still re-read each order, enforce the state machine, and return partial success/skip reasons; previews never reserve orders.
- **Concurrency safety:** optimistic-lock failures now return HTTP 409 with code `CONCURRENT_UPDATE` and a refresh/retry message instead of a generic 500. The Orders UI treats lifecycle mutations pessimistically and explains when another operator changed an order.
- **Order history and manual delivery:** the order drawer keeps the friendly grouped timeline and adds an ADMIN-only raw action history showing from/to status, actor, source, and timestamp. In-house failed/refused updates require a reason; the UI explains retry versus RTO and the GST-safe credit-note path.
- **Contextual help and role homes:** help tips explain bulk previews and in-house/RTO semantics, while the admin dashboard has a direct Exception Center CTA and existing role-shaped dashboards keep each role's primary work visible first.
- **Verification:** the current local remediation worktree recorded **1042 backend tests, 0 failures**, frontend property tests **6 suites / 21 tests**, and a successful admin production build with the existing shell CSS budget warning. This local wave adds V101–V105 plus the selected C6/E/F changes and is **not deployed**. Source is V105; production remains at the last documented verified V73 until explicitly deployed and verified with Flyway. The canonical production URL is `https://shifa.weblithic.online/`.

---

## 6. Database & Migrations

- Schema is owned by **Flyway** (`backend/src/main/resources/db/migration`). Hibernate is
  `ddl-auto: validate` — **never** let Hibernate manage DDL.
- **Never edit an applied migration.** Add a new versioned migration instead.
- Local + prod + deploy all target the **`shifa_dashboard`** database.

Migration history:
- `V1`..`V20` — original build (orders, products, users, courier, invoice, inventory, reporting,
  settings, plus storefront features added along the way).
- `V21__drop_storefront_tables.sql` — drops storefront-only tables (`customer_accounts`,
  `customer_addresses`, `product_reviews`, `coupons`, `payment_transactions`, `wishlist*`,
  `customer_cart_items`, `cart_items`). Keeps `categories` and the storefront-added columns on
  `orders`/`products`/`users` (still mapped by retained entities).
- `V22__seed_demo_data.sql` — self-contained demo dataset (runs in ALL profiles): 13 products +
  images, 5 staff users, 5 suppliers, 5 POs, 15 orders across the full lifecycle with line items /
  status history / payments, courier records, receivables, stock movements, returns, expenses,
  notifications, audit events, and GST settings.
- `V23` — `orders.lead_source`/`lead_source_note`/`customer_email` (+ index). `V24` —
  `admin_notifications.recipient_role`/`recipient_user_id` (+ index). `V25` — `leads` +
  `lead_status_history` tables. `V26` — `insights` table. All additive/nullable, safe on V22.
- `V27__seed_test_data.sql` — **large NOW()-relative TEST/DEMO seed** layered on top of V22 (runs in
  ALL profiles, auto-applies on deploy). Non-colliding IDs (users 101–123, orders 1000–1119 as
  `SHR-5001`..`SHR-5120`, couriers 2–4, suppliers 10–14, POs 10–14). Seeds 23 more users (20
  salespersons + accountant2/packer2/admin2, **all password `admin123`**), 120 orders across the full
  lifecycle (~56 customers, some repeat), 240 line items, ~1k status-history rows, payments,
  receivables (COD outstanding + a lost claim), 142 stock movements (many in the last 30 days), 50
  leads with due/overdue follow-ups, 5 suppliers, 5 POs, 21 monthly expenses, notifications and audit
  events. Additive and safe — won't disturb existing data. See `docs/test-data-guide.html`.
- `V28` — `stored_files` (DB-backed binary store for payment screenshots; demo profile only — production uses S3).
- `V29` — `orders.notes` (optional ≤1000-char order note captured at order entry) + `delivery_states`
  (name UNIQUE, active, sort_order), seeded once with 28 states + 8 UTs. Powers the New Order state
  typeahead (`GET /api/states`) and the admin Settings "Delivery states" manager (`/api/admin/states`).
  Additive/nullable, safe on V22.
- `V30` — removes seeded admin notifications.
- `V31__staff_profiles_verification.sql` — **staff onboarding & salesperson ID verification**: adds
  profile + verification columns to `users` (`date_of_birth`, `address`, `joined_on`, `id_proof_type`,
  `id_proof_number`, `id_proof_key`, `verification_status` NOT NULL DEFAULT 'PENDING',
  `verification_note`, `verified_at`, `verified_by`) + index `ix_users_role_verification`. Backfills
  all existing rows to `VERIFIED` so current logins aren't flagged. Additive/nullable, safe on V22/V27.
  Powers `/api/admin/staff` and the admin **Salespeople** directory. The uploaded ID document lives in
  the pluggable `StorageService` (only `id_proof_key` is persisted).
- `V32__staff_profile_image.sql` — adds `users.profile_image_key` (staff profile photo; images are
  server-side compressed before storage via `ImageCompressor`).
- `V33__staff_profile_change_requests.sql` — `staff_profile_change_requests` (self-service "My Profile"
  edits queued for admin approval; nothing on `users` changes until approved).
- `V34__customer_crm_tags_notes.sql` — `customer_tags` + `customer_notes` (keyed by `customer_mobile`),
  the first persisted per-customer data behind the Customer 360 tags/notes (FEATURE-ROADMAP §1).
- `V35__staff_announcements.sql` — `staff_announcements` (admin-posted banners shown to all staff,
  FEATURE-ROADMAP §8.4).
- `V36__push_subscriptions.sql` — `push_subscriptions` (browser Web Push endpoints + keys per staff
  user; sending is gated on VAPID config, FEATURE-ROADMAP §8.3).
- `V37__fix_future_order_dates.sql` — one-time data fix: clamps any `orders.created_at` set in the
  future back to now (bad seed/test dates), so the DESC-sorted lists and reports read correctly. No
  schema change.
- `V38__sales_targets.sql` — `sales_targets` (per-salesperson monthly revenue target) behind the
  Analytics **Sales targets** tab + Salesperson 360 progress (FEATURE-ROADMAP §6.1).
- `V39`..`V42` — **client roadmap wave** (see `docs/PRODUCT-AUDIT-AND-ROADMAP.md`), all additive/nullable:
  `V39` `orders.alternate_mobile` (optional 2nd contact for failed-delivery follow-up); `V40`
  `orders.handover_name`/`handover_phone` (who took the parcel, captured via a handover popup); `V41`
  `orders.package_count` DEFAULT 1 (multi-pack — label prints N copies); `V42`
  `orders.payment_verification_status`/`_by`/`_at`/`_note` (new **PAYMENT_VERIFIER** role verifies
  prepaid payment screenshots via a dedicated `/payments` dashboard — an additive layer that does NOT
  touch the order state machine).
- `V43__team_lead.sql` — **TEAM_LEAD role**: adds `users.team_lead_id` (nullable self-FK → `users.id`,
  `ON DELETE SET NULL`, `ix_users_team_lead`) recording a salesperson's team lead. A team lead gets team-scoped
  order visibility, can punch orders themselves, and admins assign salespeople on `/team` (`/api/admin/team`).
  Additive/nullable.
- `V44__whatsapp_templates.sql` — `whatsapp_templates` (active, ordered, customizable one-tap customer-message
  templates). **ADMIN / ACCOUNTANT / TEAM_LEAD** manage templates at `/whatsapp-templates`; staff use active
  templates from order/customer screens. `V45` enriches initial copy, `V46` replaces unreliable 4-byte emoji with
  WhatsApp-Desktop-safe basic-plane symbols, and `V47__whatsapp_confirm_order_summary.sql` adds `{orderSummary}` to
  the confirmation template — itemized lines, order total, amount paid, and any COD balance. `V114__whatsapp_confirm_tracking_link.sql`
  adds the public `/track-order` URL and mobile-number/live-tracking instructions to the confirmation template and is now deployed
  to production at V114.
- `V48__rename_courier_lost_to_redispatch.sql` — terminology/status migration: converts historic order and status-
  history values to `REDISPATCH`, updates known user-facing admin-notification text and JSON outbox status/template
  payloads, and ensures immutable V22/V27 seed values also finish as `REDISPATCH`. The existing
  `CLAIM_RECEIVABLE`, cleared customer outstanding, and claim-required alert semantics are unchanged.
- `V49`..`V64` — GST/product/courier/in-house-delivery and failed-delivery-recovery additions.
- `V65__order_payment_screenshots.sql` — **multiple payment proofs per order**: new
  `order_payment_screenshots` (order_id, `storage_key` UNIQUE, filename, content_type, byte_size,
  sort_order, created_at) plus a backfill of every existing `orders.payment_screenshot_key` as the
  order's first proof. Additive and backward compatible: `orders.payment_screenshot_key` is KEPT and
  still holds the primary proof, so the screenshot-required rule, the `paymentScreenshotAvailable`
  projections, and the original `GET /api/orders/{id}/payment-screenshot` endpoint are unchanged.
  **V66`..`V100** — payment rejection/rework, international/export orders, Shopify import/auto-approval, channel and ledger/accounting extensions, settlement/bank-account support, and MFA enablement.
  **V101__auth_session_reset_and_mfa_ciphertext.sql** — A2–A4 security hardening: adds per-user JWT session-version revocation, reset-credential expiry, and AES-GCM MFA ciphertext storage. Legacy MFA plaintext rows are encrypted by the startup backfill using the externally supplied `MFA_ENCRYPTION_KEY`; production fails closed when the key is missing.
  **V102__authenticated_sessions.sql** — server-authoritative sliding idle sessions: hashed per-login session ids, activity timestamps, revocation binding, and indexes.
  **V103__settlement_integrity.sql** — Settlement Center allocation target keys/reasons/date-default metadata plus allocation indexes/uniqueness.
  **V104__payment_utr_normalization_and_preflight.sql** — canonical payment UTR values, historical duplicate preflight evidence, and a conditional receiving-account/UTR uniqueness boundary.
  **V105__outbox_claim_leases.sql** — fenced pending-row leases, expiry recovery, and the composite due-claim index for multi-instance integration drainers.
  **V106__query_performance_indexes.sql** — five composite indexes for the hottest order, payment and status-history filters.
  **V107`..`V113** — database-managed payment methods, daily incentives, announcement pinning, customer-email controls,
  report recipients, ADMIN payment corrections, and ADMIN punched-date corrections. Production is now at V117.
  **V114__whatsapp_confirm_tracking_link.sql** — adds the public `/track-order` link and mobile-number/live-tracking instructions
  to the confirmation WhatsApp template.
  **V115__salesperson_payment_account_and_manual_approval.sql** — requires receiving-account metadata for salesperson/team-lead
  portal payments and keeps payment verification separate from lifecycle approval.
  **V116__cash_payment_method_without_receiving_account.sql** — keeps Cash as a POS/admin-only no-account exception while
  rejecting Cash for salesperson/team-lead portal entry.
  **V117__order_created_at_ledger_corrections.sql** — records accounting-aware punched-date corrections by reversing and
  reposting eligible ORDER/PAYMENT vouchers without mutating posted vouchers. **V117 is deployed and production is at V117.**

> Fresh DB required: because V22 seeds with explicit IDs, start against an **empty**
> `shifa_dashboard`. If a half-migrated DB exists, drop & recreate it before starting.

---

## 7. History: the Dashboard-Only Pivot

The project began as a full e-commerce + OMS platform (storefront PWA + admin). The client moved the
storefront to **Shopify**, so the storefront app and all storefront-only backend modules were
removed on the `dashboard-only` branch. What remains is the admin dashboard and salesperson order
entry (customer details are entered by the salesperson, so customer capture stays valid). DB cleanup
is done via the additive `V21` drop migration (never by editing old migrations).

---

## 8. Environment Gotchas (important)

- **Windows / cmd shell.** A PowerShell `cd "…";` prefix can be injected that cmd can't parse — do
  **not** rely on a tool `cwd` parameter. Run from the workspace root with explicit paths
  (`mvn -f "backend/pom.xml" …`, `npm --prefix frontend …`).
- **Exit codes spuriously return -1** even on success. Judge by printed output (BUILD SUCCESS, test
  summary, "Application bundle generation complete"), not the exit code.
- **Java 25 runtime** (targets Java 21): Mockito cannot mock concrete classes on this JVM — tests
  use real instances / recording subclasses instead of mocked repos.
- **MySQL 8** is at `C:\Program Files\MySQL\MySQL Server 8.0\bin\` (not on PATH); local user `root`, DB `shifa_dashboard`;
  the password lives in the git-ignored `backend/local-secrets.properties` as `DB_PASSWORD` (never in a tracked file).
- **Two-constructor Spring services** (a primary + a test one taking a `Clock`) fail startup with
  "No default constructor found" — fix by adding `@Autowired` to the primary constructor.
- **Long-running commands** (dev server, watchers) must be started as background processes, not
  blocking shell calls.

---

## 9. Deployment

Hosted on **one AWS EC2 instance** (Ubuntu + self-hosted MySQL 8, Nginx reverse proxy, systemd, Amazon S3). The
canonical production URL is **`https://shifa.weblithic.online/`**; `15.252.230.73` is the current SSH address,
not the client URL. Admin app is served at `/`; API at `/api/` → Spring Boot on :8080. **Follow `DEPLOYMENT.md`**
as the single canonical guide. Routine redeploy is one command:
`powershell -ExecutionPolicy Bypass -File deploy\push-to-aws.ps1 -KeyPath "<your.pem>"`.
`application-prod.yml` defaults to `STORAGE_PROVIDER=S3`; `STORAGE_S3_BUCKET` and the EC2 instance role provide
production object storage. Source migrations are V105; production was last documented at V73 and must be checked in
Flyway logs after the pending local remediation release is explicitly approved and deployed.

### Email through Gmail (admin reports and temporary passwords)

Outbound mail is off in production until `MAIL_MODE=SMTP` is set in `/etc/shifa/shifa.env` (`MOCK` only logs). Set
`MAIL_USERNAME` to the Gmail address, `MAIL_PASSWORD` to its 16-character app password (no spaces, or keep the value
quoted), and `MAIL_FROM` to the same address (Gmail rewrites any other From). `deploy/shifa.env.example` documents each
variable. Then restart `shifa-oms`.
- **Daily and weekly reports** go to every address in `REPORT_DIGEST_TO` (comma-separated) plus every active admin user
  with an email on their profile (`REPORT_DIGEST_INCLUDE_ADMINS=false` sends to `REPORT_DIGEST_TO` only). One message is
  sent per recipient, so one bad address cannot block the rest (`mail/ReportRecipients`).
- **Password reset:** the temporary password is shown in a dialog on the Users page that stays open until closed, and is
  also emailed to the admin who performed the reset (never to the affected user) when mail is not MOCK and that admin has
  an email (`auth/PasswordResetNotifier`). It is sent directly rather than through the outbox, so it is never stored in the
  database, and it is never logged.
- SMTP connect/read/write timeouts default to 10/15/15 seconds (`MAIL_CONNECT_TIMEOUT_MS`, `MAIL_READ_TIMEOUT_MS`,
  `MAIL_WRITE_TIMEOUT_MS`). `POST /api/admin/mail/test?type=digest&to=<address>` (ADMIN) sends a sample to check delivery.

---

## 10. Audit Remediation Plan

The repository-wide security, settlement, deployment, frontend, performance, testing, and product-enhancement findings are tracked one by one in `AUDIT-REMEDIATION-PLAN.md`. **That file is not in this branch** (the link used to be dead); it belongs to the remediation work, so restore it from that branch if you need the checklist. The newest review, with every item sized and ranked, is [`docs/PLATFORM-AUDIT-2026-11-28.md`](docs/PLATFORM-AUDIT-2026-11-28.md). The plan includes priorities, evidence paths, acceptance criteria, validation gates, deferred decisions, and a completion log. Work through P0/P1 items before adding unrelated features.

### Audit remediation A1–A6 completed locally (2026-10-30)

The first security work set is implemented locally and is **not deployed** yet. A1 makes Shopify/courier webhooks fail closed in production and validates required HMAC secrets at startup. A2 adds per-user JWT session-version revocation and server-side forced-password enforcement. A3 replaces the fixed reset password with a generated expiring credential returned only by the reset action. A4 adds V101 AES-GCM MFA ciphertext storage, production key validation, legacy backfill, and MFA failure/enrollment audit events. A5 uses trusted-proxy-aware client IP resolution, overwrites forwarded IP headers in the canonical Nginx config, and separates MFA rate-limit buckets by signed ticket user. A6 removes the credential-bearing demo environment file and adds a redacted demo template. Backend full tests passed **1010/1010**; the admin production build completed with the existing shell CSS budget warning. Before production restart, set `SHOPIFY_WEBHOOK_HMAC_SECRET`, `COURIER_WEBHOOK_HMAC_SECRET`, and `MFA_ENCRYPTION_KEY` in the server environment; do not deploy this batch until those values are confirmed.

### Sliding 30-minute inactivity session and browser-close logout (implemented locally, not deployed)

Authentication now uses a server-authoritative sliding idle timeout of **30 minutes**, not an absolute 30-minute workday limit. Each login/tab receives a hashed server session row and signed `sid`; authenticated API requests touch that row using server time. Silent refresh preserves the same session and refreshes the idle deadline only while the session is still active. Frontend tokens are stored in `sessionStorage`, old persistent localStorage token keys are removed without migration, and successful API responses update the local idle timer. If there is no authenticated activity for 30 minutes, the server rejects the session. Same-tab reload remains authenticated before expiry; closing the browser/tab requires a new login. Migration V102 adds `auth_sessions`. Backend full tests passed **1028/1028**, frontend property tests passed **19/19**, and the admin build completed with the existing shell CSS warning. This batch is not deployed; manually verify active work for several hours, 30-minute inactivity, refresh near 15 minutes, browser close/reopen, and multiple tabs after deployment.

### Settlement hardening B1–B6 completed locally (V103/V104, not deployed)

The Settlement Center now validates settlement target type and ownership, rejects null/invalid targets, locks and conserves allocations, supports safe partial/idempotent resolution, commits V98 imports atomically, distinguishes malformed dates from missing/defaulted dates, normalizes UTRs, records historical UTR duplicates without deleting evidence, and conditionally installs the account-plus-UTR uniqueness boundary. The Angular Settlement Center now provides scoped candidate selection and manual resolution with required reason/amount validation, while CA remains read-only and Admin/Accountant retain mutation controls. V103 adds settlement allocation target keys/reasons/date-default metadata; V104 adds canonical payment UTR storage and duplicate preflight. The older V99 remittance workflow remains separate. B1–B6 are implemented locally and not deployed; final full backend validation and production MySQL preflight must pass before release.

---

## 11. Branches

- `feature/shifa-backend` — prior mainline.
- `dashboard-only` — **current** working branch for the dashboard-only pivot.

### Account-menu and PWA Install visibility fix (2026-09-17)
The top-bar account popover had a contrast regression: the global dark-green navbar rule for `.shifa-navbar .btn-ghost-secondary` also matched the white popover's **My Profile** and **Take the tour** buttons. The final fix uses dedicated `.shifa-usermenu__action` styling with dark readable text, green icons, and visible hover/focus states. The app-bar **Install app** action is now always rendered before Offline, protected from flex shrinking, and opens the native prompt when available or the platform instructions otherwise. The menu/navigation behavior is unchanged.

`npm --prefix frontend run build:admin` completed cleanly with no warnings/errors and produced `main-35QGUIYS.js`. Deployed via `deploy\push-to-new-server.ps1 -SkipBuild` on 2026-09-17. Backup: `~/shifa-backup-2026-09-17-160520.sql`. Live verification: service active, zero restarts, HTTPS root 200, `/api/states` 401, and served bundle `main-35QGUIYS.js`. If a browser still shows the pale old buttons, reload with Ctrl+Shift+R or clear the site's service-worker/cache storage once; the server is serving the new bundle.

### Team Performance 360 — Phases 1–3 implemented & deployed (2026-09-19)
The Team Lead performance page has been expanded beyond the five-card baseline shown in the client screenshots. This is additive and read-only; no migration was added and scope remains server-authoritative (`TEAM_LEAD` sees assigned salespeople only; `ADMIN` sees the whole sales force).
- **Phase 1 operational view:** `/api/team/performance` accepts optional `from`/`to` dates (default current month) and returns selected-period orders, revenue, AOV, today values, previous-period comparison, failed/RTO outcomes, customer outstanding, pending payment amount/count, follow-ups due, and member-scoped target progress. The UI adds period chips/custom dates, action counters (approval/payment/follow-up/failed delivery), member search/health filters, expanded comparison columns, and a richer direct-report drawer with Overview/Activity/Orders tabs.
- **Phase 2 management view:** the page includes revenue/previous-period/target cards, sortable-ready comparison data, explainable health status, CSV management export, and browser Print/PDF. The export is generated from the already scoped response and does not request or expose another team.
- **Phase 3 coaching view:** read-only explainable coaching flags identify inactive members, no activity, follow-up backlog, and RTO/redispatch review priorities. No fake persisted coaching notes or task completion state was introduced; that remains a separate schema decision.
- **Safety:** target totals are filtered by server-resolved member IDs; Team Lead self-punched orders remain excluded from manager performance rollups; direct-report profile privacy and existing 404 authorization behavior are unchanged.
- **Validation + deployment:** backend clean suite **752 tests, 0 failures, 0 errors**; focused `TeamPerformanceServiceTest` 2/2; admin build clean with no warnings/errors, bundle `main-R2TNRM2U.js`. Deployed via `deploy\push-to-new-server.ps1 -SkipBuild` on 2026-09-19. Backup: `~/shifa-backup-2026-09-19-112045.sql` (168K). Live: service active, `NRestarts=0`, Flyway V64/no migration necessary, HTTPS root 200, `/api/states` 401, served bundle `main-R2TNRM2U.js`. If the old five-card page remains visible, clear the Angular service-worker/site cache once and reload.

### Team Lead personal + team performance split (implemented locally, not deployed)
Extended Team Performance so a `TEAM_LEAD` can distinguish their own punched orders from orders punched by assigned teammates:
- Backend `TeamPerformanceResponse` now adds `ownPerformance`, `ownPeriod` and `combinedPeriod`. The existing `leaderboard` and team period remain teammate-only; a Team Lead's own orders are loaded separately through the authenticated user id. (The first version also embedded `ownOrders`/`teamOrders` lists in this response; those were removed in the pagination change below and replaced by a paged endpoint.)
- `TeamOrderRow` carries order code, customer, amount, status, date, and `salespersonName`. Team orders therefore identify the salesperson who punched each order; own-order rows are available in the My orders tab.
- Frontend Team Performance adds **My orders / Team orders** tabs, separate **My performance** KPI cards, and teammate order rows with salesperson names. ADMIN continues to see the global team view without a personal Team Lead tab.
- Existing Orders visibility semantics and server-side `teamMemberScope` are unchanged. This is additive/read-only, with no migration and no client-supplied team/user scope.
- Validation: backend full suite **752 tests, 0 failures**; focused TeamPerformanceServiceTest passed; admin build clean → `main-FCBAQKDI.js`. **Not deployed** yet.

### Reporting compatibility fix — `OrderReportRecord.customerOutstanding` (2026-09-19)
Added the persisted `customerOutstanding` value to the pure reporting projection so Finance Outstanding and Payments reports distinguish customer dues from courier COD remittance. Legacy report-record constructors retain a fallback to `totalAmount - amountReceived`. Updated `DashboardMetricsService.toRecord()` to pass the new final field; this fixes the local Java constructor compilation error at `DashboardMetricsService.java:318` without changing payment or settlement invariants.

### Second `OrderReportRecord` compatibility fix (2026-09-19)
Added a backward-compatible constructor accepting the existing 17-argument shape that includes `LeadSource` while defaulting the newly added nullable `customerOutstanding` projection to `null`. This fixes report/property-test fixtures that pass `List.of()` plus a lead source without the new field; the compact report logic falls back to `totalAmount - amountReceived` for those legacy fixtures. Full backend validation: **752 tests, 0 failures, 0 errors**.

### Multiple payment screenshots per order (V65)
An order could previously carry exactly one payment proof. Salespeople routinely have several — a part
payment plus the balance, a UPI receipt plus a bank confirmation, or two screenshots because the
transaction did not fit one screen — and had to pick one and discard the rest.
- **Capture:** the New Order payment step accepts multiple images and appends on each pick (up to 10 per
  order). Each file uploads independently through the existing `POST /api/orders/payment-screenshots`, so
  one slow or failed upload never blocks the others and a failed proof can be removed and retried on its
  own. The first successful upload is labelled **Primary**.
- **Review:** the order-detail drawer and the Payment Verification viewer both show every proof on file,
  numbered, with the primary marked. A proof whose bytes cannot be loaded is skipped rather than hiding
  the rest, and both surfaces fall back to the original single-proof endpoint if the listing is
  unavailable.
- **API:** `GET /api/orders/{id}/payment-screenshots` lists proof metadata (never the storage key — a
  proof is addressed by id), and `GET /api/orders/{id}/payment-screenshots/{screenshotId}` streams one
  inline. Both keep the existing ACCOUNTANT/ADMIN/PAYMENT_VERIFIER/CA gating; a proof id belonging to a
  different order returns 404. `CreateOrderRequest`/`LeadConvertRequest` gained an optional
  `paymentScreenshotKeys` list; sending only `paymentScreenshotKey` behaves exactly as before.
- **Backward compatible by design:** `orders.payment_screenshot_key` still holds the primary proof, so
  the screenshot-required rule, every `paymentScreenshotAvailable` projection, the invoice/approval
  paths, and the original single-proof endpoint are untouched. Historical orders are backfilled as their
  own first proof.
- **Known gap (deliberate):** abandoned uploads are not garbage-collected. `StorageService` has no
  delete operation on any of its three providers and there is no staging/TTL/sweeper, so adding GC is a
  separate piece of work. The previous single-proof flow already orphaned objects on abandon and on
  replace; multiple proofs make it more likely but do not introduce it.

### Delivered-date ledger posting — COD collection now reaches the general ledger
**Bug fixed.** Automatic ledger posting fired on order approval, purchase orders, expenses, and prepaid
payment *verification* — but nothing fired on delivery. For a COD order the sales voucher debited Sundry
Debtors for the full gross and nothing ever credited it back when the cash was collected, so Sundry
Debtors grew with every delivered COD order while Cash stayed understated. The existing payment source
could not cover it because a pure-COD order never goes through payment verification.
- A new `ORDER_DELIVERY` posting source books the collection as a **Receipt voucher, Dr Cash / Cr Sundry
  Debtors**, dated **the day the order was delivered** — taken from the order's status history (the most
  recent transition into `DELIVERED`, since a redispatched order can be delivered twice), falling back to
  the settlement row and then to the order date. It is a separate source type from `ORDER` because ledger
  idempotency is keyed on `(source_type, source_id)`; reusing `ORDER` would collide with that order's own
  sales voucher.
- Published from both delivery paths in the same transaction as settlement — in-house
  (`ManualDeliveryService`) and courier (`CourierStatusApplier`) — and skipped entirely when the order
  carries no COD amount. As with every other ledger publish, the outbox row commits with the delivery and
  a downstream posting failure can never roll back or alter the order.
- **Revenue- and GST-neutral:** only the cash/debtors side is touched. Revenue recognition and GST output
  stay at invoice/approval date, which is also the correct GST time-of-supply treatment, and were
  deliberately not moved to delivery.
- **Known simplification:** the collection is booked straight to Cash. That is exact for in-house
  delivery; for a courier delivery the courier holds the float, so strictly there is an intermediate "COD
  receivable from courier" leg. The seeded chart of accounts has no ledger for that float and the
  reconciliation module already tracks the courier receivable separately, so that leg is not modelled.
- No migration. Covered by `DeliveryReceiptPostingTest` (delivery-date voucher asserted to differ from
  the order-entry date, redispatch uses the latest delivery, settlement-date fallback, prepaid rejected).

### Bank accounts, UTR capture & Shopify settlement destination (V97)
The Settings page now includes a **Bank Accounts** manager (Tabler bank icon) for active receiving and settlement accounts. Admins can configure UPI/QR, bank-transfer, Shopify-settlement, QuikShip-remittance, cash, and other account purposes; historical accounts are deactivated rather than deleted. The existing singleton invoice bank fields remain for invoice compatibility.

Normal salesperson order entry now captures the payment method, receiving account, and UTR/reference alongside the required upfront payment screenshot. The backend validates active account selection and UTR for UPI/bank payments, snapshots masked account identity on the payment transaction, and exposes scoped payment metadata at `GET /api/orders/{id}/payments`. Payment Verification, Approval Queue, and Order Detail show account/UTR without exposing storage keys. **C6 remains open:** the admin `BankAccountResponse` currently includes both `accountNumber` and `maskedAccountNumber`; do not treat the normal admin list response as privacy-complete until the full value is removed or moved behind a separately audited reveal action.

Shopify settlement tracking is configured separately from the existing Shopify webhook-import switch: Admin Settings can enable/disable settlement tracking and select the default Shopify settlement bank account. Shopify order import remains independent; actual T+1/T+2 payout reconciliation will use the configured destination when settlement batches are added. Migration **V97** adds the bank-account master, payment metadata columns, and Shopify settlement settings.

### Settlement Center operational slice (V98)
The new `/settlements` page adds the first operational reconciliation ledger for bank receipts, Shopify payouts, and QuikShip COD batches. Admin/Accountant can upload CSV/XLS/XLSX statements, preview deterministic matches, and post a batch; CA can inspect batches and lines read-only. Matching uses exact UTR, Shopify order ID, order code, or AWB references, and explicitly reports matched, mismatch, unmatched, ambiguous, duplicate-in-file, and invalid rows. Each batch keeps line-level allocations and suspense amounts, with pagination and a line-review drawer.

V98 deliberately records settlement evidence and allocations without automatically changing existing COD receivables, order statuses, or General Ledger vouchers. The existing QuikShip `/api/recon/remittance/import` flow remains unchanged for its delivery catch-up and COD settlement side effects. Automatic voucher posting and reviewed receivable settlement will be implemented after the allocation rules are approved.

### Dashboard KPI scope fix
The admin dashboard now distinguishes **today’s activity** from **open backlog across all dates**. Orders today, upfront received on today’s orders, COD due on today’s orders, and top salesperson today are day-scoped using the IST business day. Unsettled COD, approvals, payment verification, failed deliveries, and stuck QuikShip shipments are backlog metrics and are labelled accordingly. Payment verification counts exclude terminal REJECTED/PAYMENT_REJECTED/CANCELLED rows, and stuck shipments are restricted to QuikShip orders. This prevents a day with zero new orders from misleadingly showing an all-time ₹10 lakh COD backlog as today’s collection requirement.
### RTO scan fix — scan review modal with comments before marking RTO (implemented locally, not deployed — 2026-10-22)
The `/packing/rto` flow now opens a review modal after a barcode/QR scan resolves. The operator can add optional comments and explicitly click **Mark RTO**; an eligible order is not changed before confirmation. Ineligible orders show their current status without changing anything.

The modal now presents labeled, read-only verification fields for order code, current status, customer name/mobile, order ID, scan source, and courier/AWB details when available. It also has an optional comments textarea limited to 500 characters. The existing guarded RTO endpoint receives `RtoReason.OTHER` plus the entered comments only after the operator verifies the details and clicks **Mark RTO**. The backend resolver accepts bare order codes/AWBs and common partner QR payloads, including URL query/fragment values, the final URL path segment, JSON-like key/value content, and `AWB:`/tracking/order fields. Manual RTO also clears `codAmount` and `customerOutstanding`, matching the courier-driven RTO path while preserving the invoice and payment amounts. No migration was added. Focused backend tests passed: **60/60** (`PackingServiceTest` + `EndpointRoleGuardIntegrationTest`); the admin build generated successfully with the existing shell CSS budget warning. This fix is **not deployed yet**.

### Local HTTPS testing from a phone
The Angular development server is configured for LAN HTTPS on `0.0.0.0:4300` and proxies `/api/**` to the local Spring Boot server at `http://localhost:8080`. This keeps mobile API calls same-origin and avoids mixed-content issues.

Install [mkcert](https://github.com/FiloSottile/mkcert), then from `frontend` generate a certificate containing the laptop LAN IP and local names:
```cmd
mkcert -install
mkdir .certs
mkcert -cert-file ".certs\\shifa-local.pem" -key-file ".certs\\shifa-local-key.pem" 192.168.1.25 localhost 127.0.0.1 ::1
```
Replace `192.168.1.25` with the laptop's IPv4 address from `ipconfig`. Copy the mkcert root CA from `mkcert -CAROOT` to the phone and install/trust it, otherwise the browser may reject the certificate and block camera access. Start the backend normally, then start the frontend:
```cmd
npm --prefix "frontend" run start:admin
```
Open `https://<laptop-ip>:4300` on the phone. Do not use `localhost` on the phone. The `.certs` directory is ignored and must be regenerated on a new machine or after a certificate change.

The local Spring Boot profile now permits the local HTTPS Angular origin (`https://localhost:4300` and the configured LAN origin, default `https://192.168.1.104:4300`) for CORS preflight/login requests. Set `CORS_EXTRA_ORIGIN` when the laptop LAN IP changes, then restart the backend.

### RTO handover eligibility and larger mobile scanner (implemented locally, not deployed — 2026-10-23)
Orders in `HANDED_TO_DELIVERY` are now eligible for the same RTO scan path as `COURIER_ASSIGNED`, `DISPATCHED`, `IN_TRANSIT`, and `OUT_FOR_DELIVERY`. The state machine and transition authority now allow `HANDED_TO_DELIVERY → RTO` for `PACKING_USER`/`ADMIN` (and the existing SYSTEM RTO behavior), so a parcel returned before the asynchronous courier assignment is also closable as Returned/RTO. Independent eligibility and transition tests were updated.

The RTO mobile scan field now uses a full-width 4rem input and 3.5rem camera button. The camera overlay's barcode reticle is taller, giving Code 128/AWB labels a larger target. Focused backend tests passed **24/24**; the admin build completed with the existing shell CSS budget warning. No migration; not deployed.

### Settlement Center upfront-payment account KPIs — implemented locally, not deployed
Clarified settlement scope: UTRs reconcile the partial/full upfront payment captured when an order is placed, not QuikShip COD remittances. Added read-only `GET /api/recon/settlements/kpis` with IST date-window support and an ADMIN/ACCOUNTANT/CA Settlement Center KPI panel. The UI defaults to **Today** and supports Yesterday, This week, This month, All time, and custom From/To dates. It shows one card per bank/UPI account with OMS booked, verified, pending, bank-statement total, UTR-matched, unmatched, and statement-minus-OMS difference. Legacy payments without an account appear under `No receiving account recorded`. Bank receipt Excel imports now require a destination account, require UTR matching, prevent order-code/AWB fallback for bank statements, and use the statement date as the line date when a row date is absent. The KPI totals combine V97 `payments` metadata with V98 bank-receipt evidence; QuikShip COD and Shopify payouts remain separate. No migration was added; V97/V98 already provide the required data. Backend compile and admin bundle validation passed; not deployed.

### Current audit-remediation continuation (local, not deployed)
- Source is now at Flyway **V105**. V105 adds fenced outbox leases and the indexed due-claim path; integration drainers use bounded claims with lease-token completion fencing.
- C6 bank-account responses now expose masked values only. Blank account-number edits preserve the stored value, so the browser never needs a full account number for ordinary edits.
- F1 remains partially complete: dashboard/report windows use the existing SQL projections/windowed finders and public tracking mobile/detail responses are database-capped, while broad report pagination, all-time policy, and query-count/dataset tests remain follow-up work.
- E1/E2/E3 are implemented in source but retain dedicated route-matrix/date-consistency test gaps. E8 is validated by the shared blob/money/status utilities and frontend property tests. F2 still needs real MySQL contention validation and provider-level idempotency decisions before horizontal deployment.
- No deployment was performed. Production remains documented at V73 until an explicitly approved release applies V101–V105 and is verified from the server journal.

### Local startup fix: authenticated-session schema mapping
The V102 migration intentionally creates `auth_sessions.session_id_hash CHAR(64)`. Hibernate previously inferred `VARCHAR(64)` from `@Column(length=64)`, so MySQL `ddl-auto: validate` failed after V102–V105 applied. `AuthSession.sessionIdHash` now explicitly maps `columnDefinition = "CHAR(64)"`; no migration or data rewrite was needed. Focused auth/session/context tests passed, and a real local MySQL boot validated Flyway V105 plus `Initialized JPA EntityManagerFactory` and Tomcat startup.

### Sales-executive × product reports and top-3 executives (ad targeting and retention) — implemented locally, not deployed
Client request: see what each sales executive sold of every product (quantity, total price, and so on), and see the top 3 executives per category so ad spend and retention effort can back the people who sell each category best. Four new report types were added to the existing Reports page (`/api/reports/{type}` plus the Excel/PDF export); no migration, no change to any existing report contract.

| Report (URL segment) | Rows | Use |
|---|---|---|
| Executive × product detail (`executive-product-detail`) | One per executive and product: category, orders, distinct customers, quantity, total sales, average price, share of that executive's sales % | Which products each executive actually sells |
| Executive product tracker (`executive-product-matrix`) | One per executive: orders, **Gross Sale**, **Net Sale**, total qty, distinct products, then one quantity column per product, plus a `TOTAL` row | Mirrors the client's Excel "Executive Sales Tracker"; best exported to **Excel** (the PDF of a wide grid is cramped) |
| Top 3 executives per category (`top-executives-by-category`) | Up to 3 per category: rank, orders, customers, quantity, total sales, share of category %, repeat customers, repeat rate % | Which executives to back with ads for a category |
| Top 3 executives per product (`top-executives-by-product`) | Same columns, per product | Same, at product level |

Definitions worth knowing:
- Only revenue orders count (rejected, payment-rejected and cancelled are excluded), inside the selected From/To window, same as every other money figure.
- **Gross Sale** is the sum of line totals (GST-inclusive, before the order discount); **Net Sale** is the sum of order totals (after discount and round-off). The gap is the discount given.
- A **repeat customer** bought in at least 2 distinct orders from that executive in that category/product **inside the selected window**. Older history is not visible, so use a wide window (60–90+ days) for retention decisions. Customers are identified by mobile, then by name; an order with neither is never merged into a "repeat".
- The top-3 reports rank only orders punched by an executive. Unattributed orders (for example Shopify) are left out of the ranking so they cannot crowd real people out, and the share % is the share of what executives sold. The detail and grid reports keep those orders under `UNSPECIFIED`, so their totals still reconcile.
- **Categories must be assigned on the Products page** for the by-category report to be useful. The 30 products seeded by V50 have no category, so until they are assigned every product lands in one `Uncategorised` bucket (always listed last). The by-product report works without categories.
- Not covered: the Excel's "No of Calls" column (call counts are not part of the OMS reporting pipeline).
- Visibility: the detail and grid reports sit in the **Salesperson** group; the two top-3 reports sit in a new **Top performers** group that is hidden from salespeople (they only see their own orders, so a top 3 would be misleading). Backend: `reporting/domain/ExecutiveProductAnalytics` (pure), `ReportTableBuilder`, `ReportService` (category lookup through `ProductRepository.findProductCategoryRows()`), `ReportType`.
- Validation: new `ExecutiveProductReportsTest` (16 cases) plus the existing `ReportExportFidelityPropertyTest`, `ApplicationContextLoadsTest` and `EndpointRoleGuardIntegrationTest` pass (90 tests in the focused run); admin build is clean. Not deployed.

### Reports page performance fix (N+1 in the report loader) — implemented locally, not deployed
A month-long report (about 2,300 orders) took over 20 seconds because the report loader ran four queries per order (line items, courier record, COD receivable, claim receivable). `ReportService` now loads all of that in batches of at most 1,000 order ids, so a report costs a handful of statements regardless of order count. This loader backs every report type and the Excel/PDF exports (it also backed the Vyapar export, since removed). Report output is unchanged. `ReportQueryCountTest` guards the statement count and checks that each order still gets its own AWB, COD status and claim status; the full backend suite passes (1065 tests). Restart the backend to pick it up; no migration.

### Descriptive report download filenames — implemented locally, not deployed
Downloaded reports no longer arrive as a generic `report.pdf`. Every report file is named `shifa-<report-name>_<date range>.<ext>`, so admins do not have to rename anything and files sort by date:

| Download | Example name |
|---|---|
| Any Reports-page report (Excel / PDF) | `shifa-daily-sales-report_2026-10-02_to_2026-10-31.pdf` |
| Report with no date filter | `shifa-customer-wise-report_all-time.xlsx` |
| Orders list export | `shifa-orders_2026-10-02_to_2026-10-31.xlsx` |
| Salespeople performance (team / one person) | `shifa-salespeople-performance_2026-10-01_to_2026-10-31.xlsx`, `shifa-salesperson-performance-asha-kumari_2026-10-01_to_2026-10-31.pdf` |
| Team performance CSV | `shifa-team-performance_2026-10-01_to_2026-10-31.csv` |
| Partial settlements follow-up CSV | `shifa-partial-settlements-follow-up_as-of-2026-10-31.csv` |
| Remittance batch details CSV | `shifa-remittance-batch-12-details_2026-10-20.csv` |

The date part is `<from>_to_<to>`, a single date, `from-<date>`, `up-to-<date>`, or `all-time`. Names contain only lowercase letters, digits, dashes, underscores and dots, so they are valid on every operating system. GST reports/GSTR-1, invoices, labels and database backups keep their existing names.

Cause of the old behaviour: the server sent `report-<type>.pdf` with no dates, and CORS did not expose the `Content-Disposition` header, so a browser on a different origin (such as the dev server on port 4300 calling port 8080) could not read the server's filename and saved a bare `report`. `Content-Disposition` and `X-Report-Message` are now exposed, and the frontend builds the same descriptive name itself if a header is ever unreadable. The convention lives in `reporting/ReportFilenames` (backend) and `shared/report-filename.util.ts` (frontend); both are tested against the same examples. Backend 1080 tests and frontend property tests (36) pass. Restart the backend and hard-refresh the browser to pick it up; no migration.

### In-house business assistant "Ask Shifa" (implemented locally, not deployed)

Admins can now ask plain-language questions about orders, sales and product quantities on a chat page (**Analytics & Reports → Ask Shifa**, route `/assistant`, ADMIN only). It is rule-based and runs entirely inside the OMS: no AI model, no external service, nothing leaves the server. It cannot answer anything the fixed query catalogue below cannot compute.

- **Endpoint:** `POST /api/admin/chatbot/ask` with `{ "question": "..." }` returns `{ understood, answer, table, suggestions }`. Read-only, no migration.
- **What it understands:** a channel (Portal, Shopify, in-shop/POS, or all sources), a period (today, yesterday, this/last week, this/last month, last N days, this/last financial year, a month name, or a date such as `25 Oct` or `25/10/2026`), a salesperson (typo tolerant; `team <name>` includes a team lead's whole team), a product (typo tolerant: "Gut Cleaner" finds "Gut Cleanser"; part of a name such as "honey" matches every product containing it, and the answer lists them), and a ranking (`top 5 salespeople`, `best selling products`, `sales by channel`, `lowest ...`). Examples: "Orders today from Portal, Shopify and all sources", "Total sales by Sameer Khan this month", "How many units of Gut Cleanser were sold last week?".
- **Numbers match the dashboards:** Portal means neither Shopify nor in-shop (POS). Order counts include cancelled orders; sales and units exclude rejected, payment-rejected and cancelled orders, and the answer says how many were left out. Product sales are line values before any order-level discount. A question with no period covers all time and says so. Orders with no creator (Shopify) appear as "Not attributed" in salesperson rankings and are never ranked as a person.
- **It refuses to guess:** a name that follows "by / for / of" (or a unit question) but matches no salesperson or product gets an "I couldn't find ..." reply with close-name suggestions instead of a company-wide number. A first name shared by two people asks which one.
- **Code:** backend `com.shifa.oms.chatbot` (pure parser in `chatbot/domain`: `QuestionParser`, `PeriodParser`, `NameSuggester`; `ChatbotQueryRepository` JPQL aggregates grouped by order status; `ChatbotService`; `ChatbotController`). Frontend `assistant/` (service, model, chat component). The conversation lives in the browser tab only.
- **Validation:** all source compiles (977 files), the full-context `ApplicationContextLoadsTest` passes (validates the new JPQL and wiring), and the admin production build completes with only the existing shell CSS budget warning. Parser and end-to-end behaviour were verified with temporary checks on in-memory H2 that were then removed; no permanent tests were added because none were requested. Not exercised in a real browser against the real MySQL data yet.
- **Not covered:** customers, stock levels, COD/settlement, GST, and any non-admin role (salespeople would need per-user scoping first).

### "Ask Shifa" extended: orders, bank/QR receipts, COD, stages, attention (implemented locally, not deployed)

The in-house assistant (see the section above; still rule-based, no AI model, nothing leaves the OMS, ADMIN only, no migration) now also answers:

- **Status of an order.** "What is the status of order SHR-20260925-WJS7?" shows the stage, last update, customer, items, amounts, payment check, courier/tracking number and the last few status changes. It also accepts a courier tracking number, a QuikShip order id, or just the last characters of an order number. A customer's latest orders come from their mobile number.
- **Money received per bank / QR account.** "Received in Bank 1 today, Bank 2 or Bank 3" matches the accounts set up under Settings. A number in the question ("Bank 2", "QR 2") matches the account with that number in its name; a name ("HDFC") matches by its distinctive word. A reference that matches no account is reported, with the real account names, and never replaced by "all accounts". Figures use the Settlement Center's "OMS booked" basis (payments by capture time and receiving account) and are split into verified, awaiting verification, rejected and not reviewed. Payments with no account (older orders, cash, Shopify) appear as "No receiving account recorded".
- **COD to collect.** "Amount to collect on delivery for today, yesterday, this week, this month" uses the dashboard's "COD due" basis: cash on delivery on orders **placed** in the period, cancelled and rejected orders left out. Several periods in one question give one row per period, and received-in-bank and COD can be asked together.
- **Money still to collect** (customers owe, courier owes, loss claims; the Reconciliation page's collectible summary) and **what needs attention** (the owner snapshot: approvals, payment verification, failed deliveries, RTO, COD past the courier SLA, claims, stuck shipments).
- **Orders by stage.** "How many orders are pending approval" counts current state. "Orders delivered today" counts orders whose status **changed to** that stage today (from the order history, each order once). "Orders by status" shows where the orders placed in a period are now. Stage questions cannot yet be combined with a product.
- **Comparison and averages.** "Sales this month vs last month" gives both figures and the % change (noting an unfinished period); "average order value" adds the figure, or a column in tables.
- Typos in "yesterday"/"today" (for example "yerterday") are corrected; everything else the bot cannot place is listed as ignored or refused rather than guessed.

Code: `chatbot/MoneyAnswers`, `chatbot/LookupAnswers`, `chatbot/domain/TopicReader` and `AccountRef`, extended `ChatbotQueryRepository` (receipts, COD, history-based stage queries) and `ChatbotService`. Verified by temporary checks on in-memory H2 (parser 15, end-to-end 3, plus the full-context startup test and the role-guard suite, all passing; the checks were removed because tests were not requested) and a clean admin production build. Not tried in a browser or on the real MySQL data.

### Pagination for Team Performance and other long lists (implemented locally, not deployed)

`/team-performance` had no paging, and its order list was wrong as well as long: the server returned the newest 100 orders of all time, not the selected period, while the screen labelled them "in this period". An audit then found other screens that rendered every row they loaded. No migration.

**Team Performance**
- New endpoint `GET /api/team/performance/orders?scope=team|own&from=&to=&page=&size=` (TEAM_LEAD and ADMIN) returns one page of orders, newest first, filtered to the selected period (default: current month). `scope=team` is the assigned salespeople; `scope=own` is a team lead's own orders (empty for ADMIN). Who is included is always decided from the signed-in user, never from the request. Page size is capped at 100. `to` before `from` returns 400.
- `ownOrders` and `teamOrders` were removed from `GET /api/team/performance` (only this page used them). Everything else in that response is unchanged.
- The My orders / Team orders tabs are server-paged with a rows-per-page selector and loading/error/empty states. The salespeople comparison table and the coaching list are paged in the browser (small lists).

**Other screens now paged in the browser** (shared `admin-pagination`, page size remembered per table): Day Book, Ledger Statement (opening balance row only on the first page, closing row only on the last), Reconciliation → Segregation (prepaid and COD lists), Settlement Center batch lines, Remittance Report (batch lines drawer and the partial-settlement follow-up list), Inventory stock-history modal, and Analytics → delivery performance (courier / state / pincode band; the pager appears only when a table has more than 10 rows). Totals on Day Book and Ledger Statement still cover every row in the period, and the CSV exports still contain every row.

**Still loads everything from the server** (the screen is paged, the response is not): Day Book, Ledger Statement, Reconciliation Segregation, Settlement batch lines, Remittance batch lines and partial list, Inventory stock history (`GET /api/admin/inventory/{id}/movements` is uncapped), and the Analytics delivery slices. This keeps the on-screen totals correct and is fine at today's volumes. Move these to server-side paging if a single period or product grows to many thousands of rows. Also noted, not changed: the settlement batch list is capped at the newest 100 on the server, and `ReconciliationService` loads whole receivable tables before filtering.

**Checked and left alone** (small or already bounded): Team, Teams overview, Leaderboard, dashboard widgets, Settings, Chart of Accounts, Trial Balance, Balance Sheet, Profit & Loss, GST filing, Pick-list.

Validation: backend compiles (983 main and 228 test sources). `TeamPerformanceServiceTest` (2), `ApplicationContextLoadsTest` (1) and `EndpointRoleGuardIntegrationTest` (46) pass. A temporary in-memory H2 check of the new order page passed and was then deleted: it covered the period filter, team vs own scope, newest-first order, the salesperson name on each row, ADMIN behaviour, an empty team, and an end date before the start date. The admin production build completes with only the existing shell CSS budget warning (bundle `main-3OPS7FGJ.js`). The screens were not exercised in a browser, and the other lists were not tested with large datasets.

### Codebase health pass: security and reliability fixes (implemented locally, not deployed, 2026-10-31)

A review of the whole codebase turned up the issues below. Each was checked against the code before being changed. No migration (V105 is still the highest).

**Security**
- **Global search leaked other salespeople's orders.** `GET /api/admin/search` called the unscoped order finder, so any salesperson, team lead or packer could type a name or mobile fragment and see other people's order codes, customer names, statuses and totals. It now uses the same scope as the Orders page (`SalespersonScopeResolver.creatorScope`): a salesperson finds only their own orders, a team lead their own and their team's, and accountant/CA/admin/packing see all. Scoped roles no longer receive registered-customer-account hits.
- **Open self-registration removed.** `POST /api/auth/register` let anyone on the internet create an account and receive a signed-in session that passes every endpoint requiring only a login. Nothing used it (the storefront is retired). The endpoint, `AuthService.register`, `RegisterRequest` and the welcome-email dependencies are gone; accounts are created by an administrator.
- **Anonymous invoice download removed.** `GET /api/track/{orderCode}/invoice` returned the full invoice PDF (customer name, address, mobile, seller GSTIN) to anyone who knew an order code, and each call allocated the next GST invoice number, including for pending or rejected orders. Nothing used it and the service method is deleted. Staff still download invoices through the authenticated `GET /api/orders/{id}/invoice`. Public status tracking (`/api/track/{orderCode}`, `/api/track/t/{token}`, `/api/track/by-mobile`) is unchanged.
- **Activity log now checks ownership.** `POST /api/activities/log` trusted a client-supplied lead id or customer mobile. It now authorises the lead (or the customer) with the same scoping as the read side, and records against the lead's own mobile, so a salesperson cannot write into another person's timeline. The Angular app does not call this endpoint today.
- **Webhook size cap in Nginx.** `deploy/nginx-shifa.conf` gains a `/api/webhooks/` location limited to 1 MB. The handlers buffer the raw body to compute the HMAC, and the global 15 MB upload limit let an anonymous caller pin that much heap per request. Apply with the next deploy: copy the file to the server and `nginx -t && systemctl reload nginx`.

**Reliability**
- **Low-stock alerts never fired.** `LowStockAlertJob.sweep()` was `@Transactional(readOnly = true)` but inserts an outbox row per product. MySQL rejects writes in a read-only transaction and the per-product catch logged and swallowed the error. It is now a normal transaction.
- **Backup timeout could never trigger.** `ProcessBuilderDatabaseDumpRunner` read mysqldump's stdout to the end before waiting with a timeout, and read stderr only afterwards (a possible deadlock). Both pipes are now drained on their own threads and the 300 s timeout applies to the process itself.
- **One scheduler thread for every job.** Spring's default pool is a single thread, so a slow backup or courier poll stalled the WhatsApp, email, courier, QuikShipX and ledger drainers. `spring.task.scheduling.pool.size` is now `${SCHEDULER_POOL_SIZE:4}`. A job still never overlaps itself.
- **SSE relay loaded every pending outbox row.** `OutboxSseRelay` read all `PENDING` rows of every type every 5 s and skipped most in memory, which grew without bound while an integration was backed up. It now asks the database for just its event types, one bounded batch (`findByStatusAndEventTypeInOrderByCreatedAtAsc`).

**Admin app**
- Command palette "Approval queue" pointed at a route that does not exist (`/approvals`); it is now `/approval-queue`. Product search hits only appear for roles that may open Products (ADMIN, SALESPERSON), instead of sending everyone else to the forbidden page.
- A catch-all route now sends unknown URLs home (the shell guard then routes a signed-out visitor to login) instead of failing with NG04002 and a blank view.
- The Orders Export/CSV buttons are shown only to roles the export endpoint allows (a payment verifier saw buttons that always returned 403).
- New Order: a draft write queued by the 800 ms autosave debounce could fire after a successful save and bring back "You have an unfinished order" for an order that already exists.
- Settlement Center: opening batch B while batch A's lines were still loading could show A's lines under B's header; late replies are now ignored and the pager uses the same clamped page as the table.
- Team Performance: the KPI request now has the same stale-response guard as the order list, so quick clicks on Today / This month cannot leave one period's figures under the other's label.
- Guided tour window listeners are removed when the shell is destroyed; the page title on routes that are not menu links (for example `/orders/12/edit`) now uses the parent section instead of "Dashboard"; the Ask Shifa table no longer throws on an empty first cell and keeps at most 100 messages; two display helpers (`users` created date, `gst-filing` snapshot time) now pin Asia/Kolkata.

**Validation:** backend `clean test` 1075 tests, 0 failures (was 1080; the difference is the five tests of the two removed endpoints); `ApplicationContextLoadsTest` boots the full context; frontend property tests 7 suites / 36 tests; admin production build completes with only the existing shell CSS budget warning. The global-search scoping was checked with temporary unit tests (salesperson, team lead, team lead with no team, accountant) that passed and were then removed because tests were not requested. Not exercised in a browser.

**Open items found but deliberately not changed**
- **Packers and the Orders page.** The packer's menu, bottom tab, packing-queue rows and RTO scan all link to `/orders`, but the backend has never let `PACKING_USER` list or open orders, so those links end in a "forbidden" error. Fixing it either way is a product decision: grant packers read access to orders (this exposes all customer details to warehouse staff) or remove the links.
- `GET /api/track/{orderCode}` (status, tracking number, courier link) is still public by guessable order code and is not rate-limited; `/api/track/t/{token}` is the unguessable replacement and is what the Angular tracking pages use.
- Migration `V103` backfills `settlement_allocations.target_key` with `COALESCE(payment_id, order_id, receivable_id)`, which can differ from the application's `canonicalKey` for COD receivable rows. It only matters for a database that already holds V98 allocations; the production path (V98 to V105 applied together onto empty tables) is unaffected. Do not edit V103 if it has been applied anywhere; add a corrective migration (V107 or later, since V106 is the query-index migration) instead.
- V104's unique index on `(bank_account_id, utr_normalized)` is wider than the application's duplicate check, which excludes the same order. If an order could hold two payment rows with the same account and UTR, the insert would fail instead of passing the check; not confirmed to occur.
- The live SSE feed passes the access token in the URL query (browsers cannot set headers on `EventSource`), so it can appear in Nginx access logs. Exclude the query string for `/api/admin/events` from the log format, or move to a short-lived stream ticket.
- Several date builders in `expenses`, `profit-loss`, `analytics`, the CA GST pages and the Orders quick-select use the device's local time zone rather than IST. They are correct on an IST device; use `todayIst()` / `monthStartIst()` from `shared/business-date.util.ts` if staff ever work from another time zone.
- Offline order creation is disabled, but an older queued order left in a browser can block the queue because there is no discard button.

### Backlog pass: performance, accessibility, shared helpers, lazy loading (implemented locally, not deployed, 2026-11-01)

Follow-up to the health pass above: the refactor, UX and enhancement review was worked through. Behaviour is unchanged unless stated. **Highest migration is now V106.**

**Backend performance**
- **Order search is capped.** `GET /api/orders` (`OrderService.search`) used to load every order for an unscoped caller and filter in memory. It now runs one native query, `OrderRepository.searchRecent`, with a hard limit of 200 newest matches (`SEARCH_RESULT_LIMIT`) for every scope shape (everyone, one salesperson, a team). A scope that is present but empty still returns nothing.
- **My Day, win-back, reorder-due and leaderboard are database aggregates** (`salesperson/MyDayQueryRepository`, JPQL). They no longer load a salesperson's, or the whole business's, full order history on every dashboard open. Win-back groups by the raw mobile column, so a number stored with stray spaces would count as a different customer (mobiles are validated to 10 digits at entry).
- **Admin team overview and channel dashboards are aggregates too** (`dashboard/TeamsOverviewQueryRepository`, `dashboard/ChannelAggregateRepository`; `TeamsOverviewService`, `ChannelDashboardService` and `order/ChannelSummaryService` take them in their constructors). The team overview still calls `SalespersonPerformanceService.leaderboard()` once, which aggregates the whole orders table; moving that to SQL is a follow-up.
- **GSTR-1 no longer runs one query per order.** `Gstr1ReturnService` loads orders with their line items in one fetch join and loads credit-note originals with `findByIdInWithLineItems`. `spring.jpa.properties.hibernate.default_batch_fetch_size` is 100, which batches the remaining lazy collections (pick-list, payment queue) everywhere.
- **V106 adds five indexes:** `orders(created_by, created_at)`, `orders(customer_mobile, created_at)`, `orders(payment_verification_status, created_at)`, `payments(captured_at, bank_account_id)`, `status_history(to_status, changed_at)`. Do not edit V106 after it has been applied anywhere.
- `ReturnService` now logs (at error level) when the refund ledger post cannot be queued; the refund itself still succeeds.

**Backend structure**
- `AdminOrderController`: the duplicated creator-scope and `source` parsing in `list` and `export` is one helper each. **The export is now strict:** an unknown `source` value returns 400 instead of silently exporting every source. The list stays lenient for stale clients.
- `OrderService`: the audit diff moved to `OrderEditDiff` and the payment-proof key and hash helpers to `OrderPaymentProofs` (both package-private, pure). Fully qualified class names were replaced with imports (also in `TrackingService`). All five constructors are kept: four test classes subclass the service.
- `dashboard/OrderStatusCounts` is the single `GROUP BY order_status` fold used by `RoleDashboardService`, `DashboardMetricsService` and `OwnerSnapshotService`. The unused `OrderRepository.findAllOrderSources` was removed.
- About 45 files had storefront-era comments and Javadoc corrected (comments only). `OrderSource.STOREFRONT` is marked legacy. `MailProperties` and `EmailBrandProperties` keep their different default site URLs; both are documented, neither changed.

**Admin app: bundle and structure**
- **Every page is a lazy route** (`app.routes.ts` uses `loadComponent`; only `AdminShellComponent` and the guards are eager). The initial bundle fell from 3.41 MB to 1.29 MB raw (about 219 kB transferred). The service worker still pre-caches all chunks (`/*.js` in `ngsw-config.json`, deliberately unchanged), so pages keep working offline. The `qrcode` library loads only when a user enrols in MFA. The `angular.json` initial budget is now 1.75 MB warning / 2.5 MB error (was 3.5 / 4).
- The shell is split: `shell/tour-steps.ts`, `shell/nav.model.ts`, `shell/nav.config.ts` (`ALL_NAV`, `BOTTOM_TABS_BY_ROLE`). `admin-shell.component.ts` went from about 1,090 to about 625 lines.
- Orders: pure rules moved to `orders/order-permissions.ts`, `orders/order-presentation.ts` and `orders/order-totals.ts`; the components keep thin methods with the same names for their templates. `new-order` and `edit-order` now share one copy of the money maths.
- Shared helpers: `shared/tracking-url.util.ts`, `shared/date-label.util.ts`, `shared/enum-label.util.ts`; `formatInr` is sign-first (`-₹1,234.00`, never `-₹0`) and has `formatInrOrDash` / `formatInrSigned`. About 25 local rupee formatters now delegate to it; hand-rolled blob downloads use `saveBlob` / `openBlob`; `expenses` uses IST for "today"; order-status labels come from `humanizeStatus`.

**Admin app: accessibility and states**
- **`shared/dialog.directive.ts` (`adminDialog`)** gives every drawer and modal `role="dialog"`, `aria-modal`, focus on open and restore on close, a Tab trap, body scroll lock and Escape via `(dialogClose)`. It is applied to all dialogs in orders, customers, approval, leads, shell, settlements, reconciliation, products, inventory, expenses, users, returns, purchase orders, suppliers, meetings, tasks, payments, packing, salespeople, CA GST, teams overview, remittance report and WhatsApp templates. Use it for any new dialog, rendered inside an `@if`. `ConfirmDialog` focuses Cancel for destructive confirmations.
- Clickable rows are keyboard operable (Tab, Enter, Space); the "clear search" controls are real buttons; the lead form labels are linked to their inputs; the global search and the product and state typeaheads expose combobox/listbox semantics; the account menu uses the disclosure pattern; pagination and toast buttons reach 44 px on touch screens.
- Error states now have a Retry: Profit & Loss, Reports, Settlement Center (also when batches are already loaded), the Reconciliation lists and widgets, and the order, customer and lead drawers. Approval Queue uses the shared toast service. Two subscribes that had no error handler now show a toast.

**Behaviour you may notice**
- On the Packing scan screen the "confirm next move" dialog opens with Cancel focused, so a scanner's trailing Enter can no longer confirm a move; scanning another parcel while the dialog is open closes it.
- Pressing Escape inside a dialog that has a row-action menu open closes the dialog (the menu listens on the document, after the dialog).
- The Team Member drawer and the profile pages (My Profile, Profile approvals, Salespeople) format their dates in IST on every device, through the shared `formatDateLabel`.

**Validation:** see the matching section of `.kiro/steering/project-memory.md` for the final test counts. Temporary H2 checks of `searchRecent`, My Day, win-back, reorder-due, the leaderboard, the team overview and the channel summary and dashboard passed with hand-computed figures and were then deleted. Not exercised in a browser.

**Deferred on purpose:** the order-detail drawer and items-editor component splits; moving about 34 hand-rolled pagers onto one helper (no end-to-end runner to catch regressions); `ngsw-config.json` changes; the packer access decision to Orders; SQL rewrites for `SalespersonPerformanceService.leaderboard`, `RetentionService`, `ProfitLossService` and `ReconciliationService`; the shell component CSS budget warning (13.1 kB against a 12 kB limit).

### Vyapar export removed from Reports (implemented locally, not deployed, 2026-11-01)

The Reports page no longer offers **Vyapar CSV** or **Vyapar Excel**, and the backend that served them is gone. No migration.
- **Backend:** `GET /api/reports/vyapar`, `ReportService.vyaparTable`, `VyaparTableBuilder` and `TabularData.headerOnly` are deleted. `ReportController` no longer takes a `CsvReportExporter` (the Orders list export still uses it), and the `X-Report-Message` response header and its CORS exposure were only for the Vyapar "no orders found" notice, so they are removed too. `VyaparEmptyRangeExportTest` is deleted; `ReportExportFidelityPropertyTest` keeps the Excel, PDF and CSV round-trip checks and drops the Vyapar property, and `ReportDownloadNamingTest` drops the Vyapar naming case.
- **Admin app:** the two buttons, `exportVyapar`, `ReportsService.vyapar`, the `VyaparFormat` type and the `message` field of `DownloadResult` are removed. The export card now shows Excel and PDF side by side.
- Client-facing material under `docs/` (pricing and presentation pages, the features guide) still mentions Vyapar exports; update it before it is sent to the client again.

### GST pages moved under Finance in the menu (implemented locally, not deployed, 2026-11-01)

**GST & Accounting**, **GST Filing** and **GST Reconciliation** now sit in the **Finance** menu group (after Settlement Center) instead of **Analytics & Reports**. Only the menu changed: the routes (`/ca/gst`, `/ca/gst/filing`, `/ca/gst/reconciliation`), the ADMIN + CA access rules and the CA bottom tabs are as before. The page eyebrow above the title and the desktop sidebar's auto-expanded group follow the new location. The change is in `frontend/.../shell/nav.config.ts` (`ALL_NAV`). Frontend only, no migration.

### Growth analytics on the Analytics page (implemented locally, not deployed, 2026-11-01)

The `/analytics` page was four tabs (Targets, Retention, Forecast, Delivery). It now has ten, and the four original tabs are unchanged. Everything is ADMIN only, read-only, and needs **no migration** (V106 is still the highest).

**Tabs (in order):** Overview, Customers, Retention, Products, Acquisition, Operations, Delivery, Forecast, Targets & Incentives, Data. The open tab is kept in the address as `?tab=<key>`, so a link such as `/analytics?tab=customers` opens that tab, and no parameter opens the Overview. The tab row scrolls sideways on a phone.

**Period.** Overview, Products, Acquisition, Operations and Data share one period bar: last 7, 30 or 90 days, this month, last month, this financial year (from 1 April), last 12 months, or custom dates. The default is the last 30 days. Dates are IST calendar days. The longest period is 731 days (366 for data downloads); the page warns instead of letting a download fail. Customers, Retention, Delivery, Forecast and Targets do not use the period (Customers and Retention are all time).

| Tab | What it shows |
| --- | --- |
| Overview | Orders, sales, average order value, customers, new vs returning, discount, lost orders, each against the previous period of the same length. Sales trend (daily, or weekly above 92 days), channel, lead-source and payment mix, top states and cities, and an orders-by-weekday-and-hour heat map. Above these, up to 12 **key pointers** ranked warning, opportunity, positive, info. Each says what happened, what to do, and links to the tab that explains it. |
| Customers | Every customer is in exactly one segment, each with a suggested action and a ready call list (tap to call, send a WhatsApp follow-up, or copy the listed mobile numbers). Value concentration (top 10% / top 20% of customers by revenue), order-frequency and recency bands, top customers, and a link to the full customer file under Data. |
| Products | Units, revenue, buyers and repeat-buyer share per product, change against the previous period, ABC class (Pareto chart), and the products bought together most often (with lift). |
| Acquisition | Revenue, orders, average order value and delivery success by lead source, plus the lead funnel (conversion, lost reasons, pipeline) from the existing `/api/leads/reports/*` endpoints. |
| Operations | Median, 90th percentile and average hours for order placed to approved, approved to handed over, handed over to delivered, and order placed to delivered (from the order status history); orders by stage; delivery success by payment type; rejection and RTO reasons. |
| Data | Four CSV downloads with their columns documented on screen. See below. |

**Definitions (same as the rest of the app).**
- Revenue and order counts exclude REJECTED, PAYMENT_REJECTED and CANCELLED. Those are counted separately as lost orders.
- Delivered is DELIVERED, COD_COLLECTED or CLOSED. Failed is CUSTOMER_REJECTED, DELIVERY_FAILED, RTO or REDISPATCH.
- Customers are keyed by 10-digit mobile number. The Shopify placeholder `0000000000` is left out of customer analytics.
- **Segments.** One order: New (last order within 30 days), Needs attention (31 to 90 days), One-time lapsed (over 90 days). Two or more orders: Champion (4 or more orders and ordered within 60 days), Loyal (within 60 days), At risk (61 to 180 days), Hibernating (over 180 days). The "at risk" figures on the Overview and in the pointers count At risk plus Hibernating.
- **ABC class.** A while the products before it make up less than 80% of revenue, B up to 95%, C after that.
- Product pairs: the 10 most common pairs that appear together in at least 2 orders. Orders with more than 12 different products are skipped when pairing. Lift above 1 means the pair is bought together more often than chance.

**Data downloads (for data engineers).** `GET /api/admin/analytics/datasets` lists the datasets and columns; `GET /api/admin/analytics/datasets/{key}/export?from=&to=` returns the CSV (named like `shifa-data-orders_2026-10-03_to_2026-11-01.csv`).
- `orders` (one row per order, 27 columns), `order_items` (one row per line, 11), `daily_sales` (one row per day, 6), and `customers` (one row per customer, 10, all time).
- Orders, items and daily sales carry a one-way **`customer_key`** instead of the mobile number: the first 8 bytes of SHA-256 of `salt:mobile`, as hex. The same key appears in every file, so the files join. Only the `customers` file has name and mobile, because it is the call list. Treat it as personal data.
- Limits: 100,000 rows per file and 366 days (default 90). Larger requests get a plain-language error. Every download is audited as `ANALYTICS_EXPORTED`.
- Excel is not offered on purpose: the shared Excel exporter writes every cell as text, which is the wrong format for numbers that will be loaded into other tools.
- **Set `ANALYTICS_CUSTOMER_KEY_SALT`** in `/etc/shifa/shifa.env` for production (property `app.analytics.customer-key-salt`; example in `deploy/shifa.env.example`) and keep it fixed. If it is left at the default, the keys can be reproduced by anyone who knows the default and has a mobile number. Changing it later changes every key.

**Backend.** `analytics/domain` holds pure engines over narrow fact rows: `OverviewEngine`, `CustomerSegmenter`, `ProductEngine`, `FulfilmentEngine`, `PointerEngine` (about 15 rules), `AnalyticsMath`, `Facts`. `AnalyticsQueryRepository` (JPQL on `OrderEntity`, so deleted orders stay hidden) loads the orders, lines, customers and status stamps; `GrowthAnalyticsService` assembles the reports; `AnalyticsDatasetService` builds the CSV files; `AnalyticsController` serves them. The loader methods of `GrowthAnalyticsService` are `public` on purpose (the bean is proxied for transactions). Audit constants `ANALYTICS_EXPORTED` and `ENTITY_ANALYTICS` were added.

**Frontend.** `analytics/analytics.component.*` (tabs, period bar, `?tab=` handling, per-tab loading and error states with retry; a late reply for an old period is dropped), `analytics-period.util.ts` (IST presets and validation), `analytics-format.util.ts`, six components under `analytics/tabs/`, and the new models and service calls in `analytics.model.ts` / `analytics.service.ts`.

**Checked.** All reports and all four dataset files ran against the real local MySQL (2,231 orders in the last 30 days, 2,013 customers), including the 731-day maximum span. Every field the backend sends exists in the TypeScript models. These checks used temporary tests and scripts that were deleted afterwards. Hand-computed figures (KPIs, segments, ABC classes, pairs, speed statistics, dataset row and column counts) were checked on H2 the same way. See `.kiro/steering/project-memory.md` for the final test counts and bundle hash.

**Not done / notes.**
- No permanent tests were added for the new engines (none were requested).
- The screens were not opened in a browser. Check the charts (trend with two axes, Pareto, stacked bar) and the phone layout of the tab row and period bar after a hard refresh.
- The local data only spans about three months, so At risk and Hibernating are empty here; they will fill as the data ages.
- "Calls made" from the sales Excel is not included (no call data in the OMS).
- Nothing is deployed. Production needs the salt set before the first restart that includes this change.

### Production deploy safety tooling and the Nov 2026 release report (2026-11-01)

Preparing the V82 → V106 production release added read-only checks and hardened the deploy script. **Nothing was deployed.**

- **`deploy/prod-check.ps1`** (`-Mode Preflight | Baseline | Verify`) uploads and runs **`deploy/prod-check.sh`** over SSH. Every SQL statement is a `SELECT`, secrets are reported only as "set (N chars)", and output is saved under `deploy/reports/` (git-ignored). Preflight checks service, disk, Java, required secrets, Flyway state, backup path and what the release will do to live data. Baseline snapshots order, line-item and payment totals; Verify re-checks health and Flyway and compares those totals before and after.
- **`deploy/aws-apply.sh`** now runs guards before touching the box (fat JAR size, JAR migrations not older than the database, no failed Flyway rows, `JWT_SECRET`, `MFA_ENCRYPTION_KEY`, Shopify and courier webhook secrets present), verifies the dump finished, keeps the previous JAR and admin bundle, and waits on `/actuator/health`. If the new version does not come up and **no migration was applied**, it restores the previous JAR and bundle automatically. If migrations were applied the old JAR cannot boot on the new schema, so it stops and prints the fix-forward and restore options. `demo-apply.sh` does not have these guards yet.
- **Findings on production (2026-11-01):** database at V82, 2,860 orders; `MFA_ENCRYPTION_KEY` and `COURIER_WEBHOOK_HMAC_SECRET` were **missing** (the new JAR would abort at startup after Flyway ran) and `ANALYTICS_CUSTOMER_KEY_SALT` was unset. The live JAR is dated 26 Oct and already contains the RTO Scan Fix (`315f3b4`) and Sales Person Order Fix (`1998750`) from the `Shifa-Reports-Support-17Oct` branch.
- **Docs:** `docs/DEPLOY-RUNBOOK.md` (internal step-by-step, side effects, failure handling), `docs/Release-Report-2026-11-01.html` (client-facing change report, updated 2 Nov: 18 updates since baseline commit `989ba1f`, 788 files, 27 database additions V83–V109, status live) and `docs/Release-Executive-Summary-2026-11-02.pdf` (two-page plain-language "What's new in Shifa" with clickable links to each screen, including the public customer tracking page `/track-order`; the `.html` next to it is the source and is rendered with headless Edge).
- Verified on HEAD `6feaa30`: `mvn clean test` 1071 tests, 0 failures; admin build bundle `main-6YJ2T4NW.js`; fat JAR 103.2 MB with migrations up to V106.
- Use `deploy/deploy-both.ps1 -ProdOnly`. `deploy/push-to-aws.ps1` still defaults to the demo IP.
- **Reality check on this checkout (2026-11-28).** The bullets above describe tooling from the release worktree that is **not present on `develop`**: `deploy/prod-check.ps1` / `prod-check.sh`, the hardened guards, previous-JAR retention, health gate and automatic restore in `deploy/aws-apply.sh`, `docs/DEPLOY-RUNBOOK.md`, `docs/Release-Report-2026-11-01.html` and `docs/Release-Executive-Summary-2026-11-02.*`. What `deploy/` holds here is: `aws-apply.sh` (the **basic** version: dump, upload the dump to S3, swap the JAR and bundle, restart), `deploy-both.ps1`, `push-to-aws.ps1`, `demo-apply.sh`, `prod-release-check.ps1` (`-Stage Pre` takes a baseline fingerprint and rollback copies; `-Stage Verify` checks the journal, health, endpoint authorisation and the fingerprint) with `prod-fingerprint.sh`, `verify.sh`, `verify-deploy.sh`, `nginx-shifa.conf`, `shifa-oms.service` and the env examples. **Do not assume a release is guarded against a missing secret or an older JAR**: run `prod-release-check.ps1 -Stage Pre`, confirm the server's `/etc/shifa/shifa.env` holds `JWT_SECRET`, `MFA_ENCRYPTION_KEY`, `SHOPIFY_WEBHOOK_HMAC_SECRET`, `COURIER_WEBHOOK_HMAC_SECRET` and `ANALYTICS_CUSTOMER_KEY_SALT`, and read the Flyway log afterwards. Either bring the hardened files over from the release worktree or treat this paragraph as the truth.

### UTR / transaction reference is optional at order entry (2026-11-01)

Salespeople were blocked from punching UPI or bank-transfer orders without a UTR. The UTR remains **optional**; a receiving account is now **mandatory for every salesperson/portal payment method**, including Cash. Changed `OrderService.resolvePaymentCapture` plus the New Order form so no portal order can be punched without a selected receiving bank, QR, cash, or other configured account. A blank UTR is stored as `NULL`, so the same-account duplicate check and the V104 unique index (both ignore NULL) cannot reject it; a UTR that *is* entered is still checked for reuse. Side effects to expect: orders without a UTR cannot be auto-matched by UTR in the Settlement Center (they fall to manual or amount matching), and the payment-verification screens show no UTR for them. V115 normalises existing payment methods and removes the Settings "no account needed" option. Shopify imports and POS/store orders remain separate flows.

### Payment methods are now managed in Settings (V107, implemented locally, not deployed)

The **Payment method** list on New Order (previously a fixed UPI / QR, Bank transfer, Cash) now comes from the database, so an admin can add, rename, reorder, deactivate or delete methods and pick the default without a release.

- **Where to manage it:** Settings → Bank tab → **Payment methods** (above Receiving accounts). Admin only. Each method has a name, a receiving-account rule, a sort order, Active, and Default. The default is pre-selected on New Order; there is always exactly one active default, so it cannot be unset, deactivated or deleted until another method is made the default.
- **Receiving-account rule:** every salesperson/portal payment must have a receiving account except the stable **CASH** method. A salesperson can choose the account, or a linked method can auto-select the matching-purpose account (for example Shopify settlement). Cash stores `payment_method=CASH` with no bank/QR account. The Settings editor keeps the no-account option only for Cash.
- **Credit Card Link** is seeded by V107 and is set to *auto-select the Shopify settlement account*. When a salesperson picks it, **Amount received in** is filled with the Shopify account and lists only accounts of that purpose. The account used is the *Default Shopify settlement account* from Settings if one is set and active, otherwise the default-flagged, then first, active account of type Shopify settlement. **An admin must add an account with purpose "Shopify settlement" (Settings → Receiving accounts) before this method can be used;** until then New Order shows a "no account is set up" warning and the server rejects the order with a matching message.
- **Delete vs deactivate:** a method keeps its code as plain text on each payment (`payments.payment_method`, no foreign key), so one that already has payments cannot be deleted and shows a *Deactivate* button instead; an unused one can be deleted. The table shows how many payments each method has.
- **Data model:** `payment_methods` (`code` immutable and generated from the first name, `label`, `requires_account`, `linked_account_type`, `active`, `default_method`, `sort_order`). The hard-coded `order.PaymentMethod` enum is removed; `OrderPayment`, the order-payment, approval-queue and payment-queue DTOs now carry the code as a string. Existing payments (`UPI_QR`, `BANK_TRANSFER`, `CASH`) keep working because V107 seeds those same codes.
- **API:** `GET /api/payment-methods` (ADMIN, SALESPERSON, TEAM_LEAD; active methods with the resolved `autoAccountId`) and ADMIN `GET/POST /api/admin/settings/payment-methods`, `PUT /{id}`, `POST /{id}/default`, `DELETE /{id}`. `OrderService` validates the method on create, edit and resubmit: blank means the default, unknown or inactive is rejected, and a linked method must use an account of that purpose (the server fills it in if the client sent none).
- **Not changed:** the order drawer still prints the raw method code beside each payment (it already did for `UPI_QR`); showing the label there would need the label on the payment DTOs.

### Daily Sales & Incentives: tracker, month calendar, product report and bonus rules (V108, implemented locally, not deployed)

The client pays a flat daily bonus when a salesperson's sales for the day reach a slab (for example ₹25,000 earns ₹500, ₹35,000 earns ₹750). This adds the rules, a day-by-day tracker, a month calendar per person and a product-by-day report. All of it is ADMIN only.

- **Where:** the rules are in **Settings → Incentives** (outside the main settings form, with their own Save). The tracker is **Analytics & Reports → Daily Sales & Incentives** (`/incentives`) with three views: *Daily tracker* (every salesperson by day, bonus shown on each day), *Month calendar* (one person, with the highest and lowest days marked) and *Products by day* (date, salesperson, product, quantity, sales). Each view downloads as Excel or PDF with the usual `shifa-<report>_<dates>` file name. Tapping a day opens its products and the bonus slab it reached.
- **The rules and their history (the audit trail).** Saving never edits old rules. Each save adds a new immutable version with the start day, who saved it, when, an optional note, and a plain-language summary of what changed ("Changed the ₹35,000 slab bonus from ₹700 to ₹750; added the ₹50,000 slab"). The same sentence is written to the Audit page as `INCENTIVE_RULES_UPDATED`. Because each past day is judged by the version in force on that day, changing the rules never rewrites bonuses already earned, unless an admin deliberately picks a start day in the past (the screen warns and asks to confirm). Saving with no slabs switches the bonus off from that day. Nothing is seeded: the admin enters the slabs and the programme start day (the editor suggests 25,000 → 500 and 35,000 → 750 on first use).
- **How the bonus is worked out.** A day earns the **highest slab it reaches**; slabs do not add up (₹40,000 earns ₹750, not ₹500 + ₹750). A day that exactly meets a slab qualifies ("at least"). Sundays earn a bonus like any other day.
- **What counts as sales.** The net order total (after discount and rupee round-off) on the Asia/Kolkata day the order was punched, credited to whoever created it, so an admin placing an order on behalf of a salesperson credits that salesperson. Rejected, payment-rejected and cancelled orders are excluded, as on the dashboards. Shopify imports and orders created by an admin or team lead for themselves belong to no salesperson and are not shown. Only users with the Salesperson role are listed (active ones always; inactive ones only if they sold in the month).
- **Highest and lowest day.** Looked at over days that are **not Sundays**, are not after today, and **had at least one order**. A day with no sales is not a "lowest sales day": Monday–Saturday days up to today with no order are counted separately as *no-sale days*. When days tie, all are marked. Sunday sales still count in the totals and the bonus.
- **Figures are live.** If an order is cancelled or rejected later, that day's sales and bonus drop. Download at month end to keep a fixed copy. There is no "paid" marker yet.
- **Product report.** Product sales are the order lines' values before any order-level discount, so a day's lines can differ slightly from its net sales; the difference is shown as "order discounts and rupee round-off". Periods are limited to 366 days.
- **API (all ADMIN):** `GET /api/admin/incentives/tracker?month=yyyy-MM`, `GET /api/admin/incentives/products?from&to&personId`, `GET /api/admin/incentives/export?report=tracker|calendar|products&format=xlsx|pdf&...`, `GET/POST /api/admin/settings/incentive-rules`. Downloads are audited (`INCENTIVE_REPORT_EXPORTED`).
- **Data:** `incentive_rule_sets` (effective date, note, change summary, who/when) and `incentive_tiers` (minimum daily sales, bonus; cascade-deleted with their version). Code: `com.shifa.oms.incentive` (pure `domain/` engine: `RuleTimeline`, `IncentiveEngine`, `IncentiveRuleDiff`), frontend `incentives/` and `settings/incentive-rules-manager.component.*`.
- **Not included (decisions for the client):** team leads and admins are not part of the daily incentive; no mark-as-paid or payout approval; no per-salesperson rule overrides; rules are company-wide.

### Shopify payments are booked under the Shopify settlement account automatically (no migration, deployed to production 2026-11-01)

Shopify collects the money a customer pays on its checkout and pays it out to the business later, so that money belongs under the **Shopify settlement** account, not "unassigned". Until now an imported Shopify payment was saved with no payment method and no receiving account, so the Settlement Center counted it under *No receiving account recorded*.

- **New Shopify orders.** When the `orders/create` webhook imports an order, the amount already paid on Shopify (the full total for a paid order, or the paid part of a part-paid one) is saved as a payment with the Shopify settlement account (id plus name and masked-number snapshots) and the payment method linked to that purpose (**Credit Card Link** by default). A pure pay-on-delivery Shopify order has no payment row, so nothing is booked; the balance is collected by the courier, not by Shopify. No UTR or screenshot is set.
- **Which account.** The same rule as Credit Card Link at order entry (`PaymentMethodService.linkedTarget`): the *Default Shopify settlement account* chosen in Settings if it is active, otherwise the default-flagged active account with purpose "Shopify settlement", otherwise the first active one. Deactivated accounts are ignored. If the Credit Card Link method was deleted, the account is still stamped and the method code is left empty.
- **If no such account exists** the order is still imported (a real customer order is never blocked) and the payment is saved without an account; a warning is logged. **Production has no Shopify settlement account yet:** add one under Settings → Bank (purpose "Shopify settlement"), then use the card below.
- **Existing Shopify payments.** The **Shopify Sync** page has a new *Settlement account* card showing the account in use and how many earlier Shopify payments (and how much money) have no account. *Assign N to \<account\>* books them. It only touches Shopify-order payments whose account is empty, never overwrites an account someone already chose, fills the method code only if it is empty, and is safe to run twice. Backed by `GET /api/admin/shopify/settlement-account` and `POST /api/admin/shopify/settlement-account/assign` (ADMIN; the assignment is audited as a settings change).
- **Effect on reports.** Settlement Center KPIs ("OMS booked" by account) now show Shopify prepaid money under the Shopify account card. Because Shopify orders skip payment verification, that amount appears as *unreviewed*, not *verified*. Shopify payout imports in the Settlement Center can match these payments, because the payout batch's destination account now equals the payment's account. No ledger entries change; the payment's account is not used by any voucher posting.
- **Code.** `ShopifySettlementService` (new), `ShopifyOrderImportService.shopifyPayment`, `PaymentMethodService.linkedTarget`/`findLinkedAccount` (the existing account rule, extracted so order entry and the importer share it), `OrderPaymentRepository.shopifyPaymentTotals`/`assignShopifyPaymentsToAccount`, `PaymentMethodRepository.findFirstByLinkedAccountType…`. `ShopifyOrderImportService` gained a ninth, nullable constructor argument.

### Pin an announcement to the top of the dashboard (V109, deployed 2026-11-02)

Active announcements already appear as a thin banner on every page, but staff dismiss it once and forget it. An admin can now **pin** an announcement so it also shows as a large card at the top of everyone's home screen.

- **Posting.** Announcements → compose form has a new checkbox **"Show at the top of everyone's dashboard"** (off by default). For an announcement that already exists, the row menu has **Pin to dashboard / Remove from dashboard**, and pinned rows show a "Pinned to dashboard" badge. Several announcements can be pinned at once; they are listed newest first.
- **What staff see.** A card with the severity colour, an "Announcement" label, the message (line breaks kept), who posted it and the date. It **cannot be dismissed**, so it stays until the admin removes the pin, hides the announcement (Hide) or deletes it. A hidden (inactive) announcement is not shown even if pinned.
- **Where.** On the user's own home screen, which is `/dashboard` for Admin, Accountant, Salesperson, Team Lead and Packing, `/payments` for the Payment Verifier and `/ca/gst` for the CA (the dashboard redirects those two away). On those screens a pinned announcement is not repeated in the thin banner; on every other page it still appears in the thin banner as before (dismissible).
- **Timing.** The announcement list is read when the app loads, so a user who already has the app open sees a new pin after a page refresh or next sign-in.
- **Data and API.** V109 adds `staff_announcements.show_on_dashboard BOOLEAN NOT NULL DEFAULT FALSE`; existing announcements stay unpinned. `POST /api/admin/announcements` accepts an optional `showOnDashboard`; new ADMIN endpoint `POST /api/admin/announcements/{id}/dashboard?value=true|false`; `GET /api/announcements` (all staff) now includes `showOnDashboard`. Pinning and unpinning are audited as announcement updates.
- **Code.** `Announcement.showOnDashboard`, `AnnouncementService.create/setShowOnDashboard`, `AdminAnnouncementController`, frontend `announcements/` page and the new `PinnedAnnouncementsComponent` rendered by the shell (`admin-shell.component`: `pinnedAnnouncements`, `visibleAnnouncements`).

### Period selectors: Reports default to this month; Leaderboard and Salespeople get real periods (no migration, deployed 2026-11-02)

Three complaints, one root cause each, plus a sweep for the same problems elsewhere.

- **Reports** opened on "Last 30 days". It now opens on **This Month** (the month so far, India time). The preset row gained **Yesterday** and **Last Month** (Today, Yesterday, Last 7 Days, Last 30 Days, This Month, Last Month, All Time, Custom). Picking **Custom** now refreshes as soon as both dates form a valid range (the Generate button still works), a start date after the end date is refused with a message, and a slow answer for an earlier choice can no longer overwrite a newer one.
- **Leaderboard** was hard-wired to the current month in the SQL. `GET /api/my-day/leaderboard` now takes `period` (TODAY, YESTERDAY, LAST_7_DAYS, WEEK, MONTH default, LAST_MONTH, OVERALL, CUSTOM) and, for CUSTOM, `from` and `to` (both days included). The page has a period bar with Today / Yesterday / Last 7 days / This month / Last month / Overall / Custom; badges and the empty state name the period. The response also carries `period`, `periodLabel`, `from`, `to`. The order streak is not tied to the period: it always counts the caller's whole history. Admins' row click opens Orders for the same days (nothing for Overall).
- **Salespeople** (`/salespeople`): the dropdown beside the XLSX/PDF buttons was only an **export** period, and the drawer's tabs filtered a 60-day list in the browser, so choosing Yesterday or Last 7 days changed almost nothing and there was no Custom. Now:
  - a **period bar above the cards** re-fetches `GET /api/admin/salespeople/performance?period=&from=&to=`; every card's Orders and Revenue, the sort order ("Revenue / Orders (selected period)") and the team export follow it. Delivery success stays "every order that has concluded". The card's "View orders" opens Orders for the same days.
  - the **drawer** has its own bar (starting on the directory's choice) that re-fetches `GET /api/admin/salespeople/{id}/performance?period=&from=&to=`. The server returns a `period` block: orders, sales, average order, delivered/failed (of orders placed in the period), a per-day series (quiet days included up to 92 days, active days only beyond that) and the latest 25 orders. The month/lifetime tiles are kept under a "Snapshot" heading and the lead block is labelled "all time".
  - exports (`/performance/export`, `/{id}/performance/export`) accept `from`/`to`, so Custom ranges can be downloaded; the file name carries the dates.
- **One period definition on the server.** `PerformancePeriod` gained LAST_7_DAYS, LAST_MONTH and CUSTOM, plus `resolve(today, from, to)` (a custom range needs both days and `from <= to`, otherwise HTTP 400) and `parse()` (unknown value: 400 `UNKNOWN_PERFORMANCE_PERIOD`). The leaderboard, the Salespeople list/detail and both exports all use it, in Asia/Kolkata. New queries: `MyDayQueryRepository.revenueByCreatorBetween` (replaces the open-ended `...Since`) and `OrderRepository.salespersonPeriodStats`.
- **Shared frontend pieces.** `shared/period-picker.component.ts` (`<admin-period-picker>`) and `shared/period-selection.ts` (types, `periodQuery`, `periodDates`, `customRangeProblem`). A named period is applied immediately; Custom shows two date boxes pre-filled with the month so far and applies when valid, so there is no Apply button to forget.
- **Same problems elsewhere, fixed.** *Dashboard → Orders by delivery partner*: only had This month / Last 30 days / All time, computed the dates in the browser's timezone, and had no Custom; it now uses the shared picker (default This month, India-time dates). *Dashboard channel overview*: default changed from Last 30 days to This month (all other presets and Custom unchanged). *Team Performance*: added Yesterday and Last month.
- **Left as they are on purpose.** *Analytics* keeps its rolling Last 30 days default (rolling windows suit trend comparisons, and its previous-period comparison is awkward on the 1st of a month). The accounting screens (P&L, Day Book, Trial Balance, Cash Flow, GST dashboards) still build their default month in the browser's timezone; this is only wrong for a device outside India time near midnight and was not changed. "This Week" (Monday start) was dropped from the Salespeople UI to match the requested list, but the server still accepts `WEEK`.

### No emails to customers; Team-wise sales gets periods and export (V110, implemented locally, not deployed — 2026-11-02)

Two requests, built together and **not deployed yet**. Deploying applies migration **V110**.

- **Customer emails are off.** `app_settings.customer_emails_enabled` (V110, default `FALSE`) is the switch. While it is off, `MailNotificationPublisher` queues nothing for customers, and `EmailOutboxDrainer` marks any customer email still waiting in the outbox as `SKIPPED` (new terminal outbox status, never retried) instead of sending it. This covers the three customer emails (order approved, dispatched, delivered), including Shopify customers. Not affected: the daily and weekly report to the admins (`ReportRecipients`), the temporary-password email to the admin who resets a user, and the admin-only `POST /api/admin/mail/test`. An admin can turn customer emails on later under **Settings → Automation → Emails to customers** (asks for confirmation when turning on; every change is written to the Audit page). API: `GET`/`PUT /api/admin/settings/customer-emails` with `{ "enabled": true|false }`. `MAIL_MODE=SMTP` stays as it is, so admin emails keep working.
- **Team-wise sales (`/teams-overview`).** The page now has the shared period picker (Today, Yesterday, Last 7 days, This month, Last month, Overall, Custom) and **Excel / PDF download**. `GET /api/admin/dashboard/teams` takes `period`, `from`, `to` (the same `PerformancePeriod` the Leaderboard and Salespeople use; default This month, so the dashboard widget is unchanged). Orders, revenue and average order value follow the period; delivery success, money still to collect, the lead pipeline and leads to call stay "as of now" and the page says so. The member table inside a team panel follows the period too, and the panel has its own period picker and a per-team download. `GET /api/admin/dashboard/teams/export?period=&from=&to=&team=all|unassigned|<teamLeadId>&format=xlsx|pdf` builds three tables (Teams, Salespeople, Leads to call) with `TeamsOverviewExportService`, named like `shifa-team-wise-sales_2026-11-01_to_2026-11-02.xlsx`, and writes a `TEAMS_OVERVIEW_EXPORTED` audit entry. Response field changes: `ordersThisMonth`/`revenueThisMonth` on a team row are now `ordersInPeriod`/`revenueInPeriod`, plus `averageOrderValue`; the response gained `period`, `periodLabel`, `from`, `to`. The query `orderTotalsByCreatorSince` became `orderTotalsByCreatorBetween`.
- **Salesperson drawer opened from a team (`team/team-member-detail.component`)**: for an ADMIN, the Overview tab now starts with a "Sales in a period" block (the same picker, four figures for the chosen period, and Excel / PDF download of that person's report). It calls the existing admin endpoints `GET /api/admin/salespeople/{id}/performance?period=` and `.../performance/export`. A team lead who opens the same drawer from Team Performance keeps the fixed buckets (Today, Last 7 days, This month, Last month) because those admin endpoints are ADMIN-only.
- **Salespeople (`/salespeople`)** already has the period bar (all seven options, directory and drawer) and the XLSX/PDF buttons since the 2 Nov release (`main-JSOK3YBQ.js`); nothing changed there. A browser still showing the old bundle needs a hard refresh (Ctrl+Shift+R).

### Leaderboard UI/UX refresh (implemented locally, not deployed — 2026-11-02)

The `/leaderboard` page was redesigned without changing its API or access rules. It keeps the shared IST period picker, stale-response protection, salesperson self-ranking/streak, and ADMIN-only order drill-down. The page now has a clearer period card with refresh state, a green "Your standing" hero, rank/revenue/streak metrics, a differentiated top-three podium, richer mobile-friendly ranking rows with initials and revenue comparison bars, accessible Space/Enter row actions, explicit unranked state, and a methodology note. Revenue uses the shared INR formatters. No backend or migration change; no production deployment yet.

### Complete Leaderboard ranking and export (implemented locally, not deployed — 2026-11-02)

The Leaderboard now returns every salesperson, including zero-sales rows at the bottom, instead of limiting the response to the top 10. Ranking is deterministic by revenue, orders, name and id. The UI still highlights the top three but shows the full list. Added ADMIN/SALESPERSON Excel and PDF downloads for the selected IST period, including Summary and complete Leaderboard tables. The endpoint is `GET /api/my-day/leaderboard/export?period=&from=&to=&format=xlsx|pdf`; downloads use descriptive `shifa-leaderboard_<range>` filenames and are audited as `LEADERBOARD_EXPORTED`. No migration; not deployed.

### Deployed to Prod (2026-11-03, V110)

Deployed on 2026-11-03 at about 00:00 IST with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). The change set is branch `develop` at commit `f78e7e6`: customer-email switch (V110, off by default), Team-wise sales periods and export, complete Leaderboard with Excel/PDF export, plus the earlier announcement pinning and period selectors.

- **Before:** Preflight reported 0 blockers (Flyway V109, all required secrets set, outside the 07:25 to 09:45 IST job window). Baseline: 3,033 orders (total 7,899,385.64, received 4,770,438.34), 5,499 line items, 3,077 payments, 30 users.
- **Build:** full `mvn clean package` (excluding `WhatsappTemplateEncodingIT`) = **1071 tests, 0 failures, 0 errors**; fat JAR 103.4 MB with migrations to V110; admin bundle `main-RKIHR75Q.js` (initial total 1.29 MB, only the known shell CSS budget warning).
- **Deploy:** `aws-apply.sh` guards passed (JAR V110, database V109, 1 migration to apply). Pre-deploy dump `~/shifa-backup-2026-11-02-182908.sql` (37 MB, also in `s3://shifa-db-backup/`); previous JAR kept at `~/shifa-oms.prev-2026-11-02-182908.jar`.
- **After (`prod-check.ps1 -Mode Verify`):** service active, `NRestarts=0`, `/actuator/health` 200, site 200, `/api/states` 401, Flyway validated 110 and applied 1 migration (now V110), "Started Application in 31.2 seconds", no ERROR lines, 0 blockers, 0 warnings. All four invariant lines (orders, line items, payments, users) are identical to the baseline.
- **Effect for users:** customer emails are now off (Settings, Automation, "Emails to customers" switch); admin reports and the temporary-password email still send because they go to admins. Staff need a hard refresh (Ctrl+Shift+R) to load the new bundle through the service worker.

### Morning brief: the admin's 8 AM email, rebuilt (DEPLOYED to Prod 2026-11-03 ~01:10 IST, no migration)

The email sent to the admins every morning (`DailyReportJob`, 08:00 India time, and `POST /api/admin/reports/daily-digest/run?date=`) was a flat list that also mixed today's figures into a report about yesterday. It is now a "morning brief" about the previous day. Recipients, schedule, the `REPORT_DIGEST_ENABLED` switch and the endpoint are unchanged; the weekly report keeps its older layout. No migration.

What it shows, top to bottom:
- **Headline**: total sales and orders for the day, average order value, and the change against the day before and the same weekday a week earlier. Three tiles: collected in banks, to collect on delivery, and the month so far.
- **Sales by source**: Portal, Shopify and Store (POS), with orders, sales, share, and cash still to be collected on delivery on those orders. Same split as the dashboard (`DashboardChannel`).
- **Collected by bank / QR account**: money recorded on orders that day, per receiving account (the Settlement Center's "OMS booked"), with payments awaiting verification and rejected ones called out. Cash and older payments with no account appear as "Cash / no account recorded".
- **Cash on delivery**: due on the day's orders, received that day (courier payouts and in-house collections), and everything still to collect across all dates (customers, courier, claims), with the part older than the courier deadline.
- **Top 3 salespeople** of the day, with any bonus they earned.
- **Daily sales incentive**: the slabs in force that day, how many salespeople earned a bonus, who, how much, and the month's total so far. If no program was active it says so; if nobody reached the first slab it names the closest.
- **More from the day**: new and returning customers, orders delivered, failed or returned, rejected or cancelled, the three best-selling products. A short "waiting for you" list (approvals, payments to verify, failed deliveries, stuck shipments).

How it is built: `MorningBriefService` gathers the figures (`MorningBriefQueryRepository` holds the JPQL; the top salespeople and the incentive come from the same tracker as the Daily Sales & Incentives page, so the numbers agree). `MorningBrief` is plain data, `MorningBriefRenderer` turns it into HTML and plain text (Indian digit grouping, 640px card that shrinks to a phone, long names escaped). A section that fails to load is shown as "could not be loaded today" and never stops the email. A manual run for another date says "on Fri 31 Oct" instead of "yesterday". Both the schedule and "yesterday" are pinned to India time.

Choices to confirm with the client: "collected in which bank" is the money recorded on orders per account; cash that couriers pay out is not tied to any bank account in the data, so it is shown as one total. Top salespeople and the incentive count the SALESPERSON role only (the same roster as the incentive tracker), and Shopify orders, which have no salesperson, appear in the source split but not in the ranking.

Validation of the morning brief: full backend suite `mvn clean package` = **1071 tests, 0 failures** (2026-11-03, after the change). A design preview of the email is in `docs/Morning-Brief-Email-Preview-2026-11-03.pdf`; it is built from the local copy of the data (not live figures) and uses the example incentive slabs (₹25,000 → ₹500, ₹35,000 → ₹750) because no program is saved yet.

**Deployed 2026-11-03 at about 01:10 IST** with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). Preflight: 0 blockers, database already at V110, so no migration ran. Pre-deploy dump `~/shifa-backup-2026-11-02-194008.sql` (37 MB, also in `s3://shifa-db-backup/`); previous JAR kept at `~/shifa-oms.prev-2026-11-02-194008.jar`. Verify: service active, `NRestarts=0`, health 200, site 200, `/api/states` 401, "Started Application in 29.32 seconds", no ERROR lines, 0 blockers and 0 warnings; orders (3,035), line items (5,501), payments (3,079) and users (30) identical to the baseline taken minutes before. The frontend bundle is unchanged (`main-RKIHR75Q.js`). The first real brief goes out at 08:00 IST for the previous day; `POST /api/admin/reports/daily-digest/run` (as an admin) sends one on demand. Until slabs are saved under Settings → Incentives the incentive section says no program was active.

### Admin report recipients + "Send now" (V111, implemented locally, not deployed — 2026-11-03)

**Why the 8 AM email missed some admins.** On 3 Nov the job sent to all 3 recipients it had (`sent to 3 of 3`, no errors). Prod has 5 active admin users and 2 of them (`admin` and `8109725353`) have no email on their profile, and the report only goes to admins that have one. So nothing failed; those two were never on the list.

**What was added** (Settings → new **Email** tab):
- **Admin report emails** list: every active admin user first (with a clear "No email on the profile" and an **Add email** shortcut), then the addresses added here, then any set on the server (`REPORT_DIGEST_TO`, read only). Each line shows whether it gets the report, with the reason when it does not.
- **Add another address** (name optional + email). It is saved in the new `report_recipients` table (**V111**) and used for **every later report** (the 8 AM brief and the weekly report) until paused or removed. Pause/resume and remove are on each added line. Admin users need no entry: they are read from the user table every time.
- **Send now** button: opens a dialog with a date (default yesterday), all admin users and added addresses ticked, **Select all / Clear**, individual tick boxes, and an **Add another address** form that saves the address and ticks it. It sends the same morning brief the 8 AM job sends, only to the ticked people, and shows how many were sent and which addresses failed and why.
- The existing **Emails to customers** switch moved from the Automation tab to this Email tab.

**Rules.** One plain valid address per entry (no `Name <addr>` form, no lists); duplicates are refused case-insensitively, including an address an admin already receives under their profile; "Send now" accepts only addresses that are on the list (it cannot be used to mail strangers), at most 50 at a time, for today or an earlier day. Changes and manual sends are audited (`REPORT_RECIPIENT_ADDED/UPDATED/REMOVED`, `REPORT_SENT_MANUALLY`).

**API (ADMIN only):** `GET /api/admin/report-recipients`, `POST /api/admin/report-recipients` `{email,name}`, `PUT /api/admin/report-recipients/{id}/active` `{active}`, `DELETE /api/admin/report-recipients/{id}`, `POST /api/admin/report-recipients/send` `{date,emails}`. Every change returns the refreshed list. The existing `POST /api/admin/reports/daily-digest/run` is unchanged and now also reaches the added addresses.

**Code:** `mail/ReportRecipient` (+ repository), `ReportRecipients` (now returns entries with their source and has `candidates()` for hand sends), `ReportRecipientService`, `ReportRecipientController`, `DailyReportService.sendMorningBriefTo`; frontend `settings/report-recipients-manager.component.ts` + `report-recipients.service.ts`. `deploy/prod-check.sh` expects V111.

**Validation:** a temporary test against the real local MySQL (V111 applied) covered listing, adding, every rejection rule, pause/resume, sending to chosen addresses, a simulated mail failure, refused strangers/future day/paused addresses, and removal (all passed; the test and its data were removed). Deploying applies migration V111.

**Deploy record (2026-11-03).** Built from the tested code: full backend suite 1071 tests, 0 failures; fat JAR 103.5 MB with migrations to V111; admin bundle `main-RBED6LZG.js` (contains the Send-now dialog). Preflight before the deploy: 0 blockers, database at V110 (one migration to apply), live JAR from the previous night's deploy, no restarts. The deploy was held until after 09:45 IST so it stayed outside the morning-job window (07:30 to 09:30 jobs). Baseline before: orders 3037, line items 5504, payments 3081, users 30.

### ADMIN payment correction after order approval (V112, implemented locally, not deployed — 2026-11-03)

Admins can now correct a portal order's upfront **amount received**, **payment method**, and **receiving bank/QR account** after the order was punched and approved. This is a separate payment-details action, not the general customer/items edit, and the API is ADMIN-only: `PUT /api/admin/orders/{id}/payment-details`.

- The correction validates the database-managed payment method, active receiving account, linked-account purpose, amount range, and optional UTR using the same payment-capture rules as New Order. Shopify-managed orders, delivered/settled/returned/cancelled/rejected orders, already-reconciled payments, and orders with recorded COD collection are refused so the correction cannot invalidate courier or settlement history.
- The order's derived `amount_received`, `remaining_amount`, `cod_amount`, `customer_outstanding`, and `payment_status` are recalculated together. The canonical payment snapshot is updated without exposing full account numbers. A positive corrected amount sends the order back to payment verification; a correction to zero clears the payment-verification state while retaining any existing proof evidence.
- Migration **V112** creates `payment_corrections`, an immutable before/after record containing masked account snapshots, payment method/UTR metadata, reason, admin actor, and timestamp. Every correction also writes the dedicated `ORDER_PAYMENT_CORRECTED` audit action. Amount deltas are coordinated with the original `PAYMENT` ledger outbox event: an unposted receipt uses the corrected amount, while an already-posted receipt gets a separate `PAYMENT_CORRECTION` delta journal so the original sales/receipt vouchers remain immutable.
- The Orders detail Payment tab has an ADMIN-only **Correct payment details** dialog with active payment methods, compatible receiving accounts, amount, UTR, and mandatory reason. The dialog explains that payment verification is reset and the order lifecycle is unchanged.
- This release is local only. Production remains at V110 until the V111/V112 release is explicitly reviewed and deployed. Backend compile passed and the admin production build completed with the existing shell CSS budget warning; the full backend suite and a real-MySQL V112 boot gate remain before release.

### ADMIN correction of the punched order date (V113, implemented locally, not deployed — 2026-11-03)

Admins can correct the calendar date on which a portal order was punched when, for example, the physical order was taken on 02 Nov but entered into OMS on 03 Nov. The endpoint is separate from normal order editing and payment correction: `PUT /api/admin/orders/{id}/created-date` with `{correctedDate: "yyyy-MM-dd", reason}`.

- The correction preserves the original IST time-of-day and writes an immutable before/after row in `order_created_at_corrections` (V113), plus the dedicated `ORDER_CREATED_AT_CORRECTED` audit action with the old/new IST timestamps, order code, admin actor, reason, and audit timestamp.
- It is intentionally allowed only for `PENDING_ADMIN_APPROVAL` or `APPROVED` orders and rejects Shopify orders, future dates, no-op dates, dates before 01 Jan 2020, same-day customer/product duplicate collisions, generated invoices, shipments/courier records, receivables, settlement allocations, posted or queued ledger entries, and periods whose GSTR-1/GSTR-3B filing is already `FILED`. The backend lock is authoritative; the UI gate is only a convenience.
- This is a high-impact correction because `created_at` drives Orders sorting, duplicate-day checks, GST/report periods, dashboard and incentive dates, invoice display, and ledger voucher dates. Once downstream artifacts exist, the admin must use an accounting-aware correction process rather than moving `created_at` silently.
- Orders → detail → Details tab now has an ADMIN-only **Correct punched date** dialog. It uses an IST date input, requires a reason, explains the reporting/GST impact, and refreshes the drawer/list after success.
- Follow-up local enhancement: corrected orders now carry `createdAtCorrected` on detail/list responses. The Orders list shows a calendar-edit icon and the detail drawer shows a **Date corrected** badge with an Audit-log hint, so staff can match the order to the bank receipt and `ORDER_CREATED_AT_CORRECTED` audit entry. This UI/API marker is now deployed in production.
- V113 date correction and the visible marker are deployed in production; the current production baseline is V114. The marker deployment used the normal backup/health-gated production flow and did not apply a migration.

**Edit-page shortcut:** the ADMIN edit page at `/orders/:id/edit` now shows **Correct punched date** when the order is eligible. It routes to `/orders?q=<orderCode>&open=1`, and the Orders page opens the canonical detail drawer automatically so the same audited correction dialog is used instead of duplicating the form.

### Deployed to Prod (2026-11-03, V113)

The approved current worktree was deployed to production with `deploy\deploy-both.ps1 -ProdOnly` after the read-only preflight and baseline checks. Production applied **V112** and **V113** in one guarded restart.

- Preflight: **0 blockers, 2 non-blocking warnings**. The warnings were the preflight's stale V82-era live-JAR message and the known live Nginx webhook body-cap difference; neither blocked this release.
- Build artifacts: runnable fat JAR **108,497,168 bytes**, packaged migrations through V113; admin bundle `main-6RXGKBNN.js`. The build completed with only the existing shell CSS budget warning.
- Safety: `aws-apply.sh` verified the fat JAR, migration ordering, required secrets, Flyway failure rows, and created `/home/ubuntu/shifa-backup-2026-11-03-070948.sql`, also uploaded to `s3://shifa-db-backup/`.
- Live verification: service active, `NRestarts=0`, `/actuator/health` 200, HTTPS site 200, unauthenticated `/api/states` 401, Flyway **V113**, and application startup completed in 32.65 seconds with no startup failure markers or ERROR lines.
- The pre-deploy and post-deploy invariant fingerprint matched exactly: 3,057 orders, total amount ₹79,55,664.60, amount received ₹47,99,237.32, 5,542 line items, and 3,101 payments. Normal courier/settlement movement figures were also recorded separately.
- Users should hard-refresh or clear the Angular service-worker cache before testing the new payment/date correction screens.

### Deployed to Prod (2026-11-14) — corrected punched-date bank-matching marker

The corrected-date response marker and Orders UI indicator were deployed to AWS EC2 with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` after the read-only preflight and baseline checks. Production remained on schema V114; no migration was applied.

- Fresh fat JAR: **108,498,971 bytes**; admin bundle: `main-7M4WEMHR.js`.
- Backup: `/home/ubuntu/shifa-backup-2026-11-14-075019.sql`, uploaded to `s3://shifa-db-backup/shifa-backup-2026-11-14-075019.sql`.
- Live verification: service active, `NRestarts=0`, health 200, public site 200, unauthenticated `/api/states` 401, Flyway V114, and application startup completed in 31.405 seconds with no startup failure markers or ERROR lines.
- The served bundle is `main-7M4WEMHR.js`. Before/after invariants matched: 3,940 orders, total amount ₹1,03,50,012.06, amount received ₹63,08,421.54, 7,179 line items, 4,032 payments, and 30 active users.
- Demo was not touched. Users should hard-refresh or clear the Angular service-worker cache before testing the icon and **Date corrected** badge.


The first V113 deployment exposed a persistence regression: making `orders.created_at` JPA-updatable caused normal POS/store-order updates to write the not-yet-populated entity field as `NULL` during the same transaction, producing `Column 'created_at' cannot be null`. Fixed by restoring `created_at` to `insertable=false, updatable=false` for normal entity updates. The ADMIN punched-date correction now uses a locked native repository update followed by an entity refresh, so POS creation and ordinary order updates retain the database default while the correction path still works.

- Rebuilt the fat JAR (**108,529,310 bytes**) and redeployed with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly`.
- No new migration was applied; production remains V113. Backup: `~/shifa-backup-2026-11-03-100006.sql`, uploaded to S3.
- Verified: service active, `NRestarts=0`, health 200, site 200, API 401, V113 unchanged, served bundle `main-6RXGKBNN.js`, and invariant counts/amounts unchanged (3,057 orders, ₹79,55,664.60 total, ₹47,99,237.32 received, 5,542 line items, 3,101 payments). Courier/settlement movement changed normally during the verification window.

### Deployed to Prod (2026-11-13, V114)

The confirmation WhatsApp template tracking-link update was deployed to AWS EC2 with `deploy\\deploy-both.ps1 -SkipBuild -ProdOnly` after SSH access was restored.

- Preflight passed with 0 blockers. The two non-blocking warnings were the stale V82-era live-JAR check and the existing live Nginx webhook body-cap difference.
- The deployment backup was `/home/ubuntu/shifa-backup-2026-11-13-115028.sql` and was uploaded to `s3://shifa-db-backup/shifa-backup-2026-11-13-115028.sql`.
- Flyway applied V114 successfully. The service started cleanly in 32.157 seconds, remains active with `NRestarts=0`, and `/actuator/health` returns 200.
- The public site returns 200, unauthenticated `/api/states` returns 401, and the served admin bundle is `main-UJ7ONS4P.js`.
- Post-deploy verification reported 0 blockers and 0 warnings. The invariant fingerprint was unchanged: 3,859 orders, total amount ₹1,00,50,204.86, amount received ₹61,39,651.08, 7,053 line items, 3,950 payments.

### Initial salesperson payment-account policy draft (V115, historical local draft — 2026-11-03)

### Salesperson payment-account and manual-approval policy (V115/V116, deployed 2026-11-17)

Salesperson/portal orders now have two mandatory controls before fulfilment:

- **Bank/QR account before punch:** SALESPERSON and TEAM_LEAD portal orders cannot use Cash. The Cash option is hidden and every available method requires an active receiving account, including ADMIN orders placed on behalf of a salesperson. Lead conversion uses the same restriction. UTR remains optional.
- **POS payment recording:** POS shows Cash only, defaults to Cash, sends the selected method, and persists `payment_method=CASH` with no bank-account metadata. POS is the only non-admin order-entry flow where Cash is available.
- **ADMIN portal entry:** ADMIN can see and use Cash in a normal non-POS order. This is intentionally allowed because the admin can record an exceptional cash sale while salesperson order entry remains bank/QR controlled.
- **Payment verification does not approve the order:** a prepaid or partially-paid portal order starts with payment verification `PENDING`. After the Payment Verifier marks it `VERIFIED`, the order remains `PENDING_ADMIN_APPROVAL`; ADMIN/ACCOUNTANT must perform the separate approval action. The former V73 portal auto-approval setting is disabled and its Settings card now explains the mandatory manual-approval policy.

V115 normalized legacy payment methods to require accounts. V116 restores Cash as the POS/admin-only no-account exception without editing V115 and clears any linked account type from Cash. Shopify webhook imports remain separate because Shopify owns checkout payment. These changes were deployed with V117 on 2026-11-17; production remains configured for normal QuikShipX fulfilment.

### Settlement Center “No receiving account recorded” bucket (deployed 2026-11-17)

The Settlement Center card formerly labelled **Unassigned / legacy** is now labelled **No receiving account recorded**. It is not a bank account and it is not limited to old orders. The backend groups active-order payment rows where `payments.bank_account_id IS NULL`, using the selected `payments.captured_at` period.

The bucket can include:

- intentional Cash payments, including the new `CASH` method;
- older payment rows created before receiving-account metadata existed;
- Shopify prepaid payments imported before a Shopify settlement account was configured or assigned; and
- any exceptional imported/manual payment row whose account metadata is missing.

Pure pay-on-delivery orders normally do not appear because they have no upfront `payments` row. The card’s verification totals use the current order payment-verification status, while bank-statement totals remain separate and require a destination account. The Settlement Center card now explains this meaning below the account name. The screenshot amount must therefore be read as a combined “no receiving account recorded” total, not as one bank balance. This clarification shipped with the V115–V117 release.

### Settlement Center order counts and drill-down (deployed 2026-11-17)

Each Settlement Center payment category now returns a distinct category and the number of unique orders represented by positive upfront payments. Cards show an **Orders** count; clicking the count opens `/orders` with a server-side payment-capture filter for the same category and selected date window. Categories are `CASH`, `NO_RECEIVING_ACCOUNT`, and `NAMED_ACCOUNT`; named-account drill-downs also carry the account id. The Orders query uses `payments.captured_at`, `payment_method`, `bank_account_id`, and the existing server-side role scope, so it does not incorrectly reuse the ordinary order-created date filter or accept a client-supplied order-id list. This drill-down shipped with the V115–V117 release.

### QuikShipX disabled for local development (implemented and deployed 2026-11-17; local profile only)

The local profile now explicitly sets `QUIKSHIPX_ENABLED=false` / `app.quikshipx.enabled=false` and `QUIKSHIPX_MODE=MOCK`. Local portal orders with a default/requested `QUIKSHIPX` delivery method are resolved to the existing `IN_HOUSE` path. Shopify imports do the same when QuikShipX is disabled. Admin approval rejects an explicit local QuikShipX override instead of placing it.

The generic courier assignment path also checks the QuikShipX master switch before calling the client, so stale local courier-assignment events cannot generate deterministic mock AWBs. Packing handover/dispatch do not enqueue courier assignment while disabled, and live tracking returns a disabled message without making a network call. This code is deployed, but the disablement applies only when the local profile is active; production remains enabled by its server environment.

### Accounting-aware punched-date correction (V117, deployed 2026-11-17)

ADMIN punched-date correction now coordinates existing posted `ORDER` and `PAYMENT` vouchers instead of rejecting every accounting entry. Posted vouchers remain immutable: the workflow reverses the original voucher using its original date, reposts the exact persisted voucher lines on the corrected date, stores the original/reversal/replacement voucher ids in `order_created_at_ledger_corrections`, and then updates the order date and audit record atomically. `ORDER_DELIVERY`, `PAYMENT_CORRECTION`, `RETURN_REFUND`, invoices, shipments, receivables, settlement allocations, and filed GST periods remain blockers because they have independent business dates or cannot be safely moved automatically. Both old and corrected financial years must remain open through normal voucher posting checks. V117 adds the durable correction-link table and is deployed in production.

### Deployed to Prod (2026-11-17, V115–V117) — payment policy, Settlement Center drill-down, local QuikShipX safety, and accounting-aware date correction

The complete pending release was deployed to AWS EC2 `ubuntu@15.252.230.73` with `deploy\deploy-both.ps1 -SkipBuild -ProdOnly`; demo was not touched.

- Preflight passed with **0 blockers** and the two known non-blocking warnings: the stale V82-era live-JAR check and the live Nginx webhook body-cap difference. Production secrets were present, and the server environment retained `QUIKSHIPX_ENABLED=true`, `QUIKSHIPX_MODE=HTTP`, and `QUIKSHIPX_SECRET_MODE=LIVE`.
- The fat JAR was **108,514,295 bytes** with migrations through V117. The admin bundle is `main-CHPEKFUL.js`. The backend suite passed **1071 tests, 0 failures**; local QuikShipX safety tests passed **80/80**, accounting/date-correction tests **90/90**, and Settlement/order drill-down tests **47/47**. The frontend build completed with only the existing shell CSS budget warning.
- The guarded deploy wrote `/home/ubuntu/shifa-backup-2026-11-17-082526.sql` (54 MB) and uploaded it to `s3://shifa-db-backup/shifa-backup-2026-11-17-082526.sql`. The previous JAR was retained at `/home/ubuntu/shifa-oms.prev-2026-11-17-082526.jar`.
- Flyway applied **V115, V116, and V117**. The service is active with `NRestarts=0`, `/actuator/health` returns 200, the public site returns 200, unauthenticated `/api/states` returns 401, and the application started in **32.528 seconds** with no startup failure markers or post-boot ERROR lines.
- Post-deploy verification reported **0 blockers and 0 warnings**. The served bundle is `main-CHPEKFUL.js`. The invariant fingerprint matched the baseline exactly: **4,249 orders**, total amount **₹1,11,30,790.41**, amount received **₹68,28,808.00**, **7,729 line items** (quantity 10,206; line total **₹1,12,99,204.80**), **4,344 payments** (amount received **₹69,92,070.00**), and **30 active users**. Delivery and settlement movement counters changed only in the expected operational window.
- Production continues to use the normal QuikShipX approval/fulfilment path. The QuikShipX disablement is limited to `application-local.yml`, so local development does not place external orders or generate AWBs while production remains live.
- Users should hard-refresh or clear the Angular service-worker cache before testing the new payment policy, Settlement Center drill-down, and punched-date correction behavior.

### Payment-verification queue auto-refresh (deployed 2026-11-17)

Payment verification now emits a transactional `PAYMENT_VERIFICATION_CHANGED` SSE event after the decision commits. The Approval Queue refreshes automatically when the payment gate changes, unless an admin is actively reviewing a drawer; in that case it keeps the manual refresh nudge so the review is not interrupted. The Payment Queue reloads automatically when verification happens from the Approval Queue, another tab, or another user session. Verification still changes only `payment_verification_status`; it does not approve the order or remove it from the Approval Queue. Backend compile and the focused `OutboxSseRelayTest` + `PaymentVerificationServiceTest` run passed (9 tests); the admin build completed with the existing shell CSS budget warning and emitted `main-HEGEUBZQ.js`. This fix is local only until separately reviewed and deployed.

### Every order except Shopify now goes through payment verification — including POS (deployed 2026-11-17)

**Problem.** POS (counter) orders never entered payment verification. `createStoreOrder` deliberately did not mark the payment `PENDING` and then fast-forwarded the order straight to delivered and closed, so a cash payment could be recorded and settled with nobody checking it.

**Rule now.** Shopify is the **only** source that skips verification. Salesperson/portal and POS (`STORE`) orders always start with `payment_verification_status = PENDING`.

**POS flow (hold, verify, release).**
1. `POST /api/orders/store` creates the order, marks the payment `PENDING` and **stops**. The order stays `PENDING_ADMIN_APPROVAL`; it is not approved, packed, delivered or posted to the ledger yet. Creation also emits a `PAYMENT_VERIFICATION_CHANGED` event so the verifier's queue updates by itself.
2. The Payment Verifier verifies it in the normal Payment Queue (screenshot is already required whenever money is received).
3. `PaymentVerificationService.verify` then calls the new `OrderService.finalizeStoreOrderAfterPaymentVerification` **in the same transaction**. That runs the existing counter-sale lifecycle (approve, label, pack, hand over, deliver) and settles it: fully paid goes to `CLOSED`, partially paid goes to `COD_COLLECTED` with the balance tracked as a COD receivable. Release is fail-fast: if any step fails, the verification rolls back too, so an order can never be marked verified yet stay stuck.
4. Rejecting the payment moves the held POS order to `PAYMENT_REJECTED` like any other order (the salesperson can fix and resubmit).

**Approval Queue vs POS.** Held POS orders are *not* admin-approval items. They are excluded from the Approval Queue list and from every approval count (owner snapshot, admin role dashboard, Exception Center, channel dashboard), so the badges equal the list. `AdminOrderService.approve` and bulk approve/preview refuse a POS order with "POS orders are released by Payment Verification".

**Ledger.** A fully paid POS sale posts only the sales voucher (it already debits Cash), so verification does **not** add a second receipt that would double-count the cash. A partially paid POS sale also posts the receipt for the upfront amount, which was previously never posted (the debtor balance for the upfront part was left open).

**Defensive.** The Payment Queue and verify/reject refuse `SHOPIFY` orders even if a stale `PENDING` ever appears on one.

**Files.** `OrderService` (create/finalize, new `publishPaymentAwaitingVerification`), `PaymentVerificationService` (new `OrderService` dependency, source guards, source-aware ledger post), `AdminOrderService`, `BulkOrderService`, `OwnerSnapshotService`, `RoleDashboardService`, `AdminExceptionService`, `ChannelDashboardService`, `OrderRepository.countByOrderStatusAndSource`; POS toast wording in `new-order.component.ts`. No migration (V117 stays highest). Existing `OrderServiceStoreTest` cases were updated to hold, verify and release. This is local only; not deployed.

**Validation (POS payment-verification gate, local).** Full backend `clean test` = **1071 tests, 0 failures** (excluding `WhatsappTemplateEncodingIT`, which needs a live MySQL), including the full-context load test and the endpoint role guard tests. A temporary end-to-end check (deleted afterwards, since permanent tests were not requested) confirmed: a fully paid and a partially paid POS order are held at `PENDING_ADMIN_APPROVAL` with verification `PENDING` and nothing posted to the ledger; verifying releases them to `CLOSED` / `COD_COLLECTED`; ledger events are exactly ORDER for a fully paid sale (no second cash receipt) and ORDER + PAYMENT + ORDER_DELIVERY for a partial one; held POS orders are absent from the Approval Queue and `approve` refuses them; Shopify orders are filtered from the Payment Queue and refused by verify/reject. Admin build completed with only the existing shell CSS budget warning (main bundle `main-ZLUYRXAN.js`). Not run against a real MySQL database or in a browser.

**Deployed to Prod (2026-11-17 ~16:11 IST, no migration).** Shipped together with the queue auto-refresh above via `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). Preflight: 0 blockers, 2 known warnings. Fat JAR 108,516,481 bytes, proven to contain the change before upload; migrations to V117, database already V117 so nothing was applied. Backup `/home/ubuntu/shifa-backup-2026-11-17-104036.sql` (54 MB, also in `s3://shifa-db-backup/`); previous JAR kept at `/home/ubuntu/shifa-oms.prev-2026-11-17-104036.jar`. Verify: service active, `NRestarts=0`, health 200, site 200, `/api/states` 401, Flyway V117, started in 30.633 s, no startup failures or ERROR lines, served bundle `main-ZLUYRXAN.js`, 0 blockers and 0 warnings. Order and payment fingerprints matched the pre-deploy baseline exactly: 4,269 orders (total 11,196,428.39; received 6,861,395.98), 7,771 line items, 4,365 payments (received 7,026,857.98), 30 active users.

**Notes for this release.** Orders already created as POS before this change are unaffected (they are already `CLOSED`/`COD_COLLECTED` with no verification state). Deploying changes counter behaviour: from then on a POS sale is not completed until a Payment Verifier acts on it, so a verifier must be available while the shop is open. Hard-refresh the browser after deploying so the Angular service worker serves the new bundle.

### POS now offers every payment method (supersedes "POS shows Cash only" above) — deployed 2026-11-17

The earlier Cash policy limited POS to Cash. That was wrong for the shop: counter customers also pay by UPI/QR, bank transfer and Credit Card Link. **POS now lists every active payment method, exactly like a salesperson order, and starts on Cash.**

- **Cash** still needs no receiving account. Any **other method must name the receiving bank/QR account** (a linked method such as Credit Card Link picks its Shopify settlement account automatically). UTR stays optional and a payment screenshot is still required whenever money is received.
- **Cash rule for salespeople is unchanged:** a salesperson/team-lead portal order still cannot use Cash; POS and ADMIN entry can. POS is where salespeople are allowed to take Cash.
- **Backend:** removed the `POS orders support Cash only.` check in `OrderService.createStoreOrder`. Method and account validation is the shared `resolvePaymentCapture`, so POS and salesperson orders obey one set of rules. `requirePortalPaymentMethodAllowed` is deliberately not applied to POS.
- **Frontend:** `new-order.component.ts` `visiblePaymentMethods` returns all active methods for POS (and for ADMIN); salesperson/team-lead portal orders still hide Cash. The POS form starts on Cash but never overrides a method the cashier picked.
- **Verification flow is unchanged:** every POS order, whatever the method, is held until the Payment Verifier verifies it, then released. Non-cash POS payments now land under their named account in the Settlement Center instead of the "no receiving account" bucket.
- No migration (V117 stays highest). Validation: see below.
- **Validation (local):** clean backend build; 107 focused tests pass (`OrderServiceStoreTest`, `OrderServiceTest`, `PaymentVerificationServiceTest`, the full-context load test and the endpoint role guards). A temporary check (deleted afterwards, since permanent tests were not requested) confirmed that a salesperson's POS sale paid by UPI with an account is accepted and records the method and account on the payment; the same sale with no account is refused; and Cash still needs no account. Admin build completed with only the existing shell CSS budget warning (bundle `main-3UIRPFAQ.js`), and the built output was checked to contain the new rule and not the old Cash-only filter. Not tried in a browser or against a real database.
- **Deployed to Prod (2026-11-17 ~17:01 IST, no migration).** `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched). Preflight: 0 blockers, 2 known warnings. Fat JAR 108,516,444 bytes, proven before upload: the old "POS orders support Cash only" check is absent, the salesperson-portal Cash restriction is still present, and the earlier POS verification and refresh code is included. Database already at V117, nothing applied. Backup `/home/ubuntu/shifa-backup-2026-11-17-113011.sql` (54 MB, also in `s3://shifa-db-backup/`); previous JAR `/home/ubuntu/shifa-oms.prev-2026-11-17-113011.jar`. Verify: active, `NRestarts=0`, health 200, site 200, `/api/states` 401, Flyway V117, started in 32.522 s, no errors, bundle `main-3UIRPFAQ.js`, 0 blockers/0 warnings. Order and payment fingerprints matched the baseline exactly: 4,281 orders (total 11,258,187.39; received 6,914,594.98), 7,793 line items, 4,377 payments (received 7,080,056.98), 30 active users. Users need a hard refresh (Ctrl+Shift+R).

## CRM Lead: a view-only role for the whole CRM (implemented locally, not deployed, 2026-11-17)

A new staff role, **`CRM_LEAD`** (shown as "CRM Lead (view only)"), lets one person follow everything that happens in the CRM without being able to add or change anything. An admin creates the account on the **Users** page by choosing that role. It needs **no migration**: `users.role` is a `VARCHAR(20)` and `CRM_LEAD` is 8 characters.

**What the role can see (all read-only)**

| Area | Screens |
|---|---|
| CRM | **CRM cockpit** (home), Leads (every lead, with owner name, history and activity timeline), Due follow-ups, Tasks, Meetings, Customers (full Customer 360 including notes, tags and order history), Leaderboard (rows open that salesperson's orders), Team-wise Sales (team and per-person drill-down, Excel/PDF export) |
| Team | Team Performance (the whole sales force, like an admin) |
| Orders | Orders list and order detail, to follow what became of a lead |
| Everywhere | Ctrl+K search, notification bell, announcements, My Profile (view), change own password |

**The dashboard.** `/crm-dashboard` is the role's home page (login redirects there). It keeps the existing cockpit (follow-up health, lead pipeline, monthly targets, performance) and adds read-only panels: tasks and meetings counts, a **Needs attention** list (missed and due follow-ups with the owner's name), and, for a chosen period, win rate, **conversion by source**, **leads by salesperson** and **why leads were lost**. Each panel loads on its own, so one failing call does not blank the page. Admins see the same page.

**How read-only is enforced (two independent layers)**
1. **Explicit grants.** `CRM_LEAD` is named only on individual `GET` handlers, never on a class-level `@PreAuthorize` and never on a write. A method-level `@PreAuthorize` replaces the class one, so each such handler restates the class roles (for example `LeadController.READ_ACCESS`).
2. **`ReadOnlyRoleFilter`** (`auth`, added after `JwtAuthenticationFilter` in `SecurityConfig`). For a read-only role it refuses every request that is not `GET`/`HEAD`/`OPTIONS` with `403` and code `READ_ONLY_ROLE`, before a controller runs. Only self-service is allowed: `/api/auth/**`, `POST /api/me/password`, `POST /api/notifications/{id}/read` and `/read-all`, and push subscribe/unsubscribe. To make another role view-only, add it to `ReadOnlyRoleFilter.READ_ONLY_ROLES` and grant it on GET handlers only.

A read endpoint that also writes cannot be made safe by the filter, so these were deliberately **not** granted: order invoice (allocates an invoice number on first open), live QuikShipX tracking (stores the response), payment transactions and proofs, every export except the team-wise, leaderboard and per-team ones, analytics, reports, insights, the staff directory (it holds date of birth, address and ID-proof numbers), users, settings and the WhatsApp template read (the page falls back to the built-in text).

**Hidden controls.** Every Add / Edit / Convert / Mark lost / follow-up / assign / tag / note / reorder / complete / cancel / schedule control is hidden for this role (`canManage`, `canWrite`, `viewOnly`), the Orders bulk-action bar and row checkboxes are hidden, and My Profile shows "ask an administrator" instead of the change-request form. **Call and WhatsApp are removed too**: the Call button, the WhatsApp button and the Quick WhatsApp template row on Orders (list rows and detail drawer, including the handover phone link and the "share tracking link on WhatsApp" button), Customers (list rows, the drawer's phone link and its template row), the Call button on a lead, the Call/WhatsApp buttons on Due follow-ups, and the call-out buttons on Team-wise Sales. Phone numbers stay visible as plain text, not as links. This is a screen-level rule (`viewOnly` / `isViewOnly`); there is nothing to block on the server because those buttons only open the phone or WhatsApp. A small **View only** chip in the top bar explains why. The backend refuses the same actions regardless.

**Small backend additions (no migration).** `LeadSummaryResponse`, `LeadResponse`, `TaskResponse` and `MeetingResponse` gained a trailing `ownerName` (one batched lookup per list), so a role that sees everyone's records can tell whose they are. `TaskService` and `MeetingService` receive the user repository by optional setter injection, so their constructors and existing tests are unchanged. `AdminOrderController` lets the role narrow the list to one salesperson (`createdBy`) the same way an admin can, which powers the leaderboard drill-down.

**Deploying.** No migration and no new environment value. After a deploy, users need a hard refresh (Ctrl+Shift+R) so the service worker serves the new bundle. The Users page offers the new role as soon as the new bundle loads.

## POS Receptionist: collect the balance on store orders (implemented locally, not deployed, 2026-11-26)

A new staff role, **`POS_RECEPTIONIST`** ("POS Receptionist"), works the store counter. A salesperson rings up a POS (store-pickup) sale, possibly with only part of the amount paid. The receptionist then collects what is still due, in **Cash, UPI/QR, bank transfer or any other active payment method**, with the same receiving-account, UTR and screenshot rules as order entry. When the amount received equals the total, the sale completes (status **Closed**) and the customer takes the goods. An admin creates the account on the **Users** page. The role itself needs no migration (`users.role` is `VARCHAR(20)`, `POS_RECEPTIONIST` is 16 characters). **Migration V118** adds two nullable columns to `payments` (`collected_by_id`, `collected_by_name`) that say who took each counter payment.

**The flow**
1. A salesperson rings up the sale as before (upfront amount from ₹0 to the total). A POS order carries `source = STORE`, store pickup, and stays held at *Pending approval*. It is **not** an approval-queue item.
2. Any upfront money goes to the Payment Verifier as before. An order rung up with **₹0 paid is not sent to the verifier at all**, because there is nothing to verify.
3. An order with a balance due is **not released** when the verifier verifies. It waits for the receptionist and is shown as **Balance due at counter** on the Orders screens.
4. The receptionist opens **POS counter** (`/counter`), picks the order, enters the amount (default is the full balance), the method, the receiving account (every method except Cash), an optional UTR and the screenshot, and saves.
5. Each collection is its own `payments` row tagged with the receptionist. **Instalments are allowed**: the order stays open until the total is matched.
6. When the total is matched the order walks the existing POS release path to **Closed**. If the salesperson's upfront payment is still waiting for the verifier, the order waits for that check and completes when the verifier acts.

**Decisions made with the owner**
- **The receptionist's acceptance is the check for the balance they collect.** The salesperson rings up the sale and a different person takes the money. The Payment Verifier still checks the salesperson's upfront payment. When an order had nothing paid at ring-up, the receptionist's acceptance is recorded as its verification (verified by the receptionist, with a note).
- **A screenshot is required for every collection, Cash included**, the same rule as POS and salesperson entry today.
- The receptionist sees **only the counter**. No order entry, no other orders, no reports.

**Why a separate `/api/counter` API.** The order scope resolver treats an unknown role as *unscoped*, so granting this role the general order endpoints would have exposed every order. `CounterController` (`POS_RECEPTIONIST` + `ADMIN`) is the only door: `GET /queue`, `GET /orders/{id}` (a receptionist can open an order only while it is waiting at the counter; an admin can open any POS order), `POST /orders/{id}/collect`, `POST /payment-screenshots`, `GET /today`. A non-POS order is reported as not found. `GET /api/payment-methods` and `/api/payment-accounts` also list the role (lookup data only), as do `/api/me/profile`, the SSE stream and the notification bell.

**Money rules (all in `OrderService.collectCounterBalance`, one implementation)**
- Row-locked (`findByIdForUpdate`), so two people cannot collect the same balance twice.
- Refused when the order is not a held POS order, has no balance, the amount is not positive, or the amount is more than the balance due. A UTR already used on the same order and account is refused as well.
- Amounts are recalculated through the existing `PaymentCalculator`, so `amountReceived`, `remainingAmount`, `codAmount`, `customerOutstanding` and the payment status stay consistent.
- A failed release rolls the whole collection back, so money is never recorded against an order that did not complete.
- **Ledger.** Nothing is posted until the sale completes. Then the existing single sales voucher posts the whole sale as fully paid (Dr Cash). No separate receipt, no delivery receipt, no COD receivable. The old behaviour of booking an uncollected balance to Cash at release is gone.
- Once a balance has been collected at the counter, the general order edit, the salesperson's own edit, the resubmit and the admin's **Correct payment details** are refused (the order's money is made of several payments, and those paths assume one). A payment correction on a still-held POS order also no longer queues a ledger receipt, because nothing is posted yet.

**Changed behaviour to know about**
- A partly paid POS order no longer completes by itself after the verifier verifies it. It waits for the receptionist, so a POS sale with a balance stays open if nobody works the counter.
- POS orders already closed as *COD collected* under the old rule are unchanged (their cash was already booked) and do not enter the counter queue.
- The sales voucher is dated the order date. If the balance is collected on a later day, the cash is dated the order date too.

**Live refresh and day-end.** Ringing up a sale or collecting a balance publishes `COUNTER_QUEUE_CHANGED`, which `OutboxSseRelay` sends to connected receptionists and admins (a plain counter on the client, not a bell entry). The relay now fetches only the event types a connected user can receive, so an admin-only event is no longer marked sent when only a payment verifier or receptionist is online. The counter page shows **Collected today** with a per-method total (the cash drawer and bank tally); a receptionist sees their own, an admin sees everyone's.

**Frontend.** `Role.POS_RECEPTIONIST`; `counterGuard`; lazy route `/counter`; the role's home (`homePath`, dashboard redirect), bottom tabs (Counter, My Profile), tour step, Users page label and badge, no global search. New `counter/` feature (model, service, component).

**Validation.** The one existing test the change made wrong was rewritten: in `OrderServiceStoreTest` "a part-paid POS order closes as COD collected" is now "a part-paid POS order stays held, with no receivable and no ledger post". No other permanent tests were added (none were requested). The new behaviour was checked with temporary tests that were then removed: nine store-order cases (whole balance completes, instalments, ₹0 upfront accepted by the receptionist, upfront still with the verifier, more than the balance refused, screenshot required for Cash, settled order, non-POS order not found, edit refused after a collection), a role matrix over every role and every counter endpoint (and the receptionist refused on the general order endpoints), and a run on **real MySQL in a throwaway schema** through the real services and the real ledger drainer: all 118 migrations apply from an empty schema, the part-paid order is held with no receivable and no ledger post, an instalment leaves it open, matching the total moves it to Closed (status history ends `... DELIVERED, CLOSED`), the counter payments are tagged with the receptionist, exactly one `ORDER` ledger posting is queued and the drainer posts it, and no `PAYMENT` or `ORDER_DELIVERY` voucher exists. Say the word and these can be kept as permanent tests.

**Deploying.** This adds **migration V118** (nullable columns, additive). No new environment value. After a deploy, users need a hard refresh (Ctrl+Shift+R). A receptionist must be created on the Users page, and a **Cash** payment method must be active in Settings for cash collections. If the deploy checks keep an expected-migration constant, move it to 118.

## Reports: totals that reconcile, and every exclusion stated (implemented locally, not deployed, 2026-11-26)

**The complaint.** The numbers on the Reports screen did not match the exported files, and the "Total Revenue" card did not match the table under it. Nothing explained why.

**What was wrong (checked against the code and, for the figures, a real local database of 4,032 orders).**
1. **The headline card and the tables add up different things, and none said so.** "Total Revenue" is the sum of *order totals* (GST included, after discounts) for orders that count as sales. The **Product-wise**, **Salesperson × Product**, **Executive × Product** and **Top executives** reports add up *product line values* (price × quantity, before any order discount, shipping or rounding). On the local data the card read ₹1,04,74,318.73 while the Product report added up to ₹1,06,34,875.77.
2. **Orders that are left out were never mentioned.** Cancelled, rejected and payment-rejected orders are excluded from every sales figure. Deleted orders (41 locally) appear in no report. Orders with no salesperson (Shopify) are skipped by the top-executives ranking. A salesperson sees only their own orders. None of this was shown.
3. **Some lists did include those orders,** so their totals could never equal the card: the detailed **Salesperson** list, and the **Orders by status / lead source / salesperson** counts. The Orders-by-salesperson row mixed bases (count of all orders, sales of sale orders only).
4. **Excel could not be checked.** Every number was written as text, so Excel showed no Sum when a column was selected and sorted "9" after "10". Neither Excel nor PDF had a TOTAL row, and the PDF's summary band (order-total basis) sat above tables on other bases.
5. **"Delivered" was undercounted.** The Delivery Outcome and Salesperson Summary reports counted only the status `DELIVERED`, but a delivered order moves on to `COD_COLLECTED` or `CLOSED`. Locally that was 359 against about 3,195 actually delivered. RTO, redispatch, rejected and in-progress orders appeared nowhere in the Delivery Outcome table.
6. **The Expenses, Purchase Orders, Returns and Stock PDFs printed a "Total Sales 0 / Orders 0" band** above a table of real rows, because the module reports carry an all-zero summary.
7. Smaller: the Payments table's Outstanding column did not clamp negative balances the way its tile does.

**What changed.**
- **A TOTAL row on every report where a total means something.** `ReportTotals` adds it up from the table's own rows, so the screen, the Excel file and the PDF always carry the same total, and it covers every row, not only the page on screen. Averages, percentages, ranks and per-group distinct counts are left blank rather than given a wrong figure. Not given a total: the Executive tracker grid (it already ends with its own TOTAL row), the Top-3 rankings (a total of only the top three would mislead) and Delivery Outcome (it has its own "Total orders in period" row).
- **"How this report is calculated" notes, generated per report with the real counts and amounts** (`ReportNotes`): the period, what the headline card adds up, which orders are not counted ("Not counted as sales: 8 cancelled orders (₹19,580.00)"), how many deleted orders are left out, that a salesperson sees only their own orders, and, for the line-based reports, the tie-out to the card ("This report adds up product line values: ₹X. The card: ₹Y. The difference of ₹Z is order-level discounts and rounding, net of shipping"). Shown on screen above the table and written under the table in the Excel and PDF files. The headline card now carries a one-line caption saying what it adds up.
- **Excel** (`ExcelReportExporter.exportReport`, used only by the Reports download): numeric columns are real numbers with a number format; identifier columns (Mobile, AWB, Order, PO Number) stay text; the header stays in row 1 (still a clean table for filters and pivots); the TOTAL row follows the data; the notes follow after a blank row; the header row is frozen. The existing `export()` is unchanged, so the Orders list, Leaderboard, Incentives and other exports behave as before.
- **PDF**: the TOTAL row and the notes are drawn (the rupee sign is written as "Rs." because the PDF font has no ₹). The summary card is now labelled **Total Revenue**, matching the screen. The module reports no longer print the zero summary band.
- **Delivered** now means delivered, COD collected or closed (the same set the dashboard uses) in both the Delivery Outcome and Salesperson Summary reports. The Delivery Outcome table gained rows for Returned to Origin (RTO), Redispatch, Rejected before dispatch and Still in progress, plus "Total orders in period", so every order appears exactly once. **The Delivery Success Rate formula is unchanged** (Delivered ÷ (Delivered + customer rejected + delivery failed + cancelled)); RTO and redispatch are shown but not in that rate, and the note says so. The dashboard's own success rate treats RTO and redispatch as failures, so the two differ. Whether to align them is a business decision that has not been made.
- `ReportResponse` gained `totals` and `notes` (a 6-argument constructor is kept). `OrderRepository.deletedOrderTotalsBetween` counts deleted orders for the note.

**Not changed (by design).** The **Orders by status / lead source** counts still include cancelled and rejected orders (the report exists to show them); the note now says how many and how that relates to the Orders card. The **Salesperson (detailed orders)** list still shows every order, with the note and a TOTAL that says how much of it is not sales. Other modules' Excel exports still write numbers as text.

**Validation.** Existing tests the change made wrong were updated: the Delivery Success property's oracle (delivered = delivered, COD collected or closed) and the export-fidelity property now also round-trips the new Excel path. No other permanent tests were added (none requested). The behaviour was checked with a temporary test on an isolated in-memory database with hand-computed figures (6 sale orders totalling ₹1,185.00; a cancelled and a rejected order worth ₹700.00; a deleted order; a Shopify-style order with no salesperson; one order outside the period): every report type's TOTAL equals the sum of its rows; the card equals the Daily TOTAL; the Product total is ₹1,200.00 with the ₹15.00 difference explained; the detailed list totals ₹1,885.00 and says ₹700.00 of it is not sales; Delivery Outcome gives 3 delivered and 8 in total; Excel numbers are numeric and mobile numbers stay text; the PDF text contains the TOTAL row and the notes; a salesperson is told they see their own orders only. That test was then deleted.

The full backend suite (excluding the MySQL-only `WhatsappTemplateEncodingIT`) passed: **1,074 tests, 0 failures** with the temporary test still present, i.e. 1,071 permanent tests. One real failure was caught on the way and fixed: a cosmetic tweak to the Payments table's Outstanding formatting broke `FinanceReportTableBuilderTest`, so it was reverted. The admin production build is clean (`main-FESZXRFS.js`, only the known `admin-shell.component.css` budget warning). **Not verified:** the screens were not opened in a browser, nothing was run against production data, and the new `deletedOrderTotalsBetween` native query was proven on H2 only (it is plain SQL and mirrors the existing report query, but it has not been run on MySQL).

## In-house (Ishika Enterprise) deliveries: live tracker and an Orders filter (implemented locally, not deployed, 2026-11-26)

In-house orders are delivered, and their COD collected, by Shifa's own team, so no courier reports on them and no courier remits the money. They were counted inside the generic dashboard totals, but nothing showed them on their own: the only partner-aware figure was a period-based widget at the very bottom of the dashboard, its "COD to collect" fell to 0 as soon as an order was delivered, and its "In transit" / "Delivered" links opened the Orders list for **every** partner. The Orders list also had no way to show only in-house orders. On the local data that hid **109 in-house orders in "Handed to delivery" (₹95,988 COD, oldest placed 3 October)**, 5 in transit, and 4 collected-but-unsettled COD receivables (₹7,080). No migration (V118 is still the highest).

**Admin dashboard: new "In-house deliveries · Ishika Enterprise" card**, directly under "Today's activity". It is live and not tied to a period: it shows the open work whenever each order was placed.
- **COD to collect**: COD still to collect on in-house orders that have not been delivered (stages 1 to 4 below).
- **Collected, not settled**: COD the delivery team has already collected but the accountant has not settled, with the number of orders, the age of the oldest, and how many are past the 14-day limit (`app.reconciliation.cod-sla-days`, the same rule as the Unsettled COD backlog). Links to Reconciliation.
- **Orders on the way** and **Failed / refused** (red when above zero).
- Five stage rows with order count, COD and the age of the oldest order: **Being prepared** (Approved, Label generated, Packed), **Handed to delivery**, **Dispatched / in transit**, **Out for delivery**, and **Failed / refused** (Customer rejected, Delivery failed). Every figure links to the Orders list filtered to exactly those orders.

**Orders list: two new filters.** A **Delivery partner** dropdown (All, In-house (Ishika Enterprise), QuikShipX, POS / Store) in the filter panel, and an exact-status filter set by a dashboard link (a dismissible "Showing only: ..." chip). The exact-status filter is needed because the status tabs fold statuses into coarse groups, so "Handed to delivery" could not be isolated from the rest of Processing. Both are also applied to the Excel/CSV export, so a downloaded file holds exactly the rows on screen. An unknown partner or status is a 400, never a silently wider list.

**One rule for "which partner", used everywhere.** New `order/DeliveryPartner` is the single definition: `STORE_PICKUP` is POS, `QUIKSHIPX` is the courier, `source = STORE` is POS, everything else is in-house. `DeliveryPartnerService` (the "Orders by delivery partner" widget), the Orders filter (`OrderListSpecifications.deliveryPartner`) and the tracker (`InHouseQueryRepository`) all express that same rule, so a card's number equals the rows its link opens. A held POS order (`source = STORE` with the in-house method) is therefore POS and is not counted as in-house. Keep the three in step.

**The partner widget's links were fixed.** Its drill-down links now pass `deliveryPartner` and the period shown on the card, so "In-house, In transit, 7" opens those 7 orders (before, it opened all partners, all dates).

**Why in-house cash is found through the order, not the courier.** An in-house COD receivable has no courier, but a missing courier does not prove in-house: the remittance catch-up also leaves it empty for QuikShipX orders. The tracker therefore joins each unsettled COD receivable to its order and tests the order's delivery method. Settling a receivable leaves the order in COD collected, so that tile links to Reconciliation rather than to a status list.

**Backend.**
- `GET /api/admin/dashboard/in-house` (ADMIN only): `InHouseSummaryController`, `InHouseSummaryService` (one GROUP BY by status plus two receivable aggregates), `InHouseQueryRepository`, `InHouseSummaryResponse`.
- `GET /api/admin/orders` and `/api/admin/orders/export` accept `deliveryPartner` (`IN_HOUSE`, `QUIKSHIPX`, `POS`) and `statuses` (comma-separated order statuses). `OrderFulfilmentFilter` carries both; `AdminOrderService.listOrders` and `OrderExportService.export` have new overloads and the old ones delegate.
- `ReportDownloadNamingTest`'s stub now overrides the new `listOrders` overload, because the export calls it.

**Frontend.** New `dashboard/in-house-tracker.component.*` (links are precomputed once per load so they keep their identity between change-detection passes); `OrdersComponent` gains the `deliveryPartner` form control (added to every `filters.setValue`/`reset` site, since the group is strictly typed), the `statusesFilter` chip, and opens the filter panel when arriving with a partner in the URL; `clearFilters()` drops the stage filter without its own reload so there is one load, not two.

**Verified.** Backend: `ApplicationContextLoadsTest` (validates the new JPQL), `EndpointRoleGuardIntegrationTest` 46, `AdminOrderServiceTest` 15, `DeliveryPartnerServiceTest` 2, `OrderStatusGroupTest` 9 and `ReportDownloadNamingTest` 5 pass. A temporary H2 test with hand-computed figures also passed and was deleted: the stages, COD to collect (2,200), collected-unsettled (700, 20 days, past the limit), the exclusion of a POS order, a courier order with a null-courier receivable and a soft-deleted order, the filter returning exactly the in-house set, the SQL filter agreeing with the Java rule for every order, and the widget's per-partner count equalling the filter's row count. The aggregates were also computed with plain SQL on the real local MySQL (figures above), and the service, the Orders filter and the widget were cross-checked against plain SQL in a throwaway MySQL schema (see the project memory for the outcome). The admin build is clean (bundle `main-B7RYRNMV.js`, only the known shell-CSS budget warning). The screens were not opened in a browser.

**Open points.** The "Collected, not settled" cash is still settled by hand on Reconciliation (nothing settles an in-house receivable automatically). The 109 orders stuck in "Handed to delivery" are a process question for the team: that status needs someone to mark them Dispatched / Out for delivery, which the packing page's In-House Deliveries section and the order drawer both allow.

## Delete POS orders after approval, with a full audit trail (V119, implemented locally, not deployed, 2026-11-26)

An admin can now **delete a POS (counter) order at any stage, including after it was approved and completed**. The order is soft-deleted (`orders.active = false`, as before), so it disappears from every list, dashboard, report, GST return and the P&L, and it is listed on **Deleted orders** until it is restored. Before this, a delete was refused as soon as the order had a ledger voucher, which is every completed POS order. **Migration V119** adds the audit tables; nothing existing is touched.

**What a POS delete does (all in one transaction, so a refusal or a failure leaves everything exactly as it was).**
- **Reverses the accounting.** Each posted voucher of the order (the sales entry, and for older part-paid POS orders a payment receipt and a delivery receipt) is reversed by an exact negation dated that voucher's **own date**. The GST and P&L reports are built from the orders and stop counting a deleted one, so reversing in the same month keeps the General Ledger in step with them. Posted vouchers are never edited.
- **Returns stock** of tracked products (a RETURN stock movement per line). A restore takes it back and is refused, with the product named, if there is not enough on hand.
- **Records who, when, why and what.** A mandatory reason (up to 500 characters), the admin, the time, the order's status at that moment, and a **JSON snapshot** of the order (customer, amounts, items, payments, proofs, status history, the vouchers reversed, the stock returned). The record is written in the same transaction, so a delete can never happen without it. A short pointer also goes to the global Audit log (`ORDER_DELETED` / `ORDER_RESTORED`).
- A held POS order that has posted nothing yet is deleted without any ledger work.

**What the delete refuses (each with a message that says what to do instead).**
- A month whose **GSTR-1 or GSTR-3B is already filed** (the order's month and every voucher's month): deleting would change a filed return. Raise a return or credit note, or have the CA reopen the period. A restore is refused for the same reason.
- A payment that was **matched to a bank statement** in the Settlement Center, or a COD amount matched there.
- A **return or credit note**, a **courier shipment**, a courier **claim**, an **unsettled COD receivable**, or an **administrator payment correction** on the order.
- **Accounting still being posted** (the ledger posts about 15 seconds after a sale): wait a minute and retry.
- A **closed financial year**: the reversal fails and the message names the order.
Orders that are not POS orders keep the original rule (refused once a ledger voucher exists; cancel instead). They now also need a reason and get a deletion record.

**Invoices.** A deleted order that already had an invoice number is counted as a **cancelled document** in the GSTR-1 documents-issued table (Table 13), so the invoice series shows no unexplained gap.

**Restore.** `POST /api/admin/orders/{id}/restore` with a mandatory reason: re-posts the reversed vouchers with their exact original lines on their original dates, takes the stock back, marks the deletion record restored (who, when, why), and refuses under the same period and stock rules. A second delete follows the re-posted voucher, so delete, restore, delete works. An order deleted before this release has no record and is simply reactivated.

**Data.** `order_deletions` (one row per deletion, with the restore columns on the same row) and `order_deletion_vouchers` (original voucher, its reversal, and its replacement after a restore; its id is the retry-safe source key of the voucher it created, the same pattern as V117). Voucher source types are `ORDER_DEL_REVERSAL` and `ORDER_DEL_REPOST` (`vouchers.source_type` is `VARCHAR(20)`).

**API.** `POST /api/admin/orders/{id}/delete` (body `{reason}`; replaces `DELETE /api/admin/orders/{id}`, because the reason travels in the body), `POST /api/admin/orders/{id}/restore` (body `{reason}`), `GET /api/admin/orders/deleted` (now each row has who, when, why and the effects) and `GET /api/admin/orders/deleted/{id}` (snapshot and full delete/restore history). All ADMIN only.

**Screens.** The order drawer's **Delete order** button is now offered for a POS order at any status and opens a dialog that explains the effect and requires a reason. **Deleted orders** shows deleted-on, deleted-by, reason and "Accounts reversed" / "Stock returned" badges, a **Details** drawer (what the order looked like, the items, payments, accounting entries reversed, stock returned, status history and the delete/restore history), and a **Restore** dialog that requires a reason. Live queues (Counter, Payment queue) drop or regain the row immediately.

**Two leaks fixed on the way.** The admin Customers list counted deleted orders in each customer's totals (`CustomerRepository.aggregateAll` had no `active` filter), and Settlement Center UTR matching could match a bank-statement line to a deleted order's payment (`findByUtr` now joins to active orders).

**Things to know.**
- A deleted order is removed from the salesperson's **daily sales and incentive** for its day (those are computed live), and from the receptionist's "collected today" tally, because the order no longer counts anywhere. Past emailed morning briefs are not changed.
- Deleting is for a sale that did not happen (entered twice, entered in error). If the customer really bought and kept the goods, use a **return**, which is the GST-correct way and keeps a credit note.
- Notifications already sent to the customer (WhatsApp milestones) cannot be recalled.

**Verified.** The full backend suite passes from a clean build: **1,071 tests, 0 failures, 0 errors** (excluding the MySQL-only `WhatsappTemplateEncodingIT`; no permanent tests were added). The first full run failed on one test, `VoucherImmutabilityAndAuditTest`, which pins `VoucherService`'s public operations to an explicit list so nobody can add a way to edit or delete a posted voucher; it now lists the two new additive operations (`reverseForOrderDeletion`, `repostForOrderRestore`). `EndpointRoleGuardIntegrationTest` was updated for the new request shape. A temporary test against **real MySQL in a throwaway schema** (deleted afterwards, schema dropped) drove the real services and the real ledger drainer from an empty schema (Flyway applies V1 to V119): sale, verify, delete, restore, second delete, the filed-month and closed-year refusals (rollback proven: no record, order active, stock unchanged), a held order, a non-POS order, and the older part-paid shape (receivable plus delivery receipt, with the unsettled-receivable refusal). Checks included each reversal netting to zero on every ledger account, replacement lines equal to the original, and the Customers and UTR queries on MySQL. **Not verified:** the new screens were not opened in a browser, the settlement-allocation, return, shipment and payment-correction refusals are plain lookups that were not driven end to end, and nothing was run against production data.

## Printable packing checklist (implemented locally, not deployed, 2026-11-27)

The packing team and the admin asked for a sheet they can print and sign: one row per order that has not yet been handed to the delivery partner, so nothing is left unpacked or unchecked. The existing **Pick-list** adds products up across orders, so it cannot show who an order is for or hold a signature; this is a separate per-order page. No migration (V119 is still the highest).

**Where.** Packing → **Checklist** button, or **Packing checklist** in the sidebar (ADMIN and PACKING_USER only), route `/packing/checklist`.

**What is on it.** `#`, **Order no.** (with the punched date and time), **Customer**, **City** (the country for an order shipped outside India), **Products and qty**, and two empty boxes, **Pack by** and **Check by**, to sign on paper. **The customer's mobile number is deliberately not shown** (client request, 2026-11-28): the API row does not carry it either, so it cannot reach a packer's browser through this page. The order note is printed under the products so a packing instruction is not missed. An order that is already packed in the system but not yet handed over carries an "Already packed" tag, so a blank "Pack by" box is not misread.

**Which orders.** Statuses `APPROVED`, `LABEL_GENERATED` ("Tracking ID Assigned") and `PACKED` ("Awaiting Handover"). The moment a parcel is handed over (`HANDED_TO_DELIVERY` and everything after) it leaves the list, so tomorrow's printout only carries what is still outstanding. Pending-approval, cancelled, rejected and soft-deleted orders never appear. The set is the `CHECKLIST_STATUSES` constant in `PackingService`.

**Period chips.** All pending (the default), Today, Yesterday, Last 7 days, This month, Last month, Custom. The date is the day the order was **punched** (IST), the same rule as every other period screen. "All pending" applies no date limit. The oldest order is listed first so the longest-waiting parcels are at the top.

**Printing.** The page is its own print preview. `window.print()` prints A4 **landscape** with the header row repeated on every page and rows kept whole across page breaks; the sidebar, app bar and banners are hidden, and the 250px sidebar gutter is removed for print. The print rules live in the component stylesheet (`ViewEncapsulation.None`), which Angular removes when the page is left, so the Pick-list and Team Performance printouts are unchanged. **Nothing is saved from this page:** the two boxes are for pen.

**API.** `GET /api/packing/checklist?period=&from=&to=` (`PACKING_USER`, `ADMIN`) returns `PackingChecklistResponse{periodLabel, from, to, orderCount, totalUnits, rows[{orderId, orderCode, createdAt, customerName, location, stage, note, items[{productName, quantity}]}]}`. A missing `period` means **all pending** (unlike the other period endpoints, where it means this month); an unknown period is a 400, and a custom range with a missing day or an end before its start is a 400. One query (`OrderRepository.findChecklistOrders`, JPQL fetch join, no N+1). The shared period picker gained an optional `labels` input so this screen can call "Overall" **All pending**.

**Not done / open.**
- Whether orders **handed over but not yet delivered** should stay on the sheet until delivery. The request can be read that way; it was built to drop them at handover because a "Pack by / Check by" sheet has nothing left to sign after that, and the Packing page already tracks them. If wanted, add `HANDED_TO_DELIVERY` (and the later in-flight statuses) to `CHECKLIST_STATUSES`.
- Ticking rows on screen and saving "packed by / checked by" in the system is not built (the boxes are blank on purpose). It would need a table and a user-pick step.
- No cap on the number of rows: the list is bounded by what is waiting to be handed over, the same set the Packing page already loads in full.

## Platform review: consistency, performance, risk and client ideas (2026-11-28)

A read-through of every screen, the shell and the backend modules found the app **consistent where it matters
and in good health**, plus a short list of things to fix. The full, sized and ranked report is
**[`docs/PLATFORM-AUDIT-2026-11-28.md`](docs/PLATFORM-AUDIT-2026-11-28.md)**. The review itself changed no code;
the client then answered the open questions and asked for the recommendations to be built, and **what was built
and what was left out is recorded in the next section and in §10 of the report**. The headline items as found:

| ID | What | Size |
|----|------|------|
| R1 | The read-only **CA role can write money data**: create/delete expenses, settle COD receivables, mark returns refunded (four handlers rely on a class-level guard that includes CA). Add four method guards. | S |
| R2 | Malformed JSON, missing parameters, wrong HTTP method etc. come back as **HTTP 500** because `GlobalExceptionHandler` has a catch-all and no framework-exception handlers. | S |
| B1 | A report with **no date range loads every order into the 640 MB heap** and builds Excel in memory. Cap the window (about 366 days / 20,000 orders). | S |
| B2 | **Every signed-in request updates the session row** (30-minute idle check). Throttle the write to once a minute and cache the user lookup. | M |
| B3 | QuikShipX create/allot/cancel make **HTTP/S3 calls inside a database transaction** (10-connection pool). | M |
| R4 | `GET /api/orders/{id}/invoice` **allocates the legal GST invoice number**; any of six roles (or a browser prefetch) can consume one. | M |
| F1 | The **Orders list draws the phone list and the desktop table together** for every order, in a 2,500-line component. | M–L |
| F3 | No **update check** for the installed app (only a flag), so a phone can run an old build for days; the service worker pre-caches every chunk and a 362 KB logo. | S |
| C1–C4 | Finance/GST screens skip the shared loading/error panel, build default dates from the browser clock, three screens format rupees with `CurrencyPipe` (Western digit grouping), "COD" and "In-House" wording drift, and two menu entries are both called "Profit & Loss". | S–M |
| U2 | The **user manual is linked only from Settings (admin-only)**; put it in the account menu for everyone. (Superseded: see "Per-role user manuals", each role now has its own manual in the sidebar.) | S |

**Decisions the client gave (2026-11-28):** packers see read-only order details only from their own queue (no
Orders list, no edit, update or delete); "Ishika Enterprise" everywhere, with more own-delivery partners
possible later; reporting speed through a **nightly summary table**; audit detail of an order is deleted
**3 days after delivery**; **no** regional-language labels. Still open: keep deriving customers from orders or keep
a real customer table.

**Suggested screen contract** (use as a review checklist for any new page): shared page header; shared
loading/error/empty panel with Retry; phone cards under 768 px, table above, shared pager; money only through the
`inr` pipe; dates only through `istDate` and `business-date.util.ts`; status through `admin-status-badge`; dialogs
through `adminDialog`; `viewOnly`/`canWrite` on every Call/WhatsApp/write control; one glossary; `aria-label` on
icon-only buttons and keyboard handling on clickable rows.

### Documentation map (which file is for whom)

| Document | For | Notes |
|----------|-----|-------|
| `README.md` (this file) | Developers | Architecture, modules, screens, per-feature notes, gotchas, deployment pointers. |
| `.kiro/steering/project-memory.md` | Developers and the coding assistant | Condensed memory, kept in sync with this file. Update both in the same change. |
| `docs/user-manual.html` | **Developers (source only, never served)** | The annotated master manual covering every role. `node docs/build-role-manuals.mjs` generates one manual per role into `backend/src/main/resources/manuals/`; staff read their own through the sidebar link **User Manual** (`/user-manual`, API `/api/manuals/me`). See "Per-role user manuals" at the end of this file. |
| `docs/pdf/shifa-user-manual-<role>.pdf` (nine files) | Anyone who needs a printable or e-mailable copy of one role's manual | PDF renderings of the generated per-role manuals. Rebuild with `powershell -NoProfile -ExecutionPolicy Bypass -File docs\render-manual-pdfs.ps1` after `node docs\build-role-manuals.mjs` (needs Microsoft Edge). They are copies: regenerate them whenever the master manual changes. **The PDFs are git-ignored** (never committed, never in the JAR or the admin bundle); the copy staff download comes from the private S3 bucket, published with `deploy\manuals-bucket.ps1 -UploadOnly`. |
| `docs/USER-MANUAL.md` and `docs/role-guides/*.md` | Staff who prefer short written guides | One guide per role (nine, including CRM Lead and POS Receptionist). |
| `docs/PLATFORM-AUDIT-2026-11-28.md` | Owner / lead developer | Consistency, performance, security and UX review with sized recommendations. |
| `docs/Shifa-Client-Presentation.html`, `docs/Shifa-Features-Guide.html`, `docs/Shifa-Features-and-Flows.html/.pdf` | Client | Plain-language feature material. The November release report and executive summary named earlier in this file live in the release worktree, not on `develop`. |
| `DEPLOYMENT.md`, `docs/DEPLOYMENT-AWS.md`, `deploy/` | Whoever deploys | Canonical AWS deployment guide and scripts. Read the "Reality check" note under *Production deploy safety tooling* above before trusting any guard. |
| `docs/SECURITY.md` | Whoever holds the secrets | Rotation steps and what must never be committed. |
| `docs/APPLICATION-MEMORY.md`, `docs/FEATURE-ROADMAP.md`, `docs/ENHANCEMENT-IDEAS.md`, `docs/PRODUCT-AUDIT-AND-ROADMAP.md` | Planning | Older planning material; the README and project memory win where they differ. |

Several one-off notes in `docs/` (for example `QUICK-FIX-404.md`, `FIX-DOCS-AUTHENTICATION.md`,
`FOOTER-AND-MOBILE-FIX.md`, `READY-TO-DEPLOY.md`) look like finished fix logs; confirm and move them to
`docs/archive/` so this map stays accurate.

## Platform review follow-up: what was built (implemented locally, not deployed, 2026-11-28)

The client answered the review's open questions and asked for the recommendations to be implemented. This is the
developer record; the item-by-item table (done, partly done, not done) is **§10 of
[`docs/PLATFORM-AUDIT-2026-11-28.md`](docs/PLATFORM-AUDIT-2026-11-28.md)**. **Highest migration is now V120.**

**Migration V120** (`V120__retention_marker_summary_tables_indexes.sql`, additive): `orders.audit_purged_at` (+ index),
`ix_outbox_aggregate (aggregate_type, aggregate_id, event_type)`, `ix_orders_qsx_failure`, and the tables
`daily_sales_summary` and `daily_product_summary`. Never edit it after a local boot (Flyway checksum). After it runs,
the previous release cannot start; fix forward or restore the pre-deploy dump.

**Audit clean-up, 3 days after delivery** (`platform/retention/OrderAuditRetentionService`, 02:45 IST). For an order
that is Delivered, COD Collected or Closed and whose latest move into one of those statuses (from `status_history`)
is more than `app.retention.order-audit.days-after-delivery` (3) days old, it deletes: the order's `audit_events`
rows (`entity_type='ORDER'`) except the keep-list, its `outbox` rows that are `SENT` or `SKIPPED` and not
`LEDGER_POST`, and its `admin_notifications`; then stamps `orders.audit_purged_at` (with `updated_at = updated_at` so
the column's ON UPDATE does not fire). Never touched: the order, status history, payments, receivables, vouchers,
invoice number, the correction/deletion record tables, `FAILED` or `PENDING` outbox rows, deleted orders, and orders
that are not delivered. **Keep-list** (`app.retention.order-audit.keep-actions`, my addition, to be confirmed with the
accountant): `ORDER_CREATED_AT_CORRECTED`, `ORDER_PAYMENT_CORRECTED`, `ORDER_DELETED`, `ORDER_RESTORED`,
`POS_BALANCE_COLLECTED`. Each run writes one `AUDIT_TRAIL_PURGED` audit line. Batches of 500 orders, at most 500
batches per run. Switch off with `ORDER_AUDIT_RETENTION_ENABLED=false`; settings `ORDER_AUDIT_RETENTION_DAYS`,
`ORDER_AUDIT_KEEP_ACTIONS`. **The first run covers all history.** An order delivered a second time (a redispatch)
is judged by its **latest** delivery.

**Nightly sales summary** (`platform/summary/SalesSummaryService`, 02:30 IST, `app.summary.*`, `SALES_SUMMARY_CRON`,
`SALES_SUMMARY_BACKFILL_ON_START`). Rebuilds both tables in full, one calendar month per transaction, from the
orders table (active orders only; `created_by = 0` means no salesperson, e.g. Shopify), and builds them in the
background after start-up when they are empty. **Freshness rule:** a reader asking about a range gets days
**before yesterday** from the tables and **yesterday and today live** from `orders`, so a figure is never stale for the
days people look at most; a late change to an older order shows up after the next nightly rebuild. `GET
/api/admin/summary/status` and `POST /api/admin/summary/rebuild` (ADMIN) report and force a rebuild. Used so far by
two new Analytics → Data datasets, `sales_by_channel` and `product_sales`. The older dashboards and reports still
compute from orders; moving them is separate work that needs a side-by-side totals check.

**Packers: read-only order details.** `GET /api/packing/orders/{id}` (`PACKING_USER`, `ADMIN`) returns
`PackingOrderDetailResponse` (customer, address, products and quantities, packaging note, delivery method, tracking
ID, box count, handover, vehicle, and the amount to collect on delivery; **no prices, discounts, payment proofs,
e-mail or ledger data**). It answers 404 unless the order is in `APPROVED`, `LABEL_GENERATED`, `PACKED`,
`HANDED_TO_DELIVERY`, `COURIER_ASSIGNED`, `DISPATCHED`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `CUSTOMER_REJECTED` or
`DELIVERY_FAILED`. The general order endpoints stay closed to the role (the scope resolver treats an unknown role as
**unscoped**, so granting them would leak every order). Frontend: `packing/packing-order-detail.component.ts` is a
side panel opened from a queue row (admins still go to the Orders page); the packer's Orders menu link and bottom
tab were removed and a **Checklist** tab added (`nav.config.ts`).

**Errors and guards.** `GlobalExceptionHandler` now handles unreadable bodies, missing parameters/parts, constraint
violations, wrong method (405), unsupported media type (415), unknown address and `ResponseStatusException` with
their own 4xx and the standard JSON body, and maps any other `DataIntegrityViolationException` to **409
`DATA_CONFLICT`** (the UTR duplicate keeps its own code). `@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")` is on
expense create/delete, return refund and receivable settle (the CA is read only; the Expenses and Reconciliation
screens disable those controls for it). A Team Lead can assign a lead only to a salesperson in their own team
(`LeadService.requireWithinTeamReach`). `@Size` caps on bulk id lists (200), order items (100) and related-products
ids (50). Public tracking by order code is limited per IP (60 per 10 minutes, `PublicTrackingRateLimiter`). The
packing exception advice has `@Order(HIGHEST_PRECEDENCE)`. `JwtSecretValidator` now applies to `prod` **and
`demo`**: a demo server without a real `JWT_SECRET` will not start.

**Audit coverage.** New verbs and the places that write them: `BACKUP_RUN`, `BACKUP_DOWNLOADED`, `RECEIVABLE_SETTLED`,
`REPORT_EXPORTED`, `PERFORMANCE_EXPORTED`, `PRODUCT_CREATED`, `PRODUCT_UPDATED`, `DAILY_REPORT_RUN`, `MAIL_TEST_SENT`,
`AUDIT_TRAIL_PURGED`, `SALES_SUMMARY_REBUILT`. `AuditService` was added as a constructor argument of `BackupController`,
`ReportController` (4th), `SalespersonPerformanceController`, `ReconciliationController` (6th),
`AdminProductController`, `DailyReportController` and `MailTestController`; **grep tests for `new ...Controller(`
and `super(` when you add one.**

**Reports.** One report may cover at most `app.reporting.max-orders` (default 60,000) orders; a wider request gets a
plain 400 asking for a shorter range (`OrderRepository.countScopedBetween`, checked before anything is loaded).

**Configuration and operations.** Scheduler pool default 6 (`SCHEDULER_POOL_SIZE`); in `prod` Tomcat 60 threads
(`TOMCAT_MAX_THREADS`) and an 8 s database-connection wait (`DB_CONNECTION_TIMEOUT_MS`);
`app.security.cors.allow-localhost` is `true` by default and `false` in `prod`; the dead `app.payment.*` block is gone;
nine scheduled jobs gained `zone = "Asia/Kolkata"` (the JVM already runs in that zone, so nothing changes); the
insights job moved to 02:15 so it no longer starts with the 02:00 backup; the tracking poller reads only shipments
whose order is not in a final status (`CourierRecordRepository.findStillInTransit`). `deploy/nginx-shifa.conf`
compresses CSV, never caches `index.html`, `ngsw.json`, `ngsw-worker.js` or `manifest.webmanifest` and caches hashed
scripts and styles as immutable. **The live Nginx file is certbot-edited; copy these blocks across by hand.**

**Frontend.** `shared/delivery-partner.ts` holds the one `IN_HOUSE_PARTNER_NAME` ("Ishika Enterprise"; the stored code
`IN_HOUSE` and the courier row `In-House` are unchanged and still used as keys). The Orders list builds a single layout
(`shared/viewport.util.ts#matchesMedia`, below/above 768 px). `PwaService` checks for a new version when the tab
becomes visible (at most every 5 minutes), every 45 minutes and when the network returns, treats an unrecoverable
service-worker state like "update ready", and `shared/chunk-reload.util.ts` reloads once (60-second cool-down) when a
lazy page file fails to load after a release. The live-update stream backs off 3 s to 60 s with spread, does not
reconnect while offline and reconnects at once when the tab is shown or the network returns; the bell stops polling in
a hidden tab. The pager clears the bottom tab bar under 992 px; `100dvh` fallbacks on full-height containers; a saved
page size must be a whole number from 1 to 100; Orders and Salespeople release blob URLs on destroy;
`provideAnimationsAsync()`; six accounting pages use the shared error panel with Retry and the IST date helpers (as
does Sales P&L); the CRM cockpit, Order cancellation and Shopify Sync use the `inr` pipe; "COD" wording replaced by
"on delivery" on the dashboard, in-house tracker, delivery partners, tour and search; the two P&L pages are named
**Sales P&L** and **Books P&L**; a "User manual" entry is in the account menu (since replaced by the per-role
manuals described in the next section).

**Validation.** Backend `mvn clean test` (excluding `WhatsappTemplateEncodingIT`): **1,074 tests, 0 failures** (the
earlier 1,071 plus three new lead-team-reach tests; no other permanent tests were added). Three existing tests were
corrected because the change made them wrong: `GlobalExceptionHandlerTest` (a non-UTR constraint failure is now 409),
`EndpointRoleGuardIntegrationTest` (its stub product service now returns a real product so the new audit line has a
name) and `LeadServiceTest`. Temporary tests, deleted afterwards, proved on **real MySQL in a throwaway schema (Flyway
V1 to V120 from empty)**: the retention rules (keep-list, latest delivery wins, a second run finds nothing, the
`updated_at` is unchanged, a PRODUCT audit row with the same id text survives, deleted/recent/in-transit orders are
untouched), the summary tables against independent SQL for every day and channel, the live-yesterday rule, the two
new dataset exports, and the packer detail (visible for a packed order, 404 for pending, delivered and unknown ids);
and, without a database, that every framework error returns its 4xx with a JSON body. Admin production build is
clean (only the known `admin-shell.component.css` budget warning); frontend property tests pass. **Not verified:**
no screen was opened in a browser; the nightly jobs were called directly, not waited for; production data was not
used.

**Left out on purpose** (details in the report): invoice-number allocation on a GET (R4), session-touch throttle
(B2), calls outside transactions (B3), settings cache (B4), one-time stream ticket (R9), masking ID numbers (R10),
New Order refactor (F2), logo variants and self-hosted fonts (F4), lazy charts/scanner (F6), most status-pill colour,
keyboard and phone-table items (C5 to C12), most of the UX ideas (U1, U3 to U12), removing endpoints with no caller
found, dropping redundant indexes, and removing the unused translation packages.

## Per-role user manuals: each role reads only its own (implemented locally, not deployed, 2026-11-28)

**The problem.** There was one combined manual. It described every role, including everything an admin can do, and it was
a public file (`/user-manual.html`) linked from the admin-only Settings page. A manual shared with any other role
exposed what an admin can do.

**What exists now.** Every staff role (admin, accountant, CA, salesperson, team lead, CRM lead, packing user, payment
verifier, POS receptionist) has its **own manual**, built from the single master. A role's manual contains only the
sections and sentences that role can use, numbered again for that role, with its own quick-start and cross-references.
It is reached from the sidebar link **User Manual** (bottom of the menu, shown to every signed-in staff member) or the
account menu, or Ctrl+K ("User manual"). An **admin** also gets a role picker on that page to preview what another role
sees. Customers have no manual.

**How it is served (and why not as a static file).**
- `GET /api/manuals/me` returns the manual of the signed-in user's role. `GET /api/manuals/{roleKey}` returns a named
  role's manual; **only an admin may ask for a role other than their own**, anyone else gets 403, an unknown key gets 404.
  Role keys are `role.name().toLowerCase().replace('_','-')` (for example `payment-verifier`) and are checked against the
  `Role` enum, so no file name from the URL is ever used. Responses are `text/html; charset=UTF-8`,
  `Cache-Control: private, max-age=300`, `X-Content-Type-Options: nosniff`. They fall under the existing
  `/api/** authenticated` rule; the controller allows the nine staff roles.
- Code: `manual/ManualService` (loads `classpath:manuals/<key>.html` once and caches it; `keyOf(Role)`, `keys()`,
  `html(key)`) and `manual/ManualController`. Frontend: `user-manual/user-manual.component.ts` and `user-manual.service.ts`
  (route `/user-manual`, `staffGuard`); the HTML is shown in an `<iframe [srcdoc]>` with
  `sandbox="allow-scripts allow-modals allow-popups allow-popups-to-escape-sandbox"`, so the manual's own page script
  (search, table of contents) runs but cannot touch the app or its tokens.
- Because the manual comes from the API after sign-in, it needs the network (it is not in the service-worker cache) and
  there is no guessable public URL. **The old public file `frontend/projects/admin/public/user-manual.html` is deleted** and
  the admin-only "User Manual" button on the Settings page is gone. The live site keeps serving the old file until the
  next deploy (`deploy/aws-apply.sh` empties the bundle folder before copying).

**How the per-role manuals are made.** `docs/user-manual.html` is now only the **internal master**: it is not published and
is never served. `node docs/build-role-manuals.mjs` reads it and writes `backend/src/main/resources/manuals/<roleKey>.html`
(nine files, committed). `node docs/build-role-manuals.mjs --check` exits 1 when the committed files are out of date.
**Whenever the master changes, regenerate and commit the outputs.** The former rule "the two manual copies must stay
identical" no longer applies (there is one master and generated outputs).

Tagging convention in the master:
- `<h2 class="sec" id="..." data-roles="admin salesperson">` keeps a whole section only for the listed roles.
- Any other element may carry `data-roles="..."`; `all` means everyone, `master-only` means it never appears in an output.
  Use a `<span data-roles="admin">` inside a sentence for an admin-only clause (for example "under Settings → Bank").
- `<section class="roleblock" data-role="x">` is the role's quick-start; only the reader's own block is kept.
- `<span class="secref" data-sec="ID">N</span>` becomes a link renumbered per role; the build fails if its target is not in
  that role's manual.
- Class `rv` marks per-role variants that the master hides with CSS (the rule is stripped from the outputs).

**Safety checks inside the generator** (the build fails, nothing is written): leftover `data-roles` / `data-role` /
`secref` attributes; unbalanced tags; duplicate ids; and a deny-list of admin-only terms (Audit Log, Backups, Ask Shifa,
Exception Center, Delivery Partners, Shopify Sync, CRM settings, Profile approvals, Roles at a glance, Daily Sales &
Incentives, Corrections & deleting, Salespeople 360, the role switcher, Cancel Order) that must not appear in any
non-admin manual. When an admin-only feature gets a new name, add it to `ADMIN_ONLY_TERMS`.

**Section visibility** (master `data-roles`): Roles at a glance, Settings, Procurement, Corrections, Incentives, Ask Shifa
and Emails are admin only; Approvals are admin and accountant; Payments are admin and payment verifier; Packing is admin
and packing user; Products are admin and salesperson; Leads are admin, salesperson and CRM lead; Reconciliation and the
Settlement Center are admin, accountant and CA; Finance/GST are admin, accountant and CA; Reports are admin, accountant,
CA and salesperson; POS is admin, salesperson, team lead, payment verifier and POS receptionist. Getting started, signing
in, navigation, notifications, the mobile app, glossary and troubleshooting are for everyone, with role-specific rows.

**Result.** Section counts: admin 35, salesperson 21, accountant 20, team lead 17, CA 15, CRM lead 14, packing user 12,
payment verifier 12, POS receptionist 9. File sizes fall from about 64 KB (admin) to about 24 KB (POS receptionist).

**Verified.** The generator runs clean for all nine roles. A temporary MockMvc test (deleted afterwards) with the real
`GlobalExceptionHandler` proved, for every role: `/api/manuals/me` returns 200 with that role's own block and no other
role's block and none of the admin-only terms (non-admins); a non-admin asking for another role gets 403, including for
an unknown key and a path-traversal attempt; an admin gets 200 for every role and 404 for an unknown key or `customer`;
the response type and cache headers are as above. After the temporary test was removed, a clean full run gave
backend `mvn clean test` (excluding `WhatsappTemplateEncodingIT`) = **1,074 tests, 0 failures** (the full-context load
test boots the new controller), frontend property tests **7 suites / 36 tests**, `node docs/build-role-manuals.mjs --check`
clean, and the admin production build clean (only the known `admin-shell.component.css` budget warning). **Not verified:** the page was not opened in a browser (the iframe
rendering, in-page anchors and phone layout are untested), and no permanent tests were added (not requested).

**Deploying.** No migration, no new environment value. After the deploy the old public `/user-manual.html` disappears and
staff open **User Manual** from the sidebar. Users need a hard refresh (Ctrl+Shift+R) so the service worker serves the
new bundle. Items still marked "Next release" in the manual describe features that are not live yet.

## Screenshots in the role-manual PDFs (implemented locally, not deployed, 2026-11-28)

Each PDF in `docs/pdf/` now carries real screenshots of the app for its role: the sign-in page, the account menu,
the notifications bell, the role's home screen with the menu open, and the pages the manual describes (4 to 19
per role, 89 in all plus one shared sign-in picture; the POS Receptionist has the fewest because the role has one screen). A picture
sits at the end of the manual section it illustrates and has a numbered caption ("Screen 7 · Orders"). A line under the overview
says the pictures were taken on a practice system.

**How they are made.** `docs/manual-shots/capture-manual-shots.cjs` (Node + `puppeteer-core`, driving Edge) serves the built
admin app and a proxy to a backend started on a **scratch MySQL schema** (`shifa_manual_shots`, built from the migrations,
never your normal `shifa_dashboard`), creates demo staff for the roles the seed data lacks (`demo.teamlead`, `demo.ca`,
`demo.crm`, `demo.verifier`, `demo.counter`, password `admin123`), a team, three receiving accounts, daily-bonus slabs and
a few portal and part-paid store orders with sample payment screenshots, then signs in as each role and saves a PNG per
page into `docs/manual-shots/images/<role>/` plus an `index.json` (file, manual section, title, caption). `shots.json` is the
list of pages per role. `docs/render-manual-pdfs.ps1` reads the `index.json` files and inserts the pictures when it renders
the PDFs (`-NoScreenshots` renders the text-only version). Full steps: `docs/manual-shots/README.md`. The pictures (about 200 KB
each) and the PDFs are **not committed**: `.gitignore` excludes `docs/manual-shots/images/` and `docs/pdf/`, so only the tools
(`capture-manual-shots.cjs`, `shots.json`, the README, `render-manual-pdfs.ps1`) are in git. A fresh clone recreates the files by running the
capture and then the render script (both create their folders); the scratch schema is dropped afterwards. Customer names in the pictures are invented.

**What the exercise found (screens that did not work or documents that were wrong).**
- **POS Counter page crashed for every user** with `this.balanceDue is not a function`: the amount validator in the form read
  `balanceDue` while the form was being built, before that field was declared. Fixed by declaring `balanceDue` above `form`
  in `counter/counter.component.ts` (the feature was unreleased, so no production page was affected).
- **Payment verification table had a missing cell**: the header lists "Receiving account / UTR" but the rows had no cell for it, so
  every column after it sat one place to the left (the received amount under the account heading, the total under "Received", the
  buttons under "Received on"). Fixed by adding the cell in `payments/payments.component.html` (the mobile card already showed it).
- **A database built from the migrations cannot open the Orders list, dashboard, Packing, Reconciliation, team pages or the
  CRM cockpit**: migration V51 seeds 40 demo orders (and V27 some leads) with lead source `GOOGLE`, which `LeadSource` no longer
  has, so loading those rows throws `No enum constant ...LeadSource.GOOGLE`. Not changed (V51 is an applied migration; a new
  migration that remaps `GOOGLE` to `OTHER` would fix it). The scratch schema is repaired by hand for the pictures.
- **The Accountant has no screen to approve orders.** The accountant manual (and the API) say an accountant approves, but the
  Approval Queue route and menu entry are admin-only (`adminOnlyGuard`, `adminOnly: true`) and the order drawer's Approve button is
  `isAdmin` only; an accountant who opens `/approval-queue` is sent to Forbidden. Either open the screen to the Accountant or
  remove approving from the accountant manual. Not changed (a product decision); no approval picture is in the accountant PDF.
- **The Accountant cannot choose a destination account in the Settlement Center.** The page fills that list from
  `GET /api/payment-accounts`, which allows only Admin, Salesperson, Team Lead and POS Receptionist, so for an Accountant it is
  a 403 and the list stays empty; a bank-statement import needs that account, so only an Admin can import one. Not changed:
  adding `'ACCOUNTANT'` to the `@PreAuthorize` of `PaymentAccountController` would fix it (this is in the released
  Settlement Center, not only in unreleased code).
- The same `GOOGLE` rows made `POST /api/insights/recompute` return 500 (one insight family threw and the Hibernate
  session was left unusable for the next ones); after the repair it returns 200.
- Minor: the Orders page asks for `/api/admin/orders/courier-companies` (salesperson, team lead, CA) and
  `/api/whatsapp-templates` (CA, CRM Lead) and gets 403. The page still works (silent), but it is noise in the browser console.

**Not verified.** The pictures show a practice database, not your live data; the PDFs were checked by page count and by a
screenshot of the print layout, not opened in a PDF viewer.

## Manual PDFs served from a private S3 bucket (implemented locally, bucket created, not deployed, 2026-11-28)

The nine role PDFs (`docs/pdf/`, 1 to 3.5 MB each, with screenshots) are not shipped in the application and are never sent by the
EC2 instance. They are also **git-ignored** (`docs/pdf/` and `docs/manual-shots/images/` in `.gitignore`), and no build or deploy picks them up:
the deploy scripts upload only `backend/target/shifa-oms-0.0.1-SNAPSHOT.jar` and `frontend/dist/admin/browser`, and neither `backend/pom.xml` nor
`frontend/angular.json` / `ngsw-config.json` references `docs/`. The only way a PDF reaches S3 is `deploy\manuals-bucket.ps1`. They live in a new **private** bucket, `s3://shifa-user-manuals/pdf/shifa-user-manual-<role>.pdf` (region `ap-south-1`,
all public access blocked, default encryption, no versioning, no bucket policy). The on-screen HTML manuals are unchanged (still
served by `/api/manuals/*` from memory).

**How a user gets a PDF.** The **User Manual** page shows a **PDF with screenshots (2.4 MB)** button (admins: for the role chosen in
the picker). The page calls `GET /api/manuals/me/pdf` (or `/{roleKey}/pdf`), which answers
`{available, fileName, sizeBytes, url, expiresAt}`. The role rule is the same as for the manual itself: own role for everyone, any role for
an ADMIN, 403 otherwise, 404 for an unknown key. `url` is a **pre-signed S3 link valid 5 minutes** (`inline`, so it opens in the browser's
PDF viewer, which has Download and Print); clicking the button asks again, so the link is always fresh. The browser then downloads the file
straight from S3. The server's work is: check the role, ask S3 whether the file exists (`HeadObject`, remembered for 1 hour per file, a miss for
60 seconds) and sign a URL (a local calculation). The answer is `Cache-Control: no-store`. If the bucket is not configured, the file is missing
or S3 is unreachable, `available` is false, the button is simply not shown, and nothing else on the page changes.

**Why signed links and not a public or cached copy.** The point of per-role manuals is that a role never sees another role's (especially the
admin's), so the PDFs cannot sit at guessable public addresses. The bucket is private; only the instance role can read it; the only way to a
link is through the role check. The cost of that is that a signed link changes every time, so a browser cannot keep the PDF between visits
(the S3 objects do carry `Cache-Control: private, max-age=86400`, which helps while a link is reused). A CloudFront distribution with signed
cookies would give real caching; it was not built (more moving parts for files this small and rarely opened).

**Caching of the HTML manual.** `/api/manuals/*` now sends a content-hash `ETag` and `Cache-Control: private, no-cache` (every open
revalidates; an unchanged manual costs a body-less 304) and `Vary: Authorization`. **This also fixes a leak risk**: the answer used to be
cached for 5 minutes at the same address (`/api/manuals/me`) for every role, so on a shared browser the next person to sign in could be shown the
previous person's manual (an admin's, for example) until the stored copy expired.

**Code.** `manual/ManualPdfService` (builds its own `S3Client` and `S3Presigner` only when `app.manuals.pdf.bucket` is set, so it does not collide
with the storage `S3Client` bean; default AWS credential chain = the EC2 instance role; 3 s connect / 5 s read timeouts; never throws),
`ManualController` (new `/pdf` endpoints, ETag/304, `Vary`), `ManualService.requireKnown/etag`. Frontend: `user-manual.service.ts` (`pdf()`),
`user-manual.component.ts` (button; opens a blank tab inside the click so pop-up blockers allow it, then points it at the link).
Config (`application.yml`, `app.manuals.pdf.*`): `MANUALS_PDF_BUCKET` (blank = off), `MANUALS_PDF_REGION` (defaults to `STORAGE_S3_REGION`),
`MANUALS_PDF_PREFIX` (`pdf/`), `MANUALS_PDF_URL_TTL` (`PT5M`), `MANUALS_PDF_ENDPOINT` (S3-compatible, tests).

**Setting it up / refreshing it.**
- `deploy/manuals-bucket.ps1` creates the bucket if needed (private, encrypted), uploads `docs/pdf/*.pdf` with `Content-Type: application/pdf`, and with
  `-AttachToRole <role>` gives that IAM role read access (`deploy/iam-manuals-read-policy.json`: `s3:GetObject` on `pdf/*` and `s3:ListBucket`).
  `-UploadOnly` just re-uploads after the PDFs were rebuilt. The script prints the AWS account it is acting in first; check it matches the
  server you mean.
- **Prod and demo are in DIFFERENT AWS accounts** (prod `226615093151`, server `15.252.230.73`; demo `060451241643`, server `13.234.22.207`; see the header of
  `deploy/deploy-both.ps1`). A bucket and a role belong to one account, and a role cannot read another account's bucket without extra cross-account
  permissions on both sides, so **each server needs its own bucket in its own account**, created and filled with credentials for that account. S3 bucket names
  are global, so the second one needs a different name (for example `shifa-user-manuals-prod`). Run the script once per account, with that account's profile.
- On each server, `/etc/shifa/shifa.env` needs `MANUALS_PDF_BUCKET=<that account's bucket>` and `MANUALS_PDF_REGION=ap-south-1` (in `deploy/shifa.env.example`),
  then a deploy/restart of `shifa-oms`. Until then the server behaves as before (no button).

**State on 2026-11-28 (corrected the same day).** The bucket `shifa-user-manuals` and the policy described below are in the **demo account**
(`060451241643`): the AWS CLI's default profile is that account's IAM user `shifa-admin`, and `shifa-ec2-role` is the instance profile of the demo
server (`13.234.22.207`). An earlier version of this section called it "the server role" and implied production; that was wrong. Bucket created and the 9 PDFs
uploaded (verified: all four public-access blocks on, AES256, an unsigned request returns 403, object sizes equal the local files). **The demo role has read
access** (applied with `deploy\manuals-bucket.ps1 -AttachToRole shifa-ec2-role`): inline policy `shifa-s3-manuals-read`, next to `shifa-s3-files-rw` and
`ec2-s3_Roles`. IAM simulation: `s3:GetObject` on `pdf/*` and `s3:ListBucket` on the bucket are allowed; `PutObject`, `DeleteObject` and anything outside
`pdf/` are denied; the role's access to `shifa-oms-files` is unchanged. **Production bucket:** the owner created it by hand in the prod account's AWS console later the same day (bucket, the nine PDFs under `pdf/`, and an inline
`shifa-s3-manuals-read` policy on the existing prod EC2 role, following the console steps given in the chat). This could not be checked from this machine
(no prod-account credentials; the other local profiles `kiro-profile` and `dev-weblithic` are SSO profiles without a live login; SSH to the prod box timed out),
so confirm the bucket name and run `aws s3 ls s3://<prod bucket>/pdf/` on the prod server before relying on it. **Not done:** (1) `MANUALS_PDF_BUCKET` /
`MANUALS_PDF_REGION` in `/etc/shifa/shifa.env` on each server (owner will add them just before the deploy; `deploy-both.ps1` does not touch that file);
(2) the code deploy to both servers. Until then neither server shows the PDF button.

**Verified.** A temporary test (deleted) against the real bucket, using the local AWS profile: for every role the endpoint returned a link, the file
downloaded with status 200, `application/pdf`, a body starting `%PDF`, exactly the size S3 reported and the right inline file name, and the same address
without the signature was refused (403); a salesperson asking for the admin PDF got 403, an admin got any role, an unknown key and `customer` got 404; with
the bucket blank or a missing file the answer is "not available" and not an error; the HTML manual returned an ETag, 304 on a repeat, and 200 (not 304)
when another role presented the first role's ETag. `ApplicationContextLoadsTest` boots with the feature off. After the temporary test was removed: backend `mvn clean test` (excluding
`WhatsappTemplateEncodingIT`) **1,074 tests, 0 failures**; frontend property tests **7 suites / 36 tests**; admin production build clean
(only the known `admin-shell.component.css` budget warning). **Not verified:** the button in a browser, and a download through a real EC2
instance role (the test used the local `shifa-admin` profile; production has no bucket or permission yet).

## Performance and UI/UX pass (implemented locally, not deployed, 2026-11-28)

Follow-up to the review in `docs/PLATFORM-AUDIT-2026-11-28.md` (see its section 10.4). The owner asked for the five performance
findings and every UI/UX finding to be fixed. **No migration** (the highest is still V120). Nothing is deployed.

### Performance

1. **Oversized images (F4).** The logo was 2685 x 1688 px (362 KB) and is shown about 90 px wide. It is now 480 x 302 px (66 KB); the same file is used
   for the sidebar, login page, favicon, PWA icon and, copied to `backend/src/main/resources/brand/LOGO.png`, for printed labels and PDFs. The artwork is
   unchanged. `quickship-logo.png` went from 731 KB to 72 KB (256 px wide) and `shopify-logo.png` from 33 KB to 9 KB. Product photos are capped at 800 px
   wide (18 files, 2.49 MB to 1.92 MB; only the oversized ones changed). **The originals are kept outside the repository** in `C:\shifa-shots\asset-originals`
   (full-size logo, channel logos, `products/`), so the change can be undone or redone at another size.
2. **Session write on every request (B3).** Every signed-in request used to run `UPDATE auth_sessions SET last_activity_at`. Now the row is written at most once
   every 30 seconds per session (`app.security.jwt.session-touch-interval`, env `SESSION_TOUCH_INTERVAL`, default `PT30S`; `PT0S` brings back a write on every
   request). In between, `AuthSessionService.touch` only READS the row (`AuthSessionRepository.findRecentActivity`) and answers from the stored time. Safety:
   a revoked, mismatched or idle-expired session is never "recent", so it falls through to the same conditional `touchIfActive` update as before; the idle
   deadline sent to the browser is computed from the STORED time, so it is never later than the real one (up to 30 seconds earlier at worst); the interval is
   clamped to half the idle timeout so a "recent" write can never be an expired one. Existing auth tests pass unchanged.
3. **Report memory (R5/B1).** (a) Excel files are built with POI's streaming workbook (`SXSSFWorkbook`, 200 rows in memory), not one object per cell.
   (b) Column widths are computed from the longest text in each column instead of `autoSizeColumn`, which measured every cell with AWT fonts (a whole 30,000-row, 12-column export took about 19 s with it and
   about 5 s without, in the same test on this machine; it also removes Fontconfig warnings on a server without fonts). (c) A PDF is refused above **5,000 rows** with HTTP 400 `REPORT_TOO_LARGE_FOR_PDF` and a
   message that names the row count and points to Excel; the Reports page now shows that message (new `blobErrorMessage` in `shared/blob-download.util.ts`,
   because a failed file download delivers its JSON error as a Blob). The existing cap of 60,000 orders per report stays; it is counted BEFORE anything is loaded, so
   a separate date-span cap would add nothing. Still true: the report table itself (up to 60,000 rows) is held in memory while it is built.
4. **Dashboards computed from raw orders (B5), partly.** `ChannelDashboardService.dashboard` loaded line items for the comparison period although only the shown
   period needs them; it now loads them for the shown period only. It was NOT moved onto the nightly summary tables: those store each order's status as of the last
   rebuild, so delivered, failed and pipeline counts would lag by up to a day and disagree with the Orders list, which the accountant compares them with. Revisit
   when one dashboard open takes more than about a second on real data, with a side-by-side totals check.
5. **The Orders page and the other lists (F1, F6, B11), partly.** The Orders list component is now `OnPush` and the three admin dialogs (payment correction,
   punched-date correction, delete order) are separate OnPush components under `orders/dialogs/`. The chart library is already loaded on demand (the build puts it
   in its own lazy chunk, `apexcharts-esm`), so there was nothing to defer; the barcode scanner is a few KB. **Not done:** paging of leads, tasks, meetings and the
   packing queue on the server (they are still returned in full and paged in the browser; production has 2 leads, and the packing tiles read whole-list counts), and
   the rest of the 4,000-line Orders component (drawer and items editor).

### UI/UX

- **Top bar** (`shell/`): the page title is no longer cut ("Shifa Dashbo..."), the search box has a bounded width, the "Ctrl K" hint appears only when there is room,
  and the green Live pill collapses to a dot below 1280 px so it no longer overlaps the search box. The sidebar layout starts at 768 px in this code, so these rules
  apply from there; between 768 and 991 px the search is now the icon that opens a search overlay (the inline box did not fit).
- **Dashboard tiles**: labels wrap onto two lines instead of ending in "..."; the five "Open backlog" tiles flow evenly (no lone fifth tile); the salesperson's
  "To collect" figure is no longer red (money still to collect is normal work, not an error).
- **Orders menu**: the admin's 13-link Orders group now has small section headings: Daily work, Fulfilment, Exceptions & clean-up. Link names, paths and role
  rules are unchanged, so the manuals still read correctly. Headings are hidden for roles that see only one section.
- **Menu count badges (admin)**: Approval Queue, Payments and Exception Center show how many are waiting (`shell/nav-badges.service.ts`). The numbers come from the
  owner snapshot and exceptions endpoints the dashboard already uses; they load once and refresh (at most every 5 seconds) when the live feed reports a relevant
  event. No polling. A failed request shows no badge and no error.
- **Orders list**: the permanent green "Quick select" strip is gone; a **Select** toggle (end of the status tabs) opens it on demand, and the bulk-action bar still
  appears whenever rows are ticked. Status and partner chips stay on one line ("Balance at counter" in the list, the full wording in the drawer), the column
  header is "Sold by", and rows are single-line from about 1000 px with the rail or 1280 px with the full sidebar.
- **New Order**: every selected toggle (Myself / On behalf of, India / Outside India, Paid in full) uses the brand green like "Guided" and "Next"; the sticky action
  bar is solid with a top border and shadow and the form leaves room under it.
- **POS counter**: a two-tone chime plays when a new sale starts waiting (more waiting orders than before after a live refresh), with a bell button to mute it
  (remembered in the browser as `shifa:counter-chime`). The chime utility is `shared/chime.util.ts`.
- **Logo legibility**: a light contrast and shadow so the pale-gold logo reads on the white sidebar.
- **Manual**: the master manual (`docs/user-manual.html`) was updated for the Select toggle, the menu badges and the counter chime. The role manuals must be regenerated
  (`node docs/build-role-manuals.mjs`) and the PDFs and their screenshots retaken before the next upload to S3.

### Verified

Backend full suite (`mvn clean test`, excluding the MySQL-only `WhatsappTemplateEncodingIT`): **1,074 tests, 0 failures**. Frontend property tests: **7 suites, 36 tests**.
Admin production build: clean; the initial bundle is 1.26 MB raw (212 kB transfer, was 1.29 MB); two component-style budget warnings remain
(`admin-shell.component.css` 15.65 kB and `orders.component.css` 13.22 kB against 12 kB). Temporary tests (deleted afterwards): the session throttle (five cases:
recent write is read-only and uses the stored time for the expiry, an older write falls through to the update, an expired or revoked session stays rejected,
`PT0S` writes every time, a 2-hour interval is clamped) and the report export (30,000 rows round-trip with real numbers, mobile numbers kept as text, TOTAL row,
notes, frozen header, multi-sheet workbook; the PDF row cap and its message).

**Seen on screen.** The manual-screenshot tool (scratch schema, 1100 x 760 window) was re-run for the admin, salesperson and POS receptionist and the pictures
were looked at: the admin home with the sidebar open shows the three menu headings and the 4 / 6 / 10 badges, the wrapping KPI labels and the five backlog tiles on
one row; the Orders list with the rail shows the "Select" button, "Sold by", one-line status and partner chips and the corner badges; New Order and the salesperson
home show the brand-green toggles, the solid action bar, the readable logo and the non-red "To collect" figure; the POS counter shows the bell button. The counter
table's order code and "Upfront awaiting check" badge wrapped onto several lines in monospace, so they were set to one line (the badge in the normal font) after that
check; that last change was built but not re-photographed.

**Not verified:** the layouts below 768 px (phones) and above 1100 px were not photographed; the chime itself (audio) and the live badge refresh were not heard or
watched; the Exception Center badge counts approvals and payments as well (it matches that page's header total, 10 in the test data), while the dashboard
"Exceptions" tile leaves those two out (0), so the two numbers differ by design; the screens were not clicked through by a person.

The role manuals (`backend/src/main/resources/manuals/*.html`) were regenerated and `--check` passes. The PDFs and the screenshots inside them were NOT re-rendered or
re-uploaded: retake the pictures for all roles, run `docs\render-manual-pdfs.ps1` and upload to both buckets before the next deploy.

## Redispatch lead source (V121, implemented locally, not deployed, 2026-11-28)

The **Lead source** dropdown on New Order, Edit order and the Leads screens now offers **Redispatch**, for an order that is sent out again to a customer whose earlier parcel did not reach them. It is only a label for where the order came from: reports and filters can group by it, and it does **not** change the order's status, delivery partner, payment rules or any approval step (unlike **Counter Sale**, which forces in-house delivery). It is a different thing from the order **status** `REDISPATCH` (the courier "lost / damaged" outcome); the two share a word, not behaviour.

**What changed** (the same value had to be added in three places that each hold the list):
- `LeadSource.java`: new enum value `REDISPATCH`, appended last. The value is stored as text, so no existing row is affected. `orders.lead_source` and `leads.lead_source` are already `VARCHAR(40)` (V82), so nothing is widened.
- `frontend/projects/admin/src/app/orders/orders.model.ts`: `'REDISPATCH'` added to the `LeadSource` type and a `Redispatch` entry to `LEAD_SOURCE_OPTIONS`, which feeds every lead-source dropdown and label in the admin app (New Order, Edit order, Leads capture and filter, Due follow-ups, order detail).
- **Migration V121** (`V121__lead_source_redispatch.sql`, additive): adds the row to the admin-managed `lead_sources` list (CRM settings, seeded from the enum by V91) at the next free sort position. It only inserts when no source of that name exists (compared case-insensitively), so a repeat run adds nothing and an admin who already created a "Redispatch" source by hand keeps their row unchanged.

Analytics labels it "Redispatch" through the generic humaniser, so `OverviewEngine` needed no change.

**Verified.** Backend: `ApplicationContextLoadsTest`, `EndpointRoleGuardIntegrationTest` (46), `LeadConfigServiceTest`, and the six lead-source/order property tests (which draw from `LeadSource.values()` and so exercise the new value) pass: **60 tests, 0 failures**. The migration was run four times in a throwaway MySQL schema (dropped afterwards): first run adds one row at position 13, a second run adds nothing, a hand-made inactive "Redispatch" row at position 99 is left untouched, and an empty table gets the row at position 1. **Not verified:** the full backend suite was not re-run for this change, the dropdown was not opened in a browser, and V121 has not been applied through Flyway to a real database (only its SQL was run).

**Deploying.** Adds **migration V121** (one row, additive). No new environment value. After the deploy, users need a hard refresh (Ctrl+Shift+R) so the service worker serves the new bundle. Until the bundle loads, the old dropdown simply has no Redispatch entry; orders already saved with the new value show their raw code in an old bundle. If a deploy check keeps an expected-migration constant, move it to 121.

## Deployed to Prod: V118 to V121 release (2026-11-28, ~23:42 IST)

Everything that had been built and tested locally since the 2026-11-17 release went live in one deploy, taking production from **V117 to V121**: the POS Receptionist role and balance collection (V118), deleting POS orders with a full audit trail (V119), the platform-review follow-up (V120: nightly summary tables, the 3-day audit clean-up, a read-only order view for packers, framework-error handling, CA write guards, performance and UI work, per-role manuals), the printable packing checklist (now without the customer's mobile number), report totals and exclusion notes, the in-house delivery tracker and Orders delivery-partner filter, and the **Redispatch** lead source (V121). The "Next release" tags were removed from the manuals as part of this release.

**How it was built and checked.** Full backend suite from a clean build (`mvn clean package`, excluding the MySQL-only `WhatsappTemplateEncodingIT`): **1,074 tests, 0 failures**. Frontend property tests: **7 suites, 36 tests**. Admin production build clean (only the two known component-CSS budget warnings). The manuals were regenerated after the tag clean-up and `build-role-manuals.mjs --check` exits 0, so the JAR was repackaged (no code change, tests not re-run). Artifact proof before upload: fat JAR **108,494,256 bytes**, highest migration V121 with all 121 files, `LeadSource` contains `REDISPATCH`, the checklist row class has no `customerMobile`, the retention classes and `OrderDeletionService` are present, nine manuals with no feature tags left; admin bundle **`main-JZX5BQLC.js`**, built after the newest source change, with the Redispatch option and without the old "Mobile & city" heading.

**Deployment.** `deploy\prod-release-check.ps1 -Stage Pre` (baseline fingerprint, rollback copies `~/shifa-oms.prev-20261128-234014.jar` and `~/admin.prev-20261128-234014`), then `deploy\deploy-both.ps1 -SkipBuild -ProdOnly` (demo untouched), then `-Stage Verify`. The pre-deploy dump is **`~/shifa-backup-2026-11-28-181119.sql` (73 MB), also in `s3://shifa-db-backup/`**. Disk before: 12 GB free (39%); MySQL binary-log retention was already 3 days.

**Verified live.** Service `active`, `NRestarts=0`, started 18:12:16 UTC (23:42 IST). Flyway: "Successfully validated 121 migrations", "Successfully applied 4 migrations ... now at version v121" (6.9 s), "Tomcat started on port 8080", "Started Application in 42.583 seconds". `https://shifa.weblithic.online/` 200, `/actuator/health` 200, `/api/states` 401, `/api/admin/crm/overview`, `/api/leads` and `POST /api/leads` 401 without a login. Served bundle `main-JZX5BQLC.js`. **Database fingerprint identical before and after**: orders 5,491 (total 14,506,241.35; received 8,808,272.47), line items 10,075 (quantity 13,126; total 14,784,599.27), payments 5,624 (9,033,793.47), users 31 (31 active). After boot: no `ERROR` or out-of-memory lines in the journal, the sales summary tables built themselves in the background (2,207 sales rows, 7,242 product rows, 2.3 s), and `lead_sources` has the `REDISPATCH` row. The box has little free memory (about 55 MB available of 911 MB, normal for it); nothing failed.

**What happens next, by design.**
- **Tonight at 02:45 IST the audit clean-up runs for the first time and covers all history:** it deletes the detailed audit rows of every order delivered more than 3 days ago (keeping the money and correction audit lines in the keep-list). `orders.audit_purged_at` is still 0 for every order. The 73 MB pre-deploy dump above is the only copy of the old rows after tonight. The keep-list (`ORDER_CREATED_AT_CORRECTED`, `ORDER_PAYMENT_CORRECTED`, `ORDER_DELETED`, `ORDER_RESTORED`, `POS_BALANCE_COLLECTED`) is the developer's choice, not yet confirmed by the accountant. To switch the clean-up off, set `ORDER_AUDIT_RETENTION_ENABLED=false` in `/etc/shifa/shifa.env` and restart.
- The nightly summary rebuild runs at 02:30 IST.
- Users are not signed out by this release, but they need a **hard refresh (Ctrl+Shift+R)** so the service worker serves the new bundle.

**Not done / still open.** The PDF copies of the manuals are not live: `MANUALS_PDF_BUCKET` is blank in the production environment file, so the PDF button stays hidden (the on-screen manual works). The live Nginx file still lacks the `/api/webhooks/` 1 MB cap and the new caching and gzip blocks in `deploy/nginx-shifa.conf` (certbot edited the live file; copy the blocks by hand). A POS Receptionist account has to be created on the Users page before the counter is used. The screens were verified through the server (journal, health, endpoints, database fingerprint), **not by opening them in a browser**. Rollback: restore the saved JAR and bundle only if no migration had run; because V118 to V121 ran, rollback means restoring the pre-deploy dump and the saved JAR and bundle.

## Ishika card period + Shipping failures (V122, implemented locally, not deployed, 2026-11-29)

**What the owner asked for.** (1) The **Ishika Enterprise** card on the admin dashboard showed lifetime figures. It should open on **Today** and have a selector for other dates. (2) The **Stuck shipments** tile counted every failure ever recorded; it should follow the same date selector. (3) A page where the admin can move failed QuikShip orders to Ishika Enterprise delivery, and a notification the moment a shipment fails so the admin can act. **Highest migration is now V122.**

**Why the old numbers looked wrong (found on production data, read-only).** 57 QuikShip orders sat in *Handed to delivery* with a recorded failure and no tracking id (reasons: "allot-tracking-id response had no tracking_details" 20, "Client Order ID Already Exists" 9, a bad pincode 1). The existing "switch delivery method" action stops at *Packed*, so it refused every one of them. The only alert fired up to three times per order and pointed at the Shopify recover action. Nothing stored *when* a shipment failed, so a date filter was impossible.

**One definition of "open shipping failure"** (`order/ShippingFailures`): a QuikShip order, not deleted, with a failure reason, whose status is Approved, Label generated, Packed or Handed to delivery. Past that point the courier has the parcel and a leftover reason is stale. The dashboard tile, the new page, the Exception Center and the owner snapshot all use it (`OrderRepository.countOpenShippingFailures`, `findOpenShippingFailuresNewestFirst`, `findOpenShippingFailures`, `findOpenShippingFailuresBetween`), so the numbers cannot disagree.

**Backend**
- **Migration V122** (`V122__order_quikshipx_failed_at.sql`, additive): `orders.quikshipx_failed_at` + index `ix_orders_qsx_failed_at`. Set when a failure is first recorded, kept while the same failure continues, cleared with the reason (`OrderEntity.setQuikShipXFailureReason`). Existing failures are filled from `updated_at` (written as `updated_at = updated_at` so the rows are not re-stamped). For failures from before V122 that date is the last time the order changed, an upper bound on the real failure time. Never edit this file after a local boot (Flyway checksum).
- `GET /api/admin/dashboard/in-house?period&from&to` (blank = **TODAY**; same period names as the other dashboard cards). The card follows orders **placed** in the period, shown at their current stage, the same rule as the delivery-partner card, so the card and the Orders list agree. This also scopes "collected, not settled" and the over-SLA figure by the order's placed date. `InHouseSummaryResponse` gained `period, periodLabel, from, to, stuckShipments` (failures first flagged in the period) and `stuckShipmentsOpen` (open in total, any date).
- **Shipping failures page API** (`com.shifa.oms.shippingfailure`, ADMIN only): `GET /api/admin/shipping-failures?period&from&to&page&size` (blank period = every open failure; newest failure first) and `POST /api/admin/shipping-failures/move-to-in-house` (body = list of order ids, returns the usual succeeded/skipped result with a reason per skipped order).
- **Move to Ishika Enterprise** (`AdminOrderService.moveFailedShipmentToInHouse`, locks the order row). Works for handed-over orders. It refuses an order that is not a QuikShip order with an open failure, an order already past *Handed to delivery* (the courier has it), and an order QuikShip already gave a tracking id (moving it would cancel a real booking). The status is unchanged; the order simply continues as an Ishika Enterprise delivery. The QuikShip side is cleaned up through the existing `detachForInHouse` (best-effort cancel, and now also resolves a stuck `COURIER_ASSIGN` event). Audit action `ORDER_REROUTED_IN_HOUSE`.
- **Alert.** New outbox event `SHIPMENT_FAILED`, written once per order the first time it is flagged (`QuikShipXService.recordFailureReason` now returns whether the order is flagged). It uses the existing durable path: outbox, a bell entry (`AdminNotificationOutboxSink`, "QuikShip shipment failed <code>" with customer, reason and next step) and a live SSE push (`OutboxSseRelay`). A later failing step on an already flagged order stays quiet. The old `QUIKSHIPX_FAILED` alert in `QuikShipXDrainer` is removed. `OutboxCourierDrainer` also flags the order when courier assignment fails after its retries (through an optional setter, so its constructors are unchanged) and skips the plain `COURIER_ASSIGN_FAILED` alert only when the order was flagged.

**Frontend**
- `dashboard/in-house-tracker.component.*`: the card uses the shared `admin-period-picker`, default **Today**; a stale-reply guard numbers the requests; the figures dim while a new period loads. The old **Stuck shipments** tile is gone from *Open backlog* and now sits in this card as **QuikShip failures** (failures first flagged in the period, plus "N open in total"), linking to `/shipping-failures` with the same period.
- New page `shipping-failures/` (`/shipping-failures`, ADMIN, lazy): period picker (default "All open"), summary line with the open total and a "Show all open" shortcut when older failures sit outside the period, select-all-on-page, **Move N to Ishika Enterprise** (always confirmed first), a per-row Move button, a panel listing every order that could not be moved and why, server paging (`shippingFailures` page-size key). Table on a laptop, cards on a phone.
- Alert surfaces: the shell shows an error toast **"QuikShip failed for <code>"** with a **Fix now** button (12 s) and plays the chime; a "Shipping failures" menu entry (Orders group, after Exception Center) with a count badge from the owner snapshot; the Exceptions page's QuikShip view has a button to the new page. `AdminEventType` gained `SHIPMENT_FAILED`.

**Verified.**
- Backend targeted run (context load, role guard, `AdminOrderServiceTest`, courier and outbox tests, `OrderServiceTest`, `BulkOrderServiceTest`): 125 tests, 0 failures.
- A temporary test against **real MySQL in a throwaway schema** (`shifa_sf_scratch`; test deleted and schema dropped afterwards) ran **51 checks, all passing**: Flyway applies V1 to V122 from an empty schema; the new column and index exist; the V122 backfill statement copies `updated_at` into the failure time without re-stamping the row; the open-failure rule counts exactly the right orders (a stale reason on a dispatched order, an in-house order, and an order with no reason are all excluded); the page lists the right orders for Today, Yesterday, Last 7 days, a custom day and All open, newest failure first, with the all-dates total always shown, and rejects an end date before the start; the card's stage counts, outstanding amounts, unsettled cash and over-SLA figures change by exactly the hand-computed amounts for Today, Last 7 days and All (a QuikShip order never counts as Ishika Enterprise); the owner snapshot agrees; the alert is written exactly once per order (a later failing step stays quiet, an Ishika order is not flagged) and reaches the **bell through the real relay**; moving an order keeps its status, switches it to Ishika Enterprise, clears the reason and time and writes the audit row; a second move, an order with a QuikShip tracking id, an order already dispatched and a missing id are all refused with a clear reason and left untouched; the bulk move reports moved and skipped orders correctly; paging returns the right total.
- Frontend: admin build clean (bundle `main-E3UWBQL2.js`, initial total 1.26 MB, only the two known `admin-shell.component.css` / `orders.component.css` budget warnings) and property tests 7 suites / 36 tests.
- **Not verified:** the new page, the card's period selector, the toast and the sound were not opened in a browser; the live toast's server side (the event name and its fields) was checked against the frontend reader by reading the code, not by running it; the real QuikShip cancel call inside the move was not exercised (the scratch run has the integration switched off, as local development should); nothing ran against production data.

**Manuals.** The master `docs/user-manual.html` (admin quick-start and section "Delivery & tracking"), `docs/USER-MANUAL.md` and `docs/role-guides/admin.md` describe the card's period selector, the Shipping failures page and the alert. They were first written with a **Next release** tag; the tag was removed from all four files when the release was deployed (2026-11-30), so the live admin manual describes these features as available. **`docs/build-role-manuals.mjs` is not in this checkout**, so the generated `backend/src/main/resources/manuals/admin.html` was patched by hand with the same two edits instead of being regenerated; no other role's manual mentions these admin-only features. If the generator is restored, run it with `--check` and expect no difference for the admin manual.

**Deploying.** Adds **migration V122** (one nullable column, one index; the backfill touches only orders that already carry a failure reason). No new environment value. After the deploy, users need a hard refresh (Ctrl+Shift+R). If a deploy check keeps an expected-migration constant, move it to 122.

**Not built, on purpose.** A Retry button on the new page (retrying a handed-over order cannot advance it through courier assignment, and that was not verified); a Ctrl+K palette action; permanent tests (none were requested). Orders already with the courier are not touched.

**Assumptions to confirm with the owner.** The whole Ishika card follows the *placed date* of the order. The Stuck shipments tile moved into that card instead of keeping its own selector. Failures from before this release show an approximate failure time. A move is refused for an order QuikShip has already given a tracking id.
