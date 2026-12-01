package ro.golstat.api.backtest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.numaratoare.AjustarePiete;
import ro.golstat.api.numaratoare.MeciNumarat;
import ro.golstat.api.numaratoare.NumaratoareMeci;
import ro.golstat.api.numaratoare.RataLigii;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.preview.StatisticiAvansateBuilder;
import ro.golstat.api.preview.StatisticiAvansateBuilder.FerestreEchipa;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataDto;
import ro.golstat.api.stats.CountLeagueAverages;
import ro.golstat.api.stats.CountSampleMapper;
import ro.golstat.api.stats.DispersieLigaService;
import ro.golstat.api.stats.IstoricCounturi;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchSampleMapper;
import ro.golstat.api.stats.StatsHistoryService;
import ro.golstat.stats.cards.RefereeFactor;
import ro.golstat.stats.counts.DispersieLiga;
import ro.golstat.stats.goals.CalibrareGoluri;
import ro.golstat.stats.goals.ForteAdversari;
import ro.golstat.stats.goals.HalfMarkets;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.math.Poisson;
import ro.golstat.stats.math.ScoreGrid;
import ro.golstat.stats.model.MatchLocation;
import ro.golstat.stats.model.MatchSample;
import ro.golstat.stats.numaratoare.Numaratoare;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Verificarea finala INAINTE / DUPA: aceleasi meciuri eligibile ca {@link BacktestNumaratoareTest} (seturi >= 3,
 * rata ligii >= 20, A calculabil), taiate cronologic 50/50 in TRAIN / TEST. Variante: A model (StatisticiAvansateBuilder),
 * A afisat (+ AjustarePiete = BlendNumaratoare + Consistenta), A onest (goluri: Platt repotrivit doar pe TRAIN),
 * D rata ligii. Ruleaza doar cu {@code GOLSTAT_BACKTEST=1}.
 */
@EnabledIfEnvironmentVariable(named = "GOLSTAT_BACKTEST", matches = "1")
class BacktestVerificareFinalaTest {

    static final String ETICHETA = "DUPA";
    static final boolean DUPA = true;

    private static final int FEREASTRA = 7;
    private static final int MIN_SET = 3;
    private static final int MIN_MECIURI_LIGA = 20;
    private static final int ISTORIC_APLICATIE = 40;
    private static final int ISTORIC_SEZON = 60;
    private static final int MIN_BIN = 100;
    private static final double TOL_BIN = 0.04;
    private static final Set<String> TERMINAL = Set.of("FT", "AET", "PEN");
    private static final String[] VAR = {"A model", "A afisat", "A onest", "D liga"};

    enum Latura { MECI, GAZDE, OASPETI }

    record Meci(Fixture f, String tipLiga, boolean calificare, int gG, int gO, Integer htG, Integer htO,
                Integer corG, Integer corO, Integer cartG, Integer cartO, Integer caG, Integer caO,
                Integer cor1G, Integer cor1O, Integer cor2G, Integer cor2O) {
        long id() { return f.getId(); }
        OffsetDateTime kickoff() { return f.getKickoff(); }
        long gazde() { return f.getHomeTeamId(); }
        long oaspeti() { return f.getAwayTeamId(); }
        boolean terminat() { return TERMINAL.contains(f.getStatusShort()); }
    }

    record Vedere(int gS, int gO, Integer htS, Integer htO, Integer corS, Integer corO, Integer cartS, Integer cartO,
                  Integer caS, Integer caO, Integer cor1S, Integer cor1O, Integer cor2S, Integer cor2O) {
        Vedere intoarsa() {
            return new Vedere(gO, gS, htO, htS, corO, corS, cartO, cartS, caO, caS, cor1O, cor1S, cor2O, cor2S);
        }
    }

    record Aplicatie(StatisticiAvansateDto s, int esGoluri, int esCornere, int esCartonase, int esR1, int esR2) {
        Aplicatie cu(StatisticiAvansateDto alt) {
            return new Aplicatie(alt, esGoluri, esCornere, esCartonase, esR1, esR2);
        }
    }

    /** {@code onest}: indexul in vectorul brut de goluri (-1 = piata fara Platt onest). */
    record Piata(String nume, Latura latura, Function<Vedere, Boolean> pariu, Function<Aplicatie, Double> aplicatie,
                 int onest) {
    }

    record Rand(int piata, long id, OffsetDateTime kickoff, boolean y, double a, double af, double d, double[] brut) {
    }

    static final class Acc {
        double brier, pred, actual;
        int n;
        final double[][] bin = new double[10][3];

        void add(double p, boolean hit) {
            double y = hit ? 1 : 0;
            brier += (p - y) * (p - y);
            pred += p;
            actual += y;
            n++;
            double[] b = bin[(int) Math.min(9, Math.max(0, Math.floor(p * 10)))];
            b[0] += p;
            b[1] += y;
            b[2]++;
        }

        double bias() { return 100 * (pred - actual) / n; }
        double br() { return brier / n; }

        /** null = fara bin cu >= MIN_BIN; altfel lista binurilor din toleranta / in afara. */
        boolean calOk(StringBuilder detalii) {
            boolean ok = true;
            for (int i = 0; i < 10; i++) {
                if (bin[i][2] >= MIN_BIN) {
                    double dif = (bin[i][0] - bin[i][1]) / bin[i][2];
                    if (Math.abs(dif) > TOL_BIN) {
                        ok = false;
                        if (detalii != null) {
                            detalii.append(String.format(Locale.ROOT, " [%d-%d%% n=%d %.1f->%.1f]", i * 10, i * 10 + 10,
                                    (int) bin[i][2], 100 * bin[i][0] / bin[i][2], 100 * bin[i][1] / bin[i][2]));
                        }
                    }
                }
            }
            return ok;
        }

