import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ApiError, AuthService, Role } from 'core';
import {
  AdminUser,
  CreateUserRequest,
  ID_PROOF_TYPES,
  IdProofType,
  PasswordResetResponse,
  STAFF_ROLES,
  StaffRole,
  UpdateUserRequest,
  UsersService,
} from './users.service';
import { IstDatePipe } from '../shared/ist-date.pipe';
import { PageHeaderComponent } from '../shared/page-header.component';
import { PaginationComponent } from '../shared/pagination.component';
import { readPageSize, writePageSize } from '../shared/page-size.util';
import { StatePanelComponent } from '../shared/state-panel.component';
import { DialogDirective } from '../shared/dialog.directive';
import { DensityToggleComponent } from '../shared/density-toggle.component';
import { RowActionsMenuComponent, RowAction } from '../shared/row-actions-menu.component';
import { ConfirmService } from '../shared/confirm.service';
import { ToastService } from '../shared/toast.service';
import { verificationBadgeClass } from '../shared/status-badge.component';
import { roleLabel } from '../shared/role-label';

/**
 * Admin-only staff user management (Req 5.4).
 *
 * <p>A Tabler-styled, responsive table of staff accounts (username, full name,
 * role badge, active/inactive badge, created) with create/edit modals, a
 * reset-password modal, and activate/deactivate actions. Only staff roles are
 * offered when creating/editing (never CUSTOMER). Server guardrails (duplicate
 * username 409, "cannot deactivate your own account" 400) are surfaced inline on
 * the form or as a toast. Route + nav are ADMIN-guarded.
 */
@Component({
  selector: 'admin-users',
  imports: [
    ReactiveFormsModule,
    PageHeaderComponent,
    PaginationComponent,
    StatePanelComponent,
    DensityToggleComponent,
    RowActionsMenuComponent,
    DialogDirective,
    IstDatePipe,
  ],
  templateUrl: './users.component.html',
  styleUrl: './users.component.css',
})
export class UsersComponent implements OnInit {
  private readonly service = inject(UsersService);
  private readonly fb = inject(FormBuilder);
  private readonly confirmService = inject(ConfirmService);
  private readonly toasts = inject(ToastService);
  private readonly auth = inject(AuthService);

  protected readonly staffRoles = STAFF_ROLES;
  protected readonly idProofTypes = ID_PROOF_TYPES;

  /**
   * Active tab in the edit drawer so the (longer) edit form is split into
   * "Account" and "Profile" tabs instead of one long scroll — mirroring the
   * step navigation on the New Order screen. Create mode uses "account" only.
   */
  protected readonly formTab = signal<'account' | 'profile'>('account');

