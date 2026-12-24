package ro.golstat.api.preview;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.web.CalculFundal;
import ro.golstat.common.GolstatConstants.FixtureStatus;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/**
 * Pastreaza pagina unui meci (previzualizarea si statisticile jucatorilor) si o reface in fundal dupa
 * {@code golstat.previzualizare.cache-secunde}. Calculul nu se schimba. Statusul meciului se citeste
 * proaspat la fiecare cerere si face parte din cheie: un meci care a inceput nu mai primeste previzualizarea
 * pastrata (raspunde ca inainte, 404), iar unul terminat se calculeaza din nou, cu rezultatul real.
 * Cu 0 secunde (implicit) cache-ul e oprit.
 */
@Component
public class PrevizualizareCache {

    static final Duration EXPIRARE = Duration.ofMinutes(15);
    static final int MARIME = 120;

    record Cheie(long fixtureId, boolean doarCompetitia, boolean faraLocatie, String status) {
    }

    private final MatchPreviewService preview;
    private final StatisticiJucatoriService jucatori;
    private final FixtureRepository fixtures;
    private final LoadingCache<Cheie, PrevizualizareMeciDto> previzualizari;
    private final LoadingCache<Cheie, StatisticiJucatoriDto> statisticiJucatori;

    @Autowired
    public PrevizualizareCache(MatchPreviewService preview, StatisticiJucatoriService jucatori,
                               FixtureRepository fixtures,
                               @Value("${golstat.previzualizare.cache-secunde:0}") long secunde,
                               CalculFundal fundal) {
        this(preview, jucatori, fixtures, secunde, Ticker.systemTicker(), fundal.executor());
    }

    PrevizualizareCache(MatchPreviewService preview, StatisticiJucatoriService jucatori, FixtureRepository fixtures,
                        long secunde, Ticker ticker, Executor executor) {
        this.preview = preview;
        this.jucatori = jucatori;
        this.fixtures = fixtures;
        this.previzualizari = secunde <= 0 ? null : construieste(secunde, ticker, executor,
                k -> preview.previzualizare(k.fixtureId(), k.doarCompetitia(), k.faraLocatie()));
        this.statisticiJucatori = secunde <= 0 ? null : construieste(secunde, ticker, executor,
                k -> jucatori.pentruMeci(k.fixtureId(), k.doarCompetitia(), k.faraLocatie()));
    }

    private static <V> LoadingCache<Cheie, V> construieste(long secunde, Ticker ticker, Executor executor,
                                                           java.util.function.Function<Cheie, V> calcul) {
        return Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofSeconds(secunde))
                .expireAfterWrite(EXPIRARE)
                .maximumSize(MARIME)
                .ticker(ticker)
                .executor(executor)
                .build(calcul::apply);
    }

    public PrevizualizareMeciDto previzualizare(long fixtureId, boolean doarCompetitia, boolean faraLocatie) {
        Optional<String> status = previzualizari == null ? Optional.empty() : status(fixtureId);
        if (status.isEmpty() || FixtureStatus.IN_PLAY.contains(status.get())) {
            return preview.previzualizare(fixtureId, doarCompetitia, faraLocatie);
        }
        return citeste(previzualizari, new Cheie(fixtureId, doarCompetitia, faraLocatie, status.get()));
    }

    public StatisticiJucatoriDto jucatori(long fixtureId, boolean doarCompetitia, boolean faraLocatie) {
        if (statisticiJucatori == null) {
            return jucatori.pentruMeci(fixtureId, doarCompetitia, faraLocatie);
        }
        return citeste(statisticiJucatori, new Cheie(fixtureId, doarCompetitia, faraLocatie, null));
    }

    private Optional<String> status(long fixtureId) {
        return fixtures.findById(fixtureId).map(Fixture::getStatusShort);
    }

    /** Caffeine invelește exceptiile verificate; cele ale serviciului (ex. 404) trec neschimbate. */
    private static <V> V citeste(LoadingCache<Cheie, V> cache, Cheie cheie) {
        try {
            return cache.get(cheie);
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw e;
        }
    }
}
