package ro.golstat.api.live;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.Team;
import ro.golstat.api.prediction.PredictieMeciDto;
import ro.golstat.api.prediction.PredictionService;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.TeamRepository;
import ro.golstat.api.web.CalculFundal;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pastreaza 1X2-ul meciurilor unei zile (partea scumpa a listei pe zi: doua istorice per meci) si il reface
 * in fundal dupa {@code golstat.program.cache-secunde}. Scorul, statusul si minutul NU trec prin cache:
 * lista se citeste proaspat la fiecare cerere, doar predictiile vin gata facute. Un meci aparut intre timp
 * se calculeaza pe loc. Cu 0 secunde (implicit) cache-ul e oprit.
 */
@Component
public class PredictiiZiCache {

    static final Duration EXPIRARE = Duration.ofMinutes(30);

    private record Calcul(Map<Long, PredictieMeciDto> predictii, Set<Long> calculate) {
    }

    private final FixtureRepository fixtures;
    private final TeamRepository teams;
    private final PredictionService predictions;
    private final LoadingCache<LocalDate, Calcul> cache;

    @Autowired
    public PredictiiZiCache(FixtureRepository fixtures, TeamRepository teams, PredictionService predictions,
                            @Value("${golstat.program.cache-secunde:0}") long secunde, CalculFundal fundal) {
        this(fixtures, teams, predictions, secunde, Ticker.systemTicker(), fundal.executor());
    }

    PredictiiZiCache(FixtureRepository fixtures, TeamRepository teams, PredictionService predictions,
                     long secunde, Ticker ticker, Executor executor) {
        this.fixtures = fixtures;
        this.teams = teams;
        this.predictions = predictions;
        this.cache = secunde <= 0 ? null : Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofSeconds(secunde))
                .expireAfterWrite(EXPIRARE)
                .maximumSize(8)
                .ticker(ticker)
                .executor(executor)
                .build(this::calculeaza);
    }

    public Map<Long, PredictieMeciDto> predictii(LocalDate zi, List<Fixture> found, Map<Long, Team> echipe) {
        if (cache == null) {
            return predictions.predictBatch(found, echipe);
        }
        Calcul c = cache.get(zi);
        List<Fixture> lipsa = found.stream().filter(f -> !c.calculate().contains(f.getId())).toList();
        if (lipsa.isEmpty()) {
            return c.predictii();
        }
        Map<Long, PredictieMeciDto> toate = new HashMap<>(c.predictii());
        toate.putAll(predictions.predictBatch(lipsa, echipe));
        return toate;
    }

    /** Porneste in fundal calculul zilei daca lipseste; o valoare veche se reface singura la citire. */
    public void preincalzeste(LocalDate zi) {
        if (cache != null && cache.getIfPresent(zi) == null) {
            cache.refresh(zi);
        }
    }

    private Calcul calculeaza(LocalDate zi) {
        OffsetDateTime from = zi.atStartOfDay().atOffset(ZoneOffset.UTC);
        List<Fixture> found = fixtures.findByDayAllLeagues(from, from.plusDays(1));
        List<Long> ids = found.stream()
                .flatMap(f -> Stream.of(f.getHomeTeamId(), f.getAwayTeamId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Team> echipe = teams.findAllById(ids).stream()
                .collect(Collectors.toMap(Team::getId, Function.identity()));
        Set<Long> calculate = found.stream().map(Fixture::getId).collect(Collectors.toUnmodifiableSet());
        return new Calcul(Collections.unmodifiableMap(predictions.predictBatch(found, echipe)), calculate);
    }
}
