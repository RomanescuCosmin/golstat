package ro.golstat.api.numaratoare;

import ro.golstat.api.piete.CodPiata;

/** Numaratoarea unei piete a meciului, cu aceeasi cheie (piata, linie) ca lista {@code /piete/zile}. */
public record NumaratoarePiataDto(CodPiata piata, Double linie, NumaratoareDto numaratoare) {
}
