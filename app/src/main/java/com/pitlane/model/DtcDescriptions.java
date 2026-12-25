package com.pitlane.model;

import java.util.HashMap;
import java.util.Map;

/** Short French descriptions for common generic DTCs; unknown codes get their category. */
public final class DtcDescriptions {
    private static final Map<String, String> KNOWN = new HashMap<>();

    static {
        put("P0100", "Débitmètre d'air (MAF) - panne");
        put("P0101", "Débitmètre d'air (MAF) - plage/performance");
        put("P0102", "Débitmètre d'air (MAF) - signal faible");
        put("P0103", "Débitmètre d'air (MAF) - signal fort");
        put("P0105", "Capteur de pression d'admission (MAP) - panne");
        put("P0106", "Capteur MAP - plage/performance");
        put("P0110", "Capteur de température d'air (IAT) - panne");
        put("P0115", "Capteur de température moteur (ECT) - panne");
        put("P0116", "Capteur ECT - plage/performance");
        put("P0117", "Capteur ECT - signal faible");
        put("P0118", "Capteur ECT - signal fort");
        put("P0120", "Capteur de position papillon (TPS) - panne");
        put("P0121", "Capteur TPS - plage/performance");
        put("P0122", "Capteur TPS - signal faible");
        put("P0123", "Capteur TPS - signal fort");
        put("P0125", "Température moteur insuffisante pour la boucle fermée");
        put("P0128", "Thermostat - température moteur inférieure au seuil");
        put("P0130", "Sonde O2 (B1S1) - panne");
        put("P0131", "Sonde O2 (B1S1) - tension basse");
        put("P0132", "Sonde O2 (B1S1) - tension haute");
        put("P0133", "Sonde O2 (B1S1) - réponse lente");
        put("P0134", "Sonde O2 (B1S1) - aucune activité");
        put("P0135", "Chauffage sonde O2 (B1S1) - panne");
        put("P0141", "Chauffage sonde O2 (B1S2) - panne");
        put("P0171", "Mélange trop pauvre (banque 1)");
        put("P0172", "Mélange trop riche (banque 1)");
        put("P0300", "Ratés d'allumage aléatoires ou multiples");
        put("P0301", "Ratés d'allumage cylindre 1");
        put("P0302", "Ratés d'allumage cylindre 2");
        put("P0303", "Ratés d'allumage cylindre 3");
        put("P0304", "Ratés d'allumage cylindre 4");
        put("P0305", "Ratés d'allumage cylindre 5");
        put("P0306", "Ratés d'allumage cylindre 6");
        put("P0400", "Recirculation des gaz d'échappement (EGR) - débit");
        put("P0401", "Débit EGR insuffisant");
        put("P0420", "Rendement du catalyseur faible (banque 1)");
        put("P0430", "Rendement du catalyseur faible (banque 2)");
        put("P0440", "Système EVAP - panne");
        put("P0442", "Système EVAP - petite fuite");
        put("P0455", "Système EVAP - grosse fuite");
        put("P0500", "Capteur de vitesse véhicule - panne");
        put("P0505", "Réglage du ralenti - panne");
        put("P0562", "Tension batterie basse");
        put("P0563", "Tension batterie haute");
        put("P0600", "Bus de communication CAN - panne");
        put("P0700", "Système de transmission - demande de code");
        put("U0100", "Perte de communication avec l'ECM/PCM");
        put("U0121", "Perte de communication avec l'ABS");
    }

    private DtcDescriptions() {
    }

    private static void put(String code, String description) {
        KNOWN.put(code, description);
    }

    public static String describe(String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        String known = KNOWN.get(code.toUpperCase(java.util.Locale.US));
        if (known != null) {
            return known;
        }
        switch (code.charAt(0)) {
            case 'P':
                return "Groupe motopropulseur";
            case 'C':
                return "Châssis";
            case 'B':
                return "Carrosserie";
            case 'U':
                return "Réseau de communication";
            default:
                return "Code inconnu";
        }
    }
}
