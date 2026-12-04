package ro.golstat.api.stats;

import org.springframework.stereotype.Service;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.common.GolstatConstants;
import ro.golstat.stats.goals.HalfMarkets;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Media golurilor unei ligi/sezon ("MediaLiga" din model), din meciurile TERMINALE deja ingerate.
 * Cand liga n-are inca meciuri terminale (ex. Campionatul Mondial la primul meci) cade pe un
 * fallback global. Se misca lent — apelantul poate cache-ui.
 */
@Service
public class LeagueAverageService {

    private static final List<String> TERMINAL = List.of(
            GolstatConstants.FixtureStatus.FINISHED,
            GolstatConstants.FixtureStatus.FINISHED_AET,
            GolstatConstants.FixtureStatus.FINISHED_PEN
    );

    /** Medii tipice de fotbal (usor peste 1 gol/echipa), gazdele marcheaza mai mult ca oaspetii. */
    static final double DEFAULT_GAZDE = 1.45;
    static final double DEFAULT_OASPETI = 1.15;

    private final FixtureRepository fixtures;

    public LeagueAverageService(FixtureRepository fixtures) {
        this.fixtures = fixtures;
    }

    /** Mediile din meciurile jucate PANA ACUM (pagini de statistici „la zi"). */
    public LeagueAverages averages(Long leagueId, Integer season) {
        return averages(leagueId, season, OffsetDateTime.now());
    }

    /** Mediile din meciurile terminate inainte de {@code before} — la un meci, kickoff-ul lui (fara informatie din viitor). */
    public LeagueAverages averages(Long leagueId, Integer season, OffsetDateTime before) {
        if (leagueId == null || season == null) {
            return new LeagueAverages(DEFAULT_GAZDE, DEFAULT_OASPETI);
        }
        GoalAverage agg = fixtures.avgGoals(leagueId, season, TERMINAL, before);
        double gazde = value(agg != null ? agg.getAvgGazde() : null, DEFAULT_GAZDE);
        double oaspeti = value(agg != null ? agg.getAvgOaspeti() : null, DEFAULT_OASPETI);
        return new LeagueAverages(gazde, oaspeti, pondereRepriza1(leagueId, season, before));
    }

    private double pondereRepriza1(long leagueId, int season, OffsetDateTime before) {
        GoluriPauzaAgregat p = fixtures.goluriPauza(leagueId, season, TERMINAL, before);
        if (p == null || p.getMeciuri() == null || p.getGoluriPauza() == null || p.getGoluriFinal() == null) {
            return HalfMarkets.PONDERE_R1_GLOBALA;
        }
        return HalfMarkets.pondereRepriza1(p.getGoluriPauza(), p.getGoluriFinal(), p.getMeciuri());
    }

    private static double value(Double v, double fallback) {
        return v != null ? v : fallback;
    }
}
