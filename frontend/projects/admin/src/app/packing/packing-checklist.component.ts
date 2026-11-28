import { Component, OnInit, ViewEncapsulation, computed, inject, signal } from '@angular/core';
import { PackingService } from './packing.service';
import { PackingChecklist } from './packing.model';
import { formatDateLabel } from '../shared/date-label.util';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PeriodPickerComponent } from '../shared/period-picker.component';
import { PeriodChoice, PeriodSelection, isUsableSelection } from '../shared/period-selection';
import { StatePanelComponent } from '../shared/state-panel.component';

/**
 * Printable packing checklist.
 *
 * <p>One row per order that has not yet been handed to the delivery partner: order number,
 * customer and city (never the customer's mobile number), the products with quantities, and two empty boxes (Pack by / Check
 * by) for the packer and the checker to sign on paper. An order disappears from the list as soon as
 * it is handed over, so tomorrow's sheet only carries what is still outstanding.
 *
 * <p>The default view is every pending order; the period chips narrow it to orders punched today,
 * yesterday or in a custom range. Nothing is saved from this page: the boxes are for pen.
 *
 * <p>Styles use {@link ViewEncapsulation.None} so the print rules can reach the shell (sidebar
 * gutter, banners). Angular removes them when the page is left, so no other page's printout changes.
 */
@Component({
  selector: 'admin-packing-checklist',
  imports: [IstDatePipe, PageHeaderComponent, PeriodPickerComponent, StatePanelComponent],
  templateUrl: './packing-checklist.component.html',
  styleUrl: './packing-checklist.component.css',
  encapsulation: ViewEncapsulation.None,
})
export class PackingChecklistComponent implements OnInit {
  private readonly service = inject(PackingService);

  /** Everything outstanding is the default; "Overall" is worded as "All pending" on this screen. */
  protected readonly pickerLabels: Partial<Record<PeriodChoice, string>> = { OVERALL: 'All pending' };

  protected readonly selection = signal<PeriodSelection>({ period: 'OVERALL', from: '', to: '' });
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly checklist = signal<PackingChecklist | null>(null);
  /** When the list on screen was fetched, shown on the sheet so a stale printout is recognisable. */
  protected readonly generatedAt = signal<Date | null>(null);

  /** A late reply for a period the user has already left must not overwrite the current list. */
  private requestId = 0;

  /** What the sheet covers, in words, taken from the server's own answer. */
  protected readonly scopeLabel = computed(() => {
    const list = this.checklist();
    if (!list) {
      return '';
    }
    if (!list.from && !list.to) {
      return 'All orders not yet handed to the delivery partner';
    }
    const first = formatDateLabel(list.from ?? list.to);
    const last = formatDateLabel(list.to ?? list.from);
    const range = first === last ? first : `${first} to ${last}`;
    const named = list.periodLabel !== 'Custom' ? `${list.periodLabel} (${range})` : range;
    return `Orders punched: ${named}`;
  });

  protected readonly canPrint = computed(
    () => !this.loading() && !this.loadError() && (this.checklist()?.rows.length ?? 0) > 0,
  );

  ngOnInit(): void {
    this.load();
  }

  protected onPeriodChange(selection: PeriodSelection): void {
    this.selection.set(selection);
    this.load();
  }

  load(): void {
    const selection = this.selection();
    if (!isUsableSelection(selection)) {
      return;
    }
    const request = ++this.requestId;
    this.loading.set(true);
    this.loadError.set(null);
    this.service.checklist(selection).subscribe({
      next: (res) => {
        if (request !== this.requestId) {
          return;
        }
        this.checklist.set(res);
        this.generatedAt.set(new Date());
        this.loading.set(false);
      },
      error: () => {
        if (request !== this.requestId) {
          return;
        }
        this.loadError.set('Could not load the checklist. Please try again.');
        this.loading.set(false);
      },
    });
  }

  print(): void {
    if (typeof window !== 'undefined') {
      window.print();
    }
  }
}
