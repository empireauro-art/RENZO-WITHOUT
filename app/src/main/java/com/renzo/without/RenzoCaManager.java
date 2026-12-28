package com.renzo.without;

import android.content.Intent;
import android.provider.Settings;

import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Enumeration;
import java.util.Locale;

/**
 * Checks whether a user/system trust store contains a certificate named RENZO Root CA.
 * Android does not permit silent CA installation; this class intentionally does not
 * fabricate trust or claim HTTPS interception is enabled.
 */
final class RenzoCaManager {
    private RenzoCaManager() { }

    static boolean isRenzoCaTrusted() {
        try {
            KeyStore trustStore = KeyStore.getInstance("AndroidCAStore");
            trustStore.load(null);
            Enumeration<String> aliases = trustStore.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                Certificate certificate = trustStore.getCertificate(alias);
                if (!(certificate instanceof X509Certificate)) continue;

                String subject = ((X509Certificate) certificate)
                        .getSubjectX500Principal().getName()
                        .toLowerCase(Locale.ROOT);
                if (subject.contains("renzo root ca")
                        || alias.toLowerCase(Locale.ROOT).contains("renzo root ca")) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    static Intent securitySettingsIntent() {
        return new Intent(Settings.ACTION_SECURITY_SETTINGS);
    }
}
