package ro.golstat.api.backtest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ro.golstat.api.backtest.BacktestNumaratoareTest.Meci;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchSampleMapper;
import ro.golstat.stats.form.MatchWindow;
import ro.golstat.stats.goals.ForteAdversari;
import ro.golstat.stats.goals.HalfMarkets;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.math.ScoreGrid;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Candidati de corectie pentru pietele de goluri, pe exact meciurile eligibile din {@link BacktestNumaratoareTest}.
 * Primele 50% meciuri evaluate (cronologic) = TRAIN pentru alegerea parametrilor, restul = TEST.
 * Ruleaza doar cu {@code GOLSTAT_BACKTEST=1}; raportul in {@code GOLSTAT_BACKTEST_OUT}.
 */
@EnabledIfEnvironmentVariable(named = "GOLSTAT_BACKTEST", matches = "1")
class BacktestVarianteGoluriTest {

    private static final int FEREASTRA = 7;
    private static final int MIN_SET = 3;
    private static final int MIN_LIGA = 20;
    private static final int ISTORIC = 40;
    private static final int K_C = 30;
    private static final int K_FORTE = 20;
    private static final int K_NIVEL = 30;
    private static final int K_S1 = 50;
    private static final int START_CAL = 300;
    private static final int START_RHO = 200;
    private static final int PAS = 50;
    private static final double CAP_MIN = 0.7;
    private static final double CAP_MAX = 1.4;
    private static final int[] KS = {5, 10, 20, 40, 60, 80};
    private static final double[] LINII = {0.5, 1.5, 2.5, 3.5, 4.5};
    private static final String[] PIETE = {"goluri peste 0.5", "goluri peste 1.5", "goluri peste 2.5",
            "goluri peste 3.5", "goluri peste 4.5", "GG", "egal 1X2 (diag)", "R1 peste 0.5", "R1 peste 1.5",
            "R2 peste 0.5", "R2 peste 1.5"};
    private static final int NM = PIETE.length;
    private static final int[] SELECTIE = {0, 1, 2, 3, 4, 5};
    private static final int[] MECI = {0, 1, 2, 3, 4, 5, 6};
    private static final int[] REPRIZE = {7, 8, 9, 10};
    private static final Set<String> TERMINAL = Set.of("FT", "AET", "PEN");

    /** win[familie] = {marcateG, primiteG, nG, marcateO, primiteO, nO}; familii: 0 P brut, 1 P forte liga, 2 liga+sezon. */
    record Rec(long id, OffsetDateTime ko, String liga, int gH, int gA, Integer htH, Integer htA, boolean rep,
               double[] a, double[] aHt, double[] d, double[] c, double[][] win, double muH, double muA, double s1) {
    }

    private final Map<Long, List<Meci>> istoricEchipa = new HashMap<>();
    private final Map<String, List<Meci>> istoricLiga = new HashMap<>();
    private final Map<String, double[]> agregatEchipa = new HashMap<>();
    private final Map<String, double[]> agregatLiga = new HashMap<>();
    private final double[] goluriGlobal = new double[2];
    private final double[] pauzaGlobal = new double[2];
    private final List<Rec> recs = new ArrayList<>();
    private int fallbackAHt;

    private int n;
    private boolean[] train;
    private int[][] grupuri;
    private final Map<String, double[][]> v = new LinkedHashMap<>();
    private final StringBuilder parametri = new StringBuilder();

    @Test
    void backtest() throws Exception {
        List<Meci> meciuri;
        try (Connection c = conexiune()) {
            meciuri = incarca(c);
        }
        int testate = 0;
        int i = 0;
        while (i < meciuri.size()) {
            int j = i;
            while (j < meciuri.size() && meciuri.get(j).kickoff().isEqual(meciuri.get(i).kickoff())) {
                j++;
            }
            List<Meci> grup = meciuri.subList(i, j);
            for (Meci m : grup) {
                if (m.terminat() && "League".equals(m.tipLiga()) && !m.calificare() && m.f().getSeasonYear() != null) {
                    testate++;
                    evalueaza(m);
                }
            }
            grup.stream().filter(Meci::terminat).forEach(this::adauga);
            i = j;
        }
        analiza();
        scrieRaport(meciuri.size(), testate);
    }

    // ---------------- pas 1: simulare cronologica ----------------

    static Boolean rez(int mk, int gS, int gO, Integer hS, Integer hO) {
        if (mk < 5) {
            return gS + gO > LINII[mk];
        }
        if (mk == 5) {
            return gS > 0 && gO > 0;
        }
        if (mk == 6) {
            return gS == gO;
        }
        if (hS == null || hO == null) {
            return null;
        }
        int r = mk <= 8 ? hS + hO : (gS - hS) + (gO - hO);
        return r > (mk % 2 == 1 ? 0.5 : 1.5);
    }

    static Boolean rez(int mk, Meci x) {
        return rez(mk, x.gG(), x.gO(), x.htG(), x.htO());
    }

    private static boolean areHt(Meci x) {
        return x.htG() != null && x.htO() != null;
    }

    private List<List<Meci>> seturi(Meci m, Predicate<Meci> areDate) {
        long g = m.gazde();
        long o = m.oaspeti();
        long lid = m.f().getLeagueId();
        int sez = m.f().getSeasonYear();
        List<Meci> istG = istoricEchipa.getOrDefault(g, List.of());
        List<Meci> istO = istoricEchipa.getOrDefault(o, List.of());
        return List.of(
                BacktestNumaratoareTest.esantion(istG, g, lid, sez, m.kickoff(), true, areDate),
                BacktestNumaratoareTest.esantion(istG, g, lid, sez, m.kickoff(), null, areDate),
                BacktestNumaratoareTest.esantion(istO, o, lid, sez, m.kickoff(), false, areDate),
                BacktestNumaratoareTest.esantion(istO, o, lid, sez, m.kickoff(), null, areDate));
    }

