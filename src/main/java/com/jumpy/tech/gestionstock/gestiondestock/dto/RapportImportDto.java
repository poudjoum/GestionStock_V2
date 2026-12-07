package com.jumpy.tech.gestionstock.gestiondestock.dto;

import java.util.List;

/**
 * Ce que l'import a fait, ou ferait, ligne par ligne.
 *
 * Le meme rapport sert a la simulation et a l'ecriture : c'est la seule facon de garantir que ce
 * que le commercant a vu avant de valider est ce qui est entre. Deux chemins distincts pour
 * « montrer » et pour « ecrire » finissent toujours par diverger, et l'ecart se decouvre apres
 * coup, sur un catalogue a moitie faux.
 *
 * @param simulation vrai si rien n'a ete ecrit — le rapport est alors une promesse, pas un constat
 * @param lues       lignes trouvees dans le fichier, en-tete exclu
 * @param creees     articles qui n'existaient pas
 * @param modifiees  articles deja presents, reconnus par leur code, dont les valeurs sont reprises
 * @param refusees   lignes que rien ne permet d'ecrire, chacune avec sa raison
 * @param conditionnements conditionnements crees ou repris depuis la feuille du meme nom ; zero
 *                   quand le classeur n'en a pas
 * @param stocksInitiaux articles dont le stock de depart est pose par l'import
 * @param avertissements lignes importees qui meritent un coup d'oeil — un stock initial laisse de
 *                   cote sur un article qui a deja bouge, un prix d'achat au-dessus du prix de
 *                   vente —, chacune avec sa raison
 */
public record RapportImportDto(
        boolean simulation,
        int lues,
        int creees,
        int modifiees,
        List<LigneRefuseeDto> refusees,
        int conditionnements,
        int stocksInitiaux,
        List<LigneRefuseeDto> avertissements) {

    public RapportImportDto(boolean simulation, int lues, int creees, int modifiees,
                            List<LigneRefuseeDto> refusees) {
        this(simulation, lues, creees, modifiees, refusees, 0, 0, List.of());
    }

    /** Le meme rapport, augmente des conditionnements de la seconde feuille et de leurs refus. */
    public RapportImportDto avecConditionnements(List<LigneRefuseeDto> toutesLesRefusees, int nombre) {
        return new RapportImportDto(simulation, lues, creees, modifiees, toutesLesRefusees, nombre,
                stocksInitiaux, avertissements);
    }

    /**
     * Une ligne que l'import laisse de cote.
     *
     * Le numero est celui du tableur, en-tete compris : c'est celui que le commercant lit dans la
     * marge de son fichier. Renvoyer un index a partir de zero l'obligerait a compter.
     *
     * @param ligne  numero de ligne tel qu'il s'affiche dans le tableur ; 0 pour un message qui
     *               porte sur une feuille entiere
     * @param code   le code lu, quand il y en a un — c'est par lui qu'on retrouve la ligne
     * @param raison ce qui manque ou ce qui ne va pas, dit en francais
     */
    public record LigneRefuseeDto(int ligne, String code, String raison) {
    }

    /** Le meme rapport, augmente d'un avertissement — sur une feuille entiere, la ligne vaut 0. */
    public RapportImportDto avecAvertissement(LigneRefuseeDto avertissement) {
        List<LigneRefuseeDto> tous = new java.util.ArrayList<>(avertissements);
        tous.add(avertissement);
        return new RapportImportDto(simulation, lues, creees, modifiees, refusees, conditionnements,
                stocksInitiaux, List.copyOf(tous));
    }

    /** Rien n'a ete ecrit, et rien ne le sera : le fichier ne portait aucune ligne. */
    public static RapportImportDto vide(boolean simulation) {
        return new RapportImportDto(simulation, 0, 0, 0, List.of());
    }

    /** Vrai quand tout passe : c'est la condition pour proposer la validation sans reserve. */
    public boolean sansRefus() {
        return refusees.isEmpty();
    }
}
