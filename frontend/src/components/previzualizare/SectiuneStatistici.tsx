import { createContext, useContext, useState } from 'react';
import type { FiltruCompetitie, FiltruLocatie } from '../../api/client';
import type {
  ArbitruDto,
  CodPiata,
  EchipaDto,
  FereastraFormaDto,
  FormaEchipaDto,
  FrecventaDto,
  LinieEchipaDto,
  NumaratoareDto,
  NumaratoarePiataDto,
  PiataEchipaDto,
  PiataStatDto,
  StatisticiAvansateDto,
} from '../../api/types';
import { culoareProbabilitate } from '../ui/BaraProbabilitatePiata';
import { numeEchipa } from '../../lib/echipa';
import { formatRata } from '../../lib/format';
import { cautaNumaratoare, textEsantion } from '../../lib/numaratoare';
import { Badge } from '../ui/Badge';
import { BadgeNumaratoare } from '../ui/BadgeNumaratoare';
import { Card } from '../ui/Card';
import { ComutatorCompetitie } from '../ui/ComutatorCompetitie';
import { ComutatorLocatie } from '../ui/ComutatorLocatie';
import { Taburi, type Tab } from '../ui/Taburi';
import { TeamLogo } from '../ui/TeamLogo';
import { IntervalGoluri } from './IntervalGoluri';
import { useModalMeci } from './ModalMeci';
import { RandMeciForma } from './RandMeciForma';
import { StatisticiJucatori } from './StatisticiJucatori';

/**
 * Secțiunea „Statistici" a meciului, pe modelul aplicațiilor de statistici pe mobil: un ecran de
 * comparație (echipele față în față + șansele meciului), apoi câte un tab pe piață cu panoul fiecărei
 * echipe (ultimele 7 rezultate + liniile ei) și totalul meciului. Totul pe ultimele 7 meciuri:
 * gazdele acasă, oaspeții în deplasare — sau, cu „Toate meciurile", ultimele 7 ale fiecărei echipe.
 */

/** `true` = modul „Toate meciurile": ferestrele nu mai sunt pe teren, deci nici etichetele. */
const FaraLocatie = createContext(false);

/** „acasă" / „în deplasare", sau nimic când ferestrele amestecă terenurile. */
function useLoc() {
  const fara = useContext(FaraLocatie);
  return (acasa: boolean) => (fara ? '' : acasa ? 'acasă' : 'în deplasare');
}

/** Numărătorile reale ale meciului (după filtrele de competiție și teren), după (piață, linie). */
const Numaratori = createContext<NumaratoarePiataDto[] | undefined>(undefined);

function useNumaratoare() {
  const lista = useContext(Numaratori);
  return (cod: CodPiata | undefined, linie: number | null = null) =>
    cod ? cautaNumaratoare(lista, cod, linie) : undefined;
}

const TABURI: Tab[] = [
  { id: 'comparatie', eticheta: 'Comparație' },
  { id: 'goluri', eticheta: 'Goluri' },
  { id: 'cornere', eticheta: 'Cornere' },
  { id: 'cartonase', eticheta: 'Cartonașe' },
  { id: 'altele', eticheta: 'Egaluri, faulturi & șuturi' },
  { id: 'oricareRepriza', eticheta: 'Câștigă oricare repriză' },
  { id: 'jucatori', eticheta: 'Șuturi/faulturi jucători' },
];

/** Ce înseamnă procentul pe tabul deschis; la goluri e numărătoarea pură (ca la „Pauză sau final egal”). */
const EXPLICATIE_PROCENT: Record<string, string> = {
  comparatie:
    'La goluri procentul e în câte din aceste meciuri s-a întâmplat (ex. 9/14); la cornere și cartonașe e șansa calculată pentru acest meci.',
  goluri: 'Procentul e în câte din aceste meciuri s-a întâmplat (ex. 9/14).',
  oricareRepriza: '',
};

/** Sub atâtea meciuri în spate, cifra e doar orientativă. */
const PRAG_ESANTION_MIC = 6;

interface Echipe {
  gazde: EchipaDto;
  oaspeti: EchipaDto;
}

/** La cornerele pe repriză linia de sus se joacă de regulă pe „sub". */
const LINII_SUB_REPRIZA = [6.5];

/** Linia 7.5 vine de la server doar pentru intervalul din pagina Piețe; aici cardul se oprește la 6.5. */
function panaLaSub(piata: PiataStatDto | null | undefined): PiataStatDto | null | undefined {
  return piata && { ...piata, linii: piata.linii.filter((l) => l.linie <= LINII_SUB_REPRIZA[0]) };
}

function procentDin(f: FrecventaDto | null | undefined): number | null {
  return f && f.total > 0 ? f.reusite / f.total : null;
}

function formatNumar(v: number | null | undefined): string {
  return v == null ? '—' : new Intl.NumberFormat('ro-RO', { maximumFractionDigits: 1 }).format(v);
}

function frecventa(f: FrecventaDto): string {
  return f.total > 0 ? `${f.reusite}/${f.total}` : 'fără date';
}

/** Piețele de goluri: procentul e chiar numărătoarea, ca procentul și fracția de lângă el să coincidă. */
function numarat<T extends number | null | undefined>(rata: T, n: NumaratoareDto | undefined): number | T {
  return n?.procent ?? rata;
}

