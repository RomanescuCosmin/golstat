package ro.golstat.stats.math;

/**
 * Asteptarea unei echipe doar din cele doua ferestre, FARA media ligii (decizia utilizatorului, 2026-12-01):
 * media dintre ce face echipa si ce primeste adversarul. Daca o fereastra e goala conteaza doar cealalta;
 * ambele goale → 0 (piata nu se afiseaza, esantionul e 0).
 */
public final class MediaEchipe {

    private MediaEchipe() {
    }

    public static double din(double facute, int nEchipa, double primiteAdversar, int nAdversar) {
        if (nEchipa > 0 && nAdversar > 0) {
            return (facute + primiteAdversar) / 2.0;
        }
        if (nEchipa > 0) {
            return facute;
        }
        return nAdversar > 0 ? primiteAdversar : 0.0;
    }
}
