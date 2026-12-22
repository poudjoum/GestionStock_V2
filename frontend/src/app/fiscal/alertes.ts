import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/** Ce que le commercant doit savoir avant de lire les nombres. */
@Component({
  selector: 'app-alertes-fiscales',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (a of alertes(); track a) {
      <p class="carte !mt-0 mb-3 flex items-start gap-2 p-3 text-sm" role="status">
        <mat-icon aria-hidden="true" class="shrink-0" style="color: var(--gs-alerte)">info</mat-icon><span>{{ a }}</span>
      </p>
    }
  `,
})
export class Alertes {
  readonly alertes = input.required<string[]>();
}
