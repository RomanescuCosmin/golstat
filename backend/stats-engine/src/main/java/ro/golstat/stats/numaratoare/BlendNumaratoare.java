package ro.golstat.stats.numaratoare;

/**
 * Amestecul aprobat de utilizator intre modelul aplicatiei si numaratoare, doar pe pietele unde backtest-ul
 * a aratat castig: {@code p = w·p_model + (1−w)·reusite/meciuri} (fara rata ligii din 2026-12-01; inainte
 * numaratoarea era trasa spre frecventa pariului in liga, {@link #c10}). Restul pietelor raman pe model.
 */
public final class BlendNumaratoare {

    public static final int K = 10;
    /** Sub atatea meciuri de liga cu datele pietei, rata ligii e prea zgomotoasa — ramane modelul. */
    public static final int MIN_MECIURI_LIGA = 20;

    public enum Tip {
        CORNERE_GAZDE(0.75),
        CORNERE_OASPETI(0.75),
        CARTONASE_TOTAL(0.75);

        private final double pondereModel;

        Tip(double pondereModel) {
            this.pondereModel = pondereModel;
        }

        public double pondereModel() {
            return pondereModel;
        }
    }

    private BlendNumaratoare() {
    }

    public static double c10(int reusite, int total, double rataLigii) {
        return (reusite + K * rataLigii) / (total + K);
    }

    /**
     * Varianta din aplicatie, FARA rata ligii (2026-12-01): {@code p = w·p_model + (1−w)·reusite/meciuri}.
     * Fara meciuri numarate ramane modelul.
     */
    public static double aplica(Tip tip, double pModel, int reusite, int total) {
        if (total <= 0) {
            return pModel;
        }
        double w = tip.pondereModel();
        return w * pModel + (1 - w) * reusite / (double) total;
    }

    /** Varianta istorica, cu numaratoarea trasa spre rata ligii ({@link #c10}); ramasa pentru backtest-uri. */
    public static double aplica(Tip tip, double pModel, int reusite, int total, double rataLigii) {
        double w = tip.pondereModel();
        return w * pModel + (1 - w) * c10(reusite, total, rataLigii);
    }
}
