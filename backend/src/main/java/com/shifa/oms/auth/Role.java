package com.shifa.oms.auth;

/**
 * The platform user roles (Requirement 5.1): ADMIN, ACCOUNTANT, CA, SALESPERSON,
 * TEAM_LEAD, CRM_LEAD, PACKING_USER, PAYMENT_VERIFIER, POS_RECEPTIONIST, and the legacy CUSTOMER role (no
 * new accounts are created; self-registration was removed, so only old rows can carry it).
 *
 * <p>Each role maps to a Spring Security authority of the form
 * {@code ROLE_<name>} (see {@link #authority()}), so method-level checks such as
 * {@code @PreAuthorize("hasRole('ADMIN')")} line up with the persisted role.
 */
public enum Role {

    /** Full access to all management, approval, and configuration functions (Req 5.4). */
    ADMIN,

    /** Payment reconciliation and settlement functions. */
    ACCOUNTANT,

    /**
     * Chartered Accountant — accounting, taxation, and GST compliance. Read-only
     * access to the financial data (orders, reports, finance/P&L, expenses,
     * procurement, returns, reconciliation) plus the dedicated GST dashboard and
     * filing-ready GST report. Cannot approve orders, run fulfilment, or mutate
     * catalog/customer/order data beyond finance/GST (CA GST dashboard, Req 1).
     */
    CA,

    /** Order entry and reports scoped to their own orders (Req 5.5). */
    SALESPERSON,

    /**
     * A sales team lead. Read-only oversight of the salespeople assigned to them
     * (via {@code users.team_lead_id}): sees the orders punched by their team
     * (list / search / detail / invoice) and a team-scoped dashboard. Cannot
     * approve/dispatch/mutate orders or configure the system.
     */
    TEAM_LEAD,

    /**
     * CRM Lead — a strictly READ-ONLY view of the whole CRM: every lead and its
     * history, follow-ups, tasks, meetings, customers (Customer 360), team and
     * leaderboard performance, and orders. Sees the whole business (unscoped, like
     * ADMIN) but can add, edit, assign, approve or delete nothing.
     *
     * <p>Read-only is enforced twice: (1) it appears only on explicit GET
     * {@code @PreAuthorize} lists, never on a write endpoint; and (2)
     * {@link ReadOnlyRoleFilter} rejects every non-GET request from this role except
     * sign-in/refresh, changing its own password and reading its own notifications.
     * It is stored in {@code users.role VARCHAR(20)}, so it needs no migration.
     */
    CRM_LEAD,

    /** Packing / barcode-scan functions. */
    PACKING_USER,

    /**
     * Verifies the authenticity of customer payments (screenshot vs. amount) and
     * handles customer engagement, via a dedicated Payment dashboard
     * (product-audit §4.4). Cannot approve/dispatch orders.
     */
    PAYMENT_VERIFIER,

    /**
     * POS Receptionist — works the store counter. A salesperson rings up a POS
     * (store-pickup) order; the receptionist collects whatever balance is still due
     * (Cash, UPI/QR, bank transfer or any other active payment method, with the same
     * receiving-account / UTR / screenshot rules as order entry) and the order completes
     * once the amount received equals the total.
     *
     * <p>Deliberately NOT granted the general order endpoints: the order scope
     * resolver treats an unknown role as unscoped, so granting them would expose every
     * order. The role works only through the dedicated {@code /api/counter} API, which
     * returns POS orders and nothing else. Stored in {@code users.role VARCHAR(20)}
     * ({@code POS_RECEPTIONIST} is 16 characters), so it needs no migration.
     */
    POS_RECEPTIONIST,

    /**
     * Legacy customer role. No new accounts are created with it (customer
     * self-registration was removed); only old rows can still carry it.
     */
    CUSTOMER;

    /** The Spring Security authority string for this role ({@code ROLE_<name>}). */
    public String authority() {
        return "ROLE_" + name();
    }
}
