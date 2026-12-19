package ro.golstat.api.piete;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ro.golstat.api.piete.PieteZileDto.MeciPieteDto;
import ro.golstat.api.piete.PieteZileDto.ZiDto;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

/**
 * Pastreaza ultimul calcul de piete si il reface in fundal dupa {@code golstat.piete.cache-secunde}:
 * pe serverul mic online un calcul complet dureaza secunde, iar cererea primeste rezultatul gata facut.
 * Calculul in sine nu se schimba. Cu 0 secunde (implicit) cache-ul e oprit si fiecare cerere calculeaza.
 */
@Component
public class PieteCache {

    static final Duration EXPIRARE = Duration.ofMinutes(30);

    /** {@code azi} intra in cheie ca dupa miezul noptii (UTC) "urmatoarele N zile" sa insemne alte zile. */
    record Cheie(int zile, boolean doarCompetitia, boolean faraLocatie, LocalDate de, LocalDate pana, LocalDate azi) {
    }

    private record Calcul(PieteZileDto rezultat, OffsetDateTime calculatLa) {
    }

    private final PieteZileService piete;
    private final Clock ceas;
    private final LoadingCache<Cheie, Calcul> cache;

    @Autowired
    public PieteCache(PieteZileService piete, @Value("${golstat.piete.cache-secunde:0}") long secunde) {
        this(piete, secunde, Clock.systemUTC(), Ticker.systemTicker(), ForkJoinPool.commonPool());
    }

    PieteCache(PieteZileService piete, long secunde, Clock ceas, Ticker ticker, Executor executor) {
        this.piete = piete;
        this.ceas = ceas;
        this.cache = secunde <= 0 ? null : Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofSeconds(secunde))
                .expireAfterWrite(EXPIRARE)
                .maximumSize(32)
                .ticker(ticker)
                .executor(executor)
                .build(this::calculeaza);
    }

    public PieteZileDto piete(int zile, boolean doarCompetitia, boolean faraLocatie, LocalDate de, LocalDate pana) {
        Cheie cheie = (de != null && pana != null)
                ? new Cheie(0, doarCompetitia, faraLocatie, de, pana, null)
                : new Cheie(zile, doarCompetitia, faraLocatie, null, null, LocalDate.now(ceas.withZone(ZoneOffset.UTC)));
        if (cache == null) {
            return calculeaza(cheie).rezultat();
        }
        Calcul c = cache.get(cheie);
        return faraIncepute(c.rezultat(), c.calculatLa(), OffsetDateTime.now(ceas));
    }

    /** Implicitul paginii Piete (3 zile, toate competitiile, acasa/deplasare separat), tinut mereu cald. */
    public void preincalzeste() {
        piete(3, false, false, null, null);
    }

    private Calcul calculeaza(Cheie k) {
        OffsetDateTime acum = OffsetDateTime.now(ceas);
        PieteZileDto r = k.de() != null
                ? piete.piete(k.de(), k.pana(), k.doarCompetitia(), k.faraLocatie())
                : piete.piete(k.zile(), k.doarCompetitia(), k.faraLocatie());
        return new Calcul(r, acum);
    }

    /**
     * Un calcul nou porneste de la "acum" si nu mai include meciurile deja incepute; scoatem la fel
     * meciurile care au inceput dupa ce s-a facut calculul pastrat.
     */
    static PieteZileDto faraIncepute(PieteZileDto d, OffsetDateTime calculatLa, OffsetDateTime acum) {
        if (!acum.isAfter(calculatLa)) {
            return d;
        }
        List<ZiDto> zile = d.zile().stream()
                .map(z -> new ZiDto(z.data(), z.meciuri().stream()
                        .filter(m -> !aInceputIntreTimp(m, calculatLa, acum))
                        .toList()))
                .filter(z -> !z.meciuri().isEmpty())
                .toList();
        return new PieteZileDto(zile);
    }

    private static boolean aInceputIntreTimp(MeciPieteDto m, OffsetDateTime calculatLa, OffsetDateTime acum) {
        return m.kickoff() != null && !m.kickoff().isBefore(calculatLa) && m.kickoff().isBefore(acum);
    }
}
