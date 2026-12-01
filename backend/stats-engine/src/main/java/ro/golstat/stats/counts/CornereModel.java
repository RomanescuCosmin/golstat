package ro.golstat.stats.counts;

import ro.golstat.stats.counts.TeamCountModel.Forma;
import ro.golstat.stats.counts.TeamCountModel.LambdaMeci;
import ro.golstat.stats.market.EventLineStats;
import ro.golstat.stats.market.OverUnder;
import ro.golstat.stats.math.NegativeBinomial;
import ro.golstat.stats.math.Poisson;

import java.util.ArrayList;
import java.util.List;

/**
 * Modelul de cornere (ferestrele aplicatiei: ultimele 7 pe locatie), FARA media ligii din 2026-12-01:
 *
 * <pre>
 *   echipa:  λ = (cornere batute de echipa + cornere primite de adversar) / 2, Negative Binomial cu r-ul de echipa
 *   total:   suma celor doua echipe, Negative Binomial pe TOTAL cu r-ul lui
 *   repriza: λ_repriza = λ_total × cota reprizei in meciurile celor doua echipe, Poisson,
 *            plafonat la P(total meci &gt; linie) — o repriza nu poate fi mai probabila decat meciul intreg
 * </pre>
 */
public final class CornereModel {

    public static final Forma FORMA_ECHIPA = Forma.ECHIPE;
    public static final double K_ECHIPA = 15;
    public static final Forma FORMA_TOTAL = Forma.ECHIPE;
    public static final double K_TOTAL = 20;
    /** Fara date pe reprize: ~45% din cornere cad in prima repriza. */
    public static final double COTA_REPRIZA1_IMPLICITA = 0.45;

    private CornereModel() {
    }

    public static LambdaMeci echipe(double mediaGazde, double mediaOaspeti, EventCountStats gazde,
                                    EventCountStats oaspeti) {
        return TeamCountModel.lambdas(mediaGazde, mediaOaspeti, gazde, oaspeti, FORMA_ECHIPA, K_ECHIPA);
    }

    public static LambdaMeci total(double mediaGazde, double mediaOaspeti, EventCountStats gazde,
                                   EventCountStats oaspeti) {
        return TeamCountModel.lambdas(mediaGazde, mediaOaspeti, gazde, oaspeti, FORMA_TOTAL, K_TOTAL);
    }

    /** Cota primei reprize din cornerele ligii: R1 / (R1 + R2). */
    public static double cotaRepriza1(double repriza1, double repriza2) {
        double suma = repriza1 + repriza2;
        return repriza1 > 0 && repriza2 > 0 ? repriza1 / suma : COTA_REPRIZA1_IMPLICITA;
    }

    public static double pesteRepriza(double lambdaRepriza, double lambdaMeci, double rMeci, double linie) {
        return Math.min(Poisson.probabilityOver(lambdaRepriza, linie),
                NegativeBinomial.probabilityOver(lambdaMeci, rMeci, linie));
    }

    /** Liniile unei reprize din asteptarea meciului ({@code lambdaMeci}) si cota reprizei. */
    public static EventLineStats repriza(double lambdaMeci, double cota, double rMeci, int sampleSize,
                                         double... linii) {
        List<OverUnder> result = new ArrayList<>();
        for (double linie : linii) {
            double over = pesteRepriza(lambdaMeci * cota, lambdaMeci, rMeci, linie);
            result.add(new OverUnder(linie, over, 1.0 - over));
        }
        return new EventLineStats(sampleSize, List.copyOf(result));
    }
}
