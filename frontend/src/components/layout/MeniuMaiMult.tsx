import { useEffect, type ComponentType, type SVGProps } from 'react';
import { Link } from 'react-router-dom';
import { ThemeToggle } from '../ui/ThemeToggle';
import { ButonIcon } from '../ui/ButonIcon';
import { IconChevronRight, IconUser, IconX } from '../ui/icons';
import { CardPro } from './CardPro';
import { FUNCTII } from '../../config/functii';
import { IN_BARA_JOS, SECTIUNI } from './navigatie';

/** Foaia „Mai mult": sectiunile care nu incap in bara, ca lista de carduri mari, plus profilul si PRO. */
export function MeniuMaiMult({ onInchide, activa }: { onInchide: () => void; activa?: string }) {
  const restul = SECTIUNI.filter((s) => !IN_BARA_JOS.includes(s.eticheta));

  useEffect(() => {
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onInchide();
    document.addEventListener('keydown', esc);
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', esc);
      document.body.style.overflow = overflow;
    };
  }, [onInchide]);

  return (
    <div className="fixed inset-0 z-40" role="dialog" aria-modal="true" aria-label="Mai mult">
      <button
        type="button"
        aria-label="Închide meniul"
        onClick={onInchide}
        className="absolute inset-0 animate-fade-in bg-black/60"
      />
      <div
        className="pb-safe absolute inset-x-0 bottom-0 mx-auto max-h-[85vh] w-full max-w-[760px] animate-urcare overflow-y-auto overflow-x-hidden overscroll-contain rounded-t-[24px] border-t border-line bg-bg px-3 pt-2"
      >
        <div className="mx-auto mb-3 h-1.5 w-10 rounded-full bg-ink2/30" />
        <div className="mb-3 flex items-center justify-between px-1">
          <p className="text-lg font-extrabold text-ink">Mai mult</p>
          <div className="flex items-center gap-1">
            <ThemeToggle />
            <ButonIcon eticheta="Închide" onClick={onInchide}>
              <IconX width={20} height={20} />
            </ButonIcon>
          </div>
        </div>

        <ul className="grid gap-2 sm:grid-cols-2">
          {restul.map((s) => (
            <li key={s.eticheta}>
              <CardMeniu
                to={s.to}
                icon={s.icon}
                titlu={s.eticheta}
                descriere={s.descriere}
                activ={activa === s.eticheta}
                onClick={onInchide}
              />
            </li>
          ))}
          {FUNCTII.autentificare && (
            <li>
              <CardMeniu to="/profil" icon={IconUser} titlu="Profil" descriere="Contul tău și golstat PRO" onClick={onInchide} />
            </li>
          )}
        </ul>

        {FUNCTII.premium && (
          <div className="my-4">
            <CardPro compact />
          </div>
        )}
      </div>
    </div>
  );
}

function CardMeniu({
  to,
  icon: Icon,
  titlu,
  descriere,
  activ = false,
  onClick,
}: {
  to: string;
  icon: ComponentType<SVGProps<SVGSVGElement>>;
  titlu: string;
  descriere: string;
  activ?: boolean;
  onClick: () => void;
}) {
  return (
    <Link
      to={to}
      onClick={onClick}
      aria-current={activ ? 'page' : undefined}
      className={`flex min-h-[64px] items-center gap-3 rounded-card border px-3 py-2.5 transition active:scale-[0.99] ${
        activ ? 'border-primary/60 bg-primary/10' : 'border-line bg-card hover:border-ink2/40'
      }`}
    >
      <span
        className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl ${
          activ ? 'bg-primary text-onprimary' : 'bg-card2 text-primary'
        }`}
      >
        <Icon width={20} height={20} />
      </span>
      <span className="min-w-0 flex-1">
        <span className="block text-sm font-bold text-ink">{titlu}</span>
        <span className="block truncate text-xs text-ink2">{descriere}</span>
      </span>
      <IconChevronRight width={18} height={18} className="shrink-0 text-ink2" />
    </Link>
  );
}

/** Sertarul din stanga (ecran mare, din hamburger): toate sectiunile, profilul si PRO. */
export function MeniuLateral({ onInchide, activa }: { onInchide: () => void; activa?: string }) {
  useEffect(() => {
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onInchide();
    document.addEventListener('keydown', esc);
    // pagina din spate nu se mai deruleaza cat timp sertarul e deschis
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', esc);
      document.body.style.overflow = overflow;
    };
  }, [onInchide]);

  return (
    <div className="fixed inset-0 z-40 overflow-hidden" role="dialog" aria-modal="true" aria-label="Meniu">
      <button
        type="button"
        aria-label="Închide meniul"
        onClick={onInchide}
        className="absolute inset-0 animate-fade-in bg-black/60"
      />
      <div className="absolute inset-y-0 left-0 flex w-[440px] max-w-[92vw] animate-fade-in flex-col overflow-y-auto overflow-x-hidden overscroll-contain border-r border-line bg-bg px-4 pb-4 pt-3">
        <div className="mb-3 flex items-center justify-between px-1">
          <p className="text-lg font-extrabold text-ink">Meniu</p>
          <div className="flex items-center gap-1">
            <ThemeToggle />
            <ButonIcon eticheta="Închide" onClick={onInchide}>
              <IconX width={20} height={20} />
            </ButonIcon>
          </div>
        </div>
        <ul className="grid gap-2">
          {SECTIUNI.map((s) => (
            <li key={s.eticheta}>
              <CardMeniu
                to={s.to}
                icon={s.icon}
                titlu={s.eticheta}
                descriere={s.descriere}
                activ={activa === s.eticheta}
                onClick={onInchide}
              />
            </li>
          ))}
          {FUNCTII.autentificare && (
            <li>
              <CardMeniu to="/profil" icon={IconUser} titlu="Profil" descriere="Contul tău și golstat PRO" onClick={onInchide} />
            </li>
          )}
        </ul>
        {FUNCTII.premium && (
          <div className="mt-4">
            <CardPro compact />
          </div>
        )}
      </div>
    </div>
  );
}
