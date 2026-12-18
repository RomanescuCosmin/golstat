package ro.golstat.stats.numaratoare;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Function;

/**
 * Regula NUMARATOARE a utilizatorului: patru seturi de cate cel mult {@value #FEREASTRA} meciuri — GA (gazdele
 * acasa), GT (gazdele, toate), OD (oaspetii in deplasare), OT (oaspetii, toate) — si procentul = reusite / meciuri
 * pe toate cele patru. Selectia meciurilor (aceeasi liga si acelasi sezon, inainte de kickoff, cele mai noi
 * primele) si orientarea lor (ce a obtinut / ce a primit echipa) le face apelantul; aici se sar meciurile fara
 * datele pietei ({@code reusita} intoarce {@code null}) si se iau urmatoarele.
 */
public final class Numaratoare {

    public static final int FEREASTRA = 7;
    /** „Cel putin 5 din 7” pe fiecare set; la seturi incomplete se compara rata. */
    public static final int MIN_REUSITE = 5;
    /** Peste atata (fractie) intre procentul afisat si numaratoare → avertisment. */
    public static final double DIVERGENTA_MAXIMA = 0.15;

    private static final double EPS = 1e-9;

    public enum Set { GA, GT, OD, OT }

    /**
     * Ce seturi intra in numaratoare, dupa filtrul ales de utilizator: LOCATIE = GA + OD (acasa / deplasare),
     * GENERAL = GT + OT (toate meciurile). PATRU_SETURI = regula initiala din backtest-uri (GA, GT, OD, OT).
     */
    public enum Mod { LOCATIE, GENERAL, PATRU_SETURI }

    public enum Avertisment { SET_INCOMPLET, SUB_5_DIN_7, DIVERGENTA_MODEL, FARA_MECIURI }

    public record RezultatSet(Set set, int reusite, int total) {
    }

    /** {@code seturi}: doar seturile modului, in ordinea GA, GT, OD, OT. */
    public record Rezultat(List<RezultatSet> seturi, int reusite, int total,
                           java.util.Set<Avertisment> avertismente) {

        public Rezultat {
            seturi = List.copyOf(seturi);
            avertismente = avertismente.isEmpty()
                    ? java.util.Set.of() : java.util.Collections.unmodifiableSet(EnumSet.copyOf(avertismente));
        }

        /** {@code null} cand nu exista niciun meci cu datele pietei. */
        public Double procent() {
            return total > 0 ? (double) reusite / total : null;
        }

        /** {@code null} daca setul nu face parte din modul numaratorii. */
        public RezultatSet set(Set s) {
            return seturi.stream().filter(x -> x.set() == s).findFirst().orElse(null);
        }

        /** Cel mai mic set — pentru „esantion de 3 meciuri”. */
        public int esantionMinim() {
            return seturi.stream().mapToInt(RezultatSet::total).min().orElse(0);
        }
    }

    private Numaratoare() {
    }

    /**
     * @param ga,gt,od,ot meciurile fiecarui set, deja orientate spre echipa-subiect, cele mai noi primele
     * @param reusita     {@code true}/{@code false} = pariul a iesit / nu; {@code null} = meciul n-are datele pietei
     */
    public static <T> Rezultat numara(List<T> ga, List<T> gt, List<T> od, List<T> ot,
                                      Function<? super T, Boolean> reusita) {
        return numara(Mod.PATRU_SETURI, ga, gt, od, ot, reusita);
    }

    /** Ca mai sus, dar intra in numaratoare doar seturile modului (LOCATIE: GA + OD, GENERAL: GT + OT). */
    public static <T> Rezultat numara(Mod mod, List<T> ga, List<T> gt, List<T> od, List<T> ot,
                                      Function<? super T, Boolean> reusita) {
        return numara(mod, EnumSet.allOf(Set.class), ga, gt, od, ot, reusita);
    }

    /** Ca mai sus, dar din seturile modului raman doar cele {@code permise} (ex. GA/GT = doar meciurile gazdelor). */
    public static <T> Rezultat numara(Mod mod, java.util.Set<Set> permise, List<T> ga, List<T> gt, List<T> od,
                                      List<T> ot, Function<? super T, Boolean> reusita) {
        List<RezultatSet> seturi = new ArrayList<>(4);
        if (mod != Mod.GENERAL && permise.contains(Set.GA)) {
            seturi.add(set(Set.GA, ga, reusita));
        }
        if (mod != Mod.LOCATIE && permise.contains(Set.GT)) {
            seturi.add(set(Set.GT, gt, reusita));
        }
        if (mod != Mod.GENERAL && permise.contains(Set.OD)) {
            seturi.add(set(Set.OD, od, reusita));
        }
        if (mod != Mod.LOCATIE && permise.contains(Set.OT)) {
            seturi.add(set(Set.OT, ot, reusita));
        }
        int reusite = 0;
        int total = 0;
        EnumSet<Avertisment> avertismente = EnumSet.noneOf(Avertisment.class);
        for (RezultatSet s : seturi) {
            reusite += s.reusite();
            total += s.total();
            if (s.total() < FEREASTRA) {
                avertismente.add(Avertisment.SET_INCOMPLET);
            }
            if (s.total() > 0 && s.reusite() * FEREASTRA < MIN_REUSITE * s.total()) {
                avertismente.add(Avertisment.SUB_5_DIN_7);
            }
        }
        if (total == 0) {
            avertismente.add(Avertisment.FARA_MECIURI);
        }
        return new Rezultat(seturi, reusite, total, avertismente);
    }

    /** Adauga {@link Avertisment#DIVERGENTA_MODEL} cand procentul afisat se departeaza cu peste 15 puncte. */
    public static Rezultat cuModel(Rezultat r, double probabilitateAfisata) {
        Double procent = r.procent();
        if (procent == null || Math.abs(probabilitateAfisata - procent) <= DIVERGENTA_MAXIMA + EPS) {
            return r;
        }
        EnumSet<Avertisment> avertismente = r.avertismente().isEmpty()
                ? EnumSet.noneOf(Avertisment.class) : EnumSet.copyOf(r.avertismente());
        avertismente.add(Avertisment.DIVERGENTA_MODEL);
        return new Rezultat(r.seturi(), r.reusite(), r.total(), avertismente);
    }

    private static <T> RezultatSet set(Set set, List<T> meciuri, Function<? super T, Boolean> reusita) {
        int reusite = 0;
        int total = 0;
        for (T m : meciuri) {
            if (total == FEREASTRA) {
                break;
            }
            Boolean r = reusita.apply(m);
            if (r == null) {
                continue;
            }
            total++;
            reusite += r ? 1 : 0;
        }
        return new RezultatSet(set, reusite, total);
    }
}
