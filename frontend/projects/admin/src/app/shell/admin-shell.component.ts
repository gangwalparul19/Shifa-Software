import { Component, HostListener, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { AuthEventsService, AuthService, Role } from 'core';
import { AdminEventsService } from '../dashboard/admin-events.service';
import { AdminNotification } from '../dashboard/dashboard.model';
import { routeFade } from '../shared/animations';
import { ConfirmService } from '../shared/confirm.service';
import { PwaService } from '../shared/pwa.service';
import { AnnouncementsService } from '../announcements/announcements.service';
import {
  Announcement,
  announcementAlertClass,
  announcementIcon,
} from '../announcements/announcements.model';
import { PinnedAnnouncementsComponent } from '../announcements/pinned-announcements.component';
import { ToastsComponent } from '../shared/toasts.component';
import { ToastService } from '../shared/toast.service';
import { DialogDirective } from '../shared/dialog.directive';
import { roleLabel } from '../shared/role-label';
import { GlobalSearchComponent } from './global-search.component';
import { NotificationBellComponent } from '../notifications/notification-bell.component';
import { GuidedTourComponent } from '../shared/guided-tour.component';
import { GuidedTourService, TourStep } from '../shared/guided-tour.service';
import { ALL_NAV, BOTTOM_TABS_BY_ROLE } from './nav.config';
import { NavBadgesService } from './nav-badges.service';
import { BottomTab, NavChild, NavEntry, NavHeading, NavLink, isNavLink } from './nav.model';
import { MAIN_TOUR_ID, MAIN_TOUR_STEPS, ROLE_TOUR_STEP } from './tour-steps';

/**
 * Authenticated admin chrome, rebuilt mobile-first on the Tabler design system.
 * The shell is three pieces (Req 1):
 *
 * <ul>
 *   <li><b>Top app bar</b> — a hamburger trigger (left), the current screen
 *       title, and the account/notification cluster (global search, live SSE
 *       pill, per-user notification bell, user dropdown + sign out) on the
 *       right.</li>
 *   <li><b>Bottom tab bar</b> — a persistent, role-aware bar carrying exactly
 *       four most-used destinations for the signed-in user's role (Req 2).</li>
 *   <li><b>Hamburger menu</b> — an Angular-driven off-canvas drawer (overlay +
 *       Escape-close) listing the full navigation the role can access, grouped,
 *       including the Shifa Dashboard and lower-frequency admin pages
 *       (Req 3).</li>
 * </ul>
 *
 * <p>All behaviour is signal/Angular-driven (no Bootstrap JS dependency) to stay
 * robust and CSP-friendly. Data wiring (auth session, SSE feed) is unchanged and
 * every existing destination remains reachable via the bottom bar or the drawer
 * (Req 13).
 */
@Component({
  selector: 'admin-shell',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    ToastsComponent,
    GlobalSearchComponent,
    NotificationBellComponent,
    GuidedTourComponent,
    DialogDirective,
    PinnedAnnouncementsComponent,
  ],
  templateUrl: './admin-shell.component.html',
  styleUrl: './admin-shell.component.css',
  animations: [routeFade],
})
export class AdminShellComponent {
  protected readonly auth = inject(AuthService);
  protected readonly events = inject(AdminEventsService);
  protected readonly pwa = inject(PwaService);
  /** Count badges beside Approval Queue / Payments / Exception Center (ADMIN only). */
  protected readonly badges = inject(NavBadgesService);
  /** Human-readable role label for the user chip/menus (never the raw enum). */
  protected readonly roleLabel = roleLabel;
  private readonly announcementsService = inject(AnnouncementsService);
  private readonly authEvents = inject(AuthEventsService);
  private readonly router = inject(Router);
  private readonly confirm = inject(ConfirmService);
  private readonly toasts = inject(ToastService);

  /** The global search bar, for the Ctrl/Cmd+K shortcut (enhancement: global quick-search). */
  private readonly globalSearch = viewChild(GlobalSearchComponent);
  /** First-run guided tour (enhancement: "First-run guided tour + contextual help tooltips"). */
  private readonly tour = inject(GuidedTourService);

  /** Newest awaiting-approval nudge already surfaced as a toast (dedupes the effect). */
  private lastApprovalNudgeTs = 0;
  private approvalNudgeInitialised = false;
  /** Same bookkeeping for the "QuikShip shipment failed" nudge. */
  private lastShipmentNudgeTs = 0;
  private shipmentNudgeInitialised = false;

