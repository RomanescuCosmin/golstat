import { describe, expect, it } from 'vitest';
import { numaratoare } from '../test/factories';
import {
  cautaNumaratoare,
  esantionMinim,
  numaratoareInterval,
  textAvertismente,
  textEsantion,
  textNumaratoare,
  textSeturi,
  textSeturiInCuvinte,
} from './numaratoare';

describe('numaratoare', () => {
  it('formateaza 19/24 si seturile in ordinea GA GT OD OT', () => {
    const n = numaratoare();
    expect(textNumaratoare(n)).toBe('19/24');
    expect(textSeturi(n)).toBe('GA 4/5 · GT 5/7 · OD 4/5 · OT 6/7');
  });

  it('esantionul mic e cel mai mic set, doar sub 7', () => {
    expect(esantionMinim(numaratoare())).toBe(5);
    expect(textEsantion(numaratoare())).toBe('eșantion de 5 meciuri');
    const complet = numaratoare({
      seturi: ['GA', 'GT', 'OD', 'OT'].map((set) => ({ set: set as 'GA', reusite: 5, total: 7 })),
      avertismente: [],
    });
    expect(esantionMinim(complet)).toBeNull();
    expect(textEsantion(complet)).toBeNull();
    expect(textEsantion(numaratoare({ seturi: [{ set: 'GA', reusite: 1, total: 1 }] }))).toBe('eșantion de 1 meci');
  });

  it('avertismentele numesc seturile in cauza', () => {
    const n = numaratoare({
      seturi: [
        { set: 'GA', reusite: 2, total: 3 },
        { set: 'GT', reusite: 4, total: 7 },
        { set: 'OD', reusite: 5, total: 7 },
        { set: 'OT', reusite: 7, total: 7 },
      ],
      avertismente: ['SET_INCOMPLET', 'SUB_5_DIN_7', 'DIVERGENTA_MODEL'],
    });
    expect(textAvertismente(n)).toEqual([
      'Sub 7 meciuri în gazdele acasă (3).',
      'Sub 5 din 7 în gazdele acasă 2/3, gazdele, toate meciurile 4/7.',
      'Procentul afișat diferă cu peste 15 puncte de numărătoare.',
    ]);
    expect(textAvertismente(numaratoare({ total: 0, reusite: 0, avertismente: ['SET_INCOMPLET', 'FARA_MECIURI'] })))
      .toEqual(['Niciun meci în competiția și sezonul acestui meci.']);
  });

  it('cauta dupa piata si linie, liniile nule la pietele binare', () => {
    const lista = [
      { piata: 'CORNERE_GAZDE_PESTE' as const, linie: 3.5, numaratoare: numaratoare() },
      { piata: 'GG' as const, linie: null, numaratoare: numaratoare({ reusite: 10 }) },
    ];
    expect(cautaNumaratoare(lista, 'CORNERE_GAZDE_PESTE', 3.5)?.reusite).toBe(19);
    expect(cautaNumaratoare(lista, 'CORNERE_GAZDE_PESTE', 4.5)).toBeUndefined();
    expect(cautaNumaratoare(lista, 'GG')?.reusite).toBe(10);
    expect(cautaNumaratoare(undefined, 'GG')).toBeUndefined();
  });

  it('cu 2 seturi (filtrul implicit) textele merg doar pe seturile folosite', () => {
    const n = numaratoare({
      reusite: 8,
      total: 12,
      seturi: [
        { set: 'GA', reusite: 4, total: 6 },
        { set: 'OD', reusite: 4, total: 6 },
      ],
      avertismente: ['SET_INCOMPLET', 'SUB_5_DIN_7'],
    });
    expect(textNumaratoare(n)).toBe('8/12');
    expect(textSeturi(n)).toBe('GA 4/6 · OD 4/6');
    expect(textEsantion(n)).toBe('eșantion de 6 meciuri');
    expect(textAvertismente(n)).toEqual(['Sub 7 meciuri în gazdele acasă (6), oaspeții în deplasare (6).', 'Sub 5 din 7 în gazdele acasă 4/6, oaspeții în deplasare 4/6.']);
  });

  describe('numaratoareInterval', () => {
    const n = (ga: number, od: number, total = 7) =>
      numaratoare({
        reusite: ga + od,
        total: 2 * total,
        seturi: [
          { set: 'GA', reusite: ga, total },
          { set: 'OD', reusite: od, total },
        ],
        avertismente: [],
      });

    it('peste X si sub Y = diferenta reusitelor, pe fiecare set', () => {
      const r = numaratoareInterval(n(7, 6), n(2, 1), 0.7)!;
      expect(textSeturi(r)).toBe('GA 5/7 · OD 5/7');
      expect(textNumaratoare(r)).toBe('10/14');
      expect(r.procent).toBeCloseTo(10 / 14, 10);
      expect(r.avertismente).toEqual([]);
    });

    it('de la 0: orice meci trece limita de jos', () => {
      expect(textNumaratoare(numaratoareInterval(null, n(2, 1), 0.8)!)).toBe('11/14');
    });

    it('avertismentele se recalculeaza pe interval', () => {
      expect(numaratoareInterval(n(4, 5, 6), n(2, 1, 6), 0.9)!.avertismente).toEqual([
        'SET_INCOMPLET', 'SUB_5_DIN_7', 'DIVERGENTA_MODEL',
      ]);
      expect(numaratoareInterval(null, n(0, 0, 0), 0.5)!.avertismente).toEqual(['SET_INCOMPLET', 'FARA_MECIURI']);
    });

    it('fara numaratoarea liniei de sus → nimic', () => {
      expect(numaratoareInterval(n(7, 6), undefined, 0.5)).toBeUndefined();
    });
  });

  it('seturile in cuvinte, pentru detaliu si tooltip', () => {
    const n = numaratoare({
      seturi: [
        { set: 'GA', reusite: 6, total: 7 },
        { set: 'OD', reusite: 6, total: 7 },
      ],
    });
    expect(textSeturiInCuvinte(n)).toBe('gazdele acasă 6/7 · oaspeții în deplasare 6/7');
  });
});
