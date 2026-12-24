package ro.golstat.api.preview;

import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.prediction.PredictionNotFoundException;
import ro.golstat.api.repository.FixtureRepository;

import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrevizualizareCacheTest {

    private final MatchPreviewService preview = mock(MatchPreviewService.class);
    private final StatisticiJucatoriService jucatori = mock(StatisticiJucatoriService.class);
    private final FixtureRepository fixtures = mock(FixtureRepository.class);
    private final AtomicLong nanos = new AtomicLong();

    private PrevizualizareCache cache(long secunde) {
        return new PrevizualizareCache(preview, jucatori, fixtures, secunde, nanos::get, Runnable::run);
    }

    private void cuStatus(String status) {
        Fixture f = new Fixture();
        f.setId(7L);
        f.setStatusShort(status);
        when(fixtures.findById(7L)).thenReturn(Optional.of(f));
    }

    @Test
    void oprit_calculeazaMereuFaraSaCiteascaStatusul() {
        PrevizualizareCache c = cache(0);
        c.previzualizare(7L, false, false);
        c.previzualizare(7L, false, false);
        verify(preview, times(2)).previzualizare(7L, false, false);
        verify(fixtures, never()).findById(7L);
    }

    @Test
    void pornit_refolosesteCalcululPentruAcelasiStatusSiFiltre() {
        cuStatus("NS");
        PrevizualizareMeciDto dto = mock(PrevizualizareMeciDto.class);
        when(preview.previzualizare(7L, false, false)).thenReturn(dto);
        PrevizualizareCache c = cache(120);

        assertThat(c.previzualizare(7L, false, false)).isSameAs(dto);
        assertThat(c.previzualizare(7L, false, false)).isSameAs(dto);
        verify(preview, times(1)).previzualizare(7L, false, false);

        c.previzualizare(7L, true, false);
        verify(preview, times(1)).previzualizare(7L, true, false);

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(121));
        c.previzualizare(7L, false, false);
        verify(preview, times(2)).previzualizare(7L, false, false);
    }

    @Test
    void meciInceput_nuPrimesteCalcululPastrat() {
        cuStatus("NS");
        when(preview.previzualizare(7L, false, false)).thenReturn(mock(PrevizualizareMeciDto.class));
        PrevizualizareCache c = cache(120);
        c.previzualizare(7L, false, false);

        cuStatus("1H");
        when(preview.previzualizare(7L, false, false)).thenThrow(new PredictionNotFoundException(7L));
        assertThatThrownBy(() -> c.previzualizare(7L, false, false)).isInstanceOf(PredictionNotFoundException.class);
    }

    @Test
    void meciTerminat_seCalculeazaDinNou() {
        cuStatus("NS");
        PrevizualizareMeciDto inainte = mock(PrevizualizareMeciDto.class);
        PrevizualizareMeciDto dupa = mock(PrevizualizareMeciDto.class);
        when(preview.previzualizare(7L, false, false)).thenReturn(inainte, dupa);
        PrevizualizareCache c = cache(120);
        assertThat(c.previzualizare(7L, false, false)).isSameAs(inainte);

        cuStatus("FT");
        assertThat(c.previzualizare(7L, false, false)).isSameAs(dupa);
    }

    @Test
    void preincalzire_calculeazaOdataSiCerereaPrimesteRezultatulGata() throws Exception {
        cuStatus("NS");
        PrevizualizareMeciDto dto = mock(PrevizualizareMeciDto.class);
        when(preview.previzualizare(7L, false, false)).thenReturn(dto);
        when(jucatori.pentruMeci(7L, false, false)).thenReturn(mock(StatisticiJucatoriDto.class));
        PrevizualizareCache c = cache(120);
        Fixture f = fixtures.findById(7L).orElseThrow();

        assertThat(c.preincalzeste(f)).isTrue();
        assertThat(c.preincalzeste(f)).isFalse();
        assertThat(c.previzualizare(7L, false, false)).isSameAs(dto);
        c.jucatori(7L, false, false);
        verify(preview, times(1)).previzualizare(7L, false, false);
        verify(jucatori, times(1)).pentruMeci(7L, false, false);
    }

    @Test
    void preincalzire_oprita_nuCalculeaza() throws Exception {
        cuStatus("NS");
        assertThat(cache(0).preincalzeste(fixtures.findById(7L).orElseThrow())).isFalse();
        verify(preview, never()).previzualizare(7L, false, false);
    }

    @Test
    void eroare_nuSePastreaza() {
        when(jucatori.pentruMeci(7L, false, false)).thenThrow(new PredictionNotFoundException(7L));
        PrevizualizareCache c = cache(120);
        assertThatThrownBy(() -> c.jucatori(7L, false, false)).isInstanceOf(PredictionNotFoundException.class);
        assertThatThrownBy(() -> c.jucatori(7L, false, false)).isInstanceOf(PredictionNotFoundException.class);
        verify(jucatori, times(2)).pentruMeci(7L, false, false);
    }
}
