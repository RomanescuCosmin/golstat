package ro.golstat.stats.numaratoare;

import org.junit.jupiter.api.Test;
import ro.golstat.stats.numaratoare.Numaratoare.Avertisment;
import ro.golstat.stats.numaratoare.Numaratoare.Rezultat;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NumaratoareTest {

    private static final Function<Integer, Boolean> PESTE_3_5 = v -> v == null ? null : v > 3.5;

    /** Controlul utilizatorului: Lecce – Atalanta, cornere Lecce peste 3.5 = 19/24. */
    @Test
    void lecceAtalanta_cornereGazdePeste3_5() {
        Rezultat r = Numaratoare.numara(
                List.of(6, 5, 10, 4, 2),
                List.of(3, 5, 6, 3, 5, 4, 10),
                List.of(7, 8, 2, 4, 14),
                List.of(4, 7, 4, 8, 9, 2, 7),
                PESTE_3_5);

        assertEquals(19, r.reusite());
        assertEquals(24, r.total());
        assertEquals(19.0 / 24, r.procent(), 1e-12);
        assertEquals(4, r.set(Numaratoare.Set.GA).reusite());
        assertEquals(5, r.set(Numaratoare.Set.GA).total());
        assertEquals(5, r.set(Numaratoare.Set.GT).reusite());
        assertEquals(7, r.set(Numaratoare.Set.GT).total());
        assertEquals(4, r.set(Numaratoare.Set.OD).reusite());
        assertEquals(6, r.set(Numaratoare.Set.OT).reusite());
        assertEquals(Set.of(Avertisment.SET_INCOMPLET), r.avertismente());
        assertEquals(5, r.esantionMinim());
    }

    @Test
    void piataOaspetiOglinda_aceeasiNumaratoareCuSeturileInversate() {
        // aceleasi valori, privite de partea cealalta: OD/OT devin „ce au obtinut oaspetii”, GA/GT „ce au primit gazdele”
        Rezultat gazde = Numaratoare.numara(List.of(6, 5, 10, 4, 2), List.of(3, 5, 6, 3, 5, 4, 10),
                List.of(7, 8, 2, 4, 14), List.of(4, 7, 4, 8, 9, 2, 7), PESTE_3_5);
        Rezultat oaspeti = Numaratoare.numara(List.of(7, 8, 2, 4, 14), List.of(4, 7, 4, 8, 9, 2, 7),
                List.of(6, 5, 10, 4, 2), List.of(3, 5, 6, 3, 5, 4, 10), PESTE_3_5);

        assertEquals(gazde.reusite(), oaspeti.reusite());
        assertEquals(gazde.total(), oaspeti.total());
        assertEquals(gazde.set(Numaratoare.Set.GA), new Numaratoare.RezultatSet(Numaratoare.Set.GA,
                oaspeti.set(Numaratoare.Set.OD).reusite(), oaspeti.set(Numaratoare.Set.OD).total()));
    }

    @Test
    void totalMeci_meciurileFaraDateSeSarSiSeIaUrmatorul() {
        List<Integer> cuGol = Arrays.asList(10, null, 12, 8, 9, 11, 7, 13, 6);
        Rezultat r = Numaratoare.numara(cuGol, cuGol, cuGol, cuGol, v -> v == null ? null : v > 9.5);

        // primele 7 cu date: 10,12,8,9,11,7,13 → 4 peste 9.5
        assertEquals(4, r.set(Numaratoare.Set.GA).reusite());
        assertEquals(7, r.set(Numaratoare.Set.GA).total());
        assertEquals(16, r.reusite());
        assertEquals(28, r.total());
        assertTrue(r.avertismente().contains(Avertisment.SUB_5_DIN_7));
        assertFalse(r.avertismente().contains(Avertisment.SET_INCOMPLET));
    }

    @Test
    void seturiGoale_procentNulSiAvertismente() {
        Rezultat r = Numaratoare.numara(List.<Integer>of(), List.of(), List.of(), List.of(), PESTE_3_5);

        assertNull(r.procent());
        assertEquals(0, r.total());
        assertTrue(r.avertismente().containsAll(Set.of(Avertisment.SET_INCOMPLET, Avertisment.FARA_MECIURI)));
        assertEquals(r, Numaratoare.cuModel(r, 0.9), "fara meciuri nu exista divergenta");
    }

    @Test
    void sub5Din7_laSetIncompletSeComparaRata() {
        // 3/4 = 0.75 ≥ 5/7 → fara avertisment; 2/4 = 0.5 < 5/7 → avertisment
        Rezultat bun = Numaratoare.numara(List.of(5, 5, 5, 1), List.of(5, 5, 5, 5, 5, 5, 5),
                List.of(5, 5, 5, 5, 5, 5, 5), List.of(5, 5, 5, 5, 5, 5, 5), PESTE_3_5);
        Rezultat slab = Numaratoare.numara(List.of(5, 5, 1, 1), List.of(5, 5, 5, 5, 5, 5, 5),
                List.of(5, 5, 5, 5, 5, 5, 5), List.of(5, 5, 5, 5, 5, 5, 5), PESTE_3_5);

        assertFalse(bun.avertismente().contains(Avertisment.SUB_5_DIN_7));
        assertTrue(slab.avertismente().contains(Avertisment.SUB_5_DIN_7));
    }

    @Test
    void cuModel_pragulDe15PuncteEsteInclusiv() {
        // 14/20 = 0.70
        List<Integer> sapte = List.of(5, 5, 5, 5, 5, 1, 1);
        List<Integer> sase = List.of(5, 5, 5, 5, 5, 1);
        Rezultat r = Numaratoare.numara(sapte, sase, List.of(1, 1, 1, 5, 5, 5, 5), List.<Integer>of(), PESTE_3_5);
        assertEquals(0.70, r.procent(), 1e-12);

        assertFalse(Numaratoare.cuModel(r, 0.85).avertismente().contains(Avertisment.DIVERGENTA_MODEL));
        assertFalse(Numaratoare.cuModel(r, 0.55).avertismente().contains(Avertisment.DIVERGENTA_MODEL));
        assertTrue(Numaratoare.cuModel(r, 0.8501).avertismente().contains(Avertisment.DIVERGENTA_MODEL));
        assertTrue(Numaratoare.cuModel(r, 0.5499).avertismente().contains(Avertisment.DIVERGENTA_MODEL));
        assertTrue(Numaratoare.cuModel(r, 0.9).avertismente().containsAll(r.avertismente()),
                "avertismentele existente raman");
    }
}
