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
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { Money } from 'core';
import { OrdersService } from '../orders.service';
import { OrderDetail, OrderPayment, PaymentCorrectionRequest } from '../orders.model';
import { PaymentAccountOption, PaymentMethodOption, SettingsService } from '../../settings/settings.service';
import { DialogDirective } from '../../shared/dialog.directive';
import { formatInr } from '../../shared/inr.pipe';
import { ToastService } from '../../shared/toast.service';

/**
 * ADMIN payment-correction dialog: fixes the amount received, the payment method and the
 * receiving account/UTR recorded on an order after it was punched or approved.
 *
 * <p>Rendered by the Orders page while it is "open" (`@if`). The active payment methods and
 * receiving accounts are loaded first and nothing is drawn until they arrive, exactly as the
 * page did before: if they cannot be loaded a toast is shown and {@link closed} is emitted, so
 * no empty dialog ever appears. The page decides whether the action is offered at all
 * (`canCorrectPayment`); the backend repeats every lifecycle/accounting check.
 *
 * <p>Inputs: {@link order} and, optionally, {@link currentPayment} (the order's first recorded
 * payment, used to pre-select the method / account / UTR).
 * Outputs: {@link closed} when dismissed without saving (ignored while the request is running)
 * and {@link saved} with the updated order once the correction has been recorded.
 */
@Component({
  selector: 'admin-order-payment-correction-dialog',
  imports: [ReactiveFormsModule, DialogDirective],
  templateUrl: './order-payment-correction-dialog.component.html',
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
export class OrderPaymentCorrectionDialogComponent implements OnInit {
  /** The order whose payment details are being corrected. */
  readonly order = input.required<OrderDetail>();
  /** The order's current (first) payment, used to pre-select method, account and UTR. */
  readonly currentPayment = input<OrderPayment | null | undefined>(null);
  /** Emitted when the dialog is dismissed (or could not be opened) without saving. */
  readonly closed = output<void>();
  /** Emitted with the updated order after the correction has been recorded. */
  readonly saved = output<OrderDetail>();

  private readonly service = inject(OrdersService);
  private readonly settings = inject(SettingsService);
  private readonly toasts = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private destroyed = false;

  /** True once the methods/accounts have loaded and the form is filled in; the dialog is drawn only then. */
  protected readonly ready = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly methods = signal<PaymentMethodOption[]>([]);
  protected readonly accounts = signal<PaymentAccountOption[]>([]);
  protected readonly form = new FormGroup({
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

  constructor() {
    this.destroyRef.onDestroy(() => (this.destroyed = true));
  }

  ngOnInit(): void {
    const order = this.order();
    forkJoin({
      methods: this.settings.activePaymentMethods(),
      accounts: this.settings.activePaymentAccounts(),
    })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ methods, accounts }) => {
          this.methods.set(methods);
          this.accounts.set(accounts);
          const current = this.currentPayment();
          const method = methods.some((item) => item.code === current?.paymentMethod)
            ? current?.paymentMethod ?? ''
            : methods.find((item) => item.defaultMethod)?.code ?? methods[0]?.code ?? '';
          this.form.reset(
            {
              amountReceived: Number(order.amountReceived ?? 0),
              paymentMethod: method,
              paymentAccountId: current?.bankAccountId ?? null,
              paymentUtr: current?.utr ?? '',
              reason: '',
            },
            { emitEvent: false },
          );
          this.syncAccount();
          this.ready.set(true);
        },
        error: () => {
          this.toasts.error('Payment methods or receiving accounts could not be loaded. Refresh and try again.');
          this.closed.emit();
        },
      });
  }

  protected close(): void {
    if (this.busy()) {
      return;
    }
    this.closed.emit();
  }

  protected money(value: Money | undefined): string {
    return formatInr(value as number | string | null | undefined, 2);
  }

  protected methodChanged(value: string): void {
    this.form.controls.paymentMethod.setValue(value);
    this.syncAccount();
  }

  protected selectedMethod(): PaymentMethodOption | null {
    const code = this.form.controls.paymentMethod.value;
    return this.methods().find((method) => method.code === code) ?? null;
  }

  protected needsAccount(): boolean {
    return this.selectedMethod()?.requiresAccount ?? false;
  }

  protected accountsForMethod(): PaymentAccountOption[] {
    const method = this.selectedMethod();
    if (!method?.requiresAccount) {
      return [];
    }
    if (method.linkedAccountType) {
      return this.accounts().filter((account) => account.accountType === method.linkedAccountType);
    }
    return this.accounts();
  }

  private syncAccount(): void {
    const method = this.selectedMethod();
    if (!method?.requiresAccount) {
      this.form.controls.paymentAccountId.setValue(null, { emitEvent: false });
      return;
    }
    const options = this.accountsForMethod();
    const current = this.form.controls.paymentAccountId.value;
    if (current && options.some((account) => account.id === current)) {
      return;
    }
    const auto = method.autoAccountId && options.some((account) => account.id === method.autoAccountId)
      ? method.autoAccountId
      : null;
    this.form.controls.paymentAccountId.setValue(auto, { emitEvent: false });
  }

  protected submit(): void {
    const order = this.order();
    const form = this.form;
    form.markAllAsTouched();
    const amount = form.controls.amountReceived.value;
    const method = this.selectedMethod();
    if (form.invalid || amount === null || !method) {
      this.error.set('Enter a valid amount, payment method, and reason.');
      return;
    }
    if (amount > Number(order.totalAmount)) {
      this.error.set('Amount received cannot be greater than the order total.');
      return;
    }
    const accountId = form.controls.paymentAccountId.value;
    if (amount > 0 && method.requiresAccount && !accountId) {
      this.error.set('Select the receiving account for this payment method.');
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
      this.error.set('Enter the reason for this correction.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.service.correctPayment(order.id, payload).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.toasts.success(`Payment details corrected for ${updated.orderCode}.`);
        if (!this.destroyed) {
          this.saved.emit(updated);
        }
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(err?.error?.message ?? 'Could not correct the payment details. Refresh and try again.');
      },
    });
  }
}
