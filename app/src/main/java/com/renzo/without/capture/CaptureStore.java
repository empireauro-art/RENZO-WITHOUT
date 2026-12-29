package com.renzo.without.capture;

import android.content.Context;
import android.content.SharedPreferences;

import com.renzo.without.parser.Records;
import com.renzo.without.parser.SdkParser;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Capture-side adapter for the same SharedPreferences schema used by RecordStore.
 * The parser's canonical Records implementation remains the only place that writes
 * identifier keys and applies its validation/export rules.
 */
final class CaptureStore {
    private final Records records;
    private final SharedPreferences preferences;

    CaptureStore(Context context) {
        preferences = context.getSharedPreferences("records", Context.MODE_PRIVATE);
        records = new Records(new Records.Backend() {
            @Override public String get(String key) {
                return preferences.getString(key, null);
            }

            @Override public void write(Map<String, String> put, Collection<String> remove) {
                SharedPreferences.Editor editor = preferences.edit();
                for (String key : remove) editor.remove(key);
                for (Map.Entry<String, String> entry : put.entrySet()) {
                    editor.putString(entry.getKey(), entry.getValue());
                }
                editor.apply();
            }
        });
    }

    boolean isComplete(String packageName, SdkParser.Sdk sdk) {
        return packageName != null && sdk != null && sdk != SdkParser.Sdk.UNKNOWN
                && records.export(packageName, sdk) != null;
    }

    void save(String packageName, SdkParser.Result result, long timeMillis) {
        if (packageName == null || result == null || result.fields.isEmpty()) return;

        Set<String> allowed;
        switch (result.sdk) {
            case APPSFLYER:
                allowed = new HashSet<>(Arrays.asList("gaid", "af_id", "aid", "ua"));
                break;
            case SINGULAR:
                allowed = new HashSet<>(Arrays.asList("gaid", "sdid"));
                break;
            case ADJUST:
                allowed = new HashSet<>(Arrays.asList("gaid"));
                break;
            default:
                return;
        }

        result.fields.keySet().retainAll(allowed);
        String deviceGaid = preferences.getString("device_gaid", null);
        if (!result.fields.containsKey("gaid") && SdkParser.validGaid(deviceGaid)) {
            result.fields.put("gaid", deviceGaid);
        }
        if (!result.fields.isEmpty()) records.save(packageName, result, timeMillis);
    }
}
