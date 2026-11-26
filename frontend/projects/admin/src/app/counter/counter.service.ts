import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from 'core';
import {
  CollectBalanceRequest,
  CounterOrderDetail,
  CounterQueue,
  CounterToday,
} from './counter.model';

/**
 * Data access for the POS counter ({@code /api/counter}). This is the only order API the POS
 * receptionist can reach, and it only ever returns POS orders.
 */
@Injectable({ providedIn: 'root' })
export class CounterService {
  private readonly api = inject(ApiClient);

  /** POS orders with a balance to collect, plus fully paid ones waiting on the payment check. */
  queue(): Observable<CounterQueue> {
    return this.api.get<CounterQueue>('/api/counter/queue');
  }

  /** One POS order with its items and payments. */
  order(id: number): Observable<CounterOrderDetail> {
    return this.api.get<CounterOrderDetail>(`/api/counter/orders/${id}`);
  }

  /** Collects part or all of the balance. The sale completes when the total is matched. */
  collect(id: number, request: CollectBalanceRequest): Observable<CounterOrderDetail> {
    return this.api.post<CounterOrderDetail>(`/api/counter/orders/${id}/collect`, request);
  }

  /** What was collected today: your own collections, or everyone's for an admin. */
  today(): Observable<CounterToday> {
    return this.api.get<CounterToday>('/api/counter/today');
  }

  /**
   * Uploads one payment screenshot (multipart field {@code file}) and returns its storage key.
   * The body is a {@link FormData}, so the browser sets the multipart boundary itself.
   */
  uploadScreenshot(file: File): Observable<{ key: string }> {
    const form = new FormData();
    form.append('file', file);
    return this.api.post<{ key: string }>('/api/counter/payment-screenshots', form);
  }
}
