import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, getPrevizualizare, previzualizareDinCache, type FiltruCompetitie, type FiltruLocatie } from '../api/client';
import type { PrevizualizareMeciDto } from '../api/types';
import { FormaEchipe } from '../components/previzualizare/FormaEchipe';
import { ClasamentMeci } from '../components/previzualizare/ClasamentMeci';
import { HeaderMeci } from '../components/previzualizare/HeaderMeci';
import { IntalniriDirecte } from '../components/previzualizare/IntalniriDirecte';
import { ProbabilitateRezultat } from '../components/previzualizare/ProbabilitateRezultat';
import { SectiuneStatistici } from '../components/previzualizare/SectiuneStatistici';
import { StatisticiCheie } from '../components/previzualizare/StatisticiCheie';
import { EchipaDeStart } from '../components/lineup/EchipaDeStart';
import {
  citesteFiltruCompetitie,
  citesteFiltruLocatie,
  salveazaFiltruCompetitie,
  salveazaFiltruLocatie,
} from '../lib/filtruCompetitie';
import { PageLayout } from '../components/layout/PageLayout';
import { Card } from '../components/ui/Card';
import { EmptyState } from '../components/ui/EmptyState';
import { ErrorState } from '../components/ui/ErrorState';
import { Skeleton, SkeletonCard } from '../components/ui/Skeleton';
import { Taburi, type Tab } from '../components/ui/Taburi';
import { IconCalendar, IconChart, IconShield, IconStar, IconTrophy } from '../components/ui/icons';

const TABURI: Tab[] = [
  { id: 'prezentare', eticheta: 'Prezentare', icon: <IconStar width={16} height={16} /> },
  { id: 'statistici', eticheta: 'Statistici', icon: <IconChart width={16} height={16} /> },
  { id: 'rezultate', eticheta: 'Rezultate', icon: <IconCalendar width={16} height={16} /> },
  { id: 'clasament', eticheta: 'Clasament', icon: <IconTrophy width={16} height={16} /> },
  { id: 'echipe', eticheta: 'Echipe probabile', icon: <IconShield width={16} height={16} /> },
];

