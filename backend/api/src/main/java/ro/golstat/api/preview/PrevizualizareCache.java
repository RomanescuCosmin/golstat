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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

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
    private final Executor executor;
    private final LoadingCache<Cheie, PrevizualizareMeciDto> previzualizari;
    private final LoadingCache<Cheie, StatisticiJucatoriDto> statisticiJucatori;

    @Autowired
    public PrevizualizareCache(MatchPreviewService preview, StatisticiJucatoriService jucatori,
                               FixtureRepository fixtures,
                               @Value("${golstat.previzualizare.cache-secunde:0}") long secunde,
                               @Value("${golstat.previzualizare.expirare-minute:15}") long expirareMinute,
                               @Value("${golstat.previzualizare.marime:120}") int marime,
                               CalculFundal fundal) {
        this(preview, jucatori, fixtures, secunde, Duration.ofMinutes(expirareMinute), marime,
                Ticker.systemTicker(), fundal.executor());
    }

    PrevizualizareCache(MatchPreviewService preview, StatisticiJucatoriService jucatori, FixtureRepository fixtures,
                        long secunde, Ticker ticker, Executor executor) {
        this(preview, jucatori, fixtures, secunde, EXPIRARE, MARIME, ticker, executor);
    }

    PrevizualizareCache(MatchPreviewService preview, StatisticiJucatoriService jucatori, FixtureRepository fixtures,
                        long secunde, Duration expirare, int marime, Ticker ticker, Executor executor) {
        this.preview = preview;
        this.jucatori = jucatori;
        this.fixtures = fixtures;
        this.executor = executor;
        this.previzualizari = secunde <= 0 ? null : construieste(secunde, expirare, marime, ticker, executor,
                k -> preview.previzualizare(k.fixtureId(), k.doarCompetitia(), k.faraLocatie()));
        this.statisticiJucatori = secunde <= 0 ? null : construieste(secunde, expirare, marime, ticker, executor,
                k -> jucatori.pentruMeci(k.fixtureId(), k.doarCompetitia(), k.faraLocatie()));
    }

    /**
     * Calculeaza pagina meciului cu filtrele implicite (toate competitiile, acasa/deplasare separat), daca
     * lipseste. Ruleaza pe firul de calcul din fundal si asteapta, ca meciurile sa se faca pe rand.
     *
     * @return true daca s-a calculat acum
     */
    public boolean preincalzeste(Fixture f) throws Exception {
        if (previzualizari == null || f.getStatusShort() == null) {
            return false;
        }
        Cheie cheie = new Cheie(f.getId(), false, false, f.getStatusShort());
        Cheie cheieJucatori = new Cheie(f.getId(), false, false, null);
        if (previzualizari.getIfPresent(cheie) != null && statisticiJucatori.getIfPresent(cheieJucatori) != null) {
            return false;
        }
        CompletableFuture.runAsync(() -> {
            previzualizari.get(cheie);
            statisticiJucatori.get(cheieJucatori);
        }, executor).get(2, TimeUnit.MINUTES);
        return true;
    }

    private static <V> LoadingCache<Cheie, V> construieste(long secunde, Duration expirare, int marime,
                                                           Ticker ticker, Executor executor,
                                                           java.util.function.Function<Cheie, V> calcul) {
        return Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofSeconds(secunde))
                .expireAfterWrite(expirare)
                .maximumSize(marime)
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
