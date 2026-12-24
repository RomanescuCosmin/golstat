package ro.golstat.api.numaratoare;

import ro.golstat.api.numaratoare.MeciNumarat.Vedere;
import ro.golstat.api.numaratoare.PieteNumarate.Definitie;
import ro.golstat.api.numaratoare.PieteNumarate.Latura;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.stats.numaratoare.Numaratoare;
import ro.golstat.stats.numaratoare.Numaratoare.Rezultat;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Numaratoarea unui meci pe orice piata: GA/GT din istoricul gazdelor, OD/OT din al oaspetilor, ambele doar din
 * liga si sezonul meciului, cele mai noi primele. Pietele de echipa: in GA/GT ce a OBTINUT echipa-subiect, in
 * OD/OT ce a PRIMIT adversarul ei (si invers la pietele oaspetilor). Exceptie: cartonasele pe echipa se numara
 * doar pe meciurile echipei-subiect.
 */
public final class NumaratoareMeci {

    public record Cheie(CodPiata piata, Double linie) {
    }

    private final Numaratoare.Mod mod;
    private final long gazde;
    private final long oaspeti;
    private final List<MeciNumarat> istoricGazde;
    private final List<MeciNumarat> istoricOaspeti;
    private final RataLigii rataLigii;
    private final Map<Cheie, Rezultat> cache = new HashMap<>();

    /** Regula initiala pe patru seturi — folosita de backtest-uri. */
    public NumaratoareMeci(long gazde, long oaspeti, List<MeciNumarat> istoricGazde,
                           List<MeciNumarat> istoricOaspeti, RataLigii rataLigii) {
        this(gazde, oaspeti, istoricGazde, istoricOaspeti, rataLigii, Numaratoare.Mod.PATRU_SETURI);
    }

    /** Modul numaratorii dupa filtrul ales: „Toate meciurile” = GT + OT; altfel acasa / deplasare = GA + OD. */
    public static Numaratoare.Mod mod(boolean faraLocatie) {
        return faraLocatie ? Numaratoare.Mod.GENERAL : Numaratoare.Mod.LOCATIE;
    }

    public NumaratoareMeci(long gazde, long oaspeti, List<MeciNumarat> istoricGazde,
                           List<MeciNumarat> istoricOaspeti, RataLigii rataLigii, Numaratoare.Mod mod) {
        this.mod = mod;
        this.gazde = gazde;
        this.oaspeti = oaspeti;
        this.istoricGazde = istoricGazde;
        this.istoricOaspeti = istoricOaspeti;
        this.rataLigii = rataLigii != null ? rataLigii : RataLigii.goala();
    }

    /** {@code null} pentru o piata fara regula de numarare. */
    public Rezultat rezultat(CodPiata cod, Double linie) {
        Definitie d = PieteNumarate.definitie(cod);
        if (d == null) {
            return null;
        }
        return cache.computeIfAbsent(new Cheie(cod, linie), k -> numara(d, linie != null ? linie : 0));
    }

    /**
     * Golurile totale ale meciurilor pe care le numara pietele de goluri pentru gazde (GA, la „Toate meciurile” GT)
     * sau oaspeti (OD / OT): primele {@value Numaratoare#FEREASTRA} cu scor, cele mai noi primele.
     */
    public List<Integer> totaluriGoluri(boolean pentruGazde) {
        long echipa = pentruGazde ? gazde : oaspeti;
        List<MeciNumarat> istoric = pentruGazde ? istoricGazde : istoricOaspeti;
        return istoric.stream()
                .filter(m -> mod == Numaratoare.Mod.GENERAL || (pentruGazde ? m.gazde() : m.oaspeti()) == echipa)
                .map(m -> m.vedere(echipa))
                .filter(v -> v.gS() != null && v.gO() != null)
                .limit(Numaratoare.FEREASTRA)
                .map(v -> v.gS() + v.gO())
                .toList();
    }

    public Double rataLigii(CodPiata cod, Double linie) {
        return rataLigii.rata(cod, linie);
    }

    private Rezultat numara(Definitie d, double linie) {
        long subiect = d.latura() == Latura.OASPETI ? oaspeti : gazde;
        Set<Numaratoare.Set> seturi = !d.doarEchipa() ? EnumSet.allOf(Numaratoare.Set.class)
                : d.latura() == Latura.OASPETI ? EnumSet.of(Numaratoare.Set.OD, Numaratoare.Set.OT)
                : EnumSet.of(Numaratoare.Set.GA, Numaratoare.Set.GT);
        return Numaratoare.numara(mod, seturi,
                orientate(istoricGazde.stream().filter(m -> m.gazde() == gazde).toList(), gazde, subiect),
                orientate(istoricGazde, gazde, subiect),
                orientate(istoricOaspeti.stream().filter(m -> m.oaspeti() == oaspeti).toList(), oaspeti, subiect),
                orientate(istoricOaspeti, oaspeti, subiect),
                v -> d.pariu().iese(v, linie));
    }

    private static List<Vedere> orientate(List<MeciNumarat> meciuri, long proprietar, long subiect) {
        return meciuri.stream().map(m -> {
            Vedere v = m.vedere(proprietar);
            return proprietar == subiect ? v : v.intoarsa();
        }).toList();
    }
}