/** ✓/✗ la meci terminat: procentul „zice da" de la 50% în sus. */
function Verdict({ rata, actual }: { rata: number; actual: boolean | null | undefined }) {
  if (actual == null) return null;
  const hit = (rata >= 0.5) === actual;
  return (
    <Badge variant={hit ? 'win' : 'loss'} className="shrink-0">
      {hit ? '✓' : '✗'} {actual ? 'Da' : 'Nu'}
    </Badge>
  );
}

/** O linie „Peste 2.5 goluri — 58%" cu bara colorată după prag (verde ≥70, galben 50–69, roșu <50). */
function LinieBara({
  eticheta,
  rata,
  detaliu,
  areDate = true,
  actual,
  numaratoare,
}: {
  eticheta: string;
  rata: number;
  detaliu?: string;
  areDate?: boolean;
  actual?: boolean | null;
  /** Numărătoarea reală „19/24" pe meciurile filtrelor alese. */
  numaratoare?: NumaratoareDto;
}) {
  const valid = areDate && Number.isFinite(rata);
  const culoare = culoareProbabilitate(rata);
  const esantion = numaratoare ? textEsantion(numaratoare) : null;
  return (
    <div className="py-2">
      <div className="flex items-center justify-between gap-2 text-sm">
        <span className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
          <span className="font-semibold text-ink">
            {eticheta} <span className={valid ? culoare.text : 'text-ink2'}>— {valid ? formatRata(rata) : '—'}</span>
          </span>
          {numaratoare && <BadgeNumaratoare numaratoare={numaratoare} />}
          {esantion && <span className="text-[11px] text-ink2">{esantion}</span>}
        </span>
        <span className="flex items-center gap-2">
          {detaliu && <span className="text-right text-[11px] text-ink2">{detaliu}</span>}
          {valid && <Verdict rata={rata} actual={actual} />}
        </span>
      </div>
      <div className="mt-1.5 h-2 overflow-hidden rounded-full bg-ink2/15">
        <div
          data-testid="umplere-bara"
          className={`h-full rounded-full ${valid ? culoare.bara : ''}`}
          style={{ width: valid ? `${Math.round(rata * 100)}%` : '0%' }}
        />
      </div>
    </div>
  );
}

/** Ultimele rezultate: chip verde = victorie, galben = egal, roșu = înfrângere (cel mai vechi primul). */
function UltimeleRezultate({ forma }: { forma: FereastraFormaDto | undefined }) {
  if (!forma || forma.meciuri.length === 0) {
    return <p className="text-xs italic text-ink2">Fără meciuri în fereastră.</p>;
  }
  const culoare = { V: 'bg-win', E: 'bg-draw', I: 'bg-accent' } as const;
  return (
    <div className="flex flex-wrap gap-1.5">
      {[...forma.meciuri].reverse().map((m, i) => (
        <span
          key={`${m.data}-${i}`}
          title={m.data}
          className={`rounded-md px-2 py-1 text-xs font-bold tabular-nums text-onprimary ${culoare[m.rezultat]}`}
        >
          {m.golMarcate}-{m.golPrimite}
        </span>
      ))}
    </div>
  );
}

interface GrupLinii {
  titlu?: string;
  /** Piața pe care se caută numărătoarea liniilor; fără ea (ex. cornere pe repriză per echipă) nu se afișează. */
  cod?: CodPiata;
  linii: LinieEchipaDto[];
  asteptat: number;
  real?: number | null;
}