  // --- Staff announcement banners (FEATURE-ROADMAP §8.4) ------------------
  private static readonly DISMISSED_KEY = 'shifa.dismissedAnnouncements.v1';
  private readonly announcements = signal<Announcement[]>([]);
  private readonly dismissed = signal<Set<number>>(this.loadDismissed());

  /**
   * The screen each role lands on after sign-in: the dashboard, except the payment verifier
   * (payments queue), the POS receptionist (counter), the CA (GST dashboard) and the CRM Lead
   * (CRM cockpit), who the dashboard redirects away.
   */
  private readonly homePath = computed(() => {
    const role = this.auth.session()?.role ?? null;
    if (role === Role.PAYMENT_VERIFIER) {
      return '/payments';
    }
    if (role === Role.CRM_LEAD) {
      return '/crm-dashboard';
    }
    if (role === Role.POS_RECEPTIONIST) {
      return '/counter';
    }
    return role === Role.CA ? '/ca/gst' : '/dashboard';
  });

  /**
   * True for a view-only account (the CRM Lead). The shell shows a small "View only" chip
   * so the person knows the missing Add / Edit buttons are by design, not a fault.
   */
  protected readonly isViewOnly = computed(() => this.auth.session()?.role === Role.CRM_LEAD);

  /** True while the user is on their own home screen. */
  private readonly onHomePage = computed(() => this.currentUrl().split('?')[0] === this.homePath());

  /**
   * Announcements an admin pinned to the top of the home screen. Shown as a large card that
   * cannot be dismissed, so it is seen even by staff who closed the thin banner long ago.
   */
  protected readonly pinnedAnnouncements = computed(() =>
    this.onHomePage() ? this.announcements().filter((a) => a.showOnDashboard) : [],
  );

  /**
   * Active announcements the current user has not dismissed, for the thin banner. A pinned one
   * is left out on the home screen only, where it already appears as the card above.
   */
  protected readonly visibleAnnouncements = computed(() =>
    this.announcements().filter(
      (a) => !this.dismissed().has(a.id) && !(this.onHomePage() && a.showOnDashboard),
    ),
  );
  protected readonly annAlertClass = announcementAlertClass;
  protected readonly annIcon = announcementIcon;

  // --- Install app help (FEATURE-ROADMAP §8.1) ---------------------------
  /** Whether the "how to install" instructions overlay is open. */
  protected readonly installHelpOpen = signal(false);

  /**
   * Install action: fire the native prompt when the browser has offered one,
   * otherwise show platform-specific instructions (iOS Safari never fires the
   * prompt, and it only appears on HTTPS with the service worker active).
   */
  installApp(): void {
    if (this.pwa.installable()) {
      void this.pwa.promptInstall();
    } else {
      this.installHelpOpen.set(true);
    }
  }

  closeInstallHelp(): void {
    this.installHelpOpen.set(false);
  }

