package com.wrist.deepseek.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.wrist.deepseek.R;
import com.wrist.deepseek.util.Haptics;
import com.wrist.deepseek.util.Ui;

/**
 * 全屏输入界面：主界面点击输入框后打开，用于在手表上舒适地编辑长文本。
 * 确定后通过 {@link #setResult} 把文本回传给主界面。
 */
public class InputActivity extends ScaledActivity {
    private EditText etInput;
    private TextView tvInputCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_input);

        etInput = findViewById(R.id.etInput);
        tvInputCount = findViewById(R.id.tvInputCount);

        // 回填主界面传入的已有内容
        String initial = getIntent().getStringExtra("text");
        if (initial != null) {
            etInput.setText(initial);
            etInput.setSelection(etInput.length());
        }
        updateCount();

        Button btnCancel = findViewById(R.id.btnInputCancel);
        Button btnClear = findViewById(R.id.btnInputClear);
        Button btnOk = findViewById(R.id.btnInputOk);

        // 与主界面一致的圆角按钮样式
        btnCancel.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        btnClear.setBackground(Ui.ripple(0x1FFFFFFF, Ui.CONTROL_RADIUS, this));
        btnOk.setBackground(Ui.round(Ui.ACCENT, Ui.CONTROL_RADIUS, this));

        btnCancel.setOnClickListener(v -> {
            Haptics.soft(this);
            finish();
        });
        btnClear.setOnClickListener(v -> {
            etInput.setText("");
            etInput.setSelection(0);
            updateCount();
            Haptics.soft(this);
        });
        btnOk.setOnClickListener(v -> confirm());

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
    }

    private void updateCount() {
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
