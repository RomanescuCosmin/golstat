import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getPrevizualizare } from '../../api/client';
import { salveazaFiltruCompetitie, salveazaFiltruLocatie } from '../../lib/filtruCompetitie';
import { numaratoare, previzualizareMeci } from '../../test/factories';
import { VerdictePiete } from './VerdictePiete';

vi.mock('../../api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/client')>()),
  getPrevizualizare: vi.fn(),
}));

const mockGet = vi.mocked(getPrevizualizare);

describe('VerdictePiete', () => {
  beforeEach(() => {
    mockGet.mockReset();
    localStorage.clear();
  });

  it('implicit cere toate competitiile si regula acasa/deplasare', async () => {
    mockGet.mockResolvedValue(previzualizareMeci());
    render(<VerdictePiete fixtureId={7} />);
    await screen.findByText('Statistici');
    expect(mockGet).toHaveBeenCalledWith(7, 'toate', 'separat');
  });

  it('foloseste filtrele retinute ale utilizatorului, ca pagina de meci si /piete', async () => {
    salveazaFiltruCompetitie('curenta');
    salveazaFiltruLocatie('toate');
    mockGet.mockResolvedValue(previzualizareMeci());
    render(<VerdictePiete fixtureId={7} />);
    await screen.findByText('Statistici');
    expect(mockGet).toHaveBeenCalledWith(7, 'curenta', 'toate');
    expect(screen.getByText(/doar din competiția și sezonul acestui meci/)).toBeInTheDocument();
  });

  it('afiseaza numaratoarea primita de la server', async () => {
    mockGet.mockResolvedValue(
      previzualizareMeci({
        numaratoare: [{ piata: 'GOLURI_PESTE', linie: 2.5, numaratoare: numaratoare({ reusite: 20, total: 28 }) }],
      }),
    );
    render(<VerdictePiete fixtureId={7} />);
    expect(await screen.findByRole('button', { name: 'Numărătoare 20/28, cu avertismente' })).toBeInTheDocument();
  });
});
