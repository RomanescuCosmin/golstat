package ro.golstat.api.stats;

import ro.golstat.stats.goals.HalfMarkets;

/**
 * Mediile de goluri ale ligii, rezolvate (cu fallback global aplicat) — tinta shrinkage-ului din
 * {@code MatchGoalModel}. Separate gazde/oaspeti ca sa prinda avantajul de teren.
 * {@code pondereRepriza1} = partea golurilor marcata in prima repriza (deja trasa spre global).
 */
public record LeagueAverages(double mediaLigaGazde, double mediaLigaOaspeti, double pondereRepriza1) {

    public LeagueAverages(double mediaLigaGazde, double mediaLigaOaspeti) {
        this(mediaLigaGazde, mediaLigaOaspeti, HalfMarkets.PONDERE_R1_GLOBALA);
    }
}
