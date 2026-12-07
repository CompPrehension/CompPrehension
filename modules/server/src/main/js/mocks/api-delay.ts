const STORAGE_KEY = 'compprehension.mock.apiDelayMs';
/** Pretend the backend is thinking, so loading states are actually visible. */
const DEFAULT_DELAY_MS = 800;
// Browser timers accept a signed 32-bit delay.
export const MAX_DELAY_MS = 2_147_483_647;

export function readApiDelayMs(): number {
    try {
        const stored = localStorage.getItem(STORAGE_KEY);
        const ms = stored?.trim() ? Number(stored) : NaN;
        return Number.isInteger(ms) && ms >= 0 && ms <= MAX_DELAY_MS ? ms : DEFAULT_DELAY_MS;
    } catch {
        return DEFAULT_DELAY_MS;
    }
}

export function saveApiDelayMs(ms: number): void {
    localStorage.setItem(STORAGE_KEY, String(ms));
}
