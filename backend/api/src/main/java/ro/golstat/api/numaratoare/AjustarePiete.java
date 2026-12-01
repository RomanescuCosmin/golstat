package ro.golstat.api.numaratoare;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.CornereReprizeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.EgaluriDto;
import ro.golstat.api.preview.StatisticiAvansateDto.FrecventaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieDto;
import ro.golstat.api.preview.StatisticiAvansateDto.LinieEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PiataEchipaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.PieteEchipeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.ReprizeDto;
import ro.golstat.stats.market.Consistenta;
import ro.golstat.stats.numaratoare.BlendNumaratoare;
import ro.golstat.stats.numaratoare.BlendNumaratoare.Tip;
import ro.golstat.stats.numaratoare.Numaratoare;
import ro.golstat.stats.numaratoare.Numaratoare.Rezultat;
import ro.golstat.stats.numaratoare.Numaratoare.RezultatSet;

import java.util.ArrayList;
import java.util.List;

/**
 * Pasul de dupa {@code StatisticiAvansateBuilder}, identic pe pagina de meci si pe {@code /piete}: (0) la „pauza sau final
 * egal” procentul devine numaratoarea pura pe esantionul filtrului, (1) amestecul
 * cu numaratoarea pe cornerele gazdelor/oaspetilor si cartonasele meciului ({@link BlendNumaratoare}), (2) plasa
 * de consistenta ({@link Consistenta}): gol in repriza ≤ gol in meci, golurile unei echipe ≤ golurile meciului,
 * P(peste x) necrescator pe fiecare set de linii. Orice corectie de consistenta se logheaza WARN — e un semn ca
 * un model a deraiat.
 */
public final class AjustarePiete {

    private static final Logger log = LoggerFactory.getLogger(AjustarePiete.class);
    private static final double EPS = 1e-9;

    private AjustarePiete() {
    }

    public static StatisticiAvansateDto aplica(StatisticiAvansateDto s, NumaratoareMeci numaratoare, long fixtureId) {
        if (s == null) {
            return null;
        }
        StatisticiAvansateDto amestecat = numaratoare != null ? amesteca(s, numaratoare) : s;
        List<String> corectii = new ArrayList<>();
        StatisticiAvansateDto out = consistenta(amestecat, corectii);
        if (!corectii.isEmpty()) {
            log.warn("Consistenta piete, meciul {}: {}", fixtureId, String.join("; ", corectii));
        }
        return out;
    }

    // ---------------- amestec ----------------

    private static StatisticiAvansateDto amesteca(StatisticiAvansateDto s, NumaratoareMeci n) {
        PiataDto cartonase = s.cartonase() == null ? null : new PiataDto(s.cartonase().linii().stream()
                .map(l -> cuProbabilitate(l, amestec(Tip.CARTONASE_TOTAL, CodPiata.CARTONASE_PESTE, l.linie(),
                        l.probabilitate(), n)))
                .toList(), s.cartonase().gazde(), s.cartonase().oaspeti());
        PieteEchipeDto echipe = s.echipe();
        if (echipe != null && echipe.cornere() != null) {
            PiataEchipaDto c = echipe.cornere();
            echipe = new PieteEchipeDto(new PiataEchipaDto(c.asteptareGazde(), c.asteptareOaspeti(),
                    c.gazde().stream().map(l -> cuProbabilitate(l, amestec(Tip.CORNERE_GAZDE,
                            CodPiata.CORNERE_GAZDE_PESTE, l.linie(), l.probabilitate(), n))).toList(),
                    c.oaspeti().stream().map(l -> cuProbabilitate(l, amestec(Tip.CORNERE_OASPETI,
                            CodPiata.CORNERE_OASPETI_PESTE, l.linie(), l.probabilitate(), n))).toList()),
                    echipe.cartonase(), echipe.goluri());
        }
        return egalDinNumaratoare(new StatisticiAvansateDto(s.goluri(), s.gg(), s.cornere(), s.faulturi(),
                cartonase, s.suturi(), s.suturiPePoarta(), s.egaluri(), s.reprize(), s.rezultat(), echipe,
                s.cornereReprize(), s.intervalGoluri()), n);
    }

