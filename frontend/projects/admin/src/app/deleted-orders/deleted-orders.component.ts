import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';

import { OrdersService } from '../orders/orders.service';
import { DeletedOrder, DeletedOrderDetail } from '../orders/orders.model';
import { sourceIcon, sourceLabel } from '../orders/order-presentation';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PaginationComponent } from '../shared/pagination.component';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { StatePanelComponent } from '../shared/state-panel.component';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { InrPipe } from '../shared/inr.pipe';
import { DialogDirective } from '../shared/dialog.directive';
import { formatDateLabel } from '../shared/date-label.util';
import { ToastService } from '../shared/toast.service';
import { humanizeStatus } from '../shared/status-badge.component';

/**
 * Admin "Deleted orders" view (delete-order feature): lists the soft-deleted (inactive) orders,
 * the ones hidden everywhere else by the {@code active} flag, with who deleted each one, when and
 * why. An admin can open an order to see exactly what it looked like when it was deleted and what
 * the delete did to the accounts and the stock, or restore it.
 *
 * <p>Backed by {@code GET /api/admin/orders/deleted}, {@code GET /api/admin/orders/deleted/{id}}
 * and {@code POST /api/admin/orders/{id}/restore} (all ADMIN-only). A restore needs a reason and
 * is refused with a message when it would change a filed GST month or the stock is gone.
 */
@Component({
  selector: 'admin-deleted-orders',
  imports: [
    ReactiveFormsModule,
    IstDatePipe,
    InrPipe,
    PageHeaderComponent,
    PaginationComponent,
    StatePanelComponent,
    DialogDirective,
  ],
  templateUrl: './deleted-orders.component.html',
  styleUrl: './deleted-orders.component.css',
})
export class DeletedOrdersComponent implements OnInit {
  private readonly service = inject(OrdersService);
  private readonly toasts = inject(ToastService);

  protected readonly orders = signal<DeletedOrder[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  protected readonly humanize = humanizeStatus;
  protected readonly sourceLabel = sourceLabel;
  protected readonly sourceIcon = sourceIcon;
  protected readonly count = computed(() => this.orders().length);

  // --- Client-side paging (10/page) ---------------------------------------
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize('deletedOrders', 10));
  protected readonly totalPages = computed(() => Math.max(1, Math.ceil(this.orders().length / this.size())));
  protected readonly pageItems = computed<DeletedOrder[]>(() => {
    const s = this.page() * this.size();
    return this.orders().slice(s, s + this.size());
  });
  goToPage(p: number): void {
    this.page.set(p);
  }
  setSize(s: number): void {
    this.size.set(s);
    writePageSize('deletedOrders', s);
    this.page.set(0);
  }

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    this.service.deletedOrders().subscribe({
      next: (list) => {
        this.orders.set(list ?? []);
        this.page.set(0);
        this.loading.set(false);
      },
      error: (error: HttpErrorResponse) => {
        this.loadError.set(
          error.status === 403
            ? 'Only administrators can view deleted orders.'
            : 'Could not load deleted orders. Please try again.',
        );
        this.loading.set(false);
      },
    });
  }

  // --- Detail: what the order looked like and what the delete did ----------
  protected readonly detailTarget = signal<DeletedOrder | null>(null);
  protected readonly detail = signal<DeletedOrderDetail | null>(null);
  protected readonly detailLoading = signal(false);
  protected readonly detailError = signal<string | null>(null);
  /** Guards against a slow reply for an order the admin already closed or swapped. */
  private detailRequest = 0;

  openDetail(order: DeletedOrder): void {
    const request = ++this.detailRequest;
    this.detailTarget.set(order);
    this.detail.set(null);
    this.detailError.set(null);
    this.detailLoading.set(true);
    this.service.deletedOrderDetail(order.id).subscribe({
      next: (detail) => {
        if (request !== this.detailRequest) {
          return;
        }
        this.detail.set(detail);
        this.detailLoading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        if (request !== this.detailRequest) {
          return;
        }
        this.detailError.set(err?.error?.message ?? 'Could not load the details. Please try again.');
        this.detailLoading.set(false);
      },
    });
  }

  closeDetail(): void {
    this.detailRequest++;
    this.detailTarget.set(null);
    this.detail.set(null);
    this.detailError.set(null);
    this.detailLoading.set(false);
  }

  // --- Restore (a reason is mandatory) --------------------------------------
  protected readonly restoreTarget = signal<DeletedOrder | null>(null);
  protected readonly restoreBusy = signal(false);
  protected readonly restoreError = signal<string | null>(null);
  protected readonly restoreForm = new FormGroup({
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  openRestore(order: DeletedOrder): void {
    this.restoreError.set(null);
    this.restoreBusy.set(false);
    this.restoreForm.reset({ reason: '' }, { emitEvent: false });
    this.restoreTarget.set(order);
  }

  closeRestore(): void {
    if (this.restoreBusy()) {
      return;
    }
    this.restoreTarget.set(null);
    this.restoreError.set(null);
  }

  submitRestore(): void {
    const order = this.restoreTarget();
    const form = this.restoreForm;
    form.markAllAsTouched();
    const reason = form.controls.reason.value.trim();
    if (!order || form.invalid || !reason) {
      this.restoreError.set('Enter the reason for restoring this order.');
      return;
    }
    this.restoreBusy.set(true);
    this.restoreError.set(null);
    this.service.restoreOrder(order.id, reason).subscribe({
      next: () => {
        this.restoreBusy.set(false);
        this.restoreTarget.set(null);
        this.toasts.success(`Order ${order.orderCode} restored.`);
        if (this.detailTarget()?.id === order.id) {
          this.closeDetail();
        }
        // Drop it from the deleted list (it is active again now).
        this.orders.set(this.orders().filter((o) => o.id !== order.id));
        // Avoid being stranded on a now-empty trailing page.
        const maxPage = Math.max(0, this.totalPages() - 1);
        if (this.page() > maxPage) {
          this.page.set(maxPage);
        }
      },
      error: (err: HttpErrorResponse) => {
        this.restoreBusy.set(false);
        // The backend explains why (a filed GST month, stock no longer available, ...).
        this.restoreError.set(err?.error?.message ?? 'Could not restore the order. Please try again.');
      },
    });
  }

  /** "POS" for a counter sale, otherwise the usual source label. */
  protected originLabel(source: string | null): string {
    return source === 'STORE' ? 'POS' : sourceLabel(source);
  }

  /** A calendar date (yyyy-MM-dd) as "26 Nov 2026" in IST, safe on any device clock. */
  protected readonly dateLabel = (value: string | null | undefined): string => formatDateLabel(value);

  /** Plain wording for the ledger source a reversed entry was posted for. */
  protected ledgerLabel(source: string): string {
    switch (source) {
      case 'ORDER':
        return 'Sales entry';
      case 'PAYMENT':
        return 'Payment receipt';
      case 'ORDER_DELIVERY':
        return 'Delivery receipt';
      default:
        return source;
    }
  }

  /** The ledger section entries as a short "SAL/2026-27/0001 reversed by SAL/2026-27/0002" line. */
  protected reversalLine(entry: { voucher?: string | null; reversal?: string | null }): string {
    return `${entry.voucher ?? '—'} reversed by ${entry.reversal ?? '—'}`;
  }
}
