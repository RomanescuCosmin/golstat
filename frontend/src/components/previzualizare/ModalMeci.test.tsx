import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { getMatchCenter } from '../../api/client';
import { echipa, evenimentMeci, formaMeci, meciCentral, statisticiEchipaMeci } from '../../test/factories';
import { RandMeciForma } from './RandMeciForma';
import { useModalMeci } from './ModalMeci';

vi.mock('../../api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/client')>()),
  getMatchCenter: vi.fn(),
}));
const mockGetMatchCenter = vi.mocked(getMatchCenter);

const RAPID = echipa({ id: 1, nume: 'Rapid', logo: null });
const DINAMO = echipa({ id: 2, nume: 'Dinamo', logo: null });

function Lista({ fixtureId }: { fixtureId?: number | null }) {
  const { deschide, modala } = useModalMeci();
  return (
    <>
      {modala}
      <ul>
        <RandMeciForma
          meci={formaMeci({ acasa: true, golMarcate: 2, golPrimite: 1, adversar: DINAMO, fixtureId })}
          echipa={RAPID}
          onDeschide={deschide}
        />
      </ul>
    </>
  );
}

function randeaza(fixtureId?: number | null) {
  return render(
    <MemoryRouter>
      <Lista fixtureId={fixtureId} />
    </MemoryRouter>,
  );
}

describe('ModalMeci — detaliul unui meci din rezultate', () => {
  beforeEach(() => mockGetMatchCenter.mockReset());

  test('click pe rand: modala cu scorul, marcatorii si statisticile meciului', async () => {
    mockGetMatchCenter.mockResolvedValue(
      meciCentral({
        fixtureId: 77,
        ligaNume: 'Superliga',
        gazde: RAPID,
        oaspeti: DINAMO,
        golGazde: 2,
        golOaspeti: 1,
        terminat: true,
        inDesfasurare: false,
        evenimente: [
          evenimentMeci({ id: 1, gazde: true, minut: 12, jucator: 'Petrila' }),
          evenimentMeci({ id: 2, gazde: false, minut: 50, jucator: 'Gnahore', detaliu: 'Penalty' }),
          evenimentMeci({ id: 3, gazde: true, minut: 60, tip: 'Card', detaliu: 'Yellow Card', jucator: 'Galben' }),
        ],
        statistici: {
          gazde: statisticiEchipaMeci({ cornere: 7 }),
          oaspeti: statisticiEchipaMeci({ cornere: 2 }),
        },
      }),
    );
    const user = userEvent.setup();
    randeaza(77);

    await user.click(screen.getByRole('button', { name: /2-1/ }));
    const dialog = await screen.findByRole('dialog', { name: 'Superliga' });

    expect(mockGetMatchCenter).toHaveBeenCalledWith(77);
    expect(within(dialog).getByText('Final')).toBeInTheDocument();
    expect(within(dialog).getByText('Petrila')).toBeInTheDocument();
    expect(within(dialog).getByText('Gnahore')).toBeInTheDocument();
    expect(within(dialog).getByText('(pen.)')).toBeInTheDocument();
    expect(within(dialog).queryByText('Galben')).not.toBeInTheDocument();
    expect(within(dialog).getByText('Cornere')).toBeInTheDocument();
    expect(within(dialog).getByText('7')).toBeInTheDocument();
    expect(within(dialog).getByRole('link', { name: /Centrul meciului/ })).toHaveAttribute('href', '/meci/77/centru');

    await user.click(within(dialog).getByRole('button', { name: 'Închide' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  test('meci fara statistici colectate: mesaj in loc de bare', async () => {
    mockGetMatchCenter.mockResolvedValue(meciCentral({ fixtureId: 5, statistici: null, evenimente: [] }));
    const user = userEvent.setup();
    randeaza(5);
    await user.click(screen.getByRole('button', { name: /2-1/ }));
    expect(await screen.findByText('Nu avem statistici colectate pentru acest meci.')).toBeInTheDocument();
  });

  test('eroare la incarcare: se poate reincerca', async () => {
    mockGetMatchCenter.mockRejectedValueOnce(new Error('x')).mockResolvedValueOnce(meciCentral({ fixtureId: 9 }));
    const user = userEvent.setup();
    randeaza(9);
    await user.click(screen.getByRole('button', { name: /2-1/ }));
    await user.click(await screen.findByRole('button', { name: 'Încearcă din nou' }));
    expect(await screen.findByRole('link', { name: /Centrul meciului/ })).toBeInTheDocument();
    expect(mockGetMatchCenter).toHaveBeenCalledTimes(2);
  });

  test('fara id de meci randul ramane simplu, fara buton', () => {
    randeaza(null);
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(screen.getByText('2-1')).toBeInTheDocument();
  });
});
