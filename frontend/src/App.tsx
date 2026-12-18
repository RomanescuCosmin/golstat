import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { FUNCTII } from './config/functii';
import { ThemeProvider } from './theme/ThemeProvider';
import { AuthProvider } from './auth/AuthProvider';
import { AutentificareModal } from './components/autentificare/AutentificareModal';
import { MesajAutentificare } from './components/autentificare/MesajAutentificare';
import type { LinkEmail } from './lib/linkEmail';
import { AppShell } from './components/layout/AppShell';
import { MeciuriPage } from './pages/MeciuriPage';
import { PrevizualizarePage } from './pages/PrevizualizarePage';
import { MatchCenterPage } from './pages/MatchCenterPage';
import { TeamPage } from './pages/TeamPage';
import { LivePage } from './pages/LivePage';
import { FavoritePage } from './pages/FavoritePage';
import { ProgramPage } from './pages/ProgramPage';
import { CompetitiePage } from './pages/CompetitiePage';
import { StatisticiPage } from './pages/StatisticiPage';
import { PietePage } from './pages/PietePage';
import { JucatorPage } from './pages/JucatorPage';
import { EchipePage } from './pages/EchipePage';
import { JucatoriPage } from './pages/JucatoriPage';
import { StiriPage } from './pages/StiriPage';
import { SetariPage } from './pages/SetariPage';
import { ProfilPage } from './pages/ProfilPage';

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
