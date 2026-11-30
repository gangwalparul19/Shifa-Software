import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { ConfirmService } from '../shared/confirm.service';
import { IN_HOUSE_PARTNER_NAME } from '../shared/delivery-partner';
import { InrPipe } from '../shared/inr.pipe';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PaginationComponent } from '../shared/pagination.component';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { PeriodPickerComponent } from '../shared/period-picker.component';
import {
  PeriodChoice,
  PeriodSelection,
  isUsableSelection,
} from '../shared/period-selection';
import { StatePanelComponent } from '../shared/state-panel.component';
import { ToastService } from '../shared/toast.service';
import { matchesMedia } from '../shared/viewport.util';
import { ShippingFailureRow, ShippingFailures } from './shipping-failures.model';
import { ShippingFailuresService } from './shipping-failures.service';

/** Every open failure, until the admin narrows it to a period. */
const ALL_OPEN: PeriodSelection = { period: 'OVERALL', from: '', to: '' };

/** The period names the dashboard tile can send. */
const KNOWN_PERIODS: readonly PeriodChoice[] = [
  'TODAY',
  'YESTERDAY',
  'LAST_7_DAYS',
  'MONTH',
  'LAST_MONTH',
  'OVERALL',
  'CUSTOM',
];

/** One order that could not be moved, with the reason, for the result panel. */
interface NotMoved {
  orderCode: string;
  reason: string;
}

/**
 * ADMIN "Shipping failures" page.
 *
 * <p>Lists the QuikShip courier orders whose shipment could not be booked (most recent first) and
 * moves the ones the admin selects to in-house ({@link IN_HOUSE_PARTNER_NAME}) delivery in one go.
 * An order QuikShip failed on stays in the packing queue, or sits handed over with no tracking id;
 * this is where the admin takes it back.
 *
 * <p>By default it lists every open failure; the period chooser (and the dashboard tile that links
 * here with a period) narrows it to the failures of a day or range. The "open in total" figure is
 * always shown so an older failure cannot hide behind a short period.
 */
@Component({
  selector: 'admin-shipping-failures',
  imports: [
    RouterLink,
    InrPipe,
    IstDatePipe,
    PageHeaderComponent,
    PaginationComponent,
    PeriodPickerComponent,
    StatePanelComponent,
  ],
  templateUrl: './shipping-failures.component.html',
  styleUrl: './shipping-failures.component.css',
})
export class ShippingFailuresComponent implements OnInit {
  private readonly service = inject(ShippingFailuresService);
  private readonly route = inject(ActivatedRoute);
  private readonly confirm = inject(ConfirmService);
  private readonly toasts = inject(ToastService);

  /** What staff call the business's own delivery team. */
  protected readonly inHouseName = IN_HOUSE_PARTNER_NAME;
  /** Cards on a phone, a table on a laptop: only one of the two is built. */
  protected readonly wideLayout = matchesMedia('(min-width: 768px)');

