package ro.golstat.api.piete;

/**
 * Vocabularul de piete al listei pe zile. E vocabular de REST (numele ajung ca atare in JSON si in
 * filtrele din interfata), de aceea sta aici si nu in {@code GolstatConstants.Piata}, care descrie
 * categoriile de domeniu ale colectorului.
 *
 * <p>{@code areLinie} = piata se exprima pe o linie x.5 (peste 2.5 goluri); restul sunt piete
 * binare (GG, pauza sau final egal).
 */
public enum CodPiata {

    GOLURI_PESTE(true),
    GOLURI_SUB(true),
    GG(false),
    NG(false),
    CORNERE_PESTE(true),
    FAULTURI_PESTE(true),
    CARTONASE_PESTE(true),
    GOLURI_GAZDE_PESTE(true),
    GOLURI_OASPETI_PESTE(true),
    CORNERE_GAZDE_PESTE(true),
    CORNERE_OASPETI_PESTE(true),
    CARTONASE_GAZDE_PESTE(true),
    CARTONASE_OASPETI_PESTE(true),
    CORNERE_REPRIZA1_PESTE(true),
    CORNERE_REPRIZA2_PESTE(true),
    CORNERE_REPRIZA1_SUB(true),
    CORNERE_REPRIZA2_SUB(true),
    GOLURI_REPRIZA1_PESTE(true),
    GOLURI_REPRIZA2_PESTE(true),
    PAUZA_SAU_FINAL_EGAL(false),
    /** „Oricare repriza”: doar pe pagina de meci, ca numaratoare pura a fiecarei echipe (nu vin in lista pe zile). */
    ORICARE_REPRIZA_GAZDE(false),
    ORICARE_REPRIZA_OASPETI(false),
    ORICARE_REPRIZA_EGAL_GAZDE(false),
    ORICARE_REPRIZA_EGAL_OASPETI(false);

    private final boolean areLinie;

    CodPiata(boolean areLinie) {
        this.areLinie = areLinie;
    }

    public boolean areLinie() {
        return areLinie;
    }
}
