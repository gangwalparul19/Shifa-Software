package com.shifa.oms.platform.summary;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The nightly sales summary tables ({@code daily_sales_summary}, {@code daily_product_summary}).
 *
 * <p>The tables hold the orders table pre-added-up by day, source, salesperson, delivery method and
 * status (and by product for the product table), so a long-range question ("sales by channel for the
 * last year") reads a few thousand small rows instead of loading every order. They are rebuilt IN
 * FULL once a night, month by month, each month in its own transaction; a late status change on an
 * old order (a cancellation, a return) is therefore picked up the next night.
 *
 * <p><strong>Freshness rule.</strong> A reader asking about a range uses the summary only for days
 * before yesterday. Yesterday and today are always counted live from the orders table, so a figure
 * is never stale for the days people look at most. See {@link #dailyByChannel}.
 *
 * <p>Deleted orders (soft delete) are not included. "Sales" figures leave out rejected, payment-
 * rejected and cancelled orders, the same rule every dashboard uses.
 */
@Service
public class SalesSummaryService {

    private static final Logger log = LoggerFactory.getLogger(SalesSummaryService.class);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** Statuses that never count as a sale (the dashboards' shared rule). */
    static final String NOT_A_SALE = "('REJECTED','PAYMENT_REJECTED','CANCELLED')";

    /** One day of sales for one channel. */
    public record DayChannel(LocalDate date, String channel, long orders, BigDecimal revenue,
                             BigDecimal discount, BigDecimal codAmount, BigDecimal amountReceived,
                             BigDecimal customerOutstanding, long lostOrders) {
    }

    /** One day of one product's sales. */
    public record DayProduct(LocalDate date, String productName, long quantity, BigDecimal revenue,
                             long orders) {
    }

    /** What a rebuild produced. */
    public record RebuildResult(int months, int salesRows, int productRows, long millis, LocalDateTime finishedAt) {
    }

    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean enabled;
    private final boolean backfillOnStart;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<RebuildResult> lastResult = new AtomicReference<>();

    @Autowired
    public SalesSummaryService(JdbcTemplate jdbc, AuditService auditService,
                               PlatformTransactionManager transactionManager,
                               @Value("${app.summary.enabled:true}") boolean enabled,
                               @Value("${app.summary.backfill-on-start:true}") boolean backfillOnStart) {
        this(jdbc, auditService, new TransactionTemplate(transactionManager), enabled, backfillOnStart,
                Clock.system(BUSINESS_ZONE));
    }

    /** Test constructor: fixed clock, caller-supplied transaction template. */
    SalesSummaryService(JdbcTemplate jdbc, AuditService auditService, TransactionTemplate transactions,
                        boolean enabled, boolean backfillOnStart, Clock clock) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.transactions = transactions;
        this.enabled = enabled;
        this.backfillOnStart = backfillOnStart;
        this.clock = clock;
    }

    // --- Scheduling -----------------------------------------------------------------------------

    /** Nightly rebuild. Never throws. */
    @Scheduled(cron = "${app.summary.cron:0 30 2 * * *}", zone = "Asia/Kolkata")
    public void scheduledRebuild() {
        if (!enabled) {
            return;
        }
        try {
            rebuildAll();
        } catch (RuntimeException e) {
            log.warn("Nightly sales summary rebuild failed: {}", e.getMessage(), e);
        }
    }

    /**
     * Builds the tables in the background after start-up when they are empty (a fresh release, or a
     * restored database), so the first night does not have to be waited for. Skipped when disabled
     * and in tests.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillWhenEmpty() {
        if (!enabled || !backfillOnStart) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM daily_sales_summary", Integer.class);
                Integer orders = jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
                if ((rows == null || rows == 0) && orders != null && orders > 0) {
                    log.info("Sales summary tables are empty; building them in the background.");
                    rebuildAll();
                }
            } catch (RuntimeException e) {
                log.warn("Sales summary backfill failed: {}", e.getMessage());
            }
        });
    }

    // --- Rebuild --------------------------------------------------------------------------------

    /** The result of the latest rebuild in this process, or {@code null} if none has run yet. */
    public RebuildResult lastResult() {
        return lastResult.get();
    }

    /**
     * Rebuilds both tables from the orders table, one calendar month at a time. Only one rebuild
     * runs at once; a second request while one is running returns the previous result untouched.
     */
    public RebuildResult rebuildAll() {
        if (!running.compareAndSet(false, true)) {
            log.info("A sales summary rebuild is already running; skipping this request.");
            return lastResult.get();
        }
        long started = System.currentTimeMillis();
        try {
            Date first = jdbc.queryForObject("SELECT MIN(CAST(created_at AS DATE)) FROM orders", Date.class);
            YearMonth from = first == null ? YearMonth.now(clock) : YearMonth.from(first.toLocalDate());
            YearMonth last = YearMonth.now(clock);
            int months = 0;
            int salesRows = 0;
            int productRows = 0;
            for (YearMonth month = from; !month.isAfter(last); month = month.plusMonths(1)) {
                int[] counts = rebuildMonth(month);
                salesRows += counts[0];
                productRows += counts[1];
                months++;
            }
            RebuildResult result = new RebuildResult(months, salesRows, productRows,
                    System.currentTimeMillis() - started, LocalDateTime.now(clock));
            lastResult.set(result);
            log.info("Sales summary rebuilt: {} months, {} sales rows, {} product rows in {} ms.",
                    months, salesRows, productRows, result.millis());
            auditService.record(null, "SYSTEM", AuditActions.SALES_SUMMARY_REBUILT, AuditActions.ENTITY_RETENTION,
                    "sales-summary", "Rebuilt the sales summary tables: " + months + " months, " + salesRows
                            + " sales rows, " + productRows + " product rows");
            return result;
        } finally {
            running.set(false);
        }
    }

    private int[] rebuildMonth(YearMonth month) {
        LocalDateTime from = month.atDay(1).atStartOfDay();
        LocalDateTime to = month.plusMonths(1).atDay(1).atStartOfDay();
        int[] counts = new int[2];
        Runnable work = () -> {
            jdbc.update("DELETE FROM daily_sales_summary WHERE summary_date >= ? AND summary_date < ?",
                    Date.valueOf(from.toLocalDate()), Date.valueOf(to.toLocalDate()));
            counts[0] = jdbc.update(
                    "INSERT INTO daily_sales_summary (summary_date, source, created_by, delivery_method,"
                            + " order_status, order_count, total_amount, discount_amount, cod_amount,"
                            + " amount_received, customer_outstanding)"
                            + " SELECT CAST(o.created_at AS DATE), o.source, COALESCE(o.created_by, 0),"
                            + "        o.delivery_method, o.order_status, COUNT(*), SUM(o.total_amount),"
                            + "        SUM(o.discount_amount), SUM(o.cod_amount), SUM(o.amount_received),"
                            + "        SUM(o.customer_outstanding)"
                            + "   FROM orders o"
                            + "  WHERE o.active = 1 AND o.created_at >= ? AND o.created_at < ?"
                            + "  GROUP BY CAST(o.created_at AS DATE), o.source, COALESCE(o.created_by, 0),"
                            + "           o.delivery_method, o.order_status",
                    from, to);
            jdbc.update("DELETE FROM daily_product_summary WHERE summary_date >= ? AND summary_date < ?",
                    Date.valueOf(from.toLocalDate()), Date.valueOf(to.toLocalDate()));
            counts[1] = jdbc.update(
                    "INSERT INTO daily_product_summary (summary_date, source, created_by, product_id,"
                            + " product_name, order_status, quantity, line_total, order_count)"
                            + " SELECT CAST(o.created_at AS DATE), o.source, COALESCE(o.created_by, 0),"
                            + "        COALESCE(li.product_id, 0), li.product_name, o.order_status,"
                            + "        SUM(li.quantity), SUM(li.line_total), COUNT(DISTINCT o.id)"
                            + "   FROM orders o JOIN line_items li ON li.order_id = o.id"
                            + "  WHERE o.active = 1 AND o.created_at >= ? AND o.created_at < ?"
                            + "  GROUP BY CAST(o.created_at AS DATE), o.source, COALESCE(o.created_by, 0),"
                            + "           COALESCE(li.product_id, 0), li.product_name, o.order_status",
                    from, to);
        };
        if (transactions == null) {
            work.run();
        } else {
            transactions.executeWithoutResult(status -> work.run());
        }
        return counts;
    }

    // --- Reads ----------------------------------------------------------------------------------

    /**
     * Daily sales by channel for {@code from..to} (both included). Days before yesterday come from
     * the summary; yesterday and today are counted live. Channel is {@code SHOPIFY}, {@code STORE} or
     * {@code PORTAL} (everything else, the same split the dashboards use).
     */
    public List<DayChannel> dailyByChannel(LocalDate from, LocalDate to) {
        LocalDate liveFrom = LocalDate.now(clock).minusDays(1);
        List<DayChannel> rows = new ArrayList<>();
        if (from.isBefore(liveFrom)) {
            LocalDate summaryTo = to.isBefore(liveFrom) ? to : liveFrom.minusDays(1);
            rows.addAll(channelRows(
                    "SELECT summary_date AS d, source, order_status, SUM(order_count) AS n,"
                            + " SUM(total_amount) AS total, SUM(discount_amount) AS disc,"
                            + " SUM(cod_amount) AS cod, SUM(amount_received) AS recv,"
                            + " SUM(customer_outstanding) AS outst"
                            + " FROM daily_sales_summary WHERE summary_date >= ? AND summary_date <= ?"
                            + " GROUP BY summary_date, source, order_status",
                    Date.valueOf(from), Date.valueOf(summaryTo)));
        }
        if (!to.isBefore(liveFrom)) {
            LocalDate start = from.isAfter(liveFrom) ? from : liveFrom;
            rows.addAll(channelRows(
                    "SELECT CAST(created_at AS DATE) AS d, source, order_status, COUNT(*) AS n,"
                            + " SUM(total_amount) AS total, SUM(discount_amount) AS disc,"
                            + " SUM(cod_amount) AS cod, SUM(amount_received) AS recv,"
                            + " SUM(customer_outstanding) AS outst"
                            + " FROM orders WHERE active = 1 AND created_at >= ? AND created_at < ?"
                            + " GROUP BY CAST(created_at AS DATE), source, order_status",
                    start.atStartOfDay(), to.plusDays(1).atStartOfDay()));
        }
        return merge(rows);
    }

    /** Daily product sales for {@code from..to}; same freshness rule as {@link #dailyByChannel}. */
    public List<DayProduct> dailyByProduct(LocalDate from, LocalDate to) {
        LocalDate liveFrom = LocalDate.now(clock).minusDays(1);
        List<DayProduct> rows = new ArrayList<>();
        if (from.isBefore(liveFrom)) {
            LocalDate summaryTo = to.isBefore(liveFrom) ? to : liveFrom.minusDays(1);
            rows.addAll(jdbc.query(
                    "SELECT summary_date AS d, product_name, SUM(quantity) AS q, SUM(line_total) AS t,"
                            + " SUM(order_count) AS n FROM daily_product_summary"
                            + " WHERE summary_date >= ? AND summary_date <= ? AND order_status NOT IN " + NOT_A_SALE
                            + " GROUP BY summary_date, product_name",
                    (rs, i) -> new DayProduct(rs.getDate("d").toLocalDate(), rs.getString("product_name"),
                            rs.getLong("q"), rs.getBigDecimal("t"), rs.getLong("n")),
                    Date.valueOf(from), Date.valueOf(summaryTo)));
        }
        if (!to.isBefore(liveFrom)) {
            LocalDate start = from.isAfter(liveFrom) ? from : liveFrom;
            rows.addAll(jdbc.query(
                    "SELECT CAST(o.created_at AS DATE) AS d, li.product_name, SUM(li.quantity) AS q,"
                            + " SUM(li.line_total) AS t, COUNT(DISTINCT o.id) AS n"
                            + " FROM orders o JOIN line_items li ON li.order_id = o.id"
                            + " WHERE o.active = 1 AND o.created_at >= ? AND o.created_at < ?"
                            + " AND o.order_status NOT IN " + NOT_A_SALE
                            + " GROUP BY CAST(o.created_at AS DATE), li.product_name",
                    (rs, i) -> new DayProduct(rs.getDate("d").toLocalDate(), rs.getString("product_name"),
                            rs.getLong("q"), rs.getBigDecimal("t"), rs.getLong("n")),
                    start.atStartOfDay(), to.plusDays(1).atStartOfDay()));
        }
        rows.sort((a, b) -> {
            int c = a.date().compareTo(b.date());
            return c != 0 ? c : a.productName().compareToIgnoreCase(b.productName());
        });
        return rows;
    }

    /** Channel of an order source, mirroring the dashboards' split. */
    static String channelOf(String source) {
        if ("SHOPIFY".equals(source)) {
            return "SHOPIFY";
        }
        if ("STORE".equals(source)) {
            return "STORE";
        }
        return "PORTAL";
    }

    private List<DayChannel> channelRows(String sql, Object... args) {
        record Raw(LocalDate date, String channel, String status, long n, BigDecimal total, BigDecimal disc,
                   BigDecimal cod, BigDecimal recv, BigDecimal outst) {
        }
        List<Raw> raw = jdbc.query(sql,
                (rs, i) -> new Raw(rs.getDate("d").toLocalDate(), channelOf(rs.getString("source")),
                        rs.getString("order_status"), rs.getLong("n"), nz(rs.getBigDecimal("total")),
                        nz(rs.getBigDecimal("disc")), nz(rs.getBigDecimal("cod")),
                        nz(rs.getBigDecimal("recv")), nz(rs.getBigDecimal("outst"))),
                args);
        List<DayChannel> out = new ArrayList<>();
        for (Raw r : raw) {
            boolean sale = !("REJECTED".equals(r.status()) || "PAYMENT_REJECTED".equals(r.status())
                    || "CANCELLED".equals(r.status()));
            out.add(new DayChannel(r.date(), r.channel(), sale ? r.n() : 0, sale ? r.total() : BigDecimal.ZERO,
                    sale ? r.disc() : BigDecimal.ZERO, sale ? r.cod() : BigDecimal.ZERO,
                    sale ? r.recv() : BigDecimal.ZERO, sale ? r.outst() : BigDecimal.ZERO,
                    sale ? 0 : r.n()));
        }
        return out;
    }

    /** Adds rows that share a day and channel (different statuses/sources collapse into one line). */
    private static List<DayChannel> merge(List<DayChannel> rows) {
        java.util.Map<String, DayChannel> merged = new java.util.TreeMap<>();
        for (DayChannel r : rows) {
            String key = r.date() + "|" + r.channel();
            merged.merge(key, r, (a, b) -> new DayChannel(a.date(), a.channel(), a.orders() + b.orders(),
                    a.revenue().add(b.revenue()), a.discount().add(b.discount()), a.codAmount().add(b.codAmount()),
                    a.amountReceived().add(b.amountReceived()),
                    a.customerOutstanding().add(b.customerOutstanding()), a.lostOrders() + b.lostOrders()));
        }
        return new ArrayList<>(merged.values());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
