import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { switchMap } from 'rxjs';
import { CadreConnexion } from '../design/cadre-connexion';
import { Session } from '../noyau/session';
import { messageDErreur } from '../noyau/erreurs';
import { Abonnements, InscriptionLibre, Tarifs } from '../abonnement/abonnement.service';

/**
 * Inscrire son commerce, seul, depuis le lien de l'application.
 *
 * Deux blocs : le commerce, puis le gerant qui l'administrera. A la validation, le commerce est
 * cree « en attente », et le gerant connecte aussitot sur l'assistant de demarrage : il configure
 * son magasin pendant que l'editeur l'active. Rien a recopier depuis un courriel, aucun mot de
 * passe provisoire — il a choisi le sien.
 */
@Component({
  selector: 'app-inscription',
  imports: [
    CadreConnexion,
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
  ],
  templateUrl: './inscription.html',
  styleUrl: './inscription.css',
})
export class Inscription implements OnInit {
  private readonly abonnements = inject(Abonnements);
  private readonly session = inject(Session);
  private readonly router = inject(Router);

  protected readonly saisie = signal<InscriptionLibre>({
    nomCommerce: '',
    telephone: '',
    ville: '',
    nomGerant: '',
    prenomGerant: '',
    identifiant: '',
    courriel: '',
    motDePasse: '',
    siteWeb: '',
  });
  protected readonly confirmation = signal('');
  protected readonly tarifs = signal<Tarifs | null>(null);
  protected readonly enCours = signal(false);
  protected readonly erreur = signal<string | null>(null);

  /** Un an a compter d'aujourd'hui : ce que l'inscription offre. */
  protected readonly offertJusquau = computed(() => {
    const date = new Date();
    date.setMonth(date.getMonth() + (this.tarifs()?.moisOfferts ?? 12));
    return date;
  });

  protected readonly motsDePasseDifferents = computed(
    () => this.confirmation().length > 0 && this.confirmation() !== this.saisie().motDePasse,
  );

  protected readonly complet = computed(() => {
    const s = this.saisie();
    return (
      !!s.nomCommerce.trim() &&
      s.telephone.replace(/\D/g, '').length >= 8 &&
      !!s.nomGerant.trim() &&
      s.identifiant.trim().length >= 3 &&
      /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(s.courriel.trim()) &&
      s.motDePasse.length >= 8 &&
      this.confirmation() === s.motDePasse
    );
  });

  ngOnInit(): void {
    // Les tarifs sont un plus : sans eux, l'annee offerte s'annonce quand meme.
    this.abonnements.tarifs().subscribe({ next: (t) => this.tarifs.set(t), error: () => undefined });
  }

  protected champ<K extends keyof InscriptionLibre>(cle: K, valeur: InscriptionLibre[K]): void {
    this.saisie.update((s) => ({ ...s, [cle]: valeur }));
  }

  protected soumettre(): void {
    if (this.enCours() || !this.complet()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    const s = this.saisie();
    const saisie: InscriptionLibre = {
      ...s,
      nomCommerce: s.nomCommerce.trim(),
      telephone: s.telephone.trim(),
      ville: s.ville.trim(),
      nomGerant: s.nomGerant.trim(),
      prenomGerant: s.prenomGerant.trim(),
      identifiant: s.identifiant.trim(),
      courriel: s.courriel.trim(),
    };
    this.abonnements
      .inscrire(saisie)
      .pipe(switchMap((faite) => this.session.seConnecter(faite.identifiant, saisie.motDePasse)))
      .subscribe({
        // Directement a l'assistant : c'est la qu'on prepare son magasin en attendant l'activation.
        next: () => void this.router.navigateByUrl('/demarrage'),
        error: (echec: unknown) => {
          this.enCours.set(false);
          this.erreur.set(messageDErreur(echec, "L'inscription n'a pas pu aboutir. Réessayez."));
        },
      });
  }
}
