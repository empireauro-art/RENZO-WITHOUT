package com.renzo.without.capture;

import android.content.Context;
import android.content.SharedPreferences;

import com.renzo.without.parser.Records;
import com.renzo.without.parser.SdkParser;

import java.util.Collection;
import java.util.Map;

/**
 * Capture-side adapter for the same SharedPreferences schema used by RecordStore.
 * The parser's canonical Records implementation remains the only place that writes
 * identifier keys and applies its validation/export rules.
 */
final class CaptureStore {
    private final Records records;

    CaptureStore(Context context) {
        SharedPreferences preferences =
                context.getSharedPreferences("records", Context.MODE_PRIVATE);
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

    void save(String packageName, SdkParser.Result result, long timeMillis) {
        records.save(packageName, result, timeMillis);
    }
}
