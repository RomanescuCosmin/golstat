import { paginaLenesa } from './lib/incarcarePagina';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { FUNCTII } from './config/functii';
import { ThemeProvider } from './theme/ThemeProvider';
import { AuthProvider } from './auth/AuthProvider';
import { AutentificareModal } from './components/autentificare/AutentificareModal';
import { MesajAutentificare } from './components/autentificare/MesajAutentificare';
import type { LinkEmail } from './lib/linkEmail';
import { AppShell } from './components/layout/AppShell';
import { MeciuriPage } from './pages/MeciuriPage';

// pagina de start vine in pachetul principal; restul se incarca la prima vizita (sau in fundal, vezi preincarcare)
const PrevizualizarePage = paginaLenesa(() => import('./pages/PrevizualizarePage'), (m) => m.PrevizualizarePage);
const MatchCenterPage = paginaLenesa(() => import('./pages/MatchCenterPage'), (m) => m.MatchCenterPage);
const TeamPage = paginaLenesa(() => import('./pages/TeamPage'), (m) => m.TeamPage);
const LivePage = paginaLenesa(() => import('./pages/LivePage'), (m) => m.LivePage);
const FavoritePage = paginaLenesa(() => import('./pages/FavoritePage'), (m) => m.FavoritePage);
const ProgramPage = paginaLenesa(() => import('./pages/ProgramPage'), (m) => m.ProgramPage);
const CompetitiePage = paginaLenesa(() => import('./pages/CompetitiePage'), (m) => m.CompetitiePage);
const StatisticiPage = paginaLenesa(() => import('./pages/StatisticiPage'), (m) => m.StatisticiPage);
const PietePage = paginaLenesa(() => import('./pages/PietePage'), (m) => m.PietePage);
const JucatorPage = paginaLenesa(() => import('./pages/JucatorPage'), (m) => m.JucatorPage);
const EchipePage = paginaLenesa(() => import('./pages/EchipePage'), (m) => m.EchipePage);
const JucatoriPage = paginaLenesa(() => import('./pages/JucatoriPage'), (m) => m.JucatoriPage);
const StiriPage = paginaLenesa(() => import('./pages/StiriPage'), (m) => m.StiriPage);
const SetariPage = paginaLenesa(() => import('./pages/SetariPage'), (m) => m.SetariPage);
const ProfilPage = paginaLenesa(() => import('./pages/ProfilPage'), (m) => m.ProfilPage);

export function App({ linkEmail = null }: { linkEmail?: LinkEmail }) {
  return (
    <ThemeProvider>
      <AuthProvider linkEmail={linkEmail}>
        <BrowserRouter>
          {FUNCTII.autentificare && <AutentificareModal />}
          {FUNCTII.autentificare && <MesajAutentificare />}
          <Routes>
            <Route element={<AppShell />}>
              <Route path="/" element={<MeciuriPage />} />
              <Route path="/meci/:fixtureId" element={<PrevizualizarePage />} />
              <Route path="/meci/:fixtureId/centru" element={<MatchCenterPage />} />
              <Route path="/echipa/:teamId" element={<TeamPage />} />
              <Route path="/competitie/:leagueId" element={<CompetitiePage />} />
              <Route path="/statistici" element={<StatisticiPage />} />
              <Route path="/piete" element={<PietePage />} />
              <Route path="/echipe" element={<EchipePage />} />
              <Route path="/jucatori" element={FUNCTII.jucatori ? <JucatoriPage /> : <Navigate to="/" replace />} />
              <Route path="/jucator/:playerId" element={FUNCTII.jucatori ? <JucatorPage /> : <Navigate to="/" replace />} />
              <Route path="/program" element={<ProgramPage />} />
              <Route path="/live" element={<LivePage />} />
              <Route path="/favorite" element={<FavoritePage />} />
              <Route path="/stiri" element={FUNCTII.stiri ? <StiriPage /> : <Navigate to="/" replace />} />
              <Route path="/setari" element={<SetariPage />} />
              <Route path="/profil" element={FUNCTII.autentificare ? <ProfilPage /> : <Navigate to="/" replace />} />
            </Route>
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </ThemeProvider>
  );
}
