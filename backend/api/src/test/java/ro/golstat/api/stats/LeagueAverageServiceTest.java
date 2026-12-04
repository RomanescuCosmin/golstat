package ro.golstat.api.stats;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.stats.goals.HalfMarkets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeagueAverageServiceTest {

    private static final double EPS = 1e-9;

    @Mock FixtureRepository fixtures;
    @InjectMocks LeagueAverageService service;

    private static GoalAverage avg(Double gazde, Double oaspeti) {
        return new GoalAverage() {
            @Override
            public Double getAvgGazde() {
                return gazde;
            }

            @Override
            public Double getAvgOaspeti() {
                return oaspeti;
            }
        };
    }

    @Test
    void usesRepositoryAveragesWhenPresent() {
        when(fixtures.avgGoals(anyLong(), anyInt(), any(), any())).thenReturn(avg(1.7, 1.2));
        LeagueAverages a = service.averages(39L, 2025);
        assertEquals(1.7, a.mediaLigaGazde(), EPS);
        assertEquals(1.2, a.mediaLigaOaspeti(), EPS);
    }

    @Test
    void fallsBackWhenNoTerminalMatches() {
        // avg peste zero randuri → getter-e null → fallback global (ex. CM la primul meci)
        when(fixtures.avgGoals(anyLong(), anyInt(), any(), any())).thenReturn(avg(null, null));
        LeagueAverages a = service.averages(1L, 2026);
        assertEquals(LeagueAverageService.DEFAULT_GAZDE, a.mediaLigaGazde(), EPS);
        assertEquals(LeagueAverageService.DEFAULT_OASPETI, a.mediaLigaOaspeti(), EPS);
    }

    @Test
    void pondereaR1_dinMeciurileCuPauza_trasaSpreGlobal() {
        when(fixtures.avgGoals(anyLong(), anyInt(), any(), any())).thenReturn(avg(1.5, 1.2));
        when(fixtures.goluriPauza(anyLong(), anyInt(), any(), any())).thenReturn(pauza(45L, 100L, 50L));
        // (50·0.45 + 50·0.4387) / 100
        assertEquals((0.45 + HalfMarkets.PONDERE_R1_GLOBALA) / 2, service.averages(39L, 2025).pondereRepriza1(), EPS);
    }

    @Test
    void pondereaR1_faraMeciuriCuPauza_esteGlobala() {
        when(fixtures.avgGoals(anyLong(), anyInt(), any(), any())).thenReturn(avg(1.5, 1.2));
        when(fixtures.goluriPauza(anyLong(), anyInt(), any(), any())).thenReturn(pauza(null, null, 0L));
        assertEquals(HalfMarkets.PONDERE_R1_GLOBALA, service.averages(39L, 2025).pondereRepriza1(), EPS);
    }

    private static GoluriPauzaAgregat pauza(Long pauza, Long fin, Long meciuri) {
        return new GoluriPauzaAgregat() {
            @Override
            public Long getGoluriPauza() {
                return pauza;
            }

            @Override
            public Long getGoluriFinal() {
                return fin;
            }

            @Override
            public Long getMeciuri() {
                return meciuri;
            }
        };
    }

    @Test
    void fallsBackOnPartialNull() {
        when(fixtures.avgGoals(anyLong(), anyInt(), any(), any())).thenReturn(avg(1.6, null));
        LeagueAverages a = service.averages(1L, 2026);
        assertEquals(1.6, a.mediaLigaGazde(), EPS);
        assertEquals(LeagueAverageService.DEFAULT_OASPETI, a.mediaLigaOaspeti(), EPS);
    }
}
