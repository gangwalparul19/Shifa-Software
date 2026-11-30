package com.shifa.oms.platform.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * A transactional-outbox row, mapped to the {@code outbox} table (design:
 * "outbox (integration reliability)").
 *
 * <p>Rows are written in the <em>same</em> transaction as the domain change that
 * produced them, so a persisted event and its triggering state change commit (or
 * roll back) together. A row starts {@code PENDING}; a later drainer/consumer
 * (task 14 for integrations, task 19 for the admin SSE stream) picks it up and
 * marks it {@code SENT}/{@code FAILED}.
 *
 * <p><strong>Packing use (task 12).</strong> When an order becomes {@code Packed}
 * the packing flow writes an {@code ORDER_PACKED} event here (aggregate
 * {@code ORDER} / the order id). Task 19 consumes these rows to raise the
 * real-time admin "order packed" notification (Req 11.2) — and because the row
 * survives even when no admin is connected, nothing is lost.
 *
 * <p>The {@code payload} is a JSON object (MySQL {@code JSON} column) mapped via
 * Hibernate's {@link SqlTypes#JSON} so consumers get structured context without
 * re-loading the aggregate; {@code aggregate_id} still points at the order for a
 * full lookup.
 */
@Entity
@Table(name = "outbox")
public class OutboxEvent {

    /** Aggregate type discriminator for order-scoped events. */
    public static final String AGGREGATE_ORDER = "ORDER";

    /** Event type emitted when an order is scanned to {@code Packed} (Req 11.2). */
    public static final String EVENT_ORDER_PACKED = "ORDER_PACKED";

    /**
     * Event type emitted when a salesperson punches a new order that lands in the
     * admin approval queue ({@code Pending_Admin_Approval}), so admins get a
     * real-time "order needs approval" nudge over the SSE stream. Its payload
     * carries the order id/code, customer name, and total; the frontend routes a
     * toast click through to the approval queue. Aggregate {@code ORDER}.
     */
    public static final String EVENT_ORDER_AWAITING_APPROVAL = "ORDER_AWAITING_APPROVAL";

    /**
     * Event type emitted when an order is punched, so the QuikShipX drainer can
     * create the shipment out-of-band (QuikShipX create-order → their Pending
     * section). Its payload carries the order id/code; the drainer reloads the
     * aggregate. Only published when the QuikShipX integration is enabled.
     */
    public static final String EVENT_QUIKSHIPX_CREATE = "QUIKSHIPX_CREATE";

    /**
     * Event type emitted when an order is admin-approved, so the QuikShipX drainer
     * can mirror the shipment status to Confirmed (and, once QuikShipX documents a
     * confirm endpoint, push it). Payload carries the order id/code.
     */
    public static final String EVENT_QUIKSHIPX_CONFIRM = "QUIKSHIPX_CONFIRM";

    /**
     * Event type emitted after an order is confirmed, so the QuikShipX drainer
     * allots a tracking id (AWB) + label via {@code allot-tracking-id} out-of-band
     * (their Confirmed → Tracking ID Assigned). Decoupled from confirm so the
     * Confirmed status sticks and the allot retries independently. Idempotent.
     */
    public static final String EVENT_QUIKSHIPX_ALLOT = "QUIKSHIPX_ALLOT";

    /**
     * Event type emitted when an order becomes {@code Packed} so the courier
     * drainer can request an AWB + shipping label out-of-band (Req 12.1). Its
     * payload carries the order id/code; the drainer reloads the aggregate.
     */
    public static final String EVENT_COURIER_ASSIGN = "COURIER_ASSIGN";

    /**
     * Event type emitted when a courier assignment fails/timeouts so the admin is
     * notified while the order retains {@code Packed} (Req 12.4). Consumed by the
     * admin SSE stream (task 19).
     */
    public static final String EVENT_COURIER_ASSIGN_FAILED = "COURIER_ASSIGN_FAILED";

    /**
     * Event type emitted ONCE when a QuikShip courier order's shipment is first flagged as failed
     * (create, confirm, tracking-id or courier-assignment step), so the admin is told straight away
     * and can move the order to in-house delivery from the Shipping failures page. Consumed by the
     * admin SSE stream (live toast) and written to the admin bell.
     */
    public static final String EVENT_SHIPMENT_FAILED = "SHIPMENT_FAILED";

