package ro.golstat.api.stats;

import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.stats.counts.DispersieLiga;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispersieLigaServiceTest {

    private static final OffsetDateTime KICKOFF = OffsetDateTime.of(2025, 9, 1, 18, 0, 0, 0, ZoneOffset.UTC);

    private static FixtureTeamStats stats(long echipa, Integer cornere, Integer cartonase, Integer galbene, Integer rosii) {
        FixtureTeamStats s = new FixtureTeamStats();
        s.setTeamId(echipa);
        s.setCornerKicks(cornere);
        s.setCartonase(cartonase);
        s.setYellowCards(galbene);
        s.setRedCards(rosii);
        return s;
    }

    @Test
    void meci_campionat_cuCartonaseDupaRegulaAplicatiei() {
        DispersieLiga.Meci m = DispersieLigaService.meci(1, 39L, 2025, KICKOFF, 10, 20, "Regular Season - 3", "League",
                Map.of(10L, stats(10, 6, 3, 2, 0), 20L, stats(20, 4, null, 2, 1)));

        assertTrue(m.evaluat());
        assertEquals(KICKOFF.toEpochSecond(), m.moment());
        assertEquals(6, m.cornereGazde());
        assertEquals(4, m.cornereOaspeti());
        // coloana cartonase cand exista, altfel galbene + rosii
        assertEquals(3, m.cartonaseGazde());
        assertEquals(3, m.cartonaseOaspeti());
    }

    @Test
    void meci_cupaSauCalificari_nuDaReziduuri_iarFaraStatisticiAmbeleParti_valoriNule() {
        assertFalse(DispersieLigaService.meci(1, 2L, 2025, KICKOFF, 10, 20, "Round of 16", "Cup", Map.of()).evaluat());
        DispersieLiga.Meci calificare = DispersieLigaService.meci(1, 39L, 2025, KICKOFF, 10, 20,
                "Qualification Round 1", "League", Map.of(10L, stats(10, 6, 3, null, null)));
        assertFalse(calificare.evaluat());
        assertNull(calificare.cornereGazde());
        assertNull(calificare.cartonaseGazde());
    }
}