        String bins() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                if (bin[i][2] > 0) {
                    sb.append(String.format(Locale.ROOT, " | %d-%d%%: %d %.1f->%.1f", i * 10, i * 10 + 10, (int) bin[i][2],
                            100 * bin[i][0] / bin[i][2], 100 * bin[i][1] / bin[i][2]));
                }
            }
            return sb.toString();
        }
    }

    private final List<Piata> piete = piete();
    private final List<Rand> randuri = new ArrayList<>();
    private final Map<Long, List<Meci>> istoricEchipa = new HashMap<>();
    private final Map<String, List<Meci>> istoricLiga = new HashMap<>();
    private final Map<String, List<Meci>> istoricArbitru = new HashMap<>();
    private final double[] goluriGlobal = new double[2];
    private Map<Long, Map<Long, FixtureTeamStats>> statistici;
    private Map<Long, Map<String, FixtureTeamHalfStats>> reprize;
    private Map<Long, List<FixtureTeamHalfStats>> randuriReprize;
    private final StringBuilder control = new StringBuilder();
    private final Map<LocalDate, DispersieLiga.Rezultat> dispersiiPeZi = new HashMap<>();
    private List<Meci> toateMeciurile = List.of();
    private List<DispersieLiga.Meci> pentruDispersii;
    /** invarianti: [varianta][cheie] -> numar meciuri cu incalcare; plus numarul de meciuri verificate. */
    private final Map<String, int[]> invarianti = new LinkedHashMap<>();
    private int meciuriInvarianti;

    @Test
    void backtest() throws Exception {
        long lecce;
        List<Meci> meciuri;
        try (Connection c = conexiune()) {
            lecce = meciControl(c, "Lecce", "Atalanta");
            meciuri = incarca(c, List.of(lecce));
        }
        toateMeciurile = meciuri;
        int testate = 0;
        int i = 0;
        while (i < meciuri.size()) {
            int j = i;
            while (j < meciuri.size() && meciuri.get(j).kickoff().isEqual(meciuri.get(i).kickoff())) {
                j++;
            }
            for (Meci m : meciuri.subList(i, j)) {
                if (m.id() == lecce) {
                    control(m);
                }
                if (m.terminat() && "League".equals(m.tipLiga()) && !m.calificare() && m.f().getSeasonYear() != null) {
                    testate++;
                    evalueaza(m);
                }
            }
            meciuri.subList(i, j).stream().filter(Meci::terminat).forEach(this::adauga);
            i = j;
        }
        scrieRaport(testate);
    }

    // ---------------- esantion / seturi (identic BacktestNumaratoareTest) ----------------

    static List<Meci> esantion(List<Meci> istoric, long echipa, long liga, int sezon, OffsetDateTime inainte,
                               Boolean acasa, Predicate<Meci> areDate) {
        return istoric.stream()
                .filter(Meci::terminat)
                .filter(m -> !m.calificare())
                .filter(m -> m.f().getLeagueId() != null && m.f().getLeagueId() == liga)
                .filter(m -> m.f().getSeasonYear() != null && m.f().getSeasonYear() == sezon)
                .filter(m -> m.kickoff().isBefore(inainte))
                .filter(m -> acasa == null || (m.gazde() == echipa) == acasa)
                .filter(areDate)
                .sorted(Comparator.comparing(Meci::kickoff).thenComparing(Meci::id).reversed())
                .limit(FEREASTRA)
                .toList();
    }

    private boolean seturiOk(Meci m, Piata p) {
        long gazde = m.gazde();
        long oaspeti = m.oaspeti();
        long liga = m.f().getLeagueId();
        int sezon = m.f().getSeasonYear();
        Predicate<Meci> areDate = x -> p.pariu().apply(vedere(x, gazde)) != null;
        List<Meci> istG = istoricEchipa.getOrDefault(gazde, List.of());
        List<Meci> istO = istoricEchipa.getOrDefault(oaspeti, List.of());
        return esantion(istG, gazde, liga, sezon, m.kickoff(), true, areDate).size() >= MIN_SET
                && esantion(istG, gazde, liga, sezon, m.kickoff(), null, areDate).size() >= MIN_SET
                && esantion(istO, oaspeti, liga, sezon, m.kickoff(), false, areDate).size() >= MIN_SET
                && esantion(istO, oaspeti, liga, sezon, m.kickoff(), null, areDate).size() >= MIN_SET;
    }

    private void evalueaza(Meci m) {
        Aplicatie[] app = aplicatie(m);
        double[] brut = brut(app[2]);
        invarianti(app);
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        for (int k = 0; k < piete.size(); k++) {
            Piata p = piete.get(k);
            Boolean real = p.pariu().apply(subiect(m, p));
            Double a = p.aplicatie().apply(app[0]);
            Double af = p.aplicatie().apply(app[1]);
            if (real == null || a == null || !Double.isFinite(a)) {
                continue;
            }
            Double rata = rataLigii(liga, p);
            if (rata == null || !seturiOk(m, p)) {
                continue;
            }
            randuri.add(new Rand(k, m.id(), m.kickoff(), real, a, af != null ? af : a, rata, brut));
        }
    }

    private Double rataLigii(List<Meci> liga, Piata p) {
        int n = 0;
        int hit = 0;
        for (Meci x : liga) {
            if (x.calificare()) {
                continue;
            }
            Boolean r = p.pariu().apply(subiect(x, p));
            if (r != null) {
                n++;
                hit += r ? 1 : 0;
            }
        }
        return n >= MIN_MECIURI_LIGA ? (double) hit / n : null;
    }

    private static Vedere subiect(Meci m, Piata p) {
        return vedere(m, p.latura() == Latura.OASPETI ? m.oaspeti() : m.gazde());
    }

    private static Vedere vedere(Meci m, long echipa) {
        Vedere v = new Vedere(m.gG(), m.gO(), m.htG(), m.htO(), m.corG(), m.corO(), m.cartG(), m.cartO(),
                m.caG(), m.caO(), m.cor1G(), m.cor1O(), m.cor2G(), m.cor2O());
        return m.gazde() == echipa ? v : v.intoarsa();
    }

    // ---------------- A: calea aplicatiei ----------------

    /** [0] = A model, [1] = A afisat, [2] = predictia de goluri (ca Aplicatie cu s = null; vezi brut). */
    private Aplicatie[] aplicatie(Meci m) {
        List<Meci> istG = ultimeleAplicatie(m.gazde());
        List<Meci> istO = ultimeleAplicatie(m.oaspeti());
        List<MatchSample> mostreG = istG.stream().map(x -> MatchSampleMapper.toSample(x.f(), m.gazde(), null)).toList();
        List<MatchSample> mostreO = istO.stream().map(x -> MatchSampleMapper.toSample(x.f(), m.oaspeti(), null)).toList();
        IstoricCounturi cG = CountSampleMapper.istoric(m.gazde(), istG.stream().map(Meci::f).toList(), statistici, reprize);
        IstoricCounturi cO = CountSampleMapper.istoric(m.oaspeti(), istO.stream().map(Meci::f).toList(), statistici, reprize);
        FerestreEchipa fG = StatisticiAvansateBuilder.ferestre(mostreG, cG, MatchLocation.HOME, PredictionService.WINDOW);
        FerestreEchipa fO = StatisticiAvansateBuilder.ferestre(mostreO, cO, MatchLocation.AWAY, PredictionService.WINDOW);
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        CountLeagueAverages medii = mediiCounturi(liga).cuDispersii(dispersii(m).pentru(m.f().getLeagueId()));
        Set<Long> adversari = new HashSet<>();
        mostreG.forEach(s -> adversari.add(s.opponentId()));
        mostreO.forEach(s -> adversari.add(s.opponentId()));
        MatchPrediction model = MatchGoalModel.predict(
                PredictionService.buildContext(mostreG, mostreO, mediiGoluri(liga), forte(adversari), false));
        StatisticiAvansateDto s = StatisticiAvansateBuilder.build(fG, fO, medii,
                factorArbitru(m.f().getReferee(), medii.cartonasePeMeci()), model, null);
        Aplicatie a = new Aplicatie(s,
                fG.goluriLocatie().size() + fO.goluriLocatie().size(),
                fG.forma().cornere().size() + fO.forma().cornere().size(),
                fG.forma().cartonase().size() + fO.forma().cartonase().size(),
                fG.forma().cornereRepriza1().size() + fO.forma().cornereRepriza1().size(),
                fG.forma().cornereRepriza2().size() + fO.forma().cornereRepriza2().size());
        ultimaPredictie = model;
        return new Aplicatie[]{a, a.cu(afisat(m, s)), null};
    }

    private MatchPrediction ultimaPredictie;

    /** Exact ce face PieteZileService / MatchPreviewService dupa builder. */
    private StatisticiAvansateDto afisat(Meci m, StatisticiAvansateDto s) {
        return AjustarePiete.aplica(s, numaratoare(m), m.id());
    }

    private NumaratoareMeci numaratoare(Meci m) {
        Long liga = m.f().getLeagueId();
        Integer sezon = m.f().getSeasonYear();
        if (liga == null || sezon == null) {
            return new NumaratoareMeci(m.gazde(), m.oaspeti(), List.of(), List.of(), null);
        }
        List<MeciNumarat> rata = istoricLiga.getOrDefault(cheieLiga(m), List.of()).stream()
                .filter(x -> MeciNumarat.eligibil(x.f(), liga, sezon, m.kickoff()))
                .map(x -> MeciNumarat.din(x.f(), statistici.getOrDefault(x.id(), Map.of()), Map.of()))
                .toList();
        return new NumaratoareMeci(m.gazde(), m.oaspeti(), istoricNumarat(m.gazde(), m), istoricNumarat(m.oaspeti(), m),
                new RataLigii(rata));
    }

    private List<MeciNumarat> istoricNumarat(long echipa, Meci m) {
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        List<MeciNumarat> out = new ArrayList<>();
        for (int i = ist.size() - 1; i >= 0 && out.size() < ISTORIC_SEZON; i--) {
            Meci x = ist.get(i);
            if (MeciNumarat.eligibil(x.f(), m.f().getLeagueId(), m.f().getSeasonYear(), m.kickoff())) {
                out.add(MeciNumarat.din(x.f(), statistici.getOrDefault(x.id(), Map.of()),
                        reprize.getOrDefault(x.id(), Map.of())));
            }
        }
        return out;
    }

    /**
     * Probabilitatile BRUTE (inainte de Platt) din λ-urile modelului: [0..4] peste k+0.5, [5] GG, [6] R1 peste 0.5,
     * [7] R1 peste 1.5, [8] R2 peste 0.5, [9] R2 peste 1.5. {@code null} inainte de schimbare (fara Platt).
     */
    private double[] brut(Aplicatie ignorat) {
        if (!DUPA) {
            return null;
        }
        MatchPrediction p = ultimaPredictie;
        ScoreGrid g = ScoreGrid.dixonColes(p.lambdaGazde(), p.lambdaOaspeti(), MatchGoalModel.RHO, MatchGoalModel.MAX_GOALS);
        double[] dist = g.totalDistribution(2 * MatchGoalModel.MAX_GOALS);
        double[] out = new double[10];
        double rest = 1.0;
        for (int k = 0; k < 5; k++) {
            rest -= dist[k];
            out[k] = Math.max(0, rest);
        }
        out[5] = g.btts();
        double l = p.lambdaGazde() + p.lambdaOaspeti();
        double r1 = p.pondereRepriza1() * l;
        double r2 = (1 - p.pondereRepriza1()) * l;
        out[6] = Poisson.probabilityOver(r1, 0.5);
        out[7] = Poisson.probabilityOver(r1, 1.5);
        out[8] = Poisson.probabilityOver(r2, 0.5);
        out[9] = Poisson.probabilityOver(r2, 1.5);
        return out;
    }

    /** Piata de goluri calculata ca in productie, dar cu calibrarile date (indexate ca vectorul brut). */
    static double onest(double[] b, DoubleUnaryOperator[] cal, int idx) {
        double[] c = new double[5];
        double min = 1.0;
        for (int k = 0; k < 5; k++) {
            min = Math.min(min, cal[k].applyAsDouble(b[k]));
            c[k] = min;
        }
        if (idx < 5) {
            return c[idx];
        }
        double golR1 = Math.min(b[6], c[0]);
        double golR2 = Math.min(b[8], c[0]);
        return switch (idx) {
            case 5 -> Math.min(cal[5].applyAsDouble(b[5]), c[1]);
            case 6 -> golR1;
            case 7 -> Math.min(Math.min(cal[7].applyAsDouble(b[7]), c[1]), golR1);
            case 8 -> golR2;
            case 9 -> Math.min(Math.min(cal[9].applyAsDouble(b[9]), c[1]), golR2);
            default -> throw new IllegalArgumentException();
        };
    }

    static DoubleUnaryOperator[] calibrareProductie() {
        DoubleUnaryOperator[] c = new DoubleUnaryOperator[10];
        for (int k = 0; k < 5; k++) {
            int kk = k;
            c[k] = p -> CalibrareGoluri.peste(kk, p);
        }
        c[5] = CalibrareGoluri.GG::aplica;
        c[7] = CalibrareGoluri.R1_PESTE_15::aplica;
        c[9] = CalibrareGoluri.R2_PESTE_15::aplica;
        c[6] = c[8] = p -> p;
        return c;
    }

    private List<Meci> ultimeleAplicatie(long echipa) {
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        List<Meci> out = new ArrayList<>();
        for (int i = ist.size() - 1; i >= 0 && out.size() < ISTORIC_APLICATIE; i--) {
            out.add(ist.get(i));
        }
        return out;
    }

    private DispersieLiga.Rezultat dispersii(Meci m) {
        LocalDate zi = m.kickoff().withOffsetSameInstant(ZoneOffset.UTC).toLocalDate();
        return dispersiiPeZi.computeIfAbsent(zi, z -> {
            if (pentruDispersii == null) {
                pentruDispersii = toateMeciurile.stream().filter(Meci::terminat)
                        .map(x -> DispersieLigaService.meci(x.id(), x.f().getLeagueId(), x.f().getSeasonYear(),
                                x.kickoff(), x.gazde(), x.oaspeti(), x.f().getRound(), x.tipLiga(),
                                statistici.getOrDefault(x.id(), Map.of())))
                        .sorted(Comparator.comparingLong(DispersieLiga.Meci::moment))
                        .toList();
            }
            long inceput = z.atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            return DispersieLiga.estimeaza(pentruDispersii.stream().filter(x -> x.moment() < inceput).toList());
        });
    }

    /** LeagueAverageService.averages: medii + ponderea R1 (doar meciuri cu pauza cunoscuta). */
    private static LeagueAverages mediiGoluri(List<Meci> liga) {
        if (liga.isEmpty()) {
            return new LeagueAverages(1.45, 1.15);
        }
        List<Meci> cuPauza = liga.stream().filter(x -> x.htG() != null && x.htO() != null).toList();
        double s1 = HalfMarkets.pondereRepriza1(cuPauza.stream().mapToInt(x -> x.htG() + x.htO()).sum(),
                cuPauza.stream().mapToInt(x -> x.gG() + x.gO()).sum(), cuPauza.size());
        return new LeagueAverages(liga.stream().mapToInt(Meci::gG).average().orElseThrow(),
                liga.stream().mapToInt(Meci::gO).average().orElseThrow(), s1);
    }

    private CountLeagueAverages mediiCounturi(List<Meci> liga) {
        double[][] s = new double[11][2];
        double[][] r = new double[4][2];
        for (Meci m : liga) {
            for (FixtureTeamStats t : statistici.getOrDefault(m.id(), Map.of()).values()) {
                boolean gazde = t.getTeamId() == m.gazde();
                boolean oaspeti = t.getTeamId() == m.oaspeti();
                Integer cart = StatsHistoryService.totalCartonase(t);
                avg(s[0], t.getCornerKicks());
                avg(s[1], t.getFouls());
                avg(s[2], cart);
                avg(s[3], t.getShotsTotal());
                avg(s[4], t.getShotsOnGoal());
                avg(s[5], gazde ? t.getCornerKicks() : null);
                avg(s[6], oaspeti ? t.getCornerKicks() : null);
                avg(s[7], gazde ? t.getFouls() : null);
                avg(s[8], oaspeti ? t.getFouls() : null);
                avg(s[9], gazde ? cart : null);
                avg(s[10], oaspeti ? cart : null);
            }
            for (FixtureTeamHalfStats h : randuriReprize.getOrDefault(m.id(), List.of())) {
                boolean gazde = h.getTeamId() == m.gazde();
                boolean oaspeti = h.getTeamId() == m.oaspeti();
                avg(r[0], gazde && h.getHalf() == 1 ? h.getCornerKicks() : null);
                avg(r[1], oaspeti && h.getHalf() == 1 ? h.getCornerKicks() : null);
                avg(r[2], gazde && h.getHalf() == 2 ? h.getCornerKicks() : null);
                avg(r[3], oaspeti && h.getHalf() == 2 ? h.getCornerKicks() : null);
            }
        }
        double cornere = totalSau(s[0], 10.0);
        double faulturi = totalSau(s[1], 24.0);
        double cartonase = totalSau(s[2], 4.0);
        CountLeagueAverages medii = new CountLeagueAverages(cornere, faulturi, cartonase,
                totalSau(s[3], 25.0), totalSau(s[4], 9.0),
                peLocatie(s[5], s[6], cornere), peLocatie(s[7], s[8], faulturi), peLocatie(s[9], s[10], cartonase));
        if (r[0][1] == 0 || r[1][1] == 0 || r[2][1] == 0 || r[3][1] == 0) {
            return medii;
        }
        return new CountLeagueAverages(medii.cornerePeMeci(), medii.faulturiPeMeci(), medii.cartonasePeMeci(),
                medii.suturiPeMeci(), medii.suturiPePoartaPeMeci(), medii.cornere(), medii.faulturi(), medii.cartonase(),
                new CountLeagueAverages.PeLocatie(r[0][0] / r[0][1], r[1][0] / r[1][1]),
                new CountLeagueAverages.PeLocatie(r[2][0] / r[2][1], r[3][0] / r[3][1]));
    }

    private static void avg(double[] a, Integer v) {
        if (v != null) {
            a[0] += v;
            a[1]++;
        }
    }

    private static double totalSau(double[] a, double fallback) {
        return a[1] > 0 ? 2 * a[0] / a[1] : fallback;
    }

    private static CountLeagueAverages.PeLocatie peLocatie(double[] g, double[] o, double total) {
        return g[1] > 0 && o[1] > 0
                ? new CountLeagueAverages.PeLocatie(g[0] / g[1], o[0] / o[1])
                : new CountLeagueAverages.PeLocatie(total / 2, total / 2);
    }

    private double factorArbitru(String arbitru, double mediaLiga) {
        if (arbitru == null || arbitru.isBlank()) {
            return RefereeFactor.NEUTRAL;
        }
        double suma = 0;
        int rand = 0;
        int meciuri = 0;
        for (Meci m : istoricArbitru.getOrDefault(arbitru, List.of())) {
            Map<Long, FixtureTeamStats> st = statistici.getOrDefault(m.id(), Map.of());
            if (!st.isEmpty()) {
                meciuri++;
            }
            for (FixtureTeamStats t : st.values()) {
                Integer c = StatsHistoryService.totalCartonase(t);
                if (c != null) {
                    suma += c;
                    rand++;
                }
            }
        }
        if (rand == 0 || meciuri == 0) {
            return RefereeFactor.NEUTRAL;
        }
        return RefereeFactor.of(2 * suma / rand, meciuri, mediaLiga);
    }

    private ForteAdversari forte(Set<Long> echipe) {
        Map<Long, ForteAdversari.Forta> out = new HashMap<>();
        for (Long e : echipe) {
            if (e == null) {
                continue;
            }
            List<Meci> ist = istoricEchipa.getOrDefault(e, List.of());
            if (ist.isEmpty()) {
                continue;
            }
            double marcate = 0;
            double primite = 0;
            for (Meci m : ist) {
                boolean acasa = m.gazde() == e;
                marcate += acasa ? m.gG() : m.gO();
                primite += acasa ? m.gO() : m.gG();
            }
            out.put(e, new ForteAdversari.Forta(marcate / ist.size(), primite / ist.size(), ist.size()));
        }
        return new ForteAdversari(out, goluriGlobal[1] > 0 ? goluriGlobal[0] / goluriGlobal[1] / 2.0 : 0);
    }

    private void adauga(Meci m) {
        istoricEchipa.computeIfAbsent(m.gazde(), k -> new ArrayList<>()).add(m);
        istoricEchipa.computeIfAbsent(m.oaspeti(), k -> new ArrayList<>()).add(m);
        if (m.f().getLeagueId() != null && m.f().getSeasonYear() != null) {
            istoricLiga.computeIfAbsent(cheieLiga(m), k -> new ArrayList<>()).add(m);
        }
        if (m.f().getReferee() != null) {
            istoricArbitru.computeIfAbsent(m.f().getReferee(), k -> new ArrayList<>()).add(m);
        }
        goluriGlobal[0] += m.gG() + m.gO();
        goluriGlobal[1]++;
    }

    private static String cheieLiga(Meci m) {
        return m.f().getLeagueId() + ":" + m.f().getSeasonYear();
    }

    // ---------------- invarianti ----------------

    private void invarianti(Aplicatie[] app) {
        meciuriInvarianti++;
        String[] nume = {"model", "afisat"};
        for (int v = 0; v < 2; v++) {
            StatisticiAvansateDto s = app[v].s();
            if (s == null) {
                continue;
            }
            if (s.reprize() != null && app[v].esGoluri() > 0) {
                Double m05 = goluriPeste(s, 0.5);
                Double m15 = goluriPeste(s, 1.5);
                inc(nume[v], "R1>meci 0.5", m05 != null && s.reprize().golRepriza1() > m05 + 1e-9);
                inc(nume[v], "R2>meci 0.5", m05 != null && s.reprize().golRepriza2() > m05 + 1e-9);
                inc(nume[v], "R1>meci 1.5", m15 != null && s.reprize().peste15Repriza1() > m15 + 1e-9);
                inc(nume[v], "R2>meci 1.5", m15 != null && s.reprize().peste15Repriza2() > m15 + 1e-9);
                inc(nume[v], "R1 1.5>R1 0.5", s.reprize().peste15Repriza1() > s.reprize().golRepriza1() + 1e-9);
                inc(nume[v], "R2 1.5>R2 0.5", s.reprize().peste15Repriza2() > s.reprize().golRepriza2() + 1e-9);
                inc(nume[v], "GG>meci 1.5", m15 != null && s.gg() != null && s.gg().probabilitate() > m15 + 1e-9);
                List<Double> g = new ArrayList<>();
                for (double l = 0.5; l < 5; l++) {
                    g.add(goluriPeste(s, l));
                }
                inc(nume[v], "nemonoton goluri 0.5-4.5", nemonoton(g));
            }
            inc(nume[v], "nemonoton cornere", nemonoton(linii(s.cornere())));
            inc(nume[v], "nemonoton cartonase", nemonoton(linii(s.cartonase())));
            if (s.echipe() != null && s.echipe().cornere() != null) {
                inc(nume[v], "nemonoton cornere gazde", nemonoton(s.echipe().cornere().gazde().stream()
                        .sorted(Comparator.comparingDouble(LinieEchipaDto::linie)).map(LinieEchipaDto::probabilitate).toList()));
                inc(nume[v], "nemonoton cornere oaspeti", nemonoton(s.echipe().cornere().oaspeti().stream()
                        .sorted(Comparator.comparingDouble(LinieEchipaDto::linie)).map(LinieEchipaDto::probabilitate).toList()));
            }
            if (s.cornereReprize() != null) {
                inc(nume[v], "nemonoton cornere R1", nemonoton(linii(s.cornereReprize().repriza1())));
                inc(nume[v], "nemonoton cornere R2", nemonoton(linii(s.cornereReprize().repriza2())));
            }
        }
    }

    private void inc(String v, String cheie, boolean incalcat) {
        int[] c = invarianti.computeIfAbsent(v + " | " + cheie, k -> new int[2]);
        c[1]++;
        if (incalcat) {
            c[0]++;
        }
    }

    private static List<Double> linii(PiataDto p) {
        if (p == null || p.linii() == null) {
            return List.of();
        }
        return p.linii().stream().sorted(Comparator.comparingDouble(LinieDto::linie)).map(LinieDto::probabilitate).toList();
    }

    private static boolean nemonoton(List<Double> p) {
        for (int i = 1; i < p.size(); i++) {
            if (p.get(i) != null && p.get(i - 1) != null && p.get(i) > p.get(i - 1) + 1e-9) {
                return true;
            }
        }
        return false;
    }

    // ---------------- piete ----------------

    private static List<Piata> piete() {
        List<Piata> out = new ArrayList<>();
        int k = 0;
        for (double l : new double[]{0.5, 1.5, 2.5, 3.5, 4.5}) {
            out.add(new Piata("goluri peste " + l, Latura.MECI, v -> v.gS() + v.gO() > l,
                    a -> a.esGoluri() > 0 ? goluriPeste(a.s(), l) : null, k++));
        }
        out.add(new Piata("GG", Latura.MECI, v -> v.gS() > 0 && v.gO() > 0,
                a -> a.esGoluri() > 0 ? a.s().gg().probabilitate() : null, 5));
        out.add(new Piata("goluri R1 peste 0.5", Latura.MECI, v -> peste(v.htS(), v.htO(), 0.5),
                a -> a.esGoluri() > 0 ? a.s().reprize().golRepriza1() : null, 6));
        out.add(new Piata("goluri R1 peste 1.5", Latura.MECI, v -> peste(v.htS(), v.htO(), 1.5),
                a -> a.esGoluri() > 0 ? a.s().reprize().peste15Repriza1() : null, 7));
        out.add(new Piata("goluri R2 peste 0.5", Latura.MECI, v -> peste(r2(v.gS(), v.htS()), r2(v.gO(), v.htO()), 0.5),
                a -> a.esGoluri() > 0 ? a.s().reprize().golRepriza2() : null, 8));
        out.add(new Piata("goluri R2 peste 1.5", Latura.MECI, v -> peste(r2(v.gS(), v.htS()), r2(v.gO(), v.htO()), 1.5),
                a -> a.esGoluri() > 0 ? a.s().reprize().peste15Repriza2() : null, 9));
        for (double l : new double[]{7.5, 8.5, 9.5, 10.5}) {
            out.add(new Piata("cornere peste " + l, Latura.MECI, v -> peste(v.corS(), v.corO(), l),
                    a -> a.esCornere() > 0 ? linie(a.s().cornere(), l) : null, -1));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere gazde peste " + l, Latura.GAZDE, v -> peste(v.corS(), 0, l),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().gazde(), l) : null, -1));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere oaspeti peste " + l, Latura.OASPETI, v -> peste(v.corS(), 0, l),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().oaspeti(), l) : null, -1));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R1 peste " + l, Latura.MECI, v -> peste(v.cor1S(), v.cor1O(), l),
                    a -> a.esR1() > 0 ? linie(a.s().cornereReprize().repriza1(), l) : null, -1));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R2 peste " + l, Latura.MECI, v -> peste(v.cor2S(), v.cor2O(), l),
                    a -> a.esR2() > 0 ? linie(a.s().cornereReprize().repriza2(), l) : null, -1));
        }
        for (double l : new double[]{3.5, 4.5, 5.5}) {
            out.add(new Piata("cartonase peste " + l + " [G+R]", Latura.MECI, v -> peste(v.cartS(), v.cartO(), l),
                    a -> a.esCartonase() > 0 ? linie(a.s().cartonase(), l) : null, -1));
        }
        for (double l : new double[]{3.5, 4.5, 5.5}) {
            out.add(new Piata("cartonase peste " + l + " [app]", Latura.MECI, v -> peste(v.caS(), v.caO(), l),
                    a -> a.esCartonase() > 0 ? linie(a.s().cartonase(), l) : null, -1));
        }
        return out;
    }

    private static Boolean peste(Integer a, Integer b, double linie) {
        return a == null || b == null ? null : a + b > linie;
    }

    private static Integer r2(int ft, Integer ht) {
        return ht == null ? null : ft - ht;
    }

    private static Double linie(PiataDto p, double l) {
        return p == null ? null : p.linii().stream().filter(x -> x.linie() == l)
                .map(LinieDto::probabilitate).findFirst().orElse(null);
    }

    private static Double linieEchipa(List<LinieEchipaDto> linii, double l) {
        return linii.stream().filter(x -> x.linie() == l).map(LinieEchipaDto::probabilitate).findFirst().orElse(null);
    }

    private static Double goluriPeste(StatisticiAvansateDto s, double l) {
        Double dinLinii = linie(s.goluri(), l);
        if (dinLinii != null) {
            return dinLinii;
        }
        List<Double> d = s.intervalGoluri().distributie();
        double peste = 1.0;
        for (int k = 0; k < d.size() - 1; k++) {
            peste -= d.get(k);
            if (k + 0.5 == l) {
                return peste;
            }
        }
        return null;
    }

    // ---------------- control Lecce ----------------

    private void control(Meci m) {
        Piata p = piete.stream().filter(x -> x.nume().equals("cornere gazde peste 3.5")).findFirst().orElseThrow();
        Aplicatie[] app = aplicatie(m);
        control.append(String.format(Locale.ROOT, "fixture %d (%s, liga %d, sezon %s, status %s), piata: Lecce peste 3.5 cornere%n",
                m.id(), m.kickoff(), m.f().getLeagueId(), m.f().getSeasonYear(), m.f().getStatusShort(), p.nume()));
        control.append(String.format(Locale.ROOT, "  A model  = %.2f%%%n", 100 * p.aplicatie().apply(app[0])));
        control.append(String.format(Locale.ROOT, "  A afisat = %.2f%%%n", 100 * p.aplicatie().apply(app[1])));
        controlNumaratoare(m);
        control.append('\n');
    }

    private void controlNumaratoare(Meci m) {
        NumaratoareMeci n = numaratoare(m);
        Numaratoare.Rezultat r = n.rezultat(CodPiata.CORNERE_GAZDE_PESTE, 3.5);
        Double rata = n.rataLigii(CodPiata.CORNERE_GAZDE_PESTE, 3.5);
        control.append(String.format(Locale.ROOT, "  numaratoare = %d/%d (seturi %s), rata ligii = %s, C10 = %s%n",
                r.reusite(), r.total(), r.seturi(), rata,
                rata == null ? "-" : String.format(Locale.ROOT, "%.4f",
                        ro.golstat.stats.numaratoare.BlendNumaratoare.c10(r.reusite(), r.total(), rata))));
    }

    // ---------------- incarcare ----------------

    private static Connection conexiune() throws Exception {
        String url = System.getenv().getOrDefault("GOLSTAT_BACKTEST_URL",
                "jdbc:mysql://localhost:3306/golstat_bzz?serverTimezone=UTC");
        return DriverManager.getConnection(url, "golstat", "golstat");
    }

    private static long meciControl(Connection c, String gazde, String oaspeti) throws Exception {
        String sql = "select f.id from fixture f join team h on h.id = f.home_team_id join team a on a.id = f.away_team_id"
                + " where h.name like '%" + gazde + "%' and a.name like '%" + oaspeti + "%' order by f.kickoff desc limit 1";
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                throw new IllegalStateException("Nu gasesc " + gazde + " - " + oaspeti);
            }
            return rs.getLong(1);
        }
    }

    private List<Meci> incarca(Connection c, List<Long> controale) throws Exception {
        statistici = new HashMap<>();
        List<FixtureTeamHalfStats> rr = new ArrayList<>();
        try (Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("""
                    select fixture_id, team_id, corner_kicks, fouls, yellow_cards, red_cards, cartonase,
                           shots_total, shots_on_goal
                    from fixture_team_stats""")) {
                while (rs.next()) {
                    FixtureTeamStats s = new FixtureTeamStats();
                    s.setFixtureId(rs.getLong(1));
                    s.setTeamId(rs.getLong(2));
                    s.setCornerKicks(rs.getObject(3, Integer.class));
                    s.setFouls(rs.getObject(4, Integer.class));
                    s.setYellowCards(rs.getObject(5, Integer.class));
                    s.setRedCards(rs.getObject(6, Integer.class));
                    s.setCartonase(rs.getObject(7, Integer.class));
                    s.setShotsTotal(rs.getObject(8, Integer.class));
                    s.setShotsOnGoal(rs.getObject(9, Integer.class));
                    statistici.computeIfAbsent(s.getFixtureId(), k -> new HashMap<>()).putIfAbsent(s.getTeamId(), s);
                }
            }
            try (ResultSet rs = st.executeQuery("select fixture_id, team_id, half, corner_kicks from fixture_team_half_stats")) {
                while (rs.next()) {
                    FixtureTeamHalfStats h = new FixtureTeamHalfStats();
                    h.setFixtureId(rs.getLong(1));
                    h.setTeamId(rs.getLong(2));
                    h.setHalf(rs.getInt(3));
                    h.setCornerKicks(rs.getObject(4, Integer.class));
                    rr.add(h);
                }
            }
        }
        reprize = CountSampleMapper.reprizePerMeci(rr);
        randuriReprize = rr.stream().collect(java.util.stream.Collectors.groupingBy(FixtureTeamHalfStats::getFixtureId));

        String ids = controale.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        String sql = """
                select f.id, f.league_id, f.season_year, f.kickoff, f.home_team_id, f.away_team_id, f.status_short,
                       f.referee, f.goals_home, f.goals_away, f.score_ft_home, f.score_ft_away,
                       f.score_ht_home, f.score_ht_away, l.type, f.round
                from fixture f left join league l on l.id = f.league_id
                where f.kickoff is not null and f.home_team_id is not null and f.away_team_id is not null
                  and (f.status_short in ('FT', 'AET', 'PEN') or f.id in (%s))
                """.formatted(ids);
        List<Meci> out = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                Fixture f = new Fixture();
                f.setId(rs.getLong(1));
                f.setLeagueId(rs.getObject(2, Long.class));
                f.setSeasonYear(rs.getObject(3, Integer.class));
                f.setKickoff(rs.getTimestamp(4).toLocalDateTime().atOffset(ZoneOffset.UTC));
                f.setHomeTeamId(rs.getLong(5));
                f.setAwayTeamId(rs.getLong(6));
                f.setStatusShort(rs.getString(7));
                f.setReferee(rs.getString(8));
                f.setGoalsHome(rs.getObject(9, Integer.class));
                f.setGoalsAway(rs.getObject(10, Integer.class));
                f.setScoreFtHome(rs.getObject(11, Integer.class));
                f.setScoreFtAway(rs.getObject(12, Integer.class));
                f.setScoreHtHome(rs.getObject(13, Integer.class));
                f.setScoreHtAway(rs.getObject(14, Integer.class));
                f.setRound(rs.getString(16));
                out.add(meci(f, rs.getString(15)));
            }
        }
        out.sort(Comparator.comparing(Meci::kickoff).thenComparing(Meci::id));
        return out;
    }

    private Meci meci(Fixture f, String tip) {
        Map<Long, FixtureTeamStats> st = statistici.getOrDefault(f.getId(), Map.of());
        FixtureTeamStats h = st.get(f.getHomeTeamId());
        FixtureTeamStats a = st.get(f.getAwayTeamId());
        Map<String, FixtureTeamHalfStats> r = reprize.getOrDefault(f.getId(), Map.of());
        return new Meci(f, tip, f.getRound() != null && f.getRound().startsWith("Qualification"),
                nz(f.getScoreFtHome() != null ? f.getScoreFtHome() : f.getGoalsHome()),
                nz(f.getScoreFtAway() != null ? f.getScoreFtAway() : f.getGoalsAway()),
                f.getScoreHtHome(), f.getScoreHtAway(),
                h != null ? h.getCornerKicks() : null, a != null ? a.getCornerKicks() : null,
                galbeneRosii(h), galbeneRosii(a),
                h != null ? StatsHistoryService.totalCartonase(h) : null,
                a != null ? StatsHistoryService.totalCartonase(a) : null,
                cornereRepriza(r, f.getHomeTeamId(), 1), cornereRepriza(r, f.getAwayTeamId(), 1),
                cornereRepriza(r, f.getHomeTeamId(), 2), cornereRepriza(r, f.getAwayTeamId(), 2));
    }

    private static Integer galbeneRosii(FixtureTeamStats s) {
        if (s == null || (s.getYellowCards() == null && s.getRedCards() == null)) {
            return null;
        }
        return nz(s.getYellowCards()) + nz(s.getRedCards());
    }

    private static Integer cornereRepriza(Map<String, FixtureTeamHalfStats> r, long echipa, int repriza) {
        FixtureTeamHalfStats h = r.get(echipa + ":" + repriza);
        return h != null ? h.getCornerKicks() : null;
    }

    private static int nz(Integer v) {
        return v != null ? v : 0;
    }

    // ---------------- Platt (copiat din BacktestVarianteGoluriTest) ----------------

    private static double logit(double p) {
        double q = Math.max(1e-4, Math.min(1 - 1e-4, p));
        return Math.log(q / (1 - q));
    }

    private static double sigmoid(double z) {
        return 1 / (1 + Math.exp(-z));
    }

    private static double[] platt(List<double[]> xy) {
        double a = 1;
        double b = 0;
        for (int it = 0; it < 50; it++) {
            double ga = 0, gb = 0, haa = 1e-6, hab = 0, hbb = 1e-6;
            for (double[] e : xy) {
                double x = logit(e[0]);
                double s = sigmoid(a * x + b);
                double w = s * (1 - s);
                ga += (s - e[1]) * x;
                gb += s - e[1];
                haa += w * x * x;
                hab += w * x;
                hbb += w;
            }
            double det = haa * hbb - hab * hab;
            double da = (hbb * ga - hab * gb) / det;
            double db = (haa * gb - hab * ga) / det;
            a -= da;
            b -= db;
            if (Math.abs(da) + Math.abs(db) < 1e-9) {
                break;
            }
        }
        return new double[]{a, b};
    }

    // ---------------- raport ----------------

    private void scrieRaport(int testate) throws Exception {
        StringBuilder sb = new StringBuilder();
        // taietura: meciurile cu cel putin un rand evaluat, cronologic; primele 50% = TRAIN
        Map<Long, OffsetDateTime> evaluate = new HashMap<>();
        randuri.forEach(r -> evaluate.put(r.id(), r.kickoff()));
        List<Map.Entry<Long, OffsetDateTime>> ord = evaluate.entrySet().stream()
                .sorted(Map.Entry.<Long, OffsetDateTime>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .toList();
        Map.Entry<Long, OffsetDateTime> taiere = ord.get(ord.size() / 2);
        String forta = System.getenv("GOLSTAT_BACKTEST_CUT");
        OffsetDateTime cutKo = taiere.getValue();
        long cutId = taiere.getKey();
        if (forta != null && !forta.isBlank()) {
            String[] x = forta.split("\\|");
            cutKo = OffsetDateTime.parse(x[0]);
            cutId = Long.parseLong(x[1]);
        }
        final OffsetDateTime ck = cutKo;
        final long ci = cutId;
        Predicate<Rand> test = r -> r.kickoff().isAfter(ck) || (r.kickoff().isEqual(ck) && r.id() >= ci);

        // Platt onest: potrivit doar pe TRAIN, pe randurile fiecarei piete
        DoubleUnaryOperator[] onest = new DoubleUnaryOperator[10];
        onest[6] = onest[8] = p -> p;
        StringBuilder coef = new StringBuilder();
        if (DUPA) {
            for (int k = 0; k < piete.size(); k++) {
                int idx = piete.get(k).onest();
                if (idx < 0 || idx == 6 || idx == 8) {
                    continue;
                }
                int kk = k;
                List<double[]> xy = randuri.stream().filter(r -> r.piata() == kk && !test.test(r))
                        .map(r -> new double[]{r.brut()[idx], r.y() ? 1 : 0}).toList();
                double[] ab = platt(xy);
                onest[idx] = p -> sigmoid(ab[0] * logit(p) + ab[1]);
                coef.append(String.format(Locale.ROOT, "  %-22s TRAIN n=%d a=%.4f b=%.4f%n", piete.get(k).nume(), xy.size(), ab[0], ab[1]));
            }
        }
        DoubleUnaryOperator[] prod = DUPA ? calibrareProductie() : null;
        double maxDif = 0;

        String[] scopuri = {"ALL", "TRAIN", "TEST"};
        Map<String, Acc> acc = new LinkedHashMap<>();
        for (Rand r : randuri) {
            Piata p = piete.get(r.piata());
            double[] pr = new double[4];
            pr[0] = r.a();
            pr[1] = r.af();
            pr[2] = Double.NaN;
            if (DUPA && p.onest() >= 0) {
                pr[2] = onest(r.brut(), onest, p.onest());
                maxDif = Math.max(maxDif, Math.abs(onest(r.brut(), prod, p.onest()) - r.a()));
            }
            pr[3] = r.d();
            String[] sc = {"ALL", test.test(r) ? "TEST" : "TRAIN"};
            for (String s : sc) {
                for (int v = 0; v < 4; v++) {
                    if (!Double.isNaN(pr[v])) {
                        acc.computeIfAbsent(r.piata() + "|" + s + "|" + v, x -> new Acc()).add(pr[v], r.y());
                    }
                }
            }
        }

        sb.append("VERIFICARE FINALA — ").append(ETICHETA).append('\n');
        sb.append("meciuri de campionat testate: ").append(testate).append(", meciuri cu >=1 rand evaluat: ").append(ord.size())
                .append(", randuri: ").append(randuri.size()).append('\n');
        sb.append("taiere TRAIN/TEST (primul meci TEST): ").append(ck).append(" | fixture ").append(ci)
                .append("   (env GOLSTAT_BACKTEST_CUT=").append(ck).append('|').append(ci).append(")\n");
        sb.append(String.format(Locale.ROOT, "meciuri TEST: %d%n", ord.stream().filter(e ->
                e.getValue().isAfter(ck) || (e.getValue().isEqual(ck) && e.getKey() >= ci)).count()));
        if (DUPA) {
            sb.append(String.format(Locale.ROOT, "verificare replica Platt productie vs A model (max |dif| pe randuri de goluri): %.6f%n", maxDif));
            sb.append("Platt onest (TRAIN):\n").append(coef);
        }
        sb.append("\nCONTROL\n").append(control).append('\n');

        sb.append("INVARIANTI (meciuri testate: ").append(meciuriInvarianti).append(")\n");
        invarianti.forEach((k, v) -> sb.append(String.format(Locale.ROOT, "  %-40s %5d / %d%n", k, v[0], v[1])));

        sb.append("\nREZULTATE (bias in pp, skill = 1 - Brier/Brier(D) in %)\n");
        sb.append(String.format(Locale.ROOT, "%-30s %-5s %-8s %5s %7s %7s %6s %7s %7s%n",
                "piata", "scop", "var", "n", "prezis", "real", "bias", "brier", "skill"));
        for (int k = 0; k < piete.size(); k++) {
            for (String s : scopuri) {
                Acc d = acc.get(k + "|" + s + "|3");
                if (d == null) {
                    continue;
                }
                for (int v = 0; v < 4; v++) {
                    Acc a = acc.get(k + "|" + s + "|" + v);
                    if (a == null) {
                        continue;
                    }
                    sb.append(String.format(Locale.ROOT, "%-30s %-5s %-8s %5d %6.2f%% %6.2f%% %+6.2f %7.4f %+6.2f%n",
                            piete.get(k).nume(), s, VAR[v], a.n, 100 * a.pred / a.n, 100 * a.actual / a.n, a.bias(), a.br(),
                            100 * (1 - a.br() / d.br())));
                }
            }
            sb.append('\n');
        }

        sb.append("CALIBRARE (bin 10%: n, prezis->real)\n");
        for (int k = 0; k < piete.size(); k++) {
            for (String s : new String[]{"ALL", "TEST"}) {
                for (int v = 0; v < 4; v++) {
                    Acc a = acc.get(k + "|" + s + "|" + v);
                    if (a != null) {
                        sb.append(String.format(Locale.ROOT, "%-30s %-5s %-8s%s%n", piete.get(k).nume(), s, VAR[v], a.bins()));
                    }
                }
            }
        }

        sb.append("\nCRITERII pe TEST: (1) skill>=0 vs D; (2) |bias|<=1pp [relaxat: |bias|<=max(1,|bias D|)];\n")
                .append("  (3) fiecare bin 10% cu >=100 meciuri in +-4pp, pe TEST si pe ALL\n");
        sb.append(String.format(Locale.ROOT, "%-30s %-8s %7s %7s %7s | %-5s %-5s %-5s %-5s %-5s%n", "piata", "var",
                "skill", "bias", "biasD", "skill", "bias", "biasR", "calT", "calA"));
        StringBuilder esecuri = new StringBuilder();
        for (int k = 0; k < piete.size(); k++) {
            Acc dT = acc.get(k + "|TEST|3");
            if (dT == null) {
                continue;
            }
            for (int v = 0; v < 3; v++) {
                Acc t = acc.get(k + "|TEST|" + v);
                Acc a = acc.get(k + "|ALL|" + v);
                if (t == null) {
                    continue;
                }
                double skill = 100 * (1 - t.br() / dT.br());
                boolean c1 = skill >= 0;
                boolean c2 = Math.abs(t.bias()) <= 1;
                boolean c2r = Math.abs(t.bias()) <= Math.max(1, Math.abs(dT.bias()));
                StringBuilder detT = new StringBuilder();
                StringBuilder detA = new StringBuilder();
                boolean c3t = t.calOk(detT);
                boolean c3a = a.calOk(detA);
                sb.append(String.format(Locale.ROOT, "%-30s %-8s %+7.2f %+7.2f %+7.2f | %-5s %-5s %-5s %-5s %-5s%n",
                        piete.get(k).nume(), VAR[v], skill, t.bias(), dT.bias(), pf(c1), pf(c2), pf(c2r), pf(c3t), pf(c3a)));
                if (!(c1 && c2 && c3t && c3a)) {
                    esecuri.append(String.format(Locale.ROOT, "  %-30s %-8s:%s%s%s%s%s%s%n", piete.get(k).nume(), VAR[v],
                            c1 ? "" : String.format(Locale.ROOT, " skill %+.2f<0;", skill),
                            c2 ? "" : String.format(Locale.ROOT, " |bias| %.2f>1 (D %.2f, relaxat %s);", t.bias(), dT.bias(), pf(c2r)),
                            c3t ? "" : " cal TEST:", detT,
                            c3a ? "" : " cal ALL:", detA));
                }
            }
        }
        sb.append("\nESECURI\n").append(esecuri);

        Path out = Path.of(System.getenv().getOrDefault("GOLSTAT_BACKTEST_OUT", "build/verificare-finala.txt"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sb.toString());
    }

    private static String pf(boolean b) {
        return b ? "PASS" : "FAIL";
    }
}
