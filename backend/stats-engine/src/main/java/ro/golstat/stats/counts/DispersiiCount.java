package ro.golstat.stats.counts;

/**
 * Dispersiile Negative Binomial ale pietelor numarabile pentru o liga (estimate cu {@link DispersieLiga}).
 * {@link #IMPLICITE} = estimarile globale pe istoricul colectat (noiembrie 2026), folosite cand nici istoricul
 * global nu are destule meciuri. La cartonasele unei echipe nu apare supra-dispersie (r maxim ≈ Poisson).
 */
public record DispersiiCount(double cornereEchipa, double cornereTotal, double cartonase, double cartonaseEchipa) {

    public static final DispersiiCount IMPLICITE = new DispersiiCount(8.4, 42, 34, DispersieMomente.R_MAX);
}
