/**
 * The name shown to staff for the business's own delivery team (the `IN_HOUSE` delivery method).
 *
 * The stored code stays `IN_HOUSE` (it is in the database, the API and the courier-company table);
 * only the label people read comes from here. When the business later has more than one own-delivery
 * partner, this is the one place to change, and a partner list can replace it without touching the
 * screens that already read {@link deliveryPartnerLabel}.
 */
export const IN_HOUSE_PARTNER_NAME = 'Ishika Enterprise';

/** The name of the courier-company row the backend matches for in-house deliveries (not a display label). */
export const IN_HOUSE_COURIER_KEY = 'In-House';

/** The label to show for a delivery method code (`QUIKSHIPX`, `IN_HOUSE`, `STORE_PICKUP`, ...). */
export function deliveryPartnerLabel(method: string | null | undefined): string {
  switch (method) {
    case 'IN_HOUSE':
      return IN_HOUSE_PARTNER_NAME;
    case 'STORE_PICKUP':
      return 'Store pickup';
    case 'QUIKSHIPX':
      return 'QuikShipX';
    default:
      return method ?? '';
  }
}

/**
 * Turns the stored courier-company name into what staff should read: the in-house row is stored as
 * `In-House` and shown as the partner name; any other courier keeps its own name.
 */
export function courierDisplayLabel(name: string | null | undefined): string {
  if (name && name.trim().toLowerCase() === IN_HOUSE_COURIER_KEY.toLowerCase()) {
    return IN_HOUSE_PARTNER_NAME;
  }
  return name ?? '';
}
