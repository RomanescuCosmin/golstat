package ro.golstat.api.preview;

import java.util.List;

/**
 * Suturile pe poarta si faulturile jucatorilor ambelor echipe, pe ultimele meciuri jucate de fiecare
 * (orice competitie). Pragurile sunt numaratori: in cate din {@code meciuri} jucatorul a atins pragul.
 */
public record StatisticiJucatoriDto(List<JucatorStatDto> gazde, List<JucatorStatDto> oaspeti, int fereastra) {

    public record JucatorStatDto(
            long playerId,
            String nume,
            String pozitie,
            boolean titular,
            int meciuri,
            double minuteMedii,
            double suturiPoartaMedie,
            int cuSutPePoarta,
            double faulturiMedie,
            int cuFault,
            int cuDouaFaulturi
    ) {
    }
}
