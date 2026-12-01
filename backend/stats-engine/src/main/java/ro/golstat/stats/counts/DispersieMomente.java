package ro.golstat.stats.counts;

/**
 * Estimatorul dispersiei {@code r} a unei Negative Binomial prin metoda momentelor, pe reziduurile unui model
 * (asteptarea λ prezisa vs valoarea reala y, din meciuri deja jucate):
 *
 * <pre>
 *   E(y − λ)² = λ + λ²/r   ⇒   r = Σλ² / (Σ(y − λ)² − Σλ)
 * </pre>
 *
 * Fara supra-dispersie (Σ(y − λ)² ≤ Σλ) cade pe {@link #R_MAX} — practic Poisson. Acumulator mutabil.
 */
public final class DispersieMomente {

    public static final double R_MIN = 1;
    public static final double R_MAX = 500;

    private double sumaLambda;
    private double sumaLambda2;
    private double sumaReziduu2;
    private int n;

    public void adauga(double lambda, double y) {
        sumaLambda += lambda;
        sumaLambda2 += lambda * lambda;
        sumaReziduu2 += (y - lambda) * (y - lambda);
        n++;
    }

    public int n() {
        return n;
    }

    public double r() {
        double exces = sumaReziduu2 - sumaLambda;
        return exces <= 0 ? R_MAX : Math.max(R_MIN, Math.min(R_MAX, sumaLambda2 / exces));
    }
}
