import { useEffect } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { ContainerNotificariGol } from '../live/NotificareGol';
import { BaraNavigareJos } from './BaraNavigareJos';
import { HeaderAplicatie } from './HeaderAplicatie';
import { LATIME_COLOANA } from './navigatie';

/**
 * Scheletul aplicatiei: acelasi header, aceleasi carduri si aceeasi bara de navigare jos pe toate ecranele.
 * Telefon/tableta: coloana centrata. Ecran mare: continut pe toata pagina, plus hamburgerul din header.
 */
export function AppShell() {
  const { pathname } = useLocation();

  useEffect(() => {
    window.scrollTo?.({ top: 0 });
  }, [pathname]);

  return (
    <div className="min-h-screen bg-bg text-ink">
      <HeaderAplicatie />
      <main className={`pb-bara-jos mx-auto w-full ${LATIME_COLOANA} px-3 pt-4 sm:px-4 lg:px-8 lg:pt-6`}>
        <Outlet />
      </main>
      <BaraNavigareJos />

      {/* Notificari de gol pentru meciurile echipelor favorite (global, peste tot continutul). */}
      <ContainerNotificariGol />
    </div>
  );
}