/** Panoul unei echipe într-un tab de piață: sigla, ultimele 7 rezultate și liniile ei. */
function PanouEchipa({
  echipa,
  adversar,
  acasa,
  forma,
  grupuri,
  unitate,
}: {
  echipa: EchipaDto;
  adversar: EchipaDto;
  acasa: boolean;
  forma: FormaEchipaDto | undefined;
  grupuri: GrupLinii[];
  unitate: string;
}) {
  const loc = useLoc()(acasa);
  const sufixLoc = loc ? ` ${loc}` : '';
  const numaratoare = useNumaratoare();
  // la goluri procentul e numărătoarea meciurilor echipei; golurile primite de adversar nu intră în el
  const goluri = unitate === 'goluri';
  const medieGoluri = forma?.locatie.meciuri.length ? forma.locatie.goluriMarcatePeMeci : null;
  // „a primit cartonașe” s-ar citi drept cartonașele adversarului; cifra e a echipelor care au jucat contra lui
  const primiteDe =
    unitate === 'cartonașe' ? `adversarii lui ${numeEchipa(adversar)}` : `${numeEchipa(adversar)} a primit`;
  const { deschide, modala } = useModalMeci();
  return (
    <Card className="p-5">
      {modala}
      <div className="flex flex-col items-center gap-2 text-center">
        <TeamLogo nume={echipa.nume} logo={echipa.logo} size={56} />
        <h3 className="text-lg font-extrabold text-ink">{numeEchipa(echipa)}</h3>
        <span className="text-xs font-semibold uppercase tracking-wide text-primary">{acasa ? 'Acasă' : 'Deplasare'}</span>
      </div>
      <p className="mt-4 text-sm font-bold text-ink">Ultimele 7 rezultate{sufixLoc}</p>
      <div className="mt-2">
        {unitate === 'goluri' && forma && forma.locatie.meciuri.length > 0 ? (
          <ul className="divide-y divide-line">
            {forma.locatie.meciuri.map((m, i) => (
              <RandMeciForma key={`${m.data}-${i}`} meci={m} echipa={echipa} onDeschide={deschide} />
            ))}
          </ul>
        ) : (
          <UltimeleRezultate forma={forma?.locatie} />
        )}
      </div>
      {grupuri.map((g, i) => (
        <div key={g.titlu ?? i} className="mt-4">
          <div className="flex items-baseline justify-between text-xs text-ink2">
            <span className="font-semibold uppercase tracking-wide">{g.titlu ?? unitate}</span>
            <span>
              {goluri ? (medieGoluri != null && `medie ${formatNumar(medieGoluri)}/meci`) : `așteptat ${formatNumar(g.asteptat)}`}
              {g.real != null && <span className="ml-1 font-semibold text-ink">· real {g.real}</span>}
            </span>
          </div>
          {g.linii.map((l) => {
            const nr = numaratoare(g.cod, l.linie);
            if (goluri) {
              return (
                <LinieBara
                  key={l.linie}
                  eticheta={`Peste ${l.linie} ${unitate}`}
                  rata={numarat(l.probabilitate, nr)}
                  areDate={l.facuteLocatie.total > 0}
                  detaliu={nr ? undefined : `${frecventa(l.facuteLocatie)}${sufixLoc}`}
                  actual={g.real != null ? g.real > l.linie : null}
                  numaratoare={nr}
                />
              );
            }
            const n = l.facuteLocatie.total + l.primiteAdversarLocatie.total;
            return (
              <LinieBara
                key={l.linie}
                eticheta={`Peste ${l.linie} ${unitate}`}
                rata={l.probabilitate}
                areDate={n > 0}
                detaliu={`${frecventa(l.facuteLocatie)}${sufixLoc} · ${primiteDe} ${frecventa(
                  l.primiteAdversarLocatie,
                )}${n > 0 && n < PRAG_ESANTION_MIC ? ' · orientativ' : ''}`}
                actual={g.real != null ? g.real > l.linie : null}
                numaratoare={nr}
              />
            );
          })}
        </div>
      ))}
    </Card>
  );
}

/** Totalul meciului pe o piață: procentul pe fiecare linie + frecvențele ambelor echipe pe scurt. */
function TotalMeci({
  titlu,
  piata,
  unitate,
  echipe,
  totalReal,
  sub = [],
  cod,
  codSub,
  dinNumaratoare = false,
}: {
  titlu: string;
  piata: PiataStatDto | null | undefined;
  unitate: string;
  echipe: Echipe;
  totalReal?: number | null;
  /** Liniile afișate ca „Sub x" (complementul lui „Peste x"). */
  sub?: number[];
  /** Piețele pentru numărătoare: „peste", respectiv „sub". */
  cod?: CodPiata;
  codSub?: CodPiata;
  /** Procentul = numărătoarea (goluri), nu șansa calculată. */
  dinNumaratoare?: boolean;
}) {
  const loc = useLoc();
  const numaratoare = useNumaratoare();
  if (!piata || piata.linii.length === 0) return null;
  const perMeci = (acasa: boolean) => (loc(acasa) ? `/meci ${loc(acasa)}` : '/meci');
  const invers = (f: FrecventaDto): FrecventaDto => ({ reusite: f.total - f.reusite, total: f.total });
  return (
    <Card className="p-5">
      <div className="flex items-baseline justify-between gap-2">
        <h3 className="text-base font-bold text-ink">{titlu}</h3>
        {totalReal != null && <span className="text-xs font-semibold text-ink">Real: {totalReal}</span>}
      </div>
      <p className="text-[11px] text-ink2">
        {numeEchipa(echipe.gazde)}: {formatNumar(piata.gazde.totalLocatie)}{perMeci(true)} · {numeEchipa(echipe.oaspeti)}:{' '}
        {formatNumar(piata.oaspeti.totalLocatie)}{perMeci(false)}
      </p>
      {piata.linii.map((l) => {
        const n = l.gazdeLocatie.total + l.oaspetiLocatie.total;
        if (sub.includes(l.linie)) {
          const nr = numaratoare(codSub, l.linie);
          return (
            <LinieBara
              key={l.linie}
              eticheta={`Sub ${l.linie} ${unitate}`}
              rata={dinNumaratoare ? numarat(1 - l.probabilitate, nr) : 1 - l.probabilitate}
              areDate={n > 0}
              detaliu={`${frecventa(invers(l.gazdeLocatie))} · ${frecventa(invers(l.oaspetiLocatie))}`}
              actual={totalReal != null ? totalReal < l.linie : null}
              numaratoare={nr}
            />
          );
        }
        const nr = numaratoare(cod, l.linie);
        return (
          <LinieBara
            key={l.linie}
            eticheta={`Peste ${l.linie} ${unitate}`}
            rata={dinNumaratoare ? numarat(l.probabilitate, nr) : l.probabilitate}
            areDate={n > 0}
            detaliu={`${frecventa(l.gazdeLocatie)} · ${frecventa(l.oaspetiLocatie)}`}
            actual={totalReal != null ? totalReal > l.linie : null}
            numaratoare={nr}
          />
        );
      })}
    </Card>
  );
}

