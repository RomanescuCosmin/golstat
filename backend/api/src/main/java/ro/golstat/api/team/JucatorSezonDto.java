package ro.golstat.api.team;

/**
 * Un jucator din lotul echipei cu totalurile pe sezon (toate competitiile), din statisticile pe meci.
 * Mediile sunt pe meci jucat.
 */
public record JucatorSezonDto(
        long playerId,
        String nume,
        String foto,
        String pozitie,
        int meciuri,
        int minute,
        int goluri,
        int paseDecisive,
        int suturiPoarta,
        double suturiPoartaPeMeci,
        int faulturi,
        double faulturiPeMeci,
        int galbene,
        int rosii
) {
}
