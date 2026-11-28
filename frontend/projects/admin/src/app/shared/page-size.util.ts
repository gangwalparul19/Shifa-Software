/**
 * Tiny helpers to persist a table's chosen page size in {@code localStorage},
 * keyed per table (e.g. "orders", "products", "receivables"). Falls back to the
 * provided default when storage is unavailable or empty.
 */
const PREFIX = 'shifa.admin.pageSize.';

/** The largest page size the pager offers; the server caps at this too. */
const MAX_PAGE_SIZE = 100;

/** Reads the saved page size for {@link table}, or {@link fallback}. */
export function readPageSize(table: string, fallback = 10): number {
  try {
    const raw = localStorage.getItem(PREFIX + table);
    const n = raw ? Number(raw) : NaN;
    // Only sizes the pager offers (and the server accepts) are used, so a hand-edited or old value
    // in localStorage cannot ask for 100000 rows, and a fractional or zero value falls back.
    return Number.isInteger(n) && n > 0 && n <= MAX_PAGE_SIZE ? n : fallback;
  } catch {
    return fallback;
  }
}

/** Persists the page size for {@link table}; ignores storage failures. */
export function writePageSize(table: string, size: number): void {
  try {
    localStorage.setItem(PREFIX + table, String(size));
  } catch {
    /* storage may be unavailable (private mode) — non-fatal */
  }
}
