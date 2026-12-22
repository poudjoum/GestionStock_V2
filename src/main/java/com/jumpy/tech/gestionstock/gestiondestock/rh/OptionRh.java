package com.jumpy.tech.gestionstock.gestiondestock.rh;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import org.springframework.stereotype.Component;

/** L'option « RH et paie » : ouverte par l'editeur, commerce par commerce. */
@Component
public class OptionRh {

    private final EntrepriseRepository entreprises;
    private final Cloisonnement cloisonnement;

    public OptionRh(EntrepriseRepository entreprises, Cloisonnement cloisonnement) {
        this.entreprises = entreprises;
        this.cloisonnement = cloisonnement;
    }

    public boolean active() {
        Long id = cloisonnement.entrepriseCourante();
        return id != null && entreprises.findById(id).map(Entreprise::isRhPaieActive).orElse(false);
    }

    /** Le commerce de l'appelant, si l'option lui est ouverte. Tout passe par ici, lecture comprise. */
    public Entreprise exiger() {
        Long id = cloisonnement.entrepriseCourante();
        Entreprise entreprise = (id == null ? java.util.Optional.<Entreprise>empty() : entreprises.findById(id))
                .orElseThrow(() -> new EntityNotFoundException("Ce compte n'est rattaché à aucun commerce",
                        ErrorCodes.ENTREPRISE_NOT_FOUND));
        if (!entreprise.isRhPaieActive()) {
            throw new AccesRefuseException("La paie et les ressources humaines ne sont pas ouvertes pour ce commerce. "
                    + "Demandez l'option à l'éditeur.", ErrorCodes.RH_PAIE_FERMEE);
        }
        return entreprise;
    }
}
