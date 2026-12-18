package ro.golstat.api.numaratoare;

import org.junit.jupiter.api.Test;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.stats.numaratoare.Numaratoare;
import ro.golstat.stats.numaratoare.Numaratoare.RezultatSet;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PieteNumarateTest {

    @Test
    void cartonaseleUneiEchipe_seNumaraDoarPeMeciurileEi() {
        // gazdele (1) acasa: 2 si 0 cartonase; oaspetii (2) in deplasare: 1 cartonas, adversarul lor 3
        NumaratoareMeci n = new NumaratoareMeci(1, 2,
                List.of(meci(10, 1, 5, 2, 4), meci(11, 1, 6, 0, 4)), List.of(meci(12, 7, 2, 3, 1)),
                null, Numaratoare.Mod.LOCATIE);

        assertEquals(List.of(new RezultatSet(Numaratoare.Set.GA, 1, 2)),
                n.rezultat(CodPiata.CARTONASE_GAZDE_PESTE, 0.5).seturi());
        assertEquals(List.of(new RezultatSet(Numaratoare.Set.OD, 1, 1)),
                n.rezultat(CodPiata.CARTONASE_OASPETI_PESTE, 0.5).seturi());
        assertEquals(3, n.rezultat(CodPiata.CARTONASE_PESTE, 3.5).total());
    }

    @Test
    void oricareRepriza_fiecareReprizaCuScorulEi() {
        // 1-0 la pauza, 1-1 la final: R1 gazde, R2 (0-1) oaspeti, nicio repriza egala
        assertEquals(true, PieteNumarate.oricareRepriza(1, 0, 1, 1, 1));
        assertEquals(true, PieteNumarate.oricareRepriza(1, 0, 1, 1, -1));
        assertEquals(false, PieteNumarate.oricareRepriza(1, 0, 1, 1, 0));
        // 1-0 la pauza, 2-1 la final: R2 e 1-1, deci egal
        assertEquals(true, PieteNumarate.oricareRepriza(1, 0, 2, 1, 0));
        assertEquals(false, PieteNumarate.oricareRepriza(1, 0, 2, 1, -1));
        assertNull(PieteNumarate.oricareRepriza(null, null, 2, 1, 1));
    }

    @Test
    void oricareRepriza_fiecareEchipaDoarPeMeciurileEi() {
        // gazdele (1) castiga R1 acasa; oaspetii (2) pierd R2 in deplasare, apoi castiga ambele reprize
        NumaratoareMeci n = new NumaratoareMeci(1, 2, List.of(scor(10, 1, 5, 1, 0, 1, 0)),
                List.of(scor(11, 6, 2, 0, 0, 1, 0), scor(12, 7, 2, 0, 1, 0, 2)), null, Numaratoare.Mod.LOCATIE);

        assertEquals(List.of(new RezultatSet(Numaratoare.Set.GA, 1, 1)),
                n.rezultat(CodPiata.ORICARE_REPRIZA_GAZDE, null).seturi());
        assertEquals(List.of(new RezultatSet(Numaratoare.Set.OD, 1, 2)),
                n.rezultat(CodPiata.ORICARE_REPRIZA_OASPETI, null).seturi());
        assertEquals(List.of(new RezultatSet(Numaratoare.Set.GA, 1, 1)),
                n.rezultat(CodPiata.ORICARE_REPRIZA_EGAL_GAZDE, null).seturi());
        assertEquals(List.of(new RezultatSet(Numaratoare.Set.OD, 1, 2)),
                n.rezultat(CodPiata.ORICARE_REPRIZA_EGAL_OASPETI, null).seturi());
    }

    private static MeciNumarat scor(long id, long gazde, long oaspeti, int htG, int htO, int gG, int gO) {
        return new MeciNumarat(id, null, gazde, oaspeti, gG, gO, htG, htO, null, null, null, null,
                null, null, null, null, null, null);
    }

    private static MeciNumarat meci(long id, long gazde, long oaspeti, int cartG, int cartO) {
        return new MeciNumarat(id, null, gazde, oaspeti, null, null, null, null, null, null, null, null,
                cartG, cartO, null, null, null, null);
    }

    @Test
    void pauzaSauFinalEgal() {
        assertEquals(true, PieteNumarate.pauzaSauFinalEgal(1, 1, 2, 1));
        assertEquals(true, PieteNumarate.pauzaSauFinalEgal(1, 0, 2, 2));
        assertEquals(false, PieteNumarate.pauzaSauFinalEgal(1, 0, 2, 1));
        assertEquals(true, PieteNumarate.pauzaSauFinalEgal(null, null, 1, 1));
        assertNull(PieteNumarate.pauzaSauFinalEgal(null, null, 2, 1));
        assertNull(PieteNumarate.pauzaSauFinalEgal(0, 0, null, null));
    }
}
