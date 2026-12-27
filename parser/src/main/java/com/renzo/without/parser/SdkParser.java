package com.renzo.without.parser;

import java.net.URLDecoder;
import java.util.*;
import java.util.regex.*;

/** Extracts allow-listed identifiers only. The caller discards the raw request. */
public final class SdkParser {
    public enum Sdk { APPSFLYER, SINGULAR, ADJUST, UNKNOWN }

    public static final class Result {
        public final Sdk sdk;
        public final Map<String, String> fields = new LinkedHashMap<>();
        Result(Sdk sdk) { this.sdk = sdk; }

        /** Null unless every required field was captured. */
        public String fullExport() {
            String[] need;
            switch (sdk) {
                case APPSFLYER: need = new String[]{"gaid", "af_id", "aid", "ua"}; break;
                case SINGULAR:  need = new String[]{"gaid", "sdid"}; break;
                case ADJUST:    need = new String[]{"gaid"}; break;
                default: return null;
            }
            StringJoiner out = new StringJoiner("|");
            for (String k : need) {
                if (!fields.containsKey(k)) return null;
                out.add(fields.get(k));
            }
            return out.toString();
        }
    }

    private final Map<String, Sdk> hosts;
    public SdkParser(Map<String, Sdk> hostRules) { hosts = new HashMap<>(hostRules); }

    /** Default suffix rules. Verify them against your own traffic. */
    public static Map<String, Sdk> defaultRules() {
        Map<String, Sdk> m = new HashMap<>();
        m.put("appsflyer.com", Sdk.APPSFLYER);
        m.put("appsflyersdk.com", Sdk.APPSFLYER);
        m.put("singular.net", Sdk.SINGULAR);
        m.put("adjust.com", Sdk.ADJUST);
        m.put("adjust.io", Sdk.ADJUST);
        return m;
    }

    public Sdk match(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Sdk> e : hosts.entrySet())
            if (h.equals(e.getKey()) || h.endsWith("." + e.getKey())) return e.getValue();
        return Sdk.UNKNOWN;
    }

    public Result parse(String host, String query, String body, String userAgent) {
        Result r = new Result(match(host));
        String q = query == null ? "" : query, b = body == null ? "" : body;
        switch (r.sdk) {
            case APPSFLYER:
                put(r, "gaid", find(q, b, "advertiserId", "advertising_id", "gaid"));
                put(r, "af_id", find(q, b, "appsflyer_id", "af_uid", "uid"));
                put(r, "aid", find(q, b, "android_id"));
                put(r, "ua", userAgent);
                break;
            case SINGULAR:
                put(r, "gaid", find(q, b, "aifa", "gaid"));
                put(r, "sdid", find(q, b, "sdid"));
                put(r, "install_id", find(q, b, "install_id"));
                break;
            case ADJUST:
                put(r, "gaid", find(q, b, "gps_adid"));
                break;
            default:
        }
        return r;
    }

    private static void put(Result r, String key, String v) {
        if (v == null || v.isEmpty()) return;
        if (key.equals("gaid") && !validGaid(v)) return;
        r.fields.put(key, v);
    }

    public static boolean validGaid(String v) {
        return v.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
                && !v.matches("[0-]+");
    }

    /** Looks in the query or form data first, then in JSON string values. */
    private static String find(String query, String body, String... keys) {
        for (String k : keys) {
            for (String src : new String[]{query, body}) {
                Matcher m = Pattern.compile("(?:^|&)" + Pattern.quote(k) + "=([^&]*)").matcher(src);
                if (m.find()) {
                    try { return URLDecoder.decode(m.group(1), "UTF-8"); }
                    catch (Exception ignored) { }
                }
            }
            Matcher j = Pattern.compile("\"" + Pattern.quote(k) + "\"\\s*:\\s*\"([^\"\\\\]*)\"").matcher(body);
            if (j.find()) return j.group(1);
        }
        return null;
    }
}
