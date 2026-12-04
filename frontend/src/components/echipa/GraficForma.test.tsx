import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, test } from 'vitest';
import type { MeciForma } from '../../api/types';
import { meciForma } from '../../test/factories';
import { GraficForma } from './GraficForma';

/** Meciuri cu rezultatele date, cele mai recente primele (conventia backend-ului). */
function rezultate(seria: Array<'V' | 'E' | 'I'>): MeciForma[] {
  const scor = { V: [2, 0], E: [1, 1], I: [0, 1] } as const;
  return seria.map((rezultat, i) =>
    meciForma({ fixtureId: 100 + i, rezultat, golMarcate: scor[rezultat][0], golPrimite: scor[rezultat][1] }),
  );
}

function afiseaza(lista: MeciForma[]) {
  return render(
    <MemoryRouter>
      <GraficForma rezultate={lista} />
    </MemoryRouter>,
  );
}

describe('GraficForma', () => {
  test('fara meciuri: EmptyState', () => {
    afiseaza([]);
    expect(screen.getByText('Fără meciuri')).toBeInTheDocument();
  });

  test('cate o casuta pe meci, cronologic (cel mai vechi primul)', () => {
    const { container } = afiseaza(rezultate(['V', 'E', 'I']));
    const casute = Array.from(container.querySelectorAll('li button > span:first-child')).map((s) => s.textContent);
    expect(casute).toEqual(['I', 'E', 'V']);
  });

  test('rezumat: victorii/egaluri/infrangeri, puncte si goluri', () => {
    afiseaza(rezultate(['V', 'V', 'E', 'I']));
    expect(screen.getByText('7/12')).toBeInTheDocument();
    expect(screen.getByText('puncte (58%)')).toBeInTheDocument();
    expect(screen.getByText('5-2')).toBeInTheDocument();
  });
});
