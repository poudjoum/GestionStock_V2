import { describe, expect, it } from 'vitest';
import type { ArticleDto } from '../noyau/api';
import type { ConditionnementDto } from '../noyau/conditionnements';
import { aPoser, disponible, reste } from './disponibilite';

const biere = { id: 1, designation: 'Bière' } as ArticleDto;
const riz = { id: 2, designation: 'Riz', uniteBase: 'KG' } as ArticleDto;
const carton = { id: 9, libelle: 'Carton de 24', quantiteUnites: 24 } as ConditionnementDto;
const ligne = (article: ArticleDto, quantite: number, conditionnement: ConditionnementDto | null = null) => ({
  article,
  quantite,
  conditionnement,
});

describe('le stock au comptoir', () => {
  it('ne limite rien quand le stock n’est pas connu', () => {
    expect(disponible(biere, null)).toBeNull();
    expect(reste(biere, [ligne(biere, 500)], null)).toBeNull();
    expect(aPoser(biere, carton, null)).toBe(1);
  });

  it('tient pour épuisé un article que le stock ne connaît pas', () => {
    expect(disponible(biere, new Map())).toBe(0);
    expect(aPoser(biere, null, 0)).toBe(0);
  });

  it('additionne l’unité et le carton du même article', () => {
    const stock = new Map([[1, 30]]);
    const panier = [ligne(biere, 1, carton), ligne(biere, 4), ligne(riz, 3)];
    expect(reste(biere, panier, stock)).toBe(2);
    expect(aPoser(biere, null, 2)).toBe(1);
    expect(aPoser(biere, carton, 2)).toBe(0);
  });

  it('devient négatif quand le ticket en demande trop', () => {
    expect(reste(biere, [ligne(biere, 5)], new Map([[1, 3]]))).toBe(-2);
  });

  it('pose ce qui reste d’un article au poids', () => {
    expect(reste(riz, [ligne(riz, 0.1), ligne(riz, 0.2)], new Map([[2, 0.3]]))).toBe(0);
    expect(aPoser(riz, null, 0.4)).toBe(0.4);
  });

  it('tient une ligne à ce que son lot a encore', () => {
    const lot = { id: 7, quantite: 2 };
    expect(reste(biere, [{ ...ligne(biere, 1), lot }], new Map([[1, 30]]), lot)).toBe(1);
  });
});
