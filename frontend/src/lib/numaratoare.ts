import type {
  AvertismentNumaratoare,
  CodPiata,
  NumaratoareDto,
  NumaratoarePiataDto,
  SetNumaratoare,
} from '../api/types';

/** Câte meciuri are un set complet (regula ultimelor 7). */
export const FEREASTRA_NUMARATOARE = 7;

export const DESCRIERE_SET: Record<SetNumaratoare, string> = {
  GA: 'gazdele acasă',
  GT: 'gazdele, toate meciurile',
  OD: 'oaspeții în deplasare',
  OT: 'oaspeții, toate meciurile',
};

/** „12/14" — textul scurt de sub procent. */
export function textNumaratoare(n: NumaratoareDto): string {
  return `${n.reusite}/${n.total}`;
}

/** Codurile seturilor folosite de filtrul ales: „GA 4/6 · OD 4/6". */
export function textSeturi(n: NumaratoareDto): string {
  return n.seturi.map((s) => `${s.set} ${s.reusite}/${s.total}`).join(' · ');
}

/** Seturile în cuvinte, pentru detaliu și tooltip: „gazdele acasă 6/7 · oaspeții în deplasare 6/7". */
export function textSeturiInCuvinte(n: NumaratoareDto): string {
  return n.seturi.map((s) => `${DESCRIERE_SET[s.set]} ${s.reusite}/${s.total}`).join(' · ');
}

/** Cel mai mic set — „eșantion de 3 meciuri"; `null` când toate seturile au 7. */
export function esantionMinim(n: NumaratoareDto): number | null {
  if (n.seturi.length === 0) return null;
  const minim = Math.min(...n.seturi.map((s) => s.total));
  return minim < FEREASTRA_NUMARATOARE ? minim : null;
}

/** Textul informativ pentru eșantion mic; piața rămâne afișată oricum. */
export function textEsantion(n: NumaratoareDto): string | null {
  const minim = esantionMinim(n);
  if (minim == null) return null;
  return minim === 1 ? 'eșantion de 1 meci' : `eșantion de ${minim} meciuri`;
}

/** Avertismentele, pe românește, în ordinea în care contează. */
export function textAvertismente(n: NumaratoareDto): string[] {
  const out: string[] = [];
  if (n.avertismente.includes('FARA_MECIURI')) {
    out.push('Niciun meci în competiția și sezonul acestui meci.');
  } else if (n.avertismente.includes('SET_INCOMPLET')) {
    const incomplete = n.seturi.filter((s) => s.total < FEREASTRA_NUMARATOARE).map((s) => `${DESCRIERE_SET[s.set]} (${s.total})`);
    out.push(`Sub 7 meciuri în ${incomplete.join(', ')}.`);
  }
  if (n.avertismente.includes('SUB_5_DIN_7')) {
    const slabe = n.seturi
      .filter((s) => s.total > 0 && s.reusite * FEREASTRA_NUMARATOARE < 5 * s.total)
      .map((s) => `${DESCRIERE_SET[s.set]} ${s.reusite}/${s.total}`);
    out.push(`Sub 5 din 7 în ${slabe.join(', ')}.`);
  }
  if (n.avertismente.includes('DIVERGENTA_MODEL')) {
    out.push('Procentul afișat diferă cu peste 15 puncte de numărătoare.');
  }
  return out;
}

export function areAvertismente(n: NumaratoareDto): boolean {
  return n.avertismente.length > 0;
}

/** Pragurile avertismentelor, oglinda constantelor din `Numaratoare.java`. */
const MIN_REUSITE = 5;

/**
 * Numărătoarea unui interval „peste X și sub Y”, din cele două numărători „peste” ale aceleiași piețe: ele
 * numără aceleași meciuri, deci reușite(interval) = reușite(peste X) − reușite(peste Y) pe fiecare set.
 * `jos` = `null` când intervalul începe de la 0 (orice meci trece limita de jos).
 */
export function numaratoareInterval(
  jos: NumaratoareDto | null,
  sus: NumaratoareDto | null | undefined,
): NumaratoareDto | undefined {
  if (!sus) return undefined;
  const seturi = sus.seturi.map((s) => {
    const peste = jos ? (jos.seturi.find((x) => x.set === s.set)?.reusite ?? 0) : s.total;
    return { set: s.set, reusite: peste - s.reusite, total: s.total };
  });
  const reusite = seturi.reduce((t, s) => t + s.reusite, 0);
  const total = seturi.reduce((t, s) => t + s.total, 0);
  const procent = total > 0 ? reusite / total : null;
  const avertismente: AvertismentNumaratoare[] = [];
  if (seturi.some((s) => s.total < FEREASTRA_NUMARATOARE)) avertismente.push('SET_INCOMPLET');
  if (seturi.some((s) => s.total > 0 && s.reusite * FEREASTRA_NUMARATOARE < MIN_REUSITE * s.total)) {
    avertismente.push('SUB_5_DIN_7');
  }
  if (procent == null) avertismente.push('FARA_MECIURI');
  return { reusite, total, procent, seturi, avertismente };
}

/** Aceleași seturi, fără nicio reușită: linia „peste” pe care n-a trecut-o niciun meci (serverul nu trimite 0%). */
export function faraReusite(n: NumaratoareDto): NumaratoareDto {
  return { ...n, reusite: 0, procent: n.total > 0 ? 0 : null, seturi: n.seturi.map((s) => ({ ...s, reusite: 0 })) };
}

/** Numărătoarea unei piețe a meciului, după aceeași cheie (piață, linie) ca lista de piețe. */
export function cautaNumaratoare(
  lista: NumaratoarePiataDto[] | null | undefined,
  piata: CodPiata,
  linie: number | null = null,
): NumaratoareDto | undefined {
  return lista?.find((n) => n.piata === piata && (linie == null ? n.linie == null : n.linie === linie))?.numaratoare;
}