    /**
     * Decizia utilizatorului (2026-12-01): la „pauza sau final egal” procentul afisat e numaratoarea pura pe esantionul
     * filtrului (reusite / meciuri, ex. 12/14 = 86%) — aceeasi cifra pe Piete, in Statistici si in legenda. Fara
     * niciun meci cu date ramane procentul modelului. Golurile raman pe model.
     */
    private static StatisticiAvansateDto egalDinNumaratoare(StatisticiAvansateDto s, NumaratoareMeci n) {
        Rezultat egal = n.rezultat(CodPiata.PAUZA_SAU_FINAL_EGAL, null);
        EgaluriDto e = s.egaluri();
        if (e == null || egal == null || egal.total() == 0) {
            return s;
        }
        EgaluriDto egaluri = new EgaluriDto(e.egalPauza(), e.egalFinal(),
                rotunjit((double) egal.reusite() / egal.total()),
                e.pauzaGazde(), e.pauzaOaspeti(), e.finalGazde(), e.finalOaspeti(),
                frecventa(egal, Numaratoare.Set.GA, Numaratoare.Set.GT),
                frecventa(egal, Numaratoare.Set.OD, Numaratoare.Set.OT),
                new FrecventaDto(egal.reusite(), egal.total()));
        return new StatisticiAvansateDto(s.goluri(), s.gg(), s.cornere(), s.faulturi(), s.cartonase(), s.suturi(),
                s.suturiPePoarta(), egaluri, s.reprize(), s.rezultat(), s.echipe(), s.cornereReprize(),
                s.intervalGoluri());
    }

    /** Setul gazdelor (GA sau GT) / al oaspetilor (OD sau OT) din numaratoare; 0/0 daca lipseste. */
    private static FrecventaDto frecventa(Rezultat r, Numaratoare.Set a, Numaratoare.Set b) {
        RezultatSet s = r.set(a) != null ? r.set(a) : r.set(b);
        return s == null ? new FrecventaDto(0, 0) : new FrecventaDto(s.reusite(), s.total());
    }

    /** Numaratoarea pura (fara rata ligii) amestecata cu modelul; fara meciuri numarate ramane modelul. */
    static double amestec(Tip tip, CodPiata cod, double linie, double pModel, NumaratoareMeci n) {
        Rezultat r = n.rezultat(cod, linie);
        if (r == null || r.total() == 0) {
            return pModel;
        }
        return rotunjit(BlendNumaratoare.aplica(tip, pModel, r.reusite(), r.total()));
    }

    // ---------------- consistenta ----------------

