import type { ArticleDto } from '../noyau/api';
import { ConditionnementDto, fractionnable } from '../noyau/conditionnements';

/** Ce que le serveur annonce : ce qui se vend de l'article ici, en unites de base. */
export interface DisponibleDto {
  idArticle: number;
  quantite: number;
}

/** Le stock vendable du magasin, par article. Nul : on ne le connait pas, et rien n'est limite. */
export type Disponibles = ReadonlyMap<number, number> | null;

/** Ce qu'il faut savoir d'une ligne de panier pour la rapporter au stock. */
export interface LigneComptee {
  article: ArticleDto;
  conditionnement: ConditionnementDto | null;
  quantite: number;
  lot?: { id?: number; quantite?: number } | null;
}

/** Les quantites vont au gramme : sans cet arrondi, 0,1 + 0,2 kg depasseraient 0,3 kg en rayon. */
function auMillieme(n: number): number {
  // « + 0 » : un reste de -0 s’ecrirait « -0 ».
  return Math.round(n * 1000) / 1000 + 0;
}

/** Combien d'unites de base tient une unite de la ligne : 24 pour un carton de 24. */
export function contenance(conditionnement: ConditionnementDto | null | undefined): number {
  return conditionnement?.quantiteUnites ?? 1;
}

/** Ce qui se vend de l'article ici. Un article que le stock ne connait pas n'en a pas. */
export function disponible(article: ArticleDto, stock: Disponibles): number | null {
  return stock === null ? null : (stock.get(article.id ?? -1) ?? 0);
}

/**
 * Ce qui reste a prendre, une fois compte tout ce que le ticket contient deja de cet article —
 * a l'unite et en cartons. Negatif quand le ticket en demande trop ; nul quand on ne sait pas.
 *
 * Une ligne qui porte un lot scanne est aussi tenue par ce que ce lot a encore.
 */
export function reste(
  article: ArticleDto,
  panier: readonly LigneComptee[],
  stock: Disponibles,
  lot?: LigneComptee['lot'],
): number | null {
  const enTout = disponible(article, stock);
  if (enTout === null) {
    return null;
  }
  const pris = (lignes: readonly LigneComptee[]) =>
    lignes.reduce((somme, l) => somme + l.quantite * contenance(l.conditionnement), 0);
  const siennes = panier.filter((l) => l.article.id === article.id);
  const duStock = auMillieme(enTout - pris(siennes));
  if (lot?.id == null || lot.quantite == null) {
    return duStock;
  }
  return Math.min(duStock, auMillieme(lot.quantite - pris(siennes.filter((l) => l.lot?.id === lot.id))));
}

/**
 * La quantite qu'un geste — un scan, une touche — peut poser : une unite, ou ce qui reste quand
 * l'article se pese et qu'il en reste moins d'un kilo. Zero : il n'y en a plus assez.
 */
export function aPoser(
  article: ArticleDto,
  conditionnement: ConditionnementDto | null,
  restant: number | null,
): number {
  if (restant === null || restant >= contenance(conditionnement)) {
    return 1;
  }
  return !conditionnement && fractionnable(article) && restant > 0 ? restant : 0;
}
