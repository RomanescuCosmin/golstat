package ro.golstat.stats.cards;

import ro.golstat.stats.counts.EventCountForm;
import ro.golstat.stats.counts.EventCountStats;
import ro.golstat.stats.counts.TeamCountModel;
import ro.golstat.stats.counts.TeamCountModel.Forma;
import ro.golstat.stats.counts.TeamCountModel.LambdaMeci;
import ro.golstat.stats.market.EventLineStats;
import ro.golstat.stats.math.Shrinkage;
import ro.golstat.stats.model.EventCountSample;

import java.util.List;

/**
 * Piata de cartonase. Fara media ligii (2026-12-01): asteptarea fiecarei echipe vine doar din cele doua ferestre;
 * factorul de arbitru (singurul raportat la liga, la cererea utilizatorului) intra cu greutate INTREAGA:
 *
 * <pre>
 *   λ_echipa = (cartonase facute de echipa + primite de adversar) / 2
 *   m_meci   = (λ_gazde + λ_oaspeti) · factorArbitru
 *   P(Over L) = NegativeBinomial(m_meci, r)        r estimat pe liga ({@code DispersieLiga})
 * </pre>
 *
 * Rata empirica bruta (cate din ultimele meciuri au fost peste linie) se afiseaza separat ca
 * statistica observata — NU se amesteca in procentul final, tocmai ca arbitrul sa nu fie diluat.
 */
public final class CardMarket {

    public static final Forma FORMA = Forma.ECHIPE;
    public static final int K = 15;
    public static final double[] STANDARD_LINES = {3.5, 4.5, 5.5};

    private CardMarket() {
    }

    /** λ-urile celor doua echipe, fara factorul de arbitru. */
    public static LambdaMeci lambdas(double mediaGazde, double mediaOaspeti, EventCountStats gazde,
                                     EventCountStats oaspeti) {
        return TeamCountModel.lambdas(mediaGazde, mediaOaspeti, gazde, oaspeti, FORMA, K);
    }

    /** Totalul meciului dintr-o singura fereastra amestecata, tras spre media ligii (backtest-uri vechi). */
    public static EventLineStats of(List<EventCountSample> window, double leagueAvgTotalCards,
                                    double refereeFactor, double dispersionR, double... lines) {
        int n = window.size();
        double teamMean = n > 0 ? EventCountForm.of(window).avgCountTotal() : leagueAvgTotalCards;
        double matchMean = Shrinkage.toward(teamMean, n, leagueAvgTotalCards, K) * refereeFactor;
        return TeamCountModel.overDispersed(matchMean, dispersionR, n, lines);
    }
}
