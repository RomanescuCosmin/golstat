package ro.golstat.api.stats;

import ro.golstat.stats.counts.CornereModel;
import ro.golstat.stats.counts.DispersiiCount;

/**
 * Mediile TOTALURILOR pe meci ale ligii (ambele echipe la un loc), rezolvate cu fallback global —
 * intra ca "media ligii" in modelele numarabile. Pentru cornere / faulturi / cartonase avem si
 * impartirea gazde / oaspeti, pe care se aplica modelul per echipa ({@code TeamCountModel}), iar la
 * cornere si media pe fiecare repriza. {@code dispersii} = r-urile Negative Binomial estimate pe liga.
 */
public record CountLeagueAverages(
        double cornerePeMeci,
        double faulturiPeMeci,
        double cartonasePeMeci,
        double suturiPeMeci,
        double suturiPePoartaPeMeci,
        PeLocatie cornere,
        PeLocatie faulturi,
        PeLocatie cartonase,
        PeLocatie cornereRepriza1,
        PeLocatie cornereRepriza2,
        DispersiiCount dispersii
) {

    /** Fara date pe reprize: ~45% din cornere cad in prima repriza (media ligilor importate). */
    static final double PONDERE_REPRIZA1 = CornereModel.COTA_REPRIZA1_IMPLICITA;

    /** Media pe meci a gazdelor, respectiv a oaspetilor. */
    public record PeLocatie(double gazde, double oaspeti) {

        static PeLocatie egal(double total) {
            return new PeLocatie(total / 2, total / 2);
        }

        PeLocatie parte(double pondere) {
            return new PeLocatie(gazde * pondere, oaspeti * pondere);
        }

        PeLocatie neutru() {
            return egal(gazde + oaspeti);
        }

        double total() {
            return gazde + oaspeti;
        }
    }

    public CountLeagueAverages(double cornerePeMeci, double faulturiPeMeci, double cartonasePeMeci,
                               double suturiPeMeci, double suturiPePoartaPeMeci,
                               PeLocatie cornere, PeLocatie faulturi, PeLocatie cartonase,
                               PeLocatie cornereRepriza1, PeLocatie cornereRepriza2) {
        this(cornerePeMeci, faulturiPeMeci, cartonasePeMeci, suturiPeMeci, suturiPePoartaPeMeci,
                cornere, faulturi, cartonase, cornereRepriza1, cornereRepriza2, DispersiiCount.IMPLICITE);
    }

    /**
     * Fara avantajul terenului: ambele echipe pornesc de la media unei echipe oarecare din liga.
     * Pentru modul „Toate meciurile", unde ferestrele amesteca meciurile de acasa si din deplasare.
     */
    public CountLeagueAverages neutre() {
        return new CountLeagueAverages(cornerePeMeci, faulturiPeMeci, cartonasePeMeci, suturiPeMeci,
                suturiPePoartaPeMeci, cornere.neutru(), faulturi.neutru(), cartonase.neutru(),
                cornereRepriza1.neutru(), cornereRepriza2.neutru(), dispersii);
    }

    public CountLeagueAverages cuDispersii(DispersiiCount d) {
        return new CountLeagueAverages(cornerePeMeci, faulturiPeMeci, cartonasePeMeci, suturiPeMeci,
                suturiPePoartaPeMeci, cornere, faulturi, cartonase, cornereRepriza1, cornereRepriza2, d);
    }

    /** Cota primei reprize din cornerele ligii. */
    public double cotaCornereRepriza1() {
        return CornereModel.cotaRepriza1(cornereRepriza1.total(), cornereRepriza2.total());
    }

    /** Doar totalurile; impartirea pe locatie cade pe jumatate-jumatate (teste, fallback). */
    public CountLeagueAverages(double cornerePeMeci, double faulturiPeMeci, double cartonasePeMeci,
                               double suturiPeMeci, double suturiPePoartaPeMeci) {
        this(cornerePeMeci, faulturiPeMeci, cartonasePeMeci, suturiPeMeci, suturiPePoartaPeMeci,
                PeLocatie.egal(cornerePeMeci), PeLocatie.egal(faulturiPeMeci), PeLocatie.egal(cartonasePeMeci));
    }

    public CountLeagueAverages(double cornerePeMeci, double faulturiPeMeci, double cartonasePeMeci,
                               double suturiPeMeci, double suturiPePoartaPeMeci,
                               PeLocatie cornere, PeLocatie faulturi, PeLocatie cartonase) {
        this(cornerePeMeci, faulturiPeMeci, cartonasePeMeci, suturiPeMeci, suturiPePoartaPeMeci,
                cornere, faulturi, cartonase, cornere.parte(PONDERE_REPRIZA1), cornere.parte(1 - PONDERE_REPRIZA1));
    }
}