    /**
     * Event type emitted when an order becomes {@code Redispatch} and a claim
     * receivable is recorded, so the admin is told to file a claim (Req 17.4).
     */
    public static final String EVENT_CLAIM_FILED_REQUIRED = "CLAIM_FILED_REQUIRED";

    /** Event type emitted whenever a courier update changes an order's status (Req 13.3). */
    public static final String EVENT_ORDER_STATUS_CHANGED = "ORDER_STATUS_CHANGED";

    /**
     * Event type emitted when payment verification changes, so payment and
     * approval queues can refresh without waiting for a manual reload.
     */
    public static final String EVENT_PAYMENT_VERIFICATION_CHANGED = "PAYMENT_VERIFICATION_CHANGED";

    /**
     * Event type emitted when the POS counter queue changes (a POS order with a balance was
     * rung up, a balance was collected, or an order was released), so the receptionist's list
     * refreshes by itself. 21 characters; the {@code outbox.event_type} column is 40.
     */
    public static final String EVENT_COUNTER_QUEUE_CHANGED = "COUNTER_QUEUE_CHANGED";

    /**
     * Event type emitted when an order reaches a customer-facing lifecycle state
     * (Dispatched / Out_For_Delivery / Delivered / RTO / Redispatch) so the
     * WhatsApp drainer can send the pre-approved template message out-of-band
     * (Req 14.1, 14.2). Its payload carries the resolved template name and
     * ordered parameters, so the drainer never re-loads the aggregate.
     */
    public static final String EVENT_WHATSAPP_NOTIFY = "WHATSAPP_NOTIFY";

    /**
     * Event type emitted when a WhatsApp send fails after its retries are
     * exhausted, so the admin is notified and the order is flagged for review
     * (Req 14.4). Consumed by the admin SSE stream (task 19), mirroring
     * {@code COURIER_ASSIGN_FAILED}.
     */
    public static final String EVENT_WHATSAPP_FAILED = "WHATSAPP_FAILED";

    /**
     * Event type emitted when an order reaches a customer milestone
     * (Approved / Dispatched / Delivered) that warrants a customer email
     * (Req 7.2, 10.7, 11.4, 13.5, 13.6). Its payload carries the resolved
     * recipient, subject, and plain-text body, so the {@code EmailOutboxDrainer}
     * sends without re-loading the order aggregate. Mirrors
     * {@link #EVENT_WHATSAPP_NOTIFY}.
     */
    public static final String EVENT_EMAIL_NOTIFY = "EMAIL_NOTIFY";

    /**
     * Event type emitted when a customer email send fails after its retries are
     * exhausted, so the admin is notified and the order flagged for review
     * (Req 14.5). Consumed by the admin notifications center, mirroring
     * {@link #EVENT_WHATSAPP_FAILED}.
     */
    public static final String EVENT_EMAIL_FAILED = "EMAIL_FAILED";

    /**
     * Aggregate type discriminator for platform/system-scoped events that are not
     * tied to an order (e.g. a scheduled backup run).
     */
    public static final String AGGREGATE_SYSTEM = "SYSTEM";

    /** Aggregate type discriminator for product-scoped events (e.g. low stock). */
    public static final String AGGREGATE_PRODUCT = "PRODUCT";

    /** Aggregate type discriminator for lead-scoped events (e.g. follow-up due). */
    public static final String AGGREGATE_LEAD = "LEAD";

    /**
     * Aggregate type discriminator for General-Ledger auto-posting events. The
     * aggregate id is the source document's id; the concrete source type
     * (ORDER / PURCHASE_ORDER / EXPENSE / PAYMENT) and id are carried on the
     * payload so the {@code LedgerPostingDrainer} can derive the voucher without
     * re-deriving them from the aggregate id alone.
     */
    public static final String AGGREGATE_LEDGER_SOURCE = "LEDGER_SOURCE";

