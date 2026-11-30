package com.shifa.oms.audit;

/**
 * The canonical set of audit action verbs and entity-type discriminators used
 * across the instrumented mutating operations ("operations depth" Feature 3).
 *
 * <p>Centralising the string constants keeps the trail's vocabulary consistent
 * (so the admin can reliably filter by {@code action=ORDER_APPROVED}) and avoids
 * typos scattered across the calling services.
 */
public final class AuditActions {

    private AuditActions() {
    }

    // --- Action verbs -------------------------------------------------------

    public static final String ORDER_APPROVED = "ORDER_APPROVED";
    public static final String ORDER_REJECTED = "ORDER_REJECTED";
    /** An admin cancelled an order (order-cancellation feature), with a mandatory note. */
    public static final String ORDER_CANCELLED = "ORDER_CANCELLED";
    /** An admin corrected the order's customer/address/items/discount/notes (edit-order feature). */
    public static final String ORDER_UPDATED = "ORDER_UPDATED";

    /** An admin soft-deleted an order (set active=false) — delete-order feature. */
    public static final String ORDER_DELETED = "ORDER_DELETED";

    /** An admin restored a previously soft-deleted order (set active=true). */
    public static final String ORDER_RESTORED = "ORDER_RESTORED";
    /** A packer/admin manually marked an order RTO by scanning its label (label redesign feature). */
    public static final String ORDER_MARKED_RTO = "ORDER_MARKED_RTO";
    /** A user exported the (filtered, scoped) orders list to CSV/Excel (list-export enhancement). */
    public static final String ORDERS_EXPORTED = "ORDERS_EXPORTED";
    /** An admin downloaded an analytics dataset (orders, items, customers or daily sales) as CSV. */
    public static final String ANALYTICS_EXPORTED = "ANALYTICS_EXPORTED";
    /** Payment authenticity verification decisions (product-audit §4.4). */
    public static final String PAYMENT_VERIFIED = "PAYMENT_VERIFIED";
    public static final String PAYMENT_REJECTED = "PAYMENT_REJECTED";
    /** An ADMIN corrected an order's upfront payment amount or receiving metadata. */
    public static final String ORDER_PAYMENT_CORRECTED = "ORDER_PAYMENT_CORRECTED";
    /** A POS receptionist (or an admin) collected part or all of the balance on a POS order at the counter. */
    public static final String POS_BALANCE_COLLECTED = "POS_BALANCE_COLLECTED";

    /** An ADMIN corrected the calendar date on which an order was punched. */
    public static final String ORDER_CREATED_AT_CORRECTED = "ORDER_CREATED_AT_CORRECTED";
    /** Generic per-transition audit written by the central OrderWorkflowService (Req 15.1, 15.5). */
    public static final String ORDER_STATUS_CHANGED = "ORDER_STATUS_CHANGED";

    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String USER_PASSWORD_RESET = "USER_PASSWORD_RESET";
    /** A user changed their own password (self-service, incl. the forced change after a reset). */
    public static final String USER_PASSWORD_CHANGED = "USER_PASSWORD_CHANGED";
    public static final String USER_ACTIVATED = "USER_ACTIVATED";
    public static final String USER_DEACTIVATED = "USER_DEACTIVATED";
    /** An admin turned MFA requirement on or off for a user (TOTP rollout). */
    public static final String USER_MFA_ENABLED = "USER_MFA_ENABLED";
    public static final String USER_MFA_DISABLED = "USER_MFA_DISABLED";
    /** An admin cleared a user's MFA enrollment (lost-device recovery; forces re-enroll). */
    public static final String USER_MFA_RESET = "USER_MFA_RESET";
    /** MFA enrollment and verification events; never include secret/code data. */
    public static final String USER_MFA_ENROLLMENT_STARTED = "USER_MFA_ENROLLMENT_STARTED";
    public static final String USER_MFA_ENROLLMENT_COMPLETED = "USER_MFA_ENROLLMENT_COMPLETED";
    public static final String USER_MFA_FAILED = "USER_MFA_FAILED";

    // Staff onboarding profiles + ID verification.
    public static final String STAFF_PROFILE_UPDATED = "STAFF_PROFILE_UPDATED";
    public static final String STAFF_ID_PROOF_UPLOADED = "STAFF_ID_PROOF_UPLOADED";
    public static final String STAFF_PROFILE_IMAGE_UPLOADED = "STAFF_PROFILE_IMAGE_UPLOADED";
    public static final String STAFF_PROFILE_CHANGE_REQUESTED = "STAFF_PROFILE_CHANGE_REQUESTED";
    public static final String STAFF_PROFILE_CHANGE_APPROVED = "STAFF_PROFILE_CHANGE_APPROVED";
    public static final String STAFF_PROFILE_CHANGE_REJECTED = "STAFF_PROFILE_CHANGE_REJECTED";
    public static final String STAFF_VERIFIED = "STAFF_VERIFIED";
    public static final String STAFF_VERIFICATION_REJECTED = "STAFF_VERIFICATION_REJECTED";

