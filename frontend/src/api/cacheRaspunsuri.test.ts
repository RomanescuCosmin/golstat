import { afterEach, describe, expect, it, vi } from 'vitest';
import { cuCache, dinCache, golesteCacheRaspunsuri } from './cacheRaspunsuri';

describe('cacheRaspunsuri', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('pastreaza raspunsul si il gaseste dupa o reincarcare a paginii (din localStorage)', async () => {
    await cuCache('/v1/a', () => Promise.resolve({ x: 1 }));
    golesteCacheRaspunsuri();
    expect(dinCache('/v1/a')).toEqual({ x: 1 });
  });

  it('uneste cererile identice aflate in zbor', async () => {
    const aduce = vi.fn(() => Promise.resolve(7));
    const [a, b] = await Promise.all([cuCache('/v1/b', aduce), cuCache('/v1/b', aduce)]);
    expect(a).toBe(7);
    expect(b).toBe(7);
    expect(aduce).toHaveBeenCalledTimes(1);
  });

  it('nu pastreaza erorile', async () => {
    await expect(cuCache('/v1/c', () => Promise.reject(new Error('x')))).rejects.toThrow('x');
    expect(dinCache('/v1/c')).toBeNull();
  });

  it('ignora raspunsurile mai vechi de 12 ore', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-24T08:00:00Z'));
    await cuCache('/v1/d', () => Promise.resolve('vechi'));
    vi.setSystemTime(new Date('2026-12-24T21:00:00Z'));
    expect(dinCache('/v1/d')).toBeNull();
  });

  it('pastreaza doar cele mai noi intrari in localStorage', async () => {
    vi.useFakeTimers();
    for (let i = 0; i < 15; i++) {
      vi.setSystemTime(1_000_000 + i);
      await cuCache(`/v1/e${i}`, () => Promise.resolve(i));
    }
    golesteCacheRaspunsuri();
    expect(dinCache('/v1/e0')).toBeNull();
    expect(dinCache('/v1/e14')).toBe(14);
  });
});
