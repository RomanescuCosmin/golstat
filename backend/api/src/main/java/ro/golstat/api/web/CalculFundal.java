package ro.golstat.api.web;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Un singur fir pentru toate recalcularile din fundal ale cache-urilor (piete, program, previzualizari).
 * Pe serverul online (0.1 CPU, 512 MB) doua calcule grele in paralel inseamna dublu de memorie si cereri
 * blocate; asa se fac pe rand, iar firele de cereri raman libere. Coada e marginita: o reimprospatare
 * respinsa pastreaza valoarea veche inca o tura.
 *
 * <p>Nu e expus ca bean {@code Executor}: altfel Spring Boot n-ar mai crea executorul lui implicit.
 */
@Component
public class CalculFundal {

    private final ThreadPoolExecutor executor;

    public CalculFundal() {
        AtomicInteger nr = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(32), r -> {
            Thread t = new Thread(r, "calcul-fundal-" + nr.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
    }

    public Executor executor() {
        return executor;
    }

    @PreDestroy
    void opreste() {
        executor.shutdownNow();
    }
}
