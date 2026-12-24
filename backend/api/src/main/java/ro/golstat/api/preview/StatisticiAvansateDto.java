package ro.golstat.api.preview;

import java.util.List;

/**
 * Analiza pe piete a meciului, pe ultimele 7 meciuri: gazdele ACASA si oaspetii in DEPLASARE (ferestrele
 * "locatie"), plus ferestrele generale ale fiecarei echipe pentru context. {@code probabilitate} e rata
 * MODELATA 0..1 (atac × aparare pe ferestrele de locatie, ancorat pe media ligii; cartonasele includ
 * factorul de arbitru).
 * {@link FrecventaDto} e materia prima a legendei: "peste 9.5 cornere in 4/7 meciuri acasa".
 * {@code egaluri}/{@code reprize} sunt {@code null} cand niciuna dintre echipe nu are istoric.
 */
public record StatisticiAvansateDto(
        PiataDto goluri,
        GgDto gg,
        PiataDto cornere,
        PiataDto faulturi,
        PiataDto cartonase,
        PiataDto suturi,
        PiataDto suturiPePoarta,
        EgaluriDto egaluri,
        ReprizeDto reprize,
        RezultatDto rezultat,
        PieteEchipeDto echipe,
        CornereReprizeDto cornereReprize,
        IntervalGoluriDto intervalGoluri
) {

    /**
     * Interval de goluri: {@code distributie[k]} = P(meciul are exact k goluri), ultima pozitie = „mai
     * multe”; suma = 1, deci P(intre a si b) = suma pozitiilor a..b. {@code totaluri*} = golurile totale din
     * meciurile ferestrei de locatie a fiecarei echipe (cel mai recent primul), pentru „a din b meciuri”.
     * Dupa {@code AjustarePiete} ambele vin din numaratoare (acelasi esantion ca procentele de goluri).
     */
    public record IntervalGoluriDto(List<Double> distributie, List<Integer> totaluriGazde,
                                    List<Integer> totaluriOaspeti) {
    }

    /** Pietele PER ECHIPA (cate face fiecare echipa, nu totalul meciului). */
    public record PieteEchipeDto(PiataEchipaDto cornere, PiataEchipaDto cartonase, PiataEchipaDto goluri) {
    }

    /**
     * O piata per echipa: λ-ul (asteptarea) fiecarei echipe si liniile ei. Pe linie, frecventele pentru
     * legenda: „echipa a avut peste X in a din b meciuri acasa“ si „adversarul a primit peste X in c din d“.
     */
    public record PiataEchipaDto(double asteptareGazde, double asteptareOaspeti,
                                 List<LinieEchipaDto> gazde, List<LinieEchipaDto> oaspeti) {
    }

    public record LinieEchipaDto(
            double linie,
            double probabilitate,
            FrecventaDto facuteLocatie,
            FrecventaDto facuteGeneral,
            FrecventaDto primiteAdversarLocatie
    ) {
    }

    /** Cornerele pe reprize: totalul meciului si per echipa, pentru repriza 1 si repriza 2. */
    public record CornereReprizeDto(PiataDto repriza1, PiataDto repriza2,
                                    PiataEchipaDto echipeRepriza1, PiataEchipaDto echipeRepriza2) {
    }

    /** O piata cu linii Over/Under si mediile fiecarei echipe pe ferestrele ei. */
    public record PiataDto(List<LinieDto> linii, MediiEchipaDto gazde, MediiEchipaDto oaspeti) {
    }

    /** O linie x.5: probabilitatea modelata pe meci + frecventele empirice ale fiecarei ferestre. */
    public record LinieDto(
            double linie,
            double probabilitate,
            FrecventaDto gazdeLocatie,
            FrecventaDto gazdeGeneral,
            FrecventaDto oaspetiLocatie,
            FrecventaDto oaspetiGeneral
    ) {
    }

    /** "In {@code reusite} din {@code total} meciuri" — {@code total} = 0 inseamna fara date. */
    public record FrecventaDto(int reusite, int total) {
    }

    /**
     * Mediile pe meci ale unei echipe pe piata: {@code proprie*} = doar evenimentele echipei,
     * {@code total*} = ale ambelor parti din meciurile ei; {@code null} = fara date.
     */
    public record MediiEchipaDto(
            Double proprieLocatie,
            Double totalLocatie,
            Double proprieGeneral,
            Double totalGeneral
    ) {
    }

    /** GG (ambele marcheaza): probabilitatea modelata + marcat/primit pe ferestrele de locatie. */
    public record GgDto(
            double probabilitate,
            FrecventaDto gazdeMarcat,
            FrecventaDto gazdePrimit,
            FrecventaDto oaspetiMarcat,
            FrecventaDto oaspetiPrimit
    ) {
    }

    /**
     * Egal la pauza / egal la final, cu frecventele fiecarei echipe pe fereastra de locatie.
     * {@code pauzaSauFinal*} = „pauza sau final egal" pe aceleasi ferestre: un meci fara scor la pauza intra
     * doar daca finalul a fost egal; {@code pauzaSauFinalTotal} = ambele echipe la un loc.
     * {@code pauzaSauFinal} = probabilitatea modelului pentru „pauza sau final egal”.
     */
    public record EgaluriDto(
            double egalPauza,
            double egalFinal,
            double pauzaSauFinal,
            FrecventaDto pauzaGazde,
            FrecventaDto pauzaOaspeti,
            FrecventaDto finalGazde,
            FrecventaDto finalOaspeti,
            FrecventaDto pauzaSauFinalGazde,
            FrecventaDto pauzaSauFinalOaspeti,
            FrecventaDto pauzaSauFinalTotal
    ) {
    }

    /** Se marcheaza in repriza 1 / 2, cu frecventele fiecarei echipe pe fereastra de locatie. */
    public record ReprizeDto(
            double golRepriza1,
            double golRepriza2,
            FrecventaDto repriza1Gazde,
            FrecventaDto repriza1Oaspeti,
            FrecventaDto repriza2Gazde,
            FrecventaDto repriza2Oaspeti,
            double peste15Repriza1,
            double peste15Repriza2
    ) {
    }

    /**
     * Totalurile reale ale meciului pe fiecare piata, pentru a marca hit/miss fata de partea favorizata
     * de model. {@code null} la meciuri viitoare. Golurile sunt la 90 min (comparabile cu modelul);
     * campurile de repriza sunt {@code Boolean} nule cand scorul la pauza lipseste, iar totalurile de
     * count sunt {@code Integer} nule cand meciul n-are statistici colectate (ex. amicale internationale).
     */
    public record RezultatDto(
            int totalGoluri,
            boolean ambeleMarcheaza,
            boolean egalFinal,
            Boolean egalPauza,
            Boolean golRepriza1,
            Boolean golRepriza2,
            Integer totalCornere,
            Integer totalFaulturi,
            Integer totalCartonase,
            Integer totalSuturi,
            Integer totalSuturiPePoarta,
            RezultatEchipeDto echipe
    ) {
    }

    /** Valorile reale per echipa si pe reprize; {@code null} pe camp = nu avem statistica. */
    public record RezultatEchipeDto(
            int goluriGazde,
            int goluriOaspeti,
            Integer goluriRepriza1Gazde,
            Integer goluriRepriza1Oaspeti,
            Integer cornereGazde,
            Integer cornereOaspeti,
            Integer cartonaseGazde,
            Integer cartonaseOaspeti,
            Integer cornereRepriza1Gazde,
            Integer cornereRepriza1Oaspeti,
            Integer cornereRepriza2Gazde,
            Integer cornereRepriza2Oaspeti
    ) {
    }
}
