import { Component, OnDestroy, OnInit, computed, effect, inject, signal } from '@angular/core';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router } from '@angular/router';
import {
  Subject,
  catchError,
  debounceTime,
  distinctUntilChanged,
  forkJoin,
  of,
  takeUntil,
} from 'rxjs';
import { RouterLink } from '@angular/router';
import { AuthService, Money, OrderStatus, PaymentStatus, Role, SortDir, SortState } from 'core';
import { OrdersService } from './orders.service';
import {
  CourierCompanyOption,
  DELIVERY_METHOD_OPTIONS,
  DeliveryMethod,
  CorrectCreatedDateRequest,
  MANUAL_DELIVERY_STAGE_OPTIONS,
  ManualStage,
  OrderDetail,
  OrderDetailLine,
  OrderPayment,
  PaymentCorrectionRequest,
  OrderSummary,
  QuikShipTracking,
  RtoReasonValue,
  SettlementPaymentCategory,
} from './orders.model';
import { ReturnsService } from '../returns/returns.service';
import { ReturnResponse } from '../returns/returns.model';
import {
  PLACEHOLDER_PRODUCT_IMAGE,
  imageErrorFallback,
  resolveImageUrl,
} from '../shared/product-image.util';
import { AdminEventsService } from '../dashboard/admin-events.service';
import { PageHeaderComponent } from '../shared/page-header.component';
import { StatusBadgeComponent, humanizeStatus } from '../shared/status-badge.component';
import { StatePanelComponent } from '../shared/state-panel.component';
import { DensityToggleComponent } from '../shared/density-toggle.component';
import { HelpTipComponent } from '../shared/help-tip.component';
import { PaginationComponent } from '../shared/pagination.component';
import { SortableHeaderComponent } from '../shared/sortable-header.component';
import { ConfirmService } from '../shared/confirm.service';
import { ToastService } from '../shared/toast.service';
import { toggleSort, sortParam } from '../shared/sort.util';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { WHATSAPP_TEMPLATES, openWhatsApp, renderTemplate, whatsAppMessage } from '../shared/whatsapp.util';
import { relativeTime } from '../shared/time.util';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { AuthenticatedBlobService } from '../shared/authenticated-blob.service';
import { reportFilename } from '../shared/report-filename.util';
import { formatInr } from '../shared/inr.pipe';
import { delhiveryTrackUrl } from '../shared/tracking-url.util';
import { DialogDirective } from '../shared/dialog.directive';
import { todayIst } from '../shared/business-date.util';
import { ChannelLogoComponent } from '../shared/channel-logo.component';
import { WhatsappTemplate, WhatsappTemplatesService } from '../whatsapp/whatsapp-templates.service';
import {
  PaymentAccountOption,
  PaymentMethodOption,
  SettingsService,
} from '../settings/settings.service';
import {
  SavedView,
  loadSavedViews,
  newViewId,
  persistSavedViews,
} from './saved-views.util';
import {
  ORDER_STATUS_GROUPS,
  OrderStatusGroupKey,
  groupForStatus,
  normalizeGroupKey,
  stageLabelForStatus,
} from './order-status-groups';
import {
  ORDER_ENTRY_ROLES,
  ORDER_EXPORT_ROLES,
  allowedManualStagesFor,
  canApproveOrder,
  canAssignCourierToOrder,
  canCancelOrder,
  canChangeDeliveryMethod,
  canDeleteOrder,
  canEditOrder,
  canResubmitOrder,
  isCollectedOnDelivery,
  isDeliveryMethodChanged,
  isOrderInHouse,
  isOrderRetryEligible,
  isOrderReturnEligible,
  isOrderStorePickup,
  isRejectedStatus,
  orderHasFailedDelivery,
  orderHasQuikShipLabel,
  orderNeedsTrackingId,
} from './order-permissions';
import {
  OrderTimelineStep,
  courierDisplayName,
  courierPartner,
  courierPartnerLabel,
  customerInitials,
  isOrderTrackable,
  isQuikShipFailed,
  leadSourceLabel,
  matchesDateBucket,
  orderDiscountLabel,
  orderHasDiscount,
  orderMapsUrl,
  orderSubtotalLabel,
  orderTimelineSteps,
  orderTrackUrl,
  paymentVerificationClass,
  paymentVerificationLabel,
  quikShipBadgeClass,
  quikShipTitle,
  rejectReasonLabel,
  rtoReasonLabel,
  salespersonCell,
  settlementIcon,
  sourceIcon,
  sourceLabel,
  stageBadgeClass,
  statusPillClass,
} from './order-presentation';

/** Sort fields the backend accepts for the admin orders listing. */
const SORT_FIELDS = new Set([
  'createdAt',
  'orderCode',
  'customerName',
  'totalAmount',
  'orderStatus',
  'paymentStatus',
]);

const TABLE_KEY = 'orders';

/**
 * A selected status filter: either the "ALL" sentinel or one of the coarse
 * business-facing lifecycle groups (see {@link OrderStatusGroupKey}). The
 * grouped status filter is applied SERVER-SIDE (via {@code ?statusGroup=}) so
 * it is correct across pagination, and it is shared by both the quick tab strip
 * and the advanced-filter dropdown.
 */
export type OrderStatusFilter = OrderStatusGroupKey | 'ALL';

/**
 * The quick status tabs shown above the list, in lifecycle order: "All" plus
 * every business-facing group. Selecting one drives the shared server-side
 * {@code statusGroup} filter.
 */
export const ORDER_STATUS_TABS: { key: OrderStatusFilter; label: string }[] = [
  { key: 'ALL', label: 'All' },
  ...ORDER_STATUS_GROUPS.map((g) => ({ key: g.key as OrderStatusFilter, label: g.label })),
];

/**
 * Admin all-orders view (Req 21, 22) — Wave 2 server-side edition.
 *
 * <p>Now backed by the paginated {@code GET /api/admin/orders} endpoint with
 * server-side filtering (search, status, payment status, date range), column
 * sorting, and paging. Adds bulk operations: select rows (or all on the page)
 * and approve / mark-packed / print-labels the selection, reporting partial
 * results. A row opens a mobile-first detail drawer with full line items,
 * totals, payment summary, and shipment info. (Online-payment and payment-
 * screenshot sections were dropped with the dashboard-only pivot.)
 */
