package com.jumpy.tech.gestionstock.gestiondestock.caisse;

import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.JournalDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.RapportDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.TiroirDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.TotalParModeDto;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Site;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SessionCaisseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.site.SiteCourant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Le rapport journalier de la caisse : tous les tiroirs d'une journee, et ce qui est entre sans.
 *
 * Une journee est celle ou le tiroir a ete ouvert, lue dans le fuseau du commerce : un caissier
 * qui ferme a une heure du matin rend des comptes pour la veille, pas pour le lendemain.
 */
@Service
public class JournalDeCaisse {

    private final SessionsDeCaisse sessions;
    private final SessionCaisseRepository sessionRepository;
    private final ReglementRepository reglementRepository;
    private final Cloisonnement cloisonnement;
    private final SiteCourant siteCourant;
    private final ZoneId fuseau;

    public JournalDeCaisse(SessionsDeCaisse sessions, SessionCaisseRepository sessionRepository,
                           ReglementRepository reglementRepository, Cloisonnement cloisonnement,
                           SiteCourant siteCourant,
                           @Value("${app.fuseauHoraire:Africa/Douala}") String fuseauHoraire) {
        this.sessions = sessions;
        this.sessionRepository = sessionRepository;
        this.reglementRepository = reglementRepository;
        this.cloisonnement = cloisonnement;
        this.siteCourant = siteCourant;
        this.fuseau = ZoneId.of(fuseauHoraire);
    }

    /**
     * Le journal d'un jour — aujourd'hui sans date — pour un magasin, ou pour tous sans magasin.
     */
    public JournalDto journal(LocalDate jour, Long idSite) {
        if (!siteCourant.voitTousLesSites()) {
            throw new AccesRefuseException("Le journal de caisse est une lecture de gestion",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        LocalDate date = jour == null ? LocalDate.now(fuseau) : jour;
        Site site = idSite == null ? null : siteCourant.accessible(idSite);
        Long entreprise = cloisonnement.entrepriseCourante();
        var debut = date.atStartOfDay(fuseau).toInstant();
        var fin = date.plusDays(1).atStartOfDay(fuseau).toInstant();

        List<SessionCaisse> tiroirs = entreprise == null ? List.of()
                : sessionRepository.ouvertesEntre(entreprise, idSite, debut, fin);
        List<RapportDto> rapports = tiroirs.stream().map(sessions::rapportDeGestion).toList();

        Map<ModeReglement, TotalParModeDto> autres = new EnumMap<>(ModeReglement.class);
        TotalParModeDto bons = new TotalParModeDto(ModeReglement.BON_ACHAT, BigDecimal.ZERO, 0);
        for (RapportDto rapport : rapports) {
            rapport.getAutres().forEach(a -> ajouter(autres, a));
            if (rapport.getBonsAchat() != null) {
                bons.setMontant(bons.getMontant().add(rapport.getBonsAchat().getMontant()));
                bons.setNombre(bons.getNombre() + rapport.getBonsAchat().getNombre());
            }
        }

        List<TotalParModeDto> horsSession = new ArrayList<>();
        if (entreprise != null) {
            for (Object[] ligne : reglementRepository.horsSession(entreprise, idSite, debut, fin)) {
                ModeReglement mode = (ModeReglement) ligne[0];
                TotalParModeDto total = new TotalParModeDto(mode, (BigDecimal) ligne[1], (Long) ligne[2]);
                if (mode == ModeReglement.BON_ACHAT) {
                    bons.setMontant(bons.getMontant().add(total.getMontant()));
                    bons.setNombre(bons.getNombre() + total.getNombre());
                } else {
                    horsSession.add(total);
                }
            }
        }

        BigDecimal dansLesTiroirs = rapports.stream().map(RapportDto::getTotalEncaisse)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal horsTiroirs = horsSession.stream().map(TotalParModeDto::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return JournalDto.builder()
                .jour(date)
                .idSite(site == null ? null : site.getId())
                .nomSite(site == null ? null : site.getNom())
                .sessions(rapports)
                .totalEspeces(somme(ModeReglement.ESPECES, rapports, RapportDto::getEspeces))
                .totalCheques(somme(ModeReglement.CHEQUE, rapports, RapportDto::getCheques))
                .autres(new ArrayList<>(autres.values()))
                .bonsAchat(bons.getNombre() == 0 ? null : bons)
                .horsSession(horsSession)
                .totalEncaisse(dansLesTiroirs.add(horsTiroirs))
                .nombreSessions(rapports.size())
                .nombreNonValidees((int) rapports.stream()
                        .filter(r -> r.getSession().getStatut() != StatutSessionCaisse.VALIDEE).count())
                .build();
    }

    private static void ajouter(Map<ModeReglement, TotalParModeDto> totaux, TotalParModeDto ligne) {
        TotalParModeDto total = totaux.computeIfAbsent(ligne.getMode(),
                m -> new TotalParModeDto(m, BigDecimal.ZERO, 0));
        total.setMontant(total.getMontant().add(ligne.getMontant()));
        total.setNombre(total.getNombre() + ligne.getNombre());
    }

    /**
     * La somme des tiroirs pour un moyen de paiement. Un montant que certains tiroirs n'ont pas
     * encore — le recu d'une caisse non validee — s'additionne sur ceux qui l'ont.
     */
    private static TiroirDto somme(ModeReglement mode, List<RapportDto> rapports, Function<RapportDto, TiroirDto> quoi) {
        List<TiroirDto> tiroirs = rapports.stream().map(quoi).toList();
        return TiroirDto.builder()
                .mode(mode)
                .fond(total(tiroirs, TiroirDto::getFond))
                .encaisse(total(tiroirs, TiroirDto::getEncaisse))
                .nombreEncaissements(tiroirs.stream().mapToLong(TiroirDto::getNombreEncaissements).sum())
                .sorties(total(tiroirs, TiroirDto::getSorties))
                .versements(total(tiroirs, TiroirDto::getVersements))
                .attendu(total(tiroirs, TiroirDto::getAttendu))
                .nombreAttendu(mode == ModeReglement.CHEQUE ? tiroirs.stream()
                        .mapToInt(t -> t.getNombreAttendu() == null ? 0 : t.getNombreAttendu()).sum() : null)
                .declare(total(tiroirs, TiroirDto::getDeclare))
                .recu(total(tiroirs, TiroirDto::getRecu))
                .ecart(total(tiroirs, TiroirDto::getEcart))
                .build();
    }

    private static BigDecimal total(List<TiroirDto> tiroirs, Function<TiroirDto, BigDecimal> champ) {
        return tiroirs.stream().map(champ).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
