import { describe, expect, it } from 'vitest';
import { moisSuivant } from './paies';

describe('moisSuivant', () => {
  it('propose le mois en cours pour une première paie', () => {
    expect(moisSuivant(undefined, '2026-12')).toBe('2026-12');
  });

  it('suit la dernière paie, y compris au changement d’année', () => {
    expect(moisSuivant('2026-10-01', '2026-12')).toBe('2026-11');
    expect(moisSuivant('2026-12-01', '2027-01')).toBe('2027-01');
  });

  it('ne propose rien quand le mois en cours est déjà préparé', () => {
    expect(moisSuivant('2026-12-01', '2026-12')).toBe('');
  });
});