    public static final String SETTINGS_UPDATED = "SETTINGS_UPDATED";

    public static final String STOCK_RESTOCKED = "STOCK_RESTOCKED";
    public static final String STOCK_ADJUSTED = "STOCK_ADJUSTED";

    // LEGACY coupon actions: the coupon module was removed; these codes are kept
    // only so historical audit rows still resolve. Do not use for new events.
    public static final String COUPON_CREATED = "COUPON_CREATED";
    public static final String COUPON_UPDATED = "COUPON_UPDATED";
    public static final String COUPON_DEACTIVATED = "COUPON_DEACTIVATED";

    // Returns / refunds / RTO workflow ("operations depth" Feature 1).
    public static final String RETURN_CREATED = "RETURN_CREATED";
    public static final String RETURN_APPROVED = "RETURN_APPROVED";
    public static final String RETURN_REJECTED = "RETURN_REJECTED";
    public static final String RETURN_REFUNDED = "RETURN_REFUNDED";

    // Bulk product CSV import ("operations depth" Feature 2).
    public static final String PRODUCTS_IMPORTED = "PRODUCTS_IMPORTED";

    // Courier COD remittance CSV import & auto-match (enhancement).
    public static final String COD_REMITTANCE_IMPORTED = "COD_REMITTANCE_IMPORTED";

    // Settlement batch imports and suspense resolution (V98).
    public static final String SETTLEMENT_BATCH_IMPORTED = "SETTLEMENT_BATCH_IMPORTED";
    public static final String SETTLEMENT_SUSPENSE_RESOLVED = "SETTLEMENT_SUSPENSE_RESOLVED";

    // Procurement: suppliers + purchase orders (Feature C2).
    public static final String SUPPLIER_CREATED = "SUPPLIER_CREATED";
    public static final String PO_CREATED = "PO_CREATED";
    public static final String PO_RECEIVED = "PO_RECEIVED";
    public static final String PO_CANCELLED = "PO_CANCELLED";

    // Finance: expenses (Feature C3).
    public static final String EXPENSE_ADDED = "EXPENSE_ADDED";
    public static final String EXPENSE_DELETED = "EXPENSE_DELETED";

    // Lead management & sales pipeline (Lead Management feature).
    public static final String LEAD_CAPTURED = "LEAD_CAPTURED";
    public static final String LEAD_STATUS_CHANGED = "LEAD_STATUS_CHANGED";
    public static final String LEAD_FOLLOW_UP_SET = "LEAD_FOLLOW_UP_SET";
    public static final String LEAD_CONVERTED = "LEAD_CONVERTED";
    /** A lead was (re)assigned to a different owner (CRM expansion Req 1). */
    public static final String LEAD_ASSIGNED = "LEAD_ASSIGNED";
    /** A tag/call-disposition was added to a lead (CRM expansion Req 4). */
    public static final String LEAD_TAG_ADDED = "LEAD_TAG_ADDED";
    /** A tag/call-disposition was removed from a lead (CRM expansion Req 4). */
    public static final String LEAD_TAG_REMOVED = "LEAD_TAG_REMOVED";
    /** A batch of leads was bulk-imported from a CSV/Excel upload (CRM expansion Req 2). */
    public static final String LEAD_IMPORTED = "LEAD_IMPORTED";

    /** A nightly/on-demand statistical-insights computation run (statistical-insights-engine). */
    public static final String INSIGHTS_COMPUTED = "INSIGHTS_COMPUTED";

    // Customer records & internal CRM depth (FEATURE-ROADMAP §1).
    public static final String CUSTOMER_NOTE_ADDED = "CUSTOMER_NOTE_ADDED";
    public static final String CUSTOMER_TAG_ADDED = "CUSTOMER_TAG_ADDED";
    public static final String CUSTOMER_TAG_REMOVED = "CUSTOMER_TAG_REMOVED";

    // Staff announcement banners (FEATURE-ROADMAP §8.4).
    public static final String ANNOUNCEMENT_CREATED = "ANNOUNCEMENT_CREATED";
    public static final String ANNOUNCEMENT_UPDATED = "ANNOUNCEMENT_UPDATED";
    public static final String ANNOUNCEMENT_DELETED = "ANNOUNCEMENT_DELETED";