    private static double c30(List<List<Meci>> s, int mk, double rata) {
        int nn = 0;
        int h = 0;
        for (List<Meci> set : s) {
            for (Meci x : set) {
                nn++;
                h += Boolean.TRUE.equals(rez(mk, x)) ? 1 : 0;
            }
        }
        return (h + K_C * rata) / (nn + K_C);
    }

    private void evalueaza(Meci m) {
        List<Meci> liga = istoricLiga.getOrDefault(cheie(m), List.of());
        int[] dn = new int[NM];
        int[] dh = new int[NM];
        for (Meci x : liga) {
            if (x.calificare()) {
                continue;
            }
            for (int mk = 0; mk < NM; mk++) {
                Boolean r = rez(mk, x);
                if (r != null) {
                    dn[mk]++;
                    dh[mk] += r ? 1 : 0;
                }
            }
        }
        if (dn[0] < MIN_LIGA) {
            return;
        }
        List<List<Meci>> s = seturi(m, x -> true);
        if (s.stream().anyMatch(l -> l.size() < MIN_SET)) {
            return;
        }
        long g = m.gazde();
        long o = m.oaspeti();
        List<Meci> ultG = ultimele(g);
        List<Meci> ultO = ultimele(o);
        List<Meci> winG = ultG.stream().filter(x -> x.gazde() == g).limit(FEREASTRA).toList();
        List<Meci> winO = ultO.stream().filter(x -> x.oaspeti() == o).limit(FEREASTRA).toList();
        if (winG.isEmpty() && winO.isEmpty()) {
            return;
        }
        List<MatchSample> mostreG = ultG.stream().map(x -> MatchSampleMapper.toSample(x.f(), g, null)).toList();
        List<MatchSample> mostreO = ultO.stream().map(x -> MatchSampleMapper.toSample(x.f(), o, null)).toList();
        LeagueAverages medii = mediiGoluri(liga);
        Set<Long> adversari = new HashSet<>();
        mostreG.forEach(x -> adversari.add(x.opponentId()));
        mostreO.forEach(x -> adversari.add(x.opponentId()));
        MatchPrediction pa = MatchGoalModel.predict(PredictionService.buildContext(mostreG, mostreO, medii,
                forte(adversari), false));

        double[] a = nan();
        double[] aHt = nan();
        double[] d = nan();
        double[] c = nan();
        for (int i = 0; i < LINII.length; i++) {
            a[i] = pa.linie(LINII[i]).overRate();
        }
        a[5] = pa.btts();
        a[6] = pa.sansaEgal();
        for (int mk = 0; mk < 7; mk++) {
            d[mk] = (double) dh[mk] / dn[mk];
            c[mk] = c30(s, mk, d[mk]);
        }
        boolean rep = areHt(m) && dn[7] >= MIN_LIGA;
        List<List<Meci>> s2 = rep ? seturi(m, BacktestVarianteGoluriTest::areHt) : List.of();
        rep = rep && s2.stream().allMatch(l -> l.size() >= MIN_SET);
        if (rep) {
            HalfMarkets.HalfMarketStats h = HalfMarkets.din(pa);
            a[7] = h.goalInFirstHalfRate();
            a[8] = h.over15FirstHalfRate();
            a[9] = h.goalInSecondHalfRate();
            a[10] = h.over15SecondHalfRate();
            // modelul pe reprize nu mai citeste ferestrele, deci A-HT coincide cu A
            System.arraycopy(a, 7, aHt, 7, 4);
            for (int mk = 7; mk < NM; mk++) {
                d[mk] = (double) dh[mk] / dn[mk];
                c[mk] = c30(s2, mk, d[mk]);
            }
        }

        double ht = 0;
        double ft = 0;
        int nh = 0;
        for (Meci x : liga) {
            if (areHt(x)) {
                ht += x.htG() + x.htO();
                ft += x.gG() + x.gO();
                nh++;
            }
        }
        double s1G = pauzaGlobal[1] > 0 ? pauzaGlobal[0] / pauzaGlobal[1] : 0.45;
        double s1 = (nh * (ft > 0 ? ht / ft : s1G) + K_S1 * s1G) / (nh + K_S1);

        double[][] win = {
                concat(stat(winG, g, false), stat(winO, o, false)),
                concat(stat(winG, g, true), stat(winO, o, true)),
                concat(stat(s.get(0), g, false), stat(s.get(2), o, false))};
        recs.add(new Rec(m.id(), m.kickoff(), cheie(m), m.gG(), m.gO(), m.htG(), m.htO(), rep, a, aHt, d, c, win,
                medii.mediaLigaGazde(), medii.mediaLigaOaspeti(), s1));
    }

    private double[] stat(List<Meci> w, long echipa, boolean forte) {
        double marcate = 0;
        double primite = 0;
        for (Meci x : w) {
            boolean acasa = x.gazde() == echipa;
            long adv = acasa ? x.oaspeti() : x.gazde();
            double gm = acasa ? x.gG() : x.gO();
            double gp = acasa ? x.gO() : x.gG();
            if (forte) {
                gm *= factorLiga(x, adv, !acasa, true);
                gp *= factorLiga(x, adv, !acasa, false);
            }
            marcate += gm;
            primite += gp;
        }
        return w.isEmpty() ? new double[]{0, 0, 0} : new double[]{marcate / w.size(), primite / w.size(), w.size()};
    }