/** GG și golurile pe reprize: procentul = numărătoarea, plus în câte meciuri s-a întâmplat la fiecare echipă. */
function ReprizeSiEgaluri({ s, echipe }: { s: StatisticiAvansateDto; echipe: Echipe }) {
  const numaratoare = useNumaratoare();
  const r = s.rezultat;
  const fr = (a?: FrecventaDto, b?: FrecventaDto, verb = '') =>
    a && b
      ? `${numeEchipa(echipe.gazde)}${verb} ${frecventa(a)} · ${numeEchipa(echipe.oaspeti)}${verb} ${frecventa(b)}`
      : undefined;
  const are = (a?: FrecventaDto, b?: FrecventaDto) => (a?.total ?? 0) + (b?.total ?? 0) > 0;
  const randuri = [
    { e: 'Ambele marchează', rata: s.gg.probabilitate, a: s.gg.gazdeMarcat, b: s.gg.oaspetiMarcat,
      verb: ' a marcat', actual: r?.ambeleMarcheaza, n: numaratoare('GG') },
    { e: 'Gol în repriza 1', rata: s.reprize?.golRepriza1, a: s.reprize?.repriza1Gazde,
      b: s.reprize?.repriza1Oaspeti, actual: r?.golRepriza1, n: numaratoare('GOLURI_REPRIZA1_PESTE', 0.5) },
    { e: 'Gol în repriza 2', rata: s.reprize?.golRepriza2, a: s.reprize?.repriza2Gazde,
      b: s.reprize?.repriza2Oaspeti, actual: r?.golRepriza2, n: numaratoare('GOLURI_REPRIZA2_PESTE', 0.5) },
  ];
  return (
    <Card className="p-5">
      <h3 className="text-base font-bold text-ink">Reprize și GG</h3>
      {randuri
        .filter((x) => x.rata != null)
        .map((x) => (
          <LinieBara key={x.e} eticheta={x.e} rata={numarat(x.rata as number, x.n)} areDate={are(x.a, x.b)}
            detaliu={fr(x.a, x.b, x.verb)} actual={x.actual} numaratoare={x.n} />
        ))}
    </Card>
  );
}

/**
 * „Pauză sau final egal" (pariul e câștigat dacă e egal la pauză SAU la final): în câte meciuri ale celor
 * două echipe, pe ferestrele secțiunii, s-a întâmplat; procentul e pe ambele echipe la un loc.
 */
function Egaluri({ s, echipe }: { s: StatisticiAvansateDto; echipe: Echipe }) {
  const e = s.egaluri;
  if (!e) return null;
  const r = s.rezultat;
  const total = e.pauzaSauFinalTotal;
  const actual = r == null ? null : r.egalFinal || r.egalPauza === true ? true : r.egalPauza == null ? null : false;
  return (
    <Card className="p-5">
      <h3 className="text-base font-bold text-ink">Egaluri</h3>
      <LinieBara
        eticheta="Pauză sau final egal"
        rata={procentDin(total) ?? Number.NaN}
        areDate={total.total > 0}
        detaliu={`${numeEchipa(echipe.gazde)} ${frecventa(e.pauzaSauFinalGazde)} · ${numeEchipa(echipe.oaspeti)} ${frecventa(
          e.pauzaSauFinalOaspeti,
        )} · total ${frecventa(total)}`}
        actual={actual}
      />
    </Card>
  );
}

/** Rezultatele reprizelor unui meci jucat (1 / 0 / −1 = gazde / egal / oaspeți); `null` fără scor la pauză. */
function rezultateReprize(r: StatisticiAvansateDto['rezultat']): number[] | null {
  const e = r?.echipe;
  if (!e || e.goluriRepriza1Gazde == null || e.goluriRepriza1Oaspeti == null) return null;
  const r1 = e.goluriRepriza1Gazde - e.goluriRepriza1Oaspeti;
  return [Math.sign(r1), Math.sign(e.goluriGazde - e.goluriOaspeti - r1)];
}

/**
 * „Câștigă oricare repriză”: în câte din meciurile EI echipa a câștigat (sau a terminat egal) cel puțin o repriză.
 * Procentul e numărătoarea pură a echipei, fără meciurile adversarului.
 */
