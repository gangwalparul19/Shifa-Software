import { IstDatePipe } from '../shared/ist-date.pipe';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormBuilder, FormControl, ReactiveFormsModule } from '@angular/forms';
import { todayIst } from '../shared/business-date.util';
import { Subject, debounceTime, distinctUntilChanged, takeUntil } from 'rxjs';
import { Money, ReceivableType, SortState } from 'core';
import { HttpErrorResponse } from '@angular/common/http';
import { ApiError, AuthService, Role } from 'core';
import {
  ReconciliationService,
  RemittanceImportResult,
  RemittanceRowStatus,
} from './reconciliation.service';
import {
  CodAging,
  CollectibleSummary,
  CourierSummary,
  ReceivableRow,
  Segregation,
  UnsettledCod,
} from './reconciliation.model';
import { PageHeaderComponent } from '../shared/page-header.component';
import { StatePanelComponent } from '../shared/state-panel.component';
import { DialogDirective } from '../shared/dialog.directive';
import { formatInr, formatInrOrDash } from '../shared/inr.pipe';
import { DensityToggleComponent } from '../shared/density-toggle.component';
import { PaginationComponent } from '../shared/pagination.component';
import { SortableHeaderComponent } from '../shared/sortable-header.component';
import { toggleSort, sortParam } from '../shared/sort.util';
import { readPageSize, writePageSize } from '../shared/page-size.util';

/** Sort fields the backend accepts for the receivables listing. */
const SORT_FIELDS = new Set(['createdAt', 'amount', 'type', 'settled']);
const TABLE_KEY = 'receivables';

interface Toast {
  kind: 'ok' | 'error';
  text: string;
}

type Tab = 'receivables' | 'unsettled' | 'segregation' | 'claims';
type SettledFilter = 'all' | 'unsettled' | 'settled';

/**
 * COD and loss reconciliation dashboard (Req 17.4, 18.1-18.5).
 *
 * <p>Shows per-courier outstanding summary cards (COD receivable total, claim
 * receivable total, total outstanding), then a tabbed area with: a filterable
 * receivables table (courier, type, settled) with a Settle action; the unsettled
 * delivered-COD list; the prepaid/COD segregation; and pending claims that need
 * filing. Settling opens a confirm with an optional date, calls the settle
 * endpoint, refreshes the totals and lists, and shows a success toast.
 */
@Component({
  selector: 'admin-reconciliation',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    IstDatePipe,
    PageHeaderComponent,
    StatePanelComponent,
    DensityToggleComponent,
    PaginationComponent,
    SortableHeaderComponent,
    DialogDirective,
  ],
  templateUrl: './reconciliation.component.html',
  styleUrl: './reconciliation.component.css',
})
export class ReconciliationComponent implements OnInit, OnDestroy {
  private readonly service = inject(ReconciliationService);
  private readonly fb = inject(FormBuilder);

  protected readonly ReceivableType = ReceivableType;

  // --- Data ---------------------------------------------------------------
  protected readonly summary = signal<CourierSummary[]>([]);
  protected readonly receivables = signal<ReceivableRow[]>([]);

  /**
   * Aggregate outstanding KPI tiles across all couriers, summed from the
   * per-courier summary already loaded (no new data). COD receivable = COD
   * still to collect, claim receivable = loss claims owed, and the combined
   * total outstanding.
   */
  protected readonly totalCodOutstanding = computed(() =>
    this.sumMoney(this.summary().map((c) => c.codOutstanding)),
  );
  protected readonly totalClaimOutstanding = computed(() =>
    this.sumMoney(this.summary().map((c) => c.claimOutstanding)),
  );
  protected readonly totalOutstanding = computed(() =>
    this.sumMoney(this.summary().map((c) => c.totalOutstanding)),
  );
  protected readonly unsettled = signal<UnsettledCod[]>([]);
  protected readonly segregation = signal<Segregation | null>(null);