  protected readonly users = signal<AdminUser[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly actioningId = signal<number | null>(null);

  // --- Client-side paging -------------------------------------------------
  protected readonly page = signal(0);
  protected readonly size = signal(readPageSize('users', 10));
  protected readonly totalElements = computed(() => this.users().length);
  protected readonly totalPages = computed(() =>
    Math.max(1, Math.ceil(this.totalElements() / this.size())),
  );
  protected readonly pageItems = computed<AdminUser[]>(() => {
    const s = this.page() * this.size();
    return this.users().slice(s, s + this.size());
  });

  /** The user being edited (form open); null when creating or closed. */
  protected readonly editing = signal<AdminUser | null>(null);
  protected readonly creating = signal(false);
  protected readonly formOpen = computed(() => this.creating() || this.editing() !== null);
  protected readonly formError = signal<string | null>(null);

  /**
   * The just-issued temporary credential, kept on screen until the admin closes
   * the dialog. It is held in memory only and cleared on close; the server never
   * returns it again.
   */
  protected readonly resetResult = signal<PasswordResetResponse | null>(null);
  protected readonly credentialCopied = signal(false);

  /** The signed-in admin's username, used to prevent self-deactivation in the UI. */
  protected readonly currentUsername = computed(() => this.auth.session()?.username ?? null);

  protected readonly form = this.fb.nonNullable.group({
    username: ['', [Validators.required, Validators.maxLength(60)]],
    password: ['', [Validators.required, Validators.minLength(6), Validators.maxLength(100)]],
    fullName: ['', [Validators.required, Validators.maxLength(120)]],
    role: [Role.SALESPERSON as StaffRole, [Validators.required]],
    active: [true],
    // Contact + onboarding profile — editable when updating an existing user.
    email: ['', [Validators.email, Validators.maxLength(150)]],
    mobile: ['', [Validators.pattern(/^$|^[0-9]{10}$/)]],
    dateOfBirth: [''],
    address: ['', [Validators.maxLength(500)]],
    joinedOn: [''],
    idProofType: ['' as IdProofType | '', []],
    idProofNumber: ['', [Validators.maxLength(60)]],
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    this.service.list().subscribe({
      next: (items) => {
        this.users.set(items);
        this.page.set(0);
        this.loading.set(false);
      },
      error: () => {
        this.loadError.set('Could not load users. Please try again.');
        this.loading.set(false);
      },
    });
  }

  // --- Paging handlers ----------------------------------------------------
  goToPage(p: number): void {
    this.page.set(p);
  }

  setSize(s: number): void {
    this.size.set(s);
    writePageSize('users', s);
    this.page.set(0);
  }

  /** Human role label (shared, single source). */
  readonly roleLabel = roleLabel;

  /** A Tabler badge tone for each role so they read at a glance. */
  roleBadgeClass(role: Role | string): string {
    switch (role) {
      case Role.ADMIN:
        return 'bg-green-lt';
      case Role.ACCOUNTANT:
        return 'bg-azure-lt';
      case Role.SALESPERSON:
        return 'bg-purple-lt';
      case Role.TEAM_LEAD:
        return 'bg-lime-lt';
      case Role.CRM_LEAD:
        return 'bg-indigo-lt';
      case Role.PACKING_USER:
        return 'bg-orange-lt';
      case Role.PAYMENT_VERIFIER:
        return 'bg-teal-lt';
      case Role.POS_RECEPTIONIST:
        return 'bg-pink-lt';
      case Role.CA:
        return 'bg-cyan-lt';
      default:
        return 'bg-secondary-lt';
    }
  }

  /** True when the row represents the currently signed-in admin. */
  isSelf(user: AdminUser): boolean {
    return this.currentUsername() === user.username;
  }

  /** Human label for a verification status pill (read-only on this page). */
  verificationLabel(status: string | null | undefined): string {
    switch (status) {
      case 'VERIFIED':
        return 'Verified';
      case 'REJECTED':
        return 'Rejected';
      case 'PENDING':
        return 'Pending';
      default:
        return '—';
    }
  }

  /** Canonical badge tone for a verification status (shared, brand palette). */
  readonly verificationBadgeClass = verificationBadgeClass;

  /** Up-to-two-letter initials for the mobile card avatar. */
  userInitials(name: string): string {
    const parts = (name || '').trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) {
      return '?';
    }
    if (parts.length === 1) {
      return parts[0].slice(0, 2).toUpperCase();
    }
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }

  createdLabel(iso: string): string {
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) {
      return iso;
    }
    return d.toLocaleDateString('en-IN', {
      day: '2-digit',
      month: 'short',
      year: 'numeric',
      // Business dates are IST whatever the device's time zone (see passwordResetLabel below).
      timeZone: 'Asia/Kolkata',
    });
  }

  /**
   * "Password reset" cell text: when and how many times an admin reset this
   * user's password, e.g. "02 Oct 2026, 14:30 · 3×". Returns "Never" when the
   * password has not been reset.
   */
  passwordResetLabel(user: AdminUser): string {
    if (!user.passwordResetAt || user.passwordResetCount <= 0) {
      return 'Never';
    }
    const d = new Date(user.passwordResetAt);
    const when = Number.isNaN(d.getTime())
      ? user.passwordResetAt
      : d.toLocaleString('en-IN', {
          day: '2-digit',
          month: 'short',
          year: 'numeric',
          hour: '2-digit',
          minute: '2-digit',
          hour12: false,
          timeZone: 'Asia/Kolkata',
        });
    return `${when} · ${user.passwordResetCount}×`;
  }

