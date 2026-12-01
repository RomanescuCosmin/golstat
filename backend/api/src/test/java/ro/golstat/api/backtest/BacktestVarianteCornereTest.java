package ro.golstat.api.backtest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.preview.StatisticiAvansateBuilder;
import ro.golstat.api.preview.StatisticiAvansateBuilder.FerestreEchipa;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataDto;
import ro.golstat.api.stats.CountLeagueAverages;
import ro.golstat.api.stats.CountSampleMapper;
import ro.golstat.api.stats.IstoricCounturi;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchSampleMapper;
import ro.golstat.api.stats.StatsHistoryService;
import ro.golstat.stats.cards.RefereeFactor;
import ro.golstat.stats.goals.ForteAdversari;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.math.NegativeBinomial;
import ro.golstat.stats.math.Poisson;
import ro.golstat.stats.math.Shrinkage;
import ro.golstat.stats.model.MatchLocation;
import ro.golstat.stats.model.MatchSample;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Variante de corectie pentru cornere (total, echipe, reprize) si cartonase, pe aceleasi meciuri ca
 * {@link BacktestNumaratoareTest}. Parametrii se aleg pe primele 50% meciuri evaluate (TRAIN), raportul principal
 * e pe restul (TEST). Ruleaza doar cu {@code GOLSTAT_BACKTEST=1}.
 */
@EnabledIfEnvironmentVariable(named = "GOLSTAT_BACKTEST", matches = "1")
class BacktestVarianteCornereTest {

    private static final int FEREASTRA = 7;
    private static final int MIN_SET = 3;
    private static final int MIN_MECIURI_LIGA = 20;
    private static final int ISTORIC_APLICATIE = 40;
    private static final int MIN_REZIDUURI = 150;
    private static final int PLATT_START = 300;
    private static final int PLATT_PAS = 25;
    private static final int[] KC = {10, 20, 30, 50};
    private static final double[] KS = {3, 10, 15, 20, 30};
    private static final double[] WB = {0.25, 0.5, 0.75};
    private static final long CONTROL = 210182;
    private static final Set<String> TERMINAL = Set.of("FT", "AET", "PEN");
    private static final List<String> FINALE = List.of("A", "A-rep", "B", "D", "C*", "Pois*", "NB*", "Blend*",
            "P(A)", "P(NB*)", "P(Blend*)");

    enum Latura { MECI, GAZDE, OASPETI }

    enum Stat { COR, CART }

    enum Forma { MULT, ADD }

    enum Fer { VEN_LS, VEN_ALL, ALL_LS }

    enum Grupa { CORNERE_TOTAL, CORNERE_GAZDE, CORNERE_OASPETI, CORNERE_R1, CORNERE_R2, CARTONASE }

    record Cfg(Forma forma, double k, Fer fer) {
        String nume() {
            return forma + " K" + (int) k + " " + fer;
        }
    }

    private static final List<Cfg> CFG = cfg();

    private static List<Cfg> cfg() {
        List<Cfg> out = new ArrayList<>();
        for (Forma f : Forma.values()) {
            for (double k : KS) {
                for (Fer w : Fer.values()) {
                    out.add(new Cfg(f, k, w));
                }
            }
        }
        return out;
    }

    record Meci(Fixture f, String tipLiga, boolean calificare, int gG, int gO, Integer htG, Integer htO,
                Integer corG, Integer corO, Integer cartG, Integer cartO,
                Integer cor1G, Integer cor1O, Integer cor2G, Integer cor2O) {
        long id() {
            return f.getId();
        }

        OffsetDateTime kickoff() {
            return f.getKickoff();
        }

        long gazde() {
            return f.getHomeTeamId();
        }

        long oaspeti() {
            return f.getAwayTeamId();
        }

        boolean terminat() {
            return TERMINAL.contains(f.getStatusShort());
        }
    }

    record Vedere(OffsetDateTime kickoff, int gS, int gO, Integer htS, Integer htO, Integer corS, Integer corO,
                  Integer cartS, Integer cartO, Integer cor1S, Integer cor1O, Integer cor2S, Integer cor2O) {
        Vedere intoarsa() {
            return new Vedere(kickoff, gO, gS, htO, htS, corO, corS, cartO, cartS, cor1O, cor1S, cor2O, cor2S);
        }
    }

    record Aplicatie(StatisticiAvansateDto s, int esCornere, int esCartonase, int esR1, int esR2) {
    }

    record Piata(String nume, Grupa grupa, double linie, Latura latura, Function<Vedere, Boolean> pariu,
                 Function<Vedere, String> valoare, Function<Aplicatie, Double> aplicatie) {
    }

    record Set4(List<Vedere> ga, List<Vedere> gt, List<Vedere> od, List<Vedere> ot) {
        List<List<Vedere>> toate() {
            return List.of(ga, gt, od, ot);
        }
    }

    record Win(double att, double conc, int n) {
    }

    record Lam(double h, double o) {
        double total() {
            return h + o;
        }
    }

    record Modele(long liga, Map<Cfg, Lam> cor, Map<Cfg, Lam> cart, double cota1, double arbitru) {
    }

    record Rand(OffsetDateTime kickoff, boolean real, Map<String, Double> p) {
    }

    static final class Rez {
        double sl;
        double sl2;
        double se2;
        int n;

        void add(double lam, double y) {
            sl += lam;
            sl2 += lam * lam;
            se2 += (y - lam) * (y - lam);
            n++;
        }

        /** Metoda momentelor: E(y−λ)² = λ + λ²/r. */
        double r() {
            double d = se2 - sl;
            return d <= 0 ? 500 : Math.max(1, Math.min(500, sl2 / d));
        }
    }

    record Metrici(int n, double pred, double act, double brier, double brierD) {
        double bias() {
            return 100 * (pred - act);
        }

        double skill() {
            return brierD > 0 ? 100 * (1 - brier / brierD) : 0;
        }
    }

