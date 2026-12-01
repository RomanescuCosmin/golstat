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
import ro.golstat.api.stats.DispersieLigaService;
import ro.golstat.api.stats.IstoricCounturi;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchSampleMapper;
import ro.golstat.api.stats.StatsHistoryService;
import ro.golstat.stats.cards.RefereeFactor;
import ro.golstat.stats.counts.DispersieLiga;
import ro.golstat.stats.goals.ForteAdversari;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.match.MatchPrediction;
import ro.golstat.stats.model.MatchLocation;
import ro.golstat.stats.model.MatchSample;
import ro.golstat.stats.numaratoare.BlendNumaratoare;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/**
 * Backtest al regulii NUMARATOARE a utilizatorului: pentru un meci de campionat, 4 seturi (GA gazde acasa,
 * GT gazde toate, OD oaspeti deplasare, OT oaspeti toate), fiecare = ultimele 7 meciuri ale echipei in ACEEASI
 * liga si ACELASI sezon; procentul = reusite / meciuri pe cele 4 seturi. Comparat cu modelul aplicatiei (A),
 * varianta trasa spre rata ligii (C) si rata ligii (D), pe exact aceleasi meciuri. Fara informatie din viitor.
 * Ruleaza doar cu {@code GOLSTAT_BACKTEST=1}; raportul in {@code build/backtest-numaratoare.txt}.
 */
@EnabledIfEnvironmentVariable(named = "GOLSTAT_BACKTEST", matches = "1")
class BacktestNumaratoareTest {

    private static final int FEREASTRA = 7;
    private static final int MIN_SET = 3;
    private static final int MIN_MECIURI_LIGA = 20;
    private static final int MIN_RAPORT_LIGA = 150;
    /** Ca in PredictionService / PieteZileService (HISTORY_FETCH e package-private acolo). */
    private static final int ISTORIC_APLICATIE = 40;
    private static final int[] K = {5, 10, 20, 30};
    private static final Set<String> TERMINAL = Set.of("FT", "AET", "PEN");
    private static final String[] VARIANTE = {"A aplicatie", "B numaratoare", "C k=5", "C k=10", "C k=20", "C k=30",
            "D rata ligii"};
    private static final Set<String> CALIBRATE = Set.of("A aplicatie", "B numaratoare", "C k=10", "C k=30",
            "D rata ligii");
    private static final DateTimeFormatter ZI = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    enum Latura { MECI, GAZDE, OASPETI }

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

    /** Un meci trecut vazut prin echipa-SUBIECT a pietei (S) si adversarul ei (O). */
    record Vedere(OffsetDateTime kickoff, int gS, int gO, Integer htS, Integer htO, Integer corS, Integer corO,
                  Integer cartS, Integer cartO, Integer cor1S, Integer cor1O, Integer cor2S, Integer cor2O) {

        Vedere intoarsa() {
            return new Vedere(kickoff, gO, gS, htO, htS, corO, corS, cartO, cartS, cor1O, cor1S, cor2O, cor2S);
        }
    }

    record Aplicatie(StatisticiAvansateDto s, int esGoluri, int esCornere, int esCartonase, int esR1, int esR2) {
    }

    /** {@code pariu} null = meciul n-are datele pietei; {@code aplicatie} null = aplicatia n-ar afisa piata. */
    record Piata(String nume, Latura latura, Function<Vedere, Boolean> pariu, Function<Vedere, String> valoare,
                 Function<Aplicatie, Double> aplicatie) {
    }

    record Set4(List<Vedere> ga, List<Vedere> gt, List<Vedere> od, List<Vedere> ot) {
        List<List<Vedere>> toate() {
            return List.of(ga, gt, od, ot);
        }
    }

    static final class Acc {
        double brier;
        double pred;
        double actual;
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
    }

    /** [meciuri, reusite] pentru filtrele de tip „regula utilizatorului". */
    static final class Prag {
        int n;
        int hit;

        void add(boolean h) {
            n++;
            hit += h ? 1 : 0;
        }

        String text() {
            return n == 0 ? String.format("%5d %7s", 0, "-") : String.format("%5d %6.1f%%", n, 100.0 * hit / n);
        }
    }

