package com.cybrdelic.antigravity;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.animation.LinearInterpolator;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Antigravity UI building blocks: frameless icon buttons, inline activity disclosure trees,
 * media thumbnails, status badges, context bars, checklists, interactive ask_question cards,
 * artifact cards, and diff summaries.
 */
final class UiWidgets {
    interface ToolClickListener {
        void onToolClick(Models.ToolCallItem tool);
    }

    interface StepActionListener {
        void onMediaClick(List<Models.MediaItem> gallery, int index);
        void onSubagentClick(String subagentConvId, String title);
        default void onInspectSubagent(Models.SubagentItem subagent) {
            if (subagent != null && subagent.id != null && !subagent.id.isEmpty()) {
                onSubagentClick(subagent.id, subagent.role != null ? subagent.role : subagent.id);
            }
        }
        default void onTaskLogClick(String taskId, String title) {}
    }

    interface ArtifactClickListener {
        void onOpenArtifact(Models.ArtifactMeta artifact);
        void onProceedPlan(Models.ArtifactMeta artifact);
        default void onRequestChangesPlan(Models.ArtifactMeta artifact) {}
    }

    interface ActionCallback {
        void onComplete(boolean success, String message);
    }

    interface QuestionSubmitListener {
        void onSubmitAnswer(String formattedAnswer, Map<String, List<String>> answers, ActionCallback callback);
    }

    interface PermissionActionListener {
        void onResolvePermission(String requestId, String optionId, boolean cancelled,
                                 Map<String, List<String>> answers, ActionCallback callback);
    }

    interface QuoteClickListener {
        void onQuote(String label, String text);
    }

    private static final ExecutorService THUMB_EXEC = Executors.newFixedThreadPool(3);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private UiWidgets() {}

