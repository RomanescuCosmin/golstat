package ro.golstat.api.numaratoare;

import org.junit.jupiter.api.Test;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.GgDto;
import ro.golstat.api.preview.StatisticiAvansateDto.FrecventaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.EgaluriDto;
import ro.golstat.api.preview.StatisticiAvansateDto.CornereReprizeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.IntervalGoluriDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PieteEchipeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.ReprizeDto;
import ro.golstat.stats.numaratoare.BlendNumaratoare;
import ro.golstat.stats.numaratoare.Numaratoare;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class AjustarePieteTest {

    private static final long GAZDE = 1L;
    private static final long OASPETI = 2L;
    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-10-01T18:00:00Z");

    // ---------------- consistenta ----------------

    @Test
    void golInRepriza_plafonatLaGolInMeci() {
        // distributie: P(0 goluri) = 0.10 → P(meci peste 0.5) = 0.90; linia 1.5 = 0.70
        StatisticiAvansateDto s = dto(goluri(0.70, 0.45, 0.25), new ReprizeDto(0.95, 0.80, null, null, null, null,
                0.75, 0.40), null, null, List.of(0.10, 0.20, 0.25, 0.2, 0.15, 0.05, 0.03, 0.02));

        ReprizeDto r = AjustarePiete.aplica(s, null, 1L).reprize();

        assertEquals(0.90, r.golRepriza1(), 1e-9, "R1 peste 0.5 nu poate depasi meciul peste 0.5");
        assertEquals(0.80, r.golRepriza2(), 1e-9);
        assertEquals(0.70, r.peste15Repriza1(), 1e-9, "R1 peste 1.5 nu poate depasi meciul peste 1.5");
        assertEquals(0.40, r.peste15Repriza2(), 1e-9);
    }

    @Test
    void goluriEchipa_plafonateLaGoluriMeciSiMonotone() {
        PiataEchipaDto echipa = new PiataEchipaDto(1.5, 1.0,
                List.of(linieEchipa(0.5, 0.95), linieEchipa(1.5, 0.50), linieEchipa(2.5, 0.55)),
                List.of(linieEchipa(0.5, 0.60), linieEchipa(1.5, 0.30), linieEchipa(2.5, 0.10)));
        StatisticiAvansateDto s = dto(goluri(0.70, 0.45, 0.25), null, new PieteEchipeDto(null, null, echipa), null,
                List.of(0.10, 0.20, 0.25, 0.2, 0.15, 0.05, 0.03, 0.02));

        List<LinieEchipaDto> gazde = AjustarePiete.aplica(s, null, 1L).echipe().goluri().gazde();

        assertEquals(0.90, gazde.get(0).probabilitate(), 1e-9);
        assertEquals(0.50, gazde.get(1).probabilitate(), 1e-9);
        assertEquals(0.45, gazde.get(2).probabilitate(), 1e-9, "plafonat la meci peste 2.5 (0.45)");
    }

    @Test
    void liniiNemonotone_corectate() {
        StatisticiAvansateDto s = dto(goluri(0.70, 0.72, 0.25), null, null,
                new CornereReprizeDto(new PiataDto(List.of(linie(2.5, 0.6), linie(3.5, 0.65), linie(4.5, 0.2)), null, null),
                        null, null, null), null);

        StatisticiAvansateDto out = AjustarePiete.aplica(s, null, 1L);

        assertEquals(0.70, out.goluri().linii().get(1).probabilitate(), 1e-9);
        assertEquals(0.60, out.cornereReprize().repriza1().linii().get(1).probabilitate(), 1e-9);
    }

    @Test
    void dejaConsistent_ramaneNeatins() {
        StatisticiAvansateDto s = dto(goluri(0.70, 0.45, 0.25), new ReprizeDto(0.70, 0.80, null, null, null, null,
                0.30, 0.40), null, null, List.of(0.10, 0.20, 0.25, 0.2, 0.15, 0.05, 0.03, 0.02));

        StatisticiAvansateDto out = AjustarePiete.aplica(s, null, 1L);

        assertEquals(s.goluri(), out.goluri());
        assertEquals(s.reprize(), out.reprize());
    }

    // ---------------- amestec ----------------

    @Test
    void amestec_cornereGazdeOaspetiSiCartonase() {
        // gazdele: 7 meciuri acasa, cornere 5 (peste 3.5 in toate) → GA 7/7, GT 7/7;
        // oaspetii: 7 in deplasare, adversarii lor au avut 2 cornere → OD 0/7, OT 0/7 la piata gazdelor
        List<MeciNumarat> g = new ArrayList<>();
        List<MeciNumarat> o = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            g.add(meci(100 + i, GAZDE, 50 + i, i, 5, 3, 2, 2));
            o.add(meci(200 + i, 60 + i, OASPETI, i, 2, 6, 1, 1));
        }
        List<MeciNumarat> liga = new ArrayList<>(g);
        liga.addAll(o);
        for (int i = 0; i < 10; i++) {
            liga.add(meci(300 + i, 70 + i, 80 + i, 20 + i, 4, 4, 3, 3));
        }
        NumaratoareMeci n = new NumaratoareMeci(GAZDE, OASPETI, g, o, new RataLigii(liga));

        PiataEchipaDto cornere = new PiataEchipaDto(5, 4, List.of(linieEchipa(3.5, 0.60)), List.of(linieEchipa(3.5, 0.55)));
        PiataDto cartonase = new PiataDto(List.of(linie(4.5, 0.50)), null, null);
        StatisticiAvansateDto s = new StatisticiAvansateDto(null, null, null, null, cartonase, null, null, null, null,
                null, new PieteEchipeDto(cornere, null, null), null, null);

        StatisticiAvansateDto out = AjustarePiete.aplica(s, n, 1L);

        Numaratoare.Rezultat rg = n.rezultat(CodPiata.CORNERE_GAZDE_PESTE, 3.5);
        assertEquals(14, rg.reusite());
        assertEquals(28, rg.total());
        double rataGazde = n.rataLigii(CodPiata.CORNERE_GAZDE_PESTE, 3.5);
        assertEquals(17.0 / 24, rataGazde, 1e-12, "gazdele din liga: 7 cu 5 + 10 cu 4 peste 3.5, 7 cu 2 sub");
        assertEquals(round(0.75 * 0.60 + 0.25 * BlendNumaratoare.c10(14, 28, rataGazde)),
                out.echipe().cornere().gazde().get(0).probabilitate(), 1e-9);

        Numaratoare.Rezultat ro = n.rezultat(CodPiata.CORNERE_OASPETI_PESTE, 3.5);
        double rataOaspeti = n.rataLigii(CodPiata.CORNERE_OASPETI_PESTE, 3.5);
        assertEquals(round(0.75 * 0.55 + 0.25 * BlendNumaratoare.c10(ro.reusite(), ro.total(), rataOaspeti)),
                out.echipe().cornere().oaspeti().get(0).probabilitate(), 1e-9);

        Numaratoare.Rezultat rc = n.rezultat(CodPiata.CARTONASE_PESTE, 4.5);
        double rataCart = n.rataLigii(CodPiata.CARTONASE_PESTE, 4.5);
        assertEquals(round(0.75 * 0.50 + 0.25 * BlendNumaratoare.c10(rc.reusite(), rc.total(), rataCart)),
                out.cartonase().linii().get(0).probabilitate(), 1e-9);
    }

    @Test
    void amestec_faraRataLigii_ramaneModelul() {
        List<MeciNumarat> g = List.of(meci(1, GAZDE, 9, 0, 5, 3, 2, 2));
        NumaratoareMeci n = new NumaratoareMeci(GAZDE, OASPETI, g, List.of(), new RataLigii(g));
        PiataEchipaDto cornere = new PiataEchipaDto(5, 4, List.of(linieEchipa(3.5, 0.60)), List.of());
        StatisticiAvansateDto s = new StatisticiAvansateDto(null, null, null, null, null, null, null, null, null,
                null, new PieteEchipeDto(cornere, null, null), null, null);

        assertSame(cornere.gazde().get(0), AjustarePiete.aplica(s, n, 1L).echipe().cornere().gazde().get(0));
    }

    @Test
    void pauzaSauFinalEgal_numaratoarePura_golurileRamanPeModel() {
        // fiecare meci 1-1 cu 0-0 la pauza: „pauza sau final egal” iese in toate 14
        List<MeciNumarat> g = new ArrayList<>();
        List<MeciNumarat> o = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            g.add(meci(100 + i, GAZDE, 50 + i, i, 5, 3, 2, 2));
            o.add(meci(200 + i, 60 + i, OASPETI, i, 2, 6, 1, 1));
        }
        NumaratoareMeci n = new NumaratoareMeci(GAZDE, OASPETI, g, o, RataLigii.goala(), Numaratoare.Mod.LOCATIE);
        StatisticiAvansateDto s = new StatisticiAvansateDto(goluri(0.70, 0.45, 0.25),
                new GgDto(0.50, null, null, null, null), null, null, null, null, null,
                new EgaluriDto(0.3, 0.2, 0.5, null, null, null, null, null, null, null),
                new ReprizeDto(0.70, 0.75, null, null, null, null, 0.30, 0.35), null, null, null,
                new IntervalGoluriDto(List.of(0.10, 0.20, 0.25, 0.2, 0.15, 0.05, 0.03, 0.02), List.of(), List.of()));

        StatisticiAvansateDto out = AjustarePiete.aplica(s, n, 1L);

        assertEquals(0.70, out.goluri().linii().get(0).probabilitate(), 1e-9, "golurile raman pe model");
        assertEquals(0.45, out.goluri().linii().get(1).probabilitate(), 1e-9);
        assertEquals(0.50, out.gg().probabilitate(), 1e-9);
        assertEquals(1.0, out.egaluri().pauzaSauFinal(), 1e-9);
        assertEquals(new FrecventaDto(14, 14), out.egaluri().pauzaSauFinalTotal());
        assertEquals(new FrecventaDto(7, 7), out.egaluri().pauzaSauFinalGazde());
        assertEquals(0.70, out.reprize().golRepriza1(), 1e-9);
        assertEquals(List.of(0.10, 0.20, 0.25, 0.2, 0.15, 0.05, 0.03, 0.02), out.intervalGoluri().distributie());
    }

    // ---------------- ajutoare ----------------

    private static MeciNumarat meci(long id, long gazde, long oaspeti, int zileInUrma, int corG, int corO,
                                    int cartG, int cartO) {
        return new MeciNumarat(id, T0.minusDays(zileInUrma), gazde, oaspeti, 1, 1, 0, 0, corG, corO, 10, 10,
                cartG, cartO, null, null, null, null);
    }

    private static double round(double p) {
        return Math.round(p * 10000.0) / 10000.0;
    }

    private static PiataDto goluri(double p15, double p25, double p35) {
        return new PiataDto(List.of(linie(1.5, p15), linie(2.5, p25), linie(3.5, p35)), null, null);
    }

    private static LinieDto linie(double linie, double p) {
        return new LinieDto(linie, p, null, null, null, null);
    }

    private static LinieEchipaDto linieEchipa(double linie, double p) {
        return new LinieEchipaDto(linie, p, null, null, null);
    }

    private static StatisticiAvansateDto dto(PiataDto goluri, ReprizeDto reprize, PieteEchipeDto echipe,
                                             CornereReprizeDto cornereReprize, List<Double> distributie) {
        return new StatisticiAvansateDto(goluri, null, null, null, null, null, null, null, reprize, null, echipe,
                cornereReprize, distributie == null ? null : new IntervalGoluriDto(distributie, List.of(), List.of()));
    }
}
