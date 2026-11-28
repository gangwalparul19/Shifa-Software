import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { AuthService, Role } from 'core';

import { PageHeaderComponent } from '../shared/page-header.component';
import { StatePanelComponent } from '../shared/state-panel.component';
import { ToastService } from '../shared/toast.service';
import { ManualPdfLink, UserManualService } from './user-manual.service';

/** The roles an admin can preview, keyed like the server's manuals (see ManualService.keyOf). */
const PREVIEW_ROLES: { key: string; label: string }[] = [
  { key: 'admin', label: 'Admin' },
  { key: 'salesperson', label: 'Salesperson' },
  { key: 'team-lead', label: 'Team Lead' },
  { key: 'crm-lead', label: 'CRM Lead (view only)' },
  { key: 'packing-user', label: 'Packing User' },
  { key: 'payment-verifier', label: 'Payment Verifier' },
  { key: 'pos-receptionist', label: 'POS Receptionist' },
  { key: 'accountant', label: 'Accountant' },
  { key: 'ca', label: 'CA (Chartered Accountant)' },
];

/**
 * The user manual page. Each role has its own manual that describes only what that role can do; the
 * server returns the manual of the signed-in user's role and will not hand over another role's.
 *
 * <p>An admin also gets a role picker to preview the other roles' manuals (useful for training).
 *
 * <p>The manual is a complete HTML document with its own styles and a small search script. It is shown in a
 * sandboxed frame (scripts allowed, but no access to this app's page, storage or cookies), so nothing in it
 * can reach the signed-in session.
 */