  /** Per-row kebab actions mirroring the original Edit / Reset / (de)activate buttons. */
  rowActions(user: AdminUser): RowAction[] {
    const actions: RowAction[] = [
      { key: 'edit', label: 'Edit', icon: 'ti-edit' },
      { key: 'reset', label: 'Reset password', icon: 'ti-key' },
    ];
    // Two-factor (TOTP): turn the requirement on/off, and — once enrolled — a
    // reset for lost-device recovery (clears the secret so they re-enroll).
    actions.push({
      key: 'mfa-toggle',
      label: user.mfaEnabled ? 'Disable two-factor' : 'Enable two-factor',
      icon: user.mfaEnabled ? 'ti-shield-off' : 'ti-shield-lock',
      variant: user.mfaEnabled ? 'danger' : 'success',
      disabled: this.actioningId() !== null,
    });
    if (user.mfaEnrolled) {
      actions.push({
        key: 'mfa-reset',
        label: 'Reset two-factor',
        icon: 'ti-shield-x',
        disabled: this.actioningId() !== null,
      });
    }
    const blockDeactivate = user.active && this.isSelf(user);
    actions.push({
      key: 'toggle',
      label: user.active ? 'Deactivate' : 'Unlock account',
      icon: user.active ? 'ti-user-off' : 'ti-lock-open',
      variant: user.active ? 'danger' : 'success',
      disabled: this.actioningId() !== null || blockDeactivate,
    });
    return actions;
  }

  /** Dispatches a kebab action for the given user row. */
  onRowAction(key: string, user: AdminUser): void {
    if (key === 'edit') {
      this.openEdit(user);
    } else if (key === 'reset') {
      this.resetPassword(user);
    } else if (key === 'toggle') {
      this.toggleActive(user);
    } else if (key === 'mfa-toggle') {
      this.toggleMfa(user);
    } else if (key === 'mfa-reset') {
      this.resetMfa(user);
    }
  }

  // --- Two-factor (TOTP) --------------------------------------------------

  /**
   * Human label for the MFA status cell: on + enrolled, on but awaiting the
   * user's first enrollment, or off.
   */
  mfaStatusLabel(user: AdminUser): string {
    if (!user.mfaEnabled) {
      return 'Off';
    }
    return user.mfaEnrolled ? 'On' : 'On · setup pending';
  }

  /** Badge tone for the MFA status cell. */
  mfaBadgeClass(user: AdminUser): string {
    if (!user.mfaEnabled) {
      return 'bg-secondary-lt';
    }
    return user.mfaEnrolled ? 'bg-green-lt' : 'bg-yellow-lt';
  }

  /** Turns two-factor on or off for the user. */
  async toggleMfa(user: AdminUser): Promise<void> {
    if (this.actioningId() !== null) {
      return;
    }
    const enabling = !user.mfaEnabled;
    const confirmed = await this.confirmService.confirm({
      title: enabling ? 'Enable two-factor' : 'Disable two-factor',
      message: enabling
        ? `Require ${user.username} to use an authenticator app (TOTP)? They'll be guided ` +
          `through setup the next time they sign in.`
        : `Turn off two-factor for ${user.username}? They'll sign in with just their password. ` +
          `Any existing authenticator setup is kept and resumes if you re-enable it.`,
      confirmLabel: enabling ? 'Enable' : 'Disable',
      danger: !enabling,
      icon: enabling ? 'ti-shield-lock' : 'ti-shield-off',
    });
    if (!confirmed) {
      return;
    }
    this.actioningId.set(user.id);
    this.service.setMfaEnabled(user.id, enabling).subscribe({
      next: (updated) => {
        this.actioningId.set(null);
        this.users.update((items) => items.map((u) => (u.id === updated.id ? updated : u)));
        this.toasts.success(
          enabling
            ? `Two-factor enabled for ${user.username}.`
            : `Two-factor disabled for ${user.username}.`,
        );
      },
      error: (err: HttpErrorResponse) => {
        this.actioningId.set(null);
        this.toasts.error(this.describeError(err));
      },
    });
  }

