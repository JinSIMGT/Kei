package com.wrist.deepseek.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.ActionMode;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.wrist.deepseek.App;
import com.wrist.deepseek.R;
import com.wrist.deepseek.core.AdbShellClient;
import com.wrist.deepseek.core.AsrClient;
import com.wrist.deepseek.core.AudioRecorder;
import com.wrist.deepseek.core.ChatStore;
import com.wrist.deepseek.core.Conversation;
import com.wrist.deepseek.core.DeviceContextProvider;
import com.wrist.deepseek.core.DeepSeekClient;
import com.wrist.deepseek.core.DeepSeekClient.ModelOption;
import com.wrist.deepseek.core.Message;
import com.wrist.deepseek.core.Prompts;
import com.wrist.deepseek.core.SearchClient;
import com.wrist.deepseek.core.SearchResult;
import com.wrist.deepseek.core.Settings;
import com.wrist.deepseek.core.TranscriptFixer;
import com.wrist.deepseek.util.Haptics;
import com.wrist.deepseek.util.Markdown;
import com.wrist.deepseek.util.Ui;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends ScaledActivity {
    private static final int REQ_AUDIO = 71;
    private static final int REQ_HISTORY = 72;
    private static final int REQ_SETTINGS = 73;
    private static final int MENU_COPY_ALL = 0x4B0101;
    private static final int MENU_READ_MESSAGE = 0x4B0102;
    private static final int MENU_RETRY_MESSAGE = 0x4B0103;
    private static final int MENU_EDIT_MESSAGE = 0x4B0104;
    private static final int MENU_DELETE_MESSAGE = 0x4B0105;

    private App app;
    private Settings settings;
    private ChatStore store;

    private FrameLayout root;
    private LinearLayout contentView;
    private ScrollView scrollView;
    private LinearLayout messageList;
    private LinearLayout emptyView;
    private TextView emptyTitle;
    private TextView emptySub;
    private TextView emptyCta;
    private TextView emptyHint;
    private View titleDot;
    private TextView titleView;
    private TextView modeButton;
    private PopupWindow modelPopup;
    private LinearLayout modelPopupItems;
    private ScrollView modelPopupListScroll;
    private PopupWindow modePopup;
    private TextView thinkButton;
    private LinearLayout topLeftBox;
    private TextView clockView;
    private TextView holdHintView;
    private IconView scrollDown;
    private boolean newChatAnimating;

    private EditText input;
    private IconView actionButton;
    private VoiceOverlay voice;
    private HoldVoiceOverlay holdVoice;
    private boolean holdUiMode;
    private boolean voiceAutoSend;
    private int pendingVoiceMode;
    private boolean holdCandidate;
    private boolean holdTriggered;
    private boolean holdCancelArmed;
    private float holdDownX;
    private float holdDownY;

    private long conversationId;
    private boolean streaming;
    private long streamingMsgId = -1;
    private Message streamingMsg;
    private MessageViewHolder streamingHolder;
    private String streamContent = "";
    private String streamReasoning = "";
    private String streamStatus = "";
    private boolean streamUiScheduled;
    private long lastDbWrite;
    private DeepSeekClient activeClient;
    private boolean autoScroll = true;
    private boolean userTouching;
    private int dotPhase;
    private boolean destroyed;
    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            if (!destroyed) App.MAIN.postDelayed(this, 15000);
        }
    };
    private final Runnable holdStartRunnable = () -> {
        if (!holdCandidate || streaming) return;
        holdCandidate = false;
        holdTriggered = true;
        beginHoldVoice();
    };

    private AudioRecorder recorder;
    private int voiceSession;
    private boolean voiceBusy;
    private final TranscriptFixer fixer = new TranscriptFixer();

    private TextToSpeech tts;
    private boolean ttsReady;

    private final Map<Long, MessageViewHolder> holders = new HashMap<>();

    private final Runnable streamRender = new Runnable() {
        @Override
        public void run() {
            streamUiScheduled = false;
            if (!streaming || streamingMsg == null) return;
            streamingMsg.content = TextUtils.isEmpty(streamStatus) ? streamContent : streamStatus;
            streamingMsg.reasoning = streamReasoning;
            if (streamingHolder != null) streamingHolder.bind(streamingMsg, true);
            long now = System.currentTimeMillis();
            if (now - lastDbWrite > 800) {
                lastDbWrite = now;
                store.updateMessage(streamingMsg.id, streamContent, streamReasoning, 1);
            }
            if (autoScroll) scrollToBottom();
        }
    };

    private final Runnable dotsTicker = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            if (streaming && TextUtils.isEmpty(streamContent) && streamingHolder != null && streamingMsg != null) {
                dotPhase = (dotPhase + 1) % 4;
                streamingHolder.bind(streamingMsg, true);
            }
            App.MAIN.postDelayed(this, 480);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = App.get(this);
        settings = app.settings;
        store = app.store;
        setupWindow();
        buildUi();
        initTts();

        long last = settings.getLastConversation();
        if (last > 0 && store.conversationExists(last)) {
            loadConversation(last, false);
        } else {
            conversationId = 0;
            renderHistory();
        }
        String draft = settings.getDraft();
        if (!TextUtils.isEmpty(draft)) {
            input.setText(draft);
            input.setSelection(input.length());
        }
        updateComposer();
        refreshTop();
        App.MAIN.post(dotsTicker);
        App.MAIN.postDelayed(this::showHoldHintOnce, 700);
    }

    private void showHoldHintOnce() {
        if (destroyed || holdHintView == null || !settings.hasApiKey()
                || settings.isHoldHintShown()) return;
        settings.setHoldHintShown(true);
        holdHintView.setVisibility(View.VISIBLE);
        holdHintView.setAlpha(0f);
        holdHintView.animate().alpha(1f).setDuration(180).start();
        App.MAIN.postDelayed(() -> {
            if (holdHintView == null) return;
            holdHintView.animate().alpha(0f).setDuration(220).withEndAction(() -> {
                if (holdHintView != null) holdHintView.setVisibility(View.GONE);
            }).start();
        }, 4200);
    }

    private void hideHoldHint() {
        if (holdHintView == null || holdHintView.getVisibility() != View.VISIBLE) return;
        holdHintView.animate().cancel();
        holdHintView.setVisibility(View.GONE);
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
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        contentView = new LinearLayout(this);
        contentView.setOrientation(LinearLayout.VERTICAL);
        root.addView(contentView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        contentView.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        contentView.addView(buildTopBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 30)));

        FrameLayout chatArea = new FrameLayout(this);
        LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        contentView.addView(chatArea, chatLp);

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipToPadding(false);
        chatArea.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        messageList = new LinearLayout(this);
        messageList.setOrientation(LinearLayout.VERTICAL);
        messageList.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 10));
        scrollView.addView(messageList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        emptyView = buildEmptyView();
        chatArea.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrollDown = new IconView(this, IconView.ARROW_DOWN, Ui.MUTED, 31);
        scrollDown.setBackground(circleRipple(0x22FFFFFF, 16));
        scrollDown.setContentDescription("滚动到最新消息");
        scrollDown.setVisibility(View.GONE);
        scrollDown.setOnClickListener(v -> {
            autoScroll = true;
            scrollToBottom();
        });
        FrameLayout.LayoutParams sdlp = new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32));
        sdlp.gravity = Gravity.END | Gravity.BOTTOM;
        sdlp.rightMargin = Ui.dp(this, 14);
        sdlp.bottomMargin = Ui.dp(this, 4);
        chatArea.addView(scrollDown, sdlp);

        scrollView.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                userTouching = true;
            } else if (event.getAction() == android.view.MotionEvent.ACTION_UP
                    || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                userTouching = false;
                autoScroll = isAtBottom();
                updateScrollDown();
            }
            return false;
        });
        scrollView.setOnScrollChangeListener((v, scrollX, scrollY, oldX, oldY) -> {
            if (!userTouching && isAtBottom()) autoScroll = true;
            updateScrollDown();
        });

        contentView.addView(buildComposer(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        holdHintView = Ui.mediumText(this, "点击输入 · 按住说话", 10.5f, Ui.BLUE_LIGHT);
        holdHintView.setGravity(Gravity.CENTER);
        holdHintView.setPadding(Ui.dp(this, 12), Ui.dp(this, 7),
                Ui.dp(this, 12), Ui.dp(this, 7));
        holdHintView.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        holdHintView.setElevation(Ui.dp(this, 6));
        holdHintView.setVisibility(View.GONE);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        hintLp.bottomMargin = Ui.dp(this, 76);
        root.addView(holdHintView, hintLp);

        voice = new VoiceOverlay(this, new VoiceOverlay.Listener() {
            @Override
            public void onStop() {
                stopVoiceRecording();
            }

            @Override
            public void onCancel() {
                cancelVoice();
            }

            @Override
            public void onRetry() {
                retryVoice();
            }

            @Override
            public void onWhisperChanged(boolean whisper) {
                settings.setWhisperMode(whisper);
                Ui.toast(MainActivity.this, whisper ? "悄悄话增强已开启" : "悄悄话增强已关闭");
            }
        });
        root.addView(voice, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holdVoice = new HoldVoiceOverlay(this);
        root.addView(holdVoice, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        root.requestApplyInsets();
        App.MAIN.post(clockTicker);
        if (!settings.isScaleConfigured()) {
            App.MAIN.postDelayed(() -> {
                if (!destroyed) startActivity(new android.content.Intent(this, ScaleActivity.class));
            }, 350);
        } else if (!settings.isTutorialShown()) {
            settings.setTutorialShown(true);
            App.MAIN.postDelayed(() -> {
                if (!destroyed) startActivity(new android.content.Intent(this, TutorialActivity.class));
            }, 650);
        }
    }

    private String clockText() {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
    }

    private void updateClock() {
        if (clockView != null) clockView.setText(clockText());
    }

    private void applyClockVisibility() {
        boolean show = settings.isShowClock();
        if (clockView != null) clockView.setVisibility(show ? View.VISIBLE : View.GONE);
        if (topLeftBox != null) {
            topLeftBox.setGravity(show ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER);
        }
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.SURFACE);
        bar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 2), 0);

        titleView = Ui.mediumText(this, "Kei", 13, Ui.TEXT);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleView.setPadding(Ui.dp(this, 4), 0, 0, 0);
        titleView.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        titleView.setClickable(true);
        titleView.setContentDescription("选择对话模型");
        titleView.setOnClickListener(v -> toggleModelPicker());
        bar.addView(titleView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        modeButton = Ui.mediumText(this, "模式", 10, Ui.TEXT);
        modeButton.setGravity(Gravity.CENTER);
        modeButton.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        modeButton.setClickable(true);
        modeButton.setContentDescription("回答模式与联网搜索");
        modeButton.setOnClickListener(v -> toggleModePicker());
        bar.addView(modeButton, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 22)));

        TextView create = topButton("新建");
        create.setOnClickListener(v -> newChat());
        bar.addView(create, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 26)));

        TextView history = topButton("历史");
        history.setContentDescription("对话历史");
        history.setOnClickListener(v -> openHistory());
        bar.addView(history, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 26)));

        TextView settings = topButton("设置");
        settings.setContentDescription("设置");
        settings.setOnClickListener(v -> openSettings(null));
        bar.addView(settings, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 26)));

        return bar;
    }

    private TextView topButton(String text) {
        TextView button = Ui.text(this, text, 11, Ui.TEXT);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        button.setClickable(true);
        button.setContentDescription(text);
        return button;
    }

    private LinearLayout buildEmptyView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 8));
        box.setClickable(false);

        emptyTitle = Ui.mediumText(this, "你好，我是 Kei", 20, Ui.TEXT);
        emptyTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        box.addView(emptyTitle, tlp);

        emptySub = Ui.text(this, "今天想聊点什么？", 13, Ui.MUTED);
        emptySub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 6);
        box.addView(emptySub, slp);

        emptyCta = Ui.mediumText(this, "配置 API Key", 14, Ui.TEXT);
        emptyCta.setGravity(Gravity.CENTER);
        emptyCta.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this),
                Ui.round(Color.WHITE, Ui.CONTROL_RADIUS, this)));
        emptyCta.setClickable(true);
        emptyCta.setContentDescription("打开设置配置 API Key");
        emptyCta.setOnClickListener(v -> openSettings("deepseek"));
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42));
        ctaLp.topMargin = Ui.dp(this, 18);
        box.addView(emptyCta, ctaLp);

        emptyHint = Ui.text(this, "轻点麦克风 · 悄悄话也能听清", 10, Ui.DIM);
        emptyHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(this, 22);
        box.addView(emptyHint, hlp);

        return box;
    }

    private View buildComposer() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.CENTER_VERTICAL);
        outer.setBackgroundColor(Ui.SURFACE);
        outer.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));

        thinkButton = bottomButton(settings.isThinking() ? "深" : "快");
        thinkButton.setOnClickListener(v -> {
            settings.setThinking(!settings.isThinking());
            updateComposer();
            Ui.toast(this, settings.isThinking() ? "已开启深度思考" : "已切换快速对话");
        });
        LinearLayout.LayoutParams thinkLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 32), Ui.dp(this, 34));
        outer.addView(thinkButton, thinkLp);

        input = new EditText(this);
        input.setHint("给 Kei 发消息");
        input.setContentDescription("消息输入框，轻触输入文字，按住开始语音输入");
        input.setHintTextColor(Ui.DIM);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(13f);
        input.setTypeface(Ui.regular());
        input.setBackground(null);
        input.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        input.setMaxLines(3);
        input.setSingleLine(false);
        input.setFocusable(true);
        input.setFocusableInTouchMode(true);
        input.setMinHeight(Ui.dp(this, 34));
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setIncludeFontPadding(false);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateComposer();
            }
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                if (!streaming) {
                    sendMessage(null);
                    return true;
                }
            }
            return false;
        });
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                autoScroll = true;
                scrollToBottom();
            }
        });
        input.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                hideHoldHint();
                if (streaming || input.getText().length() > 0) return false;
                holdCandidate = true;
                holdTriggered = false;
                holdCancelArmed = false;
                holdDownX = event.getX();
                holdDownY = event.getY();
                App.MAIN.removeCallbacks(holdStartRunnable);
                App.MAIN.postDelayed(holdStartRunnable, 260);
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (holdCandidate && !holdTriggered
                        && (Math.abs(event.getX() - holdDownX) > Ui.dp(this, 22)
                        || Math.abs(event.getY() - holdDownY) > Ui.dp(this, 22))) {
                    cancelHoldCandidate();
                } else if (holdTriggered && holdVoice != null) {
                    float slideUp = holdDownY - event.getY();
                    boolean armed = slideUp > Ui.dp(this, 62);
                    if (armed != holdCancelArmed && slideUp > Ui.dp(this, 34)) {
                        holdCancelArmed = armed;
                        holdVoice.setCancelArmed(armed);
                        Haptics.soft(this);
                    }
                }
            } else if (action == MotionEvent.ACTION_UP) {
                App.MAIN.removeCallbacks(holdStartRunnable);
                holdCandidate = false;
                if (holdTriggered) {
                    holdTriggered = false;
                    if (holdCancelArmed) {
                        holdCancelArmed = false;
                        cancelVoice();
                        Ui.toast(this, "已取消");
                        Haptics.soft(this);
                    } else {
                        stopVoiceRecording();
                    }
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                App.MAIN.removeCallbacks(holdStartRunnable);
                holdCandidate = false;
                holdCancelArmed = false;
                if (holdTriggered) {
                    holdTriggered = false;
                    cancelVoice();
                }
            }
            return false;
        });
        input.setOnClickListener(v -> {
            input.requestFocus();
            showKeyboard();
        });
        input.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 34), 1);
        inputLp.leftMargin = Ui.dp(this, 3);
        inputLp.rightMargin = Ui.dp(this, 3);
        outer.addView(input, inputLp);

        actionButton = new IconView(this, IconView.SEND, Ui.TEXT, 20);
        actionButton.setOnClickListener(v -> {
            if (streaming) {
                stopStreaming();
            } else if (!TextUtils.isEmpty(input.getText().toString().trim())) {
                sendMessage(null);
            } else {
                startVoiceFlow();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                Ui.dp(this, 36), Ui.dp(this, 34));
        actionButton.setBackground(Ui.round(Ui.ACCENT, Ui.CONTROL_RADIUS, this));
        actionButton.setColor(Color.BLACK);
        outer.addView(actionButton, alp);
        return outer;
    }

    private TextView bottomButton(String text) {
        TextView button = Ui.mediumText(this, text, 13, Ui.ACCENT_DARK);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));
        button.setClickable(true);
        button.setIncludeFontPadding(false);
        button.setContentDescription(text);
        return button;
    }

    private void updateComposer() {
        if (thinkButton != null) {
            boolean thinking = settings.isThinking();
            thinkButton.setText(thinking ? "深" : "快");
            thinkButton.setTextColor(thinking ? Ui.TEXT : Ui.ACCENT_DARK);
            thinkButton.setContentDescription(thinking ? "深度思考，点击切换快速对话"
                    : "快速对话，点击切换深度思考");
        }
        if (actionButton == null) return;
        int icon;
        if (streaming) {
            icon = IconView.STOP;
            actionButton.setContentDescription("停止生成");
        } else if (!TextUtils.isEmpty(input.getText().toString().trim())) {
            icon = IconView.SEND;
            actionButton.setContentDescription("发送");
        } else {
            icon = IconView.MIC;
            actionButton.setContentDescription("语音输入");
        }
        actionButton.setIcon(icon);
        actionButton.setColor(Color.BLACK);
        actionButton.setBackground(Ui.round(Ui.ACCENT, Ui.CONTROL_RADIUS, this));
    }

    private void toggleSearch() {
        if (!Settings.PROVIDER_DEEPSEEK.equals(settings.getProvider())) {
            if (settings.isSearchEnabled()) settings.setSearchEnabled(false);
            updateComposer();
            Ui.toast(this, "联网搜索目前仅支持 DeepSeek");
            return;
        }
        boolean next = !settings.isSearchEnabled();
        settings.setSearchEnabled(next);
        updateComposer();
        Ui.haptic(this, 10);
        if (next) {
            Ui.toast(this, "智能搜索已开启，将判断是否需要联网并优化搜索词");
        } else {
            Ui.toast(this, "智能联网搜索已关闭");
        }
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(getApplicationContext(), status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) {
                    try {
                        int r = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
                        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                            ttsReady = false;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
            ttsReady = false;
        }
    }

    private void speak(String text) {
        if (!ttsReady || tts == null) {
            Ui.toast(this, "手表未安装可用的中文语音引擎");
            return;
        }
        String plain = Ui.stripMarkdown(text);
        if (plain.isEmpty()) return;
        try {
            tts.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "ds-" + System.currentTimeMillis());
        } catch (Throwable t) {
            Ui.toast(this, "朗读失败");
        }
    }

    private void refreshTop() {
        if (titleView != null) {
            titleView.setText(settings.getModelDisplayName());
            titleView.setTextColor(Ui.TEXT);
            titleView.setContentDescription(
                    settings.getProviderName() + " · " + settings.getModelDisplayName());
            titleView.setClickable(true);
        }
        if (titleDot != null) {
            titleDot.setVisibility(settings.isThinking() ? View.VISIBLE : View.GONE);
        }
    }

    private void toggleModelPicker() {
        if (modelPopup != null && modelPopup.isShowing()) {
            modelPopup.dismiss();
            return;
        }
        showModelPicker();
    }

    private void showModelPicker() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        panel.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));

        TextView heading = Ui.mediumText(this, settings.getProviderName() + " · 选择模型", 12, Ui.MUTED);
        heading.setMaxLines(1);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        panel.addView(heading);

        modelPopupListScroll = new ScrollView(this);
        modelPopupListScroll.setVerticalScrollBarEnabled(false);
        modelPopupItems = new LinearLayout(this);
        modelPopupItems.setOrientation(LinearLayout.VERTICAL);
        modelPopupListScroll.addView(modelPopupItems);
        panel.addView(modelPopupListScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42)));

        addModelPopupInfo("正在拉取模型列表…");
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 32)));
        addModelPopupAction(actions, "重新获取", IconView.GLOBE, this::loadPopupModels);
        addModelPopupAction(actions, "手动输入", IconView.EDIT, () -> {
            dismissModelPopup();
            Widgets.showInput(this, "手动输入模型 ID", "例如 deepseek-flash",
                    settings.getModel(), false, value -> {
                        if (TextUtils.isEmpty(value)) return;
                        String model = value.trim();
                        settings.setModel(model, Settings.displayModelName(model));
                        refreshTop();
                    });
        });

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int popupWidth = Math.min(Ui.dp(this, 260), screenWidth - Ui.dp(this, 12));
        PopupWindow popup = new PopupWindow(panel, popupWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(Ui.dp(this, 5));
        popup.setClippingEnabled(true);
        popup.setOnDismissListener(() -> {
            if (modelPopup == popup) {
                modelPopup = null;
                modelPopupItems = null;
                modelPopupListScroll = null;
            }
        });
        modelPopup = popup;
        popup.showAsDropDown(titleView, 0, Ui.dp(this, 2), Gravity.START);
        loadPopupModels();
    }

    private void loadPopupModels() {
        if (modelPopup == null || !modelPopup.isShowing() || modelPopupItems == null) return;
        modelPopupItems.removeAllViews();
        setModelPopupListHeightDp(42);
        modelPopup.update();
        if (!settings.hasApiKey()) {
            addModelPopupInfo("请先配置当前供应商的 API Key");
            return;
        }
        addModelPopupInfo("正在拉取模型列表…");
        App.IO.execute(() -> new DeepSeekClient().fetchModels(settings, (models, error) ->
                App.MAIN.post(() -> {
                    if (destroyed) return;
                    if (modelPopup == null || !modelPopup.isShowing()) {
                        if (error != null) Ui.toast(this, "拉取模型失败：" + error);
                        return;
                    }
                    modelPopupItems.removeAllViews();
                    if (error != null) {
                        addModelPopupInfo("拉取失败：" + error);
                    } else if (models.isEmpty()) {
                        addModelPopupInfo("没有可用的对话模型");
                    } else {
                        setModelPopupListHeightForModelCount(models.size());
                        for (ModelOption model : models) addModelPopupModel(model);
                    }
                    modelPopup.update();
                })));
    }

    private void setModelPopupListHeightForModelCount(int modelCount) {
        int rowHeightDp = 44;
        int maxHeightPx = Math.max(Ui.dp(this, rowHeightDp * 2),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.42f));
        int contentHeightPx = Ui.dp(this, modelCount * rowHeightDp);
        setModelPopupListHeightPx(Math.min(contentHeightPx, maxHeightPx));
    }

    private void setModelPopupListHeightDp(int heightDp) {
        setModelPopupListHeightPx(Ui.dp(this, heightDp));
    }

    private void setModelPopupListHeightPx(int heightPx) {
        if (modelPopupListScroll == null) return;
        ViewGroup.LayoutParams params = modelPopupListScroll.getLayoutParams();
        if (params == null) return;
        params.height = heightPx;
        modelPopupListScroll.setLayoutParams(params);
    }

    private void addModelPopupInfo(String text) {
        if (modelPopupItems == null) return;
        TextView row = Ui.text(this, text, 11, Ui.DIM);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        row.setMaxLines(2);
        modelPopupItems.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42)));
    }

    private void addModelPopupModel(ModelOption model) {
        String displayName = model.name.equals(model.id)
                ? Settings.displayModelName(model.id) : model.name;
        boolean selected = model.id.equals(settings.getModel());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 9), 0, Ui.dp(this, 7), 0);
        row.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        row.setClickable(true);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.mediumText(this, displayName, 12, selected ? Ui.ACCENT : Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        if (!displayName.equals(model.id)) {
            TextView id = Ui.text(this, model.id, 9, Ui.DIM);
            id.setSingleLine(true);
            id.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            labels.addView(id);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (selected) {
            IconView check = new IconView(this, IconView.CHECK, Ui.ACCENT, 16);
            row.addView(check, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        }
        row.setOnClickListener(v -> {
            settings.setModel(model.id, displayName);
            refreshTop();
            dismissModelPopup();
            Ui.toast(this, "已切换到 " + displayName);
        });
        modelPopupItems.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)));
    }

    private void addModelPopupAction(LinearLayout container, String label, int icon, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 5), 0, Ui.dp(this, 4), 0);
        row.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        row.setClickable(true);
        IconView glyph = new IconView(this, icon, Ui.MUTED, 16);
        row.addView(glyph, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        TextView text = Ui.text(this, label, 10, Ui.MUTED);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        textLp.leftMargin = Ui.dp(this, 4);
        row.addView(text, textLp);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (container.getChildCount() > 0) rowLp.leftMargin = Ui.dp(this, 4);
        container.addView(row, rowLp);
    }

    private void dismissModelPopup() {
        if (modelPopup != null) modelPopup.dismiss();
    }

    private void refreshWelcome() {
        if (emptyTitle == null) return;
        boolean hasKey = settings.hasApiKey();
        if (hasKey) {
            emptyTitle.setText("你好，我是 Kei");
            emptySub.setText("今天想聊点什么？");
            emptyHint.setText("轻点麦克风 · 悄悄话也能听清");
            emptyCta.setVisibility(View.GONE);
        } else {
            emptyTitle.setText("连接 AI");
            emptySub.setText("填入 API Key 即可开始，记录只保存在手表");
            emptyCta.setVisibility(View.VISIBLE);
            emptyHint.setText("点左上角菜单 → 设置，可用手机配置");
        }
        refreshTop();
    }

    private void updateEmpty() {
        if (emptyView == null) return;
        boolean empty = messageList.getChildCount() == 0;
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) refreshWelcome();
    }

    private void renderHistory() {
        messageList.removeAllViews();
        holders.clear();
        streamingHolder = null;
        if (conversationId <= 0) {
            updateEmpty();
            return;
        }
        List<Message> messages = store.messages(conversationId);
        for (Message m : messages) {
            MessageViewHolder h = new MessageViewHolder(m);
            messageList.addView(h.wrapper);
            holders.put(m.id, h);
        }
        updateEmpty();
        if (autoScroll) scrollToBottom();
    }

    private void loadConversation(long id, boolean animate) {
        Conversation c = store.getConversation(id);
        if (c == null) {
            startEmptySpace();
            return;
        }
        abortStream();
        conversationId = id;
        settings.setLastConversation(id);
        autoScroll = true;
        renderHistory();
        if (animate) scrollToBottom();
    }

    private void startEmptySpace() {
        abortStream();
        conversationId = 0;
        input.setText("");
        messageList.removeAllViews();
        holders.clear();
        updateEmpty();
        updateComposer();
        hideKeyboard();
        autoScroll = true;
        scrollView.scrollTo(0, 0);
        refreshWelcome();
    }

    private void newChat() {
        if (destroyed || newChatAnimating) return;
        if (scrollView == null) {
            performNewChat();
            return;
        }
        newChatAnimating = true;
        scrollView.animate().cancel();
        scrollView.animate().alpha(0f).translationY(-Ui.dp(this, 10))
                .setDuration(150)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    performNewChat();
                    if (destroyed) {
                        newChatAnimating = false;
                        return;
                    }
                    scrollView.setAlpha(0f);
                    scrollView.setTranslationY(Ui.dp(this, 14));
                    scrollView.animate().alpha(1f).translationY(0f)
                            .setDuration(260)
                            .setInterpolator(new DecelerateInterpolator(1.8f))
                            .withEndAction(() -> newChatAnimating = false)
                            .start();
                }).start();
    }

    private void performNewChat() {
        settings.setLastConversation(0);
        settings.setDraft("");
        startEmptySpace();
    }

    private void openHistory() {
        Intent i = new Intent(this, HistoryActivity.class);
        i.putExtra("current_id", conversationId);
        startActivityForResult(i, REQ_HISTORY);
    }

    private void openSettings(String focus) {
        Intent i = new Intent(this, SettingsActivity.class);
        if (focus != null) i.putExtra("focus", focus);
        startActivityForResult(i, REQ_SETTINGS);
    }

    private void toggleModePicker() {
        if (modePopup != null && modePopup.isShowing()) {
            modePopup.dismiss();
            return;
        }
        showModePicker();
    }

    private void showModePicker() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        panel.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, this));

        TextView heading = Ui.mediumText(this, "回答模式", 11, Ui.MUTED);
        heading.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4));
        panel.addView(heading);

        addModePickerItem(panel, "快速对话", !settings.isThinking(),
                () -> setThinkingMode(false));
        addModePickerItem(panel, "深度思考", settings.isThinking(),
                () -> setThinkingMode(true));
        addModePickerItem(panel, settings.isSearchEnabled() ? "联网搜索 · 已开" : "联网搜索 · 已关",
                settings.isSearchEnabled(), () -> {
                    toggleSearch();
                    dismissModePicker();
                });

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int popupWidth = Math.min(Ui.dp(this, 170), screenWidth - Ui.dp(this, 12));
        PopupWindow popup = new PopupWindow(panel, popupWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(Ui.dp(this, 5));
        popup.setClippingEnabled(true);
        popup.setOnDismissListener(() -> {
            if (modePopup == popup) modePopup = null;
        });
        modePopup = popup;
        popup.showAsDropDown(modeButton, 0, Ui.dp(this, 2), Gravity.CENTER);
    }

    private void addModePickerItem(LinearLayout panel, String label, boolean selected, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 9), 0, Ui.dp(this, 7), 0);
        row.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        row.setClickable(true);
        TextView text = Ui.mediumText(this, label, 11, selected ? Ui.ACCENT : Ui.TEXT);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (selected) {
            row.addView(new IconView(this, IconView.CHECK, Ui.ACCENT, 16),
                    new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        }
        row.setOnClickListener(v -> action.run());
        panel.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 38)));
    }

    private void setThinkingMode(boolean thinking) {
        if (settings.isThinking() != thinking) {
            settings.setThinking(thinking);
            refreshTop();
            updateComposer();
            Ui.toast(this, thinking ? "下一条将使用深度思考" : "已切换到快速对话");
        }
        dismissModePicker();
    }

    private void dismissModePicker() {
        if (modePopup != null) modePopup.dismiss();
    }

    private void sendMessage(String forced) {
        if (!settings.hasApiKey()) {
            promptDeepSeekKey();
            return;
        }
        if (streaming) {
            Ui.toast(this, "正在生成，请先停止");
            return;
        }
        String text = forced != null ? forced : input.getText().toString();
        text = text == null ? "" : text.trim();
        if (text.isEmpty()) return;
        hideKeyboard();
        if (conversationId <= 0) {
            conversationId = store.createConversation(Ui.titleFrom(text));
            settings.setLastConversation(conversationId);
        }
        Message user = new Message("user", text);
        user.conversationId = conversationId;
        user.createdAt = System.currentTimeMillis();
        user.id = store.addMessage(conversationId, "user", text, "", 0);
        MessageViewHolder h = new MessageViewHolder(user);
        messageList.addView(h.wrapper);
        holders.put(user.id, h);
        input.setText("");
        settings.setDraft("");
        updateEmpty();
        updateComposer();
        autoScroll = true;
        scrollToBottom();
        generateAssistant();
    }

    private void generateAssistant() {
        if (streaming) return;
        if (!settings.hasApiKey()) {
            promptDeepSeekKey();
            return;
        }
        if (conversationId <= 0) return;

        Message a = new Message("assistant", "");
        a.conversationId = conversationId;
        a.createdAt = System.currentTimeMillis();
        a.status = 1;
        a.searching = settings.isSearchEnabled();
        a.id = store.addMessage(conversationId, "assistant", "", "", 1);
        streaming = true;
        streamingMsg = a;
        streamingMsgId = a.id;
        streamContent = "";
        streamReasoning = "";
        streamStatus = "";
        streamUiScheduled = false;
        lastDbWrite = 0;
        streamingHolder = new MessageViewHolder(a);
        messageList.addView(streamingHolder.wrapper);
        holders.put(a.id, streamingHolder);
        updateEmpty();
        updateComposer();
        autoScroll = true;
        scrollToBottom();

        if (a.searching) {
            runWebSearchAndAnswer(a);
        } else {
            startChatStream(a, Prompts.chatSystem(settings));
        }
    }

    private void runWebSearchAndAnswer(Message a) {
        String question = store.lastUserText(conversationId);
        final long msgId = a.id;
        if (TextUtils.isEmpty(question)) {
            a.searching = false;
            startChatStream(a, Prompts.chatSystem(settings));
            return;
        }
        a.searchNote = "正在判断是否需要联网搜索…";
        MessageViewHolder holder = holders.get(a.id);
        if (holder != null) holder.bind(a, true);
        List<Message> recent = buildContext(msgId);
        App.IO.execute(() -> new DeepSeekClient().planSearch(settings, recent, question,
                (plan, error) -> App.MAIN.post(() -> {
                    if (!streaming || streamingMsgId != msgId) return;
                    if (error != null || plan == null) {
                        a.searching = false;
                        a.searchNote = "搜索判断失败，已直接回答";
                        MessageViewHolder h = holders.get(a.id);
                        if (h != null) h.bind(a, true);
                        if (error != null) Ui.toast(MainActivity.this, error);
                        startChatStream(a, Prompts.chatSystem(settings));
                        return;
                    }
                    if (!plan.shouldSearch) {
                        a.searching = false;
                        a.searchNote = "";
                        MessageViewHolder h = holders.get(a.id);
                        if (h != null) h.bind(a, true);
                        startChatStream(a, Prompts.chatSystem(settings));
                        return;
                    }
                    a.searchNote = "正在搜索：" + plan.query;
                    MessageViewHolder h = holders.get(a.id);
                    if (h != null) h.bind(a, true);
                    runOptimizedSearch(a, msgId, question, plan.query);
                })));
    }

    private void runOptimizedSearch(Message a, long msgId, String question, String query) {
        App.IO.execute(() -> new SearchClient().search(settings, query, question, 5,
                new SearchClient.Callback() {
                    @Override
                    public void onResults(List<SearchResult> results) {
                        App.MAIN.post(() -> {
                            if (!streaming || streamingMsgId != msgId) return;
                            a.searching = false;
                            a.sources = SearchResult.toJsonArray(results);
                            store.updateSources(a.id, a.sources);
                            if (results == null || results.isEmpty()) {
                                a.searchNote = "没有检索到相关网页";
                            } else {
                                a.searchNote = "";
                            }
                            MessageViewHolder h = holders.get(a.id);
                            if (h != null) h.bind(a, true);
                            startChatStream(a, Prompts.chatSystemWithSearch(settings, results));
                        });
                    }

                    @Override
                    public void onError(String message) {
                        App.MAIN.post(() -> {
                            if (!streaming || streamingMsgId != msgId) return;
                            a.searching = false;
                            a.searchNote = "搜索失败，改为直接回答";
                            MessageViewHolder h = holders.get(a.id);
                            if (h != null) h.bind(a, true);
                            Ui.toast(MainActivity.this, message);
                            startChatStream(a, Prompts.chatSystem(settings));
                        });
                    }
                }));
    }

    private void startChatStream(Message a, String systemPrompt) {
        if (!streaming || streamingMsgId != a.id) return;
        List<Message> context = buildContext(a.id);
        String model = settings.getModel();
        boolean thinking = settings.isThinking();
        activeClient = new DeepSeekClient();
        final long msgId = a.id;
        final DeepSeekClient client = activeClient;
        App.CHAT.execute(() -> {
            DeepSeekClient.StreamCallback callback = new DeepSeekClient.StreamCallback() {
                    @Override
                    public void onDelta(String contentSoFar, String reasoningSoFar) {
                        App.MAIN.post(() -> {
                            if (!streaming || streamingMsgId != msgId) return;
                            streamContent = contentSoFar;
                            streamReasoning = reasoningSoFar;
                            streamStatus = "";
                            if (!streamUiScheduled) {
                                streamUiScheduled = true;
                                App.MAIN.postDelayed(streamRender, 45);
                            }
                        });
                    }

                    @Override
                    public void onStatus(String status) {
                        App.MAIN.post(() -> {
                            if (!streaming || streamingMsgId != msgId) return;
                            streamStatus = status;
                            if (!streamUiScheduled) {
                                streamUiScheduled = true;
                                App.MAIN.postDelayed(streamRender, 45);
                            }
                        });
                    }

                    @Override
                    public void onDone(String content, String reasoning, String finishReason) {
                        App.MAIN.post(() -> finishStream(msgId, content, reasoning));
                    }

                    @Override
                    public void onError(String message) {
                        App.MAIN.post(() -> failStream(msgId, message));
                    }
                };
            client.streamWithLocalTools(settings, systemPrompt, context, model, thinking,
                    settings.isDeviceContextEnabled() ? new DeviceContextProvider(MainActivity.this) : null,
                    settings.isAdbAgentEnabled() ? new AdbShellClient() : null,
                    callback);
        });
    }

    private List<Message> buildContext(long placeholderId) {
        List<Message> all = store.messages(conversationId);
        List<Message> ctx = new ArrayList<>();
        int chars = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            Message m = all.get(i);
            if (m.id == placeholderId) continue;
            if (m.content == null || m.content.trim().isEmpty()) continue;
            int len = m.content.length();
            if (chars + len > 24000 && !ctx.isEmpty()) break;
            ctx.add(0, m);
            chars += len;
        }
        return ctx;
    }

    private void finishStream(long msgId, String content, String reasoning) {
        if (!streaming || streamingMsgId != msgId) return;
        App.MAIN.removeCallbacks(streamRender);
        streamUiScheduled = false;
        Message a = streamingMsg;
        String finalContent = content == null ? "" : content;
        String finalReasoning = reasoning == null ? "" : reasoning;
        if (a != null) {
            a.content = finalContent;
            a.reasoning = finalReasoning;
            a.status = TextUtils.isEmpty(finalContent) ? 2 : 0;
            store.updateMessage(a.id, a.content, a.reasoning, a.status);
            MessageViewHolder h = holders.get(a.id);
            if (h != null) h.bind(a, false);
        }
        streaming = false;
        streamingMsgId = -1;
        streamingMsg = null;
        streamingHolder = null;
        streamContent = "";
        streamReasoning = "";
        streamStatus = "";
        activeClient = null;
        updateComposer();
        if (autoScroll) scrollToBottom();
        if (a != null && a.status == 0 && settings.isTtsEnabled()) {
            speak(a.content);
        }
    }

    private void failStream(long msgId, String message) {
        if (!streaming || streamingMsgId != msgId) return;
        App.MAIN.removeCallbacks(streamRender);
        streamUiScheduled = false;
        Message a = streamingMsg;
        if (a != null) {
            a.content = streamContent;
            a.reasoning = streamReasoning;
            a.status = 2;
            store.updateMessage(a.id, a.content, a.reasoning, 2);
            MessageViewHolder h = holders.get(a.id);
            if (h != null) h.bind(a, false);
        }
        streaming = false;
        streamingMsgId = -1;
        streamingMsg = null;
        streamingHolder = null;
        streamStatus = "";
        activeClient = null;
        updateComposer();
        Ui.toast(this, message == null ? "生成失败，请重试" : message);
    }

    private void stopStreaming() {
        if (!streaming) return;
        DeepSeekClient c = activeClient;
        if (c != null) c.cancel();
        App.MAIN.removeCallbacks(streamRender);
        streamUiScheduled = false;
        if (streamingMsg != null) {
            streamingMsg.content = streamContent;
            streamingMsg.reasoning = streamReasoning;
            streamingMsg.status = 3;
            store.updateMessage(streamingMsg.id, streamContent, streamReasoning, 3);
            MessageViewHolder h = holders.get(streamingMsg.id);
            if (h != null) h.bind(streamingMsg, false);
        }
        streaming = false;
        streamingMsgId = -1;
        streamingMsg = null;
        streamingHolder = null;
        streamStatus = "";
        activeClient = null;
        updateComposer();
        Ui.toast(this, "已停止生成");
    }

    private void abortStream() {
        if (activeClient != null) activeClient.cancel();
        App.MAIN.removeCallbacks(streamRender);
        streamUiScheduled = false;
        if (streaming && streamingMsg != null) {
            streamingMsg.content = streamContent;
            streamingMsg.reasoning = streamReasoning;
            streamingMsg.status = 3;
            store.updateMessage(streamingMsg.id, streamContent, streamReasoning, 3);
        }
        streaming = false;
        streamingMsgId = -1;
        streamingMsg = null;
        streamingHolder = null;
        streamStatus = "";
        activeClient = null;
        updateComposer();
    }

    private void retryMessage(Message m) {
        if (m == null || m.isUser()) return;
        if (streaming) {
            Ui.toast(this, "请先停止当前生成");
            return;
        }
        store.deleteMessageAndAfter(conversationId, m.id);
        renderHistory();
        updateEmpty();
        autoScroll = true;
        generateAssistant();
    }

    private void editUserMessage(Message m) {
        if (m == null || !m.isUser()) return;
        Widgets.confirm(this, "编辑这条消息？", "发送时会替换这条消息以及它之后的对话。", "继续", () -> {
            store.deleteMessageAndAfter(conversationId, m.id);
            renderHistory();
            input.setText(m.content);
            input.setSelection(input.length());
            input.requestFocus();
            showKeyboard();
            updateComposer();
        });
    }

    private void deleteFromMessage(Message m) {
        if (m == null) return;
        Widgets.confirm(this, "删除这段对话？", "这条消息以及它之后的对话都会被删除，此操作无法撤销。", "删除", () -> {
            store.deleteMessageAndAfter(conversationId, m.id);
            renderHistory();
            updateEmpty();
        });
    }

    private void copyRenderedMessage(Message message, String renderedText) {
        String copy = renderedText == null ? "" : renderedText;
        if (copy.endsWith(" ▍")) copy = copy.substring(0, copy.length() - 2);
        if (TextUtils.isEmpty(copy)) copy = message.content;
        if (TextUtils.isEmpty(copy)) copy = message.reasoning;
        Ui.copy(this, copy);
    }

    private void showMessageActions(Message message, MessageViewHolder holder, TextView target) {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("自由复制", IconView.COPY));
        items.add(new Widgets.Item("复制整条", IconView.COPY));
        if (message.isAssistant() && !TextUtils.isEmpty(message.content)) {
            items.add(new Widgets.Item("朗读", IconView.SPEAKER));
            items.add(new Widgets.Item("重新生成", IconView.REFRESH));
        }
        if (message.isUser()) {
            items.add(new Widgets.Item("编辑重发", IconView.EDIT));
        }
        items.add(new Widgets.Item("删除", IconView.TRASH, Ui.ERROR, true));
        Widgets.showSheet(this, null, items, index -> {
            String action = items.get(index).label;
            if ("自由复制".equals(action)) {
                holder.enableFreeCopy(target);
                Ui.toast(this, "已开启自由复制，再次长按文字拖选");
            } else if ("复制整条".equals(action)) {
                copyRenderedMessage(message, holder.body.getText().toString());
            } else if ("朗读".equals(action)) {
                speak(message.content);
            } else if ("重新生成".equals(action)) {
                retryMessage(message);
            } else if ("编辑重发".equals(action)) {
                editUserMessage(message);
            } else if ("删除".equals(action)) {
                deleteFromMessage(message);
            }
        });
    }

    private void showSources(List<SearchResult> sources) {
        if (sources == null || sources.isEmpty()) return;
        List<Widgets.Item> items = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            SearchResult r = sources.get(i);
            String label = (i + 1) + ". " + Ui.oneLine(r.title, 24);
            items.add(new Widgets.Item(label, IconView.GLOBE));
        }
        Widgets.showSheet(this, "来源 · 点击复制链接", items, index -> {
            SearchResult r = sources.get(index);
            Ui.copy(this, TextUtils.isEmpty(r.url) ? r.title : r.url);
        });
    }

    private void promptDeepSeekKey() {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("填写 API Key", IconView.EDIT));
        items.add(new Widgets.Item("用手机配置", IconView.PHONE));
        Widgets.showSheet(this, "先连接 AI", items, index -> {
            if (index == 0) openSettings("deepseek");
            else openSettings("phone");
        });
    }

    private void startVoiceFlow() {
        if (!settings.hasApiKey()) {
            promptDeepSeekKey();
            return;
        }
        if (!hasAsrCredentials()) {
            promptAsrSetup();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoiceMode = 1;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        startVoiceRecording(false, false);
    }

    private void beginHoldVoice() {
        if (streaming) {
            Ui.toast(this, "正在生成，稍后再按住说话");
            return;
        }
        if (!settings.hasApiKey()) {
            promptDeepSeekKey();
            return;
        }
        if (!hasAsrCredentials()) {
            promptAsrSetup();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoiceMode = 2;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        startVoiceRecording(true, true);
    }

    private void promptAsrSetup() {
        List<Widgets.Item> items = new ArrayList<>();
        items.add(new Widgets.Item("填写语音识别 Key", IconView.EDIT));
        items.add(new Widgets.Item("用手机配置", IconView.PHONE));
        Widgets.showSheet(this, "语音识别还未配置", items, index -> openSettings("asr"));
    }

    private void startVoiceRecording(boolean autoSend, boolean holdUi) {
        if (holdUi && holdVoice == null) return;
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
        voiceBusy = false;
        holdUiMode = holdUi;
        voiceAutoSend = autoSend;
        final int session = ++voiceSession;
        boolean whisper = settings.isWhisperMode();
        if (holdUi) {
            hideKeyboard();
            holdVoice.show(whisper, settings.isHoldFastVoice());
        } else {
            voice.show(whisper);
        }
        recorder = new AudioRecorder(this, new AudioRecorder.Listener() {
            @Override
            public void onLevel(float level, long elapsedMs) {
                App.MAIN.post(() -> {
                    if (session != voiceSession) return;
                    if (holdUiMode) {
                        if (holdVoice.isShowing()) {
                            holdVoice.setLevel(level);
                            holdVoice.setTimer(elapsedMs);
                        }
                    } else if (voice.isShowing()) {
                        voice.setLevel(level);
                        voice.setTimer(elapsedMs);
                    }
                });
            }

            @Override
            public void onFinished(byte[] wav, long durationMs, boolean hadSpeech) {
                App.MAIN.post(() -> {
                    if (session != voiceSession) return;
                    handleVoiceFinished(wav, durationMs, hadSpeech);
                });
            }

            @Override
            public void onError(String message) {
                App.MAIN.post(() -> {
                    if (session != voiceSession) return;
                    showVoiceError(message);
                });
            }
        });
        boolean ok = recorder.start(whisper);
        if (!ok) {
            showVoiceError(recorder.getLastError());
            return;
        }
        voiceBusy = true;
        Ui.haptic(this, 18);
    }

    private void showVoiceError(String message) {
        voiceBusy = false;
        if (holdUiMode && holdVoice != null && holdVoice.isShowing()) {
            holdVoice.showError(message);
        } else if (voice != null && voice.isShowing()) {
            voice.showError(message);
        } else {
            Ui.toast(this, message == null ? "没有听清" : message);
        }
    }

    private void showVoiceTranscribing() {
        if (holdUiMode && holdVoice != null && holdVoice.isShowing()) {
            holdVoice.showTranscribing();
        } else if (voice != null && voice.isShowing()) {
            voice.showTranscribing();
        }
    }

    private boolean isVoiceUiShowing() {
        return (holdVoice != null && holdVoice.isShowing())
                || (voice != null && voice.isShowing());
    }

    private void stopVoiceRecording() {
        if (recorder == null || !voiceBusy) return;
        boolean recording = holdUiMode
                ? (holdVoice != null && holdVoice.isShowing())
                : voice.isRecording();
        if (!recording) return;
        showVoiceTranscribing();
        recorder.stop();
    }

    private void handleVoiceFinished(byte[] wav, long durationMs, boolean hadSpeech) {
        if (!isVoiceUiShowing()) return;
        if (wav == null || wav.length < 1000) {
            showVoiceError("录音太短，再说一次吧");
            return;
        }
        showVoiceTranscribing();
        final int session = voiceSession;
        final boolean autoSend = voiceAutoSend;
        App.IO.execute(() -> {
            AsrClient asr = new AsrClient();
            asr.transcribe(settings, wav, new AsrClient.Callback() {
                @Override
                public void onResult(String text) {
                    String subject = settings.getSubjectMode();
                    boolean subjectCorrection = !com.wrist.deepseek.core.Subject.AUTO.equals(subject)
                            && !com.wrist.deepseek.core.Subject.OFF.equals(subject);
                    boolean holdFast = autoSend && settings.isHoldFastVoice()
                            && !subjectCorrection;
                    String prepared = com.wrist.deepseek.core.MathSpeech.normalize(
                            text, subject);
                    String fixed = holdFast
                            ? prepared
                            : fixer.fix(settings, store.messages(conversationId), prepared);
                    App.MAIN.post(() -> applyVoiceText(fixed, session, autoSend));
                }

                @Override
                public void onError(String message) {
                    App.MAIN.post(() -> {
                        if (session != voiceSession) return;
                        showVoiceError(message);
                    });
                }
            });
        });
    }

    private void applyVoiceText(String text, int session, boolean autoSend) {
        if (session != voiceSession) return;
        voiceBusy = false;
        if (!isVoiceUiShowing()) return;
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) {
            showVoiceError("没有听清，再说一次吧");
            return;
        }
        if (holdVoice != null && holdVoice.isShowing()) holdVoice.hide();
        if (voice != null && voice.isShowing()) voice.hide();
        holdUiMode = false;
        voiceAutoSend = false;
        input.setText(clean);
        input.setSelection(input.length());
        input.clearFocus();
        updateComposer();
        autoScroll = true;
        scrollToBottom();
        Ui.haptic(this, 12);
        if (autoSend) {
            settings.setDraft("");
            sendMessage(null);
        } else {
            settings.setDraft(clean);
            Ui.toast(this, "已转写，点发送");
        }
    }

    private void cancelHoldCandidate() {
        holdCandidate = false;
        holdTriggered = false;
        App.MAIN.removeCallbacks(holdStartRunnable);
    }

    private void cancelVoice() {
        voiceSession++;
        App.MAIN.removeCallbacks(holdStartRunnable);
        holdCandidate = false;
        holdTriggered = false;
        if (recorder != null) {
            recorder.cancel();
            recorder = null;
        }
        voiceBusy = false;
        holdUiMode = false;
        voiceAutoSend = false;
        holdCancelArmed = false;
        if (voice != null && voice.isShowing()) voice.hide();
        if (holdVoice != null && holdVoice.isShowing()) holdVoice.hide();
        hideKeyboard();
    }

    private void retryVoice() {
        voiceSession++;
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
        voiceBusy = false;
        holdUiMode = false;
        voiceAutoSend = false;
        startVoiceRecording(false, false);
    }

    private boolean hasAsrCredentials() {
        if (settings.isDeepSeekAsr() && settings.hasDeepSeekKey()) return true;
        if (settings.hasAsrKey()) return true;
        String e = settings.getAsrEndpoint();
        return e.contains("127.0.0.1") || e.contains("192.168.") || e.contains("10.0.")
                || e.contains("://localhost");
    }

    private void showKeyboard() {
        input.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        }, 100);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            input.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    private boolean isAtBottom() {
        if (scrollView == null || messageList == null) return true;
        View child = scrollView.getChildAt(0);
        if (child == null) return true;
        return scrollView.getScrollY() + scrollView.getHeight() >= child.getHeight() - Ui.dp(this, 6);
    }

    private void scrollToBottom() {
        if (scrollView == null) return;
        scrollView.post(() -> {
            if (scrollView == null) return;
            View child = scrollView.getChildAt(0);
            if (child == null) return;
            int y = Math.max(0, child.getHeight() - scrollView.getHeight());
            // Do not use fullScroll(): it can move focus to the ScrollView and
            // immediately dismiss the keyboard while the user taps the input.
            scrollView.scrollTo(0, y);
        });
    }

    private void updateScrollDown() {
        if (scrollDown == null) return;
        scrollDown.setVisibility(!autoScroll && !isAtBottom() ? View.VISIBLE : View.GONE);
    }

    private RippleDrawable circleRipple(int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(color), null,
                Ui.round(Color.WHITE, radiusDp, this));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO) {
            int mode = pendingVoiceMode;
            pendingVoiceMode = 0;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (mode == 2) {
                    Ui.toast(this, "麦克风已允许，请再按住输入框说话");
                } else {
                    startVoiceRecording(false, false);
                }
            } else {
                Widgets.showInfo(this, "需要麦克风权限", "语音输入需要录音权限。请在系统设置中允许本应用使用麦克风。", "知道了");
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_HISTORY && resultCode == RESULT_OK && data != null) {
            long id = data.getLongExtra("conversation_id", -1);
            if (id == 0) newChat();
            else if (id > 0) loadConversation(id, true);
        } else if (requestCode == REQ_SETTINGS) {
            refreshWelcome();
            refreshTop();
            updateComposer();
            applyClockVisibility();
            showHoldHintOnce();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyClockVisibility();
        if (!streaming && conversationId > 0
                && !store.conversationExists(conversationId)) {
            startEmptySpace();
        }
        if (getWindow() != null) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        refreshWelcome();
        refreshTop();
    }

    @Override
    protected void onPause() {
        if (input != null) settings.setDraft(input.getText().toString());
        if (isVoiceUiShowing()) {
            cancelVoice();
        }
        if (tts != null) tts.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        App.MAIN.removeCallbacks(dotsTicker);
        App.MAIN.removeCallbacks(streamRender);
        App.MAIN.removeCallbacks(holdStartRunnable);
        App.MAIN.removeCallbacks(clockTicker);
        if (activeClient != null) activeClient.cancel();
        if (recorder != null) recorder.release();
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (isVoiceUiShowing()) {
            cancelVoice();
            return;
        }
        super.onBackPressed();
    }

    private class MessageViewHolder {
        final LinearLayout wrapper;
        final LinearLayout reasonBox;
        final TextView reasonHeader;
        final TextView reasonBody;
        final IconView chevron;
        final TextView body;
        TextView statusLine;
        TextView sourcesLine;
        Message message;
        boolean expanded;
        long thinkStarted;
        long thinkEnded;

        MessageViewHolder(Message m) {
            message = m;
            wrapper = new LinearLayout(MainActivity.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, Ui.dp(MainActivity.this, 5), 0, Ui.dp(MainActivity.this, 5));
            if (m.isUser()) {
                wrapper.setGravity(Gravity.END);
            } else {
                wrapper.setGravity(Gravity.START);
            }
            wrapper.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            reasonBox = new LinearLayout(MainActivity.this);
            reasonBox.setOrientation(LinearLayout.VERTICAL);
            reasonBox.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, MainActivity.this));
            reasonBox.setPadding(Ui.dp(MainActivity.this, 10), Ui.dp(MainActivity.this, 2),
                    Ui.dp(MainActivity.this, 10), Ui.dp(MainActivity.this, 2));
            reasonBox.setVisibility(View.GONE);

            LinearLayout head = new LinearLayout(MainActivity.this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setClickable(true);
            head.setMinimumHeight(Ui.dp(MainActivity.this, 22));
            IconView spark = new IconView(MainActivity.this, IconView.SPARK, Ui.ACCENT, 14);
            spark.setClickable(false);
            head.addView(spark);
            reasonHeader = Ui.mediumText(MainActivity.this, "深度思考", 12, Ui.MUTED);
            LinearLayout.LayoutParams rhlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            rhlp.leftMargin = Ui.dp(MainActivity.this, 6);
            head.addView(reasonHeader, rhlp);
            chevron = new IconView(MainActivity.this, IconView.CHEVRON_RIGHT, Ui.DIM, 14);
            chevron.setClickable(false);
            head.addView(chevron);
            head.setOnClickListener(v -> {
                expanded = !expanded;
                bind(message, message != null && message.status == 1);
            });
            reasonBox.addView(head);

            reasonBody = Ui.text(MainActivity.this, "", 12.5f, Ui.MUTED);
            reasonBody.setLineSpacing(Ui.dp(MainActivity.this, 3), 1);
            reasonBody.setPadding(0, Ui.dp(MainActivity.this, 4), 0, 0);
            reasonBody.setTextIsSelectable(false);
            reasonBody.setOnLongClickListener(v -> {
                if (message != null) showMessageActions(message, this, reasonBody);
                return true;
            });
            setMessageSelectionActions(reasonBody);
            reasonBody.setVisibility(View.GONE);
            reasonBox.addView(reasonBody);

            body = new TextView(MainActivity.this);
            body.setTextSize(15);
            body.setTextColor(Ui.TEXT);
            body.setTypeface(Ui.regular());
            body.setIncludeFontPadding(false);
            body.setLineSpacing(Ui.dp(MainActivity.this, 4.5f), 1);
            body.setTextIsSelectable(false);
            body.setOnLongClickListener(v -> {
                if (message != null) showMessageActions(message, this, body);
                return true;
            });
            setMessageSelectionActions(body);

            if (m.isUser()) {
                body.setMaxWidth(Ui.dp(MainActivity.this, 252));
                body.setBackground(Ui.bubble(Ui.USER_BUBBLE, MainActivity.this, true));
                body.setPadding(Ui.dp(MainActivity.this, 11), Ui.dp(MainActivity.this, 8),
                        Ui.dp(MainActivity.this, 11), Ui.dp(MainActivity.this, 8));
                body.setTextColor(Color.WHITE);
                wrapper.addView(body, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                statusLine = null;
                sourcesLine = null;
            } else {
                wrapper.addView(reasonBox);
                wrapper.addView(body, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                statusLine = Ui.text(MainActivity.this, "", 10.5f, Ui.DIM);
                statusLine.setPadding(0, Ui.dp(MainActivity.this, 5), 0, 0);
                statusLine.setVisibility(View.GONE);
                wrapper.addView(statusLine);

                sourcesLine = Ui.mediumText(MainActivity.this, "", 10.5f, Ui.BLUE_LIGHT);
                sourcesLine.setPadding(0, Ui.dp(MainActivity.this, 5), 0, 0);
                sourcesLine.setVisibility(View.GONE);
                sourcesLine.setClickable(true);
                wrapper.addView(sourcesLine);
            }
            bind(m, m.status == 1);
        }

        private void setMessageSelectionActions(TextView target) {
            target.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
                @Override
                public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                    if (message == null) return false;
                    menu.add(0, MENU_COPY_ALL, 10, "整条复制");
                    if (message.isAssistant() && !TextUtils.isEmpty(message.content)) {
                        menu.add(0, MENU_READ_MESSAGE, 20, "朗读");
                        menu.add(0, MENU_RETRY_MESSAGE, 30, "重新生成");
                    }
                    if (message.isUser()) {
                        menu.add(0, MENU_EDIT_MESSAGE, 40, "编辑重发");
                    }
                    menu.add(0, MENU_DELETE_MESSAGE, 50, "删除");
                    return true;
                }

                @Override
                public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                    return false;
                }

                @Override
                public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                    Message selectedMessage = message;
                    if (selectedMessage == null) return false;
                    int itemId = item.getItemId();
                    if (itemId == MENU_COPY_ALL) {
                        copyRenderedMessage(selectedMessage, body.getText().toString());
                    } else if (itemId == MENU_READ_MESSAGE) {
                        speak(selectedMessage.content);
                    } else if (itemId == MENU_RETRY_MESSAGE) {
                        retryMessage(selectedMessage);
                    } else if (itemId == MENU_EDIT_MESSAGE) {
                        editUserMessage(selectedMessage);
                    } else if (itemId == MENU_DELETE_MESSAGE) {
                        deleteFromMessage(selectedMessage);
                    } else {
                        return false;
                    }
                    mode.finish();
                    return true;
                }

                @Override
                public void onDestroyActionMode(ActionMode mode) {
                }
            });
        }

        void enableFreeCopy(TextView target) {
            target.setOnLongClickListener(null);
            target.setTextIsSelectable(true);
        }

        void bind(Message m, boolean isStreaming) {
            if (m == null) return;
            this.message = m;
            if (m.isUser()) {
                body.setText(m.content == null ? "" : m.content);
                return;
            }
            if (m.searching) {
                reasonBox.setVisibility(View.GONE);
                body.setTextColor(Ui.MUTED);
                body.setText(m.searchNote == null || m.searchNote.isEmpty()
                        ? "正在判断是否需要联网搜索…" : m.searchNote);
                statusLine.setVisibility(View.VISIBLE);
                statusLine.setTextColor(Ui.BLUE_LIGHT);
                statusLine.setText(m.searchNote == null || m.searchNote.isEmpty()
                        ? "智能联网搜索" : m.searchNote);
                statusLine.setOnClickListener(null);
                sourcesLine.setVisibility(View.GONE);
                return;
            }
            boolean hasReasoning = !TextUtils.isEmpty(m.reasoning);
            reasonBox.setVisibility(hasReasoning ? View.VISIBLE : View.GONE);
            if (hasReasoning) {
                if (m.status == 1) {
                    if (thinkStarted == 0) thinkStarted = System.currentTimeMillis();
                    reasonHeader.setText("深度思考中…");
                } else {
                    if (thinkEnded == 0) thinkEnded = System.currentTimeMillis();
                    long sec = thinkStarted > 0 ? Math.max(1, (thinkEnded - thinkStarted) / 1000) : 0;
                    reasonHeader.setText(sec > 0 ? "已深度思考 · " + sec + " 秒" : "已深度思考");
                }
                if (expanded) {
                    reasonBody.setText(Markdown.render(m.reasoning, MainActivity.this));
                    reasonBody.setVisibility(View.VISIBLE);
                } else {
                    reasonBody.setVisibility(View.GONE);
                }
                chevron.setIcon(expanded ? IconView.CHEVRON_DOWN : IconView.CHEVRON_RIGHT);
            }

            if (TextUtils.isEmpty(m.content)) {
                body.setTextColor(m.status == 2 ? Ui.ERROR : Ui.MUTED);
                if (m.status == 2) {
                    body.setText("生成失败");
                } else if (m.status == 3) {
                    body.setText("已停止");
                } else {
                    body.setText("正在思考" + dots());
                }
            } else {
                body.setTextColor(Ui.TEXT);
                boolean hasSearchSources = !SearchResult.listFromJson(m.sources).isEmpty();
                CharSequence rendered = Markdown.render(m.content, MainActivity.this, hasSearchSources);
                if (isStreaming) {
                    SpannableStringBuilder b = new SpannableStringBuilder(rendered);
                    int start = b.length();
                    b.append(" ▍");
                    b.setSpan(new ForegroundColorSpan(Ui.TEXT), start, b.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    body.setText(b);
                } else {
                    body.setText(rendered);
                }
            }

            if (m.status == 2) {
                statusLine.setVisibility(View.VISIBLE);
                statusLine.setTextColor(Ui.ERROR);
                statusLine.setText("生成中断 · 点此重试");
                statusLine.setOnClickListener(v -> {
                    if (message != null) retryMessage(message);
                });
            } else if (m.status == 3) {
                statusLine.setVisibility(View.VISIBLE);
                statusLine.setTextColor(Ui.DIM);
                statusLine.setText("已停止生成");
                statusLine.setOnClickListener(null);
            } else {
                statusLine.setVisibility(View.GONE);
            }

            java.util.List<SearchResult> sources = SearchResult.listFromJson(m.sources);
            if (!sources.isEmpty()) {
                sourcesLine.setVisibility(View.VISIBLE);
                sourcesLine.setTextColor(Ui.BLUE_LIGHT);
                sourcesLine.setText("来源 · " + sources.size() + " 个网页");
                sourcesLine.setOnClickListener(v -> showSources(sources));
            } else if (!TextUtils.isEmpty(m.searchNote)) {
                sourcesLine.setVisibility(View.VISIBLE);
                sourcesLine.setTextColor(Ui.DIM);
                sourcesLine.setText(m.searchNote);
                sourcesLine.setOnClickListener(null);
            } else {
                sourcesLine.setVisibility(View.GONE);
            }
        }

        private String dots() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < (dotPhase % 4); i++) b.append('·');
            return b.toString();
        }
    }
}
