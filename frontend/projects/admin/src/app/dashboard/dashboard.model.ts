/**
 * Client-side models for the admin dashboard, mirroring the backend
 * {@code DashboardMetricsResponse}, {@code LiveStats}, and {@code ActivityCards}
 * DTOs and the SSE event stream (Req 19.1-19.7, 11.2, 13.3, 17.4).
 */

/** The dashboard time-period filters (Req 19.2). */
export type MetricsPeriod =
  | 'TODAY'
  | 'YESTERDAY'
  | 'LAST_7_DAYS'
  | 'LAST_30_DAYS'
  | 'THIS_MONTH'
  | 'LAST_MONTH'
  | 'QUARTERLY'
  | 'YEARLY'
  | 'CUSTOM';

/** The sales-graph bucket granularity (Req 19.4). */
export type SalesBucket = 'DAY' | 'WEEK' | 'MONTH';

/** A selectable period preset with its display label. */
export interface PeriodOption {
  value: MetricsPeriod;
  label: string;
}

/** The metric cards for the selected window (Req 19.1). */
export interface MetricCards {
  totalSales: number;
  totalOrders: number;
  pendingOrders: number;
  packedOrders: number;
  dispatchedOrders: number;
  deliveredOrders: number;
  rtoCount: number;
  redispatchCount: number;
  totalCodPendingFromCourier: number;
  totalLossClaimPendingFromCourier: number;
  conversionRate: number;
}

/** A single sales-graph bucket: label, current sales, previous-period sales (Req 19.4). */
export interface SalesPoint {
  label: string;
  sales: number;
  previousSales: number;
}

/** The sales graph with previous-period comparison and % change (Req 19.4). */
export interface SalesGraph {
  points: SalesPoint[];
  changeApplicable: boolean;
  changePercent: number | null;
}

/** Top performers within the selected window (Req 19.7). */
export interface TopPerformers {
  topSalespersonId: number | null;
  topSalespersonName: string | null;
  topProduct: string | null;
  topState: string | null;
}

/** The full metrics payload of {@code GET /api/admin/metrics} (Req 19.1-19.4, 19.7). */
export interface DashboardMetrics {
  period: string;
  bucket: string;
  from: string | null;
  to: string | null;
  cards: MetricCards;
  salesGraph: SalesGraph;
  topPerformers: TopPerformers;
}

/** Real-time live statistics (Req 19.5). */
export interface LiveStats {
  realtimeOrderCount: number;
  todaysCollection: number;
  totalCodToCollect: number;
  totalLossToClaim: number;
}

/**
 * The owner's one-screen snapshot (ENHANCEMENT 1.2): today's trading plus the
 * actionable backlog, from {@code GET /api/admin/dashboard/owner-snapshot}.
 */
export interface OwnerSnapshot {
  date: string;
  ordersToday: number;
  revenueToday: number;
  approvalsWaiting: number;
  paymentsPending: number;
  failedDeliveries: number;
  rtoCount: number;
  codToCollect: number;
  /** COD due on orders created during the current business day. */
  codDueToday: number;
  codOverSla: number;
  codOverSlaAmount: number;
  pendingClaims: number;
  stuckShipments: number;
  topSalespersonName: string | null;
  topSalespersonRevenue: number;
  attentionTotal: number;
}

/** One delivery stage in the live in-house tracker. */
export interface InHouseStage {
  /** PREPARING, HANDED_OVER, ON_THE_WAY, OUT_FOR_DELIVERY or NEEDS_ACTION. */
  key: string;
  label: string;
  /** One line on what the stage means or what to do. */
  hint: string;
  /** The exact order statuses the stage covers (what its drill-down link filters on). */
  statuses: string[];
  orderCount: number;
  /** COD still to collect (live stages) or COD that was not collected (NEEDS_ACTION). */
  codAmount: number | string;
  /** Age in days of the oldest order's punch date, or null when the stage is empty. */
  oldestDays: number | null;
}

/**
 * The in-house (Ishika Enterprise) delivery tracker from
 * {@code GET /api/admin/dashboard/in-house}: where each in-house order is right now and how much
 * COD is riding on it, for the orders placed in the chosen period (today by default; Overall = all).
 */
export interface InHouseSummary {
  /** The period applied (TODAY, YESTERDAY, ..., OVERALL, CUSTOM). */
  period: string;
  /** What the period is called, e.g. "Today" or "2026-11-01 to 2026-11-07". */
  periodLabel: string;
  /** First / last day included (IST), or null when that end has no limit. */
  from: string | null;
  to: string | null;
  /** QuikShip orders whose shipment failed in this period and still wait to be moved in-house. */
  stuckShipments: number;
  /** Every such order, whenever it failed, so an older one cannot hide behind a short period. */
  stuckShipmentsOpen: number;
  asOf: string;
  /** COD still to collect on in-house orders that have not been delivered yet. */
  codToCollect: number | string;
  ordersOnTheWay: number;
  /** COD the delivery team collected that the accountant has not settled. */
  codCollectedUnsettled: number | string;
  collectedUnsettledCount: number;
  oldestUnsettledDays: number | null;
  unsettledOverSla: number;
  unsettledOverSlaAmount: number | string;
  slaDays: number;
  needsActionOrders: number;
  stages: InHouseStage[];
}

