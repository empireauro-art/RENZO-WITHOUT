package com.renzo.without;

import android.Manifest;
import android.animation.Animator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.net.VpnService;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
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
import com.renzo.without.capture.RenzoVpnService;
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
    private static final int BG_VOID = 0xFF03060C;
    private static final int CARD_GLASS = 0xFF081120;
    private static final int CARD_ELEVATED = 0xFF0B192B;
    private static final int BORDER_SUBTLE = 0xFF173458;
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
        long lastUpdateTime;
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
    private TextView clearButton;
    private TextView captureButton;
    private TextView filterAll;
    private TextView filterDetected;
    private EditText searchInput;
    private LinearLayout inspectorPanel;
    private GridView appGrid;
    private BaseAdapter adapter;
    private boolean detectedOnly;
    private boolean captureRunning;
    private String lastObservedHost;
    private boolean captureReceiverRegistered;
    private static final int VPN_PERMISSION_REQUEST = 7301;
    private static final int OVERLAY_PERMISSION_REQUEST = 7302;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 7303;
    private String pendingOverlayPackage;
    private View bootSplash;

    private final BroadcastReceiver captureReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (RenzoVpnService.ACTION_STATUS.equals(action)) {
                captureRunning = intent.getBooleanExtra("running", false);
                String message = intent.getStringExtra("message");
                updateCaptureButton();
                renderInspector();
                if (!captureRunning && message != null
                        && message.toLowerCase(java.util.Locale.ROOT).contains("failed")) {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                }
            } else if (RenzoVpnService.ACTION_DATA.equals(action)) {
                String pkg = intent.getStringExtra("package");
                if (active != null && active.equals(pkg)) renderInspector();
            } else if (RenzoVpnService.ACTION_EVENT.equals(action)) {
                String host = intent.getStringExtra("host");
                String protocol = intent.getStringExtra("protocol");
                if ("ERROR".equals(protocol)) {
                    Toast.makeText(MainActivity.this, host == null ? "Proxy inspection error" : host,
                            Toast.LENGTH_SHORT).show();
                } else if (host != null) {
                    lastObservedHost = host;
                    if (scanStatus != null) {
                        scanStatus.setText((protocol == null ? "SEEN" : protocol) + " · " + host);
                    }
                }
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(BG_VOID));
        getWindow().setStatusBarColor(BG_VOID);
        getWindow().setNavigationBarColor(BG_VOID);

        store = new RecordStore(this);
        Set<String> previousSelection = store.selected();
        active = store.active();
        if (active == null && !previousSelection.isEmpty()) {
            active = previousSelection.iterator().next();
        }
        selected = new HashSet<>();
        if (active != null) selected.add(active);
        store.setSelected(selected);
        store.setActive(active);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(new CyberRadarBackgroundDrawable(
                getResources().getDisplayMetrics().density));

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
            showBootSplash(stage);
        }
        loadApps(false);
        loadGaid();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter();
        filter.addAction(RenzoVpnService.ACTION_STATUS);
        filter.addAction(RenzoVpnService.ACTION_DATA);
        filter.addAction(RenzoVpnService.ACTION_EVENT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(captureReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(captureReceiver, filter);
        }
        captureReceiverRegistered = true;
        captureRunning = RenzoVpnService.isRunning();
        updateCaptureButton();
    }

    @Override protected void onStop() {
        if (captureReceiverRegistered) {
            unregisterReceiver(captureReceiver);
            captureReceiverRegistered = false;
        }
        super.onStop();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_PERMISSION_REQUEST) {
            if (resultCode == RESULT_OK) startCaptureService();
            else Toast.makeText(this, "VPN permission was not granted", Toast.LENGTH_SHORT).show();
        } else if (requestCode == OVERLAY_PERMISSION_REQUEST) {
            if (Settings.canDrawOverlays(this)) {
                startFloatingRadarAndLaunchGame();
            } else {
                Toast.makeText(this, "Floating radar permission was not granted",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override protected void onDestroy() {
        if (bootSplash != null) {
            bootSplash.animate().cancel();
            bootSplash = null;
        }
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
        TextView subtitle = text("WITHOUT ROOT  //  SIGNAL INTELLIGENCE", 8.0f, 0xFF7DF9FF, Typeface.MONOSPACE);
        subtitle.setLetterSpacing(0.08f);
        subtitle.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        nameBlock.addView(subtitle);
        header.addView(nameBlock, new LinearLayout.LayoutParams(0, -2, 1f));

        captureButton = actionLabel("◉ ENGAGE CAPTURE", CYAN_PLASMA);
        captureButton.setTextSize(7.5f);
        captureButton.setPadding(dp(9), dp(9), dp(9), dp(9));
        captureButton.setOnClickListener(v -> toggleCapture());
        header.addView(captureButton, new LinearLayout.LayoutParams(-2, -2));
        updateCaptureButton();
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
        appGrid.setOnItemClickListener((parent, view, position, id) ->
                activateTarget(visibleApps.get(position)));
        panel.addView(appGrid, new LinearLayout.LayoutParams(-1, -2));

        TextView method = text("DEX SIGNATURES  +  OPTIONAL SYSTEM HTTP PROXY\nPROXY-AWARE APPS ONLY  ·  HTTPS BODY IS NOT DECRYPTED", 8.0f, TEXT_SECONDARY, Typeface.MONOSPACE);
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

        clearButton = dockButton("✕  CLEAR CAPTURED", 0xFFFF6B78);
        clearButton.setOnClickListener(v -> {
            if (active == null) {
                Toast.makeText(this, "Choose a target first", Toast.LENGTH_SHORT).show();
                return;
            }
            store.records.clear(active);
            renderInspector();
            refreshGrid();
            clearButton.setText("CLEARED TARGET ✓");
            clearButton.setTextColor(EMERALD_SIGNAL);
            clearButton.removeCallbacks(resetClearButton);
            clearButton.postDelayed(resetClearButton, 1400L);
            Toast.makeText(this, "Captured records cleared for active target", Toast.LENGTH_SHORT).show();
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
            TextView prompt = text("Tap any application below to make it the single active target and inspect its SDK signatures.", 11, TEXT_SECONDARY, Typeface.create("sans-serif", Typeface.NORMAL));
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
        SdkParser.Sdk selectedSdk = sdk();
        int selectedSdkColor = selectedSdk == null ? TEXT_SECONDARY : sdkColor(selectedSdk.name());
        String sdkLabel = sdkList.size() > 1 ? "SWITCH SDK ▾" :
                (selectedSdk == null ? "NO SDK" :
                        selectedSdk == SdkParser.Sdk.ADJUST && SdkParser.validGaid(gaid)
                                ? "ADJUST ✓ GAID READY" : selectedSdk.name());
        TextView sdkButton = actionLabel(sdkLabel, selectedSdkColor);
        if (sdkList.size() > 1) sdkButton.setOnClickListener(v -> chooseSdk());
        targetHeader.addView(sdkButton, new LinearLayout.LayoutParams(-2, dp(36)));
        inspectorPanel.addView(targetHeader);

        if (!sdkList.isEmpty()) {
            LinearLayout detectedBadges = new LinearLayout(this);
            detectedBadges.setOrientation(LinearLayout.HORIZONTAL);
            detectedBadges.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-1, -2);
            badgeParams.topMargin = dp(10);
            for (SdkParser.Sdk detectedSdk : sdkList) {
                String badge = detectedSdk == SdkParser.Sdk.ADJUST
                        && SdkParser.validGaid(gaid) ? "ADJUST  ✓ GAID READY" : detectedSdk.name();
                detectedBadges.addView(sdkChip(badge, sdkColor(detectedSdk.name())));
            }
            inspectorPanel.addView(detectedBadges, badgeParams);
        }

        String idLabel = sdk() == SdkParser.Sdk.ADJUST
                ? (SdkParser.validGaid(gaid) ? "02 // GAID READY" : "02 // GAID")
                : "02 // " + (sdk() == null ? "SDK" : sdk().name()) + " ID";
        String primary = primaryId();
        String aid = sdk() == SdkParser.Sdk.ADJUST ? "NOT REQUIRED FOR ADJUST"
                : sdk() == null ? null : store.records.get(active, sdk(), "aid");
        String ua = sdk() == SdkParser.Sdk.ADJUST ? "NOT REQUIRED FOR ADJUST"
                : sdk() == null ? null : store.records.get(active, sdk(), "ua");

        LinearLayout rowOne = matrixRow();
        int primaryAccent = sdk() == SdkParser.Sdk.ADJUST && SdkParser.validGaid(gaid)
                ? EMERALD_SIGNAL : selectedSdkColor;
        rowOne.addView(telemetryTile(idLabel, primary == null ? "AWAITING CAPTURE" : primary,
                primaryAccent), tileParams(true));
        rowOne.addView(telemetryTile("03 // ANDROID ID (AID)", emptyValue(aid), TEXT_SECONDARY),
                tileParams(false));
        LinearLayout.LayoutParams matrixParams = new LinearLayout.LayoutParams(-1, -2);
        matrixParams.topMargin = dp(14);
        inspectorPanel.addView(rowOne, matrixParams);

        LinearLayout rowTwo = matrixRow();
        rowTwo.addView(telemetryTile("04 // USER-AGENT", emptyValue(ua), TEXT_SECONDARY),
                tileParams(true));
        String captureMode = captureRunning
                ? "LOCAL PROXY ACTIVE\nHTTP + TLS SNI ONLY"
                : "PROXY OFFLINE\nHTTPS CONTENT ENCRYPTED";
        rowTwo.addView(telemetryTile("05 // CAPTURE MODE", captureMode,
                captureRunning ? EMERALD_SIGNAL : AMBER_PENDING), tileParams(false));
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
        addGuidedCaptureControls(app, selectedSdk);
    }

    private void addGuidedCaptureControls(App app, SdkParser.Sdk selectedSdk) {
        if (selectedSdk == SdkParser.Sdk.ADJUST) {
            TextView ready = text(SdkParser.validGaid(gaid)
                    ? "ADJUST  ·  DEVICE GAID READY  ·  VPN NOT REQUIRED"
                    : "ADJUST  ·  WAITING FOR DEVICE GAID", 8.5f,
                    SdkParser.validGaid(gaid) ? EMERALD_SIGNAL : AMBER_PENDING,
                    Typeface.MONOSPACE);
            ready.setGravity(Gravity.LEFT);
            LinearLayout.LayoutParams readyParams = new LinearLayout.LayoutParams(-1, -2);
            readyParams.topMargin = dp(11);
            inspectorPanel.addView(ready, readyParams);
            return;
        }

        if (selectedSdk != SdkParser.Sdk.APPSFLYER
                && selectedSdk != SdkParser.Sdk.SINGULAR) {
            TextView info = text("SELECT AN APPSFLYER, SINGULAR OR ADJUST TARGET TO CONTINUE",
                    8, TEXT_SECONDARY, Typeface.MONOSPACE);
            info.setGravity(Gravity.LEFT);
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
            infoParams.topMargin = dp(11);
            inspectorPanel.addView(info, infoParams);
            return;
        }

        String required = selectedSdk == SdkParser.Sdk.APPSFLYER
                ? "NEEDED  ·  AF_ID + AID + USER-AGENT + GAID"
                : "NEEDED  ·  SDID + GAID";
        TextView requirements = text(required, 8, TEXT_SECONDARY, Typeface.MONOSPACE);
        requirements.setGravity(Gravity.LEFT);
        LinearLayout.LayoutParams requirementParams = new LinearLayout.LayoutParams(-1, -2);
        requirementParams.topMargin = dp(11);
        inspectorPanel.addView(requirements, requirementParams);

        boolean caPresent = RenzoCaManager.isRenzoCaTrusted();
        TextView caStatus = actionLabel(caPresent
                ? "USER CA PRESENT  ·  APP TRUST NOT GUARANTEED"
                : "CA NOT CONFIGURED  ·  HTTPS PAYLOAD ENCRYPTED",
                caPresent ? AMBER_PENDING : TEXT_SECONDARY);
        caStatus.setTextSize(7.5f);
        caStatus.setOnClickListener(v -> showCaTrustInformation());
        LinearLayout.LayoutParams caParams = new LinearLayout.LayoutParams(-1, dp(38));
        caParams.topMargin = dp(9);
        inspectorPanel.addView(caStatus, caParams);

        TextView action = dockButton(captureRunning
                ? "OPEN GAME & CAPTURE" : "START VPN RADAR",
                captureRunning ? EMERALD_SIGNAL : CYAN_PLASMA);
        action.setOnClickListener(v -> {
            if (captureRunning) openGameAndCapture();
            else toggleCapture();
        });
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, dp(46));
        actionParams.topMargin = dp(9);
        inspectorPanel.addView(action, actionParams);

        TextView limitation = text(
                "HTTP PAYLOAD: ALLOWLISTED FIELDS ONLY  ·  HTTPS: SNI METADATA ONLY\n"
                        + "NO PINNING BYPASS  ·  USER-CA TRUST DEPENDS ON THE TARGET APP",
                7.2f, TEXT_SECONDARY, Typeface.MONOSPACE);
        limitation.setGravity(Gravity.LEFT);
        limitation.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams limitParams = new LinearLayout.LayoutParams(-1, -2);
        limitParams.topMargin = dp(8);
        inspectorPanel.addView(limitation, limitParams);
    }

    private void showCaTrustInformation() {
        boolean trusted = RenzoCaManager.isRenzoCaTrusted();
        String message = trusted
                ? "A certificate labelled RENZO Root CA is present in Android's CA store. "
                    + "This does not mean AppsFlyer or Singular trusts user-installed CAs. "
                    + "This build does not decrypt HTTPS or bypass certificate pinning."
                : "No RENZO Root CA was found in Android's CA store. This build does not "
                    + "ship a RENZO CA certificate or an HTTPS MITM engine, so there is "
                    + "nothing safe to install with one tap. HTTPS request bodies remain encrypted.";
        new AlertDialog.Builder(this)
                .setTitle("RENZO CA / TRUST STATUS")
                .setMessage(message)
                .setNegativeButton("CLOSE", null)
                .setPositiveButton("OPEN SECURITY SETTINGS", (dialog, which) -> {
                    try {
                        startActivity(RenzoCaManager.securitySettingsIntent());
                    } catch (Exception e) {
                        Toast.makeText(this, "Android security settings are unavailable",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void openGameAndCapture() {
        if (active == null || !captureRunning) {
            Toast.makeText(this, "Start the radar for the active app first",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        pendingOverlayPackage = active;
        if (!Settings.canDrawOverlays(this)) {
            Intent permission = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivityForResult(permission, OVERLAY_PERMISSION_REQUEST);
            } catch (Exception e) {
                Toast.makeText(this, "Open Android's Display over other apps setting manually",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        startFloatingRadarAndLaunchGame();
    }

    private void startFloatingRadarAndLaunchGame() {
        String packageName = pendingOverlayPackage == null ? active : pendingOverlayPackage;
        pendingOverlayPackage = null;
        if (packageName == null) return;

        SdkParser.Sdk currentSdk = sdk();
        String sdkName = currentSdk == null ? "" : currentSdk.name();
        Intent overlay = new Intent(this, FloatingRadarService.class)
                .putExtra(FloatingRadarService.EXTRA_TARGET_PACKAGE, packageName)
                .putExtra(FloatingRadarService.EXTRA_SDK, sdkName);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(overlay);
            else startService(overlay);
        } catch (Exception e) {
            Toast.makeText(this, "Could not start floating radar: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return;
        }

        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch == null) {
            Toast.makeText(this, "The selected app has no launchable activity",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open selected app: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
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
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setPadding(dp(10), dp(9), dp(8), dp(9));
        cell.setMinimumHeight(dp(88));
        String signature = found.getOrDefault(app.pkg, "");
        boolean adjustReady = signature.contains("ADJUST") && SdkParser.validGaid(gaid);
        cell.setBackground(surface(adjustReady ? EMERALD_SIGNAL :
                isActive ? CYAN_PLASMA : BORDER_SUBTLE, 16));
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

        TextView status = text(isActive ? "ACTIVE TARGET" : "TAP TO INSPECT",
                7.5f, isActive ? CYAN_PLASMA : TEXT_SECONDARY, Typeface.MONOSPACE);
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
            int color = sdkColor(value);
            String label = "ADJUST".equals(value) && SdkParser.validGaid(gaid)
                    ? "ADJUST  ✓ GAID READY" : value;
            host.addView(sdkChip(label, color));
        }
    }

    private int sdkColor(String name) {
        if ("ADJUST".equals(name)) return EMERALD_SIGNAL;
        if ("SINGULAR".equals(name)) return 0xFFB388FF;
        if ("APPSFLYER".equals(name)) return CYAN_PLASMA;
        return TEXT_SECONDARY;
    }

    private View sdkChip(String name, int color) {
        TextView chip = text(name, 7.5f, color, Typeface.create("sans-serif-bold", Typeface.NORMAL));
        chip.setPadding(dp(7), dp(3), dp(7), dp(3));
        chip.setBackground(surface(color, 9));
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

    private void activateTarget(App app) {
        if (app == null) return;
        boolean changed = !app.pkg.equals(active);
        active = app.pkg;
        selected.clear();
        selected.add(app.pkg);
        store.setSelected(selected);
        store.setActive(active);
        if (!found.containsKey(app.pkg)) scan(app);
        renderInspector();
        refreshGrid();
        if (changed) {
            animateInspectorTransition();
            if (captureRunning) startCaptureService();
        }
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

    private void loadApps(boolean forceRescan) {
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
                    PackageInfo packageInfo = pm.getPackageInfo(app.pkg, 0);
                    app.installed = packageInfo.firstInstallTime;
                    app.lastUpdateTime = packageInfo.lastUpdateTime;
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
                found.clear();

                if (active != null && findApp(active) == null) {
                    active = null;
                    selected.clear();
                    store.setActive(null);
                    store.setSelected(selected);
                }

                List<App> toScan = new ArrayList<>();
                for (App app : list) {
                    String cached = forceRescan ? null
                            : store.cachedSdkScan(app.pkg, app.lastUpdateTime);
                    if (cached != null) found.put(app.pkg, cached);
                    else toScan.add(app);
                }

                refreshGrid();
                renderInspector();
                for (App app : toScan) scan(app, forceRescan);

                if (scanStatus != null) {
                    if (forceRescan) scanStatus.setText("MANUAL FULL RESCAN · " + list.size() + " APPS");
                    else scanStatus.setText(toScan.isEmpty()
                            ? "PERSISTENT SDK CACHE · " + list.size() + " APPS"
                            : "CACHE HIT " + (list.size() - toScan.size())
                                    + " · SCANNING " + toScan.size());
                }
            });
        });
    }

    private void scan(App app) {
        scan(app, false);
    }

    private void scan(App app, boolean forceRefresh) {
        if (app == null || (!forceRefresh && found.containsKey(app.pkg))
                || !scanning.add(app.pkg)) {
            return;
        }
        if (forceRefresh) found.remove(app.pkg);
        refreshGrid();
        scans.execute(() -> {
            String result;
            try {
                result = SdkDetector.detectCached(app.info, app.pkg, app.lastUpdateTime,
                        store, forceRefresh);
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
                    refreshGrid();
                })
                .show();
    }

    private String primaryId() {
        SdkParser.Sdk current = sdk();
        if (current == null) return null;
        if (current == SdkParser.Sdk.ADJUST && SdkParser.validGaid(gaid)) return gaid;
        return store.records.primaryId(active, current);
    }

    private String export() {
        SdkParser.Sdk current = sdk();
        if (current == null) return null;
        if (current == SdkParser.Sdk.ADJUST && SdkParser.validGaid(gaid)) return gaid;
        return store.records.export(active, current);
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
                if (active != null && sdk() == SdkParser.Sdk.ADJUST) {
                    renderInspector();
                }
                refreshGrid();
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

    private void toggleCapture() {
        if (captureRunning || RenzoVpnService.isRunning()) {
            Intent stop = new Intent(this, RenzoVpnService.class)
                    .setAction(RenzoVpnService.ACTION_STOP);
            startService(stop);
            captureRunning = false;
            updateCaptureButton();
            renderInspector();
            return;
        }
        if (active == null) {
            Toast.makeText(this, "Choose an active target first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ensureNotificationPermission()) return;

        Intent permission = VpnService.prepare(this);
        if (permission != null) {
            startActivityForResult(permission, VPN_PERMISSION_REQUEST);
        } else {
            startCaptureService();
        }
    }

    private boolean ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
            Toast.makeText(this, "Allow notifications to see capture confirmations",
                    Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                     int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            Toast.makeText(this,
                    grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED
                            ? "Notifications enabled — tap START VPN RADAR again"
                            : "Capture notifications are disabled",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void startCaptureService() {
        if (active == null) {
            Toast.makeText(this, "Choose an active target first", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent start = new Intent(this, RenzoVpnService.class)
                .setAction(RenzoVpnService.ACTION_START)
                .putExtra(RenzoVpnService.EXTRA_TARGET_PACKAGE, active);
        try {
            startForegroundService(start);
            if (captureButton != null) captureButton.setText("◌ CONNECTING…");
        } catch (Exception e) {
            Toast.makeText(this, "Could not start capture: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void updateCaptureButton() {
        if (captureButton == null) return;
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(18));
        background.setColor(captureRunning ? 0x3320D58A : CARD_GLASS);
        background.setStroke(dp(1), captureRunning ? EMERALD_SIGNAL : CYAN_PLASMA);
        captureButton.setBackground(background);
        captureButton.setText(captureRunning ? "● RADAR LIVE" : "◉ ENGAGE CAPTURE");
        captureButton.setTextColor(captureRunning ? EMERALD_SIGNAL : CYAN_PLASMA);
    }

    private final Runnable resetClearButton = () -> {
        if (clearButton != null) {
            clearButton.setText("✕  CLEAR CAPTURED");
            clearButton.setTextColor(0xFFFF6B78);
        }
    };

    private void animateInspectorTransition() {
        if (inspectorPanel == null) return;
        inspectorPanel.animate().cancel();
        inspectorPanel.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        inspectorPanel.setAlpha(0.35f);
        inspectorPanel.setTranslationY(dp(6));
        inspectorPanel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    inspectorPanel.setAlpha(1f);
                    inspectorPanel.setTranslationY(0f);
                    inspectorPanel.setLayerType(View.LAYER_TYPE_NONE, null);
                })
                .start();
    }

    private void showBootSplash(FrameLayout host) {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackground(new CyberRadarBackgroundDrawable(
                getResources().getDisplayMetrics().density));
        overlay.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        LinearLayout centre = new LinearLayout(this);
        centre.setOrientation(LinearLayout.VERTICAL);
        centre.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams centreParams = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        overlay.addView(centre, centreParams);
        centre.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        centre.setAlpha(0f);
        centre.setScaleX(0.97f);
        centre.setScaleY(0.97f);

        FrameLayout emblem = new FrameLayout(this);
        LinearLayout.LayoutParams emblemParams = new LinearLayout.LayoutParams(dp(124), dp(124));
        emblemParams.bottomMargin = dp(18);
        centre.addView(emblem, emblemParams);

        CrownMarkView radar = new CrownMarkView(this);
        radar.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        emblem.addView(radar, new FrameLayout.LayoutParams(dp(82), dp(82), Gravity.CENTER));
        emblem.addView(new ScanningLensView(this),
                new FrameLayout.LayoutParams(dp(118), dp(118), Gravity.CENTER));

        TextView brand = text("RENZO PRIME", 26, TEXT_PRIMARY,
                Typeface.create("sans-serif-black", Typeface.NORMAL));
        brand.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        brand.setLetterSpacing(0.18f);
        brand.setShadowLayer(dp(14), 0, 0, 0x997DF9FF);
        brand.getPaint().setShader(new LinearGradient(0, 0, dp(280), 0,
                new int[]{0xFFE0F7FA, 0xFF7DF9FF, 0xFF00E5FF},
                null, Shader.TileMode.CLAMP));
        centre.addView(brand);

        TextView tagline = text("WITHOUT ROOT  //  PACKET TELEMETRY", 9, 0xFF7DF9FF,
                Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tagline.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        tagline.setLetterSpacing(0.10f);
        tagline.setPadding(dp(14), dp(9), dp(14), dp(9));
        tagline.setBackground(surface(0x667DF9FF, 24));
        LinearLayout.LayoutParams taglineParams = new LinearLayout.LayoutParams(-2, -2);
        taglineParams.topMargin = dp(13);
        centre.addView(tagline, taglineParams);

        TextView footer = text("PACKET TELEMETRY  ·  APPSFLYER / SINGULAR / ADJUST", 8, TEXT_SECONDARY,
                Typeface.MONOSPACE);
        footer.setLetterSpacing(0.05f);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-2, -2);
        footerParams.topMargin = dp(22);
        centre.addView(footer, footerParams);

        host.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        bootSplash = overlay;
        centre.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(1100L)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .start();
        overlay.postDelayed(() -> overlay.animate()
                .alpha(0f)
                .scaleX(1.04f)
                .scaleY(1.04f)
                .setDuration(320L)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    if (overlay.getParent() instanceof ViewGroup) {
                        ((ViewGroup) overlay.getParent()).removeView(overlay);
                    }
                    if (bootSplash == overlay) bootSplash = null;
                })
                .start(), 1350L);
    }

    private final class ScanningLensView extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beam = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lens = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private android.animation.ValueAnimator scanAnimator;
        private float scanPosition = 0f;

        ScanningLensView(Context context) {
            super(context);
            track.setStyle(Paint.Style.STROKE);
            beam.setStyle(Paint.Style.STROKE);
            beam.setStrokeCap(Paint.Cap.ROUND);
            lens.setStyle(Paint.Style.STROKE);
            handle.setStyle(Paint.Style.STROKE);
            handle.setStrokeCap(Paint.Cap.ROUND);
            setLayerType(View.LAYER_TYPE_HARDWARE, null);
            setContentDescription("Animated ice-blue scanning lens");
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            scanAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
            scanAnimator.setDuration(1450L);
            scanAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            scanAnimator.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            scanAnimator.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            scanAnimator.addUpdateListener(value -> {
                scanPosition = (Float) value.getAnimatedValue();
                invalidate();
            });
            scanAnimator.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (scanAnimator != null) {
                scanAnimator.cancel();
                scanAnimator.removeAllUpdateListeners();
                scanAnimator = null;
            }
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float width = getWidth();
            float height = getHeight();
            float cx = width * 0.5f;
            float cy = height * 0.5f;
            float radius = Math.min(width, height) * 0.43f;

            track.setStrokeWidth(0.8f * density);
            track.setColor(0x557DF9FF);
            canvas.drawCircle(cx, cy, radius, track);

            float y = cy + (scanPosition - 0.5f) * radius * 1.05f;
            beam.setStrokeWidth(1.25f * density);
            beam.setColor(0xBB7DF9FF);
            canvas.drawLine(cx - radius * 0.92f, y, cx + radius * 0.92f, y, beam);

            float x = cx - radius * 0.78f + scanPosition * radius * 1.56f;
            lens.setStrokeWidth(1.7f * density);
            lens.setColor(0xFF7DF9FF);
            lens.setShadowLayer(5f * density, 0, 0, 0x997DF9FF);
            canvas.drawCircle(x, y, 8.5f * density, lens);
            lens.clearShadowLayer();

            handle.setStrokeWidth(2f * density);
            handle.setColor(0xFFE0F7FA);
            canvas.drawLine(x + 6f * density, y + 6f * density,
                    x + 12f * density, y + 12f * density, handle);

            beam.setStrokeWidth(1f * density);
            beam.setColor(0x997DF9FF);
            canvas.drawLine(x - 12f * density, y, x - 5f * density, y, beam);
            canvas.drawLine(x + 5f * density, y, x + 12f * density, y, beam);
            canvas.drawLine(x, y - 12f * density, x, y - 5f * density, beam);
            canvas.drawLine(x, y + 5f * density, x, y + 12f * density, beam);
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
        drawable.setStroke(Math.max(1, dp(1.2f)), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int dp(float value) {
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


}
