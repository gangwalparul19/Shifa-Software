import { DestroyRef, Signal, inject, signal } from '@angular/core';

/**
 * A signal that is true while the browser window matches a CSS media query, for example
 * `matchesMedia('(min-width: 768px)')`. It follows the window as it is resized or rotated and stops
 * listening when the component that asked for it is destroyed.
 *
 * Call it in an injection context (a field initialiser or the constructor). It exists so a screen can
 * render ONE layout (cards on a phone, a table on a laptop) instead of building both and hiding one
 * with CSS, which doubles the work for long lists. Where the browser has no `matchMedia` it reports
 * `whenUnknown`.
 */
export function matchesMedia(query: string, whenUnknown = true): Signal<boolean> {
  const state = signal(whenUnknown);
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return state;
  }
  const list = window.matchMedia(query);
  state.set(list.matches);
  const onChange = (event: MediaQueryListEvent) => state.set(event.matches);
  list.addEventListener('change', onChange);
  inject(DestroyRef).onDestroy(() => list.removeEventListener('change', onChange));
  return state.asReadonly();
}
