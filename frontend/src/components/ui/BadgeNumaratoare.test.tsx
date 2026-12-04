import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { numaratoare } from '../../test/factories';
import { BadgeNumaratoare } from './BadgeNumaratoare';

describe('BadgeNumaratoare', () => {
  it('arata 19/24 cu avertisment si deschide detaliul pe seturi', async () => {
    const user = userEvent.setup();
    render(<BadgeNumaratoare numaratoare={numaratoare()} />);

    const buton = screen.getByRole('button', { name: 'Numărătoare 19/24, cu avertismente' });
    expect(buton).toHaveTextContent(/^19\/24⚠$/);
    expect(buton).not.toHaveAttribute('title');

    await user.click(buton);
    const dialog = screen.getByRole('dialog');
    expect(dialog).toHaveTextContent('Numărătoare19/2479%');
    expect(dialog).toHaveTextContent('eșantion de 5 meciuri');
    expect(dialog).toHaveTextContent('gazdele acasă');
    expect(dialog).toHaveTextContent('Sub 7 meciuri în gazdele acasă (5), oaspeții în deplasare (5).');

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('fara avertismente nu are ⚠', () => {
    render(
      <BadgeNumaratoare
        numaratoare={numaratoare({
          reusite: 28,
          total: 28,
          seturi: ['GA', 'GT', 'OD', 'OT'].map((set) => ({ set: set as 'GA', reusite: 7, total: 7 })),
          avertismente: [],
        })}
      />,
    );
    expect(screen.getByRole('button', { name: 'Numărătoare 28/28' })).toHaveTextContent(/^28\/28$/);
  });

  it('click-ul nu ajunge la parinte (randul din /piete e un link)', async () => {
    const user = userEvent.setup();
    const parinte = vi.fn();
    render(
      <div onClick={parinte}>
        <BadgeNumaratoare numaratoare={numaratoare()} />
      </div>,
    );
    await user.click(screen.getByRole('button'));
    expect(parinte).not.toHaveBeenCalled();
  });

  it('pe filtrul implicit: scurt „12/14", detaliul cu seturile in cuvinte', async () => {
    const user = userEvent.setup();
    const n = numaratoare({
      reusite: 12,
      total: 14,
      seturi: [
        { set: 'GA', reusite: 6, total: 7 },
        { set: 'OD', reusite: 6, total: 7 },
      ],
      avertismente: [],
    });
    render(<BadgeNumaratoare numaratoare={n} />);

    const buton = screen.getByRole('button', { name: 'Numărătoare 12/14' });
    expect(buton).toHaveTextContent(/^12\/14$/);

    await user.click(buton);
    const dialog = screen.getByRole('dialog');
    expect(dialog).toHaveTextContent('gazdele acasă6/7');
    expect(dialog).toHaveTextContent('oaspeții în deplasare6/7');
    expect(dialog).not.toHaveTextContent('GT');
  });

  it('pe filtrul „Toate meciurile": seturile GT si OT in cuvinte', async () => {
    const user = userEvent.setup();
    const n = numaratoare({
      reusite: 11,
      total: 14,
      seturi: [
        { set: 'GT', reusite: 5, total: 7 },
        { set: 'OT', reusite: 6, total: 7 },
      ],
      avertismente: [],
    });
    render(<BadgeNumaratoare numaratoare={n} />);
    await user.click(screen.getByRole('button', { name: 'Numărătoare 11/14' }));
    expect(screen.getByRole('dialog')).toHaveTextContent(
      'gazdele, toate meciurile5/7oaspeții, toate meciurile6/7',
    );
  });
});