    private final List<Piata> piete = piete();
    private final Map<String, List<Rand>> randuri = new LinkedHashMap<>();
    private final Map<String, Rez> rez = new HashMap<>();
    private final Map<Long, List<Meci>> istoricEchipa = new HashMap<>();
    private final Map<String, List<Meci>> istoricLiga = new HashMap<>();
    private final Map<String, List<Meci>> istoricArbitru = new HashMap<>();
    private final double[] goluriGlobal = new double[2];
    private Map<Long, Map<Long, FixtureTeamStats>> statistici;
    private Map<Long, Map<String, FixtureTeamHalfStats>> reprize;
    private Map<Long, List<FixtureTeamHalfStats>> randuriReprize;
    private Map<Long, String> numeLigi;
    private Map<Long, String> numeEchipe;
    private final StringBuilder control = new StringBuilder();
    private Map<String, Double> controlPred;
    private OffsetDateTime controlKickoff;
    private final Map<String, Double> rControl = new LinkedHashMap<>();

    @Test
    void backtest() throws Exception {
        List<Meci> meciuri;
        try (Connection c = conexiune()) {
            meciuri = incarca(c, List.of(CONTROL));
        }
        int testate = 0;
        int i = 0;
        while (i < meciuri.size()) {
            int j = i;
            while (j < meciuri.size() && meciuri.get(j).kickoff().isEqual(meciuri.get(i).kickoff())) {
                j++;
            }
            List<Meci> grup = meciuri.subList(i, j);
            List<Runnable> dupa = new ArrayList<>();
            for (Meci m : grup) {
                if (m.id() == CONTROL) {
                    control(m);
                }
                if (m.terminat() && "League".equals(m.tipLiga()) && !m.calificare() && m.f().getSeasonYear() != null
                        && m.f().getLeagueId() != null) {
                    testate++;
                    Modele mo = modele(m);
                    evalueaza(m, mo);
                    dupa.add(() -> reziduuri(m, mo));
                }
            }
            dupa.forEach(Runnable::run);
            grup.stream().filter(Meci::terminat).forEach(this::adauga);
            i = j;
        }
        scrieRaport(testate);
    }

    // ---------------- seturi B/C/D (copiate din BacktestNumaratoareTest) ----------------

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

    private Set4 seturi(Meci m, Piata p) {
        long gazde = m.gazde();
        long oaspeti = m.oaspeti();
        long subiect = p.latura() == Latura.OASPETI ? oaspeti : gazde;
        long liga = m.f().getLeagueId();
        int sezon = m.f().getSeasonYear();
        Predicate<Meci> areDate = x -> p.pariu().apply(vedere(x, gazde)) != null;
        Function<List<Meci>, List<Vedere>> prin = l -> l.stream()
                .map(x -> {
                    long proprietar = x.gazde() == gazde || x.oaspeti() == gazde ? gazde : oaspeti;
                    Vedere v = vedere(x, proprietar);
                    return proprietar == subiect ? v : v.intoarsa();
                }).toList();
        List<Meci> istG = istoricEchipa.getOrDefault(gazde, List.of());
        List<Meci> istO = istoricEchipa.getOrDefault(oaspeti, List.of());
        return new Set4(
                prin.apply(esantion(istG, gazde, liga, sezon, m.kickoff(), true, areDate)),
                prin.apply(esantion(istG, gazde, liga, sezon, m.kickoff(), null, areDate)),
                prin.apply(esantion(istO, oaspeti, liga, sezon, m.kickoff(), false, areDate)),
                prin.apply(esantion(istO, oaspeti, liga, sezon, m.kickoff(), null, areDate)));
    }

    private static int reusite(List<Vedere> set, Piata p) {
        return (int) set.stream().filter(v -> Boolean.TRUE.equals(p.pariu().apply(v))).count();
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
        Vedere v = new Vedere(m.kickoff(), m.gG(), m.gO(), m.htG(), m.htO(), m.corG(), m.corO(), m.cartG(), m.cartO(),
                m.cor1G(), m.cor1O(), m.cor2G(), m.cor2O());
        return m.gazde() == echipa ? v : v.intoarsa();
    }

    // ---------------- evaluare ----------------

    private void evalueaza(Meci m, Modele mo) {
        Aplicatie app = aplicatie(m);
        for (Piata p : piete) {
            Boolean real = p.pariu().apply(subiect(m, p));
            if (real == null) {
                continue;
            }
            Map<String, Double> pr = predictii(m, p, app, mo, true, null);
            if (pr != null) {
                randuri.computeIfAbsent(p.nume(), k -> new ArrayList<>()).add(new Rand(m.kickoff(), real, pr));
            }
        }
    }