    private final List<Piata> piete = piete();
    private final Map<String, Map<String, Acc>> total = new LinkedHashMap<>();
    private final Map<Long, Map<String, Map<String, Acc>>> peLiga = new HashMap<>();
    private final Map<String, Prag[]> praguri = new LinkedHashMap<>();
    /** Moduri: per mod → piata → [B, C10, D]; acelasi meci intra doar daca toate modurile au >= 1 meci. */
    private final Map<Numaratoare.Mod, Map<String, Acc[]>> moduri = new LinkedHashMap<>();
    private final Map<Numaratoare.Mod, Map<String, Prag>> regulaModuri = new LinkedHashMap<>();
    private final StringBuilder controlModuri = new StringBuilder();
    private static final List<String> CALIBRARE_MODURI = List.of("goluri peste 1.5", "goluri peste 2.5",
            "cornere gazde peste 3.5");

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
    private final Map<LocalDate, DispersieLiga.Rezultat> dispersiiPeZi = new HashMap<>();
    private List<Meci> toateMeciurile = List.of();
    private List<DispersieLiga.Meci> pentruDispersii;

    @Test
    void backtest() throws Exception {
        List<Long> controale;
        List<Meci> meciuri;
        try (Connection c = conexiune()) {
            controale = List.of(
                    meciControl(c, "Lecce", "Atalanta"),
                    meciControl(c, "Korona", "Cracovia"));
            meciuri = incarca(c, controale);
        }
        toateMeciurile = meciuri;
        int testate = 0;
        int i = 0;
        while (i < meciuri.size()) {
            int j = i;
            while (j < meciuri.size() && meciuri.get(j).kickoff().isEqual(meciuri.get(i).kickoff())) {
                j++;
            }
            List<Meci> grup = meciuri.subList(i, j);
            for (Meci m : grup) {
                if (controale.contains(m.id())) {
                    control(m, controale.indexOf(m.id()));
                }
                if (m.terminat() && "League".equals(m.tipLiga()) && !m.calificare() && m.f().getSeasonYear() != null) {
                    testate++;
                    evalueaza(m);
                    evalueazaModuri(m);
                }
            }
            grup.stream().filter(Meci::terminat).forEach(this::adauga);
            i = j;
        }
        scrieRaport(meciuri.stream().filter(Meci::terminat).count(), testate);
    }

    /**
     * SELECTIA ESANTIONULUI (regula NUMARATOARE): ultimele {@value #FEREASTRA} meciuri TERMINATE ale echipei, cu
     * kickoff strict inainte de meciul testat, din aceeasi liga ({@code fixture.league_id}) si acelasi sezon
     * ({@code fixture.season_year}) — deci fara amicale, cupe sau sezonul trecut. {@code acasa}: true = doar
     * acasa, false = doar in deplasare, null = toate. Meciurile fara datele pietei ({@code areDate}) se sar.
     * Rezultatul: cele mai noi primele.
     */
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

    /** Cele 4 seturi pentru o piata, fiecare meci vazut prin echipa-subiect (gazdele la MECI/GAZDE). */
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

    private void evalueaza(Meci m) {
        Aplicatie app = aplicatie(m);
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        for (Piata p : piete) {
            if (p.aplicatie() == null) {
                continue;
            }
            Boolean real = p.pariu().apply(subiect(m, p));
            Double a = p.aplicatie().apply(app);
            if (real == null || a == null || !Double.isFinite(a)) {
                continue;
            }
            Double rata = rataLigii(liga, p);
            if (rata == null) {
                continue;
            }
            Set4 s = seturi(m, p);
            if (s.toate().stream().anyMatch(l -> l.size() < MIN_SET)) {
                continue;
            }
            int n = 0;
            int hits = 0;
            boolean regula = true;
            for (List<Vedere> set : s.toate()) {
                int h = reusite(set, p);
                n += set.size();
                hits += h;
                regula &= set.size() == FEREASTRA && h >= 5;
            }
            double b = (double) hits / n;
            Map<String, Double> pr = new LinkedHashMap<>();
            pr.put(VARIANTE[0], a);
            pr.put(VARIANTE[1], b);
            for (int i = 0; i < K.length; i++) {
                pr.put(VARIANTE[2 + i], (hits + K[i] * rata) / (n + K[i]));
            }
            pr.put(VARIANTE[6], rata);
            Map<String, Map<String, Acc>> ligaAcc = peLiga.computeIfAbsent(m.f().getLeagueId(), k -> new LinkedHashMap<>());
            pr.forEach((v, prob) -> {
                total.computeIfAbsent(p.nume(), k -> new LinkedHashMap<>()).computeIfAbsent(v, k -> new Acc()).add(prob, real);
                ligaAcc.computeIfAbsent(p.nume(), k -> new LinkedHashMap<>()).computeIfAbsent(v, k -> new Acc()).add(prob, real);
            });
            Prag[] pg = praguri.computeIfAbsent(p.nume(), k -> new Prag[]{new Prag(), new Prag(), new Prag()});
            if (regula && b >= 0.75) {
                pg[0].add(real);
            }
            if (b >= 0.75) {
                pg[1].add(real);
            }
            if (a >= 0.75) {
                pg[2].add(real);
            }
        }
    }

