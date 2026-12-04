package ro.golstat.api.numaratoare;

import ro.golstat.api.piete.CodPiata;
import ro.golstat.stats.numaratoare.BlendNumaratoare;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Frecventa unui pariu in liga si sezonul meciului, din meciurile terminate inainte (pietele de echipa prin
 * gazde, respectiv oaspeti). Sub {@link BlendNumaratoare#MIN_MECIURI_LIGA} meciuri cu datele pietei → {@code null}.
 */
public final class RataLigii {

    private final List<MeciNumarat> meciuri;
    private final Map<NumaratoareMeci.Cheie, Double> cache = new HashMap<>();

    public RataLigii(List<MeciNumarat> meciuri) {
        this.meciuri = List.copyOf(meciuri);
    }

    public static RataLigii goala() {
        return new RataLigii(List.of());
    }

    public Double rata(CodPiata cod, Double linie) {
        return cache.computeIfAbsent(new NumaratoareMeci.Cheie(cod, linie), k -> calculeaza(cod, linie));
    }

    private Double calculeaza(CodPiata cod, Double linie) {
        int n = 0;
        int reusite = 0;
        for (MeciNumarat m : meciuri) {
            Boolean r = PieteNumarate.pariu(cod, linie != null ? linie : 0, m);
            if (r != null) {
                n++;
                reusite += r ? 1 : 0;
            }
        }
        return n >= BlendNumaratoare.MIN_MECIURI_LIGA ? (double) reusite / n : null;
    }
}
