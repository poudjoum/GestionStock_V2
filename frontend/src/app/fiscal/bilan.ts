import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { EnTetePage, OptionSelecteur, Section, Selecteur, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { ecart, iso, variation } from '../rapports/periodes';
import { Alertes } from './alertes';
import { Bilan, Fiscal, PeriodeBilan, Poste, nomDePeriode, periodeVoisine } from './fiscal.service';

/** Ce que le commerce a gagne ce mois, ce trimestre ou cette annee. */
@Component({
  selector: 'app-bilan',
  imports: [Alertes, DecimalPipe, MatButtonModule, MatIconModule, EnTetePage, Section, Selecteur, Tuile],
  templateUrl: './bilan.html',
})
export class BilanEcran implements OnInit {
  private readonly service = inject(Fiscal);
  private readonly aujourdhui = iso(new Date());

  protected readonly periodes: OptionSelecteur<PeriodeBilan>[] = [
    { valeur: 'MOIS', libelle: 'Mois' },
    { valeur: 'TRIMESTRE', libelle: 'Trimestre' },
    { valeur: 'ANNEE', libelle: 'Année' },
  ];
  protected readonly periode = signal<PeriodeBilan>('MOIS');
  protected readonly jour = signal(this.aujourdhui);
  protected readonly bilan = signal<Bilan | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  private demande = 0;

  protected readonly nom = computed(() => nomDePeriode(this.periode(), periodeVoisine(this.periode(), this.jour(), 0)));
  protected readonly nomPrecedent = computed(() => nomDePeriode(this.periode(), periodeVoisine(this.periode(), this.jour(), -1)));
  protected readonly derniere = computed(() => periodeVoisine(this.periode(), this.jour(), 1) > this.aujourdhui);
  protected readonly charges = computed(() => this.valeur('MARGE') - this.valeur('RESULTAT'));

  ngOnInit(): void {
    this.charger();
  }

  protected choisir(p: PeriodeBilan): void {
    this.periode.set(p);
    this.charger();
  }

  protected deplacer(pas: number): void {
    this.jour.set(periodeVoisine(this.periode(), this.jour(), pas));
    this.charger();
  }

  protected valeur(code: string): number {
    return this.poste(code)?.montant ?? 0;
  }

  protected evolution(code: string): string {
    const p = this.poste(code);
    const v = ecart(p?.montant, p?.precedent);
    const avant = { MOIS: 'au mois d’avant', TRIMESTRE: 'au trimestre d’avant', ANNEE: 'à l’année d’avant' }[this.periode()];
    // Une periode entamee contre une periode entiere : l'ecart ferait peur pour rien.
    return this.bilan()?.enCours ? 'Pas encore terminé' : v === null ? 'Hors taxe' : `${variation(v)} par rapport ${avant}`;
  }

  protected mois(jour: string): string {
    return nomDePeriode('MOIS', jour).split(' ')[0];
  }

  protected telecharger(): void {
    const b = this.bilan()!;
    this.envoi.set(true);
    this.service.classeur(this.periode(), b.debut).subscribe({
      next: (contenu) => {
        this.envoi.set(false);
        const url = URL.createObjectURL(contenu);
        const lien = document.createElement('a');
        lien.href = url;
        lien.download = `Bilan_${this.nom().replaceAll(' ', '_')}.xlsx`;
        lien.click();
        URL.revokeObjectURL(url);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Le classeur n’a pas pu être préparé.'));
      },
    });
  }

  private poste(code: string): Poste | undefined {
    return this.bilan()?.postes.find((p) => p.code === code);
  }

  private charger(): void {
    const demande = ++this.demande;
    this.erreur.set(null);
    this.bilan.set(null);
    this.service.bilan(this.periode(), this.jour()).subscribe({
      // Un clic rapide sur les fleches ne doit pas laisser la reponse d'avant ecraser la derniere.
      next: (b) => demande === this.demande && this.bilan.set(b),
      error: (echec: unknown) => demande === this.demande && this.erreur.set(messageDErreur(echec, 'Le bilan n’a pas pu être chargé.')),
    });
  }
}
