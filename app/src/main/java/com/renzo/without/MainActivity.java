package com.renzo.without;

import android.animation.Animator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.ads.identifier.AdvertisingIdClient;
import com.renzo.without.parser.Records;
import com.renzo.without.parser.SdkParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int BG_VOID = 0xFF050811;
    private static final int CARD_GLASS = 0xFF0D1526;
    private static final int CARD_ELEVATED = 0xFF131F38;
    private static final int BORDER_SUBTLE = 0xFF1C2E4A;
    private static final int CYAN_PLASMA = 0xFF00F0FF;
    private static final int EMERALD_SIGNAL = 0xFF00E676;
    private static final int AMBER_PENDING = 0xFFFFB300;
    private static final int TEXT_PRIMARY = 0xFFF1F5F9;
    private static final int TEXT_SECONDARY = 0xFF8B9DC3;
    private static final int VIOLET_SIGNAL = 0xFFB69CFF;

    private static final class App {
        String pkg;
        String label;
        Drawable icon;
        ApplicationInfo info;
        long installed;
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService ids = Executors.newSingleThreadExecutor();
    private final ExecutorService scans = Executors.newSingleThreadExecutor();
    private final List<App> apps = new ArrayList<>();
    private final List<App> visibleApps = new ArrayList<>();
    private final Map<String, String> found = new HashMap<>();
    private final Set<String> scanning = new HashSet<>();

    private RecordStore store;
    private Set<String> selected;
    private String active;
    private String gaid;

    private TextView gaidValue;
    private TextView gaidCopy;
    private TextView scanStatus;
    private TextView filterAll;
    private TextView filterDetected;
    private EditText searchInput;
    private LinearLayout inspectorPanel;
    private GridView appGrid;
    private BaseAdapter adapter;
    private boolean detectedOnly;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG_VOID);
        getWindow().setNavigationBarColor(BG_VOID);

        store = new RecordStore(this);
        selected = store.selected();
        active = store.active();
        if (active != null && !selected.contains(active)) active = null;
        if (active == null && !selected.isEmpty()) active = selected.iterator().next();

        FrameLayout stage = new FrameLayout(this);
        stage.addView(new TelemetryRootView(this),
                new FrameLayout.LayoutParams(-1, -1));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(16), dp(8), dp(16), dp(10));
        stage.addView(shell, new FrameLayout.LayoutParams(-1, -1));

        View header = buildHeader();
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(72)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(18));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        View gaidSection = buildGaidSection();
        content.addView(gaidSection, sectionParams());
        View inspectorSection = buildInspectorSection();
        content.addView(inspectorSection, sectionParams());
        View radarSection = buildRadarSection();
        content.addView(radarSection, sectionParams());

        shell.addView(buildBottomDock(), new LinearLayout.LayoutParams(-1, dp(62)));
        setContentView(stage);

        renderInspector();
        updateFilterLabels();
        if (savedInstanceState == null) {
            animateEntrance(header, gaidSection, inspectorSection, radarSection);
        }
        loadApps(true);
        loadGaid();
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        scans.shutdownNow();
        ids.shutdownNow();
        super.onDestroy();
    }

    private LinearLayout.LayoutParams sectionParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(16);
        return p;
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        CrownMarkView mark = new CrownMarkView(this);
        header.addView(mark, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout nameBlock = new LinearLayout(this);
        nameBlock.setOrientation(LinearLayout.VERTICAL);
        nameBlock.setPadding(dp(10), 0, 0, 0);
        TextView title = text("RENZO PRIME", 19, TEXT_PRIMARY, Typeface.create("sans-serif-black", Typeface.NORMAL));
        title.setLetterSpacing(0.08f);
        title.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        nameBlock.addView(title);
        TextView subtitle = text("SIGNAL INTELLIGENCE  /  APP RECON", 8.5f, CYAN_PLASMA, Typeface.MONOSPACE);
        subtitle.setLetterSpacing(0.08f);
        subtitle.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        nameBlock.addView(subtitle);
        header.addView(nameBlock, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout status = new LinearLayout(this);
        status.setGravity(Gravity.CENTER);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setPadding(dp(9), dp(7), dp(9), dp(7));
        status.setBackground(surface(0xFF204E59, 30));
        View dot = new View(this);
        GradientDrawable dotShape = new GradientDrawable();
        dotShape.setShape(GradientDrawable.OVAL);
        dotShape.setColor(EMERALD_SIGNAL);
        dot.setBackground(dotShape);
        status.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));
        TextView statusText = text("RECON READY", 8, TEXT_PRIMARY, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        statusText.setPadding(dp(6), 0, 0, 0);
        status.addView(statusText);
        header.addView(status, new LinearLayout.LayoutParams(-2, -2));
        return header;
    }

    private View buildGaidSection() {
        LinearLayout section = sectionColumn();
        section.addView(eyebrow("01", "DEVICE GAID"));
        LinearLayout panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(15), dp(12), dp(12), dp(12));
        panel.setBackground(surface(BORDER_SUBTLE, 18));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView label = text("GOOGLE ADVERTISING ID", 9, CYAN_PLASMA, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        info.addView(label);
        gaidValue = text("READING DEVICE…", 12, TEXT_PRIMARY, Typeface.MONOSPACE);
        gaidValue.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        gaidValue.setSingleLine(true);
        gaidValue.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-1, dp(26));
        valueParams.topMargin = dp(4);
        info.addView(gaidValue, valueParams);
        panel.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        gaidCopy = actionLabel("COPY", CYAN_PLASMA);
        gaidCopy.setOnClickListener(v -> {
            copy(gaid, "GAID");
            if (gaid != null) {
                gaidCopy.setText("COPIED ✓");
                gaidCopy.postDelayed(() -> gaidCopy.setText("COPY"), 1200L);
            }
        });
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(-2, dp(38));
        copyParams.leftMargin = dp(10);
        panel.addView(gaidCopy, copyParams);
        section.addView(panel);
        return section;
    }

    private View buildInspectorSection() {
        LinearLayout section = sectionColumn();
        section.addView(eyebrow("02", "ACTIVE TARGET INSPECTOR"));
        inspectorPanel = new LinearLayout(this);
        inspectorPanel.setOrientation(LinearLayout.VERTICAL);
        inspectorPanel.setPadding(dp(14), dp(14), dp(14), dp(14));
        inspectorPanel.setBackground(surface(BORDER_SUBTLE, 20));
        section.addView(inspectorPanel);
        return section;
    }

    private View buildRadarSection() {
        LinearLayout section = sectionColumn();
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(eyebrow("03", "APP EXPLORATION RADAR"),
                new LinearLayout.LayoutParams(0, -2, 1f));
        scanStatus = text("DISCOVERY QUEUE", 8, TEXT_SECONDARY, Typeface.MONOSPACE);
        heading.addView(scanStatus);
        section.addView(heading);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(12), dp(12), dp(14));
        panel.setBackground(surface(BORDER_SUBTLE, 20));
        section.addView(panel);

        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        filterAll = filterLabel("ALL APPS (0)", true);
        filterDetected = filterLabel("SDK DETECTED (0)", false);
        filters.addView(filterAll, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams detectedParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        detectedParams.leftMargin = dp(8);
        filters.addView(filterDetected, detectedParams);
        filterAll.setOnClickListener(v -> {
            detectedOnly = false;
            updateFilterLabels();
            refreshGrid();
        });
        filterDetected.setOnClickListener(v -> {
            detectedOnly = true;
            updateFilterLabels();
            refreshGrid();
        });
        panel.addView(filters);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(12);
        searchInput.setTextColor(TEXT_PRIMARY);
        searchInput.setHintTextColor(0xFF657795);
        searchInput.setHint("Filter by app name or package…");
        searchInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        searchInput.setPadding(dp(13), 0, dp(13), 0);
        searchInput.setBackground(surface(BORDER_SUBTLE, 13));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(46));
        searchParams.topMargin = dp(10);
        panel.addView(searchInput, searchParams);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refreshGrid(); }
            @Override public void afterTextChanged(Editable s) { }
        });

        appGrid = new ExpandedGridView(this);
        appGrid.setNumColumns(2);
        appGrid.setHorizontalSpacing(dp(10));
        appGrid.setVerticalSpacing(dp(10));
        appGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        appGrid.setSelector(android.R.color.transparent);
        appGrid.setClipToPadding(false);
        appGrid.setPadding(0, dp(12), 0, 0);
        appGrid.setCacheColorHint(Color.TRANSPARENT);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return visibleApps.size(); }
            @Override public Object getItem(int position) { return visibleApps.get(position); }
            @Override public long getItemId(int position) { return visibleApps.get(position).pkg.hashCode(); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return appCell(visibleApps.get(position));
            }
        };
        appGrid.setAdapter(adapter);
        appGrid.setOnItemClickListener((parent, view, position, id) -> toggleSelection(visibleApps.get(position)));
        appGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            App app = visibleApps.get(position);
            if (!selected.contains(app.pkg)) return false;
            active = app.pkg;
            store.setActive(active);
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            renderInspector();
            refreshGrid();
            return true;
        });
        panel.addView(appGrid, new LinearLayout.LayoutParams(-1, -2));

        TextView method = text("DISCOVERY METHOD  ·  INSTALLED APK DEX SIGNATURES\nNO NETWORK TRAFFIC IS CAPTURED IN THIS STAGE", 8.5f, TEXT_SECONDARY, Typeface.MONOSPACE);
        method.setGravity(Gravity.LEFT);
        method.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams methodParams = new LinearLayout.LayoutParams(-1, -2);
        methodParams.topMargin = dp(12);
        panel.addView(method, methodParams);
        return section;
    }

    private View buildBottomDock() {
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setOrientation(LinearLayout.HORIZONTAL);

        TextView scanButton = dockButton("⟳  SCAN / REFRESH APPS", CYAN_PLASMA);
        scanButton.setOnClickListener(v -> loadApps(true));
        dock.addView(scanButton, new LinearLayout.LayoutParams(0, dp(50), 1f));

        TextView clearButton = dockButton("✕  CLEAR CAPTURED", 0xFFFF6B78);
        clearButton.setOnClickListener(v -> {
            if (active == null) {
                Toast.makeText(this, "Choose a target first", Toast.LENGTH_SHORT).show();
                return;
            }
            store.records.clear(active);
            renderInspector();
            refreshGrid();
            Toast.makeText(this, "Captured records cleared", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(50), 1f);
        clearParams.leftMargin = dp(10);
        dock.addView(clearButton, clearParams);
        return dock;
    }

    private void renderInspector() {
        if (inspectorPanel == null) return;
        inspectorPanel.removeAllViews();
        App app = findApp(active);
        if (active == null || app == null) {
            TextView emptyTitle = text("NO TARGET LOCKED", 14, TEXT_PRIMARY, Typeface.create("sans-serif-black", Typeface.NORMAL));
            emptyTitle.setGravity(Gravity.LEFT);
            inspectorPanel.addView(emptyTitle);
            TextView prompt = text("Tap any application in the radar below to inspect its SDK signatures and add it to your target queue.", 11, TEXT_SECONDARY, Typeface.create("sans-serif", Typeface.NORMAL));
            prompt.setGravity(Gravity.LEFT);
            prompt.setLineSpacing(dp(4), 1f);
            LinearLayout.LayoutParams promptParams = new LinearLayout.LayoutParams(-1, -2);
            promptParams.topMargin = dp(7);
            inspectorPanel.addView(prompt, promptParams);
            TextView hint = text("WAITING FOR FIRST TARGET  /  SELECT AN APP BELOW", 8, CYAN_PLASMA, Typeface.MONOSPACE);
            hint.setGravity(Gravity.LEFT);
            LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
            hintParams.topMargin = dp(14);
            inspectorPanel.addView(hint, hintParams);
            return;
        }

        LinearLayout targetHeader = new LinearLayout(this);
        targetHeader.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(app.icon);
        targetHeader.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(10), 0, dp(6), 0);
        TextView appName = text(app.label, 14, TEXT_PRIMARY, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        appName.setGravity(Gravity.LEFT);
        appName.setSingleLine(true);
        appName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        names.addView(appName);
        TextView packageName = text(app.pkg, 9, TEXT_SECONDARY, Typeface.MONOSPACE);
        packageName.setGravity(Gravity.LEFT);
        packageName.setSingleLine(true);
        packageName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        names.addView(packageName);
        targetHeader.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));

        List<SdkParser.Sdk> sdkList = candidates();
        TextView sdkButton = actionLabel(sdkList.size() > 1 ? "SWITCH SDK ▾" :
                (sdk() == null ? "NO SDK" : sdk().name()), CYAN_PLASMA);
        if (sdkList.size() > 1) sdkButton.setOnClickListener(v -> chooseSdk());
        targetHeader.addView(sdkButton, new LinearLayout.LayoutParams(-2, dp(36)));
        inspectorPanel.addView(targetHeader);

        String idLabel = sdk() == SdkParser.Sdk.ADJUST ? "02 // GAID" :
                "02 // " + (sdk() == null ? "SDK" : sdk().name()) + " ID";
        String primary = primaryId();
        String aid = sdk() == null ? null : store.records.get(active, sdk(), "aid");
        String ua = sdk() == null ? null : store.records.get(active, sdk(), "ua");

        LinearLayout rowOne = matrixRow();
        rowOne.addView(telemetryTile(idLabel, primary == null ? "AWAITING CAPTURE" : primary, CYAN_PLASMA),
                tileParams(true));
        rowOne.addView(telemetryTile("03 // ANDROID ID (AID)", emptyValue(aid), TEXT_SECONDARY),
                tileParams(false));
        LinearLayout.LayoutParams matrixParams = new LinearLayout.LayoutParams(-1, -2);
        matrixParams.topMargin = dp(14);
        inspectorPanel.addView(rowOne, matrixParams);

        LinearLayout rowTwo = matrixRow();
        rowTwo.addView(telemetryTile("04 // USER-AGENT", emptyValue(ua), TEXT_SECONDARY),
                tileParams(true));
        rowTwo.addView(telemetryTile("05 // CAPTURE MODE", "DEX RECON ONLY\nSTAGE 3 VPN NEXT", AMBER_PENDING),
                tileParams(false));
        LinearLayout.LayoutParams rowTwoParams = new LinearLayout.LayoutParams(-1, -2);
        rowTwoParams.topMargin = dp(9);
        inspectorPanel.addView(rowTwo, rowTwoParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView exportButton = dockButton("↑  COPY FULL EXPORT",
                export() == null ? TEXT_SECONDARY : EMERALD_SIGNAL);
        exportButton.setOnClickListener(v -> {
            if (needsChoice()) {
                chooseSdk();
                return;
            }
            copy(export(), "FULL EXPORT");
        });
        actions.addView(exportButton, new LinearLayout.LayoutParams(0, dp(44), 1f));

        TextView copyId = actionLabel("COPY ID", CYAN_PLASMA);
        copyId.setOnClickListener(v -> {
            if (needsChoice()) chooseSdk();
            else copy(primaryId(), "ID");
        });
        LinearLayout.LayoutParams copyIdParams = new LinearLayout.LayoutParams(-2, dp(42));
        copyIdParams.leftMargin = dp(8);
        actions.addView(copyId, copyIdParams);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = dp(12);
        inspectorPanel.addView(actions, actionParams);
    }

    private String emptyValue(String value) {
        return value == null || value.trim().isEmpty() ? "AWAITING CAPTURE" : value;
    }

    private LinearLayout matrixRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private LinearLayout.LayoutParams tileParams(boolean first) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(82), 1f);
        if (!first) p.leftMargin = dp(8);
        return p;
    }

    private View telemetryTile(String label, String value, int accent) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(11), dp(9), dp(10), dp(8));
        tile.setBackground(surface(BORDER_SUBTLE, 13));
        TextView title = text(label, 8, accent, Typeface.MONOSPACE);
        title.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(title);
        TextView content = text(value, 10, TEXT_PRIMARY, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        content.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        content.setMaxLines(2);
        content.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(-1, -2);
        contentParams.topMargin = dp(6);
        tile.addView(content, contentParams);
        return tile;
    }

    private View appCell(App app) {
        boolean isActive = app.pkg.equals(active);
        boolean isQueued = selected.contains(app.pkg);
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setPadding(dp(10), dp(9), dp(8), dp(9));
        cell.setMinimumHeight(dp(88));
        cell.setBackground(surface(isActive ? CYAN_PLASMA : isQueued ? EMERALD_SIGNAL : BORDER_SUBTLE, 16));
        cell.setLayoutParams(new AbsListView.LayoutParams(-1, dp(88)));

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(app.icon);
        cell.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(9), 0, 0, 0);
        TextView name = text(app.label, 11, TEXT_PRIMARY, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);

        TextView status = text(isActive ? "ACTIVE TARGET" : isQueued ? "QUEUED" : "TAP TO INSPECT",
                7.5f, isActive ? CYAN_PLASMA : isQueued ? EMERALD_SIGNAL : TEXT_SECONDARY,
                Typeface.MONOSPACE);
        status.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(3);
        info.addView(status, statusParams);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        addSdkChips(chips, app.pkg);
        LinearLayout.LayoutParams chipsParams = new LinearLayout.LayoutParams(-1, -2);
        chipsParams.topMargin = dp(4);
        info.addView(chips, chipsParams);
        cell.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        return cell;
    }

    private void addSdkChips(LinearLayout host, String pkg) {
        String signature = found.get(pkg);
        if (signature == null) {
            host.addView(sdkChip("SCANNING", TEXT_SECONDARY));
            return;
        }
        if ("NOT FOUND".equals(signature)) {
            host.addView(sdkChip("NO SDK", TEXT_SECONDARY));
            return;
        }
        if ("UNAVAILABLE".equals(signature)) {
            host.addView(sdkChip("SCAN ERROR", AMBER_PENDING));
            return;
        }
        String[] values = signature.split("\\+");
        for (String value : values) {
            int color = "ADJUST".equals(value) ? EMERALD_SIGNAL :
                    "SINGULAR".equals(value) ? VIOLET_SIGNAL : CYAN_PLASMA;
            host.addView(sdkChip(value, color));
        }
    }

    private View sdkChip(String name, int color) {
        TextView chip = text(name, 6.5f, color, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        chip.setPadding(dp(4), dp(2), dp(4), dp(2));
        chip.setBackground(surface(color, 8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = dp(3);
        return wrapChip(chip, p);
    }

    private View wrapChip(View chip, LinearLayout.LayoutParams params) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.addView(chip, new FrameLayout.LayoutParams(-2, -2));
        wrapper.setLayoutParams(params);
        return wrapper;
    }

    private void toggleSelection(App app) {
        if (selected.contains(app.pkg)) {
            selected.remove(app.pkg);
            if (app.pkg.equals(active)) active = selected.isEmpty() ? null : selected.iterator().next();
        } else {
            selected.add(app.pkg);
            active = app.pkg;
        }
        store.setSelected(selected);
        store.setActive(active);
        if (selected.contains(app.pkg) && !found.containsKey(app.pkg)) scan(app);
        renderInspector();
        refreshGrid();
    }

    private void updateFilterLabels() {
        if (filterAll == null) return;
        int detected = 0;
        for (App app : apps) if (isDetected(app.pkg)) detected++;
        filterAll.setText("ALL APPS  " + apps.size());
        filterDetected.setText("SDK DETECTED  " + detected);
        filterAll.setBackground(surface(detectedOnly ? BORDER_SUBTLE : CYAN_PLASMA, 12));
        filterDetected.setBackground(surface(detectedOnly ? CYAN_PLASMA : BORDER_SUBTLE, 12));
        filterAll.setTextColor(detectedOnly ? TEXT_SECONDARY : TEXT_PRIMARY);
        filterDetected.setTextColor(detectedOnly ? TEXT_PRIMARY : TEXT_SECONDARY);
    }

    private void refreshGrid() {
        if (appGrid == null || adapter == null) return;
        String query = searchInput == null ? "" : searchInput.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        visibleApps.clear();
        for (App app : apps) {
            if (detectedOnly && !isDetected(app.pkg)) continue;
            if (!query.isEmpty() && !app.label.toLowerCase(java.util.Locale.ROOT).contains(query)
                    && !app.pkg.toLowerCase(java.util.Locale.ROOT).contains(query)) continue;
            visibleApps.add(app);
        }
        adapter.notifyDataSetChanged();
        updateFilterLabels();
        if (scanStatus != null) {
            scanStatus.setText(scanning.isEmpty()
                    ? visibleApps.size() + " TARGETS VISIBLE"
                    : "DEX SCANNING…");
        }
    }

    private boolean isDetected(String pkg) {
        String signature = found.get(pkg);
        return signature != null && !"NOT FOUND".equals(signature) && !"UNAVAILABLE".equals(signature);
    }

    private void loadApps(boolean scanAll) {
        if (scanStatus != null) scanStatus.setText("READING APP CATALOG…");
        io.execute(() -> {
            PackageManager pm = getPackageManager();
            Map<String, App> map = new HashMap<>();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo result : pm.queryIntentActivities(launcher, 0)) {
                App app = new App();
                app.pkg = result.activityInfo.packageName;
                if (app.pkg.equals(getPackageName())) continue;
                app.info = result.activityInfo.applicationInfo;
                app.label = app.info.loadLabel(pm).toString();
                app.icon = app.info.loadIcon(pm);
                try {
                    app.installed = pm.getPackageInfo(app.pkg, 0).firstInstallTime;
                } catch (PackageManager.NameNotFoundException ignored) {
                    continue;
                }
                map.put(app.pkg, app);
            }
            List<App> list = new ArrayList<>(map.values());
            list.sort((a, b) -> Long.compare(b.installed, a.installed));
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                apps.clear();
                apps.addAll(list);
                refreshGrid();
                renderInspector();
                if (scanAll) {
                    for (App app : list) scan(app);
                } else if (scanStatus != null) {
                    scanStatus.setText(list.size() + " APPS DISCOVERED");
                }
            });
        });
    }

    private void scan(App app) {
        if (found.containsKey(app.pkg) || !scanning.add(app.pkg)) return;
        refreshGrid();
        scans.execute(() -> {
            String result;
            try {
                Set<String> signatures = SdkDetector.detect(app.info);
                result = signatures.isEmpty() ? "NOT FOUND" : String.join("+", signatures);
            } catch (Exception e) {
                result = "UNAVAILABLE";
            }
            String finalResult = result;
            runOnUiThread(() -> {
                scanning.remove(app.pkg);
                if (isDestroyed()) return;
                found.put(app.pkg, finalResult);
                updateFilterLabels();
                refreshGrid();
                if (app.pkg.equals(active)) renderInspector();
            });
        });
    }

    private App findApp(String pkg) {
        if (pkg == null) return null;
        for (App app : apps) if (pkg.equals(app.pkg)) return app;
        return null;
    }

    private List<SdkParser.Sdk> candidates() {
        Set<SdkParser.Sdk> result = new LinkedHashSet<>();
        if (active != null) {
            result.addAll(store.records.captured(active));
            String signatures = found.getOrDefault(active, "");
            for (String name : signatures.split("\\+")) {
                for (SdkParser.Sdk sdk : SdkParser.Sdk.values()) {
                    if (sdk.name().equals(name)) result.add(sdk);
                }
            }
        }
        return new ArrayList<>(result);
    }

    private SdkParser.Sdk sdk() {
        return active == null ? null : Records.choose(candidates(), store.choice(active));
    }

    private boolean needsChoice() {
        return sdk() == null && candidates().size() > 1;
    }

    private void chooseSdk() {
        List<SdkParser.Sdk> options = candidates();
        if (options.size() < 2) return;
        String pkg = active;
        String[] labels = new String[options.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = options.get(i).name();
        new AlertDialog.Builder(this)
                .setTitle("Choose telemetry SDK")
                .setItems(labels, (dialog, index) -> {
                    store.choose(pkg, options.get(index));
                    renderInspector();
                })
                .show();
    }

    private String primaryId() {
        return sdk() == null ? null : store.records.primaryId(active, sdk());
    }

    private String export() {
        return sdk() == null ? null : store.records.export(active, sdk());
    }

    private void loadGaid() {
        gaid = null;
        if (gaidValue != null) gaidValue.setText("READING DEVICE AD ID…");
        ids.execute(() -> {
            String value = null;
            String status;
            try {
                String id = AdvertisingIdClient.getAdvertisingIdInfo(getApplicationContext()).getId();
                if (id != null && SdkParser.validGaid(id)) {
                    value = id;
                    status = id;
                } else {
                    status = "NOT AVAILABLE  ·  DISABLED OR EMPTY";
                }
            } catch (Exception ignored) {
                status = "UNAVAILABLE ON THIS DEVICE";
            }
            String finalValue = value;
            String finalStatus = status;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                gaid = finalValue;
                gaidValue.setText(finalStatus);
            });
        });
    }

    private void copy(String value, String label) {
        if (value == null || value.trim().isEmpty()) {
            Toast.makeText(this, "No " + label + " available yet", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("RENZO PRIME " + label, value));
            Toast.makeText(this, label + " copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void animateEntrance(View... views) {
        for (int i = 0; i < views.length; i++) {
            View view = views[i];
            view.setAlpha(0f);
            view.setTranslationY(dp(18));
            view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * 75L)
                    .setDuration(380L)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(new android.animation.AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator animation) {
                            view.setAlpha(1f);
                            view.setTranslationY(0f);
                        }
                    })
                    .start();
        }
    }

    private TextView eyebrow(String number, String name) {
        TextView value = text(number + "  //  " + name, 9, CYAN_PLASMA,
                Typeface.create("sans-serif-bold", Typeface.NORMAL));
        value.setLetterSpacing(0.07f);
        value.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        value.setPadding(dp(2), 0, 0, dp(8));
        return value;
    }

    private LinearLayout sectionColumn() {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        return section;
    }

    private TextView filterLabel(String label, boolean activeFilter) {
        TextView value = text(label, 8, activeFilter ? TEXT_PRIMARY : TEXT_SECONDARY,
                Typeface.create("sans-serif-bold", Typeface.NORMAL));
        value.setBackground(surface(activeFilter ? CYAN_PLASMA : BORDER_SUBTLE, 12));
        return value;
    }

    private TextView actionLabel(String label, int color) {
        TextView value = text(label, 9, color, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        value.setGravity(Gravity.CENTER);
        value.setPadding(dp(12), dp(7), dp(12), dp(7));
        value.setBackground(surface(color, 12));
        value.setClickable(true);
        value.setFocusable(true);
        return value;
    }

    private TextView dockButton(String label, int color) {
        TextView value = text(label, 9, color, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        value.setGravity(Gravity.CENTER);
        value.setPadding(dp(8), 0, dp(8), 0);
        value.setBackground(surface(color, 15));
        value.setClickable(true);
        value.setFocusable(true);
        return value;
    }

    private TextView text(String value, float size, int color, Typeface typeface) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(typeface);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private GradientDrawable surface(int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(CARD_GLASS);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class ExpandedGridView extends GridView {
        ExpandedGridView(Context context) {
            super(context);
            setFocusable(false);
            setFocusableInTouchMode(false);
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int expanded = MeasureSpec.makeMeasureSpec(1 << 24, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, expanded);
        }
    }

    private final class TelemetryRootView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TelemetryRootView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            paint.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF050811, 0xFF091122, 0xFF050811},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
            paint.setShader(new RadialGradient(width * 0.52f, dp(42), dp(250),
                    new int[]{0x1400F0FF, 0x0000F0FF}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
            paint.setShader(null);
            paint.setColor(0x5910203A);
            float step = dp(22);
            for (float y = dp(10); y < height; y += step) {
                for (float x = dp(10); x < width; x += step) {
                    canvas.drawCircle(x, y, 0.7f * getResources().getDisplayMetrics().density, paint);
                }
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0x181A7691);
            canvas.drawCircle(width - dp(12), dp(42), dp(86), paint);
            canvas.drawCircle(width - dp(12), dp(42), dp(108), paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
