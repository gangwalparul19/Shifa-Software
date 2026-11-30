import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from 'core';
import { PeriodSelection, periodQuery } from '../shared/period-selection';
import { MoveResult, ShippingFailures } from './shipping-failures.model';

/** Data access for the admin Shipping failures page ({@code /api/admin/shipping-failures}, ADMIN). */
@Injectable({ providedIn: 'root' })
export class ShippingFailuresService {
  private readonly api = inject(ApiClient);

  /**
   * The failures that happened in the period, most recent first. The period is resolved on the
   * server in IST. "Overall" returns every open failure.
   */
  list(selection: PeriodSelection, page: number, size: number): Observable<ShippingFailures> {
    return this.api.get<ShippingFailures>('/api/admin/shipping-failures', {
      params: { ...periodQuery(selection), page: String(page), size: String(size) },
    });
  }

  /**
   * Moves the given failed orders to in-house (Ishika Enterprise) delivery. Partial success: each
   * order is either moved or skipped with a plain-language reason.
   */
  moveToInHouse(ids: number[]): Observable<MoveResult> {
    return this.api.post<MoveResult>('/api/admin/shipping-failures/move-to-in-house', { ids });
  }
}