export function PrevizualizarePage() {
  const { fixtureId } = useParams<{ fixtureId: string }>();
  const id = Number(fixtureId);

  const [date, setDate] = useState<PrevizualizareMeciDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [eroare, setEroare] = useState<ApiError | null>(null);
  const [incercare, setIncercare] = useState(0);
  const [tab, setTab] = useState<string>('prezentare');
  const [competitie, setCompetitie] = useState<FiltruCompetitie>(citesteFiltruCompetitie);
  const [locatie, setLocatie] = useState<FiltruLocatie>(citesteFiltruLocatie);

  // alt meci: nu lasam pe ecran datele celui vechi cat se incarca (pastrarea lor e doar pentru filtrul de competitie)
  useEffect(() => {
    setDate(null);
  }, [id]);

  useEffect(() => {
    if (!Number.isInteger(id) || id <= 0) {
      setEroare(new ApiError(0, 'Meci invalid', 'Identificatorul meciului nu este valid.'));
      setLoading(false);
      return;
    }
    let anulat = false;
    // ultima previzualizare a meciului apare imediat; cea proaspătă o înlocuiește (sau arată 404 dacă a început)
    const pastrat = previzualizareDinCache(id, competitie, locatie);
    if (pastrat) setDate(pastrat);
    setLoading(!pastrat);
    setEroare(null);
    getPrevizualizare(id, competitie, locatie)
      .then((rezultat) => {
        if (!anulat) setDate(rezultat);
      })
      .catch((e: unknown) => {
        if (!anulat) {
          setDate(null);
          setEroare(e instanceof ApiError ? e : new ApiError(0, 'Eroare neașteptată', String(e)));
        }
      })
      .finally(() => {
        if (!anulat) setLoading(false);
      });
    return () => {
      anulat = true;
    };
  }, [id, incercare, competitie, locatie]);

  function schimbaCompetitie(valoare: FiltruCompetitie) {
    salveazaFiltruCompetitie(valoare);
    setCompetitie(valoare);
  }

  function schimbaLocatie(valoare: FiltruLocatie) {
    salveazaFiltruLocatie(valoare);
    setLocatie(valoare);
  }

  return (
    <PageLayout>
      <nav className="mb-4 flex items-center gap-1.5 text-sm text-ink2" aria-label="Breadcrumb">
        <Link to="/" className="font-medium hover:text-primary">
          Meciuri
        </Link>
        <span aria-hidden>›</span>
        <span className="font-semibold text-ink">Previzualizare meci</span>
      </nav>

      {loading && !date && (
        <div className="space-y-4" role="status" aria-label="Se încarcă">
          <Card className="p-5">
            <div className="flex items-center justify-between gap-4">
              <Skeleton className="h-12 w-12 shrink-0 rounded-full" />
              <div className="flex flex-1 flex-col items-center gap-2">
                <Skeleton className="h-4 w-48" />
                <Skeleton className="h-3 w-28" />
              </div>
              <Skeleton className="h-12 w-12 shrink-0 rounded-full" />
            </div>
            <Skeleton className="mt-5 h-3 w-full" />
          </Card>
          <SkeletonCard randuri={4} />
          <SkeletonCard randuri={3} />
        </div>
      )}

      {!loading && eroare && (
        <Card>
          {eroare.status === 404 ? (
            <div className="flex flex-col items-center gap-3 py-2">
              <ErrorState
                titlu="Meciul nu are predicție"
                mesaj="Predicțiile există doar pentru meciuri viitoare. Dacă meciul e în desfășurare sau s-a jucat, vezi desfășurarea lui."
              />
              <Link
                to={`/meci/${id}/centru`}
                className="rounded-lg bg-primary px-4 py-2 text-sm font-semibold text-onprimary transition hover:opacity-90"
              >
                Vezi desfășurarea meciului
              </Link>
            </div>
          ) : (
            <ErrorState
              titlu={eroare.title}
              mesaj={eroare.detail ?? eroare.message}
              onRetry={() => setIncercare((n) => n + 1)}
            />
          )}
        </Card>
      )}

      {!eroare && date && (
        <div className={`space-y-5 transition-opacity ${loading ? 'opacity-60' : ''}`} aria-busy={loading}>
          <HeaderMeci predictie={date.predictie} />

          <Taburi taburi={TABURI} activ={tab} onSchimba={setTab} />

          <div key={tab} className="animate-fade-in space-y-5">
            {tab === 'prezentare' && (
              <>
                <ProbabilitateRezultat predictie={date.predictie} />
                <StatisticiCheie
                  gazde={date.predictie.echipaGazde}
                  oaspeti={date.predictie.echipaOaspeti}
                  statistici={date.statisticiCheie}
                  formaGazde={date.formaGazde}
                  formaOaspeti={date.formaOaspeti}
                />
              </>
            )}

            {tab === 'rezultate' && (
              <div className="grid gap-5 xl:grid-cols-[3fr_2fr]">
                <FormaEchipe
                  gazde={date.predictie.echipaGazde}
                  oaspeti={date.predictie.echipaOaspeti}
                  formaGazde={date.formaGazde}
                  formaOaspeti={date.formaOaspeti}
                />
                <IntalniriDirecte intalniri={date.intalniriDirecte} />
              </div>
            )}

            {tab === 'clasament' &&
              (date.leagueId != null && date.sezon != null ? (
                <ClasamentMeci leagueId={date.leagueId} sezon={date.sezon} gazdeId={date.predictie.echipaGazde.id}
                  oaspetiId={date.predictie.echipaOaspeti.id} />
              ) : (
                <Card className="p-5">
                  <EmptyState titlu="Fără clasament" mesaj="Nu știm competiția acestui meci." />
                </Card>
              ))}

            {tab === 'echipe' &&
              (date.echipeDeStart != null ? (
                <EchipaDeStart
                  echipe={date.echipeDeStart}
                  gazde={date.predictie.echipaGazde}
                  oaspeti={date.predictie.echipaOaspeti}
                />
              ) : (
                <Card className="p-5">
                  <h2 className="text-base font-bold text-ink">Echipe probabile</h2>
                  <EmptyState
                    titlu="Formații indisponibile"
                    mesaj="Echipele probabile nu au fost încă anunțate pentru acest meci."
                  />
                </Card>
              ))}

            {tab === 'statistici' && (
              <SectiuneStatistici
                statistici={date.statistici}
                gazde={date.predictie.echipaGazde}
                oaspeti={date.predictie.echipaOaspeti}
                formaGazde={date.formaGazde}
                formaOaspeti={date.formaOaspeti}
                arbitru={date.arbitru}
                competitie={competitie}
                onCompetitie={schimbaCompetitie}
                locatie={locatie}
                onLocatie={schimbaLocatie}
                numaratoare={date.numaratoare}
                fixtureId={id}
              />
            )}
          </div>
        </div>
      )}
    </PageLayout>
  );
}
