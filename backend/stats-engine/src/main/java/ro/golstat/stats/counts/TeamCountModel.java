package ro.golstat.stats.counts;

import ro.golstat.stats.market.EventLineStats;
import ro.golstat.stats.market.OverUnder;
import ro.golstat.stats.math.AttackDefence;
import ro.golstat.stats.math.MediaEchipe;
import ro.golstat.stats.math.NegativeBinomial;
import ro.golstat.stats.math.Poisson;

import java.util.ArrayList;
import java.util.List;

/**
 * Pietele numarabile la nivel de ECHIPA (cornerele / cartonasele / faulturile unei singure echipe),
 * pe aceeasi schema ca {@code MatchGoalModel}:
 *
 * <pre>
 *   λ_gazde   = f(MediaLigaGazde,   AtacGazde,   SlabiciuneOaspeti)
 *   λ_oaspeti = f(MediaLigaOaspeti, AtacOaspeti, SlabiciuneGazde)
 * </pre>
 *
 * cu {@code f} din {@link AttackDefence} (multiplicativ sau aditiv), gazdele pe fereastra de ACASA, oaspetii pe
 * cea din DEPLASARE, fiecare raportat la media ligii pe locatia lui. Totalul meciului e suma.
 */
public final class TeamCountModel {

    public static final double K = AttackDefence.K;

    /** {@code ECHIPE}: fara media ligii, doar cele doua ferestre ({@link MediaEchipe}); forma folosita in aplicatie. */
    public enum Forma { MULTIPLICATIV, ADITIV, ECHIPE }

    /** λ-urile celor doua echipe dintr-un meci. */
    public record LambdaMeci(double gazde, double oaspeti) {
        public double total() {
            return gazde + oaspeti;
        }

        public LambdaMeci scalat(double factor) {
            return new LambdaMeci(gazde * factor, oaspeti * factor);
        }
    }

    private TeamCountModel() {
    }

    /**
     * Forma multiplicativa cu {@link #K} (faulturi).
     *
     * @param mediaGazde   media ligii pe meci pentru echipa gazda (ex. cornere batute de gazde)
     * @param mediaOaspeti idem pentru oaspeti
     * @param gazde        forma gazdelor acasa
     * @param oaspeti      forma oaspetilor in deplasare
     */
    public static LambdaMeci lambdas(double mediaGazde, double mediaOaspeti,
                                     EventCountStats gazde, EventCountStats oaspeti) {
        return lambdas(mediaGazde, mediaOaspeti, gazde, oaspeti, Forma.MULTIPLICATIV, K);
    }

    public static LambdaMeci lambdas(double mediaGazde, double mediaOaspeti,
                                     EventCountStats gazde, EventCountStats oaspeti, Forma forma, double k) {
        return new LambdaMeci(lambda(mediaGazde, gazde, oaspeti, forma, k),
                lambda(mediaOaspeti, oaspeti, gazde, forma, k));
    }

    /** λ-ul unei echipe pe o medie unica (folosit de backtest pentru variantele pe locatie). */
    public static double lambda(double mediaLigaPeEchipa, EventCountStats echipa, EventCountStats adversar,
                                double k) {
        return lambda(mediaLigaPeEchipa, echipa, adversar, Forma.MULTIPLICATIV, k);
    }

    public static double lambda(double mediaLigaPeEchipa, EventCountStats echipa, EventCountStats adversar,
                                Forma forma, double k) {
        return switch (forma) {
            case MULTIPLICATIV -> mediaLigaPeEchipa * AttackDefence.factor(mediaLigaPeEchipa, echipa.avgCountFor(),
                    echipa.sampleSize(), adversar.avgCountAgainst(), adversar.sampleSize(), k);
            case ADITIV -> AttackDefence.aditiv(mediaLigaPeEchipa, echipa.avgCountFor(), echipa.sampleSize(),
                    adversar.avgCountAgainst(), adversar.sampleSize(), k);
            case ECHIPE -> MediaEchipe.din(echipa.avgCountFor(), echipa.sampleSize(),
                    adversar.avgCountAgainst(), adversar.sampleSize());
        };
    }

    /** Linii Over/Under dintr-un λ, cu distributie Poisson. */
    public static EventLineStats poisson(double lambda, int sampleSize, double... lines) {
        List<OverUnder> result = new ArrayList<>();
        for (double line : lines) {
            double over = Poisson.probabilityOver(lambda, line);
            result.add(new OverUnder(line, over, 1.0 - over));
        }
        return new EventLineStats(sampleSize, List.copyOf(result));
    }

    /** Linii Over/Under dintr-o medie, cu Negative Binomial de dispersie {@code r} (cornere, cartonase, faulturi). */
    public static EventLineStats overDispersed(double mean, double dispersionR, int sampleSize, double... lines) {
        List<OverUnder> result = new ArrayList<>();
        for (double line : lines) {
            double over = NegativeBinomial.probabilityOver(mean, dispersionR, line);
            result.add(new OverUnder(line, over, 1.0 - over));
        }
        return new EventLineStats(sampleSize, List.copyOf(result));
    }
}
