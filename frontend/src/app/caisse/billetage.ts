import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { COUPURES, totalDe } from './caisse.service';

/**
 * Compter un tiroir coupure par coupure.
 *
 * Une ligne par coupure, le nombre de billets ou de pieces, et le total qui se fait tout seul.
 * C'est ce detail qui, devant un ecart, permet de retrouver l'erreur — un billet de 2 000 compte
 * pour un de 1 000 — au lieu de seulement la constater.
 */
@Component({
  selector: 'app-billetage',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DecimalPipe, FormsModule],
  template: `
    <table class="gs-tableau billetage">
      <thead>
        <tr>
          <th>Coupure</th>
          <th class="gs-num">Nombre</th>
          <th class="gs-num">Montant</th>
        </tr>
      </thead>
      <tbody>
        @for (c of coupures; track c) {
          <tr>
            <td class="nombre">{{ c | number: '1.0-0' }}</td>
            <td class="gs-num">
              <input
                class="saisie"
                type="number"
                min="0"
                step="1"
                inputmode="numeric"
                [attr.aria-label]="'Nombre de ' + c"
                [disabled]="desactive()"
                [ngModel]="quantites()[c] ?? null"
                (ngModelChange)="changer(c, $event)"
              />
            </td>
            <td class="gs-num nombre">{{ c * (quantites()[c] ?? 0) | number: '1.0-0' }}</td>
          </tr>
        }
      </tbody>
      <tfoot>
        <tr>
          <th colspan="2">{{ libelle() }}</th>
          <th class="gs-num nombre">{{ total() | number: '1.0-0' }} F</th>
        </tr>
      </tfoot>
    </table>
  `,
  styles: `
    .billetage { width: 100%; }
    .billetage tfoot th { font-weight: 600; border-top: 1px solid var(--gs-trait); padding-top: 8px; }
    .saisie {
      width: 5.5rem;
      padding: 4px 6px;
      text-align: right;
      font: inherit;
      border: 1px solid var(--gs-trait);
      border-radius: 6px;
      background: var(--gs-surface, transparent);
      color: inherit;
    }
  `,
})
export class Billetage {
  readonly quantites = model<Record<number, number | null>>({});
  readonly libelle = input('Total compté');
  readonly desactive = input(false);

  protected readonly coupures = COUPURES;
  readonly total = computed(() => totalDe(this.quantites()));

  protected changer(coupure: number, valeur: number | null): void {
    const quantite = valeur == null || isNaN(valeur) ? null : Math.max(0, Math.floor(valeur));
    this.quantites.update((q) => ({ ...q, [coupure]: quantite }));
  }
}
