package ro.golstat.api.preview;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.common.GolstatConstants.FixtureStatus;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/**
 * Tine calculata pagina fiecarui meci neinceput din urmatoarele ore (filtrele implicite), ca prima deschidere
 * a unui meci sa nu mai astepte calculul. Meciurile se fac pe rand, pe firul din fundal.
 */
@Component
@ConditionalOnProperty(name = "golstat.previzualizare.preincalzire", havingValue = "true")
public class PreincalzireMeciuri {

    private static final Logger log = LoggerFactory.getLogger(PreincalzireMeciuri.class);

    private final PrevizualizareCache cache;
    private final FixtureRepository fixtures;
    private final Clock ceas;
    private final long ore;
    private final int maxim;

    public PreincalzireMeciuri(PrevizualizareCache cache, FixtureRepository fixtures, Clock ceas,
                               @Value("${golstat.previzualizare.preincalzire-ore:72}") long ore,
                               @Value("${golstat.previzualizare.preincalzire-maxim:150}") int maxim) {
        this.cache = cache;
        this.fixtures = fixtures;
        this.ceas = ceas;
        this.ore = ore;
        this.maxim = maxim;
    }

    @Scheduled(initialDelay = 90_000, fixedDelay = 300_000)
    void preincalzeste() {
        OffsetDateTime acum = OffsetDateTime.now(ceas);
        List<Fixture> urmatoare;
        try {
            urmatoare = fixtures.findUpcomingAll(FixtureStatus.NOT_STARTED, acum, acum.plusHours(ore));
        } catch (RuntimeException e) {
            log.warn("Preincalzirea meciurilor: lista a esuat: {}", e.getMessage());
            return;
        }
        int calculate = 0;
        for (Fixture f : urmatoare.subList(0, Math.min(maxim, urmatoare.size()))) {
            try {
                if (cache.preincalzeste(f)) {
                    calculate++;
                }
            } catch (RejectedExecutionException e) {
                break;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.debug("Preincalzirea meciului {} a esuat: {}", f.getId(), e.getMessage());
            }
        }
        if (calculate > 0) {
            log.info("Preincalzire meciuri: {} calculate din {}", calculate, urmatoare.size());
        }
    }
}
