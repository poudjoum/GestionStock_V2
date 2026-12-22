package com.jumpy.tech.gestionstock.gestiondestock.rh;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/**
 * Les jours ouvrables au Cameroun : du lundi au samedi, hors jours feries.
 *
 * Les fetes musulmanes n'y sont pas : elles se fixent a la lune, quelques jours avant. Le nombre de
 * jours d'un conge reste donc corrigeable a la saisie.
 */
public final class JoursOuvrables {

    private static final Set<MonthDay> FERIES = Set.of(MonthDay.of(1, 1), MonthDay.of(2, 11), MonthDay.of(5, 1),
            MonthDay.of(5, 20), MonthDay.of(8, 15), MonthDay.of(12, 25));

    private JoursOuvrables() {
    }

    /** Bornes comprises ; zero si la fin precede le debut. */
    public static int entre(LocalDate debut, LocalDate fin) {
        int jours = 0;
        for (LocalDate j = debut; !j.isAfter(fin); j = j.plusDays(1)) {
            if (ouvrable(j)) {
                jours++;
            }
        }
        return jours;
    }

    static boolean ouvrable(LocalDate jour) {
        if (jour.getDayOfWeek() == DayOfWeek.SUNDAY || FERIES.contains(MonthDay.from(jour))) {
            return false;
        }
        LocalDate paques = paques(jour.getYear());
        // Le vendredi saint et l'Ascension.
        return !jour.equals(paques.minusDays(2)) && !jour.equals(paques.plusDays(39));
    }

    /** Le dimanche de Paques (methode de Butcher-Meeus). */
    static LocalDate paques(int annee) {
        int a = annee % 19;
        int b = annee / 100;
        int c = annee % 100;
        int h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
        int l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int n = h + l - 7 * m + 114;
        return LocalDate.of(annee, n / 31, n % 31 + 1);
    }
}
