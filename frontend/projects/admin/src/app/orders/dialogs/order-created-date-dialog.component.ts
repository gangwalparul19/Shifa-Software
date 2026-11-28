import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { OrdersService } from '../orders.service';
import { CorrectCreatedDateRequest, OrderDetail } from '../orders.model';
import { todayIst } from '../../shared/business-date.util';
import { DialogDirective } from '../../shared/dialog.directive';
import { ToastService } from '../../shared/toast.service';

/**
 * ADMIN punched-date correction dialog.
 *
 * <p>Rendered by the Orders page only while it is open (`@if`). The page decides whether the
 * action is offered at all (`canCorrectCreatedDate`: ADMIN, not Shopify, pending/approved, has a
 * date); this component collects the corrected date + mandatory reason, validates them and makes
 * the call. The backend repeats every lifecycle/accounting check.
 *
 * <p>Outputs: {@link closed} when dismissed without saving (ignored while the request is running)
 * and {@link saved} with the updated order once the date has been corrected.
 */
@Component({
  selector: 'admin-order-created-date-dialog',
  imports: [ReactiveFormsModule, DialogDirective],
  templateUrl: './order-created-date-dialog.component.html',
  styles: [
    `
      :host {
        display: contents;
      }
      /* The dialog panel itself is only a programmatic focus fallback (see adminDialog): no ring around it. */
      .shifa-modal:focus-visible {
        outline: none;
      }
    `,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderCreatedDateDialogComponent implements OnInit {
  /** The order whose punched date is being corrected. */
  readonly order = input.required<OrderDetail>();
  /** Emitted when the dialog is dismissed without saving. */
  readonly closed = output<void>();
  /** Emitted with the updated order after the date has been corrected. */
  readonly saved = output<OrderDetail>();

  private readonly service = inject(OrdersService);
  private readonly toasts = inject(ToastService);
  private destroyed = false;

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = new FormGroup({
    correctedDate: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  /** Latest selectable date (the business calendar day in IST) for the date input's `max`. */
  protected readonly todayIst = todayIst;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  ngOnInit(): void {
    // Start from the order's current punched date; the admin changes it and explains why.
    this.form.reset(
      {
        correctedDate: this.order().createdAt?.slice(0, 10) ?? '',
        reason: '',
      },
      { emitEvent: false },
    );
  }

  protected close(): void {
    if (this.busy()) {
      return;
    }
    this.closed.emit();
  }

  protected submit(): void {
    const order = this.order();
    const form = this.form;
    form.markAllAsTouched();
    const correctedDate = form.controls.correctedDate.value;
    const reason = form.controls.reason.value.trim();
    const currentDate = order.createdAt?.slice(0, 10) ?? '';
    if (form.invalid || !correctedDate || !reason) {
      this.error.set('Choose a date and enter the correction reason.');
      return;
    }
    if (correctedDate > todayIst()) {
      this.error.set('The punched date cannot be in the future.');
      return;
    }
    if (correctedDate === currentDate) {
      this.error.set('The corrected date is the same as the current punched date.');
      return;
    }
    const payload: CorrectCreatedDateRequest = { correctedDate, reason };
    this.busy.set(true);
    this.error.set(null);
    this.service.correctCreatedDate(order.id, payload).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.toasts.success(`Punched date corrected for ${updated.orderCode}.`);
        if (!this.destroyed) {
          this.saved.emit(updated);
        }
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(err?.error?.message ?? 'Could not correct the punched date. Refresh and try again.');
      },
    });
  }
}
