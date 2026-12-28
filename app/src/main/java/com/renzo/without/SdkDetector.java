package com.renzo.without;

import android.content.pm.ApplicationInfo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** DEX signature detection for AppsFlyer, Singular and Adjust only. */
final class SdkDetector {
    private static final String[][] SIGNATURES = {
            {"APPSFLYER", "Lcom/appsflyer/"},
            {"SINGULAR", "Lcom/singular/sdk/"},
            {"ADJUST", "Lcom/adjust/sdk/"}
    };

    private SdkDetector() { }

    static Set<String> detect(ApplicationInfo info) throws IOException {
        if (info == null || info.sourceDir == null) return Collections.emptySet();

        List<String> apkPaths = new ArrayList<>();
        apkPaths.add(info.sourceDir);
        if (info.splitSourceDirs != null) {
            Collections.addAll(apkPaths, info.splitSourceDirs);
        }

        Set<String> found = new LinkedHashSet<>();
        byte[] buffer = new byte[65_536];

        for (String path : apkPaths) {
            if (path == null) continue;
            try (ZipFile zip = new ZipFile(path)) {
                for (ZipEntry entry : Collections.list(zip.entries())) {
                    if (!entry.getName().matches("classes\\d*\\.dex")) continue;
                    try (InputStream input = zip.getInputStream(entry)) {
                        String tail = "";
                        for (int count; (count = input.read(buffer)) > 0; ) {
                            String chunk = tail + new String(
                                    buffer, 0, count, StandardCharsets.ISO_8859_1);
                            for (String[] signature : SIGNATURES) {
                                if (chunk.contains(signature[1])) found.add(signature[0]);
                            }
                            tail = chunk.substring(Math.max(0, chunk.length() - 32));
                        }
                    }
                }
            }
        }
        return found;
    }

    /**
     * Loads a versioned cached result unless a user-requested full refresh is in progress.
     * UNAVAILABLE results are never cached, allowing a later retry.
     */
    static String detectCached(ApplicationInfo info, String packageName, long lastUpdateTime,
                               RecordStore store, boolean forceRefresh) throws IOException {
        if (!forceRefresh && store != null) {
            String cached = store.cachedSdkScan(packageName, lastUpdateTime);
            if (cached != null) return cached;
        }

        Set<String> detected = detect(info);
        String result = detected.isEmpty() ? "NOT FOUND" : String.join("+", detected);
        if (store != null) store.cacheSdkScan(packageName, lastUpdateTime, result);
        return result;
    }
}
