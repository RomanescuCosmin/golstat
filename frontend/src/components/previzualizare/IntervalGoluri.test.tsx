import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, test } from 'vitest';
import { IntervalGoluri, distributieNumarata } from './IntervalGoluri';

const gazde = { id: 1, nume: 'Parma', logo: null };
const oaspeti = { id: 2, nume: 'AS Roma', logo: null };
// distributia modelului vine in continuare de la server, dar nu mai intra in procent
const distributie = [0.08, 0.17, 0.23, 0.22, 0.16, 0.09, 0.03, 0.02];
const interval = { distributie, totaluriGazde: [0, 2, 3, 5, 1, 2, 4], totaluriOaspeti: [1, 1, 3, 0, 2] };

async function alege(titlu: string, valoare: string) {
  await userEvent.click(screen.getByRole('button', { name: titlu }));
  await userEvent.click(within(screen.getByRole('listbox', { name: titlu })).getByRole('option', { name: valoare }));
}

describe('IntervalGoluri', () => {
  test('distributia pe totaluri = cat din meciuri, ultima pozitie = mai multe', () => {
    expect(distributieNumarata([0, 2, 2, 9], 4)).toEqual([0.25, 0, 0.5, 0.25]);
    expect(distributieNumarata([], 3)).toEqual([0, 0, 0]);
  });

  test('implicit 1–3: procentul = in cate meciuri din fereastra s-a intamplat (8/12), nu modelul', () => {
    render(<IntervalGoluri interval={interval} gazde={gazde} oaspeti={oaspeti} />);
    expect(screen.getByText('Între 1 și 3 goluri')).toBeInTheDocument();
    expect(screen.getByText(/67%/)).toBeInTheDocument();
    expect(screen.queryByText(/62%/)).not.toBeInTheDocument();
    // gazde: 2, 3, 1, 2 → 4/7; oaspeti: 1, 1, 3, 2 → 4/5
    expect(screen.getByText('Parma 4/7 · AS Roma 4/5')).toBeInTheDocument();
  });

  test('schimbi limitele: exact 2 goluri si 3–6', async () => {
    render(<IntervalGoluri interval={interval} gazde={gazde} oaspeti={oaspeti} />);
    await alege('De la', '2');
    await alege('Până la', '2');
    expect(screen.getByText('Exact 2 goluri')).toBeInTheDocument();
    expect(screen.getByText('Parma 2/7 · AS Roma 1/5')).toBeInTheDocument();

    await alege('Până la', '6');
    await alege('De la', '3');
    expect(screen.getByText('Între 3 și 6 goluri')).toBeInTheDocument();
  });

  test('numaratoarea se recalculeaza la schimbarea limitelor', async () => {
    const totaluri = [interval.totaluriGazde, interval.totaluriOaspeti];
    // fara 6.5: serverul nu trimite linia pe care n-a trecut-o niciun meci
    const numaratori = [0.5, 1.5, 2.5, 3.5, 4.5, 5.5].map((linie) => {
      const seturi = totaluri.map((t, i) => ({
        set: i === 0 ? ('GA' as const) : ('OD' as const), reusite: t.filter((x) => x > linie).length, total: t.length,
      }));
      const reusite = seturi[0].reusite + seturi[1].reusite;
      return { piata: 'GOLURI_PESTE' as const, linie,
        numaratoare: { reusite, total: 12, procent: reusite / 12, seturi, avertismente: [] } };
    });
    render(<IntervalGoluri interval={interval} gazde={gazde} oaspeti={oaspeti} numaratori={numaratori} />);
    expect(screen.getByRole('button', { name: /^Numărătoare 8\/12/ })).toBeInTheDocument();
    expect(screen.getByText(/67%/)).toBeInTheDocument();

    await alege('De la', '0');
    expect(screen.getByRole('button', { name: /^Numărătoare 10\/12/ })).toBeInTheDocument();
    await alege('De la', '2');
    await alege('Până la', '2');
    expect(screen.getByRole('button', { name: /^Numărătoare 3\/12/ })).toBeInTheDocument();
    expect(screen.getByText(/— 25%/)).toBeInTheDocument();

    await alege('Până la', '6');
    expect(screen.getByRole('button', { name: /^Numărătoare 7\/12/ })).toBeInTheDocument();
  });

  test('„Până la” nu ofera valori sub „De la”', async () => {
    render(<IntervalGoluri interval={interval} gazde={gazde} oaspeti={oaspeti} />);
    await userEvent.click(screen.getByRole('button', { name: 'Până la' }));
    const optiuni = within(screen.getByRole('listbox', { name: 'Până la' })).getAllByRole('option');
    expect(optiuni.map((o) => o.firstElementChild!.textContent)).toEqual(['1', '2', '3', '4', '5', '6']);
  });

  test('meci terminat: verdictul pe totalul real', () => {
    render(<IntervalGoluri interval={interval} gazde={gazde} oaspeti={oaspeti} totalReal={2} />);
    expect(screen.getByText(/✓/)).toBeInTheDocument();
  });

  test('fara date: nu se afiseaza', () => {
    const { container } = render(<IntervalGoluri interval={null} gazde={gazde} oaspeti={oaspeti} />);
    expect(container).toBeEmptyDOMElement();
  });
});
