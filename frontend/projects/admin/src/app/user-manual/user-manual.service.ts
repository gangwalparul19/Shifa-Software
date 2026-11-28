import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from 'core';

/**
 * Fetches the user manual HTML from the API ({@code GET /api/manuals/...}).
 *
 * <p>The manuals are not static files: the server returns the manual written for the caller's own role
 * and refuses another role's (an ADMIN may preview any role's). The request goes through {@link HttpClient}
 * so the auth interceptor attaches the bearer token.
 */
@Injectable({ providedIn: 'root' })
export class UserManualService {
  private readonly http = inject(HttpClient);
  private readonly api = inject(ApiClient);

  /** The manual for the signed-in user's own role. */
  mine(): Observable<string> {
    return this.http.get(this.api.url('/api/manuals/me'), { responseType: 'text' });
  }

  /** The manual for a role key such as {@code packing-user}. Admin: any role. Others: only their own. */
  forRole(roleKey: string): Observable<string> {
    return this.http.get(this.api.url(`/api/manuals/${encodeURIComponent(roleKey)}`), { responseType: 'text' });
  }

  /**
   * Where to download the PDF copy of a manual ({@code null} = the signed-in user's own role). The answer holds a
   * short-lived signed link to the file in S3, so ask again when the user clicks rather than keeping it.
   */
  pdf(roleKey: string | null): Observable<ManualPdfLink> {
    const path = roleKey === null ? 'me' : encodeURIComponent(roleKey);
    return this.http.get<ManualPdfLink>(this.api.url(`/api/manuals/${path}/pdf`));
  }
}

/** The PDF copy of a manual. {@code url} is only present when {@code available}. */
export interface ManualPdfLink {
  available: boolean;
  fileName: string;
  sizeBytes: number | null;
  url: string | null;
  expiresAt: string | null;
}
