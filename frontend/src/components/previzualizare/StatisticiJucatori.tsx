import { useEffect, useState } from 'react';
import { LinkJucator } from '../ui/LinkJucator';
import { getStatisticiJucatori, type FiltruCompetitie, type FiltruLocatie } from '../../api/client';
import type { EchipaDto, JucatorStatDto, StatisticiJucatoriDto } from '../../api/types';
import { numeEchipa } from '../../lib/echipa';
import { culoareProbabilitate } from '../ui/BaraProbabilitatePiata';
import { Card } from '../ui/Card';
import { EmptyState } from '../ui/EmptyState';
import { ErrorState } from '../ui/ErrorState';
import { SkeletonCard } from '../ui/Skeleton';
import { TeamLogo } from '../ui/TeamLogo';

type Sortare = 'suturi' | 'faulturi';

const POZITII: Record<string, string> = { G: 'Portar', D: 'Fundaș', M: 'Mijlocaș', F: 'Atacant' };

function formatMedie(v: number): string {
  return new Intl.NumberFormat('ro-RO', { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(v);
}

/** „5/7" cu pastila colorată după procent (aceeași scală ca restul piețelor). */
function Prag({ reusite, total }: { reusite: number; total: number }) {
  const rata = total > 0 ? reusite / total : 0;
  return (
    <span className={`inline-flex min-w-[64px] justify-center rounded-full px-2 py-0.5 text-xs font-semibold tabular-nums ${culoareProbabilitate(rata).pastila}`}>
      {reusite}/{total} · {Math.round(rata * 100)}%
    </span>
  );
}

function sorteaza(lista: JucatorStatDto[], dupa: Sortare): JucatorStatDto[] {
  return [...lista].sort((a, b) =>
    dupa === 'suturi'
      ? b.suturiPoartaMedie - a.suturiPoartaMedie || b.cuSutPePoarta / b.meciuri - a.cuSutPePoarta / a.meciuri
      : b.faulturiMedie - a.faulturiMedie || b.cuFault / b.meciuri - a.cuFault / a.meciuri,
  );
}

function TabelEchipa({ echipa, jucatori, fereastra, sortare }: {
  echipa: EchipaDto;
  jucatori: JucatorStatDto[];
  fereastra: number;
  sortare: Sortare;
}) {
  return (
    <Card className="overflow-hidden">
      <div className="flex items-center gap-2 border-b border-line px-5 py-3">
        <TeamLogo nume={echipa.nume} logo={echipa.logo} size={24} />
        <h3 className="font-bold text-ink">{numeEchipa(echipa)}</h3>
      </div>
      {jucatori.length === 0 ? (
        <EmptyState titlu="Fără date" mesaj="Nu avem încă statistici pe jucător pentru această echipă." />
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-line text-left text-[11px] uppercase tracking-wide text-ink2">
                <th className="px-4 py-2 font-semibold">Jucător</th>
                <th className="px-2 py-2 text-right font-semibold" title="Minute jucate în medie">Min</th>
                <th className="px-2 py-2 text-right font-semibold" title="Șuturi pe poartă pe meci">Șut. poartă</th>
                <th className="px-2 py-2 text-center font-semibold">≥1 pe poartă</th>
                <th className="px-2 py-2 text-right font-semibold" title="Faulturi comise pe meci">Faulturi</th>
                <th className="px-2 py-2 text-center font-semibold">≥1 fault</th>
                <th className="px-2 py-2 pr-4 text-center font-semibold">≥2 faulturi</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {sorteaza(jucatori, sortare).map((j) => (
                <tr key={j.playerId}>
                  <td className="px-4 py-2">
                    <LinkJucator playerId={j.playerId} className="font-semibold text-ink hover:text-primary">
                      {j.nume ?? `Jucător #${j.playerId}`}
                    </LinkJucator>
                    <div className="text-[11px] text-ink2">
                      {[j.pozitie ? POZITII[j.pozitie] ?? j.pozitie : null, j.titular ? 'titular' : null,
                        j.meciuri < fereastra ? `eșantion de ${j.meciuri} ${j.meciuri === 1 ? 'meci' : 'meciuri'}` : null]
                        .filter(Boolean)
                        .join(' · ')}
                    </div>
                  </td>
                  <td className="px-2 py-2 text-right tabular-nums text-ink2">{Math.round(j.minuteMedii)}'</td>
                  <td className={`px-2 py-2 text-right tabular-nums ${sortare === 'suturi' ? 'font-bold text-ink' : 'text-ink'}`}>
                    {formatMedie(j.suturiPoartaMedie)}
                  </td>
                  <td className="px-2 py-2 text-center"><Prag reusite={j.cuSutPePoarta} total={j.meciuri} /></td>
                  <td className={`px-2 py-2 text-right tabular-nums ${sortare === 'faulturi' ? 'font-bold text-ink' : 'text-ink'}`}>
                    {formatMedie(j.faulturiMedie)}
                  </td>
                  <td className="px-2 py-2 text-center"><Prag reusite={j.cuFault} total={j.meciuri} /></td>
                  <td className="px-2 py-2 pr-4 text-center"><Prag reusite={j.cuDouaFaulturi} total={j.meciuri} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

/** Sub-tabul „Șuturi/faulturi jucători": câte un tabel pe echipă, pe ultimele meciuri jucate de fiecare. */
export function StatisticiJucatori({ fixtureId, gazde, oaspeti, competitie = 'toate', locatie = 'separat' }: {
  fixtureId: number;
  gazde: EchipaDto;
  oaspeti: EchipaDto;
  competitie?: FiltruCompetitie;
  locatie?: FiltruLocatie;
}) {
  const [date, setDate] = useState<StatisticiJucatoriDto | null>(null);
  const [eroare, setEroare] = useState(false);
  const [sortare, setSortare] = useState<Sortare>('suturi');
  const [incercare, setIncercare] = useState(0);

  useEffect(() => {
    let activ = true;
    setEroare(false);
    setDate(null);
    getStatisticiJucatori(fixtureId, competitie, locatie)
      .then((d) => activ && setDate(d))
      .catch(() => activ && setEroare(true));
    return () => {
      activ = false;
    };
  }, [fixtureId, competitie, locatie, incercare]);

  if (eroare) {
    return <Card><ErrorState mesaj="Nu am putut încărca statisticile jucătorilor." onRetry={() => setIncercare((i) => i + 1)} /></Card>;
  }
  if (!date) {
    return (
      <div className="grid gap-4">
        <SkeletonCard randuri={6} />
        <SkeletonCard randuri={6} />
      </div>
    );
  }

  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-xs text-ink2">
          Ultimele {date.fereastra} meciuri jucate de fiecare jucător
          {locatie === 'toate' ? ', acasă și în deplasare' : `: ${numeEchipa(gazde)} acasă, ${numeEchipa(oaspeti)} în deplasare`}
          {competitie === 'curenta' ? ', doar din competiția și sezonul meciului' : ', din toate competițiile'}.
          „5/7" = în câte meciuri a atins pragul.
        </p>
        <div className="flex gap-1 rounded-full bg-ink2/10 p-1 text-xs font-semibold" role="group" aria-label="Sortare">
          {(['suturi', 'faulturi'] as const).map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => setSortare(s)}
              aria-pressed={sortare === s}
              className={`rounded-full px-3 py-1 ${sortare === s ? 'bg-card text-ink shadow-sm' : 'text-ink2'}`}
            >
              {s === 'suturi' ? 'După șuturi' : 'După faulturi'}
            </button>
          ))}
        </div>
      </div>
      <TabelEchipa echipa={gazde} jucatori={date.gazde} fereastra={date.fereastra} sortare={sortare} />
      <TabelEchipa echipa={oaspeti} jucatori={date.oaspeti} fereastra={date.fereastra} sortare={sortare} />
    </>
  );
}