    /** Forta adversarului pe locatia lui, in liga+sezonul meciului din fereastra, normata la media ligii. */
    private double factorLiga(Meci x, long adv, boolean advAcasa, boolean marcate) {
        if (x.f().getLeagueId() == null || x.f().getSeasonYear() == null) {
            return 1.0;
        }
        String k = cheie(x);
        double[] lg = agregatLiga.get(k);
        if (lg == null || lg[0] < MIN_LIGA) {
            return 1.0;
        }
        double muAcasa = lg[1] / lg[0];
        double muDepl = lg[2] / lg[0];
        double[] t = agregatEchipa.getOrDefault(k + ":" + adv + ":" + (advAcasa ? "H" : "A"), new double[3]);
        double mu;
        double suma;
        if (marcate) {
            mu = advAcasa ? muDepl : muAcasa;
            suma = t[2];
        } else {
            mu = advAcasa ? muAcasa : muDepl;
            suma = t[1];
        }
        double tras = (suma + K_FORTE * mu) / (t[0] + K_FORTE);
        if (tras <= 0) {
            return 1.0;
        }
        return Math.max(CAP_MIN, Math.min(CAP_MAX, mu / tras));
    }

    private List<Meci> ultimele(long echipa) {
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        List<Meci> out = new ArrayList<>();
        for (int i = ist.size() - 1; i >= 0 && out.size() < ISTORIC; i--) {
            out.add(ist.get(i));
        }
        return out;
    }

