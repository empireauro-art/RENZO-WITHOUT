package com.renzo.without;

import android.content.Context;
import android.content.SharedPreferences;

import com.renzo.without.capture.CaptureEngine;
import com.renzo.without.parser.*;

import java.util.*;

final class RecordStore implements Records.Backend, CaptureEngine.Listener {
    private static final String DEX_CACHE_PREFIX = "dex_sdk/";
    private static final String DEX_STABLE_PREFIX = "dex_sdk_stable/";
    private static final Set<String> ALLOWED_SDKS =
            new HashSet<>(Arrays.asList("APPSFLYER", "SINGULAR", "ADJUST"));

    private final SharedPreferences p;
    final Records records = new Records(this);

    RecordStore(Context context) {
        p = context.getSharedPreferences("records", Context.MODE_PRIVATE);
        removeLegacyNonAllowlistedSingularFields();
    }

    private void removeLegacyNonAllowlistedSingularFields() {
        SharedPreferences.Editor editor = p.edit();
        boolean changed = false;
        for (String key : p.getAll().keySet()) {
            if (key.endsWith("/SINGULAR/install_id")) {
                editor.remove(key);
                changed = true;
            }
        }
        if (changed) editor.apply();
    }

    @Override public String get(String key) {
        return p.getString(key, null);
    }

    @Override public void write(Map<String, String> put, Collection<String> remove) {
        SharedPreferences.Editor editor = p.edit();
        for (String key : remove) editor.remove(key);
        for (Map.Entry<String, String> entry : put.entrySet()) {
            editor.putString(entry.getKey(), entry.getValue());
        }
        editor.apply();
    }

    @Override public void onIdentifiers(String packageName, SdkParser.Result result, long time) {
        records.save(packageName, result, time);
    }

    @Override public void onConnection(String packageName, String host, String protocol, long time) { }

    @Override public void onError(String message) { }

    Set<String> selected() {
        return new HashSet<>(p.getStringSet("selected", new HashSet<>()));
    }

    void setSelected(Set<String> values) {
        p.edit().putStringSet("selected", new HashSet<>(values)).apply();
    }

    String active() {
        return get("active");
    }

    void setActive(String packageName) {
        p.edit().putString("active", packageName).apply();
    }

    String deviceGaid() {
        return get("device_gaid");
    }

    void setDeviceGaid(String gaid) {
        if (gaid == null || !SdkParser.validGaid(gaid)) {
            p.edit().remove("device_gaid").apply();
        } else {
            p.edit().putString("device_gaid", gaid).apply();
        }
    }

    SdkParser.Sdk choice(String packageName) {
        String value = get("choice/" + packageName);
        if (value == null) return null;
        try {
            return SdkParser.Sdk.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    void choose(String packageName, SdkParser.Sdk sdk) {
        if (packageName != null && sdk != null && sdk != SdkParser.Sdk.UNKNOWN) {
            p.edit().putString("choice/" + packageName, sdk.name()).apply();
        }
    }

    String cachedSdkScan(String packageName, long lastUpdateTime) {
        if (packageName == null) return null;

        // Once the user has identified this package's SDK, keep that classification
        // stable across app relaunches and version updates. Only manual refresh replaces it.
        String stable = p.getString(DEX_STABLE_PREFIX + packageName, null);
        if (stable != null) return stable;

        if (lastUpdateTime <= 0L) return null;
        return p.getString(scanKey(packageName, lastUpdateTime), null);
    }

    void cacheSdkScan(String packageName, long lastUpdateTime, String result) {
        if (packageName == null || lastUpdateTime <= 0L || result == null) {
            return;
        }

        String normalized = normalizeSdkResult(result);
        if (normalized == null) return;

        String currentKey = scanKey(packageName, lastUpdateTime);
        String packagePrefix = DEX_CACHE_PREFIX + packageName + ":";
        SharedPreferences.Editor editor = p.edit();

        // Keep one version per installed package. An app update invalidates its old DEX result.
        for (String key : p.getAll().keySet()) {
            if (key.startsWith(packagePrefix) && !key.equals(currentKey)) {
                editor.remove(key);
            }
        }
        editor.putString(currentKey, normalized);
        editor.putString(DEX_STABLE_PREFIX + packageName, normalized).apply();
    }

    private static String scanKey(String packageName, long lastUpdateTime) {
        return DEX_CACHE_PREFIX + packageName + ":" + lastUpdateTime;
    }

    private static String normalizeSdkResult(String value) {
        if ("NOT FOUND".equals(value) || "UNAVAILABLE".equals(value)) return value;

        LinkedHashSet<String> accepted = new LinkedHashSet<>();
        for (String item : value.split("\\+")) {
            String sdk = item.trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_SDKS.contains(sdk)) accepted.add(sdk);
        }
        if (accepted.isEmpty()) return null;
        return String.join("+", accepted);
    }
}
