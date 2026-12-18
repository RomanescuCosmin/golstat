package ro.golstat.api.numaratoare;

import ro.golstat.api.numaratoare.MeciNumarat.Vedere;
import ro.golstat.api.piete.CodPiata;

import java.util.EnumMap;
import java.util.List;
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

    /** {@code doarEchipa}: se numara doar meciurile echipei-subiect, fara ale adversarului din meciul analizat. */
    public record Definitie(Latura latura, Pariu pariu, boolean doarEchipa) {
    }

    /** Decizia utilizatorului (2026-12-12): fiecare echipa doar pe meciurile ei, procentul = numaratoarea. */
    public static final List<CodPiata> ORICARE_REPRIZA = List.of(CodPiata.ORICARE_REPRIZA_GAZDE,
            CodPiata.ORICARE_REPRIZA_EGAL_GAZDE, CodPiata.ORICARE_REPRIZA_OASPETI,
            CodPiata.ORICARE_REPRIZA_EGAL_OASPETI);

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
        // decizia utilizatorului (2026-12-12): cartonasele unei echipe se numara doar pe meciurile ei
        echipa(CodPiata.CARTONASE_GAZDE_PESTE, CodPiata.CARTONASE_OASPETI_PESTE, (v, l) -> peste(v.cartS(), 0, l), true);
        meci(CodPiata.CORNERE_REPRIZA1_PESTE, (v, l) -> peste(v.cor1S(), v.cor1O(), l));
        meci(CodPiata.CORNERE_REPRIZA2_PESTE, (v, l) -> peste(v.cor2S(), v.cor2O(), l));
        meci(CodPiata.CORNERE_REPRIZA1_SUB, (v, l) -> nu(peste(v.cor1S(), v.cor1O(), l)));
        meci(CodPiata.CORNERE_REPRIZA2_SUB, (v, l) -> nu(peste(v.cor2S(), v.cor2O(), l)));
        meci(CodPiata.GOLURI_REPRIZA1_PESTE, (v, l) -> peste(v.htS(), v.htO(), l));
        meci(CodPiata.GOLURI_REPRIZA2_PESTE, (v, l) -> peste(repriza2(v.gS(), v.htS()), repriza2(v.gO(), v.htO()), l));
        meci(CodPiata.PAUZA_SAU_FINAL_EGAL, (v, l) -> pauzaSauFinalEgal(v.htS(), v.htO(), v.gS(), v.gO()));
        echipa(CodPiata.ORICARE_REPRIZA_GAZDE, CodPiata.ORICARE_REPRIZA_OASPETI,
                (v, l) -> oricareRepriza(v.htS(), v.htO(), v.gS(), v.gO(), 1), true);
        echipa(CodPiata.ORICARE_REPRIZA_EGAL_GAZDE, CodPiata.ORICARE_REPRIZA_EGAL_OASPETI,
                (v, l) -> oricareRepriza(v.htS(), v.htO(), v.gS(), v.gO(), 0), true);
    }

    /**
     * Rezultatul ({@code semn}: 1 = castiga subiectul, 0 = egal, −1 = castiga adversarul) a iesit in cel putin
     * una dintre reprize, fiecare cu scorul ei. Fara scor la pauza e necunoscut.
     */
    public static Boolean oricareRepriza(Integer htS, Integer htO, Integer gS, Integer gO, int semn) {
        if (htS == null || htO == null || gS == null || gO == null) {
            return null;
        }
        return Integer.signum(htS - htO) == semn || Integer.signum((gS - htS) - (gO - htO)) == semn;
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
        DEFINITII.put(cod, new Definitie(Latura.MECI, p, false));
    }

    private static void echipa(CodPiata gazde, CodPiata oaspeti, Pariu p) {
        echipa(gazde, oaspeti, p, false);
    }

    private static void echipa(CodPiata gazde, CodPiata oaspeti, Pariu p, boolean doarEchipa) {
        DEFINITII.put(gazde, new Definitie(Latura.GAZDE, p, doarEchipa));
        DEFINITII.put(oaspeti, new Definitie(Latura.OASPETI, p, doarEchipa));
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
