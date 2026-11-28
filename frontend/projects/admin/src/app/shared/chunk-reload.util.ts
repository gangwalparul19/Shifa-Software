import { NavigationError } from '@angular/router';

/**
 * After a release the file names of the app's lazy-loaded screens change. A tab that was opened
 * before the release still asks for the old names, the server no longer has them, and the click
 * on a menu item fails with "Failed to fetch dynamically imported module" and a screen that never
 * opens. Reloading fetches the new index and the new names, so the user lands where they meant to go.
 */
export function isChunkLoadError(error: unknown): boolean {
  const text = String((error as { message?: string } | null)?.message ?? error ?? '');
  return (
    /Failed to fetch dynamically imported module/i.test(text) ||
    /Importing a module script failed/i.test(text) ||
    /error loading dynamically imported module/i.test(text) ||
    /ChunkLoadError/i.test(text)
  );
}

const RELOAD_STAMP = 'shifa:chunk-reload-at';

/** Do not reload again within this time: a second failure means a real outage, not an old tab. */
const RELOAD_COOLDOWN_MS = 60_000;

/**
 * The router's navigation-error handler. A stale-chunk failure reloads the page once at the address
 * the user was heading to; any other navigation error is left to the router as before.
 */
export function reloadOnStaleChunk(error: NavigationError): void {
  if (!isChunkLoadError(error.error) || typeof window === 'undefined') {
    return;
  }
  try {
    const last = Number(window.sessionStorage.getItem(RELOAD_STAMP) ?? 0);
    if (Date.now() - last < RELOAD_COOLDOWN_MS) {
      return;
    }
    window.sessionStorage.setItem(RELOAD_STAMP, String(Date.now()));
  } catch {
    // Storage blocked (private mode): reload anyway, once, since we cannot remember it.
  }
  window.location.assign(error.url || '/');
}
