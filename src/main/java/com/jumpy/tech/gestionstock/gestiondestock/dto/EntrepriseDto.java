package com.jumpy.tech.gestionstock.gestiondestock.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class EntrepriseDto {

    /** Le taux en vigueur au Cameroun, retenu quand l'enregistrement n'en precise pas d'autre. */
    public static final BigDecimal TAUX_TVA_PAR_DEFAUT = new BigDecimal("19.25");

    private Long id;
    private String nom;

    private String description;

    private AdresseDto adresse;

    private String registreCommerce;

    private String email;

    private String photo;

    private String tel;

    private String siteWeb;

    /** Le numero d'identifiant unique aupres des impots, imprime sur le ticket et la facture. */
    private String niu;

    /**
     * Le logo, encode en data URI, tel qu'il s'imprime en tete du ticket.
     *
     * Le navigateur le reduit a 384 pixels de large avant de l'envoyer : c'est la largeur de la
     * tete d'une imprimante 80 mm, et au-dela on transporterait des pixels que le papier ne rend
     * pas.
     */
    private String logo;

    /** Si l'entreprise collecte la TVA. Vrai par defaut. */
    private Boolean assujettieTva;

    /** Taux applique par defaut, en pourcentage. 19,25 au Cameroun. */
    private BigDecimal tauxTva;
    /** Jours d'alerte avant la date d'un lot, sauf article qui en decide autrement. */
    private Integer delaiAlertePeremption;
    /** Jours de ventes que couvre la proposition de reapprovisionnement. */
    private Integer joursCouverture;
    /** Les resumes par courriel : la semaine le lundi, la veille chaque matin. */
    private Boolean resumeHebdo;
    private Boolean resumeQuotidien;

    /** Si les tickets rapportent des points de fidelite. Vrai par defaut. */
    private Boolean fideliteActive;

    /** Ce qu'il faut payer, TTC et sur un seul ticket, pour un point. 10 000 par defaut. */
    private BigDecimal montantParPoint;

    /**
     * Ou le client consulte son ticket : l'adresse que porte le QR. En lecture seule.
     *
     * Le front ne peut pas la deviner : ouvert sur le reseau du magasin, il ne connait que
     * `http://192.168.1.100:9093`, une adresse qui ne mene nulle part depuis le telephone d'un
     * client. C'est `ADRESSE_PUBLIQUE`, lue par le serveur.
     */
    private String adresseTickets;

    public static final BigDecimal MONTANT_PAR_POINT_PAR_DEFAUT = new BigDecimal("10000");

    @JsonIgnore
    private List<UserDto> user;

    public static EntrepriseDto fromEntity(Entreprise en) {
        if(en==null) {
            return null;
        }
        return EntrepriseDto.builder()
                .id(en.getId())
                .nom(en.getNom())
                .description(en.getDescription())
                .registreCommerce(en.getRegistreCommerce())
                .email(en.getEmail_Entreprise())
                .siteWeb(en.getSiteWeb())
                .tel(en.getTel())
                .adresse(AdresseDto.fromEntity(en.getAdresse()))
                .niu(en.getNiu())
                .logo(en.getLogo())
                .assujettieTva(en.isAssujettieTva())
                .tauxTva(en.getTauxTva())
                .delaiAlertePeremption(en.getDelaiAlertePeremption())
                .joursCouverture(en.getJoursCouverture())
                .resumeHebdo(en.isResumeHebdo())
                .resumeQuotidien(en.isResumeQuotidien())
                .fideliteActive(en.isFideliteActive())
                .montantParPoint(en.getMontantParPoint())
                .build();

    }
    /** Le montant pour un point, ou celui par defaut s'il manque ou n'est pas positif. */
    public static BigDecimal montantParPoint(BigDecimal propose) {
        return propose == null || propose.signum() <= 0 ? MONTANT_PAR_POINT_PAR_DEFAUT : propose;
    }

    public static Entreprise toEntity(EntrepriseDto dto) {
        if(dto==null) {
            return null;
        }
        Entreprise en=new Entreprise();
        en.setId(dto.getId());
        en.setNom(dto.getNom());
        en.setDescription(dto.getDescription());

        en.setRegistreCommerce(dto.getRegistreCommerce());
        en.setEmail_Entreprise(dto.getEmail());
        en.setSiteWeb(dto.getSiteWeb());
        en.setTel(dto.getTel());
        en.setAdresse(AdresseDto.toEntity(dto.getAdresse()));
        en.setNiu(dto.getNiu());
        en.setLogo(dto.getLogo());
        // Une entreprise est assujettie sauf mention contraire : c'est le cas courant, et une
        // omission ne doit pas la faire passer pour exoneree.
        en.setAssujettieTva(dto.getAssujettieTva() == null || dto.getAssujettieTva());
        en.setTauxTva(dto.getTauxTva() == null ? TAUX_TVA_PAR_DEFAUT : dto.getTauxTva());
        en.setFideliteActive(dto.getFideliteActive() == null || dto.getFideliteActive());
        en.setMontantParPoint(montantParPoint(dto.getMontantParPoint()));

        return en;
    }
}
