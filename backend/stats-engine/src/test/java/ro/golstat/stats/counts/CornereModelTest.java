package ro.golstat.stats.counts;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.counts.TeamCountModel.LambdaMeci;
import ro.golstat.stats.market.EventLineStats;
import ro.golstat.stats.math.NegativeBinomial;
import ro.golstat.stats.math.Poisson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CornereModelTest {

    private static final EventCountStats GAZDE = new EventCountStats(7, 7, 4);
    private static final EventCountStats OASPETI = new EventCountStats(7, 4, 6);

    @Test
    void echipe_multiplicativK15() {
        LambdaMeci l = CornereModel.echipe(5.5, 4.5, GAZDE, OASPETI);
        // 5.5 × (7·(7/5.5)+15)/22 × (7·(6/5.5)+15)/22 = 5.5 × 1.086777 × 1.028926
        assertEquals(6.150169, l.gazde(), 1e-6);
        // 4.5 × ((7·(4/4.5)+15)/22)² = 4.5 × 0.964646²
        assertEquals(4.187443, l.oaspeti(), 1e-6);
    }

    @Test
    void total_aditivK20() {
        LambdaMeci l = CornereModel.total(5.5, 4.5, GAZDE, OASPETI);
        // gazde: (7·7 + 7·6 + 20·5.5)/34 = 201/34; oaspeti: (7·4 + 7·4 + 20·4.5)/34 = 146/34
        assertEquals(201.0 / 34, l.gazde(), 1e-12);
        assertEquals(146.0 / 34, l.oaspeti(), 1e-12);
        assertEquals(347.0 / 34, l.total(), 1e-12);
    }

    @Test
    void cotaRepriza1_fromLeagueHalves_orDefault() {
        assertEquals(0.45, CornereModel.cotaRepriza1(4.5, 5.5), 1e-12);
        assertEquals(CornereModel.COTA_REPRIZA1_IMPLICITA, CornereModel.cotaRepriza1(0, 0), 1e-12);
    }

    @Test
    void repriza_isPoissonOnShareOfMatchLambda() {
        // λ meci 10.2, cota 0.45 ⇒ λ R1 = 4.59: P(X > 2.5) = 0.836295, P(X > 4.5) = 0.484890
        EventLineStats r1 = CornereModel.repriza(10.2, 0.45, 43, 14, 2.5, 4.5);
        assertEquals(14, r1.sampleSize());
        assertEquals(0.836294804, r1.line(2.5).overRate(), 1e-8);
        assertEquals(0.484889504, r1.line(4.5).overRate(), 1e-8);
        assertEquals(1.0, r1.line(4.5).overRate() + r1.line(4.5).underRate(), 1e-12);
    }

    @Test
    void repriza_neverMoreLikelyThanWholeMatch() {
        // caz extrem (cota 1, meci foarte dispersat): Poisson(3) > 2.5 = 0.576810, NB(3, r=2) > 2.5 = 0.4752
        assertEquals(0.576809919, Poisson.probabilityOver(3, 2.5), 1e-8);
        assertEquals(0.4752, CornereModel.pesteRepriza(3, 3, 2, 2.5), 1e-9);
        for (double linie = 0.5; linie <= 12.5; linie++) {
            for (double cota : new double[]{0.4, 0.45, 0.55}) {
                double repriza = CornereModel.pesteRepriza(10.2 * cota, 10.2, 43, linie);
                assertTrue(repriza <= NegativeBinomial.probabilityOver(10.2, 43, linie) + 1e-15);
            }
        }
    }

    @Test
    void repriza_monotonicOverLines() {
        double[] linii = {0.5, 1.5, 2.5, 3.5, 4.5, 5.5, 6.5, 7.5};
        EventLineStats s = CornereModel.repriza(3.2, 1.0, 2, 10, linii);
        for (int i = 1; i < linii.length; i++) {
            assertTrue(s.line(linii[i]).overRate() <= s.line(linii[i - 1]).overRate());
        }
    }
}
