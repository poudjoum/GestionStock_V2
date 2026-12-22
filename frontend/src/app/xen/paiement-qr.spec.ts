import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PaiementQr } from './paiement-qr';
import { PaiementXen, StatutPaiementXen, Xen } from './xen.service';

const demande: PaiementXen = {
  id: 7,
  usage: 'VENTE',
  idFacture: 3,
  montant: 2443,
  reference: 'MP-ABCDEFGH23',
  adresse: 'https://xen.exemple.test/payer/MP-ABCDEFGH23',
  statut: 'EN_ATTENTE',
  expireLe: null,
  numeroClient: null,
  motif: null,
  idReglement: null,
};
const en = (statut: StatutPaiementXen) => of({ ...demande, statut });

describe('PaiementQr', () => {
  const xen = { suivre: vi.fn(), annuler: vi.fn() };
  let ecran: ComponentFixture<PaiementQr>;
  let finis: StatutPaiementXen[];

  beforeEach(() => {
    vi.useFakeTimers();
    xen.suivre.mockReset().mockReturnValue(en('EN_ATTENTE'));
    xen.annuler.mockReset();
    TestBed.configureTestingModule({ providers: [{ provide: Xen, useValue: xen }] });
    ecran = TestBed.createComponent(PaiementQr);
    ecran.componentRef.setInput('paiement', demande);
    finis = [];
    ecran.componentInstance.fini.subscribe((p) => finis.push(p.statut));
    ecran.detectChanges();
  });
  afterEach(() => {
    ecran.destroy();
    vi.useRealTimers();
  });

  const texte = () => (ecran.nativeElement as HTMLElement).textContent ?? '';
  const annuler = () => (ecran.nativeElement as HTMLElement).querySelector('button')!.click();

  it('montre le QR et son code, et attend le client', () => {
    expect(ecran.nativeElement.querySelector('svg.qr')).toBeTruthy();
    expect(texte()).toContain('MP-ABCDEFGH23');
    vi.advanceTimersByTime(6000);
    expect(xen.suivre).toHaveBeenCalledTimes(3);
    expect(finis).toEqual([]);
  });

  it('rend la main une seule fois quand le client a payé', () => {
    xen.suivre.mockReturnValue(en('PAYE'));
    vi.advanceTimersByTime(6000);
    expect(finis).toEqual(['PAYE']);
  });

  it('continue après une coupure', () => {
    xen.suivre.mockReturnValueOnce(throwError(() => new Error('réseau')));
    vi.advanceTimersByTime(2000);
    ecran.detectChanges();
    expect(texte()).toContain('Connexion perdue');
    xen.suivre.mockReturnValue(en('PAYE'));
    vi.advanceTimersByTime(2000);
    expect(finis).toEqual(['PAYE']);
  });

  it('dit « payé » quand l’annulation arrive trop tard', () => {
    xen.annuler.mockReturnValue(en('PAYE'));
    annuler();
    expect(finis).toEqual(['PAYE']);
  });

  it('garde le QR quand l’annulation échoue', () => {
    xen.annuler.mockReturnValue(throwError(() => new Error('réseau')));
    annuler();
    ecran.detectChanges();
    expect(finis).toEqual([]);
    expect(texte()).toContain('n’a pas pu être annulé');
  });
});
