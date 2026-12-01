package ro.golstat.api.numaratoare;

import ro.golstat.stats.numaratoare.Numaratoare;

import java.util.List;

/**
 * Numaratoarea reala din spatele unui procent: „9/14” pe seturile filtrului (GA + OD acasa / deplasare, GT + OT toate meciurile), din liga si
 * sezonul meciului. {@code procent} e fractie 0..1, {@code null} fara meciuri. {@code avertismente}:
 * SET_INCOMPLET (un set are sub 7 meciuri), SUB_5_DIN_7, DIVERGENTA_MODEL (procentul afisat difera cu peste 15
 * puncte), FARA_MECIURI.
 */
public record NumaratoareDto(int reusite, int total, Double procent, List<SetDto> seturi, List<String> avertismente) {

    public record SetDto(String set, int reusite, int total) {
    }

    public static NumaratoareDto din(Numaratoare.Rezultat r) {
        return new NumaratoareDto(r.reusite(), r.total(), r.procent(),
                r.seturi().stream().map(s -> new SetDto(s.set().name(), s.reusite(), s.total())).toList(),
                r.avertismente().stream().sorted().map(Enum::name).toList());
    }
}
