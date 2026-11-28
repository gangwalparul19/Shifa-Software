/**
 * A short, quiet two-tone "ding-dong" built with the Web Audio API (no audio file, no dependency).
 *
 * <p>Best effort only: browsers block audio until the page has had a user interaction, and some
 * devices have no Web Audio at all. In every such case this simply does nothing. It never throws.
 */

/** One context is reused: creating a new one per chime wastes resources and browsers cap how many may exist. */
let sharedContext: AudioContext | null = null;

/** A chime that could not start within this long (the browser kept the context suspended) is dropped, not played late. */
const MAX_START_DELAY_MS = 1500;

/** Beep pitches (Hz) and timing (seconds). */
const TONES_HZ = [880, 1175];
const TONE_LENGTH_S = 0.15;
const TONE_GAP_S = 0.18;
/** Peak loudness (0 to 1). Deliberately low: this plays at a shop counter all day. */
const PEAK_GAIN = 0.08;

type AudioContextCtor = typeof AudioContext;

function contextOrNull(): AudioContext | null {
  if (sharedContext && sharedContext.state !== 'closed') {
    return sharedContext;
  }
  const w = window as unknown as { AudioContext?: AudioContextCtor; webkitAudioContext?: AudioContextCtor };
  const Ctor = w.AudioContext ?? w.webkitAudioContext;
  if (!Ctor) {
    return null;
  }
  sharedContext = new Ctor();
  return sharedContext;
}

/** A function (not an inline comparison) so TypeScript does not narrow {@code ctx.state} between the two checks below. */
function isRunning(ctx: AudioContext): boolean {
  return ctx.state === 'running';
}

function schedule(ctx: AudioContext): void {
  const now = ctx.currentTime;
  TONES_HZ.forEach((freq, i) => {
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    const start = now + i * TONE_GAP_S;
    const end = start + TONE_LENGTH_S;
    osc.type = 'sine';
    osc.frequency.value = freq;
    // Quick fade in and out so there is no click at the start or end of each beep.
    gain.gain.setValueAtTime(0.0001, start);
    gain.gain.exponentialRampToValueAtTime(PEAK_GAIN, start + 0.015);
    gain.gain.exponentialRampToValueAtTime(0.0001, end);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.onended = () => {
      osc.disconnect();
      gain.disconnect();
    };
    osc.start(start);
    osc.stop(end + 0.01);
  });
}

/** Plays the two-tone chime. Safe to call at any time; never throws. */
export function playChime(): void {
  try {
    if (typeof window === 'undefined') {
      return;
    }
    const ctx = contextOrNull();
    if (!ctx) {
      return;
    }
    if (isRunning(ctx)) {
      schedule(ctx);
      return;
    }
    // Suspended (autoplay policy, or the browser paused it). Try to wake it, and play only if that
    // works right away, so a chime blocked now never plays minutes later when the user clicks.
    const requestedAt = Date.now();
    ctx
      .resume()
      .then(() => {
        if (isRunning(ctx) && Date.now() - requestedAt < MAX_START_DELAY_MS) {
          try {
            schedule(ctx);
          } catch {
            /* audio unavailable */
          }
        }
      })
      .catch(() => undefined);
  } catch {
    /* audio blocked or unavailable: the on-screen refresh is enough */
  }
}
