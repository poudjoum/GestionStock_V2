import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import type { Tiroir } from './caisse.service';

/**
 * Ce qu'un tiroir doit contenir et ce qu'on y a trouve, especes et cheques cote a cote.
 *
 * Lu de haut en bas comme on refait le compte a la main : le fond, plus ce qui est entre, moins ce
 * qui est sorti, egale l'attendu ; puis ce que le caissier a declare, ce que le gerant a recu, et
 * les ecarts. L'ecart officiel — recu moins attendu — est la ligne mise en avant.
 */
@Component({
  selector: 'app-tableau-tiroirs',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DecimalPipe],
  template: `
    @let e = especes();
    @let c = cheques();
    <table class="gs-tableau tiroirs">
      <thead>
        <tr>
          <th></th>
          <th class="gs-num">Espèces</th>
          <th class="gs-num">Chèques</th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <td>Fond d'ouverture</td>
          <td class="gs-num nombre">{{ e.fond ?? 0 | number: '1.0-0' }}</td>
          <td class="gs-num gs-encre-3">—</td>
        </tr>
        <tr>
          <td>+ Encaissé</td>
          <td class="gs-num nombre">{{ montant(e.encaisse) }}</td>
          <td class="gs-num nombre">{{ montant(c.encaisse) }}</td>
        </tr>
        <tr>
          <td>− Sorties</td>
          <td class="gs-num nombre">{{ e.sorties ?? 0 | number: '1.0-0' }}</td>
          <td class="gs-num nombre">{{ c.sorties ?? 0 | number: '1.0-0' }}</td>
        </tr>
        <tr>
          <td>− Versements</td>
          <td class="gs-num nombre">{{ e.versements ?? 0 | number: '1.0-0' }}</td>
          <td class="gs-num nombre">{{ c.versements ?? 0 | number: '1.0-0' }}</td>
        </tr>
        <tr class="fort">
          <td>= Attendu par le système</td>
          <td class="gs-num nombre">{{ montant(e.attendu) }}</td>
          <td class="gs-num nombre">{{ montant(c.attendu) }}{{ nombre(c.nombreAttendu) }}</td>
        </tr>
        <tr>
          <td>Déclaré par le caissier</td>
          <td class="gs-num nombre">{{ montant(e.declare) }}</td>
          <td class="gs-num nombre">{{ montant(c.declare) }}{{ nombre(c.nombreDeclare) }}</td>
        </tr>
        <tr>
          <td>Reçu par le gérant</td>
          <td class="gs-num nombre">{{ montant(e.recu) }}</td>
          <td class="gs-num nombre">{{ montant(c.recu) }}{{ nombre(c.nombreRecu) }}</td>
        </tr>
        <tr class="fort">
          <td>Écart officiel <span class="gs-encre-3 text-xs">(reçu − attendu)</span></td>
          <td class="gs-num nombre" [class]="ton(e.ecart)">{{ signe(e.ecart) }}</td>
          <td class="gs-num nombre" [class]="ton(c.ecart)">{{ signe(c.ecart) }}</td>
        </tr>
        @if (details()) {
          <tr>
            <td class="gs-encre-3">Écart du caissier <span class="text-xs">(déclaré − attendu)</span></td>
            <td class="gs-num nombre gs-encre-3">{{ signe(e.ecartCaissier) }}</td>
            <td class="gs-num nombre gs-encre-3">{{ signe(c.ecartCaissier) }}</td>
          </tr>
          <tr>
            <td class="gs-encre-3">Écart à la remise <span class="text-xs">(reçu − déclaré)</span></td>
            <td class="gs-num nombre gs-encre-3">{{ signe(e.ecartRemise) }}</td>
            <td class="gs-num nombre gs-encre-3">{{ signe(c.ecartRemise) }}</td>
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    .tiroirs { width: 100%; }
    .tiroirs tr.fort td { font-weight: 600; border-top: 1px solid var(--gs-trait); }
    .manque { color: var(--gs-danger); }
    .excedent { color: var(--gs-alerte); }
    .juste { color: var(--gs-vert-600); }
  `,
})
export class TableauTiroirs {
  readonly especes = input.required<Tiroir>();
  readonly cheques = input.required<Tiroir>();
  /** Les deux ecarts secondaires, qui disent ou le manque est apparu. */
  readonly details = input(true);

  private readonly format = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });

  protected montant(valeur: number | null | undefined): string {
    return valeur == null ? '—' : this.format.format(valeur);
  }

  protected nombre(valeur: number | null | undefined): string {
    return valeur == null ? '' : ` (${valeur})`;
  }

  protected signe(valeur: number | null | undefined): string {
    if (valeur == null) {
      return '—';
    }
    return (valeur > 0 ? '+' : '') + this.format.format(valeur);
  }

  protected ton(valeur: number | null | undefined): string {
    if (valeur == null) {
      return '';
    }
    return valeur < 0 ? 'manque' : valeur > 0 ? 'excedent' : 'juste';
  }
}
