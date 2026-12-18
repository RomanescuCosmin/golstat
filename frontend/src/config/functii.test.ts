import { describe, expect, it, vi } from 'vitest';

describe('functiile oprite in aplicatia publicata', () => {
  it('jucatorii, stirile, premium si autentificarea sunt oprite', async () => {
    const { FUNCTII } = await vi.importActual<typeof import('./functii')>('./functii');
    expect(FUNCTII).toEqual({ jucatori: false, stiri: false, premium: false, autentificare: false });
  });
});
