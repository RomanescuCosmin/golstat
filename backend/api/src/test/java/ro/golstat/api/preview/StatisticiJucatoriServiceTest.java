package ro.golstat.api.preview;

import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureLineupPlayer;
import ro.golstat.api.entity.FixturePlayerStats;
import ro.golstat.api.preview.StatisticiJucatoriDto.JucatorStatDto;
import ro.golstat.api.repository.FixtureLineupPlayerRepository;
import ro.golstat.api.repository.FixturePlayerStatsRepository;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.PlayerRepository;
import ro.golstat.common.GolstatConstants;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatisticiJucatoriServiceTest {

    private static final long GAZDE = 1L;
    private static final long OASPETI = 2L;
    private static final OffsetDateTime KICKOFF = OffsetDateTime.parse("2026-12-05T15:00:00Z");

    private final FixtureRepository fixtures = mock(FixtureRepository.class);
    private final FixturePlayerStatsRepository playerStats = mock(FixturePlayerStatsRepository.class);
    private final FixtureLineupPlayerRepository lineupPlayers = mock(FixtureLineupPlayerRepository.class);
    private final StatisticiJucatoriService service = new StatisticiJucatoriService(fixtures, playerStats,
            lineupPlayers, mock(PlayerRepository.class));

    @Test
    void mediiSiPraguri_peMeciurileJucate() {
        // suturi pe poarta 2,0,1 → medie 1, cu >=1 in 2 meciuri; faulturi 3,1,0 → medie 1.33, >=1 in 2, >=2 in 1
        JucatorStatDto j = StatisticiJucatoriService.statistica(7L, "Kane", "F", true, List.of(
                rand(90, 2, 3), rand(80, 0, 1), rand(70, 1, 0)));

        assertEquals(3, j.meciuri());
        assertEquals(80.0, j.minuteMedii(), 1e-9);
        assertEquals(1.0, j.suturiPoartaMedie(), 1e-9);
        assertEquals(2, j.cuSutPePoarta());
        assertEquals(1.33, j.faulturiMedie(), 1e-9);
        assertEquals(2, j.cuFault());
        assertEquals(1, j.cuDouaFaulturi());
    }

    @Test
    void valorileLipsaConteazaCaZero() {
        JucatorStatDto j = StatisticiJucatoriService.statistica(7L, null, null, false, List.of(rand(90, null, null)));

        assertEquals(0.0, j.suturiPoartaMedie(), 1e-9);
        assertEquals(0, j.cuSutPePoarta());
        assertEquals(0, j.cuFault());
    }

    @Test
    void filtre_acasaDeplasareSiDoarCompetitia() {
        Fixture meci = meci(100, 39L, GAZDE, OASPETI, 0);
        when(fixtures.findById(100L)).thenReturn(Optional.of(meci));
        // gazdele: 10 = acasa in campionat, 11 = in deplasare in campionat, 12 = acasa in cupa
        when(fixtures.findRecentForTeam(eq(GAZDE), any(), any(), any())).thenReturn(List.of(
                meci(10, 39L, GAZDE, 50, 3), meci(11, 39L, 51, GAZDE, 6), meci(12, 45L, GAZDE, 52, 9)));
        when(fixtures.findRecentForTeam(eq(OASPETI), any(), any(), any())).thenReturn(List.of());
        FixtureLineupPlayer p = new FixtureLineupPlayer();
        p.setPlayerId(7L);
        p.setIsSubstitute(false);
        when(lineupPlayers.findByFixtureIdAndTeamId(100L, GAZDE)).thenReturn(List.of(p));
        when(playerStats.meciuriJucate(anyLong(), any(), any())).thenReturn(List.of());

        service.pentruMeci(100L, false, false);
        verify(playerStats).meciuriJucate(eq(GAZDE), any(), eq(List.of(10L, 12L)));

        service.pentruMeci(100L, true, false);
        verify(playerStats).meciuriJucate(eq(GAZDE), any(), eq((Collection<Long>) List.of(10L)));

        service.pentruMeci(100L, false, true);
        verify(playerStats).meciuriJucate(eq(GAZDE), any(), eq(List.of(10L, 11L, 12L)));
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
        return f;
    }

    private static FixturePlayerStats rand(int minute, Integer suturiPoarta, Integer faulturi) {
        FixturePlayerStats s = new FixturePlayerStats();
        s.setMinutes(minute);
        s.setShotsOn(suturiPoarta);
        s.setFoulsCommitted(faulturi);
        return s;
    }
}
