package ro.golstat.api.stats;

/**
 * Golurile la pauza si la final pe o liga/sezon, doar din meciurile cu scorul la pauza cunoscut.
 * Sumele sunt {@code null} cand nu exista niciun astfel de meci.
 */
public interface GoluriPauzaAgregat {

    Long getGoluriPauza();

    Long getGoluriFinal();

    Long getMeciuri();
}