    /** LeagueAverageService.averages: medii + ponderea R1 (doar meciuri cu pauza cunoscuta). */
    static LeagueAverages mediiGoluri(List<Meci> liga) {
        if (liga.isEmpty()) {
            return new LeagueAverages(1.45, 1.15);
        }
        List<Meci> cuPauza = liga.stream().filter(BacktestVarianteGoluriTest::areHt).toList();
        double s1 = HalfMarkets.pondereRepriza1(cuPauza.stream().mapToInt(x -> x.htG() + x.htO()).sum(),
                cuPauza.stream().mapToInt(x -> x.gG() + x.gO()).sum(), cuPauza.size());
        return new LeagueAverages(liga.stream().mapToInt(Meci::gG).average().orElseThrow(),
                liga.stream().mapToInt(Meci::gO).average().orElseThrow(), s1);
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
            String k = cheie(m);
            istoricLiga.computeIfAbsent(k, x -> new ArrayList<>()).add(m);
            double[] lg = agregatLiga.computeIfAbsent(k, x -> new double[3]);
            lg[0]++;
            lg[1] += m.gG();
            lg[2] += m.gO();
            double[] h = agregatEchipa.computeIfAbsent(k + ":" + m.gazde() + ":H", x -> new double[3]);
            h[0]++;
            h[1] += m.gG();
            h[2] += m.gO();
            double[] a = agregatEchipa.computeIfAbsent(k + ":" + m.oaspeti() + ":A", x -> new double[3]);
            a[0]++;
            a[1] += m.gO();
            a[2] += m.gG();
        }
        goluriGlobal[0] += m.gG() + m.gO();
        goluriGlobal[1]++;
        if (areHt(m)) {
            pauzaGlobal[0] += m.htG() + m.htO();
            pauzaGlobal[1] += m.gG() + m.gO();
        }
    }

    private static String cheie(Meci m) {
        return m.f().getLeagueId() + ":" + m.f().getSeasonYear();
    }

    private static double[] nan() {
        double[] x = new double[NM];
        Arrays.fill(x, Double.NaN);
        return x;
    }

    private static double[] concat(double[] a, double[] b) {
        double[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    // ---------------- pas 2: variante ----------------

    private double y(int i, int mk) {
        Rec r = recs.get(i);
        Boolean b = rez(mk, r.gH(), r.gA(), r.htH(), r.htA());
        return b == null ? Double.NaN : (b ? 1 : 0);
    }

    private void analiza() {
        n = recs.size();
        train = new boolean[n];
        for (int i = 0; i < n / 2; i++) {
            train[i] = true;
        }
        List<int[]> g = new ArrayList<>();
        int i = 0;
        while (i < n) {
            int j = i;
            while (j < n && recs.get(j).ko().isEqual(recs.get(i).ko())) {
                j++;
            }
            g.add(new int[]{i, j});
            i = j;
        }
        grupuri = g.toArray(new int[0][]);
        parametri.append(String.format("TRAIN = primele %d meciuri evaluate (pana la %s), TEST = %d (de la %s)%n",
                n / 2, recs.get(n / 2 - 1).ko(), n - n / 2, recs.get(n / 2).ko()));

        v.put("A aplicatie", matrice(r -> r.a()));
        v.put("D rata ligii", matrice(r -> r.d()));
        v.put("C k=30", matrice(r -> r.c()));

        double[] rhoProd = constant(MatchGoalModel.RHO);
        String[] fam = {"P", "PF", "L"};
        String[] descriere = {"ferestre aplicatie (toate comp.) fara forte", "ferestre aplicatie + forte liga K=20 cap",
                "ferestre liga+sezon fara forte"};
        Map<String, double[][]> baze = new LinkedHashMap<>();
        Map<String, double[][]> lambdaBaze = new LinkedHashMap<>();
        for (int f = 0; f < 3; f++) {
            double[][] l0 = lambda(f, 0);
            double[][] p0 = piete(l0, rhoProd);
            String nume0 = fam[f] + "0 brut";
            v.put(nume0, p0);
            baze.put(nume0, p0);
            lambdaBaze.put(nume0, l0);
            parametri.append(String.format("%-6s = %s, fara shrink; TRAIN score %.5f%n", nume0, descriere[f], scorTrain(p0)));
            int bestK = -1;
            double best = Double.MAX_VALUE;
            double[][] bestP = null;
            double[][] bestL = null;
            StringBuilder sk = new StringBuilder();
            for (int k : KS) {
                double[][] l = lambda(f, k);
                double[][] p = piete(l, rhoProd);
                double sc = scorTrain(p);
                sk.append(String.format(" k=%d:%.5f", k, sc));
                if (sc < best) {
                    best = sc;
                    bestK = k;
                    bestP = p;
                    bestL = l;
                }
            }
            String nume = "S" + fam[f] + " k=" + bestK;
            v.put(nume, bestP);
            baze.put(nume, bestP);
            lambdaBaze.put(nume, bestL);
            parametri.append(String.format("%-6s shrink spre media ligii pe locatie, TRAIN score:%s -> k=%d%n",
                    "S" + fam[f], sk, bestK));
        }
        String baza = null;
        double best = Double.MAX_VALUE;
        for (Map.Entry<String, double[][]> e : baze.entrySet()) {
            double sc = scorTrain(e.getValue());
            if (sc < best) {
                best = sc;
                baza = e.getKey();
            }
        }
        double[][] lb = lambdaBaze.get(baza);
        parametri.append("BASE = ").append(baza).append(" (cel mai mic Brier TRAIN insumat pe o0.5..o4.5+GG)\n");

        String[] rhoNume = {"rho=" + MatchGoalModel.RHO + " (productie)", "rho=0", "rho=fit"};
        String[] nivNume = {"nivel x1", "nivel x1.03", "nivel liga"};
        double[][][] lamNiv = {lb, scalat(lb, 1.03), nivelLiga(lb)};
        double[][][][] pComb = new double[3][3][][];
        double[][][] rhoComb = new double[3][3][];
        double bestComb = Double.MAX_VALUE;
        int bi = 0;
        int bj = 0;
        StringBuilder sc = new StringBuilder();
        for (int ni = 0; ni < 3; ni++) {
            for (int ri = 0; ri < 3; ri++) {
                double[] rho = ri == 0 ? rhoProd : ri == 1 ? constant(0) : rhoRulant(lamNiv[ni]);
                rhoComb[ni][ri] = rho;
                pComb[ni][ri] = piete(lamNiv[ni], rho);
                double s = scorTrain(pComb[ni][ri]);
                sc.append(String.format("  %s + %s: %.5f%n", nivNume[ni], rhoNume[ri], s));
                if (s < bestComb) {
                    bestComb = s;
                    bi = ni;
                    bj = ri;
                }
            }
        }
        v.put("BASE rho=0", pComb[0][1]);
        v.put("BASE rho=fit", pComb[0][2]);
        v.put("BASE x1.03", pComb[1][0]);
        v.put("BASE nivel liga", pComb[2][0]);
        double[][] comb = pComb[bi][bj];
        double[][] lamComb = lamNiv[bi];
        v.put("COMB", comb);
        double[] rf = rhoComb[0][2];
        parametri.append("Combinatii BASE (TRAIN score):\n").append(sc);
        parametri.append(String.format("COMB = BASE + %s + %s%n", nivNume[bi], rhoNume[bj]));
        parametri.append(String.format("rho fit (BASE nivel x1) la jumatate: %.3f, la final: %.3f%n", rf[n / 2], rf[n - 1]));
        if (bj == 2) {
            double[] rc = rhoComb[bi][bj];
            parametri.append(String.format("rho fit COMB la jumatate: %.3f, la final: %.3f%n", rc[n / 2], rc[n - 1]));
        }

        v.put("COMB+Platt", calibrat(comb, MECI, false));
        v.put("COMB+Iso", calibrat(comb, MECI, true));
        v.put("COMB+C30 blend", blend(comb, v.get("C k=30"), MECI, "COMB+C30"));
        v.put("COMB+D blend", blend(comb, v.get("D rata ligii"), MECI, "COMB+D"));

        v.put("A-HT (fara HT lipsa)", matrice(r -> r.aHt()));
        double[][] hs = reprize(lamComb);
        v.put("HS split s1", hs);
        v.put("HS+Platt", calibrat(hs, REPRIZE, false));
        v.put("HS+Iso", calibrat(hs, REPRIZE, true));
        coeficientiPlatt("COMB", comb, MECI);
        coeficientiPlatt("HS split s1", hs, REPRIZE);
        v.put("HS+D blend", blend(hs, v.get("D rata ligii"), REPRIZE, "HS+D"));
        v.put("HS+C30 blend", blend(hs, v.get("C k=30"), REPRIZE, "HS+C30"));
        double s1min = Double.MAX_VALUE;
        double s1max = 0;
        for (Rec r : recs) {
            if (r.rep()) {
                s1min = Math.min(s1min, r.s1());
                s1max = Math.max(s1max, r.s1());
            }
        }
        parametri.append(String.format("s1 (pondere goluri R1, liga tras spre global K=%d): min %.3f max %.3f; A-HT fallback la A: %d meciuri%n",
                K_S1, s1min, s1max, fallbackAHt));
    }

    private double[][] matrice(java.util.function.Function<Rec, double[]> f) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = f.apply(recs.get(i)).clone();
            if (!recs.get(i).rep()) {
                for (int mk = 7; mk < NM; mk++) {
                    out[i][mk] = Double.NaN;
                }
            }
        }
        return out;
    }

    private double[] constant(double x) {
        double[] r = new double[n];
        Arrays.fill(r, x);
        return r;
    }

    private static double shr(double x, double nn, int k, double mu) {
        return nn == 0 ? mu : (nn * x + k * mu) / (nn + k);
    }

    private double[][] lambda(int fam, int k) {
        double[][] out = new double[n][2];
        for (int i = 0; i < n; i++) {
            Rec r = recs.get(i);
            double[] w = r.win()[fam];
            double aH = shr(w[0], w[2], k, r.muH());
            double dH = shr(w[1], w[2], k, r.muA());
            double aA = shr(w[3], w[5], k, r.muA());
            double dA = shr(w[4], w[5], k, r.muH());
            out[i][0] = Math.max((aH + dA) / 2, 0.05);
            out[i][1] = Math.max((aA + dH) / 2, 0.05);
        }
        return out;
    }

    private double[][] scalat(double[][] l, double f) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = new double[]{l[i][0] * f, l[i][1] * f};
        }
        return out;
    }

    private double[][] piete(double[][] l, double[] rho) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = nan();
            ScoreGrid grid = ScoreGrid.dixonColes(l[i][0], l[i][1], rho[i], MatchGoalModel.MAX_GOALS);
            for (int k = 0; k < LINII.length; k++) {
                out[i][k] = grid.probabilityOverTotal(LINII[k]);
            }
            out[i][5] = grid.btts();
            out[i][6] = grid.draw();
        }
        return out;
    }

    private double[][] reprize(double[][] l) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = nan();
            Rec r = recs.get(i);
            if (!r.rep()) {
                continue;
            }
            double tot = l[i][0] + l[i][1];
            double x1 = r.s1() * tot;
            double x2 = (1 - r.s1()) * tot;
            out[i][7] = 1 - Math.exp(-x1);
            out[i][8] = 1 - Math.exp(-x1) * (1 + x1);
            out[i][9] = 1 - Math.exp(-x2);
            out[i][10] = 1 - Math.exp(-x2) * (1 + x2);
        }
        return out;
    }

    /** Multiplicator per liga (gazde / oaspeti separat) = goluri reale / λ pe meciurile evaluate anterior, tras spre global. */
    private double[][] nivelLiga(double[][] l) {
        double[][] out = new double[n][];
        Map<String, double[]> s = new HashMap<>();
        double[] gl = new double[5];
        for (int[] gr : grupuri) {
            for (int i = gr[0]; i < gr[1]; i++) {
                double rgH = gl[1] > 0 ? gl[0] / gl[1] : 1;
                double rgA = gl[3] > 0 ? gl[2] / gl[3] : 1;
                double[] t = s.getOrDefault(recs.get(i).liga(), new double[5]);
                double rH = t[4] > 0 ? (t[4] * t[0] / t[1] + K_NIVEL * rgH) / (t[4] + K_NIVEL) : rgH;
                double rA = t[4] > 0 ? (t[4] * t[2] / t[3] + K_NIVEL * rgA) / (t[4] + K_NIVEL) : rgA;
                out[i] = new double[]{l[i][0] * rH, l[i][1] * rA};
            }
            for (int i = gr[0]; i < gr[1]; i++) {
                Rec r = recs.get(i);
                double[] t = s.computeIfAbsent(r.liga(), k -> new double[5]);
                for (double[] x : new double[][]{t, gl}) {
                    x[0] += r.gH();
                    x[1] += l[i][0];
                    x[2] += r.gA();
                    x[3] += l[i][1];
                    x[4]++;
                }
            }
        }
        return out;
    }

    private double[] rhoRulant(double[][] l) {
        double[] out = new double[n];
        double cur = MatchGoalModel.RHO;
        int fit = 0;
        for (int[] gr : grupuri) {
            if (gr[0] >= START_RHO && gr[0] - fit >= PAS) {
                cur = fitRho(l, gr[0]);
                fit = gr[0];
            }
            for (int i = gr[0]; i < gr[1]; i++) {
                out[i] = cur;
            }
        }
        return out;
    }

    private double fitRho(double[][] l, int pana) {
        double best = MatchGoalModel.RHO;
        double bestLl = Double.NEGATIVE_INFINITY;
        for (int s = -40; s <= 40; s++) {
            double rho = s * 0.005;
            double ll = 0;
            for (int i = 0; i < pana && ll > Double.NEGATIVE_INFINITY; i++) {
                Rec r = recs.get(i);
                double t = tau(r.gH(), r.gA(), l[i][0], l[i][1], clampRho(l[i][0], l[i][1], rho));
                ll += t > 0 ? Math.log(t) : Double.NEGATIVE_INFINITY;
            }
            if (ll > bestLl) {
                bestLl = ll;
                best = rho;
            }
        }
        return best;
    }

    /** Copie a corectiei din ScoreGrid (private acolo); conteaza doar raportul τ pentru verosimilitate. */
    private static double tau(int x, int y, double lf, double la, double rho) {
        if (x == 0 && y == 0) {
            return 1 - lf * la * rho;
        }
        if (x == 0 && y == 1) {
            return 1 + lf * rho;
        }
        if (x == 1 && y == 0) {
            return 1 + la * rho;
        }
        if (x == 1 && y == 1) {
            return 1 - rho;
        }
        return 1.0;
    }

    private static double clampRho(double lf, double la, double rho) {
        double lower = Math.max(-1.0 / lf, -1.0 / la);
        double upper = Math.min(1.0 / (lf * la), 1.0);
        return Math.max(lower, Math.min(upper, rho));
    }

    /** Platt / izotonic pe meciurile evaluate strict inainte; incepe dupa {@value #START_CAL}, reantrenat la {@value #PAS}. */
    private double[][] calibrat(double[][] p, int[] piete, boolean iso) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = nan();
        }
        for (int mk : piete) {
            List<double[]> trecut = new ArrayList<>();
            double[] platt = null;
            double[][] izo = null;
            int fit = 0;
            for (int[] gr : grupuri) {
                if (trecut.size() >= START_CAL && ((platt == null && izo == null) || trecut.size() - fit >= PAS)) {
                    if (iso) {
                        izo = izotonic(trecut);
                    } else {
                        platt = platt(trecut);
                    }
                    fit = trecut.size();
                }
                for (int i = gr[0]; i < gr[1]; i++) {
                    double x = p[i][mk];
                    if (Double.isNaN(x)) {
                        continue;
                    }
                    out[i][mk] = platt != null ? sigmoid(platt[0] * logit(x) + platt[1]) : izo != null ? aplica(izo, x) : x;
                }
                for (int i = gr[0]; i < gr[1]; i++) {
                    if (!Double.isNaN(p[i][mk])) {
                        trecut.add(new double[]{p[i][mk], y(i, mk)});
                    }
                }
            }
        }
        return out;
    }

    /** Coeficientii Platt pe TOATE meciurile evaluate; constantele din {@code CalibrareGoluri} se refac de aici. */
    private void coeficientiPlatt(String eticheta, double[][] p, int[] piete) {
        parametri.append("Platt pe toate meciurile (").append(eticheta).append(", p' = sigmoid(a*logit(p)+b)):\n");
        for (int mk : piete) {
            List<double[]> xy = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                double yy = y(i, mk);
                if (!Double.isNaN(p[i][mk]) && !Double.isNaN(yy)) {
                    xy.add(new double[]{p[i][mk], yy});
                }
            }
            double[] ab = platt(xy);
            parametri.append(String.format(java.util.Locale.ROOT, "  %-18s n=%d a=%.4f b=%.4f%n",
                    PIETE[mk], xy.size(), ab[0], ab[1]));
        }
    }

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
            double ga = 0;
            double gb = 0;
            double haa = 1e-6;
            double hab = 0;
            double hbb = 1e-6;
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

    private static double[][] izotonic(List<double[]> xy) {
        List<double[]> s = new ArrayList<>(xy);
        s.sort(Comparator.comparingDouble(e -> e[0]));
        double[] sp = new double[s.size()];
        double[] sy = new double[s.size()];
        double[] w = new double[s.size()];
        int k = 0;
        for (double[] e : s) {
            sp[k] = e[0];
            sy[k] = e[1];
            w[k] = 1;
            k++;
            while (k > 1 && sy[k - 2] / w[k - 2] >= sy[k - 1] / w[k - 1]) {
                sp[k - 2] += sp[k - 1];
                sy[k - 2] += sy[k - 1];
                w[k - 2] += w[k - 1];
                k--;
            }
        }
        double[][] f = new double[2][k];
        for (int i = 0; i < k; i++) {
            f[0][i] = sp[i] / w[i];
            f[1][i] = sy[i] / w[i];
        }
        return f;
    }

    private static double aplica(double[][] f, double p) {
        int k = f[0].length;
        if (p <= f[0][0]) {
            return f[1][0];
        }
        if (p >= f[0][k - 1]) {
            return f[1][k - 1];
        }
        int i = 1;
        while (f[0][i] < p) {
            i++;
        }
        double t = (p - f[0][i - 1]) / (f[0][i] - f[0][i - 1]);
        return f[1][i - 1] + t * (f[1][i] - f[1][i - 1]);
    }

    private double[][] blend(double[][] m, double[][] o, int[] piete, String eticheta) {
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            out[i] = nan();
        }
        StringBuilder sb = new StringBuilder(eticheta).append(" w (TRAIN):");
        for (int mk : piete) {
            double bestW = 1;
            double best = Double.MAX_VALUE;
            for (int s = 0; s <= 20; s++) {
                double w = s * 0.05;
                double b = 0;
                for (int i = 0; i < n; i++) {
                    if (train[i] && !Double.isNaN(m[i][mk])) {
                        double p = w * m[i][mk] + (1 - w) * o[i][mk];
                        double yy = y(i, mk);
                        b += (p - yy) * (p - yy);
                    }
                }
                if (b < best) {
                    best = b;
                    bestW = w;
                }
            }
            for (int i = 0; i < n; i++) {
                if (!Double.isNaN(m[i][mk])) {
                    out[i][mk] = bestW * m[i][mk] + (1 - bestW) * o[i][mk];
                }
            }
            sb.append(String.format(" %s=%.2f", PIETE[mk], bestW));
        }
        parametri.append(sb).append('\n');
        return out;
    }

    private double scorTrain(double[][] p) {
        double s = 0;
        for (int mk : SELECTIE) {
            Acc a = acc(p, mk, 1);
            s += a.brier / a.n;
        }
        return s;
    }

    // ---------------- metrici ----------------

    static final class Acc {
        double brier;
        double pred;
        double actual;
        int n;
        final double[][] bin = new double[10][3];

        void add(double p, double y) {
            brier += (p - y) * (p - y);
            pred += p;
            actual += y;
            n++;
            double[] b = bin[(int) Math.min(9, Math.max(0, Math.floor(p * 10)))];
            b[0] += p;
            b[1] += y;
            b[2]++;
        }

        double brierMediu() {
            return brier / n;
        }

        double bias() {
            return 100 * (pred - actual) / n;
        }

        /** Toate intervalele cu >= 100 meciuri in ±4pp. */
        boolean binOk() {
            for (double[] b : bin) {
                if (b[2] >= 100 && Math.abs(b[0] - b[1]) / b[2] > 0.04) {
                    return false;
                }
            }
            return true;
        }

        String binuri() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                if (bin[i][2] > 0) {
                    sb.append(String.format(" | %d-%d%%: %d %.1f->%.1f%s", i * 10, i * 10 + 10, (int) bin[i][2],
                            100 * bin[i][0] / bin[i][2], 100 * bin[i][1] / bin[i][2],
                            bin[i][2] >= 100 && Math.abs(bin[i][0] - bin[i][1]) / bin[i][2] > 0.04 ? "!" : ""));
                }
            }
            return sb.toString();
        }
    }

    /** set: 0 ALL, 1 TRAIN, 2 TEST. */
    private Acc acc(double[][] p, int mk, int set) {
        Acc a = new Acc();
        for (int i = 0; i < n; i++) {
            if (set == 1 && !train[i] || set == 2 && train[i]) {
                continue;
            }
            double x = p[i][mk];
            double yy = y(i, mk);
            if (Double.isNaN(x) || Double.isNaN(yy)) {
                continue;
            }
            a.add(x, yy);
        }
        return a;
    }

    private double skill(String var, int mk, int set) {
        Acc a = acc(v.get(var), mk, set);
        Acc d = acc(v.get("D rata ligii"), mk, set);
        return 100 * (1 - a.brierMediu() / d.brierMediu());
    }

    private boolean are(String var, int mk) {
        for (double[] r : v.get(var)) {
            if (!Double.isNaN(r[mk])) {
                return true;
            }
        }
        return false;
    }

    private String verdict(String var, int mk) {
        Acc t = acc(v.get(var), mk, 2);
        Acc all = acc(v.get(var), mk, 0);
        double sk = skill(var, mk, 2);
        boolean ok1 = sk >= 0;
        boolean ok2 = Math.abs(t.bias()) <= 1.0;
        boolean ok3 = all.binOk();
        return String.format("skill%s bias%s binALL%s binTEST%s => %s", ok1 ? "+" : "-", ok2 ? "+" : "-",
                ok3 ? "+" : "-", t.binOk() ? "+" : "-", ok1 && ok2 && ok3 ? "PASS" : "FAIL");
    }

    private String rand(String var, int mk, int set) {
        Acc a = acc(v.get(var), mk, set);
        return String.format("  %-5s %-22s %5d %6.1f%% %6.1f%% %+6.2f %7.4f %+7.2f%%", set == 0 ? "ALL" : set == 1 ? "TRAIN" : "TEST",
                var, a.n, 100 * a.pred / a.n, 100 * a.actual / a.n, a.bias(), a.brierMediu(), skill(var, mk, set));
    }

    // ---------------- raport ----------------

    private void scrieRaport(int incarcate, int testate) throws Exception {
        StringBuilder sb = new StringBuilder();
        long rep = recs.stream().filter(Rec::rep).count();
        sb.append(String.format("BACKTEST VARIANTE GOLURI — %d meciuri incarcate, %d de campionat testate, %d eligibile goluri"
                + " (eligibilitate ca BacktestNumaratoareTest), %d eligibile reprize%n%n", incarcate, testate, n, rep));
        sb.append("""
                VARIANTE
                  A aplicatie: MatchGoalModel productie (shrink K_LIGA, Platt static din CalibrareGoluri — potrivit pe
                    toate meciurile, deci optimist in-sample); reprize = HalfMarkets.din (split s1 + Platt pe 1.5).
                  D rata ligii, C k=30: ca in BacktestNumaratoareTest.
                  P0/PF0/L0 brut: λ = (marcate + primite adversar)/2 pe fereastra 7 pe locatie, factor 1, rho=0.05.
                    P = ferestrele aplicatiei (ultimele 40, toate competitiile), PF = P cu fiecare gol cantarit cu forta
                    adversarului pe locatia lui in liga+sezonul meciului (normat la media ligii pe locatie, K=20, cap
                    [0.7,1.4]), L = ultimele 7 acasa/deplasare din aceeasi liga+sezon.
                  S* k: fiecare componenta (marcate/primite) trasa spre media ligii pe locatie: (n·x + k·μ)/(n+k).
                  BASE = cea mai buna dintre cele 6 pe TRAIN; BASE rho/nivel = BASE cu o singura modificare.
                    rho=fit: MLE Dixon-Coles pe meciurile evaluate anterior (>=200, reantrenat la 50), grila [-0.2,0.2].
                    nivel liga: multiplicator gazde/oaspeti = goluri reale/λ pe meciurile evaluate anterior din liga,
                    tras spre global (K=30).
                  COMB = cea mai buna combinatie nivel x rho pe TRAIN. +Platt/+Iso: calibrare pe piata pe meciurile
                    evaluate strict inainte (dupa 300, reantrenat la 50). blend: w·model + (1-w)·C30/D, w pe TRAIN.
                  HS split s1: reprize din λ-ul COMB, λR1 = s1·λ, λR2 = (1-s1)·λ, Poisson pe repriza; s1 = ponderea
                    golurilor din R1 in liga+sezon (doar meciuri cu HT cunoscut), trasa spre global (K=50).
                  A-HT: HalfMarkets pe ferestre fara meciurile cu HT lipsa.
                COLOANE: n, prezis, real, bias (pp), Brier, skill = 1 - Brier/Brier(D).
                CRITERII: skill TEST >= 0, |bias TEST| <= 1pp, binuri ALL cu n>=100 in ±4pp (binTEST doar informativ).
                  '!' in binuri = interval cu n>=100 in afara ±4pp.

                """);
        sb.append("PARAMETRI ALESI\n").append(parametri).append('\n');

        sb.append(String.format("  %-5s %-22s %5s %7s %7s %6s %7s %8s%n", "set", "varianta", "n", "prezis", "real",
                "bias", "brier", "skill"));
        for (int mk = 0; mk < NM; mk++) {
            sb.append(PIETE[mk]).append('\n');
            for (String var : v.keySet()) {
                if (are(var, mk)) {
                    sb.append(rand(var, mk, 2)).append("   ").append(verdict(var, mk)).append('\n');
                }
            }
            for (String var : v.keySet()) {
                if (are(var, mk)) {
                    sb.append(rand(var, mk, 0)).append('\n');
                }
            }
            sb.append('\n');
        }

        sb.append("CALIBRARE (n, media prezisa -> frecventa reala, intervale de 10%)\n");
        for (int mk = 0; mk < NM; mk++) {
            sb.append(PIETE[mk]).append('\n');
            for (String var : v.keySet()) {
                if (are(var, mk)) {
                    sb.append(String.format("  ALL  %-22s%s%n", var, acc(v.get(var), mk, 0).binuri()));
                    sb.append(String.format("  TEST %-22s%s%n", var, acc(v.get(var), mk, 2).binuri()));
                }
            }
        }

        sb.append("\nCEA MAI BUNA VARIANTA PE PIATA (ales dupa Brier TRAIN), cu A si D ca referinta; metrici pe TEST\n");
        for (int mk = 0; mk < NM; mk++) {
            String best = null;
            double b = Double.MAX_VALUE;
            for (String var : v.keySet()) {
                if (are(var, mk)) {
                    double x = acc(v.get(var), mk, 1).brierMediu();
                    if (x < b) {
                        b = x;
                        best = var;
                    }
                }
            }
            sb.append(PIETE[mk]).append('\n');
            for (String var : new String[]{best, "A aplicatie", "D rata ligii"}) {
                sb.append(rand(var, mk, 2)).append("   ").append(verdict(var, mk)).append(var.equals(best) ? "  <- BEST" : "")
                        .append('\n');
            }
        }

        sb.append("\nCLASAMENT: skill TEST mediu (o0.5..o4.5 + GG) | (R1/R2 0.5/1.5)\n");
        List<String> ordine = new ArrayList<>(v.keySet());
        Map<String, Double> scorMeci = new HashMap<>();
        Map<String, Double> scorRep = new HashMap<>();
        for (String var : ordine) {
            scorMeci.put(var, medie(var, SELECTIE));
            scorRep.put(var, medie(var, REPRIZE));
        }
        ordine.stream().filter(x -> !Double.isNaN(scorMeci.get(x)))
                .sorted(Comparator.comparingDouble(x -> -scorMeci.get(x)))
                .forEach(x -> sb.append(String.format("  meci    %-22s %+7.2f%%%n", x, scorMeci.get(x))));
        ordine.stream().filter(x -> !Double.isNaN(scorRep.get(x)))
                .sorted(Comparator.comparingDouble(x -> -scorRep.get(x)))
                .forEach(x -> sb.append(String.format("  reprize %-22s %+7.2f%%%n", x, scorRep.get(x))));

        sb.append("\nINVARIANT REPRIZE: P(Rx peste L) > P(meci peste L) (incalcari / meciuri eligibile reprize)\n");
        String[][] perechi = {{"A aplicatie", "A aplicatie"}, {"A-HT (fara HT lipsa)", "A aplicatie"},
                {"HS split s1", "COMB"}, {"HS+Platt", "COMB+Platt"}, {"HS+Iso", "COMB+Iso"}};
        for (String[] p : perechi) {
            int[] inc = new int[4];
            double[][] r = v.get(p[0]);
            double[][] m = v.get(p[1]);
            for (int i = 0; i < n; i++) {
                if (!recs.get(i).rep()) {
                    continue;
                }
                inc[0] += r[i][7] > m[i][0] + 1e-12 ? 1 : 0;
                inc[1] += r[i][9] > m[i][0] + 1e-12 ? 1 : 0;
                inc[2] += r[i][8] > m[i][1] + 1e-12 ? 1 : 0;
                inc[3] += r[i][10] > m[i][1] + 1e-12 ? 1 : 0;
            }
            sb.append(String.format("  %-22s vs %-12s R1>0.5: %d  R2>0.5: %d  R1>1.5: %d  R2>1.5: %d  (din %d)%n",
                    p[0], p[1], inc[0], inc[1], inc[2], inc[3], rep));
        }

        Path out = Path.of(System.getenv().getOrDefault("GOLSTAT_BACKTEST_OUT", "build/backtest-variante-goluri.txt"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sb.toString());
    }

    private double medie(String var, int[] piete) {
        double s = 0;
        for (int mk : piete) {
            if (!are(var, mk)) {
                return Double.NaN;
            }
            s += skill(var, mk, 2);
        }
        return s / piete.length;
    }

    // ---------------- incarcare ----------------

    private static Connection conexiune() throws Exception {
        String url = System.getenv().getOrDefault("GOLSTAT_BACKTEST_URL",
                "jdbc:mysql://localhost:3306/golstat_bzz?serverTimezone=UTC");
        return DriverManager.getConnection(url, "golstat", "golstat");
    }

    private static List<Meci> incarca(Connection c) throws Exception {
        String sql = """
                select f.id, f.league_id, f.season_year, f.kickoff, f.home_team_id, f.away_team_id, f.status_short,
                       f.goals_home, f.goals_away, f.score_ft_home, f.score_ft_away,
                       f.score_ht_home, f.score_ht_away, l.type, f.round
                from fixture f left join league l on l.id = f.league_id
                where f.kickoff is not null and f.home_team_id is not null and f.away_team_id is not null
                  and f.status_short in ('FT', 'AET', 'PEN')
                """;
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
                f.setGoalsHome(rs.getObject(8, Integer.class));
                f.setGoalsAway(rs.getObject(9, Integer.class));
                f.setScoreFtHome(rs.getObject(10, Integer.class));
                f.setScoreFtAway(rs.getObject(11, Integer.class));
                f.setScoreHtHome(rs.getObject(12, Integer.class));
                f.setScoreHtAway(rs.getObject(13, Integer.class));
                f.setRound(rs.getString(15));
                out.add(new Meci(f, rs.getString(14), f.getRound() != null && f.getRound().startsWith("Qualification"),
                        nz(f.getScoreFtHome() != null ? f.getScoreFtHome() : f.getGoalsHome()),
                        nz(f.getScoreFtAway() != null ? f.getScoreFtAway() : f.getGoalsAway()),
                        f.getScoreHtHome(), f.getScoreHtAway(), null, null, null, null, null, null, null, null));
            }
        }
        out.sort(Comparator.comparing(Meci::kickoff).thenComparing(Meci::id));
        return out;
    }

    private static int nz(Integer x) {
        return x != null ? x : 0;
    }
}
