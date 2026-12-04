package ro.golstat.api.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.ingest.IngestService;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.FixtureTeamStatsRepository;
import ro.golstat.collector.provider.DataProvider;
import ro.golstat.collector.provider.bzzoiro.BzzoiroProperties;
import ro.golstat.common.GolstatConstants;
import ro.golstat.common.dto.FixtureDto;
import ro.golstat.common.dto.SeasonDto;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Actualizarea programului din bzzoiro, la pornire si zilnic (implicit 06:00): pentru fiecare liga
 * urmarita reciteste meciurile din ultimele {@value #ZILE_INAPOI} zile si urmatoarele {@value #ZILE_INAINTE}
 * (ore mutate, meciuri noi, scoruri), iar meciurile terminate fara statistici — jucate cat aplicatia a fost
 * oprita — isi iau datele finale prin {@link FinalizareMeci}. Cost: ~2 requesturi per liga + ~3 per meci ratat.
 */
@Component
@Profile("bzzoiro")
@ConditionalOnProperty(name = "golstat.live.enabled", havingValue = "true")
public class ActualizareProgram {

    private static final Logger log = LoggerFactory.getLogger(ActualizareProgram.class);

    static final int ZILE_INAPOI = 3;
    static final int ZILE_INAINTE = 14;

    private final DataProvider provider;
    private final IngestService ingest;
    private final FixtureTeamStatsRepository teamStats;
    private final FinalizareMeci finalizare;
    private final BzzoiroProperties props;
    private final FixtureRepository fixtures;

    public ActualizareProgram(DataProvider provider, IngestService ingest, FixtureTeamStatsRepository teamStats,
                              FinalizareMeci finalizare, BzzoiroProperties props, FixtureRepository fixtures) {
        this.fixtures = fixtures;
        this.provider = provider;
        this.ingest = ingest;
        this.teamStats = teamStats;
        this.finalizare = finalizare;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void laPornire() {
        actualizeaza();
    }

    @Scheduled(cron = "${golstat.actualizare.cron:0 0 6 * * *}")
    public void actualizeaza() {
        actualizeaza(null);
    }

    /**
     * Dupa o pauza a procesului (sleep / hibernare): pe langa actualizarea obisnuita, meciurile terminate
     * care au inceput dupa {@code dePeCand} - durata unui meci se re-finalizeaza chiar daca au deja statistici —
     * cele prinse live inainte de pauza au doar un snapshot partial, iar bucla live nu le-a vazut terminandu-se.
     */
    public void recupereaza(Instant dePeCand) {
        actualizeaza(dePeCand.minus(DURATA_MECI));
    }

    static final Duration DURATA_MECI = Duration.ofHours(3);

    /**
     * Meciurile neincepute din fereastra pe care furnizorul nu le mai intoarce si nici nu le mai gaseste dupa id
     * au fost sterse acolo (ex. un meci creat de doua ori, cu doua id-uri); altfel raman la noi ca dubluri „NS“ langa meciul real.
     */
    private void stergeFantome(Long liga, List<FixtureDto> lista, LocalDate azi) {
        if (lista.isEmpty()) {
            return;
        }
        Set<Long> laFurnizor = lista.stream().map(FixtureDto::id).collect(Collectors.toSet());
        OffsetDateTime de = azi.minusDays(ZILE_INAPOI).atStartOfDay().atOffset(ZoneOffset.UTC);
        List<Fixture> fantome = fixtures.findByDay(liga, de, azi.plusDays(ZILE_INAINTE).atStartOfDay().atOffset(ZoneOffset.UTC))
                .stream()
                .filter(f -> GolstatConstants.FixtureStatus.NOT_STARTED.equals(f.getStatusShort()))
                .filter(f -> !laFurnizor.contains(f.getId()))
                .toList();
        if (fantome.isEmpty()) {
            return;
        }
        // un meci amanat iese din fereastra, dar inca exista: ii luam data noua in loc sa-l stergem
        List<FixtureDto> mutate = provider.fixturesByIds(fantome.stream().map(Fixture::getId).toList());
        mutate.forEach(ingest::ingestFixture);
        Set<Long> existente = mutate.stream().map(FixtureDto::id).collect(Collectors.toSet());
        fantome = fantome.stream().filter(f -> !existente.contains(f.getId())).toList();
        if (!fantome.isEmpty()) {
            fixtures.deleteAll(fantome);
            log.info("Liga {}: {} meciuri sterse la furnizor eliminate {}", liga, fantome.size(),
                    fantome.stream().map(Fixture::getId).toList());
        }
    }

    private void actualizeaza(Instant fortatDupa) {
        LocalDate azi = LocalDate.now(ZoneOffset.UTC);
        int meciuri = 0;
        int completate = 0;
        for (Long liga : props.ligi().keySet()) {
            try {
                List<SeasonDto> sezoane = provider.seasons(liga);
                if (sezoane.isEmpty() || sezoane.get(0).year() == null) {
                    continue;
                }
                List<FixtureDto> lista = provider.fixtures(liga, sezoane.get(0).year(),
                        azi.minusDays(ZILE_INAPOI), azi.plusDays(ZILE_INAINTE));
                lista.forEach(ingest::ingestFixture);
                stergeFantome(liga, lista, azi);
                meciuri += lista.size();
                // izolat: un clasament esuat nu trebuie sa blocheze completarea meciurilor terminate
                try {
                    provider.standings(liga, sezoane.get(0).year()).forEach(ingest::ingestStanding);
                } catch (RuntimeException e) {
                    log.warn("Clasament liga {} neactualizat: {}", liga, e.toString());
                }

                List<FixtureDto> terminate = lista.stream()
                        .filter(f -> GolstatConstants.FixtureStatus.TERMINAL.contains(f.statusShort()))
                        .toList();
                if (terminate.isEmpty()) {
                    continue;
                }
                Set<Long> auStatistici = teamStats.findByFixtureIdIn(terminate.stream().map(FixtureDto::id).toList())
                        .stream().map(FixtureTeamStats::getFixtureId).collect(Collectors.toSet());
                for (FixtureDto f : terminate) {
                    boolean fortat = fortatDupa != null && f.kickoff() != null
                            && !f.kickoff().toInstant().isBefore(fortatDupa);
                    if (fortat || !auStatistici.contains(f.id())) {
                        finalizare.finalizeaza(f);
                        completate++;
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Actualizare program liga {} esuata: {}", liga, e.toString());
            }
        }
        log.info("Actualizare program: {} meciuri reimprospatate, {} meciuri terminate completate", meciuri, completate);
    }
}
