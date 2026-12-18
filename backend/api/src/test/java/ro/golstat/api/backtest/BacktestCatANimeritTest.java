package ro.golstat.api.backtest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.numaratoare.AjustarePiete;
import ro.golstat.api.numaratoare.MeciNumarat;
import ro.golstat.api.numaratoare.NumaratoareMeci;
import ro.golstat.api.numaratoare.PieteNumarate;
import ro.golstat.api.numaratoare.RataLigii;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.api.piete.PieteMeci;
import ro.golstat.api.piete.PieteZileDto.CotaPiataDto;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.preview.StatisticiAvansateBuilder;
import ro.golstat.api.preview.StatisticiAvansateBuilder.FerestreEchipa;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.stats.CountLeagueAverages;
import ro.golstat.api.stats.CountSampleMapper;
import ro.golstat.api.stats.DispersieLigaService;
import ro.golstat.api.stats.FerestreMeci;
import ro.golstat.api.stats.IstoricCounturi;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchSampleMapper;
import ro.golstat.api.stats.StatsHistoryService;
import ro.golstat.stats.cards.RefereeFactor;
import ro.golstat.stats.counts.DispersieLiga;
import ro.golstat.stats.goals.HalfMarkets;
import ro.golstat.stats.match.MatchGoalModel;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * „Cat a nimerit”: pentru meciurile de campionat terminate, recalculeaza fara look-ahead procentele AFISATE pe
 * pagina Piete (model + {@link AjustarePiete}, apoi {@link PieteMeci#cote}) pe toate pietele si liniile din
 * interfata, si le compara cu ce a iesit. Calea aplicatiei e identica {@link BacktestVariante2Test}.
 * Ruleaza doar cu {@code GOLSTAT_BACKTEST=1}.
 */
@EnabledIfEnvironmentVariable(named = "GOLSTAT_BACKTEST", matches = "1")
class BacktestCatANimeritTest {

    private static final Numaratoare.Mod MOD_NUMARATOARE = Numaratoare.Mod.valueOf(
            System.getenv().getOrDefault("GOLSTAT_NUMARATOARE_MOD", "LOCATIE"));

    private static final int ISTORIC_APLICATIE = 40;
    private static final int ISTORIC_SEZON = 60;
    private static final int MIN_CLASAMENT = 100;
    private static final Set<String> TERMINAL = Set.of("FT", "AET", "PEN");

    /** Liniile din frontend/src/lib/piete.ts; null = piata fara linie. Intervalele (derivate in pagina) nu intra. */
    private static final Map<CodPiata, double[]> AFISATE = new EnumMap<>(CodPiata.class);

    static {
        AFISATE.put(CodPiata.GOLURI_PESTE, new double[]{1.5, 2.5, 3.5});
        AFISATE.put(CodPiata.GOLURI_SUB, new double[]{1.5, 2.5, 3.5});
        AFISATE.put(CodPiata.GG, null);
        AFISATE.put(CodPiata.NG, null);
        AFISATE.put(CodPiata.CORNERE_PESTE, new double[]{7.5, 8.5, 9.5, 10.5});
        AFISATE.put(CodPiata.CARTONASE_PESTE, new double[]{3.5, 4.5, 5.5});
        AFISATE.put(CodPiata.GOLURI_GAZDE_PESTE, new double[]{0.5, 1.5, 2.5});
        AFISATE.put(CodPiata.GOLURI_OASPETI_PESTE, new double[]{0.5, 1.5, 2.5});
        AFISATE.put(CodPiata.GOLURI_REPRIZA1_PESTE, new double[]{0.5, 1.5});
        AFISATE.put(CodPiata.GOLURI_REPRIZA2_PESTE, new double[]{0.5, 1.5});
        AFISATE.put(CodPiata.CORNERE_GAZDE_PESTE, new double[]{2.5, 3.5, 4.5, 5.5});
        AFISATE.put(CodPiata.CORNERE_OASPETI_PESTE, new double[]{2.5, 3.5, 4.5, 5.5});
        double[] reprize = {2.5, 3.5, 4.5, 5.5, 6.5};
        AFISATE.put(CodPiata.CORNERE_REPRIZA1_PESTE, reprize);
        AFISATE.put(CodPiata.CORNERE_REPRIZA2_PESTE, reprize);
        AFISATE.put(CodPiata.CORNERE_REPRIZA1_SUB, reprize);
        AFISATE.put(CodPiata.CORNERE_REPRIZA2_SUB, reprize);
        AFISATE.put(CodPiata.CARTONASE_GAZDE_PESTE, new double[]{0.5, 1.5, 2.5});
        AFISATE.put(CodPiata.CARTONASE_OASPETI_PESTE, new double[]{0.5, 1.5, 2.5});
        AFISATE.put(CodPiata.FAULTURI_PESTE, new double[]{21.5, 24.5, 27.5});
        AFISATE.put(CodPiata.PAUZA_SAU_FINAL_EGAL, null);
    }

    record Meci(Fixture f, String tipLiga, boolean calificare, int gG, int gO, Integer htG, Integer htO,
                Integer corG, Integer corO, Integer caG, Integer caO, Integer faG, Integer faO,
                Integer cor1G, Integer cor1O, Integer cor2G, Integer cor2O) {
        long id() { return f.getId(); }
        OffsetDateTime kickoff() { return f.getKickoff(); }
        long gazde() { return f.getHomeTeamId(); }
        long oaspeti() { return f.getAwayTeamId(); }
        boolean terminat() { return TERMINAL.contains(f.getStatusShort()); }
    }

    /** cheie = cod piata + linie; p = procentul afisat; y = a iesit. */
    record Rand(String cheie, long id, OffsetDateTime kickoff, double p, boolean y) {
    }

    static final class Acc {
        double pred, actual, invP, yPeP;
        int n;

        void add(double p, boolean hit) {
            pred += p;
            actual += hit ? 1 : 0;
            invP += 1 / p;
            yPeP += hit ? 1 / p : 0;
            n++;
        }

        double prezis() { return 100 * pred / n; }
        double real() { return 100 * actual / n; }
        double dif() { return real() - prezis(); }
        double cotaEchiv() { return 1 / (pred / n); }
        double profit() { return 100 * (actual / n * cotaEchiv() - 1); }
        double profitExact() { return 100 * (yPeP / n - 1); }
    }

    private final List<Rand> randuri = new ArrayList<>();
    private final Map<String, Integer> ordine = new HashMap<>();
    private final Map<Long, List<Meci>> istoricEchipa = new HashMap<>();
    private final Map<String, List<Meci>> istoricLiga = new HashMap<>();
    private final Map<String, List<Meci>> istoricArbitru = new HashMap<>();
    private Map<Long, Map<Long, FixtureTeamStats>> statistici;
    private Map<Long, Map<String, FixtureTeamHalfStats>> reprize;
    private Map<Long, List<FixtureTeamHalfStats>> randuriReprize;
    private final Map<LocalDate, DispersieLiga.Rezultat> dispersiiPeZi = new HashMap<>();
    private List<Meci> toateMeciurile = List.of();
    private List<DispersieLiga.Meci> pentruDispersii;

    @Test
    void backtest() throws Exception {
        List<Meci> meciuri;
        try (Connection c = conexiune()) {
            meciuri = incarca(c);
        }
        toateMeciurile = meciuri;
        int i = 0;
        while (i < meciuri.size()) {
            int j = i;
            while (j < meciuri.size() && meciuri.get(j).kickoff().isEqual(meciuri.get(i).kickoff())) {
                j++;
            }
            for (Meci m : meciuri.subList(i, j)) {
                if (m.terminat() && "League".equals(m.tipLiga()) && !m.calificare() && m.f().getSeasonYear() != null
                        && m.f().getLeagueId() != null) {
                    evalueaza(m);
                }
            }
            meciuri.subList(i, j).stream().filter(Meci::terminat).forEach(m -> {
                adauga(m);
                numaraGlobal(m);
            });
            i = j;
        }
        scrieRaport();
    }

    private void evalueaza(Meci m) {
        NumaratoareMeci num = numaratoare(m);
        List<CotaPiataDto> cote = afisate(m, num);
        for (CotaPiataDto c : cote) {
            if (!AFISATE.containsKey(c.piata())) {
                continue;
            }
            double[] linii = AFISATE.get(c.piata());
            if (linii != null && (c.linie() == null || !contine(linii, c.linie()))) {
                continue;
            }
            Boolean y = iesit(m, c.piata(), c.linie());
            if (y == null || !Double.isFinite(c.probabilitate())) {
                continue;
            }
            String cheie = c.piata() + (c.linie() == null ? "" : " " + c.linie());
            ordine.putIfAbsent(cheie, c.piata().ordinal() * 1000 + (c.linie() == null ? 0 : (int) (c.linie() * 10)));
            randuri.add(new Rand(cheie, m.id(), m.kickoff(), c.probabilitate(), y));
            if (c.piata() == CodPiata.PAUZA_SAU_FINAL_EGAL) {
                egaluri.add(new RandEgal(m.id(), m.kickoff(), c.probabilitate(), rataEgalLiga(m), y));
            }
        }
    }

    // ---------------- pauza sau final egal: calibrare, skill vs rata ligii, Platt TRAIN → TEST ----------------

    /** p = procentul afisat; rata = rata „pauza sau final egal” a ligii pana inainte de meci. */
    record RandEgal(long id, OffsetDateTime kickoff, double p, double rata, boolean y) {
    }

    private static final int MIN_RATA_LIGA = 20;
    private final List<RandEgal> egaluri = new ArrayList<>();
    private int egaluriGlobal;
    private int numarateGlobal;

    static Boolean pauzaSauFinal(Meci m) {
        return PieteNumarate.pauzaSauFinalEgal(m.htG(), m.htO(), m.gG(), m.gO());
    }

    /** Rata ligii-sezon pe meciurile anterioare; sub {@value #MIN_RATA_LIGA} meciuri, rata globala de pana atunci. */
    private double rataEgalLiga(Meci m) {
        int da = 0;
        int n = 0;
        for (Meci x : istoricLiga.getOrDefault(cheieLiga(m), List.of())) {
            Boolean y = pauzaSauFinal(x);
            if (y != null) {
                n++;
                da += y ? 1 : 0;
            }
        }
        double global = numarateGlobal > 0 ? (double) egaluriGlobal / numarateGlobal : 0.4;
        return n >= MIN_RATA_LIGA ? (double) da / n : global;
    }

    private void numaraGlobal(Meci m) {
        Boolean y = pauzaSauFinal(m);
        if (y != null) {
            numarateGlobal++;
            egaluriGlobal += y ? 1 : 0;
        }
    }

    private static final double[][] BENZI_10 = {{0, .1}, {.1, .2}, {.2, .3}, {.3, .4}, {.4, .5}, {.5, .6},
            {.6, .7}, {.7, .8}, {.8, .9}, {.9, 1.0001}};

    private static void raportEgal(StringBuilder sb, String titlu, List<RandEgal> set, double[] platt) {
        sb.append("-- ").append(titlu).append(String.format(Locale.ROOT, " (n=%d)%n", set.size()));
        if (set.isEmpty()) {
            return;
        }
        sb.append(String.format(Locale.ROOT, "%-10s %7s %8s %8s %7s%n", "banda", "n", "prezis", "real", "dif"));
        for (double[] b : BENZI_10) {
            Acc a = new Acc();
            set.forEach(r -> {
                double p = aplica(platt, r.p());
                if (p >= b[0] && p < b[1]) {
                    a.add(p, r.y());
                }
            });
            if (a.n > 0) {
                sb.append(String.format(Locale.ROOT, "%3.0f-%3.0f%%   %7d %7.1f%% %7.1f%% %+6.1f%n", 100 * b[0],
                        Math.min(100, 100 * b[1]), a.n, a.prezis(), a.real(), a.dif()));
            }
        }
        Acc tot = new Acc();
        double brierModel = 0;
        double brierLiga = 0;
        double llModel = 0;
        double llLiga = 0;
        for (RandEgal r : set) {
            double p = aplica(platt, r.p());
            double y = r.y() ? 1 : 0;
            tot.add(p, r.y());
            brierModel += (p - y) * (p - y);
            brierLiga += (r.rata() - y) * (r.rata() - y);
            llModel -= Math.log(r.y() ? taiat(p) : 1 - taiat(p));
            llLiga -= Math.log(r.y() ? taiat(r.rata()) : 1 - taiat(r.rata()));
        }
        int n = set.size();
        sb.append(String.format(Locale.ROOT,
                "TOTAL prezis %.1f%% real %.1f%% bias(real-prezis) %+.1f | Brier model %.4f liga %.4f skill %+.2f%% | "
                        + "logloss model %.4f liga %.4f%n%n",
                tot.prezis(), tot.real(), tot.dif(), brierModel / n, brierLiga / n,
                100 * (1 - brierModel / brierLiga), llModel / n, llLiga / n));
    }

    private static double aplica(double[] platt, double p) {
        return platt == null ? p : sigmoid(platt[0] * logit(p) + platt[1]);
    }

    private static double taiat(double p) {
        return Math.max(1e-4, Math.min(1 - 1e-4, p));
    }

    private static double logit(double p) {
        double q = taiat(p);
        return Math.log(q / (1 - q));
    }

    private static double sigmoid(double z) {
        return 1 / (1 + Math.exp(-z));
    }

    /** Regresie logistica pe logit(p) (Newton), ca in {@link BacktestVariante2Test}. */
    private static double[] platt(List<RandEgal> xy) {
        double a = 1;
        double b = 0;
        for (int it = 0; it < 50; it++) {
            double ga = 0, gb = 0, haa = 1e-6, hab = 0, hbb = 1e-6;
            for (RandEgal e : xy) {
                double x = logit(e.p());
                double s = sigmoid(a * x + b);
                double w = s * (1 - s);
                double y = e.y() ? 1 : 0;
                ga += (s - y) * x;
                gb += s - y;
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

    private void scrieRaportEgal(StringBuilder sb) {
        List<RandEgal> ord = egaluri.stream()
                .sorted(Comparator.comparing(RandEgal::kickoff).thenComparingLong(RandEgal::id)).toList();
        if (ord.isEmpty()) {
            return;
        }
        List<RandEgal> train = ord.subList(0, ord.size() / 2);
        List<RandEgal> test = ord.subList(ord.size() / 2, ord.size());
        sb.append("==================== PAUZA SAU FINAL EGAL ====================\n");
        sb.append(String.format(Locale.ROOT, "TRAIN %s .. %s | TEST %s .. %s%n%n",
                train.isEmpty() ? "-" : train.get(0).kickoff().toLocalDate(),
                train.isEmpty() ? "-" : train.get(train.size() - 1).kickoff().toLocalDate(),
                test.get(0).kickoff().toLocalDate(), test.get(test.size() - 1).kickoff().toLocalDate()));
        raportEgal(sb, "TOT, modelul ca acum", ord, null);
        raportEgal(sb, "TRAIN, modelul ca acum", train, null);
        raportEgal(sb, "TEST, modelul ca acum", test, null);
        double[] coef = platt(train);
        sb.append(String.format(Locale.ROOT, "Platt potrivit pe TRAIN: a = %.4f, b = %.4f%n", coef[0], coef[1]));
        raportEgal(sb, "TEST, cu Platt din TRAIN", test, coef);
        double[] coefTot = platt(ord);
        sb.append(String.format(Locale.ROOT, "Platt potrivit pe TOT (informativ): a = %.4f, b = %.4f%n%n",
                coefTot[0], coefTot[1]));
    }

    private static boolean contine(double[] linii, double l) {
        for (double x : linii) {
            if (Math.abs(x - l) < 1e-9) {
                return true;
            }
        }
        return false;
    }

    static Boolean iesit(Meci m, CodPiata cod, Double l) {
        return switch (cod) {
            case GOLURI_PESTE -> m.gG() + m.gO() > l;
            case GOLURI_SUB -> m.gG() + m.gO() < l;
            case GG -> m.gG() > 0 && m.gO() > 0;
            case NG -> !(m.gG() > 0 && m.gO() > 0);
            case PAUZA_SAU_FINAL_EGAL -> pauzaSauFinal(m);
            case ORICARE_REPRIZA_GAZDE -> PieteNumarate.oricareRepriza(m.htG(), m.htO(), m.gG(), m.gO(), 1);
            case ORICARE_REPRIZA_EGAL_GAZDE, ORICARE_REPRIZA_EGAL_OASPETI -> PieteNumarate.oricareRepriza(m.htG(), m.htO(), m.gG(), m.gO(), 0);
            case ORICARE_REPRIZA_OASPETI -> PieteNumarate.oricareRepriza(m.htG(), m.htO(), m.gG(), m.gO(), -1);
            case GOLURI_GAZDE_PESTE -> m.gG() > l;
            case GOLURI_OASPETI_PESTE -> m.gO() > l;
            case GOLURI_REPRIZA1_PESTE -> m.htG() == null || m.htO() == null ? null : m.htG() + m.htO() > l;
            case GOLURI_REPRIZA2_PESTE -> m.htG() == null || m.htO() == null ? null
                    : (m.gG() - m.htG()) + (m.gO() - m.htO()) > l;
            case CORNERE_PESTE -> suma(m.corG(), m.corO(), l, true);
            case CORNERE_GAZDE_PESTE -> suma(m.corG(), 0, l, true);
            case CORNERE_OASPETI_PESTE -> suma(m.corO(), 0, l, true);
            case CORNERE_REPRIZA1_PESTE -> suma(m.cor1G(), m.cor1O(), l, true);
            case CORNERE_REPRIZA2_PESTE -> suma(m.cor2G(), m.cor2O(), l, true);
            case CORNERE_REPRIZA1_SUB -> suma(m.cor1G(), m.cor1O(), l, false);
            case CORNERE_REPRIZA2_SUB -> suma(m.cor2G(), m.cor2O(), l, false);
            case CARTONASE_PESTE -> suma(m.caG(), m.caO(), l, true);
            case CARTONASE_GAZDE_PESTE -> suma(m.caG(), 0, l, true);
            case CARTONASE_OASPETI_PESTE -> suma(m.caO(), 0, l, true);
            case FAULTURI_PESTE -> suma(m.faG(), m.faO(), l, true);
        };
    }

    private static Boolean suma(Integer a, Integer b, double l, boolean peste) {
        if (a == null || b == null) {
            return null;
        }
        return peste ? a + b > l : a + b < l;
    }

    // ---------------- calea aplicatiei (identica BacktestVariante2Test) ----------------

    private List<CotaPiataDto> afisate(Meci m, NumaratoareMeci num) {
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
        StatisticiAvansateDto s = StatisticiAvansateBuilder.build(fG, fO, medii,
                factorArbitru(m.f().getReferee(), medii.cartonasePeMeci()),
                MatchGoalModel.predict(PredictionService.buildContext(mostreG, mostreO, mediiGoluri(liga), false)),
                null);
        return PieteMeci.cote(new FerestreMeci(fG, fO, mostreG, mostreO), AjustarePiete.aplica(s, num, m.id()), null);
    }

    private NumaratoareMeci numaratoare(Meci m) {
        Long liga = m.f().getLeagueId();
        Integer sezon = m.f().getSeasonYear();
        List<MeciNumarat> rata = istoricLiga.getOrDefault(cheieLiga(m), List.of()).stream()
                .filter(x -> MeciNumarat.eligibil(x.f(), liga, sezon, m.kickoff()))
                .map(x -> MeciNumarat.din(x.f(), statistici.getOrDefault(x.id(), Map.of()), Map.of()))
                .toList();
        return new NumaratoareMeci(m.gazde(), m.oaspeti(), istoricNumarat(m.gazde(), m), istoricNumarat(m.oaspeti(), m),
                new RataLigii(rata), MOD_NUMARATOARE);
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

    private void adauga(Meci m) {
        istoricEchipa.computeIfAbsent(m.gazde(), k -> new ArrayList<>()).add(m);
        istoricEchipa.computeIfAbsent(m.oaspeti(), k -> new ArrayList<>()).add(m);
        if (m.f().getLeagueId() != null && m.f().getSeasonYear() != null) {
            istoricLiga.computeIfAbsent(cheieLiga(m), k -> new ArrayList<>()).add(m);
        }
        if (m.f().getReferee() != null) {
            istoricArbitru.computeIfAbsent(m.f().getReferee(), k -> new ArrayList<>()).add(m);
        }
    }

    private static String cheieLiga(Meci m) {
        return m.f().getLeagueId() + ":" + m.f().getSeasonYear();
    }

    // ---------------- raport ----------------

    private static final double[] PRAGURI = {0.7, 0.8, 0.9};
    private static final double[][] BENZI = {{0.5, 0.6}, {0.6, 0.7}, {0.7, 0.8}, {0.8, 0.9}, {0.9, 1.0001}};

    private void scrieRaport() throws Exception {
        Map<Long, OffsetDateTime> evaluate = new HashMap<>();
        randuri.forEach(r -> evaluate.put(r.id(), r.kickoff()));
        List<Map.Entry<Long, OffsetDateTime>> ord = evaluate.entrySet().stream()
                .sorted(Map.Entry.<Long, OffsetDateTime>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .toList();
        Map.Entry<Long, OffsetDateTime> mijloc = ord.get(ord.size() / 2);
        OffsetDateTime cutKo = mijloc.getValue();
        long cutId = mijloc.getKey();
        String forta = System.getenv("GOLSTAT_BACKTEST_CUT");
        if (forta != null && !forta.isBlank()) {
            String[] x = forta.split("\\|");
            cutKo = OffsetDateTime.parse(x[0]);
            cutId = Long.parseLong(x[1]);
        }
        final OffsetDateTime ck = cutKo;
        final long ci = cutId;
        Predicate<Rand> test = r -> r.kickoff().isAfter(ck) || (r.kickoff().isEqual(ck) && r.id() >= ci);
        long meciuriTest = ord.stream().filter(e -> e.getValue().isAfter(ck)
                || (e.getValue().isEqual(ck) && e.getKey() >= ci)).count();

        Comparator<String> dupaOrdine = Comparator.comparing(ordine::get);
        StringBuilder sb = new StringBuilder();
        sb.append("CAT A NIMERIT — procentul AFISAT pe pagina Piete (model + AjustarePiete), numaratoare mod ")
                .append(MOD_NUMARATOARE).append('\n');
        sb.append(String.format(Locale.ROOT, "perioada: %s .. %s | meciuri evaluate: %d | pariuri (piata x linie x meci): %d%n",
                ord.get(0).getValue().toLocalDate(), ord.get(ord.size() - 1).getValue().toLocalDate(), ord.size(),
                randuri.size()));
        sb.append(String.format(Locale.ROOT, "TEST = de la %s (fixture %d): %d meciuri, %d pariuri%n%n", ck, ci, meciuriTest,
                randuri.stream().filter(test).count()));

        for (String scop : new String[]{"TOT", "TEST"}) {
            List<Rand> set = scop.equals("TEST") ? randuri.stream().filter(test).toList() : randuri;
            sb.append("==================== ").append(scop).append(" ====================\n\n");

            sb.append("1. PER PIATA+LINIE (toate procentele afisate)\n");
            sb.append(String.format(Locale.ROOT, "%-30s %6s %8s %8s %7s%n", "piata", "n", "prezis", "real", "dif"));
            Map<String, Acc> pePiata = new TreeMap<>(dupaOrdine);
            set.forEach(r -> pePiata.computeIfAbsent(r.cheie(), x -> new Acc()).add(r.p(), r.y()));
            pePiata.forEach((k, a) -> sb.append(String.format(Locale.ROOT, "%-30s %6d %7.1f%% %7.1f%% %+6.1f%n",
                    k, a.n, a.prezis(), a.real(), a.dif())));

            sb.append("\n2. PARIURI INCREZATOARE (procent afisat >= prag)\n");
            for (double prag : PRAGURI) {
                Acc tot = new Acc();
                Map<String, Acc> pe = new TreeMap<>(dupaOrdine);
                for (Rand r : set) {
                    if (r.p() >= prag) {
                        tot.add(r.p(), r.y());
                        pe.computeIfAbsent(r.cheie(), x -> new Acc()).add(r.p(), r.y());
                    }
                }
                sb.append(String.format(Locale.ROOT, "-- >= %.0f%%: TOTAL n=%d promis %.1f%% iesit %.1f%% dif %+.1f%n",
                        100 * prag, tot.n, tot.n > 0 ? tot.prezis() : 0, tot.n > 0 ? tot.real() : 0,
                        tot.n > 0 ? tot.dif() : 0));
                pe.forEach((k, a) -> sb.append(String.format(Locale.ROOT, "   %-30s %6d %7.1f%% %7.1f%% %+6.1f%n",
                        k, a.n, a.prezis(), a.real(), a.dif())));
            }

            sb.append(String.format(Locale.ROOT, "%n3. CLASAMENT (pariuri cu afisat >= 70%%, minim %d), dupa rata reala%n",
                    MIN_CLASAMENT));
            Map<String, Acc> p70 = new HashMap<>();
            set.stream().filter(r -> r.p() >= 0.7)
                    .forEach(r -> p70.computeIfAbsent(r.cheie(), x -> new Acc()).add(r.p(), r.y()));
            List<Map.Entry<String, Acc>> eligibile = p70.entrySet().stream().filter(e -> e.getValue().n >= MIN_CLASAMENT)
                    .sorted(Comparator.comparingDouble((Map.Entry<String, Acc> e) -> e.getValue().real()).reversed())
                    .toList();
            String cap = String.format(Locale.ROOT, "%-30s %6s %8s %8s %7s %6s %9s %9s%n", "piata", "n", "prezis",
                    "real", "dif", "cota", "profit", "profitEx");
            sb.append(cap);
            eligibile.stream().limit(15).forEach(e -> sb.append(clasament(e)));
            sb.append("   cele mai slabe (dupa dif real-prezis):\n").append(cap);
            eligibile.stream().sorted(Comparator.comparingDouble(e -> e.getValue().dif())).limit(10)
                    .forEach(e -> sb.append(clasament(e)));
            sb.append("   (profit = real x 1/p_mediu - 1; profitEx = media(y/p) - 1, ambele la cota corecta, orientativ)\n");

            sb.append("\n4. CALIBRARE PE BENZI (toate pietele)\n");
            sb.append(String.format(Locale.ROOT, "%-10s %7s %8s %8s %7s%n", "banda", "n", "prezis", "real", "dif"));
            for (double[] b : BENZI) {
                Acc a = new Acc();
                set.stream().filter(r -> r.p() >= b[0] && r.p() < b[1]).forEach(r -> a.add(r.p(), r.y()));
                sb.append(String.format(Locale.ROOT, "%3.0f-%3.0f%%   %7d %7.1f%% %7.1f%% %+6.1f%n", 100 * b[0],
                        Math.min(100, 100 * b[1]), a.n, a.n > 0 ? a.prezis() : 0, a.n > 0 ? a.real() : 0,
                        a.n > 0 ? a.dif() : 0));
            }
            sb.append('\n');
        }
        scrieRaportEgal(sb);

        Path out = Path.of(System.getenv().getOrDefault("GOLSTAT_BACKTEST_OUT", "build/cat-a-nimerit.txt"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sb.toString());
    }

    private static String clasament(Map.Entry<String, Acc> e) {
        Acc a = e.getValue();
        return String.format(Locale.ROOT, "%-30s %6d %7.1f%% %7.1f%% %+6.1f %6.2f %+8.1f%% %+8.1f%%%n", e.getKey(), a.n,
                a.prezis(), a.real(), a.dif(), a.cotaEchiv(), a.profit(), a.profitExact());
    }

    // ---------------- incarcare (ca BacktestVariante2Test, plus faulturi) ----------------

    private static Connection conexiune() throws Exception {
        String url = System.getenv().getOrDefault("GOLSTAT_BACKTEST_URL",
                "jdbc:mysql://localhost:3306/golstat_bzz?serverTimezone=UTC");
        return DriverManager.getConnection(url, "golstat", "golstat");
    }

    private List<Meci> incarca(Connection c) throws Exception {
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

        String sql = """
                select f.id, f.league_id, f.season_year, f.kickoff, f.home_team_id, f.away_team_id, f.status_short,
                       f.referee, f.goals_home, f.goals_away, f.score_ft_home, f.score_ft_away,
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
                h != null ? StatsHistoryService.totalCartonase(h) : null,
                a != null ? StatsHistoryService.totalCartonase(a) : null,
                h != null ? h.getFouls() : null, a != null ? a.getFouls() : null,
                cornereRepriza(r, f.getHomeTeamId(), 1), cornereRepriza(r, f.getAwayTeamId(), 1),
                cornereRepriza(r, f.getHomeTeamId(), 2), cornereRepriza(r, f.getAwayTeamId(), 2));
    }

    private static Integer cornereRepriza(Map<String, FixtureTeamHalfStats> r, long echipa, int repriza) {
        FixtureTeamHalfStats h = r.get(echipa + ":" + repriza);
        return h != null ? h.getCornerKicks() : null;
    }

    private static int nz(Integer v) {
        return v != null ? v : 0;
    }
}
