import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withNavigationErrorHandler } from '@angular/router';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { provideServiceWorker } from '@angular/service-worker';
import { provideCore } from 'core';

import { routes } from './app.routes';
import { reloadOnStaleChunk } from './shared/chunk-reload.util';
import { environment } from '../environments/environment';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withNavigationErrorHandler(reloadOnStaleChunk)),
    // Loads the animation engine after first paint instead of inside the initial bundle.
    provideAnimationsAsync(),
    provideCore(environment.apiBaseUrl),
    // Installable PWA + offline app-shell (FEATURE-ROADMAP §8.1). Registered only
    // in production builds (the dev server has no compiled service worker), after
    // the app stabilises so it never delays first paint.
    provideServiceWorker('ngsw-worker.js', {
      enabled: environment.production,
      registrationStrategy: 'registerWhenStable:30000',
    }),
  ],
};
