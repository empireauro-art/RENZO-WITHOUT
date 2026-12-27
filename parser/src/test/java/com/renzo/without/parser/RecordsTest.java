package com.renzo.without.parser;

import java.util.*;
import static com.renzo.without.parser.SdkParserTest.check;
import static com.renzo.without.parser.SdkParser.Sdk.*;

final class RecordsTest {
    static void run() {
        Map<String, String> map = new HashMap<>();
        Records.Backend backend = new Records.Backend() {
            public String get(String k) { return map.get(k); }
            public void write(Map<String, String> put, Collection<String> remove) {
                map.keySet().removeAll(remove);
                map.putAll(put);
            }
        };
        Records r = new Records(backend);
        SdkParser p = new SdkParser(SdkParser.defaultRules());
        String g = SdkParserTest.G, g2 = g.replace('1', '2');

        r.save("a", p.parse("adjust.com", "nothing=1", null, null), 5);
        check(map.isEmpty(), "empty result not saved");
        r.save("a", p.parse("singular.net", "aifa=" + g + "&sdid=S1", null, null), 7);
        check("7".equals(new Records(backend).get("a", SINGULAR, "time")), "time read back as string");
        check((g + "|S1").equals(r.export("a", SINGULAR)), "stored export");
        r.save("a", p.parse("singular.net", "aifa=" + g2, null, null), 8);
        check(r.export("a", SINGULAR) == null, "stale sdid dropped on gaid change");
        check(r.export("b", SINGULAR) == null, "records are per app");
        check(Records.choose(Arrays.asList(ADJUST, SINGULAR), null) == null, "no silent choice");
        check(Records.choose(Arrays.asList(ADJUST, SINGULAR), SINGULAR) == SINGULAR, "user choice");
        check(Records.choose(Arrays.asList(ADJUST), SINGULAR) == ADJUST, "single candidate");
        r.clear("a");
        check(r.captured("a").isEmpty(), "clear");
    }
}
