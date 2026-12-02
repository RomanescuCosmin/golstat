import { useGrowOnMount } from '../../hooks/useAnimatii';

/**
 * Culoarea unei probabilitati (bara, cifra, pastila), aceeasi scala in toata aplicatia.
 */
export function culoareProbabilitate(rata: number): { text: string; bara: string; pastila: string } {
  const procent = Number.isFinite(rata) ? rata * 100 : 0;
  // Sursa unica a scalei: >=70 verde, 50-69 galben spre portocaliu, sub 50 rosu aprins. Culorile vin direct
  // din variabilele CSS (valori arbitrare), ca sa nu depinda de o culoare noua din tailwind.config.
  if (procent >= 70) return { text: 'text-win', bara: 'bg-win', pastila: 'bg-win/15 text-win' };
  if (procent >= 50) {
    return {
      text: 'text-[rgb(var(--gs-mid))]',
      bara: 'bg-[rgb(var(--gs-mid))]',
      pastila: 'bg-[rgb(var(--gs-mid)/0.15)] text-[rgb(var(--gs-mid))]',
    };
  }
  return {
    text: 'text-[rgb(var(--gs-jos))]',
    bara: 'bg-[rgb(var(--gs-jos))]',
    pastila: 'bg-[rgb(var(--gs-jos)/0.15)] text-[rgb(var(--gs-jos))]',
  };
}

/**
 * Bară de probabilitate a unei piețe: umplere colorată după prag + marker la 50%.
 *
 * Fără istoric (`areIstoric={false}`) rămâne DOAR track gol — un progress bar plin fără date în
 * spate ar minți. Valorile ne-finite se tratează la fel ca 0.
 *
 * Nu se confundă cu `components/meciuri/BaraProbabilitate` (bara segmentată 1X2).
 */
export function BaraProbabilitatePiata({
  rata,
  areIstoric = true,
  varianta = 'model',
  className = '',
}: {
  rata: number;
  areIstoric?: boolean;
  /**
   * `model` = verde/galben/roșu după prag + marker la 50%, pe pagina de meci.
   * `sansa` = fara markerul de 50%, in lista de piete (culoarea urmeaza aceeasi scala).
   */
  varianta?: 'model' | 'sansa';
  className?: string;
}) {
  const montat = useGrowOnMount();
  const procent = Number.isFinite(rata) ? Math.max(0, Math.min(100, rata * 100)) : 0;
  const umplere = culoareProbabilitate(rata).bara;
  return (
    <div
      className={`relative h-3 flex-1 overflow-hidden rounded-full bg-ink2/10 dark:bg-ink2/15 ${className}`}
    >
      {areIstoric && (
        <div
          data-testid="umplere-bara"
          className={`h-full rounded-full transition-[width] duration-700 ease-out motion-reduce:transition-none ${umplere}`}
          style={{ width: montat ? `${procent}%` : '0%' }}
        />
      )}
      {varianta === 'model' && (
        <span className="absolute inset-y-0 left-1/2 w-px -translate-x-1/2 bg-ink2/30" aria-hidden />
      )}
    </div>
  );
}
