import { getMeciuriZi, getPieteZile } from '../api/client';
import { citesteFiltruCompetitie, citesteFiltruLocatie } from './filtruCompetitie';
import { toISODataLocala } from './format';
import { perioadaImplicita } from './perioadaPiete';

const INTARZIERE_MS = 1500;

/**
 * După pornire, cât browserul e liber: aduce lista de azi și implicitul paginii Piețe (le păstrează
 * cacheRaspunsuri, deci pagina le arată imediat) și descarcă în fundal codul paginilor des deschise.
 * Pagina pe care ești deja își aduce singură datele; nu le cerem de două ori.
 */
export function preincarcaDupaPornire(cale: string = window.location.pathname) {
  const conexiune = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection;
  if (conexiune?.saveData) return;

  const ruleaza = () => {
    if (cale !== '/') getMeciuriZi(toISODataLocala(new Date())).catch(() => undefined);
    if (cale !== '/piete') {
      getPieteZile(3, citesteFiltruCompetitie(), perioadaImplicita(), citesteFiltruLocatie()).catch(() => undefined);
    }
    void import('../pages/PietePage').catch(() => undefined);
    void import('../pages/PrevizualizarePage').catch(() => undefined);
  };

  const w = window as Window & { requestIdleCallback?: (cb: () => void, o?: { timeout: number }) => number };
  setTimeout(() => {
    if (w.requestIdleCallback) w.requestIdleCallback(ruleaza, { timeout: 3000 });
    else ruleaza();
  }, INTARZIERE_MS);
}
