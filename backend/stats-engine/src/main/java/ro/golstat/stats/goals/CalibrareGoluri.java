package ro.golstat.stats.goals;

/**
 * Calibrarea Platt a pietelor de goluri: {@code p' = σ(a·logit(p) + b)}, cate o pereche (a, b) pe piata.
 *
 * <p>Coeficientii sunt potriviti pe toate meciurile de campionat evaluate (2010, pana la 2026-11-30) peste
 * probabilitatile brute ale modelului de meci. Refacere: {@code BacktestVarianteGoluriTest}
 * ({@code GOLSTAT_BACKTEST=1}) scrie in raport, la PARAMETRI ALESI, „Platt pe toate meciurile (COMB …)” si
 * „(HS split s1 …)”; valorile de acolo se copiaza aici. Se refac si cand se schimba modelul brut (K, FACTOR, RHO).
 */
public final class CalibrareGoluri {

    public record Platt(double a, double b) {

        public double aplica(double p) {
            return 1.0 / (1.0 + Math.exp(-(a * logit(p) + b)));
        }
    }

    /** Peste 0.5, 1.5, 2.5, 3.5, 4.5 goluri (index = linia - 0.5). */
    static final Platt[] PESTE = {
            new Platt(0.4868, 1.5491),
            new Platt(0.5396, 0.7034),
            new Platt(0.6301, 0.1701),
            new Platt(0.5506, -0.2405),
            new Platt(0.5324, -0.6045)};
    public static final Platt GG = new Platt(0.4712, 0.1320);
    public static final Platt EGAL = new Platt(0.1745, -1.0726);
    /**
     * „Pauza sau final egal” (backtest 2026-12-01, BacktestCatANimeritTest): Poisson-ul brut promitea in medie
     * 2.8 puncte prea mult pe a doua jumatate a sezonului. Potrivit pe prima jumatate cronologica (04-06 .. 10-10),
     * pe a doua bias-ul scade la −1.5 si skill-ul fata de rata ligii creste de la +1.6% la +2.0%. Mereu activ.
     */
    public static final Platt PAUZA_SAU_FINAL = new Platt(0.5355, -0.0523);
    public static final Platt R1_PESTE_15 = new Platt(0.8080, -0.0845);
    public static final Platt R2_PESTE_15 = new Platt(0.4787, 0.0509);

    /**
     * Platt pe peste 0.5–4.5, GG si R1/R2 peste 1.5 e OPRIT (backtest 2026-12-01, BacktestVariante2Test): potrivit
     * doar pe meciurile anterioare, coeficientii variaza mult de la o luna la alta si pe meciurile noi ies mai prost
     * decat modelul fara calibrare. Se reporneste cand exista cel putin un sezon intreg de date. Egalul ramane calibrat.
     */
    public static final boolean ACTIVA = false;

    /** Linia „peste {@code k + 0.5}” in productie: Platt doar daca {@link #ACTIVA}. */
    public static double pesteProductie(int k, double p) {
        return ACTIVA ? peste(k, p) : p;
    }

    public static double productie(Platt platt, double p) {
        return ACTIVA ? platt.aplica(p) : p;
    }

    /** Liniile calibrate: peste {@code k + 0.5} goluri, k = 0..{@value #LINII_CALIBRATE}-1. */
    public static final int LINII_CALIBRATE = 5;

    /** Probabilitatile extreme se taie ca logit-ul sa ramana finit (aceeasi taiere ca in backtest). */
    private static final double MARGINE = 1e-4;

    private CalibrareGoluri() {
    }

    /** Calibrarea liniei „peste {@code k + 0.5} goluri”. */
    public static double peste(int k, double p) {
        return PESTE[k].aplica(p);
    }

    static double logit(double p) {
        double q = Math.max(MARGINE, Math.min(1 - MARGINE, p));
        return Math.log(q / (1 - q));
    }
}