  // --- Segregation lists: every fulfilled order ever, so each list pages on its own ----------
  protected readonly prepaidPage = signal(0);
  protected readonly prepaidSize = signal(readPageSize('segPrepaid', 10));
  protected readonly prepaidTotalPages = computed(() =>
    Math.max(1, Math.ceil((this.segregation()?.prepaid.length ?? 0) / this.prepaidSize())),
  );
  protected readonly prepaidPageClamped = computed(() =>
    Math.min(this.prepaidPage(), this.prepaidTotalPages() - 1),
  );
  protected readonly prepaidPageItems = computed(() => {
    const start = this.prepaidPageClamped() * this.prepaidSize();
    return (this.segregation()?.prepaid ?? []).slice(start, start + this.prepaidSize());
  });

  protected readonly codPage = signal(0);
  protected readonly codSize = signal(readPageSize('segCod', 10));
  protected readonly codTotalPages = computed(() =>
    Math.max(1, Math.ceil((this.segregation()?.cod.length ?? 0) / this.codSize())),
  );
  protected readonly codPageClamped = computed(() => Math.min(this.codPage(), this.codTotalPages() - 1));
  protected readonly codPageItems = computed(() => {
    const start = this.codPageClamped() * this.codSize();
    return (this.segregation()?.cod ?? []).slice(start, start + this.codSize());
  });

  protected setPrepaidSize(size: number): void {
    this.prepaidSize.set(size);
    writePageSize('segPrepaid', size);
    this.prepaidPage.set(0);
  }

  protected setCodSize(size: number): void {
    this.codSize.set(size);
    writePageSize('segCod', size);
    this.codPage.set(0);
  }
  protected readonly claims = signal<ReceivableRow[]>([]);
  /** COD aging buckets + courier-SLA flag (cod-aging enhancement). */
  protected readonly codAging = signal<CodAging | null>(null);
  /** One-tap collectible summary — courier-COD vs customer dues + claims (ENHANCEMENT 1.4). */
  protected readonly collectible = signal<CollectibleSummary | null>(null);

  // --- Client-side paging for the Unsettled-COD + Pending-Claims tabs -----
  protected readonly unsettledPage = signal(0);
  protected readonly unsettledSize = signal(readPageSize('unsettledCod', 10));
  protected readonly unsettledTotalPages = computed(() =>
    Math.max(1, Math.ceil(this.unsettled().length / this.unsettledSize())),
  );
  protected readonly unsettledPageItems = computed<UnsettledCod[]>(() => {
    const s = this.unsettledPage() * this.unsettledSize();
    return this.unsettled().slice(s, s + this.unsettledSize());
  });

  protected readonly claimsPage = signal(0);
  protected readonly claimsSize = signal(readPageSize('pendingClaims', 10));
  protected readonly claimsTotalPages = computed(() =>
    Math.max(1, Math.ceil(this.claims().length / this.claimsSize())),
  );
  protected readonly claimsPageItems = computed<ReceivableRow[]>(() => {
    const s = this.claimsPage() * this.claimsSize();
    return this.claims().slice(s, s + this.claimsSize());
  });

  goToUnsettledPage(p: number): void {
    this.unsettledPage.set(p);
  }
  setUnsettledSize(size: number): void {
    this.unsettledSize.set(size);
    writePageSize('unsettledCod', size);
    this.unsettledPage.set(0);
  }
  goToClaimsPage(p: number): void {
    this.claimsPage.set(p);
  }
  setClaimsSize(size: number): void {
    this.claimsSize.set(size);
    writePageSize('pendingClaims', size);
    this.claimsPage.set(0);
  }

