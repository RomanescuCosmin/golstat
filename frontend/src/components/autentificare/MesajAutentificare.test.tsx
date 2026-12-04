import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import * as api from '../../api/auth';
import { AuthProvider, useAuth } from '../../auth/AuthProvider';
import { DURATA_MESAJ_MS, MesajAutentificare } from './MesajAutentificare';

vi.mock('../../api/auth', () => ({
  getEu: vi.fn(),
  autentificare: vi.fn(),
  deconectare: vi.fn(),
}));

let auth: ReturnType<typeof useAuth>;
function Sonda() {
  auth = useAuth();
  return null;
}

async function randeaza() {
  render(
    <AuthProvider>
      <Sonda />
      <MesajAutentificare />
    </AuthProvider>,
  );
  await waitFor(() => expect(auth.stare).toBe('anonim'));
}

describe('MesajAutentificare', () => {
  beforeEach(() => {
    vi.mocked(api.getEu).mockResolvedValue(null);
    vi.mocked(api.autentificare).mockResolvedValue({ id: 7, email: 'ana@ex.ro', nume: 'Ana' });
    vi.mocked(api.deconectare).mockResolvedValue(undefined);
  });

  afterEach(() => vi.useRealTimers());

  test('regiunea live e goala pana la prima actiune', async () => {
    await randeaza();

    expect(screen.getByRole('status')).toBeEmptyDOMElement();
  });

  test('dupa autentificare: mesaj de bun venit, dispare singur', async () => {
    await randeaza();
    vi.useFakeTimers();

    await act(() => auth.autentifica('ana@ex.ro', 'parola'));
    expect(screen.getByRole('status')).toHaveTextContent('Bine ai venit, Ana!');

    act(() => vi.advanceTimersByTime(DURATA_MESAJ_MS));
    expect(screen.getByRole('status')).toBeEmptyDOMElement();
  });

  test('dupa deconectare: mesaj, se poate inchide din buton', async () => {
    await randeaza();

    await act(() => auth.deconecteaza());
    expect(screen.getByRole('status')).toHaveTextContent('Te-ai deconectat.');

    fireEvent.click(screen.getByRole('button', { name: 'Închide mesajul' }));
    expect(screen.getByRole('status')).toBeEmptyDOMElement();
  });

  test('un mesaj nou reporneste temporizarea', async () => {
    await randeaza();
    vi.useFakeTimers();

    await act(() => auth.autentifica('ana@ex.ro', 'parola'));
    act(() => vi.advanceTimersByTime(DURATA_MESAJ_MS - 1000));
    await act(() => auth.deconecteaza());
    act(() => vi.advanceTimersByTime(DURATA_MESAJ_MS - 1000));

    expect(screen.getByRole('status')).toHaveTextContent('Te-ai deconectat.');
  });
});
