import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { LinkJucator } from '../ui/LinkJucator';
import { getJucatoriEchipa, getRezultateEchipa, getUrmatoareEchipa } from '../../api/client';
import type { JucatorSezon, MeciForma, MeciScurt } from '../../api/types';
import { formatData, formatOra } from '../../lib/format';
import { Card } from '../ui/Card';
import { EmptyState } from '../ui/EmptyState';
import { ErrorState } from '../ui/ErrorState';
import { LigaLogo } from '../ui/LigaLogo';
import { SkeletonCard } from '../ui/Skeleton';
import { TeamLogo } from '../ui/TeamLogo';
import { RezultateRecente } from './RezultateRecente';

/** Încarcă datele unui tab la deschidere; reîncarcă la schimbarea cheii. */
function useDateTab<T>(incarca: () => Promise<T>, cheie: string) {
  const [date, setDate] = useState<T | null>(null);
  const [eroare, setEroare] = useState(false);
  const [incercare, setIncercare] = useState(0);
  useEffect(() => {
    let activ = true;
    setDate(null);
    setEroare(false);
    incarca()
      .then((d) => activ && setDate(d))
      .catch(() => activ && setEroare(true));
    return () => {
      activ = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cheie, incercare]);
  return { date, eroare, reincearca: () => setIncercare((i) => i + 1) };
}

function Stare({ eroare, reincearca }: { eroare: boolean; reincearca: () => void }) {
  return eroare ? (
    <Card><ErrorState mesaj="Nu am putut încărca datele." onRetry={reincearca} /></Card>
  ) : (
    <SkeletonCard randuri={8} />
  );
}

const LUNA = new Intl.DateTimeFormat('ro-RO', { month: 'long', year: 'numeric' });

function lunaDin(iso: string): string {
  const t = LUNA.format(new Date(iso));
  return t.charAt(0).toUpperCase() + t.slice(1);
}

/** Tabul „Rezultate": toate meciurile sezonului, grupate pe lună. */
export function TabRezultate({ teamId, sezon }: { teamId: number; sezon?: number }) {
  const { date, eroare, reincearca } = useDateTab(() => getRezultateEchipa(teamId, sezon), `${teamId}-${sezon}`);
  const grupe = useMemo(() => {
    const out: { luna: string; meciuri: MeciForma[] }[] = [];
    for (const m of date ?? []) {
      const luna = lunaDin(m.data);
      if (out.length === 0 || out[out.length - 1].luna !== luna) out.push({ luna, meciuri: [] });
      out[out.length - 1].meciuri.push(m);
    }
    return out;
  }, [date]);

  if (!date) return <Stare eroare={eroare} reincearca={reincearca} />;
  if (date.length === 0) {
    return <Card><EmptyState titlu="Fără rezultate" mesaj="Echipa nu are meciuri jucate în acest sezon." /></Card>;
  }
  const v = date.filter((m) => m.rezultat === 'V').length;
  const e = date.filter((m) => m.rezultat === 'E').length;
  return (
    <div className="space-y-4">
      <p className="text-sm text-ink2">
        {date.length} meciuri în sezon, toate competițiile: <span className="font-semibold text-win">{v} victorii</span>,{' '}
        <span className="font-semibold text-draw">{e} egaluri</span>,{' '}
        <span className="font-semibold text-accent">{date.length - v - e} înfrângeri</span>.
      </p>
      {grupe.map((g) => (
        <RezultateRecente key={g.luna} titlu={g.luna} rezultate={g.meciuri} complet />
      ))}
    </div>
  );
}

/** Tabul „Meciuri viitoare": meciurile programate, cu data, ora și competiția. */
export function TabMeciuri({ teamId, nume, logo }: { teamId: number; nume: string | null; logo: string | null }) {
  const navigate = useNavigate();
  const { date, eroare, reincearca } = useDateTab<MeciScurt[]>(() => getUrmatoareEchipa(teamId), `${teamId}`);
  if (!date) return <Stare eroare={eroare} reincearca={reincearca} />;
  return (
    <Card>
      <div className="border-b border-line px-5 py-4">
        <h2 className="text-sm font-extrabold text-ink">Meciuri viitoare</h2>
      </div>
      {date.length === 0 ? (
        <EmptyState titlu="Niciun meci programat" mesaj="Nu există meciuri viitoare pentru această echipă." />
      ) : (
        <div className="divide-y divide-line">
          {date.map((m) => {
            const gazde = m.acasa ? { nume, logo } : m.adversar;
            const oaspeti = m.acasa ? m.adversar : { nume, logo };
            return (
              <button
                key={m.fixtureId}
                type="button"
                onClick={() => navigate(`/meci/${m.fixtureId}`)}
                className="flex w-full items-center gap-3 px-4 py-3 text-left transition duration-200 hover:bg-bg focus:bg-bg focus:outline-none"
              >
                <span className="w-36 shrink-0 text-xs text-ink2">
                  <span className="block font-semibold text-ink">{formatData(m.kickoff)}</span>
                  {formatOra(m.kickoff)}
                </span>
                <span className="flex min-w-0 flex-1 items-center justify-end gap-2">
                  <span className={`truncate text-sm ${m.acasa ? 'font-bold' : 'font-semibold'} text-ink`}>{gazde.nume ?? '—'}</span>
                  <TeamLogo nume={gazde.nume} logo={gazde.logo} size={20} />
                </span>
                <span className="w-8 shrink-0 text-center text-xs font-semibold text-ink2">vs</span>
                <span className="flex min-w-0 flex-1 items-center gap-2">
                  <TeamLogo nume={oaspeti.nume} logo={oaspeti.logo} size={20} />
                  <span className={`truncate text-sm ${m.acasa ? 'font-semibold' : 'font-bold'} text-ink`}>{oaspeti.nume ?? '—'}</span>
                </span>
                <span className="hidden w-40 shrink-0 items-center justify-end gap-1.5 text-xs text-ink2 sm:flex">
                  <span className="truncate">{m.liga}</span>
                  <LigaLogo logo={m.ligaLogo} nume={m.liga} size={18} />
                </span>
              </button>
            );
          })}
        </div>
      )}
    </Card>
  );
}

type Coloana = keyof Pick<JucatorSezon, 'meciuri' | 'minute' | 'goluri' | 'paseDecisive' | 'suturiPoartaPeMeci'
  | 'faulturiPeMeci' | 'galbene' | 'rosii'>;

const COLOANE: { id: Coloana; eticheta: string; titlu: string; zecimale?: boolean }[] = [
  { id: 'meciuri', eticheta: 'Meciuri', titlu: 'Meciuri jucate' },
  { id: 'minute', eticheta: 'Minute', titlu: 'Minute jucate' },
  { id: 'goluri', eticheta: 'Goluri', titlu: 'Goluri' },
  { id: 'paseDecisive', eticheta: 'Pase dec.', titlu: 'Pase decisive' },
  { id: 'suturiPoartaPeMeci', eticheta: 'Șut. poartă/meci', titlu: 'Șuturi pe poartă pe meci', zecimale: true },
  { id: 'faulturiPeMeci', eticheta: 'Faulturi/meci', titlu: 'Faulturi comise pe meci', zecimale: true },
  { id: 'galbene', eticheta: 'Galbene', titlu: 'Cartonașe galbene' },
  { id: 'rosii', eticheta: 'Roșii', titlu: 'Cartonașe roșii' },
];

const POZITII: Record<string, string> = { G: 'Portar', D: 'Fundaș', M: 'Mijlocaș', F: 'Atacant' };
const ZECIMALE = new Intl.NumberFormat('ro-RO', { minimumFractionDigits: 1, maximumFractionDigits: 1 });

/** Tabul „Jucători": lotul cu totalurile pe sezon; click pe antet sortează. */
export function TabJucatori({ teamId, sezon }: { teamId: number; sezon?: number }) {
  const { date, eroare, reincearca } = useDateTab(() => getJucatoriEchipa(teamId, sezon), `${teamId}-${sezon}`);
  const [sortare, setSortare] = useState<Coloana>('minute');
  if (!date) return <Stare eroare={eroare} reincearca={reincearca} />;
  if (date.length === 0) {
    return <Card><EmptyState titlu="Fără date" mesaj="Nu avem încă statistici pe jucător pentru acest sezon." /></Card>;
  }
  const lista = [...date].sort((a, b) => b[sortare] - a[sortare] || b.minute - a.minute);
  return (
    <Card className="overflow-hidden">
      <div className="border-b border-line px-5 py-4">
        <h2 className="text-sm font-extrabold text-ink">Jucători</h2>
        <p className="mt-0.5 text-[11px] text-ink2">Totaluri pe sezon, toate competițiile. Apasă pe o coloană ca să sortezi.</p>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b border-line text-[11px] uppercase tracking-wide text-ink2">
              <th className="px-4 py-2 text-left font-semibold">Jucător</th>
              {COLOANE.map((c) => (
                <th key={c.id} className="px-2 py-2 text-right font-semibold last:pr-4" title={c.titlu}>
                  <button
                    type="button"
                    onClick={() => setSortare(c.id)}
                    className={`whitespace-nowrap uppercase ${sortare === c.id ? 'text-primary' : 'hover:text-ink'}`}
                  >
                    {c.eticheta}{sortare === c.id ? ' ↓' : ''}
                  </button>
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {lista.map((j) => (
              <tr key={j.playerId}>
                <td className="px-4 py-2">
                  <LinkJucator playerId={j.playerId} className="flex items-center gap-2 hover:text-primary">
                    <TeamLogo nume={j.nume} logo={j.foto} size={26} />
                    <span>
                      <span className="block font-semibold text-ink">{j.nume ?? `Jucător #${j.playerId}`}</span>
                      {j.pozitie && <span className="block text-[11px] text-ink2">{POZITII[j.pozitie] ?? j.pozitie}</span>}
                    </span>
                  </LinkJucator>
                </td>
                {COLOANE.map((c) => (
                  <td
                    key={c.id}
                    className={`px-2 py-2 text-right tabular-nums last:pr-4 ${sortare === c.id ? 'font-bold text-ink' : 'text-ink'}`}
                  >
                    {c.zecimale ? ZECIMALE.format(j[c.id]) : j[c.id]}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  );
}
