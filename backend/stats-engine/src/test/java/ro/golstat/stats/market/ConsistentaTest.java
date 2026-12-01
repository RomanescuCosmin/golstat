package ro.golstat.stats.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ConsistentaTest {

    @Test
    void plafon_submultimeaNuDepasesteMultimea() {
        assertEquals(0.80, Consistenta.plafon(0.85, 0.80), 1e-12);
        assertEquals(0.70, Consistenta.plafon(0.70, 0.80), 1e-12);
    }

    @Test
    void monoton_pesteNuCresteCuLinia() {
        assertArrayEquals(new double[]{0.9, 0.7, 0.7, 0.3}, Consistenta.monoton(new double[]{0.9, 0.7, 0.75, 0.3}), 1e-12);
        assertArrayEquals(new double[]{0.5, 0.5, 0.5}, Consistenta.monoton(new double[]{0.5, 0.6, 0.55}), 1e-12);
    }

    @Test
    void monoton_neatinsCandEsteDejaMonotonSiNuModificaIntrarea() {
        double[] in = {0.9, 0.6, 0.2};
        assertArrayEquals(in, Consistenta.monoton(in), 0);
        assertArrayEquals(new double[0], Consistenta.monoton(new double[0]), 0);
    }
}
