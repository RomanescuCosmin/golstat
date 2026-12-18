import { useEffect, useId, useRef, useState } from 'react';
import type { NumaratoareDto } from '../../api/types';
import {
  DESCRIERE_SET,
  areAvertismente,
  textAvertismente,
  textEsantion,
  textNumaratoare,
} from '../../lib/numaratoare';

/**
 * Numărătoarea reală de sub procent, scurt („12/14"), cu ⚠ când un set are sub 7 meciuri, sub 5 din 7 sau
 * procentul diferă mult de numărătoare. Click deschide detaliul pe seturile filtrului
 * ales, în cuvinte („gazdele acasă 6/7 · oaspeții în deplasare 6/7”). Poate sta într-un
 * link (rândul din /piete): click-ul nu navighează.
 */
export function BadgeNumaratoare({ numaratoare: n, className = '' }: { numaratoare: NumaratoareDto; className?: string }) {
  const [deschis, setDeschis] = useState(false);
  const ref = useRef<HTMLSpanElement>(null);
  const id = useId();
  const avertisment = areAvertismente(n);
  const esantion = textEsantion(n);
  const avertismente = textAvertismente(n);

  useEffect(() => {
    if (!deschis) return;
    const inchide = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setDeschis(false);
    };
    const tasta = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setDeschis(false);
    };
    document.addEventListener('mousedown', inchide);
    document.addEventListener('keydown', tasta);
    return () => {
      document.removeEventListener('mousedown', inchide);
      document.removeEventListener('keydown', tasta);
    };
  }, [deschis]);

  return (
    <span ref={ref} className={`relative inline-flex ${className}`}>
      <button
        type="button"
        aria-expanded={deschis}
        aria-controls={id}
        aria-label={`Numărătoare ${textNumaratoare(n)}${avertisment ? ', cu avertismente' : ''}`}
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          setDeschis((d) => !d);
        }}
        className="inline-flex items-center gap-1 whitespace-nowrap text-[11px] font-semibold tabular-nums text-ink2 hover:text-ink"
      >
        {textNumaratoare(n)}
        {avertisment && (
          <span aria-hidden="true" className="text-draw">
            ⚠
          </span>
        )}
      </button>
      {deschis && (
        <span
          id={id}
          role="dialog"
          className="absolute right-0 top-full z-20 mt-1.5 block w-72 rounded-input border border-line bg-card p-3.5 text-left text-xs font-normal text-ink shadow-card"
          onClick={(e) => {
            e.preventDefault();
            e.stopPropagation();
          }}
        >
          <span className="flex items-baseline justify-between gap-2">
            <span className="text-[11px] font-medium uppercase tracking-wide text-ink2">Numărătoare</span>
            <span className="text-sm font-semibold tabular-nums">
              {n.reusite}/{n.total}
              {n.procent != null && (
                <span className="ml-1.5 text-xs font-normal text-ink2">{Math.round(n.procent * 100)}%</span>
              )}
            </span>
          </span>
          {esantion && <span className="mt-0.5 block text-[11px] text-ink2">{esantion}</span>}
          <span className="mt-3 block space-y-2">
            {n.seturi.map((s) => (
              <span key={s.set} className="block">
                <span className="flex justify-between gap-2">
                  <span className="first-letter:uppercase">{DESCRIERE_SET[s.set]}</span>
                  <span className="font-semibold tabular-nums">
                    {s.reusite}/{s.total}
                  </span>
                </span>
                <span className="mt-1 block h-1 overflow-hidden rounded-full bg-line" aria-hidden="true">
                  <span
                    className="block h-full rounded-full bg-ink2"
                    style={{ width: `${s.total > 0 ? (s.reusite / s.total) * 100 : 0}%` }}
                  />
                </span>
              </span>
            ))}
          </span>
          {avertismente.length > 0 && (
            <span className="mt-2 block space-y-0.5 border-t border-line pt-2">
              {avertismente.map((a) => (
                <span key={a} className="block">
                  <span aria-hidden="true" className="text-draw">
                    ⚠{' '}
                  </span>
                  {a}
                </span>
              ))}
            </span>
          )}
          <span className="mt-2 block text-[11px] text-ink2">
            Ultimele 7 meciuri ale {n.seturi.length === 1 ? 'echipei' : 'fiecărei echipe'}, după filtrele alese (competiție și teren).
          </span>
        </span>
      )}
    </span>
  );
}
