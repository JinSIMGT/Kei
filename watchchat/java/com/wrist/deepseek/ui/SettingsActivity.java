package com.wrist.deepseek.ui;

import android.app.Activity;
import android.app.Dialog;
import android.Manifest;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.wrist.deepseek.App;
import com.wrist.deepseek.core.AdbShellClient;
import com.wrist.deepseek.core.ChatStore;
import com.wrist.deepseek.core.DeepSeekClient;
import com.wrist.deepseek.core.DeepSeekClient.ModelOption;
import com.wrist.deepseek.core.Prompts;
import com.wrist.deepseek.core.Settings;
import com.wrist.deepseek.core.Subject;
import com.wrist.deepseek.core.SetupServer;
import com.wrist.deepseek.util.MathDiagnostics;
import com.wrist.deepseek.util.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SettingsActivity extends ScaledActivity {
    private static final int REQ_LOCATION = 74;

    private Settings settings;
    private ChatStore store;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView pageTitle;
    private TextView backButton;
    private TextView aboutButton;
    private final List<String> pageStack = new ArrayList<>();
    private TextView dsKeyValue;
    private TextView dsBaseValue;
    private TextView modelValue;
    private TextView providerProfileValue;
    private TextView providerValue;
    private TextView asrProfileValue;
    private TextView asrKeyValue;
    private TextView asrServiceValue;
    private TextView asrModelValue;
    private TextView promptValue;
    private TextView subjectValue;
    private TextView latexValue;
    private TextView scaleValue;
    private TextView locationPermissionValue;
    private SetupServer server;
    private Dialog phoneDialog;
    private boolean phoneOpened;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        App app = App.get(this);
        settings = app.settings;
        store = app.store;
        setupWindow();
        buildUi();
        refreshValues();
        String focus = getIntent().getStringExtra("focus");
        if ("deepseek".equals(focus)) {
            openPage("ai");
            scroll.postDelayed(() -> editKey(true), 260);
        } else if ("asr".equals(focus)) {
            openPage("voice");
            scroll.postDelayed(() -> editKey(false), 260);
        } else if ("phone".equals(focus)) {
            scroll.postDelayed(this::openPhoneSetup, 260);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (scaleValue != null) scaleValue.setText(Math.round(settings.getUiScale() * 100) + "%");
        if (locationPermissionValue != null) {
            locationPermissionValue.setText(locationPermissionLabel());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION) {
            if (locationPermissionValue != null) {
                locationPermissionValue.setText(locationPermissionLabel());
            }
            Ui.toast(this, hasLocationPermission() ? "位置权限已允许" : "未授予位置权限");
        }
    }

    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.SURFACE);
        bar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 30)));
        backButton = Ui.text(this, "返回", 11, Ui.TEXT);
        backButton.setGravity(Gravity.CENTER);
        backButton.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        backButton.setClickable(true);
        backButton.setOnClickListener(v -> goBack());
        bar.addView(backButton, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 26)));
        pageTitle = Ui.mediumText(this, "设置", 13, Ui.TEXT);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.leftMargin = Ui.dp(this, 6);
        bar.addView(pageTitle, tlp);
        aboutButton = Ui.text(this, "关于", 11, Ui.TEXT);
        aboutButton.setGravity(Gravity.CENTER);
        aboutButton.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        aboutButton.setClickable(true);
        aboutButton.setOnClickListener(v -> about());
        bar.addView(aboutButton, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 26)));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 12));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        root.requestApplyInsets();
        pageStack.clear();
        pageStack.add("home");
        renderPage();
    }

    @Override
    public void onBackPressed() {
        if (pageStack.size() > 1) {
            goBack();
        } else {
            super.onBackPressed();
        }
    }

    private void goBack() {
        if (pageStack.size() > 1) {
            pageStack.remove(pageStack.size() - 1);
            renderPage();
        } else {
            finish();
        }
    }

    private void openPage(String page) {
        pageStack.add(page);
        renderPage();
    }

    private void renderPage() {
        String page = pageStack.get(pageStack.size() - 1);
        content.removeAllViews();
        clearPageValues();
        pageTitle.setText(getPageTitle(page));
        backButton.setText(pageStack.size() > 1 ? "返回" : "关闭");
        aboutButton.setVisibility("home".equals(page) ? View.VISIBLE : View.GONE);
        if ("home".equals(page)) {
            buildHomePage();
        } else if ("ai".equals(page)) {
            buildAiPage();
        } else if ("voice".equals(page)) {
            buildVoicePage();
        } else if ("device".equals(page)) {
            buildDevicePage();
        } else if ("appearance".equals(page)) {
            buildAppearancePage();
        } else if ("data".equals(page)) {
            buildDataPage();
        } else if ("diagnostics".equals(page)) {
            buildDiagnosticsPage();
        }
        refreshValues();
        scroll.scrollTo(0, 0);
    }

    private void clearPageValues() {
        dsKeyValue = null;
        dsBaseValue = null;
        modelValue = null;
        providerProfileValue = null;
        providerValue = null;
        asrProfileValue = null;
        promptValue = null;
        asrKeyValue = null;
        asrServiceValue = null;
        asrModelValue = null;
        subjectValue = null;
        latexValue = null;
        scaleValue = null;
        locationPermissionValue = null;
    }

    private String getPageTitle(String page) {
        if ("ai".equals(page)) return "AI 服务";
        if ("voice".equals(page)) return "语音与回答";
        if ("device".equals(page)) return "设备与权限";
        if ("appearance".equals(page)) return "外观与交互";
        if ("data".equals(page)) return "数据管理";
        if ("diagnostics".equals(page)) return "帮助与诊断";
        return "设置";
    }

    private void buildHomePage() {
        content.addView(sectionTitle("设置分类"));
        LinearLayout categories = sectionCard();
        content.addView(categories);
        addRow(categories, IconView.SPARK, "AI 服务",
                settings.getActiveProviderProfileName() + " · " + settings.getProviderName(),
                v -> openPage("ai"), false);
        addRow(categories, IconView.MIC, "语音与回答",
                asrLabel() + " · " + Subject.label(settings.getSubjectMode()),
                v -> openPage("voice"), false);
        addRow(categories, IconView.GLOBE, "设备与权限",
                settings.isDeviceContextEnabled() ? "时间与位置已启用" : "时间与位置已关闭",
                v -> openPage("device"), false);
        addRow(categories, IconView.MENU, "外观与交互", "显示、缩放与手机配置",
                v -> openPage("appearance"), false);
        addRow(categories, IconView.TRASH, "数据管理", "聊天记录清理",
                v -> openPage("data"), false);
        addRow(categories, IconView.CHECK, "帮助与诊断", "教程与 LaTeX 显示诊断",
                v -> openPage("diagnostics"), true);

        TextView savedNote = Ui.text(this, "设置更改会自动保存", 10, Ui.DIM);
        savedNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams savedLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 32));
        savedLp.topMargin = Ui.dp(this, 4);
        content.addView(savedNote, savedLp);
    }

    private void buildAiPage() {
        content.addView(sectionTitle("AI 通道"));
        LinearLayout dsCard = sectionCard();
        content.addView(dsCard);
        providerProfileValue = addRow(dsCard, IconView.SPARK, "配置档案",
                settings.getActiveProviderProfileName(), v -> chooseProviderProfile(v), false);
        providerValue = addRow(dsCard, IconView.SPARK, "供应商", settings.getProviderName(),
                v -> chooseProvider(v), false);
        dsKeyValue = addRow(dsCard, IconView.EDIT, "API Key", "未设置", v -> editApiKey(), false);
        dsBaseValue = addRow(dsCard, IconView.GLOBE, "接口地址", "", v -> editBase(), false);
        modelValue = addRow(dsCard, IconView.SPARK, "对话模型", "", v -> chooseModel(v), false);
        addSwitchRow(dsCard, IconView.GLOBE, "智能联网搜索", settings.isSearchEnabled(), value -> {
            if (value && !Settings.PROVIDER_DEEPSEEK.equals(settings.getProvider())) {
                Ui.toast(this, "联网搜索目前仅支持 DeepSeek");
                return;
            }
            settings.setSearchEnabled(value);
        }, false);
        addRow(dsCard, IconView.MORE, "智能搜索说明", "会额外调用一次聊天模型", v ->
                Widgets.showInfo(this, "智能联网搜索",
                        "每条消息会先调用当前聊天模型判断是否需要实时资料，并在需要时优化搜索词。"
                                + "这会增加一次模型请求的耗时和费用；只有判断需要时才调用 DeepSeek Search API。",
                        "知道了"), false);
        addRow(dsCard, IconView.CHECK, "测试连接", "确认 Key 是否可用", v -> testConnection(), true);
    }

    private void buildVoicePage() {
        content.addView(sectionTitle("语音输入"));
        LinearLayout voiceCard = sectionCard();
        content.addView(voiceCard);
        asrProfileValue = addRow(voiceCard, IconView.SPARK, "语音档案", "",
                v -> chooseAsrProfile(v), false);
        asrKeyValue = addRow(voiceCard, IconView.EDIT, "语音识别 Key", "未设置",
                v -> editKey(settings.isDeepSeekAsr()), false);
        asrServiceValue = addRow(voiceCard, IconView.SPEAKER, "识别服务", "", v -> chooseAsrPreset(v), false);
        asrModelValue = addRow(voiceCard, IconView.SPEAKER, "识别模型", "", v -> {
            if (settings.isDeepSeekAsr()) {
                Ui.toast(this, "官方 ASR 会自动识别语种，无需选择模型");
            } else {
                chooseAsrModel(v);
            }
        }, false);
        addSwitchRow(voiceCard, IconView.MIC, "悄悄话增强", settings.isWhisperMode(), value -> {
            settings.setWhisperMode(value);
        }, false);
        addSwitchRow(voiceCard, IconView.MIC, "按住说话快速语音", settings.isHoldFastVoice(), value -> {
            settings.setHoldFastVoice(value);
        }, false);
        subjectValue = addRow(voiceCard, IconView.SPARK, "学科模式",
                Subject.label(settings.getSubjectMode()), v -> chooseSubject(v), false);
        addSwitchRow(voiceCard, IconView.SPARK, "结合上下文纠错", settings.isAutoCorrect(), value -> {
            settings.setAutoCorrect(value);
        }, false);
        addSwitchRow(voiceCard, IconView.SPEAKER, "自动朗读回复", settings.isTtsEnabled(), value -> {
            settings.setTtsEnabled(value);
        }, true);
        content.addView(sectionTitle("回答风格"));
        LinearLayout answerCard = sectionCard();
        content.addView(answerCard);
        addSwitchRow(answerCard, IconView.SPARK, "回答更简洁", settings.isCompactPrompt(), value -> {
            settings.setCompactPrompt(value);
        }, false);
        promptValue = addRow(answerCard, IconView.EDIT, "自定义提示词", "",
                v -> editCustomPrompt(), true);
    }

    private void buildDevicePage() {
        content.addView(sectionTitle("时间与位置"));
        LinearLayout contextCard = sectionCard();
        content.addView(contextCard);
        addSwitchRow(contextCard, IconView.GLOBE, "按需提供时间与位置",
                settings.isDeviceContextEnabled(), value -> {
                    settings.setDeviceContextEnabled(value);
                    Ui.toast(this, value ? "已启用按需设备上下文" : "已关闭设备上下文");
                }, false);
        locationPermissionValue = addRow(contextCard, IconView.MORE, "位置权限",
                locationPermissionLabel(), v -> requestLocationPermission(), false);
        addRow(contextCard, IconView.MORE, "读取与隐私", "按需读取缓存位置", v ->
                Widgets.showInfo(this, "时间与位置上下文",
                        "模型只在问题涉及现实时间或当前位置时调用工具。时间和时区不需要权限；"
                                + "位置仅读取系统已有的最近位置，不会持续跟踪或主动启动 GPS。"
                                + "读取到的上下文会发送给当前配置的模型服务。",
                        "知道了"), true);

        content.addView(sectionTitle("本机 ADB"));
        LinearLayout adbCard = sectionCard();
        content.addView(adbCard);
        addSwitchRow(adbCard, IconView.CHECK, "允许 Agent 执行 ADB", settings.isAdbAgentEnabled(), value -> {
            settings.setAdbAgentEnabled(value);
            Ui.toast(this, value ? "Agent ADB 已开启" : "Agent ADB 已关闭");
        }, false);
        addRow(adbCard, IconView.MORE, "无线调试说明", "仅 Shell 权限", v ->
                Widgets.showInfo(this, "本机无线 ADB",
                        "先在开发者选项开启“通过 Wi-Fi 调试”。首次连接时请在系统弹窗授权。"
                                + "Agent 命令会自动执行，权限等同于 adb shell，不是 Root；"
                                + "关闭上方开关可禁止 Agent 调用。",
                        "知道了"), false);
        addRow(adbCard, IconView.CHECK, "测试本机 ADB", "127.0.0.1:5555",
                v -> testLocalAdb(), true);
    }

    private void buildAppearancePage() {
        content.addView(sectionTitle("显示与配置"));
        LinearLayout appearance = sectionCard();
        content.addView(appearance);
        addRow(appearance, IconView.PHONE, "用手机配置", "推荐 · 不用在手表上打字",
                v -> openPhoneSetup(), false);
        scaleValue = addRow(appearance, IconView.MORE, "界面缩放",
                Math.round(settings.getUiScale() * 100) + "%", v -> openScaleSettings(), false);
        addSwitchRow(appearance, IconView.EDIT, "全屏输入",
                settings.isFullscreenInputEnabled(), value -> {
                    settings.setFullscreenInputEnabled(value);
                    Ui.toast(this, value ? "已开启全屏输入" : "已关闭全屏输入");
                }, true);
    }

    private void buildDataPage() {
        content.addView(sectionTitle("聊天记录"));
        LinearLayout dataCard = sectionCard();
        content.addView(dataCard);
        addRow(dataCard, IconView.TRASH, "清空全部对话", "删除所有聊天记录",
                v -> clearAll(), true);
    }

    private void buildDiagnosticsPage() {
        content.addView(sectionTitle("诊断"));
        LinearLayout diagnosticCard = sectionCard();
        content.addView(diagnosticCard);
        latexValue = addRow(diagnosticCard, IconView.SPARK, "LaTeX 诊断", "无",
                v -> showLatexDiagnostics(v), true);
        content.addView(sectionTitle("帮助"));
        LinearLayout helpCard = sectionCard();
        content.addView(helpCard);
        addRow(helpCard, IconView.CHECK, "使用教程", "4 步上手",
                v -> openTutorial(), true);
    }

    private TextView sectionTitle(String title) {
        TextView t = Ui.mediumText(this, title, 11, Ui.MUTED);
        t.setPadding(Ui.dp(this, 3), Ui.dp(this, 9), 0, Ui.dp(this, 4));
        return t;
    }

    private LinearLayout sectionCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        card.setPadding(0, Ui.dp(this, 1), 0, Ui.dp(this, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView addRow(LinearLayout card, int icon, String title, String value,
                            View.OnClickListener click, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 9), 0);
        row.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        row.setClickable(true);
        row.setOnClickListener(click);

        IconView ic = new IconView(this, icon, Ui.MUTED, 19);
        ic.setClickable(false);
        row.addView(ic);
        TextView t = Ui.text(this, title, 12, Ui.TEXT);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.leftMargin = Ui.dp(this, 10);
        row.addView(t, tlp);
        TextView v = Ui.text(this, value, 10, Ui.DIM);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.END);
        v.setMaxWidth(Ui.dp(this, 128));
        row.addView(v);
        if (!last) {
            IconView chevron = new IconView(this, IconView.CHEVRON_RIGHT, Ui.DIM, 14);
            chevron.setClickable(false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14));
            clp.leftMargin = Ui.dp(this, 2);
            row.addView(chevron, clp);
        }
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
        if (!last) addDivider(card);
        return v;
    }

    private void addSwitchRow(LinearLayout card, int icon, String title, boolean checked,
                              SwitchListener listener, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 10), 0);
        row.setClickable(true);
        row.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        IconView ic = new IconView(this, icon, Ui.MUTED, 19);
        ic.setClickable(false);
        row.addView(ic);
        TextView t = Ui.text(this, title, 12, Ui.TEXT);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.leftMargin = Ui.dp(this, 10);
        row.addView(t, tlp);

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setClickable(false);
        sw.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Color.WHITE, 0xFFD8D8DE}));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Ui.TEXT, Ui.BORDER}));
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32)));
        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next);
            listener.onChanged(next);
        });
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
        if (!last) addDivider(card);
    }

    private interface SwitchListener {
        void onChanged(boolean value);
    }

    private void addDivider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor(Ui.BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Ui.dp(this, 40);
        card.addView(d, lp);
    }

    private void refreshValues() {
        if (providerProfileValue != null) {
            providerProfileValue.setText(settings.getActiveProviderProfileName());
        }
        if (providerValue != null) providerValue.setText(settings.getProviderName());
        if (dsKeyValue != null) {
            dsKeyValue.setText(settings.hasApiKey() ? settings.keyHint(settings.getApiKey()) : "未设置");
            dsKeyValue.setTextColor(settings.hasApiKey() ? Ui.MUTED : Ui.ERROR);
        }
        if (dsBaseValue != null) dsBaseValue.setText(hostOf(settings.getDeepSeekBase()));
        if (modelValue != null) modelValue.setText(settings.getModelDisplayName());
        if (asrKeyValue != null) {
            if (settings.isDeepSeekAsr()) {
                asrKeyValue.setText(settings.hasDeepSeekKey()
                        ? "使用 DeepSeek Key · " + settings.keyHint(settings.getDeepSeekKey())
                        : "请先设置 DeepSeek Key");
                asrKeyValue.setTextColor(settings.hasDeepSeekKey() ? Ui.MUTED : Ui.ERROR);
            } else {
                asrKeyValue.setText(settings.hasAsrKey()
                        ? settings.keyHint(settings.getAsrKey()) : "未设置");
                asrKeyValue.setTextColor(settings.hasAsrKey() ? Ui.MUTED : Ui.ERROR);
            }
        }
        if (asrProfileValue != null) asrProfileValue.setText(settings.getActiveAsrProfileName());
        if (asrServiceValue != null) asrServiceValue.setText(asrLabel());
        if (promptValue != null) {
            String custom = settings.getCustomPrompt();
            promptValue.setText(TextUtils.isEmpty(custom) ? "内置默认" : Ui.oneLine(custom, 14));
            promptValue.setTextColor(TextUtils.isEmpty(custom) ? Ui.DIM : Ui.MUTED);
        }
        if (asrModelValue != null) asrModelValue.setText(modelLabel());
        if (subjectValue != null) subjectValue.setText(Subject.label(settings.getSubjectMode()));
        if (latexValue != null) {
            int n = MathDiagnostics.count(this);
            latexValue.setText(n == 0 ? "无" : n + " 个未支持命令");
        }
    }

    private static String hostOf(String url) {
        if (url == null) return "";
        try {
            java.net.URL u = new java.net.URL(url);
            return u.getHost();
        } catch (Throwable t) {
            return url;
        }
    }

    private String modelLabel() {
        if (settings.isDeepSeekAsr()) return "DeepSeek 官方";
        String m = settings.getAsrModel();
        if (m.contains("SenseVoice")) return "SenseVoiceSmall";
        if (m.contains("TeleSpeech")) return "TeleSpeechASR";
        if (m.contains("XingChen")) return "XingChenASR-V3.2-Ultra";
        return m;
    }

    private void showLatexDiagnostics(View anchor) {
        Map<String, Integer> map = MathDiagnostics.snapshot(this);
        if (map.isEmpty()) {
            Ui.toast(this, "暂无未支持的 LaTeX 命令");
            return;
        }
        List<Widgets.Item> items = new ArrayList<>();
        int shown = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (shown >= 12) break;
            items.add(new Widgets.Item("\\" + e.getKey() + "  ·  " + e.getValue() + " 次",
                    IconView.SPARK));
            shown++;
        }
        items.add(new Widgets.Item("清空诊断记录", IconView.TRASH, Ui.ERROR, true));
        final int shownCount = shown;
        Widgets.showMenu(this, anchor, "未支持的 LaTeX 命令", items, index -> {
            if (index >= shownCount) {
                MathDiagnostics.clear(this);
                refreshValues();
                Ui.toast(this, "已清空 LaTeX 诊断");
            } else {
                String cmd = "\\" + new ArrayList<>(map.keySet()).get(index);
                Ui.copy(this, cmd);
                Ui.toast(this, "已复制 " + cmd);
            }
        });
    }

    private void chooseSubject(View anchor) {
        String[] modes = {Subject.AUTO, Subject.OFF, Subject.MATH, Subject.CHINESE,
                Subject.GEOGRAPHY, Subject.OTHER};
        String current = settings.getSubjectMode();
        List<Widgets.Item> items = new ArrayList<>();
        for (String mode : modes) {
            String label = Subject.label(mode);
            if (mode.equals(current)) label += " · 当前";
            items.add(new Widgets.Item(label,
                    mode.equals(current) ? IconView.CHECK : IconView.SPARK));
        }
        Widgets.showMenu(this, anchor, "语音识别学科", items, index -> {
            settings.setSubjectMode(modes[index]);
            refreshValues();
            Ui.toast(this, "学科模式：" + Subject.label(modes[index]));
        });
    }

    private void chooseAsrModel(View anchor) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("SenseVoiceSmall · 高精度", IconView.CHECK));
        items.add(new Widgets.Item("TeleSpeechASR · 推荐 · 更快", IconView.SPARK));
        items.add(new Widgets.Item("XingChenASR-V3.2-Ultra", IconView.SPARK));
        items.add(new Widgets.Item("自定义模型名", IconView.EDIT));
        Widgets.showMenu(this, anchor, "语音识别模型", items, index -> {
            if (index == 0) {
                settings.setAsrModel("FunAudioLLM/SenseVoiceSmall");
                refreshValues();
                Ui.toast(this, "已切换到 SenseVoiceSmall");
            } else if (index == 1) {
                settings.setAsrModel(Settings.DEFAULT_ASR_MODEL);
                refreshValues();
                Ui.toast(this, "已切换到 TeleSpeechASR");
            } else if (index == 2) {
                settings.setAsrModel("XingChenAGI/XingChenASR-V3.2-Ultra");
                refreshValues();
                Ui.toast(this, "已切换到 XingChenASR-V3.2-Ultra");
            } else {
                Widgets.showInput(this, "自定义识别模型", "例如 FunAudioLLM/SenseVoiceSmall",
                        settings.getAsrModel(), false, value -> {
                            if (!TextUtils.isEmpty(value)) settings.setAsrModel(value.trim());
                            refreshValues();
                            Ui.toast(this, "已保存模型名");
                        });
            }
        });
    }

    private String asrLabel() {
        if (settings.isDeepSeekAsr()) return "DeepSeek 官方 ASR";
        String e = settings.getAsrEndpoint();
        if (e.contains("siliconflow")) return "硅基流动 SenseVoice";
        if (e.contains("groq")) return "Groq Whisper";
        if (e.contains("openai")) return "OpenAI Whisper";
        return "自定义接口";
    }

    private void editKey(boolean deepseek) {
        String current = deepseek ? settings.getDeepSeekKey() : settings.getAsrKey();
        String title = deepseek ? "DeepSeek API Key" : "语音识别 API Key";
        String hint = deepseek ? "sk-..." : "硅基流动 / OpenAI Key";
        Widgets.showInput(this, title, hint, "", true, value -> {
            if (deepseek) {
                // 当前档案就是 DeepSeek 时必须同步写进档案，
                // 否则 Key 只落在旧的 ds_key 字段，档案列表和聊天页都读不到。
                if (Settings.PROVIDER_DEEPSEEK.equals(settings.getProvider())) {
                    settings.setApiKey(value);
                } else {
                    settings.setDeepSeekKey(value);
                }
            } else settings.setAsrKey(value);
            refreshValues();
            Ui.toast(this, TextUtils.isEmpty(value) ? "已清除" : "已保存");
            if (!deepseek && !TextUtils.isEmpty(value) && "siliconflow".equals(settings.getAsrPreset())) {
                // Default endpoint/model are already set.
            }
        });
    }

    private void chooseProviderProfile(View anchor) {
        List<Widgets.Item> items = new ArrayList<>();
        List<Settings.ProviderProfile> profiles = settings.getProviderProfiles();
        for (Settings.ProviderProfile profile : profiles) {
            boolean active = profile.id.equals(settings.getActiveProviderProfileId());
            items.add(new Widgets.Item(profile.name + " · " + settings.getProviderName(profile.provider),
                    active ? IconView.CHECK : IconView.SPARK));
        }
        items.add(new Widgets.Item("新建配置档案", IconView.EDIT));
        items.add(new Widgets.Item("重命名当前档案", IconView.MORE));
        if (profiles.size() > 1) items.add(new Widgets.Item("删除当前档案", IconView.TRASH));
        Widgets.showMenu(this, anchor, "选择供应商配置", items, index -> {
            if (index < profiles.size()) {
                settings.switchProviderProfile(profiles.get(index).id);
                refreshValues();
                Ui.toast(this, "已切换到 " + settings.getActiveProviderProfileName());
                return;
            }
            int action = index - profiles.size();
            if (action == 0) {
                createProviderProfile();
            } else if (action == 1) {
                renameActiveProviderProfile();
            } else {
                deleteActiveProviderProfile();
            }
        });
    }

    private void createProviderProfile() {
        Widgets.showInput(this, "新配置档案名称", "例如：OpenAI 工作号",
                "", false, name -> {
                    if (TextUtils.isEmpty(name)) return;
                    showProviderChoiceForNewProfile(name.trim());
                });
    }

    private void showProviderChoiceForNewProfile(final String name) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("DeepSeek", IconView.SPARK));
        items.add(new Widgets.Item("OpenAI", IconView.SPARK));
        items.add(new Widgets.Item("硅基流动", IconView.SPARK));
        items.add(new Widgets.Item("Moonshot", IconView.SPARK));
        items.add(new Widgets.Item("OpenRouter", IconView.SPARK));
        items.add(new Widgets.Item("自定义 OpenAI-compatible", IconView.SPARK));
        Widgets.showMenu(this, providerProfileValue, "选择供应商类型", items, index -> {
            String[] providers = {
                    Settings.PROVIDER_DEEPSEEK,
                    Settings.PROVIDER_OPENAI,
                    Settings.PROVIDER_SILICONFLOW,
                    Settings.PROVIDER_MOONSHOT,
                    Settings.PROVIDER_OPENROUTER,
                    Settings.PROVIDER_CUSTOM
            };
            settings.createProviderProfile(name, providers[index]);
            settings.switchProviderProfile(settings.getActiveProviderProfileId());
            refreshValues();
            Ui.toast(this, "已创建配置：" + name);
        });
    }

    private void renameActiveProviderProfile() {
        String current = settings.getActiveProviderProfileName();
        Widgets.showInput(this, "重命名配置档案", "档案名称", current, false, name -> {
            if (TextUtils.isEmpty(name)) return;
            settings.renameProviderProfile(settings.getActiveProviderProfileId(), name.trim());
            refreshValues();
            Ui.toast(this, "已重命名");
        });
    }

    private void deleteActiveProviderProfile() {
        Widgets.confirm(this, "删除当前配置档案？",
                "档案中的 API Key、接口和模型设置会一起删除；至少保留一个档案。",
                "删除", () -> {
                    if (settings.deleteProviderProfile(settings.getActiveProviderProfileId())) {
                        refreshValues();
                        Ui.toast(this, "配置档案已删除");
                    }
                });
    }

    private void chooseProvider(View anchor) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("DeepSeek", settings.getProvider().equals(Settings.PROVIDER_DEEPSEEK)
                ? IconView.CHECK : IconView.SPARK));
        items.add(new Widgets.Item("OpenAI", settings.getProvider().equals(Settings.PROVIDER_OPENAI)
                ? IconView.CHECK : IconView.SPARK));
        items.add(new Widgets.Item("硅基流动", settings.getProvider().equals(Settings.PROVIDER_SILICONFLOW)
                ? IconView.CHECK : IconView.SPARK));
        items.add(new Widgets.Item("Moonshot", settings.getProvider().equals(Settings.PROVIDER_MOONSHOT)
                ? IconView.CHECK : IconView.SPARK));
        items.add(new Widgets.Item("OpenRouter", settings.getProvider().equals(Settings.PROVIDER_OPENROUTER)
                ? IconView.CHECK : IconView.SPARK));
        items.add(new Widgets.Item("自定义 OpenAI-compatible", settings.getProvider().equals(Settings.PROVIDER_CUSTOM)
                ? IconView.CHECK : IconView.SPARK));
        Widgets.showMenu(this, anchor, "选择模型供应商", items, index -> {
            String[] providers = {
                    Settings.PROVIDER_DEEPSEEK,
                    Settings.PROVIDER_OPENAI,
                    Settings.PROVIDER_SILICONFLOW,
                    Settings.PROVIDER_MOONSHOT,
                    Settings.PROVIDER_OPENROUTER,
                    Settings.PROVIDER_CUSTOM
            };
            settings.setProvider(providers[index]);
            refreshValues();
            Ui.toast(this, "已切换到 " + settings.getProviderName());
        });
    }

    private void editApiKey() {
        Widgets.showInput(this, settings.getProviderName() + " API Key", "sk-...",
                "", true, value -> {
                    settings.setApiKey(value);
                    refreshValues();
                    Ui.toast(this, TextUtils.isEmpty(value) ? "已清除" : "已保存");
                });
    }

    private void editBase() {
        Widgets.showInput(this, "DeepSeek 接口地址", "https://api.deepseek.com",
                settings.getDeepSeekBase(), false, value -> {
                    settings.setDeepSeekBase(value);
                    refreshValues();
                    Ui.toast(this, "已保存");
                });
    }

    private void editModel() {
        Widgets.showInput(this, "手动输入模型 ID", "例如 deepseek-flash",
                settings.getModel(), false, value -> {
                    if (!TextUtils.isEmpty(value)) {
                        settings.setModel(value.trim(), Settings.displayModelName(value.trim()));
                    }
                    refreshValues();
                    Ui.toast(this, "已保存");
                });
    }

    private void chooseModel(View anchor) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("从服务商拉取模型", IconView.GLOBE));
        items.add(new Widgets.Item("手动输入模型 ID", IconView.EDIT));
        Widgets.showMenu(this, anchor, "对话模型 · " + settings.getModelDisplayName(), items, index -> {
            if (index == 0) fetchModels();
            else editModel();
        });
    }

    private void fetchModels() {
        if (!settings.hasApiKey()) {
            Ui.toast(this, "请先填写当前供应商的 API Key");
            return;
        }
        Ui.toast(this, "正在拉取模型列表…");
        App.IO.execute(() -> new DeepSeekClient().fetchModels(settings, (models, error) ->
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    if (error != null) {
                        Widgets.showInfo(this, "拉取模型失败", error, "知道了");
                        return;
                    }
                    if (models.isEmpty()) {
                        Widgets.showInfo(this, "没有可用模型",
                                "服务商没有返回可用的对话模型，请检查接口地址或手动输入模型 ID。",
                                "知道了");
                        return;
                    }
                    showRemoteModels(models);
                })));
    }

    private void showRemoteModels(List<ModelOption> models) {
        List<Widgets.Item> items = new ArrayList<>();
        for (ModelOption model : models) {
            boolean selected = model.id.equals(settings.getModel());
            String displayName = model.name.equals(model.id)
                    ? Settings.displayModelName(model.id) : model.name;
            String label = displayName;
            if (!displayName.equals(model.id)) label += " · " + model.id;
            if (selected) label += " · 当前";
            items.add(new Widgets.Item(label, selected ? IconView.CHECK : IconView.SPARK,
                    selected ? Ui.ACCENT : Ui.TEXT, false));
        }
        items.add(new Widgets.Item("重新拉取", IconView.GLOBE));
        items.add(new Widgets.Item("手动输入模型 ID", IconView.EDIT));
        String title = models.size() >= DeepSeekClient.MAX_MODELS_TO_SHOW
                ? "远端模型 · 前 " + DeepSeekClient.MAX_MODELS_TO_SHOW + " 项"
                : "远端模型 · " + models.size();
        Widgets.showMenu(this, modelValue, title, items, index -> {
            if (index == models.size()) {
                fetchModels();
            } else if (index == models.size() + 1) {
                editModel();
            } else {
                ModelOption selected = models.get(index);
                String displayName = selected.name.equals(selected.id)
                        ? Settings.displayModelName(selected.id) : selected.name;
                settings.setModel(selected.id, displayName);
                refreshValues();
                Ui.toast(this, "已切换到 " + displayName);
            }
        });
    }

    private void chooseAsrProfile(View anchor) {
        List<Settings.AsrProfile> profiles = settings.getAsrProfiles();
        List<Widgets.Item> items = new ArrayList<>();
        for (Settings.AsrProfile profile : profiles) {
            boolean active = profile.id.equals(settings.getActiveAsrProfileId());
            String typeName = asrTypeName(profile.type);
            String label = profile.name.equals(typeName) ? profile.name : profile.name + " · " + typeName;
            items.add(new Widgets.Item(label, active ? IconView.CHECK : IconView.SPARK));
        }
        items.add(new Widgets.Item("新建语音档案", IconView.EDIT));
        items.add(new Widgets.Item("重命名当前档案", IconView.MORE));
        if (profiles.size() > 1) items.add(new Widgets.Item("删除当前档案", IconView.TRASH, Ui.ERROR, true));
        Widgets.showMenu(this, anchor, "选择语音配置", items, index -> {
            if (index < profiles.size()) {
                settings.switchAsrProfile(profiles.get(index).id);
                refreshValues();
                Ui.toast(this, "已切换到 " + settings.getActiveAsrProfileName());
                return;
            }
            int action = index - profiles.size();
            if (action == 0) {
                createAsrProfile();
            } else if (action == 1) {
                renameActiveAsrProfile();
            } else {
                deleteActiveAsrProfile();
            }
        });
    }

    private void createAsrProfile() {
        Widgets.showInput(this, "新语音档案名称", "例如：硅基流动 TeleSpeech",
                "", false, name -> {
                    if (TextUtils.isEmpty(name)) return;
                    showAsrTypeChoiceForNewProfile(name.trim());
                });
    }

    private void showAsrTypeChoiceForNewProfile(final String name) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("DeepSeek 官方 ASR", IconView.SPARK));
        items.add(new Widgets.Item("硅基流动", IconView.SPARK));
        items.add(new Widgets.Item("OpenAI Whisper", IconView.SPARK));
        items.add(new Widgets.Item("Groq Whisper", IconView.SPARK));
        items.add(new Widgets.Item("自定义接口", IconView.SPARK));
        Widgets.showMenu(this, asrProfileValue, "选择识别服务", items, index -> {
            String[] types = {
                    Settings.ASR_DEEPSEEK,
                    Settings.ASR_SILICONFLOW,
                    Settings.ASR_OPENAI,
                    Settings.ASR_GROQ,
                    Settings.ASR_CUSTOM
            };
            settings.createAsrProfile(name, types[index]);
            refreshValues();
            Ui.toast(this, "已创建语音档案：" + name);
            if (!Settings.ASR_DEEPSEEK.equals(types[index])) {
                Widgets.showInfo(this, "还需要填 Key",
                        "这套档案还没有语音识别 Key，点“语音识别 Key”填入对应厂商的 Key。", "知道了");
            }
        });
    }

    private void renameActiveAsrProfile() {
        Widgets.showInput(this, "重命名语音档案", "档案名称",
                settings.getActiveAsrProfileName(), false, name -> {
                    if (TextUtils.isEmpty(name)) return;
                    settings.renameAsrProfile(settings.getActiveAsrProfileId(), name.trim());
                    refreshValues();
                    Ui.toast(this, "已重命名");
                });
    }

    private void deleteActiveAsrProfile() {
        Widgets.confirm(this, "删除当前语音档案？",
                "档案中的 Key、接口和模型设置会一起删除；至少保留一个档案。",
                "删除", () -> {
                    if (settings.deleteAsrProfile(settings.getActiveAsrProfileId())) {
                        refreshValues();
                        Ui.toast(this, "语音档案已删除");
                    } else {
                        Ui.toast(this, "至少要保留一个语音档案");
                    }
                });
    }

    private static String asrTypeName(String type) {
        if (Settings.ASR_SILICONFLOW.equals(type)) return "硅基流动";
        if (Settings.ASR_OPENAI.equals(type)) return "OpenAI";
        if (Settings.ASR_GROQ.equals(type)) return "Groq";
        if (Settings.ASR_CUSTOM.equals(type)) return "自定义";
        return "DeepSeek";
    }

    private void editCustomPrompt() {
        String base = Prompts.baseSystem(settings);
        String custom = settings.getCustomPrompt();
        String initial = TextUtils.isEmpty(custom) ? base : custom;
        Widgets.showInput(this, "系统提示词",
                "上面是内置原文，可直接改写；改回原文即恢复默认",
                initial, false, value -> {
                    String v = value == null ? "" : value.trim();
                    boolean backToDefault = v.isEmpty() || v.equals(base.trim());
                    settings.setCustomPrompt(backToDefault ? "" : v);
                    refreshValues();
                    Ui.toast(this, backToDefault ? "已恢复内置默认提示词" : "已保存，下一条生效");
                });
    }

    private void chooseAsrPreset(View anchor) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("DeepSeek 官方 ASR · 推荐", IconView.CHECK));
        items.add(new Widgets.Item("硅基流动 · SenseVoice", IconView.SPEAKER));
        items.add(new Widgets.Item("OpenAI Whisper", IconView.SPEAKER));
        items.add(new Widgets.Item("Groq Whisper", IconView.SPEAKER));
        Widgets.showMenu(this, anchor, "语音识别服务", items, index -> {
            if (index == 0) settings.applyAsrPreset("deepseek");
            else if (index == 1) settings.applyAsrPreset("siliconflow");
            else if (index == 2) settings.applyAsrPreset("openai");
            else settings.applyAsrPreset("groq");
            refreshValues();
            Ui.toast(this, index == 0
                    ? "已切换，使用 DeepSeek API Key"
                    : "已切换，请确认 Key 对应");
        });
    }

    private void testConnection() {
        if (!settings.hasApiKey()) {
            Ui.toast(this, "请先填写 " + settings.getProviderName() + " API Key");
            return;
        }
        Ui.toast(this, "正在测试连接…");
        new DeepSeekClient().test(settings, (ok, message) -> runOnUiThread(() -> {
            if (ok) {
                Ui.toast(this, "连接正常");
            } else {
                Widgets.showInfo(this, "连接失败", message, "知道了");
            }
        }));
    }

    private void testLocalAdb() {
        Ui.toast(this, "正在连接本机 ADB…");
        App.IO.execute(() -> {
            try {
                String output = new AdbShellClient().execute(
                        "id; getprop ro.build.version.release; getprop ro.product.model",
                        () -> runOnUiThread(() -> Ui.toast(this, "请在系统弹窗中授权 ADB 主机密钥")));
                runOnUiThread(() -> Widgets.showInfo(this, "ADB 已连接",
                        output.isEmpty() ? "命令已执行，无输出" : output, "知道了"));
            } catch (Exception e) {
                runOnUiThread(() -> Widgets.showInfo(this, "ADB 连接失败",
                        e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(),
                        "知道了"));
            }
        });
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private String locationPermissionLabel() {
        return hasLocationPermission() ? "已授权 · 点此检查" : "未授权 · 点此授权";
    }

    private void requestLocationPermission() {
        if (hasLocationPermission()) {
            Ui.toast(this, "位置权限已允许");
            return;
        }
        requestPermissions(new String[]{
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
        }, REQ_LOCATION);
    }

    private void clearAll() {
        Widgets.confirm(this, "清空全部对话？", "所有聊天记录都会被删除，且无法恢复。", "清空", () -> {
            store.deleteAllConversations();
            settings.setLastConversation(0);
            Ui.toast(this, "聊天记录已清空");
        });
    }

    private void openTutorial() {
        android.content.Intent i = new android.content.Intent(this, TutorialActivity.class);
        i.putExtra("from_settings", true);
        startActivity(i);
    }

    private void openScaleSettings() {
        android.content.Intent intent = new android.content.Intent(this, ScaleActivity.class);
        intent.putExtra("adjust_only", true);
        startActivity(intent);
    }

    private void about() {
        startActivity(new android.content.Intent(this, AboutActivity.class));
    }

    private void openPhoneSetup() {
        if (phoneDialog != null && phoneDialog.isShowing()) return;
        if (phoneOpened) return;
        phoneOpened = true;

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        panel.setPadding(Ui.dp(this, 17), Ui.dp(this, 16), Ui.dp(this, 17), Ui.dp(this, 14));

        TextView title = Ui.mediumText(this, "用手机配置", 18, Ui.TEXT);
        panel.addView(title);
        TextView desc = Ui.text(this, "让手机和手表连接同一个 WiFi，然后在手机浏览器打开下面的地址。", 12, Ui.MUTED);
        desc.setPadding(0, Ui.dp(this, 7), 0, 0);
        panel.addView(desc);

        String url = null;
        String error = null;
        try {
            server = new SetupServer(this, settings, () -> runOnUiThread(() -> {
                refreshValues();
                Ui.toast(this, "手机配置已保存");
            }));
            server.start();
            url = server.url();
            if (url == null) error = "手表还没有连接 WiFi";
        } catch (Throwable t) {
            error = "启动配置服务失败：" + t.getMessage();
        }

        TextView urlBox = Ui.text(this, error != null ? error : url, 11, error != null ? Ui.ERROR : Ui.BLUE_LIGHT);
        urlBox.setTextIsSelectable(true);
        urlBox.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11));
        urlBox.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = Ui.dp(this, 12);
        panel.addView(urlBox, ulp);

        TextView note = Ui.text(this, "地址只在本次配置期间有效。若打不开，请检查手表 WiFi 和防火墙。", 10.5f, Ui.DIM);
        note.setPadding(0, Ui.dp(this, 8), 0, 0);
        panel.addView(note);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, Ui.dp(this, 14), 0, 0);
        TextView copy = Ui.mediumText(this, "复制链接", 13, Ui.BLUE_LIGHT);
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        copy.setClickable(true);
        final String copyUrl = url;
        copy.setOnClickListener(v -> {
            if (copyUrl != null) Ui.copy(this, copyUrl);
        });
        buttons.addView(copy, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 38)));
        TextView close = Ui.mediumText(this, "关闭", 13, Ui.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        close.setClickable(true);
        close.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 38));
        clp.leftMargin = Ui.dp(this, 5);
        buttons.addView(close, clp);
        panel.addView(buttons);

        d.setContentView(panel);
        d.setOnDismissListener(x -> {
            if (server != null) {
                server.stop();
                server = null;
            }
            phoneDialog = null;
            phoneOpened = false;
        });
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.64f);
            w.setGravity(Gravity.CENTER);
            int maxW = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 22);
            w.setLayout(Math.min(Ui.dp(this, 292), maxW), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        phoneDialog = d;
        d.show();
        if (w != null) {
            int maxW = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 22);
            w.setLayout(Math.min(Ui.dp(this, 292), maxW), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    @Override
    protected void onPause() {
        if (phoneDialog != null && phoneDialog.isShowing()) phoneDialog.dismiss();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (server != null) {
            server.stop();
            server = null;
        }
        super.onDestroy();
    }
}
