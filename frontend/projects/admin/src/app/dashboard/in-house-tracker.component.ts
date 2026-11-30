import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InrPipe } from '../shared/inr.pipe';
import { IN_HOUSE_PARTNER_NAME } from '../shared/delivery-partner';
import { PeriodPickerComponent } from '../shared/period-picker.component';
import {
  PeriodSelection,
  isUsableSelection,
  periodDates,
  periodQuery,
} from '../shared/period-selection';
import { InHouseStage, InHouseSummary } from './dashboard.model';
import { DashboardService } from './dashboard.service';

/** Today, until the admin picks another period. */
const TODAY: PeriodSelection = { period: 'TODAY', from: '', to: '' };

/**
 * ADMIN-only tracker for in-house ("Ishika Enterprise") deliveries.
 *
 * <p>In-house orders are delivered and paid for by Shifa's own team, so no courier reports on
 * them and no courier remits the COD. This card puts that work in one place: COD still to
 * collect, COD already collected but not yet settled by the accountant, and how many orders sit
 * in each delivery stage. Every figure links to the Orders list pre-filtered to exactly the
 * orders it counts, so the number and the list can never disagree.
 *
 * <p>Shows today's orders by default; the period chooser switches it to another day, range, or
 * Overall (every order, whenever it was placed). Every figure on the card follows that choice,
 * including the count of QuikShip shipments that failed in the period, which are the orders
 * waiting to be moved to Ishika Enterprise. Backed by {@code GET /api/admin/dashboard/in-house}.
 */
@Component({
  selector: 'admin-in-house-tracker',
  standalone: true,
  imports: [InrPipe, RouterLink, PeriodPickerComponent],
  templateUrl: './in-house-tracker.component.html',
  styleUrl: './in-house-tracker.component.css',
})
export class InHouseTrackerComponent implements OnInit {
  private readonly service = inject(DashboardService);

  /** What staff call the business's own delivery team. */
  protected readonly inHouseName = IN_HOUSE_PARTNER_NAME;

  protected readonly data = signal<InHouseSummary | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  /** The period shown: today until the admin picks another. */
  protected readonly selection = signal<PeriodSelection>(TODAY);
  /** Numbers the requests so a slow answer for an earlier choice cannot overwrite a newer one. */
  private requestId = 0;

  /** "Today", "Yesterday", "2026-11-01 to 2026-11-07" or "Overall", as the server named it. */
  protected readonly periodLabel = computed(() => this.data()?.periodLabel ?? 'Today');

  /** The period as it reads in "orders placed ...": "today", "yesterday", "in 2026-11-01 to ...", "at any time". */
  protected readonly placedWhen = computed(() => {
    const label = this.periodLabel();
    switch (label.toLowerCase()) {
      case 'today':
      case 'yesterday':
        return label.toLowerCase();
      case 'overall':
        return 'at any time (Overall)';
      default:
        return `in ${label}`;
    }
  });

  /** Stages that are still on their way to the customer (everything but the failed ones). */
  protected readonly liveStages = computed(() =>
    (this.data()?.stages ?? []).filter((s) => s.key !== 'NEEDS_ACTION'),
  );

  /** The failed / refused stage, shown on its own so it stands out. */
  protected readonly needsAction = computed(
    () => (this.data()?.stages ?? []).find((s) => s.key === 'NEEDS_ACTION') ?? null,
  );

  ngOnInit(): void {
    this.load();
  }

  /** A new period was picked: reload the card for it. */
  protected choose(selection: PeriodSelection): void {
    this.selection.set(selection);
    this.load();
  }

  load(): void {
    const selection = this.selection();
    if (!isUsableSelection(selection)) {
      return; // a half-typed custom range: wait for a valid one
    }
    const request = ++this.requestId;
    this.loading.set(true);
    this.error.set(null);
    this.service.inHouseSummary(selection).subscribe({
      next: (d) => {
        if (request !== this.requestId) {
          return;
        }
        this.data.set(d);
        this.loading.set(false);
      },
      error: () => {
        if (request !== this.requestId) {
          return;
        }
        this.error.set('Could not load the in-house delivery tracker. Please try again.');
        this.loading.set(false);
      },
    });
  }

  /**
   * The Orders-list query params behind every figure, built once per load. The objects must keep
   * their identity between change-detection passes: a template that called a function returning
   * a fresh object each time would raise ExpressionChangedAfterItHasBeenChecked in development.
   * Each link filters to in-house orders and, where a figure is a stage, to that stage's exact
   * statuses, with a readable label for the chip the Orders page shows.
   */
  protected readonly links = computed(() => {
    const stages = this.data()?.stages ?? [];
    // The Orders list filters by the day an order was placed, the same rule the card counts by.
    const dates = periodDates(this.selection());
    const window: Record<string, string> = dates ? { from: dates.from, to: dates.to } : {};
    const byStage: Record<string, Record<string, string>> = {};
    for (const stage of stages) {
      byStage[stage.key] = {
        deliveryPartner: 'IN_HOUSE',
        statuses: stage.statuses.join(','),
        label: stage.label,
        ...window,
      };
    }
    const live = stages.filter((s) => s.key !== 'NEEDS_ACTION');
    return {
      byStage,
      onTheWay: {
        deliveryPartner: 'IN_HOUSE',
        statuses: live.flatMap((s) => s.statuses).join(','),
        label: `${IN_HOUSE_PARTNER_NAME} orders on their way`,
        ...window,
      } as Record<string, string>,
      /** All in-house orders placed in the period. */
      all: { deliveryPartner: 'IN_HOUSE', ...window } as Record<string, string>,
      /** The Shipping failures page, narrowed to the same period (it reads the same names). */
      shippingFailures: periodQuery(this.selection()),
    };
  });

  protected ageLabel(days: number | null | undefined): string {
    if (days === null || days === undefined) {
      return '—';
    }
    if (days === 0) {
      return 'today';
    }
    return days === 1 ? '1 day' : `${days} days`;
  }

  /** Highlights a stage whose oldest order has been waiting a long time. */
  protected isStale(stage: InHouseStage): boolean {
    return stage.orderCount > 0 && (stage.oldestDays ?? 0) >= 7;
  }
}
