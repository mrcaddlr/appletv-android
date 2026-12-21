package com.mrcaddlr.tvinstaller;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.flyfishxu.kadb.Kadb;
import com.flyfishxu.kadb.KadbOptions;
import com.flyfishxu.kadb.DelayedAckMode;
import com.flyfishxu.kadb.cert.KadbCert;
import com.flyfishxu.kadb.cert.KadbCertPolicy;
import com.flyfishxu.kadb.stream.AdbStream;

public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probes = Executors.newFixedThreadPool(32);
    private TextView status;
    private TextView device;
    private Button scanButton;
    private Button installButton;
    private Button appsButton;
    private Button restoreButton;
    private Button appleHomeButton;
    private Button googleHomeButton;
    private final List<Button> remoteButtons = new ArrayList<>();
    private String tvIp;
    private boolean adbConnected;
    // Remote keys share one long-lived shell process. One-shot shell commands
    // close their ADB stream after every key and have been unreliable on this TV.
    private volatile AdbStream remoteControlStream;
    private volatile Kadb remoteControlManager;
    private volatile Kadb adbSession;

    private LinearLayout pageHost;
    private View remotePage;
    private View setupPage;
    private View settingsPage;
    private String selectedTab = "remote";
    private boolean darkMode;
    private View remoteConnectionDot;
    private TextView remoteConnectionLabel;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String appearance = getSharedPreferences("appearance", MODE_PRIVATE).getString("mode", "system");
        darkMode = "dark".equals(appearance) || ("system".equals(appearance)
                && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        buildUi();
        try {
            initAdbIdentity();
            scanForTv();
        } catch (Exception e) {
            Log.e("TVCompanion", "Could not initialize the persistent ADB identity", e);
            status.setText("Could not prepare the TV connection. Restart the companion and try again.");
        }
    }

    private int color(int light, int dark) { return darkMode ? dark : light; }
    private int pageBackground() { return color(Color.rgb(242, 242, 247), Color.rgb(0, 0, 0)); }
    private int surfaceColor() { return color(Color.WHITE, Color.rgb(28, 28, 30)); }
    private int secondarySurface() { return color(Color.rgb(242, 242, 247), Color.rgb(44, 44, 46)); }
    private int primaryText() { return color(Color.rgb(28, 28, 30), Color.WHITE); }
    private int secondaryText() { return color(Color.rgb(99, 99, 102), Color.rgb(174, 174, 178)); }
    private int accentColor() { return Color.rgb(0, 122, 255); }

    private void buildUi() {
        remoteButtons.clear();
        int background = pageBackground();
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        getWindow().getDecorView().setSystemUiVisibility(darkMode ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(background);

        pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        pageHost.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        shell.addView(pageHost);

        remotePage = buildRemotePage();
        setupPage = buildSetupPage();
        settingsPage = buildSettingsPage();
        pageHost.addView(remotePage);
        pageHost.addView(setupPage);
        pageHost.addView(settingsPage);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER);
        tabs.setPadding(dp(7), dp(6), dp(7), dp(6));
        tabs.setBackground(roundDrawable(surfaceColor(), 25));
        tabs.setElevation(dp(8));
        String[] names = {"Remote", "Setup", "Settings"};
        String[] ids = {"remote", "setup", "settings"};
        String[] glyphs = {"⌖", "▤", "⚙"};
        for (int i = 0; i < names.length; i++) {
            final String id = ids[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView glyph = new TextView(this);
            glyph.setText(glyphs[i]);
            glyph.setTextSize(20);
            glyph.setGravity(Gravity.CENTER);
            glyph.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            TextView label = new TextView(this);
            label.setText(names[i]);
            label.setTextSize(11);
            label.setGravity(Gravity.CENTER);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            item.addView(glyph);
            item.addView(label);
            item.setOnClickListener(v -> {
                if (getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("haptics", true)) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                showTab(id);
            });
            tabs.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
            item.setTag("tab:" + id);
        }
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(-1, -2);
        tabParams.leftMargin = dp(16);
        tabParams.rightMargin = dp(16);
        tabParams.bottomMargin = dp(10);
        shell.addView(tabs, tabParams);
        setContentView(shell);
        showTab(selectedTab);
        scanButton.setEnabled(true);
        if (tvIp != null && adbConnected) {
            device.setText("TCL Android TV");
            status.setText("Connected at " + tvIp + ":5555");
            installButton.setEnabled(true);
            appsButton.setEnabled(true);
            appleHomeButton.setEnabled(true);
            googleHomeButton.setEnabled(true);
            setRemoteEnabled(true);
            updateRestoreButton();
        } else {
            installButton.setEnabled(false);
            appsButton.setEnabled(false);
            appleHomeButton.setEnabled(false);
            googleHomeButton.setEnabled(false);
            setRemoteEnabled(false);
            updateRestoreButton();
        }
    }

    private View buildRemotePage() {
        LinearLayout root = pageRoot("Remote", "A simple, precise way to control your TV.");
        LinearLayout connection = card(root);
        connection.setOrientation(LinearLayout.HORIZONTAL);
        connection.setGravity(Gravity.CENTER_VERTICAL);
        remoteConnectionDot = new View(this);
        remoteConnectionDot.setBackground(roundDrawable(Color.rgb(142, 142, 147), 20));
        connection.addView(remoteConnectionDot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        remoteConnectionLabel = new TextView(this);
        remoteConnectionLabel.setText("Not connected");
        remoteConnectionLabel.setTextColor(primaryText());
        remoteConnectionLabel.setTextSize(14);
        remoteConnectionLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams connectionLabelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        connectionLabelParams.leftMargin = dp(10);
        connection.addView(remoteConnectionLabel, connectionLabelParams);
        TextView setupLink = new TextView(this);
        setupLink.setText("Setup  ›");
        setupLink.setTextColor(accentColor());
        setupLink.setTextSize(13);
        setupLink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        connection.addView(setupLink);
        setupLink.setOnClickListener(v -> showTab("setup"));
        updateRemoteConnectionUi(tvIp != null && adbConnected, tvIp == null ? "Not connected" : "Connected to your TV");
        LinearLayout padCard = card(root);
        addSectionLabel(padCard, "NAVIGATION");
        TextView hint = bodyText("Tap to move. Hold a direction to repeat.");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(4);
        padCard.addView(hint, hp);
        LinearLayout dpad = new LinearLayout(this);
        dpad.setOrientation(LinearLayout.VERTICAL);
        dpad.setGravity(Gravity.CENTER);
        dpad.setPadding(dp(8), dp(10), dp(8), dp(4));
        dpad.setBackground(roundDrawable(secondarySurface(), 24));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
        dp.topMargin = dp(15);
        padCard.addView(dpad, dp);
        addDpadRow(dpad, new String[] {"", "↑", ""}, new int[] {-1, 19, -1});
        addDpadRow(dpad, new String[] {"←", "●", "→"}, new int[] {21, 23, 22});
        addDpadRow(dpad, new String[] {"", "↓", ""}, new int[] {-1, 20, -1});

        LinearLayout controls = card(root);
        addSectionLabel(controls, "CONTROLS");
        addRemoteRow(controls, new String[] {"Back", "Home", "Menu"}, new int[] {4, 3, 82});
        addRemoteRow(controls, new String[] {"Vol −", "Mute", "Vol +"}, new int[] {25, 164, 24});
        addRemoteRow(controls, new String[] {"Rewind", "Play / pause", "Forward"}, new int[] {89, 85, 90});
        return wrapPage(root);
    }

    private View buildSetupPage() {
        LinearLayout root = pageRoot("Setup", "Connect your TV and manage its home screen.");
        LinearLayout connectionCard = card(root);
        addSectionLabel(connectionCard, "YOUR TV");
        device = new TextView(this);
        device.setText("Searching for your TV…");
        device.setTextColor(primaryText());
        device.setTextSize(19);
        device.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams deviceParams = new LinearLayout.LayoutParams(-1, -2);
        deviceParams.topMargin = dp(9);
        connectionCard.addView(device, deviceParams);
        status = bodyText("Make sure your phone and TV are connected to the same Wi-Fi network.");
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(5);
        connectionCard.addView(status, statusParams);
        scanButton = makeButton("Find TV", true);
        addCardButton(connectionCard, scanButton, 15);
        scanButton.setOnClickListener(v -> scanForTv());

        LinearLayout firstRun = card(root);
        addSectionLabel(firstRun, "FIRST-TIME SETUP");
        addSetupStep(firstRun, "1", "Enable network debugging", "On your TV, open Developer options and turn on network or wireless debugging.");
        addSetupStep(firstRun, "2", "Approve this phone", "When the TV asks to allow debugging, confirm the prompt.");
        addSetupStep(firstRun, "3", "Connect", "Keep both devices on the same Wi-Fi, then tap Find TV above.");

        LinearLayout management = card(root);
        addSectionLabel(management, "TV MANAGEMENT");
        installButton = makeButton("Install or update launcher", true);
        installButton.setEnabled(false);
        addCardButton(management, installButton, 13);
        installButton.setOnClickListener(v -> downloadAndInstall());
        appsButton = makeButton("Manage installed apps", false);
        appsButton.setEnabled(false);
        addCardButton(management, appsButton, 8);
        appsButton.setOnClickListener(v -> showAppManager());
        restoreButton = makeButton("No app changes to restore", false);
        restoreButton.setEnabled(false);
        addCardButton(management, restoreButton, 8);
        restoreButton.setOnClickListener(v -> restoreAllDebloatChanges());

        addSectionLabelWithTop(management, "DEFAULT HOME APP", 18);
        appleHomeButton = makeButton("Use Apple TV launcher", false);
        appleHomeButton.setEnabled(false);
        addCardButton(management, appleHomeButton, 8);
        appleHomeButton.setOnClickListener(v -> confirmHomeSwitch("com.gathin.tvhome", "Apple TV launcher"));
        googleHomeButton = makeButton("Switch back to Google TV", false);
        googleHomeButton.setEnabled(false);
        addCardButton(management, googleHomeButton, 8);
        googleHomeButton.setOnClickListener(v -> confirmHomeSwitch("com.google.android.apps.tv.launcherx", "Google TV"));
        TextView note = bodyText("Apps are disabled, not uninstalled. Changes made here are recorded so you can restore them. Essential system and TV apps are protected.");
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(13);
        management.addView(note, noteParams);
        return wrapPage(root);
    }

    private void addSetupStep(LinearLayout parent, String number, String title, String description) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(15);
        parent.addView(row, rowParams);
        TextView index = new TextView(this);
        index.setText(number);
        index.setGravity(Gravity.CENTER);
        int stepAccent = "1".equals(number)
                ? color(Color.rgb(88, 86, 214), Color.rgb(174, 170, 255))
                : "2".equals(number)
                ? color(Color.rgb(0, 145, 130), Color.rgb(100, 220, 200))
                : color(Color.rgb(191, 105, 45), Color.rgb(255, 190, 130));
        int stepSurface = "1".equals(number)
                ? color(Color.rgb(242, 240, 255), Color.rgb(55, 52, 78))
                : "2".equals(number)
                ? color(Color.rgb(232, 248, 245), Color.rgb(39, 66, 62))
                : color(Color.rgb(255, 243, 232), Color.rgb(76, 57, 43));
        index.setTextColor(stepAccent);
        index.setTextSize(14);
        index.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        index.setBackground(roundDrawable(stepSurface, 18));
        row.addView(index, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, -2, 1f);
        copyParams.leftMargin = dp(12);
        row.addView(copy, copyParams);
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(primaryText());
        heading.setTextSize(14);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copy.addView(heading);
        TextView detail = bodyText(description);
        detail.setTextSize(12);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(2);
        copy.addView(detail, detailParams);
    }

    private View buildSettingsPage() {
        LinearLayout root = pageRoot("Settings", "Make the companion feel right at home.");
        LinearLayout appearance = card(root);
        addSectionLabel(appearance, "APPEARANCE");
        TextView appearanceHint = bodyText("Choose how TV Companion looks.");
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(5);
        appearance.addView(appearanceHint, hintParams);
        String current = getSharedPreferences("appearance", MODE_PRIVATE).getString("mode", "system");
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setPadding(dp(4), dp(4), dp(4), dp(4));
        choices.setBackground(roundDrawable(secondarySurface(), 12));
        LinearLayout.LayoutParams choiceParams = new LinearLayout.LayoutParams(-1, dp(44));
        choiceParams.topMargin = dp(14);
        appearance.addView(choices, choiceParams);
        String[] labels = {"System", "Light", "Dark"};
        String[] values = {"system", "light", "dark"};
        for (int i = 0; i < labels.length; i++) {
            final String value = values[i];
            TextView choice = new TextView(this);
            choice.setText(labels[i]);
            choice.setTextSize(14);
            choice.setGravity(Gravity.CENTER);
            choice.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            boolean selected = current.equals(value);
            choice.setTextColor(selected ? primaryText() : secondaryText());
            if (selected) choice.setBackground(roundDrawable(surfaceColor(), 9));
            choices.addView(choice, new LinearLayout.LayoutParams(0, -1, 1f));
            choice.setOnClickListener(v -> {
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("mode", value).apply();
                darkMode = "dark".equals(value) || ("system".equals(value)
                        && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES);
                buildUi();
            });
        }
        LinearLayout interaction = card(root);
        addSectionLabel(interaction, "INTERACTION");
        Switch haptics = new Switch(this);
        haptics.setText("Haptic feedback");
        haptics.setTextColor(primaryText());
        haptics.setTextSize(14);
        haptics.setChecked(getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("haptics", true));
        haptics.setOnCheckedChangeListener((button, checked) ->
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putBoolean("haptics", checked).apply());
        LinearLayout.LayoutParams hapticParams = new LinearLayout.LayoutParams(-1, dp(48));
        hapticParams.topMargin = dp(7);
        interaction.addView(haptics, hapticParams);

        LinearLayout about = card(root);
        addSectionLabel(about, "ABOUT");
        TextView appName = new TextView(this);
        appName.setText("TV Companion");
        appName.setTextColor(primaryText());
        appName.setTextSize(17);
        appName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
        nameParams.topMargin = dp(8);
        about.addView(appName, nameParams);
        TextView version = bodyText("Version 1.0 · Android companion");
        about.addView(version);
        TextView signing = bodyText("Updates are designed to install over the existing companion when signed with the same release key.");
        LinearLayout.LayoutParams signingParams = new LinearLayout.LayoutParams(-1, -2);
        signingParams.topMargin = dp(8);
        about.addView(signing, signingParams);
        return wrapPage(root);
    }

    private LinearLayout pageRoot(String titleText, String subtitleText) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        root.setBackgroundColor(pageBackground());
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(primaryText());
        title.setTextSize(34);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        root.addView(title);
        TextView subtitle = bodyText(subtitleText);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(3);
        root.addView(subtitle, subtitleParams);
        return root;
    }

    private View wrapPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        return scroll;
    }

    private TextView bodyText(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(secondaryText());
        text.setTextSize(13);
        return text;
    }

    private void addSectionLabelWithTop(LinearLayout parent, String value, int top) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextColor(secondaryText());
        label.setTextSize(12);
        label.setLetterSpacing(.04f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        parent.addView(label, p);
    }

    private void updateRemoteConnectionUi(boolean connected, String message) {
        if (remoteConnectionLabel == null || remoteConnectionDot == null) return;
        remoteConnectionLabel.setText(message);
        int dotColor = connected ? Color.rgb(52, 199, 89) : Color.rgb(142, 142, 147);
        remoteConnectionDot.setBackground(roundDrawable(dotColor, 20));
    }

    private void showTab(String tab) {
        selectedTab = tab;
        View next = "setup".equals(tab) ? setupPage : "settings".equals(tab) ? settingsPage : remotePage;
        View[] pages = {remotePage, setupPage, settingsPage};
        for (View page : pages) page.setVisibility(page == next ? View.VISIBLE : View.GONE);
        if (next != null) {
            next.setAlpha(0f);
            next.setTranslationY(dp(7));
            next.animate().alpha(1f).translationY(0f).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        View nav = ((LinearLayout) pageHost.getParent()).getChildAt(1);
        if (nav instanceof LinearLayout) {
            LinearLayout tabs = (LinearLayout) nav;
            for (int i = 0; i < tabs.getChildCount(); i++) {
                LinearLayout item = (LinearLayout) tabs.getChildAt(i);
                boolean selected = ("tab:" + tab).equals(item.getTag());
                item.setBackground(roundDrawable(selected ? secondarySurface() : surfaceColor(), 13));
                for (int j = 0; j < item.getChildCount(); j++) {
                    TextView label = (TextView) item.getChildAt(j);
                    label.setTextColor(selected ? accentColor() : secondaryText());
                }
                item.animate().scaleX(selected ? 1.035f : 1f).scaleY(selected ? 1.035f : 1f)
                        .alpha(selected ? 1f : .78f).setDuration(180)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
        }
    }

    private GradientDrawable roundDrawable(int fill, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(17), dp(17), dp(17), dp(17));
        panel.setBackground(roundDrawable(surfaceColor(), 20));
        panel.setElevation(dp(1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(16);
        parent.addView(panel, params);
        return panel;
    }

    private void addSectionLabel(LinearLayout parent, String value) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextColor(secondaryText());
        label.setTextSize(12);
        label.setLetterSpacing(.04f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        parent.addView(label);
    }

    private Button makeButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setAllCaps(false);
        button.setTextColor(primary ? Color.WHITE : accentColor());
        button.setMinHeight(dp(46));
        button.setPadding(dp(12), dp(7), dp(12), dp(7));
        button.setBackground(roundDrawable(primary ? accentColor() : secondarySurface(), 13));
        button.setStateListAnimator(null);
        button.setOnTouchListener((view, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                if (getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("haptics", true)) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                view.animate().scaleX(.975f).scaleY(.975f).setDuration(90).start();
            } else if (event.getAction() == android.view.MotionEvent.ACTION_UP
                    || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(160)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.15f)).start();
            }
            return false;
        });
        return button;
    }

    private void addCardButton(LinearLayout parent, Button button, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.topMargin = dp(topMargin);
        parent.addView(button, params);
    }

    private void addDpadRow(LinearLayout parent, String[] labels, int[] keyCodes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(6);
        parent.addView(row, rowParams);
        for (int i = 0; i < labels.length; i++) {
            if (keyCodes[i] < 0) {
                row.addView(new View(this), new LinearLayout.LayoutParams(dp(58), dp(54)));
                continue;
            }
            final String actionLabel = keyCodes[i] == 23 ? "OK" : labels[i];
            Button button = makeButton(actionLabel, keyCodes[i] == 23);
            button.setTextSize(keyCodes[i] == 23 ? 13 : 23);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            button.setBackground(roundDrawable(keyCodes[i] == 23 ? accentColor()
                    : color(Color.WHITE, Color.rgb(58, 58, 60)), 28));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(54), dp(54));
            if (i > 0) params.leftMargin = dp(9);
            row.addView(button, params);
            final int code = keyCodes[i];
            button.setOnClickListener(v -> sendRemoteKey(code, actionLabel));
            remoteButtons.add(button);
            button.setEnabled(false);
        }
    }

    private void addRemoteRow(LinearLayout parent, String[] labels, int[] keyCodes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(8);
        parent.addView(row, rowParams);
        for (int i = 0; i < labels.length; i++) {
            if (keyCodes[i] < 0) {
                View spacer = new View(this);
                row.addView(spacer, new LinearLayout.LayoutParams(0, dp(48), 1f));
            } else {
                final String actionLabel = labels[i];
                Button button = makeButton(actionLabel, actionLabel.equals("OK"));
                button.setTextSize(actionLabel.length() > 5 ? 12 : 15);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
                if (i > 0) params.leftMargin = dp(7);
                row.addView(button, params);
                final int code = keyCodes[i];
                button.setOnClickListener(v -> sendRemoteKey(code, actionLabel));
                remoteButtons.add(button);
                button.setEnabled(false);
            }
        }
    }

    private void setRemoteEnabled(boolean enabled) {
        for (Button button : remoteButtons) button.setEnabled(enabled);
    }

    private void sendRemoteKey(int keyCode, String label) {
        if (tvIp == null) {
            status.setText("Find and connect to your TV before using the remote.");
            return;
        }
        final String target = tvIp;
        worker.execute(() -> {
            try {
                ensureRemoteControlSession(target);
                // Never replay an ambiguous keypress. The TV may already have received it.
                remoteControlStream.getSink().writeUtf8(keyCode + "\n").flush();
                runOnUiThread(() -> status.setText("Sent " + label + " to your TV."));
            } catch (Exception e) {
                Log.e("TVCompanion", "Remote-control ADB session failed", e);
                closeRemoteControlSession();
                discardAdbSession();
                runOnUiThread(() -> {
                    status.setText("The TV connection was interrupted. Tap Find TV to reconnect.");
                    updateRemoteConnectionUi(false, "Connection interrupted");
                    setRemoteEnabled(false);
                });
            }
        });
    }

    private void ensureRemoteControlSession(String target) throws Exception {
        if (remoteControlStream != null && remoteControlManager != null
                && remoteControlManager.connectionCheck()) return;
        closeRemoteControlSession();
        Kadb manager = ensureConnected();
        // A raw exec stream has no PTY echo and stays open for successive key events.
        String command = "while IFS= read -r key; do input keyevent \"$key\" >/dev/null 2>&1; done";
        AdbStream stream = manager.open("exec:" + command);
        remoteControlManager = manager;
        remoteControlStream = stream;
        watchRemoteControlStream(stream);
    }

    private void watchRemoteControlStream(AdbStream stream) {
        probes.execute(() -> {
            try {
                while (stream.getSource().readUtf8Line() != null) { /* drain output */ }
            } catch (Exception e) {
                Log.e("TVCompanion", "Remote-control stream ended", e);
            } finally {
                if (remoteControlStream == stream) {
                    remoteControlStream = null;
                    remoteControlManager = null;
                    adbConnected = false;
                    runOnUiThread(() -> {
                        if (tvIp != null) {
                            status.setText("The TV remote disconnected. Tap Find TV to reconnect.");
                            setRemoteEnabled(false);
                        }
                    });
                    try { stream.close(); } catch (Exception ignored) { }
                }
            }
        });
    }

    private void closeRemoteControlSession() {
        AdbStream stream = remoteControlStream;
        remoteControlStream = null;
        remoteControlManager = null;
        if (stream != null) {
            try { stream.close(); } catch (Exception ignored) { }
        }
    }

    private void scanForTv() {
        scanButton.setEnabled(false);
        installButton.setEnabled(false);
        if (appsButton != null) appsButton.setEnabled(false);
        if (restoreButton != null) restoreButton.setEnabled(false);
        if (appleHomeButton != null) appleHomeButton.setEnabled(false);
        if (googleHomeButton != null) googleHomeButton.setEnabled(false);
        closeRemoteControlSession();
        discardAdbSession();
        tvIp = null;
        adbConnected = false;
        setRemoteEnabled(false);
        device.setText("Searching your Wi-Fi network…");
        status.setText("Checking for Android TV devices with ADB enabled.");
        updateRemoteConnectionUi(false, "Searching for your TV");
        worker.execute(() -> {
            try {
                List<String> candidates = findOpenAdbHosts();
                if (candidates.isEmpty()) {
                    showScanFailure("No ADB device found. Check that the TV is on the same Wi-Fi and network ADB is enabled.");
                    return;
                }
                String unauthorizedIp = null;
                for (String host : candidates) {
                    Kadb manager = createAdbSession(host);
                    try {
                        String handshake = manager.shell("echo ok").getAllOutput().trim();
                        if (!"ok".equals(handshake)) throw new IOException("ADB handshake returned an unexpected response.");
                        String info = shell(manager,
                                "getprop ro.product.manufacturer; getprop ro.product.model; getprop ro.product.device");
                        String lower = info.toLowerCase();
                        if (lower.contains("tcl") || lower.contains("g09")) {
                            tvIp = host;
                            adbSession = manager;
                            adbConnected = true;
                            String pretty = info.replace("\r", "").trim().replace("\n", " ");
                            runOnUiThread(() -> {
                                device.setText(pretty.isEmpty() ? "TCL Android TV" : pretty);
                                status.setText("Connected at " + host + ":5555");
                                updateRemoteConnectionUi(true, "Connected to your TV");
                                installButton.setEnabled(true);
                                appsButton.setEnabled(true);
                                appleHomeButton.setEnabled(true);
                                googleHomeButton.setEnabled(true);
                                setRemoteEnabled(true);
                                updateRestoreButton();
                                scanButton.setEnabled(true);
                            });
                            return;
                        }
                        manager.close();
                    } catch (Exception connectionFailure) {
                        manager.close();
                        if (unauthorizedIp == null) unauthorizedIp = host;
                    }
                }
                if (unauthorizedIp != null) {
                    final String found = unauthorizedIp;
                    runOnUiThread(() -> {
                        device.setText("TCL TV may be available");
                        status.setText("ADB is responding at " + found + ", but this phone is not authorized yet. Approve the debugging prompt on the TV, then tap Find TV again.");
                        scanButton.setEnabled(true);
                    });
                } else {
                    showScanFailure("ADB devices were found, but none identified itself as the TCL TV.");
                }
            } catch (Exception e) {
                showScanFailure("Scan failed: " + safeMessage(e));
            }
        });
    }

    /**
     * ADB can accept the transport and then close the first shell stream while
     * the TV is still settling after authorization. Retry the identity query
     * once on a fresh transport instead of failing the whole discovery scan.
     */
    private String shellWithReconnect(Kadb manager, String host, String command) throws Exception {
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalStateException("TV address is missing. Find your TV again.");
        }
        if (manager == null || !manager.connectionCheck()) {
            adbConnected = false;
            closeRemoteControlSession();
            discardAdbSession();
            throw new IOException("The TV connection is no longer active. Reconnect before sending another command.");
        }
        String result = shell(manager, command);
        adbConnected = true;
        return result;
    }

    private List<String> findOpenAdbHosts() throws Exception {
        List<String> hosts = new ArrayList<>();
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface network = interfaces.nextElement();
            if (!network.isUp() || network.isLoopback() || network.isVirtual()) continue;
            for (InterfaceAddress item : network.getInterfaceAddresses()) {
                InetAddress address = item.getAddress();
                if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) continue;
                short prefix = item.getNetworkPrefixLength();
                byte[] local = address.getAddress();
                int ip = ((local[0] & 255) << 24) | ((local[1] & 255) << 16)
                        | ((local[2] & 255) << 8) | (local[3] & 255);
                int mask = prefix <= 0 ? 0 : (int) (0xffffffffL << (32 - prefix));
                int networkBase = ip & mask;
                int first = networkBase + 1;
                int last = (networkBase | ~mask) - 1;
                if (last - first > 253) {
                    int block = ip & 0xffffff00;
                    first = block + 1;
                    last = block + 254;
                }
                final int start = first;
                final int end = last;
                CountDownLatch latch = new CountDownLatch(Math.max(0, end - start + 1));
                List<String> found = Collections.synchronizedList(new ArrayList<>());
                for (int candidate = start; candidate <= end; candidate++) {
                    final int target = candidate;
                    probes.execute(() -> {
                        try {
                            byte[] bytes = ByteBuffer.allocate(4).putInt(target).array();
                            String host = InetAddress.getByAddress(bytes).getHostAddress();
                            try (Socket socket = new Socket()) {
                                socket.connect(new java.net.InetSocketAddress(host, 5555), 280);
                                found.add(host);
                            }
                        } catch (Exception ignored) {
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                latch.await(7, TimeUnit.SECONDS);
                hosts.addAll(found);
            }
        }
        return hosts;
    }

    private void downloadAndInstall() {
        if (tvIp == null) return;
        installButton.setEnabled(false);
        scanButton.setEnabled(false);
        status.setText("Getting the latest launcher build from GitHub…");
        worker.execute(() -> {
            try {
                File apk = downloadLatestApk();
                Kadb manager = ensureConnected();
                runOnUiThread(() -> status.setText("Sending APK to " + tvIp + "…"));
                pushApk(manager, apk, "/data/local/tmp/appletv-android.apk");
                runOnUiThread(() -> status.setText("Installing launcher on the TV…"));
                String result = shellWithReconnect(manager, tvIp, "pm install -r /data/local/tmp/appletv-android.apk");
                if (!result.trim().equals("Success")) {
                    throw new IllegalStateException(result.isEmpty()
                            ? "Android did not confirm the APK installation."
                            : "Android rejected the APK: " + result.trim());
                }

                // pm install can report success for a package that is not the launcher we expect.
                // Verify the installed package and its HOME activity before telling the user it worked.
                String installedPath = shellWithReconnect(manager, tvIp, "pm path com.gathin.tvhome").trim();
                if (!installedPath.startsWith("package:") || installedPath.contains(" not found")) {
                    throw new IllegalStateException("Android accepted the install command but com.gathin.tvhome is not installed. TV response: "
                            + (installedPath.isEmpty() ? "(empty)" : installedPath));
                }
                String homeActivities = shellWithReconnect(manager, tvIp,
                        "cmd package query-activities --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME");
                String homeComponent = findPackageComponent(homeActivities, "com.gathin.tvhome");
                if (homeComponent == null) {
                    String resolved = shellWithReconnect(manager, tvIp,
                            "cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME com.gathin.tvhome");
                    homeComponent = findPackageComponent(resolved, "com.gathin.tvhome");
                }
                if (homeComponent == null) {
                    throw new IllegalStateException("The package is installed at " + installedPath
                            + " but Android cannot resolve a Home activity for it. Install is not marked complete.");
                }

                closeRemoteControlSession();
                try { manager.close(); } catch (Exception ignored) { }
                adbConnected = false;
                runOnUiThread(() -> {
                    device.setText("Launcher verified");
                    status.setText("Installed and verified. Android can see the Apple TV launcher Home activity.");
                    installButton.setEnabled(false);
                    scanButton.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Install failed: " + safeMessage(e));
                    installButton.setEnabled(tvIp != null);
                    scanButton.setEnabled(true);
                });
            }
        });
    }


    private String findPackageComponent(String output, String packageName) {
        if (output == null) return null;
        for (String line : output.split("\\r?\\n")) {
            String candidate = line.trim();
            int marker = candidate.indexOf(packageName + "/");
            if (marker < 0) continue;
            candidate = candidate.substring(marker).split("\\s+", 2)[0];
            if (candidate.matches(java.util.regex.Pattern.quote(packageName) + "/[A-Za-z0-9_.$]+")) {
                return candidate;
            }
        }
        return null;
    }

    private void confirmHomeSwitch(String packageName, String label) {
        new AlertDialog.Builder(this)
                .setTitle("Switch to " + label + "?")
                .setMessage("This changes the TV's default Home app. It does not uninstall or disable either launcher. You can switch back from this screen.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Switch", (dialog, which) -> switchHome(packageName, label))
                .show();
    }

    private void switchHome(String packageName, String label) {
        setManagementBusy(true);
        status.setText("Checking " + label + " on the TV…");
        worker.execute(() -> {
            try {
                Kadb manager = ensureConnected();
                String result = shellWithReconnect(manager, tvIp,
                        "cmd package query-activities --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME");
                String component = findPackageComponent(result, packageName);
                if (component == null) {
                    String resolved = shellWithReconnect(manager, tvIp,
                            "cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME " + packageName);
                    component = findPackageComponent(resolved, packageName);
                }
                if (component == null) {
                    String installed = shellWithReconnect(manager, tvIp, "pm path " + packageName).trim();
                    if (!installed.startsWith("package:")) {
                        throw new IllegalStateException(label + " is not installed. Package check: "
                                + (installed.isEmpty() ? "(empty)" : installed));
                    }
                    throw new IllegalStateException(label + " is installed, but Android cannot resolve its Home activity. "
                            + "Package check: " + installed + ". Activity query: " + result.trim());
                }
                String changed = shellWithReconnect(manager, tvIp, "cmd package set-home-activity --user 0 " + component);
                if (changed.toLowerCase().contains("error") || changed.toLowerCase().contains("unknown command")) {
                    throw new IllegalStateException(changed.trim());
                }
                String launch = shellWithReconnect(manager, tvIp, "am start -a android.intent.action.MAIN -c android.intent.category.HOME");
                runOnUiThread(() -> {
                    status.setText("Home app switched to " + label + ". " + launch.trim());
                    setManagementBusy(false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Could not switch Home app: " + safeMessage(e));
                    setManagementBusy(false);
                });
            }
        });
    }

    private Kadb ensureConnected() throws Exception {
        if (tvIp == null) throw new IllegalStateException("Find the TV first.");
        Kadb current = adbSession;
        if (current != null && current.connectionCheck()) return current;
        discardAdbSession();
        Kadb fresh = createAdbSession(tvIp);
        try {
            String answer = fresh.shell("echo ok").getAllOutput().trim();
            if (!"ok".equals(answer)) throw new IOException("The TV did not complete the ADB handshake.");
            adbSession = fresh;
            adbConnected = true;
            return fresh;
        } catch (Exception e) {
            fresh.close();
            adbConnected = false;
            throw e;
        }
    }

    private Kadb createAdbSession(String host) {
        return Kadb.Companion.create(host, 5555, 3000, 0,
                new KadbOptions(DelayedAckMode.AOSP_DEFAULT));
    }

    private void initAdbIdentity() throws Exception {
        File keyFile = new File(getFilesDir(), "adb/adbkey");
        KadbCert.INSTANCE.configure(
                new FilePrivateKeyStore(keyFile),
                new KadbCertPolicy(),
                Collections.emptyList());
        KadbCert.INSTANCE.ensureReady();
    }

    private void discardAdbSession() {
        Kadb old = adbSession;
        adbSession = null;
        adbConnected = false;
        if (old != null) {
            try { old.close(); } catch (Exception ignored) { }
        }
    }

    private void showAppManager() {
        if (tvIp == null) return;
        setManagementBusy(true);
        status.setText("Reading installed apps…");
        worker.execute(() -> {
            try {
                Kadb manager = ensureConnected();
                String all = shellWithReconnect(manager, tvIp, "pm list packages -s --user 0");
                String disabled = shellWithReconnect(manager, tvIp, "pm list packages -d --user 0");
                Set<String> disabledSet = parsePackages(disabled);
                Set<String> packages = parsePackages(all);
                List<String> entries = new ArrayList<>();
                List<String> ordered = new ArrayList<>(packages);
                for (String pkg : ordered) {
                    String state = disabledSet.contains(pkg) ? "  • disabled" : "";
                    String protection = isProtectedPackage(pkg) ? "  • protected" : "";
                    entries.add(pkg + state + protection);
                }
                runOnUiThread(() -> {
                    setManagementBusy(false);
                    if (entries.isEmpty()) {
                        status.setText("The TV did not return an installed-app list.");
                        return;
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("Installed apps")
                            .setItems(entries.toArray(new String[0]), (dialog, which) -> {
                                String pkg = ordered.get(which);
                                if (isProtectedPackage(pkg)) {
                                    status.setText(pkg + " is protected because it may be needed for TV operation.");
                                } else if (disabledSet.contains(pkg)) {
                                    status.setText("This app is already disabled. Use Restore all for changes made by this installer.");
                                } else {
                                    confirmDisablePackage(pkg);
                                }
                            })
                            .setPositiveButton("Close", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Could not read apps: " + safeMessage(e));
                    setManagementBusy(false);
                });
            }
        });
    }

    private Set<String> parsePackages(String output) {
        Set<String> result = new TreeSet<>();
        for (String line : output.split("\\r?\\n")) {
            String value = line.trim();
            if (value.startsWith("package:")) result.add(value.substring("package:".length()).trim());
        }
        return result;
    }

    private boolean isProtectedPackage(String pkg) {
        String p = pkg.toLowerCase();
        return p.equals("com.google.android.tungsten.setupwraith")
                || p.equals("com.android.systemui")
                || p.equals("com.android.settings")
                || p.equals("com.android.packageinstaller")
                || p.equals("com.google.android.packageinstaller")
                || p.equals("com.google.android.apps.tv.launcherx")
                || p.equals("com.gathin.tvhome")
                || p.startsWith("com.tcl.")
                || p.startsWith("com.cvte.")
                || p.startsWith("com.amlogic.")
                || p.startsWith("com.droidlogic.")
                || p.equals("com.google.android.gms")
                || p.equals("com.google.android.gsf")
                || p.equals("com.android.providers.settings")
                || p.equals("com.android.providers.media")
                || p.equals("com.android.providers.downloads")
                || p.equals("com.android.networkstack")
                || p.equals("com.android.wifi")
                || p.equals("com.android.wifi.resources")
                || p.startsWith("com.android.tv.")
                || p.startsWith("com.google.android.tv.framework")
                || p.contains("hdmi")
                || p.contains("tuner")
                || p.contains("inputmethod")
                || p.contains("remotecontrol")
                || p.contains("tvinput")
                || p.contains("setupwraith")
                || p.contains("networkstack")
                || p.contains("wifi")
                || p.contains("bluetooth")
                || p.contains("assistant")
                || p.contains("voiceinteraction")
                || p.contains("microphone")
                || p.contains("hotword")
                || p.contains("chromecast")
                || p.contains("cast")
                || p.contains("remote")
                || p.contains("firmware")
                || p.contains("ota")
                || p.contains("update")
                || p.contains("netflix")
                || p.contains("youtube")
                || p.contains("disney")
                || p.contains("primevideo")
                || p.contains("amazonvideo")
                || p.contains("hbo")
                || p.contains("appletv")
                || p.contains("max");
    }

    private void confirmDisablePackage(String pkg) {
        new AlertDialog.Builder(this)
                .setTitle("Disable this app?")
                .setMessage(pkg + "\n\nThis only disables the app for the TV's owner profile. It does not uninstall it. Some manufacturer apps may provide features you use. You can restore changes from this screen.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Disable", (dialog, which) -> disablePackage(pkg))
                .show();
    }

    private void disablePackage(String pkg) {
        if (isProtectedPackage(pkg)) {
            status.setText("That package is protected.");
            return;
        }
        setManagementBusy(true);
        worker.execute(() -> {
            try {
                Kadb manager = ensureConnected();
                String result = shellWithReconnect(manager, tvIp, "pm disable-user --user 0 " + pkg);
                if (result.toLowerCase().contains("error") || result.toLowerCase().contains("unknown package")) {
                    throw new IllegalStateException(result.trim());
                }
                getSharedPreferences("tv_changes", MODE_PRIVATE).edit()
                        .putStringSet("disabled_by_installer", updatedChangeSet(pkg, true)).apply();
                runOnUiThread(() -> {
                    status.setText("Disabled " + pkg + ". It is recorded for restoration.");
                    updateRestoreButton();
                    setManagementBusy(false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Could not disable app: " + safeMessage(e));
                    setManagementBusy(false);
                });
            }
        });
    }

    private Set<String> updatedChangeSet(String pkg, boolean add) {
        Set<String> values = new TreeSet<>(getSharedPreferences("tv_changes", MODE_PRIVATE)
                .getStringSet("disabled_by_installer", Collections.emptySet()));
        if (add) values.add(pkg); else values.remove(pkg);
        return values;
    }

    private void restoreAllDebloatChanges() {
        Set<String> changes = new TreeSet<>(getSharedPreferences("tv_changes", MODE_PRIVATE)
                .getStringSet("disabled_by_installer", Collections.emptySet()));
        if (changes.isEmpty()) {
            status.setText("There are no debloat changes to restore.");
            updateRestoreButton();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Restore disabled apps?")
                .setMessage("Re-enable " + changes.size() + " app(s) disabled by this installer. Other app settings are left alone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restore", (dialog, which) -> restorePackages(changes))
                .show();
    }

    private void restorePackages(Set<String> changes) {
        setManagementBusy(true);
        worker.execute(() -> {
            Set<String> remaining = new TreeSet<>(changes);
            try {
                Kadb manager = ensureConnected();
                for (String pkg : changes) {
                    String result = shellWithReconnect(manager, tvIp, "pm enable --user 0 " + pkg);
                    String lower = result.toLowerCase();
                    if (lower.contains("enabled") && !lower.contains("error")) remaining.remove(pkg);
                }
                getSharedPreferences("tv_changes", MODE_PRIVATE).edit()
                        .putStringSet("disabled_by_installer", remaining).apply();
                runOnUiThread(() -> {
                    status.setText(remaining.isEmpty()
                            ? "All recorded app changes have been restored."
                            : "Some apps could not be restored. " + remaining.size() + " remain in the restore list.");
                    updateRestoreButton();
                    setManagementBusy(false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Restore failed: " + safeMessage(e));
                    setManagementBusy(false);
                });
            }
        });
    }

    private void updateRestoreButton() {
        if (restoreButton == null) return;
        Set<String> changes = getSharedPreferences("tv_changes", MODE_PRIVATE)
                .getStringSet("disabled_by_installer", Collections.emptySet());
        restoreButton.setEnabled(tvIp != null && !changes.isEmpty());
        restoreButton.setText(changes.isEmpty() ? "No debloat changes to restore"
                : "Restore all debloat changes (" + changes.size() + ")");
    }

    private void setManagementBusy(boolean busy) {
        if (appsButton != null) appsButton.setEnabled(!busy && tvIp != null);
        if (appleHomeButton != null) appleHomeButton.setEnabled(!busy && tvIp != null);
        if (googleHomeButton != null) googleHomeButton.setEnabled(!busy && tvIp != null);
        setRemoteEnabled(!busy && tvIp != null);
        if (restoreButton != null) restoreButton.setEnabled(!busy && tvIp != null
                && !getSharedPreferences("tv_changes", MODE_PRIVATE)
                .getStringSet("disabled_by_installer", Collections.emptySet()).isEmpty());
    }

    private File downloadLatestApk() throws Exception {
        // Prefer the stable release, then fall back to the preview release published by CI.
        String[] releaseTags = {"latest", "latest-preview"};
        String[] assetNames = {"app-release.apk", "tv-home-preview.apk"};
        String downloadUrl = null;
        String lastProblem = "No stable or preview launcher release is published.";

        for (int releaseIndex = 0; releaseIndex < releaseTags.length && downloadUrl == null; releaseIndex++) {
            String tag = releaseTags[releaseIndex];
            URL api = new URL("https://api.github.com/repos/mrcaddlr/appletv-android/releases/tags/" + tag);
            HttpURLConnection connection = (HttpURLConnection) api.openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "AppleTV-Android-Phone-Installer");
            try {
                int code = connection.getResponseCode();
                if (code == 404) {
                    lastProblem = "Release '" + tag + "' was not found.";
                    continue;
                }
                if (code != 200) {
                    lastProblem = "GitHub returned HTTP " + code + " while checking release '" + tag + "'.";
                    continue;
                }
                ByteArrayOutputStream jsonBytes = new ByteArrayOutputStream();
                try (InputStream input = connection.getInputStream()) {
                    copy(input, jsonBytes);
                }
                JSONObject release = new JSONObject(jsonBytes.toString(StandardCharsets.UTF_8.name()));
                JSONArray assets = release.optJSONArray("assets");
                if (assets == null) {
                    lastProblem = "Release '" + tag + "' has no asset list.";
                    continue;
                }
                String expectedAsset = assetNames[releaseIndex];
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if (expectedAsset.equals(asset.optString("name"))) {
                        downloadUrl = asset.optString("browser_download_url");
                        if (downloadUrl != null && !downloadUrl.isEmpty()) break;
                    }
                }
                if (downloadUrl == null || downloadUrl.isEmpty()) {
                    downloadUrl = null;
                    lastProblem = "Release '" + tag + "' does not contain " + expectedAsset + ".";
                }
            } finally {
                connection.disconnect();
            }
        }

        if (downloadUrl == null) {
            throw new IllegalStateException("No downloadable launcher APK was found. " + lastProblem);
        }

        HttpURLConnection apkConnection = (HttpURLConnection) new URL(downloadUrl).openConnection();
        apkConnection.setConnectTimeout(15000);
        apkConnection.setReadTimeout(45000);
        apkConnection.setRequestProperty("User-Agent", "AppleTV-Android-Phone-Installer");
        try {
            int code = apkConnection.getResponseCode();
            if (code != 200) throw new IllegalStateException("GitHub returned HTTP " + code + " while downloading the launcher APK.");
            File output = new File(getCacheDir(), "app-release.apk");
            try (InputStream input = apkConnection.getInputStream(); FileOutputStream file = new FileOutputStream(output)) {
                copy(input, file);
            }
            if (output.length() < 10000) throw new IllegalStateException("The downloaded APK looks incomplete.");
            return output;
        } finally {
            apkConnection.disconnect();
        }
    }

    private static void pushApk(Kadb manager, File apk, String remotePath) throws Exception {
        if (manager == null || !manager.connectionCheck()) throw new IOException("ADB connection is closed.");
        manager.push(apk, remotePath, 0644, System.currentTimeMillis());
    }

    private static String shell(Kadb manager, String command) throws Exception {
        if (manager == null || !manager.connectionCheck()) throw new IOException("ADB connection is closed.");
        return manager.shell(command).getAllOutput();
    }

    private static void writeSyncRequest(OutputStream output, String id, String path) throws Exception {
        byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        ByteBuffer request = ByteBuffer.allocate(8 + bytes.length).order(ByteOrder.LITTLE_ENDIAN);
        request.put(id.getBytes(StandardCharsets.US_ASCII));
        request.putInt(bytes.length);
        request.put(bytes);
        output.write(request.array());
    }

    private static void writeSyncData(OutputStream output, byte[] data, int length) throws Exception {
        ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        header.put("DATA".getBytes(StandardCharsets.US_ASCII));
        header.putInt(length);
        output.write(header.array());
        output.write(data, 0, length);
    }

    private static void writeSyncIdAndInt(OutputStream output, String id, int value) throws Exception {
        ByteBuffer packet = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        packet.put(id.getBytes(StandardCharsets.US_ASCII));
        packet.putInt(value);
        output.write(packet.array());
        output.flush();
    }

    private static int readIntLE(InputStream input) throws Exception {
        byte[] bytes = new byte[4];
        readFully(input, bytes);
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static void readFully(InputStream input, byte[] bytes) throws Exception {
        int offset = 0;
        while (offset < bytes.length) {
            int count = input.read(bytes, offset, bytes.length - offset);
            if (count < 0) throw new java.io.EOFException("Unexpected end of ADB response.");
            offset += count;
        }
    }

    private static void copy(InputStream input, OutputStream output) throws Exception {
        byte[] buffer = new byte[32 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }

    private void showScanFailure(String message) {
        runOnUiThread(() -> {
            updateRemoteConnectionUi(false, "Not connected");
            device.setText("TV not found");
            status.setText(message);
            scanButton.setEnabled(true);
        });
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty() ? e.getClass().getSimpleName() : message;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        closeRemoteControlSession();
        discardAdbSession();
        worker.shutdownNow();
        probes.shutdownNow();
        super.onDestroy();
    }
}