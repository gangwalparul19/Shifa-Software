/**
 * The admin "Shipping failures" page: QuikShip courier orders whose shipment could not be booked,
 * mirroring the backend {@code ShippingFailuresResponse}.
 */

/** Where a failed order is: still in the warehouse, or already handed over with no tracking id. */
export type FailureStage = 'IN_PACKING' | 'HANDED_OVER';

/** One failed order. */
export interface ShippingFailureRow {
  orderId: number;
  orderCode: string;
  createdAt: string;
  /** When it was first flagged (an upper bound for failures from before the date was recorded). */
  failedAt: string | null;
  customerName: string;
  customerMobile: string;
  city: string | null;
  state: string | null;
  postalCode: string | null;
  totalAmount: number | string;
  /** What is still to collect on delivery. */
  codAmount: number | string | null;
  orderStatus: string;
  stage: FailureStage;
  source: string | null;
  salespersonName: string | null;
  /** Why QuikShip could not book it. */
  failureReason: string | null;
}

/** The paged envelope the API uses for lists. */
export interface ShippingFailurePage {
  content: ShippingFailureRow[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ShippingFailures {
  period: string;
  periodLabel: string;
  from: string | null;
  to: string | null;
  /** Every open failure, whenever it happened (an old one cannot hide behind a short period). */
  totalOpen: number;
  failures: ShippingFailurePage;
}

/** Result of the bulk move: every id is either moved or skipped with a reason. */
export interface MoveResult {
  succeeded: number[];
  skipped: { id: number; reason: string }[];
}
