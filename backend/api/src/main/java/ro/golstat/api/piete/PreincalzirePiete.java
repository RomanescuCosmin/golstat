package ro.golstat.api.piete;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tine calculat implicitul paginii Piete, ca primul vizitator sa nu astepte calculul complet. */
@Component
@ConditionalOnProperty(name = "golstat.piete.preincalzire", havingValue = "true")
public class PreincalzirePiete {

    private static final Logger log = LoggerFactory.getLogger(PreincalzirePiete.class);

    private final PieteCache cache;

    public PreincalzirePiete(PieteCache cache) {
        this.cache = cache;
    }

    @Scheduled(initialDelay = 20_000, fixedDelay = 60_000)
    void preincalzeste() {
        try {
            cache.preincalzeste();
        } catch (RuntimeException e) {
            log.warn("Preincalzirea pietelor a esuat: {}", e.getMessage());
        }
    }
}
