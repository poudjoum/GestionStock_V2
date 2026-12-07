import { describe, expect, it } from 'vitest';
import { COUPURES, lignesDe, totalDe } from './caisse.service';

describe('le billetage', () => {
  it('additionne les coupures comptées', () => {
    expect(totalDe({ 10000: 2, 500: 3, 25: 4 })).toBe(21600);
  });

  it('n’envoie pas les coupures comptées à zéro ou laissées vides', () => {
    expect(lignesDe({ 10000: 2, 5000: 0, 1000: null, 100: 1 })).toEqual([
      { coupure: 10000, quantite: 2 },
      { coupure: 100, quantite: 1 },
    ]);
  });

  it('range les coupures des plus grosses aux plus petites, sans doublon', () => {
    expect([...COUPURES].sort((a, b) => b - a)).toEqual(COUPURES);
    expect(new Set(COUPURES).size).toBe(COUPURES.length);
  });

  it('s’arrête à la pièce de 5 F, la plus petite en circulation', () => {
    expect(COUPURES.at(-1)).toBe(5);
  });

  it('vaut zéro pour un tiroir vide', () => {
    expect(totalDe({})).toBe(0);
    expect(lignesDe({})).toEqual([]);
  });
});
