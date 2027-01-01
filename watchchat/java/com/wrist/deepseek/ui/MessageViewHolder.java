package com.wrist.deepseek.ui;

import android.app.Activity;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.wrist.deepseek.core.Message;
import com.wrist.deepseek.core.SearchResult;
import com.wrist.deepseek.util.Markdown;
import com.wrist.deepseek.util.Ui;

import java.util.List;

/** 单条聊天消息视图：用户气泡、助手正文、深度思考折叠、来源与状态行。 */
public class MessageViewHolder {
    private static final int COPY_ALL = 0x4B0101;
    private static final int READ_MESSAGE = 0x4B0102;
    private static final int RETRY_MESSAGE = 0x4B0103;
    private static final int EDIT_MESSAGE = 0x4B0104;
    private static final int DELETE_MESSAGE = 0x4B0105;

    private final Activity host;
    private final Host ops;

    /** 由主界面实现的消息操作回调。 */
    public interface Host {
        void showMessageActions(Message message, MessageViewHolder holder, TextView target);

        void copyRenderedMessage(Message message, String renderedText);

        void speak(String text);

        void retryMessage(Message message);

        void editUserMessage(Message message);

        void deleteFromMessage(Message message);

        void showSources(View anchor, List<SearchResult> sources);

        int dotPhase();
    }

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

        MessageViewHolder(Message m, Activity activity) {
            this.host = activity;
            this.ops = (Host) activity;
            message = m;
            wrapper = new LinearLayout(host);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, Ui.dp(host, 5), 0, Ui.dp(host, 5));
            if (m.isUser()) {
                wrapper.setGravity(Gravity.END);
            } else {
                wrapper.setGravity(Gravity.START);
            }
            wrapper.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            reasonBox = new LinearLayout(host);
            reasonBox.setOrientation(LinearLayout.VERTICAL);
            reasonBox.setBackground(Ui.roundStroke(Color.BLACK, Ui.CONTROL_RADIUS, Ui.BORDER, 1, host));
            reasonBox.setPadding(Ui.dp(host, 10), Ui.dp(host, 2),
                    Ui.dp(host, 10), Ui.dp(host, 2));
            reasonBox.setVisibility(View.GONE);

            LinearLayout head = new LinearLayout(host);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setClickable(true);
            head.setMinimumHeight(Ui.dp(host, 22));
            IconView spark = new IconView(host, IconView.SPARK, Ui.ACCENT, 14);
            spark.setClickable(false);
            head.addView(spark);
            reasonHeader = Ui.mediumText(host, "深度思考", 12, Ui.MUTED);
            LinearLayout.LayoutParams rhlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            rhlp.leftMargin = Ui.dp(host, 6);
            head.addView(reasonHeader, rhlp);
            chevron = new IconView(host, IconView.CHEVRON_RIGHT, Ui.DIM, 14);
            chevron.setClickable(false);
            head.addView(chevron);
            head.setOnClickListener(v -> {
                expanded = !expanded;
                bind(message, message != null && message.status == 1);
            });
            reasonBox.addView(head);

            reasonBody = Ui.text(host, "", 12.5f, Ui.MUTED);
            reasonBody.setLineSpacing(Ui.dp(host, 3), 1);
            reasonBody.setPadding(0, Ui.dp(host, 4), 0, 0);
            reasonBody.setTextIsSelectable(false);
            reasonBody.setOnLongClickListener(v -> {
                if (message != null) ops.showMessageActions(message, this, reasonBody);
                return true;
            });
            setMessageSelectionActions(reasonBody);
            reasonBody.setVisibility(View.GONE);
            reasonBox.addView(reasonBody);

            body = new TextView(host);
            body.setTextSize(15);
            body.setTextColor(Ui.TEXT);
            body.setTypeface(Ui.regular());
            body.setIncludeFontPadding(false);
            body.setLineSpacing(Ui.dp(host, 4.5f), 1);
            body.setTextIsSelectable(false);
            body.setOnLongClickListener(v -> {
                if (message != null) ops.showMessageActions(message, this, body);
                return true;
            });
            setMessageSelectionActions(body);

            if (m.isUser()) {
                body.setMaxWidth(Ui.dp(host, 252));
                body.setBackground(Ui.bubble(Ui.USER_BUBBLE, host, true));
                body.setPadding(Ui.dp(host, 11), Ui.dp(host, 8),
                        Ui.dp(host, 11), Ui.dp(host, 8));
                body.setTextColor(Color.WHITE);
                wrapper.addView(body, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                statusLine = null;
                sourcesLine = null;
            } else {
                wrapper.addView(reasonBox);
                wrapper.addView(body, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                statusLine = Ui.text(host, "", 10.5f, Ui.DIM);
                statusLine.setPadding(0, Ui.dp(host, 5), 0, 0);
                statusLine.setVisibility(View.GONE);
                wrapper.addView(statusLine);

                sourcesLine = Ui.mediumText(host, "", 10.5f, Ui.BLUE_LIGHT);
                sourcesLine.setPadding(0, Ui.dp(host, 5), 0, 0);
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
                    menu.add(0, COPY_ALL, 10, "整条复制");
                    if (message.isAssistant() && !TextUtils.isEmpty(message.content)) {
                        menu.add(0, READ_MESSAGE, 20, "朗读");
                        menu.add(0, RETRY_MESSAGE, 30, "重新生成");
                    }
                    if (message.isUser()) {
                        menu.add(0, EDIT_MESSAGE, 40, "编辑重发");
                    }
                    menu.add(0, DELETE_MESSAGE, 50, "删除");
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
                    if (itemId == COPY_ALL) {
                        ops.copyRenderedMessage(selectedMessage, body.getText().toString());
                    } else if (itemId == READ_MESSAGE) {
                        ops.speak(selectedMessage.content);
                    } else if (itemId == RETRY_MESSAGE) {
                        ops.retryMessage(selectedMessage);
                    } else if (itemId == EDIT_MESSAGE) {
                        ops.editUserMessage(selectedMessage);
                    } else if (itemId == DELETE_MESSAGE) {
                        ops.deleteFromMessage(selectedMessage);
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
                    reasonBody.setText(Markdown.render(m.reasoning, host));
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
                CharSequence rendered = Markdown.render(m.content, host, hasSearchSources);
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
                    if (message != null) ops.retryMessage(message);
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
                sourcesLine.setOnClickListener(v -> ops.showSources(v, sources));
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
            for (int i = 0; i < (ops.dotPhase() % 4); i++) b.append('·');
            return b.toString();
        }
    }
