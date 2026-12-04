import { useNavigate } from 'react-router-dom';
import type { MeciForma } from '../../api/types';
import { numeEchipa } from '../../lib/echipa';
import { formatDataScurta } from '../../lib/format';
import { Card } from '../ui/Card';
import { EmptyState } from '../ui/EmptyState';
import { TeamLogo } from '../ui/TeamLogo';

const CULOARE = { V: 'bg-win', E: 'bg-draw', I: 'bg-accent' } as const;
const NUME = { V: 'Victorie', E: 'Egal', I: 'Înfrângere' } as const;
const PUNCTE = { V: 3, E: 1, I: 0 } as const;

/**
 * „Forma echipei": ultimele meciuri ca șir de căsuțe V/E/I, de la cel mai vechi (stânga) la cel mai
 * recent (dreapta). Sub fiecare: scorul din perspectiva echipei (marcate-primite) și adversarul.
 */
export function GraficForma({ rezultate }: { rezultate: MeciForma[] }) {
  const navigate = useNavigate();
  // backend-ul trimite cele mai recente primele
  const meciuri = [...rezultate].reverse();

  if (meciuri.length === 0) {
    return (
      <Card className="p-5">
        <h2 className="text-sm font-extrabold text-ink">Forma echipei</h2>
        <EmptyState titlu="Fără meciuri" mesaj="Nu există meciuri jucate pentru această echipă." />
      </Card>
    );
  }

  const numar = (r: 'V' | 'E' | 'I') => meciuri.filter((m) => m.rezultat === r).length;
  const puncte = meciuri.reduce((s, m) => s + PUNCTE[m.rezultat], 0);
  const marcate = meciuri.reduce((s, m) => s + (m.golMarcate ?? 0), 0);
  const primite = meciuri.reduce((s, m) => s + (m.golPrimite ?? 0), 0);
  const maxPuncte = meciuri.length * 3;

  return (
    <Card className="p-5">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="text-sm font-extrabold text-ink">Forma echipei</h2>
        <span className="text-[11px] text-ink2">ultimele {meciuri.length} meciuri</span>
      </div>

      <div className="mt-1 flex items-center justify-between text-[10px] uppercase tracking-wide text-ink2/80">
        <span>mai vechi</span>
        <span>cel mai recent →</span>
      </div>

      <ol className="mt-1 grid gap-1" style={{ gridTemplateColumns: `repeat(${meciuri.length}, minmax(0, 1fr))` }}>
        {meciuri.map((m) => (
          <li key={m.fixtureId}>
            <button
              type="button"
              onClick={() => navigate(`/meci/${m.fixtureId}/centru`)}
              title={`${NUME[m.rezultat]} ${m.golMarcate ?? '—'}-${m.golPrimite ?? '—'} ${m.acasa ? 'acasă cu' : 'în deplasare la'} ${numeEchipa(m.adversar)} · ${m.liga ?? ''} · ${formatDataScurta(m.data)}`}
              className="flex w-full flex-col items-center gap-1 rounded-md py-1 hover:bg-bg focus:bg-bg focus:outline-none"
            >
              <span className={`flex aspect-square w-full max-w-[34px] items-center justify-center rounded-md text-sm font-bold text-white ${CULOARE[m.rezultat]}`}>
                {m.rezultat}
              </span>
              <span className="text-xs font-semibold tabular-nums text-ink">
                {m.golMarcate ?? '—'}-{m.golPrimite ?? '—'}
              </span>
              <TeamLogo nume={m.adversar.nume} logo={m.adversar.logo} size={18} />
              <span className="text-[10px] font-medium text-ink2">{m.acasa ? 'A' : 'D'}</span>
            </button>
          </li>
        ))}
      </ol>

      <div className="mt-4 grid grid-cols-3 gap-2 border-t border-line pt-3 text-center">
        <div>
          <div className="text-lg font-extrabold tabular-nums text-ink">
            <span className="text-win">{numar('V')}</span>
            <span className="text-ink2"> · </span>
            <span className="text-draw">{numar('E')}</span>
            <span className="text-ink2"> · </span>
            <span className="text-accent">{numar('I')}</span>
          </div>
          <div className="text-[11px] text-ink2">victorii · egaluri · înfrângeri</div>
        </div>
        <div>
          <div className="text-lg font-extrabold tabular-nums text-ink">
            {puncte}/{maxPuncte}
          </div>
          <div className="text-[11px] text-ink2">puncte ({Math.round((puncte / maxPuncte) * 100)}%)</div>
        </div>
        <div>
          <div className="text-lg font-extrabold tabular-nums text-ink">
            {marcate}-{primite}
          </div>
          <div className="text-[11px] text-ink2">goluri marcate-primite</div>
        </div>
      </div>
      <p className="mt-2 text-[11px] text-ink2">Scorul e din perspectiva echipei (marcate-primite). A = acasă, D = deplasare.</p>
    </Card>
  );
}
