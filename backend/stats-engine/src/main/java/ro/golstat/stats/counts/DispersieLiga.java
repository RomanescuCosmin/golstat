package ro.golstat.stats.counts;

import ro.golstat.stats.counts.TeamCountModel.LambdaMeci;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Estimeaza dispersiile ({@link DispersiiCount}) pe fiecare liga, reluand cronologic meciurile jucate: pentru
 * fiecare meci de campionat se calculeaza λ-urile in forma clasica, ancorata pe liga (backtest 2026-12-01: aplicatia
 * nu mai foloseste media ligii in procente, dar r estimat pe reziduurile λ-urilor fara liga iese mult prea mic si
 * subestima cornerele cu pana la 19 puncte; liga ramane doar aici, pentru forma distributiei) (ultimele {@value #FEREASTRA} meciuri pe
 * locatie din ultimele {@value #ISTORIC} ale echipei, toate competitiile; media ligii+sezonului din meciurile
 * dinainte), apoi reziduul fata de valoarea reala intra in {@link DispersieMomente}. O liga cu sub
 * {@value #MIN_OBSERVATII} observatii cade pe estimarea globala, iar aceea pe {@link DispersiiCount#IMPLICITE}.
 */
public final class DispersieLiga {

    public static final int FEREASTRA = 7;
    public static final int ISTORIC = 40;
    public static final int MIN_OBSERVATII = 150;
    /** Mediile pe echipa folosite de aplicatie cand liga nu are inca meciuri (10 cornere, 4 cartonase / meci). */
    static final double MEDIE_CORNERE_IMPLICITA = 5.0;
    static final double MEDIE_CARTONASE_IMPLICITA = 2.0;

    /**
     * Un meci terminat. {@code evaluat} = meci de campionat (nu cupa / calificari) — doar acestea dau reziduuri;
     * toate meciurile intra insa in istoricul echipelor si in mediile ligii.
     */
    public record Meci(long id, Long liga, Integer sezon, long moment, long gazde, long oaspeti, boolean evaluat,
                       Integer cornereGazde, Integer cornereOaspeti,
                       Integer cartonaseGazde, Integer cartonaseOaspeti) {
    }

    public record Rezultat(Map<Long, DispersiiCount> peLiga, DispersiiCount global) {
        public DispersiiCount pentru(Long liga) {
            return liga == null ? global : peLiga.getOrDefault(liga, global);
        }
    }

    private enum Tip { CORNERE_ECHIPA, CORNERE_TOTAL, CARTONASE, CARTONASE_ECHIPA }

    private DispersieLiga() {
    }

    public static Rezultat estimeaza(List<Meci> meciuri) {
        List<Meci> ordonate = new ArrayList<>(meciuri);
        ordonate.sort(Comparator.comparingLong(Meci::moment).thenComparingLong(Meci::id));
        Map<Long, Deque<Meci>> istoric = new HashMap<>();
        Map<String, double[]> medii = new HashMap<>();
        Map<Long, DispersieMomente[]> peLiga = new HashMap<>();
        DispersieMomente[] global = acumulatori();

        int i = 0;
        while (i < ordonate.size()) {
            int j = i;
            while (j < ordonate.size() && ordonate.get(j).moment() == ordonate.get(i).moment()) {
                j++;
            }
            List<Meci> grup = ordonate.subList(i, j);
            for (Meci m : grup) {
                if (m.evaluat() && m.liga() != null && m.sezon() != null) {
                    reziduuri(m, istoric, medii.get(cheie(m)),
                            peLiga.computeIfAbsent(m.liga(), k -> acumulatori()), global);
                }
            }
            for (Meci m : grup) {
                adauga(istoric, m.gazde(), m);
                adauga(istoric, m.oaspeti(), m);
                if (m.liga() != null && m.sezon() != null) {
                    actualizeazaMedii(medii.computeIfAbsent(cheie(m), k -> new double[6]), m);
                }
            }
            i = j;
        }

        DispersiiCount dGlobal = dispersii(global, DispersiiCount.IMPLICITE);
        Map<Long, DispersiiCount> rezultat = new HashMap<>();
        peLiga.forEach((liga, acc) -> rezultat.put(liga, dispersii(acc, dGlobal)));
        return new Rezultat(Map.copyOf(rezultat), dGlobal);
    }

    private static void reziduuri(Meci m, Map<Long, Deque<Meci>> istoric, double[] medii,
                                  DispersieMomente[] liga, DispersieMomente[] global) {
        if (m.cornereGazde() != null && m.cornereOaspeti() != null) {
            double mG = medie(medii, 0, MEDIE_CORNERE_IMPLICITA);
            double mO = medie(medii, 1, MEDIE_CORNERE_IMPLICITA);
            EventCountStats g = forma(istoric, m.gazde(), true, Meci::cornereGazde, Meci::cornereOaspeti);
            EventCountStats o = forma(istoric, m.oaspeti(), false, Meci::cornereGazde, Meci::cornereOaspeti);
            LambdaMeci echipe = TeamCountModel.lambdas(mG, mO, g, o, TeamCountModel.Forma.MULTIPLICATIV, 15);
            adauga(liga, global, Tip.CORNERE_ECHIPA, echipe.gazde(), m.cornereGazde());
            adauga(liga, global, Tip.CORNERE_ECHIPA, echipe.oaspeti(), m.cornereOaspeti());
            adauga(liga, global, Tip.CORNERE_TOTAL, TeamCountModel.lambdas(mG, mO, g, o, TeamCountModel.Forma.ADITIV, 20).total(),
                    m.cornereGazde() + m.cornereOaspeti());
        }
        if (m.cartonaseGazde() != null && m.cartonaseOaspeti() != null) {
            double mG = medie(medii, 3, MEDIE_CARTONASE_IMPLICITA);
            double mO = medie(medii, 4, MEDIE_CARTONASE_IMPLICITA);
            LambdaMeci l = TeamCountModel.lambdas(mG, mO,
                    forma(istoric, m.gazde(), true, Meci::cartonaseGazde, Meci::cartonaseOaspeti),
                    forma(istoric, m.oaspeti(), false, Meci::cartonaseGazde, Meci::cartonaseOaspeti), TeamCountModel.Forma.ADITIV, 15);
            adauga(liga, global, Tip.CARTONASE, l.total(), m.cartonaseGazde() + m.cartonaseOaspeti());
            adauga(liga, global, Tip.CARTONASE_ECHIPA, l.gazde(), m.cartonaseGazde());
            adauga(liga, global, Tip.CARTONASE_ECHIPA, l.oaspeti(), m.cartonaseOaspeti());
        }
    }

    /** Ultimele {@value #FEREASTRA} meciuri pe locatie (cu date) din ultimele {@value #ISTORIC} ale echipei. */
    private static EventCountStats forma(Map<Long, Deque<Meci>> istoric, long echipa, boolean acasa,
                                         Function<Meci, Integer> gazde, Function<Meci, Integer> oaspeti) {
        Deque<Meci> meciuri = istoric.get(echipa);
        if (meciuri == null) {
            return new EventCountStats(0, 0, 0);
        }
        int n = 0;
        double facute = 0;
        double primite = 0;
        for (Iterator<Meci> it = meciuri.descendingIterator(); it.hasNext() && n < FEREASTRA; ) {
            Meci x = it.next();
            boolean eGazda = x.gazde() == echipa;
            Integer g = gazde.apply(x);
            Integer o = oaspeti.apply(x);
            if (eGazda != acasa || g == null || o == null) {
                continue;
            }
            facute += eGazda ? g : o;
            primite += eGazda ? o : g;
            n++;
        }
        return n == 0 ? new EventCountStats(0, 0, 0) : new EventCountStats(n, facute / n, primite / n);
    }

    private static void adauga(Map<Long, Deque<Meci>> istoric, long echipa, Meci m) {
        Deque<Meci> d = istoric.computeIfAbsent(echipa, k -> new ArrayDeque<>());
        d.addLast(m);
        if (d.size() > ISTORIC) {
            d.removeFirst();
        }
    }

    /** {@code [cornere gazde, cornere oaspeti, meciuri cu cornere, cartonase gazde, cartonase oaspeti, meciuri cu cartonase]}. */
    private static void actualizeazaMedii(double[] s, Meci m) {
        if (m.cornereGazde() != null && m.cornereOaspeti() != null) {
            s[0] += m.cornereGazde();
            s[1] += m.cornereOaspeti();
            s[2]++;
        }
        if (m.cartonaseGazde() != null && m.cartonaseOaspeti() != null) {
            s[3] += m.cartonaseGazde();
            s[4] += m.cartonaseOaspeti();
            s[5]++;
        }
    }

    private static double medie(double[] s, int index, double implicit) {
        int n = index < 3 ? 2 : 5;
        if (s == null || s[n] == 0 || s[index] <= 0) {
            return implicit;
        }
        return s[index] / s[n];
    }

    private static void adauga(DispersieMomente[] liga, DispersieMomente[] global, Tip tip, double lambda, int y) {
        liga[tip.ordinal()].adauga(lambda, y);
        global[tip.ordinal()].adauga(lambda, y);
    }

    private static DispersieMomente[] acumulatori() {
        DispersieMomente[] a = new DispersieMomente[Tip.values().length];
        for (int i = 0; i < a.length; i++) {
            a[i] = new DispersieMomente();
        }
        return a;
    }

    private static DispersiiCount dispersii(DispersieMomente[] a, DispersiiCount rezerva) {
        return new DispersiiCount(
                r(a[Tip.CORNERE_ECHIPA.ordinal()], rezerva.cornereEchipa()),
                r(a[Tip.CORNERE_TOTAL.ordinal()], rezerva.cornereTotal()),
                r(a[Tip.CARTONASE.ordinal()], rezerva.cartonase()),
                r(a[Tip.CARTONASE_ECHIPA.ordinal()], rezerva.cartonaseEchipa()));
    }

    private static double r(DispersieMomente a, double rezerva) {
        return a.n() >= MIN_OBSERVATII ? a.r() : rezerva;
    }

    private static String cheie(Meci m) {
        return m.liga() + ":" + m.sezon();
    }
}
