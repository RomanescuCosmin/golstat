package ro.golstat.api.piete;

import org.junit.jupiter.api.Test;
import ro.golstat.api.piete.PieteZileDto.LigaDto;
import ro.golstat.api.piete.PieteZileDto.MeciPieteDto;
import ro.golstat.api.piete.PieteZileDto.ZiDto;
import ro.golstat.api.prediction.PredictieMeciDto.EchipaDto;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PieteCacheTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-19T12:00:00Z");

    private final PieteZileService service = mock(PieteZileService.class);
    private final AtomicLong nanos = new AtomicLong();
    private final AtomicReference<Instant> acum = new AtomicReference<>(T0.toInstant());
    private final Clock ceas = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return acum.get(); }
    };

    private PieteCache cache(long secunde) {
        return new PieteCache(service, secunde, ceas, nanos::get, Runnable::run);
    }

    private void avanseaza(long secunde) {
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(secunde));
        acum.set(acum.get().plusSeconds(secunde));
    }

    private static MeciPieteDto meci(long id, OffsetDateTime kickoff) {
        return new MeciPieteDto(id, kickoff, new LigaDto(1L, "L", null),
                new EchipaDto(1L, "A", null), new EchipaDto(2L, "B", null), List.of());
    }

    private static PieteZileDto rezultat(MeciPieteDto... m) {
        return new PieteZileDto(List.of(new ZiDto(LocalDate.of(2026, 12, 19), List.of(m))));
    }

    @Test
    void oprit_calculeazaLaFiecareCerere() {
        when(service.piete(anyInt(), anyBoolean(), anyBoolean())).thenReturn(rezultat());
        PieteCache c = cache(0);
        c.piete(3, false, false, null, null);
        c.piete(3, false, false, null, null);
        verify(service, times(2)).piete(3, false, false);
    }

    private static final LocalDate AZI = LocalDate.of(2026, 12, 19);

    private void cuRezultat(PieteZileDto r) {
        when(service.piete(any(LocalDate.class), any(LocalDate.class), anyBoolean(), anyBoolean())).thenReturn(r);
    }

    @Test
    void pornit_refolosesteCalcululPanaLaReimprospatare() {
        cuRezultat(rezultat());
        PieteCache c = cache(120);
        c.piete(3, false, false, null, null);
        avanseaza(60);
        c.piete(3, false, false, null, null);
        verify(service, times(1)).piete(AZI, AZI.plusDays(2), false, false);

        avanseaza(90);
        c.piete(3, false, false, null, null);
        verify(service, times(2)).piete(AZI, AZI.plusDays(2), false, false);
    }

    @Test
    void urmatoareleZileSiPerioadaEchivalenta_impartAcelasiCalcul() {
        cuRezultat(rezultat());
        PieteCache c = cache(120);
        c.piete(3, true, false, null, null);
        c.piete(3, true, false, AZI, AZI.plusDays(2));
        verify(service, times(1)).piete(AZI, AZI.plusDays(2), true, false);
    }

    @Test
    void filtreSiPerioadeDiferite_auCalculeSeparate() {
        cuRezultat(rezultat());
        PieteCache c = cache(120);
        c.piete(3, false, false, null, null);
        c.piete(3, true, false, null, null);
        c.piete(3, false, true, null, null);
        LocalDate de = AZI.plusDays(1);
        c.piete(3, false, false, de, de.plusDays(1));
        c.piete(3, false, false, de, de.plusDays(1));
        verify(service).piete(AZI, AZI.plusDays(2), false, false);
        verify(service).piete(AZI, AZI.plusDays(2), true, false);
        verify(service).piete(AZI, AZI.plusDays(2), false, true);
        verify(service, times(1)).piete(de, de.plusDays(1), false, false);
    }

    @Test
    void meciulInceputDupaCalcul_numaiApare() {
        MeciPieteDto curand = meci(1L, T0.plusMinutes(1));
        MeciPieteDto maiTarziu = meci(2L, T0.plusHours(3));
        cuRezultat(rezultat(curand, maiTarziu));
        PieteCache c = cache(600);

        assertThat(c.piete(3, false, false, null, null).zile().get(0).meciuri()).extracting(MeciPieteDto::fixtureId)
                .containsExactly(1L, 2L);
        avanseaza(120);
        assertThat(c.piete(3, false, false, null, null).zile().get(0).meciuri()).extracting(MeciPieteDto::fixtureId)
                .containsExactly(2L);
    }

    @Test
    void ziuaFaraMeciuriRamase_dispare() {
        PieteZileDto d = rezultat(meci(1L, T0.plusMinutes(1)));
        assertThat(PieteCache.faraIncepute(d, T0, T0.plusMinutes(5)).zile()).isEmpty();
        assertThat(PieteCache.faraIncepute(d, T0, T0).zile()).hasSize(1);
    }

    @Test
    void preincalzire_calculeazaODataImplicitulSiOFolosesteCererea() {
        cuRezultat(rezultat());
        PieteCache c = cache(600);
        c.preincalzeste();
        c.preincalzeste();
        verify(service, times(1)).piete(AZI, AZI.plusDays(2), false, false);
        verify(service, times(1)).piete(AZI, AZI.plusDays(2), true, false);

        c.piete(3, false, false, AZI, AZI.plusDays(2));
        verify(service, times(1)).piete(AZI, AZI.plusDays(2), false, false);
    }

    @Test
    void preincalzire_opritNuCalculeaza() {
        cache(0).preincalzeste();
        verify(service, times(0)).piete(any(LocalDate.class), any(LocalDate.class), anyBoolean(), anyBoolean());
    }
}
