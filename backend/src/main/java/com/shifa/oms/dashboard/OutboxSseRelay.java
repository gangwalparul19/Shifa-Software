package com.shifa.oms.dashboard;

import com.shifa.oms.auth.Role;
import com.shifa.oms.platform.outbox.OutboxEvent;
import com.shifa.oms.platform.outbox.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Relays persisted operational outbox rows to connected staff over SSE, and
 * periodically pushes live stats + activity counts (Req 11.2, 13.3, 17.4,
 * 19.5, 19.6).
 *
 * <p><strong>Post-commit delivery.</strong> Notifications are written to the
 * {@code outbox} table in the <em>same</em> transaction as the domain change
 * that produced them (packing scan, courier status change, claim filing, courier
 * assignment failure, WhatsApp failure). This scheduled relay reads only
 * <em>committed</em> {@code PENDING} rows, so it is inherently post-commit &mdash;
 * the dashboard never shows a change that was later rolled back.
 *
 * <p><strong>Nothing lost when no eligible queue user is connected.</strong> The
 * relay only marks a row {@code SENT} after it has actually been broadcast. While an
 * ADMIN is connected it relays every type; with no admin online it relays only the
 * queue-refresh signal that a connected PAYMENT_VERIFIER (payment queue) or
 * POS_RECEPTIONIST (counter list) can actually receive, so an admin-only event is never
 * marked sent to nobody. Rows nobody can receive stay {@code PENDING} and are relayed as
 * soon as an eligible user connects.
 *
 * <p>The relay handles exactly the admin-notification event types (packed,
 * status-changed, claim-required, courier-assign-failed, whatsapp-failed, and
 * backup-failed); the integration event types ({@code COURIER_ASSIGN},
 * {@code WHATSAPP_NOTIFY}) are owned by their own drainers (tasks 14/15) and are
 * never touched here.
 */
