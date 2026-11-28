import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { AuthService, Role } from 'core';
import {
  ApexAxisChartSeries,
  ApexChart,
  ApexDataLabels,
  ApexFill,
  ApexGrid,
  ApexPlotOptions,
  ApexStroke,
  ApexTooltip,
  ApexXAxis,
  ApexYAxis,
  NgApexchartsModule,
} from 'ng-apexcharts';
import { DownloadResult, ReportsService } from './reports.service';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PaginationComponent } from '../shared/pagination.component';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { addIstDays, monthStartIst, todayIst } from '../shared/business-date.util';
import { blobErrorMessage, saveBlob } from '../shared/blob-download.util';
import { formatInr } from '../shared/inr.pipe';
import {
  DatePreset,
  ExportFormat,
  ReportResponse,
  ReportType,
  ReportTypeOption,
} from './reports.model';

interface Toast {
  kind: 'ok' | 'error';
  text: string;
}

/** The four presentation tabs shown in the mockup, mapped onto our report types. */
type ReportTab = 'overview' | 'sales' | 'products' | 'customers' | 'finance';

/** ApexCharts option bundle for the revenue-trend bar chart. */
interface RevenueBarOptions {
  series: ApexAxisChartSeries;
  chart: ApexChart;
  colors: string[];
  dataLabels: ApexDataLabels;
  plotOptions: ApexPlotOptions;
  xaxis: ApexXAxis;
  yaxis: ApexYAxis;
  fill: ApexFill;
  grid: ApexGrid;
  tooltip: ApexTooltip;
}

/** ApexCharts option bundle for the compact revenue sparkline (area). */
interface SparkOptions {
  series: ApexAxisChartSeries;
  chart: ApexChart;
  colors: string[];
  stroke: ApexStroke;
  fill: ApexFill;
  tooltip: ApexTooltip;
}

/**
 * Reporting and export view (Req 20.1, 20.2, 20.4, 23.1; mobile redesign Req 12).
 *
 * <p>Presents the report data behind the client-mockup layout: presentation
 * tabs (Overview / Sales / Products / Customers), a date-range chip, a headline
 * Total Revenue card with a sparkline, a row of KPI tiles, and a revenue-trend
 * bar chart &mdash; all driven by the existing {@code GET /api/reports/&#123;type&#125;}
 * endpoint and its summary + table payload (no new backend calls). The report
 * type &lt;select&gt;, custom range, and Excel/PDF exports are retained so
 * every prior capability (including state- and salesperson-wise reports) stays
 * reachable. The route is guarded for ADMIN + ACCOUNTANT; the backend also
 * scopes a salesperson to their own orders if reached directly.
 */
@Component({
  selector: 'admin-reports',
  imports: [ReactiveFormsModule, PageHeaderComponent, NgApexchartsModule, PaginationComponent],
  templateUrl: './reports.component.html',
  styleUrl: './reports.component.css',
})
export class ReportsComponent implements OnInit {
  private readonly service = inject(ReportsService);
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  /**
   * A salesperson sees only their OWN sales/product/customer reports: the
   * Money &amp; Receivables and Operations report groups and the Finance tab are
   * hidden and blocked server-side.
   */
  protected readonly isSalesperson = computed(() => this.auth.session()?.role === Role.SALESPERSON);

  /** Honour reduced-motion by disabling chart animations. */
  private readonly reducedMotion =
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia('(prefers-reduced-motion: reduce)').matches
      : false;

