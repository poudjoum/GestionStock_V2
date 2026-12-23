import { describe, expect, it } from 'vitest';
import { accueilPour, groupesPour } from './roles';

describe('groupesPour', () => {
  const noms = (roles: Parameters<typeof groupesPour>[0]) =>
    groupesPour(roles).map((g) => [g.libelle, g.entrees.map((e) => e.libelle)]);

  it('ne montre au caissier que ses groupes, sans groupe vide', () => {
    expect(noms(['ROLE_CAISSIER'])).toEqual([
      ['Ventes', ['Vendre', 'Ma caisse']],
      ['Clients et promos', ['Clients']],
    ]);
  });

  it('range les fournisseurs avec les achats pour le magasinier', () => {
    expect(noms(['ROLE_MAGASINIER'])).toEqual([
      ['Ventes', ['Commandes clients']],
      ['Stock', ['Stock', 'Catalogue', 'Inventaire', 'Péremptions', 'Transferts']],
      ['Achats', ['Commandes', 'Réapprovisionner', 'Fournisseurs']],
    ]);
  });

  it('met l’accueil en tête, hors groupe, pour le gérant', () => {
    const groupes = groupesPour(['ROLE_MANAGER']);
    expect(groupes[0]).toMatchObject({ id: null, libelle: null });
    expect(groupes[0].entrees.map((e) => e.chemin)).toEqual(['/accueil']);
    expect(groupes.map((g) => g.libelle)).toEqual([
      null,
      'Ventes',
      'Stock',
      'Achats',
      'Rapports',
      'Clients et promos',
      // L'equipe : le gerant y ajoute ses caissiers et ses magasiniers.
      'Réglages',
    ]);
    expect(groupes.at(-1)?.entrees.map((e) => e.chemin)).toEqual(['/comptes', '/sites']);
  });
});

describe('l’option RH et paie', () => {
  const personnel = (roles: Parameters<typeof groupesPour>[0], option: boolean) =>
    groupesPour(roles, option)
      .find((g) => g.id === 'personnel')
      ?.entrees.map((e) => e.chemin);

  it('ne montre rien tant que l’éditeur ne l’a pas ouverte', () => {
    expect(personnel(['ROLE_ADMIN'], false)).toBeUndefined();
  });

  it('montre la paie à l’administrateur et au comptable, pas au gérant', () => {
    expect(personnel(['ROLE_ADMIN'], true)).toEqual(['/personnel', '/conges', '/paie']);
    expect(personnel(['ROLE_COMPTABLE'], true)).toEqual(['/personnel', '/conges', '/paie']);
    expect(personnel(['ROLE_MANAGER'], true)).toEqual(['/personnel', '/conges']);
    expect(personnel(['ROLE_CAISSIER'], true)).toBeUndefined();
  });
});

describe('l’option Impôts et bilans', () => {
  const impots = (roles: Parameters<typeof groupesPour>[0], option: boolean) =>
    groupesPour(roles, true, option)
      .find((g) => g.id === 'impots')
      ?.entrees.map((e) => e.chemin);

  it('ne dépend pas de celle de la paie, et ne montre rien au gérant', () => {
    expect(impots(['ROLE_ADMIN'], false)).toBeUndefined();
    expect(impots(['ROLE_ADMIN'], true)).toEqual(['/bilan', '/depenses', '/declarations']);
    expect(impots(['ROLE_COMPTABLE'], true)).toEqual(['/bilan', '/depenses', '/declarations']);
    expect(impots(['ROLE_MANAGER'], true)).toBeUndefined();
  });
});

describe('l’argent du commerce', () => {
  const argent = (roles: Parameters<typeof groupesPour>[0]) =>
    groupesPour(roles)
      .find((g) => g.id === 'argent')
      ?.entrees.map((e) => e.chemin);

  it('se montre à l’administrateur et au comptable seulement', () => {
    expect(argent(['ROLE_ADMIN'])).toEqual(['/factures-fournisseurs', '/tresorerie']);
    expect(argent(['ROLE_COMPTABLE'])).toEqual(['/factures-fournisseurs', '/tresorerie']);
    expect(argent(['ROLE_MANAGER'])).toBeUndefined();
    expect(argent(['ROLE_MAGASINIER'])).toBeUndefined();
  });
});

describe('accueilPour', () => {
  it('garde à chaque rôle son écran d’arrivée', () => {
    expect(accueilPour(['ROLE_SUPER_ADMIN'])).toBe('/commerces');
    expect(accueilPour(['ROLE_ADMIN'])).toBe('/accueil');
    expect(accueilPour(['ROLE_CAISSIER'])).toBe('/comptoir');
    expect(accueilPour(['ROLE_MAGASINIER'])).toBe('/stock');
    expect(accueilPour(['ROLE_COMPTABLE'])).toBe('/accueil');
  });
});
