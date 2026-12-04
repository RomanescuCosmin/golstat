package ro.golstat.api.preview;

import ro.golstat.api.numaratoare.NumaratoarePiataDto;
import ro.golstat.api.prediction.PredictieMeciDto;

import java.util.List;

/**
 * Previzualizarea unui meci viitor: predictie de goluri + forma ambelor echipe (pe locatie si
 * generala) + intalniri directe + analiza pe piete ({@link StatisticiAvansateDto}) + statisticile
 * cheie + echipa de start ({@code null} pana exista macar o formatie per echipa) + arbitrul
 * ({@code null} cand meciul n-are arbitru cunoscut) + numaratoarea reala a fiecarei piete (aceeasi cheie
 * piata+linie ca {@code /piete/zile}).
 */
public record PrevizualizareMeciDto(
        PredictieMeciDto predictie,
        FormaEchipaDto formaGazde,
        FormaEchipaDto formaOaspeti,
        List<IntalnireDirectaDto> intalniriDirecte,
        StatisticiAvansateDto statistici,
        StatisticiCheieDto statisticiCheie,
        EchipaDeStartDto echipeDeStart,
        ArbitruDto arbitru,
        Long leagueId,
        Integer sezon,
        List<NumaratoarePiataDto> numaratoare
) {

    public PrevizualizareMeciDto(PredictieMeciDto predictie, FormaEchipaDto formaGazde, FormaEchipaDto formaOaspeti,
                                 List<IntalnireDirectaDto> intalniriDirecte, StatisticiAvansateDto statistici,
                                 StatisticiCheieDto statisticiCheie, EchipaDeStartDto echipeDeStart,
                                 ArbitruDto arbitru, Long leagueId, Integer sezon) {
        this(predictie, formaGazde, formaOaspeti, intalniriDirecte, statistici, statisticiCheie, echipeDeStart,
                arbitru, leagueId, sezon, List.of());
    }
}