/**
 * Per-channel revenue + estimated gross margin (ENHANCEMENT 3.6), from
 * {@code GET /api/admin/dashboard/channel-margin}. Layers product cost onto the
 * channel split so the owner sees true margin per channel, not just revenue.
 */
export interface ChannelMargin {
  channel: string;
  orderCount: number;
  revenue: number;
  discount: number;
  estimatedCogs: number;
  grossMargin: number;
  marginPct: number;
  costCoveragePct: number;
}

export interface ChannelMarginReport {
  from: string | null;
  to: string | null;
  channels: ChannelMargin[];
  total: ChannelMargin;
}

/** Activity-card counts (Req 19.6). */
export interface ActivityCards {
  ordersToFulfill: number;
  paymentsToCapture: number;
  rtoAlerts: number;
  whatsappNotificationsSent: number;
  codSettlementsPending: number;
  courierClaimsPending: number;
}

/**
 * The role-shaped payload of {@code GET /api/dashboard/summary} (design §6.7,
 * §7.1, Req 3.1–3.6). Exactly one of the per-role sections is populated (the one
 * matching {@link role}); the rest are {@code null}. A {@code SALESPERSON} sees
 * only their own orders (scoped server-side).
 */
export interface RoleDashboardSummary {
  role: string;
  salesperson: SalespersonSummary | null;
  admin: AdminSummary | null;
  packing: PackingSummary | null;
  accountant: AccountantSummary | null;
}

/** A salesperson's own orders grouped by status + count awaiting approval (Req 3.2). */
export interface SalespersonSummary {
  /** Map keyed by the backend {@code OrderStatus} name (e.g. "PENDING_ADMIN_APPROVAL"). */
  ordersByStatus: Record<string, number>;
  awaitingApproval: number;
  /**
   * Lead pipeline-by-stage counts keyed by the backend {@code LeadStatus} name
   * (NEW/CONTACTED/QUOTED), for the salesperson's own leads (Req 6.6, lead-management).
   */
  leadPipeline: Record<string, number>;
  /** Number of the salesperson's leads with a due follow-up (Req 6.6, lead-management). */
  dueFollowUps: number;
}

/**
 * The admin leads/conversion overview (Req 6.6, lead-management): total leads
 * captured, the number won, the overall conversion rate ({@code won / leads} as
 * a fraction; 0 when there are no leads), and the current pipeline-by-stage counts.
 */
export interface LeadsSummary {
  totalLeads: number;
  won: number;
  conversionRate: number;
  pipelineByStage: Record<string, number>;
}

/** A single insight headline shown on the admin dashboard tile. */
export interface InsightHeadline {
  type: string;
  severity: string;
  title: string;
}

/**
 * The admin statistical-insights overview (statistical-insights-engine, Req
 * 11.1, 11.2): counts of the latest computed date's non-dismissed insights by
 * severity (INFO/WARNING/DANGER) and the top few headlines. Both are empty when
 * no insights have been computed yet.
 */
export interface InsightsSummary {
  countsBySeverity: Record<string, number>;
  top: InsightHeadline[];
}

/** The admin operational overview (Req 3.3). */
export interface AdminSummary {
  pendingApproval: number;
  /** Counts per active fulfilment stage, keyed by the backend status name. */
  perActiveStage: Record<string, number>;
  /** Counts per exception/terminal state, keyed by the backend status name. */
  exceptionStates: Record<string, number>;
  packedAwaitingHandover: number;
  handedOverAwaitingDispatch: number;
  /** The leads/conversion overview (Req 6.6, lead-management). */
  leads: LeadsSummary | null;
  /** The statistical-insights overview (Req 11.1, 11.2, statistical-insights-engine). */
  insights: InsightsSummary | null;
}

/** The packer's work queues (Req 3.4). */
export interface PackingSummary {
  approvedAwaitingPacking: number;
  packedToday: number;
  awaitingHandover: number;
  awaitingDispatch: number;
  /** Packing throughput so far today (packed ÷ hours elapsed), packing-throughput enhancement. */
  packedPerHour?: number;
}

/** The accountant's money overview (Req 3.5); amounts are decimal rupee values. */
export interface AccountantSummary {
  codPending: number;
  settled: number;
  outstandingReceivables: number;
}

/** The SSE event types the dashboard reacts to (Req 11.2, 13.3, 17.4, 12.4, 14.4). */
export type AdminEventType =
  | 'ORDER_AWAITING_APPROVAL'
  | 'ORDER_PACKED'
  | 'ORDER_STATUS_CHANGED'
  | 'PAYMENT_VERIFICATION_CHANGED'
  | 'CLAIM_FILED_REQUIRED'
  | 'COURIER_ASSIGN_FAILED'
  /** A QuikShip shipment failed (sent once per order): move it to Ishika Enterprise. */
  | 'SHIPMENT_FAILED'
  | 'WHATSAPP_FAILED'
  /** A per-recipient bell notification pushed live to the addressed role/user. */
  | 'NOTIFICATION';

/** A real-time notification surfaced in the dashboard feed. */
export interface AdminNotification {
  type: AdminEventType;
  title: string;
  detail: string;
  severity: 'info' | 'success' | 'warning' | 'danger';
  receivedAt: Date;
  orderCode?: string;
  /** The order id, when the event is order-scoped (for click-through routing). */
  orderId?: number;
}