    private static StatisticiAvansateDto consistenta(StatisticiAvansateDto s, List<String> corectii) {
        PiataDto goluri = monoton(s.goluri(), "goluri", corectii);
        StatisticiAvansateDto partial = cu(s, goluri, s.cornere(), s.faulturi(), s.cartonase(), s.suturi(),
                s.suturiPePoarta(), s.reprize(), s.echipe(), s.cornereReprize());
        PesteMeci pesteMeci = linie -> pesteMeci(partial, linie);

        ReprizeDto reprize = s.reprize();
        if (reprize != null) {
            double r1 = plafon(reprize.golRepriza1(), pesteMeci.aplica(0.5), "gol R1 > gol in meci", corectii);
            double r2 = plafon(reprize.golRepriza2(), pesteMeci.aplica(0.5), "gol R2 > gol in meci", corectii);
            double r1p15 = plafon(plafon(reprize.peste15Repriza1(), pesteMeci.aplica(1.5), "R1 peste 1.5 > meci peste 1.5",
                    corectii), r1, "R1 peste 1.5 > R1 peste 0.5", corectii);
            double r2p15 = plafon(plafon(reprize.peste15Repriza2(), pesteMeci.aplica(1.5), "R2 peste 1.5 > meci peste 1.5",
                    corectii), r2, "R2 peste 1.5 > R2 peste 0.5", corectii);
            reprize = new ReprizeDto(r1, r2, reprize.repriza1Gazde(), reprize.repriza1Oaspeti(),
                    reprize.repriza2Gazde(), reprize.repriza2Oaspeti(), r1p15, r2p15);
        }

        PieteEchipeDto echipe = s.echipe();
        if (echipe != null) {
            echipe = new PieteEchipeDto(
                    monotonEchipa(echipe.cornere(), "cornere echipa", corectii),
                    monotonEchipa(echipe.cartonase(), "cartonase echipa", corectii),
                    goluriEchipa(echipe.goluri(), pesteMeci, corectii));
        }

        CornereReprizeDto cornereReprize = s.cornereReprize();
        if (cornereReprize != null) {
            cornereReprize = new CornereReprizeDto(
                    monoton(cornereReprize.repriza1(), "cornere R1", corectii),
                    monoton(cornereReprize.repriza2(), "cornere R2", corectii),
                    monotonEchipa(cornereReprize.echipeRepriza1(), "cornere echipa R1", corectii),
                    monotonEchipa(cornereReprize.echipeRepriza2(), "cornere echipa R2", corectii));
        }

        return cu(s, goluri,
                monoton(s.cornere(), "cornere", corectii),
                monoton(s.faulturi(), "faulturi", corectii),
                monoton(s.cartonase(), "cartonase", corectii),
                monoton(s.suturi(), "suturi", corectii),
                monoton(s.suturiPePoarta(), "suturi pe poarta", corectii),
                reprize, echipe, cornereReprize);
    }

    @FunctionalInterface
    private interface PesteMeci {
        Double aplica(double linie);
    }

    /** P(golurile meciului > linie): din liniile de goluri, altfel din distributia intervalului; {@code null} = necunoscut. */
    static Double pesteMeci(StatisticiAvansateDto s, double linie) {
        if (s.goluri() != null) {
            for (LinieDto l : s.goluri().linii()) {
                if (Math.abs(l.linie() - linie) < EPS) {
                    return l.probabilitate();
                }
            }
        }
        if (s.intervalGoluri() == null || s.intervalGoluri().distributie() == null) {
            return null;
        }
        List<Double> d = s.intervalGoluri().distributie();
        double peste = 1.0;
        for (int k = 0; k < d.size() - 1; k++) {
            peste -= d.get(k);
            if (Math.abs(k + 0.5 - linie) < EPS) {
                return Math.max(0, peste);
            }
        }
        return null;
    }

    private static PiataEchipaDto goluriEchipa(PiataEchipaDto p, PesteMeci pesteMeci,
                                               List<String> corectii) {
        if (p == null) {
            return null;
        }
        List<LinieEchipaDto> gazde = p.gazde().stream().map(l -> plafonLinie(l, pesteMeci, "goluri gazde", corectii)).toList();
        List<LinieEchipaDto> oaspeti = p.oaspeti().stream().map(l -> plafonLinie(l, pesteMeci, "goluri oaspeti", corectii)).toList();
        return monotonEchipa(new PiataEchipaDto(p.asteptareGazde(), p.asteptareOaspeti(), gazde, oaspeti),
                "goluri echipa", corectii);
    }

    private static LinieEchipaDto plafonLinie(LinieEchipaDto l, PesteMeci pesteMeci, String ce,
                                              List<String> corectii) {
        Double maxim = pesteMeci.aplica(l.linie());
        if (maxim == null) {
            return l;
        }
        return cuProbabilitate(l, plafon(l.probabilitate(), maxim, ce + " peste " + l.linie() + " > meci", corectii));
    }

