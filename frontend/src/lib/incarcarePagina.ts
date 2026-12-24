import { lazy, type ComponentType } from 'react';

const CHEIE = 'golstat.reincarcatDupaDeploy';

/**
 * Pagina încărcată la prima vizită. După un deploy nou, un tab vechi cere bucăți de cod care nu mai
 * există: reîncărcăm o singură dată pagina, ca să ia versiunea nouă.
 */
export function paginaLenesa<M>(incarca: () => Promise<M>, alege: (m: M) => ComponentType) {
  return lazy(() =>
    incarca().then(
      (m) => {
        sessionStorage.removeItem(CHEIE);
        return { default: alege(m) };
      },
      (e: unknown) => {
        if (!sessionStorage.getItem(CHEIE)) {
          sessionStorage.setItem(CHEIE, '1');
          window.location.reload();
          return new Promise<never>(() => undefined);
        }
        throw e;
      },
    ),
  );
}
