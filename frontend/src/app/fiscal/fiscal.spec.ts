import { describe, expect, it } from 'vitest';
import { nomDePeriode, periodeVoisine, tvaComprise } from './fiscal.service';

describe('tvaComprise', () => {
  it('retrouve la taxe dans un prix payé', () => {
    expect(tvaComprise(119250)).toBe(19250);
    expect(tvaComprise(null)).toBe(0);
  });
});

describe('periodeVoisine', () => {
  it('passe d’une année à l’autre', () => {
    expect(periodeVoisine('MOIS', '2026-12-22', 1)).toBe('2027-01-01');
    expect(periodeVoisine('MOIS', '2027-01-05', -1)).toBe('2026-12-01');
    expect(periodeVoisine('TRIMESTRE', '2026-02-10', -1)).toBe('2025-10-01');
    expect(periodeVoisine('ANNEE', '2026-07-01', -1)).toBe('2025-01-01');
  });

  it('rend le début de la période où tombe le jour', () => {
    expect(periodeVoisine('TRIMESTRE', '2026-12-22', 0)).toBe('2026-10-01');
    expect(periodeVoisine('ANNEE', '2026-12-22', 0)).toBe('2026-01-01');
  });
});

describe('nomDePeriode', () => {
  it('se lit comme on le dit', () => {
    expect(nomDePeriode('MOIS', '2026-12-01')).toBe('décembre 2026');
    expect(nomDePeriode('TRIMESTRE', '2026-01-01')).toBe('1er trimestre 2026');
    expect(nomDePeriode('TRIMESTRE', '2026-10-01')).toBe('4e trimestre 2026');
    expect(nomDePeriode('ANNEE', '2026-01-01')).toBe('2026');
  });
});
