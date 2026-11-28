import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

import { DialogDirective } from '../shared/dialog.directive';
import { StatusBadgeComponent } from '../shared/status-badge.component';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { InrPipe } from '../shared/inr.pipe';
import { IN_HOUSE_PARTNER_NAME } from '../shared/delivery-partner';
import { PackingService } from './packing.service';
import { PackingOrderDetail } from './packing.model';

/**
 * A read-only side panel with the details of one order, opened by a packer from a row in their own
 * queue. A packer cannot open the general Orders page (the server refuses that role there), so this is
 * where they read who the parcel is for, what is in it, any packaging note and the courier tracking id.
 *
 * It has no buttons that change anything. The server only answers for an order that is in a packing
 * list; for any other order it replies "not found", which is shown here as a plain message.
 */
@Component({
  selector: 'admin-packing-order-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DialogDirective, StatusBadgeComponent, IstDatePipe, InrPipe],
  styles: [
    `
      .pod-backdrop {
        position: fixed;
        inset: 0;
        background: rgba(15, 23, 42, 0.45);
        z-index: 1080;
      }
      .pod-panel {
        position: fixed;
        top: 0;
        right: 0;
        bottom: 0;
        width: min(460px, 100vw);
        background: #fff;
        z-index: 1081;
        display: flex;
        flex-direction: column;
        box-shadow: -8px 0 24px rgba(15, 23, 42, 0.18);
      }
      .pod-panel:focus-visible {
        outline: none;
      }
      .pod-head {
        background: #1f5d3f;
        color: #fff;
        padding: 0.85rem 1rem;
        display: flex;
        align-items: center;
        gap: 0.5rem;
      }
      .pod-head h3 {
        margin: 0;
        font-size: 1rem;
        flex: 1;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .pod-close {
        background: transparent;
        border: 0;
        color: #fff;
        font-size: 1.25rem;
        min-width: 44px;
        min-height: 44px;
      }
      .pod-body {
        padding: 1rem;
        overflow-y: auto;
        flex: 1;
      }
      .pod-ro {
        font-size: 0.78rem;
        color: #475569;
        background: #f1f5f9;
        border-radius: 0.5rem;
        padding: 0.4rem 0.6rem;
        margin-bottom: 0.9rem;
      }
      .pod-section {
        margin-bottom: 1rem;
      }
      .pod-label {
        font-size: 0.7rem;
        text-transform: uppercase;
        letter-spacing: 0.04em;
        color: #64748b;
        margin-bottom: 0.15rem;
      }
      .pod-note {
        background: #fffbeb;
        border: 1px solid #fde68a;
        border-radius: 0.5rem;
        padding: 0.5rem 0.65rem;
        color: #92400e;
        white-space: pre-line;
      }
      .pod-items {
        width: 100%;
        border-collapse: collapse;
      }
      .pod-items td {
        padding: 0.35rem 0;
        border-bottom: 1px solid #e2e8f0;
      }
      .pod-items td:last-child {
        text-align: right;
        font-weight: 600;
        white-space: nowrap;
      }
    `,
  ],
  template: `
    <div class="pod-backdrop" (click)="closed.emit()"></div>
    <aside class="pod-panel" adminDialog aria-labelledby="podTitle" (dialogClose)="closed.emit()">
      <header class="pod-head">
        <i class="ti ti-package" aria-hidden="true"></i>
        <h3 id="podTitle">{{ detail()?.orderCode ?? 'Order details' }}</h3>
        <button type="button" class="pod-close" data-autofocus aria-label="Close order details" (click)="closed.emit()">
          <i class="ti ti-x" aria-hidden="true"></i>
        </button>
      </header>

      <div class="pod-body">
        <div class="pod-ro"><i class="ti ti-eye me-1" aria-hidden="true"></i>View only. Nothing can be changed from here.</div>

        @if (loading()) {
          <div class="text-secondary"><span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>Loading…</div>
        } @else if (error(); as message) {
          <div class="alert alert-warning mb-0" role="alert">{{ message }}</div>
        } @else if (detail(); as d) {
          <div class="pod-section d-flex align-items-center gap-2 flex-wrap">
            <admin-status-badge [status]="d.orderStatus" />
            @if (d.createdAt) {
              <span class="text-secondary small">Punched {{ d.createdAt | istDate: 'dd MMM yyyy, HH:mm' }}</span>
            }
          </div>

          @if (d.notes) {
            <div class="pod-section">
              <div class="pod-label">Packaging note</div>
              <div class="pod-note">{{ d.notes }}</div>
            </div>
          }

          <div class="pod-section">
            <div class="pod-label">Items to pack ({{ d.totalUnits }} units)</div>
            <table class="pod-items">
              <tbody>
                @for (item of d.items; track $index) {
                  <tr>
                    <td>{{ item.productName }}</td>
                    <td>× {{ item.quantity }}</td>
                  </tr>
                }
              </tbody>
            </table>
            @if (d.packageCount > 1) {
              <div class="small text-secondary mt-1">Ships in {{ d.packageCount }} boxes.</div>
            }
          </div>

          <div class="pod-section">
            <div class="pod-label">Customer</div>
            <div class="fw-semibold">{{ d.customerName }}</div>
            <div class="shifa-mono">{{ d.customerMobile }}</div>
            @if (d.alternateMobile) {
              <div class="shifa-mono text-secondary">Alt: {{ d.alternateMobile }}</div>
            }
          </div>

          <div class="pod-section">
            <div class="pod-label">Deliver to</div>
            <div>{{ address() }}</div>
          </div>

          <div class="pod-section">
            <div class="pod-label">Delivery</div>
            <div>{{ partner() }}</div>
            @if (d.awb) {
              <div class="shifa-mono">Tracking ID: {{ d.awb }}</div>
            }
            @if (d.vehicleNumber) {
              <div class="text-secondary small">Vehicle / transport: {{ d.vehicleNumber }}</div>
            }
            @if (d.handoverName) {
              <div class="text-secondary small">
                Handed to {{ d.handoverName }}@if (d.handoverPhone) { ({{ d.handoverPhone }}) }
              </div>
            }
            @if ((d.codAmount ?? 0) > 0) {
              <div class="mt-1"><span class="badge bg-yellow-lt">Collect on delivery {{ d.codAmount | inr }}</span></div>
            }
          </div>

          @if (d.salespersonName) {
            <div class="pod-section">
              <div class="pod-label">Punched by</div>
              <div>{{ d.salespersonName }}</div>
            </div>
          }
        }
      </div>
    </aside>
  `,
})
export class PackingOrderDetailComponent {
  private readonly packing = inject(PackingService);

