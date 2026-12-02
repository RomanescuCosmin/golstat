package ro.golstat.stats.goals;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.match.MatchContext;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.math.ScoreGrid;
import ro.golstat.stats.model.MatchSample;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HalfMarketsTest {

    private static final double EPS = 1e-9;

    /** Ferestre in care gazdele marcheaza / oaspetii primesc {@code lambdaGazde} si invers → exact acesti λ. */
    private static MatchPrediction meci(double lambdaGazde, double lambdaOaspeti, double s1) {
        return MatchGoalModel.predict(new MatchContext(new GoalStats(7, 0, 0, lambdaGazde, lambdaOaspeti),
                new GoalStats(7, 0, 0, lambdaOaspeti, lambdaGazde), s1));
    }

    @Test
    void pondereEchipe_golurileDeLaPauzaDinMeciurileCelorDouaEchipe() {
        // gazde: 1-0 (pauza 1-0) si 2-2 (pauza 0-1); oaspeti: 0-1 (pauza 0-0); meciul fara pauza nu conteaza
        List<MatchSample> gazde = List.of(
                new MatchSample(LocalDate.of(2026, 11, 1), true, 1, 0, 1, 0, null, null, true),
                new MatchSample(LocalDate.of(2026, 11, 8), true, 2, 2, 0, 1, null, null, true),
                new MatchSample(LocalDate.of(2026, 11, 15), true, 3, 0, 0, 0, null, null, false));
        List<MatchSample> oaspeti = List.of(
                new MatchSample(LocalDate.of(2026, 11, 2), false, 0, 1, 0, 0, null, null, true));

        // la pauza 1 + 1 + 0 = 2 goluri din 1 + 4 + 1 = 6
        assertEquals(2.0 / 6, HalfMarkets.pondereRepriza1Echipe(gazde, oaspeti), EPS);
        assertEquals(HalfMarkets.PONDERE_R1_GLOBALA, HalfMarkets.pondereRepriza1Echipe(List.of(), List.of()), EPS);
    }

    @Test
    void pondere_trasaSpreGlobalCuK50() {
        // 50 de meciuri, 45 goluri la pauza din 100: (50·0.45 + 50·0.4387) / 100
        assertEquals((0.45 + HalfMarkets.PONDERE_R1_GLOBALA) / 2, HalfMarkets.pondereRepriza1(45, 100, 50), EPS);
        assertEquals(HalfMarkets.PONDERE_R1_GLOBALA, HalfMarkets.pondereRepriza1(0, 0, 0), EPS);
        assertEquals(HalfMarkets.PONDERE_R1_GLOBALA, HalfMarkets.pondereRepriza1(0, 0, 12), EPS);
    }

    @Test
    void splitDinLambdaMeciului_exemplu() {
        // λ = 1.5 + 1.1 = 2.6, s1 = 0.44 → λR1 = 1.144, λR2 = 1.456
        HalfMarkets.HalfMarketStats r = HalfMarkets.din(meci(1.5, 1.1, 0.44));

        assertEquals(1 - Math.exp(-1.144), r.goalInFirstHalfRate(), EPS);
        assertEquals(1 - Math.exp(-1.456), r.goalInSecondHalfRate(), EPS);
        assertEquals(CalibrareGoluri.productie(CalibrareGoluri.R1_PESTE_15, 1 - Math.exp(-1.144) * 2.144), r.over15FirstHalfRate(), EPS);
        assertEquals(CalibrareGoluri.productie(CalibrareGoluri.R2_PESTE_15, 1 - Math.exp(-1.456) * 2.456), r.over15SecondHalfRate(), EPS);
        assertEquals(ScoreGrid.independent(0.66, 0.484, MatchGoalModel.MAX_GOALS).draw(), r.htDrawRate(), EPS);
    }

    @Test
    void pauzaSauFinalEgal_exempluNumeric() {
        // toate 0.5: P(egal R1) = e^-1·I0(1) = 0.4657596, P(egal final) = e^-2·I0(2) = 0.3085083,
        // P(pauza ∪ final) = 0.4657596 + 0.3085083 − 0.4657596² = 0.5573359
        assertEquals(0.5573359, HalfMarkets.egalPauzaSauFinal(0.5, 0.5, 0.5, 0.5), 1e-6);
    }

    @Test
    void pauzaSauFinalEgal_includereExcludere() {
        double g1 = 0.66, o1 = 0.484, g2 = 0.84, o2 = 0.616;
        int max = MatchGoalModel.MAX_GOALS;
        double pauza = ScoreGrid.independent(g1, o1, max).draw();
        double finalEgal = ScoreGrid.independent(g1 + g2, o1 + o2, 2 * max).draw();
        double r2 = ScoreGrid.independent(g2, o2, max).draw();
        assertEquals(pauza + finalEgal - pauza * r2, HalfMarkets.egalPauzaSauFinal(g1, o1, g2, o2), 1e-6);
        assertEquals(pauza, HalfMarkets.egalPauzaSauFinal(g1, o1, 0, 0), 1e-9);
        // prima repriza fara goluri → egal sigur la pauza
        assertEquals(1.0, HalfMarkets.egalPauzaSauFinal(0, 0, g2, o2), 1e-9);
    }

    @Test
    void pauzaSauFinalEgal_dinPredictie_intrePauzaSiUnu() {
        MatchPrediction p = meci(1.5, 1.1, 0.44);
        HalfMarkets.HalfMarketStats r = HalfMarkets.din(p);
        double brut = HalfMarkets.egalPauzaSauFinal(0.66, 0.484, 0.84, 0.616);
        assertEquals(CalibrareGoluri.PAUZA_SAU_FINAL.aplica(brut), r.htOrFtDrawRate(), EPS);
        assertTrue(r.htOrFtDrawRate() >= r.htDrawRate());
        assertTrue(r.htOrFtDrawRate() >= p.sansaEgal());
        assertTrue(r.htOrFtDrawRate() < 1);
    }

    @Test
    void repriza_niciodataPesteMeci_peOGrilaDeLambda() {
        for (double lg = 0.05; lg <= 4.0; lg += 0.2) {
            for (double lo = 0.05; lo <= 4.0; lo += 0.2) {
                for (double s1 : new double[]{0.38, HalfMarkets.PONDERE_R1_GLOBALA, 0.53}) {
                    MatchPrediction p = meci(lg, lo, s1);
                    HalfMarkets.HalfMarketStats r = HalfMarkets.din(p);
                    double peste05 = p.linie(0.5).overRate();
                    double peste15 = p.linie(1.5).overRate();
                    String la = lg + "/" + lo + "/" + s1;
                    assertTrue(r.goalInFirstHalfRate() <= peste05 + EPS, la);
                    assertTrue(r.goalInSecondHalfRate() <= peste05 + EPS, la);
                    assertTrue(r.over15FirstHalfRate() <= peste15 + EPS, la);
                    assertTrue(r.over15SecondHalfRate() <= peste15 + EPS, la);
                    assertTrue(r.over15FirstHalfRate() <= r.goalInFirstHalfRate() + EPS, la);
                    assertTrue(r.over15SecondHalfRate() <= r.goalInSecondHalfRate() + EPS, la);
                }
            }
        }
    }

    @Test
    void esantionul_suntFerestreleMeciului() {
        GoalStats sapte = new GoalStats(7, 0, 0, 1.2, 1.0);
        MatchPrediction p = MatchGoalModel.predict(new MatchContext(sapte, new GoalStats(5, 0, 0, 1.0, 1.3)));
        assertEquals(12, HalfMarkets.din(p).sampleSize());
    }
}
