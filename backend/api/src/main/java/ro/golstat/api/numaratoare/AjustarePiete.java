package ro.golstat.api.numaratoare;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ro.golstat.api.piete.CodPiata;
import ro.golstat.api.preview.StatisticiAvansateDto;
import ro.golstat.api.preview.StatisticiAvansateDto.CornereReprizeDto;
import ro.golstat.api.preview.StatisticiAvansateDto.EgaluriDto;
import ro.golstat.api.preview.StatisticiAvansateDto.FrecventaDto;
import ro.golstat.api.preview.StatisticiAvansateDto.GgDto;
import ro.golstat.api.preview.StatisticiAvansateDto.IntervalGoluriDto;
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
 * Pasul de dupa {@code StatisticiAvansateBuilder}, identic pe pagina de meci si pe {@code /piete}:
 * <ol start="0">
 *   <li>pietele de goluri si „pauza sau final egal” devin numaratoarea pura pe esantionul filtrului
 *   (reusite / meciuri, ex. 9/14 = 64.29%): liniile de goluri ale meciului, GG, golurile fiecarei echipe, golul si
 *   peste 1.5 in fiecare repriza si intervalul de goluri. Fara niciun meci cu date ramane modelul;</li>
 *   <li>amestecul cu numaratoarea pe cornerele gazdelor/oaspetilor si cartonasele meciului ({@link BlendNumaratoare});</li>
 *   <li>plasa de consistenta ({@link Consistenta}) DOAR pe procentele modelului: gol in repriza ≤ gol in meci,
 *   golurile unei echipe ≤ golurile meciului, P(peste x) necrescator pe fiecare set de linii. Numaratorile nu se
 *   ating (sunt consistente prin constructie pe acelasi esantion, iar o corectie ar desparti procentul de fractia
 *   afisata). Orice corectie se logheaza WARN — e un semn ca un model a deraiat.</li>
 * </ol>
 */
public final class AjustarePiete {

    private static final Logger log = LoggerFactory.getLogger(AjustarePiete.class);
    private static final double EPS = 1e-9;

    /** Ce piete de goluri vin din numaratoare: golurile meciului/echipelor/GG au acelasi esantion, reprizele pe al lor. */
    private record Numarate(boolean goluri, boolean repriza1, boolean repriza2) {

        static final Numarate NIMIC = new Numarate(false, false, false);

        static Numarate din(NumaratoareMeci n) {
            return new Numarate(areDate(n, CodPiata.GOLURI_PESTE), areDate(n, CodPiata.GOLURI_REPRIZA1_PESTE),
                    areDate(n, CodPiata.GOLURI_REPRIZA2_PESTE));
        }

        private static boolean areDate(NumaratoareMeci n, CodPiata cod) {
            Rezultat r = n.rezultat(cod, 0.5);
            return r != null && r.total() > 0;
        }
    }

    private AjustarePiete() {
    }

    public static StatisticiAvansateDto aplica(StatisticiAvansateDto s, NumaratoareMeci numaratoare, long fixtureId) {
        if (s == null) {
            return null;
        }
        Numarate numarate = numaratoare != null ? Numarate.din(numaratoare) : Numarate.NIMIC;
        StatisticiAvansateDto amestecat = numaratoare != null ? amesteca(s, numaratoare, numarate) : s;
        List<String> corectii = new ArrayList<>();
        StatisticiAvansateDto out = consistenta(amestecat, numarate, corectii);
        if (!corectii.isEmpty()) {
            log.warn("Consistenta piete, meciul {}: {}", fixtureId, String.join("; ", corectii));
        }
        return out;
    }

    // ---------------- amestec ----------------

