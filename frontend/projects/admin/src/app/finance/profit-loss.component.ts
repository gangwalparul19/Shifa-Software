import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { FinanceService } from './finance.service';
import { ProfitLossResponse } from './finance.model';
import { PageHeaderComponent } from '../shared/page-header.component';
import { StatePanelComponent } from '../shared/state-panel.component';
import { formatInr } from '../shared/inr.pipe';
import { monthEndIst, monthStartIst } from '../shared/business-date.util';

/**
 * Admin Profit &amp; Loss report (Phase C3 — ADMIN + ACCOUNTANT).
 *
 * <p>A from/to date-range picker (defaulting to the current month) driving the
 * {@code GET /api/admin/finance/pnl} summary. Headline revenue, courier cost
 * and total expenses feed a prominent, colour-coded net-profit card; claims and
 * COD figures are shown as secondary metrics with an expense-by-category
 * breakdown table.
 */
@Component({
  selector: 'admin-profit-loss',
  imports: [ReactiveFormsModule, PageHeaderComponent, StatePanelComponent],
  templateUrl: './profit-loss.component.html',
  styleUrl: './profit-loss.component.css',
})
export class ProfitLossComponent implements OnInit {
  private readonly service = inject(FinanceService);

  protected readonly report = signal<ProfitLossResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadError = signal<string | null>(null);

  protected readonly form = new FormGroup({
    from: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    to: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
  });

  ngOnInit(): void {
    const { from, to } = this.currentMonthRange();
    this.form.setValue({ from, to });
    this.generate();
  }

  generate(): void {
    if (this.loading()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { from, to } = this.form.getRawValue();
    if (from > to) {
      this.loadError.set('The "from" date must be on or before the "to" date.');
      return;
    }
    this.loading.set(true);
    this.loadError.set(null);
    this.service.profitLoss(from, to).subscribe({
      next: (res) => {
        this.report.set(res);
        this.loading.set(false);
      },
      error: () => {
        this.loadError.set('Could not load the profit & loss report. Please try again.');
        this.loading.set(false);
      },
    });
  }

  money(value: number | null | undefined): string {
    return formatInr(value, 2);
  }

  /** The current calendar month in India time, so a device in another timezone shows the same month. */
  private currentMonthRange(): { from: string; to: string } {
    return { from: monthStartIst(), to: monthEndIst() };
  }
}