    private Map<String, Double> predictii(Meci m, Piata p, Aplicatie app, Modele mo, boolean strict, int[] nh) {
        Double a = p.aplicatie().apply(app);
        Double rata = rataLigii(istoricLiga.getOrDefault(cheieLiga(m), List.of()), p);
        Set4 s = seturi(m, p);
        if (strict && (a == null || !Double.isFinite(a) || rata == null
                || s.toate().stream().anyMatch(l -> l.size() < MIN_SET))) {
            return null;
        }
        int n = 0;
        int hits = 0;
        for (List<Vedere> set : s.toate()) {
            n += set.size();
            hits += reusite(set, p);
        }
        if (nh != null) {
            nh[0] = hits;
            nh[1] = n;
        }
        double d = rata == null ? Double.NaN : rata;
        Map<String, Double> pr = new LinkedHashMap<>();
        pr.put("A", a == null ? Double.NaN : a);
        pr.put("B", n > 0 ? (double) hits / n : Double.NaN);
        pr.put("D", d);
        for (int k : KC) {
            pr.put("C" + k, (hits + k * d) / (n + k));
        }
        String liga = String.valueOf(mo.liga());
        double l = p.linie();
        for (Cfg c : CFG) {
            String b = "M " + c.nume() + " ";
            Lam cor = mo.cor().get(c);
            switch (p.grupa()) {
                case CORNERE_TOTAL -> {
                    pr.put(b + "POIS", Poisson.probabilityOver(cor.total(), l));
                    pr.put(b + "NBC", pesteConvolutie(cor.h(), cor.o(), r(c, "team", liga, 50), l));
                    pr.put(b + "NBT", NegativeBinomial.probabilityOver(cor.total(), r(c, "tot", liga, 50), l));
                }
                case CORNERE_GAZDE, CORNERE_OASPETI -> {
                    double x = p.grupa() == Grupa.CORNERE_GAZDE ? cor.h() : cor.o();
                    pr.put(b + "POIS", Poisson.probabilityOver(x, l));
                    pr.put(b + "NB", NegativeBinomial.probabilityOver(x, r(c, "team", liga, 50), l));
                }
                case CORNERE_R1, CORNERE_R2 -> {
                    boolean r1 = p.grupa() == Grupa.CORNERE_R1;
                    double x = cor.total() * (r1 ? mo.cota1() : 1 - mo.cota1());
                    pr.put(b + "POIS", Poisson.probabilityOver(x, l));
                    pr.put(b + "NBT", NegativeBinomial.probabilityOver(x, r(c, r1 ? "r1" : "r2", liga, 50), l));
                }
                case CARTONASE -> {
                    Lam k = mo.cart().get(c);
                    for (boolean ref : new boolean[]{true, false}) {
                        double x = k.total() * (ref ? mo.arbitru() : 1);
                        String pre = b + (ref ? "ref " : "noref ");
                        pr.put(pre + "r8", NegativeBinomial.probabilityOver(x, 8, l));
                        pr.put(pre + "r16", NegativeBinomial.probabilityOver(x, 16, l));
                        pr.put(pre + "rE", NegativeBinomial.probabilityOver(x, r(c, ref ? "cart1" : "cart0", liga, 10), l));
                    }
                }
            }
        }
        return pr;
    }

    private static double pesteConvolutie(double l1, double l2, double r, double linie) {
        int prag = (int) Math.floor(linie);
        double[] a = pmf(l1, r, prag);
        double[] b = pmf(l2, r, prag);
        double sub = 0;
        for (int s = 0; s <= prag; s++) {
            for (int i = 0; i <= s; i++) {
                sub += a[i] * b[s - i];
            }
        }
        return Math.max(0, 1 - sub);
    }

    private static double[] pmf(double mean, double r, int max) {
        double[] out = new double[max + 1];
        double p = r / (r + mean);
        double t = Math.pow(p, r);
        out[0] = t;
        for (int i = 1; i <= max; i++) {
            t *= (i - 1 + r) / i * (1 - p);
            out[i] = t;
        }
        return out;
    }

    private double r(Cfg c, String tip, String liga, double implicit) {
        Rez l = rez.get(c.nume() + "|" + tip + "|" + liga);
        if (l != null && l.n >= MIN_REZIDUURI) {
            return l.r();
        }
        Rez g = rez.get(c.nume() + "|" + tip + "|*");
        return g != null && g.n >= MIN_REZIDUURI ? g.r() : implicit;
    }

    private void reziduuri(Meci m, Modele mo) {
        String liga = String.valueOf(mo.liga());
        for (Cfg c : CFG) {
            Lam l = mo.cor().get(c);
            if (m.corG() != null && m.corO() != null) {
                adaugaRez(c, "team", liga, l.h(), m.corG());
                adaugaRez(c, "team", liga, l.o(), m.corO());
                adaugaRez(c, "tot", liga, l.total(), m.corG() + m.corO());
            }
            if (m.cor1G() != null && m.cor1O() != null) {
                adaugaRez(c, "r1", liga, l.total() * mo.cota1(), m.cor1G() + m.cor1O());
            }
            if (m.cor2G() != null && m.cor2O() != null) {
                adaugaRez(c, "r2", liga, l.total() * (1 - mo.cota1()), m.cor2G() + m.cor2O());
            }
            Lam k = mo.cart().get(c);
            if (m.cartG() != null && m.cartO() != null) {
                adaugaRez(c, "cart1", liga, k.total() * mo.arbitru(), m.cartG() + m.cartO());
                adaugaRez(c, "cart0", liga, k.total(), m.cartG() + m.cartO());
            }
        }
    }

    private void adaugaRez(Cfg c, String tip, String liga, double lam, double y) {
        rez.computeIfAbsent(c.nume() + "|" + tip + "|" + liga, x -> new Rez()).add(lam, y);
        rez.computeIfAbsent(c.nume() + "|" + tip + "|*", x -> new Rez()).add(lam, y);
    }

    // ---------------- modele noi ----------------

    private Modele modele(Meci m) {
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        double[] mc = mediiLocatie(liga, Stat.COR, 5.4, 4.6);
        double[] mk = mediiLocatie(liga, Stat.CART, 2.0, 2.2);
        double s1 = 0;
        double s2 = 0;
        for (Meci x : liga) {
            if (x.cor1G() != null && x.cor1O() != null && x.cor2G() != null && x.cor2O() != null) {
                s1 += x.cor1G() + x.cor1O();
                s2 += x.cor2G() + x.cor2O();
            }
        }
        return new Modele(m.f().getLeagueId(), lambdas(m, Stat.COR, mc), lambdas(m, Stat.CART, mk),
                s1 + s2 > 0 ? s1 / (s1 + s2) : 0.45, arbitruGalbeneRosii(m.f().getReferee(), mk[0] + mk[1]));
    }

    private static Integer val(Vedere v, Stat s, boolean facute) {
        return s == Stat.COR ? (facute ? v.corS() : v.corO()) : (facute ? v.cartS() : v.cartO());
    }

    private static double[] mediiLocatie(List<Meci> liga, Stat s, double fh, double fa) {
        double h = 0;
        double a = 0;
        int n = 0;
        for (Meci x : liga) {
            Vedere v = vedere(x, x.gazde());
            if (val(v, s, true) != null && val(v, s, false) != null) {
                h += val(v, s, true);
                a += val(v, s, false);
                n++;
            }
        }
        return n > 0 && h > 0 && a > 0 ? new double[]{h / n, a / n} : new double[]{fh, fa};
    }

