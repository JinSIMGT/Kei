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

import com.wrist.deepseek.util.Haptics;
import com.wrist.deepseek.util.Ui;

/**
 * 全屏输入界面：主界面点击输入框后打开，用于在手表上舒适地编辑长文本。
 *
 * 结构严格按设计：
 *   顶栏  —— 取消 | 编辑消息 | 清空
 *   中间  —— 多行可滚动 EditText，占满剩余高度
 *   底栏  —— 字数提示 | 确定
 * 配色与全应用一致（黑底 #000、细描边 #454545、5dp 圆角、13sp 正文、灰色提示）。
 */
public class InputActivity extends ScaledActivity {
    private EditText etInput;
    private TextView tvInputCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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

        // ── Top Bar：取消 | 编辑消息 | 清空 ──
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Ui.SURFACE);
        topBar.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 45)));

        TextView cancel = Ui.mediumText(this, "取消", 12, Ui.TEXT);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        cancel.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        cancel.setClickable(true);
        cancel.setContentDescription("取消");
        cancel.setOnClickListener(v -> {
            Haptics.soft(this);
            finish();
        });
        topBar.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34)));

        TextView title = Ui.mediumText(this, "编辑消息", 16, Ui.TEXT);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        topBar.addView(title, tlp);

        TextView clear = Ui.mediumText(this, "清空", 12, Ui.MUTED);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        clear.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        clear.setClickable(true);
        clear.setContentDescription("清空");
        clear.setOnClickListener(v -> {
            etInput.setText("");
            etInput.setSelection(0);
            updateCount();
            Haptics.soft(this);
        });
        topBar.addView(clear, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34)));

        // ── 可多行、全屏编辑区 ──
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 8));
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
        etInput.setPadding(Ui.dp(this, 10), Ui.dp(this, 10),
                Ui.dp(this, 10), Ui.dp(this, 10));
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
            }
        });
        etInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                confirm();
                return true;
            }
            return false;
        });

        // ── Bottom Bar：字数提示 | 确定 ──
        View divider = new View(this);
        divider.setBackgroundColor(Ui.BORDER);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(Ui.SURFACE);
        bottomBar.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvInputCount = Ui.text(this, "", 10, Ui.DIM);
        tvInputCount.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bottomBar.addView(tvInputCount, clp);

        TextView ok = Ui.mediumText(this, "确定", 13, Ui.TEXT);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        ok.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        ok.setClickable(true);
        ok.setContentDescription("确定");
        ok.setOnClickListener(v -> confirm());
        bottomBar.addView(ok, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34)));

        updateCount();

        setContentView(root);
        root.requestApplyInsets();
    }

    private void updateCount() {
        if (tvInputCount == null || etInput == null) return;
        int n = etInput.length();
        tvInputCount.setText(n > 0
                ? "已输入 " + n + " 字 · 输完按返回键收起键盘"
                : "输完按返回键收起键盘");
    }

    private void confirm() {
        Intent data = new Intent();
        data.putExtra("text", etInput.getText().toString());
        setResult(RESULT_OK, data);
        Haptics.soft(this);
        finish();
    }

    @Override
    public void onBackPressed() {
        // 先收起软键盘，键盘收起后再按返回才退出页面
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && imm.hideSoftInputFromWindow(etInput.getWindowToken(), 0)) {
            return;
        }
        super.onBackPressed();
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