  protected readonly reportTypes: ReportTypeOption[] = [
    // Sales
    { value: 'daily', label: 'Daily sales', group: 'Sales' },
    { value: 'weekly', label: 'Weekly sales', group: 'Sales' },
    { value: 'monthly', label: 'Monthly sales', group: 'Sales' },
    { value: 'product', label: 'Product-wise', group: 'Sales' },
    { value: 'state', label: 'State-wise', group: 'Sales' },
    { value: 'customer', label: 'Customer-wise', group: 'Sales' },
    // Salesperson performance
    { value: 'salesperson-summary', label: 'Salesperson summary (per person)', group: 'Salesperson' },
    { value: 'salesperson-product', label: 'Salesperson × product (qty & sales)', group: 'Salesperson' },
    { value: 'salesperson', label: 'Salesperson (detailed orders)', group: 'Salesperson' },
    { value: 'executive-product-detail', label: 'Executive × product detail (qty, price, share)', group: 'Salesperson' },
    { value: 'executive-product-matrix', label: 'Executive product tracker (grid)', group: 'Salesperson' },
    // Top performers — who to back with ads / retention effort (admin / accountant / CA)
    { value: 'top-executives-by-category', label: 'Top 3 executives per category', group: 'Top performers' },
    { value: 'top-executives-by-product', label: 'Top 3 executives per product', group: 'Top performers' },
    // Orders
    { value: 'orders-by-status', label: 'Orders by status', group: 'Orders' },
    { value: 'orders-by-lead-source', label: 'Orders by lead source', group: 'Orders' },
    { value: 'orders-by-salesperson', label: 'Orders by salesperson (with amount)', group: 'Orders' },
    { value: 'orders-by-payment-method', label: 'Orders by payment method', group: 'Orders' },
    { value: 'delivery-outcome', label: 'Delivery outcome', group: 'Orders' },
    // Money & receivables (accountant)
    { value: 'payments', label: 'Payments (daily money)', group: 'Money & Receivables' },
    { value: 'outstanding', label: 'Outstanding dues (chase list)', group: 'Money & Receivables' },
    { value: 'cod-remittance', label: 'Pending from courier', group: 'Money & Receivables' },
    // Operations (admin / accountant) — per-module drill-downs
    { value: 'expenses', label: 'Expenses', group: 'Operations' },
    { value: 'purchase-orders', label: 'Purchase orders', group: 'Operations' },
    { value: 'returns', label: 'Returns & refunds', group: 'Operations' },
    { value: 'stock', label: 'Stock movements', group: 'Operations' },
  ];

  /** Report groups a salesperson may NOT see (money + operations are admin/accountant). */
  private static readonly SALESPERSON_HIDDEN_GROUPS = new Set([
    'Money & Receivables',
    'Operations',
    // A salesperson only ever sees their own orders, so a "top 3" ranking would
    // list just themselves — hide it rather than show a misleading leaderboard.
    'Top performers',
  ]);

  /**
   * The report-type options grouped by category, for optgroup rendering. For a
   * salesperson the Money &amp; Operations groups are dropped (they only get
   * Sales + Orders reports, scoped to their own orders).
   */
  protected readonly reportGroups = computed(() => {
    const salesperson = this.isSalesperson();
    const groups: { name: string; options: ReportTypeOption[] }[] = [];
    for (const opt of this.reportTypes) {
      if (salesperson && ReportsComponent.SALESPERSON_HIDDEN_GROUPS.has(opt.group)) {
        continue;
      }
      let group = groups.find((g) => g.name === opt.group);
      if (!group) {
        group = { name: opt.group, options: [] };
        groups.push(group);
      }
      group.options.push(opt);
    }
    return groups;
  });

  /** The mockup's presentation tabs and the report type each maps onto. */
  protected readonly tabs: { key: ReportTab; label: string; icon: string }[] = [
    { key: 'overview', label: 'Overview', icon: 'ti-layout-dashboard' },
    { key: 'sales', label: 'Sales', icon: 'ti-chart-line' },
    { key: 'products', label: 'Products', icon: 'ti-leaf' },
    { key: 'customers', label: 'Customers', icon: 'ti-users' },
    { key: 'finance', label: 'Finance', icon: 'ti-cash' },
  ];

  /** Presentation tabs the current user may see (salesperson loses Finance). */
  protected readonly visibleTabs = computed(() =>
    this.isSalesperson() ? this.tabs.filter((t) => t.key !== 'finance') : this.tabs,
  );

  /** The active presentation tab; drives the report type (except Customers). */
  protected readonly activeTab = signal<ReportTab>('overview');

  protected readonly presets: DatePreset[] = [
    { key: 'today', label: 'Today' },
    { key: 'yesterday', label: 'Yesterday' },
    { key: 'last7', label: 'Last 7 Days' },
    { key: 'last30', label: 'Last 30 Days' },
    { key: 'month', label: 'This Month' },
    { key: 'lastMonth', label: 'Last Month' },
    { key: 'all', label: 'All Time' },
    { key: 'custom', label: 'Custom' },
  ];