    /**
     * Cele 3 moduri (GA+OD, GT+OT, 4 seturi) prin {@link Numaratoare#numara} pe aceleasi meciuri: intra doar
     * meciurile cu rata ligii si cu >= 1 meci in numaratoare in fiecare mod (fara filtrul MIN_SET si fara A).
     */
    private void evalueazaModuri(Meci m) {
        List<Meci> liga = istoricLiga.getOrDefault(cheieLiga(m), List.of());
        for (Piata p : piete) {
            Boolean real = p.pariu().apply(subiect(m, p));
            if (real == null) {
                continue;
            }
            Double rata = rataLigii(liga, p);
            if (rata == null) {
                continue;
            }
            Set4 s = seturi(m, p);
            Map<Numaratoare.Mod, Numaratoare.Rezultat> r = new LinkedHashMap<>();
            for (Numaratoare.Mod mod : Numaratoare.Mod.values()) {
                r.put(mod, Numaratoare.numara(mod, s.ga(), s.gt(), s.od(), s.ot(), p.pariu()));
            }
            if (r.values().stream().anyMatch(x -> x.total() == 0)) {
                continue;
            }
            r.forEach((mod, x) -> {
                Acc[] a = moduri.computeIfAbsent(mod, k -> new LinkedHashMap<>())
                        .computeIfAbsent(p.nume(), k -> new Acc[]{new Acc(), new Acc(), new Acc()});
                a[0].add(x.procent(), real);
                a[1].add(BlendNumaratoare.c10(x.reusite(), x.total(), rata), real);
                a[2].add(rata, real);
                if (regulaUtilizator(x)) {
                    regulaModuri.computeIfAbsent(mod, k -> new LinkedHashMap<>())
                            .computeIfAbsent(p.nume(), k -> new Prag()).add(real);
                }
            });
        }
    }

    /** Fiecare set folosit are >= 5/7 (set incomplet: rata >= 5/7) si totalul >= 75%. */
    private static boolean regulaUtilizator(Numaratoare.Rezultat r) {
        return r.procent() != null && r.procent() >= 0.75 - 1e-9 && r.seturi().stream()
                .allMatch(x -> x.total() > 0 && x.reusite() * FEREASTRA >= Numaratoare.MIN_REUSITE * x.total());
    }

    private void controlModuri(Meci m, Piata p) {
        Set4 s = seturi(m, p);
        controlModuri.append(String.format("%s - %s (fixture %d), piata: %s%n", numeEchipe.get(m.gazde()),
                numeEchipe.get(m.oaspeti()), m.id(), p.nume()));
        for (Numaratoare.Mod mod : Numaratoare.Mod.values()) {
            Numaratoare.Rezultat r = Numaratoare.numara(mod, s.ga(), s.gt(), s.od(), s.ot(), p.pariu());
            controlModuri.append(String.format("  %-13s %s -> TOTAL %d/%d = %s  regula: %s%n", mod,
                    r.seturi().stream().map(x -> x.set() + " " + x.reusite() + "/" + x.total())
                            .collect(Collectors.joining(" + ")),
                    r.reusite(), r.total(), r.procent() == null ? "-" : String.format("%.1f%%", 100 * r.procent()),
                    regulaUtilizator(r) ? "DA" : "NU"));
        }
        controlModuri.append('\n');
    }

    private static int reusite(List<Vedere> set, Piata p) {
        return (int) set.stream().filter(v -> Boolean.TRUE.equals(p.pariu().apply(v))).count();
    }

    /** D: frecventa pariului in liga+sezon, din meciurile dinainte; piete de echipa prin echipa gazda / oaspete. */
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

