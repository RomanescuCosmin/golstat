import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { golesteCacheRaspunsuri } from '../api/cacheRaspunsuri';

// jsdom nu implementeaza matchMedia. Raportam prefers-reduced-motion activ, ca barele animate
// (useGrowOnMount / useCountUp) sa se randeze direct la valoarea finala — teste deterministe.
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: query.includes('prefers-reduced-motion'),
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }),
});

// jsdom nu implementeaza ResizeObserver (folosit de caruselul live) si nici scroll-urile programatice.
class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}
globalThis.ResizeObserver ??= ResizeObserverStub as unknown as typeof ResizeObserver;

Element.prototype.scrollTo ??= () => {};
Element.prototype.scrollBy ??= () => {};
Element.prototype.scrollIntoView ??= () => {};

afterEach(() => {
  cleanup();
  golesteCacheRaspunsuri();
  localStorage.clear();
  sessionStorage.clear();
});

// Testele existente verifica aplicatia completa; configuratia publicata (sectiuni oprite) are testul ei.
vi.mock('../config/functii', () => ({
  FUNCTII: { jucatori: true, stiri: true, premium: true, autentificare: true },
}));