@Component
public class OutboxSseRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxSseRelay.class);

    /** The operational event types surfaced over SSE (mapped 1:1 to event names). */
    static final Set<String> ADMIN_NOTIFICATION_TYPES = Set.of(
            OutboxEvent.EVENT_ORDER_AWAITING_APPROVAL,
            OutboxEvent.EVENT_ORDER_PACKED,
            OutboxEvent.EVENT_ORDER_STATUS_CHANGED,
            OutboxEvent.EVENT_CLAIM_FILED_REQUIRED,
            OutboxEvent.EVENT_COURIER_ASSIGN_FAILED,
            OutboxEvent.EVENT_SHIPMENT_FAILED,
            OutboxEvent.EVENT_PAYMENT_VERIFICATION_CHANGED,
            OutboxEvent.EVENT_COUNTER_QUEUE_CHANGED,
            OutboxEvent.EVENT_WHATSAPP_FAILED,
            OutboxEvent.EVENT_BACKUP_FAILED,
            OutboxEvent.EVENT_LOW_STOCK);

    private final OutboxEventRepository outboxEventRepository;
    private final AdminSseBroker broker;
    private final DashboardMetricsService metricsService;
    /** Prevents overlapping local scheduler invocations. This is not a distributed lock. */
    private final AtomicBoolean relayRunning = new AtomicBoolean();

    @org.springframework.beans.factory.annotation.Value("${app.outbox.sse.batch-size:100}")
    private int maxRelayBatch = 100;

    public OutboxSseRelay(OutboxEventRepository outboxEventRepository,
                          AdminSseBroker broker,
                          DashboardMetricsService metricsService) {
        this.outboxEventRepository = outboxEventRepository;
        this.broker = broker;
        this.metricsService = metricsService;
    }

    /**
     * Relays pending admin-notification rows to connected admins, marking each
     * {@code SENT} once broadcast (Req 11.2, 13.3, 17.4). Skips entirely when no
     * admin is connected, leaving the rows {@code PENDING} so nothing is lost.
     *
     * @return the number of events relayed (for tests/diagnostics)
     */
    @Scheduled(fixedDelayString = "${app.dashboard.sse.relay-interval-ms:5000}")
    @Transactional
    public int relayPending() {
        if (!relayRunning.compareAndSet(false, true)) {
            return 0;
        }
        try {
            Set<String> relayableTypes = relayableTypes();
            if (relayableTypes.isEmpty()) {
                return 0;
            }
            int relayed = 0;
            int batchLimit = Math.min(500, Math.max(1, maxRelayBatch));
            // Ask the database for just this relay's event types, one bounded batch. Loading
            // every PENDING row of every type (then skipping most) grew without limit while an
            // integration (courier, WhatsApp, email, ledger) was backed up.
            for (OutboxEvent event : outboxEventRepository.findByStatusAndEventTypeInOrderByCreatedAtAsc(
                    OutboxEvent.STATUS_PENDING, relayableTypes, PageRequest.of(0, batchLimit))) {
                if (relayed >= batchLimit) {
                    break;
                }
                // Defensive: the query already filters, but never relay another drainer's row.
                if (!relayableTypes.contains(event.getEventType())) {
                    continue;
                }
                Map<String, Object> data = toSseData(event);
                if (OutboxEvent.EVENT_PAYMENT_VERIFICATION_CHANGED.equals(event.getEventType())) {
                    // Payment verifiers need the same refresh signal as admins,
                    // but unrelated staff must not receive this queue event.
                    broker.sendToRecipients(event.getEventType(), data, Role.PAYMENT_VERIFIER, null);
                } else if (OutboxEvent.EVENT_COUNTER_QUEUE_CHANGED.equals(event.getEventType())) {
                    // Only the counter (and admins, who always match) need this list refresh.
                    broker.sendToRecipients(event.getEventType(), data, Role.POS_RECEPTIONIST, null);
                } else {
                    broker.broadcastToAdmins(event.getEventType(), data);
                }
                event.markSent();
                outboxEventRepository.save(event);
                relayed++;
            }
            if (relayed > 0) {
                log.debug("Relayed {} admin notification(s) over SSE", relayed);
            }
            return relayed;
        } finally {
            relayRunning.set(false);
        }
    }

    /**
     * The event types worth relaying right now. A connected admin receives every type. With no
     * admin online, only the queue-refresh signals a connected payment verifier or POS
     * receptionist can actually receive are relayed; everything else stays {@code PENDING} so an
     * admin-only event is never marked sent to nobody.
     */
    private Set<String> relayableTypes() {
        if (broker.hasActiveAdmins()) {
            return ADMIN_NOTIFICATION_TYPES;
        }
        Set<String> types = new java.util.HashSet<>();
        if (broker.hasActiveRole(Role.PAYMENT_VERIFIER)) {
            types.add(OutboxEvent.EVENT_PAYMENT_VERIFICATION_CHANGED);
        }
        if (broker.hasActiveRole(Role.POS_RECEPTIONIST)) {
            types.add(OutboxEvent.EVENT_COUNTER_QUEUE_CHANGED);
        }
        return types;
    }

    /**
     * Pushes the current live stats (Req 19.5) and activity counts (Req 19.6) to
     * connected admins so the dashboard's real-time numbers stay fresh. Skips
     * when no admin is connected.
     */
    @Scheduled(fixedDelayString = "${app.dashboard.sse.stats-interval-ms:15000}")
    public void pushLiveStats() {
        if (!broker.hasActiveAdmins()) {
            return;
        }
        broker.broadcastToAdmins("LIVE_STATS", metricsService.liveStats());
        broker.broadcastToAdmins("ACTIVITY", metricsService.activityCards());
    }

    /** Builds the SSE payload for a relayed event: its id/type plus its stored payload. */
    private static Map<String, Object> toSseData(OutboxEvent event) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("eventId", event.getId());
        data.put("type", event.getEventType());
        data.put("aggregateId", event.getAggregateId());
        if (event.getPayload() != null) {
            data.putAll(event.getPayload());
        }
        return data;
    }
}
