package com.wrist.deepseek.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.wrist.deepseek.App;
import com.wrist.deepseek.core.DeepSeekClient;
import com.wrist.deepseek.core.DeepSeekClient.ModelOption;
import com.wrist.deepseek.core.Settings;
import com.wrist.deepseek.util.Ui;

import java.util.List;

final class ModelPickerPopup {
    private final Activity activity;
    private final Settings settings;
    private final Runnable onModelChanged;

    private PopupWindow popup;
    private LinearLayout items;
    private ScrollView listScroll;
    private View anchor;
    private LinearLayout panel;
    private int popupWidth;
    private int popupXOffset;
    private int requestGeneration;
    private int balanceGeneration;
    private TextView button;

    ModelPickerPopup(Activity activity, Settings settings, Runnable onModelChanged) {
        this.activity = activity;
        this.settings = settings;
        this.onModelChanged = onModelChanged;
    }

    TextView createButton() {
        button = Ui.mediumText(activity, settings.getModelDisplayName(), 10, Ui.TEXT);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setMaxWidth(Ui.dp(activity, 82));
        button.setPadding(Ui.dp(activity, 5), 0, Ui.dp(activity, 5), 0);
        button.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, activity));
        button.setClickable(true);
        button.setContentDescription("选择模型：" + settings.getModelDisplayName());
        button.setOnClickListener(v -> toggle(button));
        return button;
    }

    void toggle(View anchor) {
        if (popup != null && popup.isShowing()) {
            popup.dismiss();
            return;
        }
        show(anchor);
    }

    void refreshButton() {
        if (button == null) return;
        button.setText(settings.getModelDisplayName());
        button.setContentDescription("选择模型：" + settings.getModelDisplayName());
    }

    private void show(View anchorView) {
        anchor = anchorView;
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4),
                Ui.dp(activity, 4), Ui.dp(activity, 4));
        panel.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, activity));

        TextView heading = Ui.mediumText(activity,
                settings.getProviderName() + " · 选择模型", 11, Ui.MUTED);
        heading.setMaxLines(1);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setPadding(Ui.dp(activity, 9), Ui.dp(activity, 4),
                Ui.dp(activity, 9), Ui.dp(activity, 4));
        panel.addView(heading);

        listScroll = new ScrollView(activity);
        listScroll.setVerticalScrollBarEnabled(false);
        items = new LinearLayout(activity);
        items.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(items);
        panel.addView(listScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 42)));
        addInfo("正在拉取模型列表…");

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 32)));
        addIconAction(actions, IconView.GLOBE, "从云端拉取模型", this::loadModels);
        addIconAction(actions, IconView.EDIT, "手动填写模型 ID", this::manualInput);
        if (Settings.PROVIDER_DEEPSEEK.equals(settings.getProvider())) {
            addBalanceAction(actions);
        }

        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        popupWidth = Math.min(Ui.dp(activity, 260), screenWidth - Ui.dp(activity, 12));
        int[] anchorLocation = new int[2];
        anchor.getLocationOnScreen(anchorLocation);
        popupXOffset = Math.min(0, screenWidth - anchorLocation[0] - popupWidth
                - Ui.dp(activity, 6));
        PopupWindow current = new PopupWindow(panel, popupWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        current.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        current.setOutsideTouchable(true);
        current.setTouchable(true);
        current.setElevation(Ui.dp(activity, 5));
        current.setClippingEnabled(true);
        current.setOnDismissListener(() -> {
            if (popup == current) {
                popup = null;
                items = null;
                listScroll = null;
                anchor = null;
                panel = null;
                requestGeneration++;
                balanceGeneration++;
            }
        });
        popup = current;
        positionPopup(false);
        loadModels();
    }

    private void positionPopup(boolean update) {
        if (popup == null || anchor == null || panel == null) return;
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.48f);
        panel.measure(
                View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
        int measuredHeight = panel.getMeasuredHeight();
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
        boolean opensDown = location[1] + anchor.getHeight() / 2 < screenHeight / 2;
        int yOffset = opensDown ? Ui.dp(activity, 2)
                : -measuredHeight - anchor.getHeight() - Ui.dp(activity, 2);
        if (update && popup.isShowing()) {
            popup.update(anchor, popupXOffset, yOffset, popupWidth,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            popup.showAsDropDown(anchor, popupXOffset, yOffset, Gravity.START);
        }
    }

    private void loadModels() {
        if (popup == null || !popup.isShowing() || items == null) return;
        int request = ++requestGeneration;
        items.removeAllViews();
        setListHeightDp(42);
        addInfo(settings.hasApiKey() ? "正在拉取模型列表…" : "请先配置当前供应商的 API Key");
        positionPopup(true);
        if (!settings.hasApiKey()) return;

        PopupWindow currentPopup = popup;
        App.IO.execute(() -> new DeepSeekClient().fetchModels(settings, (models, error) ->
                App.MAIN.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()
                            || request != requestGeneration || popup != currentPopup
                            || !currentPopup.isShowing() || items == null) {
                        if (error != null && !activity.isFinishing()) {
                            Ui.toast(activity, "拉取模型失败：" + error);
                        }
                        return;
                    }
                    items.removeAllViews();
                    if (error != null) {
                        addInfo("拉取失败：" + error);
                    } else if (models.isEmpty()) {
                        addInfo("没有可用的对话模型");
                    } else {
                        setListHeightForCount(models.size());
                        for (ModelOption model : models) addModel(model);
                    }
                    positionPopup(true);
                })));
    }

    private void setListHeightForCount(int count) {
        int rowHeightDp = 44;
        int maxHeight = Math.max(Ui.dp(activity, rowHeightDp * 2),
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.40f));
        setListHeightPx(Math.min(Ui.dp(activity, count * rowHeightDp), maxHeight));
    }

    private void setListHeightDp(int heightDp) {
        setListHeightPx(Ui.dp(activity, heightDp));
    }

    private void setListHeightPx(int heightPx) {
        if (listScroll == null) return;
        ViewGroup.LayoutParams params = listScroll.getLayoutParams();
        if (params == null) return;
        params.height = heightPx;
        listScroll.setLayoutParams(params);
    }

    private void addInfo(String text) {
        if (items == null) return;
        TextView row = Ui.text(activity, text, 11, Ui.DIM);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(activity, 9), 0, Ui.dp(activity, 9), 0);
        row.setMaxLines(2);
        items.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 42)));
    }

    private void addModel(ModelOption model) {
        String displayName = model.name.equals(model.id)
                ? Settings.displayModelName(model.id) : model.name;
        boolean selected = model.id.equals(settings.getModel());
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(activity, 7), 0, Ui.dp(activity, 6), 0);
        row.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, activity));
        row.setClickable(true);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.mediumText(activity, displayName, 12, selected ? Ui.ACCENT : Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        if (!displayName.equals(model.id)) {
            TextView id = Ui.text(activity, model.id, 9, Ui.DIM);
            id.setSingleLine(true);
            id.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            labels.addView(id);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (selected) {
            row.addView(new IconView(activity, IconView.CHECK, Ui.ACCENT, 16),
                    new LinearLayout.LayoutParams(Ui.dp(activity, 18), Ui.dp(activity, 18)));
        }
        row.setOnClickListener(v -> {
            settings.setModel(model.id, displayName);
            refreshButton();
            if (onModelChanged != null) onModelChanged.run();
            dismiss();
            Ui.toast(activity, "已切换到 " + displayName);
        });
        items.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44)));
    }

    private void manualInput() {
        dismiss();
        Widgets.showInput(activity, "手动输入模型 ID", "例如 deepseek-flash",
                settings.getModel(), false, value -> {
                    if (TextUtils.isEmpty(value) || TextUtils.isEmpty(value.trim())) return;
                    String model = value.trim();
                    settings.setModel(model, Settings.displayModelName(model));
                    refreshButton();
                    if (onModelChanged != null) onModelChanged.run();
                });
    }

    private void addIconAction(LinearLayout container, int icon, String description,
                               Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER);
        row.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, activity));
        row.setClickable(true);
        IconView image = new IconView(activity, icon, Ui.MUTED, 18);
        row.addView(image, new LinearLayout.LayoutParams(Ui.dp(activity, 24),
                Ui.dp(activity, 24)));
        row.setContentDescription(description);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (container.getChildCount() > 0) rowParams.leftMargin = Ui.dp(activity, 4);
        container.addView(row, rowParams);
    }

    private void addBalanceAction(LinearLayout container) {
        TextView balance = Ui.mediumText(activity, "余额", 9, Ui.MUTED);
        balance.setSingleLine(true);
        balance.setEllipsize(TextUtils.TruncateAt.END);
        balance.setGravity(Gravity.CENTER);
        balance.setPadding(Ui.dp(activity, 2), 0, Ui.dp(activity, 2), 0);
        balance.setBackground(Ui.ripple(0x22FFFFFF, Ui.CONTROL_RADIUS, activity));
        balance.setClickable(true);
        balance.setContentDescription("查询 DeepSeek 账户余额");
        balance.setOnClickListener(v -> loadBalance(balance));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        params.leftMargin = Ui.dp(activity, 4);
        container.addView(balance, params);
    }

    private void loadBalance(TextView balanceView) {
        if (!settings.hasApiKey()) {
            Ui.toast(activity, "请先配置 DeepSeek API Key");
            return;
        }
        final PopupWindow currentPopup = popup;
        if (currentPopup == null || !currentPopup.isShowing()) return;
        final int request = ++balanceGeneration;
        balanceView.setText("查询中");
        balanceView.setContentDescription("正在查询 DeepSeek 账户余额");
        App.IO.execute(() -> new DeepSeekClient().fetchBalance(settings, (balances, error) ->
                App.MAIN.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()
                            || request != balanceGeneration || popup != currentPopup
                            || !currentPopup.isShowing()) return;
                    if (error != null) {
                        balanceView.setText("余额");
                        balanceView.setContentDescription("查询 DeepSeek 账户余额");
                        Ui.toast(activity, "余额查询失败：" + error);
                        return;
                    }
                    String fullBalance = TextUtils.join(" · ", balances);
                    balanceView.setText(shortBalance(balances.get(0)));
                    balanceView.setContentDescription("DeepSeek 账户余额：" + fullBalance);
                    if (balances.size() > 1) Ui.toast(activity, "DeepSeek 余额：" + fullBalance);
                })));
    }

    private String shortBalance(String balance) {
        if (balance.startsWith("CNY ")) return "¥" + balance.substring(4);
        if (balance.startsWith("USD ")) return "$" + balance.substring(4);
        return balance;
    }

    void dismiss() {
        if (popup != null) popup.dismiss();
    }
}