  /** The range a report opens with: the month so far. The user can pick any other option. */
  private static readonly DEFAULT_PRESET = 'month';

  protected readonly form = this.fb.nonNullable.group({
    type: 'daily' as ReportType,
    preset: ReportsComponent.DEFAULT_PRESET,
    from: '',
    to: '',
  });

  /** Numbers the requests so a slow answer for an earlier choice cannot overwrite a newer one. */
  private requestId = 0;

  protected readonly report = signal<ReportResponse | null>(null);

  /** Whether the report configuration panel (type + date range) is expanded. */
  protected readonly filtersOpen = signal(false);

  /** Show/hide the report configuration panel. */
  toggleFilters(): void {
    this.filtersOpen.update((open) => !open);
  }

  /** The human label for the currently selected report type (for the summary bar). */
  protected reportTypeLabel(): string {
    const type = this.form.controls.type.value;
    return this.reportTypes.find((o) => o.value === type)?.label ?? type;
  }

  // --- Client-side paging for the "Report details" table ------------------
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize('reports', 10));
  protected readonly totalElements = computed(() => this.report()?.rows.length ?? 0);
  protected readonly totalPages = computed(() =>
    Math.max(1, Math.ceil(this.totalElements() / this.size())),
  );
  protected readonly pageItems = computed(() => {
    const rows = this.report()?.rows ?? [];
    const s = this.page() * this.size();
    return rows.slice(s, s + this.size());
  });

  protected readonly loading = signal(false);
  protected readonly exporting = signal(false);
  protected readonly loadError = signal<string | null>(null);
  protected readonly toast = signal<Toast | null>(null);

  private toastTimer?: ReturnType<typeof setTimeout>;

  ngOnInit(): void {
    this.applyPreset(ReportsComponent.DEFAULT_PRESET);
    // Deep link: /reports?type=product (e.g. from a product's "View Sales Report")
    // preselects that report + its matching presentation tab.
    const requested = this.route.snapshot.queryParamMap.get('type');
    const match = requested
      ? this.reportGroups()
          .flatMap((g) => g.options)
          .find((o) => o.value === requested)
      : undefined;
    if (match) {
      this.form.controls.type.setValue(match.value);
      this.activeTab.set(this.tabForType(match.value));
    }
    this.generate();
  }

  /** Best presentation tab for a report type (used for deep links). */
  private tabForType(type: ReportType): ReportTab {
    switch (type) {
      case 'product':
        return 'products';
      case 'customer':
        return 'customers';
      case 'monthly':
        return 'sales';
      case 'payments':
      case 'outstanding':
      case 'cod-remittance':
        return 'finance';
      default:
        return 'overview';
    }
  }

  /** Whether the custom from/to inputs are active. */
  protected isCustom(): boolean {
    return this.form.controls.preset.value === 'custom';
  }

  /** The human label for the active date range (for the range chip). */
  protected rangeLabel(): string {
    const preset = this.presets.find((p) => p.key === this.form.controls.preset.value);
    if (preset && preset.key !== 'custom') {
      return preset.label;
    }
    const from = this.form.controls.from.value;
    const to = this.form.controls.to.value;
    return from && to ? `${from} → ${to}` : 'Custom range';
  }

  onPresetChange(key: string): void {
    this.form.controls.preset.setValue(key);
    if (key === 'custom') {
      // Start from the month so far when nothing has been typed yet, so the boxes are never blank.
      const { from, to } = this.form.getRawValue();
      if (!from && !to) {
        this.form.controls.from.setValue(monthStartIst());
        this.form.controls.to.setValue(todayIst());
      }
      this.generate();
      return;
    }
    this.applyPreset(key);
    this.generate();
  }

  /** A custom start or end date was picked: refresh as soon as the two days make a valid range. */
  onCustomDateChange(): void {
    if (!this.isCustom()) {
      return;
    }
    const { from, to } = this.currentRange();
    if (from && to && from <= to) {
      this.generate();
    }
  }

  // --- Presentation tabs --------------------------------------------------

  /** Maps a presentation tab onto its backing report type (Customers has none). */
  private tabType(tab: ReportTab): ReportType | null {
    switch (tab) {
      case 'sales':
        return 'monthly';
      case 'products':
        return 'product';
      case 'customers':
        // Customer-wise report (one row per customer: orders + total sales).
        return 'customer';
      case 'finance':
        // The accountant's most actionable view — the outstanding-dues chase list.
        return 'outstanding';
      default:
        return 'daily';
    }
  }

  /** Switches the active tab; wires the ones we have data for and regenerates. */
  selectTab(tab: ReportTab): void {
    this.activeTab.set(tab);
    const type = this.tabType(tab);
    if (type) {
      this.form.controls.type.setValue(type);
      this.generate();
    }
  }

  /** Whether the active tab has no backing report data (graceful "coming soon"). */
  protected isComingSoon(): boolean {
    return this.tabType(this.activeTab()) === null;
  }

  /** The revenue-trend granularity, reflected in the chart's period dropdown. */
  protected trendGranularity(): 'daily' | 'monthly' {
    return this.form.controls.type.value === 'monthly' ? 'monthly' : 'daily';
  }

  /** Changes the revenue-trend granularity via the period dropdown (Daily/Monthly). */
  setTrendGranularity(value: string): void {
    const type: ReportType = value === 'monthly' ? 'monthly' : 'daily';
    this.form.controls.type.setValue(type);
    this.activeTab.set(type === 'monthly' ? 'sales' : 'overview');
    this.generate();
  }

  /** Resolves a preset key into concrete from/to ISO dates in the form. */
  private applyPreset(key: string): void {
    const to = todayIst();
    let from = '';
    switch (key) {
      case 'all':
        // Unbounded window — every order regardless of age (owner "see everything").
        this.form.controls.from.setValue('');
        this.form.controls.to.setValue('');
        return;
      case 'today':
        from = to;
        break;
      case 'yesterday': {
        const yesterday = addIstDays(to, -1);
        this.form.controls.from.setValue(yesterday);
        this.form.controls.to.setValue(yesterday);
        return;
      }
      case 'last7':
        from = addIstDays(to, -6);
        break;
      case 'last30':
        from = addIstDays(to, -29);
        break;
      case 'month':
        from = monthStartIst();
        break;
      case 'lastMonth': {
        // The whole previous calendar month: day 0 of this month is its last day.
        const lastDay = addIstDays(monthStartIst(), -1);
        this.form.controls.from.setValue(`${lastDay.slice(0, 7)}-01`);
        this.form.controls.to.setValue(lastDay);
        return;
      }
      default:
        return;
    }
    this.form.controls.from.setValue(from);
    this.form.controls.to.setValue(to);
  }

  private currentRange(): { from: string | null; to: string | null } {
    const from = this.form.controls.from.value || null;
    const to = this.form.controls.to.value || null;
    return { from, to };
  }

  generate(): void {
    if (this.isComingSoon()) {
      return;
    }
    const type = this.form.controls.type.value;
    const { from, to } = this.currentRange();
    if (from && to && from > to) {
      this.loadError.set('The start date must not be after the end date.');
      return;
    }
    const request = ++this.requestId;
    this.loading.set(true);
    this.loadError.set(null);
    this.service.report(type, from, to).subscribe({
      next: (r) => {
        if (request !== this.requestId) {
          return; // a newer choice is already on its way
        }
        this.report.set(r);
        this.page.set(0);
        this.loading.set(false);
      },
      error: () => {
        if (request !== this.requestId) {
          return;
        }
        this.loading.set(false);
        this.loadError.set('Could not generate the report. Please try again.');
      },
    });
  }

  // --- Derived KPI values -------------------------------------------------

  /** The report's total sales as a number (0 when unavailable). */
  protected totalSalesValue(): number {
    return this.toNumber(this.report()?.summary.totalSales);
  }

  /** Average order value = total sales / order count (0 when no orders). */
  protected avgOrderValue(): number {
    const r = this.report();
    if (!r || !r.summary.orderCount) {
      return 0;
    }
    return this.totalSalesValue() / r.summary.orderCount;
  }

  /** Whether the current view is a money/receivables report (drives the Finance tiles). */
  protected isMoneyView(): boolean {
    const t = this.form.controls.type.value;
    return (
      this.activeTab() === 'finance' ||
      t === 'payments' ||
      t === 'outstanding' ||
      t === 'cod-remittance'
    );
  }

  /**
   * Whether the current report is a per-module operational report (expenses /
   * purchase orders / returns / stock). These are pure tables — no revenue
   * headline / trend chart applies — so the presentation chrome is hidden.
   */
  protected isModuleReport(): boolean {
    const t = this.form.controls.type.value;
    return t === 'expenses' || t === 'purchase-orders' || t === 'returns' || t === 'stock';
  }

  /** Amount received over the window (accountant Finance tile). */
  protected totalReceivedValue(): number {
    return this.toNumber(this.report()?.summary.totalReceived);
  }

  /** Collectible dues still to come in (accountant Finance tile). */
  protected totalOutstandingValue(): number {
    return this.toNumber(this.report()?.summary.totalOutstanding);
  }

  /** COD amount pending remittance from the courier (accountant Finance tile). */
  protected codPendingValue(): number {
    return this.toNumber(this.report()?.summary.codPendingFromCourier);
  }

  /** The sign of the sales-vs-previous change, for colour/arrow styling. */
  protected changeDirection(): 'up' | 'down' | 'flat' {
    const s = this.report()?.summary;
    if (!s || !s.salesChangeApplicable || s.salesChangePercent === null) {
      return 'flat';
    }
    const pct = Number(s.salesChangePercent);
    if (!Number.isFinite(pct) || pct === 0) {
      return 'flat';
    }
    return pct > 0 ? 'up' : 'down';
  }

  /** The sales-vs-previous change with sign, or an em dash when not applicable. */
  protected changeText(): string {
    const s = this.report()?.summary;
    if (!s || !s.salesChangeApplicable || s.salesChangePercent === null) {
      return '—';
    }
    const pct = Number(s.salesChangePercent);
    const sign = pct > 0 ? '+' : '';
    return `${sign}${s.salesChangePercent}%`;
  }

  // --- Revenue-trend chart data (derived from the report table, no new API) --

  /**
   * Extracts a label/value time-series from the report table by finding the
   * first sales/revenue/amount/total column (falling back to the last column).
   * Returns null when no numeric series can be derived (graceful empty state).
   */
  private trendData(): { labels: string[]; values: number[] } | null {
    const r = this.report();
    if (!r || r.rows.length === 0) {
      return null;
    }
    const matchIdx = r.headers.findIndex((h) => /sales|revenue|amount|total/i.test(h));
    const valueIdx = matchIdx >= 0 ? matchIdx : r.headers.length - 1;
    const labels: string[] = [];
    const values: number[] = [];
    for (const row of r.rows) {
      const v = this.toNumber(row[valueIdx]);
      if (!Number.isFinite(v)) {
        continue;
      }
      labels.push((row[0] ?? '').toString());
      values.push(v);
    }
    return values.length > 0 ? { labels, values } : null;
  }

  /** The revenue-trend bar chart, or null when no series can be derived. */
  protected readonly revenueBarChart = computed<RevenueBarOptions | null>(() => {
    // Read the report signal so this recomputes when a new report loads.
    const data = this.report() ? this.trendData() : null;
    if (!data) {
      return null;
    }
    return {
      series: [{ name: 'Revenue', data: data.values.map((v) => Math.round(v)) }],
      chart: {
        type: 'bar',
        height: 280,
        fontFamily: 'inherit',
        toolbar: { show: false },
        animations: { enabled: !this.reducedMotion },
      },
      colors: ['#1f5d3f'],
      dataLabels: { enabled: false },
      plotOptions: { bar: { borderRadius: 6, columnWidth: '55%' } },
      xaxis: {
        categories: data.labels.map((l) => this.shortLabel(l)),
        labels: { rotate: -45, hideOverlappingLabels: true, style: { colors: '#6b7c74' } },
        axisBorder: { show: false },
        axisTicks: { show: false },
      },
      yaxis: { labels: { formatter: (v: number) => this.compact(v), style: { colors: '#6b7c74' } } },
      fill: {
        type: 'gradient',
        gradient: { shade: 'dark', type: 'vertical', shadeIntensity: 0.15, opacityFrom: 0.95, opacityTo: 0.75 },
      },
      grid: { borderColor: 'rgba(15,51,36,0.08)', strokeDashArray: 4 },
      tooltip: { theme: 'light', y: { formatter: (v: number) => this.inr(v) } },
    };
  });

  /** A compact area sparkline for the Total Revenue card, or null when empty. */
  protected readonly revenueSpark = computed<SparkOptions | null>(() => {
    const data = this.report() ? this.trendData() : null;
    if (!data || data.values.length < 2) {
      return null;
    }
    return {
      series: [{ name: 'Revenue', data: data.values.map((v) => Math.round(v)) }],
      chart: {
        type: 'area',
        height: 70,
        sparkline: { enabled: true },
        fontFamily: 'inherit',
        animations: { enabled: !this.reducedMotion },
      },
      colors: ['#1f5d3f'],
      stroke: { curve: 'smooth', width: 2 },
      fill: {
        type: 'gradient',
        gradient: { shadeIntensity: 1, opacityFrom: 0.35, opacityTo: 0.05, stops: [0, 90, 100] },
      },
      tooltip: { theme: 'light', y: { formatter: (v: number) => this.inr(v) } },
    };
  });

  // --- Paging handlers ----------------------------------------------------
  goToPage(p: number): void {
    this.page.set(p);
  }

  setSize(s: number): void {
    this.size.set(s);
    writePageSize('reports', s);
    this.page.set(0);
  }

  exportFile(format: ExportFormat): void {
    const type = this.form.controls.type.value;
    const { from, to } = this.currentRange();
    this.exporting.set(true);
    this.service.export(type, format, from, to).subscribe({
      next: (result) => {
        this.exporting.set(false);
        this.saveFile(result);
        this.showToast('ok', `Exported ${format.toUpperCase()} file.`);
      },
      error: (err) => {
        this.exporting.set(false);
        // A refused export (for example a PDF with too many rows) explains itself in the reply body;
        // with a file download that body arrives as a Blob, so read the message out of it.
        void blobErrorMessage(err).then((message) =>
          this.showToast('error', message ?? 'Export failed. Please try again.'),
        );
      },
    });
  }

  /** Triggers a browser download of the exported file blob (keeps the server/service-chosen name). */
  private saveFile(result: DownloadResult): void {
    saveBlob(result.blob, result.filename, 'shifa-report');
  }

  private showToast(kind: Toast['kind'], text: string): void {
    this.toast.set({ kind, text });
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
    }
    this.toastTimer = setTimeout(() => this.toast.set(null), 5000);
  }

  // --- Formatting helpers -------------------------------------------------

  /** Parses a possibly-formatted numeric string (strips ₹, commas, spaces). */
  private toNumber(value: string | null | undefined): number {
    if (value === null || value === undefined) {
      return 0;
    }
    const cleaned = value.toString().replace(/[₹,\s]/g, '');
    const n = Number(cleaned);
    return Number.isFinite(n) ? n : 0;
  }

  /** Formats a number as Indian Rupees with two decimals. */
  inr(value: number | null | undefined): string {
    return formatInr(value, 2);
  }

  /** Formats an integer count with grouping. */
  count(value: number | null | undefined): string {
    const n = typeof value === 'number' ? value : 0;
    return n.toLocaleString('en-IN');
  }

  /** Compact axis number (e.g. 12.5k) so the y-axis stays readable. */
  private compact(value: number): string {
    if (value >= 1_00_00_000) {
      return `${(value / 1_00_00_000).toFixed(1)}Cr`;
    }
    if (value >= 1_00_000) {
      return `${(value / 1_00_000).toFixed(1)}L`;
    }
    if (value >= 1_000) {
      return `${(value / 1_000).toFixed(1)}k`;
    }
    return `${Math.round(value)}`;
  }

  /** Trims an ISO date bucket label to something compact (yyyy-MM-dd → MM-dd). */
  private shortLabel(label: string): string {
    const iso = /^(\d{4})-(\d{2})-(\d{2})$/.exec(label);
    if (iso) {
      return `${iso[2]}-${iso[3]}`;
    }
    return label;
  }
}