  protected readonly result = signal<ShippingFailures | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly selection = signal<PeriodSelection>(ALL_OPEN);
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize('shippingFailures', 20));
  /** Numbers the requests so a slow answer for an earlier choice cannot overwrite a newer one. */
  private requestId = 0;

  /** Order ids ticked on the current page. */
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  protected readonly moving = signal(false);
  /** Orders the last move skipped, shown until the next move or reload. */
  protected readonly notMoved = signal<NotMoved[]>([]);

  protected readonly rows = computed<ShippingFailureRow[]>(() => this.result()?.failures.content ?? []);
  protected readonly totalElements = computed(() => this.result()?.failures.totalElements ?? 0);
  protected readonly totalPages = computed(() => Math.max(1, this.result()?.failures.totalPages ?? 1));
  protected readonly selectedCount = computed(() => this.selected().size);
  protected readonly allOnPageSelected = computed(
    () => this.rows().length > 0 && this.rows().every((r) => this.selected().has(r.orderId)),
  );
  /** Failures that are still open but fall outside the chosen period. */
  protected readonly olderOpen = computed(() => {
    const r = this.result();
    return r ? Math.max(0, r.totalOpen - r.failures.totalElements) : 0;
  });
  protected readonly periodActive = computed(() => this.selection().period !== 'OVERALL');

  ngOnInit(): void {
    // The dashboard tile links here with the period it shows (period, plus from/to for a custom range).
    const query = this.route.snapshot.queryParamMap;
    const wanted = (query.get('period') ?? '').toUpperCase() as PeriodChoice;
    if (KNOWN_PERIODS.includes(wanted)) {
      this.selection.set({
        period: wanted,
        from: wanted === 'CUSTOM' ? (query.get('from') ?? '') : '',
        to: wanted === 'CUSTOM' ? (query.get('to') ?? '') : '',
      });
    }
    this.load();
  }

  protected choose(selection: PeriodSelection): void {
    this.selection.set(selection);
    this.page.set(0);
    this.load();
  }

  load(): void {
    const selection = this.selection();
    if (!isUsableSelection(selection)) {
      return; // a half-typed custom range: wait for a valid one
    }
    const request = ++this.requestId;
    this.loading.set(true);
    this.loadError.set(null);
    this.service.list(selection, this.page(), this.size()).subscribe({
      next: (value) => {
        if (request !== this.requestId) {
          return;
        }
        this.result.set(value);
        // A list that shrank can leave the page past its end: step back to the last real page.
        if (value.failures.totalPages > 0 && this.page() >= value.failures.totalPages) {
          this.page.set(value.failures.totalPages - 1);
          this.load();
          return;
        }
        // Only ids still on the page stay ticked.
        const onPage = new Set(value.failures.content.map((r) => r.orderId));
        this.selected.update((current) => new Set([...current].filter((id) => onPage.has(id))));
        this.loading.set(false);
      },
      error: (error: HttpErrorResponse) => {
        if (request !== this.requestId) {
          return;
        }
        this.loadError.set(
          error.status === 403
            ? 'Only administrators can view shipping failures.'
            : 'Could not load the shipping failures. Please try again.',
        );
        this.loading.set(false);
      },
    });
  }

  protected goToPage(page: number): void {
    this.page.set(page);
    this.selected.set(new Set());
    this.load();
  }

  protected setSize(size: number): void {
    this.size.set(size);
    writePageSize('shippingFailures', size);
    this.page.set(0);
    this.selected.set(new Set());
    this.load();
  }

  protected isSelected(id: number): boolean {
    return this.selected().has(id);
  }

  protected toggle(id: number): void {
    this.selected.update((current) => {
      const next = new Set(current);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  }

  /** Ticks every row on this page, or clears them when they are all ticked already. */
  protected toggleAllOnPage(): void {
    if (this.allOnPageSelected()) {
      this.selected.set(new Set());
    } else {
      this.selected.set(new Set(this.rows().map((r) => r.orderId)));
    }
  }

  protected clearSelection(): void {
    this.selected.set(new Set());
  }

  /** Moves one order (its own row button). */
  protected moveOne(row: ShippingFailureRow): void {
    void this.move([row.orderId]);
  }

  /** Moves every ticked order. */
  protected moveSelected(): void {
    void this.move([...this.selected()]);
  }

  /**
   * Asks for confirmation, moves the orders and reports what happened. A move cannot be undone from
   * this page (the order is then an Ishika Enterprise delivery), so it is always confirmed first.
   */
  private async move(ids: number[]): Promise<void> {
    if (ids.length === 0 || this.moving()) {
      return;
    }
    const many = ids.length > 1;
    const ok = await this.confirm.confirm({
      title: `Move ${many ? ids.length + ' orders' : 'this order'} to ${this.inHouseName}?`,
      message:
        `${many ? 'These orders' : 'This order'} will be delivered by ${this.inHouseName} instead of QuikShip. ` +
        `The QuikShip booking is cancelled and the failure is cleared. ` +
        `${many ? 'They keep' : 'It keeps'} the current status and appear${many ? '' : 's'} under ${this.inHouseName} ` +
        `deliveries on the Packing page.`,
      confirmLabel: `Move to ${this.inHouseName}`,
      icon: 'ti-home-move',
    });
    if (!ok) {
      return;
    }
    this.moving.set(true);
    this.notMoved.set([]);
    this.service.moveToInHouse(ids).subscribe({
      next: (res) => {
        const byId = new Map(this.rows().map((r) => [r.orderId, r.orderCode]));
        this.notMoved.set(
          res.skipped.map((s) => ({ orderCode: byId.get(s.id) ?? `#${s.id}`, reason: s.reason })),
        );
        if (res.succeeded.length > 0) {
          this.toasts.success(
            `Moved ${res.succeeded.length} order${res.succeeded.length === 1 ? '' : 's'} to ${this.inHouseName}.` +
              (res.skipped.length > 0 ? ` ${res.skipped.length} could not be moved (see below).` : ''),
          );
        } else {
          this.toasts.error('No order could be moved. The reasons are listed below.');
        }
        this.moving.set(false);
        this.selected.set(new Set());
        this.load();
      },
      error: (error: HttpErrorResponse) => {
        this.toasts.error(
          error.status === 403
            ? 'Only administrators can move orders.'
            : 'Could not move the orders. Please try again.',
        );
        this.moving.set(false);
      },
    });
  }

  protected stageLabel(row: ShippingFailureRow): string {
    return row.stage === 'HANDED_OVER' ? 'Handed over, no tracking id' : 'Still in packing';
  }

  /** "Mumbai, Maharashtra 400001" with whatever parts exist. */
  protected place(row: ShippingFailureRow): string {
    const cityState = [row.city, row.state].filter((p) => !!p && p.trim().length > 0).join(', ');
    return [cityState, row.postalCode].filter((p) => !!p && p.trim().length > 0).join(' ');
  }
}
