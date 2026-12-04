package ro.golstat.stats.goals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalibrareGoluriTest {

    private static final double EPS = 1e-12;

    @Test
    void identitate_cuA1B0() {
        assertEquals(0.37, new CalibrareGoluri.Platt(1, 0).aplica(0.37), EPS);
    }

    @Test
    void exempleNumerice() {
        // logit(0.8) = ln 4; 0.5·ln 4 = ln 2 → σ(ln 2) = 2/3
        assertEquals(2.0 / 3, new CalibrareGoluri.Platt(0.5, 0).aplica(0.8), EPS);
        // logit(0.5) = 0 → σ(ln 2) = 2/3
        assertEquals(2.0 / 3, new CalibrareGoluri.Platt(1, Math.log(2)).aplica(0.5), EPS);
    }

    @Test
    void extremeleSeTaie_logitFinit() {
        double p = new CalibrareGoluri.Platt(1, 0).aplica(0.0);
        assertEquals(1e-4, p, 1e-9);
        assertEquals(1 - 1e-4, new CalibrareGoluri.Platt(1, 0).aplica(1.0), 1e-9);
    }

    @Test
    void fiecareLinieMonotonaInP() {
        for (int k = 0; k < CalibrareGoluri.LINII_CALIBRATE; k++) {
            double prev = -1;
            for (double p = 0.01; p < 1; p += 0.01) {
                double c = CalibrareGoluri.peste(k, p);
                assertTrue(c > prev);
                prev = c;
            }
        }
    }
}
