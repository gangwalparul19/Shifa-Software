package com.shifa.oms.platform.retention;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Housekeeping for the detailed, per-order audit trail.
 *
 * <p><strong>Rule (the client's decision, 2026-11-28):</strong> once an order has been delivered for
 * {@code days-after-delivery} days (3 by default), the detailed audit rows for that order are
 * deleted. "Delivered" means the order is now Delivered, COD Collected or Closed, and the date is the
 * latest time it moved into one of those statuses.
 *
 * <p>What is removed for such an order:
 * <ul>
 *   <li>its {@code audit_events} rows, EXCEPT the actions on the keep list (money and accounting
 *       corrections, deletion and restore, and counter collections), which stay for good;</li>
 *   <li>its finished outbox rows (status SENT or SKIPPED) except ledger postings;</li>
 *   <li>its in-app notifications.</li>
 * </ul>
 *
 * <p>What is never touched: the order, its status history, payments, receivables, vouchers, invoice
 * number, the correction/deletion record tables, FAILED or PENDING outbox rows (they may still need
 * attention) and anything belonging to an order that is not delivered (returned, rejected, open) or
 * that an admin has deleted.
 *
 * <p>Each processed order is stamped with {@code orders.audit_purged_at}, so it is looked at once.
 * The work is done in small batches so a first run over years of history cannot hold locks for long.
 */
@Service
public class OrderAuditRetentionService {

    private static final Logger log = LoggerFactory.getLogger(OrderAuditRetentionService.class);

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int BATCH_SIZE = 500;
    /** At most this many batches per run (250,000 orders); the next run continues. */
    private static final int MAX_BATCHES_PER_RUN = 500;

    /** A delivered order's final statuses. Kept as literals in the SQL so the query stays index-friendly. */
    private static final String DELIVERED_STATUSES = "('DELIVERED','COD_COLLECTED','CLOSED')";

    /** What one run removed. */
    public record Result(int ordersProcessed, int auditRows, int outboxRows, int notificationRows) {
        static Result empty() {
            return new Result(0, 0, 0, 0);
        }
    }

    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean enabled;
    private final int daysAfterDelivery;
    private final Set<String> keepActions;

    @Autowired
    public OrderAuditRetentionService(
            JdbcTemplate jdbc,
            AuditService auditService,
            PlatformTransactionManager transactionManager,
            @Value("${app.retention.order-audit.enabled:true}") boolean enabled,
            @Value("${app.retention.order-audit.days-after-delivery:3}") int daysAfterDelivery,
            @Value("${app.retention.order-audit.keep-actions:}") List<String> keepActions) {
        this(jdbc, auditService, new TransactionTemplate(transactionManager), enabled, daysAfterDelivery,
                keepActions, Clock.system(BUSINESS_ZONE));
    }

    /** Test constructor: a fixed clock and a transaction template the test controls. */
    OrderAuditRetentionService(JdbcTemplate jdbc, AuditService auditService, TransactionTemplate transactions,
                               boolean enabled, int daysAfterDelivery, List<String> keepActions, Clock clock) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.transactions = transactions;
        this.enabled = enabled;
        this.daysAfterDelivery = Math.max(1, daysAfterDelivery);
        Set<String> keep = new LinkedHashSet<>();
        if (keepActions != null) {
            for (String action : keepActions) {
                if (action != null && !action.isBlank()) {
                    keep.add(action.trim());
                }
            }
        }
        this.keepActions = Collections.unmodifiableSet(keep);
        this.clock = clock;
    }

    /** Nightly entry point. Never throws: a failed clean-up must not disturb anything else. */
    @Scheduled(cron = "${app.retention.order-audit.cron:0 45 2 * * *}", zone = "Asia/Kolkata")
    public void scheduledRun() {
        if (!enabled) {
            return;
        }
        try {
            purgeOnce();
        } catch (RuntimeException e) {
            log.warn("Order audit retention run failed: {}", e.getMessage(), e);
        }
    }

    /**
     * Cleans up every eligible order (in batches) and records one audit entry saying how much was
     * removed. Returns what was removed.
     */
    public Result purgeOnce() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime cutoff = now.minusDays(daysAfterDelivery);
        int orders = 0;
        int audits = 0;
        int outbox = 0;
        int notifications = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<Long> ids = eligibleOrderIds(cutoff);
            if (ids.isEmpty()) {
                break;
            }
            Result done = purgeBatch(ids, now);
            orders += done.ordersProcessed();
            audits += done.auditRows();
            outbox += done.outboxRows();
            notifications += done.notificationRows();
        }
        if (orders > 0) {
            log.info("Order audit retention: cleaned {} delivered orders ({} audit rows, {} outbox rows, {} notifications).",
                    orders, audits, outbox, notifications);
            auditService.record(null, "SYSTEM", AuditActions.AUDIT_TRAIL_PURGED, AuditActions.ENTITY_RETENTION,
                    "order-audit", "Removed the detailed audit trail of " + orders + " orders delivered more than "
                            + daysAfterDelivery + " days ago (" + audits + " audit rows, " + outbox
                            + " finished outbox rows, " + notifications + " notifications)");
        }
        return new Result(orders, audits, outbox, notifications);
    }

    /** Orders delivered before {@code cutoff} whose trail has not been cleaned yet (oldest first). */
    List<Long> eligibleOrderIds(LocalDateTime cutoff) {
        return jdbc.queryForList(
                "SELECT o.id FROM orders o"
                        + " WHERE o.active = 1 AND o.audit_purged_at IS NULL"
                        + "   AND o.order_status IN " + DELIVERED_STATUSES
                        + "   AND (SELECT MAX(h.changed_at) FROM status_history h"
                        + "         WHERE h.order_id = o.id AND h.to_status IN " + DELIVERED_STATUSES + ") < ?"
                        + " ORDER BY o.id LIMIT " + BATCH_SIZE,
                Long.class, cutoff);
    }

    private Result purgeBatch(List<Long> ids, LocalDateTime now) {
        Result result = transactions == null
                ? deleteRows(ids, now)
                : transactions.execute(status -> deleteRows(ids, now));
        return result == null ? Result.empty() : result;
    }

    private Result deleteRows(List<Long> ids, LocalDateTime now) {
        String marks = String.join(",", Collections.nCopies(ids.size(), "?"));

        // audit_events.entity_id is text; pass the ids as text so the index on (entity_type, entity_id) is used.
        List<Object> auditArgs = new ArrayList<>();
        ids.forEach(id -> auditArgs.add(String.valueOf(id)));
        StringBuilder auditSql = new StringBuilder(
                "DELETE FROM audit_events WHERE entity_type = 'ORDER' AND entity_id IN (" + marks + ")");
        if (!keepActions.isEmpty()) {
            auditSql.append(" AND action NOT IN (")
                    .append(String.join(",", Collections.nCopies(keepActions.size(), "?")))
                    .append(')');
            auditArgs.addAll(keepActions);
        }
        int audits = jdbc.update(auditSql.toString(), auditArgs.toArray());

        // Ledger postings are accounting events: leave them. PENDING/FAILED rows may still need attention.
        int outbox = jdbc.update(
                "DELETE FROM outbox WHERE aggregate_type = 'ORDER' AND aggregate_id IN (" + marks + ")"
                        + " AND status IN ('SENT','SKIPPED') AND event_type <> 'LEDGER_POST'",
                ids.toArray());

        int notifications = jdbc.update(
                "DELETE FROM admin_notifications WHERE order_id IN (" + marks + ")", ids.toArray());

        // updated_at = updated_at keeps the column's ON UPDATE CURRENT_TIMESTAMP from changing it:
        // a clean-up is not an edit of the order.
        List<Object> stampArgs = new ArrayList<>();
        stampArgs.add(now);
        stampArgs.addAll(ids);
        jdbc.update("UPDATE orders SET audit_purged_at = ?, updated_at = updated_at WHERE id IN (" + marks + ")",
                stampArgs.toArray());

        return new Result(ids.size(), audits, outbox, notifications);
    }
}