    private Map<Cfg, Lam> lambdas(Meci m, Stat s, double[] mm) {
        Map<Fer, Win[]> w = new EnumMap<>(Fer.class);
        for (Fer f : Fer.values()) {
            w.put(f, new Win[]{
                    win(lista(m, m.gazde(), true, f, s), m.gazde(), true, s, mm, f == Fer.ALL_LS),
                    win(lista(m, m.oaspeti(), false, f, s), m.oaspeti(), false, s, mm, f == Fer.ALL_LS)});
        }
        Map<Cfg, Lam> out = new HashMap<>();
        for (Cfg c : CFG) {
            Win[] x = w.get(c.fer());
            out.put(c, lam(c, x[0], x[1], mm[0], mm[1]));
        }
        return out;
    }

    private List<Meci> lista(Meci m, long echipa, boolean acasa, Fer f, Stat s) {
        Predicate<Meci> areDate = x -> {
            Vedere v = vedere(x, echipa);
            return val(v, s, true) != null && val(v, s, false) != null;
        };
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        return switch (f) {
            case VEN_LS -> esantion(ist, echipa, m.f().getLeagueId(), m.f().getSeasonYear(), m.kickoff(), acasa, areDate);
            case ALL_LS -> esantion(ist, echipa, m.f().getLeagueId(), m.f().getSeasonYear(), m.kickoff(), null, areDate);
            case VEN_ALL -> ultimeleAplicatie(echipa).stream()
                    .filter(x -> (x.gazde() == echipa) == acasa).filter(areDate).limit(FEREASTRA).toList();
        };
    }

    /** ALL_LS: un meci jucat pe cealalta locatie e rescalat cu raportul mediilor ligii pe locatie. */
    private static Win win(List<Meci> l, long echipa, boolean tinta, Stat s, double[] mm, boolean ajustare) {
        double sf = 0;
        double sa = 0;
        for (Meci x : l) {
            Vedere v = vedere(x, echipa);
            boolean acasa = x.gazde() == echipa;
            double f = val(v, s, true);
            double a = val(v, s, false);
            if (ajustare && acasa != tinta) {
                f *= (tinta ? mm[0] : mm[1]) / (acasa ? mm[0] : mm[1]);
                a *= (tinta ? mm[1] : mm[0]) / (acasa ? mm[1] : mm[0]);
            }
            sf += f;
            sa += a;
        }
        int n = l.size();
        return new Win(n == 0 ? 0 : sf / n, n == 0 ? 0 : sa / n, n);
    }

    private static Lam lam(Cfg c, Win g, Win o, double mH, double mA) {
        double k = c.k();
        if (c.forma() == Forma.MULT) {
            return new Lam(
                    mH * Shrinkage.toward(g.att() / mH, g.n(), 1, k) * Shrinkage.toward(o.conc() / mH, o.n(), 1, k),
                    mA * Shrinkage.toward(o.att() / mA, o.n(), 1, k) * Shrinkage.toward(g.conc() / mA, g.n(), 1, k));
        }
        return new Lam(
                (g.n() * g.att() + o.n() * o.conc() + k * mH) / (g.n() + o.n() + k),
                (o.n() * o.att() + g.n() * g.conc() + k * mA) / (o.n() + g.n() + k));
    }

    private double arbitruGalbeneRosii(String arbitru, double mediaLiga) {
        if (arbitru == null || arbitru.isBlank()) {
            return RefereeFactor.NEUTRAL;
        }
        double suma = 0;
        int meciuri = 0;
        for (Meci m : istoricArbitru.getOrDefault(arbitru, List.of())) {
            if (m.cartG() != null && m.cartO() != null) {
                suma += m.cartG() + m.cartO();
                meciuri++;
            }
        }
        return meciuri == 0 ? RefereeFactor.NEUTRAL : RefereeFactor.of(suma / meciuri, meciuri, mediaLiga);
    }

    // ---------------- A: copiat din BacktestNumaratoareTest ----------------

    private Aplicatie aplicatie(Meci m) {
        List<Meci> istG = ultimeleAplicatie(m.gazde());
        List<Meci> istO = ultimeleAplicatie(m.oaspeti());
        List<MatchSample> mostreG = istG.stream().map(x -> MatchSampleMapper.toSample(x.f(), m.gazde(), null)).toList();
        List<MatchSample> mostreO = istO.stream().map(x -> MatchSampleMapper.toSample(x.f(), m.oaspeti(), null)).toList();
        IstoricCounturi cG = CountSampleMapper.istoric(m.gazde(), istG.stream().map(Meci::f).toList(), statistici, reprize);
        IstoricCounturi cO = CountSampleMapper.istoric(m.oaspeti(), istO.stream().map(Meci::f).toList(), statistici, reprize);
        FerestreEchipa fG = StatisticiAvansateBuilder.ferestre(mostreG, cG, MatchLocation.HOME, PredictionService.WINDOW);
        FerestreEchipa fO = StatisticiAvansateBuilder.ferestre(mostreO, cO, MatchLocation.AWAY, PredictionService.WINDOW);
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        CountLeagueAverages medii = mediiCounturi(liga);
        Set<Long> adversari = new HashSet<>();
        mostreG.forEach(s -> adversari.add(s.opponentId()));
        mostreO.forEach(s -> adversari.add(s.opponentId()));
        MatchPrediction model = MatchGoalModel.predict(
                PredictionService.buildContext(mostreG, mostreO, mediiGoluri(liga), forte(adversari), false));
        StatisticiAvansateDto s = StatisticiAvansateBuilder.build(fG, fO, medii,
                factorArbitru(m.f().getReferee(), medii.cartonasePeMeci()), model, null);
        return new Aplicatie(s,
                fG.forma().cornere().size() + fO.forma().cornere().size(),
                fG.forma().cartonase().size() + fO.forma().cartonase().size(),
                fG.forma().cornereRepriza1().size() + fO.forma().cornereRepriza1().size(),
                fG.forma().cornereRepriza2().size() + fO.forma().cornereRepriza2().size());
    }