    static TextView text(Context ctx, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) Typography.styleMedium(tv);
        else Typography.styleBody(tv);
        return tv;
    }

    static TextView boldText(Context ctx, String s, float sp, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        Typography.styleTitle(tv);
        return tv;
    }

    private static String defaultContentDescForIcon(String iconName) {
        if (iconName == null) return "Action";
        switch (iconName) {
            case "back": return "Back";
            case "close": return "Close";
            case "search": return "Search";
            case "settings": return "Settings";
            case "overview": return "Conversation overview";
            case "plus": return "More actions";
            case "mic": return "Voice input";
            case "copy": return "Copy";
            case "quote": return "Quote";
            case "refresh": return "Refresh";
            case "attach": return "Attach file";
            case "more": return "More options";
            case "chevron_up": return "Previous";
            case "chevron_down": return "Next";
            case "chevron_left": return "Back";
            case "chevron_right": return "Open";
            case "download": return "Save";
            case "share": return "Share";
            case "trash": return "Delete";
            case "edit": return "Edit";
            case "sliders": return "Options";
            case "bolt": return "YOLO mode";
            case "list": return "Jump to turn";
            case "switch_arrows": return "Switch conversation";
            default: return iconName.replace('_', ' ');
        }
    }

    static FrameLayout framelessIconBtn(Context ctx, Theme theme, String iconName, int tint,
                                        int sizeDp, int boxDp, View.OnClickListener onClick) {
        return framelessIconBtn(ctx, theme, iconName, tint, sizeDp, boxDp, defaultContentDescForIcon(iconName), onClick);
    }

    static FrameLayout framelessIconBtn(Context ctx, Theme theme, String iconName, int tint,
                                        int sizeDp, int boxDp, String contentDesc, View.OnClickListener onClick) {
        FrameLayout f = new FrameLayout(ctx);
        f.setClickable(true);
        if (contentDesc != null && !contentDesc.isEmpty()) f.setContentDescription(contentDesc);
        f.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, Theme.dp(ctx, 10)));
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, tint).size(Theme.dp(ctx, sizeDp)));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv, new FrameLayout.LayoutParams(Theme.dp(ctx, sizeDp), Theme.dp(ctx, sizeDp), Gravity.CENTER));
        f.setOnClickListener(onClick);
        Spring.attachPressSpring(f, 0.90f);
        f.setLayoutParams(new LinearLayout.LayoutParams(Theme.dp(ctx, boxDp), Theme.dp(ctx, boxDp)));
        return f;
    }

    static View hairline(Context ctx, Theme theme, int insetHorizontalDp) {
        View v = new View(ctx);
        v.setBackgroundColor(Theme.withAlpha(theme.INK, theme.lightMode ? 16 : 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(ctx, 0.7f)));
        if (insetHorizontalDp > 0) {
            int px = Theme.dp(ctx, insetHorizontalDp);
            lp.leftMargin = px;
            lp.rightMargin = px;
        }
        v.setLayoutParams(lp);
        return v;
    }

    static View fileExtensionBadge(Context ctx, String fileName, Theme theme) {
        String tag = MarkdownRenderer.detectFileBadge(fileName);
        if (tag == null) tag = "\u25A1";
        TextView tv = boldText(ctx, tag, 9.5f, MarkdownRenderer.badgeColorFor(tag, theme));
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(Theme.dp(ctx, 18));
        return tv;
    }

    static SpannableStringBuilder highlightQuery(String fullText, String query, Theme theme) {
        SpannableStringBuilder ssb = new SpannableStringBuilder(fullText != null ? fullText : "");
        if (query == null || query.trim().isEmpty() || fullText == null) return ssb;
        String low = fullText.toLowerCase(Locale.US);
        String q = query.trim().toLowerCase(Locale.US);
        int idx = 0;
        while ((idx = low.indexOf(q, idx)) >= 0) {
            ssb.setSpan(new ForegroundColorSpan(theme.BLUE_TEXT), idx, idx + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new StyleSpan(Typeface.BOLD), idx, idx + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            idx += q.length();
        }
        return ssb;
    }

    static View buildStatusBadge(Context ctx, Theme theme, String derivedState, String statusLabel) {
        String ds = derivedState != null ? derivedState : "idle";
        String lbl = (statusLabel != null && !statusLabel.isEmpty()) ? statusLabel : "Idle";
        int dotColor = theme.FAINT;
        int fg = theme.MUTED;
        int bg = theme.SURFACE;
        if ("running".equals(ds)) {
            dotColor = theme.GREEN;
            fg = theme.GREEN;
            bg = theme.GREEN_BG;
        } else if ("stopping".equals(ds)) {
            dotColor = theme.AMBER;
            fg = theme.AMBER;
            bg = theme.AMBER_BG;
        } else if ("stopped".equals(ds)) {
            dotColor = theme.STOPPED;
            fg = theme.STOPPED;
            bg = theme.STOPPED_BG;
        } else if ("waiting_input".equals(ds) || "waiting_question".equals(ds)) {
            dotColor = theme.BLUE_TEXT;
            fg = theme.BLUE_TEXT;
            bg = theme.BLUE_SUBTLE;
        } else if ("waiting_permission".equals(ds)) {
            dotColor = theme.AMBER;
            fg = theme.AMBER;
            bg = theme.AMBER_BG;
        } else if ("error".equals(ds)) {
            dotColor = theme.RED;
            fg = theme.RED;
            bg = theme.RED_BG;
        } else if ("completed".equals(ds)) {
            dotColor = theme.FAINT;
            fg = theme.MUTED;
            bg = theme.SURFACE_ALT;
        }

        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 2), Theme.dp(ctx, 7), Theme.dp(ctx, 2));
        pill.setBackground(Theme.rect(bg, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));

        if ("stopped".equals(ds)) {
            ImageView si = new ImageView(ctx);
            si.setImageDrawable(new AgIcons("stop_circle", dotColor).size(Theme.dp(ctx, 10)));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 10), Theme.dp(ctx, 10));
            sLp.rightMargin = Theme.dp(ctx, 4);
            pill.addView(si, sLp);
        } else {
            View dot = new View(ctx);
            dot.setBackground(Theme.circle(dotColor, Color.TRANSPARENT, 0));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 5), Theme.dp(ctx, 5));
            dLp.rightMargin = Theme.dp(ctx, 5);
            pill.addView(dot, dLp);
        }

        TextView tv = text(ctx, lbl, 10.5f, fg, true);
        tv.setSingleLine(true);
        pill.addView(tv);
        return pill;
    }

    static View buildContextMeterBar(Context ctx, Theme theme, double pct) {
        double clamped = Math.max(0.0, Math.min(100.0, pct));
        FrameLayout track = new FrameLayout(ctx);
        track.setBackground(Theme.rect(Theme.withAlpha(theme.INK, 18), Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        int fillColor = clamped >= 90.0 ? theme.RED : (clamped >= 75.0 ? theme.AMBER : theme.BLUE);
        View fill = new View(ctx);
        fill.setBackground(Theme.rect(fillColor, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        final Runnable applyWidth = () -> {
            int w = track.getWidth();
            if (w > 0) {
                int fw = Math.max(clamped > 0.5 ? Theme.dp(ctx, 3) : 0, (int) Math.round(w * (clamped / 100.0)));
                Spring.springWidth(fill, fw, 520f, 34f);
            }
        };
        track.post(() -> {
            if (track.getWidth() > 0) {
                applyWidth.run();
            } else {
                track.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                        if (r - l > 0) {
                            v.removeOnLayoutChangeListener(this);
                            applyWidth.run();
                        }
                    }
                });
            }
        });
        track.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        return track;
    }

    /** Flush edge-to-edge liquid-glass progress hairline & live working beam for the chat top bar. */
    static final class HeaderProgressLine extends View {
        private final Theme theme;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix fillMatrix = new android.graphics.Matrix();
        private final android.graphics.Matrix shimmerMatrix = new android.graphics.Matrix();
        private LinearGradient cachedFillShader;
        private int cachedFillBaseCol = 0;
        private float cachedFillW = -1f;
        private LinearGradient cachedShimmerShader;
        private float cachedShimmerSpan = -1f;
        private double targetPct = 0.0;
        private double currentPct = 0.0;
        private boolean working = false;
        private boolean paused = false;
        private float shimmerPhase = 0f;
        private ValueAnimator shimmerAnim;
        private ValueAnimator pctAnim;

        HeaderProgressLine(Context ctx, Theme theme) {
            super(ctx);
            this.theme = theme;
        }

        void setPaused(boolean p) {
            if (paused == p) return;
            paused = p;
            syncShimmerState();
        }

        void setState(double pct, boolean isWorking) {
            double clamped = Math.max(0.0, Math.min(100.0, pct));
            boolean pctChanged = Math.abs(clamped - targetPct) > 0.1;
            targetPct = clamped;
            if (pctChanged) {
                if (pctAnim != null) pctAnim.cancel();
                final double start = currentPct;
                pctAnim = ValueAnimator.ofFloat(0f, 1f);
                pctAnim.setDuration(320L);
                pctAnim.addUpdateListener(a -> {
                    float f = (Float) a.getAnimatedValue();
                    currentPct = start + (targetPct - start) * f;
                    invalidate();
                });
                pctAnim.start();
            }
            if (working != isWorking) {
                working = isWorking;
                syncShimmerState();
                invalidate();
            } else {
                syncShimmerState();
            }
        }

        private void syncShimmerState() {
            boolean shouldRun = working && !paused && isAttachedToWindow()
                && getWindowVisibility() == View.VISIBLE && isShown();
            if (shouldRun) {
                if (shimmerAnim == null || !shimmerAnim.isRunning()) startShimmer();
            } else {
                stopShimmer();
            }
        }

        private void startShimmer() {
            if (shimmerAnim != null) shimmerAnim.cancel();
            shimmerAnim = ValueAnimator.ofFloat(0f, 1f);
            shimmerAnim.setDuration(1350L);
            shimmerAnim.setRepeatCount(ValueAnimator.INFINITE);
            shimmerAnim.setInterpolator(new LinearInterpolator());
            shimmerAnim.addUpdateListener(a -> {
                shimmerPhase = (Float) a.getAnimatedValue();
                invalidate();
            });
            shimmerAnim.start();
        }

        private void stopShimmer() {
            if (shimmerAnim != null) {
                shimmerAnim.cancel();
                shimmerAnim = null;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            syncShimmerState();
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            syncShimmerState();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            syncShimmerState();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopShimmer();
            if (pctAnim != null) {
                pctAnim.cancel();
                pctAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            trackPaint.setColor(Theme.withAlpha(theme.INK, theme.lightMode ? 16 : 18));
            canvas.drawRect(0f, 0f, w, h, trackPaint);

            if (currentPct > 0.4) {
                int baseCol = currentPct >= 90.0 ? theme.RED : (currentPct >= 75.0 ? theme.AMBER : theme.BLUE);
                float fillW = Math.max(h * 2f, (float) (w * (currentPct / 100.0)));
                if (cachedFillShader == null || cachedFillBaseCol != baseCol) {
                    cachedFillBaseCol = baseCol;
                    int c0 = Theme.withAlpha(baseCol, theme.lightMode ? 48 : 42);
                    int c1 = Theme.withAlpha(baseCol, theme.lightMode ? 190 : 182);
                    int c2 = Theme.withAlpha(baseCol, 0);
                    cachedFillShader = new LinearGradient(0f, 0f, 1f, 0f,
                        new int[]{c0, c1, c2},
                        new float[]{0f, 0.86f, 1f}, Shader.TileMode.CLAMP);
                    fillPaint.setShader(cachedFillShader);
                    cachedFillW = -1f;
                }
                if (Math.abs(fillW - cachedFillW) > 0.5f) {
                    cachedFillW = fillW;
                    fillMatrix.setScale(fillW, 1f);
                    cachedFillShader.setLocalMatrix(fillMatrix);
                }
                canvas.drawRect(0f, 0f, fillW, h, fillPaint);
            }

            if (working) {
                int beamCol = theme.GREEN;
                float span = Math.max(w * 0.34f, 120f);
                if (cachedShimmerShader == null || Math.abs(span - cachedShimmerSpan) > 1f) {
                    cachedShimmerSpan = span;
                    cachedShimmerShader = new LinearGradient(0f, 0f, span, 0f,
                        new int[]{
                            Theme.withAlpha(beamCol, 0),
                            Theme.withAlpha(beamCol, theme.lightMode ? 205 : 225),
                            Theme.withAlpha(theme.INK, theme.lightMode ? 160 : 190),
                            Theme.withAlpha(beamCol, 0)
                        },
                        new float[]{0f, 0.48f, 0.72f, 1f}, Shader.TileMode.CLAMP);
                    shimmerPaint.setShader(cachedShimmerShader);
                }
                float startX = -span + (w + span) * shimmerPhase;
                float endX = startX + span;
                shimmerMatrix.setTranslate(startX, 0f);
                cachedShimmerShader.setLocalMatrix(shimmerMatrix);
                canvas.drawRect(Math.max(0f, startX), 0f, Math.min(w, endX), h, shimmerPaint);
            }
        }
    }

    static LinearLayout buildTurnLiveIndicator(Context ctx, Theme theme, String title, String focus) {
        return buildTurnLiveIndicator(ctx, theme, title, focus, 0L, 0, 0, 0L, null);
    }

    static LinearLayout buildTurnLiveIndicator(Context ctx, Theme theme, String title, String focus,
                                               long activeSinceMs, int liveAgentCount, int liveBgCount,
                                               long newestBgLogMtimeMs, Runnable onTapOps) {
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8));

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(ctx);
        dot.setTag("pulse_dot");
        dot.setBackground(Theme.circle(theme.GREEN, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 6), Theme.dp(ctx, 6));
        dLp.rightMargin = Theme.dp(ctx, 9);
        box.addView(dot, dLp);

        String lbl = (title != null && !title.isEmpty()) ? title : "Working";
        TextView tTv = boldText(ctx, lbl, 13f, theme.INK);
        box.addView(tTv);

        if (focus != null && !focus.trim().isEmpty()) {
            TextView fTv = text(ctx, "  \u00b7  " + focus.trim(), 12.5f, theme.MUTED, false);
            fTv.setSingleLine(true);
            fTv.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(fTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            box.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        if (activeSinceMs > 0L) {
            int sec = (int) Math.max(0L, (System.currentTimeMillis() - activeSinceMs) / 1000L);
            TextView durTv = text(ctx, "Live \u00b7 " + Models.formatDuration(sec), 11f, theme.GREEN, true);
            durTv.setFontFeatureSettings("tnum");
            durTv.setTag("live_timer:" + activeSinceMs);
            LinearLayout.LayoutParams elLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elLp.leftMargin = Theme.dp(ctx, 8);
            box.addView(durTv, elLp);
        }
        outer.addView(box);

        if (liveAgentCount > 0 || liveBgCount > 0) {
            LinearLayout opsRow = new LinearLayout(ctx);
            opsRow.setOrientation(LinearLayout.HORIZONTAL);
            opsRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams opLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            opLp.topMargin = Theme.dp(ctx, 6);
            opLp.leftMargin = Theme.dp(ctx, 15);
            if (liveAgentCount > 0) {
                TextView aPill = boldText(ctx,
                    liveAgentCount + (liveAgentCount == 1 ? " agent live" : " agents live") + " \u203a",
                    10.5f, theme.BLUE_TEXT);
                aPill.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 3), Theme.dp(ctx, 8), Theme.dp(ctx, 3));
                aPill.setBackground(Theme.rect(theme.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
                if (onTapOps != null) {
                    aPill.setClickable(true);
                    aPill.setOnClickListener(v -> onTapOps.run());
                    Spring.attachPressSpring(aPill, 0.95f);
                }
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                aLp.rightMargin = Theme.dp(ctx, 6);
                opsRow.addView(aPill, aLp);
            }
            if (liveBgCount > 0) {
                String fresh = Models.formatFreshnessAgo(newestBgLogMtimeMs);
                String bgLbl = liveBgCount + (liveBgCount == 1 ? " process" : " processes")
                    + (!fresh.isEmpty() ? (" \u00b7 " + fresh) : " running") + " \u203a";
                boolean isQuiet = newestBgLogMtimeMs > 0L && (System.currentTimeMillis() - newestBgLogMtimeMs) >= 60_000L;
                TextView bPill = boldText(ctx, bgLbl, 10.5f, isQuiet ? theme.AMBER : theme.GREEN);
                bPill.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 3), Theme.dp(ctx, 8), Theme.dp(ctx, 3));
                bPill.setBackground(Theme.rect(isQuiet ? theme.AMBER_BG : theme.GREEN_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
                if (onTapOps != null) {
                    bPill.setClickable(true);
                    bPill.setOnClickListener(v -> onTapOps.run());
                    Spring.attachPressSpring(bPill, 0.95f);
                }
                opsRow.addView(bPill);
            }
            outer.addView(opsRow, opLp);
        }
        return outer;
    }

    static View buildChecklistStrip(Context ctx, Theme theme, List<Models.StepItem> steps,
                                    boolean expanded, View.OnClickListener onToggle) {
        if (steps == null || steps.isEmpty()) return null;
        int done = 0;
        int skipped = 0;
        Models.StepItem focusStep = null;
        for (Models.StepItem s : steps) {
            if ("done".equals(s.status) || "completed".equals(s.status)) done++;
            else if ("skipped".equals(s.status)) skipped++;
            else if ("in_progress".equals(s.status) && focusStep == null) focusStep = s;
        }
        if (focusStep == null) {
            for (Models.StepItem s : steps) {
                if (!"done".equals(s.status) && !"completed".equals(s.status) && !"skipped".equals(s.status)) {
                    focusStep = s;
                    break;
                }
            }
        }
        if (focusStep == null) focusStep = steps.get(steps.size() - 1);

        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(Theme.rect(theme.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 7), Theme.dp(ctx, 10), Theme.dp(ctx, 7));
        hdr.setClickable(true);
        hdr.setOnClickListener(onToggle);
        Spring.attachPressSpring(hdr, 0.985f);
        FlipAnimator.tag(hdr, "chk:hdr");

        String iconName = stepIconName(focusStep.status);
        int iconColor = stepIconColor(theme, focusStep.status);
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, iconColor).size(Theme.dp(ctx, 14)));
        hdr.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));

        TextView titleTv = text(ctx, focusStep.title, 12.5f, theme.INK, true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = Theme.dp(ctx, 7);
        tLp.rightMargin = Theme.dp(ctx, 8);
        hdr.addView(titleTv, tLp);

        String countStr = done + "/" + steps.size() + (skipped > 0 ? " (" + skipped + " skipped)" : "");
        hdr.addView(text(ctx, countStr, 11.5f, theme.MUTED, false));

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new AgIcons(expanded ? "chevron_down" : "chevron_up", theme.FAINT)
            .size(Theme.dp(ctx, 13)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
        cLp.leftMargin = Theme.dp(ctx, 5);
        hdr.addView(chev, cLp);
        wrap.addView(hdr);

        if (expanded) {
            View div = hairline(ctx, theme, 10);
            FlipAnimator.tag(div, "chk:div");
            wrap.addView(div);
            LinearLayout list = new LinearLayout(ctx);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 8));
            FlipAnimator.tag(list, "chk:list");
            for (int siIdx = 0; siIdx < steps.size(); siIdx++) {
                Models.StepItem s = steps.get(siIdx);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 3));
                FlipAnimator.tag(row, "chk:row:" + siIdx);
                ImageView si = new ImageView(ctx);
                si.setImageDrawable(new AgIcons(stepIconName(s.status), stepIconColor(theme, s.status))
                    .size(Theme.dp(ctx, 13)));
                row.addView(si, new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13)));
                int color = "done".equals(s.status) || "skipped".equals(s.status) ? theme.MUTED : theme.INK;
                TextView st = text(ctx, s.title, 12f, color, "in_progress".equals(s.status));
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                sLp.leftMargin = Theme.dp(ctx, 7);
                row.addView(st, sLp);
                list.addView(row);
            }
            wrap.addView(list);
        }
        return wrap;
    }

    static String stepIconName(String status) {
        if ("done".equals(status) || "completed".equals(status)) return "check_circle";
        if ("in_progress".equals(status)) return "clock";
        if ("skipped".equals(status)) return "skipped_circle";
        if ("failed".equals(status)) return "warning";
        return "circle_outline";
    }

    static int stepIconColor(Theme theme, String status) {
        if ("done".equals(status) || "completed".equals(status)) return theme.GREEN;
        if ("in_progress".equals(status)) return theme.BLUE_TEXT;
        if ("failed".equals(status)) return theme.RED;
        return theme.FAINT;
    }

    private static TextView buildBannerActionButton(Context ctx, Theme theme, String label,
                                                    boolean primary, Haptics haptics, boolean confirmHaptic,
                                                    Runnable action) {
        TextView btn = boldText(ctx, label, 12.5f, primary ? theme.ON_BLUE : theme.INK);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(Theme.dp(ctx, 40));
        btn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 9), Theme.dp(ctx, 14), Theme.dp(ctx, 9));
        btn.setBackground(primary
            ? Theme.hoverBg(theme.BLUE, Theme.blendColor(theme.BLUE, theme.INK, 0.14f), Theme.dp(ctx, 9))
            : Theme.hoverBg(theme.SURFACE_ALT, theme.SURFACE_HOVER, Theme.dp(ctx, 9)));
        btn.setClickable(true);
        btn.setOnClickListener(v -> {
            if (haptics != null) {
                if (confirmHaptic) haptics.confirm(v);
                else haptics.tick(v);
            }
            if (action != null) action.run();
        });
        Spring.attachPressSpring(btn, 0.95f);
        return btn;
    }

    private static View buildStatusActionCard(Context ctx, Theme theme, String iconName, int iconColor,
                                              int bgColor, int borderColor, String title, String subtitle,
                                              boolean btnsMatchParent, View... buttons) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 12), Theme.dp(ctx, 14), Theme.dp(ctx, 12));
        boolean hasBorder = borderColor != 0 && borderColor != Color.TRANSPARENT;
        card.setBackground(Theme.rect(bgColor, hasBorder ? borderColor : Color.TRANSPARENT,
            hasBorder ? Math.max(1, Theme.dp(ctx, 1)) : 0, Theme.dp(ctx, 14)));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, iconColor).size(Theme.dp(ctx, 16)));
        hdr.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));
        TextView titleTv = boldText(ctx, title, 13.5f, theme.INK);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = Theme.dp(ctx, 8);
        hdr.addView(titleTv, tLp);
        card.addView(hdr);

        TextView subTv = text(ctx, subtitle, 12.5f, theme.MUTED, false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Theme.dp(ctx, 4);
        card.addView(subTv, sLp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            btnsMatchParent ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Theme.dp(ctx, 9);
        for (int i = 0; i < buttons.length; i++) {
            if (i == 0) {
                btns.addView(buttons[i]);
            } else {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.leftMargin = Theme.dp(ctx, 8);
                btns.addView(buttons[i], rLp);
            }
        }
        card.addView(btns, bLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 6);
        cLp.bottomMargin = Theme.dp(ctx, 10);
        card.setLayoutParams(cLp);
        return card;
    }

    static View buildStoppedBanner(Context ctx, Theme theme, String detail,
                                   Runnable onContinue, Runnable onRetry, Haptics haptics) {
        String sub = (detail != null && !detail.isEmpty())
            ? detail
            : "Agent execution stopped without completing a final response.";
        return buildStatusActionCard(ctx, theme, "stop_circle", theme.STOPPED,
            theme.STOPPED_BG, theme.STOPPED_BORDER, "Stopped before finishing", sub, true,
            buildBannerActionButton(ctx, theme, "Continue", true, haptics, true, onContinue),
            buildBannerActionButton(ctx, theme, "Retry prompt", false, haptics, false, onRetry));
    }

    static View buildDesktopTakeoverBanner(Context ctx, Theme theme, String detail,
                                           Runnable onTakeoverAcp, Haptics haptics) {
        return buildDesktopTakeoverBanner(ctx, theme, detail, "", onTakeoverAcp, haptics);
    }

    static View buildDesktopTakeoverBanner(Context ctx, Theme theme, String detail, String queuedAnswer,
                                           Runnable onTakeoverAcp, Haptics haptics) {
        boolean hasQueuedAnswer = queuedAnswer != null && !queuedAnswer.trim().isEmpty();
        String title = hasQueuedAnswer
            ? "Desktop prompt requires click on PC"
            : "Waiting on Desktop PC";
        String sub;
        if (hasQueuedAnswer) {
            sub = "Your answer was queued in the Desktop session, which can't unblock a PC popup remotely. Continue on your phone to run it right away.";
        } else if (detail != null && !detail.isEmpty()) {
            sub = detail + " \u2014 Desktop approvals must be clicked on PC unless you continue on your phone.";
        } else {
            sub = "This Desktop session is waiting for approval on PC. Continue on your phone to approve tools and steer remotely.";
        }
        String btnLabel = hasQueuedAnswer
            ? "Run Answer on Phone"
            : "Continue on Phone";
        return buildStatusActionCard(ctx, theme, "fork", theme.BLUE_TEXT,
            theme.BLUE_SUBTLE, Theme.withAlpha(theme.BLUE, theme.lightMode ? 115 : 110), title, sub, false,
            buildBannerActionButton(ctx, theme, btnLabel, true, haptics, true, onTakeoverAcp));
    }

    private static final class QuestionFormBinding {
        final List<Set<String>> selections = new ArrayList<>();
        final List<EditText> otherInputs = new ArrayList<>();
    }

    private static void hideSoftKeyboardFrom(Context ctx, View focusAnchor) {
        if (ctx == null || focusAnchor == null) return;
        try {
            focusAnchor.clearFocus();
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && focusAnchor.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(focusAnchor.getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
    }

    private static QuestionFormBinding populateQuestionForm(final Context ctx, final Theme theme,
                                                             LinearLayout container,
                                                             final List<Models.QuestionSpec> questions,
                                                             String cardTitle, final Haptics haptics) {
        QuestionFormBinding binding = new QuestionFormBinding();
        String normCardTitle = cardTitle != null ? cardTitle.trim() : "";

        for (int qIdx = 0; qIdx < questions.size(); qIdx++) {
            final Models.QuestionSpec q = questions.get(qIdx);
            final Set<String> chosen = new LinkedHashSet<>();
            binding.selections.add(chosen);

            String qDisplay = (q.header != null && !q.header.isEmpty() && !q.header.equalsIgnoreCase(normCardTitle))
                ? (q.header + ": " + q.question)
                : q.question;
            boolean skipDupQuestion = questions.size() == 1
                && qDisplay != null && qDisplay.trim().equalsIgnoreCase(normCardTitle);
            if (!skipDupQuestion && qDisplay != null && !qDisplay.trim().isEmpty()) {
                TextView qTv = boldText(ctx, qDisplay, 13.5f, theme.INK);
                LinearLayout.LayoutParams qtLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qtLp.topMargin = Theme.dp(ctx, qIdx == 0 ? 8 : 12);
                qtLp.bottomMargin = Theme.dp(ctx, q.isMultiSelect ? 2 : 6);
                container.addView(qTv, qtLp);
            } else if (qIdx == 0) {
                View spacer = new View(ctx);
                container.addView(spacer, new LinearLayout.LayoutParams(1, Theme.dp(ctx, 8)));
            }
            if (q.isMultiSelect && !q.options.isEmpty()) {
                TextView msHint = text(ctx, "Select all that apply", 11.5f, theme.MUTED, false);
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mLp.bottomMargin = Theme.dp(ctx, 6);
                container.addView(msHint, mLp);
            }

            final List<LinearLayout> optionRows = new ArrayList<>();
            final List<ImageView> optionIcons = new ArrayList<>();
            final int optStrokePx = Math.max(1, Theme.dp(ctx, 1));
            for (int oIdx = 0; oIdx < q.options.size(); oIdx++) {
                final String opt = q.options.get(oIdx);
                final String optDesc = oIdx < q.optionDescriptions.size() ? q.optionDescriptions.get(oIdx) : "";
                final LinearLayout optRow = new LinearLayout(ctx);
                optRow.setOrientation(LinearLayout.HORIZONTAL);
                optRow.setGravity(Gravity.CENTER_VERTICAL);
                optRow.setMinimumHeight(Theme.dp(ctx, 42));
                optRow.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 10), Theme.dp(ctx, 11), Theme.dp(ctx, 10));
                optRow.setBackground(Theme.rect(theme.SURFACE_ALT, theme.BORDER_SUBTLE, optStrokePx, Theme.dp(ctx, 10)));
                LinearLayout.LayoutParams orLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                orLp.bottomMargin = Theme.dp(ctx, 6);
                optRow.setLayoutParams(orLp);

                final ImageView ic = new ImageView(ctx);
                ic.setImageDrawable(new AgIcons("circle_outline", theme.MUTED).size(Theme.dp(ctx, 16)));
                optRow.addView(ic, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

                String label = opt;
                boolean isRec = label.startsWith("(Recommended)");
                if (isRec) label = label.substring("(Recommended)".length()).trim();

                LinearLayout labelCol = new LinearLayout(ctx);
                labelCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lcLp.leftMargin = Theme.dp(ctx, 9);
                labelCol.addView(text(ctx, label, 13f, theme.INK, !optDesc.isEmpty()));
                if (!optDesc.isEmpty()) {
                    TextView dTv = text(ctx, optDesc, 11.5f, theme.MUTED, false);
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    dLp.topMargin = Theme.dp(ctx, 2);
                    labelCol.addView(dTv, dLp);
                }
                optRow.addView(labelCol, lcLp);

                if (isRec) {
                    TextView rec = boldText(ctx, "Recommended", 10.5f, theme.BLUE_TEXT);
                    rec.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 2), Theme.dp(ctx, 6), Theme.dp(ctx, 2));
                    rec.setBackground(Theme.rect(theme.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 5)));
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rLp.leftMargin = Theme.dp(ctx, 6);
                    optRow.addView(rec, rLp);
                }

                optionRows.add(optRow);
                optionIcons.add(ic);
                optRow.setClickable(true);
                Spring.attachPressSpring(optRow, 0.975f);
                final int rowIdx = oIdx;
                optRow.setOnClickListener(v -> {
                    if (haptics != null) haptics.tick(v);
                    if (!q.isMultiSelect) {
                        if (chosen.contains(opt) && chosen.size() == 1) {
                            chosen.clear();
                        } else {
                            chosen.clear();
                            chosen.add(opt);
                        }
                    } else {
                        if (chosen.contains(opt)) chosen.remove(opt);
                        else chosen.add(opt);
                    }
                    for (int k = 0; k < optionRows.size(); k++) {
                        boolean sel = chosen.contains(q.options.get(k));
                        optionRows.get(k).setBackground(Theme.rect(
                            sel ? theme.BLUE_SUBTLE : theme.SURFACE_ALT,
                            sel ? Theme.withAlpha(theme.BLUE, 120) : theme.BORDER_SUBTLE,
                            optStrokePx,
                            Theme.dp(ctx, 10)));
                        String icName = sel ? "check_circle" : "circle_outline";
                        optionIcons.get(k).setImageDrawable(new AgIcons(icName, sel ? theme.BLUE_TEXT : theme.MUTED)
                            .size(Theme.dp(ctx, 16)));
                    }
                });
                container.addView(optRow);
            }

            if (q.isOther || q.options.isEmpty()) {
                EditText otherEt = new EditText(ctx);
                otherEt.setHint(q.options.isEmpty() ? "Type your answer\u2026" : "Or type another answer\u2026");
                otherEt.setHintTextColor(theme.MUTED);
                otherEt.setTextColor(theme.INK);
                otherEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                otherEt.setMinHeight(Theme.dp(ctx, 42));
                otherEt.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 10), Theme.dp(ctx, 11), Theme.dp(ctx, 10));
                otherEt.setBackground(Theme.rect(theme.SURFACE_ALT, theme.BORDER_SUBTLE, optStrokePx, Theme.dp(ctx, 10)));
                otherEt.setSingleLine(true);
                otherEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
                otherEt.setOnEditorActionListener((v, actionId, ev) -> {
                    hideSoftKeyboardFrom(ctx, v);
                    return true;
                });
                if (!q.isMultiSelect && !optionRows.isEmpty()) {
                    otherEt.addTextChangedListener(MainIoAndExport.afterTextChanged(s -> {
                        if (s != null && !s.trim().isEmpty() && !chosen.isEmpty()) {
                            chosen.clear();
                            for (int k = 0; k < optionRows.size(); k++) {
                                optionRows.get(k).setBackground(Theme.rect(theme.SURFACE_ALT, theme.BORDER_SUBTLE, optStrokePx, Theme.dp(ctx, 10)));
                                optionIcons.get(k).setImageDrawable(new AgIcons("circle_outline", theme.MUTED).size(Theme.dp(ctx, 16)));
                            }
                        }
                    }));
                }
                if (q.isSecret) {
                    otherEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                }
                LinearLayout.LayoutParams oeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                oeLp.topMargin = Theme.dp(ctx, q.options.isEmpty() ? 2 : 4);
                container.addView(otherEt, oeLp);
                binding.otherInputs.add(otherEt);
            } else {
                binding.otherInputs.add(null);
            }
        }
        return binding;
    }

    private static Map<String, List<String>> collectQuestionAnswersMap(List<Models.QuestionSpec> questions,
                                                                       QuestionFormBinding binding,
                                                                       StringBuilder formattedOut) {
        Map<String, List<String>> ansMap = new LinkedHashMap<>();
        for (int qIdx = 0; qIdx < questions.size(); qIdx++) {
            Models.QuestionSpec q = questions.get(qIdx);
            List<String> parts = new ArrayList<>(binding.selections.get(qIdx));
            EditText otherEt = binding.otherInputs.get(qIdx);
            String custom = otherEt != null ? otherEt.getText().toString().trim() : "";
            if (!custom.isEmpty()) parts.add(custom);
            if (parts.isEmpty()) continue;
            String key = (q.id != null && !q.id.isEmpty()) ? q.id : q.question;
            ansMap.put(key, parts);
            if (formattedOut != null) {
                if (formattedOut.length() > 0) formattedOut.append('\n');
                if (questions.size() > 1 && q.question != null && !q.question.isEmpty()) {
                    formattedOut.append(q.question).append(": ");
                }
                formattedOut.append(TextUtils.join(", ", parts));
            }
        }
        return ansMap;
    }

    static View buildQuestionCard(Context ctx, Theme theme, List<Models.QuestionSpec> questions,
                                  QuestionSubmitListener listener, Haptics haptics) {
        return buildQuestionCard(ctx, theme, questions, listener, null, haptics);
    }

    static View buildQuestionCard(Context ctx, Theme theme, List<Models.QuestionSpec> questions,
                                  QuestionSubmitListener listener,
                                  QuestionSubmitListener onAcpTakeover,
                                  Haptics haptics) {
        if (questions == null || questions.isEmpty()) return null;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 13), Theme.dp(ctx, 14), Theme.dp(ctx, 13));
        card.setBackground(Theme.rect(theme.SURFACE, Theme.withAlpha(theme.BLUE, theme.lightMode ? 115 : 105),
            Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 14)));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView qi = new ImageView(ctx);
        qi.setImageDrawable(new AgIcons("info", theme.BLUE_TEXT).size(Theme.dp(ctx, 15)));
        hdr.addView(qi, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15)));
        TextView ht = boldText(ctx, "Antigravity needs your input", 13f, theme.BLUE_TEXT);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hLp.leftMargin = Theme.dp(ctx, 7);
        hdr.addView(ht, hLp);
        card.addView(hdr);

        final QuestionFormBinding form = populateQuestionForm(ctx, theme, card, questions, "", haptics);

        final String defaultNote = onAcpTakeover != null
            ? "Queue Reply sends to Desktop; Continue on Phone runs your answer remotely now."
            : "Select an option or type a reply, then submit.";
        final TextView hintNote = text(ctx, defaultNote, 11.5f, theme.MUTED, false);
        LinearLayout.LayoutParams hnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hnLp.topMargin = Theme.dp(ctx, 10);
        card.addView(hintNote, hnLp);

        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Theme.dp(ctx, 9);

        final boolean[] inFlight = { false };
        final boolean[] queuedSubmitted = { false };
        final boolean[] acpSubmitted = { false };
        final String submitIdleLabel = onAcpTakeover != null ? "Queue Reply" : "Send Answer";
        final TextView sendBtn = boldText(ctx, submitIdleLabel, 12.5f,
            onAcpTakeover != null ? theme.INK : theme.ON_BLUE);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setMinHeight(Theme.dp(ctx, 40));
        sendBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 9), Theme.dp(ctx, 14), Theme.dp(ctx, 9));
        sendBtn.setBackground(onAcpTakeover != null
            ? Theme.hoverBg(theme.SURFACE_ALT, theme.SURFACE_HOVER, Theme.dp(ctx, 9))
            : Theme.hoverBg(theme.BLUE, Theme.blendColor(theme.BLUE, theme.INK, 0.14f), Theme.dp(ctx, 9)));
        sendBtn.setClickable(true);
        Spring.attachPressSpring(sendBtn, 0.95f);

        final TextView acpBtn = onAcpTakeover != null ? boldText(ctx, "Continue on Phone", 12.5f, theme.ON_BLUE) : null;
        if (acpBtn != null) {
            acpBtn.setGravity(Gravity.CENTER);
            acpBtn.setMinHeight(Theme.dp(ctx, 40));
            acpBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 9), Theme.dp(ctx, 14), Theme.dp(ctx, 9));
            acpBtn.setBackground(Theme.hoverBg(theme.BLUE, Theme.blendColor(theme.BLUE, theme.INK, 0.14f), Theme.dp(ctx, 9)));
            acpBtn.setClickable(true);
            Spring.attachPressSpring(acpBtn, 0.95f);
        }

        final Runnable[] dispatchAction = new Runnable[2]; // 0 = queue/submit, 1 = ACP
        dispatchAction[0] = () -> {
            if (inFlight[0] || queuedSubmitted[0] || acpSubmitted[0]) return;
            StringBuilder out = new StringBuilder();
            Map<String, List<String>> ansMap = collectQuestionAnswersMap(questions, form, out);
            if (ansMap.isEmpty() || out.length() == 0) {
                Toast.makeText(ctx, "Select an option or enter an answer", Toast.LENGTH_SHORT).show();
                return;
            }
            hideSoftKeyboardFrom(ctx, card);
            inFlight[0] = true;
            sendBtn.setText("Sending\u2026");
            sendBtn.setAlpha(0.72f);
            if (acpBtn != null) acpBtn.setAlpha(0.55f);
            hintNote.setText("Submitting answer\u2026");
            hintNote.setTextColor(theme.MUTED);
            if (haptics != null) haptics.confirm(sendBtn);
            if (listener != null) {
                listener.onSubmitAnswer(out.toString(), ansMap, (success, msg) -> {
                    inFlight[0] = false;
                    if (acpBtn != null) acpBtn.setAlpha(1f);
                    if (success) {
                        queuedSubmitted[0] = true;
                        sendBtn.setText(onAcpTakeover != null ? "Queued \u2713" : "Submitted \u2713");
                        sendBtn.setAlpha(0.72f);
                        if (msg != null && !msg.isEmpty()) {
                            hintNote.setText(msg);
                            hintNote.setTextColor(theme.AMBER);
                        } else {
                            hintNote.setText("Answer delivered.");
                            hintNote.setTextColor(theme.GREEN);
                        }
                    } else {
                        queuedSubmitted[0] = false;
                        sendBtn.setText(submitIdleLabel);
                        sendBtn.setAlpha(1f);
                        hintNote.setText((msg != null && !msg.isEmpty()) ? msg : "Submit failed \u2014 tap to retry.");
                        hintNote.setTextColor(theme.RED);
                    }
                });
            }
        };
        sendBtn.setOnClickListener(v -> dispatchAction[0].run());
        footer.addView(sendBtn, new LinearLayout.LayoutParams(
            acpBtn != null ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            acpBtn != null ? 1f : 0f));

        if (acpBtn != null) {
            dispatchAction[1] = () -> {
                if (inFlight[0] || acpSubmitted[0]) return;
                StringBuilder out = new StringBuilder();
                Map<String, List<String>> ansMap = collectQuestionAnswersMap(questions, form, out);
                if (ansMap.isEmpty() || out.length() == 0) {
                    Toast.makeText(ctx, "Select an option or enter an answer", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideSoftKeyboardFrom(ctx, card);
                inFlight[0] = true;
                acpBtn.setText("Starting\u2026");
                acpBtn.setAlpha(0.72f);
                sendBtn.setAlpha(0.55f);
                hintNote.setText("Continuing session on phone\u2026");
                hintNote.setTextColor(theme.BLUE_TEXT);
                if (haptics != null) haptics.confirm(acpBtn);
                onAcpTakeover.onSubmitAnswer(out.toString(), ansMap, (success, msg) -> {
                    inFlight[0] = false;
                    sendBtn.setAlpha(queuedSubmitted[0] ? 0.72f : 1f);
                    if (success) {
                        acpSubmitted[0] = true;
                        acpBtn.setText("Started \u2713");
                    } else {
                        acpBtn.setText("Continue on Phone");
                        acpBtn.setAlpha(1f);
                        hintNote.setText((msg != null && !msg.isEmpty()) ? msg : "Mobile handoff failed");
                        hintNote.setTextColor(theme.RED);
                    }
                });
            };
            acpBtn.setOnClickListener(v -> dispatchAction[1].run());
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            aLp.leftMargin = Theme.dp(ctx, 8);
            footer.addView(acpBtn, aLp);
        }
        card.addView(footer, fLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 6);
        cLp.bottomMargin = Theme.dp(ctx, 10);
        card.setLayoutParams(cLp);
        return card;
    }

    static LinearLayout buildProviderChip(Context ctx, Theme theme, String provider, boolean compact) {
        String p = provider != null ? provider.toLowerCase(Locale.US) : "gemini";
        String label = "codex".equals(p) ? "Codex" : (("claude".equals(p) || "claude-code".equals(p)) ? "Claude" : "Gemini");
        String icon = "codex".equals(p) ? "codex" : (("claude".equals(p) || "claude-code".equals(p)) ? "claude" : "gemini");
        int fg = "codex".equals(p) ? theme.GREEN : (("claude".equals(p) || "claude-code".equals(p)) ? theme.AMBER : theme.BLUE_TEXT);
        int bg = "codex".equals(p) ? theme.GREEN_BG : (("claude".equals(p) || "claude-code".equals(p)) ? theme.AMBER_BG : theme.BLUE_SUBTLE);

        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(Theme.dp(ctx, compact ? 5 : 7), Theme.dp(ctx, compact ? 1.5f : 2.5f),
            Theme.dp(ctx, compact ? 6 : 8), Theme.dp(ctx, compact ? 1.5f : 2.5f));
        chip.setBackground(Theme.rect(bg, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(icon, fg).size(Theme.dp(ctx, compact ? 10 : 12)));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, compact ? 10 : 12), Theme.dp(ctx, compact ? 10 : 12));
        iLp.rightMargin = Theme.dp(ctx, 4);
        chip.addView(iv, iLp);
        chip.addView(boldText(ctx, label, compact ? 9.5f : 10.5f, fg));
        return chip;
    }

    static TextView buildLoadEarlierPill(Context ctx, Theme theme, View.OnClickListener onClick) {
        TextView btn = text(ctx, "Load earlier turns", 12f, theme.BLUE_TEXT, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Theme.dp(ctx, 16), Theme.dp(ctx, 7), Theme.dp(ctx, 16), Theme.dp(ctx, 7));
        btn.setBackground(Theme.hoverBg(theme.SURFACE, theme.SURFACE_HOVER, Theme.dp(ctx, 99)));
        btn.setClickable(true);
        Spring.attachPressSpring(btn, 0.95f);
        btn.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Theme.dp(ctx, 6);
        lp.bottomMargin = Theme.dp(ctx, 14);
        btn.setLayoutParams(lp);
        return btn;
    }

    static View buildPermissionCard(final Context ctx, final Theme theme,
                                    final Models.PermissionRequestItem perm,
                                    final PermissionActionListener listener,
                                    final Haptics haptics) {
        if (perm == null || perm.requestId.isEmpty()) return null;
        final boolean isQuestion = !perm.questions.isEmpty() || "question".equalsIgnoreCase(perm.kind);
        int accentFg = isQuestion ? theme.BLUE_TEXT : theme.AMBER;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 13), Theme.dp(ctx, 14), Theme.dp(ctx, 13));
        int cardBorder = Theme.withAlpha(isQuestion ? theme.BLUE : theme.AMBER, theme.lightMode ? 120 : 110);
        card.setBackground(Theme.rect(theme.SURFACE, cardBorder, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 14)));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new AgIcons(isQuestion ? "info" : "warning", accentFg).size(Theme.dp(ctx, 15)));
        hdr.addView(icon, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15)));
        TextView ht = boldText(ctx, isQuestion ? "Input requested" : "Approval needed", 13f, accentFg);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hLp.leftMargin = Theme.dp(ctx, 7);
        hdr.addView(ht, hLp);
        if (perm.pendingTotal > 1) {
            TextView qBadge = boldText(ctx, "1 of " + perm.pendingTotal, 10.5f, accentFg);
            qBadge.setPadding(Theme.dp(ctx, 7), Theme.dp(ctx, 2), Theme.dp(ctx, 7), Theme.dp(ctx, 2));
            qBadge.setBackground(Theme.rect(isQuestion ? theme.BLUE_SUBTLE : theme.AMBER_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
            hdr.addView(qBadge);
        }
        card.addView(hdr);

        TextView titleTv = text(ctx, perm.title, 13.5f, theme.INK, true);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Theme.dp(ctx, 6);
        card.addView(titleTv, tLp);

        if (perm.description != null && !perm.description.isEmpty() && !isQuestion) {
            TextView descTv = text(ctx, perm.description, 11.5f, theme.MUTED, false);
            descTv.setMaxLines(4);
            descTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = Theme.dp(ctx, 4);
            card.addView(descTv, dLp);
        }

        if (isQuestion && !perm.questions.isEmpty()) {
            final QuestionFormBinding form = populateQuestionForm(ctx, theme, card, perm.questions, perm.title, haptics);

            final TextView statusTv = text(ctx, "", 11f, theme.MUTED, false);
            statusTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stLp.topMargin = Theme.dp(ctx, 6);
            card.addView(statusTv, stLp);

            LinearLayout qBtnRow = new LinearLayout(ctx);
            qBtnRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams qbrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qbrLp.topMargin = Theme.dp(ctx, 10);

            final boolean[] inFlight = { false };
            final boolean[] completed = { false };
            final TextView dismissBtn = boldText(ctx, "Dismiss", 12.5f, theme.RED);
            dismissBtn.setGravity(Gravity.CENTER);
            dismissBtn.setMinHeight(Theme.dp(ctx, 40));
            dismissBtn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 9));
            dismissBtn.setBackground(Theme.hoverBg(theme.RED_BG, Theme.withAlpha(theme.RED, 52), Theme.dp(ctx, 8)));
            dismissBtn.setClickable(true);
            Spring.attachPressSpring(dismissBtn, 0.95f);
            LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.4f);
            dbLp.rightMargin = Theme.dp(ctx, 8);

            final TextView submitBtn = boldText(ctx, "Submit Answer", 12.5f, theme.ON_BLUE);
            submitBtn.setGravity(Gravity.CENTER);
            submitBtn.setMinHeight(Theme.dp(ctx, 40));
            submitBtn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 9));
            submitBtn.setBackground(Theme.hoverBg(theme.BLUE, Theme.blendColor(theme.BLUE, theme.INK, 0.14f), Theme.dp(ctx, 8)));
            submitBtn.setClickable(true);
            Spring.attachPressSpring(submitBtn, 0.95f);

            dismissBtn.setOnClickListener(v -> {
                if (inFlight[0] || completed[0]) return;
                hideSoftKeyboardFrom(ctx, card);
                inFlight[0] = true;
                dismissBtn.setText("Dismissing\u2026");
                dismissBtn.setAlpha(0.65f);
                submitBtn.setAlpha(0.55f);
                statusTv.setVisibility(View.GONE);
                if (haptics != null) haptics.dismiss(v);
                if (listener != null) {
                    listener.onResolvePermission(perm.requestId, "decline", true, null, (success, msg) -> {
                        inFlight[0] = false;
                        if (success) {
                            completed[0] = true;
                            dismissBtn.setText("Dismissed");
                        } else {
                            dismissBtn.setText("Dismiss");
                            dismissBtn.setAlpha(1f);
                            submitBtn.setAlpha(1f);
                            statusTv.setText((msg != null && !msg.isEmpty()) ? msg : "Dismiss failed \u2014 tap to retry.");
                            statusTv.setTextColor(theme.RED);
                            statusTv.setVisibility(View.VISIBLE);
                        }
                    });
                }
            });
            qBtnRow.addView(dismissBtn, dbLp);

            submitBtn.setOnClickListener(v -> {
                if (inFlight[0] || completed[0]) return;
                Map<String, List<String>> ansMap = collectQuestionAnswersMap(perm.questions, form, null);
                if (ansMap.isEmpty()) {
                    Toast.makeText(ctx, "Select an option or type a response", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideSoftKeyboardFrom(ctx, card);
                inFlight[0] = true;
                submitBtn.setText("Sending\u2026");
                submitBtn.setAlpha(0.72f);
                dismissBtn.setAlpha(0.55f);
                statusTv.setVisibility(View.GONE);
                if (haptics != null) haptics.confirm(v);
                if (listener != null) {
                    listener.onResolvePermission(perm.requestId, "accept", false, ansMap, (success, msg) -> {
                        inFlight[0] = false;
                        if (success) {
                            completed[0] = true;
                            submitBtn.setText("Submitted \u2713");
                            if (msg != null && !msg.isEmpty()) {
                                statusTv.setText(msg);
                                statusTv.setTextColor(theme.AMBER);
                                statusTv.setVisibility(View.VISIBLE);
                            }
                        } else {
                            submitBtn.setText("Submit Answer");
                            submitBtn.setAlpha(1f);
                            dismissBtn.setAlpha(1f);
                            statusTv.setText((msg != null && !msg.isEmpty()) ? msg : "Submit failed \u2014 tap Submit Answer to retry.");
                            statusTv.setTextColor(theme.RED);
                            statusTv.setVisibility(View.VISIBLE);
                        }
                    });
                }
            });
            qBtnRow.addView(submitBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.6f));
            card.addView(qBtnRow, qbrLp);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.topMargin = Theme.dp(ctx, 6);
            cLp.bottomMargin = Theme.dp(ctx, 10);
            card.setLayoutParams(cLp);
            return card;
        }

        final TextView permStatusTv = text(ctx, "", 11f, theme.RED, false);
        permStatusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = Theme.dp(ctx, 6);
        card.addView(permStatusTv, psLp);

        List<Models.PermissionOption> renderOpts = new ArrayList<>(perm.options);
        if (renderOpts.isEmpty()) {
            Models.PermissionOption allowOpt = new Models.PermissionOption();
            allowOpt.optionId = "allow";
            allowOpt.name = "Allow once";
            allowOpt.kind = "allow_once";
            renderOpts.add(allowOpt);
            Models.PermissionOption denyOpt = new Models.PermissionOption();
            denyOpt.optionId = "deny";
            denyOpt.name = "Deny";
            denyOpt.kind = "reject_once";
            renderOpts.add(denyOpt);
        }
        boolean verticalBtns = renderOpts.size() > 2;
        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(verticalBtns ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = Theme.dp(ctx, 10);

        final boolean[] inFlight = { false };
        final boolean[] completed = { false };
        final List<TextView> btns = new ArrayList<>();
        final List<String> origLabels = new ArrayList<>();
        for (int i = 0; i < renderOpts.size(); i++) {
            final Models.PermissionOption opt = renderOpts.get(i);
            String kLower = opt.kind != null ? opt.kind.toLowerCase(Locale.US) : "";
            String idLower = opt.optionId.toLowerCase(Locale.US);
            final boolean isReject = kLower.contains("reject") || idLower.contains("reject") || idLower.contains("decline") || idLower.contains("deny");
            boolean isPrimary = !isReject && (i == 0 || kLower.contains("allow_once"));

            int fg = isPrimary ? theme.ON_BLUE : (isReject ? theme.RED : theme.BLUE_TEXT);
            int bg = isPrimary ? theme.BLUE : (isReject ? theme.RED_BG : theme.BLUE_SUBTLE);

            final TextView btn = boldText(ctx, opt.name, 12.5f, fg);
            btn.setGravity(Gravity.CENTER);
            btn.setMinHeight(Theme.dp(ctx, 40));
            btn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 9));
            btn.setBackground(Theme.hoverBg(bg, Theme.blendColor(bg, theme.INK, 0.12f), Theme.dp(ctx, 8)));
            btn.setClickable(true);
            Spring.attachPressSpring(btn, 0.95f);
            LinearLayout.LayoutParams bLp = verticalBtns
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) {
                if (verticalBtns) bLp.topMargin = Theme.dp(ctx, 7);
                else bLp.leftMargin = Theme.dp(ctx, 7);
            }
            btn.setLayoutParams(bLp);
            origLabels.add(opt.name);
            btn.setOnClickListener(v -> {
                if (inFlight[0] || completed[0]) return;
                inFlight[0] = true;
                for (TextView b : btns) b.setAlpha(0.55f);
                btn.setAlpha(0.85f);
                btn.setText("Sending\u2026");
                permStatusTv.setVisibility(View.GONE);
                if (haptics != null) {
                    if (isReject) haptics.dismiss(v);
                    else haptics.confirm(v);
                }
                if (listener != null) {
                    listener.onResolvePermission(perm.requestId, opt.optionId, isReject, null, (success, msg) -> {
                        inFlight[0] = false;
                        if (success) {
                            completed[0] = true;
                            btn.setText(opt.name + " \u2713");
                        } else {
                            for (int k = 0; k < btns.size(); k++) {
                                btns.get(k).setAlpha(1f);
                                btns.get(k).setText(origLabels.get(k));
                            }
                            permStatusTv.setText((msg != null && !msg.isEmpty()) ? msg : "Request failed \u2014 tap to retry.");
                            permStatusTv.setVisibility(View.VISIBLE);
                        }
                    });
                }
            });
            btns.add(btn);
            btnRow.addView(btn);
        }
        card.addView(btnRow, brLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 6);
        cLp.bottomMargin = Theme.dp(ctx, 10);
        card.setLayoutParams(cLp);
        return card;
    }

    static View buildUserBubble(Context ctx, Theme theme, String rawText) {
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.RIGHT);

        String display = rawText != null ? rawText.trim() : "";
        String continuedNote = "";
        int fuIdx = display.indexOf("\nUser follow-up:");
        if (fuIdx > 0 && display.startsWith("Continuing from conversation")) {
            int firstEnd = display.indexOf('\n');
            if (firstEnd > 0) continuedNote = display.substring(0, firstEnd).trim();
            display = display.substring(fuIdx + "\nUser follow-up:".length()).trim();
        }

        if (!continuedNote.isEmpty()) {
            TextView noteTv = text(ctx, continuedNote, 11f, theme.FAINT, false);
            noteTv.setSingleLine(true);
            noteTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nLp.bottomMargin = Theme.dp(ctx, 4);
            outer.addView(noteTv, nLp);
        }

        LinearLayout bubble = new LinearLayout(ctx);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 11), Theme.dp(ctx, 14), Theme.dp(ctx, 11));
        int bubbleFill = theme.lightMode
            ? Theme.blendColor(theme.SURFACE, theme.BLUE, 0.05f)
            : theme.SURFACE_ALT;
        android.graphics.drawable.GradientDrawable bubbleGd = new android.graphics.drawable.GradientDrawable();
        bubbleGd.setColor(bubbleFill);
        bubbleGd.setStroke(Math.max(1, Theme.dp(ctx, 0.8f)), theme.BORDER_SUBTLE);
        float rBig = Theme.dp(ctx, 18);
        float rTail = Theme.dp(ctx, 6);
        bubbleGd.setCornerRadii(new float[]{rBig, rBig, rBig, rBig, rTail, rTail, rBig, rBig});
        bubble.setBackground(bubbleGd);
        Spring.attachPressSpring(outer, 0.985f);

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        if (display.startsWith("/") && display.indexOf(' ') > 1 && display.indexOf(' ') < 22) {
            int sp = display.indexOf(' ');
            String cmd = display.substring(1, sp);
            ssb.append(" ").append(cmd).append(" ");
            ssb.setSpan(new BackgroundColorSpan(theme.CHIP_BG), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new ForegroundColorSpan(theme.INK), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new StyleSpan(Typeface.BOLD), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new RelativeSizeSpan(0.88f), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.append("  ").append(display.substring(sp + 1).trim());
        } else {
            ssb.append(display);
        }

        TextView msgTv = new TextView(ctx);
        msgTv.setText(ssb);
        msgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        msgTv.setTextColor(theme.INK);
        msgTv.setLineSpacing(Theme.dp(ctx, 3.5f), 1.06f);
        bubble.addView(msgTv);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = Theme.dp(ctx, 48);
        outer.addView(bubble, bLp);

        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oLp.topMargin = Theme.dp(ctx, 4);
        oLp.bottomMargin = Theme.dp(ctx, 16);
        outer.setLayoutParams(oLp);
        return outer;
    }

    static View buildTurnActivityView(final Context ctx, final Theme theme,
                                      final ApiClient api, final String convId,
                                      final Models.TimelineItem item,
                                      final String latestFocus,
                                      final boolean showThinking,
                                      final boolean showTools,
                                      final Set<Integer> expandedSteps,
                                      final Set<String> expandedExplores,
                                      final Runnable onToggleRefresh,
                                      final ToolClickListener toolClickListener,
                                      final StepActionListener stepActionListener,
                                      final Haptics haptics) {
        return buildTurnActivityView(ctx, theme, api, convId, item, latestFocus,
            showThinking, showTools, expandedSteps, expandedExplores,
            onToggleRefresh, toolClickListener, stepActionListener, haptics, null, true, null);
    }

    static View buildTurnActivityView(final Context ctx, final Theme theme,
                                      final ApiClient api, final String convId,
                                      final Models.TimelineItem item,
                                      final String latestFocus,
                                      final boolean showThinking,
                                      final boolean showTools,
                                      final Set<Integer> expandedSteps,
                                      final Set<String> expandedExplores,
                                      final Runnable onToggleRefresh,
                                      final ToolClickListener toolClickListener,
                                      final StepActionListener stepActionListener,
                                      final Haptics haptics,
                                      final Map<String, Models.SubagentItem> subagentMap) {
        return buildTurnActivityView(ctx, theme, api, convId, item, latestFocus,
            showThinking, showTools, expandedSteps, expandedExplores,
            onToggleRefresh, toolClickListener, stepActionListener, haptics, subagentMap, true, null);
    }

    static View buildTurnActivityView(final Context ctx, final Theme theme,
                                      final ApiClient api, final String convId,
                                      final Models.TimelineItem item,
                                      final String latestFocus,
                                      final boolean showThinking,
                                      final boolean showTools,
                                      final Set<Integer> toggledSteps,
                                      final Set<String> expandedExplores,
                                      final Runnable onToggleRefresh,
                                      final ToolClickListener toolClickListener,
                                      final StepActionListener stepActionListener,
                                      final Haptics haptics,
                                      final Map<String, Models.SubagentItem> subagentMap,
                                      final boolean fullProgressMode,
                                      final Set<String> expandedInlineBlocks) {
        return buildTurnActivityView(ctx, theme, api, convId, item, latestFocus,
            showThinking, showTools, toggledSteps, expandedExplores,
            onToggleRefresh, toolClickListener, stepActionListener, haptics,
            subagentMap, fullProgressMode, expandedInlineBlocks, true);
    }

    static View buildTurnActivityView(final Context ctx, final Theme theme,
                                      final ApiClient api, final String convId,
                                      final Models.TimelineItem item,
                                      final String latestFocus,
                                      final boolean showThinking,
                                      final boolean showTools,
                                      final Set<Integer> toggledSteps,
                                      final Set<String> expandedExplores,
                                      final Runnable onToggleRefresh,
                                      final ToolClickListener toolClickListener,
                                      final StepActionListener stepActionListener,
                                      final Haptics haptics,
                                      final Map<String, Models.SubagentItem> subagentMap,
                                      final boolean fullProgressMode,
                                      final Set<String> expandedInlineBlocks,
                                      final boolean isLatestTurn) {
        final Models.TurnActivity act = item.activity;
        if (act == null && !item.isLive) return null;

        boolean hasThoughts = act != null && showThinking && !act.thoughts.isEmpty();
        boolean hasTools = act != null && showTools && !act.steps.isEmpty();
        boolean hasEvents = false;
        if (act != null && !act.events.isEmpty()) {
            for (Models.ActivityEvent ev : act.events) {
                if ("phase".equals(ev.type) && ev.text != null && !ev.text.trim().isEmpty()) { hasEvents = true; break; }
                if ("thought".equals(ev.type) && showThinking && ev.text != null && !ev.text.trim().isEmpty()) { hasEvents = true; break; }
                if ("step".equals(ev.type) && showTools && ev.stepIndex >= 0 && ev.stepIndex < act.steps.size()) { hasEvents = true; break; }
            }
        }
        if (!hasThoughts && !hasTools && !hasEvents && !item.isLive) return null;

        final Set<String> inlineState = expandedInlineBlocks != null ? expandedInlineBlocks : expandedExplores;
        final String liveTurnCloseKey = "turn_live_closed:" + item.stepIndex;
        // In Full Progress mode, keep live/latest assistant turn expanded by default while older completed turns
        // stay compact until tapped (cuts view-tree inflation by 60-85% on conversation open).
        final boolean defaultOpen = fullProgressMode ? (item.isLive || isLatestTurn) : item.isLive;
        final boolean isExpanded = fullProgressMode
            ? (defaultOpen ? !toggledSteps.contains(item.stepIndex) : toggledSteps.contains(item.stepIndex))
            : (item.isLive
                ? (inlineState == null || !inlineState.contains(liveTurnCloseKey))
                : toggledSteps.contains(item.stepIndex));
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 9), Theme.dp(ctx, 5));
        int hdrFill = item.isLive
            ? Theme.withAlpha(theme.GREEN, theme.lightMode ? 22 : 26)
            : (item.wasStopped
                ? Theme.withAlpha(theme.STOPPED, theme.lightMode ? 18 : 22)
                : Theme.withAlpha(theme.INK, theme.lightMode ? 10 : 14));
        int hdrRim = item.isLive
            ? Theme.withAlpha(theme.GREEN, 68)
            : (item.wasStopped
                ? Theme.withAlpha(theme.STOPPED, 64)
                : Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 20));
        header.setBackground(Theme.hoverBorderedBg(
            hdrFill, theme.SURFACE_HOVER, hdrRim, Math.max(1, Theme.dp(ctx, 0.75f)), Theme.dp(ctx, 99)));
        header.setClickable(true);
        Spring.attachPressSpring(header, 0.97f);
        FlipAnimator.tag(header, "act_hdr:" + item.stepIndex);
        header.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (!fullProgressMode && item.isLive && inlineState != null) {
                if (inlineState.contains(liveTurnCloseKey)) inlineState.remove(liveTurnCloseKey);
                else inlineState.add(liveTurnCloseKey);
            } else {
                if (toggledSteps.contains(item.stepIndex)) toggledSteps.remove(item.stepIndex);
                else toggledSteps.add(item.stepIndex);
            }
            onToggleRefresh.run();
        });

        if (item.isLive) {
            View dot = new View(ctx);
            dot.setBackground(new Theme.HaloDotDrawable(theme.GREEN, true));
            dot.setTag("pulse_halo_dot");
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 10), Theme.dp(ctx, 10));
            dLp.rightMargin = dpPx(ctx, 6);
            header.addView(dot, dLp);
        } else if (item.wasStopped) {
            ImageView si = new ImageView(ctx);
            si.setImageDrawable(new AgIcons("stop_circle", theme.STOPPED).size(Theme.dp(ctx, 12)));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 12), Theme.dp(ctx, 12));
            sLp.rightMargin = Theme.dp(ctx, 6);
            header.addView(si, sLp);
        }

        String label;
        int stepTotal = act != null ? act.steps.size() : 0;
        if (item.isLive) {
            label = (latestFocus != null && !latestFocus.isEmpty()) ? Models.shortenInlinePaths(latestFocus) : "Working\u2026";
        } else if (item.wasStopped) {
            label = (act != null && act.durationSec > 0)
                ? ("Stopped \u00b7 " + Models.formatDuration(act.durationSec))
                : "Stopped";
        } else if (!hasTools && hasThoughts && act != null) {
            label = "Thought for " + Models.formatDuration(act.durationSec);
        } else {
            String dur = Models.formatDuration(act != null ? act.durationSec : 1);
            label = stepTotal > 0 ? ("Worked " + dur + " \u00b7 " + stepTotal + (stepTotal == 1 ? " step" : " steps"))
                : ("Worked for " + dur);
        }
        int lblColor = item.isLive ? theme.INK : (item.wasStopped ? theme.STOPPED : theme.MUTED);
        TextView lblTv = text(ctx, label, 12.4f, lblColor, item.isLive || item.wasStopped);
        lblTv.setFontFeatureSettings("tnum");
        lblTv.setSingleLine(true);
        lblTv.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(lblTv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (hasThoughts || hasTools || hasEvents) {
            ImageView chev = new ImageView(ctx);
            chev.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(Theme.dp(ctx, 12)));
            chev.setRotation(isExpanded ? 90f : 0f);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13));
            cLp.leftMargin = Theme.dp(ctx, 5);
            header.addView(chev, cLp);
        }

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = isExpanded ? Theme.dp(ctx, 6) : Theme.dp(ctx, 4);
        wrap.addView(header, hdrLp);

        if (isExpanded && (hasThoughts || hasTools || hasEvents)) {
            LinearLayout tree = new LinearLayout(ctx);
            tree.setOrientation(LinearLayout.HORIZONTAL);
            FlipAnimator.tag(tree, "act_tree:" + item.stepIndex);

            View guide = new View(ctx);
            guide.setBackgroundColor(item.isLive ? Theme.withAlpha(theme.GREEN, 120) : theme.BORDER_SUBTLE);
            LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                Math.max(1, Theme.dp(ctx, 1.5f)), ViewGroup.LayoutParams.MATCH_PARENT);
            gLp.leftMargin = Theme.dp(ctx, 4);
            gLp.rightMargin = Theme.dp(ctx, 12);
            gLp.topMargin = Theme.dp(ctx, 2);
            gLp.bottomMargin = Theme.dp(ctx, 4);
            tree.addView(guide, gLp);

            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            tree.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (hasEvents) {
                int evIdx = 0;
                int groupSeq = 0;
                while (evIdx < act.events.size()) {
                    Models.ActivityEvent ev = act.events.get(evIdx);
                    if ("phase".equals(ev.type)) {
                        if (ev.text != null && !ev.text.trim().isEmpty()) {
                            body.addView(buildPhaseMilestoneRow(ctx, theme, ev.text.trim()));
                        }
                        evIdx++;
                    } else if ("thought".equals(ev.type)) {
                        if (showThinking && ev.text != null && !ev.text.trim().isEmpty()) {
                            String tKey = "th:" + item.stepIndex + ":" + evIdx;
                            body.addView(buildThoughtBlock(ctx, theme, ev.text.trim(), tKey, inlineState, onToggleRefresh, haptics));
                        }
                        evIdx++;
                    } else if ("step".equals(ev.type) && showTools
                            && ev.stepIndex >= 0 && ev.stepIndex < act.steps.size()) {
                        Models.ToolCallItem step = act.steps.get(ev.stepIndex);
                        if (isAgentDelegationStep(step)) {
                            int batchStart = evIdx;
                            List<Models.ToolCallItem> agBatch = new ArrayList<>();
                            List<Integer> agStepIndices = new ArrayList<>();
                            while (evIdx < act.events.size()) {
                                Models.ActivityEvent nxt = act.events.get(evIdx);
                                if (!"step".equals(nxt.type) || nxt.stepIndex < 0 || nxt.stepIndex >= act.steps.size()) break;
                                Models.ToolCallItem ns = act.steps.get(nxt.stepIndex);
                                if (!isAgentDelegationStep(ns)) break;
                                agBatch.add(ns);
                                agStepIndices.add(nxt.stepIndex);
                                evIdx++;
                            }
                            appendAgentOrchestrationAccordion(ctx, theme, api, convId, item.stepIndex, batchStart,
                                item.isLive, agBatch, agStepIndices, subagentMap, inlineState, onToggleRefresh,
                                toolClickListener, stepActionListener, haptics, body);
                        } else if (!fullProgressMode && step.isReadOnly && step.media.isEmpty()) {
                            int batchStart = evIdx;
                            List<Models.ToolCallItem> batch = new ArrayList<>();
                            while (evIdx < act.events.size()) {
                                Models.ActivityEvent nxt = act.events.get(evIdx);
                                if (!"step".equals(nxt.type) || nxt.stepIndex < 0 || nxt.stepIndex >= act.steps.size()) break;
                                Models.ToolCallItem ns = act.steps.get(nxt.stepIndex);
                                if (!ns.isReadOnly || !ns.media.isEmpty() || isAgentDelegationStep(ns)) break;
                                batch.add(ns);
                                evIdx++;
                            }
                            appendCompactExploreOrStep(ctx, theme, api, convId, item.stepIndex, batchStart, groupSeq++,
                                batch, expandedExplores, inlineState, onToggleRefresh, toolClickListener,
                                stepActionListener, haptics, subagentMap, false, body);
                        } else {
                            String sKey = "st:" + item.stepIndex + ":" + ev.stepIndex;
                            View sr = buildTimelineStepNode(ctx, theme, api, convId, step, sKey,
                                subagentMap, fullProgressMode, inlineState, onToggleRefresh,
                                toolClickListener, stepActionListener, haptics);
                            FlipAnimator.tag(sr, "act_step:" + item.stepIndex + ":" + ev.stepIndex);
                            body.addView(sr);
                            evIdx++;
                        }
                    } else {
                        evIdx++;
                    }
                }
            } else {
                // Fallback for older cached transcripts without chronological events[]
                if (hasThoughts) {
                    for (int ti = 0; ti < act.thoughts.size(); ti++) {
                        String tKey = "th:" + item.stepIndex + ":" + ti;
                        body.addView(buildThoughtBlock(ctx, theme, act.thoughts.get(ti), tKey, inlineState, onToggleRefresh, haptics));
                    }
                }
                if (hasTools) {
                    int idx = 0;
                    int groupSeq = 0;
                    while (idx < act.steps.size()) {
                        Models.ToolCallItem step = act.steps.get(idx);
                        if (isAgentDelegationStep(step)) {
                            int batchStart = idx;
                            List<Models.ToolCallItem> agBatch = new ArrayList<>();
                            List<Integer> agStepIndices = new ArrayList<>();
                            while (idx < act.steps.size() && isAgentDelegationStep(act.steps.get(idx))) {
                                agBatch.add(act.steps.get(idx));
                                agStepIndices.add(idx);
                                idx++;
                            }
                            appendAgentOrchestrationAccordion(ctx, theme, api, convId, item.stepIndex, batchStart,
                                item.isLive, agBatch, agStepIndices, subagentMap, inlineState, onToggleRefresh,
                                toolClickListener, stepActionListener, haptics, body);
                        } else if (!fullProgressMode && step.isReadOnly && step.media.isEmpty()) {
                            int batchStart = idx;
                            List<Models.ToolCallItem> batch = new ArrayList<>();
                            while (idx < act.steps.size() && act.steps.get(idx).isReadOnly
                                    && act.steps.get(idx).media.isEmpty()
                                    && !isAgentDelegationStep(act.steps.get(idx))) {
                                batch.add(act.steps.get(idx));
                                idx++;
                            }
                            appendCompactExploreOrStep(ctx, theme, api, convId, item.stepIndex, batchStart, groupSeq++,
                                batch, expandedExplores, inlineState, onToggleRefresh, toolClickListener,
                                stepActionListener, haptics, subagentMap, false, body);
                        } else {
                            String sKey = "st:" + item.stepIndex + ":" + idx;
                            View sr = buildTimelineStepNode(ctx, theme, api, convId, step, sKey,
                                subagentMap, fullProgressMode, inlineState, onToggleRefresh,
                                toolClickListener, stepActionListener, haptics);
                            FlipAnimator.tag(sr, "act_step:" + item.stepIndex + ":" + idx);
                            body.addView(sr);
                            idx++;
                        }
                    }
                }
            }

            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            trLp.bottomMargin = Theme.dp(ctx, 8);
            wrap.addView(tree, trLp);
        }

        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.bottomMargin = Theme.dp(ctx, 4);
        wrap.setLayoutParams(wLp);
        return wrap;
    }

    private static View buildPhaseMilestoneRow(Context ctx, Theme theme, String phaseText) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Theme.dp(ctx, 5), 0, Theme.dp(ctx, 4));
        View dot = new View(ctx);
        dot.setBackground(Theme.circle(theme.BLUE_TEXT, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 5), Theme.dp(ctx, 5));
        dLp.rightMargin = Theme.dp(ctx, 7);
        row.addView(dot, dLp);
        TextView tv = text(ctx, phaseText, 12.5f, theme.INK, true);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private static View buildThoughtBlock(final Context ctx, final Theme theme, final String rawThought,
                                          final String toggleKey, final Set<String> expandedSet,
                                          final Runnable onToggleRefresh, final Haptics haptics) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 2);
        cLp.bottomMargin = Theme.dp(ctx, 8);
        col.setLayoutParams(cLp);

        String[] lines = rawThought.split("\\r?\\n");
        final boolean isLong = rawThought.length() > 680 || lines.length > 10;
        final boolean isOpen = expandedSet != null && expandedSet.contains(toggleKey);

        TextView thinkTv = text(ctx, rawThought, 12.5f, theme.MUTED, false);
        thinkTv.setLineSpacing(Theme.dp(ctx, 3), 1.06f);
        thinkTv.setTextIsSelectable(true);
        if (isLong && !isOpen) {
            thinkTv.setMaxLines(10);
            thinkTv.setEllipsize(TextUtils.TruncateAt.END);
        }
        col.addView(thinkTv);

        if (isLong && expandedSet != null) {
            String toggleLabel = isOpen
                ? "Collapse thought"
                : ("Show full thought (" + Math.max(lines.length, rawThought.length() / 65) + " lines)");
            TextView moreTv = text(ctx, toggleLabel, 12f, theme.BLUE_TEXT, true);
            moreTv.setPadding(0, Theme.dp(ctx, 6), Theme.dp(ctx, 12), Theme.dp(ctx, 6));
            moreTv.setClickable(true);
            moreTv.setOnClickListener(v -> {
                if (haptics != null) haptics.tick(v);
                if (expandedSet.contains(toggleKey)) expandedSet.remove(toggleKey);
                else expandedSet.add(toggleKey);
                if (onToggleRefresh != null) onToggleRefresh.run();
            });
            col.addView(moreTv);
        }
        return col;
    }

    private static void appendCompactExploreOrStep(Context ctx, Theme theme, ApiClient api, String convId,
                                                   int turnStepIdx, int batchStart, int groupSeq,
                                                   List<Models.ToolCallItem> batch,
                                                   Set<String> expandedExplores, Set<String> inlineState,
                                                   Runnable onToggleRefresh, ToolClickListener toolClickListener,
                                                   StepActionListener stepActionListener, Haptics haptics,
                                                   Map<String, Models.SubagentItem> subagentMap,
                                                   boolean fullProgressMode, LinearLayout body) {
        if (batch.size() >= 2) {
            final String expKey = turnStepIdx + ":" + groupSeq;
            final boolean expOpen = expandedExplores.contains(expKey);
            LinearLayout expRow = new LinearLayout(ctx);
            expRow.setOrientation(LinearLayout.HORIZONTAL);
            expRow.setGravity(Gravity.CENTER_VERTICAL);
            expRow.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 3));
            expRow.setClickable(true);
            Spring.attachPressSpring(expRow, 0.985f);
            FlipAnimator.tag(expRow, "act_exp_hdr:" + expKey);
            expRow.setOnClickListener(v -> {
                if (haptics != null) haptics.tick(v);
                if (expOpen) expandedExplores.remove(expKey);
                else expandedExplores.add(expKey);
                onToggleRefresh.run();
            });
            expRow.addView(text(ctx, "Explored " + batch.size() + " files", 12.5f, theme.MUTED, false));
            ImageView ec = new ImageView(ctx);
            ec.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(Theme.dp(ctx, 12)));
            ec.setRotation(expOpen ? 90f : 0f);
            LinearLayout.LayoutParams ecLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13));
            ecLp.leftMargin = Theme.dp(ctx, 4);
            expRow.addView(ec, ecLp);
            body.addView(expRow);

            if (expOpen) {
                LinearLayout sub = new LinearLayout(ctx);
                sub.setOrientation(LinearLayout.VERTICAL);
                sub.setPadding(Theme.dp(ctx, 12), 0, 0, Theme.dp(ctx, 4));
                FlipAnimator.tag(sub, "act_exp_sub:" + expKey);
                for (int bIdx = 0; bIdx < batch.size(); bIdx++) {
                    View sr = buildTimelineStepNode(ctx, theme, api, convId, batch.get(bIdx),
                        "st:" + turnStepIdx + ":" + batchStart + ":" + bIdx,
                        subagentMap, fullProgressMode, inlineState, onToggleRefresh,
                        toolClickListener, stepActionListener, haptics);
                    sub.addView(sr);
                }
                body.addView(sub);
            }
        } else if (!batch.isEmpty()) {
            View sr = buildTimelineStepNode(ctx, theme, api, convId, batch.get(0),
                "st:" + turnStepIdx + ":" + batchStart,
                subagentMap, fullProgressMode, inlineState, onToggleRefresh,
                toolClickListener, stepActionListener, haptics);
            body.addView(sr);
        }
    }

    static View buildInlineMediaStrip(Context ctx, Theme theme, ApiClient api, String convId,
                                      List<Models.MediaItem> mediaList, int thumbWdp, int thumbHdp,
                                      StepActionListener actionListener, Haptics haptics) {
        if (mediaList == null || mediaList.isEmpty()) return null;
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 4));

        for (int i = 0; i < mediaList.size(); i++) {
            final Models.MediaItem mi = mediaList.get(i);
            final int idx = i;
            final boolean isVid = mi.isVideo();
            final boolean isAud = !isVid && mi.isAudio();

            FrameLayout tile = new FrameLayout(ctx);
            tile.setBackground(Theme.rect(isVid ? 0xFF0E1015 : theme.SURFACE_ALT, Color.TRANSPARENT,
                0, Theme.dp(ctx, 10)));
            tile.setClipToOutline(true);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                Theme.dp(ctx, thumbWdp), Theme.dp(ctx, thumbHdp));
            tLp.rightMargin = Theme.dp(ctx, 7);
            tile.setLayoutParams(tLp);

            final ImageView iv = new ImageView(ctx);
            iv.setScaleType(isAud ? ImageView.ScaleType.CENTER : ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(new AgIcons(isVid ? "video" : (isAud ? "audio" : "image"),
                isAud ? theme.GREEN : theme.FAINT).size(Theme.dp(ctx, isAud ? 22 : 18)));
            tile.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            if (isVid) {
                FrameLayout playRing = new FrameLayout(ctx);
                playRing.setBackground(Theme.circle(0xB80A0B0E, 0x66FFFFFF, Math.max(1, Theme.dp(ctx, 1f))));
                ImageView playIc = new ImageView(ctx);
                playIc.setImageDrawable(new AgIcons("play", 0xFFFFFFFF).size(Theme.dp(ctx, 14)));
                playRing.addView(playIc, new FrameLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14), Gravity.CENTER));
                tile.addView(playRing, new FrameLayout.LayoutParams(
                    Theme.dp(ctx, 30), Theme.dp(ctx, 30), Gravity.CENTER));

                TextView vidPill = boldText(ctx, "VID", 8.5f, 0xFFF4F4F5);
                vidPill.setPadding(Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f));
                vidPill.setBackground(Theme.rect(0xC00A0B0E, Color.TRANSPARENT, 0, Theme.dp(ctx, 4)));
                FrameLayout.LayoutParams vLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
                vLp.topMargin = Theme.dp(ctx, 4);
                vLp.rightMargin = Theme.dp(ctx, 4);
                tile.addView(vidPill, vLp);
            } else if (isAud) {
                TextView audPill = boldText(ctx, "AUD", 8.5f, theme.GREEN);
                audPill.setPadding(Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f));
                audPill.setBackground(Theme.rect(theme.GREEN_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 4)));
                FrameLayout.LayoutParams aLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
                aLp.topMargin = Theme.dp(ctx, 4);
                aLp.rightMargin = Theme.dp(ctx, 4);
                tile.addView(audPill, aLp);

                TextView fnTv = text(ctx, mi.name, 9.5f, theme.MUTED, false);
                fnTv.setSingleLine(true);
                fnTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                fnTv.setGravity(Gravity.CENTER_HORIZONTAL);
                fnTv.setPadding(Theme.dp(ctx, 4), 0, Theme.dp(ctx, 4), Theme.dp(ctx, 4));
                tile.addView(fnTv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            }

            tile.setClickable(true);
            Spring.attachPressSpring(tile, 0.96f);
            tile.setOnClickListener(v -> {
                if (haptics != null) haptics.tick(v);
                if (actionListener != null) actionListener.onMediaClick(mediaList, idx);
            });

            strip.addView(tile);

            final String thumbUrl = isVid
                ? ((mi.thumbUrlPath != null && !mi.thumbUrlPath.isEmpty())
                    ? mi.thumbUrlPath
                    : MarkdownRenderer.resolveVideoThumbUrl(convId, !mi.path.isEmpty() ? mi.path : mi.urlPath))
                : (isAud ? "" : ((mi.urlPath != null && !mi.urlPath.isEmpty())
                    ? mi.urlPath
                    : MarkdownRenderer.resolveImageUrl(convId, mi.path)));
            if (api != null && !thumbUrl.isEmpty()) {
                iv.setTag(thumbUrl);
                Bitmap memHit = api.getCachedBitmapMemoryOnly(thumbUrl, 360);
                if (memHit != null) {
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setAlpha(1f);
                    iv.setImageBitmap(memHit);
                } else {
                    THUMB_EXEC.execute(() -> {
                        try {
                            Bitmap bmp = api.fetchBitmap(thumbUrl, 360);
                            MAIN_HANDLER.post(() -> {
                                if (iv.isAttachedToWindow() && thumbUrl.equals(iv.getTag())) {
                                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                    iv.setAlpha(0f);
                                    iv.setImageBitmap(bmp);
                                    Spring.springAlpha(iv, 1f, 620f, 34f, null);
                                }
                            });
                        } catch (Exception ignored) {}
                    });
                }
            }
        }
        hsv.addView(strip);
        return hsv;
    }

    private static boolean resolveAccordionOpen(Set<String> state, String baseKey, boolean defaultOpen) {
        if (state != null) {
            if (state.contains(baseKey + "=1")) return true;
            if (state.contains(baseKey + "=0")) return false;
        }
        return defaultOpen;
    }

    private static void toggleAccordionState(Set<String> state, String baseKey, boolean currentlyOpen) {
        if (state == null) return;
        state.remove(baseKey);
        if (currentlyOpen) {
            state.remove(baseKey + "=1");
            state.add(baseKey + "=0");
        } else {
            state.remove(baseKey + "=0");
            state.add(baseKey + "=1");
        }
    }

    private static boolean isAgentDelegationStep(Models.ToolCallItem tc) {
        if (tc == null) return false;
        return "subagent".equals(tc.kind)
            || "browser".equals(tc.kind)
            || "workflow".equals(tc.kind)
            || (tc.agentAction != null && !tc.agentAction.isEmpty());
    }

    private static String agentActionBadgeText(Models.ToolCallItem tc) {
        String a = tc.agentAction != null ? tc.agentAction.toLowerCase(Locale.US) : "";
        String t = tc.agentType != null ? tc.agentType.toLowerCase(Locale.US) : "";
        if ("acp".equals(t) || "gemini_acp".equals(t)) return "ACP";
        if ("delegate_cli".equals(a) || "cli_exec".equals(a)) return "CLI AGENT";
        if ("message".equals(a)) return "MESSAGED";
        if ("swarm".equals(a) || a.startsWith("swarm_")) return "SWARM";
        if ("workflow".equals(a) || "workflow".equals(tc.kind)) return "WORKFLOW";
        if ("wait".equals(a)) return "WAITING";
        if ("stop".equals(a) || "kill".equals(a)) return "STOPPED";
        if ("resume".equals(a)) return "RESUMED";
        if ("manage".equals(a) || "define".equals(a)) return "AGENT";
        if ("browser".equals(tc.kind)) return "BROWSER";
        return "DELEGATED";
    }

    private static String agentRoleTitle(Models.ToolCallItem tc, Models.SubagentItem linkedSa) {
        if (tc.agentRole != null && !tc.agentRole.isEmpty()) return tc.agentRole;
        if (linkedSa != null && linkedSa.role != null && !linkedSa.role.isEmpty()) return linkedSa.role;
        if (tc.summary != null && !tc.summary.isEmpty()) return tc.summary;
        return tc.label != null ? tc.label : "Agent";
    }

    private static void appendAgentOrchestrationAccordion(final Context ctx, final Theme theme, final ApiClient api,
                                                          final String convId, final int turnStepIdx, final int batchStart,
                                                          final boolean turnIsLive,
                                                          final List<Models.ToolCallItem> batch,
                                                          final List<Integer> stepIndices,
                                                          final Map<String, Models.SubagentItem> subagentMap,
                                                          final Set<String> inlineState,
                                                          final Runnable onToggleRefresh,
                                                          final ToolClickListener clickListener,
                                                          final StepActionListener stepActionListener,
                                                          final Haptics haptics,
                                                          final LinearLayout body) {
        if (batch == null || batch.isEmpty()) return;
        if (batch.size() == 1) {
            Models.ToolCallItem tc = batch.get(0);
            int sIdx = stepIndices.get(0);
            Models.SubagentItem linkedSa = (subagentMap != null && tc.subagentConvId != null && !tc.subagentConvId.isEmpty())
                ? subagentMap.get(tc.subagentConvId) : null;
            View v = buildAgentDelegationCard(ctx, theme, api, convId, tc, linkedSa,
                turnStepIdx + ":" + sIdx, inlineState, onToggleRefresh, false,
                clickListener, stepActionListener, haptics);
            FlipAnimator.tag(v, "act_step:" + turnStepIdx + ":" + sIdx);
            body.addView(v);
            return;
        }

        int runningCount = 0;
        int errorCount = 0;
        boolean allSwarm = true;
        boolean allCli = true;
        boolean anyAcp = false;
        List<String> rolePreviewNames = new ArrayList<>();
        for (int i = 0; i < batch.size(); i++) {
            Models.ToolCallItem tc = batch.get(i);
            Models.SubagentItem sa = (subagentMap != null && tc.subagentConvId != null && !tc.subagentConvId.isEmpty())
                ? subagentMap.get(tc.subagentConvId) : null;
            boolean run = "RUNNING".equalsIgnoreCase(tc.status) || (sa != null && "running".equalsIgnoreCase(sa.derivedState));
            if (run) runningCount++;
            if ("ERROR".equalsIgnoreCase(tc.status)) errorCount++;
            String a = tc.agentAction != null ? tc.agentAction.toLowerCase(Locale.US) : "";
            String t = tc.agentType != null ? tc.agentType.toLowerCase(Locale.US) : "";
            if (!"swarm".equals(a) && !a.startsWith("swarm_")) allSwarm = false;
            if (!"delegate_cli".equals(a) && !"cli_exec".equals(a)) allCli = false;
            if ("acp".equals(t) || "gemini_acp".equals(t)) anyAcp = true;
            String rn = agentRoleTitle(tc, sa);
            if (!rn.isEmpty() && !rolePreviewNames.contains(rn)) rolePreviewNames.add(rn);
        }

        final String grpKey = "aggrp:" + turnStepIdx + ":" + batchStart;
        final boolean defaultOpen = runningCount > 0 || errorCount > 0 || turnIsLive;
        final boolean isOpen = resolveAccordionOpen(inlineState, grpKey, defaultOpen);

        int accentFg = runningCount > 0 ? theme.GREEN
            : (errorCount > 0 ? theme.RED : (allSwarm ? theme.PURPLE : theme.BLUE_TEXT));
        int accentBg = runningCount > 0 ? theme.GREEN_BG
            : (errorCount > 0 ? theme.RED_BG : (allSwarm ? theme.PURPLE_BG : theme.BLUE_SUBTLE));
        int borderCol = runningCount > 0 ? Theme.withAlpha(theme.GREEN, 95)
            : (errorCount > 0 ? Theme.withAlpha(theme.RED, 95) : theme.BORDER_SUBTLE);

        LinearLayout grp = new LinearLayout(ctx);
        grp.setOrientation(LinearLayout.VERTICAL);
        grp.setBackground(Theme.rect(theme.SURFACE, borderCol, Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 13)));
        FlipAnimator.tag(grp, "act_aggrp:" + turnStepIdx + ":" + batchStart);

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 9), Theme.dp(ctx, 10), Theme.dp(ctx, 9));
        hdr.setClickable(true);
        Spring.attachPressSpring(hdr, 0.988f);
        hdr.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (inlineState != null) {
                toggleAccordionState(inlineState, grpKey, isOpen);
                if (onToggleRefresh != null) onToggleRefresh.run();
            }
        });

        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new AgIcons("subagent", accentFg).size(Theme.dp(ctx, 15)));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15));
        icLp.rightMargin = Theme.dp(ctx, 8);
        hdr.addView(icon, icLp);

        String titlePrefix = allSwarm ? "Swarm \u00b7 "
            : (anyAcp ? "ACP Orchestration \u00b7 " : (allCli ? "Delegated " : "Orchestrated "));
        String unit = allSwarm ? "workers" : (allCli ? "CLI agents" : "agents");
        String titleStr = titlePrefix + batch.size() + " " + unit;
        TextView titleTv = boldText(ctx, titleStr, 12.8f, theme.INK);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String statText = runningCount > 0 ? (runningCount + " live")
            : (errorCount > 0 ? (errorCount + " failed") : (batch.size() + " done"));
        TextView statPill = boldText(ctx, statText, 10f, accentFg);
        statPill.setPadding(Theme.dp(ctx, 7), Theme.dp(ctx, 2), Theme.dp(ctx, 7), Theme.dp(ctx, 2));
        statPill.setBackground(Theme.rect(accentBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = Theme.dp(ctx, 6);
        stLp.rightMargin = Theme.dp(ctx, 6);
        hdr.addView(statPill, stLp);

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(Theme.dp(ctx, 14)));
        chev.setRotation(isOpen ? 90f : 0f);
        hdr.addView(chev, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));

        grp.addView(hdr);

        if (!isOpen) {
            if (!rolePreviewNames.isEmpty()) {
                StringBuilder prevSb = new StringBuilder();
                int shown = Math.min(3, rolePreviewNames.size());
                for (int i = 0; i < shown; i++) {
                    if (i > 0) prevSb.append(" \u00b7 ");
                    prevSb.append(rolePreviewNames.get(i));
                }
                if (rolePreviewNames.size() > shown) {
                    prevSb.append(" \u00b7 +").append(rolePreviewNames.size() - shown);
                }
                TextView pTv = text(ctx, prevSb.toString(), 11.2f, theme.MUTED, false);
                pTv.setSingleLine(true);
                pTv.setEllipsize(TextUtils.TruncateAt.END);
                pTv.setPadding(Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11), Theme.dp(ctx, 9));
                pTv.setClickable(true);
                pTv.setOnClickListener(v -> hdr.performClick());
                grp.addView(pTv);
            }
        } else {
            LinearLayout innerRow = new LinearLayout(ctx);
            innerRow.setOrientation(LinearLayout.HORIZONTAL);
            innerRow.setPadding(Theme.dp(ctx, 10), 0, Theme.dp(ctx, 8), Theme.dp(ctx, 8));

            View rail = new View(ctx);
            rail.setBackgroundColor(runningCount > 0 ? Theme.withAlpha(theme.GREEN, 130) : theme.BORDER_SUBTLE);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                Math.max(1, Theme.dp(ctx, 1.5f)), ViewGroup.LayoutParams.MATCH_PARENT);
            rLp.leftMargin = Theme.dp(ctx, 6);
            rLp.rightMargin = Theme.dp(ctx, 9);
            rLp.topMargin = Theme.dp(ctx, 2);
            rLp.bottomMargin = Theme.dp(ctx, 4);
            innerRow.addView(rail, rLp);

            LinearLayout childCol = new LinearLayout(ctx);
            childCol.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < batch.size(); i++) {
                Models.ToolCallItem tc = batch.get(i);
                int sIdx = stepIndices.get(i);
                Models.SubagentItem linkedSa = (subagentMap != null && tc.subagentConvId != null && !tc.subagentConvId.isEmpty())
                    ? subagentMap.get(tc.subagentConvId) : null;
                View cv = buildAgentDelegationCard(ctx, theme, api, convId, tc, linkedSa,
                    turnStepIdx + ":" + sIdx, inlineState, onToggleRefresh, true,
                    clickListener, stepActionListener, haptics);
                FlipAnimator.tag(cv, "act_step:" + turnStepIdx + ":" + sIdx);
                childCol.addView(cv);
            }
            innerRow.addView(childCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            grp.addView(innerRow);
        }

        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.topMargin = Theme.dp(ctx, 4);
        gLp.bottomMargin = Theme.dp(ctx, 8);
        grp.setLayoutParams(gLp);
        body.addView(grp);
    }

    private static View buildInlineErrorCard(final Context ctx, final Theme theme,
                                             final Models.ToolCallItem tc,
                                             final ToolClickListener clickListener,
                                             final Haptics haptics) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 9), Theme.dp(ctx, 11), Theme.dp(ctx, 9));
        boolean isRateLimit = (tc.label != null && tc.label.contains("429"))
            || (tc.summary != null && tc.summary.toLowerCase(Locale.US).contains("429"));
        int fg = isRateLimit ? theme.AMBER : theme.RED;
        int bg = isRateLimit ? theme.AMBER_BG : theme.RED_BG;
        card.setBackground(Theme.rect(bg, Theme.withAlpha(fg, 90), Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 11)));
        card.setClickable(true);
        Spring.attachPressSpring(card, 0.985f);
        card.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (clickListener != null) clickListener.onToolClick(tc);
        });

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(ctx);
        ic.setImageDrawable(new AgIcons("warning", fg).size(Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
        iLp.rightMargin = Theme.dp(ctx, 7);
        hdr.addView(ic, iLp);

        String title = (tc.label != null && !tc.label.isEmpty()) ? tc.label : "API Error";
        TextView tTv = boldText(ctx, title, 12f, fg);
        tTv.setSingleLine(true);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(tTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView detTv = text(ctx, "Details \u203a", 10.5f, fg, true);
        hdr.addView(detTv);
        card.addView(hdr);

        String detail = (tc.summary != null && !tc.summary.isEmpty()) ? tc.summary : tc.lastOutputLine;
        if (detail != null && !detail.trim().isEmpty() && !detail.equalsIgnoreCase(title)) {
            TextView dTv = text(ctx, detail.trim(), 11.5f, theme.INK, false);
            dTv.setMaxLines(3);
            dTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = Theme.dp(ctx, 4);
            card.addView(dTv, dLp);
        }

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 4);
        cLp.bottomMargin = Theme.dp(ctx, 6);
        card.setLayoutParams(cLp);
        return card;
    }

    private static View buildAgentDelegationCard(final Context ctx, final Theme theme, final ApiClient api, final String convId,
                                                 final Models.ToolCallItem tc, final Models.SubagentItem linkedSa,
                                                 final String toggleKey, final Set<String> inlineState,
                                                 final Runnable onToggleRefresh, final boolean insideGroup,
                                                 final ToolClickListener clickListener,
                                                 final StepActionListener stepActionListener,
                                                 final Haptics haptics) {
        final boolean isRunning = "RUNNING".equalsIgnoreCase(tc.status)
            || (linkedSa != null && "running".equalsIgnoreCase(linkedSa.derivedState));
        final boolean isError = "ERROR".equalsIgnoreCase(tc.status);
        final boolean isStopped = "STOPPED".equalsIgnoreCase(tc.status);
        final boolean isCliAgent = "delegate_cli".equalsIgnoreCase(tc.agentAction) || "cli_exec".equalsIgnoreCase(tc.agentAction);

        final String accKey = "ag:" + (toggleKey != null ? toggleKey : "0:0");
        final boolean defaultOpen = isRunning || isError;
        final boolean isExpanded = resolveAccordionOpen(inlineState, accKey, defaultOpen);

        int accentFg = isRunning ? theme.GREEN
            : (isError ? theme.RED
            : (isStopped ? theme.STOPPED
            : ("workflow".equals(tc.kind) || "swarm".equalsIgnoreCase(tc.agentAction) || (tc.agentAction != null && tc.agentAction.startsWith("swarm_")) ? theme.PURPLE
            : (isCliAgent ? theme.AMBER : theme.BLUE_TEXT))));
        int accentBg = isRunning ? theme.GREEN_BG
            : (isError ? theme.RED_BG
            : (isStopped ? theme.STOPPED_BG
            : ("workflow".equals(tc.kind) || "swarm".equalsIgnoreCase(tc.agentAction) || (tc.agentAction != null && tc.agentAction.startsWith("swarm_")) ? theme.PURPLE_BG
            : (isCliAgent ? theme.AMBER_BG : theme.BLUE_SUBTLE))));
        int borderCol = isRunning ? Theme.withAlpha(theme.GREEN, 95)
            : (isError ? Theme.withAlpha(theme.RED, 95) : theme.BORDER_SUBTLE);
        int cardBg = insideGroup ? theme.SURFACE_ALT : theme.SURFACE;

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 8), Theme.dp(ctx, 10), Theme.dp(ctx, 8));
        card.setBackground(Theme.rect(cardBg, insideGroup && !isRunning && !isError ? Color.TRANSPARENT : borderCol,
            Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, insideGroup ? 10 : 12)));

        // Accordion Header Row: Action Pill + Target Role + Live Timer / Finite Status + Chevron
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setClickable(true);
        Spring.attachPressSpring(hdr, 0.985f);
        hdr.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (inlineState != null && onToggleRefresh != null) {
                toggleAccordionState(inlineState, accKey, isExpanded);
                onToggleRefresh.run();
            } else if (linkedSa != null && stepActionListener != null) {
                stepActionListener.onInspectSubagent(linkedSa);
            } else if (clickListener != null) {
                clickListener.onToolClick(tc);
            }
        });

        TextView actionPill = boldText(ctx, agentActionBadgeText(tc), 9.5f, accentFg);
        actionPill.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 2), Theme.dp(ctx, 6), Theme.dp(ctx, 2));
        actionPill.setBackground(Theme.rect(accentBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 5)));
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        apLp.rightMargin = Theme.dp(ctx, 7);
        hdr.addView(actionPill, apLp);

        final String roleTitle = agentRoleTitle(tc, linkedSa);
        TextView roleTv = boldText(ctx, roleTitle, insideGroup ? 12.5f : 13f, theme.INK);
        roleTv.setSingleLine(true);
        roleTv.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(roleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        long effStart = tc.startedMs > 0L ? tc.startedMs : (linkedSa != null ? linkedSa.startedMs : 0L);
        if (isRunning) {
            String liveTxt = effStart > 0L
                ? ("Live \u00b7 " + Models.formatDuration((int) Math.max(0L, (System.currentTimeMillis() - effStart) / 1000L)))
                : "Live";
            TextView liveTv = boldText(ctx, liveTxt, 10.5f, theme.GREEN);
            liveTv.setFontFeatureSettings("tnum");
            if (effStart > 0L) liveTv.setTag("live_timer:" + effStart);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.leftMargin = Theme.dp(ctx, 6);
            hdr.addView(liveTv, lLp);
        } else if (isError) {
            String errLbl = tc.exitCode != null ? ("Exit " + tc.exitCode) : "Failed";
            TextView erTv = boldText(ctx, errLbl, 10.5f, theme.RED);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.leftMargin = Theme.dp(ctx, 6);
            hdr.addView(erTv, eLp);
        } else if (isStopped) {
            TextView stTv = text(ctx, "Stopped", 10.5f, theme.STOPPED, true);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.leftMargin = Theme.dp(ctx, 6);
            hdr.addView(stTv, sLp);
        } else {
            int dur = tc.durationSec > 0 ? tc.durationSec : (linkedSa != null ? linkedSa.durationSec : 0);
            int stCnt = linkedSa != null ? linkedSa.stepCount : 0;
            StringBuilder doneSb = new StringBuilder("Done");
            if (dur > 0) doneSb.append(" \u00b7 ").append(Models.formatDuration(dur));
            if (stCnt > 0) doneSb.append(" \u00b7 ").append(stCnt).append(stCnt == 1 ? " step" : " steps");
            TextView dnTv = text(ctx, doneSb.toString(), 10.5f, theme.FAINT, false);
            dnTv.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = Theme.dp(ctx, 6);
            hdr.addView(dnTv, dLp);
        }

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(Theme.dp(ctx, 13)));
        chev.setRotation(isExpanded ? 90f : 0f);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13));
        chLp.leftMargin = Theme.dp(ctx, 5);
        hdr.addView(chev, chLp);

        card.addView(hdr);

        // Metadata values + brief + live/reply
        String effType = (tc.agentType != null && !tc.agentType.isEmpty())
            ? tc.agentType : (linkedSa != null ? linkedSa.typeName : "");
        String effModel = (tc.agentModel != null && !tc.agentModel.isEmpty())
            ? tc.agentModel : (linkedSa != null ? linkedSa.model : "");
        String brief = (tc.agentPrompt != null && !tc.agentPrompt.isEmpty())
            ? tc.agentPrompt
            : ((linkedSa != null && linkedSa.promptPreview != null && !linkedSa.promptPreview.isEmpty())
                ? linkedSa.promptPreview
                : ((!tc.summary.equalsIgnoreCase(roleTitle)) ? tc.summary : ""));
        String liveOrReply = isRunning
            ? ((linkedSa != null && linkedSa.activeTool != null && !linkedSa.activeTool.isEmpty())
                ? linkedSa.activeTool
                : ((tc.lastOutputLine != null && !tc.lastOutputLine.isEmpty()) ? tc.lastOutputLine : (linkedSa != null ? linkedSa.focus : "")))
            : ((linkedSa != null && linkedSa.replySnippet != null && !linkedSa.replySnippet.isEmpty())
                ? linkedSa.replySnippet
                : tc.lastOutputLine);

        if (!isExpanded) {
            // Compact 1-line summary when collapsed
            StringBuilder subSb = new StringBuilder();
            if (effType != null && !effType.isEmpty() && !"agent".equalsIgnoreCase(effType)) subSb.append(effType);
            if (effModel != null && !effModel.isEmpty() && !"inherit".equalsIgnoreCase(effModel)) {
                if (subSb.length() > 0) subSb.append(" \u00b7 ");
                subSb.append(Models.formatModelHuman(effModel));
            }
            String snippet = (liveOrReply != null && !liveOrReply.trim().isEmpty())
                ? liveOrReply.trim().replaceAll("\\s+", " ")
                : (brief != null ? brief.trim().replaceAll("\\s+", " ") : "");
            if (!snippet.isEmpty()) {
                if (subSb.length() > 0) subSb.append(" \u00b7 ");
                subSb.append(snippet);
            }
            if (subSb.length() > 0) {
                TextView subTv = text(ctx, subSb.toString(), 11.2f, theme.MUTED, false);
                subTv.setSingleLine(true);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                subTv.setClickable(true);
                subTv.setOnClickListener(v -> hdr.performClick());
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sLp.topMargin = Theme.dp(ctx, 3);
                card.addView(subTv, sLp);
            }
        } else {
            // Expanded Accordion Body
            StringBuilder metaSb = new StringBuilder();
            if (effType != null && !effType.isEmpty()) metaSb.append(effType);
            if (effModel != null && !effModel.isEmpty() && !"inherit".equalsIgnoreCase(effModel)) {
                if (metaSb.length() > 0) metaSb.append(" \u00b7 ");
                metaSb.append(Models.formatModelHuman(effModel));
            }
            if (tc.subagentConvIds.size() > 1) {
                if (metaSb.length() > 0) metaSb.append(" \u00b7 ");
                metaSb.append(tc.subagentConvIds.size()).append(" agents");
            }
            String freshStr = isRunning && tc.logMtimeMs > 0L ? Models.formatFreshnessAgo(tc.logMtimeMs) : "";
            if (!freshStr.isEmpty()) {
                if (metaSb.length() > 0) metaSb.append(" \u00b7 ");
                metaSb.append(freshStr);
            }
            if (metaSb.length() > 0) {
                TextView mTv = text(ctx, metaSb.toString(), 11f, theme.FAINT, false);
                mTv.setSingleLine(true);
                mTv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mLp.topMargin = Theme.dp(ctx, 3);
                card.addView(mTv, mLp);
            }

            if (brief != null && !brief.trim().isEmpty()) {
                TextView bTv = text(ctx, "\u201c" + brief.trim().replaceAll("\\s+", " ") + "\u201d", 12f, theme.MUTED, false);
                bTv.setMaxLines(2);
                bTv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLp.topMargin = Theme.dp(ctx, 5);
                card.addView(bTv, bLp);
            }

            int innerBoxBg = insideGroup ? theme.SURFACE : theme.SURFACE_ALT;
            if (isCliAgent && tc.commandLine != null && !tc.commandLine.isEmpty()) {
                TextView cmdTv = text(ctx, "$ " + tc.commandLine, 10.5f, theme.FAINT, false);
                cmdTv.setTypeface(Typeface.MONOSPACE);
                cmdTv.setMaxLines(2);
                cmdTv.setEllipsize(TextUtils.TruncateAt.END);
                cmdTv.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
                cmdTv.setBackground(Theme.rect(innerBoxBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = Theme.dp(ctx, 5);
                card.addView(cmdTv, cLp);
            }

            List<String> traceLines = new ArrayList<>();
            if (linkedSa != null && !linkedSa.recentSteps.isEmpty()) {
                int start = Math.max(0, linkedSa.recentSteps.size() - 3);
                for (int i = start; i < linkedSa.recentSteps.size(); i++) {
                    traceLines.add("\u21b3 " + linkedSa.recentSteps.get(i));
                }
            }
            if (!traceLines.isEmpty() || (liveOrReply != null && !liveOrReply.trim().isEmpty())) {
                LinearLayout traceBox = new LinearLayout(ctx);
                traceBox.setOrientation(LinearLayout.VERTICAL);
                traceBox.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 6), Theme.dp(ctx, 9), Theme.dp(ctx, 6));
                traceBox.setBackground(Theme.rect(innerBoxBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tbLp.topMargin = Theme.dp(ctx, 6);
                for (String tl : traceLines) {
                    TextView rTv = text(ctx, tl, 11f, theme.MUTED, false);
                    rTv.setSingleLine(true);
                    rTv.setEllipsize(TextUtils.TruncateAt.END);
                    traceBox.addView(rTv);
                }
                if (liveOrReply != null && !liveOrReply.trim().isEmpty()) {
                    String prefix = isRunning ? "\u25b8 " : "";
                    TextView lrTv = text(ctx, prefix + liveOrReply.trim(), 11.5f, isRunning ? theme.INK : theme.MUTED, isRunning);
                    lrTv.setMaxLines(2);
                    lrTv.setEllipsize(TextUtils.TruncateAt.END);
                    if (!traceLines.isEmpty()) {
                        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lLp.topMargin = Theme.dp(ctx, 3);
                        traceBox.addView(lrTv, lLp);
                    } else {
                        traceBox.addView(lrTv);
                    }
                }
                card.addView(traceBox, tbLp);
            }

            // Action Footer: Inspect Live / Stream Log / Details
            LinearLayout foot = new LinearLayout(ctx);
            foot.setOrientation(LinearLayout.HORIZONTAL);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.topMargin = Theme.dp(ctx, 7);

            boolean hasInspect = (linkedSa != null || (tc.subagentConvId != null && !tc.subagentConvId.isEmpty())) && stepActionListener != null;
            if (hasInspect) {
                TextView inspBtn = boldText(ctx, isRunning ? "Inspect Live \u203a" : "Inspect Agent \u203a", 11.5f, theme.BLUE_TEXT);
                inspBtn.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 4), Theme.dp(ctx, 9), Theme.dp(ctx, 4));
                inspBtn.setBackground(Theme.rect(theme.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                inspBtn.setClickable(true);
                Spring.attachPressSpring(inspBtn, 0.95f);
                inspBtn.setOnClickListener(v -> {
                    if (haptics != null) haptics.tick(v);
                    if (linkedSa != null) stepActionListener.onInspectSubagent(linkedSa);
                    else stepActionListener.onSubagentClick(tc.subagentConvId, roleTitle);
                });
                LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ibLp.rightMargin = Theme.dp(ctx, 8);
                foot.addView(inspBtn, ibLp);
            }
            if (tc.taskId != null && !tc.taskId.isEmpty() && stepActionListener != null) {
                TextView logBtn = boldText(ctx, "Stream Log \u203a", 11.5f, isRunning ? theme.GREEN : theme.BLUE_TEXT);
                logBtn.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 4), Theme.dp(ctx, 9), Theme.dp(ctx, 4));
                logBtn.setBackground(Theme.rect(isRunning ? theme.GREEN_BG : innerBoxBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                logBtn.setClickable(true);
                Spring.attachPressSpring(logBtn, 0.95f);
                logBtn.setOnClickListener(v -> {
                    if (haptics != null) haptics.tick(v);
                    stepActionListener.onTaskLogClick(tc.taskId, roleTitle);
                });
                LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lbLp.rightMargin = Theme.dp(ctx, 8);
                foot.addView(logBtn, lbLp);
            }
            foot.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            if (clickListener != null) {
                TextView detBtn = text(ctx, "Details", 11f, theme.FAINT, true);
                detBtn.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 3), Theme.dp(ctx, 2), Theme.dp(ctx, 3));
                detBtn.setClickable(true);
                detBtn.setOnClickListener(v -> {
                    if (haptics != null) haptics.tick(v);
                    clickListener.onToolClick(tc);
                });
                foot.addView(detBtn);
            }
            card.addView(foot, fLp);

            if (!tc.media.isEmpty()) {
                View strip = buildInlineMediaStrip(ctx, theme, api, convId, tc.media, 76, 56, stepActionListener, haptics);
                if (strip != null) {
                    LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    stLp.topMargin = Theme.dp(ctx, 6);
                    card.addView(strip, stLp);
                }
            }
        }

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, insideGroup ? 3 : 4);
        cLp.bottomMargin = Theme.dp(ctx, insideGroup ? 3 : 7);
        card.setLayoutParams(cLp);
        return card;
    }

    private static View buildTimelineStepNode(final Context ctx, final Theme theme, final ApiClient api, final String convId,
                                              final Models.ToolCallItem tc, final String stepKey,
                                              final Map<String, Models.SubagentItem> subagentMap,
                                              final boolean fullProgressMode, final Set<String> inlineState,
                                              final Runnable onToggleRefresh,
                                              final ToolClickListener clickListener,
                                              final StepActionListener stepActionListener,
                                              final Haptics haptics) {
        if ("error".equals(tc.kind)) {
            return buildInlineErrorCard(ctx, theme, tc, clickListener, haptics);
        }

        final boolean isRunning = "RUNNING".equalsIgnoreCase(tc.status);
        final boolean isDaemon = "DAEMON".equalsIgnoreCase(tc.status);
        final boolean isError = "ERROR".equalsIgnoreCase(tc.status);
        final boolean isStopped = "STOPPED".equalsIgnoreCase(tc.status);
        final boolean isCommand = "command".equals(tc.kind);
        final boolean isSubagent = "subagent".equals(tc.kind) || "browser".equals(tc.kind) || "workflow".equals(tc.kind);
        final Models.SubagentItem linkedSa = (subagentMap != null && tc.subagentConvId != null && !tc.subagentConvId.isEmpty())
            ? subagentMap.get(tc.subagentConvId) : null;

        if (isAgentDelegationStep(tc)) {
            return buildAgentDelegationCard(ctx, theme, api, convId, tc, linkedSa,
                stepKey != null ? stepKey : "0:0", inlineState, onToggleRefresh, false,
                clickListener, stepActionListener, haptics);
        }

        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);

        final boolean saRunning = false;

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Theme.dp(ctx, 4), Theme.dp(ctx, 4), Theme.dp(ctx, 4));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, Theme.dp(ctx, 8)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);
        row.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (clickListener != null) {
                clickListener.onToolClick(tc);
            }
        });

        String verb = (tc.label != null && !tc.label.isEmpty()) ? tc.label : tc.name;
        if (isCommand) {
            // Concrete process status pill instead of vague "Ran command"
            String modeBadge;
            int mbFg;
            int mbBg;
            if (isRunning) {
                modeBadge = (tc.taskId != null && !tc.taskId.isEmpty()) ? "BG LIVE" : "RUNNING";
                mbFg = theme.GREEN;
                mbBg = theme.GREEN_BG;
            } else if (isDaemon) {
                modeBadge = "DAEMON";
                mbFg = theme.BLUE_TEXT;
                mbBg = theme.BLUE_SUBTLE;
            } else if (isError) {
                modeBadge = tc.exitCode != null ? ("EXIT " + tc.exitCode) : "FAILED";
                mbFg = theme.RED;
                mbBg = theme.RED_BG;
            } else if (isStopped) {
                modeBadge = "STOPPED";
                mbFg = theme.STOPPED;
                mbBg = theme.STOPPED_BG;
            } else if (tc.exitCode != null) {
                modeBadge = "EXIT " + tc.exitCode;
                mbFg = tc.exitCode == 0 ? theme.MUTED : theme.RED;
                mbBg = tc.exitCode == 0 ? theme.SURFACE_ALT : theme.RED_BG;
            } else {
                modeBadge = "CMD";
                mbFg = theme.MUTED;
                mbBg = theme.SURFACE_ALT;
            }
            TextView mbTv = boldText(ctx, modeBadge, 9.5f, mbFg);
            mbTv.setPadding(Theme.dp(ctx, 5.5f), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 5.5f), Theme.dp(ctx, 1.5f));
            mbTv.setBackground(Theme.rect(mbBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 5)));
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mbLp.rightMargin = Theme.dp(ctx, 6);
            row.addView(mbTv, mbLp);
        } else {
            TextView verbTv = text(ctx, verb, 12.5f, theme.FAINT, false);
            row.addView(verbTv);

            if ("edit".equals(tc.kind) || "write".equals(tc.kind) || "read".equals(tc.kind) || "artifact".equals(tc.kind)) {
                View badge = fileExtensionBadge(ctx, tc.fileName.isEmpty() ? tc.summary : tc.fileName, theme);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLp.leftMargin = Theme.dp(ctx, 6);
                row.addView(badge, bLp);
            } else {
                String icName = stepKindIcon(tc.kind);
                if (!icName.isEmpty()) {
                    ImageView si = new ImageView(ctx);
                    si.setImageDrawable(new AgIcons(icName, stepKindIconColor(theme, tc.kind)).size(Theme.dp(ctx, 13)));
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13));
                    sLp.leftMargin = Theme.dp(ctx, 6);
                    row.addView(si, sLp);
                }
            }
        }

        String target = tc.summary != null ? tc.summary : "";
        if (isCommand && target.isEmpty() && tc.commandLine != null) target = tc.commandLine;
        if (!target.isEmpty() && (isCommand || !target.equalsIgnoreCase(verb))) {
            TextView tgtTv = text(ctx, target, 12.5f,
                ("edit".equals(tc.kind) || "write".equals(tc.kind) || isCommand) ? theme.INK : theme.MUTED, isCommand && isRunning);
            if (isCommand && fullProgressMode) {
                tgtTv.setMaxLines(2);
                tgtTv.setEllipsize(TextUtils.TruncateAt.END);
            } else {
                tgtTv.setSingleLine(true);
                tgtTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            }
            LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tgLp.leftMargin = Theme.dp(ctx, isCommand ? 0 : 6);
            row.addView(tgtTv, tgLp);
        } else {
            row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        if (tc.addedLines > 0) {
            TextView addTv = text(ctx, "+" + tc.addedLines, 11.5f, theme.GREEN, true);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.leftMargin = Theme.dp(ctx, 6);
            row.addView(addTv, aLp);
        }
        if (tc.removedLines > 0) {
            TextView remTv = text(ctx, "-" + tc.removedLines, 11.5f, theme.RED, true);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.leftMargin = Theme.dp(ctx, 4);
            row.addView(remTv, rLp);
        }
        // Clean borderless tabular status/duration metadata
        if (isRunning || saRunning) {
            String liveTxt = "Live";
            if (tc.startedMs > 0) {
                int sec = (int) Math.max(0L, (System.currentTimeMillis() - tc.startedMs) / 1000L);
                liveTxt = "Live \u00b7 " + Models.formatDuration(sec);
            }
            TextView liveTv = text(ctx, liveTxt, 11f, theme.GREEN, true);
            liveTv.setFontFeatureSettings("tnum");
            if (tc.startedMs > 0) liveTv.setTag("live_timer:" + tc.startedMs);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(liveTv, dLp);
        } else if (isDaemon && !isCommand) {
            TextView dmTv = text(ctx, "Daemon", 11f, theme.BLUE_TEXT, true);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(dmTv, dLp);
        } else if (isError && !isCommand) {
            TextView erTv = text(ctx, "Failed", 11f, theme.RED, true);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(erTv, eLp);
        } else if (isStopped && !isCommand) {
            TextView stTv = text(ctx, "Stopped", 11f, theme.STOPPED, false);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(stTv, sLp);
        } else if ("WAITING".equalsIgnoreCase(tc.status)) {
            TextView wTv = text(ctx, "Waiting", 11f, theme.BLUE_TEXT, true);
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(wTv, wLp);
        } else if (tc.durationSec > 0) {
            TextView durTv = text(ctx, Models.formatDuration(tc.durationSec), 11f, theme.FAINT, false);
            durTv.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = Theme.dp(ctx, 7);
            row.addView(durTv, dLp);
        }

        outer.addView(row);

        // Concrete command details: exact $ commandLine, log freshness, and direct "Stream live log ›" button
        if (isCommand) {
            boolean showCmdLine = tc.commandLine != null && !tc.commandLine.isEmpty()
                && !tc.commandLine.equalsIgnoreCase(target)
                && (fullProgressMode || isRunning || isDaemon || isError);
            if (showCmdLine) {
                TextView clTv = text(ctx, "$ " + tc.commandLine, 10.5f, theme.FAINT, false);
                clTv.setTypeface(Typeface.MONOSPACE);
                clTv.setMaxLines(2);
                clTv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clLp.leftMargin = Theme.dp(ctx, 4);
                clLp.bottomMargin = Theme.dp(ctx, 3);
                outer.addView(clTv, clLp);
            }
            boolean hasTaskId = tc.taskId != null && !tc.taskId.isEmpty() && stepActionListener != null;
            boolean hasFresh = (isRunning || isDaemon) && tc.logMtimeMs > 0L;
            if (hasTaskId || hasFresh) {
                LinearLayout procMeta = new LinearLayout(ctx);
                procMeta.setOrientation(LinearLayout.HORIZONTAL);
                procMeta.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams pmLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pmLp.leftMargin = Theme.dp(ctx, 4);
                pmLp.topMargin = Theme.dp(ctx, 1);
                pmLp.bottomMargin = Theme.dp(ctx, 4);
                if (hasFresh) {
                    boolean quiet = (System.currentTimeMillis() - tc.logMtimeMs) >= 60_000L;
                    TextView frTv = text(ctx, Models.formatFreshnessAgo(tc.logMtimeMs), 10.5f, quiet ? theme.AMBER : theme.GREEN, true);
                    frTv.setTag("live_fresh:" + tc.logMtimeMs);
                    LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    fLp.rightMargin = Theme.dp(ctx, 10);
                    procMeta.addView(frTv, fLp);
                }
                if (hasTaskId) {
                    TextView streamBtn = boldText(ctx, isRunning || isDaemon ? "Stream live log \u203a" : "View task log \u203a",
                        11f, (isRunning || isDaemon) ? theme.GREEN : theme.BLUE_TEXT);
                    streamBtn.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 3), Theme.dp(ctx, 8), Theme.dp(ctx, 3));
                    streamBtn.setBackground(Theme.rect((isRunning || isDaemon) ? theme.GREEN_BG : theme.BLUE_SUBTLE,
                        Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                    streamBtn.setClickable(true);
                    Spring.attachPressSpring(streamBtn, 0.95f);
                    final String logTitle = !target.isEmpty() ? target : tc.taskId;
                    streamBtn.setOnClickListener(v -> {
                        if (haptics != null) haptics.tick(v);
                        stepActionListener.onTaskLogClick(tc.taskId, logTitle);
                    });
                    procMeta.addView(streamBtn);
                }
                outer.addView(procMeta, pmLp);
            }
        }

        // Inline borderless recessed command/tool output block (stays visible when DONE in Full Progress Mode!)
        boolean showInlineOut = tc.output != null && !tc.output.trim().isEmpty()
            && ((isCommand && (fullProgressMode || isRunning || isDaemon || isError))
                || ("plan".equals(tc.kind) && fullProgressMode));
        if (showInlineOut) {
            final String outKey = "out:" + stepKey;
            final boolean outExpanded = inlineState != null && inlineState.contains(outKey);
            String cleanedOut = extractCleanLines(tc.output);
            if (!cleanedOut.isEmpty()) {
                String[] outLines = cleanedOut.split("\\r?\\n");
                final int previewLineCap = 8;
                final boolean hasMoreLines = outLines.length > previewLineCap;
                String displayOut = (outExpanded || !hasMoreLines)
                    ? cleanedOut
                    : joinLinesSlice(outLines, isRunning ? Math.max(0, outLines.length - previewLineCap) : 0, previewLineCap);

                LinearLayout outWrap = new LinearLayout(ctx);
                outWrap.setOrientation(LinearLayout.VERTICAL);
                outWrap.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 7), Theme.dp(ctx, 10), Theme.dp(ctx, 7));
                outWrap.setBackground(Theme.rect(theme.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
                LinearLayout.LayoutParams owLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                owLp.leftMargin = Theme.dp(ctx, 2);
                owLp.topMargin = Theme.dp(ctx, 3);
                owLp.bottomMargin = Theme.dp(ctx, 6);

                TextView logTv = text(ctx, displayOut, 11f, theme.MUTED, false);
                logTv.setTypeface(Typeface.MONOSPACE);
                logTv.setLineSpacing(Theme.dp(ctx, 2), 1.05f);
                logTv.setTextIsSelectable(true);
                outWrap.addView(logTv);

                if (hasMoreLines || tc.outputTruncated) {
                    LinearLayout foot = new LinearLayout(ctx);
                    foot.setOrientation(LinearLayout.HORIZONTAL);
                    foot.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ftLp.topMargin = Theme.dp(ctx, 5);
                    if (hasMoreLines && inlineState != null) {
                        int totalL = Math.max(outLines.length, tc.totalOutputLines);
                        String lbl = outExpanded ? "Show less" : ("Show all " + totalL + " lines");
                        TextView toggleTv = text(ctx, lbl, 11f, theme.BLUE_TEXT, true);
                        toggleTv.setPadding(0, Theme.dp(ctx, 2), Theme.dp(ctx, 12), Theme.dp(ctx, 2));
                        toggleTv.setClickable(true);
                        toggleTv.setOnClickListener(v -> {
                            if (haptics != null) haptics.tick(v);
                            if (inlineState.contains(outKey)) inlineState.remove(outKey);
                            else inlineState.add(outKey);
                            if (onToggleRefresh != null) onToggleRefresh.run();
                        });
                        foot.addView(toggleTv);
                    }
                    if (tc.outputTruncated && clickListener != null) {
                        TextView fullTv = text(ctx, "Inspect full \u203a", 11f, theme.MUTED, true);
                        fullTv.setPadding(0, Theme.dp(ctx, 2), 0, Theme.dp(ctx, 2));
                        fullTv.setClickable(true);
                        fullTv.setOnClickListener(v -> {
                            if (haptics != null) haptics.tick(v);
                            clickListener.onToolClick(tc);
                        });
                        foot.addView(fullTv);
                    }
                    outWrap.addView(foot, ftLp);
                }
                outer.addView(outWrap, owLp);
            }
        }

        if (!tc.media.isEmpty()) {
            View strip = buildInlineMediaStrip(ctx, theme, api, convId, tc.media, 76, 56, stepActionListener, haptics);
            if (strip != null) {
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                stLp.leftMargin = Theme.dp(ctx, 4);
                stLp.bottomMargin = Theme.dp(ctx, 4);
                outer.addView(strip, stLp);
            }
        }
        return outer;
    }

    private static String extractCleanLines(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        String[] raw = text.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : raw) {
            String t = line.trim();
            if (t.startsWith("Tool is running as a background task")) continue;
            if (t.startsWith("Task logs are available at:")) continue;
            if (t.startsWith("YOU MUST TAKE ONE OF THE FOLLOWING")) continue;
            if (t.equals("DO NOTHING ELSE.")) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString().trim();
    }

    private static String joinLinesSlice(String[] lines, int start, int count) {
        StringBuilder sb = new StringBuilder();
        int end = Math.min(lines.length, start + count);
        for (int i = Math.max(0, start); i < end; i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    private static String stepKindIcon(String kind) {
        if ("browser".equals(kind) || "web_search".equals(kind)) return "globe";
        if ("workflow".equals(kind)) return "workflow";
        if ("command".equals(kind)) return "terminal";
        if ("subagent".equals(kind)) return "subagent";
        if ("search".equals(kind)) return "search";
        if ("image".equals(kind)) return "image";
        if ("question".equals(kind)) return "info";
        if ("plan".equals(kind)) return "doc";
        return "";
    }

    private static int stepKindIconColor(Theme theme, String kind) {
        if ("browser".equals(kind) || "subagent".equals(kind) || "image".equals(kind) || "question".equals(kind)) {
            return theme.BLUE_TEXT;
        }
        if ("workflow".equals(kind)) return theme.PURPLE;
        return theme.FAINT;
    }

    private static int dpPx(Context ctx, int dp) {
        return Theme.dp(ctx, dp);
    }

    static View buildArtifactCard(final Context ctx, Theme theme,
                                  final Models.ArtifactMeta am,
                                  boolean showProceed,
                                  final ArtifactClickListener listener,
                                  final Haptics haptics) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 12), Theme.dp(ctx, 14), Theme.dp(ctx, 12));
        card.setBackground(Theme.rect(theme.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        card.setClickable(true);
        Spring.attachPressSpring(card, 0.98f);
        card.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            if (listener != null) listener.onOpenArtifact(am);
        });

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top);

        String iconName = "doc";
        int iconCol = theme.INK;
        if ("walkthrough".equals(am.kind)) iconName = "book";
        else if ("image".equals(am.kind)) { iconName = "image"; iconCol = theme.BLUE_TEXT; }
        else if ("video".equals(am.kind)) { iconName = "video"; iconCol = theme.PURPLE; }
        else if ("audio".equals(am.kind)) { iconName = "audio"; iconCol = theme.GREEN; }
        else if ("task".equals(am.kind)) iconName = "check_circle";
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, iconCol).size(Theme.dp(ctx, 16)));
        top.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

        String title = (am.title != null && !am.title.isEmpty()) ? am.title : am.name;
        TextView titleTv = boldText(ctx, title, 14f, theme.INK);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = Theme.dp(ctx, 8);
        tLp.rightMargin = Theme.dp(ctx, 6);
        top.addView(titleTv, tLp);

        if ("image".equals(am.kind) || "video".equals(am.kind) || "audio".equals(am.kind)
                || "pdf".equals(am.kind) || "plan".equals(am.kind)) {
            String badge = "image".equals(am.kind) ? "IMG"
                : ("video".equals(am.kind) ? "VID"
                : ("audio".equals(am.kind) ? "AUD"
                : ("pdf".equals(am.kind) ? "PDF" : "PLAN")));
            int bFg = "video".equals(am.kind) ? theme.PURPLE
                : ("audio".equals(am.kind) ? theme.GREEN : theme.BLUE_TEXT);
            int bBg = "video".equals(am.kind) ? theme.PURPLE_BG
                : ("audio".equals(am.kind) ? theme.GREEN_BG : theme.BLUE_SUBTLE);
            TextView bTv = boldText(ctx, badge, 10f, bFg);
            bTv.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 2), Theme.dp(ctx, 6), Theme.dp(ctx, 2));
            bTv.setBackground(Theme.rect(bBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 5)));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.rightMargin = Theme.dp(ctx, 6);
            top.addView(bTv, bLp);
        }

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(Theme.dp(ctx, 14)));
        top.addView(chev, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));

        if (am.summary != null && !am.summary.isEmpty()) {
            TextView sumTv = text(ctx, am.summary, 13f, theme.MUTED, false);
            sumTv.setMaxLines(2);
            sumTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = Theme.dp(ctx, 5);
            card.addView(sumTv, sLp);
        }

        if (showProceed) {
            LinearLayout actions = new LinearLayout(ctx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = Theme.dp(ctx, 10);

            TextView proceedBtn = boldText(ctx, "Proceed", 13f, theme.ON_BLUE);
            proceedBtn.setGravity(Gravity.CENTER);
            proceedBtn.setPadding(Theme.dp(ctx, 18), Theme.dp(ctx, 8), Theme.dp(ctx, 18), Theme.dp(ctx, 8));
            proceedBtn.setBackground(Theme.rect(theme.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
            proceedBtn.setClickable(true);
            Spring.attachPressSpring(proceedBtn, 0.95f);
            proceedBtn.setOnClickListener(v -> {
                if (haptics != null) haptics.confirm(v);
                if (listener != null) listener.onProceedPlan(am);
            });
            actions.addView(proceedBtn);

            TextView reqBtn = text(ctx, "Request Changes", 12.5f, theme.INK, true);
            reqBtn.setGravity(Gravity.CENTER);
            reqBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 8), Theme.dp(ctx, 14), Theme.dp(ctx, 8));
            reqBtn.setBackground(Theme.hoverBg(theme.SURFACE_ALT, theme.SURFACE_HOVER, Theme.dp(ctx, 99)));
            reqBtn.setClickable(true);
            Spring.attachPressSpring(reqBtn, 0.95f);
            reqBtn.setOnClickListener(v -> {
                if (haptics != null) haptics.tick(v);
                if (listener != null) listener.onRequestChangesPlan(am);
            });
            LinearLayout.LayoutParams rqLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rqLp.leftMargin = Theme.dp(ctx, 8);
            actions.addView(reqBtn, rqLp);

            card.addView(actions, aLp);
        }

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 6);
        cLp.bottomMargin = Theme.dp(ctx, 6);
        card.setLayoutParams(cLp);
        return card;
    }

    static View buildFilesChangedBar(Context ctx, Theme theme,
                                     List<Models.FileChangeItem> changes,
                                     final View.OnClickListener onReview,
                                     final Haptics haptics) {
        int totalAdded = 0;
        int totalRemoved = 0;
        for (Models.FileChangeItem fc : changes) {
            totalAdded += fc.added;
            totalRemoved += fc.removed;
        }
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8));
        bar.setBackground(Theme.rect(
            Theme.withAlpha(theme.INK, theme.lightMode ? 10 : 14),
            Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 20),
            Math.max(1, Theme.dp(ctx, 0.75f)), Theme.dp(ctx, 13)));
        bar.setClickable(true);
        Spring.attachPressSpring(bar, 0.985f);
        bar.setOnClickListener(v -> {
            if (haptics != null) haptics.tick(v);
            onReview.onClick(v);
        });

        int count = changes.size();
        String label = count + (count == 1 ? " file changed" : " files changed");
        bar.addView(text(ctx, label, 12.8f, theme.MUTED, false));

        if (totalAdded > 0) {
            TextView addTv = text(ctx, "+" + totalAdded, 12.2f, theme.GREEN, true);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.leftMargin = Theme.dp(ctx, 8);
            bar.addView(addTv, aLp);
        }
        if (totalRemoved > 0) {
            TextView remTv = text(ctx, "-" + totalRemoved, 12.2f, theme.RED, true);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.leftMargin = Theme.dp(ctx, 5);
            bar.addView(remTv, rLp);
        }

        bar.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout reviewBtn = new LinearLayout(ctx);
        reviewBtn.setOrientation(LinearLayout.HORIZONTAL);
        reviewBtn.setGravity(Gravity.CENTER_VERTICAL);
        reviewBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 10), Theme.dp(ctx, 5));
        reviewBtn.setBackground(Theme.hoverBg(
            Theme.withAlpha(theme.INK, theme.lightMode ? 12 : 16), theme.SURFACE_HOVER, Theme.dp(ctx, 99)));
        ImageView ri = new ImageView(ctx);
        ri.setImageDrawable(new AgIcons("diff", theme.MUTED).size(Theme.dp(ctx, 13)));
        reviewBtn.addView(ri, new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13)));
        TextView rt = text(ctx, "Review", 12f, theme.INK, true);
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rtLp.leftMargin = Theme.dp(ctx, 5);
        reviewBtn.addView(rt, rtLp);
        bar.addView(reviewBtn);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Theme.dp(ctx, 6);
        bLp.bottomMargin = Theme.dp(ctx, 4);
        bar.setLayoutParams(bLp);
        return bar;
    }

    static View buildTurnFooter(final Context ctx, Theme theme, String timestamp, final String copyText,
                                final QuoteClickListener quoteListener, final Haptics haptics) {
        return buildTurnFooter(ctx, theme, timestamp, copyText, null, quoteListener, haptics);
    }

    static View buildTurnFooter(final Context ctx, Theme theme, String timestamp, final String copyText,
                                final Models.TimelineItem item,
                                final QuoteClickListener quoteListener, final Haptics haptics) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 18));

        if (copyText != null && !copyText.isEmpty()) {
            final FrameLayout cp = framelessIconBtn(ctx, theme, "copy", theme.MUTED, 15, 38, "Copy reply", v -> {
                if (haptics != null) haptics.tick(v);
                copyText(ctx, copyText);
                if (v instanceof FrameLayout && ((FrameLayout) v).getChildCount() > 0 && ((FrameLayout) v).getChildAt(0) instanceof ImageView) {
                    ImageView iv = (ImageView) ((FrameLayout) v).getChildAt(0);
                    iv.setImageDrawable(new AgIcons("check", theme.GREEN).size(Theme.dp(ctx, 15)));
                    iv.postDelayed(() -> {
                        if (iv.isAttachedToWindow()) {
                            iv.setImageDrawable(new AgIcons("copy", theme.MUTED).size(Theme.dp(ctx, 15)));
                        }
                    }, 1200L);
                }
            });
            row.addView(cp);
        }

        if (copyText != null && !copyText.isEmpty() && quoteListener != null) {
            FrameLayout qt = framelessIconBtn(ctx, theme, "quote", theme.MUTED, 15, 38, "Quote reply", v -> {
                if (haptics != null) haptics.tick(v);
                String sn = copyText.trim();
                if (sn.length() > 360) sn = sn.substring(0, 360) + "\u2026";
                quoteListener.onQuote("Reply excerpt", sn);
            });
            LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 38), Theme.dp(ctx, 38));
            qLp.leftMargin = Theme.dp(ctx, 4);
            row.addView(qt, qLp);
        }

        row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        StringBuilder meta = new StringBuilder();
        String ago = Models.formatIsoAgo(timestamp);
        if (!ago.isEmpty()) meta.append(ago);
        if (item != null && (item.turnInputTokens > 0 || item.turnOutputTokens > 0 || item.turnEstCostUsd > 0.0005)) {
            long tot = item.turnInputTokens + item.turnOutputTokens;
            if (tot > 0) {
                if (meta.length() > 0) meta.append(" \u00b7 ");
                meta.append(Models.formatTokensCompact(tot)).append(" tok");
            }
            if (item.turnEstCostUsd >= 0.001) {
                if (meta.length() > 0) meta.append(" \u00b7 ");
                meta.append(Models.formatUsdCompact(item.turnEstCostUsd));
            }
        }
        if (meta.length() > 0) {
            TextView tv = text(ctx, meta.toString(), 11.5f, theme.MUTED, false);
            tv.setFontFeatureSettings("tnum");
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv);
        }
        return row;
    }

    static void updateLiveTimers(View root) {
        if (root == null) return;
        Object tag = root.getTag();
        if (tag instanceof String && root instanceof TextView) {
            String tStr = (String) tag;
            if (tStr.startsWith("live_timer:")) {
                try {
                    long startedMs = Long.parseLong(tStr.substring(11));
                    if (startedMs > 0L) {
                        int sec = (int) Math.max(0L, (System.currentTimeMillis() - startedMs) / 1000L);
                        TextView tv = (TextView) root;
                        String cur = tv.getText() != null ? tv.getText().toString() : "";
                        String prefix = cur.startsWith("LIVE") ? "LIVE \u00b7 " : "Live \u00b7 ";
                        tv.setText(prefix + Models.formatDuration(sec));
                    }
                } catch (Exception ignored) {}
            } else if (tStr.startsWith("live_dur:")) {
                try {
                    long startedMs = Long.parseLong(tStr.substring(9));
                    if (startedMs > 0L) {
                        int sec = (int) Math.max(0L, (System.currentTimeMillis() - startedMs) / 1000L);
                        ((TextView) root).setText(Models.formatDuration(sec));
                    }
                } catch (Exception ignored) {}
            } else if (tStr.startsWith("live_dot_dur:")) {
                try {
                    long startedMs = Long.parseLong(tStr.substring(13));
                    if (startedMs > 0L) {
                        int sec = (int) Math.max(0L, (System.currentTimeMillis() - startedMs) / 1000L);
                        ((TextView) root).setText(" \u00b7 " + Models.formatDuration(sec));
                    }
                } catch (Exception ignored) {}
            } else if (tStr.startsWith("live_fresh:")) {
                try {
                    long mtimeMs = Long.parseLong(tStr.substring(11));
                    if (mtimeMs > 0L) {
                        ((TextView) root).setText(Models.formatFreshnessAgo(mtimeMs));
                    }
                } catch (Exception ignored) {}
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                updateLiveTimers(vg.getChildAt(i));
            }
        }
    }

    /**
     * Calm pulsing skeleton placeholder for sheets & lists (auto-stops when detached or hidden).
     */
    static View buildSkeletonList(Context ctx, Theme theme, int rowCount, String subtitle) {
        final LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Theme.dp(ctx, 2), Theme.dp(ctx, 8), Theme.dp(ctx, 2), Theme.dp(ctx, 12));

        int fill = Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 22);
        int fillSoft = Theme.withAlpha(theme.INK, theme.lightMode ? 11 : 14);
        float[][] widths = {
            {0.62f, 0.38f},
            {0.78f, 0.48f},
            {0.54f, 0.42f},
            {0.70f, 0.34f}
        };
        int count = Math.max(1, Math.min(6, rowCount));
        for (int i = 0; i < count; i++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 11), Theme.dp(ctx, 12), Theme.dp(ctx, 11));
            row.setBackground(Theme.rect(theme.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rLp.topMargin = Theme.dp(ctx, 8);

            float[] wf = widths[i % widths.length];
            row.addView(makeSkeletonBar(ctx, fill, Theme.dp(ctx, 11), wf[0], 0));
            row.addView(makeSkeletonBar(ctx, fillSoft, Theme.dp(ctx, 8), wf[1], Theme.dp(ctx, 8)));
            wrap.addView(row, rLp);
        }

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView lbl = text(ctx, subtitle, 12f, theme.FAINT, false);
            lbl.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 10), Theme.dp(ctx, 4), 0);
            wrap.addView(lbl);
        }

        attachSkeletonPulse(wrap);
        return wrap;
    }

    /**
     * Realistic skeleton placeholder while loading a cold conversation transcript.
     */
    static View buildTranscriptSkeleton(Context ctx, Theme theme) {
        final LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Theme.dp(ctx, 2), Theme.dp(ctx, 14), Theme.dp(ctx, 2), Theme.dp(ctx, 20));

        int fill = Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 22);
        int fillSoft = Theme.withAlpha(theme.INK, theme.lightMode ? 11 : 14);

        // Right-aligned user message bubble placeholder
        LinearLayout userRow = new LinearLayout(ctx);
        userRow.setOrientation(LinearLayout.HORIZONTAL);
        userRow.setGravity(Gravity.END);
        LinearLayout userBubble = new LinearLayout(ctx);
        userBubble.setOrientation(LinearLayout.VERTICAL);
        userBubble.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 11), Theme.dp(ctx, 14), Theme.dp(ctx, 11));
        userBubble.setBackground(Theme.rect(theme.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 16)));
        userBubble.addView(makeSkeletonBar(ctx, fill, Theme.dp(ctx, 10), 1f, 0));
        userRow.addView(userBubble, new LinearLayout.LayoutParams(Theme.dp(ctx, 190), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.bottomMargin = Theme.dp(ctx, 18);
        wrap.addView(userRow, uLp);

        // Assistant response lines + code card placeholder
        wrap.addView(makeSkeletonBar(ctx, fill, Theme.dp(ctx, 11), 0.88f, 0));
        wrap.addView(makeSkeletonBar(ctx, fillSoft, Theme.dp(ctx, 10), 0.74f, Theme.dp(ctx, 9)));
        wrap.addView(makeSkeletonBar(ctx, fillSoft, Theme.dp(ctx, 10), 0.52f, Theme.dp(ctx, 9)));

        LinearLayout codeCard = new LinearLayout(ctx);
        codeCard.setOrientation(LinearLayout.VERTICAL);
        codeCard.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 12), Theme.dp(ctx, 12), Theme.dp(ctx, 12));
        codeCard.setBackground(Theme.rect(theme.SURFACE, theme.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 12)));
        codeCard.addView(makeSkeletonBar(ctx, fillSoft, Theme.dp(ctx, 9), 0.34f, 0));
        codeCard.addView(makeSkeletonBar(ctx, fill, Theme.dp(ctx, 9), 0.82f, Theme.dp(ctx, 10)));
        codeCard.addView(makeSkeletonBar(ctx, fillSoft, Theme.dp(ctx, 9), 0.64f, Theme.dp(ctx, 8)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Theme.dp(ctx, 14);
        wrap.addView(codeCard, cLp);

        attachSkeletonPulse(wrap);
        return wrap;
    }

    private static View makeSkeletonBar(Context ctx, int fill, int heightPx, float widthFraction, int topMarginPx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setWeightSum(1f);
        View bar = new View(ctx);
        bar.setBackground(Theme.rect(fill, Color.TRANSPARENT, 0, heightPx * 0.5f));
        float clamped = Math.max(0.12f, Math.min(1f, widthFraction));
        row.addView(bar, new LinearLayout.LayoutParams(0, heightPx, clamped));
        if (clamped < 0.99f) {
            row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f - clamped));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        row.setLayoutParams(lp);
        return row;
    }

    private static void attachSkeletonPulse(final View target) {
        final ValueAnimator anim = ValueAnimator.ofFloat(0.45f, 0.92f);
        anim.setDuration(920L);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> target.setAlpha((Float) a.getAnimatedValue()));
        target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { if (!anim.isStarted()) anim.start(); }
            @Override public void onViewDetachedFromWindow(View v) { anim.cancel(); }
        });
    }

    static void copyText(Context ctx, String txt) {
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Antigravity", txt != null ? txt : ""));
            Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show();
        }
    }
}
