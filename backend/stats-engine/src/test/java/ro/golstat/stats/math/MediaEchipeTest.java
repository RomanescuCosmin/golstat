package ro.golstat.stats.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MediaEchipeTest {

    private static final double EPS = 1e-12;

    @Test
    void mediaDintreFacuteSiPrimiteleAdversarului() {
        assertEquals(5.5, MediaEchipe.din(6.0, 7, 5.0, 7), EPS);
    }

    @Test
    void oFereastraGoala_ramaneCealalta() {
        assertEquals(6.0, MediaEchipe.din(6.0, 7, 0, 0), EPS);
        assertEquals(5.0, MediaEchipe.din(0, 0, 5.0, 3), EPS);
        assertEquals(0.0, MediaEchipe.din(0, 0, 0, 0), EPS);
    }
}