    private static double plafon(double p, Double maxim, String ce, List<String> corectii) {
        if (maxim == null) {
            return p;
        }
        double out = Consistenta.plafon(p, maxim);
        if (out < p - EPS) {
            corectii.add(String.format("%s (%.4f → %.4f)", ce, p, out));
        }
        return out;
    }

    private static PiataDto monoton(PiataDto p, String ce, List<String> corectii) {
        if (p == null || p.linii() == null || p.linii().size() < 2) {
            return p;
        }
        List<LinieDto> sortate = p.linii().stream().sorted((a, b) -> Double.compare(a.linie(), b.linie())).toList();
        double[] corectate = monoton(sortate.stream().mapToDouble(LinieDto::probabilitate).toArray(), ce, corectii);
        List<LinieDto> out = new ArrayList<>();
        for (int i = 0; i < sortate.size(); i++) {
            out.add(cuProbabilitate(sortate.get(i), corectate[i]));
        }
        return new PiataDto(out, p.gazde(), p.oaspeti());
    }

    private static PiataEchipaDto monotonEchipa(PiataEchipaDto p, String ce, List<String> corectii) {
        if (p == null) {
            return null;
        }
        return new PiataEchipaDto(p.asteptareGazde(), p.asteptareOaspeti(),
                monotonLinii(p.gazde(), ce + " gazde", corectii), monotonLinii(p.oaspeti(), ce + " oaspeti", corectii));
    }

    private static List<LinieEchipaDto> monotonLinii(List<LinieEchipaDto> linii, String ce, List<String> corectii) {
        if (linii == null || linii.size() < 2) {
            return linii;
        }
        List<LinieEchipaDto> sortate = linii.stream().sorted((a, b) -> Double.compare(a.linie(), b.linie())).toList();
        double[] corectate = monoton(sortate.stream().mapToDouble(LinieEchipaDto::probabilitate).toArray(), ce, corectii);
        List<LinieEchipaDto> out = new ArrayList<>();
        for (int i = 0; i < sortate.size(); i++) {
            out.add(cuProbabilitate(sortate.get(i), corectate[i]));
        }
        return out;
    }

    private static double[] monoton(double[] peste, String ce, List<String> corectii) {
        double[] out = Consistenta.monoton(peste);
        for (int i = 0; i < out.length; i++) {
            if (out[i] < peste[i] - EPS) {
                corectii.add(String.format("%s nemonoton (%.4f → %.4f)", ce, peste[i], out[i]));
            }
        }
        return out;
    }

    // ---------------- copii ale record-urilor ----------------

    private static LinieDto cuProbabilitate(LinieDto l, double p) {
        return p == l.probabilitate() ? l : new LinieDto(l.linie(), p, l.gazdeLocatie(), l.gazdeGeneral(),
                l.oaspetiLocatie(), l.oaspetiGeneral());
    }

    private static LinieEchipaDto cuProbabilitate(LinieEchipaDto l, double p) {
        return p == l.probabilitate() ? l : new LinieEchipaDto(l.linie(), p, l.facuteLocatie(), l.facuteGeneral(),
                l.primiteAdversarLocatie());
    }

    private static StatisticiAvansateDto cu(StatisticiAvansateDto s, PiataDto goluri, PiataDto cornere,
                                            PiataDto faulturi, PiataDto cartonase, PiataDto suturi,
                                            PiataDto suturiPePoarta, ReprizeDto reprize, PieteEchipeDto echipe,
                                            CornereReprizeDto cornereReprize) {
        return new StatisticiAvansateDto(goluri, s.gg(), cornere, faulturi, cartonase, suturi, suturiPePoarta,
                s.egaluri(), reprize, s.rezultat(), echipe, cornereReprize, s.intervalGoluri());
    }

    private static double rotunjit(double p) {
        return Math.round(p * 10000.0) / 10000.0;
    }
}