    // Sales targets & incentives (FEATURE-ROADMAP §6.1).
    public static final String SALES_TARGET_SET = "SALES_TARGET_SET";

    // Admin report recipients (V111).
    /** An admin added an extra address that receives the admin report emails. */
    public static final String REPORT_RECIPIENT_ADDED = "REPORT_RECIPIENT_ADDED";
    /** An admin paused or resumed an extra report address. */
    public static final String REPORT_RECIPIENT_UPDATED = "REPORT_RECIPIENT_UPDATED";
    /** An admin removed an extra report address. */
    public static final String REPORT_RECIPIENT_REMOVED = "REPORT_RECIPIENT_REMOVED";
    /** An admin sent the morning report by hand ("Send now") to chosen recipients. */
    public static final String REPORT_SENT_MANUALLY = "REPORT_SENT_MANUALLY";

    // Daily sales incentive rules (V108).
    /** An admin saved a new version of the daily incentive slabs (or switched them off). */
    public static final String INCENTIVE_RULES_UPDATED = "INCENTIVE_RULES_UPDATED";
    /** An admin downloaded a daily sales / incentive report. */
    public static final String INCENTIVE_REPORT_EXPORTED = "INCENTIVE_REPORT_EXPORTED";
    /** An admin or salesperson downloaded the complete sales leaderboard. */
    public static final String LEADERBOARD_EXPORTED = "LEADERBOARD_EXPORTED";
    /** An admin downloaded the team-wise sales report (Excel or PDF). */
    public static final String TEAMS_OVERVIEW_EXPORTED = "TEAMS_OVERVIEW_EXPORTED";

    // QuikShipX courier integration.
    /** An order was published to QuikShipX (create-order → their Pending section). */
    public static final String QUIKSHIPX_PUBLISHED = "QUIKSHIPX_PUBLISHED";

    /** An admin moved an order whose QuikShip shipment failed to in-house (Ishika Enterprise) delivery. */
    public static final String ORDER_REROUTED_IN_HOUSE = "ORDER_REROUTED_IN_HOUSE";
    /** An order's QuikShipX status was mirrored to Confirmed on admin approval. */
    public static final String QUIKSHIPX_CONFIRMED = "QUIKSHIPX_CONFIRMED";
    /** A QuikShipX tracking id (AWB) + label were allotted for an order. */
    public static final String QUIKSHIPX_TRACKING_ALLOTTED = "QUIKSHIPX_TRACKING_ALLOTTED";
    /** A QuikShipX shipment cancellation was requested so the courier aborts pickup (order-cancellation feature). */
    public static final String QUIKSHIPX_CANCELLED = "QUIKSHIPX_CANCELLED";
    /** An admin manually attached a courier name + AWB to an order (assign-courier-early enhancement). */
    public static final String COURIER_MANUALLY_ASSIGNED = "COURIER_MANUALLY_ASSIGNED";

    // Customizable WhatsApp message templates (V44).
    public static final String WHATSAPP_TEMPLATE_CREATED = "WHATSAPP_TEMPLATE_CREATED";
    public static final String WHATSAPP_TEMPLATE_UPDATED = "WHATSAPP_TEMPLATE_UPDATED";
    public static final String WHATSAPP_TEMPLATE_DELETED = "WHATSAPP_TEMPLATE_DELETED";

    /** A portal-ready GSTR-1 return export (CSV bundle / portal JSON) — GST filing compliance (Req 13.3). */
    public static final String GSTR1_EXPORTED = "GSTR1_EXPORTED";

    // GST returns & filing lifecycle (gst-returns-filing, Reqs 1.3, 1.4, 2.4, 10.2).
    /** A return period/type was marked prepared (NOT_STARTED → PREPARED). */
    public static final String GST_RETURN_PREPARED = "GST_RETURN_PREPARED";
    /** A return period/type was filed (PREPARED → FILED) with an immutable snapshot captured. */
    public static final String GST_RETURN_FILED = "GST_RETURN_FILED";
    /** A filed return period/type was reopened by an ADMIN/CA (FILED → PREPARED), prior snapshot retained. */
    public static final String GST_RETURN_REOPENED = "GST_RETURN_REOPENED";
    /** A post-filing correction was detected against a Filed_Period and routed/held (Reqs 3.1–3.8, 10.2). */
    public static final String GST_AMENDMENT_DETECTED = "GST_AMENDMENT_DETECTED";
    /** A CA created, edited, or resolved a return amendment (manual-review resolution) — Reqs 3.5, 3.7. */
    public static final String GST_AMENDMENT_REVIEWED = "GST_AMENDMENT_REVIEWED";

