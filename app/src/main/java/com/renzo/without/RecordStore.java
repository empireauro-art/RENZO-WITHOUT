package com.renzo.without;

import android.content.Context;
import android.content.SharedPreferences;
import com.renzo.without.capture.CaptureEngine;
import com.renzo.without.parser.*;
import java.util.*;

/** SharedPreferences backend. As a capture listener it is the only writer of identifiers. */
final class RecordStore implements Records.Backend, CaptureEngine.Listener {
    private final SharedPreferences p;
    final Records records = new Records(this);
    RecordStore(Context c) { p = c.getSharedPreferences("records", Context.MODE_PRIVATE); }

    public String get(String key) { return p.getString(key, null); }
    public void write(Map<String, String> put, Collection<String> remove) {
        SharedPreferences.Editor e = p.edit();
        for (String k : remove) e.remove(k);
        for (Map.Entry<String, String> x : put.entrySet()) e.putString(x.getKey(), x.getValue());
        e.apply();
    }
    public void onIdentifiers(String pkg, SdkParser.Result r, long time) { records.save(pkg, r, time); }
    public void onConnection(String pkg, String host, String protocol, long time) { }
    public void onError(String message) { }

    Set<String> selected() { return new HashSet<>(p.getStringSet("selected", new HashSet<>())); }
    void setSelected(Set<String> s) { p.edit().putStringSet("selected", new HashSet<>(s)).apply(); }
    String active() { return get("active"); }
    void setActive(String pkg) { p.edit().putString("active", pkg).apply(); }
    SdkParser.Sdk choice(String pkg) {
        String v = get("choice/" + pkg);
        return v == null ? null : SdkParser.Sdk.valueOf(v);
    }
    void choose(String pkg, SdkParser.Sdk s) { p.edit().putString("choice/" + pkg, s.name()).apply(); }
}
