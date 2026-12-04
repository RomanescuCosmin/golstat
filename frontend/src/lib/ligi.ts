/** Ligile disponibile in aplicatie (id-uri API-Football). */
export interface Liga {
  id: number;
  nume: string;
  regiune: string;
}

export const LIGI: Liga[] = [
  { id: 1, nume: 'Campionatul Mondial 2026', regiune: 'Internațional' },
  { id: 2, nume: 'UEFA Champions League', regiune: 'Europa' },
  { id: 3, nume: 'UEFA Europa League', regiune: 'Europa' },
  { id: 848, nume: 'UEFA Conference League', regiune: 'Europa' },
  { id: 5, nume: 'UEFA Nations League', regiune: 'Europa' },
  { id: 39, nume: 'Premier League', regiune: 'Anglia' },
  { id: 40, nume: 'Championship', regiune: 'Anglia' },
  { id: 41, nume: 'League One', regiune: 'Anglia' },
  { id: 45, nume: 'FA Cup', regiune: 'Anglia' },
  { id: 48, nume: 'EFL Cup', regiune: 'Anglia' },
  { id: 140, nume: 'La Liga', regiune: 'Spania' },
  { id: 141, nume: 'La Liga 2', regiune: 'Spania' },
  { id: 143, nume: 'Copa del Rey', regiune: 'Spania' },
  { id: 135, nume: 'Serie A', regiune: 'Italia' },
  { id: 136, nume: 'Serie B', regiune: 'Italia' },
  { id: 137, nume: 'Coppa Italia', regiune: 'Italia' },
  { id: 78, nume: 'Bundesliga', regiune: 'Germania' },
  { id: 79, nume: '2. Bundesliga', regiune: 'Germania' },
  { id: 81, nume: 'DFB Pokal', regiune: 'Germania' },
  { id: 61, nume: 'Ligue 1', regiune: 'Franța' },
  { id: 62, nume: 'Ligue 2', regiune: 'Franța' },
  { id: 88, nume: 'Eredivisie', regiune: 'Olanda' },
  { id: 89, nume: 'Eerste Divisie', regiune: 'Olanda' },
  { id: 144, nume: 'Jupiler Pro League', regiune: 'Belgia' },
  { id: 94, nume: 'Primeira Liga', regiune: 'Portugalia' },
  { id: 283, nume: 'Liga I', regiune: 'România' },
  { id: 203, nume: 'Süper Lig', regiune: 'Turcia' },
  { id: 113, nume: 'Allsvenskan', regiune: 'Suedia' },
  { id: 114, nume: 'Superettan', regiune: 'Suedia' },
  { id: 119, nume: 'Superliga', regiune: 'Danemarca' },
  { id: 103, nume: 'Eliteserien', regiune: 'Norvegia' },
  { id: 197, nume: 'Super League', regiune: 'Grecia' },
  // „Bundesliga Austria", nu „Bundesliga": furnizorul o numeste identic cu cea germana (78), iar in
  // selectoare cele doua ar aparea ca doua randuri cu acelasi text.
  { id: 218, nume: 'Bundesliga Austria', regiune: 'Austria' },
  // Numele vin cu tara acolo unde furnizorul le duplica: „Premier League" (Ucraina) ar fi identic cu
  // Anglia, „Super League" cu Grecia, iar Serbia si Slovacia au amandoua „Super Liga".
  { id: 106, nume: 'Ekstraklasa', regiune: 'Polonia' },
  { id: 207, nume: 'Super League Elveția', regiune: 'Elveția' },
  { id: 179, nume: 'Premiership Scoția', regiune: 'Scoția' },
  { id: 345, nume: 'Czech Liga', regiune: 'Cehia' },
  { id: 210, nume: 'HNL', regiune: 'Croația' },
  { id: 271, nume: 'NB I', regiune: 'Ungaria' },
  { id: 172, nume: 'First League Bulgaria', regiune: 'Bulgaria' },
  { id: 286, nume: 'Super Liga Serbia', regiune: 'Serbia' },
  { id: 332, nume: 'Super Liga Slovacia', regiune: 'Slovacia' },
  { id: 333, nume: 'Premier League Ucraina', regiune: 'Ucraina' },
  { id: 383, nume: "Ligat Ha'al", regiune: 'Israel' },
  { id: 318, nume: '1. Division', regiune: 'Cipru' },
  { id: 373, nume: '1. SNL', regiune: 'Slovenia' },
  { id: 244, nume: 'Veikkausliiga', regiune: 'Finlanda' },
  { id: 357, nume: 'Premier Division', regiune: 'Irlanda' },
  { id: 164, nume: 'Úrvalsdeild', regiune: 'Islanda' },
  { id: 667, nume: 'Amicale cluburi', regiune: 'Internațional' },
];