  /** Clears the user's enrollment so they re-enroll (lost-device recovery). */
  async resetMfa(user: AdminUser): Promise<void> {
    if (this.actioningId() !== null) {
      return;
    }
    const confirmed = await this.confirmService.confirm({
      title: 'Reset two-factor',
      message:
        `Reset ${user.username}'s authenticator setup? Their current authenticator stops ` +
        `working, and they'll scan a new QR code at their next sign-in. Use this when a user ` +
        `loses their device.`,
      confirmLabel: 'Reset two-factor',
      danger: true,
      icon: 'ti-shield-x',
    });
    if (!confirmed) {
      return;
    }
    this.actioningId.set(user.id);
    this.service.resetMfa(user.id).subscribe({
      next: (updated) => {
        this.actioningId.set(null);
        this.users.update((items) => items.map((u) => (u.id === updated.id ? updated : u)));
        this.toasts.success(`Two-factor reset for ${user.username}. They'll re-enroll at next sign-in.`);
      },
      error: (err: HttpErrorResponse) => {
        this.actioningId.set(null);
        this.toasts.error(this.describeError(err));
      },
    });
  }

  // --- Create / edit form -------------------------------------------------

  openCreate(): void {
    this.formError.set(null);
    this.formTab.set('account');
    this.editing.set(null);
    this.form.reset({
      username: '',
      password: '',
      fullName: '',
      role: Role.SALESPERSON as StaffRole,
      active: true,
      email: '',
      mobile: '',
      dateOfBirth: '',
      address: '',
      joinedOn: '',
      idProofType: '',
      idProofNumber: '',
    });
    this.form.controls.username.enable();
    this.form.controls.password.enable();
    this.creating.set(true);
  }

  openEdit(user: AdminUser): void {
    this.formError.set(null);
    this.formTab.set('account');
    this.creating.set(false);
    // On edit, username is immutable and password is not changed here (use reset).
    const role = this.staffRoles.includes(user.role as StaffRole)
      ? (user.role as StaffRole)
      : (Role.SALESPERSON as StaffRole);
    this.form.reset({
      username: user.username,
      password: '',
      fullName: user.fullName,
      role,
      active: user.active,
      email: user.email ?? '',
      mobile: user.mobile ?? '',
      dateOfBirth: user.dateOfBirth ?? '',
      address: user.address ?? '',
      joinedOn: user.joinedOn ?? '',
      idProofType: user.idProofType ?? '',
      idProofNumber: user.idProofNumber ?? '',
    });
    this.form.controls.username.disable();
    this.form.controls.password.disable();
    this.editing.set(user);
  }

  closeForm(): void {
    this.creating.set(false);
    this.editing.set(null);
    this.formError.set(null);
  }

