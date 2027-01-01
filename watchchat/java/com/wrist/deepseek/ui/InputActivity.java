package com.wrist.deepseek.ui;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.wrist.deepseek.core.Settings;
import com.wrist.deepseek.util.Haptics;
import com.wrist.deepseek.util.Ui;

/**
 * 全屏输入界面：主界面点击输入框后打开，用于在手表上舒适地编辑长文本。
 *
 * 结构与主聊天界面保持一致：
 *   顶栏 —— 返回 | 编辑消息 | 清空（30dp 高，11sp 文字，ripple 0x22FFFFFF）
 *   中间 —— 多行可滚动 EditText，细描边圆角，占满剩余高度
 *   底栏 —— 字数提示（返回键确认并回传）
 * 配色与全应用一致（黑底 #000、细描边 #454545、5dp 圆角）。
 */
public class InputActivity extends ScaledActivity {
    private EditText etInput;
    private TextView tvInputCount;
    private Settings settings;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new Settings(this);
        setupWindow();
        buildUi();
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

        // ── 顶栏：返回 | 编辑消息 | 清空（与主聊天界面顶栏同款）──
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Ui.SURFACE);
        topBar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 2), 0);
        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 30)));

        TextView back = topButton("返回");
        back.setContentDescription("返回");
        back.setOnClickListener(v -> confirm());
        topBar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 26)));

        TextView title = Ui.mediumText(this, "编辑消息", 13, Ui.TEXT);
        title.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.leftMargin = Ui.dp(this, 4);
        topBar.addView(title, tlp);

        TextView clear = topButton("清空");
        clear.setContentDescription("清空");
        clear.setOnClickListener(v -> {
            etInput.setText("");
            etInput.setSelection(0);
            updateCount();
            persistDraft();
            Haptics.soft(this);
        });
        topBar.addView(clear, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 26)));

        // ── 可多行、全屏编辑区 ──
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        etInput = new EditText(this);
        etInput.setHint("输入要发送的内容…");
        etInput.setHintTextColor(Ui.DIM);
        etInput.setTextColor(Ui.TEXT);
        etInput.setTextSize(15f);
        etInput.setTypeface(Ui.regular());
        etInput.setIncludeFontPadding(false);
        etInput.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS,
                Ui.BORDER, 1, this));
        etInput.setPadding(Ui.dp(this, 8), Ui.dp(this, 8),
                Ui.dp(this, 8), Ui.dp(this, 8));
        etInput.setGravity(Gravity.START | Gravity.TOP);
        etInput.setSingleLine(false);
        etInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        etInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etInput.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET);
        etInput.setVerticalScrollBarEnabled(true);
        etInput.setContentDescription("输入要发送的内容");
        content.addView(etInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        String initial = getIntent().getStringExtra("text");
        if (initial != null) {
            etInput.setText(initial);
            etInput.setSelection(etInput.length());
        }

        etInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateCount();
                persistDraft();
            }
        });
        etInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                confirm();
                return true;
            }
            return false;
        });

        // ── 底栏：仅字数提示（按返回键确认并回传）──
        View divider = new View(this);
        divider.setBackgroundColor(Ui.BORDER);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(Ui.SURFACE);
        bottomBar.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvInputCount = Ui.text(this, "", 13, Ui.MUTED);
        tvInputCount.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bottomBar.addView(tvInputCount, clp);

        // 发送按钮：与主界面右下角发送键同款（IconView.SEND，36x34dp，亮色底黑图标）
        IconView send = new IconView(this, IconView.SEND, Color.BLACK, 20);
        send.setContentDescription("发送");
        send.setBackground(Ui.round(Ui.ACCENT, Ui.CONTROL_RADIUS, this));
        send.setColor(Color.BLACK);
        send.setOnClickListener(v -> confirm());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                Ui.dp(this, 36), Ui.dp(this, 34));
        slp.leftMargin = Ui.dp(this, 6);
        bottomBar.addView(send, slp);

        updateCount();

        setContentView(root);
        root.requestApplyInsets();
    }

    /** 与主聊天界面顶栏按钮一致的样式：11sp 文字 + ripple。 */
    private TextView topButton(String text) {
        TextView button = Ui.text(this, text, 11, Ui.TEXT);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, this));
        button.setClickable(true);
        button.setContentDescription(text);
        return button;
    }

    private void updateCount() {
        if (tvInputCount == null || etInput == null) return;
        int n = etInput.length();
        tvInputCount.setText(n > 0
                ? "已输入 " + n + " 字 · 返回即保存"
                : "输入完点返回保存");
    }

    private void confirm() {
        persistDraft();
        Intent data = new Intent();
        data.putExtra("text", etInput.getText().toString());
        setResult(RESULT_OK, data);
        Haptics.soft(this);
        finish();
    }

    /** 编辑过程中即时保存草稿，避免进程被杀时内容丢失。 */
    private void persistDraft() {
        if (settings != null && etInput != null) {
            settings.setDraft(etInput.getText().toString());
        }
    }

    @Override
    public void onBackPressed() {
        confirm();
    }

    @Override
    protected void onPause() {
        persistDraft();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 打开页面自动弹出键盘，方便直接输入
        etInput.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(etInput, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }
}
