package ro.golstat.stats.goals;

import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.math.Poisson;
import ro.golstat.stats.math.ScoreGrid;
import ro.golstat.stats.math.Shrinkage;
import ro.golstat.stats.model.MatchSample;

import java.util.List;

/**
 * Pietele pe REPRIZE, derivate din λ-ul meciului (backtest 2026-11-30, varianta „HS split”):
 * {@code λR1 = s1·λ}, {@code λR2 = (1 − s1)·λ} pe fiecare echipa, unde {@code s1} = ponderea golurilor din
 * prima repriza in meciurile celor doua echipe ({@link #pondereRepriza1Echipe}; fara liga din 2026-12-01).
 * Peste 1.5 pe repriza trece prin {@link CalibrareGoluri} (Platt oprit momentan); „gol in repriza” ramane Poisson.
 * Nicio repriza nu poate avea o sansa mai mare decat meciul intreg pe aceeasi linie.
 */
public final class HalfMarkets {

    /** Ponderea golurilor din R1 pe toate meciurile terminate cu pauza cunoscuta (4290, la 2026-11-30). */
    public static final double PONDERE_R1_GLOBALA = 0.4387;

    /** Constanta de incredere pentru ponderea ligii (in meciuri). */
    public static final double K_PONDERE = 50;

    private HalfMarkets() {
    }

    /**
     * {@code s1} al ligii: {@code goluriPauza / goluriFinal} pe cele {@code meciuri} cu pauza cunoscuta,
     * tras spre {@link #PONDERE_R1_GLOBALA} cu {@link #K_PONDERE}.
     */
    public static double pondereRepriza1(double goluriPauza, double goluriFinal, long meciuri) {
        if (meciuri <= 0) {
            return PONDERE_R1_GLOBALA;
        }
        double liga = goluriFinal > 0 ? goluriPauza / goluriFinal : PONDERE_R1_GLOBALA;
        return Shrinkage.toward(liga, meciuri, PONDERE_R1_GLOBALA, K_PONDERE);
    }

    /**
     * {@code s1} doar din meciurile celor doua echipe (fara liga, 2026-12-01): golurile de la pauza / golurile
     * finale, pe meciurile cu pauza cunoscuta din ambele ferestre. Fara goluri → {@link #PONDERE_R1_GLOBALA}.
     */
    @SafeVarargs
    public static double pondereRepriza1Echipe(List<MatchSample>... ferestre) {
        int pauza = 0;
        int finalul = 0;
        for (List<MatchSample> fereastra : ferestre) {
            for (MatchSample m : fereastra) {
                if (m.htKnown()) {
                    pauza += m.goalsForHt() + m.goalsAgainstHt();
                    finalul += m.goalsFor() + m.goalsAgainst();
                }
            }
        }
        return finalul > 0 ? (double) pauza / finalul : PONDERE_R1_GLOBALA;
    }

    public static HalfMarketStats din(MatchPrediction p) {
        double s1 = p.pondereRepriza1();
        double gazdeR1 = s1 * p.lambdaGazde();
        double oaspetiR1 = s1 * p.lambdaOaspeti();
        double r1 = gazdeR1 + oaspetiR1;
        double r2 = (1 - s1) * (p.lambdaGazde() + p.lambdaOaspeti());

        double[] meci = MatchGoalModel.coadaCalibrata(p.lambdaGazde(), p.lambdaOaspeti());
        double golR1 = Math.min(Poisson.probabilityOver(r1, 0.5), meci[0]);
        double golR2 = Math.min(Poisson.probabilityOver(r2, 0.5), meci[0]);
        double peste15R1 = min(CalibrareGoluri.productie(CalibrareGoluri.R1_PESTE_15, Poisson.probabilityOver(r1, 1.5)), meci[1], golR1);
        double peste15R2 = min(CalibrareGoluri.productie(CalibrareGoluri.R2_PESTE_15, Poisson.probabilityOver(r2, 1.5)), meci[1], golR2);
        double egalPauza = ScoreGrid.independent(gazdeR1, oaspetiR1, MatchGoalModel.MAX_GOALS).draw();
        // nu poate fi sub niciuna din cele doua parti ale sale
        double pauzaSauFinal = Math.max(CalibrareGoluri.PAUZA_SAU_FINAL.aplica(egalPauzaSauFinal(gazdeR1, oaspetiR1,
                (1 - s1) * p.lambdaGazde(), (1 - s1) * p.lambdaOaspeti())), Math.max(egalPauza, p.sansaEgal()));

        return new HalfMarketStats(p.esantionGazde() + p.esantionOaspeti(),
                egalPauza, golR1, golR2, peste15R1, peste15R2, pauzaSauFinal);
    }

    /**
     * P(egal la pauza SAU egal la final), reprizele Poisson independente:
     * {@code P(D1 = 0) + Σ_{d≠0} P(D1 = d)·P(D2 = −d)}, D = diferenta gazde − oaspeti pe repriza.
     */
    public static double egalPauzaSauFinal(double gazdeR1, double oaspetiR1, double gazdeR2, double oaspetiR2) {
        int m = MatchGoalModel.MAX_GOALS;
        double[] d1 = diferenta(gazdeR1, oaspetiR1, m);
        double[] d2 = diferenta(gazdeR2, oaspetiR2, m);
        double p = d1[m];
        for (int d = 1; d <= m; d++) {
            p += d1[m + d] * d2[m - d] + d1[m - d] * d2[m + d];
        }
        return Math.min(1.0, p);
    }

    /** {@code [d + max]} = P(gazde − oaspeti = d) pe o repriza. */
    private static double[] diferenta(double gazde, double oaspeti, int max) {
        double[] out = new double[2 * max + 1];
        for (int i = 0; i <= max; i++) {
            double pi = Poisson.pmf(gazde, i);
            for (int j = 0; j <= max; j++) {
                out[i - j + max] += pi * Poisson.pmf(oaspeti, j);
            }
        }
        return out;
    }

    private static double min(double a, double b, double c) {
        return Math.min(a, Math.min(b, c));
    }

    /** Ratele finale (0..1) ale pietelor pe reprize; {@code sampleSize} = meciuri in ambele ferestre. */
    public record HalfMarketStats(
            int sampleSize,
            double htDrawRate,
            double goalInFirstHalfRate,
            double goalInSecondHalfRate,
            double over15FirstHalfRate,
            double over15SecondHalfRate,
            double htOrFtDrawRate
    ) {
        public boolean hasData() {
            return sampleSize > 0;
        }
    }
}
