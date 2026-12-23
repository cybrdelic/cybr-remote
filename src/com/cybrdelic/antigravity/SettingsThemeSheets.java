package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Settings, Bridge Diagnostics, and Theme & Colors Studio sheets. */
final class SettingsThemeSheets {
    private final SheetsController ctrl;
    private final Context ctx;
    private final SheetsController.Host host;
    private int lastAccScrollX = 0;

    SettingsThemeSheets(SheetsController ctrl) {
        this.ctrl = ctrl;
        this.ctx = ctrl.ctx;
        this.host = ctrl.host;
    }

    void showThemeSheet() {
        showThemeSheet(Theme.CAT_ALL, 0, true);
    }

    void showThemeSheet(final String initialCategory, final int restoreScrollY, boolean animateEntrance) {
        final Theme th = host.theme();
        final String[] activeCat = {
            (initialCategory != null && !initialCategory.isEmpty()) ? initialCategory : Theme.CAT_ALL
        };

        TextView badge = UiWidgets.boldText(ctx, th.themeName, 11f, th.BLUE_TEXT);
        badge.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 4), Theme.dp(ctx, 10), Theme.dp(ctx, 4));
        badge.setBackground(th.chipDrawable(ctx, true));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = Theme.dp(ctx, 6);
        badge.setLayoutParams(bLp);

        LinearLayout sheet = ctrl.openBottomSheet("Themes & Colors", badge, animateEntrance);

        // Category Tabs (canonical shared capsule segmented control)
        final Runnable[] populateGrid = new Runnable[1];
        LinearLayout catSeg = UiWidgets.segmentedControl(ctx, th,
            new String[]{Theme.CAT_ALL, Theme.CAT_BLACK, Theme.CAT_COLOR, Theme.CAT_LIGHT},
            new String[]{"All", "Black", "Colored", "Light"},
            activeCat[0], host.haptics(),
            val -> {
                if (val.equals(activeCat[0])) return;
                activeCat[0] = val;
                if (populateGrid[0] != null) populateGrid[0].run();
            });
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        thLp.bottomMargin = Theme.dp(ctx, 10);
        sheet.addView(catSeg, thLp);

        // Scrollable Swatch Grid
        final ScrollView sv = ctrl.makeSheetScroll(360);

        // Accent Swatch Strip (pinned above grid)
        sheet.addView(ctrl.sectionHeader("Accent"));

        final HorizontalScrollView accScroll = new HorizontalScrollView(ctx);
        accScroll.setHorizontalScrollBarEnabled(false);
        accScroll.setHorizontalFadingEdgeEnabled(true);
        accScroll.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        asLp.bottomMargin = Theme.dp(ctx, 12);
        sheet.addView(accScroll, asLp);

        LinearLayout accRow = new LinearLayout(ctx);
        accRow.setOrientation(LinearLayout.HORIZONTAL);
        accRow.setClipChildren(false);
        accRow.setPadding(Theme.dp(ctx, 2), Theme.dp(ctx, 2), Theme.dp(ctx, 2), Theme.dp(ctx, 2));
        accScroll.addView(accRow);

        for (final Theme.AccentSpec acc : Theme.ACCENTS) {
            boolean sel = acc.id.equals(th.accentId);
            LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 2), Theme.dp(ctx, 4), Theme.dp(ctx, 2));
            item.setClickable(true);
            Spring.attachPressSpring(item, 0.90f);

            FrameLayout ring = new FrameLayout(ctx);
            ring.setBackground(Theme.circle(Color.TRANSPARENT, sel ? th.INK : th.BORDER,
                sel ? Theme.dp(ctx, 2) : Math.max(1, Theme.dp(ctx, 1f))));
            View dot = new View(ctx);
            int swatchCol = Theme.accentSwatchColor(acc, th.lightMode);
            dot.setBackground(Theme.circle(swatchCol, Color.TRANSPARENT, 0));
            ring.addView(dot, new FrameLayout.LayoutParams(Theme.dp(ctx, 22), Theme.dp(ctx, 22), Gravity.CENTER));
            if ("auto".equals(acc.id)) {
                TextView aTv = UiWidgets.boldText(ctx, "A", 10.5f, Theme.contrastOn(swatchCol));
                aTv.setGravity(Gravity.CENTER);
                ring.addView(aTv, new FrameLayout.LayoutParams(Theme.dp(ctx, 22), Theme.dp(ctx, 22), Gravity.CENTER));
            }
            item.addView(ring, new LinearLayout.LayoutParams(Theme.dp(ctx, 30), Theme.dp(ctx, 30)));

            TextView lbl = UiWidgets.text(ctx, acc.name, 10f, sel ? th.INK : th.FAINT, sel);
            lbl.setPadding(0, Theme.dp(ctx, 3), 0, 0);
            item.addView(lbl);

            item.setOnClickListener(v -> {
                host.haptics().tick(v);
                lastAccScrollX = accScroll.getScrollX();
                host.onSetTheme(th.themeId, acc.id, true, activeCat[0], sv.getScrollY());
            });
            accRow.addView(item);
        }
        if (lastAccScrollX > 0) {
            final int restoreAccX = lastAccScrollX;
            accScroll.post(() -> accScroll.scrollTo(restoreAccX, 0));
        }

        sheet.addView(ctrl.sectionHeader("Themes"));

        sheet.addView(sv);

        final LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setPadding(0, Theme.dp(ctx, 2), 0, Theme.dp(ctx, 10));
        sv.addView(grid);

        populateGrid[0] = () -> {
            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot snap = FlipAnimator.capture(grid);
            grid.removeAllViews();

            List<Theme.ThemeSpec> matching = new ArrayList<>();
            for (Theme.ThemeSpec s : Theme.PRESETS) {
                if (Theme.CAT_ALL.equals(activeCat[0]) || s.category.equals(activeCat[0])) {
                    matching.add(s);
                }
            }

            LinearLayout row = null;
            for (int i = 0; i < matching.size(); i++) {
                if (i % 2 == 0) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setClipChildren(false);
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rLp.bottomMargin = Theme.dp(ctx, 8);
                    grid.addView(row, rLp);
                }

                final Theme.ThemeSpec spec = matching.get(i);
                final Theme pv = new Theme(spec.id, th.accentId);
                final boolean sel = spec.id.equals(th.themeId);

                LinearLayout card = new LinearLayout(ctx);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8));
                card.setBackground(Theme.rect(pv.SURFACE, sel ? pv.BLUE : pv.BORDER_SUBTLE,
                    sel ? Theme.dp(ctx, 1.5f) : pv.strokePx(ctx), Theme.dp(ctx, Theme.R_SURFACE)));
                card.setClickable(true);
                Spring.attachPressSpring(card, 0.96f);
                FlipAnimator.tag(card, "theme_card:" + spec.id);

                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i % 2 == 0) cLp.rightMargin = Theme.dp(ctx, 8);
                card.setLayoutParams(cLp);

                // Mini live GUI preview frame
                LinearLayout miniGui = new LinearLayout(ctx);
                miniGui.setOrientation(LinearLayout.HORIZONTAL);
                miniGui.setBackground(Theme.rect(pv.BG, pv.BORDER_SUBTLE,
                    pv.strokePx(ctx), Theme.dp(ctx, Theme.R_MICRO)));
                miniGui.setClipToOutline(true);
                LinearLayout.LayoutParams mgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 48));
                mgLp.bottomMargin = Theme.dp(ctx, 7);
                card.addView(miniGui, mgLp);

                // Mini sidebar sliver
                LinearLayout miniSb = new LinearLayout(ctx);
                miniSb.setOrientation(LinearLayout.VERTICAL);
                miniSb.setBackgroundColor(pv.SIDEBAR_BG);
                miniSb.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 5), Theme.dp(ctx, 3), Theme.dp(ctx, 4));
                View sbDot = new View(ctx);
                sbDot.setBackground(Theme.rect(pv.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, Theme.R_CAPSULE)));
                miniSb.addView(sbDot, new LinearLayout.LayoutParams(Theme.dp(ctx, 8), Theme.dp(ctx, 3)));
                View sbLine = new View(ctx);
                sbLine.setBackground(Theme.rect(pv.FAINT, Color.TRANSPARENT, 0, Theme.dp(ctx, Theme.R_CAPSULE)));
                LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 6), Theme.dp(ctx, 2));
                slLp.topMargin = Theme.dp(ctx, 4);
                miniSb.addView(sbLine, slLp);
                miniGui.addView(miniSb, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), ViewGroup.LayoutParams.MATCH_PARENT));

                // Mini chat area
                LinearLayout miniMain = new LinearLayout(ctx);
                miniMain.setOrientation(LinearLayout.VERTICAL);
                miniMain.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 5), Theme.dp(ctx, 6), Theme.dp(ctx, 5));
                miniGui.addView(miniMain, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

                // Mini top dots
                LinearLayout miniTop = new LinearLayout(ctx);
                miniTop.setOrientation(LinearLayout.HORIZONTAL);
                miniTop.setGravity(Gravity.CENTER_VERTICAL);
                View mTitle = new View(ctx);
                mTitle.setBackground(Theme.rect(pv.INK, Color.TRANSPARENT, 0, Theme.dp(ctx, Theme.R_CAPSULE)));
                miniTop.addView(mTitle, new LinearLayout.LayoutParams(Theme.dp(ctx, 28), Theme.dp(ctx, 3)));
                miniTop.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
                View mGreen = new View(ctx);
                mGreen.setBackground(Theme.circle(pv.GREEN, Color.TRANSPARENT, 0));
                miniTop.addView(mGreen, new LinearLayout.LayoutParams(Theme.dp(ctx, 4), Theme.dp(ctx, 4)));
                miniMain.addView(miniTop);

                // Mini bubble + bottom bar
                miniMain.addView(new View(ctx), new LinearLayout.LayoutParams(1, 0, 1f));
                LinearLayout miniBot = new LinearLayout(ctx);
                miniBot.setOrientation(LinearLayout.HORIZONTAL);
                miniBot.setGravity(Gravity.CENTER_VERTICAL);
                View pill = new View(ctx);
                pill.setBackground(Theme.rect(pv.BLUE_SUBTLE, pv.BLUE, pv.strokePx(ctx), Theme.dp(ctx, Theme.R_CAPSULE)));
                miniBot.addView(pill, new LinearLayout.LayoutParams(Theme.dp(ctx, 22), Theme.dp(ctx, 7)));
                miniBot.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
                View sendDot = new View(ctx);
                sendDot.setBackground(Theme.circle(pv.SEND_BG, Color.TRANSPARENT, 0));
                miniBot.addView(sendDot, new LinearLayout.LayoutParams(Theme.dp(ctx, 10), Theme.dp(ctx, 10)));
                miniMain.addView(miniBot);

                // Label + checkmark footer
                LinearLayout foot = new LinearLayout(ctx);
                foot.setOrientation(LinearLayout.HORIZONTAL);
                foot.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout txtCol = new LinearLayout(ctx);
                txtCol.setOrientation(LinearLayout.VERTICAL);
                TextView nTv = UiWidgets.text(ctx, spec.name, 12.5f, pv.INK, true);
                nTv.setSingleLine(true);
                nTv.setEllipsize(TextUtils.TruncateAt.END);
                txtCol.addView(nTv);
                TextView sTv = UiWidgets.text(ctx, spec.subtitle, 10f, pv.FAINT, false);
                sTv.setSingleLine(true);
                sTv.setEllipsize(TextUtils.TruncateAt.END);
                txtCol.addView(sTv);
                foot.addView(txtCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (sel) {
                    ImageView ck = new ImageView(ctx);
                    ck.setImageDrawable(new AgIcons("check_circle", pv.BLUE_TEXT).size(Theme.dp(ctx, 15)));
                    foot.addView(ck, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15)));
                }
                card.addView(foot);

                card.setOnClickListener(v -> {
                    host.haptics().confirm(v);
                    host.onSetTheme(spec.id, th.accentId, true, activeCat[0], sv.getScrollY());
                });

                row.addView(card);
            }
            if (matching.size() % 2 == 1 && row != null) {
                row.addView(new View(ctx), new LinearLayout.LayoutParams(0, Theme.dp(ctx, 10), 1f));
            }

            if (!snap.isEmpty()) {
                FlipAnimator.play(grid, snap, new FlipAnimator.Config()
                    .enter(0f, Theme.dp(ctx, 10), 0.94f)
                    .spring(760f, 34f)
                    .stagger(10, 6));
            }
        };

        populateGrid[0].run();
        if (restoreScrollY > 0) {
            sv.post(() -> sv.scrollTo(0, restoreScrollY));
        }
    }

    // --------------------------------------------------- SETTINGS SHEET ----

    void showSettingsSheet() {
        showSettingsSheet(0);
    }

    void showSettingsSheet(final int restoreScrollY) {
        final Theme th = host.theme();
        LinearLayout sheet = ctrl.openBottomSheet("Settings", null, !ctrl.isModalAlive());
        final int settingsGen = ctrl.getModalGen();

        final ScrollView sv = ctrl.makeSheetScroll(520);
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        // Appearance (flat inside sheet — no nested cards or boxed buttons)
        body.addView(ctrl.sectionHeader("Appearance"));
        Theme.AccentSpec activeAcc = Theme.findAccent(th.accentId);
        body.addView(ctrl.overviewRow("sliders", "Theme & Accent",
            th.themeName + " \u00b7 " + activeAcc.name, th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                final int curY = sv.getScrollY();
                ctrl.pushSheetBack(() -> showSettingsSheet(curY));
                showThemeSheet(Theme.CAT_ALL, 0, false);
            }));

        HorizontalScrollView qScroll = new HorizontalScrollView(ctx);
        qScroll.setHorizontalScrollBarEnabled(false);
        qScroll.setHorizontalFadingEdgeEnabled(true);
        qScroll.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout.LayoutParams qsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qsLp.topMargin = Theme.dp(ctx, 6);
        qsLp.bottomMargin = Theme.dp(ctx, 8);
        body.addView(qScroll, qsLp);

        LinearLayout qRow = new LinearLayout(ctx);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        qScroll.addView(qRow);
        String[] quickIds = {"obsidian", "oled_black", "black_cyan", "black_crimson", "midnight", "aurora", "forest", "amethyst", "light", "warm_paper"};
        for (final String qid : quickIds) {
            final Theme.ThemeSpec sp = Theme.findPreset(qid);
            Theme pv = new Theme(sp.id, th.accentId);
            boolean act = sp.id.equals(th.themeId);
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 12), Theme.dp(ctx, 6));
            chip.setBackground(th.chipDrawable(ctx, act));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chLp.rightMargin = Theme.dp(ctx, 6);
            chip.setLayoutParams(chLp);
            Spring.attachPressSpring(chip, 0.94f);

            View cDot = new View(ctx);
            cDot.setBackground(Theme.circle(pv.BLUE, Color.TRANSPARENT, 0));
            LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 8), Theme.dp(ctx, 8));
            cdLp.rightMargin = Theme.dp(ctx, 6);
            chip.addView(cDot, cdLp);
            chip.addView(UiWidgets.text(ctx, sp.name, 11.5f, act ? th.BLUE_TEXT : th.MUTED, act));
            chip.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.onSetTheme(sp.id, th.accentId, false, Theme.CAT_ALL, 0);
            });
            qRow.addView(chip);
        }

        body.addView(ctrl.switchRow(
            "Transparent Launcher Glass",
            "Blur launcher wallpaper behind app",
            host.isTransparentGlass(),
            on -> host.setTransparentGlass(on)));

        LinearLayout glassSeg = UiWidgets.segmentedControl(ctx, th,
            new String[]{"full", "subtle"},
            new String[]{"Full Glass", "Subtle Glass"},
            host.getGlassMode(), host.haptics(),
            val -> host.setGlassMode(val));
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.topMargin = Theme.dp(ctx, 6);
        gbLp.bottomMargin = Theme.dp(ctx, 6);
        body.addView(glassSeg, gbLp);

        // Providers & Permissions (flat unboxed section)
        body.addView(ctrl.sectionHeader("Providers & Permissions"));
        final TextView provSummaryTv = UiWidgets.text(ctx, buildAllProvidersSummary(), 11.5f, th.FAINT, false);
        provSummaryTv.setPadding(Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6), Theme.dp(ctx, 4));
        body.addView(provSummaryTv);

        boolean allYoloNow = "yolo".equals(host.getProviderApprovalMode("gemini"))
            && "yolo".equals(host.getProviderApprovalMode("codex"))
            && "yolo".equals(host.getProviderApprovalMode("claude"));
        body.addView(ctrl.switchRow("YOLO Mode (All Providers)",
            "Auto-approve tools & edits without prompting",
            allYoloNow, newOn -> {
                host.setYoloAllProviders(newOn);
                provSummaryTv.setText(buildAllProvidersSummary());
            }));

        TextView engLbl = UiWidgets.text(ctx, "Gemini New Chat Engine", 12f, th.MUTED, true);
        engLbl.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 8), Theme.dp(ctx, 6), Theme.dp(ctx, 5));
        body.addView(engLbl);
        LinearLayout engSeg = UiWidgets.segmentedControl(ctx, th,
            new String[]{"desktop", "acp"},
            new String[]{"Desktop Sync", "Interactive ACP"},
            "acp".equalsIgnoreCase(host.getChatEngine()) ? "acp" : "desktop",
            host.haptics(),
            val -> {
                host.setChatEngine(val);
                provSummaryTv.setText(buildAllProvidersSummary());
            });
        body.addView(engSeg);
        if (!host.api().isLastAgyReady()) {
            String agyHint = host.api().isLastAgyInstalled()
                ? "Sign in with Antigravity CLI on PC to enable Interactive ACP"
                : "Antigravity CLI not detected on host PC";
            TextView agyHintTv = UiWidgets.text(ctx, agyHint, 11f, th.FAINT, false);
            agyHintTv.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 5), Theme.dp(ctx, 6), Theme.dp(ctx, 4));
            body.addView(agyHintTv);
        }

        body.addView(ctrl.overviewRow("sliders", "Per-Provider Defaults", "Models & policies", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            final int curY = sv.getScrollY();
            ctrl.pushSheetBack(() -> showSettingsSheet(curY));
            showProviderSettingsSheet(host.getSelectedProvider());
        }));
        body.addView(ctrl.overviewRow("gauge", "Usage & Quotas", "Credits & meters", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            final int curY = sv.getScrollY();
            ctrl.pushSheetBack(() -> showSettingsSheet(curY));
            host.onOpenUsageSheet();
        }));

        // Chat & Feed preferences (canonical segmented bars + lean switches)
        body.addView(ctrl.sectionHeader("Chat & Feed"));
        TextView ctLbl = UiWidgets.text(ctx, "Composer Target", 12f, th.MUTED, true);
        ctLbl.setPadding(Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6), Theme.dp(ctx, 5));
        body.addView(ctLbl);
        LinearLayout sendSeg = UiWidgets.segmentedControl(ctx, th,
            new String[]{"reply", "new", "followup"},
            new String[]{"Reply", "New chat", "Follow-up"},
            host.getComposerTarget(), host.haptics(),
            val -> host.setComposerTarget(val));
        LinearLayout.LayoutParams sgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sgLp.bottomMargin = Theme.dp(ctx, 10);
        body.addView(sendSeg, sgLp);

        TextView sortLbl = UiWidgets.text(ctx, "Home Feed Order", 12f, th.MUTED, true);
        sortLbl.setPadding(Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6), Theme.dp(ctx, 5));
        body.addView(sortLbl);
        LinearLayout sortSeg = UiWidgets.segmentedControl(ctx, th,
            new String[]{"pinned", "recent"},
            new String[]{"Pinned & Active", "Most recent"},
            host.isHomeSortByRecent() ? "recent" : "pinned",
            host.haptics(),
            val -> host.setHomeSortByRecent("recent".equals(val)));
        LinearLayout.LayoutParams srtLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srtLp.bottomMargin = Theme.dp(ctx, 8);
        body.addView(sortSeg, srtLp);

        body.addView(ctrl.switchRow("Full Progress Timeline", "Keep every step expanded inline",
            host.isFullProgressMode(), newOn -> host.setFullProgressMode(newOn)));
        body.addView(ctrl.switchRow("Keep Screen Awake", null,
            host.isKeepAwake(), newOn -> {
                host.setKeepAwake(newOn);
                host.onPrefsChanged();
            }));
        body.addView(ctrl.switchRow("Show Reasoning", null,
            host.isShowThinking(), newOn -> {
                host.setShowThinking(newOn);
                host.onPrefsChanged();
            }));
        body.addView(ctrl.switchRow("Show Tool Steps", null,
            host.isShowTools(), newOn -> {
                host.setShowTools(newOn);
                host.onPrefsChanged();
            }));
        body.addView(ctrl.switchRow("Completion Haptic", null,
            host.isNotifyOnComplete(), newOn -> host.setNotifyOnComplete(newOn)));
        body.addView(ctrl.switchRow("Background Alerts", "Notify on finishes, approvals & low quota",
            host.isBackgroundMonitorEnabled(), newOn -> host.setBackgroundMonitorEnabled(newOn)));

        // Bridge Connection (single grouped form card)
        body.addView(ctrl.sectionHeader("Bridge Connection"));
        LinearLayout bGroup = ctrl.makeCardBox();
        LinearLayout.LayoutParams bgLp = (LinearLayout.LayoutParams) bGroup.getLayoutParams();
        bgLp.bottomMargin = Theme.dp(ctx, 6);
        body.addView(bGroup);

        String ep = host.api().getActiveLabel();
        long lat = host.api().getLastLatencyMs();
        boolean healthyEp = lat >= 0 && !"Unauthorized".equalsIgnoreCase(ep) && !"Offline".equalsIgnoreCase(ep);
        bGroup.addView(UiWidgets.text(ctx, healthyEp ? (ep + " \u00B7 " + lat + "ms") : ep,
            12f, healthyEp ? th.GREEN : th.RED, true));

        bGroup.addView(ctrl.fieldTitle("LAN URL"));
        final EditText lanEt = ctrl.settingsInput(host.api().getLanUrl(), "http://192.168.1.100:4420");
        lanEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        lanEt.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        bGroup.addView(lanEt);

        bGroup.addView(ctrl.fieldTitle("Tailscale URL"));
        final EditText tsEt = ctrl.settingsInput(host.api().getTailscaleUrl(), "https://host.tailnet.ts.net or http://100.64.0.1:4420");
        tsEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tsEt.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        bGroup.addView(tsEt);

        bGroup.addView(ctrl.fieldTitle("Bearer Token"));
        LinearLayout tokRow = new LinearLayout(ctx);
        tokRow.setOrientation(LinearLayout.HORIZONTAL);
        tokRow.setGravity(Gravity.CENTER_VERTICAL);
        tokRow.setBackground(th.inputDrawable(ctx, false));
        final EditText tokEt = ctrl.settingsInput(host.api().getToken(), "Bridge token");
        tokEt.setBackground(null);
        tokEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tokEt.setTransformationMethod(PasswordTransformationMethod.getInstance());
        tokEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        tokRow.addView(tokEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean[] tokVisible = {false};
        final ImageView[] eyeIvRef = new ImageView[1];
        FrameLayout eyeBtn = new FrameLayout(ctx);
        eyeBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, Theme.R_CAPSULE)));
        eyeBtn.setClickable(true);
        eyeBtn.setContentDescription("Show token");
        Spring.attachPressSpring(eyeBtn, 0.90f);
        ImageView eyeIv = new ImageView(ctx);
        eyeIv.setImageDrawable(new AgIcons("eye", th.MUTED).size(Theme.dp(ctx, 17)));
        eyeIvRef[0] = eyeIv;
        eyeBtn.addView(eyeIv, new FrameLayout.LayoutParams(Theme.dp(ctx, 17), Theme.dp(ctx, 17), Gravity.CENTER));
        eyeBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            tokVisible[0] = !tokVisible[0];
            int selPos = tokEt.getSelectionEnd();
            tokEt.setTransformationMethod(tokVisible[0] ? null : PasswordTransformationMethod.getInstance());
            if (selPos >= 0 && selPos <= tokEt.getText().length()) tokEt.setSelection(selPos);
            eyeIvRef[0].setImageDrawable(new AgIcons(tokVisible[0] ? "eye_off" : "eye", th.MUTED).size(Theme.dp(ctx, 17)));
            eyeBtn.setContentDescription(tokVisible[0] ? "Hide token" : "Show token");
        });
        tokRow.addView(eyeBtn, new LinearLayout.LayoutParams(Theme.dp(ctx, 44), Theme.dp(ctx, 44)));
        bGroup.addView(tokRow);

        final TextView saveBtn = UiWidgets.boldText(ctx, "Save & Test Connection", 13f, th.ON_BLUE);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(0, Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11));
        saveBtn.setBackground(th.primaryButtonBg(ctx));
        saveBtn.setClickable(true);
        Spring.attachPressSpring(saveBtn, 0.96f);
        saveBtn.setOnClickListener(v -> {
            if (!saveBtn.isEnabled()) return;
            host.haptics().confirm(v);
            host.hideKeyboard(tokEt);
            saveBtn.setEnabled(false);
            saveBtn.setAlpha(0.6f);
            saveBtn.setText("Testing\u2026");
            host.onTestBridge(lanEt.getText().toString(), tsEt.getText().toString(), tokEt.getText().toString(),
                settingsGen, sv.getScrollY());
        });
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = Theme.dp(ctx, 12);
        bGroup.addView(saveBtn, sbLp);

        body.addView(ctrl.sectionHeader("Diagnostics"));
        body.addView(ctrl.diagLine("Language Server", host.api().isLastLsConnected() ? "Connected" : "Unknown"));
        body.addView(ctrl.diagLine("Antigravity CLI (ACP)",
            host.api().isLastAgyReady() ? "Ready" : (host.api().isLastAgyInstalled() ? "Installed (Sign-in needed)" : "Not installed")));
        body.addView(ctrl.diagLine("Codex App-Server", host.api().isLastCodexEnabled() ? "Ready" : "Not configured"));
        body.addView(ctrl.diagLine("Claude Code SDK", host.api().isLastClaudeEnabled() ? "Ready" : "Not configured"));
        body.addView(ctrl.diagLine("Android", "API " + Build.VERSION.SDK_INT + " (" + Build.VERSION.RELEASE + ")"));

        if (restoreScrollY > 0) {
            sv.post(() -> sv.scrollTo(0, restoreScrollY));
        }
    }

    private String buildAllProvidersSummary() {
        return "Gemini: " + Models.approvalModeShortLabel(host.getProviderApprovalMode("gemini"))
            + ("acp".equalsIgnoreCase(host.getChatEngine()) ? " (ACP)" : " (Desktop)")
            + " \u00b7 Codex: " + Models.approvalModeShortLabel(host.getProviderApprovalMode("codex"))
            + " \u00b7 Claude: " + Models.approvalModeShortLabel(host.getProviderApprovalMode("claude"));
    }

    void showProviderSettingsSheet(final String focusProvider) {
        showProviderSettingsSheet(focusProvider, 0, true);
    }

    private void showProviderSettingsSheet(final String focusProvider, final int restoreScrollY, final boolean fetchFresh) {
        final Theme th = host.theme();
        boolean morph = ctrl.isModalAlive();
        final int[] genHolder = {0};
        final ScrollView[] svRef = new ScrollView[1];
        FrameLayout refreshBtn = UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 16, 42, "Refresh provider settings", v -> {
            host.haptics().tick(v);
            int curY = svRef[0] != null ? svRef[0].getScrollY() : 0;
            host.loadProviderSettings(() -> {
                if (ctrl.isModalAlive(genHolder[0])) showProviderSettingsSheet(focusProvider, curY, false);
            });
        });
        LinearLayout sheet = ctrl.openBottomSheet("Provider Defaults", refreshBtn, !morph);
        genHolder[0] = ctrl.getModalGen();

        final ScrollView sv = ctrl.makeSheetScroll(520);
        svRef[0] = sv;
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        boolean allYolo = "yolo".equals(host.getProviderApprovalMode("gemini"))
            && "yolo".equals(host.getProviderApprovalMode("codex"))
            && "yolo".equals(host.getProviderApprovalMode("claude"));
        View masterRow = ctrl.switchRow("Global YOLO Mode",
            "Auto-approve tools across all providers",
            allYolo, newOn -> {
                host.setYoloAllProviders(newOn);
                showProviderSettingsSheet(focusProvider, sv.getScrollY(), false);
            });
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mcLp.bottomMargin = Theme.dp(ctx, 10);
        body.addView(masterRow, mcLp);

        String normFocus = Models.normalizeProviderKey(focusProvider);
        String[] order;
        if ("codex".equals(normFocus)) order = new String[]{"codex", "claude", "gemini"};
        else if ("claude".equals(normFocus)) order = new String[]{"claude", "codex", "gemini"};
        else order = new String[]{"gemini", "codex", "claude"};

        for (String provKey : order) {
            body.addView(buildProviderSettingsCard(provKey, provKey.equals(normFocus), focusProvider, sv));
        }

        if (restoreScrollY > 0) {
            sv.post(() -> sv.scrollTo(0, restoreScrollY));
        }
        if (fetchFresh) {
            host.loadProviderSettings(() -> {
                if (ctrl.isModalAlive(genHolder[0])) {
                    showProviderSettingsSheet(focusProvider, sv.getScrollY(), false);
                }
            });
        }
    }

    private View buildProviderSettingsCard(final String provKey, final boolean highlighted, final String focusProvider, final ScrollView parentSv) {
        final Theme th = host.theme();
        final boolean isGemini = "gemini".equals(provKey);
        final boolean isCodex = "codex".equals(provKey);
        final String displayTitle = isGemini ? "Gemini (Antigravity)"
            : (isCodex ? "Codex App-Server" : "Claude Code SDK");
        final String iconName = isGemini ? "gemini" : (isCodex ? "codex" : "claude");
        final int iconColor = isGemini ? th.BLUE_TEXT : (isCodex ? th.GREEN : th.AMBER);
        final String pickerProvKey = "claude".equals(provKey) ? "claude-code" : provKey;

        Map<String, Models.ProviderSetting> cached = host.api().getCachedProviderSettings();
        Models.ProviderSetting remote = cached != null ? cached.get(provKey) : null;

        final String curModel = host.getProviderModelId(provKey);
        final String curEff = host.getProviderEffort(provKey);
        final String curAppr = Models.normalizeApprovalMode(host.getProviderApprovalMode(provKey));
        final String curEngine = isGemini
            ? ("acp".equalsIgnoreCase(host.getChatEngine()) ? "acp" : "desktop") : "";
        final boolean isYolo = "yolo".equals(curAppr);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 13), Theme.dp(ctx, 12), Theme.dp(ctx, 13), Theme.dp(ctx, 12));
        card.setBackground(isYolo
            ? Theme.rect(th.translucentSurface(), Theme.withAlpha(th.AMBER, 110), th.strokePx(ctx), Theme.dp(ctx, Theme.R_SURFACE))
            : th.surfaceDrawable(ctx));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = Theme.dp(ctx, 12);
        card.setLayoutParams(cLp);

        // Card header: Icon + Name + Status + Default Model button
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, iconColor).size(Theme.dp(ctx, 16)));
        hdr.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = Theme.dp(ctx, 8);
        titleCol.addView(UiWidgets.text(ctx, displayTitle, 14f, th.INK, true));
        String statusStr;
        if (isGemini) {
            statusStr = (host.api().isLastAgyReady() ? "ACP Ready" : "ACP CLI")
                + (host.api().isLastLsConnected() ? " \u00b7 Desktop Live" : "");
        } else if (isCodex) {
            statusStr = host.api().isLastCodexEnabled() ? "App-Server Ready" : "Not configured";
        } else {
            statusStr = host.api().isLastClaudeEnabled()
                ? ("SDK Ready" + (remote != null && !remote.authMode.isEmpty() ? " \u00b7 " + remote.authMode : ""))
                : "Not configured";
        }
        titleCol.addView(UiWidgets.text(ctx, statusStr, 11f, th.FAINT, false));
        hdr.addView(titleCol, tcLp);

        TextView modelPill = UiWidgets.boldText(ctx, Models.formatModelHuman(curModel), 11.5f, th.BLUE_TEXT);
        modelPill.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 6), Theme.dp(ctx, 11), Theme.dp(ctx, 6));
        modelPill.setBackground(th.chipDrawable(ctx, true));
        modelPill.setClickable(true);
        Spring.attachPressSpring(modelPill, 0.94f);
        modelPill.setOnClickListener(v -> {
            host.haptics().tick(v);
            final int curY = parentSv != null ? parentSv.getScrollY() : 0;
            ctrl.pushSheetBack(() -> showProviderSettingsSheet(focusProvider, curY, false));
            host.setSelectedProvider("claude".equals(provKey) ? "claude" : provKey);
            ctrl.showModelPicker(false, pickerProvKey, false);
        });
        hdr.addView(modelPill);
        card.addView(hdr);

        final String[] activeEngineState = {curEngine};
        final String[] activeEffState = {(curEff == null || curEff.isEmpty()) ? "high" : curEff};
        final String[] activeApprState = {curAppr};
        final TextView[] descTvRef = new TextView[1];

        final Runnable refreshCardVisuals = () -> {
            boolean yoloNow = "yolo".equals(activeApprState[0]);
            card.setBackground(yoloNow
                ? Theme.rect(th.translucentSurface(), Theme.withAlpha(th.AMBER, 110), th.strokePx(ctx), Theme.dp(ctx, Theme.R_SURFACE))
                : th.surfaceDrawable(ctx));
            if (descTvRef[0] != null) {
                String d;
                if (isCodex) {
                    d = yoloNow ? "Auto-approves all tools and shell commands."
                        : ("plan".equals(activeApprState[0]) ? "Read-only plan mode; asks before changes."
                        : ("auto".equals(activeApprState[0]) ? "Auto-approves workspace file edits."
                        : "Prompts before running tools or edits."));
                } else if (isGemini) {
                    if ("acp".equals(activeEngineState[0])) {
                        d = yoloNow ? "Interactive ACP auto-approves tools & commands."
                            : "Interactive ACP: " + Models.approvalModeHumanLabel(activeApprState[0]) + ".";
                    } else {
                        d = "Desktop Sync follows PC IDE policy; switch to ACP for phone controls.";
                    }
                } else {
                    d = yoloNow ? "Auto-approves all tools and shell commands."
                        : ("auto".equals(activeApprState[0]) ? "Auto-approves workspace file edits."
                        : ("plan".equals(activeApprState[0]) ? "Read-only plan mode; proposes changes first."
                        : "Prompts before running tools or edits."));
                }
                descTvRef[0].setText(d);
                descTvRef[0].setTextColor(yoloNow ? th.AMBER : th.FAINT);
            }
        };

        if (isGemini) {
            card.addView(UiWidgets.text(ctx, "Execution Engine", 11.5f, th.MUTED, true));
            ((ViewGroup.MarginLayoutParams) card.getChildAt(card.getChildCount() - 1).getLayoutParams()).topMargin = Theme.dp(ctx, 9);
            String[][] engOpts = {{"desktop", "Desktop Sync"}, {"acp", "Interactive ACP"}};
            card.addView(buildSettingChipRow(engOpts, activeEngineState[0], false, picked -> {
                activeEngineState[0] = picked;
                host.setProviderSettings("gemini", picked, curModel, activeEffState[0], activeApprState[0]);
                refreshCardVisuals.run();
            }));
        }

        // Default Thinking / Reasoning Effort
        TextView effLbl = UiWidgets.text(ctx, isGemini ? "Thinking Level (ACP)" : "Reasoning Effort", 11.5f, th.MUTED, true);
        LinearLayout.LayoutParams elLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elLp.topMargin = Theme.dp(ctx, 9);
        elLp.bottomMargin = Theme.dp(ctx, 4);
        card.addView(effLbl, elLp);
        String[][] effOpts = "claude".equals(provKey)
            ? new String[][]{{"low", "Low"}, {"medium", "Medium"}, {"high", "High"}, {"max", "Max"}}
            : new String[][]{{"low", "Low"}, {"medium", "Medium"}, {"high", "High"}, {"xhigh", "XHigh"}};
        card.addView(buildSettingChipRow(effOpts, activeEffState[0], false, picked -> {
            activeEffState[0] = picked;
            host.setProviderSettings(provKey, activeEngineState[0], curModel, picked, activeApprState[0]);
        }));

        // Execution & Permission Mode
        TextView modeLbl = UiWidgets.text(ctx, "Permission Mode", 11.5f, th.MUTED, true);
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlLp.topMargin = Theme.dp(ctx, 9);
        mlLp.bottomMargin = Theme.dp(ctx, 4);
        card.addView(modeLbl, mlLp);
        String[][] apprOpts = {
            {"ask", "Ask"},
            {"auto", "Auto Edits"},
            {"plan", "Plan"},
            {"yolo", "YOLO"}
        };
        card.addView(buildSettingChipRow(apprOpts, activeApprState[0], true, picked -> {
            activeApprState[0] = picked;
            host.setProviderApprovalMode(provKey, picked);
            refreshCardVisuals.run();
        }));

        TextView descTv = UiWidgets.text(ctx, "", 11f, isYolo ? th.AMBER : th.FAINT, false);
        descTvRef[0] = descTv;
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Theme.dp(ctx, 6);
        card.addView(descTv, dLp);
        refreshCardVisuals.run();

        return card;
    }

    private View buildSettingChipRow(final String[][] opts, final String activeKey,
                                     final boolean highlightYolo, final SheetsController.TextSubmitCallback onPick) {
        final Theme th = host.theme();
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setHorizontalFadingEdgeEnabled(true);
        hsv.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] chipTvs = new TextView[opts.length];
        for (int idx = 0; idx < opts.length; idx++) {
            final int pos = idx;
            final String[] opt = opts[idx];
            final boolean sel = opt[0].equalsIgnoreCase(activeKey);
            final boolean isYolo = highlightYolo && "yolo".equals(opt[0]);
            int fg = sel ? (isYolo ? th.AMBER : th.BLUE_TEXT) : th.MUTED;
            TextView ch = UiWidgets.text(ctx, opt[1], 11.5f, fg, sel);
            ch.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 6.5f), Theme.dp(ctx, 12), Theme.dp(ctx, 6.5f));
            ch.setBackground(isYolo
                ? th.chipDrawable(ctx, sel, th.AMBER, th.AMBER_BG)
                : th.chipDrawable(ctx, sel));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = Theme.dp(ctx, 6);
            ch.setLayoutParams(clp);
            Spring.attachPressSpring(ch, 0.94f);
            ch.setOnClickListener(v -> {
                host.haptics().tick(v);
                for (int k = 0; k < opts.length; k++) {
                    boolean a = (k == pos);
                    boolean y = highlightYolo && "yolo".equals(opts[k][0]);
                    int nFg = a ? (y ? th.AMBER : th.BLUE_TEXT) : th.MUTED;
                    chipTvs[k].setTextColor(nFg);
                    chipTvs[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    chipTvs[k].setBackground(y
                        ? th.chipDrawable(ctx, a, th.AMBER, th.AMBER_BG)
                        : th.chipDrawable(ctx, a));
                }
                onPick.onSubmit(opt[0]);
            });
            chipTvs[idx] = ch;
            row.addView(ch);
        }
        hsv.addView(row);
        return hsv;
    }
}
