package ro.golstat.api.numaratoare;

import ro.golstat.api.numaratoare.MeciNumarat.Vedere;
import ro.golstat.api.piete.CodPiata;

import java.util.EnumMap;
import java.util.Map;

/**
 * Pariul fiecarei piete ca predicat pe un meci trecut, din perspectiva echipei-SUBIECT ({@link Latura}):
 * gazdele la pietele de meci si de gazde, oaspetii la cele de oaspeti. {@code null} = meciul n-are datele pietei.
 */
public final class PieteNumarate {

    public enum Latura { MECI, GAZDE, OASPETI }

    @FunctionalInterface
    public interface Pariu {
        Boolean iese(Vedere v, double linie);
    }

    public record Definitie(Latura latura, Pariu pariu) {
    }

    private static final Map<CodPiata, Definitie> DEFINITII = new EnumMap<>(CodPiata.class);

    static {
        meci(CodPiata.GOLURI_PESTE, (v, l) -> peste(v.gS(), v.gO(), l));
        meci(CodPiata.GOLURI_SUB, (v, l) -> nu(peste(v.gS(), v.gO(), l)));
        meci(CodPiata.GG, (v, l) -> v.gS() == null || v.gO() == null ? null : v.gS() > 0 && v.gO() > 0);
        meci(CodPiata.NG, (v, l) -> v.gS() == null || v.gO() == null ? null : !(v.gS() > 0 && v.gO() > 0));
        meci(CodPiata.CORNERE_PESTE, (v, l) -> peste(v.corS(), v.corO(), l));
        meci(CodPiata.FAULTURI_PESTE, (v, l) -> peste(v.fauS(), v.fauO(), l));
        meci(CodPiata.CARTONASE_PESTE, (v, l) -> peste(v.cartS(), v.cartO(), l));
        echipa(CodPiata.GOLURI_GAZDE_PESTE, CodPiata.GOLURI_OASPETI_PESTE, (v, l) -> peste(v.gS(), 0, l));
        echipa(CodPiata.CORNERE_GAZDE_PESTE, CodPiata.CORNERE_OASPETI_PESTE, (v, l) -> peste(v.corS(), 0, l));
        echipa(CodPiata.CARTONASE_GAZDE_PESTE, CodPiata.CARTONASE_OASPETI_PESTE, (v, l) -> peste(v.cartS(), 0, l));
        meci(CodPiata.CORNERE_REPRIZA1_PESTE, (v, l) -> peste(v.cor1S(), v.cor1O(), l));
        meci(CodPiata.CORNERE_REPRIZA2_PESTE, (v, l) -> peste(v.cor2S(), v.cor2O(), l));
        meci(CodPiata.CORNERE_REPRIZA1_SUB, (v, l) -> nu(peste(v.cor1S(), v.cor1O(), l)));
        meci(CodPiata.CORNERE_REPRIZA2_SUB, (v, l) -> nu(peste(v.cor2S(), v.cor2O(), l)));
        meci(CodPiata.GOLURI_REPRIZA1_PESTE, (v, l) -> peste(v.htS(), v.htO(), l));
        meci(CodPiata.GOLURI_REPRIZA2_PESTE, (v, l) -> peste(repriza2(v.gS(), v.htS()), repriza2(v.gO(), v.htO()), l));
        meci(CodPiata.PAUZA_SAU_FINAL_EGAL, (v, l) -> pauzaSauFinalEgal(v.htS(), v.htO(), v.gS(), v.gO()));
    }

    /** Fara scor la pauza conteaza doar un final egal; un final decis fara pauza cunoscuta e necunoscut. */
    public static Boolean pauzaSauFinalEgal(Integer htS, Integer htO, Integer gS, Integer gO) {
        if (gS == null || gO == null) {
            return null;
        }
        if (gS.equals(gO)) {
            return true;
        }
        return htS == null || htO == null ? null : htS.equals(htO);
    }

    private PieteNumarate() {
    }

    /** {@code null} pentru o piata fara regula de numarare. */
    public static Definitie definitie(CodPiata cod) {
        return DEFINITII.get(cod);
    }

    /** Pariul pe meciul {@code m}, vazut de echipa-subiect a pietei. */
    public static Boolean pariu(CodPiata cod, double linie, MeciNumarat m) {
        Definitie d = DEFINITII.get(cod);
        if (d == null) {
            return null;
        }
        return d.pariu().iese(m.vedere(d.latura() == Latura.OASPETI ? m.oaspeti() : m.gazde()), linie);
    }

    private static void meci(CodPiata cod, Pariu p) {
        DEFINITII.put(cod, new Definitie(Latura.MECI, p));
    }

    private static void echipa(CodPiata gazde, CodPiata oaspeti, Pariu p) {
        DEFINITII.put(gazde, new Definitie(Latura.GAZDE, p));
        DEFINITII.put(oaspeti, new Definitie(Latura.OASPETI, p));
    }

    private static Boolean peste(Integer a, Integer b, double linie) {
        return a == null || b == null ? null : a + b > linie;
    }

    private static Boolean nu(Boolean b) {
        return b == null ? null : !b;
    }

    private static Integer repriza2(Integer ft, Integer ht) {
        return ft == null || ht == null ? null : ft - ht;
    }
}
