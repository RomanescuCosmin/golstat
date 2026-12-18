import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ButonIcon } from '../ui/ButonIcon';
import { IconArrowLeft, IconMeniu, IconSearch, IconX } from '../ui/icons';
import { MingeGolStat } from '../ui/MingeGolStat';
import { Cautare } from './Cautare';
import { ContUtilizator } from './ContUtilizator';
import { FUNCTII } from '../../config/functii';
import { MeniuLateral } from './MeniuMaiMult';
import { antetRuta, LATIME_COLOANA, sectiuneActiva } from './navigatie';

/**
 * Header-ul aplicatiei, acelasi pe toate ecranele: hamburger (doar ecran mare), marca (sau „inapoi" pe
 * paginile de detaliu), titlul sectiunii, cautare si cont, aliniate la latimea continutului.
 */
export function HeaderAplicatie() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const { titlu, detaliu } = antetRuta(pathname);
  const [cautare, setCautare] = useState(false);
  const [meniu, setMeniu] = useState(false);

  useEffect(() => {
    setCautare(false);
    setMeniu(false);
  }, [pathname]);

  return (
    <>
      <header className="sticky top-0 z-30 border-b border-line bg-bg/90 backdrop-blur-md">
        <div className={`relative mx-auto flex h-14 w-full ${LATIME_COLOANA} items-center gap-1 px-2 sm:px-3`}>
          {/* pe ecran mare navigarea e in sertarul din stanga; pe telefon e bara de jos */}
          <ButonIcon
            eticheta="Meniu"
            onClick={() => setMeniu(true)}
            aria-expanded={meniu}
            className="hidden text-ink lg:flex"
          >
            <IconMeniu width={22} height={22} />
          </ButonIcon>
          {detaliu ? (
            <ButonIcon eticheta="Înapoi" onClick={() => navigate(-1)} className="text-ink">
              <IconArrowLeft width={22} height={22} />
            </ButonIcon>
          ) : null}
          {/* mingea + wordmark-ul duc acasa; pe paginile de detaliu mingea face loc butonului „inapoi" */}
          <Link to="/" aria-label="golstat — acasă" className="group flex min-w-0 flex-1 items-center gap-1">
            {!detaliu && (
              <span className="flex h-10 w-10 shrink-0 items-center justify-center">
                <MingeGolStat
                  size={30}
                  className="transition-transform duration-200 group-hover:rotate-[16deg] motion-reduce:transition-none"
                />
              </span>
            )}
            <span className="min-w-0 px-1">
              <span className="block truncate text-[17px] font-extrabold leading-tight text-ink">{titlu}</span>
              <span className="block text-[10px] font-bold uppercase leading-tight tracking-[0.14em]">
                <span className="text-primary">gol</span>
                <span className="text-ink2">stat</span>
              </span>
            </span>
          </Link>
          <ButonIcon eticheta="Caută" onClick={() => setCautare(true)}>
            <IconSearch width={20} height={20} />
          </ButonIcon>
          {FUNCTII.autentificare && (
            <span className="ml-1">
              <ContUtilizator />
            </span>
          )}

          {cautare && (
            <div className="absolute inset-0 z-40 flex items-center gap-2 bg-bg px-3">
              <div className="min-w-0 flex-1">
                <Cautare plin onAles={() => setCautare(false)} />
              </div>
              <ButonIcon eticheta="Închide căutarea" onClick={() => setCautare(false)}>
                <IconX width={20} height={20} />
              </ButonIcon>
            </div>
          )}
        </div>
      </header>
      {/* in afara header-ului: backdrop-blur-ul lui ar limita elementul fixed la cutia header-ului */}
      {meniu && <MeniuLateral onInchide={() => setMeniu(false)} activa={sectiuneActiva(pathname)?.eticheta} />}
    </>
  );
}
