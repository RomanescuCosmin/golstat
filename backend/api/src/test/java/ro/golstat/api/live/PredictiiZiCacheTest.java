package ro.golstat.api.live;

import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.prediction.PredictieMeciDto;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.TeamRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PredictiiZiCacheTest {

    private static final LocalDate ZI = LocalDate.of(2026, 12, 24);

    private final FixtureRepository fixtures = mock(FixtureRepository.class);
    private final TeamRepository teams = mock(TeamRepository.class);
    private final PredictionService predictions = mock(PredictionService.class);
    private final AtomicLong nanos = new AtomicLong();

    private PredictiiZiCache cache(long secunde) {
        return new PredictiiZiCache(fixtures, teams, predictions, secunde, nanos::get, Runnable::run);
    }

    private static Fixture meci(long id) {
        Fixture f = new Fixture();
        f.setId(id);
        f.setHomeTeamId(1L);
        f.setAwayTeamId(2L);
        return f;
    }

    private static PredictieMeciDto predictie() {
        return mock(PredictieMeciDto.class);
    }

    @Test
    void oprit_calculeazaLaFiecareCerere() {
        List<Fixture> zi = List.of(meci(1));
        PredictiiZiCache c = cache(0);
        c.predictii(ZI, zi, Map.of());
        c.predictii(ZI, zi, Map.of());
        verify(predictions, times(2)).predictBatch(zi, Map.of());
        verify(fixtures, never()).findByDayAllLeagues(any(), any());
    }

    @Test
    void pornit_refolosestePredictiileSiCalculeazaDoarMeciurileNoi() {
        List<Fixture> initial = List.of(meci(1));
        PredictieMeciDto p1 = predictie();
        PredictieMeciDto p2 = predictie();
        when(fixtures.findByDayAllLeagues(any(), any())).thenReturn(initial);
        when(predictions.predictBatch(eq(initial), anyMap())).thenReturn(Map.of(1L, p1));
        PredictiiZiCache c = cache(300);

        assertThat(c.predictii(ZI, initial, Map.of())).containsEntry(1L, p1);
        assertThat(c.predictii(ZI, initial, Map.of())).containsEntry(1L, p1);
        verify(predictions, times(1)).predictBatch(any(), anyMap());

        Fixture nou = meci(2);
        when(predictions.predictBatch(eq(List.of(nou)), anyMap())).thenReturn(Map.of(2L, p2));
        assertThat(c.predictii(ZI, List.of(meci(1), nou), Map.of()))
                .containsEntry(1L, p1).containsEntry(2L, p2);
    }

    @Test
    void pornit_seRefaceDupaInterval() {
        List<Fixture> zi = List.of(meci(1));
        when(fixtures.findByDayAllLeagues(any(), any())).thenReturn(zi);
        when(predictions.predictBatch(any(), anyMap())).thenReturn(Map.of(1L, predictie()));
        PredictiiZiCache c = cache(300);
        c.predictii(ZI, zi, Map.of());
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(301));
        c.predictii(ZI, zi, Map.of());
        verify(predictions, times(2)).predictBatch(any(), anyMap());
    }

    @Test
    void preincalzire_calculeazaZiuaLipsa() {
        when(fixtures.findByDayAllLeagues(any(), any())).thenReturn(List.of());
        when(predictions.predictBatch(any(), anyMap())).thenReturn(Map.of());
        PredictiiZiCache c = cache(300);
        c.preincalzeste(ZI);
        c.preincalzeste(ZI);
        verify(fixtures, times(1)).findByDayAllLeagues(any(), any());
    }
}