    private List<Meci> ultimeleAplicatie(long echipa) {
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        List<Meci> out = new ArrayList<>();
        for (int i = ist.size() - 1; i >= 0 && out.size() < ISTORIC_APLICATIE; i--) {
            out.add(ist.get(i));
        }
        return out;
    }

    private static LeagueAverages mediiGoluri(List<Meci> liga) {
        if (liga.isEmpty()) {
            return new LeagueAverages(1.45, 1.15);
        }
        return new LeagueAverages(liga.stream().mapToInt(Meci::gG).average().orElseThrow(),
                liga.stream().mapToInt(Meci::gO).average().orElseThrow());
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
        int randuriA = 0;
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
                    randuriA++;
                }
            }
        }
        if (randuriA == 0 || meciuri == 0) {
            return RefereeFactor.NEUTRAL;
        }
        return RefereeFactor.of(2 * suma / randuriA, meciuri, mediaLiga);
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

    // ---------------- piete ----------------

    private static List<Piata> piete() {
        List<Piata> out = new ArrayList<>();
        for (double l : new double[]{7.5, 8.5, 9.5, 10.5}) {
            out.add(new Piata("cornere peste " + l, Grupa.CORNERE_TOTAL, l, Latura.MECI,
                    v -> peste(v.corS(), v.corO(), l), null,
                    a -> a.esCornere() > 0 ? linie(a.s().cornere(), l) : null));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere gazde peste " + l, Grupa.CORNERE_GAZDE, l, Latura.GAZDE,
                    v -> peste(v.corS(), 0, l), v -> String.valueOf(v.corS()),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().gazde(), l) : null));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere oaspeti peste " + l, Grupa.CORNERE_OASPETI, l, Latura.OASPETI,
                    v -> peste(v.corS(), 0, l), v -> String.valueOf(v.corS()),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().oaspeti(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R1 peste " + l, Grupa.CORNERE_R1, l, Latura.MECI,
                    v -> peste(v.cor1S(), v.cor1O(), l), null,
                    a -> a.esR1() > 0 ? linie(a.s().cornereReprize().repriza1(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R2 peste " + l, Grupa.CORNERE_R2, l, Latura.MECI,
                    v -> peste(v.cor2S(), v.cor2O(), l), null,
                    a -> a.esR2() > 0 ? linie(a.s().cornereReprize().repriza2(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5, 5.5}) {
            out.add(new Piata("cartonase peste " + l, Grupa.CARTONASE, l, Latura.MECI,
                    v -> peste(v.cartS(), v.cartO(), l), null,
                    a -> a.esCartonase() > 0 ? linie(a.s().cartonase(), l) : null));
        }
        return out;
    }

    private static Boolean peste(Integer a, Integer b, double linie) {
        return a == null || b == null ? null : a + b > linie;
    }

    private static Double linie(PiataDto p, double l) {
        return p == null ? null : p.linii().stream().filter(x -> x.linie() == l)
                .map(LinieDto::probabilitate).findFirst().orElse(null);
    }

    private static Double linieEchipa(List<LinieEchipaDto> linii, double l) {
        return linii.stream().filter(x -> x.linie() == l).map(LinieEchipaDto::probabilitate).findFirst().orElse(null);
    }

    // ---------------- control ----------------

    private void control(Meci m) {
        Piata p = piete.stream().filter(x -> x.nume().equals("cornere gazde peste 3.5")).findFirst().orElseThrow();
        int[] nh = new int[2];
        controlPred = predictii(m, p, aplicatie(m), modele(m), false, nh);
        controlKickoff = m.kickoff();
        control.append(String.format(Locale.ROOT, "%s (%d) - %s (%d), fixture %d, %s UTC, status %s, piata: %s%n",
                numeEchipe.get(m.gazde()), m.gazde(), numeEchipe.get(m.oaspeti()), m.oaspeti(), m.id(),
                m.kickoff().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")), m.f().getStatusShort(), p.nume()));
        control.append(String.format(Locale.ROOT, "  B numaratoare = %d/%d = %.1f%%%n", nh[0], nh[1],
                nh[1] > 0 ? 100.0 * nh[0] / nh[1] : 0));
        for (Cfg c : CFG) {
            rControl.put(c.nume(), r(c, "team", String.valueOf(m.f().getLeagueId()), 50));
        }
    }

    // ---------------- post-procesare ----------------

    private List<Piata> pieteGrupa(Grupa g) {
        return piete.stream().filter(p -> p.grupa() == g && randuri.containsKey(p.nume())).toList();
    }

    private double brierTrain(Grupa g, String cheie) {
        double s = 0;
        for (Piata p : pieteGrupa(g)) {
            List<Rand> r = randuri.get(p.nume());
            for (int i = 0; i < r.size() / 2; i++) {
                double e = r.get(i).p().get(cheie) - (r.get(i).real() ? 1 : 0);
                s += e * e;
            }
        }
        return s;
    }

    private String alege(Grupa g, List<String> chei) {
        String best = null;
        double b = Double.MAX_VALUE;
        for (String k : chei) {
            double x = brierTrain(g, k);
            if (x < b) {
                b = x;
                best = k;
            }
        }
        return best;
    }

    private void alias(Grupa g, String nume, String cheie, Map<String, Double> extra) {
        for (Piata p : pieteGrupa(g)) {
            randuri.get(p.nume()).forEach(r -> r.p().put(nume, r.p().get(cheie)));
        }
        if (extra != null) {
            extra.put(nume, extra.get(cheie));
        }
    }

    private List<String> chei(Grupa g, Predicate<String> f) {
        Piata p = pieteGrupa(g).get(0);
        return randuri.get(p.nume()).get(0).p().keySet().stream().filter(f).toList();
    }

    private static double[] fitPlatt(List<Rand> r, int n, String cheie) {
        double a = 0;
        double b = 1;
        for (int it = 0; it < 30; it++) {
            double ga = 0;
            double gb = 0;
            double haa = 1e-6;
            double hab = 0;
            double hbb = 1e-6;
            for (int i = 0; i < n; i++) {
                double z = logit(r.get(i).p().get(cheie));
                double q = sigm(a + b * z);
                double e = q - (r.get(i).real() ? 1 : 0);
                double w = q * (1 - q);
                ga += e;
                gb += e * z;
                haa += w;
                hab += w * z;
                hbb += w * z * z;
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

    private static double logit(double p) {
        double q = Math.max(1e-4, Math.min(1 - 1e-4, p));
        return Math.log(q / (1 - q));
    }

    private static double sigm(double x) {
        return 1 / (1 + Math.exp(-x));
    }

    /** Platt rulant: fit doar pe randurile cu kickoff strict anterior, refacut la fiecare {@value #PLATT_PAS} noi. */
    private void platt(Grupa g, String baza, String out) {
        for (Piata p : pieteGrupa(g)) {
            List<Rand> r = randuri.get(p.nume());
            int disp = 0;
            int ultim = -1;
            double[] ab = null;
            for (Rand x : r) {
                while (disp < r.size() && r.get(disp).kickoff().isBefore(x.kickoff())) {
                    disp++;
                }
                if (disp >= PLATT_START && (ab == null || disp - ultim >= PLATT_PAS)) {
                    ab = fitPlatt(r, disp, baza);
                    ultim = disp;
                }
                double v = x.p().get(baza);
                x.p().put(out, ab == null ? v : sigm(ab[0] + ab[1] * logit(v)));
            }
            if (controlPred != null && p.nume().equals("cornere gazde peste 3.5")) {
                int n = (int) r.stream().filter(y -> y.kickoff().isBefore(controlKickoff)).count();
                double v = controlPred.get(baza);
                if (n >= PLATT_START) {
                    double[] c = fitPlatt(r, n, baza);
                    v = sigm(c[0] + c[1] * logit(v));
                }
                controlPred.put(out, v);
            }
        }
    }

    private static Metrici metrici(List<Rand> r, int de, int la, String cheie) {
        double brier = 0;
        double brierD = 0;
        double pred = 0;
        double act = 0;
        for (int i = de; i < la; i++) {
            Rand x = r.get(i);
            double y = x.real() ? 1 : 0;
            double p = x.p().get(cheie);
            brier += (p - y) * (p - y);
            brierD += (x.p().get("D") - y) * (x.p().get("D") - y);
            pred += p;
            act += y;
        }
        int n = la - de;
        return new Metrici(n, pred / n, act / n, brier / n, brierD / n);
    }

    private static double[][] bins(List<Rand> r, int de, int la, String cheie) {
        double[][] b = new double[10][3];
        for (int i = de; i < la; i++) {
            double p = r.get(i).p().get(cheie);
            double[] x = b[(int) Math.min(9, Math.max(0, Math.floor(p * 10)))];
            x[0] += p;
            x[1] += r.get(i).real() ? 1 : 0;
            x[2]++;
        }
        return b;
    }

    private static String binsText(double[][] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (b[i][2] > 0) {
                sb.append(String.format(Locale.ROOT, " | %d-%d%%: %d %.0f->%.0f", i * 10, i * 10 + 10, (int) b[i][2],
                        100 * b[i][0] / b[i][2], 100 * b[i][1] / b[i][2]));
            }
        }
        return sb.toString();
    }

    /** Fiecare interval cu >= 100 meciuri in ±4pp. */
    private static boolean binsOk(double[][] b) {
        for (double[] x : b) {
            if (x[2] >= 100 && Math.abs(100 * (x[0] - x[1]) / x[2]) > 4) {
                return false;
            }
        }
        return true;
    }

    private static String rand(String nume, Metrici m) {
        return String.format(Locale.ROOT, "%5d %6.1f%% %6.1f%% %+6.1f %7.4f %+7.1f%%", m.n(), 100 * m.pred(),
                100 * m.act(), m.bias(), m.brier(), m.skill());
    }

    private void scrieRaport(int testate) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "BACKTEST VARIANTE CORNERE/CARTONASE — %d meciuri de campionat parcurse%n%n", testate));
        sb.append("""
                METODA
                  Aceleasi meciuri/filtre ca BacktestNumaratoareTest (A calculabil, D cu >=20 meciuri, 4 seturi >=3).
                  Per piata+linie: randurile in ordine cronologica; primele 50% = TRAIN (alegere parametri), restul = TEST.
                  Alegerea pe GRUPA (suma Brier TRAIN pe toate liniile grupei).
                  Grid model M <forma> K<k> <fereastra> <distributie>:
                    forma MULT = media×shrink(atac/medie,K)×shrink(primite adversar/medie,K); ADD = (nE·atac + nA·primite + K·medie)/(nE+nA+K)
                    fereastra VEN_LS = ultimele 7 pe locatie, aceeasi liga+sezon; VEN_ALL = ultimele 7 pe locatie din ultimele 40
                      (toate competitiile, ca aplicatia); ALL_LS = ultimele 7 orice locatie, liga+sezon, rescalate cu mediile ligii pe locatie
                    distributie POIS; NB (echipa, r estimat); NBC = convolutia a doua NB de echipa; NBT = NB pe total cu r estimat pe total;
                      r = metoda momentelor pe reziduurile (y−λ) ale aceleiasi configuratii, din meciurile anterioare: liga (>=150 obs)
                      altfel global (>=150) altfel 50 (cornere) / 10 (cartonase).
                    reprize: λR1 = λtotal × cota R1 a ligii (ΣR1/(ΣR1+ΣR2), anterior), λR2 = λtotal × (1−cota).
                    cartonase: intrare = galbene+rosii (nu coloana cartonase), ref/noref = cu/fara factor arbitru (galbene+rosii),
                      r8 / r16 / rE (estimat pe total).
                  C* = C(k) cu k ales pe TRAIN din {10,20,30,50}; Pois* / NB* = cea mai buna configuratie Poisson / NB pe TRAIN;
                  Blend* = w·NB* + (1−w)·C*, w ales pe TRAIN din {0.25,0.5,0.75}; P(x) = Platt rulant (logit) pe randurile cu kickoff
                  strict anterior, pornit dupa 300 randuri, refacut la fiecare 25; A-rep = M MULT K3 VEN_ALL POIS (cornere) /
                  M MULT K3 VEN_ALL ref r8 (cartonase = A cu intrarea corectata).
                  BEST = varianta finala cu Brier TRAIN minim pe grupa. Criterii: skill TEST >= 0 vs D, |bias TEST| <= 1pp,
                  calibrare: fiecare interval de 10% cu >= 100 meciuri in ±4pp (pe ALL; TEST notat).
                COLOANE: n, prezis, real, bias(pp), brier, skill vs D

                """);
        Map<Grupa, Map<String, String>> alese = new EnumMap<>(Grupa.class);
        Map<Grupa, String> best = new EnumMap<>(Grupa.class);
        for (Grupa g : Grupa.values()) {
            if (pieteGrupa(g).isEmpty()) {
                continue;
            }
            Map<String, String> a = new LinkedHashMap<>();
            boolean cg = g == Grupa.CORNERE_GAZDE;
            Map<String, Double> extra = cg ? controlPred : null;
            String c = alege(g, chei(g, k -> k.matches("C\\d+")));
            a.put("C*", c);
            alias(g, "C*", c, extra);
            List<String> pois = chei(g, k -> k.startsWith("M ") && k.endsWith(" POIS"));
            if (!pois.isEmpty()) {
                String x = alege(g, pois);
                a.put("Pois*", x);
                alias(g, "Pois*", x, extra);
            }
            String nb = alege(g, chei(g, k -> k.startsWith("M ") && !k.endsWith(" POIS")));
            a.put("NB*", nb);
            alias(g, "NB*", nb, extra);
            if (pois.isEmpty()) {
                alias(g, "Pois*", nb, extra);
                a.put("Pois*", "(n/a, = NB*)");
            }
            for (double w : WB) {
                for (Piata p : pieteGrupa(g)) {
                    randuri.get(p.nume()).forEach(r -> r.p().put("Bl" + w, w * r.p().get("NB*") + (1 - w) * r.p().get("C*")));
                }
                if (extra != null) {
                    extra.put("Bl" + w, w * extra.get("NB*") + (1 - w) * extra.get("C*"));
                }
            }
            String bl = alege(g, chei(g, k -> k.startsWith("Bl")));
            a.put("Blend*", bl + " (w=" + bl.substring(2) + ")");
            alias(g, "Blend*", bl, extra);
            String rep = g == Grupa.CARTONASE ? "M MULT K3 VEN_ALL ref r8" : "M MULT K3 VEN_ALL POIS";
            a.put("A-rep", rep);
            alias(g, "A-rep", rep, extra);
            platt(g, "A", "P(A)");
            platt(g, "NB*", "P(NB*)");
            platt(g, "Blend*", "P(Blend*)");
            alese.put(g, a);
            best.put(g, alege(g, FINALE));
        }

        sb.append("ALEGERI PE TRAIN\n");
        alese.forEach((g, a) -> {
            sb.append(g).append(": ");
            a.forEach((k, v) -> sb.append(k).append(" = ").append(v).append("; "));
            sb.append("BEST = ").append(best.get(g)).append('\n');
        });
        sb.append('\n');

        sb.append("GRID MODEL (skill vs D pe grupa, suma Brier pe linii: TRAIN / TEST)\n");
        for (Grupa g : alese.keySet()) {
            sb.append("-- ").append(g).append('\n');
            List<String> dist = chei(g, k -> k.startsWith("M " + CFG.get(0).nume() + " ")).stream()
                    .map(k -> k.substring(("M " + CFG.get(0).nume() + " ").length())).toList();
            sb.append(String.format(Locale.ROOT, "  %-22s", "config"));
            dist.forEach(d -> sb.append(String.format(Locale.ROOT, " | %-15s", d)));
            sb.append('\n');
            for (Cfg c : CFG) {
                sb.append(String.format(Locale.ROOT, "  %-22s", c.nume()));
                for (String d : dist) {
                    double[] tr = skillGrupa(g, "M " + c.nume() + " " + d);
                    sb.append(String.format(Locale.ROOT, " | %+6.2f / %+6.2f", tr[0], tr[1]));
                }
                sb.append('\n');
            }
            for (String k : List.of("A", "B", "C10", "C20", "C30", "C50", "Bl0.25", "Bl0.5", "Bl0.75", "P(A)", "P(NB*)",
                    "P(Blend*)")) {
                double[] tr = skillGrupa(g, k);
                sb.append(String.format(Locale.ROOT, "  %-22s | %+6.2f / %+6.2f%n", k, tr[0], tr[1]));
            }
        }
        sb.append('\n');

        sb.append("REZULTATE PE LINIE (TEST | ALL)\n");
        sb.append(String.format(Locale.ROOT, "%-24s %-10s %5s %7s %7s %6s %7s %8s | %5s %7s %7s %6s %7s %8s | %s%n",
                "piata", "varianta", "n", "prezis", "real", "bias", "brier", "skill", "n", "prezis", "real", "bias",
                "brier", "skill", "PASS? (skillT>=0, |biasT|<=1, cal ALL / cal TEST)"));
        StringBuilder calib = new StringBuilder();
        StringBuilder sumar = new StringBuilder();
        for (Piata p : piete) {
            List<Rand> r = randuri.get(p.nume());
            if (r == null || !best.containsKey(p.grupa())) {
                continue;
            }
            int h = r.size() / 2;
            String bst = best.get(p.grupa());
            for (String v : FINALE) {
                Metrici te = metrici(r, h, r.size(), v);
                Metrici al = metrici(r, 0, r.size(), v);
                boolean calAll = binsOk(bins(r, 0, r.size(), v));
                boolean calTe = binsOk(bins(r, h, r.size(), v));
                boolean pass = te.skill() >= 0 && Math.abs(te.bias()) <= 1 && calAll;
                String verdict = String.format("%s (%s/%s/%s, calT %s)", pass ? "PASS" : "FAIL",
                        te.skill() >= 0 ? "ok" : "x", Math.abs(te.bias()) <= 1 ? "ok" : "x", calAll ? "ok" : "x",
                        calTe ? "ok" : "x");
                sb.append(String.format(Locale.ROOT, "%-24s %-10s %s | %s | %s%n", p.nume(),
                        v + (v.equals(bst) ? "<" : ""), rand(v, te), rand(v, al), verdict));
                if (v.equals(bst)) {
                    sumar.append(String.format(Locale.ROOT,
                            "%-24s BEST %-9s TEST skill %+6.1f%% bias %+5.1f | ALL skill %+6.1f%% bias %+5.1f | %s | A: TEST skill %+6.1f%% bias %+5.1f | D TEST brier %.4f%n",
                            p.nume(), v, te.skill(), te.bias(), al.skill(), al.bias(), verdict,
                            metrici(r, h, r.size(), "A").skill(), metrici(r, h, r.size(), "A").bias(), te.brierD()));
                }
            }
            sb.append('\n');
            calib.append(p.nume()).append('\n');
            for (String v : new String[]{"A", "D", "C*", "NB*", bst}) {
                calib.append(String.format(Locale.ROOT, "  %-10s ALL %s%n", v, binsText(bins(r, 0, r.size(), v))));
                calib.append(String.format(Locale.ROOT, "  %-10s TEST%s%n", v, binsText(bins(r, h, r.size(), v))));
            }
        }
        sb.append("SUMAR BEST PE LINIE\n").append(sumar).append('\n');
        sb.append("CALIBRARE (n, media prezisa -> frecventa reala)\n").append(calib).append('\n');

        sb.append("r ESTIMAT GLOBAL (la final) pentru configuratiile alese\n");
        for (Grupa g : alese.keySet()) {
            String nb = alese.get(g).get("NB*");
            for (Cfg c : CFG) {
                if (nb.startsWith("M " + c.nume() + " ")) {
                    sb.append(String.format(Locale.ROOT, "  %-16s %-34s", g, nb));
                    for (String t : List.of("team", "tot", "r1", "r2", "cart1", "cart0")) {
                        Rez x = rez.get(c.nume() + "|" + t + "|*");
                        sb.append(String.format(Locale.ROOT, " %s=%s", t, x == null ? "-" : String.format(Locale.ROOT, "%.1f(n%d)", x.r(), x.n)));
                    }
                    sb.append('\n');
                }
            }
        }
        sb.append('\n');

        sb.append("CONTROL\n").append(control);
        if (controlPred != null) {
            Map<String, String> a = alese.get(Grupa.CORNERE_GAZDE);
            for (String v : FINALE) {
                Double x = controlPred.get(v);
                sb.append(String.format(Locale.ROOT, "  %-10s = %s%s%n", v, x == null || x.isNaN() ? "-" : String.format(Locale.ROOT, "%.1f%%", 100 * x),
                        v.equals(best.get(Grupa.CORNERE_GAZDE)) ? "   <- BEST pe grupa" : ""));
            }
            if (a != null) {
                String nb = a.get("NB*");
                rControl.entrySet().stream().filter(e -> nb.startsWith("M " + e.getKey() + " "))
                        .forEach(e -> sb.append(String.format(Locale.ROOT, "  r echipa folosit (NB*) = %.1f%n", e.getValue())));
            }
        }

        Path out = Path.of(System.getenv().getOrDefault("GOLSTAT_BACKTEST_OUT", "build/backtest-variante-cornere.txt"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sb.toString());
    }

    private double[] skillGrupa(Grupa g, String cheie) {
        double[] s = new double[4];
        for (Piata p : pieteGrupa(g)) {
            List<Rand> r = randuri.get(p.nume());
            int h = r.size() / 2;
            for (int i = 0; i < r.size(); i++) {
                Rand x = r.get(i);
                double y = x.real() ? 1 : 0;
                double e = x.p().get(cheie) - y;
                double d = x.p().get("D") - y;
                int o = i < h ? 0 : 2;
                s[o] += e * e;
                s[o + 1] += d * d;
            }
        }
        return new double[]{100 * (1 - s[0] / s[1]), 100 * (1 - s[2] / s[3])};
    }

    // ---------------- incarcare (copiat din BacktestNumaratoareTest) ----------------

    private static Connection conexiune() throws Exception {
        String url = System.getenv().getOrDefault("GOLSTAT_BACKTEST_URL",
                "jdbc:mysql://localhost:3306/golstat_bzz?serverTimezone=UTC");
        return DriverManager.getConnection(url, "golstat", "golstat");
    }

    private List<Meci> incarca(Connection c, List<Long> controale) throws Exception {
        statistici = new HashMap<>();
        List<FixtureTeamHalfStats> rr = new ArrayList<>();
        numeLigi = new HashMap<>();
        numeEchipe = new HashMap<>();
        try (Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("select id, name from league")) {
                while (rs.next()) {
                    numeLigi.put(rs.getLong(1), rs.getString(2));
                }
            }
            try (ResultSet rs = st.executeQuery("select id, name from team")) {
                while (rs.next()) {
                    numeEchipe.put(rs.getLong(1), rs.getString(2));
                }
            }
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
        randuriReprize = rr.stream().collect(Collectors.groupingBy(FixtureTeamHalfStats::getFixtureId));

        String ids = controale.stream().map(String::valueOf).collect(Collectors.joining(","));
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
}
