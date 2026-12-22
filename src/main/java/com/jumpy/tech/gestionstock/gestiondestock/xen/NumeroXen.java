package com.jumpy.tech.gestionstock.gestiondestock.xen;

/** Un numero tel que Xen l'attend : +237690000000. */
final class NumeroXen {

    private NumeroXen() {
    }

    /** Accepte les espaces, le 00, et le numero camerounais a neuf chiffres ecrit sans indicatif. */
    static String lire(String saisi) {
        String n = saisi == null ? "" : saisi.replaceAll("[\\s.()-]", "");
        if (n.startsWith("00")) {
            n = "+" + n.substring(2);
        } else if (n.matches("[26]\\d{8}")) {
            n = "+237" + n;
        }
        if (!n.matches("\\+[1-9]\\d{7,14}") || (n.startsWith("+237") && n.length() != 13)) {
            throw PaiementsXen.invalide("Ce numéro Xen n'est pas valide", "Exemple : +237 690 00 00 00");
        }
        return n;
    }
}
