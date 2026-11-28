import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  OnDestroy,
  OnInit,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApiError } from 'core';
import { AdminEventsService } from '../dashboard/admin-events.service';
import { playChime } from '../shared/chime.util';
import { DialogDirective } from '../shared/dialog.directive';
import { InrPipe } from '../shared/inr.pipe';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PaginationComponent } from '../shared/pagination.component';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { StatePanelComponent } from '../shared/state-panel.component';
import { ToastService } from '../shared/toast.service';
import {
  PaymentAccountOption,
  PaymentMethodOption,
  SettingsService,
} from '../settings/settings.service';
import { CounterOrderDetail, CounterOrderRow, CounterQueue, CounterToday } from './counter.model';
import { CounterService } from './counter.service';

/** At most this many payment proofs per collection (mirrors the server's {@code @Size(max = 10)}). */
const MAX_SCREENSHOTS = 10;

/** Browser storage key for the "chime when a new sale is waiting" switch. Absent means ON. */
const CHIME_KEY = 'shifa:counter-chime';

function readChimePreference(): boolean {
  try {
    return localStorage.getItem(CHIME_KEY) !== 'off';
  } catch {
    return true;
  }
}

function writeChimePreference(on: boolean): void {
  try {
    localStorage.setItem(CHIME_KEY, on ? 'on' : 'off');
  } catch {
    /* storage unavailable: the choice just lasts until the page is closed */
  }
}

/** One payment proof being attached to a collection. */
interface ScreenshotAttachment {
  readonly name: string;
  /** Object URL for the local thumbnail, revoked when the proof is removed. */
  previewUrl: string | null;
  /** Storage key returned by the upload; null until it succeeds. */
  key: string | null;
  state: 'uploading' | 'done' | 'error';
  error: string | null;
}

/**
 * The POS counter (POS_RECEPTIONIST + ADMIN).
 *
 * <p>A salesperson rings up a store (POS) sale, possibly with only part of the amount paid. This
 * page lists those orders so the receptionist can take the balance, the same way order entry
 * takes a payment: amount, payment method (Cash included), receiving account, optional UTR and a
 * screenshot (required for every collection, Cash included). When the total is matched the sale
 * completes and the customer takes the goods. The list refreshes by itself when a salesperson
 * rings up a new sale.
 */
@Component({
  selector: 'admin-counter',
  imports: [
    ReactiveFormsModule,
    IstDatePipe,
    InrPipe,
    PageHeaderComponent,
    PaginationComponent,
    StatePanelComponent,
    DialogDirective,
  ],
  templateUrl: './counter.component.html',
  styleUrl: './counter.component.css',
})
export class CounterComponent implements OnInit, OnDestroy {
  private readonly service = inject(CounterService);
  private readonly settings = inject(SettingsService);
  private readonly toasts = inject(ToastService);
  private readonly events = inject(AdminEventsService);

  // --- The list ------------------------------------------------------------

  protected readonly queue = signal<CounterQueue | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly today = signal<CounterToday | null>(null);
  protected readonly showCollections = signal(false);

  /** Whether a short chime plays when a new sale starts waiting at the counter (saved in this browser). */
  protected readonly chimeOn = signal(readChimePreference());
  /**
   * A live "queue changed" event arrived while the collect dialog was open, so the list was not
   * reloaded then. It is reloaded (and may chime) as soon as the dialog closes.
   */
  private eventWhileDialogOpen = false;

