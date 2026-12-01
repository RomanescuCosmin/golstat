import { useEffect } from 'react';
import { useAuth } from '../../auth/AuthProvider';

export const DURATA_MESAJ_MS = 4000;

/**
 * Confirmarea scurta de dupa autentificare / deconectare. Regiunea live exista mereu in DOM, ca
 * cititoarele de ecran sa anunte textul cand apare.
 */
export function MesajAutentificare() {
  const { mesaj, inchideMesaj } = useAuth();

  useEffect(() => {
    if (!mesaj) return;
    const id = setTimeout(inchideMesaj, DURATA_MESAJ_MS);
    return () => clearTimeout(id);
  }, [mesaj, inchideMesaj]);

  return (
    <div
      role="status"
      aria-live="polite"
      className="pointer-events-none fixed inset-x-0 top-20 z-50 flex justify-center px-4"
    >
      {mesaj && (
        <div
          key={mesaj.cheie}
          className="pointer-events-auto flex items-center gap-3 rounded-card border border-line bg-card px-4 py-2.5 text-sm font-semibold text-ink shadow-card"
        >
          <span aria-hidden className="text-win">
            ✓
          </span>
          <span>{mesaj.text}</span>
          <button
            type="button"
            onClick={inchideMesaj}
            aria-label="Închide mesajul"
            className="text-lg leading-none text-ink2 transition hover:text-ink"
          >
            ×
          </button>
        </div>
      )}
    </div>
  );
}
