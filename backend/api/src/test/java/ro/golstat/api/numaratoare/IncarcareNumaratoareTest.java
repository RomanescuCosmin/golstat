package ro.golstat.api.numaratoare;

import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.FixtureTeamHalfStatsRepository;
import ro.golstat.api.repository.FixtureTeamStatsRepository;
import ro.golstat.common.GolstatConstants;
import ro.golstat.stats.numaratoare.Numaratoare;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** La cupele nationale numaratoarea ia ultimele meciuri din orice competitie; la campionate, liga+sezonul. */
class IncarcareNumaratoareTest {

    private static final long DFB_POKAL = 81L;
    private static final long BUNDESLIGA = 78L;
    private static final long FRANKFURT = 87L;
    private static final long DORTMUND = 92L;
    private static final OffsetDateTime KICKOFF = OffsetDateTime.parse("2026-12-02T19:45:00Z");

    private final FixtureRepository fixtures = mock(FixtureRepository.class);
    private final FixtureTeamStatsRepository teamStats = mock(FixtureTeamStatsRepository.class);
    private final FixtureTeamHalfStatsRepository halfStats = mock(FixtureTeamHalfStatsRepository.class);

    @Test
    void cupaNationala_numaraMeciurileDinToateCompetitiile() {
        // Frankfurt: 1 meci de cupa + 4 de campionat in istoricul recent
        List<Fixture> istoric = List.of(
                meci(1, BUNDESLIGA, FRANKFURT, 10, 1),
                meci(2, BUNDESLIGA, FRANKFURT, 11, 8),
                meci(3, DFB_POKAL, 12, FRANKFURT, 15),
                meci(4, BUNDESLIGA, FRANKFURT, 13, 22),
                meci(5, BUNDESLIGA, FRANKFURT, 14, 29));
        when(fixtures.findRecentForTeam(anyLong(), any(), any(), any())).thenReturn(istoric);
        when(teamStats.findByFixtureIdIn(any())).thenReturn(List.<FixtureTeamStats>of());
        when(halfStats.findByFixtureIdIn(any())).thenReturn(List.<FixtureTeamHalfStats>of());

        NumaratoareMeci n = IncarcareNumaratoare.pentruMeci(fixtures, teamStats, halfStats,
                meci(100, DFB_POKAL, FRANKFURT, DORTMUND, 0), Numaratoare.Mod.LOCATIE);

        // GA = Frankfurt acasa: cele 4 meciuri de campionat, nu doar cupa
        assertEquals(4, n.rezultat(ro.golstat.api.piete.CodPiata.GOLURI_PESTE, 0.5).seturi().get(0).total());
    }

    @Test
    void campionat_ramanePeLigaSiSezon_siCupeleNationaleSuntRecunoscute() {
        assertTrue(IncarcareNumaratoare.esteCupaNationala(DFB_POKAL));
        assertEquals(false, IncarcareNumaratoare.esteCupaNationala(BUNDESLIGA));
        when(fixtures.findRecentForTeamInLeagueSeason(anyLong(), anyLong(), anyInt(), any(), any(), any()))
                .thenReturn(List.of());
        when(teamStats.findByFixtureIdIn(any())).thenReturn(List.of());

        NumaratoareMeci n = IncarcareNumaratoare.pentruMeci(fixtures, teamStats, halfStats,
                meci(100, BUNDESLIGA, FRANKFURT, DORTMUND, 0), Numaratoare.Mod.LOCATIE);

        assertEquals(0, n.rezultat(ro.golstat.api.piete.CodPiata.GOLURI_PESTE, 0.5).total());
    }

    private static Fixture meci(long id, long liga, long gazde, long oaspeti, int zileInUrma) {
        Fixture f = new Fixture();
        f.setId(id);
        f.setLeagueId(liga);
        f.setSeasonYear(2026);
        f.setHomeTeamId(gazde);
        f.setAwayTeamId(oaspeti);
        f.setKickoff(KICKOFF.minusDays(zileInUrma));
        f.setStatusShort(zileInUrma == 0 ? GolstatConstants.FixtureStatus.NOT_STARTED
                : GolstatConstants.FixtureStatus.FINISHED);
        f.setGoalsHome(2);
        f.setGoalsAway(1);
        f.setScoreHtHome(1);
        f.setScoreHtAway(0);
        return f;
    }
}