function OricareRepriza({ s, echipe }: { s: StatisticiAvansateDto; echipe: Echipe }) {
  const loc = useLoc();
  const numaratoare = useNumaratoare();
  const reale = rezultateReprize(s.rezultat);
  const card = (echipa: EchipaDto, acasa: boolean) => {
    const randuri: { eticheta: string; semn: number; cod: CodPiata }[] = [
      { eticheta: 'Câștigă o repriză', semn: acasa ? 1 : -1,
        cod: acasa ? 'ORICARE_REPRIZA_GAZDE' : 'ORICARE_REPRIZA_OASPETI' },
      { eticheta: 'Egal într-o repriză', semn: 0,
        cod: acasa ? 'ORICARE_REPRIZA_EGAL_GAZDE' : 'ORICARE_REPRIZA_EGAL_OASPETI' },
    ];
    return (
      <Card className="p-5">
        <div className="flex items-center gap-3">
          <TeamLogo nume={echipa.nume} logo={echipa.logo} size={36} />
          <div>
            <h3 className="text-base font-bold text-ink">{numeEchipa(echipa)}</h3>
            <p className="text-[11px] text-ink2">doar meciurile ei{loc(acasa) && ` ${loc(acasa)}`}</p>
          </div>
        </div>
        <div className="mt-2">
          {randuri.map((x) => {
            const n = numaratoare(x.cod);
            return (
              <LinieBara key={x.cod} eticheta={x.eticheta} rata={n?.procent ?? Number.NaN}
                actual={reale && reale.includes(x.semn)} numaratoare={n} />
            );
          })}
        </div>
      </Card>
    );
  };
  return (
    <>
      <div className="grid gap-4 md:grid-cols-2">
        {card(echipe.gazde, true)}
        {card(echipe.oaspeti, false)}
      </div>
      <p className="text-[11px] text-ink2">
        Aici procentul arată în câte din meciurile echipei s-a întâmplat în cel puțin una dintre reprize. Fiecare repriză
        se judecă separat, de la 0-0: la 1-0 la pauză și 1-1 la final, fiecare echipă a câștigat câte o repriză.
      </p>
    </>
  );
}

/** Pastila de procent din tabelul de comparație; culoarea după prag, intensitatea crește cu procentul. */
function PilulaProcent({ rata }: { rata: number | null }) {
  if (rata == null) return <span className="text-sm text-ink2">—</span>;
  return (
    <span
      className={`inline-block min-w-[4.5rem] rounded-lg px-2 py-1 text-center text-sm font-bold tabular-nums ${
        culoareProbabilitate(rata).pastila
      }`}
    >
      {formatRata(rata)}
    </span>
  );
}

