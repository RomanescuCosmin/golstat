package ro.golstat.api.numaratoare;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PieteNumarateTest {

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
