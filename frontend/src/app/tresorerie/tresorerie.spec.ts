import { describe, expect, it } from 'vitest';
import { calculerRetenue, especesAConfirmer } from './tresorerie.service';

const facture = (montantTtc: number, montantTva = 0, retenue: 'AUCUNE' | 'LOYER' | 'HONORAIRES' = 'AUCUNE', precompte = 0) => ({
  montantTtc,
  montantTva,
  precompte,
  retenue,
});

describe('calculerRetenue', () => {
  it('se prend sur le prix hors taxe', () => {
    expect(calculerRetenue(facture(200000, 0, 'LOYER'))).toBe(20000);
    expect(calculerRetenue(facture(119250, 19250, 'HONORAIRES'))).toBe(5500);
    expect(calculerRetenue(facture(200000))).toBe(0);
  });
});

describe('especesAConfirmer', () => {
  it('prévient à partir de 100 000 F, sauf à l’IGS', () => {
    expect(especesAConfirmer(facture(100000), 'ESPECES', 'REEL')).toBe(true);
    expect(especesAConfirmer(facture(100000), 'ESPECES', null)).toBe(true);
    expect(especesAConfirmer(facture(99999), 'ESPECES', 'REEL')).toBe(false);
    expect(especesAConfirmer(facture(500000), 'ESPECES', 'IGS')).toBe(false);
    expect(especesAConfirmer(facture(500000), 'VIREMENT', 'REEL')).toBe(false);
  });
});