  constructor() {
    // The shell only mounts for authenticated staff (staffGuard), so it is safe
    // to fetch the active announcements immediately for the banner.
    if (this.auth.session()) {
      this.announcementsService.active().subscribe({
        next: (rows) => this.announcements.set(rows),
        error: () => {
          /* non-fatal — no banner */
        },
      });
    }

    // Open the real-time admin stream app-wide (idempotent; no-ops when the user
    // is not an ADMIN or EventSource is unavailable) so new-order approval nudges
    // reach admins on any screen, not just the dashboard/orders/approval pages.
    this.events.connect();

    // Menu count badges (ADMIN only; a no-op for every other role). Loaded once here and refreshed
    // from the live feed above, never by polling. A failed request just shows no badge.
    if (this.auth.session()) {
      this.badges.start();
    }

    // Session-end safety net: the auth interceptor now silently refreshes an
    // expired access token, so a normal API 401 is recovered transparently. It
    // only emits `unauthorized` when the refresh ALSO fails (refresh token gone
    // or expired) — i.e. the session is genuinely over. In that case, route the
    // user to login instead of leaving them stranded on a page with failing
    // requests (the bug where a mid-form 401 showed "Authentication is required"
    // inline with no way forward).
    this.authEvents.events.pipe(takeUntilDestroyed()).subscribe((event) => {
      if (event.kind === 'unauthorized' && !this.router.url.startsWith('/login')) {
        this.events.disconnect();
        this.badges.stop();
        this.toasts.error('Your session has expired. Please sign in again.');
        void this.router.navigateByUrl('/login');
      }
    });

    // First-run guided tour: only ever auto-starts once per browser (tracked in
    // localStorage), and only for a signed-in user. A short delay lets the shell
    // (bottom tabs, bell, etc.) finish its first render before spotlighting it.
    if (this.auth.session()) {
      const { id, steps } = this.roleTour();
      setTimeout(() => this.tour.startIfUnseen(id, steps), 600);
    }

    // Real-time "new order needs approval" toast for admins: when a fresh
    // ORDER_AWAITING_APPROVAL arrives on the SSE feed, surface a clickable toast
    // that routes to the approval queue. Only reacts to events newer than the
    // first snapshot, so opening the app doesn't replay a burst of old nudges.
    effect(() => {
      const pending = this.events
        .notifications()
        .filter((n) => n.type === 'ORDER_AWAITING_APPROVAL');
      const newest = pending.length ? pending[0] : null;
      const newestTs = newest ? newest.receivedAt.getTime() : 0;
      if (!this.approvalNudgeInitialised) {
        this.approvalNudgeInitialised = true;
        this.lastApprovalNudgeTs = newestTs;
        return;
      }
      if (newest && newestTs > this.lastApprovalNudgeTs) {
        this.lastApprovalNudgeTs = newestTs;
        untracked(() => this.surfaceApprovalNudge(newest));
      }
    });

    // Real-time "a QuikShip shipment failed" toast for admins, one per failed order. Same rule as
    // above: only events newer than the first snapshot, so opening the app never replays old ones.
    effect(() => {
      const failures = this.events
        .notifications()
        .filter((n) => n.type === 'SHIPMENT_FAILED');
      const newest = failures.length ? failures[0] : null;
      const newestTs = newest ? newest.receivedAt.getTime() : 0;
      if (!this.shipmentNudgeInitialised) {
        this.shipmentNudgeInitialised = true;
        this.lastShipmentNudgeTs = newestTs;
        return;
      }
      if (newest && newestTs > this.lastShipmentNudgeTs) {
        this.lastShipmentNudgeTs = newestTs;
        untracked(() => this.surfaceShipmentFailureNudge(newest));
      }
    });

    // Keep the desktop sidebar's active section expanded: whenever the route
    // changes, ensure the group that owns the current page is open (other groups
    // stay as the user left them). Depends only on the URL (untracked writes).
    effect(() => {
      const url = this.currentUrl().split('?')[0];
      const label = this.groupLabelForUrl(url);
      if (!label) {
        return;
      }
      untracked(() => {
        if (!this.sidebarOpenGroups().has(label)) {
          const next = new Set(this.sidebarOpenGroups());
          next.add(label);
          this.sidebarOpenGroups.set(next);
        }
      });
    });
  }

  /**
   * Surfaces a clickable "new order needs approval" toast and plays a short
   * chime, so an admin anywhere in the app is nudged to review a freshly punched
   * order. The action navigates to the approval queue (deep-linked to the order
   * when its id is known).
   */
  private surfaceApprovalNudge(note: AdminNotification): void {
    const label = note.orderCode ? `Order ${note.orderCode} needs approval` : 'New order needs approval';
    this.toasts.notify('info', label, {
      label: 'Review',
      run: () => {
        const extras = note.orderCode ? { queryParams: { q: note.orderCode } } : {};
        void this.router.navigate(['/approval-queue'], extras);
      },
    });
    this.playChime();
  }

  /**
   * Surfaces a clickable "QuikShip shipment failed" toast and a chime, so the admin can move the
   * order to Ishika Enterprise before it sits handed over with no tracking id. The action opens the
   * Shipping failures page. An error toast lingers a little longer than an info one.
   */
  private surfaceShipmentFailureNudge(note: AdminNotification): void {
    const label = note.orderCode
      ? `QuikShip failed for ${note.orderCode}`
      : 'A QuikShip shipment failed';
    this.toasts.notify('error', label, {
      label: 'Fix now',
      run: () => void this.router.navigate(['/shipping-failures']),
    }, 12000);
    this.playChime();
  }