    private static StatisticiAvansateDto amesteca(StatisticiAvansateDto s, NumaratoareMeci n, Numarate numarate) {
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
        StatisticiAvansateDto amestecat = new StatisticiAvansateDto(s.goluri(), s.gg(), s.cornere(), s.faulturi(),
                cartonase, s.suturi(), s.suturiPePoarta(), s.egaluri(), s.reprize(), s.rezultat(), echipe,
                s.cornereReprize(), s.intervalGoluri());
        return egalDinNumaratoare(goluriDinNumaratoare(amestecat, n, numarate), n);
    }

    /**
     * Decizia utilizatorului: toate pietele de goluri afiseaza numaratoarea pura pe esantionul filtrului — aceeasi
     * fractie si acelasi procent pe Piete, in Statistici si in legenda. Esantionul golurilor e comun (meciurile cu
     * scor), al fiecarei reprize e al ei (meciurile cu scor la pauza); fara meciuri ramane modelul.
     */
    private static StatisticiAvansateDto goluriDinNumaratoare(StatisticiAvansateDto s, NumaratoareMeci n,
                                                              Numarate numarate) {
        PiataDto goluri = s.goluri();
        GgDto gg = s.gg();
        PieteEchipeDto echipe = s.echipe();
        IntervalGoluriDto interval = s.intervalGoluri();
        if (numarate.goluri()) {
            if (goluri != null) {
                goluri = new PiataDto(goluri.linii().stream()
                        .map(l -> cuProbabilitate(l, procent(n, CodPiata.GOLURI_PESTE, l.linie(), l.probabilitate())))
                        .toList(), goluri.gazde(), goluri.oaspeti());
            }
            if (gg != null) {
                gg = new GgDto(procent(n, CodPiata.GG, null, gg.probabilitate()), gg.gazdeMarcat(), gg.gazdePrimit(),
                        gg.oaspetiMarcat(), gg.oaspetiPrimit());
            }
            if (echipe != null && echipe.goluri() != null) {
                PiataEchipaDto g = echipe.goluri();
                echipe = new PieteEchipeDto(echipe.cornere(), echipe.cartonase(),
                        new PiataEchipaDto(g.asteptareGazde(), g.asteptareOaspeti(),
                                g.gazde().stream().map(l -> cuProbabilitate(l, procent(n, CodPiata.GOLURI_GAZDE_PESTE,
                                        l.linie(), l.probabilitate()))).toList(),
                                g.oaspeti().stream().map(l -> cuProbabilitate(l, procent(n,
                                        CodPiata.GOLURI_OASPETI_PESTE, l.linie(), l.probabilitate()))).toList()));
            }
            if (interval != null && interval.distributie() != null && interval.distributie().size() >= 2) {
                interval = intervalDinNumaratoare(interval.distributie().size(), n);
            }
        }
        ReprizeDto reprize = s.reprize();
        if (reprize != null && (numarate.repriza1() || numarate.repriza2())) {
            reprize = new ReprizeDto(
                    numarate.repriza1() ? procent(n, CodPiata.GOLURI_REPRIZA1_PESTE, 0.5, reprize.golRepriza1())
                            : reprize.golRepriza1(),
                    numarate.repriza2() ? procent(n, CodPiata.GOLURI_REPRIZA2_PESTE, 0.5, reprize.golRepriza2())
                            : reprize.golRepriza2(),
                    reprize.repriza1Gazde(), reprize.repriza1Oaspeti(), reprize.repriza2Gazde(),
                    reprize.repriza2Oaspeti(),
                    numarate.repriza1() ? procent(n, CodPiata.GOLURI_REPRIZA1_PESTE, 1.5, reprize.peste15Repriza1())
                            : reprize.peste15Repriza1(),
                    numarate.repriza2() ? procent(n, CodPiata.GOLURI_REPRIZA2_PESTE, 1.5, reprize.peste15Repriza2())
                            : reprize.peste15Repriza2());
        }
        return new StatisticiAvansateDto(goluri, gg, s.cornere(), s.faulturi(), s.cartonase(), s.suturi(),
                s.suturiPePoarta(), s.egaluri(), reprize, s.rezultat(), echipe, s.cornereReprize(), interval);
    }

