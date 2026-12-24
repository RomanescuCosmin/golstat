/**
 * Ultimul răspuns bun al câtorva GET-uri (lista zilei, piețele, pagina meciului), păstrat în memorie și în
 * localStorage. Pagina îl arată imediat, inclusiv la prima încărcare după redeschiderea site-ului, apoi îl
 * înlocuiește cu răspunsul proaspăt (stale-while-revalidate). Cererile identice aflate în zbor se unesc.
 */

const PREFIX = 'golstat.raspuns:';
/** cale → momentul salvării; ține evidența fără să citim răspunsurile mari. */
const CHEIE_INDEX = 'golstat.raspunsuri';
const VARSTA_MAXIMA_MS = 12 * 60 * 60 * 1000;
const MAX_INTRARI = 12;
/** Piețele au ~1,2 MB; peste prag nu mai persistăm (rămân doar în memorie). */
const MAX_CARACTERE = 2_500_000;

interface Intrare<T> {
  la: number;
  date: T;
}

const memorie = new Map<string, Intrare<unknown>>();
const MAX_IN_MEMORIE = 24;
const inZbor = new Map<string, Promise<unknown>>();

function citesteIndex(): Record<string, number> {
  try {
    return (JSON.parse(localStorage.getItem(CHEIE_INDEX) ?? '{}') as Record<string, number>) ?? {};
  } catch {
    return {};
  }
}

function scrieIndex(index: Record<string, number>) {
  try {
    localStorage.setItem(CHEIE_INDEX, JSON.stringify(index));
  } catch {
    /* ignorat */
  }
}

function sterge(cale: string) {
  memorie.delete(cale);
  try {
    localStorage.removeItem(PREFIX + cale);
    const index = citesteIndex();
    delete index[cale];
    scrieIndex(index);
  } catch {
    /* ignorat */
  }
}

function citesteStocat<T>(cale: string): Intrare<T> | null {
  try {
    const brut = localStorage.getItem(PREFIX + cale);
    if (!brut) return null;
    const intrare = JSON.parse(brut) as Intrare<T>;
    return typeof intrare?.la === 'number' ? intrare : null;
  } catch {
    return null;
  }
}

/** Păstrează doar cele mai noi `ramase` intrări. */
function elibereaza(index: Record<string, number>, ramase: number) {
  const vechi = Object.entries(index)
    .sort((a, b) => a[1] - b[1])
    .slice(0, Math.max(0, Object.keys(index).length - ramase));
  for (const [cale] of vechi) {
    localStorage.removeItem(PREFIX + cale);
    delete index[cale];
  }
}

function scrieStocat(cale: string, intrare: Intrare<unknown>) {
  let text: string;
  try {
    text = JSON.stringify(intrare);
  } catch {
    return;
  }
  if (text.length > MAX_CARACTERE) return;
  try {
    const index = citesteIndex();
    delete index[cale];
    elibereaza(index, MAX_INTRARI - 1);
    try {
      localStorage.setItem(PREFIX + cale, text);
    } catch {
      // cota depășită: mai facem loc o dată, altfel rămâne doar în memorie
      elibereaza(index, Math.floor(MAX_INTRARI / 3));
      localStorage.setItem(PREFIX + cale, text);
    }
    index[cale] = intrare.la;
    scrieIndex(index);
  } catch {
    /* localStorage indisponibil sau plin */
  }
}

/** Ultimul răspuns păstrat pentru `cale`, dacă nu e prea vechi. */
export function dinCache<T>(cale: string): T | null {
  const intrare = (memorie.get(cale) as Intrare<T> | undefined) ?? citesteStocat<T>(cale);
  if (!intrare) return null;
  if (Date.now() - intrare.la > VARSTA_MAXIMA_MS) {
    sterge(cale);
    return null;
  }
  memorie.set(cale, intrare);
  return intrare.date;
}

/** Aduce `cale` prin `aduce`, păstrează răspunsul și unește cererile identice simultane. */
export function cuCache<T>(cale: string, aduce: () => Promise<T>): Promise<T> {
  const existent = inZbor.get(cale) as Promise<T> | undefined;
  if (existent) return existent;
  const p = aduce()
    .then((date) => {
      const intrare = { la: Date.now(), date };
      memorie.delete(cale);
      memorie.set(cale, intrare);
      if (memorie.size > MAX_IN_MEMORIE) memorie.delete(memorie.keys().next().value as string);
      scrieStocat(cale, intrare);
      return date;
    })
    .finally(() => {
      inZbor.delete(cale);
    });
  inZbor.set(cale, p);
  return p;
}

/** Doar pentru teste: memoria modulului supraviețuiește între teste. */
export function golesteCacheRaspunsuri() {
  memorie.clear();
  inZbor.clear();
}
