import { describe, expect, it } from 'vitest';
import { partager, timbreSur } from './timbre';

const EN_2027 = new Date(2027, 0, 5);

describe('timbre', () => {
  it('ne prend rien avant 2027, ni sous 100 000 F', () => {
    expect(timbreSur(500_000, new Date(2026, 11, 31))).toBe(0);
    expect(timbreSur(99_999, EN_2027)).toBe(0);
  });

  it('prend 1 % du millier inférieur, comme le serveur', () => {
    expect(timbreSur(100_000, EN_2027)).toBe(1_000);
    expect(timbreSur(250_400, EN_2027)).toBe(2_500);
    expect(timbreSur(1_234_567.8, EN_2027)).toBe(12_340);
  });

  it('règle toute la facture quand les billets suffisent', () => {
    expect(partager(260_000, 250_400, EN_2027)).toEqual({ montant: 250_400, timbre: 2_500 });
    expect(partager(252_900, 250_400, EN_2027)).toEqual({ montant: 250_400, timbre: 2_500 });
    expect(partager(5_000, 4_770, EN_2027)).toEqual({ montant: 4_770, timbre: 0 });
  });

  it('prend le timbre sur un acompte', () => {
    expect(partager(151_500, 250_000, EN_2027)).toEqual({ montant: 150_000, timbre: 1_500 });
    expect(partager(60_000, 250_000, EN_2027)).toEqual({ montant: 60_000, timbre: 0 });
  });

  it('ne prend jamais plus que les billets, et ne garde que quelques francs de trop', () => {
    for (let tendu = 100_000; tendu <= 400_000; tendu += 5) {
      const { montant, timbre } = partager(tendu, 400_000, EN_2027);
      expect(timbre).toBe(timbreSur(montant, EN_2027));
      const rendu = tendu - montant - timbre;
      expect(rendu).toBeGreaterThanOrEqual(0);
      // Sous 101 000 F, mieux vaut rester sous le seuil : au plus 1 000 F se rendent.
      expect(rendu).toBeLessThanOrEqual(tendu < 101_000 ? 1_000 : 15);
    }
  });
});