  /** Plays a brief, unobtrusive two-tone chime via the Web Audio API (best-effort). */
  private playChime(): void {
    try {
      const Ctx =
        (window as unknown as { AudioContext?: typeof AudioContext; webkitAudioContext?: typeof AudioContext })
          .AudioContext ??
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!Ctx) {
        return;
      }
      const ctx = new Ctx();
      const now = ctx.currentTime;
      [880, 1174].forEach((freq, i) => {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.value = freq;
        const start = now + i * 0.16;
        gain.gain.setValueAtTime(0.0001, start);
        gain.gain.exponentialRampToValueAtTime(0.14, start + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.15);
        osc.connect(gain).connect(ctx.destination);
        osc.start(start);
        osc.stop(start + 0.16);
      });
      setTimeout(() => ctx.close().catch(() => undefined), 600);
    } catch {
      /* audio blocked/unavailable — the toast is enough */
    }
  }

  /** Dismisses an announcement banner for this user (remembered locally). */
  dismissAnnouncement(id: number): void {
    const next = new Set(this.dismissed());
    next.add(id);
    this.dismissed.set(next);
    try {
      localStorage.setItem(AdminShellComponent.DISMISSED_KEY, JSON.stringify([...next]));
    } catch {
      /* storage unavailable — non-fatal */
    }
  }

  private loadDismissed(): Set<number> {
    try {
      const raw = localStorage.getItem(AdminShellComponent.DISMISSED_KEY);
      return raw ? new Set<number>(JSON.parse(raw) as number[]) : new Set<number>();
    } catch {
      return new Set<number>();
    }
  }

  /** Whether the off-canvas hamburger navigation drawer is open. */
  protected readonly menuOpen = signal(false);
  /** Whether the top-bar user dropdown is open. */
  protected readonly userMenuOpen = signal(false);

  /** Nav groups currently expanded in the drawer (all collapsed by default). */
  private readonly openGroups = signal<Set<string>>(new Set());

  /** Whether a nav group is expanded. */
  isGroupOpen(label: string): boolean {
    return this.openGroups().has(label);
  }

  /** Expands/collapses a nav group (accordion-style, collapsed by default). */
  toggleGroup(label: string): void {
    const next = new Set(this.openGroups());
    if (next.has(label)) {
      next.delete(label);
    } else {
      next.add(label);
    }
    this.openGroups.set(next);
  }

  /**
   * Desktop sidebar group open-state (separate from the drawer's {@link openGroups}
   * so the persistent rail keeps its own expansion). Collapsed by default; the
   * group containing the active route is auto-expanded (see the constructor
   * effect) so the user always sees where they are without expanding everything.
   */
  private readonly sidebarOpenGroups = signal<Set<string>>(new Set());

  /** Whether a sidebar nav group is expanded. */
  isSidebarGroupOpen(label: string): boolean {
    return this.sidebarOpenGroups().has(label);
  }

  /** Expands/collapses a sidebar nav group (accordion; collapsed by default). */
  toggleSidebarGroup(label: string): void {
    const next = new Set(this.sidebarOpenGroups());
    if (next.has(label)) {
      next.delete(label);
    } else {
      next.add(label);
    }
    this.sidebarOpenGroups.set(next);
  }

  /** The group label whose child matches the given URL, or null for a standalone/link. */
  private groupLabelForUrl(url: string): string | null {
    const full = `/${url.replace(/^\//, '')}`;
    for (const entry of this.allNav) {
      if (entry.kind !== 'group') {
        continue;
      }
      if (
        entry.children.some(
          (c) => isNavLink(c) && (full === c.path || full.startsWith(`${c.path}/`)),
        )
      ) {
        return entry.label;
      }
    }
    return null;
  }

  /**
   * Full navigation model for the hamburger drawer and desktop sidebar. The
   * static data lives in {@link ALL_NAV} (`./nav.config`).
   */
  private readonly allNav: NavEntry[] = ALL_NAV;

  /**
   * Exactly-four most-used destinations per role for the bottom tab bar (Req 2).
   * The static data lives in {@link BOTTOM_TABS_BY_ROLE} (`./nav.config`).
   */
  private readonly bottomTabsByRole: Record<Role, BottomTab[]> = BOTTOM_TABS_BY_ROLE;

  /**
   * Whether to show the global quick-search (orders/products/customers). Hidden
   * for the PAYMENT_VERIFIER role, which is restricted to the payments screen +
   * view-only orders, and for the POS_RECEPTIONIST, who works only the counter screen
   * — the cross-entity search (and its backend endpoint) is out of scope for them.
   */
  protected readonly showGlobalSearch = computed<boolean>(() => {
    const role = this.auth.session()?.role ?? null;
    return role !== Role.PAYMENT_VERIFIER && role !== Role.POS_RECEPTIONIST;
  });

  /** The four bottom-bar destinations for the signed-in user's role (Req 2.1). */
  protected readonly bottomTabs = computed<BottomTab[]>(() => {
    const role = this.auth.session()?.role ?? null;
    return role ? (this.bottomTabsByRole[role] ?? []) : [];
  });

  /**
   * Navigation entries visible to the current user for the hamburger drawer.
   * Group children are filtered by role first; a group with no visible children
   * is dropped entirely, while a standalone admin-only link is hidden for
   * non-admins.
   */
  protected readonly navEntries = computed<NavEntry[]>(() => {
    const role = this.auth.session()?.role ?? null;
    const isAdmin = role === Role.ADMIN;
    const canSee = (link: NavLink) => {
      // An explicit role allow-list (e.g. New Order for SALESPERSON + ADMIN)
      // takes precedence so non-admin roles can see specific entries.
      if (link.roles) {
        return role !== null && link.roles.includes(role);
      }
      return !link.adminOnly || isAdmin;
    };
    /**
     * Keeps the links this role may see. A section heading is kept only when at least one link
     * under it (up to the next heading) is visible, and when fewer than two headings survive they
     * are all dropped, because a lone heading above the whole list tells the user nothing.
     */
    const visibleChildren = (children: NavChild[]): NavChild[] => {
      const kept: NavChild[] = [];
      let pendingHeading: NavHeading | null = null;
      for (const child of children) {
        if (!isNavLink(child)) {
          pendingHeading = child;
          continue;
        }
        if (!canSee(child)) {
          continue;
        }
        if (pendingHeading) {
          kept.push(pendingHeading);
          pendingHeading = null;
        }
        kept.push(child);
      }
      const headingCount = kept.filter((c) => !isNavLink(c)).length;
      return headingCount < 2 ? kept.filter(isNavLink) : kept;
    };
    const result: NavEntry[] = [];
    for (const entry of this.allNav) {
      if (entry.kind === 'link') {
        if (canSee(entry)) {
          result.push(entry);
        }
        continue;
      }
      const children = visibleChildren(entry.children);
      if (children.some(isNavLink)) {
        result.push({ ...entry, children });
      }
    }
    return result;
  });

  /** Current router URL (without query string), tracked for active-tab state. */
  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map(() => this.router.url),
      startWith(this.router.url),
    ),
    { initialValue: this.router.url },
  );

  /** The current page title, derived from the active route for the top bar. */
  protected readonly pageTitle = computed(() => this.titleForUrl(this.currentUrl()));

  /**
   * The path of the bottom tab that best matches the current URL. The longest
   * matching prefix wins so that, for a SALESPERSON, visiting /orders/new
   * highlights "New Order" rather than the broader "Orders" tab (Req 2.6).
   */
  protected readonly activeTabPath = computed<string | null>(() => {
    const url = this.currentUrl().split('?')[0];
    let best: string | null = null;
    for (const tab of this.bottomTabs()) {
      if (url === tab.path || url.startsWith(`${tab.path}/`)) {
        if (best === null || tab.path.length > best.length) {
          best = tab.path;
        }
      }
    }
    return best;
  });

  /** Live connection state label for the top-bar SSE indicator. */
  protected readonly liveLabel = computed(() => {
    switch (this.events.status()) {
      case 'open':
        return 'Live';
      case 'connecting':
        return 'Connecting';
      default:
        return 'Offline';
    }
  });

  /** Flattens groups + standalone entries into a single list of links. */
  private allLinks(): NavLink[] {
    const links: NavLink[] = [];
    for (const entry of this.allNav) {
      if (entry.kind === 'link') {
        links.push(entry);
      } else {
        links.push(...entry.children.filter(isNavLink));
      }
    }
    return links;
  }

  private titleForUrl(url: string): string {
    const path = `/${url.split('?')[0].replace(/^\//, '')}`;
    // Exact link first; otherwise the longest link that is a parent of this route, so a page that
    // is not in the menu itself (e.g. /orders/12/edit, /leads/follow-ups) is titled after its
    // section ("Orders") instead of falling through to "Dashboard".
    const links = this.allLinks();
    const exact = links.find((i) => i.path === path);
    if (exact) {
      return exact.label;
    }
    let parent: { path: string; label: string } | undefined;
    for (const link of links) {
      if (path.startsWith(`${link.path}/`) && (!parent || link.path.length > parent.path.length)) {
        parent = link;
      }
    }
    return parent?.label ?? 'Dashboard';
  }

  /**
   * The nav GROUP label that owns the current route (e.g. "Accounting",
   * "Analytics & Reports"), shown as a small eyebrow above the page title so
   * users don't lose their place in the deeper areas. Empty for standalone
   * links / unmatched routes.
   */
  protected readonly pageContext = computed<string | null>(() => {
    const path = this.currentUrl().split('?')[0];
    for (const entry of this.allNav) {
      if (entry.kind !== 'group') {
        continue;
      }
      if (
        entry.children.some((c) => isNavLink(c) && (path === c.path || path.startsWith(`${c.path}/`)))
      ) {
        return entry.label;
      }
    }
    return null;
  });

  toggleMenu(): void {
    this.menuOpen.update((open) => !open);
  }

  closeMenu(): void {
    this.menuOpen.set(false);
    // Reset groups so the drawer always opens with everything collapsed.
    this.openGroups.set(new Set());
  }

  toggleUserMenu(): void {
    this.userMenuOpen.update((open) => !open);
  }

  closeUserMenu(): void {
    this.userMenuOpen.set(false);
  }

  /**
   * Builds the guided tour for the current user: the generic shell steps plus a
   * role-specific closing step explaining that role's daily job. The id is
   * namespaced per role so each role auto-sees its tailored tour exactly once.
   */
  private roleTour(): { id: string; steps: TourStep[] } {
    const role = this.auth.session()?.role ?? null;
    const roleStep = role ? ROLE_TOUR_STEP[role] : undefined;
    if (!roleStep) {
      return { id: MAIN_TOUR_ID, steps: MAIN_TOUR_STEPS };
    }
    // Replace the generic closing "bottom tabs" step with the role-specific one.
    const steps = [...MAIN_TOUR_STEPS.slice(0, -1), roleStep];
    return { id: `${MAIN_TOUR_ID}-${role}`, steps };
  }

  /** Whether the desktop sidebar is collapsed to an icon-only rail (~60px). */
  protected readonly sidebarCollapsed = signal(
    typeof localStorage !== 'undefined' && localStorage.getItem('shifa:sidebar-collapsed') === '1',
  );

  /** Toggle the sidebar between full-width and collapsed icon-only rail. */
  toggleSidebarCollapsed(): void {
    this.sidebarCollapsed.update((v) => !v);
    try {
      localStorage.setItem('shifa:sidebar-collapsed', this.sidebarCollapsed() ? '1' : '0');
    } catch {
      /* ignore storage errors (private mode) */
    }
  }

  /** Replays the guided tour on demand from the account menu. */
  replayTour(): void {
    const { id, steps } = this.roleTour();
    this.tour.start(id, steps);
  }

  /**
   * Escape closes the top-bar account menu for keyboard users. The hamburger
   * navigation drawer and the install-app modal are {@code adminDialog}s: they
   * close themselves through {@code (dialogClose)} (which also stops the event
   * from reaching this document-level listener), so they are deliberately not
   * handled here.
   */
  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.userMenuOpen()) {
      this.closeUserMenu();
    }
  }

  /**
   * Global quick-search shortcut (enhancement): Ctrl+K (or Cmd+K on Mac) jumps
   * straight to the search bar from anywhere in the app, mirroring the common
   * "command palette" convention. Prevents the browser's own Ctrl+K (address
   * bar search in some browsers) so it reliably focuses our search instead.
   */
  @HostListener('document:keydown', ['$event'])
  onGlobalKeydown(event: KeyboardEvent): void {
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
      event.preventDefault();
      this.globalSearch()?.focusSearch();
    }
  }

  /** Extracts the animation state key so the router outlet can transition. */
  routeState(outlet: RouterOutlet): string {
    return outlet?.activatedRouteData?.['animation'] ?? this.router.url;
  }

  ngOnDestroy(): void {
    this.events.disconnect();
    this.badges.stop();
  }

  async signOut(): Promise<void> {
    const confirmed = await this.confirm.confirm({
      title: 'Sign out',
      message: 'Sign out of the Shifa admin? You will need to log in again to continue.',
      confirmLabel: 'Sign out',
      icon: 'ti-logout',
    });
    if (!confirmed) {
      return;
    }
    this.events.disconnect();
    this.badges.stop();
    this.auth.logout();
    void this.router.navigateByUrl('/login');
  }
}
