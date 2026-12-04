package ro.golstat.stats.market;

/**
 * Plasa de siguranta dupa modele: o submultime de evenimente nu poate fi mai probabila decat multimea
 * (gol in repriza 1 ≤ gol in meci, golurile unei echipe ≤ golurile meciului) si P(peste x) nu poate creste
 * cu linia. Modelele separate (reprize, echipe) pot incalca asta prin rotunjiri sau ajustari diferite.
 */
public final class Consistenta {

    private Consistenta() {
    }

    public static double plafon(double p, double maxim) {
        return Math.min(p, maxim);
    }

    /** {@code peste[i]} = P(peste linia i), liniile crescatoare; intoarce o copie necrescatoare. */
    public static double[] monoton(double[] peste) {
        double[] out = peste.clone();
        for (int i = 1; i < out.length; i++) {
            if (out[i] > out[i - 1]) {
                out[i] = out[i - 1];
            }
        }
        return out;
    }
}
