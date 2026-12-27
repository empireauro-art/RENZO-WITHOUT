package com.renzo.without;

import android.content.pm.ApplicationInfo;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** DETECTED means SDK class names exist in the APK, nothing more. */
final class SdkDetector {
    private static final String[][] SIGNATURES = {
            {"APPSFLYER", "Lcom/appsflyer/"}, {"SINGULAR", "Lcom/singular/sdk/"}, {"ADJUST", "Lcom/adjust/sdk/"}};

    static Set<String> detect(ApplicationInfo info) throws java.io.IOException {
        List<String> apks = new ArrayList<>();
        apks.add(info.sourceDir);
        if (info.splitSourceDirs != null) Collections.addAll(apks, info.splitSourceDirs);
        Set<String> found = new LinkedHashSet<>();
        byte[] buf = new byte[65536];
        for (String path : apks) {
            try (ZipFile zip = new ZipFile(path)) {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    if (!e.getName().matches("classes\\d*\\.dex")) continue;
                    try (InputStream in = zip.getInputStream(e)) {
                        String tail = "";
                        for (int n; (n = in.read(buf)) > 0; ) {
                            String chunk = tail + new String(buf, 0, n, StandardCharsets.ISO_8859_1);
                            for (String[] s : SIGNATURES) if (chunk.contains(s[1])) found.add(s[0]);
                            tail = chunk.substring(Math.max(0, chunk.length() - 32));
                        }
                    }
                }
            }
        }
        return found;
    }
}
