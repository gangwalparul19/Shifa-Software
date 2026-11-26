import { Money } from 'core';

/** Payment-check state of the order's earlier payment (mirrors the backend enum); null when nothing was paid at ring-up. */
export type CounterVerificationStatus = 'PENDING' | 'VERIFIED' | 'REJECTED' | null;

/**
 * One POS order in the counter list ({@code GET /api/counter/queue}, mirrors the backend
 * {@code CounterOrderRow}).
 */
export interface CounterOrderRow {
  id: number;
  orderCode: string;
  customerName: string;
  customerMobile: string;
  totalAmount: Money;
  amountReceived: Money;
  /** What the customer still has to pay; zero for an order only waiting on the payment check. */
  balanceDue: Money;
  paymentStatus: string;
  verificationStatus: CounterVerificationStatus;
  createdAt?: string | null;
  /** The salesperson who rang the sale up. */
  salespersonName?: string | null;
  itemsSummary: string;
  /** True when part of the balance has already been collected at the counter. */
  partlyCollected: boolean;
}

/** The counter list: orders with a balance, and fully paid ones waiting on the payment check. */
export interface CounterQueue {
  awaitingBalance: CounterOrderRow[];
  totalBalanceDue: Money;
  awaitingPaymentCheck: CounterOrderRow[];
}

/** One purchased line of a POS order. */
export interface CounterLine {
  productName: string;
  quantity: number;
  rate: Money;
  lineTotal: Money;
}

/** One payment on the order. Counter collections carry the collector's name. */
export interface CounterPayment {
  id: number;
  amountReceived: Money;
  paymentMethod?: string | null;
  bankAccountName?: string | null;
  bankAccountMasked?: string | null;
  utr?: string | null;
  capturedAt?: string | null;
  collectedByName?: string | null;
}

/** One POS order with everything needed to take a payment ({@code GET /api/counter/orders/{id}}). */
export interface CounterOrderDetail {
  id: number;
  orderCode: string;
  orderStatus: string;
  /** True once the sale is complete and the customer can take the goods. */
  completed: boolean;
  customerName: string;
  customerMobile: string;
  notes?: string | null;
  subtotal: Money;
  discountAmount: Money;
  totalAmount: Money;
  amountReceived: Money;
  balanceDue: Money;
  paymentStatus: string;
  verificationStatus: CounterVerificationStatus;
  createdAt?: string | null;
  salespersonName?: string | null;
  items: CounterLine[];
  payments: CounterPayment[];
}

/** One balance collected at the counter. */
export interface CounterCollection {
  orderId: number;
  orderCode: string;
  customerName: string;
  paymentId: number;
  amount: Money;
  paymentMethod?: string | null;
  accountName?: string | null;
  collectedByName?: string | null;
  collectedAt?: string | null;
}

/** The day-end tally ({@code GET /api/counter/today}). */
export interface CounterToday {
  date: string;
  /** {@code ME} for a receptionist, {@code ALL} for an admin. */
  scope: 'ME' | 'ALL';
  totalCollected: Money;
  collectionCount: number;
  byMethod: { method: string; amount: Money; count: number }[];
  collections: CounterCollection[];
}

/** Body of {@code POST /api/counter/orders/{id}/collect}. */
export interface CollectBalanceRequest {
  amount: number;
  paymentMethod: string;
  paymentAccountId?: number | null;
  paymentUtr?: string | null;
  paymentScreenshotKey: string;
  paymentScreenshotKeys?: string[];
}