function Comparatie({
  s,
  echipe,
  formaGazde,
  formaOaspeti,
}: {
  s: StatisticiAvansateDto;
  echipe: Echipe;
  formaGazde?: FormaEchipaDto;
  formaOaspeti?: FormaEchipaDto;
}) {
  const linie = (p: PiataStatDto, l: number) => p.linii.find((x) => x.linie === l);
  const g15 = linie(s.goluri, 1.5);
  const g25 = linie(s.goluri, 2.5);
  const c95 = linie(s.cornere, 9.5);
  const k45 = linie(s.cartonase, 4.5);
  const primite = (m: PiataStatDto['gazde']) =>
    m.totalLocatie != null && m.proprieLocatie != null ? m.totalLocatie - m.proprieLocatie : null;

  // „2,2 / meci · 11 total" — media si totalul pe fereastra (fara forma: doar media din statistici)
  const goluri = (f: FereastraFormaDto | undefined, marcate: boolean, medie: number | null) => {
    if (!f || f.meciuri.length === 0) return formatNumar(medie);
    const total = f.meciuri.reduce((acc, m) => acc + (marcate ? m.golMarcate : m.golPrimite), 0);
    return `${formatNumar(marcate ? f.goluriMarcatePeMeci : f.goluriPrimitePeMeci)} / meci · ${total} total`;
  };
  // in modul „Toate meciurile" fereastra pe locatie ESTE cea generala: randurile „(general)" ar dubla cifrele
  const faraLocatie = useContext(FaraLocatie);
  const fereastra = faraLocatie ? 'ultimele 7' : 'acasă / deplasare';
  const numere: [string, string, string][] = [
    [`Goluri marcate (${fereastra})`, goluri(formaGazde?.locatie, true, s.goluri.gazde.proprieLocatie),
      goluri(formaOaspeti?.locatie, true, s.goluri.oaspeti.proprieLocatie)],
    [`Goluri primite (${fereastra})`, goluri(formaGazde?.locatie, false, primite(s.goluri.gazde)),
      goluri(formaOaspeti?.locatie, false, primite(s.goluri.oaspeti))],
    ...(faraLocatie
      ? []
      : ([
          ['Goluri marcate (general)', goluri(formaGazde?.general, true, s.goluri.gazde.proprieGeneral),
            goluri(formaOaspeti?.general, true, s.goluri.oaspeti.proprieGeneral)],
          ['Goluri primite (general)', goluri(formaGazde?.general, false, null),
            goluri(formaOaspeti?.general, false, null)],
        ] as [string, string, string][])),
    ['Cornere / meci', formatNumar(s.cornere.gazde.proprieLocatie), formatNumar(s.cornere.oaspeti.proprieLocatie)],
    ['Cartonașe / meci', formatNumar(s.cartonase.gazde.proprieLocatie), formatNumar(s.cartonase.oaspeti.proprieLocatie)],
  ];
  const procente: [string, FrecventaDto | undefined, FrecventaDto | undefined][] = [
    ['A marcat', s.gg.gazdeMarcat, s.gg.oaspetiMarcat],
    ['A primit gol', s.gg.gazdePrimit, s.gg.oaspetiPrimit],
    ['Gol în repriza 1', s.reprize?.repriza1Gazde, s.reprize?.repriza1Oaspeti],
    ['Gol în repriza 2', s.reprize?.repriza2Gazde, s.reprize?.repriza2Oaspeti],
    ['Peste 1.5 goluri', g15?.gazdeLocatie, g15?.oaspetiLocatie],
    ['Peste 2.5 goluri', g25?.gazdeLocatie, g25?.oaspetiLocatie],
    ['Peste 9.5 cornere', c95?.gazdeLocatie, c95?.oaspetiLocatie],
    ['Peste 4.5 cartonașe', k45?.gazdeLocatie, k45?.oaspetiLocatie],
  ];

  const r = s.rezultat;
  const numaratoare = useNumaratoare();
  const gol = (rata: number | undefined, n: NumaratoareDto | undefined) => ({ rata: rata == null ? rata : numarat(rata, n), n });
  const meci: { eticheta: string; rata: number | undefined; actual?: boolean | null; n?: NumaratoareDto }[] = [
    { eticheta: 'Peste 1.5 goluri', ...gol(g15?.probabilitate, numaratoare('GOLURI_PESTE', 1.5)),
      actual: r ? r.totalGoluri > 1.5 : null },
    { eticheta: 'Peste 2.5 goluri', ...gol(g25?.probabilitate, numaratoare('GOLURI_PESTE', 2.5)),
      actual: r ? r.totalGoluri > 2.5 : null },
    { eticheta: 'Ambele marchează', ...gol(s.gg.probabilitate, numaratoare('GG')), actual: r?.ambeleMarcheaza },
    { eticheta: 'Gol în repriza 1', ...gol(s.reprize?.golRepriza1, numaratoare('GOLURI_REPRIZA1_PESTE', 0.5)),
      actual: r?.golRepriza1 },
    { eticheta: 'Gol în repriza 2', ...gol(s.reprize?.golRepriza2, numaratoare('GOLURI_REPRIZA2_PESTE', 0.5)),
      actual: r?.golRepriza2 },
    {
      eticheta: 'Peste 9.5 cornere',
      rata: c95?.probabilitate,
      actual: r?.totalCornere != null ? r.totalCornere > 9.5 : null,
      n: numaratoare('CORNERE_PESTE', 9.5),
    },
    {
      eticheta: 'Peste 4.5 cartonașe',
      rata: k45?.probabilitate,
      actual: r?.totalCartonase != null ? r.totalCartonase > 4.5 : null,
      n: numaratoare('CARTONASE_PESTE', 4.5),
    },
  ];

  const antetEchipa = (e: EchipaDto, loc: string) => (
    <div className="flex flex-col items-center gap-2">
      <TeamLogo nume={e.nume} logo={e.logo} size={48} />
      <span className="text-sm font-extrabold uppercase text-ink">{numeEchipa(e)}</span>
      <span className="text-[11px] text-ink2">{loc}</span>
    </div>
  );

  return (
    <Card className="p-5">
      <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-3 text-center">
        {antetEchipa(echipe.gazde, faraLocatie ? 'ultimele 7 meciuri' : 'ultimele 7 acasă')}
        <span className="text-xs font-semibold text-ink2">vs</span>
        {antetEchipa(echipe.oaspeti, faraLocatie ? 'ultimele 7 meciuri' : 'ultimele 7 în deplasare')}
      </div>

      <div className="mt-5 border-t border-line pt-3">
        {numere.map(([eticheta, a, b]) => (
          <div key={eticheta} className="grid grid-cols-[1fr_auto_1fr] items-center gap-3 py-1.5 text-center">
            <span className="text-sm font-bold tabular-nums text-ink">{a}</span>
            <span className="text-xs font-semibold text-ink2">{eticheta}</span>
            <span className="text-sm font-bold tabular-nums text-ink">{b}</span>
          </div>
        ))}
        {procente.map(([eticheta, a, b]) => (
          <div key={eticheta} className="grid grid-cols-[1fr_auto_1fr] items-center gap-3 py-1.5 text-center">
            <span>
              <PilulaProcent rata={procentDin(a)} />
            </span>
            <span className="text-xs font-semibold text-ink2">{eticheta}</span>
            <span>
              <PilulaProcent rata={procentDin(b)} />
            </span>
          </div>
        ))}
      </div>

      <div className="mt-4 border-t border-line pt-3">
        <h3 className="text-sm font-bold text-ink">Șansele meciului</h3>
        {meci
          .filter((m) => m.rata != null)
          .map((m) => (
            <LinieBara key={m.eticheta} eticheta={m.eticheta} rata={m.rata as number} actual={m.actual}
              numaratoare={m.n} />
          ))}
      </div>
    </Card>
  );
}

