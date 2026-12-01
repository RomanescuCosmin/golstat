package ro.golstat.stats.match;

import ro.golstat.stats.goals.CalibrareGoluri;
import ro.golstat.stats.goals.GoalStats;
import ro.golstat.stats.market.OverUnder;
import ro.golstat.stats.math.ScoreGrid;
import ro.golstat.stats.math.MediaEchipe;

import java.util.ArrayList;
import java.util.List;

/**
 * Modelul de goluri la nivel de MECI, FARA media ligii (decizia utilizatorului, 2026-12-01):
 *
 * <pre>
 *   λGazde   = FACTOR · (goluri marcate de gazde acasa + goluri primite de oaspeti in deplasare) / 2
 *   λOaspeti = FACTOR · (goluri marcate de oaspeti in deplasare + goluri primite de gazde acasa) / 2
 * </pre>
 *
 * fiecare componenta = media bruta pe ultimele 7 meciuri pe locatie; o fereastra goala lasa doar cealalta
 * ({@link MediaEchipe}).
 * Cei doi λ intra in {@link ScoreGrid} (Poisson independent, RHO = 0) → over/under, GG, 1X2, apoi fiecare
 * piata trece prin {@link CalibrareGoluri} (Platt oprit momentan, in afara de egal). Aceeasi sursa pentru predictie si pentru
 * analiza pe piete.
 */
public final class MatchGoalModel {

    /** Backtest 2026-11-30: corectia Dixon-Coles potrivita pe date iese 0. */
    public static final double RHO = 0.0;

    public static final int MAX_GOALS = 10;

    /** Nivelul λ-ului: 1 = mediile brute ale celor doua echipe. */
    public static final double FACTOR = 1.0;

    /** Podea pentru λ: o echipa cu 0 goluri in fereastra tot nu are sansa zero sa marcheze. */
    static final double LAMBDA_MINIM = 0.05;

    private static final double[] STANDARD_LINES = {0.5, 1.5, 2.5, 3.5, 4.5};

    private MatchGoalModel() {
    }

    public static MatchPrediction predict(MatchContext ctx) {
        return predict(ctx, STANDARD_LINES);
    }

    /**
     * Distributia totalului de goluri a unei predictii, coerenta cu liniile calibrate:
     * {@code [k]} = P(exact k goluri), ultima pozitie = P(peste {@code max}). Baza pietelor-interval.
     */
    public static double[] distributieTotal(MatchPrediction p, int max) {
        double[] coada = coadaCalibrata(p.lambdaGazde(), p.lambdaOaspeti());
        double[] d = new double[max + 2];
        double anterior = 1.0;
        for (int k = 0; k <= max; k++) {
            double peste = peste(coada, k);
            d[k] = anterior - peste;
            anterior = peste;
        }
        d[max + 1] = anterior;
        return d;
    }

    /**
     * {@code [k]} = P(total &gt; k) calibrat. Liniile cu coeficienti Platt se calibreaza direct; coada de
     * dincolo pastreaza forma Poisson, scalata la ultima linie calibrata. Minimul cumulat tine sirul
     * descrescator (P(peste 0.5) ≥ P(peste 1.5) ≥ …).
     */
    public static double[] coadaCalibrata(double lambdaGazde, double lambdaOaspeti) {
        int max = 2 * MAX_GOALS;
        double[] dist = ScoreGrid.dixonColes(lambdaGazde, lambdaOaspeti, RHO, MAX_GOALS).totalDistribution(max);
        double[] brut = new double[max + 1];
        double rest = 1.0;
        for (int k = 0; k <= max; k++) {
            rest -= dist[k];
            brut[k] = Math.max(0.0, rest);
        }
        int ultima = CalibrareGoluri.LINII_CALIBRATE - 1;
        double[] coada = new double[max + 1];
        double minim = 1.0;
        for (int k = 0; k <= max; k++) {
            double p;
            if (k <= ultima) {
                p = CalibrareGoluri.pesteProductie(k, brut[k]);
            } else {
                p = brut[ultima] > 0 ? brut[k] * coada[ultima] / brut[ultima] : 0.0;
            }
            minim = Math.min(minim, p);
            coada[k] = minim;
        }
        return coada;
    }

    public static MatchPrediction predict(MatchContext ctx, double... lines) {
        GoalStats gazde = ctx.formaGazde();
        GoalStats oaspeti = ctx.formaOaspeti();
        double lambdaGazde = Math.max(FACTOR * MediaEchipe.din(gazde.avgGoalsFor(), gazde.sampleSize(),
                oaspeti.avgGoalsAgainst(), oaspeti.sampleSize()), LAMBDA_MINIM);
        double lambdaOaspeti = Math.max(FACTOR * MediaEchipe.din(oaspeti.avgGoalsFor(), oaspeti.sampleSize(),
                gazde.avgGoalsAgainst(), gazde.sampleSize()), LAMBDA_MINIM);

        ScoreGrid grid = ScoreGrid.dixonColes(lambdaGazde, lambdaOaspeti, RHO, MAX_GOALS);
        double[] coada = coadaCalibrata(lambdaGazde, lambdaOaspeti);

        List<OverUnder> linii = new ArrayList<>();
        for (double line : lines) {
            double over = peste(coada, (int) Math.floor(line));
            linii.add(new OverUnder(line, over, 1.0 - over));
        }

        double egal = CalibrareGoluri.EGAL.aplica(grid.draw());
        double decis = grid.homeWin() + grid.awayWin();
        double sansaGazde = decis > 0 ? grid.homeWin() / decis * (1 - egal) : (1 - egal) / 2;
        double sansaOaspeti = 1 - egal - sansaGazde;
        // GG cere minim 2 goluri: nu poate depasi P(peste 1.5)
        double btts = Math.min(CalibrareGoluri.productie(CalibrareGoluri.GG, grid.btts()), peste(coada, 1));

        return new MatchPrediction(
                lambdaGazde, lambdaOaspeti,
                sansaGazde, egal, sansaOaspeti,
                List.copyOf(linii), btts,
                gazde.sampleSize(), oaspeti.sampleSize(),
                ctx.pondereRepriza1());
    }

    /** P(total &gt; k); k negativ → 1, dincolo de grila → 0. */
    private static double peste(double[] coada, int k) {
        if (k < 0) {
            return 1.0;
        }
        return k < coada.length ? coada[k] : 0.0;
    }
}
