import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InrPipe } from '../shared/inr.pipe';
import { IN_HOUSE_PARTNER_NAME } from '../shared/delivery-partner';
import { InHouseStage, InHouseSummary } from './dashboard.model';
import { DashboardService } from './dashboard.service';

/**
 * ADMIN-only live tracker for in-house ("Ishika Enterprise") deliveries.
 *
 * <p>In-house orders are delivered and paid for by Shifa's own team, so no courier reports on
 * them and no courier remits the COD. This card puts that work in one place: COD still to
 * collect, COD already collected but not yet settled by the accountant, and how many orders sit
 * in each delivery stage. Every figure links to the Orders list pre-filtered to exactly the
 * orders it counts, so the number and the list can never disagree.
 *
 * <p>Live, not period-based: it is the open work, whenever each order was placed. Backed by
 * {@code GET /api/admin/dashboard/in-house}.
 */
@Component({
  selector: 'admin-in-house-tracker',
  standalone: true,
  imports: [InrPipe, RouterLink],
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

  load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.service.inHouseSummary().subscribe({
      next: (d) => {
        this.data.set(d);
        this.loading.set(false);
      },
      error: () => {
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
    const byStage: Record<string, Record<string, string>> = {};
    for (const stage of stages) {
      byStage[stage.key] = {
        deliveryPartner: 'IN_HOUSE',
        statuses: stage.statuses.join(','),
        label: stage.label,
      };
    }
    const live = stages.filter((s) => s.key !== 'NEEDS_ACTION');
    return {
      byStage,
      onTheWay: {
        deliveryPartner: 'IN_HOUSE',
        statuses: live.flatMap((s) => s.statuses).join(','),
        label: `${IN_HOUSE_PARTNER_NAME} orders on their way`,
      } as Record<string, string>,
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