    /**
     * Distributia din numaratoare: {@code d[k]} = p(peste k−0.5) − p(peste k+0.5), fiecare p rotunjit ca pe linii,
     * deci sumele din pagina („intre a si b”, liniile „peste” derivate) dau exact procentele liniilor numarate.
     * Totalurile per echipa sunt ale aceluiasi esantion.
     */
    private static IntervalGoluriDto intervalDinNumaratoare(int marime, NumaratoareMeci n) {
        List<Double> d = new ArrayList<>(marime);
        double peste = 1.0;
        for (int k = 0; k < marime - 1; k++) {
            double urmator = procent(n, CodPiata.GOLURI_PESTE, k + 0.5, 0);
            d.add(rotunjit(peste - urmator));
            peste = urmator;
        }
        d.add(peste);
        return new IntervalGoluriDto(d, n.totaluriGoluri(true), n.totaluriGoluri(false));
    }

    /** Procentul numaratorii pure (reusite / meciuri); fara meciuri cu date, {@code model}. */
    static double procent(NumaratoareMeci n, CodPiata cod, Double linie, double model) {
        Rezultat r = n.rezultat(cod, linie);
        return r == null || r.total() == 0 ? model : rotunjit((double) r.reusite() / r.total());
    }

    /**
     * Decizia utilizatorului (2026-12-01): la „pauza sau final egal” procentul afisat e numaratoarea pura pe esantionul
     * filtrului (reusite / meciuri, ex. 12/14 = 86%). Fara niciun meci cu date ramane procentul modelului.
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

    private static StatisticiAvansateDto consistenta(StatisticiAvansateDto s, Numarate numarate,
                                                     List<String> corectii) {
        PiataDto goluri = numarate.goluri() ? s.goluri() : monoton(s.goluri(), "goluri", corectii);
        StatisticiAvansateDto partial = cu(s, goluri, s.cornere(), s.faulturi(), s.cartonase(), s.suturi(),
                s.suturiPePoarta(), s.reprize(), s.echipe(), s.cornereReprize());
        PesteMeci pesteMeci = linie -> pesteMeci(partial, linie);

        ReprizeDto reprize = s.reprize();
        if (reprize != null) {
            double r1 = reprize.golRepriza1();
            double r1p15 = reprize.peste15Repriza1();
            if (!numarate.repriza1()) {
                r1 = plafon(r1, pesteMeci.aplica(0.5), "gol R1 > gol in meci", corectii);
                r1p15 = plafon(plafon(r1p15, pesteMeci.aplica(1.5), "R1 peste 1.5 > meci peste 1.5", corectii),
                        r1, "R1 peste 1.5 > R1 peste 0.5", corectii);
            }
            double r2 = reprize.golRepriza2();
            double r2p15 = reprize.peste15Repriza2();
            if (!numarate.repriza2()) {
                r2 = plafon(r2, pesteMeci.aplica(0.5), "gol R2 > gol in meci", corectii);
                r2p15 = plafon(plafon(r2p15, pesteMeci.aplica(1.5), "R2 peste 1.5 > meci peste 1.5", corectii),
                        r2, "R2 peste 1.5 > R2 peste 0.5", corectii);
            }
            reprize = new ReprizeDto(r1, r2, reprize.repriza1Gazde(), reprize.repriza1Oaspeti(),
                    reprize.repriza2Gazde(), reprize.repriza2Oaspeti(), r1p15, r2p15);
        }

        PieteEchipeDto echipe = s.echipe();
        if (echipe != null) {
            echipe = new PieteEchipeDto(
                    monotonEchipa(echipe.cornere(), "cornere echipa", corectii),
                    monotonEchipa(echipe.cartonase(), "cartonase echipa", corectii),
                    numarate.goluri() ? echipe.goluri() : goluriEchipa(echipe.goluri(), pesteMeci, corectii));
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