    // ---------------- A: exact calea aplicatiei (PieteZileService / MatchPreviewService) ----------------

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
        CountLeagueAverages medii = mediiCounturi(liga).cuDispersii(dispersii(m).pentru(m.f().getLeagueId()));
        Set<Long> adversari = new HashSet<>();
        mostreG.forEach(s -> adversari.add(s.opponentId()));
        mostreO.forEach(s -> adversari.add(s.opponentId()));
        MatchPrediction model = MatchGoalModel.predict(
                PredictionService.buildContext(mostreG, mostreO, mediiGoluri(liga), forte(adversari), false));
        StatisticiAvansateDto s = StatisticiAvansateBuilder.build(fG, fO, medii,
                factorArbitru(m.f().getReferee(), medii.cartonasePeMeci()), model, null);
        return new Aplicatie(s,
                fG.goluriLocatie().size() + fO.goluriLocatie().size(),
                fG.forma().cornere().size() + fO.forma().cornere().size(),
                fG.forma().cartonase().size() + fO.forma().cartonase().size(),
                fG.forma().cornereRepriza1().size() + fO.forma().cornereRepriza1().size(),
                fG.forma().cornereRepriza2().size() + fO.forma().cornereRepriza2().size());
    }

    /** FixtureRepository.findRecentForTeam: toate competitiile, terminate, kickoff desc, limita 40. */
    private List<Meci> ultimeleAplicatie(long echipa) {
        List<Meci> ist = istoricEchipa.getOrDefault(echipa, List.of());
        List<Meci> out = new ArrayList<>();
        for (int i = ist.size() - 1; i >= 0 && out.size() < ISTORIC_APLICATIE; i--) {
            out.add(ist.get(i));
        }
        return out;
    }

    /**
     * DispersieLigaService: r-urile pe liga estimate o data pe zi din toate meciurile terminate pana in ziua
     * respectiva (aici: kickoff strict inainte de inceputul zilei meciului, UTC).
     */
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

    /** LeagueAverageService.averages: AVG pe liga+sezon din meciurile terminate inainte; fallback 1.45 / 1.15. */
    private static LeagueAverages mediiGoluri(List<Meci> liga) {
        return BacktestVarianteGoluriTest.mediiGoluri(liga);
    }

    /** CountLeagueAverageService.averages, refacut in memorie (AVG pe randurile fixture_team_stats nenule). */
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

    /** RefereeService.factor / refereeCardAverages: toate competitiile, terminate inainte de kickoff. */
    private double factorArbitru(String arbitru, double mediaLiga) {
        if (arbitru == null || arbitru.isBlank()) {
            return RefereeFactor.NEUTRAL;
        }
        double suma = 0;
        int randuri = 0;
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
                    randuri++;
                }
            }
        }
        if (randuri == 0 || meciuri == 0) {
            return RefereeFactor.NEUTRAL;
        }
        return RefereeFactor.of(2 * suma / randuri, meciuri, mediaLiga);
    }

    /** ForteAdversariService.forte: golurile adversarilor din toate meciurile terminate inainte (orice competitie). */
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
        for (double l : new double[]{0.5, 1.5, 2.5, 3.5, 4.5}) {
            out.add(new Piata("goluri peste " + l, Latura.MECI, v -> v.gS() + v.gO() > l,
                    v -> String.valueOf(v.gS() + v.gO()),
                    a -> a.esGoluri() > 0 ? goluriPeste(a.s(), l) : null));
        }
        out.add(new Piata("GG", Latura.MECI, v -> v.gS() > 0 && v.gO() > 0, v -> v.gS() + "-" + v.gO(),
                a -> a.esGoluri() > 0 ? a.s().gg().probabilitate() : null));
        out.add(new Piata("goluri R1 peste 0.5", Latura.MECI, v -> peste(v.htS(), v.htO(), 0.5), null,
                a -> a.esGoluri() > 0 ? a.s().reprize().golRepriza1() : null));
        out.add(new Piata("goluri R1 peste 1.5", Latura.MECI, v -> peste(v.htS(), v.htO(), 1.5), null,
                a -> a.esGoluri() > 0 ? a.s().reprize().peste15Repriza1() : null));
        out.add(new Piata("goluri R2 peste 0.5", Latura.MECI, v -> peste(r2(v.gS(), v.htS()), r2(v.gO(), v.htO()), 0.5), null,
                a -> a.esGoluri() > 0 ? a.s().reprize().golRepriza2() : null));
        out.add(new Piata("goluri R2 peste 1.5", Latura.MECI, v -> peste(r2(v.gS(), v.htS()), r2(v.gO(), v.htO()), 1.5), null,
                a -> a.esGoluri() > 0 ? a.s().reprize().peste15Repriza2() : null));
        for (double l : new double[]{7.5, 8.5, 9.5, 10.5}) {
            out.add(new Piata("cornere peste " + l, Latura.MECI, v -> peste(v.corS(), v.corO(), l), null,
                    a -> a.esCornere() > 0 ? linie(a.s().cornere(), l) : null));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere gazde peste " + l, Latura.GAZDE, v -> peste(v.corS(), 0, l),
                    v -> String.valueOf(v.corS()),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().gazde(), l) : null));
        }
        for (double l : new double[]{2.5, 3.5, 4.5, 5.5}) {
            out.add(new Piata("cornere oaspeti peste " + l, Latura.OASPETI, v -> peste(v.corS(), 0, l),
                    v -> String.valueOf(v.corS()),
                    a -> a.esCornere() > 0 ? linieEchipa(a.s().echipe().cornere().oaspeti(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5, 5.5}) {
            out.add(new Piata("cartonase peste " + l, Latura.MECI, v -> peste(v.cartS(), v.cartO(), l), null,
                    a -> a.esCartonase() > 0 ? linie(a.s().cartonase(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R1 peste " + l, Latura.MECI, v -> peste(v.cor1S(), v.cor1O(), l), null,
                    a -> a.esR1() > 0 ? linie(a.s().cornereReprize().repriza1(), l) : null));
        }
        for (double l : new double[]{3.5, 4.5}) {
            out.add(new Piata("cornere R2 peste " + l, Latura.MECI, v -> peste(v.cor2S(), v.cor2O(), l), null,
                    a -> a.esR2() > 0 ? linie(a.s().cornereReprize().repriza2(), l) : null));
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

    /** 1.5 / 2.5 / 3.5 din liniile de goluri; 0.5 si 4.5 din distributia intervalului (ca PieteZileService). */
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

    // ---------------- control ----------------

    private void control(Meci m, int care) {
        Piata p;
        if (care == 0) {
            p = piete.stream().filter(x -> x.nume().equals("cornere gazde peste 3.5")).findFirst().orElseThrow();
        } else {
            p = new Piata("cartonase total peste 2.5 SI cornere gazde peste 3.5", Latura.GAZDE,
                    v -> v.cartS() == null || v.cartO() == null || v.corS() == null
                            ? null : v.cartS() + v.cartO() > 2.5 && v.corS() > 3.5,
                    v -> "cart" + (v.cartS() + v.cartO()) + "/cor" + v.corS(), null);
        }
        control.append(String.format("%s - %s, %s (%s, liga %d %s, sezon %s, status %s), piata: %s%n",
                numeEchipe.get(m.gazde()), numeEchipe.get(m.oaspeti()),
                m.kickoff().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) + " UTC", "fixture " + m.id(),
                m.f().getLeagueId(), numeLigi.get(m.f().getLeagueId()), m.f().getSeasonYear(), m.f().getStatusShort(),
                p.nume()));
        if (care == 0) {
            controlModuri(m, p);
        }
        Set4 s = seturi(m, p);
        String[] nume = {"GA (gazde acasa)", "GT (gazde toate)", "OD (oaspeti deplasare)", "OT (oaspeti toate)"};
        int n = 0;
        int hits = 0;
        for (int i = 0; i < 4; i++) {
            List<Vedere> set = s.toate().get(i);
            int h = reusite(set, p);
            n += set.size();
            hits += h;
            control.append(String.format("  %-24s %d/%d [%s]  date: %s%n", nume[i], h, set.size(),
                    set.stream().map(p.valoare()).collect(Collectors.joining(",")),
                    set.stream().map(v -> v.kickoff().format(ZI)).collect(Collectors.joining(","))));
        }
        control.append(String.format("  TOTAL %d/%d = %.1f%%%n", hits, n, n > 0 ? 100.0 * hits / n : 0));
        if (p.aplicatie() != null) {
            Double a = p.aplicatie().apply(aplicatie(m));
            control.append(String.format("  A aplicatie (acelasi meci) = %s%n", a == null ? "-" : String.format("%.1f%%", 100 * a)));
        }
        DispersieLiga.Rezultat d = dispersii(m);
        control.append(String.format("  dispersii A: liga %s, global %s%n", d.pentru(m.f().getLeagueId()), d.global()));
        control.append('\n');
    }

    // ---------------- incarcare ----------------

    private static Connection conexiune() throws Exception {
        String url = System.getenv().getOrDefault("GOLSTAT_BACKTEST_URL",
                "jdbc:mysql://localhost:3306/golstat_bzz?serverTimezone=UTC");
        return DriverManager.getConnection(url, "golstat", "golstat");
    }

    /** Cel mai recent meci (orice status) cu gazdele si oaspetii dupa nume. */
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
        List<FixtureTeamHalfStats> randuri = new ArrayList<>();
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
                    randuri.add(h);
                }
            }
        }
        reprize = CountSampleMapper.reprizePerMeci(randuri);
        randuriReprize = randuri.stream().collect(Collectors.groupingBy(FixtureTeamHalfStats::getFixtureId));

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

    /** Regula utilizatorului: galbene + rosii (fara coloana {@code cartonase} din incidente). */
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

    // ---------------- raport ----------------

    private static String rand(String piata, String varianta, Acc a, Acc d) {
        double brier = a.brier / a.n;
        double brierD = d.brier / d.n;
        return String.format("%-28s %-14s %5d %6.1f%% %6.1f%% %+6.1f %7.4f %+7.1f%%%n", piata, varianta, a.n,
                100 * a.pred / a.n, 100 * a.actual / a.n, 100 * (a.pred - a.actual) / a.n, brier,
                brierD > 0 ? 100 * (1 - brier / brierD) : 0);
    }

    private void raportModuri(StringBuilder sb) {
        sb.append("""
                ===================== MODURI NUMARATOARE (GA+OD / GT+OT / 4 seturi) =====================
                  Numaratoare.numara(mod, ...) pe aceleasi meciuri: per piata intra meciul doar daca are rata ligii (>= 20
                  meciuri) si fiecare din cele 3 moduri are >= 1 meci in numaratoare (fara filtrul A si fara MIN_SET 3).
                  B = reusite/meciuri ale modului; C10 = (reusite + 10*rata)/(meciuri + 10); D = rata ligii.
                  skill = 1 - Brier/Brier(D) in %; bias = prezis - real in pp.
                  Regula: fiecare set folosit de mod cu >= 5/7 (set incomplet: rata >= 5/7) SI total >= 75%.

                """);
        sb.append("CONTROL MODURI\n").append(controlModuri).append('\n');
        for (Numaratoare.Mod mod : Numaratoare.Mod.values()) {
            Map<String, Acc[]> v = moduri.getOrDefault(mod, Map.of());
            sb.append("-- MOD ").append(mod).append('\n');
            sb.append(String.format("%-28s %6s %7s | %7s %7s %7s | %7s %7s%n", "piata", "n", "real", "skillB",
                    "skillC10", "brierD", "biasB", "biasC10"));
            double[] pool = new double[3];
            double sumaSkillB = 0;
            double sumaSkillC = 0;
            int nPiete = 0;
            for (Piata p : piete) {
                Acc[] a = v.get(p.nume());
                if (a == null) {
                    continue;
                }
                double bD = a[2].brier / a[2].n;
                double sB = 100 * (1 - a[0].brier / a[0].n / bD);
                double sC = 100 * (1 - a[1].brier / a[1].n / bD);
                sb.append(String.format("%-28s %6d %6.1f%% | %+7.2f %+7.2f %7.4f | %+7.2f %+7.2f%n", p.nume(), a[2].n,
                        100 * a[2].actual / a[2].n, sB, sC, bD, 100 * (a[0].pred - a[0].actual) / a[0].n,
                        100 * (a[1].pred - a[1].actual) / a[1].n));
                for (int i = 0; i < 3; i++) {
                    pool[i] += a[i].brier;
                }
                sumaSkillB += sB;
                sumaSkillC += sC;
                nPiete++;
            }
            if (nPiete > 0) {
                sb.append(String.format("SINTEZA: skill cumulat (Brier insumat pe toate pietele) B %+.2f%%, C10 %+.2f%%;"
                                + " media skill-urilor pe %d piete B %+.2f%%, C10 %+.2f%%%n",
                        100 * (1 - pool[0] / pool[2]), 100 * (1 - pool[1] / pool[2]), nPiete,
                        sumaSkillB / nPiete, sumaSkillC / nPiete));
            }
            sb.append("CALIBRARE (bin 10%: n prezis->real)\n");
            for (String piata : CALIBRARE_MODURI) {
                Acc[] a = v.get(piata);
                if (a == null) {
                    continue;
                }
                for (int i = 0; i < 2; i++) {
                    sb.append(String.format("  %-26s %-4s", piata, i == 0 ? "B" : "C10"));
                    for (int b = 0; b < 10; b++) {
                        double[] x = a[i].bin[b];
                        if (x[2] > 0) {
                            sb.append(String.format(" | %d-%d%%: %d %.1f->%.1f", b * 10, b * 10 + 10, (int) x[2],
                                    100 * x[0] / x[2], 100 * x[1] / x[2]));
                        }
                    }
                    sb.append('\n');
                }
            }
            sb.append("REGULA UTILIZATORULUI (n meciuri care trec, rata reala; din n evaluate)\n");
            Map<String, Prag> rg = regulaModuri.getOrDefault(mod, Map.of());
            Prag tot = new Prag();
            for (Piata p : piete) {
                Acc[] a = v.get(p.nume());
                if (a == null) {
                    continue;
                }
                Prag x = rg.getOrDefault(p.nume(), new Prag());
                tot.n += x.n;
                tot.hit += x.hit;
                sb.append(String.format("  %-28s %s  (din %d, rata ligii medie %.1f%%)%n", p.nume(), x.text(), a[2].n,
                        100 * a[2].pred / a[2].n));
            }
            sb.append(String.format("  %-28s %s%n%n", "SINTEZA toate pietele", tot.text()));
        }
        sb.append('\n');
    }

    private void scrieRaport(long terminate, int testate) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("BACKTEST NUMARATOARE — ").append(terminate).append(" meciuri terminate incarcate, ")
                .append(testate).append(" meciuri de campionat (league.type='League') testate\n\n");
        sb.append("""
                METODA
                  Esantion NUMARATOARE: ultimele 7 meciuri terminate ale echipei cu acelasi fixture.league_id si acelasi
                  fixture.season_year ca meciul testat, kickoff strict inainte (cupele/amicalele au alt league_id; meciul testat
                  trebuie sa fie intr-o liga cu league.type='League'). In DB exista doar season_year=2026. Rundele 'Qualification%'
                  (baraj Eliteserien) sunt excluse din meciurile testate, din seturi si din D (nu si din A). Meciurile fara datele
                  pietei (ex. fara cornere) se sar si se ia urmatorul. GA/GT = gazdele acasa/toate, OD/OT = oaspetii deplasare/toate.
                  Piete de echipa: in GA/GT ce a OBTINUT echipa-subiect, in OD/OT ce a PRIMIT adversarul (si invers).
                  Cartonase (rezultat + numarare + rata ligii) = galbene + rosii ale ambelor echipe.
                  Filtru: fiecare set >= 3 meciuri, liga+sezon >= 20 meciuri anterioare cu date pentru piata, A calculabil.
                  Toate variantele sunt evaluate pe exact aceleasi meciuri (per piata+linie).
                VARIANTE
                  A aplicatie: exact calea PieteZileService/MatchPreviewService (istoric 40 meciuri toate competitiile,
                    ferestre 7 acasa/deplasare) prin clasele reale: MatchSampleMapper.toSample, CountSampleMapper.istoric,
                    StatisticiAvansateBuilder.ferestre + build, PredictionService.buildContext(..., ForteAdversari, false),
                    MatchGoalModel.predict. Goluri 1.5/2.5/3.5 = StatisticiAvansateDto.goluri (model.linie); 0.5/4.5 = din
                    intervalGoluri.distributie (ca PieteZileService.adaugaLiniiInterval); GG = gg; reprize goluri = reprize
                    (HalfMarkets); cornere = CornereModel (total aditiv K20, NB r total); cornere echipe = echipe.cornere
                    (multiplicativ K15, NB r echipa); cartonase = CardMarket (aditiv K15) × factor arbitru, NB r ligii;
                    cornere R1/R2 = cornereReprize (λ total × cota reprizei, Poisson plafonat la meci); r-urile =
                    DispersieLiga reluat o data pe zi pe meciurile terminate inainte de ziua meciului.
                    Abateri: mediile ligii (LeagueAverageService, CountLeagueAverageService), factorul de arbitru
                    (RefereeService) si forta adversarilor (ForteAdversariService) sunt refacute in memorie dupa aceleasi
                    query-uri JPQL (AVG pe randuri nenule, taiat la kickoff); A foloseste la intrare cartonasele aplicatiei
                    (coloana cartonase din incidente, altfel galbene+rosii), rezultatul e notat tot cu galbene+rosii.
                    Fallback-urile (1.45/1.15, 10/24/4/25/9) copiate (sunt package-private). Rangul adversarului = null (nu intra in piete).
                  B numaratoare = reusite / meciuri pe cele 4 seturi (seturile se suprapun intentionat).
                  C k = (reusite + k*D) / (meciuri + k).
                  D rata ligii = frecventa pariului in liga+sezon pana la meci (piete de echipa: rata gazdelor / oaspetilor).
                COLOANE: prezis/real = medii; bias = prezis - real (pp); skill = 1 - Brier/Brier(D).

                """);
        sb.append("CONTROL\n").append(control).append('\n');
        raportModuri(sb);

        sb.append("REZULTATE GLOBALE\n");
        sb.append(String.format("%-28s %-14s %5s %7s %7s %6s %7s %8s%n",
                "piata", "varianta", "n", "prezis", "real", "bias", "brier", "skill"));
        for (Piata p : piete) {
            Map<String, Acc> v = total.get(p.nume());
            if (v == null) {
                continue;
            }
            for (String var : VARIANTE) {
                sb.append(rand(p.nume(), var, v.get(var), v.get(VARIANTE[6])));
            }
            sb.append('\n');
        }

        sb.append("""
                REGULA UTILIZATORULUI (pe aceleasi meciuri evaluate)
                  R  = toate 4 seturile complete (7/7 meciuri) cu >= 5 reusite fiecare SI B >= 75%
                  B75 = doar B >= 75%;  A75 = A >= 75%
                """);
        sb.append(String.format("%-28s %5s %7s | %5s %7s | %5s %7s%n", "piata", "R n", "R real", "B75 n", "real",
                "A75 n", "real"));
        for (Piata p : piete) {
            Prag[] pg = praguri.get(p.nume());
            if (pg != null) {
                sb.append(String.format("%-28s %s | %s | %s%n", p.nume(), pg[0].text(), pg[1].text(), pg[2].text()));
            }
        }

        sb.append("\nCALIBRARE (interval prezis: n, media prezisa -> frecventa reala; intervale de 10%)\n");
        for (Piata p : piete) {
            Map<String, Acc> v = total.get(p.nume());
            if (v == null) {
                continue;
            }
            sb.append(p.nume()).append('\n');
            for (String var : VARIANTE) {
                if (!CALIBRATE.contains(var)) {
                    continue;
                }
                sb.append(String.format("  %-14s", var));
                double[][] bin = v.get(var).bin;
                for (int i = 0; i < 10; i++) {
                    if (bin[i][2] > 0) {
                        sb.append(String.format(" | %d-%d%%: %d %.0f->%.0f", i * 10, i * 10 + 10, (int) bin[i][2],
                                100 * bin[i][0] / bin[i][2], 100 * bin[i][1] / bin[i][2]));
                    }
                }
                sb.append('\n');
            }
        }

        sb.append("\nPE LIGA (doar liga+piata cu >= ").append(MIN_RAPORT_LIGA)
                .append(" meciuri evaluate; skill vs D, in %; bias in pp)\n");
        sb.append(String.format("%-28s %4s %6s | %6s %6s %6s %6s %6s %6s | %6s %6s %6s%n", "piata", "n", "real",
                "sA", "sB", "sC5", "sC10", "sC20", "sC30", "bA", "bB", "bC10"));
        peLiga.entrySet().stream()
                .sorted(Comparator.comparing(e -> numeLigi.getOrDefault(e.getKey(), "?")))
                .forEach(e -> {
                    StringBuilder l = new StringBuilder();
                    for (Piata p : piete) {
                        Map<String, Acc> v = e.getValue().get(p.nume());
                        if (v == null || v.get(VARIANTE[6]).n < MIN_RAPORT_LIGA) {
                            continue;
                        }
                        Acc d = v.get(VARIANTE[6]);
                        ToDoubleFunction<String> skill = var -> 100 * (1 - (v.get(var).brier / v.get(var).n) / (d.brier / d.n));
                        ToDoubleFunction<String> bias = var -> 100 * (v.get(var).pred - v.get(var).actual) / v.get(var).n;
                        l.append(String.format("%-28s %4d %5.1f%% | %+6.1f %+6.1f %+6.1f %+6.1f %+6.1f %+6.1f | %+6.1f %+6.1f %+6.1f%n",
                                p.nume(), d.n, 100 * d.actual / d.n,
                                skill.applyAsDouble(VARIANTE[0]), skill.applyAsDouble(VARIANTE[1]),
                                skill.applyAsDouble(VARIANTE[2]), skill.applyAsDouble(VARIANTE[3]),
                                skill.applyAsDouble(VARIANTE[4]), skill.applyAsDouble(VARIANTE[5]),
                                bias.applyAsDouble(VARIANTE[0]), bias.applyAsDouble(VARIANTE[1]),
                                bias.applyAsDouble(VARIANTE[3])));
                    }
                    if (!l.isEmpty()) {
                        sb.append("-- ").append(numeLigi.get(e.getKey())).append(" (").append(e.getKey()).append(")\n").append(l);
                    }
                });

        Path out = Path.of(System.getenv().getOrDefault("GOLSTAT_BACKTEST_OUT", "build/backtest-numaratoare.txt"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sb.toString());
    }
}
