package com.renzo.without;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.android.gms.ads.identifier.AdvertisingIdClient;
import com.renzo.without.parser.SdkParser;
import com.renzo.without.parser.Records;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int BG = 0xFF030303, CARD = 0xFF101010, GOLD = 0xFFD4AF37, GRAY = 0xFFB8BEC9;

    private static final class App {
        String pkg, label;
        Drawable icon;
        ApplicationInfo info;
        long installed;
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService ids = Executors.newSingleThreadExecutor();
    private final List<App> apps = new ArrayList<>();
    private RecordStore store;
    private Set<String> selected;
    private String active, gaid;
    private TextView gaidCard, idCard, exportCard, details;
    private BaseAdapter adapter;
    private final ExecutorService scans = Executors.newSingleThreadExecutor();
    private final Map<String, String> found = new HashMap<>();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new RecordStore(this);
        selected = store.selected();
        active = store.active();
        if (!selected.contains(active)) active = selected.isEmpty() ? null : selected.iterator().next();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        root.addView(new CrownMarkView(this), new LinearLayout.LayoutParams(dp(92), dp(48)));
        ((LinearLayout.LayoutParams) root.getChildAt(0).getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;
        TextView title = text("RENZO", 30, 0xFFFFF3C4);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        root.addView(title);
        root.addView(text("W I T H O U T", 10, 0xFFF5D061));

        LinearLayout cards = new LinearLayout(this);
        gaidCard = card(cards, () -> copy(gaid));
        idCard = card(cards, () -> { if (needsChoice()) chooseSdk(); else copy(primaryId()); });
        idCard.setOnLongClickListener(v -> { chooseSdk(); return true; });
        exportCard = card(cards, () -> { if (needsChoice()) chooseSdk(); else copy(export()); });
        root.addView(cards);

        details = text("", 11, GRAY);
        details.setTextIsSelectable(true);
        root.addView(details);
        root.addView(text("CAPTURE ENGINE NOT AVAILABLE IN THIS BUILD", 10, GRAY));

        LinearLayout bar = new LinearLayout(this);
        button(bar, "⟳  UPDATE APPS", () -> loadApps(false));
        button(bar, "CLEAR CAPTURED", () -> {
            if (active == null) { Toast.makeText(this, "Select an app first", Toast.LENGTH_SHORT).show(); return; }
            store.records.clear(active);
            refresh();
        });
        root.addView(bar);

        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(6));
        grid.setVerticalSpacing(dp(8));
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        adapter = new BaseAdapter() {
            public int getCount() { return apps.size(); }
            public Object getItem(int i) { return apps.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return cell(apps.get(i)); }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((g, v, i, id) -> {
            String pkg = apps.get(i).pkg;
            if (selected.remove(pkg)) {
                if (pkg.equals(active)) active = selected.isEmpty() ? null : selected.iterator().next();
            } else { selected.add(pkg); active = pkg; }
            store.setSelected(selected);
            store.setActive(active);
            if (selected.contains(pkg) && !found.containsKey(pkg)) scan(apps.get(i));
            refresh();
        });
        grid.setOnItemLongClickListener((g, v, i, id) -> {
            String pkg = apps.get(i).pkg;
            if (!selected.contains(pkg)) return false;
            active = pkg;
            store.setActive(active);
            refresh();
            return true;
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(text("✦  @RenzoAura", 10, GOLD));
        setContentView(root);
        loadApps(true);
        loadGaid();
    }

    @Override protected void onDestroy() { io.shutdownNow(); scans.shutdownNow(); ids.shutdownNow(); super.onDestroy(); }

    private void loadGaid() {
        gaid = null;
        gaidCard.setText("01 GAID\nLOADING…");
        ids.execute(() -> {
            String value = null, status;
            try {
                String v = AdvertisingIdClient.getAdvertisingIdInfo(getApplicationContext()).getId();
                if (v != null && SdkParser.validGaid(v)) { value = v; status = v; }
                else status = "NOT FOUND\n(disabled or empty)";
            } catch (Exception e) { status = "UNAVAILABLE"; }
            String result = value, shown = status;
            runOnUiThread(() -> { gaid = result; gaidCard.setText("01 GAID\n" + shown); });
        });
    }

    /** UPDATE APPS passes false: list only, with no DEX scan, GAID reload or card change. */
    private void loadApps(boolean scanAll) {
        io.execute(() -> {
            PackageManager pm = getPackageManager();
            Map<String, App> map = new HashMap<>();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
                App a = new App();
                a.pkg = r.activityInfo.packageName;
                if (a.pkg.equals(getPackageName())) continue;
                a.info = r.activityInfo.applicationInfo;
                a.label = a.info.loadLabel(pm).toString();
                a.icon = a.info.loadIcon(pm);
                try { a.installed = pm.getPackageInfo(a.pkg, 0).firstInstallTime; }
                catch (PackageManager.NameNotFoundException e) { continue; }
                map.put(a.pkg, a);
            }
            List<App> list = new ArrayList<>(map.values());
            list.sort((x, y) -> Long.compare(y.installed, x.installed));
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                apps.clear();
                apps.addAll(list);
                adapter.notifyDataSetChanged();
                if (scanAll) { for (App a : list) scan(a); refresh(); }
            });
        });
    }

    private void scan(App a) {
        scans.execute(() -> {
            String sdk;
            try {
                Set<String> s = SdkDetector.detect(a.info);
                sdk = s.isEmpty() ? "NOT FOUND" : String.join("+", s);
            } catch (Exception e) { sdk = "UNAVAILABLE"; }
            String result = sdk;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                found.put(a.pkg, result);
                if (a.pkg.equals(active)) refresh(); else adapter.notifyDataSetChanged();
            });
        });
    }

    private List<SdkParser.Sdk> candidates() {
        Set<SdkParser.Sdk> out = new LinkedHashSet<>();
        if (active != null) {
            out.addAll(store.records.captured(active));
            for (String n : found.getOrDefault(active, "").split("\\+"))
                for (SdkParser.Sdk s : SdkParser.Sdk.values()) if (s.name().equals(n)) out.add(s);
        }
        return new ArrayList<>(out);
    }

    private SdkParser.Sdk sdk() {
        return active == null ? null : Records.choose(candidates(), store.choice(active));
    }

    private boolean needsChoice() { return sdk() == null && candidates().size() > 1; }

    private void chooseSdk() {
        List<SdkParser.Sdk> c = candidates();
        if (c.size() < 2) return;
        String pkg = active;
        String[] names = new String[c.size()];
        for (int i = 0; i < names.length; i++) names[i] = c.get(i).name();
        new AlertDialog.Builder(this).setTitle("Choose SDK")
                .setItems(names, (d, i) -> { store.choose(pkg, c.get(i)); refresh(); }).show();
    }

    private String primaryId() { return sdk() == null ? null : store.records.primaryId(active, sdk()); }
    private String export() { return sdk() == null ? null : store.records.export(active, sdk()); }

    private String value(SdkParser.Sdk s, String field) {
        String v = store.records.get(active, s, field);
        return v == null ? "NOT FOUND" : v;
    }

    private void refresh() {
        SdkParser.Sdk s = sdk();
        String id = primaryId();
        idCard.setText((s == SdkParser.Sdk.ADJUST ? "02 GAID" : "02 " + (s == null ? "SDK" : s.name()) + " ID") + "\n"
                + (needsChoice() ? "TAP TO CHOOSE" : id == null ? "NOT FOUND" : id));
        exportCard.setText("↑ FULL EXPORT\n" + (export() == null ? "INCOMPLETE" : "TAP TO COPY"));
        StringBuilder b = new StringBuilder(active == null ? "SELECT AN APP" : active);
        if (s == SdkParser.Sdk.APPSFLYER) b.append("\nAID: ").append(value(s, "aid")).append("\nUser-Agent: ").append(value(s, "ua"));
        if (s == SdkParser.Sdk.SINGULAR) b.append("\nINSTALL ID: ").append(value(s, "install_id"));
        details.setText(b);
        adapter.notifyDataSetChanged();
    }

    /** A signature match is labelled DETECTED; it is not a captured identifier. */
    private String badge(String pkg) {
        String s = found.get(pkg);
        if (s == null) return "NOT SCANNED";
        if (s.equals("NOT FOUND")) return "NO SDK";
        return s.equals("UNAVAILABLE") ? s : "DETECTED\n" + s;
    }

    private View cell(App a) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean on = selected.contains(a.pkg);
        v.setBackground(box(on));
        v.setPadding(dp(3), dp(8), dp(3), dp(6));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(a.icon);
        v.addView(icon, dp(44), dp(44));
        TextView name = text(a.label, 10, 0xFFFFFFFF);
        name.setSingleLine();
        v.addView(name);
        v.addView(text(badge(a.pkg), 8, GOLD));
        v.addView(text(on ? "✓ SELECTED" : " ", 8, GOLD));
        if (!store.records.captured(a.pkg).isEmpty()) v.addView(text("CAPTURED", 8, 0xFF4CD964));
        return v;
    }

    private void copy(String value) {
        if (value == null) { Toast.makeText(this, "Nothing to copy", Toast.LENGTH_SHORT).show(); return; }
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("RENZO", value));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private Drawable box(boolean strong) {
        GradientDrawable outer = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF2A200B, 0xFF100E09, 0xFF211907});
        outer.setCornerRadius(dp(13));
        outer.setStroke(dp(strong ? 2 : 1), strong ? GOLD : 0x80D4AF37);
        GradientDrawable inner = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF171309, CARD, 0xFF171309});
        inner.setCornerRadius(dp(11));
        inner.setStroke(dp(1), 0x665C481E);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{outer, inner});
        layers.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        return layers;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(3), dp(2), dp(3), dp(2));
        return t;
    }

    private TextView card(LinearLayout row, Runnable tap) {
        TextView t = text("", 11, GOLD);
        t.setBackground(box(false));
        t.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        t.setMinHeight(dp(100));
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(t, p);
        return t;
    }

    private void button(LinearLayout row, String label, Runnable tap) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(GOLD);
        b.setBackground(box(false));
        b.setOnClickListener(v -> tap.run());
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }
}
