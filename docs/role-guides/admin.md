# Admin — Quick-Start Guide

As an **Admin** you have full access: approvals, configuration, fulfilment oversight, finance, GST,
analytics, and user management.

## Where you land
After sign-in you land on the **Dashboard**. Your 4 mobile bottom tabs are **Approvals · Orders ·
Products · Reports**.

## Your dashboard
- A **"needs attention"** strip: Approvals waiting, Exceptions, Awaiting handover — all clickable.
- A **channel overview** (Portal vs Shopify vs All) with a period filter.
- A **team-wise sales** widget and live activity/notifications.

## Your daily flow
1. **Approve new orders** — Orders → **Approval Queue**.
   - Review each order's details and payment screenshots.
   - **Approve** (sends it to fulfilment) or **Reject** with a reason category + note.
   - Use **bulk approve** with Quick-select-by-date; a preview shows how many will be skipped.
   - You'll get a live toast + chime when a new order needs approval.
2. **Watch the Exception Center** — Orders → **Exception Center**: approvals waiting, payment issues,
   failed deliveries, unsettled claims, and top insights, each with a direct action.
3. **Clear the Shipping failures** — Orders → **Shipping failures** lists the QuikShip orders
   that could not be booked. Tick them and press **Move to Ishika Enterprise**. You get a pop-up with a
   **Fix now** button, a sound and a bell entry the moment a shipment fails (once per order). An order that
   already has a QuikShip tracking id, or is already with the courier, is not moved.
4. **Keep fulfilment moving** — check Packing and the QuikShip/Shopify sync when needed.

## Things only you can do
- **Settings** (seven tabs): **GST & Invoice**, **Company** (+ logo), **Bank** (payment methods you offer,
  receiving bank/QR accounts, Shopify settlement account), **Automation** (manual approval is mandatory; the
  old auto-approval switch is retired), **Email** (who gets the 8 AM report, "Send now", customer-email
  switch), **Incentives** (daily bonus slabs and history) and **States**. The **Shopify** on/off switch is
  on the Shopify Sync page.
- **Daily Sales & Incentives**, **Ask Shifa**, **Analytics** (ten tabs), **Delivery Partners** and
  **CRM cockpit / CRM settings** (Analytics & Reports and CRM menus).
- **Corrections:** on an order, **Correct payment details** (Payment tab) and **Correct the punched date**
  (Details tab), each with a reason and an Audit Log entry. **Delete a store order** with
  a reason (books reversed, stock returned) and **Restore** it from Deleted orders.
- **Roles you can create:** besides the staff roles you know, **CRM Lead (view only)** and **POS
  Receptionist**. Choose them on the Users page.
- **Users:** create/edit staff, assign roles, activate/deactivate, reset passwords.
- **Profile approvals:** approve staff profile change requests.
- **Teams:** assign salespeople to a team lead. **Team-wise Sales** shows per-team rollups.
- **Order management:** edit any PENDING/APPROVED order, **Cancel Order** (even after an AWB — aborts
  the courier pickup), review **Deleted orders**.
- **Shopify Sync:** recover stuck Shopify orders to QuikShipX.
- **Audit Log** and **Backups**. Three days after an order is delivered (Delivered, Collected on Delivery or
  Closed) its detailed audit lines are removed automatically each night; entries about payment and punched-date
  corrections, delete/restore and counter collections are kept. Backup runs and downloads, report and
  performance exports, settling a receivable, product changes and daily-report sends are now recorded in the
  Audit Log too.
- **Announcements:** post banners all staff see.

## Order entry (you can also punch orders)
Orders → **New Order**. You can place an order **on behalf of** a specific salesperson/team lead.

## Finance & GST (you have full access)
Expenses, Sales P&L (Finance menu) and Books P&L (Accounting menu), Reconciliation, the GST dashboard + filing + reconciliation, and the full
general ledger (Chart of Accounts, Voucher Entry, Day Book, Trial Balance, statements).

## Analytics
Analytics (targets/retention/forecast), Insights (recompute/dismiss), Leaderboard, Salespeople 360. The Analytics
**Data** tab includes *Daily sales by channel* and *Daily product sales* (nightly summary tables for days before
yesterday, live for yesterday and today). The summary has no screen of its own; if a figure ever looks stale,
a developer can rebuild it on demand with `POST /api/admin/summary/rebuild` (`GET /api/admin/summary/status`
shows the last rebuild).

## Golden rules
- Use **RTO** (not Cancel) to give up on a post-invoice/delivered order — Cancel would drop a filed
  invoice from GST.
- Keep GST settings correct — invoices and the GST dashboard depend on your GSTIN/state.
- Approvals and payment rejections both let the salesperson fix & resubmit the same order.