  protected readonly search = signal('');
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize('counterQueue', 10));

  /** Orders with a balance, narrowed by the search box (order code, customer, mobile). */
  protected readonly filtered = computed<CounterOrderRow[]>(() => {
    const rows = this.queue()?.awaitingBalance ?? [];
    const term = this.search().trim().toLowerCase();
    if (!term) {
      return rows;
    }
    return rows.filter((r) =>
      [r.orderCode, r.customerName, r.customerMobile].some((v) => (v ?? '').toLowerCase().includes(term)),
    );
  });
  protected readonly totalElements = computed(() => this.filtered().length);
  protected readonly totalPages = computed(() => Math.max(1, Math.ceil(this.totalElements() / this.size())));
  protected readonly pageItems = computed<CounterOrderRow[]>(() => {
    const start = this.page() * this.size();
    return this.filtered().slice(start, start + this.size());
  });

  // --- The collect dialog ----------------------------------------------------

  protected readonly methods = signal<PaymentMethodOption[]>([]);
  protected readonly accounts = signal<PaymentAccountOption[]>([]);
  protected readonly selected = signal<CounterOrderDetail | null>(null);
  protected readonly opening = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly submitAttempted = signal(false);
  protected readonly methodCode = signal('');
  /** Mirrors the account control so the "why can't I save" message reacts to it. */
  protected readonly accountId = signal<number | null>(null);
  protected readonly screenshots = signal<ScreenshotAttachment[]>([]);
  protected readonly uploadError = signal<string | null>(null);
  protected readonly amountValue = signal<number | null>(null);

  /**
   * What the customer still owes on the open order. Declared BEFORE {@link form}: the amount validator
   * below reads it while the form is being built, and a field that is declared later is still undefined
   * at that point (the whole page then failed to render with "this.balanceDue is not a function").
   */
  protected readonly balanceDue = computed(() => Number(this.selected()?.balanceDue ?? 0));

  protected readonly form = new FormGroup({
    amount: new FormControl<number | null>(null, {
      validators: [Validators.required, Validators.min(0.01), (c) => this.amountWithinBalance(c.value)],
    }),
    paymentMethod: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    paymentAccountId: new FormControl<number | null>(null),
    paymentUtr: new FormControl<string>('', { nonNullable: true, validators: [Validators.maxLength(80)] }),
  });

  /** Whether the open order carries a discount worth showing in its summary. */
  protected readonly hasDiscount = computed(() => Number(this.selected()?.discountAmount ?? 0) > 0);

  /** The amount being collected rounded to paise, or 0 when blank/invalid. */
  protected readonly collecting = computed(() => {
    const v = this.amountValue();
    return v !== null && Number.isFinite(v) && v > 0 ? Math.round(v * 100) / 100 : 0;
  });

  /** Balance left after this collection (never below zero). */
  protected readonly balanceAfter = computed(() =>
    Math.max(0, Math.round((this.balanceDue() - this.collecting()) * 100) / 100),
  );

  /** True when this collection clears the whole balance. */
  protected readonly clearsBalance = computed(() => this.collecting() > 0 && this.balanceAfter() === 0);

  protected readonly selectedMethod = computed(
    () => this.methods().find((m) => m.code === this.methodCode()) ?? null,
  );
  protected readonly needsAccount = computed(() => this.selectedMethod()?.requiresAccount ?? false);

  /** Receiving accounts offered for the chosen method (a linked method only offers its own kind). */
  protected readonly accountOptions = computed<PaymentAccountOption[]>(() => {
    const method = this.selectedMethod();
    if (!method?.requiresAccount) {
      return [];
    }
    return method.linkedAccountType
      ? this.accounts().filter((a) => a.accountType === method.linkedAccountType)
      : this.accounts();
  });

  protected readonly uploading = computed(() => this.screenshots().some((s) => s.state === 'uploading'));
  protected readonly screenshotKeys = computed<string[]>(() =>
    this.screenshots()
      .filter((s) => s.state === 'done' && !!s.key)
      .map((s) => s.key as string),
  );
  protected readonly canAddScreenshot = computed(() => this.screenshots().length < MAX_SCREENSHOTS);

  constructor() {
    // Mirror the form controls into signals so the live totals and the "why can't I save"
    // message update as the receptionist types or picks.
    this.form.controls.amount.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((v) => this.amountValue.set(typeof v === 'number' && Number.isFinite(v) ? v : null));
    this.form.controls.paymentMethod.valueChanges.pipe(takeUntilDestroyed()).subscribe((code) => {
      this.methodCode.set(code);
      this.syncAccount();
    });
    this.form.controls.paymentAccountId.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((id) => this.accountId.set(id));

    // The counter list changes when a salesperson rings up a sale or another receptionist
    // collects. Reload quietly (no spinner, and never while a collection is open). This is the
    // only reload that may chime, and only when it finds more waiting orders than before.
    let firstRun = true;
    effect(() => {
      const version = this.events.counterQueueVersion();
      if (firstRun) {
        firstRun = false;
        return;
      }
      void version;
      untracked(() => {
        if (this.selected()) {
          this.eventWhileDialogOpen = true;
        } else {
          this.refresh(true, true);
        }
      });
    });
  }

  ngOnInit(): void {
    this.refresh(false);
    this.settings.activePaymentMethods().subscribe({
      next: (rows) => this.methods.set(rows),
      error: () => this.methods.set([]),
    });
    this.settings.activePaymentAccounts().subscribe({
      next: (rows) => this.accounts.set(rows),
      error: () => this.accounts.set([]),
    });
    // The shell normally owns this connection; connect() is idempotent.
    this.events.connect();
  }

  ngOnDestroy(): void {
    this.revokePreviews();
  }

  // --- Loading -----------------------------------------------------------------

  /**
   * Reloads the list and today's tally. {@code quiet} keeps the current rows on screen while loading.
   * {@code chimeIfMore} is true only for a reload caused by a live "queue changed" event: the chime
   * then plays if the list now holds MORE waiting orders than the one on screen. It never plays on
   * the first load (nothing to compare with), on a reload that keeps or shrinks the list, or after
   * the receptionist's own actions.
   */
  refresh(quiet: boolean, chimeIfMore = false): void {
    if (!quiet) {
      this.loading.set(true);
    }
    this.loadError.set(null);
    forkJoin({ queue: this.service.queue(), today: this.service.today() }).subscribe({
      next: ({ queue, today }) => {
        // Compared at reply time (not request time) so two quick events cannot chime twice for one sale.
        const waitingBefore = this.queue()?.awaitingBalance.length ?? null;
        this.queue.set(queue);
        if (chimeIfMore && waitingBefore !== null && queue.awaitingBalance.length > waitingBefore && this.chimeOn()) {
          playChime();
        }
        this.today.set(today);
        const maxPage = Math.max(0, this.totalPages() - 1);
        if (this.page() > maxPage) {
          this.page.set(maxPage);
        }
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        if (!quiet || !this.queue()) {
          this.loadError.set('Could not load the counter list. Please try again.');
        }
      },
    });
  }

  onSearch(value: string): void {
    this.search.set(value);
    this.page.set(0);
  }

  goToPage(p: number): void {
    this.page.set(p);
  }

  setSize(s: number): void {
    this.size.set(s);
    writePageSize('counterQueue', s);
    this.page.set(0);
  }

  // --- Collect dialog -------------------------------------------------------------

  /** Opens the collection dialog for an order, loading its items and payments first. */
  open(row: CounterOrderRow): void {
    if (this.opening() !== null) {
      return;
    }
    this.opening.set(row.id);
    this.service.order(row.id).subscribe({
      next: (detail) => {
        this.opening.set(null);
        if (detail.completed || Number(detail.balanceDue) <= 0) {
          this.toasts.info(`${detail.orderCode} has nothing left to collect.`);
          this.refresh(true);
          return;
        }
        this.startCollection(detail);
      },
      error: (err: HttpErrorResponse) => {
        this.opening.set(null);
        this.toasts.error(this.messageOf(err) ?? 'Could not open this order. Please try again.');
        this.refresh(true);
      },
    });
  }

  private startCollection(detail: CounterOrderDetail): void {
    this.revokePreviews();
    this.formError.set(null);
    this.uploadError.set(null);
    this.submitAttempted.set(false);
    this.busy.set(false);
    this.selected.set(detail);

    // Cash is the counter's usual method; otherwise the admin-chosen default, then the first.
    const methods = this.methods();
    const method =
      methods.find((m) => m.code.toUpperCase() === 'CASH') ??
      methods.find((m) => m.defaultMethod) ??
      methods[0];
    this.form.reset(
      {
        amount: Number(detail.balanceDue),
        paymentMethod: method?.code ?? '',
        paymentAccountId: null,
        paymentUtr: '',
      },
      { emitEvent: false },
    );
    this.amountValue.set(Number(detail.balanceDue));
    this.methodCode.set(method?.code ?? '');
    this.accountId.set(null);
    this.syncAccount();
    this.form.controls.amount.updateValueAndValidity({ emitEvent: false });
  }

  close(): void {
    if (this.busy()) {
      return;
    }
    this.revokePreviews();
    this.selected.set(null);
    this.formError.set(null);
    // A change may have arrived while the dialog was open.
    this.reloadAfterDialog();
  }

  /** Reloads once the collect dialog is gone; chimes if a live event was held back and a new sale is waiting. */
  private reloadAfterDialog(): void {
    const eventHeldBack = this.eventWhileDialogOpen;
    this.eventWhileDialogOpen = false;
    this.refresh(true, eventHeldBack);
  }

  /** Turns the new-sale chime on or off (remembered in this browser). */
  toggleChime(): void {
    const next = !this.chimeOn();
    this.chimeOn.set(next);
    writeChimePreference(next);
    if (next) {
      // This click is a user gesture, so it also unlocks audio for later chimes and confirms the sound works.
      playChime();
    }
  }

  /** Fills the amount with the whole balance. */
  fillBalance(): void {
    this.form.controls.amount.setValue(this.balanceDue());
  }

  /** Clears the account for Cash, and picks the method's linked account (or keeps a valid choice). */
  private syncAccount(): void {
    const control = this.form.controls.paymentAccountId;
    const method = this.selectedMethod();
    if (!method?.requiresAccount) {
      control.setValue(null, { emitEvent: false });
      this.accountId.set(null);
      this.form.controls.paymentUtr.setValue('', { emitEvent: false });
      return;
    }
    const options = this.accountOptions();
    const current = control.value;
    if (current && options.some((a) => a.id === current)) {
      this.accountId.set(current);
      return;
    }
    const auto =
      method.autoAccountId && options.some((a) => a.id === method.autoAccountId) ? method.autoAccountId : null;
    control.setValue(auto, { emitEvent: false });
    this.accountId.set(auto);
  }


  private amountWithinBalance(value: unknown): ValidationErrors | null {
    const due = this.balanceDue();
    const n = typeof value === 'number' ? value : Number(value);
    return Number.isFinite(n) && n > due + 0.0001 ? { overBalance: true } : null;
  }

  /** Why the form cannot be submitted yet, or null when it can. */
  protected readonly blocker = computed<string | null>(() => {
    if (!this.selected()) {
      return null;
    }
    if (this.collecting() <= 0) {
      return 'Enter the amount the customer is paying.';
    }
    if (this.collecting() > this.balanceDue() + 0.0001) {
      return 'The amount is more than the balance due.';
    }
    if (!this.methodCode()) {
      return 'Choose how the customer is paying.';
    }
    if (this.needsAccount() && !this.accountId()) {
      return 'Choose the account that received the payment.';
    }
    if (this.uploading()) {
      return 'Wait for the screenshot to finish uploading.';
    }
    if (this.screenshotKeys().length === 0) {
      return 'Attach a payment screenshot. It is needed for every payment, Cash included.';
    }
    return null;
  });

  submit(): void {
    const detail = this.selected();
    if (!detail || this.busy()) {
      return;
    }
    this.submitAttempted.set(true);
    this.form.markAllAsTouched();
    const problem = this.blocker();
    if (problem) {
      this.formError.set(problem);
      return;
    }
    const keys = this.screenshotKeys();
    const utr = this.form.controls.paymentUtr.value.trim();
    this.formError.set(null);
    this.busy.set(true);
    this.service
      .collect(detail.id, {
        amount: this.collecting(),
        paymentMethod: this.methodCode(),
        paymentAccountId: this.needsAccount() ? this.accountId() : null,
        paymentUtr: this.needsAccount() && utr ? utr : null,
        paymentScreenshotKey: keys[0],
        paymentScreenshotKeys: keys.slice(1),
      })
      .subscribe({
        next: (updated) => {
          this.busy.set(false);
          const paid = this.collecting();
          this.revokePreviews();
          this.selected.set(null);
          if (updated.completed) {
            this.toasts.success(`${updated.orderCode} is complete. The customer can take the goods.`);
          } else if (Number(updated.balanceDue) > 0) {
            this.toasts.success(
              `Collected ${this.money(paid)}. ${this.money(Number(updated.balanceDue))} is still due on ${updated.orderCode}.`,
            );
          } else {
            this.toasts.info(
              `Collected ${this.money(paid)}. ${updated.orderCode} is paid in full and will complete once its earlier payment is checked.`,
            );
          }
          this.reloadAfterDialog();
        },
        error: (err: HttpErrorResponse) => {
          this.busy.set(false);
          this.formError.set(this.messageOf(err) ?? 'The payment could not be saved. Please try again.');
        },
      });
  }

  // --- Screenshots --------------------------------------------------------------------

  onScreenshotSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const chosen = Array.from(input.files ?? []);
    input.value = '';
    if (chosen.length === 0) {
      return;
    }
    const images = chosen.filter((f) => f.type.startsWith('image/'));
    const room = Math.max(0, MAX_SCREENSHOTS - this.screenshots().length);
    const accepted = images.slice(0, room);
    const problems: string[] = [];
    if (images.length < chosen.length) {
      problems.push('Some files were skipped because they are not images.');
    }
    if (images.length > accepted.length) {
      problems.push(`At most ${MAX_SCREENSHOTS} screenshots can be attached.`);
    }
    this.uploadError.set(problems.length > 0 ? problems.join(' ') : null);
    for (const file of accepted) {
      this.attach(file);
    }
  }

  private attach(file: File): void {
    const attachment: ScreenshotAttachment = {
      name: file.name,
      previewUrl: URL.createObjectURL(file),
      key: null,
      state: 'uploading',
      error: null,
    };
    this.screenshots.update((all) => [...all, attachment]);
    this.service.uploadScreenshot(file).subscribe({
      next: (res) => this.patchScreenshot(attachment, { key: res.key, state: 'done', error: null }),
      error: (err: HttpErrorResponse) =>
        this.patchScreenshot(attachment, {
          state: 'error',
          error: this.messageOf(err) ?? 'Upload failed. Please try again.',
        }),
    });
  }

  private patchScreenshot(target: ScreenshotAttachment, patch: Partial<ScreenshotAttachment>): void {
    this.screenshots.update((all) => all.map((s) => (s === target ? { ...s, ...patch } : s)));
  }

  removeScreenshot(index: number): void {
    const shot = this.screenshots()[index];
    if (!shot) {
      return;
    }
    if (shot.previewUrl) {
      URL.revokeObjectURL(shot.previewUrl);
    }
    this.screenshots.update((all) => all.filter((_, i) => i !== index));
    this.uploadError.set(null);
  }

  private revokePreviews(): void {
    for (const shot of this.screenshots()) {
      if (shot.previewUrl) {
        URL.revokeObjectURL(shot.previewUrl);
      }
    }
    this.screenshots.set([]);
  }

  // --- Display helpers -------------------------------------------------------------

  /** The admin-managed label for a method code, falling back to a readable form of the code. */
  methodLabel(code: string | null | undefined): string {
    if (!code) {
      return '—';
    }
    const known = this.methods().find((m) => m.code === code);
    if (known) {
      return known.label;
    }
    const spaced = code.replace(/_/g, ' ').toLowerCase();
    return spaced.charAt(0).toUpperCase() + spaced.slice(1);
  }

  /** "Paid ₹X of ₹Y" style label for a row's payment-check state. */
  verificationLabel(row: CounterOrderRow): string {
    switch (row.verificationStatus) {
      case 'PENDING':
        return 'Upfront payment awaiting check';
      case 'VERIFIED':
        return 'Upfront payment checked';
      default:
        return 'Nothing paid yet';
    }
  }

  private money(value: number): string {
    return new InrPipe().transform(value);
  }

  private messageOf(err: HttpErrorResponse): string | null {
    const body = err.error as ApiError | undefined;
    return body?.message ?? null;
  }
}
