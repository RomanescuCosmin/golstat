package ro.golstat.api.piete;

import ro.golstat.api.numaratoare.NumaratoareDto;
import ro.golstat.api.numaratoare.NumaratoareMeci;
import ro.golstat.api.piete.PieteZileDto.CotaPiataDto;
import ro.golstat.api.preview.StatisticiAvansateBuilder.FerestreEchipa;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.CornereReprizeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PieteEchipeDto;
import ro.golstat.api.stats.FerestreMeci;
import ro.golstat.stats.model.EventCountSample;
import ro.golstat.stats.numaratoare.Numaratoare;
import ro.golstat.stats.odds.Odds;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Analiza pe piete a UNUI meci aplatizata in lista (piata, linie, probabilitate, cota, esantion, numaratoare).
 * Folosita de {@code /piete} si de pagina de meci (pentru numaratoare), ca ambele sa arate exact aceleasi cifre.
 */
public final class PieteMeci {

    private static final double PROBABILITATE_MINIMA = 0.0001;

    private PieteMeci() {
    }

    /**
     * Esantionul fiecarei piete = cate meciuri din istoricul celor doua echipe a folosit modelul (ultimele 7 acasa
     * / in deplasare); esantion 0 → piata nu se trimite. {@code numaratoare} null = fara numaratoare.
     */
    public static List<CotaPiataDto> cote(FerestreMeci fer, StatisticiAvansateDto statistici,
                                          NumaratoareMeci numaratoare) {
        List<CotaPiataDto> out = new ArrayList<>();
        int esantionGoluri = fer.gazde().goluriLocatie().size() + fer.oaspeti().goluriLocatie().size();
        int esantionCornere = esantion(fer, f -> f.forma().cornere());
        int esantionCartonase = esantion(fer, f -> f.forma().cartonase());

        adaugaLinii(out, statistici.goluri(), CodPiata.GOLURI_PESTE, esantionGoluri, false);
        adaugaLinii(out, statistici.goluri(), CodPiata.GOLURI_SUB, esantionGoluri, true);
        adaugaLiniiInterval(out, statistici, esantionGoluri);
        if (statistici.gg() != null && esantionGoluri > 0) {
            adauga(out, CodPiata.GG, null, statistici.gg().probabilitate(), esantionGoluri);
            adauga(out, CodPiata.NG, null, 1 - statistici.gg().probabilitate(), esantionGoluri);
        }
        adaugaLinii(out, statistici.cornere(), CodPiata.CORNERE_PESTE, esantionCornere, false);
        adaugaLinii(out, statistici.faulturi(), CodPiata.FAULTURI_PESTE,
                esantion(fer, f -> f.forma().faulturi()), false);
        adaugaLinii(out, statistici.cartonase(), CodPiata.CARTONASE_PESTE, esantionCartonase, false);
        if (statistici.egaluri() != null && esantionGoluri > 0) {
            adauga(out, CodPiata.PAUZA_SAU_FINAL_EGAL, null, statistici.egaluri().pauzaSauFinal(), esantionGoluri);
        }
        if (statistici.reprize() != null && esantionGoluri > 0) {
            var r = statistici.reprize();
            adauga(out, CodPiata.GOLURI_REPRIZA1_PESTE, 0.5, r.golRepriza1(), esantionGoluri);
            adauga(out, CodPiata.GOLURI_REPRIZA1_PESTE, 1.5, r.peste15Repriza1(), esantionGoluri);
            adauga(out, CodPiata.GOLURI_REPRIZA2_PESTE, 0.5, r.golRepriza2(), esantionGoluri);
            adauga(out, CodPiata.GOLURI_REPRIZA2_PESTE, 1.5, r.peste15Repriza2(), esantionGoluri);
        }
        PieteEchipeDto echipe = statistici.echipe();
        if (echipe != null) {
            adaugaEchipa(out, echipe.goluri(), CodPiata.GOLURI_GAZDE_PESTE, CodPiata.GOLURI_OASPETI_PESTE,
                    esantionGoluri);
            adaugaEchipa(out, echipe.cornere(), CodPiata.CORNERE_GAZDE_PESTE, CodPiata.CORNERE_OASPETI_PESTE,
                    esantionCornere);
            adaugaEchipa(out, echipe.cartonase(), CodPiata.CARTONASE_GAZDE_PESTE,
                    CodPiata.CARTONASE_OASPETI_PESTE, esantionCartonase);
        }
        CornereReprizeDto reprize = statistici.cornereReprize();
        if (reprize != null) {
            int esantionR1 = esantion(fer, f -> f.forma().cornereRepriza1());
            int esantionR2 = esantion(fer, f -> f.forma().cornereRepriza2());
            adaugaLinii(out, reprize.repriza1(), CodPiata.CORNERE_REPRIZA1_PESTE, esantionR1, false);
            adaugaLinii(out, reprize.repriza2(), CodPiata.CORNERE_REPRIZA2_PESTE, esantionR2, false);
            adaugaLinii(out, reprize.repriza1(), CodPiata.CORNERE_REPRIZA1_SUB, esantionR1, true);
            adaugaLinii(out, reprize.repriza2(), CodPiata.CORNERE_REPRIZA2_SUB, esantionR2, true);
        }
        return numaratoare == null ? List.copyOf(out) : out.stream().map(c -> cuNumaratoare(c, numaratoare)).toList();
    }

