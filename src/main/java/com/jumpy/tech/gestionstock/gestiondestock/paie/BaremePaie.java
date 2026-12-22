package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Un bareme enregistre par l'editeur, et le jour ou il prend effet. Le contenu est un {@link Bareme} en JSON. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "bareme_paie")
public class BaremePaie extends AbstractEntity {

    @Column(name = "effet_le", nullable = false)
    private LocalDate effetLe;
    @Column(name = "note", length = 300)
    private String note;
    @Column(name = "contenu", nullable = false, columnDefinition = "text")
    private String contenu;
}