function Arbitru({ arbitru }: { arbitru: ArbitruDto }) {
  const dif = Math.round((arbitru.factorCartonase - 1) * 100);
  const verdict =
    arbitru.meciuri === 0
      ? 'fără meciuri arbitrate în baza noastră'
      : Math.abs(dif) < 3
        ? 'în media ligii'
        : dif > 0
          ? `sever: +${dif}% la cartonașe`
          : `îngăduitor: ${dif}% la cartonașe`;
  return (
    <Card className="flex flex-wrap items-center justify-between gap-3 p-4">
      <div>
        <p className="text-sm font-bold text-ink">⚖️ Arbitru: {arbitru.nume}</p>
        <p className="text-xs text-ink2">
          {verdict}
          {arbitru.meciuri > 0 && arbitru.meciuri < PRAG_ESANTION_MIC && ' · cifră orientativă'}
        </p>
      </div>
      <div className="flex gap-4 text-center text-xs text-ink2">
        <span>
          <b className="block text-base text-ink">{formatNumar(arbitru.cartonasePeMeci)}</b>cartonașe/meci
        </span>
        <span>
          <b className="block text-base text-ink">{formatNumar(arbitru.cartonaseMediaLigii)}</b>media ligii
        </span>
        <span>
          <b className="block text-base text-ink">{arbitru.meciuri}</b>meciuri
        </span>
      </div>
    </Card>
  );
}

interface SectiuneStatisticiProps {
  statistici: StatisticiAvansateDto;
  gazde: EchipaDto;
  oaspeti: EchipaDto;
  formaGazde?: FormaEchipaDto;
  formaOaspeti?: FormaEchipaDto;
  arbitru?: ArbitruDto | null;
  /** Filtrul de competiție; fără `onCompetitie` comutatorul nu se afișează. */
  competitie?: FiltruCompetitie;
  onCompetitie?: (valoare: FiltruCompetitie) => void;
  /** Regula acasă/deplasare sau toate meciurile; fără `onLocatie` comutatorul nu se afișează. */
  locatie?: FiltruLocatie;
  onLocatie?: (valoare: FiltruLocatie) => void;
  /** Tabul deschis la intrare (ex. „goluri" pentru verdictul meciului jucat). */
  piataInitiala?: string | null;
  /** Numărătorile reale ale piețelor, pe meciurile filtrelor alese. */
  numaratoare?: NumaratoarePiataDto[];
  /** Id-ul meciului: fără el sub-tabul jucătorilor nu apare. */
  fixtureId?: number;
}

