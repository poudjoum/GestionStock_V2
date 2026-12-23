package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;

import java.util.List;

/** Ou l'argent se trouve, et par quels moyens on paie depuis cet endroit. */
public enum TypeCompte {
    CAISSE(ModeReglement.ESPECES),
    BANQUE(ModeReglement.VIREMENT, ModeReglement.CHEQUE),
    MOBILE_MONEY(ModeReglement.MOBILE_MONEY),
    XEN(ModeReglement.XEN),
    AUTRE(ModeReglement.AUTRE, ModeReglement.ESPECES, ModeReglement.VIREMENT, ModeReglement.CHEQUE, ModeReglement.MOBILE_MONEY);

    private final List<ModeReglement> moyens;

    TypeCompte(ModeReglement... moyens) {
        this.moyens = List.of(moyens);
    }

    /** Le premier est celui qu'on suppose quand rien n'est dit. */
    public List<ModeReglement> moyens() {
        return moyens;
    }
}
