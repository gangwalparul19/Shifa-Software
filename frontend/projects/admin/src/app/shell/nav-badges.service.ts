import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { AuthService, Role } from 'core';
import { AdminEventsService } from '../dashboard/admin-events.service';
import { AdminEventType, AdminNotification } from '../dashboard/dashboard.model';
import { DashboardService } from '../dashboard/dashboard.service';
import { ExceptionsService } from '../exceptions/exceptions.service';

/** Wait this long after a relevant live event before re-reading the counts (one refresh per burst). */
const REFRESH_DEBOUNCE_MS = 5000;

/** Largest number shown as is; anything above it reads "99+". */
const BADGE_CAP = 99;

/**
 * Live events that can change one of the menu counts. A burst of them produces one refresh.
 * The feed also carries WHATSAPP_FAILED and ORDER_PACKED, which never move these numbers.
 */
const RELEVANT_EVENTS: ReadonlySet<AdminEventType> = new Set<AdminEventType>([
  'ORDER_AWAITING_APPROVAL',
  'ORDER_STATUS_CHANGED',
  'PAYMENT_VERIFICATION_CHANGED',
  'CLAIM_FILED_REQUIRED',
  'COURIER_ASSIGN_FAILED',
  'SHIPMENT_FAILED',
  'NOTIFICATION',
]);

/**
 * Count badges next to four admin menu links: Approval Queue (orders waiting for approval),
 * Payments (payments waiting to be verified), Shipping failures (QuikShip orders to move to
 * Ishika Enterprise) and Exception Center (everything on that page).
 *
 * <p>ADMIN only: for any other role {@link count} always answers 0, so no badge is drawn and no
 * request is made. The numbers come from endpoints the admin dashboard already uses
 * ({@code GET /api/admin/dashboard/owner-snapshot} for approvals and payments, and
 * {@code GET /api/admin/exceptions} for the exceptions total), so they match the dashboard tiles
 * and the Exception Center header. They are read once when the shell starts and again, at most
 * once every few seconds, when the existing live (SSE) feed reports something that may have changed
 * them. There is no timer-based polling. A failed request keeps the previous number and shows nothing
 * to the user (no toast).
 */
@Injectable({ providedIn: 'root' })
export class NavBadgesService {
  private readonly dashboard = inject(DashboardService);
  private readonly exceptions = inject(ExceptionsService);
  private readonly events = inject(AdminEventsService);
  private readonly auth = inject(AuthService);

  private readonly active = signal(false);
  private readonly approvals = signal(0);
  private readonly payments = signal(0);
  private readonly shippingFailures = signal(0);
  private readonly exceptionTotal = signal(0);

  private refreshTimer: ReturnType<typeof setTimeout> | null = null;
  /** Bumped on every load so a slow, older answer cannot overwrite a newer one. */
  private snapshotRequest = 0;
  private exceptionsRequest = 0;
  /** Newest feed entry already looked at, to find only what arrived since. */
  private lastSeen: AdminNotification | null = null;

  constructor() {
    // React to the live feed. The feed is newest-first, so everything in front of the entry seen
    // last time is new. Entries that do not touch the counts are ignored.
    effect(() => {
      const feed = this.events.notifications();
      untracked(() => this.onFeed(feed));
    });
  }

  /**
   * Starts the counts for the signed-in user: loads them once and begins reacting to live events.
   * Safe to call repeatedly; does nothing for any role other than ADMIN.
   */
  start(): void {
    if (this.active() || !this.auth.hasAnyRole(Role.ADMIN)) {
      return;
    }
    this.active.set(true);
    this.load();
  }

  /** Stops reacting, drops pending work and clears the numbers (sign-out / shell teardown). */
  stop(): void {
    this.active.set(false);
    if (this.refreshTimer) {
      clearTimeout(this.refreshTimer);
      this.refreshTimer = null;
    }
    this.snapshotRequest++;
    this.exceptionsRequest++;
    this.approvals.set(0);
    this.payments.set(0);
    this.shippingFailures.set(0);
    this.exceptionTotal.set(0);
  }

  /**
   * The number to show beside the menu link with this path, or 0 for none. Reads signals, so a
   * template that calls it updates itself when a count changes.
   */
  count(path: string): number {
    if (!this.active()) {
      return 0;
    }
    switch (path) {
      case '/approval-queue':
        return this.approvals();
      case '/payments':
        return this.payments();
      case '/shipping-failures':
        return this.shippingFailures();
      case '/exceptions':
        return this.exceptionTotal();
      default:
        return 0;
    }
  }

  /** Text inside the badge: the number, or "99+" above the cap. */
  display(count: number): string {
    return count > BADGE_CAP ? `${BADGE_CAP}+` : String(count);
  }

  private onFeed(feed: AdminNotification[]): void {
    const newest = feed.length > 0 ? feed[0] : null;
    if (!this.active()) {
      this.lastSeen = newest;
      return;
    }
    let relevant = false;
    for (const item of feed) {
      if (item === this.lastSeen) {
        break;
      }
      if (RELEVANT_EVENTS.has(item.type)) {
        relevant = true;
        break;
      }
    }
    this.lastSeen = newest;
    if (relevant) {
      this.scheduleRefresh();
    }
  }

  private scheduleRefresh(): void {
    if (this.refreshTimer) {
      return;
    }
    this.refreshTimer = setTimeout(() => {
      this.refreshTimer = null;
      if (this.active()) {
        this.load();
      }
    }, REFRESH_DEBOUNCE_MS);
  }

  /** Reads all three numbers. Each request stands alone, so one failing does not hide the others. */
  private load(): void {
    const snapshotId = ++this.snapshotRequest;
    this.dashboard.ownerSnapshot().subscribe({
      next: (snapshot) => {
        if (snapshotId !== this.snapshotRequest || !this.active()) {
          return;
        }
        this.approvals.set(this.toCount(snapshot.approvalsWaiting));
        this.payments.set(this.toCount(snapshot.paymentsPending));
        this.shippingFailures.set(this.toCount(snapshot.stuckShipments));
      },
      error: () => {
        /* silent: keep whatever number was shown */
      },
    });

    const exceptionsId = ++this.exceptionsRequest;
    this.exceptions.list().subscribe({
      next: (response) => {
        if (exceptionsId !== this.exceptionsRequest || !this.active()) {
          return;
        }
        this.exceptionTotal.set(this.toCount(response.total));
      },
      error: () => {
        /* silent: keep whatever number was shown */
      },
    });
  }

  private toCount(value: number | null | undefined): number {
    return typeof value === 'number' && Number.isFinite(value) && value > 0 ? Math.floor(value) : 0;
  }
}
