import type { Perioada } from '../api/client';

/** Data locală ISO (YYYY-MM-DD), decalată cu `zile`. */
export function dataIso(zile = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + zile);
  const z = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${z(d.getMonth() + 1)}-${z(d.getDate())}`;
}

/** Perioada implicită a paginii Piețe: azi + următoarele două zile. */
export function perioadaImplicita(): Perioada {
  return { de: dataIso(), pana: dataIso(2) };
}
