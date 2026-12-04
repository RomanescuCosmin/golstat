package ro.golstat.stats.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttackDefenceTest {

    @Test
    void factor_shrinksEachRatioTowardOneWithK() {
        // medie 5, echipa bate 7 (n=7), adversarul primeste 6 (n=7), K=15:
        // (7·1.4 + 15)/22 × (7·1.2 + 15)/22 = 1.127273 × 1.063636 = 1.199008
        assertEquals(1.199008, AttackDefence.factor(5, 7, 7, 6, 7, 15), 1e-6);
    }

    @Test
    void factor_largerKMeansCloserToLeague() {
        // K=3: (7·1.4+3)/10 × (7·1.2+3)/10 = 1.28 × 1.14 = 1.4592
        double k3 = AttackDefence.factor(5, 7, 7, 6, 7, 3);
        assertEquals(1.4592, k3, 1e-9);
        assertTrue(AttackDefence.factor(5, 7, 7, 6, 7, 15) < k3);
    }

    @Test
    void aditiv_poolsBothWindowsWithKLeagueMatches() {
        // (7·7 + 7·6 + 20·5) / (7 + 7 + 20) = 191 / 34 = 5.617647
        assertEquals(5.617647, AttackDefence.aditiv(5, 7, 7, 6, 7, 20), 1e-6);
    }

    @Test
    void aditiv_unevenWindows_weightEachBySize() {
        // (3·8 + 7·4 + 15·5) / 25 = 127 / 25 = 5.08
        assertEquals(5.08, AttackDefence.aditiv(5, 8, 3, 4, 7, 15), 1e-12);
    }

    @Test
    void aditiv_withoutHistory_isLeagueAverage() {
        assertEquals(5.0, AttackDefence.aditiv(5, 0, 0, 0, 0, 15), 1e-12);
        assertEquals(5.0, AttackDefence.aditiv(5, 0, 0, 0, 0, 0), 1e-12);
    }
}