  // --- UI state -----------------------------------------------------------
  protected readonly tab = signal<Tab>('receivables');
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  // --- Per-tab / per-list load state (each list shows its own loading + error + Retry) ---
  protected readonly receivablesLoading = signal(true);
  protected readonly receivablesError = signal<string | null>(null);
  protected readonly unsettledLoading = signal(true);
  protected readonly unsettledError = signal<string | null>(null);
  protected readonly segregationError = signal<string | null>(null);
  protected readonly claimsLoading = signal(true);
  protected readonly claimsError = signal<string | null>(null);
  /** The collectible summary and/or COD-aging widgets failed to load. */
  protected readonly agingError = signal(false);
  protected readonly toast = signal<Toast | null>(null);
  protected readonly acting = signal(false);

  private readonly auth = inject(AuthService);
  /**
   * Settling a receivable moves money in the books, so it is for Admin and Accountant. The CA can read
   * everything here but the server refuses the write, so the buttons are switched off for that role.
   */
  protected readonly canSettle = computed(() => this.auth.hasAnyRole(Role.ADMIN, Role.ACCOUNTANT));

  // --- Filters (receivables tab) ------------------------------------------
  protected readonly filterCourier = signal<number | null>(null);
  protected readonly filterType = signal<ReceivableType | null>(null);
  /** Default to Unsettled (outstanding) so the tab doesn't dump every settled row. */
  protected readonly filterSettled = signal<SettledFilter>('unsettled');
  protected readonly search = new FormControl<string>('', { nonNullable: true });
  protected readonly fromDate = new FormControl<string>('', { nonNullable: true });
  protected readonly toDate = new FormControl<string>('', { nonNullable: true });

  /** Whether the collapsible advanced-filter panel is open (collapsed by default). */
  protected readonly filtersOpen = signal(false);
  /** How many advanced filters deviate from their defaults, for the toggle badge. */
  protected readonly activeReceivableFilterCount = signal(0);

  /** Show/hide the advanced-filter panel. */
  toggleFilters(): void {
    this.filtersOpen.update((open) => !open);
  }

  // --- Receivables paging + sort ------------------------------------------
  protected readonly recvPage = signal(0);
  protected readonly recvSize = signal(readPageSize(TABLE_KEY, 10));
  protected readonly recvTotalPages = signal(0);
  protected readonly recvTotalElements = signal(0);
  protected readonly recvSort = signal<SortState>({ field: 'createdAt', dir: 'desc' });

  private readonly destroy$ = new Subject<void>();

  // --- Settle modal -------------------------------------------------------
  protected readonly settleTarget = signal<ReceivableRow | UnsettledCod | null>(null);
  protected readonly settleForm = this.fb.nonNullable.group({
    date: [this.today()],
  });

  private toastTimer?: ReturnType<typeof setTimeout>;

  // --- Courier COD remittance import (enhancement) -------------------------
  protected readonly remittanceOpen = signal(false);
  protected readonly remittanceFile = signal<File | null>(null);
  protected readonly remittanceBusy = signal(false);
  protected readonly remittanceError = signal<string | null>(null);
  /** The dry-run preview result (null until a file has been previewed). */
  protected readonly remittancePreview = signal<RemittanceImportResult | null>(null);
  /** The committed import result (null until the import is confirmed). */
  protected readonly remittanceResult = signal<RemittanceImportResult | null>(null);

  ngOnInit(): void {
    this.loadAll();

    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntil(this.destroy$))
      .subscribe(() => this.reloadReceivables());

