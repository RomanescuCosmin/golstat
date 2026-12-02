package ro.golstat.stats.numaratoare;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.numaratoare.BlendNumaratoare.Tip;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlendNumaratoareTest {

    @Test
    void c10_rataLigiiValoreazaCatZeceMeciuri() {
        // (19 + 10·0.5) / (24 + 10) = 24/34
        assertEquals(24.0 / 34, BlendNumaratoare.c10(19, 24, 0.5), 1e-12);
        assertEquals(0.42, BlendNumaratoare.c10(0, 0, 0.42), 1e-12, "fara meciuri ramane rata ligii");
    }

    @Test
    void ponderileAprobate() {
        double c10 = BlendNumaratoare.c10(19, 24, 0.5);
        assertEquals(0.75 * 0.6 + 0.25 * c10, BlendNumaratoare.aplica(Tip.CORNERE_GAZDE, 0.6, 19, 24, 0.5), 1e-12);
        assertEquals(0.75 * 0.6 + 0.25 * c10, BlendNumaratoare.aplica(Tip.CORNERE_OASPETI, 0.6, 19, 24, 0.5), 1e-12);
        assertEquals(0.75 * 0.6 + 0.25 * c10, BlendNumaratoare.aplica(Tip.CARTONASE_TOTAL, 0.6, 19, 24, 0.5), 1e-12);
    }

    @Test
    void exempluNumeric() {
        // model 0.80, numaratoare 7/14, liga 0.40 → C10 = (7+4)/24 = 0.458333…; gazde: 0.6 + 0.114583… = 0.714583…
        assertEquals(0.7145833333, BlendNumaratoare.aplica(Tip.CORNERE_GAZDE, 0.80, 7, 14, 0.40), 1e-9);
        assertEquals(0.7145833333, BlendNumaratoare.aplica(Tip.CORNERE_OASPETI, 0.80, 7, 14, 0.40), 1e-9);
    }

    @Test
    void faraRataLigii_numaratoareaPura() {
        // model 0.80, numaratoare 7/14 = 0.5 → 0.75·0.80 + 0.25·0.5 = 0.725
        assertEquals(0.725, BlendNumaratoare.aplica(Tip.CORNERE_GAZDE, 0.80, 7, 14), 1e-12);
        assertEquals(0.80, BlendNumaratoare.aplica(Tip.CARTONASE_TOTAL, 0.80, 0, 0), 1e-12, "fara meciuri ramane modelul");
    }
}