    /**
     * Event type emitted (in the source module's own committed transaction) when
     * a sales order, purchase bill, expense, or payment/receipt is recorded, so
     * the General Ledger can post the balanced double-entry voucher out-of-band
     * (Reqs 8.1, 9.1, 10.1, 11.1, 11.2). Its payload carries {@code sourceType}
     * (ORDER / PURCHASE_ORDER / EXPENSE / PAYMENT) and {@code sourceId}; the
     * {@code LedgerPostingDrainer} consumes {@code PENDING} rows of this type,
     * builds + posts the voucher, and never touches the source aggregate (Req
     * 17.4). Idempotency is enforced at the destination (unique voucher source
     * key), so a re-delivery or double publish is safe (Reqs 8.4, 9.3, 10.3,
     * 11.4).
     */
    public static final String EVENT_LEDGER_POST = "LEDGER_POST";

    /**
     * Event type emitted by the {@code FollowUpReminderJob} when a non-terminal
     * lead's follow-up date is due, so an in-app reminder is delivered to the
     * lead owner (design &sect;Follow-up Reminders). Its aggregate is
     * {@link #AGGREGATE_LEAD} with the lead id.
     */
    public static final String EVENT_LEAD_FOLLOW_UP_DUE = "LEAD_FOLLOW_UP_DUE";

    /** Aggregate type discriminator for task-scoped events (CRM expansion Req 8). */
    public static final String AGGREGATE_TASK = "TASK";

    /** Aggregate type discriminator for meeting-scoped events (CRM expansion Req 9). */
    public static final String AGGREGATE_MEETING = "MEETING";

    /**
     * Event type emitted by the {@code TaskReminderJob} when an open task is due,
     * so an in-app reminder is delivered to the task owner (CRM expansion Req
     * 8.4, 15.2). Aggregate {@link #AGGREGATE_TASK} with the task id.
     */
    public static final String EVENT_TASK_DUE = "TASK_DUE";

    /**
     * Event type emitted by the {@code MeetingReminderJob} when a scheduled
     * meeting is upcoming, so an in-app reminder is delivered to the meeting
     * owner (CRM expansion Req 9.3, 15.2). Aggregate {@link #AGGREGATE_MEETING}.
     */
    public static final String EVENT_MEETING_UPCOMING = "MEETING_UPCOMING";

    /**
     * Event type emitted by the {@code MissedFollowUpJob} when a due, reminded
     * lead follow-up received no action within the grace window, so the assignee
     * is notified and the team lead/admin escalated (CRM expansion Req 10.4,
     * 15.2). Aggregate {@link #AGGREGATE_LEAD} with the lead id.
     */
    public static final String EVENT_LEAD_FOLLOW_UP_MISSED = "LEAD_FOLLOW_UP_MISSED";

    /**
     * Event type emitted when a stock decrement drives a tracked product into the
     * low-stock (or out-of-stock) band, so the admin is notified to restock.
     * Consumed by the admin SSE stream, mirroring the other admin notifications;
     * its aggregate is {@link #AGGREGATE_PRODUCT} with the product id.
     */
    public static final String EVENT_LOW_STOCK = "LOW_STOCK";

    /**
     * Event type emitted when a scheduled database backup fails (dump, gzip, or
     * upload error), so the admin is notified of the backup failure (Req 24.2).
     * Consumed by the admin SSE stream (task 19), mirroring the other
     * {@code *_FAILED} admin notifications. Its aggregate is
     * {@link #AGGREGATE_SYSTEM} (with the {@code backup_runs} row id as the
     * aggregate id) because a backup is not order-scoped.
     */
    public static final String EVENT_BACKUP_FAILED = "BACKUP_FAILED";

    /**
     * Event type emitted for each notifiable (WARNING/DANGER) statistical insight
     * produced by a computation run, so the admin is alerted
     * (statistical-insights-engine, design §Reuse). Its aggregate is
     * {@link #AGGREGATE_SYSTEM} (with the persisted insight id as the aggregate
     * id) because an insight is not order-scoped; the returned event's id is used
     * as the de-dup {@code sourceEventId} of the staff notification it drives.
     */
    public static final String EVENT_INSIGHT_ALERT = "INSIGHT_ALERT";

    /** Delivery status for a freshly written, not-yet-consumed event. */
    public static final String STATUS_PENDING = "PENDING";

