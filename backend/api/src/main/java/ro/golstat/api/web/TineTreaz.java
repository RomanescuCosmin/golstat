package ro.golstat.api.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Instanta gratuita Render adoarme dupa 15 minute fara trafic din afara. Ne apelam singuri prin adresa
 * publica (trece prin balancer-ul Render, deci conteaza ca trafic), la fiecare 10 minute.
 */
@Component
@ConditionalOnExpression("!'${golstat.treaz.url:}'.isBlank()")
public class TineTreaz {

    private static final Logger log = LoggerFactory.getLogger(TineTreaz.class);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final URI adresa;

    public TineTreaz(@Value("${golstat.treaz.url}") String url) {
        this.adresa = URI.create(url.replaceAll("/+$", "") + "/api/v1/sanatate");
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 600_000)
    void ping() {
        try {
            HttpRequest cerere = HttpRequest.newBuilder(adresa).timeout(Duration.ofSeconds(20)).GET().build();
            http.send(cerere, HttpResponse.BodyHandlers.discarding());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.debug("Ping-ul de trezire a esuat: {}", e.getMessage());
        }
    }
}
