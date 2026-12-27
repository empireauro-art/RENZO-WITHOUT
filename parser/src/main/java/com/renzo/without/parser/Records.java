package com.renzo.without.parser;

import java.util.*;

/** Storage and export rules. All values, including time, are Strings. */
public final class Records {
    public interface Backend {
        String get(String key);
        void write(Map<String, String> put, Collection<String> remove);
    }
    private static final String[] FIELDS = {"time", "gaid", "af_id", "aid", "ua", "sdid", "install_id"};
    private final Backend store;
    public Records(Backend store) { this.store = store; }

    private static String key(String pkg, SdkParser.Sdk sdk, String f) { return pkg + "/" + sdk + "/" + f; }

    public void save(String pkg, SdkParser.Result r, long time) {
        if (pkg == null || r.sdk == SdkParser.Sdk.UNKNOWN || r.fields.isEmpty()) return;
        List<String> stale = new ArrayList<>();
        String old = get(pkg, r.sdk, "gaid"), now = r.fields.get("gaid");
        // A changed GAID must not be mixed with identifiers captured under the old one.
        if (old != null && now != null && !old.equals(now))
            for (String f : FIELDS) stale.add(key(pkg, r.sdk, f));
        Map<String, String> put = new HashMap<>();
        for (Map.Entry<String, String> f : r.fields.entrySet()) put.put(key(pkg, r.sdk, f.getKey()), f.getValue());
        put.put(key(pkg, r.sdk, "time"), Long.toString(time));
        store.write(put, stale);
    }

    public String get(String pkg, SdkParser.Sdk sdk, String field) { return store.get(key(pkg, sdk, field)); }

    public List<SdkParser.Sdk> captured(String pkg) {
        List<SdkParser.Sdk> out = new ArrayList<>();
        for (SdkParser.Sdk s : SdkParser.Sdk.values()) if (get(pkg, s, "time") != null) out.add(s);
        return out;
    }

    public void clear(String pkg) {
        List<String> keys = new ArrayList<>();
        for (SdkParser.Sdk s : SdkParser.Sdk.values()) for (String f : FIELDS) keys.add(key(pkg, s, f));
        store.write(new HashMap<>(), keys);
    }

    /** Never picks silently: with several candidates the user's choice is required. */
    public static SdkParser.Sdk choose(Collection<SdkParser.Sdk> candidates, SdkParser.Sdk choice) {
        if (choice != null && candidates.contains(choice)) return choice;
        return candidates.size() == 1 ? candidates.iterator().next() : null;
    }

    public String primaryId(String pkg, SdkParser.Sdk sdk) {
        String f = sdk == SdkParser.Sdk.APPSFLYER ? "af_id" : sdk == SdkParser.Sdk.SINGULAR ? "sdid" : "gaid";
        return get(pkg, sdk, f);
    }

    public String export(String pkg, SdkParser.Sdk sdk) {
        SdkParser.Result r = new SdkParser.Result(sdk);
        for (String f : FIELDS) { String v = get(pkg, sdk, f); if (v != null) r.fields.put(f, v); }
        return r.fullExport();
    }
}
