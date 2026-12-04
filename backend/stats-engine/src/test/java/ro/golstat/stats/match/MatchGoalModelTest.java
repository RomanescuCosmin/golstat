package ro.golstat.stats.match;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.goals.CalibrareGoluri;
import ro.golstat.stats.goals.GoalStats;
import ro.golstat.stats.math.ScoreGrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchGoalModelTest {

    private static final double EPS = 1e-9;

    /** GoalStats in care conteaza doar avgGoalsFor/avgGoalsAgainst/sampleSize (ratele nu intra in model). */
    private static GoalStats form(int n, double avgFor, double avgAgainst) {
        return new GoalStats(n, 0, 0, avgFor, avgAgainst);
    }

    private static MatchPrediction exemplu() {
        return MatchGoalModel.predict(new MatchContext(form(7, 2.0, 0.9), form(7, 1.4, 1.8)));
    }

    @Test
    void lambda_doarDinCeleDouaEchipe_faraMediaLigii() {
        MatchPrediction p = exemplu();

        // gazde marcate acasa 2.0, oaspeti primite in deplasare 1.8 → λGazde = 1.9
        // oaspeti marcate in deplasare 1.4, gazde primite acasa 0.9 → λOaspeti = 1.15
        assertEquals(1.9, p.lambdaGazde(), EPS);
        assertEquals(1.15, p.lambdaOaspeti(), EPS);
        assertTrue(p.sansaGazde() > p.sansaOaspeti(), "gazda favorita");
        assertEquals(7, p.esantionGazde());
    }

    @Test
    void oFereastraGoala_conteazaDoarCealaltaEchipa() {
        MatchPrediction p = MatchGoalModel.predict(new MatchContext(form(0, 0, 0), form(7, 1.4, 1.8)));
        assertEquals(1.8, p.lambdaGazde(), EPS);
        assertEquals(1.4, p.lambdaOaspeti(), EPS);
    }

    @Test
    void procentele_suntGrilaPoissonIndependentaCalibrata() {
        MatchPrediction p = exemplu();
        // RHO = 0 → grila e Poisson-ul dublu independent
        ScoreGrid grid = ScoreGrid.independent(p.lambdaGazde(), p.lambdaOaspeti(), MatchGoalModel.MAX_GOALS);
        assertEquals(grid.probabilityOverTotal(2.5),
                ScoreGrid.dixonColes(p.lambdaGazde(), p.lambdaOaspeti(), MatchGoalModel.RHO, MatchGoalModel.MAX_GOALS)
                        .probabilityOverTotal(2.5), EPS);

        // coada modelului include si masa taiata de grila (> 10 goluri / echipa, ~1e-5)
        assertEquals(CalibrareGoluri.pesteProductie(2, grid.probabilityOverTotal(2.5)), p.linie(2.5).overRate(), 1e-5);
        assertEquals(CalibrareGoluri.pesteProductie(0, grid.probabilityOverTotal(0.5)), p.linie(0.5).overRate(), 1e-5);
        assertEquals(CalibrareGoluri.EGAL.aplica(grid.draw()), p.sansaEgal(), EPS);
        assertEquals(Math.min(CalibrareGoluri.productie(CalibrareGoluri.GG, grid.btts()), p.linie(1.5).overRate()), p.btts(), 1e-6);
    }

    @Test
    void oneXtwo_egalCalibrat_restulImpartitProportional() {
        MatchPrediction p = exemplu();
        ScoreGrid grid = ScoreGrid.independent(p.lambdaGazde(), p.lambdaOaspeti(), MatchGoalModel.MAX_GOALS);

        assertEquals(1.0, p.sansaGazde() + p.sansaEgal() + p.sansaOaspeti(), EPS);
        assertEquals(grid.homeWin() / grid.awayWin(), p.sansaGazde() / p.sansaOaspeti(), 1e-9);
    }

    @Test
    void distributiaTotalului_coerentaCuLiniileCalibrate() {
        MatchPrediction p = exemplu();
        double[] d = MatchGoalModel.distributieTotal(p, 6);

        assertEquals(8, d.length, "0..6 goluri + „7 sau mai multe”");
        double suma = 0;
        for (double x : d) {
            assertTrue(x >= 0);
            suma += x;
        }
        assertEquals(1.0, suma, EPS);
        assertEquals(1 - p.linie(0.5).overRate(), d[0], EPS);
        assertEquals(p.linie(0.5).overRate() - p.linie(3.5).overRate(), d[1] + d[2] + d[3], EPS);
        assertEquals(p.linie(4.5).overRate(), d[5] + d[6] + d[7], EPS);
    }

    @Test
    void ambeleFerestreGoale_lambdaLaPodea() {
        MatchPrediction p = MatchGoalModel.predict(new MatchContext(form(0, 0, 0), form(0, 0, 0)));

        assertEquals(MatchGoalModel.LAMBDA_MINIM, p.lambdaGazde(), EPS);
        assertEquals(MatchGoalModel.LAMBDA_MINIM, p.lambdaOaspeti(), EPS);
        assertEquals(0, p.esantionGazde());
    }

    @Test
    void echipeFaraGoluri_lambdaLaPodea() {
        MatchPrediction p = MatchGoalModel.predict(new MatchContext(form(7, 0, 0), form(7, 0, 0)));
        assertEquals(MatchGoalModel.LAMBDA_MINIM, p.lambdaGazde(), EPS);
    }

    @Test
    void symmetricInputs_giveSymmetricOneXtwo() {
        MatchPrediction p = MatchGoalModel.predict(new MatchContext(form(12, 1.5, 1.2), form(12, 1.5, 1.2)));

        assertEquals(p.lambdaGazde(), p.lambdaOaspeti(), 1e-12);
        assertEquals(p.sansaGazde(), p.sansaOaspeti(), 1e-9);
    }

    @Test
    void coadaCalibrata_descrescatoarePeOGrilaDeLambda() {
        for (double lg = 0.05; lg <= 4.0; lg += 0.15) {
            for (double lo = 0.05; lo <= 4.0; lo += 0.15) {
                double[] c = MatchGoalModel.coadaCalibrata(lg, lo);
                for (int k = 1; k < c.length; k++) {
                    assertTrue(c[k] <= c[k - 1], "P(peste " + k + ".5) > P(peste " + (k - 1) + ".5) la " + lg + "/" + lo);
                }
                assertTrue(c[0] <= 1.0 && c[c.length - 1] >= 0.0);
            }
        }
    }

    @Test
    void overLines_descrescatoare_siPondereaR1Transmisa() {
        MatchPrediction p = MatchGoalModel.predict(
                new MatchContext(form(10, 1.8, 1.0), form(10, 1.2, 1.4), 0.42));

        double prev = 1.0;
        for (double line : new double[]{0.5, 1.5, 2.5, 3.5, 4.5}) {
            double over = p.linie(line).overRate();
            assertTrue(over < prev, "over(" + line + ") trebuie sub over-ul liniei precedente");
            prev = over;
        }
        assertEquals(0.42, p.pondereRepriza1(), EPS);
    }
}