/** „Competiții populare" din rail-ul drept: top 5 campionate + cupele europene + Cupa Mondiala. */
export const LIGI_POPULARE: number[] = [39, 140, 135, 78, 61, 2, 3, 848, 1];

/** Ordinea de afisare a competitiilor in liste: top 5 campionate, apoi cupele. */
const ORDINE_COMPETITII: number[] = [39, 140, 135, 78, 61, 2, 3, 848, 5, 1];

/** Ligi de amicale (API-Football): cluburi, internationale, pre-sezon. */
const ID_AMICALE = new Set<number>([667, 10, 666]);

const RANG_RESTUL = 100;
const RANG_AMICALE = 200;

/** Amicalele stau la coada listei; le prindem si dupa nume, pentru id-uri necunoscute. */
function esteAmicala(id: number, nume?: string | null): boolean {
  if (ID_AMICALE.has(id)) {
    return true;
  }
  const n = nume?.toLowerCase() ?? '';
  return n.includes('amical') || n.includes('friendl');
}

/** Rangul de afisare al unei competitii: mai mic = mai sus in lista. */
export function rangLiga(id: number, nume?: string | null): number {
  const index = ORDINE_COMPETITII.indexOf(id);
  if (index >= 0) {
    return index;
  }
  return esteAmicala(id, nume) ? RANG_AMICALE : RANG_RESTUL;
}

/**
 * Sorteaza competitiile dupa rang. `Array.sort` e stabil, deci in interiorul unui rang
 * se pastreaza ordinea venita din backend (dupa ora primului meci).
 */
export function sorteazaCompetitii<T extends { leagueId: number; nume?: string | null }>(ligi: T[]): T[] {
  return [...ligi].sort((a, b) => rangLiga(a.leagueId, a.nume) - rangLiga(b.leagueId, b.nume));
}

export function numeLiga(id: number): string {
  return LIGI.find((l) => l.id === id)?.nume ?? `Liga #${id}`;
}

/**
 * Optiunile pentru selectoarele de competitie: TOATE ligile, nu doar cele populare.
 * Ordinea: top 5 + cupele intai (rangLiga), apoi restul in ordinea din LIGI, amicalele la coada.
 *
 * Selectoarele foloseau `LIGI_POPULARE` (9 ligi), deci competitii colectate precum Serie B sau
 * 2. Bundesliga nu puteau fi alese deloc din interfata.
 */
export function optiuniSelectorLigi(): { id: number; nume: string }[] {
  return [...LIGI]
    .sort((a, b) => rangLiga(a.id, a.nume) - rangLiga(b.id, b.nume))
    .map((l) => ({ id: l.id, nume: l.nume }));
}

/** Id-ul ligii Campionatul Mondial la API-Football (are doar placeholder gri → logo desenat de noi). */
export const ID_CUPA_MONDIALA = 1;

/**
 * Ligile pentru care API-Football serveste un PLACEHOLDER gri (scut gol) in loc de logo real.
 * Le tratam ca "fara logo" al sursei → afisam un logo propriu. Ex.: Campionatul Mondial (1).
 */
const LOGO_PLACEHOLDER = new Set<number>([ID_CUPA_MONDIALA]);

/** Logoul unei ligi de pe CDN-ul API-Football; {@code null} cand sursa are doar placeholder. */
export function logoLiga(id: number): string | null {
  if (LOGO_PLACEHOLDER.has(id)) {
    return null;
  }
  return `https://media.api-sports.io/football/leagues/${id}.png`;
}

/** Extrage id-ul ligii dintr-un URL de logo API-Football (`.../leagues/{id}.png`). */
export function idLigaDinLogo(url: string): number | null {
  const m = url.match(/\/leagues\/(\d+)\.png/);
  return m ? Number(m[1]) : null;
}

/** Id-ul efectiv al ligii: dat direct sau extras din URL-ul logoului. */
export function idLigaEfectiv(id: number | null | undefined, url?: string | null): number | null {
  return id ?? (url ? idLigaDinLogo(url) : null);
}

/** Un logo de ligă e "placeholder" daca id-ul (dat direct sau extras din URL) e in lista de placeholder. */
export function esteLogoPlaceholder(id: number | null | undefined, url?: string | null): boolean {
  const efectiv = idLigaEfectiv(id, url);
  return efectiv != null && LOGO_PLACEHOLDER.has(efectiv);
}