    /** Delivery status for an event whose side effect completed successfully. */
    public static final String STATUS_SENT = "SENT";

    /** Delivery status for an event whose retries were exhausted. */
    public static final String STATUS_FAILED = "FAILED";

    /**
     * Delivery status for an event that was deliberately never sent (for example a customer email
     * queued before the admin switched customer emails off). Terminal: it is never retried.
     */
    public static final String STATUS_SKIPPED = "SKIPPED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "aggregate_type", nullable = false, length = 40)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private Long aggregateId;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "json")
    private Map<String, Object> payload;

    @Column(name = "status", nullable = false, length = 20)
    private String status = STATUS_PENDING;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Identifier of the process currently leasing this pending event. */
    @Column(name = "lease_owner", length = 128)
    private String leaseOwner;

    /** Opaque fencing token for the current lease. */
    @Column(name = "lease_token", length = 64)
    private String leaseToken;

    /** Lease expiry; an expired lease can be claimed by another worker. */
    @Column(name = "lease_until")
    private LocalDateTime leaseUntil;

    protected OutboxEvent() {
        // Required by JPA.
    }

    public OutboxEvent(String aggregateType, Long aggregateId, String eventType, Map<String, Object> payload) {
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.status = STATUS_PENDING;
    }

    /**
     * Marks this event delivered: status {@code SENT}, attempt count incremented,
     * error cleared, no further attempt scheduled.
     */
    public void markSent() {
        this.attempts += 1;
        this.status = STATUS_SENT;
        this.lastError = null;
        this.nextAttemptAt = null;
    }

    /**
     * Records a failed delivery attempt while retries remain: status stays
     * {@code PENDING}, attempts is incremented, the error is retained, and the
     * next attempt is scheduled at {@code nextAttemptAt} (backoff).
     */
    public void recordRetry(String error, LocalDateTime nextAttemptAt) {
        this.attempts += 1;
        this.status = STATUS_PENDING;
        this.lastError = truncate(error);
        this.nextAttemptAt = nextAttemptAt;
    }

    /**
     * Marks this event permanently failed after exhausting retries: status
     * {@code FAILED}, attempts incremented, the error retained, no further
     * attempt scheduled (Req 12.4 tracks {@code last_error}).
     */
    public void markFailed(String error) {
        this.attempts += 1;
        this.status = STATUS_FAILED;
        this.lastError = truncate(error);
        this.nextAttemptAt = null;
    }

    /**
     * Marks an event deliberately superseded so a consumer never retries it.
     */
    public void markSkipped(String reason) {
        this.status = STATUS_SKIPPED;
        this.lastError = truncate(reason);
        this.nextAttemptAt = null;
        clearLease();
    }

    /**
     * Re-queues a (typically {@code FAILED}) event for a fresh delivery attempt:
     * status back to {@code PENDING}, attempts reset to 0, error cleared, and due
     * immediately. Used by the self-healing re-drive so a transiently-failed
     * integration event (e.g. a courier API that briefly returned HTTP 500) gets
     * the full retry ladder again once the dependency recovers.
     */
    public void requeue() {
        this.status = STATUS_PENDING;
        this.attempts = 0;
        this.lastError = null;
        this.nextAttemptAt = null;
        clearLease();
    }

    /**
     * Records the lease returned by the atomic claim transaction. The drainer does
     * not persist this object through JPA after claiming; completion is fenced by
     * the token in the repository update.
     */
    void claim(String owner, String token, LocalDateTime until) {
        this.leaseOwner = owner;
        this.leaseToken = token;
        this.leaseUntil = until;
    }

    /** Clears local lease metadata after a successful fenced completion. */
    void clearLease() {
        this.leaseOwner = null;
        this.leaseToken = null;
        this.leaseUntil = null;
    }

    public String getLeaseOwner() {
        return leaseOwner;
    }

    public String getLeaseToken() {
        return leaseToken;
    }

    public LocalDateTime getLeaseUntil() {
        return leaseUntil;
    }

    private static String truncate(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 1000 ? error.substring(0, 1000) : error;
    }

    public Long getId() {
        return id;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public Long getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    public String getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
