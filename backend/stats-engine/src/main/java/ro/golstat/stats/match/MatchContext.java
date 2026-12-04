package ro.golstat.stats.match;

import ro.golstat.stats.goals.GoalStats;
import ro.golstat.stats.goals.HalfMarkets;

/**
 * Intrarea modelului de meci (gazde vs. oaspeti): forma gazdelor pe ultimele meciuri de ACASA si a
 * oaspetilor pe ultimele din DEPLASARE si ponderea golurilor din repriza 1 in meciurile lor (imparte λ-ul
 * meciului pe reprize). Fara media ligii (2026-12-01). Numerele le pregateste stratul {@code api}.
 */
public record MatchContext(
        GoalStats formaGazde,
        GoalStats formaOaspeti,
        double pondereRepriza1
) {
    /** Fara date pe reprize: ponderea globala. */
    public MatchContext(GoalStats formaGazde, GoalStats formaOaspeti) {
        this(formaGazde, formaOaspeti, HalfMarkets.PONDERE_R1_GLOBALA);
    }
}