    this.fromDate.valueChanges
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => this.reloadReceivables());
    this.toDate.valueChanges
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => this.reloadReceivables());

    this.updateReceivableFilterCount();
  }

  ngOnDestroy(): void {
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
    }
    this.destroy$.next();
    this.destroy$.complete();
  }

  // --- Loading ------------------------------------------------------------

  loadAll(): void {
    this.loading.set(true);
    this.loadError.set(null);
    this.refreshSummary();
    this.refreshReceivables();
    this.refreshUnsettled();
    this.refreshSegregation();
    this.refreshCodAging();
    this.refreshClaims(() => {
      this.loading.set(false);
    });
  }

  /**
   * Loads the COD aging buckets + SLA flag + the collectible summary. A failure is
   * non-fatal for the rest of the page, but it is surfaced as a small banner with
   * Retry ({@link agingError}) instead of the widgets silently not rendering.
   */
  protected refreshCodAging(): void {
    this.agingError.set(false);
    this.service.collectibleSummary().subscribe({
      next: (c) => this.collectible.set(c),
      error: () => {
        this.collectible.set(null);
        this.agingError.set(true);
      },
    });
    this.service.codAging().subscribe({
      next: (a) => this.codAging.set(a),
      error: () => this.agingError.set(true),
    });
  }

  private refreshSummary(done?: () => void): void {
    this.service.summary().subscribe({
      next: (s) => {
        this.summary.set(s);
        done?.();
      },
      error: () => {
        this.loadError.set('Could not load reconciliation data. Please try again.');
        done?.();
      },
    });
  }

  protected refreshReceivables(done?: () => void): void {
    const settled = this.filterSettled();
    this.receivablesLoading.set(true);
    this.receivablesError.set(null);
    this.service
      .receivablesPage({
        courier: this.filterCourier(),
        type: this.filterType(),
        settled: settled === 'all' ? null : settled === 'settled',
        q: this.search.value,
        from: this.fromDate.value || null,
        to: this.toDate.value || null,
        page: this.recvPage(),
        size: this.recvSize(),
        sort: sortParam(this.recvSort()),
      })
      .subscribe({
        next: (res) => {
          this.receivables.set(res.content);
          this.recvTotalPages.set(res.totalPages);
          this.recvTotalElements.set(res.totalElements);
          this.receivablesLoading.set(false);
          done?.();
        },
        error: () => {
          this.receivablesLoading.set(false);
          this.receivablesError.set('Could not load receivables. Please try again.');
          done?.();
        },
      });
  }

  /** Reset the receivables list to page 0 and reload (on any filter/sort change). */
  private reloadReceivables(): void {
    this.recvPage.set(0);
    this.updateReceivableFilterCount();
    this.refreshReceivables();
  }

  /** Recomputes how many advanced filters deviate from their defaults (badge). */
  private updateReceivableFilterCount(): void {
    let count = 0;
    if (this.filterCourier() != null) count++;
    if (this.filterType()) count++;
    if (this.filterSettled() !== 'unsettled') count++;
    if (this.fromDate.value) count++;
    if (this.toDate.value) count++;
    this.activeReceivableFilterCount.set(count);
  }

  goToReceivablesPage(page: number): void {
    this.recvPage.set(page);
    this.refreshReceivables();
  }

  setReceivablesSize(size: number): void {
    this.recvSize.set(size);
    writePageSize(TABLE_KEY, size);
    this.reloadReceivables();
  }

  onReceivablesSort(field: string): void {
    if (!SORT_FIELDS.has(field)) {
      return;
    }
    this.recvSort.set(toggleSort(this.recvSort(), field));
    this.reloadReceivables();
  }

  clearReceivableFilters(): void {
    this.filterCourier.set(null);
    this.filterType.set(null);
    this.filterSettled.set('unsettled');
    this.search.setValue('', { emitEvent: false });
    this.fromDate.setValue('', { emitEvent: false });
    this.toDate.setValue('', { emitEvent: false });
    this.reloadReceivables();
  }

  hasReceivableFilters(): boolean {
    return !!(
      this.filterCourier() != null ||
      this.filterType() ||
      this.filterSettled() !== 'unsettled' ||
      this.search.value ||
      this.fromDate.value ||
      this.toDate.value
    );
  }

  protected refreshUnsettled(done?: () => void): void {
    this.unsettledLoading.set(true);
    this.unsettledError.set(null);
    this.service.unsettledCod().subscribe({
      next: (rows) => {
        this.unsettled.set(rows);
        const maxPage = Math.max(0, this.unsettledTotalPages() - 1);
        if (this.unsettledPage() > maxPage) {
          this.unsettledPage.set(maxPage);
        }
        this.unsettledLoading.set(false);
        done?.();
      },
      error: () => {
        this.unsettledLoading.set(false);
        this.unsettledError.set('Could not load unsettled COD receivables. Please try again.');
        done?.();
      },
    });
  }

  protected refreshSegregation(done?: () => void): void {
    this.segregationError.set(null);
    this.service.segregation().subscribe({
      next: (s) => {
        this.segregation.set(s);
        done?.();
      },
      error: () => {
        this.segregationError.set('Could not load the prepaid / COD split. Please try again.');
        done?.();
      },
    });
  }

  protected refreshClaims(done?: () => void): void {
    this.claimsLoading.set(true);
    this.claimsError.set(null);
    this.service.pendingClaims().subscribe({
      next: (rows) => {
        this.claims.set(rows);
        const maxPage = Math.max(0, this.claimsTotalPages() - 1);
        if (this.claimsPage() > maxPage) {
          this.claimsPage.set(maxPage);
        }
        this.claimsLoading.set(false);
        done?.();
      },
      error: () => {
        this.claimsLoading.set(false);
        this.claimsError.set('Could not load pending claims. Please try again.');
        done?.();
      },
    });
  }

  // --- Filters ------------------------------------------------------------

  onCourierFilter(value: string): void {
    this.filterCourier.set(value === '' ? null : Number(value));
    this.reloadReceivables();
  }

  onTypeFilter(value: string): void {
    this.filterType.set(value === '' ? null : (value as ReceivableType));
    this.reloadReceivables();
  }

  onSettledFilter(value: string): void {
    this.filterSettled.set(value as SettledFilter);
    this.reloadReceivables();
  }

  setTab(tab: Tab): void {
    this.tab.set(tab);
  }

  // --- Settle -------------------------------------------------------------

  openSettle(target: ReceivableRow | UnsettledCod): void {
    this.settleForm.reset({ date: this.today() });
    this.settleTarget.set(target);
  }

  cancelSettle(): void {
    this.settleTarget.set(null);
  }

  confirmSettle(): void {
    const target = this.settleTarget();
    if (!target || this.acting()) {
      return;
    }
    const id = this.receivableId(target);
    const code = this.orderCodeOf(target);
    const date = this.settleForm.getRawValue().date || null;
    this.acting.set(true);
    this.service.settle(id, date).subscribe({
      next: () => {
        this.acting.set(false);
        this.settleTarget.set(null);
        this.showToast('ok', `Receivable for ${code ?? 'order'} settled.`);
        // Reflect the reduced outstanding + updated lists (Req 18.5).
        this.refreshSummary();
        this.refreshReceivables();
        this.refreshUnsettled();
        this.refreshClaims();
      },
      error: () => {
        this.acting.set(false);
        this.showToast('error', `Could not settle receivable for ${code ?? 'order'}.`);
      },
    });
  }

  private receivableId(target: ReceivableRow | UnsettledCod): number {
    return 'receivableId' in target ? target.receivableId : target.id;
  }

  private orderCodeOf(target: ReceivableRow | UnsettledCod): string | null {
    return target.orderCode ?? null;
  }

  // --- Helpers ------------------------------------------------------------

  money(value: Money | undefined | null): string {
    return formatInr(value, 2);
  }

  /** Sums a list of Money (decimal-string) values into a formatted ₹ total. */
  private sumMoney(values: (Money | undefined | null)[]): string {
    const total = values.reduce<number>((acc, v) => acc + Number(v ?? 0), 0);
    return formatInr(total, 2);
  }

  courierLabel(name: string | null): string {
    return name ?? 'Unassigned';
  }

  private today(): string {
    return todayIst();
  }

  private showToast(kind: Toast['kind'], text: string): void {
    this.toast.set({ kind, text });
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
    }
    this.toastTimer = setTimeout(() => this.toast.set(null), 4000);
  }

  // --- Courier COD remittance import (enhancement) --------------------------

  openRemittanceImport(): void {
    this.remittanceFile.set(null);
    this.remittanceError.set(null);
    this.remittancePreview.set(null);
    this.remittanceResult.set(null);
    this.remittanceBusy.set(false);
    this.remittanceOpen.set(true);
  }

  closeRemittanceImport(): void {
    this.remittanceOpen.set(false);
    if (this.remittanceResult()) {
      // Something was actually settled — refresh totals + lists.
      this.loadAll();
    }
  }

  /** Handles the file picker change; resets any prior preview/result. */
  onRemittanceFileChange(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    this.remittanceFile.set(file);
    this.remittancePreview.set(null);
    this.remittanceResult.set(null);
    this.remittanceError.set(null);
  }

  /** Step 1 — dry-run the import to preview the auto-match without settling anything. */
  previewRemittance(): void {
    const file = this.remittanceFile();
    if (!file || this.remittanceBusy()) {
      return;
    }
    this.remittanceBusy.set(true);
    this.remittanceError.set(null);
    this.remittanceResult.set(null);
    this.service.importRemittance(file, true).subscribe({
      next: (res) => {
        this.remittancePreview.set(res);
        this.remittanceBusy.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.remittanceBusy.set(false);
        this.remittanceError.set(this.describeRemittanceError(err));
      },
    });
  }

  /** Step 2 — commit the import (dryRun=false), settling every clean match. */
  confirmRemittance(): void {
    const file = this.remittanceFile();
    if (!file || this.remittanceBusy()) {
      return;
    }
    this.remittanceBusy.set(true);
    this.remittanceError.set(null);
    this.service.importRemittance(file, false).subscribe({
      next: (res) => {
        this.remittanceResult.set(res);
        this.remittanceBusy.set(false);
        const review = res.mismatched + res.notFound + res.noReceivable + res.errors;
        this.showToast(
          'ok',
          `Remittance import complete: ${res.settled} settled` +
            (res.partiallySettled ? `, ${res.partiallySettled} partial` : '') +
            (review ? `, ${review} need review` : '') +
            '.',
        );
      },
      error: (err: HttpErrorResponse) => {
        this.remittanceBusy.set(false);
        this.remittanceError.set(this.describeRemittanceError(err));
      },
    });
  }

  /** Tabler badge tone for a per-row remittance outcome. */
  remittanceRowTone(status: RemittanceRowStatus): string {
    switch (status) {
      case 'SETTLED':
        return 'done';
      case 'PARTIALLY_SETTLED':
        return 'pending';
      case 'ALREADY_SETTLED':
        return 'progress';
      case 'MISMATCH':
        return 'pending';
      case 'ERROR':
        return 'bad';
      default:
        return 'neutral';
    }
  }

  /** Friendly label for a per-row remittance status (avoids raw UPPER_SNAKE in the UI). */
  remittanceStatusLabel(status: RemittanceRowStatus): string {
    switch (status) {
      case 'SETTLED':
        return 'Settled';
      case 'PARTIALLY_SETTLED':
        return 'Partial';
      case 'ALREADY_SETTLED':
        return 'Already settled';
      case 'MISMATCH':
        return 'Mismatch';
      case 'ORDER_NOT_FOUND':
        return 'Not found';
      case 'NO_RECEIVABLE':
        return 'No receivable';
      case 'ERROR':
        return 'Error';
      default:
        return status;
    }
  }

  /** Formats a remittance row's amount (may be a raw number, unlike Money elsewhere). */
  remittanceMoney(value: number | string | undefined | null): string {
    return formatInrOrDash(value, 2);
  }

  private describeRemittanceError(err: HttpErrorResponse): string {
    const apiError = err.error as ApiError | undefined;
    return apiError?.message ?? 'Could not process the CSV. Please check the file and try again.';
  }
}
