package ro.golstat.stats.counts;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DispersieMomenteTest {

    @Test
    void methodOfMoments_knownExample() {
        // λ = {2, 4}, y = {0, 8}: Σλ = 6, Σλ² = 20, Σ(y−λ)² = 4 + 16 = 20 ⇒ r = 20 / (20 − 6) = 1.428571
        DispersieMomente d = new DispersieMomente();
        d.adauga(2, 0);
        d.adauga(4, 8);
        assertEquals(2, d.n());
        assertEquals(20.0 / 14.0, d.r(), 1e-12);
    }

    @Test
    void moderateOverDispersion() {
        // λ = 10 de 4 ori, y = {6, 14, 7, 13}: Σλ = 40, Σλ² = 400, Σ(y−λ)² = 16+16+9+9 = 50 ⇒ r = 400 / 10 = 40
        DispersieMomente d = new DispersieMomente();
        for (int y : new int[]{6, 14, 7, 13}) {
            d.adauga(10, y);
        }
        assertEquals(40.0, d.r(), 1e-12);
    }

    @Test
    void noOverDispersion_fallsOnMaximum() {
        DispersieMomente d = new DispersieMomente();
        d.adauga(5, 5);
        d.adauga(5, 6);
        assertEquals(DispersieMomente.R_MAX, d.r(), 1e-12);
    }

    @Test
    void extremeOverDispersion_clampedToMinimum() {
        // Σλ² = 1, Σ(y−λ)² − Σλ = 16 − 1 = 15 ⇒ 0.067 → 1
        DispersieMomente d = new DispersieMomente();
        d.adauga(1, 5);
        assertEquals(DispersieMomente.R_MIN, d.r(), 1e-12);
    }
}