    // General Ledger / double-entry vouchers (general-ledger-accounting, Req 15.1, 15.2).
    /** A double-entry voucher was posted to the General Ledger (Req 15.1). */
    public static final String VOUCHER_POSTED = "VOUCHER_POSTED";
    /** A posted voucher was reversed by a balancing reversing voucher (Req 15.2). */
    public static final String VOUCHER_REVERSED = "VOUCHER_REVERSED";

    // Platform review 2026-11-28: sensitive actions that previously left no audit entry.
    /** An admin started a database backup by hand. */
    public static final String BACKUP_RUN = "BACKUP_RUN";
    /** An admin downloaded a database backup archive (a full copy of the data). */
    public static final String BACKUP_DOWNLOADED = "BACKUP_DOWNLOADED";
    /** An accountant or admin marked a courier COD / claim receivable settled. */
    public static final String RECEIVABLE_SETTLED = "RECEIVABLE_SETTLED";
    /** A user downloaded a report as Excel or PDF from the Reports page. */
    public static final String REPORT_EXPORTED = "REPORT_EXPORTED";
    /** An admin downloaded a salesperson performance report (it carries personal data). */
    public static final String PERFORMANCE_EXPORTED = "PERFORMANCE_EXPORTED";
    /** An admin created a product. */
    public static final String PRODUCT_CREATED = "PRODUCT_CREATED";
    /** An admin changed a product (price, tax, visibility, stock settings). */
    public static final String PRODUCT_UPDATED = "PRODUCT_UPDATED";
    /** An admin sent the daily report by hand through the admin endpoint. */
    public static final String DAILY_REPORT_RUN = "DAILY_REPORT_RUN";
    /** An admin sent a test email. */
    public static final String MAIL_TEST_SENT = "MAIL_TEST_SENT";
    /** The retention job removed the detailed audit trail of orders delivered more than the retention period ago. */
    public static final String AUDIT_TRAIL_PURGED = "AUDIT_TRAIL_PURGED";
    /** The nightly job rebuilt the sales summary tables. */
    public static final String SALES_SUMMARY_REBUILT = "SALES_SUMMARY_REBUILT";

    // --- Entity types -------------------------------------------------------
    public static final String ENTITY_BACKUP = "BACKUP";
    public static final String ENTITY_MAIL = "MAIL";
    public static final String ENTITY_RETENTION = "RETENTION";

    public static final String ENTITY_ORDER = "ORDER";
    public static final String ENTITY_ANALYTICS = "ANALYTICS";
    public static final String ENTITY_RECEIVABLE = "RECEIVABLE";
    public static final String ENTITY_USER = "USER";
    public static final String ENTITY_SETTINGS = "SETTINGS";
    public static final String ENTITY_INCENTIVE_RULES = "INCENTIVE_RULES";
    public static final String ENTITY_REPORT_RECIPIENT = "REPORT_RECIPIENT";
    public static final String ENTITY_REPORT = "REPORT";
    public static final String ENTITY_PRODUCT = "PRODUCT";
    // LEGACY: coupon module removed; kept for historical audit rows.
    public static final String ENTITY_COUPON = "COUPON";
    public static final String ENTITY_RETURN = "RETURN";
    public static final String ENTITY_SUPPLIER = "SUPPLIER";
    public static final String ENTITY_PURCHASE_ORDER = "PURCHASE_ORDER";
    public static final String ENTITY_EXPENSE = "EXPENSE";
    public static final String ENTITY_LEAD = "LEAD";
    public static final String ENTITY_INSIGHT = "INSIGHT";
    public static final String ENTITY_CUSTOMER = "CUSTOMER";
    public static final String ENTITY_ANNOUNCEMENT = "ANNOUNCEMENT";
    public static final String ENTITY_SALES_TARGET = "SALES_TARGET";
    public static final String ENTITY_WHATSAPP_TEMPLATE = "WHATSAPP_TEMPLATE";
    /** GST filing/return artifacts (e.g. a GSTR-1 export) — GST filing compliance. */
    public static final String ENTITY_GST = "GST";
    /** A General Ledger double-entry voucher (general-ledger-accounting). */
    public static final String ENTITY_VOUCHER = "VOUCHER";
    public static final String ENTITY_SETTLEMENT_BATCH = "SETTLEMENT_BATCH";
    public static final String ENTITY_SETTLEMENT_LINE = "SETTLEMENT_LINE";
}