  /** The order to show. */
  readonly orderId = input.required<number>();

  /** Emitted when the panel should close. */
  readonly closed = output<void>();

  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly detail = signal<PackingOrderDetail | null>(null);

  /** Guards against a slow reply for a previous order overwriting the one now shown. */
  private requestId = 0;

  protected readonly partner = computed(() => {
    const d = this.detail();
    if (!d) {
      return '';
    }
    if (d.deliveryMethod === 'IN_HOUSE') {
      return d.courierName && d.courierName.toLowerCase() !== 'in-house'
        ? `${IN_HOUSE_PARTNER_NAME} · ${d.courierName}`
        : IN_HOUSE_PARTNER_NAME;
    }
    if (d.deliveryMethod === 'STORE_PICKUP') {
      return 'Store pickup';
    }
    return d.courierName ? `Courier · ${d.courierName}` : 'Courier (QuikShipX)';
  });

  protected readonly address = computed(() => {
    const d = this.detail();
    if (!d) {
      return '';
    }
    const parts = [d.addressLine, d.city, d.state, d.postalCode, d.country].filter(
      (p): p is string => !!p && p.trim().length > 0,
    );
    return parts.join(', ');
  });

  constructor() {
    effect(() => {
      const id = this.orderId();
      untracked(() => this.load(id));
    });
  }

  private load(id: number): void {
    const request = ++this.requestId;
    this.loading.set(true);
    this.error.set(null);
    this.detail.set(null);
    this.packing.orderDetail(id).subscribe({
      next: (d) => {
        if (request !== this.requestId) {
          return;
        }
        this.detail.set(d);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        if (request !== this.requestId) {
          return;
        }
        const status = e instanceof HttpErrorResponse ? e.status : 0;
        this.error.set(
          status === 404
            ? 'This order is no longer in a packing list, so its details are not available here.'
            : 'Could not load the order. Please try again.',
        );
        this.loading.set(false);
      },
    });
  }
}
