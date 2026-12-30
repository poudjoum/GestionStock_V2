/**
 * Le timbre de 1 % sur les paiements en especes (loi de finances 2027, article 470 ter du CGI).
 *
 * Des 100 000 F payes en especes sur une meme facture, le client remet 1 % en plus, pour l'Etat. Le
 * serveur fait foi ; la meme regle est ici pour que le caissier annonce le bon montant avant de
 * valider, et pour les ventes faites hors ligne.
 */
const SEUIL = 100_000;

/** Le timbre du sur tout ce que la facture a recu en especes, sur le millier inferieur. */
export function timbreSur(especes: number, jour = new Date()): number {
  return jour.getFullYear() < 2027 || especes < SEUIL ? 0 : Math.floor(especes / 1000) * 10;
}

/**
 * Ce que des billets tendus paient : la part de la facture, et son timbre. Quand ils ne suffisent pas a
 * tout, le timbre se prend dessus : 151 500 F tendus reglent 150 000 F de facture et 1 500 F de timbre.
 */
export function partager(tendu: number, du: number, jour = new Date()): { montant: number; timbre: number } {
  let montant = Math.min(tendu, du);
  let timbre = timbreSur(montant, jour);
  if (montant + timbre > tendu) {
    let milliers = Math.floor(tendu / 1000);
    while (tendu - milliers * 10 < milliers * 1000) {
      milliers--;
    }
    // Entre deux paliers, quelques francs ne paient ni l'un ni l'autre : ils se rendent.
    const reste = milliers * 1000 < SEUIL ? tendu : tendu - milliers * 10;
    const palier = milliers * 1000 < SEUIL ? SEUIL : (milliers + 1) * 1000;
    montant = Math.min(reste >= palier ? palier - 5 : reste, du);
    timbre = timbreSur(montant, jour);
  }
  return { montant: Math.round(montant * 100) / 100, timbre };
}
