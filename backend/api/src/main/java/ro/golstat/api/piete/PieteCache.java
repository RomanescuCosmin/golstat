package ro.golstat.api.piete;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ro.golstat.api.piete.PieteZileDto.MeciPieteDto;
import ro.golstat.api.piete.PieteZileDto.ZiDto;
import ro.golstat.api.web.CalculFundal;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Pastreaza ultimul calcul de piete si il reface in fundal dupa {@code golstat.piete.cache-secunde}:
 * pe serverul mic online un calcul complet dureaza secunde, iar cererea primeste rezultatul gata facut.
 * Calculul in sine nu se schimba. Cu 0 secunde (implicit) cache-ul e oprit si fiecare cerere calculeaza.
 */
@Component
public class PieteCache {

    static final Duration EXPIRARE = Duration.ofMinutes(30);

    /**
     * "Urmatoarele N zile" e acelasi calcul ca perioada azi..azi+N-1 (UTC), asa ca ambele forme impart cheia;
     * pagina Piete trimite perioada explicit.
     */
    record Cheie(boolean doarCompetitia, boolean faraLocatie, LocalDate de, LocalDate pana) {
    }

    private record Calcul(PieteZileDto rezultat, OffsetDateTime calculatLa) {
    }

    private final PieteZileService piete;
    private final Clock ceas;
    private final LoadingCache<Cheie, Calcul> cache;

    @Autowired
    public PieteCache(PieteZileService piete, @Value("${golstat.piete.cache-secunde:0}") long secunde,
                      CalculFundal fundal) {
        this(piete, secunde, Clock.systemUTC(), Ticker.systemTicker(), fundal.executor());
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
        if (cache == null) {
            return (de != null && pana != null)
                    ? piete.piete(de, pana, doarCompetitia, faraLocatie)
                    : piete.piete(zile, doarCompetitia, faraLocatie);
        }
        LocalDate azi = LocalDate.now(ceas.withZone(ZoneOffset.UTC));
        Cheie cheie = (de != null && pana != null)
                ? new Cheie(doarCompetitia, faraLocatie, de, pana)
                : new Cheie(doarCompetitia, faraLocatie, azi, azi.plusDays(zile - 1L));
        Calcul c = cache.get(cheie);
        return faraIncepute(c.rezultat(), c.calculatLa(), OffsetDateTime.now(ceas));
    }

    /**
     * Implicitul paginii Piete (3 zile, acasa/deplasare separat), cu ambele filtre de competitie, tinut cald.
     * Nu blocheaza apelantul: primul calcul si reimprospatarile scadente ruleaza pe firul din fundal,
     * iar Caffeine nu porneste a doua reimprospatare pentru o cheie care are deja una in curs.
     */
    public void preincalzeste() {
        if (cache == null) {
            return;
        }
        LocalDate azi = LocalDate.now(ceas.withZone(ZoneOffset.UTC));
        for (boolean doarCompetitia : new boolean[]{false, true}) {
            Cheie cheie = new Cheie(doarCompetitia, false, azi, azi.plusDays(2));
            if (cache.getIfPresent(cheie) == null) {
                cache.refresh(cheie);
            }
        }
    }

    private Calcul calculeaza(Cheie k) {
        OffsetDateTime acum = OffsetDateTime.now(ceas);
        return new Calcul(piete.piete(k.de(), k.pana(), k.doarCompetitia(), k.faraLocatie()), acum);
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