  save(): void {
    if (this.saving()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      // Surface the tab that holds the first invalid control so edit-mode errors
      // aren't hidden on the other tab.
      if (this.editing()) {
        const accountInvalid = ['fullName', 'role'].some((n) => !!this.form.get(n)?.invalid);
        this.formTab.set(accountInvalid ? 'account' : 'profile');
      }
      return;
    }
    const raw = this.form.getRawValue();
    this.saving.set(true);
    this.formError.set(null);

    const editing = this.editing();
    if (editing) {
      const request: UpdateUserRequest = {
        fullName: raw.fullName.trim(),
        role: raw.role,
        active: raw.active,
        email: raw.email.trim() || null,
        mobile: raw.mobile.trim() || null,
        dateOfBirth: raw.dateOfBirth || null,
        address: raw.address.trim() || null,
        joinedOn: raw.joinedOn || null,
        idProofType: raw.idProofType || null,
        idProofNumber: raw.idProofNumber.trim() || null,
      };
      this.service.update(editing.id, request).subscribe({
        next: (updated) => {
          this.saving.set(false);
          this.users.update((items) => items.map((u) => (u.id === updated.id ? updated : u)));
          this.toasts.success('User updated.');
          this.closeForm();
        },
        error: (err: HttpErrorResponse) => {
          this.saving.set(false);
          this.formError.set(this.describeError(err));
        },
      });
    } else {
      const request: CreateUserRequest = {
        username: raw.username.trim(),
        password: raw.password,
        fullName: raw.fullName.trim(),
        role: raw.role,
        active: raw.active,
      };
      this.service.create(request).subscribe({
        next: () => {
          this.saving.set(false);
          this.toasts.success('User created.');
          this.closeForm();
          this.load();
        },
        error: (err: HttpErrorResponse) => {
          this.saving.set(false);
          this.formError.set(this.describeError(err));
        },
      });
    }
  }

  // --- Reset password -----------------------------------------------------

  /** Issues a random credential and shows it only once to the administrator. */
  async resetPassword(user: AdminUser): Promise<void> {
    if (this.actioningId() !== null) {
      return;
    }
    const confirmed = await this.confirmService.confirm({
      title: 'Reset password',
      message:
        `Reset the password for "${user.username}"? Their current password stops working immediately. ` +
        `A random temporary password will be shown to you once and expires automatically; the user must change it on sign-in. ` +
        `If your profile has an email address and mail is set up, it is also emailed to you.`,
      confirmLabel: 'Reset password',
      icon: 'ti-key',
    });
    if (!confirmed) {
      return;
    }
    this.actioningId.set(user.id);
    this.service.resetPassword(user.id).subscribe({
      next: (result) => {
        this.actioningId.set(null);
        this.users.update((items) => items.map((u) => (u.id === result.user.id ? result.user : u)));
        this.credentialCopied.set(false);
        this.resetResult.set(result);
      },
      error: (err: HttpErrorResponse) => {
        this.actioningId.set(null);
        this.toasts.error(this.describeError(err));
      },
    });
  }

  /** Closes the credential dialog and drops the credential from memory. */
  closeResetResult(): void {
    this.resetResult.set(null);
    this.credentialCopied.set(false);
  }

  /** Copies the temporary credential to the clipboard. */
  async copyCredential(): Promise<void> {
    const result = this.resetResult();
    if (!result) {
      return;
    }
    try {
      await navigator.clipboard.writeText(result.temporaryCredential);
      this.credentialCopied.set(true);
    } catch {
      this.toasts.error('Could not copy automatically. Select the password and copy it manually.');
    }
  }

  // --- Activate / deactivate ---------------------------------------------

  async toggleActive(user: AdminUser): Promise<void> {
    if (this.actioningId() !== null) {
      return;
    }
    if (user.active) {
      const confirmed = await this.confirmService.confirm({
        title: 'Deactivate user',
        message: `Deactivate ${user.username}? They won't be able to sign in.`,
        confirmLabel: 'Deactivate',
        danger: true,
        icon: 'ti-user-off',
      });
      if (!confirmed) {
        return;
      }
    }
    this.actioningId.set(user.id);
    const op$ = user.active ? this.service.deactivate(user.id) : this.service.activate(user.id);
    op$.subscribe({
      next: () => {
        this.actioningId.set(null);
        this.toasts.success(
          user.active ? `${user.username} deactivated.` : `${user.username} activated.`,
        );
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.actioningId.set(null);
        this.toasts.error(this.describeError(err));
      },
    });
  }

  // --- Helpers ------------------------------------------------------------

  private describeError(err: HttpErrorResponse): string {
    const body = err.error as ApiError | undefined;
    if (err.status === 409) {
      return body?.message || 'That username is already taken.';
    }
    if (body?.details?.length) {
      return body.details.join(' ');
    }
    return body?.message || 'Something went wrong. Please try again.';
  }
}
