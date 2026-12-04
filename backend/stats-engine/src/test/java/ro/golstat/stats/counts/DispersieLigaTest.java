package ro.golstat.stats.counts;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.counts.DispersieLiga.Meci;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DispersieLigaTest {

    @Test
    void fewMatches_fallBackOnDefaults() {
        DispersieLiga.Rezultat r = DispersieLiga.estimeaza(List.of(
                new Meci(1, 39L, 2025, 1, 10, 20, true, 6, 4, 2, 2)));
        assertEquals(DispersiiCount.IMPLICITE, r.global());
        assertEquals(DispersiiCount.IMPLICITE, r.pentru(39L));
        assertEquals(DispersiiCount.IMPLICITE, r.pentru(null));
    }

    @Test
    void constantCounts_noOverDispersion_giveMaximum() {
        // fiecare meci 5–5 cornere si 2–2 cartonase: λ = valoarea reala (prima etapa: media implicita 5 / 2) ⇒
        // reziduuri 0 ⇒ fara supra-dispersie ⇒ r = R_MAX
        DispersiiCount d = DispersieLiga.estimeaza(liga(39L, 200, 5, 5)).pentru(39L);
        assertEquals(DispersieMomente.R_MAX, d.cornereEchipa(), 1e-12);
        assertEquals(DispersieMomente.R_MAX, d.cornereTotal(), 1e-12);
        assertEquals(DispersieMomente.R_MAX, d.cartonase(), 1e-12);
        assertEquals(DispersieMomente.R_MAX, d.cartonaseEchipa(), 1e-12);
    }

    @Test
    void alternatingCounts_overDispersed() {
        // etapele alterneaza 4 si 16 cornere (2–2 / 8–8): media ligii si forma ⇒ λ_total ≈ 10,
        // (y − λ)² ≈ 36 ⇒ r ≈ Σλ² / (Σ(y−λ)² − Σλ) ≈ 100 / (36 − 10) ≈ 3.85
        List<Meci> m = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            int c = (i / 10) % 2 == 0 ? 2 : 8;
            m.add(new Meci(i + 1, 39L, 2025, i + 1, 100 + i % 10, 200 + i % 10, true, c, c, 2, 2));
        }
        assertEquals(3.85, DispersieLiga.estimeaza(m).pentru(39L).cornereTotal(), 1.0);
    }

    @Test
    void smallLeague_usesGlobalEstimate() {
        List<Meci> m = new ArrayList<>(liga(39L, 200, 5, 5));
        for (int i = 0; i < 20; i++) {
            m.add(new Meci(10_000 + i, 140L, 2025, i + 1, 1100 + i % 10, 1200 + i % 10, true, 9, 1, 3, 1));
        }
        DispersieLiga.Rezultat r = DispersieLiga.estimeaza(m);
        assertEquals(r.global(), r.pentru(140L));
        assertEquals(r.global(), r.pentru(999L));
    }

    @Test
    void cupMatches_feedHistoryButNotResiduals() {
        List<Meci> m = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            m.add(new Meci(i + 1, 39L, 2025, i + 1, 100 + i % 10, 200 + i % 10, false, 2 + i % 7, 9, 1, 5));
        }
        assertEquals(DispersiiCount.IMPLICITE, DispersieLiga.estimeaza(m).pentru(39L));
    }

    private static List<Meci> liga(long liga, int meciuri, int cG, int cO) {
        List<Meci> out = new ArrayList<>();
        for (int i = 0; i < meciuri; i++) {
            out.add(new Meci(i + 1, liga, 2025, i + 1, 100 + i % 10, 200 + i % 10, true, cG, cO, 2, 2));
        }
        return out;
    }
}
