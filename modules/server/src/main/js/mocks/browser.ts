import { setupWorker } from 'msw/browser';
import { handlers } from './handlers';

export { MockSettings } from './mock-settings';
export const worker = setupWorker(...handlers);
