import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { OrdersService } from '../orders.service';
import { OrderDetail } from '../orders.model';
import { DialogDirective } from '../../shared/dialog.directive';
import { ToastService } from '../../shared/toast.service';

/**
 * ADMIN delete-order dialog (a reason is mandatory).
 *
 * <p>Rendered by the Orders page only while it is open (`@if`), so the form starts empty every
 * time. The order is soft-deleted and listed on the Deleted orders page; for a POS order the
 * backend also reverses its accounting entries and returns its stock, and refuses with a message
 * when that would change something already final. The page decides whether the button is offered
 * at all (`canDelete`); this component only collects the reason and makes the call.
 *
 * <p>Outputs: {@link closed} when the admin dismisses it without deleting (Cancel, the X, the
 * backdrop or Escape; ignored while the request is running) and {@link saved} once the order has
 * been deleted, so the page can close the drawer and reload the list.
 */
@Component({
  selector: 'admin-order-delete-dialog',
  imports: [ReactiveFormsModule, DialogDirective],
  templateUrl: './order-delete-dialog.component.html',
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
export class OrderDeleteDialogComponent {
  /** The order being deleted. */
  readonly order = input.required<OrderDetail>();
  /** Emitted when the dialog is dismissed without deleting the order. */
  readonly closed = output<void>();
  /** Emitted after the order has been deleted. */
  readonly saved = output<void>();

  private readonly service = inject(OrdersService);
  private readonly toasts = inject(ToastService);
  private destroyed = false;

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = new FormGroup({
    reason: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(500)],
    }),
  });

  /** Whether the order being deleted is a POS order, whose accounting is reversed too. */
  protected readonly isPosOrder = computed(() => this.order().source === 'STORE');

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  protected close(): void {
    if (this.busy()) {
      return;
    }
    this.closed.emit();
  }

  /**
   * Deletes the order with the reason given (delete-order feature). On success the page closes the
   * drawer and reloads the list so every total refreshes.
   */
  protected submit(): void {
    const order = this.order();
    const form = this.form;
    form.markAllAsTouched();
    const reason = form.controls.reason.value.trim();
    if (form.invalid || !reason) {
      this.error.set('Enter the reason for deleting this order.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.service.deleteOrder(order.id, reason).subscribe({
      next: () => {
        this.busy.set(false);
        this.toasts.success(`Order ${order.orderCode} deleted. You can find it under Deleted orders.`);
        if (!this.destroyed) {
          this.saved.emit();
        }
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(err?.error?.message ?? 'Could not delete the order. Please try again.');
      },
    });
  }
}
