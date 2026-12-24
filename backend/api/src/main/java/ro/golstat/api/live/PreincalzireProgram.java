package ro.golstat.api.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Tine calculate predictiile listei de azi si de maine, ca prima pagina sa nu astepte calculul. */
@Component
@ConditionalOnProperty(name = "golstat.program.preincalzire", havingValue = "true")
public class PreincalzireProgram {

    private static final Logger log = LoggerFactory.getLogger(PreincalzireProgram.class);

    private final PredictiiZiCache cache;
    private final Clock ceas;

    public PreincalzireProgram(PredictiiZiCache cache, Clock ceas) {
        this.cache = cache;
        this.ceas = ceas;
    }

    @Scheduled(initialDelay = 15_000, fixedDelay = 60_000)
    void preincalzeste() {
        try {
            LocalDate azi = LocalDate.now(ceas.withZone(ZoneOffset.UTC));
            cache.preincalzeste(azi);
            cache.preincalzeste(azi.plusDays(1));
        } catch (RuntimeException e) {
            log.warn("Preincalzirea programului a esuat: {}", e.getMessage());
        }
    }
}
