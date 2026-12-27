package com.renzo.without.parser;

public final class SdkParserTest {
    static final String G = "12345678-1234-1234-1234-123456789abc";

    static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }

    public static void main(String[] args) {
        SdkParser p = new SdkParser(SdkParser.defaultRules());
        SdkParser.Result a = p.parse("x.appsflyersdk.com", null,
                "{\"advertiserId\":\"" + G + "\",\"uid\":\"1-2\",\"android_id\":\"abc\"}", "UA/1");
        check((G + "|1-2|abc|UA/1").equals(a.fullExport()), "appsflyer full");
        check(p.parse("appsflyer.com", "uid=1", null, "UA").fullExport() == null, "incomplete export");
        SdkParser.Result s = p.parse("s2s.singular.net", "aifa=" + G + "&sdid=S1&install_id=I1", null, null);
        check((G + "|S1").equals(s.fullExport()) && "I1".equals(s.fields.get("install_id")), "singular");
        SdkParser.Result d = p.parse("app.adjust.com", null, "gps_adid=" + G + "&adid=zzz", "UA");
        check(G.equals(d.fullExport()) && d.fields.size() == 1, "adjust gaid only");
        check(p.parse("adjust.com", "gps_adid=00000000-0000-0000-0000-000000000000", null, null)
                .fields.isEmpty(), "zero gaid rejected");
        check(p.match("evilappsflyer.com") == SdkParser.Sdk.UNKNOWN, "lookalike host");
        RecordsTest.run();
    }
}
