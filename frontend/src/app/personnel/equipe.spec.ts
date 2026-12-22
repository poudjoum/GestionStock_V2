import { describe, expect, it } from 'vitest';
import { Membre, nomDuMembre, posteDe } from './personnel.service';

describe('un membre de l’équipe repris en employé', () => {
  it('reçoit le poste que son rôle dit, le plus large d’abord', () => {
    expect(posteDe(['ROLE_CAISSIER'])).toBe('Caissier');
    expect(posteDe(['ROLE_CAISSIER', 'ROLE_MANAGER'])).toBe('Gérant');
  });

  it('laisse le poste à remplir quand le rôle n’en dit rien', () => {
    expect(posteDe(['ROLE_ADMIN'])).toBe('');
    expect(posteDe([])).toBe('');
  });

  it('s’appelle par son identifiant quand le compte n’a pas de nom', () => {
    const m = { nom: null, prenoms: null, compte: 'caisse-1' } as Membre;
    expect(nomDuMembre(m)).toBe('caisse-1');
    expect(nomDuMembre({ ...m, nom: 'Ngo', prenoms: 'Rose' })).toBe('Ngo Rose');
  });
});