    private static CotaPiataDto cuNumaratoare(CotaPiataDto c, NumaratoareMeci numaratoare) {
        Numaratoare.Rezultat r = numaratoare.rezultat(c.piata(), c.linie());
        if (r == null) {
            return c;
        }
        return new CotaPiataDto(c.piata(), c.linie(), c.probabilitate(), c.cota(), c.esantion(),
                NumaratoareDto.din(Numaratoare.cuModel(r, c.probabilitate())));
    }

    /**
     * Intervalul de goluri („intre 1 si 3”) se calculeaza in pagina din liniile „peste” 0.5 … 6.5:
     * P(intre a si b) = P(peste a−0.5) − P(peste b+0.5). Trimitem liniile care lipsesc din cele standard,
     * din aceeasi distributie a modelului. Probabilitatea 0 n-are cota, dar e nevoie de ea ca margine:
     * o pastram cat de mica e, ca sa nu lipseasca linia.
     */
    private static void adaugaLiniiInterval(List<CotaPiataDto> out, StatisticiAvansateDto statistici, int esantion) {
        if (statistici.intervalGoluri() == null || esantion == 0) {
            return;
        }
        Set<Double> existente = new HashSet<>();
        statistici.goluri().linii().forEach(l -> existente.add(l.linie()));
        List<Double> d = statistici.intervalGoluri().distributie();
        double peste = 1.0;
        for (int k = 0; k < d.size() - 1; k++) {
            peste -= d.get(k);
            double linie = k + 0.5;
            if (!existente.contains(linie)) {
                adauga(out, CodPiata.GOLURI_PESTE, linie, Math.max(peste, PROBABILITATE_MINIMA), esantion);
            }
        }
    }

    private static int esantion(FerestreMeci fer, Function<FerestreEchipa, List<EventCountSample>> piata) {
        return piata.apply(fer.gazde()).size() + piata.apply(fer.oaspeti()).size();
    }

    private static void adaugaEchipa(List<CotaPiataDto> out, PiataEchipaDto piata, CodPiata gazde,
                                     CodPiata oaspeti, int esantion) {
        if (piata == null || esantion == 0) {
            return;
        }
        piata.gazde().forEach(l -> adauga(out, gazde, l.linie(), l.probabilitate(), esantion));
        piata.oaspeti().forEach(l -> adauga(out, oaspeti, l.linie(), l.probabilitate(), esantion));
    }

    private static void adaugaLinii(List<CotaPiataDto> out, PiataDto piata, CodPiata cod,
                                    int esantion, boolean sub) {
        if (piata == null || esantion == 0) {
            return;
        }
        for (LinieDto linie : piata.linii()) {
            adauga(out, cod, linie.linie(),
                    sub ? 1 - linie.probabilitate() : linie.probabilitate(), esantion);
        }
    }

    /** Probabilitatile la 0 (sau nefinite) n-au cota utila (1/0 = infinit) — le sarim. */
    private static void adauga(List<CotaPiataDto> out, CodPiata cod, Double linie, double p, int esantion) {
        if (!Double.isFinite(p) || p <= 0) {
            return;
        }
        out.add(new CotaPiataDto(cod, linie, p, rotunjit(Odds.fromProbability(p)), esantion));
    }

    private static double rotunjit(double valoare) {
        return Math.round(valoare * 100.0) / 100.0;
    }
}