@Component({
  selector: 'admin-user-manual',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PageHeaderComponent, StatePanelComponent],
  styles: [
    `
      .um-frame {
        display: block;
        width: 100%;
        height: calc(100vh - 230px);
        height: calc(100dvh - 230px);
        min-height: 480px;
        border: 1px solid var(--tblr-border-color, #e6e7e9);
        border-radius: 0.6rem;
        background: #fff;
      }
      .um-picker {
        min-width: 14rem;
      }
      .um-pdf {
        white-space: nowrap;
      }
      @media (max-width: 991.98px) {
        /* Leave room for the fixed bottom tab bar. */
        .um-frame {
          height: calc(100dvh - 300px);
          min-height: 420px;
        }
      }
    `,
  ],
  template: `
    <admin-page-header
      title="User Manual"
      [subtitle]="subtitle()"
      [breadcrumbs]="[{ label: 'User Manual' }]"
    >
      <!-- The PDF copy (with screenshots) is kept in S3 and only shown once it is really there. -->
      @if (pdf(); as p) {
        @if (p.available) {
          <button
            type="button"
            class="btn btn-outline-primary um-pdf"
            [disabled]="pdfBusy()"
            (click)="openPdf()"
            title="Open the PDF copy of this manual, with screenshots. You can download or print it from the viewer."
          >
            <i class="ti ti-file-type-pdf me-1" aria-hidden="true"></i>
            PDF with screenshots
            @if (sizeLabel(p); as size) {
              <span class="text-secondary ms-1">({{ size }})</span>
            }
          </button>
        }
      }
      @if (isAdmin) {
        <label class="visually-hidden" for="um-role">Show the manual for</label>
        <select
          id="um-role"
          class="form-select um-picker"
          [value]="roleKey()"
          (change)="choose($any($event.target).value)"
        >
          @for (r of roles; track r.key) {
            <option [value]="r.key">{{ r.label }}</option>
          }
        </select>
      }
    </admin-page-header>

    @if (loading()) {
      <admin-state-panel variant="loading" [card]="true" loadingLabel="Loading your manual…" />
    } @else if (error(); as message) {
      <admin-state-panel variant="error" [card]="true" [message]="message" (retry)="load()" />
    } @else {
      <iframe
        class="um-frame"
        [srcdoc]="doc()"
        sandbox="allow-scripts allow-modals allow-popups allow-popups-to-escape-sandbox"
        referrerpolicy="no-referrer"
        [title]="'User manual: ' + currentLabel()"
      ></iframe>
    }
  `,
})
export class UserManualComponent {
  private readonly service = inject(UserManualService);
  private readonly auth = inject(AuthService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly toasts = inject(ToastService);

  /** The PDF copy of the manual being shown (null until known). The file itself lives in S3, not on our server. */
  protected readonly pdf = signal<ManualPdfLink | null>(null);
  protected readonly pdfBusy = signal(false);
  private pdfRequest = 0;

  protected readonly roles = PREVIEW_ROLES;
  /** Only an admin may open another role's manual; the server enforces it too. */
  protected readonly isAdmin = this.auth.hasAnyRole(Role.ADMIN);

  /** The role key being shown; {@code null} means "my own" (every non-admin, and an admin at first). */
  private readonly chosen = signal<string | null>(null);
  protected readonly roleKey = computed(() => this.chosen() ?? 'admin');

  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly doc = signal<SafeHtml | null>(null);

  protected readonly currentLabel = computed(
    () => PREVIEW_ROLES.find((r) => r.key === this.roleKey())?.label ?? 'your role',
  );
  protected readonly subtitle = computed(() =>
    this.isAdmin && this.chosen() !== null && this.chosen() !== 'admin'
      ? `Preview: this is what the ${this.currentLabel()} role is shown. Other roles never see the Admin manual.`
      : 'A guide written for your role: what you can do, step by step. Other roles have their own manual.',
  );

  /** Guards against a slow reply for a previous choice overwriting the one now shown. */
  private requestId = 0;

  constructor() {
    this.load();
  }

  protected choose(key: string): void {
    this.chosen.set(key);
    this.load();
  }

  /** "2.4 MB" / "640 KB" for the button; empty when the size is not known. */
  protected sizeLabel(p: ManualPdfLink): string {
    const bytes = p.sizeBytes ?? 0;
    if (bytes <= 0) {
      return '';
    }
    return bytes >= 1024 * 1024 ? `${(bytes / (1024 * 1024)).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
  }

  /** Asks for a fresh signed link and opens the PDF in a new tab (the viewer has Download and Print). */
  protected openPdf(): void {
    // Open the tab now, inside the click, so a pop-up blocker lets it through; it is pointed at the link below.
    const tab = window.open('', '_blank');
    this.pdfBusy.set(true);
    this.service.pdf(this.chosen()).subscribe({
      next: (p) => {
        this.pdfBusy.set(false);
        if (p.available && p.url) {
          if (tab) {
            tab.opener = null;
            tab.location.href = p.url;
          } else {
            window.location.assign(p.url);
          }
          return;
        }
        tab?.close();
        this.pdf.set(p);
        this.toasts.info('The PDF copy is not available right now. The manual on this page is complete.');
      },
      error: () => {
        this.pdfBusy.set(false);
        tab?.close();
        this.toasts.error('Could not get the PDF link. Please try again.');
      },
    });
  }

  private loadPdf(): void {
    const request = ++this.pdfRequest;
    this.pdf.set(null);
    this.service.pdf(this.chosen()).subscribe({
      next: (p) => {
        if (request === this.pdfRequest) {
          this.pdf.set(p);
        }
      },
      // The button simply stays hidden: the manual on screen is the main thing.
      error: () => {
        if (request === this.pdfRequest) {
          this.pdf.set(null);
        }
      },
    });
  }

  protected load(): void {
    const request = ++this.requestId;
    this.loading.set(true);
    this.error.set(null);
    this.loadPdf();
    const key = this.chosen();
    const source = key === null ? this.service.mine() : this.service.forRole(key);
    source.subscribe({
      next: (html) => {
        if (request !== this.requestId) {
          return;
        }
        // The HTML comes from our own authenticated endpoint (generated at build time), and is shown in a
        // sandboxed frame, so it is trusted as a whole document rather than run through the sanitiser (which
        // would strip the manual's own styles and search script).
        this.doc.set(this.sanitizer.bypassSecurityTrustHtml(html));
        this.loading.set(false);
      },
      error: (e: unknown) => {
        if (request !== this.requestId) {
          return;
        }
        const status = e instanceof HttpErrorResponse ? e.status : 0;
        this.error.set(
          status === 403 || status === 404
            ? 'There is no manual available for this role. Please ask an admin.'
            : 'Could not load the manual. Please try again.',
        );
        this.loading.set(false);
      },
    });
  }
}