export function SectiuneStatistici({
  statistici: s,
  gazde,
  oaspeti,
  formaGazde,
  formaOaspeti,
  arbitru,
  competitie = 'toate',
  onCompetitie,
  locatie = 'separat',
  onLocatie,
  piataInitiala,
  numaratoare,
  fixtureId,
}: SectiuneStatisticiProps) {
  const echipe: Echipe = { gazde, oaspeti };
  const r = s.rezultat;
  const real = r?.echipe;
  const [tab, setTab] = useState<string>(
    piataInitiala && TABURI.some((t) => t.id === piataInitiala) ? piataInitiala : 'comparatie',
  );

  const panouri = (
    piata: PiataEchipaDto | undefined,
    unitate: string,
    realGazde?: number | null,
    realOaspeti?: number | null,
    reprize = false,
    coduri?: [CodPiata, CodPiata],
  ) => {
    if (!piata) return null;
    const r1 = reprize ? s.cornereReprize?.echipeRepriza1 : undefined;
    const r2 = reprize ? s.cornereReprize?.echipeRepriza2 : undefined;
    const grupuri = (acasa: boolean): GrupLinii[] => [
      {
        linii: acasa ? piata.gazde : piata.oaspeti,
        cod: coduri?.[acasa ? 0 : 1],
        asteptat: acasa ? piata.asteptareGazde : piata.asteptareOaspeti,
        real: acasa ? realGazde : realOaspeti,
      },
      ...(r1
        ? [{
            titlu: 'Repriza 1',
            linii: acasa ? r1.gazde : r1.oaspeti,
            asteptat: acasa ? r1.asteptareGazde : r1.asteptareOaspeti,
            real: acasa ? real?.cornereRepriza1Gazde : real?.cornereRepriza1Oaspeti,
          }]
        : []),
      ...(r2
        ? [{
            titlu: 'Repriza 2',
            linii: acasa ? r2.gazde : r2.oaspeti,
            asteptat: acasa ? r2.asteptareGazde : r2.asteptareOaspeti,
            real: acasa ? real?.cornereRepriza2Gazde : real?.cornereRepriza2Oaspeti,
          }]
        : []),
    ];
    return (
      <div className="grid gap-4 md:grid-cols-2">
        <PanouEchipa echipa={gazde} adversar={oaspeti} acasa forma={formaGazde} grupuri={grupuri(true)}
          unitate={unitate} />
        <PanouEchipa echipa={oaspeti} adversar={gazde} acasa={false} forma={formaOaspeti} grupuri={grupuri(false)}
          unitate={unitate} />
      </div>
    );
  };

  const suma = (a?: number | null, b?: number | null) => (a != null && b != null ? a + b : null);

  function continut() {
    switch (tab) {
      case 'goluri':
        return (
          <>
            {panouri(s.echipe?.goluri, 'goluri', real?.goluriGazde, real?.goluriOaspeti, false,
              ['GOLURI_GAZDE_PESTE', 'GOLURI_OASPETI_PESTE'])}
            <TotalMeci titlu="Goluri în meci" piata={s.goluri} unitate="goluri" echipe={echipe} cod="GOLURI_PESTE"
              totalReal={r?.totalGoluri} dinNumaratoare />
            <IntervalGoluri interval={s.intervalGoluri} gazde={echipe.gazde} oaspeti={echipe.oaspeti}
              totalReal={r?.totalGoluri} numaratori={numaratoare} />
            <ReprizeSiEgaluri s={s} echipe={echipe} />
          </>
        );
      case 'cornere':
        return (
          <>
            {panouri(s.echipe?.cornere, 'cornere', real?.cornereGazde, real?.cornereOaspeti, true,
              ['CORNERE_GAZDE_PESTE', 'CORNERE_OASPETI_PESTE'])}
            <TotalMeci titlu="Cornere în meci" piata={s.cornere} unitate="cornere" echipe={echipe} cod="CORNERE_PESTE"
              totalReal={r?.totalCornere} />
            <div className="grid gap-4 md:grid-cols-2">
              <TotalMeci titlu="Cornere în repriza 1" piata={panaLaSub(s.cornereReprize?.repriza1)} unitate="cornere"
                cod="CORNERE_REPRIZA1_PESTE" codSub="CORNERE_REPRIZA1_SUB"
                echipe={echipe} totalReal={suma(real?.cornereRepriza1Gazde, real?.cornereRepriza1Oaspeti)}
                sub={LINII_SUB_REPRIZA} />
              <TotalMeci titlu="Cornere în repriza 2" piata={panaLaSub(s.cornereReprize?.repriza2)} unitate="cornere"
                cod="CORNERE_REPRIZA2_PESTE" codSub="CORNERE_REPRIZA2_SUB"
                echipe={echipe} totalReal={suma(real?.cornereRepriza2Gazde, real?.cornereRepriza2Oaspeti)}
                sub={LINII_SUB_REPRIZA} />
            </div>
          </>
        );
      case 'cartonase':
        return (
          <>
            {arbitru && <Arbitru arbitru={arbitru} />}
            {panouri(s.echipe?.cartonase, 'cartonașe', real?.cartonaseGazde, real?.cartonaseOaspeti, false,
              ['CARTONASE_GAZDE_PESTE', 'CARTONASE_OASPETI_PESTE'])}
            <TotalMeci titlu="Cartonașe în meci" piata={s.cartonase} unitate="cartonașe" echipe={echipe} cod="CARTONASE_PESTE"
              totalReal={r?.totalCartonase} />
          </>
        );
      case 'altele':
        return (
          <div className="grid gap-4 md:grid-cols-2">
            <Egaluri s={s} echipe={echipe} />
            <TotalMeci titlu="Faulturi" piata={s.faulturi} unitate="faulturi" echipe={echipe} cod="FAULTURI_PESTE"
              totalReal={r?.totalFaulturi} />
            <TotalMeci titlu="Șuturi" piata={s.suturi} unitate="șuturi" echipe={echipe} totalReal={r?.totalSuturi} />
            <TotalMeci titlu="Șuturi pe poartă" piata={s.suturiPePoarta} unitate="pe poartă" echipe={echipe}
              totalReal={r?.totalSuturiPePoarta} />
          </div>
        );
      case 'oricareRepriza':
        return <OricareRepriza s={s} echipe={echipe} />;
      case 'jucatori':
        return fixtureId != null ? <StatisticiJucatori fixtureId={fixtureId} gazde={gazde} oaspeti={oaspeti}
          competitie={competitie} locatie={locatie} /> : null;
      default:
        return <Comparatie s={s} echipe={echipe} formaGazde={formaGazde} formaOaspeti={formaOaspeti} />;
    }
  }

  return (
    <FaraLocatie.Provider value={locatie === 'toate'}>
    <Numaratori.Provider value={numaratoare}>
    <section>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-extrabold text-ink">Statistici</h2>
        <div className="flex flex-wrap items-center gap-2">
          {onLocatie && <ComutatorLocatie valoare={locatie} onSchimba={onLocatie} />}
          {onCompetitie && <ComutatorCompetitie valoare={competitie} onSchimba={onCompetitie} />}
        </div>
      </div>
      <Taburi taburi={fixtureId != null ? TABURI : TABURI.filter((t) => t.id !== 'jucatori')} activ={tab} onSchimba={setTab} className="mb-4" />
      <div key={tab} className="animate-fade-in space-y-4">
        {continut()}
      </div>
      <p className="mt-4 text-[11px] text-ink2">
        {locatie === 'toate'
          ? 'Ultimele 7 meciuri ale fiecărei echipe, indiferent de teren'
          : `Ultimele 7 meciuri: ${numeEchipa(gazde)} acasă, ${numeEchipa(oaspeti)} în deplasare`}
        {competitie === 'curenta' ? ', doar din competiția și sezonul acestui meci' : ''}. {EXPLICATIE_PROCENT[tab] ?? 'Procentul e șansa calculată pentru acest meci.'} „4/7" = în câte meciuri s-a întâmplat. „19/24" de lângă procent = numărătoarea reală pe ultimele 7
        meciuri, după aceleași filtre de competiție și teren.
      </p>
    </section>
    </Numaratori.Provider>
    </FaraLocatie.Provider>
  );
}