@Component({
  selector: 'admin-orders',
  imports: [
    ReactiveFormsModule,
    FormsModule,
    RouterLink,
    IstDatePipe,
    PageHeaderComponent,
    StatusBadgeComponent,
    StatePanelComponent,
    DensityToggleComponent,
    HelpTipComponent,
    PaginationComponent,
    SortableHeaderComponent,
    ChannelLogoComponent,
    DialogDirective,
  ],
  templateUrl: './orders.component.html',
  styleUrl: './orders.component.css',
})
export class OrdersComponent implements OnInit, OnDestroy {
  private readonly service = inject(OrdersService);
  private readonly returnsService = inject(ReturnsService);
  private readonly confirm = inject(ConfirmService);
  private readonly toasts = inject(ToastService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  protected readonly events = inject(AdminEventsService);
  private readonly waTemplates = inject(WhatsappTemplatesService);
  private readonly blobs = inject(AuthenticatedBlobService);

  /**
   * Whether the current user may export the orders list. Mirrors the backend's
   * {@code GET /api/admin/orders/export} role list: a payment verifier can open this page
   * (view-only) but the export endpoint rejects them, so the button would only ever fail.
   */
  protected readonly canExport = computed(() => this.auth.hasAnyRole(...ORDER_EXPORT_ROLES));

  /**
   * A view-only account (the CRM Lead). It may open the list and an order's details but
   * does nothing to an order, so the bulk-action bar and row checkboxes are hidden, and
   * the drawer skips the payment-transaction and live-tracking calls it cannot make.
   */
  protected readonly isViewOnly = computed(() => this.auth.hasAnyRole(Role.CRM_LEAD));

  /** Whether the current user may punch a new order (SALESPERSON + ADMIN + TEAM_LEAD, Req 7). */
  protected readonly canCreateOrder = computed(() => this.auth.hasAnyRole(...ORDER_ENTRY_ROLES));

  /**
   * Whether the "Fix & resubmit" action is offered for the given order
   * (rejection-status rework feature): only for a REJECTED / PAYMENT_REJECTED
   * order and an order-entry role. The backend enforces own-order ownership
   * (a salesperson can only resubmit an order they created), so this is just the
   * affordance gate. A Shopify order is never editable/resubmittable here.
   */
  canResubmit(order: OrderDetail | null | undefined): boolean {
    return canResubmitOrder(order, this.auth.hasAnyRole(...ORDER_ENTRY_ROLES));
  }

  /**
   * Whether the "Edit" action is offered for the given order (own-pending-edit
   * feature). Editing is allowed ONLY while the order is still PENDING approval,
   * for an ADMIN or the creating SALESPERSON/TEAM_LEAD. Once an order is approved
   * it has been published to QuikShipX, so it can no longer be edited here (the
   * QuikShipX stale-data fix — the backend enforces the same PENDING-only window).
   */
  canEdit(order: OrderDetail | null | undefined): boolean {
    return canEditOrder(order, this.auth.hasAnyRole(...ORDER_ENTRY_ROLES));
  }

  /**
   * Whether the "Cancel order" action is offered in the drawer (order-cancellation
   * feature). ADMIN only, and only for a pre-delivery order — a delivered /
   * closed / returned / already-cancelled / rejected order can't be cancelled
   * (a delivered order is a Return). Mirrors the backend's cancellable states.
   */
  canCancel(order: OrderDetail | null | undefined): boolean {
    return canCancelOrder(order, this.auth.hasAnyRole(Role.ADMIN));
  }

  /**
   * Opens the dedicated Cancel Order page pre-filtered to this order (so the
   * mandatory-note modal + courier/GST warnings live in one place), then closes
   * the drawer.
   */
  cancelFromDrawer(order: OrderDetail): void {
    this.router.navigate(['/order-cancellation'], { queryParams: { q: order.orderCode } });
    this.closeDetail();
  }

  /**
   * Whether the "Delete order" action is offered in the drawer (delete-order feature). ADMIN
   * only. A POS (counter) order can be deleted at any stage, even after it was approved and
   * completed; any other order only while it never entered the accounts ledger (pending,
   * rejected, payment-rejected or cancelled). The backend decides the rest and refuses with a
   * clear message when a delete would change something already final.
   */
  canDelete(order: OrderDetail | null | undefined): boolean {
    return canDeleteOrder(order, this.auth.hasAnyRole(Role.ADMIN));
  }

  // --- ADMIN delete order (a reason is mandatory) ---------------------------
  protected readonly deleteOpen = signal(false);
  protected readonly deleteBusy = signal(false);
  protected readonly deleteError = signal<string | null>(null);
  protected readonly deleteTarget = signal<OrderDetail | null>(null);
  protected readonly deleteForm = new FormGroup({
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  /** Whether the order being deleted is a POS order, whose accounting is reversed too. */
  protected isPosOrder(order: { source?: string | null } | null | undefined): boolean {
    return order?.source === 'STORE';
  }

  /** Opens the delete dialog; the reason is collected there, then submitted. */
  openDelete(order: OrderDetail): void {
    if (!this.canDelete(order) || this.detailBusy()) {
      return;
    }
    this.deleteError.set(null);
    this.deleteBusy.set(false);
    this.deleteForm.reset({ reason: '' }, { emitEvent: false });
    this.deleteTarget.set(order);
    this.deleteOpen.set(true);
  }

  closeDelete(): void {
    if (this.deleteBusy()) {
      return;
    }
    this.deleteOpen.set(false);
    this.deleteTarget.set(null);
    this.deleteError.set(null);
  }

  /**
   * Deletes the order with the reason given (delete-order feature). The order is soft-deleted and
   * listed on the Deleted orders page; for a POS order the backend also reverses its accounting
   * entries and returns its stock, and refuses with a message when that would change something
   * already final. On success the drawer closes and the list reloads so every total refreshes.
   */
  submitDelete(): void {
    const order = this.deleteTarget();
    const form = this.deleteForm;
    form.markAllAsTouched();
    const reason = form.controls.reason.value.trim();
    if (!order || form.invalid || !reason) {
      this.deleteError.set('Enter the reason for deleting this order.');
      return;
    }
    this.deleteBusy.set(true);
    this.deleteError.set(null);
    this.service.deleteOrder(order.id, reason).subscribe({
      next: () => {
        this.deleteBusy.set(false);
        this.deleteOpen.set(false);
        this.deleteTarget.set(null);
        this.toasts.success(`Order ${order.orderCode} deleted. You can find it under Deleted orders.`);
        this.closeDetail();
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.deleteBusy.set(false);
        this.deleteError.set(err?.error?.message ?? 'Could not delete the order. Please try again.');
      },
    });
  }

  /** Creating a return is ADMIN-only (Set B — Feature 2, mutations = ADMIN). */
  protected readonly canCreateReturn = computed(() => this.auth.hasAnyRole(Role.ADMIN));

  /** Placing an in-shop (POS / counter) store order (store-order feature): any order-entry role. */
  protected readonly canCreateStoreOrder = computed(() =>
    this.auth.hasAnyRole(...ORDER_ENTRY_ROLES),
  );

  /**
   * Manually assigning a courier is ADMIN-only, and only useful before the
   * order has actually been dispatched (terminal/late-stage orders already
   * have a real courier, or never will).
   */
  canAssignCourier(order: OrderDetail | null): boolean {
    return canAssignCourierToOrder(order, this.auth.hasAnyRole(Role.ADMIN));
  }

  /** A return may be raised only for a delivered or RTO'd order. */
  isReturnEligible(order: OrderDetail | null): boolean {
    return isOrderReturnEligible(order);
  }

  /**
   * Whether "retry delivery" should be surfaced for this order: it's in RTO
   * (returned to origin) or REDISPATCH (lost/damaged by the courier) — both are
   * final for this order (RTO already raised a GST credit note; REDISPATCH
   * already zeroed the customer's outstanding and filed a claim), so the only
   * way to get the customer their order is a NEW order via the existing one-tap
   * Reorder flow (`reorderFrom`), not reopening this one.
   */
  isRetryEligible(order: OrderDetail | null): boolean {
    return isOrderRetryEligible(order);
  }

  protected readonly OrderStatus = OrderStatus;
  protected readonly PaymentStatus = PaymentStatus;
  protected readonly humanize = humanizeStatus;
  /** Grouped status options for the filter dropdown (clubs the raw statuses). */
  protected readonly statusGroups = ORDER_STATUS_GROUPS;
  protected readonly paymentOptions = Object.values(PaymentStatus);

  protected readonly orders = signal<OrderSummary[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  // --- Status filter tabs (grouped, server-side) --------------------------
  protected readonly statusTabs = ORDER_STATUS_TABS;
  /**
   * The currently selected status filter, mirroring the {@code statusGroup}
   * form control ('' → 'ALL'). Drives the active tab highlight. Filtering itself
   * is server-side, so the loaded page already only contains matching orders.
   */
  protected readonly activeStatusGroup = signal<OrderStatusFilter>('ALL');

  /**
   * ADMIN-only salesperson drill-down (from the Leaderboard / Salespeople
   * pages): when set, the listing is narrowed to this user's orders via the
   * backend {@code ?createdBy=} param. {@link createdByName} is just the label
   * for the dismissible chip.
   */
  protected readonly createdByFilter = signal<number | null>(null);
  protected readonly createdByName = signal<string | null>(null);
  /** Settlement Center payment-category drill-down (capture-date based). */
  protected readonly paymentCategoryFilter = signal<SettlementPaymentCategory | null>(null);
  protected readonly paymentAccountFilter = signal<number | null>(null);
  protected readonly paymentFromFilter = signal<string | null>(null);
  protected readonly paymentToFilter = signal<string | null>(null);
  /** Opens the detail drawer once for an exact `?q=...&open=1` deep link. */
  private queryOpenOrderCode: string | null = null;
  /**
   * The orders to render. Filtering is now done server-side (grouped
   * {@code statusGroup} query param), so this simply surfaces the loaded page —
   * kept as a named accessor so the template markup is unchanged.
   */
  protected readonly visibleOrders = computed<OrderSummary[]>(() => this.orders());

  // --- Paging + sort ------------------------------------------------------
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize(TABLE_KEY, 10));
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly sort = signal<SortState>({ field: 'createdAt', dir: 'desc' });

  // --- Filters ------------------------------------------------------------
  protected readonly search = new FormControl<string>('', { nonNullable: true });
  protected readonly filters = new FormGroup({
    statusGroup: new FormControl<string>('', { nonNullable: true }),
    paymentStatus: new FormControl<string>('', { nonNullable: true }),
    // Order source filter. Defaults to '' (All sources) so every order shows,
    // including Shopify; 'PORTAL' = everything except Shopify; 'SHOPIFY' = only
    // Shopify-imported; an exact enum value (SALESPERSON/STORE/…) = that source only.
    source: new FormControl<string>('', { nonNullable: true }),
    // Who fulfils the order: '' = all partners, IN_HOUSE (Ishika Enterprise), QUIKSHIPX or POS.
    // The server uses the same rule as the dashboard's delivery-partner cards, so counts match.
    deliveryPartner: new FormControl<string>('', { nonNullable: true }),
    from: new FormControl<string>('', { nonNullable: true }),
    to: new FormControl<string>('', { nonNullable: true }),
  });

  /**
   * Exact-status drill-down (comma-separated order statuses) from a dashboard stage row, for
   * example the in-house "Handed to delivery" row. Narrower than the status-group tabs, which
   * would fold those orders into the whole Processing group. {@link statusesLabel} is the text
   * of the dismissible chip.
   */
  protected readonly statusesFilter = signal<string | null>(null);
  protected readonly statusesLabel = signal<string | null>(null);

  /** Whether the collapsible filter panel is expanded (collapsed by default). */
  protected readonly filtersOpen = signal(false);
  /** Number of active advanced filters (Status/Payment/From/To), for the toggle badge. */
  protected readonly activeFilterCount = signal(0);

  /** Show/hide the advanced-filter panel. */
  toggleFilters(): void {
    this.filtersOpen.update((open) => !open);
  }

  // --- Bulk selection -----------------------------------------------------
  protected readonly selected = signal<Set<number>>(new Set());
  protected readonly bulkBusy = signal(false);
  protected readonly bulkPreviewLoading = signal(false);
  protected readonly lastSkips = signal<{ id: number; reason: string }[]>([]);
  protected readonly showSkips = signal(false);

  protected readonly selectionCount = computed(() => this.selected().size);
  protected readonly allOnPageSelected = computed(() => {
    const rows = this.orders();
    if (rows.length === 0) {
      return false;
    }
    const sel = this.selected();
    return rows.every((o) => sel.has(o.id));
  });

  /**
   * One-tap WhatsApp message templates for the order detail drawer. Loaded from
   * the server-managed set (V44) on init; falls back to the built-in defaults
   * until they arrive (or if the request fails).
   */
  protected readonly whatsappTemplates = signal<WhatsappTemplate[] | typeof WHATSAPP_TEMPLATES>(
    WHATSAPP_TEMPLATES,
  );

  /** Loads the active server-managed WhatsApp templates (non-fatal on error). */
  private loadWhatsappTemplates(): void {
    this.waTemplates.active().subscribe({
      next: (list) => {
        if (list && list.length > 0) {
          this.whatsappTemplates.set(list);
        }
      },
      error: () => {
        /* keep built-in defaults */
      },
    });
  }

  /**
   * Loads the known delivery partners for the "Assign courier" dropdown
   * (delivery-partner dropdown enhancement; non-fatal on error — the modal
   * falls back to a free-text "other" input only).
   */
  private loadCourierCompanies(): void {
    this.service.courierCompanies().subscribe({
      next: (list) => this.courierCompanies.set(list ?? []),
      error: () => {
        /* fall back to free-text only */
      },
    });
  }

  /**
   * The courier name to display for an order's shipment card: the actual
   * assigned delivery partner when known, else "In-House" for in-house delivery
   * orders, else "QuikShipX" as the default delivery method (never blank/absent
   * per the client's request).
   */
  courierDisplayName(order: OrderDetail): string {
    return courierDisplayName(order);
  }

  /** Whether this order is fulfilled by Shifa's own team (no courier partner, no AWB). */
  isInHouse(order: OrderDetail | null): boolean {
    return isOrderInHouse(order);
  }

  /**
   * Whether this order is an in-shop / counter (POS) pickup — handed over at the
   * store with no delivery partner at all. Such an order is created already
   * closed and must show no courier / in-house fulfilment card.
   */
  isStorePickup(order: OrderDetail | null): boolean {
    return isOrderStorePickup(order);
  }

  // --- Source / courier-partner / tracking (Orders list columns) -----------

  /** Builds the Delhivery public tracking URL for an AWB (QuikShipX ships via Delhivery). */
  trackUrl(awb: string | null | undefined): string | null {
    return delhiveryTrackUrl(awb);
  }

  /** Opens the courier tracking page for an AWB in a new tab (stops the row click). */
  openTracking(awb: string | null | undefined, event?: Event): void {
    event?.stopPropagation();
    const url = this.trackUrl(awb);
    if (url) {
      window.open(url, '_blank', 'noopener');
    }
  }

  /**
   * The best tracking URL for an order (in-house delivery-partner feature):
   * prefers the vendor-provided direct link the backend supplies on
   * {@link OrderDetail.trackingUrl} (a local in-house partner's ready-made page),
   * and otherwise falls back to the Delhivery page built from the AWB (QuikShipX
   * ships via Delhivery). Null when there is nothing to track.
   */
  orderTrackUrl(order: OrderDetail | null | undefined): string | null {
    return orderTrackUrl(order);
  }

  /** True when an order can be tracked (has a vendor link or an AWB). */
  canTrackOrder(order: OrderDetail | null | undefined): boolean {
    return isOrderTrackable(order);
  }

  /**
   * The customer-shareable public tracking link for an order (ENHANCEMENT 2.2):
   * {@code <origin>/track/<token>}. Null when the order has no tracking token
   * (older orders are backfilled, so this is effectively always present).
   */
  customerTrackingLink(order: OrderDetail | null | undefined): string | null {
    const token = order?.trackingToken;
    if (!token) {
      return null;
    }
    return `${window.location.origin}/track/${encodeURIComponent(token)}`;
  }

  /** Copies the customer tracking link to the clipboard (ENHANCEMENT 2.2). */
  copyTrackingLink(order: OrderDetail | null | undefined): void {
    void this.copyText(this.customerTrackingLink(order), 'Tracking link');
  }

  /** Opens WhatsApp to the customer with the public tracking link pre-filled. */
  shareTrackingLinkOnWhatsApp(order: OrderDetail | null | undefined): void {
    const link = this.customerTrackingLink(order);
    if (!order || !link) {
      return;
    }
    const name = (order.customerName ?? '').split(' ')[0] || 'there';
    const message = `Hi ${name}, track your Shifa order ${order.orderCode} here: ${link}`;
    openWhatsApp(order.customerMobile, message);
  }

  /** Opens the best tracking URL for an order in a new tab. */
  openOrderTracking(order: OrderDetail | null | undefined, event?: Event): void {
    event?.stopPropagation();
    const url = this.orderTrackUrl(order);
    if (url) {
      window.open(url, '_blank', 'noopener');
    }
  }

  /** Business label for the order source column: Sales / Store / Shopify. */
  sourceLabel(source: string | null | undefined): string {
    return sourceLabel(source);
  }

  /** Tabler icon for the order source (non-Shopify sources, which use a logo). */
  sourceIcon(source: string | null | undefined): string {
    return sourceIcon(source);
  }

  /** Human label for the lead-source channel (e.g. "Shopify Abandonment Sale"). */
  leadSourceLabel(leadSource: string | null | undefined): string {
    return leadSourceLabel(leadSource);
  }

  /**
   * The courier partner for a list row: 'STORE_PICKUP' for an in-shop (POS)
   * counter sale (no delivery partner), 'IN_HOUSE' when delivered by Shifa's own
   * team, else 'QUIKSHIPX' (the default). A future Blue Dart value would surface
   * here once the backend models it.
   */
  courierPartner(order: OrderSummary): 'IN_HOUSE' | 'QUIKSHIPX' | 'STORE_PICKUP' {
    return courierPartner(order);
  }

  /** Human label for the courier partner column. */
  courierPartnerLabel(order: OrderSummary): string {
    return courierPartnerLabel(order);
  }

  /**
   * What to show in the "Salesperson / Shopify ID" column: for a Shopify order,
   * the Shopify order id (so staff can cross-reference the Shopify admin); for a
   * salesperson order, the salesperson's name; else a dash.
   */
  salespersonCell(order: OrderSummary): string {
    return salespersonCell(order);
  }

  // --- In-house manual delivery status (in-house-delivery feature) ----------

  /** The stage picked in the status control, pending confirmation. */
  protected readonly manualStage = signal<ManualStage | ''>('');
  protected readonly manualVehicle = signal('');
  protected readonly manualNote = signal('');
  protected readonly manualStatusBusy = signal(false);

  setManualStage(value: string): void {
    this.manualStage.set((value || '') as ManualStage | '');
  }

  setManualVehicle(value: string): void {
    this.manualVehicle.set(value ?? '');
  }

  setManualNote(value: string): void {
    this.manualNote.set(value ?? '');
  }

  /**
   * The statuses this order can legally be moved to by hand right now, filtered
   * by what the caller's role is actually allowed to do:
   * <ul>
   *   <li>the warehouse steps (Packed / Handed to delivery) apply to ANY order
   *       and need ADMIN or PACKING_USER — they mirror the Packing page;</li>
   *   <li>the post-handover delivery stages are in-house only (a courier reports
   *       its own progress) and additionally allow the order's salesperson.</li>
   * </ul>
   * Empty when the order has no manual next step (terminal, or awaiting approval).
   */
  allowedManualStages(order: OrderDetail | null): typeof MANUAL_DELIVERY_STAGE_OPTIONS {
    return allowedManualStagesFor(
      order,
      this.auth.hasAnyRole(Role.ADMIN, Role.PACKING_USER),
      this.auth.hasAnyRole(Role.SALESPERSON),
    );
  }

  /** Whether the manual status control should be offered at all. */
  canUpdateDeliveryStatus(order: OrderDetail | null): boolean {
    return this.allowedManualStages(order).length > 0;
  }

  /** The hint for the currently picked stage, for the inline explanation line. */
  manualStageHint(): string | null {
    const stage = this.manualStage();
    return MANUAL_DELIVERY_STAGE_OPTIONS.find((o) => o.value === stage)?.hint ?? null;
  }

  /**
   * Whether a delivery attempt on this order has failed or been refused — the parcel
   * is still in hand, so it can be retried, or closed out by marking it RTO.
   */
  hasFailedDelivery(order: OrderDetail | null): boolean {
    return orderHasFailedDelivery(order);
  }

  /** Applies the picked stage (and, for in-house, the vehicle no.) to the order. */
  updateDeliveryStatus(order: OrderDetail): void {
    const stage = this.manualStage();
    if (!stage || this.manualStatusBusy()) {
      return;
    }
    if ((stage === 'CUSTOMER_REJECTED' || stage === 'DELIVERY_FAILED') && !this.manualNote().trim()) {
      this.toasts.error('Add a short reason before marking this delivery failed or refused.');
      return;
    }
    this.manualStatusBusy.set(true);
    this.service
      .updateDeliveryStatus(order.id, stage, {
        vehicleNumber: this.manualVehicle(),
        note: this.manualNote().trim() || undefined,
      })
      .subscribe({
        next: (updated) => {
          this.manualStatusBusy.set(false);
          this.manualStage.set('');
          this.selectedDetail.set(updated);
          this.toasts.success(
            `${order.orderCode} updated to ${humanizeStatus(updated.orderStatus)}.`,
          );
          this.load();
        },
        error: (err: { error?: { message?: string } }) => {
          this.manualStatusBusy.set(false);
          this.toasts.error(this.concurrencyMessage(err, 'Could not update the delivery status. Please try again.'));
        },
      });
  }

  /**
   * Direct WhatsApp action from an orders-list row (without opening the drawer).
   * Use the active server-managed confirmation template when it has loaded; the
   * built-in body remains the fallback during startup or when the API is unavailable.
   */
  sendWhatsAppSummary(order: OrderSummary, event?: Event): void {
    event?.stopPropagation();
    const context = {
      customerName: order.customerName,
      orderCode: order.orderCode,
      total: order.totalAmount,
    };
    const template = this.whatsappTemplates().find((item) => item.key === 'confirm');
    const message = template ? renderTemplate(template.body, context) : whatsAppMessage('confirm', context);
    if (!openWhatsApp(order.customerMobile, message)) {
      this.toasts.error('No valid mobile number to message on WhatsApp.');
    }
  }

  /** Prevents a contact button from opening the order drawer as well. */
  stopRowClick(event: Event): void {
    event.stopPropagation();
  }

  /**
   * Keyboard activation (Enter / Space) for a clickable order row or card. Only acts when the
   * row itself has focus, so a key press on an inner button, link or checkbox does not also
   * open the drawer.
   */
  openDetailFromKey(event: Event, order: OrderSummary): void {
    if (event.target !== event.currentTarget) {
      return;
    }
    event.preventDefault();
    this.openDetail(order);
  }

  /** Opens the customer's phone app from an order-list row. */
  callCustomer(mobile: string, event?: Event): void {
    event?.stopPropagation();
    window.location.href = `tel:${mobile}`;
  }

  toggleRawHistory(): void {
    this.rawHistoryOpen.update((value) => !value);
  }

  /** Opens WhatsApp for the order's customer with a pre-filled template message. */
  sendWhatsApp(order: OrderDetail, key: string): void {
    const ctx = {
      customerName: order.customerName,
      orderCode: order.orderCode,
      total: order.totalAmount,
      remaining: order.remainingAmount,
      paid: order.amountReceived,
      items: (order.items ?? []).map((li) => ({
        name: li.productName,
        quantity: li.quantity,
        lineTotal: li.lineTotal,
      })),
    };
    const tpl = this.whatsappTemplates().find((t) => t.key === key);
    const message = tpl ? renderTemplate(tpl.body, ctx) : whatsAppMessage(key, ctx);
    const ok = openWhatsApp(order.customerMobile, message);
    if (!ok) {
      this.toasts.error('No valid mobile number to message on WhatsApp.');
    }
  }

  // --- Detail drawer ------------------------------------------------------
  protected readonly selectedDetail = signal<OrderDetail | null>(null);
  /**
   * Active tab in the order detail drawer so its (long) content is split into
   * Details / Items / Payment tabs instead of one long scroll. The action
   * buttons stay pinned below the tabs, visible from any tab.
   */
  protected readonly detailTab = signal<'details' | 'items' | 'payment'>('details');
  protected readonly rawHistoryOpen = signal(false);
  protected readonly canViewRawHistory = computed(() => this.auth.hasAnyRole(Role.ADMIN));
  protected readonly detailLoading = signal(false);
  /** Existing returns for the open order (closes the loop between Returns and Orders). */
  protected readonly orderReturns = signal<ReturnResponse[]>([]);
  private readonly settings = inject(SettingsService);
  protected readonly paymentTransactions = signal<OrderPayment[]>([]);

  // --- ADMIN payment correction -------------------------------------------
  protected readonly paymentCorrectionOpen = signal(false);
  protected readonly paymentCorrectionBusy = signal(false);
  protected readonly paymentCorrectionError = signal<string | null>(null);
  protected readonly paymentCorrectionOrder = signal<OrderDetail | null>(null);
  protected readonly paymentCorrectionMethods = signal<PaymentMethodOption[]>([]);
  protected readonly paymentCorrectionAccounts = signal<PaymentAccountOption[]>([]);
  protected readonly paymentCorrectionForm = new FormGroup({
    amountReceived: new FormControl<number | null>(null, {
      validators: [Validators.required, Validators.min(0)],
    }),
    paymentMethod: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    paymentAccountId: new FormControl<number | null>(null),
    paymentUtr: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.maxLength(80)],
    }),
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  protected readonly todayIst = todayIst;

  // --- ADMIN punched-date correction --------------------------------------
  protected readonly createdDateCorrectionOpen = signal(false);
  protected readonly createdDateCorrectionBusy = signal(false);
  protected readonly createdDateCorrectionError = signal<string | null>(null);
  protected readonly createdDateCorrectionOrder = signal<OrderDetail | null>(null);
  protected readonly createdDateCorrectionForm = new FormGroup({
    correctedDate: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  /**
   * The delivery method picked in the detail drawer for the order awaiting
   * approval, defaulting to the order's own current value (in-house-delivery
   * feature: the admin decides/overrides the delivery partner at approval) —
   * mirrors the same picker on the Approval Queue page so it's available from
   * the Orders page too.
   */
  protected readonly deliveryMethod = signal<'QUIKSHIPX' | 'IN_HOUSE'>('IN_HOUSE');
  protected readonly deliveryMethodOptions = DELIVERY_METHOD_OPTIONS;

  setDeliveryMethod(value: string): void {
    this.deliveryMethod.set(value === 'QUIKSHIPX' ? 'QUIKSHIPX' : 'IN_HOUSE');
  }
  protected readonly detailError = signal<string | null>(null);
  protected readonly invoiceLoading = signal(false);
  protected readonly invoiceError = signal<string | null>(null);
  protected readonly labelLoading = signal(false);
  /** Busy flag for single-order lifecycle actions in the detail drawer. */
  protected readonly detailBusy = signal(false);

  // --- Payment screenshots (admin/accountant review) ----------------------
  /**
   * Object URLs of every payment proof fetched for the open order, in upload
   * order (V65). An order may have several — a part payment plus the balance, or
   * a UPI receipt plus a bank confirmation — so the reviewer sees all of them.
   */
  protected readonly screenshotUrls = signal<string[]>([]);
  protected readonly screenshotLoading = signal(false);
  /** True when a screenshot was expected but could not be fetched. */
  protected readonly screenshotMissing = signal(false);

  /**
   * Whether the acting role may view an order's payment screenshot. The backend
   * gates {@code GET /api/orders/{id}/payment-screenshot} to ACCOUNTANT/ADMIN, so
   * we only fetch/show it for those roles (a salesperson would get a 403).
   */
  protected readonly canViewScreenshot = computed(() =>
    this.auth.hasAnyRole(Role.ADMIN, Role.ACCOUNTANT),
  );

  // --- Create return (Set B — Feature 2) ---------------------------------
  /** Whether the create-return modal is open for the current detail order. */
  protected readonly createReturnOpen = signal(false);
  protected readonly createReturnBusy = signal(false);
  protected readonly createReturnError = signal<string | null>(null);
  protected readonly returnForm = new FormGroup({
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(255)],
    }),
    notes: new FormControl<string>('', { nonNullable: true, validators: [Validators.maxLength(500)] }),
  });

  // --- Manual courier/AWB assignment ("assign courier early" enhancement) ---
  /** Whether the assign-courier modal is open for the current detail order. */
  protected readonly assignCourierOpen = signal(false);
  protected readonly assignCourierBusy = signal(false);
  protected readonly assignCourierError = signal<string | null>(null);
  protected readonly assignCourierForm = new FormGroup({
    courierName: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(150)],
    }),
    awb: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(64)],
    }),
    // The vendor's ready-made tracking link (in-house delivery-partner feature).
    // Optional — a local vendor may give a tracking id, a link, or both.
    trackingUrl: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.maxLength(500)],
    }),
  });

  /** Sentinel select value meaning "type a partner not in the list". */
  protected readonly OTHER_COURIER = '__OTHER__';
  /** Known delivery partners for the "Assign courier" dropdown (delivery-partner dropdown enhancement). */
  protected readonly courierCompanies = signal<CourierCompanyOption[]>([]);
  /** Whether the free-text "other partner" input is shown (sentinel selected, or a name not in the list). */
  protected readonly showOtherCourierInput = signal(false);
  /** The dropdown's own current selection (may be the sentinel value, distinct from the actual courierName). */
  protected readonly courierSelectValue = signal('');

  // --- Real-time activity pill (A3) ---------------------------------------
  /** True when a relevant order event arrived since the last (re)load. */
  protected readonly newActivity = signal(false);
  /** Guards the very first effect run so we don't flag pre-existing events. */
  private activityInitialised = false;
  /** Timestamp (ms) of the newest relevant notification we've accounted for. */
  private lastSeenActivityTs = 0;

  // --- Saved views (A4) ---------------------------------------------------
  /** Busy flag for the CSV/Excel export download (list-export enhancement). */
  protected readonly exporting = signal(false);

  protected readonly savedViews = signal<SavedView[]>([]);
  protected readonly savingView = signal(false);
  protected readonly newViewName = new FormControl<string>('', { nonNullable: true });

  private readonly destroy$ = new Subject<void>();

  constructor() {
    // Watch the shared SSE feed; surface a subtle "new activity" pill when an
    // order the list may contain changes, rather than yanking the page from
    // under the user (A3). Click-to-refresh keeps filters/page/selection.
    effect(() => {
      const notes = this.events.notifications();
      const relevant = notes.filter(
        (n) => n.type === 'ORDER_PACKED' || n.type === 'ORDER_STATUS_CHANGED',
      );
      const newestTs = relevant.length ? relevant[0].receivedAt.getTime() : 0;
      if (!this.activityInitialised) {
        this.activityInitialised = true;
        this.lastSeenActivityTs = newestTs;
        return;
      }
      if (newestTs > this.lastSeenActivityTs) {
        this.lastSeenActivityTs = newestTs;
        this.newActivity.set(true);
      }
    });
  }

  // --- ADMIN punched-date correction --------------------------------------
  canCorrectCreatedDate(order: OrderDetail | null | undefined): boolean {
    return !!order
      && this.auth.hasAnyRole(Role.ADMIN)
      && order.source !== 'SHOPIFY'
      && (order.orderStatus === OrderStatus.PENDING_ADMIN_APPROVAL || order.orderStatus === OrderStatus.APPROVED)
      && !!order.createdAt;
  }

  openCreatedDateCorrection(order: OrderDetail): void {
    if (!this.canCorrectCreatedDate(order)) {
      return;
    }
    this.createdDateCorrectionError.set(null);
    this.createdDateCorrectionBusy.set(false);
    this.createdDateCorrectionForm.reset({
      correctedDate: order.createdAt?.slice(0, 10) ?? '',
      reason: '',
    }, { emitEvent: false });
    this.createdDateCorrectionOrder.set(order);
    this.createdDateCorrectionOpen.set(true);
  }

  closeCreatedDateCorrection(): void {
    if (this.createdDateCorrectionBusy()) {
      return;
    }
    this.createdDateCorrectionOpen.set(false);
    this.createdDateCorrectionOrder.set(null);
    this.createdDateCorrectionError.set(null);
  }

  submitCreatedDateCorrection(): void {
    const order = this.createdDateCorrectionOrder();
    const form = this.createdDateCorrectionForm;
    form.markAllAsTouched();
    const correctedDate = form.controls.correctedDate.value;
    const reason = form.controls.reason.value.trim();
    const currentDate = order?.createdAt?.slice(0, 10) ?? '';
    if (!order || form.invalid || !correctedDate || !reason) {
      this.createdDateCorrectionError.set('Choose a date and enter the correction reason.');
      return;
    }
    if (correctedDate > todayIst()) {
      this.createdDateCorrectionError.set('The punched date cannot be in the future.');
      return;
    }
    if (correctedDate === currentDate) {
      this.createdDateCorrectionError.set('The corrected date is the same as the current punched date.');
      return;
    }
    const payload: CorrectCreatedDateRequest = { correctedDate, reason };
    this.createdDateCorrectionBusy.set(true);
    this.createdDateCorrectionError.set(null);
    this.service.correctCreatedDate(order.id, payload).subscribe({
      next: (updated) => {
        this.createdDateCorrectionBusy.set(false);
        this.createdDateCorrectionOpen.set(false);
        this.createdDateCorrectionOrder.set(null);
        this.selectedDetail.set(updated);
        this.toasts.success(`Punched date corrected for ${updated.orderCode}.`);
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.createdDateCorrectionBusy.set(false);
        this.createdDateCorrectionError.set(
          err?.error?.message ?? 'Could not correct the punched date. Refresh and try again.',
        );
      },
    });
  }

  /** ADMIN-only affordance; the backend repeats the lifecycle and source checks. */
  canCorrectPayment(order: OrderDetail | null | undefined): boolean {
    if (!order || !this.auth.hasAnyRole(Role.ADMIN) || order.source === 'SHOPIFY') {
      return false;
    }
    return !new Set([
      'DELIVERED', 'COD_COLLECTED', 'CLOSED', 'RTO', 'REDISPATCH',
      'CANCELLED', 'REJECTED', 'PAYMENT_REJECTED',
    ]).has(order.orderStatus);
  }

  openPaymentCorrection(order: OrderDetail): void {
    if (!this.canCorrectPayment(order)) {
      return;
    }
    this.paymentCorrectionError.set(null);
    this.paymentCorrectionBusy.set(false);
    forkJoin({
      methods: this.settings.activePaymentMethods(),
      accounts: this.settings.activePaymentAccounts(),
    }).subscribe({
      next: ({ methods, accounts }) => {
        this.paymentCorrectionMethods.set(methods);
        this.paymentCorrectionAccounts.set(accounts);
        const current = this.paymentTransactions()[0];
        const method = methods.some((item) => item.code === current?.paymentMethod)
          ? current?.paymentMethod ?? ''
          : methods.find((item) => item.defaultMethod)?.code ?? methods[0]?.code ?? '';
        this.paymentCorrectionForm.reset({
          amountReceived: Number(order.amountReceived ?? 0),
          paymentMethod: method,
          paymentAccountId: current?.bankAccountId ?? null,
          paymentUtr: current?.utr ?? '',
          reason: '',
        }, { emitEvent: false });
        this.syncPaymentCorrectionAccount();
        this.paymentCorrectionOrder.set(order);
        this.paymentCorrectionOpen.set(true);
      },
      error: () => {
        this.toasts.error('Payment methods or receiving accounts could not be loaded. Refresh and try again.');
      },
    });
  }

  closePaymentCorrection(): void {
    if (this.paymentCorrectionBusy()) {
      return;
    }
    this.paymentCorrectionOpen.set(false);
    this.paymentCorrectionOrder.set(null);
    this.paymentCorrectionError.set(null);
  }

  paymentCorrectionMethodChanged(value: string): void {
    this.paymentCorrectionForm.controls.paymentMethod.setValue(value);
    this.syncPaymentCorrectionAccount();
  }

  paymentCorrectionMethod(): PaymentMethodOption | null {
    const code = this.paymentCorrectionForm.controls.paymentMethod.value;
    return this.paymentCorrectionMethods().find((method) => method.code === code) ?? null;
  }

  paymentCorrectionNeedsAccount(): boolean {
    return this.paymentCorrectionMethod()?.requiresAccount ?? false;
  }

  paymentCorrectionAccountsForMethod(): PaymentAccountOption[] {
    const method = this.paymentCorrectionMethod();
    if (!method?.requiresAccount) {
      return [];
    }
    if (method.linkedAccountType) {
      return this.paymentCorrectionAccounts().filter(
        (account) => account.accountType === method.linkedAccountType,
      );
    }
    return this.paymentCorrectionAccounts();
  }

  private syncPaymentCorrectionAccount(): void {
    const method = this.paymentCorrectionMethod();
    if (!method?.requiresAccount) {
      this.paymentCorrectionForm.controls.paymentAccountId.setValue(null, { emitEvent: false });
      return;
    }
    const options = this.paymentCorrectionAccountsForMethod();
    const current = this.paymentCorrectionForm.controls.paymentAccountId.value;
    if (current && options.some((account) => account.id === current)) {
      return;
    }
    const auto = method.autoAccountId && options.some((account) => account.id === method.autoAccountId)
      ? method.autoAccountId
      : null;
    this.paymentCorrectionForm.controls.paymentAccountId.setValue(auto, { emitEvent: false });
  }

  submitPaymentCorrection(): void {
    const order = this.paymentCorrectionOrder();
    const form = this.paymentCorrectionForm;
    form.markAllAsTouched();
    const amount = form.controls.amountReceived.value;
    const method = this.paymentCorrectionMethod();
    if (!order || form.invalid || amount === null || !method) {
      this.paymentCorrectionError.set('Enter a valid amount, payment method, and reason.');
      return;
    }
    if (amount > Number(order.totalAmount)) {
      this.paymentCorrectionError.set('Amount received cannot be greater than the order total.');
      return;
    }
    const accountId = form.controls.paymentAccountId.value;
    if (amount > 0 && method.requiresAccount && !accountId) {
      this.paymentCorrectionError.set('Select the receiving account for this payment method.');
      return;
    }
    const payload: PaymentCorrectionRequest = {
      amountReceived: amount,
      paymentMethod: method.code,
      paymentAccountId: amount > 0 ? accountId : null,
      paymentUtr: amount > 0 ? form.controls.paymentUtr.value.trim() || null : null,
      reason: form.controls.reason.value.trim(),
    };
    if (!payload.reason) {
      this.paymentCorrectionError.set('Enter the reason for this correction.');
      return;
    }
    this.paymentCorrectionBusy.set(true);
    this.paymentCorrectionError.set(null);
    this.service.correctPayment(order.id, payload).subscribe({
      next: (updated) => {
        this.paymentCorrectionBusy.set(false);
        this.paymentCorrectionOpen.set(false);
        this.paymentCorrectionOrder.set(null);
        this.selectedDetail.set(updated);
        this.loadPaymentTransactions(updated.id);
        this.loadScreenshot(updated);
        this.toasts.success(`Payment details corrected for ${updated.orderCode}.`);
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.paymentCorrectionBusy.set(false);
        this.paymentCorrectionError.set(
          err?.error?.message ?? 'Could not correct the payment details. Refresh and try again.',
        );
      },
    });
  }

  ngOnInit(): void {
    this.initFiltersFromQueryParams();
    this.savedViews.set(loadSavedViews());
    this.load();
    this.loadWhatsappTemplates();
    this.loadCourierCompanies();
    // Reuse the shell's singleton SSE stream (idempotent; no second source).
    this.events.connect();

    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntil(this.destroy$))
      .subscribe((term) => {
        // A free-text search is global. Don't let an active stage tab hide a
        // match that lives in another stage (a common trap: searching an order
        // code while a stage tab is selected shows "no orders in this stage").
        // Snap the stage filter back to "All" whenever the user is searching.
        if (term && term.trim() && this.filters.controls.statusGroup.value) {
          this.filters.controls.statusGroup.setValue('', { emitEvent: false });
          this.syncActiveStatusGroup();
          this.updateActiveFilterCount();
        }
        this.resetAndLoad();
      });

    this.filters.valueChanges.pipe(takeUntil(this.destroy$)).subscribe(() => {
      this.syncActiveStatusGroup();
      this.updateActiveFilterCount();
      this.resetAndLoad();
    });
    this.syncActiveStatusGroup();
    this.updateActiveFilterCount();
  }

  /** Mirrors the {@code statusGroup} control into the tab-highlight signal. */
  private syncActiveStatusGroup(): void {
    const value = this.filters.controls.statusGroup.value;
    this.activeStatusGroup.set((value || 'ALL') as OrderStatusFilter);
  }

  /** Recomputes how many of the advanced filters (Status/Payment/From/To) are set. */
  private updateActiveFilterCount(): void {
    const f = this.filters.getRawValue();
    this.activeFilterCount.set(
      [f.statusGroup, f.paymentStatus, f.source || '', f.deliveryPartner || '', f.from, f.to]
        .filter((v) => !!v).length,
    );
  }

  /**
   * Seeds the search / filter controls from the URL query params so deep links
   * and dashboard drill-downs (?status=&paymentStatus=&from=&to=&q=) land the
   * list pre-filtered. Values are set without emitting so we issue a single
   * initial load (Set A — A2).
   */
  private initFiltersFromQueryParams(): void {
    const qp = this.route.snapshot.queryParamMap;
    const q = qp.get('q');
    if (q) {
      this.search.setValue(q, { emitEvent: false });
      if (qp.get('open') === '1') {
        this.queryOpenOrderCode = q;
      }
    }
    // Accept either the grouped ?statusGroup= or a legacy raw ?status= (mapped
    // to its group) so dashboard drill-downs and old deep links still land
    // pre-filtered. But a search deep link (?q=) is global — never pin it to a
    // single stage, or the searched order (which lives in one stage) would be
    // hidden under a different stage tab.
    const statusGroup = q
      ? ''
      : (normalizeGroupKey(qp.get('statusGroup')) || groupForStatus(qp.get('status')));
    const paymentStatus = qp.get('paymentStatus') ?? '';
    // Optional ?source= deep link (e.g. drilling into Shopify orders).
    // Default (no param) = '' = All sources.
    const source = qp.has('source') ? (qp.get('source') ?? '') : '';
    // Optional ?deliveryPartner= deep link from the dashboard's in-house / partner cards.
    const partnerRaw = (qp.get('deliveryPartner') ?? '').toUpperCase();
    const deliveryPartner = ['IN_HOUSE', 'QUIKSHIPX', 'POS'].includes(partnerRaw) ? partnerRaw : '';
    const from = qp.get('from') ?? '';
    const to = qp.get('to') ?? '';
    if (statusGroup || paymentStatus || source || deliveryPartner || from || to) {
      this.filters.setValue(
        { statusGroup, paymentStatus, source, deliveryPartner, from, to },
        { emitEvent: false },
      );
    }
    if (deliveryPartner) {
      // The partner dropdown lives in the collapsed filter panel; open it so the filter is visible.
      this.filtersOpen.set(true);
    }
    // Optional ?statuses=A,B&label=... exact-status drill-down (a dashboard stage row).
    const statusesRaw = qp.get('statuses');
    if (statusesRaw && /^[A-Za-z_]+(,[A-Za-z_]+)*$/.test(statusesRaw)) {
      this.statusesFilter.set(statusesRaw.toUpperCase());
      this.statusesLabel.set((qp.get('label') ?? '').slice(0, 60) || null);
    }
    // ADMIN-only salesperson drill-down (?createdBy=&name=) from the Leaderboard
    // / Salespeople pages.
    const createdByRaw = qp.get('createdBy');
    if (createdByRaw) {
      const parsed = Number(createdByRaw);
      if (Number.isFinite(parsed)) {
        this.createdByFilter.set(parsed);
        this.createdByName.set(qp.get('name'));
      }
    }
    const paymentCategory = qp.get('paymentCategory') as SettlementPaymentCategory | null;
    if (paymentCategory === 'CASH' || paymentCategory === 'NO_RECEIVING_ACCOUNT' || paymentCategory === 'NAMED_ACCOUNT') {
      this.paymentCategoryFilter.set(paymentCategory);
      const accountRaw = qp.get('paymentAccountId');
      const account = accountRaw == null ? null : Number(accountRaw);
      this.paymentAccountFilter.set(Number.isFinite(account) ? account : null);
      this.paymentFromFilter.set(qp.get('paymentFrom'));
      this.paymentToFilter.set(qp.get('paymentTo'));
    }
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  // --- Loading ------------------------------------------------------------

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    const f = this.filters.getRawValue();
    this.service
      .page({
        q: this.search.value,
        statusGroup: f.statusGroup || null,
        paymentStatus: f.paymentStatus || null,
        source: f.source || null,
        deliveryPartner: f.deliveryPartner || null,
        statuses: this.statusesFilter(),
        from: f.from || null,
        to: f.to || null,
        page: this.page(),
        size: this.size(),
        sort: sortParam(this.sort()),
        createdBy: this.createdByFilter(),
        paymentCategory: this.paymentCategoryFilter(),
        paymentAccountId: this.paymentAccountFilter(),
        paymentFrom: this.paymentFromFilter(),
        paymentTo: this.paymentToFilter(),
      })
      .subscribe({
        next: (res) => {
          this.orders.set(res.content);
          this.totalPages.set(res.totalPages);
          this.totalElements.set(res.totalElements);
          // A date-correction link from the edit page asks the Orders screen to
          // open the exact matching row in the canonical detail drawer.
          if (this.queryOpenOrderCode) {
            const requested = this.queryOpenOrderCode.toLowerCase();
            const match = res.content.find((row) => row.orderCode.toLowerCase() === requested);
            if (match) {
              this.queryOpenOrderCode = null;
              queueMicrotask(() => this.openDetail(match));
            }
          }
          // Drop any selected rows no longer present on the page view.
          this.pruneSelection(res.content);
          this.loading.set(false);
          // We're now in sync with the live feed: clear the activity pill.
          this.acknowledgeActivity();
        },
        error: () => {
          this.loadError.set('Could not load orders. Please try again.');
          this.loading.set(false);
        },
      });
  }

  /**
   * Downloads the current filtered + scoped orders list as CSV or Excel
   * (list-export enhancement). Reuses the exact filter values driving the table
   * so the file matches what's on screen; the server re-applies the role scope.
   */
  exportOrders(format: 'csv' | 'xlsx'): void {
    if (this.exporting()) {
      return;
    }
    this.exporting.set(true);
    const f = this.filters.getRawValue();
    this.service
      .exportOrders(
        {
          q: this.search.value,
          statusGroup: f.statusGroup || null,
          paymentStatus: f.paymentStatus || null,
          source: f.source || null,
          deliveryPartner: f.deliveryPartner || null,
          statuses: this.statusesFilter(),
          from: f.from || null,
          to: f.to || null,
          createdBy: this.createdByFilter(),
        },
        format,
      )
      .subscribe({
        next: (download) => {
          // Prefer the server's name; if the header is unreadable, build the same
          // shifa-orders_<range>.<ext> name here rather than saving a bare "orders".
          this.blobs.save(
            download.blob,
            download.filename,
            reportFilename('Orders', f.from || null, f.to || null, format),
          );
          this.exporting.set(false);
          this.toasts.success('Export ready.');
        },
        error: () => {
          this.toasts.error('Could not export orders. Please try again.');
          this.exporting.set(false);
        },
      });
  }

  /** Reset to the first page (used on any filter/sort change) and reload. */
  private resetAndLoad(): void {
    this.page.set(0);
    this.load();
  }

  /**
   * Selects a status group from the quick tab strip. Writes to the shared
   * {@code statusGroup} filter control ('' for "All"), which triggers a
   * server-side reload via the filters subscription.
   */
  setStatusGroup(group: OrderStatusFilter): void {
    this.filters.controls.statusGroup.setValue(group === 'ALL' ? '' : group);
  }

  goToPage(page: number): void {
    this.page.set(page);
    this.load();
  }

  setSize(size: number): void {
    this.size.set(size);
    writePageSize(TABLE_KEY, size);
    this.resetAndLoad();
  }

  onSort(field: string): void {
    if (!SORT_FIELDS.has(field)) {
      return;
    }
    this.sort.set(toggleSort(this.sort(), field));
    this.resetAndLoad();
  }

  clearSearch(): void {
    this.search.setValue('');
  }

  clearFilters(): void {
    // Drop the exact-status drill-down first and without its own reload: the form reset below
    // reloads once, with no stage filter (two loads with different filters could land out of order).
    this.clearStatuses(false);
    this.filters.reset({
      statusGroup: '', paymentStatus: '', source: '', deliveryPartner: '', from: '', to: '',
    });
    this.search.setValue('');
    this.clearCreatedBy();
    this.clearPaymentDrillDown();
  }

  hasFilters(): boolean {
    const f = this.filters.getRawValue();
    return !!(
      this.search.value ||
      f.statusGroup ||
      f.paymentStatus ||
      f.source ||
      f.deliveryPartner ||
      f.from ||
      f.to ||
      this.statusesFilter() != null ||
      this.createdByFilter() != null ||
      this.paymentCategoryFilter() != null
    );
  }

  /**
   * Clears the ADMIN-only salesperson drill-down: drops the signals, strips the
   * {@code createdBy}/{@code name} query params from the URL, and reloads from
   * the first page.
   */
  clearCreatedBy(): void {
    const wasActive = this.createdByFilter() != null;
    this.createdByFilter.set(null);
    this.createdByName.set(null);
    // Remove the drill-down params from the URL so a refresh doesn't re-apply them.
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { createdBy: null, name: null },
      queryParamsHandling: 'merge',
    });
    if (wasActive) {
      this.resetAndLoad();
    }
  }

  /**
   * Clears the exact-status drill-down: drops the signals, strips the {@code statuses}/{@code label}
   * query params so a refresh does not re-apply them, and reloads from the first page.
   */
  clearStatuses(reload = true): void {
    const wasActive = this.statusesFilter() != null;
    this.statusesFilter.set(null);
    this.statusesLabel.set(null);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { statuses: null, label: null },
      queryParamsHandling: 'merge',
    });
    if (wasActive && reload) {
      this.resetAndLoad();
    }
  }

  protected paymentCategoryLabel(): string {
    switch (this.paymentCategoryFilter()) {
      case 'CASH': return 'Cash amount received';
      case 'NO_RECEIVING_ACCOUNT': return 'No receiving account recorded';
      case 'NAMED_ACCOUNT': return 'Named receiving account';
      default: return '';
    }
  }

  clearPaymentDrillDown(): void {
    const wasActive = this.paymentCategoryFilter() != null;
    this.paymentCategoryFilter.set(null);
    this.paymentAccountFilter.set(null);
    this.paymentFromFilter.set(null);
    this.paymentToFilter.set(null);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { paymentCategory: null, paymentAccountId: null, paymentFrom: null, paymentTo: null },
      queryParamsHandling: 'merge',
    });
    if (wasActive) {
      this.resetAndLoad();
    }
  }

  // --- Bulk selection -----------------------------------------------------

  isSelected(id: number): boolean {
    return this.selected().has(id);
  }

  toggleRow(id: number): void {
    this.selected.update((set) => {
      const next = new Set(set);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  }

  toggleAllOnPage(): void {
    const rows = this.orders();
    this.selected.update((set) => {
      const next = new Set(set);
      const allSelected = rows.every((o) => next.has(o.id));
      if (allSelected) {
        rows.forEach((o) => next.delete(o.id));
      } else {
        rows.forEach((o) => next.add(o.id));
      }
      return next;
    });
  }

  /**
   * Adds every currently-loaded order whose {@code createdAt} falls in the given
   * date bucket to the selection (Today / Yesterday / This week / This month /
   * All on page). Operates on the loaded page (like select-all-on-page); the
   * backend authorises + skips ineligible rows when a bulk action runs.
   */
  selectByDate(bucket: 'today' | 'yesterday' | 'week' | 'month' | 'all'): void {
    const rows = this.orders();
    this.selected.update((set) => {
      const next = new Set(set);
      rows.forEach((o) => {
        if (bucket === 'all' || this.matchesDateBucket(o.createdAt, bucket)) {
          next.add(o.id);
        }
      });
      return next;
    });
  }

  /** Whether an ISO timestamp falls within the named date bucket (local time). */
  private matchesDateBucket(iso: string | undefined, bucket: string): boolean {
    return matchesDateBucket(iso, bucket);
  }

  clearSelection(): void {
    this.selected.set(new Set());
    this.lastSkips.set([]);
    this.showSkips.set(false);
  }

  private pruneSelection(rows: OrderSummary[]): void {
    const ids = new Set(rows.map((o) => o.id));
    this.selected.update((set) => {
      const next = new Set<number>();
      set.forEach((id) => {
        if (ids.has(id)) {
          next.add(id);
        }
      });
      return next;
    });
  }

  // --- Bulk actions -------------------------------------------------------

  approveSelected(): void {
    const ids = [...this.selected()];
    this.previewThenConfirm('APPROVE', ids, 'Approve', (eligible) => {
      this.bulkBusy.set(true);
      this.service.bulkApprove(eligible).subscribe({
        next: (res) => this.afterBulk(res, 'approved'),
        error: (error) => {
          this.bulkBusy.set(false);
          this.toasts.error(this.concurrencyMessage(error, 'Bulk approve failed. Refresh and try again.'));
        },
      });
    });
  }

  markPackedSelected(): void {
    const ids = [...this.selected()];
    this.previewThenConfirm('MARK_PACKED', ids, 'Mark packed', (eligible) => {
      this.bulkBusy.set(true);
      this.service.bulkMarkPacked(eligible).subscribe({
        next: (res) => this.afterBulk(res, 'marked packed'),
        error: (error) => {
          this.bulkBusy.set(false);
          this.toasts.error(this.concurrencyMessage(error, 'Bulk mark-packed failed. Refresh and try again.'));
        },
      });
    });
  }

  private previewThenConfirm(
    action: 'APPROVE' | 'MARK_PACKED' | 'LABELS',
    ids: number[],
    verb: string,
    proceed: (eligible: number[]) => void,
  ): void {
    if (ids.length === 0 || this.bulkBusy() || this.bulkPreviewLoading()) {
      return;
    }
    this.bulkPreviewLoading.set(true);
    this.service.bulkPreview(action, ids).subscribe({
      next: async (preview) => {
        this.bulkPreviewLoading.set(false);
        const eligible = (preview.eligible ?? []).map((item) => item.id);
        const skipped = preview.ineligible ?? [];
        if (eligible.length === 0) {
          this.toasts.info('Nothing is eligible for this action. Refresh the list and try again.');
          this.lastSkips.set(skipped.map((item) => ({ id: item.id, reason: item.reason ?? 'Not eligible.' })));
          this.showSkips.set(true);
          return;
        }
        const skippedText = skipped.length
          ? ` ${skipped.length} will be skipped because their status changed or they are unavailable.`
          : '';
        const confirmed = await this.confirm.confirm({
          title: `${verb} selected orders`,
          message: `${eligible.length} of ${ids.length} selected order${ids.length === 1 ? '' : 's'} are eligible.${skippedText} The server will re-check each order before applying the action.`,
          confirmLabel: verb,
          icon: action === 'APPROVE' ? 'ti-check' : action === 'MARK_PACKED' ? 'ti-package' : 'ti-printer',
        });
        if (confirmed) {
          proceed(eligible);
        }
      },
      error: () => {
        this.bulkPreviewLoading.set(false);
        this.toasts.error('Could not preview the selected orders. Refresh and try again.');
      },
    });
  }

  private afterBulk(
    res: { succeeded: number[]; skipped: { id: number; reason: string }[] },
    verb: string,
  ): void {
    this.bulkBusy.set(false);
    const ok = res.succeeded?.length ?? 0;
    const skipped = res.skipped ?? [];
    if (skipped.length === 0) {
      this.toasts.success(`${ok} ${verb}.`);
    } else {
      this.toasts.info(`${ok} ${verb}, ${skipped.length} skipped.`);
    }
    // Reset the current selection, then surface the skipped rows for review.
    this.clearSelection();
    this.lastSkips.set(skipped);
    this.load();
  }

  printLabelsSelected(): void {
    const ids = [...this.selected()];
    this.previewThenConfirm('LABELS', ids, 'Print labels', (eligible) => {
      this.bulkBusy.set(true);
      this.service.bulkLabels(eligible).subscribe({
        next: (blob) => {
          this.bulkBusy.set(false);
          this.blobs.open(blob, 'order-labels.pdf', 'order-labels.pdf');
          this.toasts.success(`Labels generated for ${eligible.length} order${eligible.length === 1 ? '' : 's'}.`);
          this.clearSelection();
          this.load();
        },
        error: (error) => {
          this.bulkBusy.set(false);
          this.toasts.error(this.concurrencyMessage(error, 'Could not generate labels. Refresh and try again.'));
        },
      });
    });
  }

  toggleSkips(): void {
    this.showSkips.update((v) => !v);
  }

  // --- Real-time activity pill (A3) ---------------------------------------

  /** Refetches the current page/filters after a live-activity nudge. */
  refreshFromActivity(): void {
    this.load();
  }

  /** Marks the live feed as seen so the "new activity" pill hides. */
  private acknowledgeActivity(): void {
    const relevant = this.events
      .notifications()
      .filter((n) => n.type === 'ORDER_PACKED' || n.type === 'ORDER_STATUS_CHANGED');
    this.lastSeenActivityTs = relevant.length ? relevant[0].receivedAt.getTime() : 0;
    this.newActivity.set(false);
  }

  // --- Saved views (A4) ---------------------------------------------------

  /** Applies a saved view: sets the filters + sort, then reloads from page 0. */
  applyView(view: SavedView): void {
    this.search.setValue(view.q ?? '', { emitEvent: false });
    // Prefer a stored group (normalised for pre-collapse keys); fall back to mapping a legacy raw status onto its group.
    const statusGroup = normalizeGroupKey(view.statusGroup) || groupForStatus(view.status);
    this.filters.setValue(
      {
        statusGroup,
        paymentStatus: view.paymentStatus ?? '',
        // Saved views don't carry a source or delivery-partner filter; default to all.
        source: '',
        deliveryPartner: '',
        from: view.from ?? '',
        to: view.to ?? '',
      },
      { emitEvent: false },
    );
    this.syncActiveStatusGroup();
    this.updateActiveFilterCount();
    this.sort.set(this.parseSort(view.sort));
    this.resetAndLoad();
  }

  /** Opens the inline "name this view" input. */
  beginSaveView(): void {
    this.newViewName.setValue('');
    this.savingView.set(true);
  }

  /** Cancels the inline save-view input. */
  cancelSaveView(): void {
    this.savingView.set(false);
    this.newViewName.setValue('');
  }

  /** Persists the current filter set + sort under the typed name. */
  confirmSaveView(): void {
    const name = this.newViewName.value.trim();
    if (!name) {
      return;
    }
    const f = this.filters.getRawValue();
    const view: SavedView = {
      id: newViewId(),
      name,
      q: this.search.value ?? '',
      status: '',
      statusGroup: f.statusGroup,
      paymentStatus: f.paymentStatus,
      from: f.from,
      to: f.to,
      sort: sortParam(this.sort()),
    };
    const next = [...this.savedViews(), view];
    this.savedViews.set(next);
    persistSavedViews(next);
    this.cancelSaveView();
    this.toasts.success(`Saved view "${name}".`);
  }

  /** Deletes a saved view. */
  deleteView(view: SavedView): void {
    const next = this.savedViews().filter((v) => v.id !== view.id);
    this.savedViews.set(next);
    persistSavedViews(next);
  }

  /** Parses a `field,dir` sort expression into a {@link SortState}. */
  private parseSort(sort: string): SortState {
    const [field, dir] = (sort || 'createdAt,desc').split(',');
    return {
      field: field || 'createdAt',
      dir: (dir === 'asc' ? 'asc' : 'desc') as SortDir,
    };
  }

  // --- Helpers ------------------------------------------------------------

  private concurrencyMessage(error: unknown, fallback: string): string {
    const err = error as HttpErrorResponse | undefined;
    if (err?.status === 409 || (err?.error as { code?: string } | undefined)?.code === 'CONCURRENT_UPDATE') {
      return 'This order changed elsewhere. Refresh the order and try again.';
    }
    return (err?.error as { message?: string } | undefined)?.message ?? fallback;
  }

  money(value: Money | undefined): string {
    return formatInr(value as number | string | null | undefined, 2);
  }

  /**
   * The COD remittance-settlement icon for an Orders-list row (V99), or null when
   * nothing has been settled. SETTLED → a green check with a tooltip of the
   * remitted amount + date; PARTIAL → an amber half-circle with the settled amount,
   * the shortfall still to collect, and the date. Lets staff see at a glance which
   * COD orders the courier has already paid out, and which are short.
   */
  settlementIcon(order: OrderSummary): { icon: string; tone: string; tooltip: string } | null {
    return settlementIcon(order);
  }

  /**
   * Whether the COD cash was collected from the customer on delivery
   * (orderStatus === COD_COLLECTED). Drives a small green "cash collected" icon
   * next to the order code on the Orders list so staff can spot collected-on-
   * delivery orders at a glance without opening the drawer. Distinct from the
   * V99 courier-remittance icon (settlementIcon), which is about the COURIER
   * paying US out — this is about the customer paying the courier on delivery.
   */
  collectedOnDelivery(order: OrderSummary): boolean {
    return isCollectedOnDelivery(order);
  }

  // --- Detail drawer ------------------------------------------------------

  /** The list row last opened in the drawer, kept so a failed load can be retried. */
  private lastDetailRequest: OrderSummary | null = null;

  openDetail(order: OrderSummary): void {
    this.lastDetailRequest = order;
    this.detailLoading.set(true);
    this.detailError.set(null);
    this.detailTab.set('details');
    this.rawHistoryOpen.set(false);
    this.selectedDetail.set(null);
    this.quikShipTracking.set(null);
    this.orderReturns.set([]);
    this.paymentTransactions.set([]);
    // Reset the in-house manual status controls so nothing carries over between orders.
    this.manualStage.set('');
    this.manualVehicle.set('');
    this.manualNote.set('');
    this.revokeScreenshot();
    this.screenshotMissing.set(false);
    this.service.detail(order.id).subscribe({
      next: (detail) => {
        this.selectedDetail.set(detail);
        this.detailLoading.set(false);
        // The picker only offers QUIKSHIPX / IN_HOUSE; a STORE_PICKUP (POS) order
        // is created already closed and is never edited here, so coerce any
        // non-QuikShipX value to IN_HOUSE for the picker default.
        this.deliveryMethod.set(detail.deliveryMethod === 'QUIKSHIPX' ? 'QUIKSHIPX' : 'IN_HOUSE');
        // Pre-fill the in-house vehicle field with whatever is already recorded.
        this.manualVehicle.set(detail.vehicleNumber ?? '');
        this.loadScreenshot(detail);
        if (!this.isViewOnly()) {
          this.loadPaymentTransactions(detail.id);
          // Pull live courier tracking (status + timeline) when published to QuikShipX.
          this.loadTracking(detail, { silent: true });
        }
        this.loadOrderReturns(detail.id);
      },
      error: () => {
        this.detailError.set('Could not load this order.');
        this.detailLoading.set(false);
      },
    });
  }

  /** Re-requests the order the drawer failed to load (Retry button in the drawer error state). */
  retryDetail(event?: Event): void {
    // The Retry button is replaced by the loading skeleton, so hand focus to the dialog panel
    // to keep Escape and Tab working while the order reloads.
    (event?.currentTarget as HTMLElement | null)
      ?.closest<HTMLElement>('[role="dialog"]')
      ?.focus({ preventScroll: true });
    if (this.lastDetailRequest) {
      this.openDetail(this.lastDetailRequest);
    }
  }

  closeDetail(): void {
    this.selectedDetail.set(null);
    this.detailError.set(null);
    this.quikShipTracking.set(null);
    this.orderReturns.set([]);
    this.paymentTransactions.set([]);
    this.revokeScreenshot();
    this.screenshotMissing.set(false);
  }

  private loadPaymentTransactions(orderId: number): void {
    this.service.payments(orderId).subscribe({
      next: (payments) => this.paymentTransactions.set(payments),
      error: () => this.paymentTransactions.set([]),
    });
  }

  /**
   * Loads existing returns for the open order (non-fatal on error — the
   * backend gates {@code /api/admin/returns/*} to ADMIN/ACCOUNTANT/CA, so a
   * salesperson viewing the drawer simply sees no returns section rather than
   * an error).
   */
  private loadOrderReturns(orderId: number): void {
    if (!this.auth.hasAnyRole(Role.ADMIN, Role.ACCOUNTANT)) {
      return;
    }
    this.returnsService.byOrder(orderId).subscribe({
      next: (returns) => this.orderReturns.set(returns),
      error: () => this.orderReturns.set([]),
    });
  }

  /**
   * Fetches EVERY payment proof for the order as blobs (admin/accountant only) so
   * the reviewer can approve/reject against all the proof on file (V65). No-op
   * when the role can't view them.
   *
   * <p>Enumerates the proofs first, then fetches each one. A proof whose bytes
   * cannot be loaded is skipped rather than failing the whole set, so one broken
   * object never hides the others. If the listing itself fails we fall back to the
   * legacy single-proof endpoint, which keeps the drawer working against an order
   * whose proofs predate V65.
   */
  private loadScreenshot(order: OrderDetail): void {
    this.revokeScreenshot();
    this.screenshotMissing.set(false);
    if (!this.canViewScreenshot()) {
      return;
    }
    // Always ask the server rather than trusting the `paymentScreenshotAvailable`
    // flag alone: the flag can be stale (e.g. an order whose screenshot was stored
    // under a different storage provider), so we let the response decide. No proofs
    // shows the neutral empty state; a genuine failure shows "could not load".
    this.screenshotLoading.set(true);
    this.service.paymentScreenshots(order.id).subscribe({
      next: (shots) => {
        if (shots.length === 0) {
          this.screenshotLoading.set(false);
          return;
        }
        forkJoin(
          shots.map((shot) =>
            this.service
              .paymentScreenshotById(order.id, shot.id)
              .pipe(catchError(() => of(null))),
          ),
        ).subscribe((blobs) => {
          const urls = blobs
            .filter((blob): blob is Blob => blob !== null)
            .map((blob) => URL.createObjectURL(blob));
          this.screenshotUrls.set(urls);
          // Every proof was listed but none could be fetched — a real failure.
          this.screenshotMissing.set(urls.length === 0);
          this.screenshotLoading.set(false);
        });
      },
      error: () => this.loadLegacyScreenshot(order),
    });
  }

  /**
   * Fallback to the pre-V65 single-proof endpoint when the proof listing is
   * unavailable, so the drawer still shows the primary screenshot.
   */
  private loadLegacyScreenshot(order: OrderDetail): void {
    this.service.paymentScreenshot(order.id).subscribe({
      next: (blob) => {
        this.screenshotUrls.set([URL.createObjectURL(blob)]);
        this.screenshotLoading.set(false);
      },
      error: (err) => {
        // 404 = the order genuinely has no screenshot on file (neutral state).
        this.screenshotMissing.set(err?.status !== 404);
        this.screenshotLoading.set(false);
      },
    });
  }

  /** Revokes and clears every object URL held for the payment proofs. */
  private revokeScreenshot(): void {
    for (const url of this.screenshotUrls()) {
      URL.revokeObjectURL(url);
    }
    this.screenshotUrls.set([]);
  }

  // --- Order-detail presentation helpers (mobile redesign) ---------------

  /** `<img (error)>` fallback for line-item thumbnails → shared placeholder. */
  protected readonly onImageError = imageErrorFallback;

  /**
   * Two-letter initials for the customer avatar chip (we have no customer
   * photos, so the detail view uses an initials chip in Shifa green).
   */
  customerInitials(name: string | null | undefined): string {
    return customerInitials(name);
  }

  /**
   * Coarse colour group for the status pill: green = completed/delivered,
   * red = cancelled/rejected/failed, amber = everything still in flight
   * (processing steps + pending approval).
   */
  statusPillClass(status: OrderStatus): string {
    return statusPillClass(status);
  }

  /** Human label for the payment authenticity-verification pill (product-audit §4.4). */
  paymentVerificationLabel(status: string | null | undefined): string {
    return paymentVerificationLabel(status);
  }

  /** Tabler badge tone for the payment-verification pill. */
  paymentVerificationClass(status: string | null | undefined): string {
    return paymentVerificationClass(status);
  }

  /** Human label for a manually-marked RTO reason (label redesign feature). */
  rtoReasonLabel(reason: RtoReasonValue | null | undefined): string {
    return rtoReasonLabel(reason);
  }

  /** Human label for a categorized rejection reason (rejection-status feature). */
  rejectReasonLabel(reason: string | null | undefined): string {
    return rejectReasonLabel(reason);
  }

  /** Whether this order is in a rejected state (admin or payment-panel). */
  isRejected(status: string | null | undefined): boolean {
    return isRejectedStatus(status);
  }

  /** Short relative time (enhancement: relative timestamps) — shown alongside the exact date, not instead of it. */
  protected readonly relativeTime = relativeTime;

  /**
   * Builds the order-detail visual status timeline (enhancement: order status
   * timeline) — a friendly "Placed → Packed → Shipped → Delivered" stepper with
   * real timestamps drawn from the order's status-history rows, folding the many
   * raw statuses into the same business-facing groups the Orders page filter
   * uses (so a less-technical salesperson reads one consistent vocabulary).
   *
   * <p>Cancelled/Failed-Returned orders replace the happy path's tail with their
   * own single terminal step, since those are exceptions to (not steps on) the
   * normal delivery journey.
   */
  orderTimelineSteps(order: OrderDetail): OrderTimelineStep[] {
    return orderTimelineSteps(order);
  }

  /** Subtotal = sum of line totals (Money is a decimal string). */
  subtotal(order: OrderDetail): string {
    return orderSubtotalLabel(order);
  }

  /**
   * Thumbnail for an order line item. Resolves the line product's primary image
   * key (supplied by the backend order-detail response) to a URL via
   * {@link resolveImageUrl}; falls back to the shared placeholder when the line
   * has no image key. A broken image swaps to the placeholder via the
   * {@code (error)} handler.
   */
  lineItemThumb(line: OrderDetailLine): string {
    return resolveImageUrl(line.imageKey, PLACEHOLDER_PRODUCT_IMAGE);
  }

  /** Whether the order carries a positive discount (drives the discount totals line). */
  hasDiscount(order: OrderDetail): boolean {
    return orderHasDiscount(order);
  }

  /** The discount formatted as a "- ₹X" reduction for the totals breakdown. */
  discountDisplay(order: OrderDetail): string {
    return orderDiscountLabel(order);
  }

  /** Google Maps search deep link for the order's delivery address. */
  mapsUrl(order: OrderDetail): string {
    return orderMapsUrl(order);
  }

  downloadInvoice(order: OrderDetail): void {
    this.invoiceLoading.set(true);
    this.invoiceError.set(null);
    this.service.invoice(order.id).subscribe({
      next: (blob) => {
        this.blobs.open(blob, `invoice-${order.orderCode}.pdf`, 'invoice.pdf');
        this.invoiceLoading.set(false);
      },
      error: () => {
        this.invoiceError.set('Could not generate the invoice. Please try again.');
        this.invoiceLoading.set(false);
      },
    });
  }

  /** Whether the acting role may print the packing label (ADMIN only here). */
  canPrintLabel(): boolean {
    return this.auth.hasAnyRole(Role.ADMIN);
  }

  /** Opens the internal packing label PDF (barcode + details) for printing. */
  printLabel(order: OrderDetail): void {
    this.labelLoading.set(true);
    this.service.label(order.id).subscribe({
      next: (blob) => {
        this.blobs.open(blob, `label-${order.orderCode}.pdf`, 'label.pdf');
        this.labelLoading.set(false);
      },
      error: () => {
        this.toasts.error('Could not open the label. Please try again.');
        this.labelLoading.set(false);
      },
    });
  }

  // --- Single-order lifecycle action (Req 7.5) ---------------------------

  /**
   * Whether the acting role may approve this order from the detail view. Admin
   * only, and only while the order is awaiting approval. Reuses the existing
   * bulk-approve wiring for a single id — no new backend endpoint (Req 7.5).
   */
  canApprove(order: OrderDetail | null): boolean {
    return canApproveOrder(order, this.auth.hasAnyRole(Role.ADMIN));
  }

  /**
   * Approves the open order (admin, pending only), carrying the delivery
   * method picked in the drawer (defaults to the order's own current value,
   * i.e. In-house — mirrors the Approval Queue page's picker).
   */
  async approveOne(order: OrderDetail): Promise<void> {
    if (!this.canApprove(order) || this.detailBusy()) {
      return;
    }
    const confirmed = await this.confirm.confirm({
      title: 'Approve order',
      message: `Approve order ${order.orderCode}?`,
      confirmLabel: 'Approve',
      icon: 'ti-check',
    });
    if (!confirmed) {
      return;
    }
    this.detailBusy.set(true);
    this.service.approve(order.id, this.deliveryMethod()).subscribe({
      next: (updated) => {
        this.detailBusy.set(false);
        this.toasts.success(`Order ${order.orderCode} approved.`);
        this.selectedDetail.set(updated);
        this.load();
      },
      error: () => {
        this.detailBusy.set(false);
        this.toasts.error('Could not approve the order. Please try again.');
      },
    });
  }

  /**
   * Whether the admin may save the delivery method on its own (change-delivery-
   * method feature). Admin only, pre-dispatch stages (mirrors the server-side
   * guard — the server enforces it regardless). A Shopify order is managed from
   * the store, so its delivery method is not changed here.
   */
  canSaveDeliveryMethod(order: OrderDetail | null): boolean {
    return canChangeDeliveryMethod(order, this.auth.hasAnyRole(Role.ADMIN));
  }

  /** Whether the drawer's picked delivery method differs from the saved one. */
  deliveryMethodChanged(order: OrderDetail | null): boolean {
    return isDeliveryMethodChanged(order, this.deliveryMethod());
  }

  /**
   * Saves the delivery method picked in the drawer WITHOUT approving the order
   * (change-delivery-method feature). Persists just the delivery partner; the
   * order's lifecycle status is unchanged.
   */
  saveDeliveryMethod(order: OrderDetail): void {
    if (!this.canSaveDeliveryMethod(order) || this.detailBusy()) {
      return;
    }
    this.detailBusy.set(true);
    this.service.updateDeliveryMethod(order.id, this.deliveryMethod()).subscribe({
      next: (updated) => {
        this.detailBusy.set(false);
        this.toasts.success(`Delivery method saved for ${order.orderCode}.`);
        this.selectedDetail.set(updated);
        this.load();
      },
      error: () => {
        this.detailBusy.set(false);
        this.toasts.error('Could not save the delivery method. Please try again.');
      },
    });
  }

  /**
   * Re-routes a QuikShipX order that the courier failed on (e.g. non-serviceable
   * pincode) to our own In-House delivery (courier-failure re-route feature).
   * Reuses the delivery-method endpoint, which also detaches the order from
   * QuikShipX (cancels any shipment, clears the failure). The order then flows
   * through the in-house packing/delivery path.
   */
  async switchToInHouse(order: OrderDetail): Promise<void> {
    if (!this.canSaveDeliveryMethod(order) || this.detailBusy()) {
      return;
    }
    const confirmed = await this.confirm.confirm({
      title: 'Switch to In-House delivery',
      message: `QuikShipX could not ship ${order.orderCode}. Deliver it with our own In-House team instead? `
        + `This removes it from QuikShipX.`,
      confirmLabel: 'Switch to In-House',
      icon: 'ti-home-move',
    });
    if (!confirmed) {
      return;
    }
    this.detailBusy.set(true);
    this.service.updateDeliveryMethod(order.id, 'IN_HOUSE').subscribe({
      next: (updated) => {
        this.detailBusy.set(false);
        this.toasts.success(`${order.orderCode} switched to In-House delivery.`);
        this.selectedDetail.set(updated);
        this.deliveryMethod.set('IN_HOUSE');
        this.load();
      },
      error: () => {
        this.detailBusy.set(false);
        this.toasts.error('Could not switch to In-House delivery. Please try again.');
      },
    });
  }

  // --- QuikShipX shipment (courier integration) --------------------------

  /** Busy flag for the QuikShipX publish action in the detail drawer. */
  protected readonly quikShipBusy = signal(false);

  /** Whether the current user may (re)publish an order to QuikShipX (ADMIN). */
  protected readonly canManageQuikShip = computed(() => this.auth.hasAnyRole(Role.ADMIN));

  /** Live QuikShipX tracking (status + scan timeline) for the open order. */
  protected readonly quikShipTracking = signal<QuikShipTracking | null>(null);
  protected readonly trackLoading = signal(false);

  /**
   * Fetches live QuikShipX tracking for the open order (current status + scan
   * timeline) and refreshes the internal status server-side. No-op when the order
   * has no shipment yet. Called on drawer open and by the manual refresh button.
   */
  loadTracking(order: OrderDetail | null, opts: { silent?: boolean } = {}): void {
    if (!order || !order.quikShipXStatus) {
      this.quikShipTracking.set(null);
      return;
    }
    this.trackLoading.set(true);
    this.service.quikShipTrack(order.id).subscribe({
      next: (t) => {
        this.quikShipTracking.set(t);
        this.trackLoading.set(false);
      },
      error: () => {
        this.trackLoading.set(false);
        if (!opts.silent) {
          this.toasts.error('Could not fetch tracking from QuikShipX.');
        }
      },
    });
  }

  /** Hover title for the Orders-list QuikShipX chip: status + order id + AWB. */
  quikShipTitle(order: OrderSummary): string {
    return quikShipTitle(order);
  }

  /** Copies text (QuikShipX order id / AWB) to the clipboard with a toast. */
  async copyText(text: string | null | undefined, label: string): Promise<void> {
    if (!text) {
      return;
    }
    try {
      await navigator.clipboard.writeText(text);
      this.toasts.success(`${label} copied`);
    } catch {
      this.toasts.error('Could not copy to clipboard.');
    }
  }

  /**
   * Whether to show the friendly business-stage label (e.g. "Shipped") instead of
   * the raw internal status on the Orders list — on for salespeople, who found the
   * raw courier statuses confusing; admins/accountants/packers keep the precise
   * status badge.
   */
  protected readonly useStageLabel = computed(() => this.auth.hasAnyRole(Role.SALESPERSON));

  /** The friendly business-stage label for a raw order status (Change 2). */
  stageLabel(status: OrderStatus): string {
    return stageLabelForStatus(status);
  }

  /** Tabler badge class for the friendly stage label, coloured by lifecycle stage. */
  stageBadgeClass(status: OrderStatus): string {
    return stageBadgeClass(status);
  }

  /**
   * A POS (store) order that is held waiting for the balance to be collected at the counter.
   * It stays at "Pending approval" in the data, but it is not an approval item, so the screens
   * say what it is actually waiting for.
   */
  awaitingCounter(order: { source?: string | null; orderStatus: string; codAmount?: string | null }): boolean {
    return (
      order.source === 'STORE' &&
      order.orderStatus === 'PENDING_ADMIN_APPROVAL' &&
      Number(order.codAmount ?? 0) > 0
    );
  }

  /** Whether a QuikShipX status indicates a permanent shipping failure (needs re-route). */
  isQuikShipFailed(status: string | null | undefined): boolean {
    return isQuikShipFailed(status);
  }

  /** Tabler badge class for a QuikShipX status label (colour by lifecycle stage). */
  quikShipBadgeClass(status: string | null | undefined): string {
    return quikShipBadgeClass(status);
  }

  /** Whether the open order has a QuikShip courier label available to print. */
  hasQuikShipLabel(order: OrderDetail | null): boolean {
    return orderHasQuikShipLabel(order);
  }

  /**
   * Whether a QuikShipX order is published but still has no tracking id (its
   * courier label — only produced at allot time — is absent while a QuikShipX
   * status exists). This is the "stuck at Confirmed, no AWB" state the admin can
   * recover with the retry action. In-house orders never go through QuikShipX.
   */
  needsTrackingId(order: OrderDetail | null): boolean {
    return orderNeedsTrackingId(order);
  }

  /** Opens the QuikShipX-hosted courier label PDF in a new tab (when allotted). */
  printQuikShipLabel(order: OrderDetail): void {
    if (!order.quikShipXLabelUrl) {
      this.toasts.error('No QuikShip label is available yet — the tracking id is still being allotted.');
      return;
    }
    window.open(order.quikShipXLabelUrl, '_blank', 'noopener');
  }

  /**
   * Admin recovery for a stuck QuikShipX order (no tracking id yet): re-queues the
   * failed/missing QuikShipX step so the drainer allots the tracking id. Idempotent.
   */
  retryQuikShip(order: OrderDetail): void {
    if (!this.canManageQuikShip() || this.quikShipBusy()) {
      return;
    }
    this.quikShipBusy.set(true);
    this.service.quikShipRetry(order.id).subscribe({
      next: (ack) => {
        this.quikShipBusy.set(false);
        if (ack.queued) {
          this.toasts.success(ack.message);
          this.loadTracking(order, { silent: true });
        } else {
          this.toasts.info(ack.message);
        }
      },
      error: () => {
        this.quikShipBusy.set(false);
        this.toasts.error('Could not retry QuikShipX for this order. Please try again.');
      },
    });
  }

  /** (Re)queues the open order for publication to QuikShipX (ADMIN). */
  publishToQuikShip(order: OrderDetail): void {
    if (!this.canManageQuikShip() || this.quikShipBusy()) {
      return;
    }
    this.quikShipBusy.set(true);
    this.service.quikShipPublish(order.id).subscribe({
      next: (ack) => {
        this.quikShipBusy.set(false);
        if (ack.queued) {
          this.toasts.success(ack.message);
        } else {
          this.toasts.info(ack.message);
        }
      },
      error: () => {
        this.quikShipBusy.set(false);
        this.toasts.error('Could not queue the order for QuikShipX. Please try again.');
      },
    });
  }

  // --- Create return (Set B — Feature 2) ---------------------------------

  openCreateReturn(): void {
    this.createReturnError.set(null);
    this.returnForm.reset({ reason: '', notes: '' });
    this.createReturnOpen.set(true);
  }

  closeCreateReturn(): void {
    this.createReturnOpen.set(false);
    this.createReturnError.set(null);
  }

  submitCreateReturn(): void {
    const order = this.selectedDetail();
    if (!order || this.createReturnBusy() || this.returnForm.invalid) {
      this.returnForm.markAllAsTouched();
      return;
    }
    const raw = this.returnForm.getRawValue();
    this.createReturnBusy.set(true);
    this.createReturnError.set(null);
    this.returnsService
      .create({
        orderId: String(order.id),
        reason: raw.reason.trim(),
        notes: raw.notes.trim() || undefined,
      })
      .subscribe({
        next: () => {
          this.createReturnBusy.set(false);
          this.closeCreateReturn();
          this.toasts.success(`Return created for ${order.orderCode}.`);
        },
        error: () => {
          this.createReturnBusy.set(false);
          this.createReturnError.set('Could not create the return. Please try again.');
        },
      });
  }

  // --- Manual courier/AWB assignment ("assign courier early" enhancement) ---

  openAssignCourier(order: OrderDetail): void {
    this.assignCourierError.set(null);
    const currentName = order.courierName ?? '';
    const knownNames = this.courierCompanies().map((c) => c.name);
    // Pre-select the current courier in the dropdown when it's a known partner;
    // otherwise default to "In-House" (or fall back to the free-text "other"
    // input pre-filled with the unrecognised name).
    const isKnown = currentName !== '' && knownNames.includes(currentName);
    const isOther = currentName !== '' && !isKnown;
    this.showOtherCourierInput.set(isOther);
    this.courierSelectValue.set(isOther ? this.OTHER_COURIER : currentName || 'In-House');
    this.assignCourierForm.reset({
      courierName: isOther ? currentName : isKnown ? currentName : 'In-House',
      awb: order.awb ?? '',
      trackingUrl: order.trackingUrl ?? '',
    });
    this.syncAwbRequirement();
    this.assignCourierOpen.set(true);
  }

  closeAssignCourier(): void {
    this.assignCourierOpen.set(false);
    this.assignCourierError.set(null);
  }

  /** The dropdown's change handler: toggles the free-text "other partner" input. */
  onCourierSelectChange(value: string): void {
    this.courierSelectValue.set(value);
    if (value === this.OTHER_COURIER) {
      this.showOtherCourierInput.set(true);
      this.assignCourierForm.controls.courierName.setValue('');
    } else {
      this.showOtherCourierInput.set(false);
      this.assignCourierForm.controls.courierName.setValue(value);
    }
    this.syncAwbRequirement();
  }

  /**
   * Whether an AWB must be supplied: only for a real courier partner. An
   * In-House delivery has no tracking number at all, so the field is optional
   * there (in-house-delivery feature) — the label then prints our own order
   * barcode, which the packing/RTO scan resolves.
   */
  awbRequired(): boolean {
    return this.courierSelectValue() !== 'In-House';
  }

  /** Applies/removes the AWB required-validator to match the selected partner. */
  private syncAwbRequirement(): void {
    const awb = this.assignCourierForm.controls.awb;
    awb.setValidators(
      this.awbRequired()
        ? [Validators.required, Validators.maxLength(64)]
        : [Validators.maxLength(64)],
    );
    awb.updateValueAndValidity({ emitEvent: false });
  }

  submitAssignCourier(): void {
    const order = this.selectedDetail();
    if (!order || this.assignCourierBusy() || this.assignCourierForm.invalid) {
      this.assignCourierForm.markAllAsTouched();
      return;
    }
    const raw = this.assignCourierForm.getRawValue();
    this.assignCourierBusy.set(true);
    this.assignCourierError.set(null);
    this.service.assignCourier(order.id, raw.courierName.trim(), raw.awb.trim(), raw.trackingUrl.trim()).subscribe({
      next: () => {
        this.assignCourierBusy.set(false);
        this.closeAssignCourier();
        this.toasts.success(`Courier assigned for ${order.orderCode}.`);
        // Refresh the open drawer so the shipment card + label barcode reflect
        // the newly-assigned courier/AWB immediately.
        this.service.detail(order.id).subscribe({
          next: (updated) => this.selectedDetail.set(updated),
          error: () =>
            this.toasts.error(
              'Courier assigned, but the order could not be refreshed. Reopen the order to see the latest details.',
            ),
        });
      },
      error: () => {
        this.assignCourierBusy.set(false);
        this.assignCourierError.set('Could not assign the courier. Please try again.');
      },
    });
  }
}
