import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { getMatchCenter } from '../../api/client';
import type { EchipaDto, EvenimentMeci, MeciCentral } from '../../api/types';
import { numeEchipa } from '../../lib/echipa';
import { formatData } from '../../lib/format';
import { BareStatistici } from '../centru/StatisticiLive';
import { ErrorState } from '../ui/ErrorState';
import { IconBall, IconCartonas, IconChevronRight } from '../ui/icons';
import { LigaLogo } from '../ui/LigaLogo';
import { Modal } from '../ui/Modal';
import { Skeleton } from '../ui/Skeleton';
import { TeamLogo } from '../ui/TeamLogo';

function minut(ev: EvenimentMeci): string {
  if (ev.minut == null) return '';
  return `${ev.minut}${ev.minutExtra != null ? `+${ev.minutExtra}` : ''}'`;
}

const esteRosu = (ev: EvenimentMeci) => ev.tip === 'Card' && /red|second yellow/i.test(ev.detaliu ?? '');

/** Golurile și eliminările unei echipe, sub numele ei în tabelă. */
function MomenteEchipa({ evenimente, dreapta }: { evenimente: EvenimentMeci[]; dreapta?: boolean }) {
  if (evenimente.length === 0) return null;
  return (
    <ul className={`space-y-1 text-xs ${dreapta ? 'text-left' : 'text-right'}`}>
      {evenimente.map((ev, i) => (
        <li key={ev.id ?? i} className={`flex items-center gap-1.5 ${dreapta ? '' : 'flex-row-reverse'}`}>
          {ev.tip === 'Goal' ? (
            <IconBall width={13} height={13} className="shrink-0 text-ink2" />
          ) : (
            <IconCartonas width={13} height={13} className="shrink-0 text-accent" />
          )}
          <span className="min-w-0 truncate text-ink">
            {ev.jucator ?? 'Necunoscut'}
            {ev.detaliu === 'Penalty' && <span className="text-ink2"> (pen.)</span>}
            {ev.detaliu === 'Own Goal' && <span className="text-ink2"> (autogol)</span>}
          </span>
          <span className="shrink-0 tabular-nums text-ink2">{minut(ev)}</span>
        </li>
      ))}
    </ul>
  );
}

function Echipa({ echipa }: { echipa: EchipaDto }) {
  return (
    <div className="flex min-w-0 flex-col items-center gap-2 text-center">
      <TeamLogo nume={echipa.nume} logo={echipa.logo} size={52} />
      <span className="line-clamp-2 text-sm font-bold leading-tight text-ink">{numeEchipa(echipa)}</span>
    </div>
  );
}

function Detaliu({ meci }: { meci: MeciCentral }) {
  const momente = meci.evenimente.filter(
    (ev) => (ev.tip === 'Goal' && ev.detaliu !== 'Missed Penalty') || esteRosu(ev),
  );
  const gol = (v: number | null) => (v == null ? '–' : v);
  const statistici =
    meci.statistici && (meci.statistici.gazde || meci.statistici.oaspeti) ? meci.statistici : null;
  const info = [meci.kickoff ? formatData(meci.kickoff) : null, meci.stadion, meci.arbitru && `Arbitru: ${meci.arbitru}`]
    .filter(Boolean)
    .join(' · ');

  return (
    <div>
      <p className="-mt-3 mb-5 flex items-center gap-2 text-xs text-ink2">
        {(meci.leagueId != null || meci.ligaLogo) && (
          <LigaLogo id={meci.leagueId ?? undefined} logo={meci.ligaLogo} nume={meci.ligaNume} size={16} />
        )}
        <span className="min-w-0">{info}</span>
      </p>

      <div className="rounded-xl bg-bg px-3 py-4">
        <div className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-start gap-3">
          <Echipa echipa={meci.gazde} />
          <div className="flex flex-col items-center pt-2.5">
            <span className="text-3xl font-extrabold tabular-nums tracking-tight text-ink">
              {gol(meci.golGazde)}
              <span className="mx-1.5 text-ink2">–</span>
              {gol(meci.golOaspeti)}
            </span>
            <span className="mt-1 text-[11px] font-semibold uppercase tracking-wide text-ink2">
              {meci.terminat ? 'Final' : (meci.statusLung ?? meci.status ?? '')}
            </span>
          </div>
          <Echipa echipa={meci.oaspeti} />
        </div>
        {momente.length > 0 && (
          <div className="mt-3 grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] gap-3 border-t border-line pt-3">
            <MomenteEchipa evenimente={momente.filter((ev) => ev.gazde)} />
            <span className="w-16" aria-hidden />
            <MomenteEchipa evenimente={momente.filter((ev) => !ev.gazde)} dreapta />
          </div>
        )}
      </div>

      <h3 className="mt-5 text-sm font-bold text-ink">Statistici</h3>
      {statistici ? (
        <BareStatistici statistici={statistici} reprize={meci.reprize} />
      ) : (
        <p className="mt-2 text-sm text-ink2">Nu avem statistici colectate pentru acest meci.</p>
      )}

      <Link
        to={`/meci/${meci.fixtureId}/centru`}
        className="mt-6 flex items-center justify-center gap-1 rounded-lg border border-line py-2.5 text-sm font-semibold text-ink transition hover:bg-ink2/10"
      >
        Centrul meciului
        <IconChevronRight width={16} height={16} />
      </Link>
    </div>
  );
}

function Incarcare() {
  return (
    <div aria-label="Se încarcă meciul" className="space-y-4">
      <Skeleton className="h-36 w-full rounded-xl" />
      {Array.from({ length: 6 }, (_, i) => (
        <Skeleton key={i} className="h-4 w-full" />
      ))}
    </div>
  );
}

/** Modala cu detaliul unui meci jucat (scor, marcatori, statistici); `fixtureId == null` = închisă. */
export function ModalMeci({ fixtureId, onInchide }: { fixtureId: number | null; onInchide: () => void }) {
  const [meci, setMeci] = useState<MeciCentral | null>(null);
  const [eroare, setEroare] = useState(false);
  const [incercare, setIncercare] = useState(0);

  useEffect(() => {
    if (fixtureId == null) return;
    let anulat = false;
    setMeci(null);
    setEroare(false);
    getMatchCenter(fixtureId)
      .then((m) => !anulat && setMeci(m))
      .catch(() => !anulat && setEroare(true));
    return () => {
      anulat = true;
    };
  }, [fixtureId, incercare]);

  const titlu = meci?.ligaNume ?? 'Detaliile meciului';
  return (
    <Modal deschis={fixtureId != null} onInchide={onInchide} titlu={titlu} latime="lg">
      {eroare ? (
        <ErrorState mesaj="Nu am putut încărca meciul." onRetry={() => setIncercare((n) => n + 1)} />
      ) : meci && meci.fixtureId === fixtureId ? (
        <Detaliu meci={meci} />
      ) : (
        <Incarcare />
      )}
    </Modal>
  );
}

/** Starea modalei: `deschide(id)` pentru rândul apăsat și elementul de pus în pagină. */
export function useModalMeci() {
  const [fixtureId, setFixtureId] = useState<number | null>(null);
  const deschide = useCallback((id: number) => setFixtureId(id), []);
  const modala = <ModalMeci fixtureId={fixtureId} onInchide={() => setFixtureId(null)} />;
  return { deschide, modala };
}
