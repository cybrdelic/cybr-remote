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
import java.util.LinkedHashMap;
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
        badge.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 4), Theme.dp(ctx, 9), Theme.dp(ctx, 4));
        badge.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = Theme.dp(ctx, 6);
        badge.setLayoutParams(bLp);

        LinearLayout sheet = ctrl.openBottomSheet("Themes & Colors", badge, animateEntrance);

        // Category Tabs with sliding Spring indicator
        FrameLayout tabsHost = new FrameLayout(ctx);
        tabsHost.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 11)));
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 36));
        thLp.bottomMargin = Theme.dp(ctx, 10);
        sheet.addView(tabsHost, thLp);

        final View catIndicator = new View(ctx);
        catIndicator.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        FrameLayout.LayoutParams ciLp = new FrameLayout.LayoutParams(
            Theme.dp(ctx, 60), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        ciLp.topMargin = Theme.dp(ctx, 3);
        ciLp.bottomMargin = Theme.dp(ctx, 3);
        tabsHost.addView(catIndicator, ciLp);

        final LinearLayout tabRow = new LinearLayout(ctx);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        tabsHost.addView(tabRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Scrollable Swatch Grid
        final ScrollView sv = ctrl.makeSheetScroll(360);

        // Accent Swatch Strip (pinned above grid)
        TextView accHdr = UiWidgets.text(ctx, "Accent", 11.5f, th.MUTED, true);
        accHdr.setPadding(0, 0, 0, Theme.dp(ctx, 6));
        sheet.addView(accHdr);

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

        TextView presetHdr = UiWidgets.text(ctx, "Themes", 11.5f, th.MUTED, true);
        presetHdr.setPadding(0, 0, 0, Theme.dp(ctx, 6));
        sheet.addView(presetHdr);

        sheet.addView(sv);

        final LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setPadding(0, Theme.dp(ctx, 2), 0, Theme.dp(ctx, 10));
        sv.addView(grid);

        final Runnable[] populateGrid = new Runnable[1];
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
                card.setBackground(Theme.rect(pv.SURFACE, sel ? pv.BLUE : pv.BORDER,
                    sel ? Theme.dp(ctx, 2) : Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 12)));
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
                    Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 8)));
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
                sbDot.setBackground(Theme.rect(pv.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 2)));
                miniSb.addView(sbDot, new LinearLayout.LayoutParams(Theme.dp(ctx, 8), Theme.dp(ctx, 3)));
                View sbLine = new View(ctx);
                sbLine.setBackground(Theme.rect(pv.FAINT, Color.TRANSPARENT, 0, Theme.dp(ctx, 2)));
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
                mTitle.setBackground(Theme.rect(pv.INK, Color.TRANSPARENT, 0, Theme.dp(ctx, 2)));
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
                pill.setBackground(Theme.rect(pv.BLUE_SUBTLE, pv.BLUE, Math.max(1, Theme.dp(ctx, 0.8f)), Theme.dp(ctx, 99)));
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

            if (snap.isEmpty()) {
                FlipAnimator.staggerIn(grid, 14, 0f, Theme.dp(ctx, 10), 0.94f);
            } else {
                FlipAnimator.play(grid, snap, new FlipAnimator.Config()
                    .enter(0f, Theme.dp(ctx, 12), 0.92f)
                    .spring(760f, 34f)
                    .stagger(12, 8));
            }
        };

        final String[][] cats = {
            {Theme.CAT_ALL, "All"},
            {Theme.CAT_BLACK, "Black"},
            {Theme.CAT_COLOR, "Colored"},
            {Theme.CAT_LIGHT, "Light"}
        };
        final Map<String, TextView> catViews = new LinkedHashMap<>();
        final Runnable updateCatTabs = () -> {
            for (Map.Entry<String, TextView> e : catViews.entrySet()) {
                boolean s = e.getKey().equals(activeCat[0]);
                e.getValue().setTextColor(s ? th.INK : th.FAINT);
                e.getValue().setTypeface(s ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
            }
            final TextView actTv = catViews.get(activeCat[0]);
            if (actTv != null) {
                tabRow.post(() -> {
                    int w = actTv.getWidth();
                    if (w <= 0) return;
                    Spring.springWidth(catIndicator, w, 780f, 35f);
                    Spring.springTranslate(catIndicator, actTv.getLeft(), 0f, 780f, 35f);
                });
            }
        };

        for (final String[] c : cats) {
            TextView tv = UiWidgets.text(ctx, c[1], 12f, c[0].equals(activeCat[0]) ? th.INK : th.FAINT, true);
            tv.setGravity(Gravity.CENTER);
            tv.setClickable(true);
            tv.setOnClickListener(v -> {
                if (c[0].equals(activeCat[0])) return;
                host.haptics().tick(v);
                activeCat[0] = c[0];
                updateCatTabs.run();
                populateGrid[0].run();
            });
            catViews.put(c[0], tv);
            tabRow.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        updateCatTabs.run();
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

        final ScrollView sv = ctrl.makeSheetScroll(500);
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        // Appearance (Theme summary + quick preset pills + full Theme Studio button)
        body.addView(UiWidgets.text(ctx, "Appearance", 12.5f, th.MUTED, true));
        LinearLayout themeBox = new LinearLayout(ctx);
        themeBox.setOrientation(LinearLayout.VERTICAL);
        themeBox.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 10), Theme.dp(ctx, 12), Theme.dp(ctx, 10));
        themeBox.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = Theme.dp(ctx, 6);
        trLp.bottomMargin = Theme.dp(ctx, 14);
        body.addView(themeBox, trLp);

        LinearLayout themeTop = new LinearLayout(ctx);
        themeTop.setOrientation(LinearLayout.HORIZONTAL);
        themeTop.setGravity(Gravity.CENTER_VERTICAL);
        themeTop.setClickable(true);
        Spring.attachPressSpring(themeTop, 0.985f);
        themeTop.setOnClickListener(v -> {
            host.haptics().tick(v);
            final int curY = sv.getScrollY();
            ctrl.pushSheetBack(() -> showSettingsSheet(curY));
            showThemeSheet(Theme.CAT_ALL, 0, false);
        });

        LinearLayout swatchDots = new LinearLayout(ctx);
        swatchDots.setOrientation(LinearLayout.HORIZONTAL);
        swatchDots.setGravity(Gravity.CENTER_VERTICAL);
        swatchDots.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 5), Theme.dp(ctx, 6), Theme.dp(ctx, 5));
        swatchDots.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        View d1 = new View(ctx); d1.setBackground(Theme.circle(th.INK, Color.TRANSPARENT, 0));
        View d2 = new View(ctx); d2.setBackground(Theme.circle(th.BLUE, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams d2Lp = new LinearLayout.LayoutParams(Theme.dp(ctx, 10), Theme.dp(ctx, 10));
        d2Lp.leftMargin = Theme.dp(ctx, 4);
        swatchDots.addView(d1, new LinearLayout.LayoutParams(Theme.dp(ctx, 10), Theme.dp(ctx, 10)));
        swatchDots.addView(d2, d2Lp);
        themeTop.addView(swatchDots);

        LinearLayout tInfo = new LinearLayout(ctx);
        tInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tiLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tiLp.leftMargin = Theme.dp(ctx, 10);
        tInfo.setLayoutParams(tiLp);
        tInfo.addView(UiWidgets.text(ctx, th.themeName, 13.5f, th.INK, true));
        Theme.AccentSpec activeAcc = Theme.findAccent(th.accentId);
        tInfo.addView(UiWidgets.text(ctx, "Accent: " + activeAcc.name + " \u00b7 " + Theme.PRESETS.length + " themes",
            11.5f, th.FAINT, false));
        themeTop.addView(tInfo);

        TextView customizeBtn = UiWidgets.boldText(ctx, "Themes & Colors \u203a", 12f, th.BLUE_TEXT);
        customizeBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
        customizeBtn.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        themeTop.addView(customizeBtn);
        themeBox.addView(themeTop);

        // Quick 1-tap theme chips inside Settings
        HorizontalScrollView qScroll = new HorizontalScrollView(ctx);
        qScroll.setHorizontalScrollBarEnabled(false);
        qScroll.setHorizontalFadingEdgeEnabled(true);
        qScroll.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout.LayoutParams qsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qsLp.topMargin = Theme.dp(ctx, 10);
        themeBox.addView(qScroll, qsLp);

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
            chip.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 6), Theme.dp(ctx, 11), Theme.dp(ctx, 6));
            chip.setBackground(Theme.rect(act ? pv.BLUE_SUBTLE : pv.SURFACE_ALT,
                act ? pv.BLUE : Color.TRANSPARENT, act ? Math.max(1, Theme.dp(ctx, 1f)) : 0, Theme.dp(ctx, 99)));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chLp.rightMargin = Theme.dp(ctx, 6);
            chip.setLayoutParams(chLp);
            Spring.attachPressSpring(chip, 0.94f);

            View cDot = new View(ctx);
            cDot.setBackground(Theme.circle(pv.BLUE, Color.TRANSPARENT, 0));
            LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 8), Theme.dp(ctx, 8));
            cdLp.rightMargin = Theme.dp(ctx, 5);
            chip.addView(cDot, cdLp);
            chip.addView(UiWidgets.text(ctx, sp.name, 11.5f, act ? th.INK : pv.INK, act));
            chip.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.onSetTheme(sp.id, th.accentId, false, Theme.CAT_ALL, 0);
            });
            qRow.addView(chip);
        }

        View tbDiv = UiWidgets.hairline(ctx, th, 0);
        LinearLayout.LayoutParams tbDivLp = (LinearLayout.LayoutParams) tbDiv.getLayoutParams();
        tbDivLp.topMargin = Theme.dp(ctx, 10);
        tbDivLp.bottomMargin = Theme.dp(ctx, 2);
        themeBox.addView(tbDiv);

        themeBox.addView(ctrl.switchRow(
            "Transparent Launcher Glass",
            "Blur CybrLauncher & wallpaper behind app",
            host.isTransparentGlass(),
            on -> host.setTransparentGlass(on)));

        // Providers, Execution Engine & Permissions (unified — no duplicate standalone engine section)
        body.addView(UiWidgets.text(ctx, "Providers & Permissions", 12.5f, th.MUTED, true));
        LinearLayout provCard = new LinearLayout(ctx);
        provCard.setOrientation(LinearLayout.VERTICAL);
        provCard.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvLp.topMargin = Theme.dp(ctx, 6);
        pvLp.bottomMargin = Theme.dp(ctx, 14);
        body.addView(provCard, pvLp);

        final TextView provSummaryTv = UiWidgets.text(ctx, buildAllProvidersSummary(), 11.5f, th.FAINT, false);
        provSummaryTv.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 10), Theme.dp(ctx, 12), Theme.dp(ctx, 2));
        provCard.addView(provSummaryTv);

        boolean allYoloNow = "yolo".equals(host.getProviderApprovalMode("gemini"))
            && "yolo".equals(host.getProviderApprovalMode("codex"))
            && "yolo".equals(host.getProviderApprovalMode("claude"));
        provCard.addView(ctrl.switchRow("YOLO Mode (All Providers)",
            "Auto-approve tools & edits on Codex, Claude & Gemini ACP",
            allYoloNow, newOn -> {
                host.setYoloAllProviders(newOn);
                provSummaryTv.setText(buildAllProvidersSummary());
            }));
        provCard.addView(UiWidgets.hairline(ctx, th, 12));

        // Gemini New Chat Engine folded cleanly inside Providers & Permissions
        LinearLayout engBlock = new LinearLayout(ctx);
        engBlock.setOrientation(LinearLayout.VERTICAL);
        engBlock.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 10));
        engBlock.addView(UiWidgets.text(ctx, "Gemini New Chat Engine", 12f, th.MUTED, true));
        LinearLayout engSeg = new LinearLayout(ctx);
        engSeg.setOrientation(LinearLayout.HORIZONTAL);
        engSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        engSeg.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams egLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        egLp.topMargin = Theme.dp(ctx, 6);
        final boolean acpNow = "acp".equalsIgnoreCase(host.getChatEngine());
        final String[] engLabels = {"Desktop Sync", "Interactive ACP"};
        final TextView[] engBtns = new TextView[2];
        for (int eIdx = 0; eIdx < 2; eIdx++) {
            final boolean isAcp = (eIdx == 1);
            boolean act = (isAcp == acpNow);
            TextView tv = UiWidgets.text(ctx, engLabels[eIdx], 12f, act ? th.INK : th.FAINT, act);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 6.5f), 0, Theme.dp(ctx, 6.5f));
            if (act) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            Spring.attachPressSpring(tv, 0.96f);
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.setChatEngine(isAcp ? "acp" : "desktop");
                provSummaryTv.setText(buildAllProvidersSummary());
                for (int k = 0; k < 2; k++) {
                    boolean a = ((k == 1) == isAcp);
                    engBtns[k].setTextColor(a ? th.INK : th.FAINT);
                    engBtns[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    engBtns[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)) : null);
                }
            });
            engBtns[eIdx] = tv;
            engSeg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        engBlock.addView(engSeg, egLp);
        String agyHint = host.api().isLastAgyReady()
            ? "Interactive ACP supports remote approvals & instant stop"
            : (host.api().isLastAgyInstalled()
                ? "Sign in with 'agy' on PC to enable Interactive ACP"
                : "agy CLI not detected on host PC");
        TextView agyHintTv = UiWidgets.text(ctx, agyHint, 11f, th.FAINT, false);
        agyHintTv.setPadding(Theme.dp(ctx, 2), Theme.dp(ctx, 5), Theme.dp(ctx, 2), 0);
        engBlock.addView(agyHintTv);
        provCard.addView(engBlock);
        provCard.addView(UiWidgets.hairline(ctx, th, 12));

        LinearLayout allProvRow = new LinearLayout(ctx);
        allProvRow.setOrientation(LinearLayout.HORIZONTAL);
        allProvRow.setGravity(Gravity.CENTER_VERTICAL);
        allProvRow.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 11), Theme.dp(ctx, 12), Theme.dp(ctx, 11));
        allProvRow.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
        allProvRow.setClickable(true);
        Spring.attachPressSpring(allProvRow, 0.985f);
        allProvRow.setOnClickListener(v -> {
            host.haptics().tick(v);
            final int curY = sv.getScrollY();
            ctrl.pushSheetBack(() -> showSettingsSheet(curY));
            showProviderSettingsSheet(host.getSelectedProvider());
        });
        ImageView apIc = new ImageView(ctx);
        apIc.setImageDrawable(new AgIcons("sliders", th.BLUE_TEXT).size(Theme.dp(ctx, 16)));
        allProvRow.addView(apIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));
        LinearLayout apCol = new LinearLayout(ctx);
        apCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams apcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        apcLp.leftMargin = Theme.dp(ctx, 10);
        apCol.addView(UiWidgets.text(ctx, "Per-Provider Defaults", 13.5f, th.INK, true));
        apCol.addView(UiWidgets.text(ctx, "Models, reasoning effort & approval policies", 11.5f, th.FAINT, false));
        allProvRow.addView(apCol, apcLp);
        allProvRow.addView(UiWidgets.boldText(ctx, "Open \u203a", 12f, th.BLUE_TEXT));
        provCard.addView(allProvRow);

        // Glass & Lighting control
        body.addView(UiWidgets.text(ctx, "Glass & Lighting", 12.5f, th.MUTED, true));
        LinearLayout glassSeg = new LinearLayout(ctx);
        glassSeg.setOrientation(LinearLayout.HORIZONTAL);
        glassSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        glassSeg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.topMargin = Theme.dp(ctx, 6);
        gbLp.bottomMargin = Theme.dp(ctx, 14);
        final String curGlass = host.getGlassMode();
        final String[][] glassModes = {{"full", "Full Glass"}, {"subtle", "Subtle"}};
        final TextView[] glassSegTvs = new TextView[glassModes.length];
        for (int idx = 0; idx < glassModes.length; idx++) {
            final int pos = idx;
            final String[] gm = glassModes[idx];
            boolean act = gm[0].equals(curGlass);
            TextView tv = UiWidgets.text(ctx, gm[1], 12f, act ? th.INK : th.FAINT, act);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
            if (act) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            Spring.attachPressSpring(tv, 0.96f);
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.setGlassMode(gm[0]);
                for (int k = 0; k < glassSegTvs.length; k++) {
                    boolean a = (k == pos);
                    glassSegTvs[k].setTextColor(a ? th.INK : th.FAINT);
                    glassSegTvs[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    glassSegTvs[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)) : null);
                }
            });
            glassSegTvs[idx] = tv;
            glassSeg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(glassSeg, gbLp);

        // Composer Target inside chat (unified labels across Settings, Model Picker & Composer Actions)
        body.addView(UiWidgets.text(ctx, "Composer Target", 12.5f, th.MUTED, true));
        LinearLayout sendSeg = new LinearLayout(ctx);
        sendSeg.setOrientation(LinearLayout.HORIZONTAL);
        sendSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        sendSeg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));
        LinearLayout.LayoutParams sgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sgLp.topMargin = Theme.dp(ctx, 6);
        sgLp.bottomMargin = Theme.dp(ctx, 14);
        String ct = host.getComposerTarget();
        final String[][] targets = {{"reply", "Reply in chat"}, {"new", "New chat"}, {"followup", "Follow-up"}};
        final TextView[] setSegTvs = new TextView[targets.length];
        for (int idx = 0; idx < targets.length; idx++) {
            final int pos = idx;
            final String[] tg = targets[idx];
            boolean act = tg[0].equals(ct);
            TextView tv = UiWidgets.text(ctx, tg[1], 12f, act ? th.INK : th.FAINT, act);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
            if (act) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            Spring.attachPressSpring(tv, 0.96f);
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.setComposerTarget(tg[0]);
                for (int k = 0; k < setSegTvs.length; k++) {
                    boolean a = (k == pos);
                    setSegTvs[k].setTextColor(a ? th.INK : th.FAINT);
                    setSegTvs[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    setSegTvs[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)) : null);
                }
            });
            setSegTvs[idx] = tv;
            sendSeg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(sendSeg, sgLp);

        // Chat Display switches (animated in-place without sheet reload)
        body.addView(UiWidgets.text(ctx, "Chat Display", 12.5f, th.MUTED, true));
        LinearLayout prefsGroup = new LinearLayout(ctx);
        prefsGroup.setOrientation(LinearLayout.VERTICAL);
        prefsGroup.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams pgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pgLp.topMargin = Theme.dp(ctx, 6);
        pgLp.bottomMargin = Theme.dp(ctx, 14);
        body.addView(prefsGroup, pgLp);

        prefsGroup.addView(ctrl.switchRow("Full Progress Timeline", "Keep every step, thought & output expanded",
            host.isFullProgressMode(), newOn -> {
                host.setFullProgressMode(newOn);
            }));
        prefsGroup.addView(UiWidgets.hairline(ctx, th, 12));
        prefsGroup.addView(ctrl.switchRow("Keep Screen Awake", "Prevent sleep while an agent runs",
            host.isKeepAwake(), newOn -> {
                host.setKeepAwake(newOn);
                host.onPrefsChanged();
            }));
        prefsGroup.addView(UiWidgets.hairline(ctx, th, 12));
        prefsGroup.addView(ctrl.switchRow("Show Reasoning", "Display thought steps inside activity blocks",
            host.isShowThinking(), newOn -> {
                host.setShowThinking(newOn);
                host.onPrefsChanged();
            }));
        prefsGroup.addView(UiWidgets.hairline(ctx, th, 12));
        prefsGroup.addView(ctrl.switchRow("Show Tool Steps", "Display file reads, edits & shell commands",
            host.isShowTools(), newOn -> {
                host.setShowTools(newOn);
                host.onPrefsChanged();
            }));
        prefsGroup.addView(UiWidgets.hairline(ctx, th, 12));
        prefsGroup.addView(ctrl.switchRow("Completion Haptic", "Subtle pulse when a turn finishes",
            host.isNotifyOnComplete(), newOn -> {
                host.setNotifyOnComplete(newOn);
            }));
        prefsGroup.addView(UiWidgets.hairline(ctx, th, 12));
        prefsGroup.addView(ctrl.switchRow("Background Alerts", "Notify on finishes, approvals & low quota",
            host.isBackgroundMonitorEnabled(), newOn -> {
                host.setBackgroundMonitorEnabled(newOn);
            }));

        // Home Feed Order (Most Recent strictly chronological vs Pinned & Active boosted to top)
        body.addView(UiWidgets.text(ctx, "Home Feed Order", 12.5f, th.MUTED, true));
        LinearLayout sortSeg = new LinearLayout(ctx);
        sortSeg.setOrientation(LinearLayout.HORIZONTAL);
        sortSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        sortSeg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));
        LinearLayout.LayoutParams srtLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srtLp.topMargin = Theme.dp(ctx, 6);
        srtLp.bottomMargin = Theme.dp(ctx, 14);
        final boolean sortRecentNow = host.isHomeSortByRecent();
        final String[] sortLabels = {"Pinned & Active", "Most recent"};
        final TextView[] sortBtns = new TextView[2];
        for (int sIdx = 0; sIdx < 2; sIdx++) {
            final boolean isRecent = (sIdx == 1);
            boolean act = (isRecent == sortRecentNow);
            TextView tv = UiWidgets.text(ctx, sortLabels[sIdx], 12f, act ? th.INK : th.FAINT, act);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
            if (act) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            Spring.attachPressSpring(tv, 0.96f);
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.setHomeSortByRecent(isRecent);
                for (int k = 0; k < 2; k++) {
                    boolean a = ((k == 1) == isRecent);
                    sortBtns[k].setTextColor(a ? th.INK : th.FAINT);
                    sortBtns[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    sortBtns[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)) : null);
                }
            });
            sortBtns[sIdx] = tv;
            sortSeg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(sortSeg, srtLp);

        // Quick shortcut to Usage & Quotas
        LinearLayout usageCard = new LinearLayout(ctx);
        usageCard.setOrientation(LinearLayout.HORIZONTAL);
        usageCard.setGravity(Gravity.CENTER_VERTICAL);
        usageCard.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 10), Theme.dp(ctx, 12), Theme.dp(ctx, 10));
        usageCard.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        usageCard.setClickable(true);
        Spring.attachPressSpring(usageCard, 0.985f);
        usageCard.setOnClickListener(v -> {
            host.haptics().tick(v);
            final int curY = sv.getScrollY();
            ctrl.pushSheetBack(() -> showSettingsSheet(curY));
            host.onOpenUsageSheet();
        });
        ImageView ugIc = new ImageView(ctx);
        ugIc.setImageDrawable(new AgIcons("gauge", th.BLUE_TEXT).size(Theme.dp(ctx, 16)));
        usageCard.addView(ugIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));
        LinearLayout ugTextCol = new LinearLayout(ctx);
        ugTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ugTLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ugTLp.leftMargin = Theme.dp(ctx, 10);
        ugTextCol.addView(UiWidgets.text(ctx, "Usage & Quotas", 13.5f, th.INK, true));
        ugTextCol.addView(UiWidgets.text(ctx, "Credits, 5h/7d windows, spend & cache savings", 11.5f, th.FAINT, false));
        usageCard.addView(ugTextCol, ugTLp);
        usageCard.addView(UiWidgets.boldText(ctx, "Open \u203a", 12f, th.BLUE_TEXT));
        LinearLayout.LayoutParams ucLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ucLp.bottomMargin = Theme.dp(ctx, 14);
        body.addView(usageCard, ucLp);

        // Bridge Connection
        body.addView(UiWidgets.text(ctx, "Bridge Connection", 12.5f, th.MUTED, true));
        LinearLayout bGroup = new LinearLayout(ctx);
        bGroup.setOrientation(LinearLayout.VERTICAL);
        bGroup.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 12), Theme.dp(ctx, 12), Theme.dp(ctx, 12));
        bGroup.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bgLp.topMargin = Theme.dp(ctx, 6);
        bgLp.bottomMargin = Theme.dp(ctx, 14);
        body.addView(bGroup, bgLp);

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
        tokRow.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        final EditText tokEt = ctrl.settingsInput(host.api().getToken(), "Bridge token");
        tokEt.setBackground(null);
        tokEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tokEt.setTransformationMethod(PasswordTransformationMethod.getInstance());
        tokEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        tokRow.addView(tokEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean[] tokVisible = {false};
        final ImageView[] eyeIvRef = new ImageView[1];
        FrameLayout eyeBtn = new FrameLayout(ctx);
        eyeBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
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
        saveBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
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

        body.addView(UiWidgets.text(ctx, "Diagnostics", 12.5f, th.MUTED, true));
        LinearLayout diagCard = ctrl.makeCardBox();
        LinearLayout.LayoutParams dcLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dcLp.topMargin = Theme.dp(ctx, 6);
        dcLp.bottomMargin = Theme.dp(ctx, 8);
        diagCard.addView(ctrl.diagLine("Language Server", host.api().isLastLsConnected() ? "Connected" : "Unknown"));
        diagCard.addView(ctrl.diagLine("Antigravity CLI (ACP)",
            host.api().isLastAgyReady() ? "Ready" : (host.api().isLastAgyInstalled() ? "Installed (Sign-in needed)" : "Not installed")));
        diagCard.addView(ctrl.diagLine("Codex App-Server", host.api().isLastCodexEnabled() ? "Ready" : "Not configured"));
        diagCard.addView(ctrl.diagLine("Claude Code SDK", host.api().isLastClaudeEnabled() ? "Ready" : "Not configured"));
        diagCard.addView(ctrl.diagLine("Android", "API " + Build.VERSION.SDK_INT + " (" + Build.VERSION.RELEASE + ")"));
        body.addView(diagCard, dcLp);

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
            Spring.springRotation(v, 360f, 520f, 28f);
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
        final LinearLayout masterCard = new LinearLayout(ctx);
        masterCard.setOrientation(LinearLayout.VERTICAL);
        masterCard.setBackground(Theme.rect(allYolo ? Theme.withAlpha(th.AMBER, 28) : th.SURFACE,
            Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mcLp.bottomMargin = Theme.dp(ctx, 12);
        body.addView(masterCard, mcLp);
        masterCard.addView(ctrl.switchRow("Global YOLO Mode",
            "Auto-approve tools across Gemini ACP, Codex & Claude Code",
            allYolo, newOn -> {
                host.setYoloAllProviders(newOn);
                showProviderSettingsSheet(focusProvider, sv.getScrollY(), false);
            }));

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
        card.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 11), Theme.dp(ctx, 12), Theme.dp(ctx, 11));
        int cardBg = isYolo ? th.AMBER_BG : (highlighted ? th.BLUE_SUBTLE : th.SURFACE);
        card.setBackground(Theme.rect(cardBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = Theme.dp(ctx, 12);
        card.setLayoutParams(cLp);

        // Card header: Icon + Name + Status badge + Default Model button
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

        TextView modelPill = UiWidgets.boldText(ctx, Models.formatModelHuman(curModel) + " \u203a", 11f, th.BLUE_TEXT);
        modelPill.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
        modelPill.setBackground(Theme.rect(th.SURFACE_ALT, th.BORDER, Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 8)));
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
            int nextBg = yoloNow ? th.AMBER_BG : (highlighted ? th.BLUE_SUBTLE : th.SURFACE);
            card.setBackground(Theme.rect(nextBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
            if (descTvRef[0] != null) {
                String d;
                if (isCodex) {
                    d = yoloNow ? "Codex policy: approvalPolicy=never \u00b7 sandbox=danger-full-access"
                        : ("plan".equals(activeApprState[0]) ? "Codex policy: on-request \u00b7 read-only sandbox"
                        : ("auto".equals(activeApprState[0]) ? "Codex policy: never \u00b7 workspace-write sandbox"
                        : "Codex policy: on-request \u00b7 workspace-write sandbox"));
                } else if (isGemini) {
                    if ("acp".equals(activeEngineState[0])) {
                        d = yoloNow ? "Interactive ACP auto-approves tools & shell commands (questions still ask)."
                            : "Interactive ACP mode: " + Models.approvalModeHumanLabel(activeApprState[0]);
                    } else {
                        d = "Desktop Sync mirrors PC IDE policy; switch engine to Interactive ACP for remote YOLO.";
                    }
                } else {
                    d = yoloNow ? "Claude permissionMode=bypassPermissions (auto-approves tools)"
                        : "Claude permissionMode=" + ("auto".equals(activeApprState[0]) ? "acceptEdits" : ("plan".equals(activeApprState[0]) ? "plan" : "default"));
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
            int fg = sel ? (isYolo ? Theme.contrastOn(th.AMBER) : th.ON_BLUE) : (isYolo ? th.AMBER : th.MUTED);
            int bg = sel ? (isYolo ? th.AMBER : th.BLUE) : (isYolo ? th.AMBER_BG : th.SURFACE_ALT);
            TextView ch = UiWidgets.text(ctx, opt[1], 11.5f, fg, sel || isYolo);
            ch.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6.5f), Theme.dp(ctx, 10), Theme.dp(ctx, 6.5f));
            ch.setBackground(Theme.rect(bg, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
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
                    int nFg = a ? (y ? Theme.contrastOn(th.AMBER) : th.ON_BLUE) : (y ? th.AMBER : th.MUTED);
                    int nBg = a ? (y ? th.AMBER : th.BLUE) : (y ? th.AMBER_BG : th.SURFACE_ALT);
                    chipTvs[k].setTextColor(nFg);
                    chipTvs[k].setTypeface((a || y) ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    chipTvs[k].setBackground(Theme.rect(nBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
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
