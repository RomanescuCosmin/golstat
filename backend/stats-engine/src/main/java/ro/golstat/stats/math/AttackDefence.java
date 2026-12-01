package ro.golstat.stats.math;

/**
 * Asteptarea unei echipe dintr-o piata numarabila, din ce face ea si ce primeste adversarul, ancorata pe
 * media ligii pe LOCATIA ferestrei ({@code medie}: gazdele acasa se compara cu media gazdelor). Doua forme:
 *
 * <pre>
 *   multiplicativ:  λ = medie × shrink(facute / medie, K) × shrink(primite adversar / medie, K)
 *   aditiv:         λ = (nE·facute + nA·primite adversar + K·medie) / (nE + nA + K)
 * </pre>
 *
 * {@code shrink} = {@link Shrinkage} spre 1.0 (esantion mic ⇒ factor ≈ 1 ⇒ media ligii). Forma aditiva trage
 * media celor doua ferestre spre media ligii ca si cum liga ar avea K meciuri in plus.
 */
public final class AttackDefence {

    /** K-ul istoric (faulturi): forma echipelor cantareste cel mai mult. */
    public static final double K = 3;

    private AttackDefence() {
    }

    /** Factorul multiplicativ (λ = medie × factor). */
    public static double factor(double medie, double facute, int nEchipa, double primiteAdversar, int nAdversar,
                                double k) {
        if (medie <= 0) {
            return 1.0;
        }
        double atac = Shrinkage.toward(facute / medie, nEchipa, 1.0, k);
        double slabiciune = Shrinkage.toward(primiteAdversar / medie, nAdversar, 1.0, k);
        return atac * slabiciune;
    }

    /** λ in forma aditiva. */
    public static double aditiv(double medie, double facute, int nEchipa, double primiteAdversar, int nAdversar,
                                double k) {
        double numitor = nEchipa + nAdversar + k;
        if (numitor <= 0) {
            return medie;
        }
        return (nEchipa * facute + nAdversar * primiteAdversar + k * medie) / numitor;
    }
}
