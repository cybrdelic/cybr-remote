package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Modular sheets for:
 * - Direct Remote Terminal (zero-token PC shell with live SSE streaming & kill)
 * - PC localhost Dev-Server Preview Proxy (auto-detected ports + embedded WebView)
 * - Reusable Custom Prompt Macros (CRUD + {{workspace}} / {{clipboard}} interpolation)
 */
final class TerminalAndPreviewSheets {
    private static final ExecutorService IO_EXEC = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final SheetsController ctrl;
    private final Context ctx;
    private final SheetsController.Host host;

    // Live terminal SSE listener hook while Terminal sheet is open
    private volatile String activeTerminalSessionId = "";
    private volatile TerminalStreamSink activeTerminalSink = null;

    interface TerminalStreamSink {
        void onChunk(String chunk, boolean done, Integer exitCode);
    }

    TerminalAndPreviewSheets(SheetsController ctrl) {
        this.ctrl = ctrl;
        this.ctx = ctrl.ctx;
        this.host = ctrl.host;
    }

    void onTerminalSseEvent(final String sessionId, final String chunk, final boolean done, final Integer exitCode) {
        final TerminalStreamSink sink = activeTerminalSink;
        if (sink == null || sessionId == null || !sessionId.equals(activeTerminalSessionId)) return;
        MAIN.post(() -> {
            if (activeTerminalSink == sink && sessionId.equals(activeTerminalSessionId)) {
                sink.onChunk(chunk != null ? chunk : "", done, exitCode);
            }
        });
    }

    // --------------------------------------------------- DIRECT REMOTE TERMINAL ----

    void showTerminalSheet(final String initialCwd) {
        final Theme th = host.theme();
        final String[] curCwd = {
            (initialCwd != null && !initialCwd.isEmpty()) ? initialCwd
                : (host.getSelectedWorkspace() != null ? host.getSelectedWorkspace() : "")
        };
        final boolean[] running = {false};
        final StringBuilder outputBuf = new StringBuilder();
        final int[] genHolder = {0};

        final TextView statusBadge = UiWidgets.boldText(ctx, "Ready", 11f, th.MUTED);
        statusBadge.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
        statusBadge.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.rightMargin = Theme.dp(ctx, 6);
        statusBadge.setLayoutParams(sbLp);

        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet("Terminal", statusBadge, !morph);
        final int myGen = ctrl.getModalGen();
        genHolder[0] = myGen;

        // Workspace selector row
        LinearLayout cwdRow = new LinearLayout(ctx);
        cwdRow.setOrientation(LinearLayout.HORIZONTAL);
        cwdRow.setGravity(Gravity.CENTER_VERTICAL);
        cwdRow.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 7), Theme.dp(ctx, 10), Theme.dp(ctx, 7));
        cwdRow.setBackground(Theme.hoverBg(th.SURFACE, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
        cwdRow.setClickable(true);
        Spring.attachPressSpring(cwdRow, 0.985f);
        ImageView fIc = new ImageView(ctx);
        fIc.setImageDrawable(new AgIcons("folder", th.BLUE_TEXT).size(Theme.dp(ctx, 14)));
        cwdRow.addView(fIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));
        final TextView cwdTv = UiWidgets.text(ctx,
            curCwd[0].isEmpty() ? "Default workspace" : curCwd[0], 12f, th.INK, true);
        cwdTv.setSingleLine(true);
        cwdTv.setEllipsize(TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.leftMargin = Theme.dp(ctx, 8);
        cwdRow.addView(cwdTv, cLp);

        TextView copyBtn = UiWidgets.text(ctx, "Copy", 11.5f, th.MUTED, true);
        copyBtn.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
        copyBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
        copyBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, outputBuf.toString());
        });
        cwdRow.addView(copyBtn);

        TextView clearBtn = UiWidgets.text(ctx, "Clear", 11.5f, th.MUTED, true);
        clearBtn.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 4), Theme.dp(ctx, 4));
        clearBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
        cwdRow.addView(clearBtn);

        cwdRow.setOnClickListener(v -> {
            host.haptics().tick(v);
            ctrl.pushSheetBack(() -> showTerminalSheet(curCwd[0]));
            ctrl.showWorkspacePickerSheet(false);
        });
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.bottomMargin = Theme.dp(ctx, 8);
        sheet.addView(cwdRow, crLp);

        // Quick preset + history command chips
        HorizontalScrollView chipsHsv = new HorizontalScrollView(ctx);
        chipsHsv.setHorizontalScrollBarEnabled(false);
        chipsHsv.setHorizontalFadingEdgeEnabled(true);
        chipsHsv.setFadingEdgeLength(Theme.dp(ctx, 18));
        final LinearLayout chipsRow = new LinearLayout(ctx);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsHsv.addView(chipsRow);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.bottomMargin = Theme.dp(ctx, 8);
        sheet.addView(chipsHsv, chLp);

        // Live streaming monospace console
        final ScrollView consoleSv = ctrl.makeSheetScroll(310);
        consoleSv.setBackground(Theme.rect(th.BG, th.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 12)));
        consoleSv.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 10), Theme.dp(ctx, 11), Theme.dp(ctx, 10));
        final TextView consoleTv = new TextView(ctx);
        consoleTv.setTypeface(Typeface.MONOSPACE);
        consoleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        consoleTv.setTextColor(th.INK);
        consoleTv.setLineSpacing(Theme.dp(ctx, 2.5f), 1.06f);
        consoleTv.setTextIsSelectable(true);
        consoleTv.setText("Run a shell command directly on your PC.\n");
        consoleTv.setTextColor(th.FAINT);
        consoleSv.addView(consoleTv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 250));
        svLp.bottomMargin = Theme.dp(ctx, 10);
        sheet.addView(consoleSv, svLp);

        // Command input + Run / Stop action row
        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText cmdEt = ctrl.settingsInput("", "Command (e.g. git status, npm test)\u2026");
        cmdEt.setTypeface(Typeface.MONOSPACE);
        cmdEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        cmdEt.setSingleLine(true);
        cmdEt.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputRow.addView(cmdEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView runBtn = UiWidgets.boldText(ctx, "Run", 12.5f, th.ON_BLUE);
        runBtn.setPadding(Theme.dp(ctx, 15), Theme.dp(ctx, 10), Theme.dp(ctx, 15), Theme.dp(ctx, 10));
        runBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        runBtn.setClickable(true);
        Spring.attachPressSpring(runBtn, 0.94f);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbLp.leftMargin = Theme.dp(ctx, 8);
        inputRow.addView(runBtn, rbLp);
        sheet.addView(inputRow);

        clearBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            outputBuf.setLength(0);
            consoleTv.setText("");
            statusBadge.setText("Ready");
            statusBadge.setTextColor(th.MUTED);
            statusBadge.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        });

        final Runnable updateRunBtn = () -> {
            if (running[0]) {
                runBtn.setText("Stop");
                runBtn.setTextColor(Theme.contrastOn(th.RED));
                runBtn.setBackground(Theme.rect(th.RED, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
            } else {
                runBtn.setText("Run");
                runBtn.setTextColor(th.ON_BLUE);
                runBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
            }
        };

        final Runnable[] pollFallbackRef = new Runnable[1];
        pollFallbackRef[0] = () -> {
            final String sid = activeTerminalSessionId;
            if (!running[0] || sid.isEmpty() || !ctrl.isModalAlive(myGen)) return;
            IO_EXEC.execute(() -> {
                try {
                    Models.TerminalSessionItem s = host.api().getTerminalSession(sid);
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen) || !sid.equals(activeTerminalSessionId)) return;
                        if (s.output != null && s.output.length() > outputBuf.length()) {
                            outputBuf.setLength(0);
                            outputBuf.append(s.output);
                            consoleTv.setTextColor(th.INK);
                            consoleTv.setText(outputBuf.toString());
                            consoleSv.post(() -> consoleSv.fullScroll(View.FOCUS_DOWN));
                        }
                        if (!s.running) {
                            running[0] = false;
                            updateRunBtn.run();
                            int ec = s.exitCode != null ? s.exitCode : 0;
                            statusBadge.setText(ec == 0 ? "Exit 0" : ("Exit " + ec));
                            statusBadge.setTextColor(ec == 0 ? th.GREEN : th.RED);
                            statusBadge.setBackground(Theme.rect(ec == 0 ? th.GREEN_BG : th.RED_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
                        } else {
                            MAIN.postDelayed(pollFallbackRef[0], 1100L);
                        }
                    });
                } catch (Exception ignored) {
                    MAIN.postDelayed(pollFallbackRef[0], 1600L);
                }
            });
        };

        final SheetsController.TextSubmitCallback executeCmd = cmd -> {
            final String clean = cmd != null ? cmd.trim() : "";
            if (clean.isEmpty()) return;
            host.hideKeyboard(cmdEt);
            cmdEt.setText("");
            running[0] = true;
            updateRunBtn.run();
            if (outputBuf.length() > 0 && outputBuf.charAt(outputBuf.length() - 1) != '\n') outputBuf.append('\n');
            outputBuf.append("$ ").append(clean).append('\n');
            consoleTv.setTextColor(th.INK);
            consoleTv.setText(outputBuf.toString());
            consoleSv.post(() -> consoleSv.fullScroll(View.FOCUS_DOWN));
            statusBadge.setText("Running");
            statusBadge.setTextColor(th.GREEN);
            statusBadge.setBackground(Theme.rect(th.GREEN_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));

            IO_EXEC.execute(() -> {
                try {
                    Models.TerminalSessionItem sess = host.api().runTerminalCommand(curCwd[0], clean);
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        activeTerminalSessionId = sess.id;
                        activeTerminalSink = (chunk, done, exitCode) -> {
                            if (!ctrl.isModalAlive(myGen)) return;
                            if (chunk != null && !chunk.isEmpty()) {
                                outputBuf.append(chunk);
                                if (outputBuf.length() > 120_000) {
                                    outputBuf.delete(0, outputBuf.length() - 120_000);
                                }
                                consoleTv.setTextColor(th.INK);
                                consoleTv.setText(outputBuf.toString());
                                consoleSv.post(() -> consoleSv.fullScroll(View.FOCUS_DOWN));
                            }
                            if (done) {
                                running[0] = false;
                                updateRunBtn.run();
                                int ec = exitCode != null ? exitCode : 0;
                                statusBadge.setText(ec == 0 ? "Exit 0" : ("Exit " + ec));
                                statusBadge.setTextColor(ec == 0 ? th.GREEN : th.RED);
                                statusBadge.setBackground(Theme.rect(ec == 0 ? th.GREEN_BG : th.RED_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
                            }
                        };
                        if (sess.output != null && !sess.output.isEmpty()) {
                            activeTerminalSink.onChunk(sess.output, !sess.running, sess.exitCode);
                        } else if (!sess.running) {
                            activeTerminalSink.onChunk("", true, sess.exitCode);
                        } else {
                            MAIN.postDelayed(pollFallbackRef[0], 900L);
                        }
                    });
                } catch (Exception e) {
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        running[0] = false;
                        updateRunBtn.run();
                        outputBuf.append("[error] ").append(e.getMessage()).append('\n');
                        consoleTv.setText(outputBuf.toString());
                        statusBadge.setText("Error");
                        statusBadge.setTextColor(th.RED);
                        statusBadge.setBackground(Theme.rect(th.RED_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
                    });
                }
            });
        };

        runBtn.setOnClickListener(v -> {
            if (running[0]) {
                host.haptics().dismiss(v);
                final String sid = activeTerminalSessionId;
                if (!sid.isEmpty()) {
                    IO_EXEC.execute(() -> {
                        try { host.api().killTerminalSession(sid); } catch (Exception ignored) {}
                    });
                }
                Toast.makeText(ctx, "Stopping command\u2026", Toast.LENGTH_SHORT).show();
            } else {
                host.haptics().confirm(v);
                executeCmd.onSubmit(cmdEt.getText().toString());
            }
        });
        cmdEt.setOnEditorActionListener((v, actionId, ev) -> {
            if ((actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) && !running[0]) {
                executeCmd.onSubmit(cmdEt.getText().toString());
                return true;
            }
            return false;
        });

        sheet.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                activeTerminalSink = null;
            }
        });

        // Populate preset + recent history chips
        final List<String> presets = new ArrayList<>(Arrays.asList("git status", "git diff --stat", "git log -n 5 --oneline"));
        final Runnable renderChips = () -> {
            chipsRow.removeAllViews();
            for (final String cmd : presets) {
                TextView ch = UiWidgets.text(ctx, cmd, 11.5f, th.MUTED, true);
                ch.setTypeface(Typeface.MONOSPACE);
                ch.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
                ch.setBackground(Theme.hoverBorderedBg(th.SURFACE, th.SURFACE_HOVER, th.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 8)));
                ch.setClickable(true);
                Spring.attachPressSpring(ch, 0.94f);
                ch.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    if (!running[0]) executeCmd.onSubmit(cmd);
                    else cmdEt.setText(cmd);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Theme.dp(ctx, 6);
                chipsRow.addView(ch, lp);
            }
        };
        renderChips.run();

        IO_EXEC.execute(() -> {
            try {
                List<String> hist = host.api().getTerminalHistory();
                if (!hist.isEmpty()) {
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        for (int i = hist.size() - 1; i >= 0; i--) {
                            String h = hist.get(i);
                            if (!presets.contains(h)) presets.add(0, h);
                        }
                        if (presets.size() > 10) presets.subList(10, presets.size()).clear();
                        renderChips.run();
                    });
                }
            } catch (Exception ignored) {}
        });
    }

    // --------------------------------------------------- DEV SERVER PREVIEW PROXY ----

    void showDevPreviewSheet(final int initialPort) {
        if (initialPort >= 1024 && initialPort <= 65535) {
            openPortWebPreview(initialPort, "localhost:" + initialPort);
            return;
        }
        final Theme th = host.theme();
        final Runnable[] reloadRef = new Runnable[1];
        FrameLayout refreshBtn = UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 16, 42, "Refresh ports", v -> {
            host.haptics().tick(v);
            if (reloadRef[0] != null) reloadRef[0].run();
        });
        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet("Localhost Preview", refreshBtn, !morph);
        final int myGen = ctrl.getModalGen();

        // Manual port jump bar
        LinearLayout portBar = new LinearLayout(ctx);
        portBar.setOrientation(LinearLayout.HORIZONTAL);
        portBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.bottomMargin = Theme.dp(ctx, 10);
        final EditText portEt = ctrl.settingsInput("", "Enter port (e.g. 3000, 5173, 8080)");
        portEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        portEt.setImeOptions(EditorInfo.IME_ACTION_GO);
        portBar.addView(portEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView openBtn = UiWidgets.boldText(ctx, "Open", 12.5f, th.ON_BLUE);
        openBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 10), Theme.dp(ctx, 14), Theme.dp(ctx, 10));
        openBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        openBtn.setClickable(true);
        Spring.attachPressSpring(openBtn, 0.94f);
        Runnable openManual = () -> {
            host.hideKeyboard(portEt);
            try {
                int p = Integer.parseInt(portEt.getText().toString().trim());
                if (p < 1024 || p > 65535) throw new IllegalArgumentException();
                ctrl.pushSheetBack(() -> showDevPreviewSheet(0));
                openPortWebPreview(p, "localhost:" + p);
            } catch (Exception e) {
                Toast.makeText(ctx, "Enter a port between 1024 and 65535", Toast.LENGTH_SHORT).show();
            }
        };
        openBtn.setOnClickListener(v -> { host.haptics().tick(v); openManual.run(); });
        portEt.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE) { openManual.run(); return true; }
            return false;
        });
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        obLp.leftMargin = Theme.dp(ctx, 8);
        portBar.addView(openBtn, obLp);
        sheet.addView(portBar, pbLp);

        ScrollView sv = ctrl.makeSheetScroll(390);
        sheet.addView(sv);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        reloadRef[0] = () -> {
            list.removeAllViews();
            list.addView(ctrl.loadingState("Scanning PC localhost ports\u2026"));
            IO_EXEC.execute(() -> {
                try {
                    final List<Models.PreviewPortItem> ports = host.api().listPreviewPorts();
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        list.removeAllViews();
                        if (ports.isEmpty()) {
                            list.addView(ctrl.emptyState("globe", "No dev servers detected",
                                "Start a server on your PC (e.g. Vite or Next.js) or enter a port above."));
                            return;
                        }
                        list.addView(ctrl.sectionHeader("Detected PC servers"));
                        LinearLayout card = ctrl.makeCardBox();
                        for (int i = 0; i < ports.size(); i++) {
                            final Models.PreviewPortItem p = ports.get(i);
                            if (i > 0) card.addView(UiWidgets.hairline(ctx, th, 8));
                            card.addView(ctrl.overviewRow("globe", "localhost:" + p.port, p.label,
                                p.common ? th.BLUE_TEXT : th.FAINT, v -> {
                                    host.haptics().tick(v);
                                    ctrl.pushSheetBack(() -> showDevPreviewSheet(0));
                                    openPortWebPreview(p.port, p.label + " (:" + p.port + ")");
                                }));
                        }
                        list.addView(card);
                    });
                } catch (Exception e) {
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        list.removeAllViews();
                        list.addView(ctrl.errorState("Port scan failed: " + e.getMessage(), reloadRef[0]));
                    });
                }
            });
        };
        reloadRef[0].run();
    }

    private void openPortWebPreview(final int port, final String title) {
        final Theme th = host.theme();
        final String url = host.api().buildAuthorizedPreviewUrl(port);
        if (url.isEmpty()) {
            Toast.makeText(ctx, "Bridge URL not configured", Toast.LENGTH_SHORT).show();
            return;
        }
        final WebView[] wvRef = new WebView[1];
        LinearLayout trail = new LinearLayout(ctx);
        trail.setOrientation(LinearLayout.HORIZONTAL);
        trail.setGravity(Gravity.CENTER_VERTICAL);
        trail.addView(UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 15, 38, "Reload preview", v -> {
            host.haptics().tick(v);
            if (wvRef[0] != null) wvRef[0].reload();
        }));
        trail.addView(UiWidgets.framelessIconBtn(ctx, th, "link", th.BLUE_TEXT, 15, 38, "Open in browser", v -> {
            host.haptics().tick(v);
            host.onOpenUrl(url);
        }));

        LinearLayout sheet = ctrl.openBottomSheet(title, trail, !ctrl.isModalAlive());
        final TextView urlSub = UiWidgets.text(ctx, "Proxying 127.0.0.1:" + port, 11f, th.FAINT, false);
        urlSub.setPadding(0, 0, 0, Theme.dp(ctx, 8));
        sheet.addView(urlSub);

        FrameLayout hostFrame = new FrameLayout(ctx);
        hostFrame.setBackground(Theme.rect(th.BG, th.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 12)));
        hostFrame.setClipToOutline(true);

        final WebView wv = new WebView(ctx);
        wvRef[0] = wv;
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        try {
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
        } catch (Throwable ignored) {}
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                String pt = view.getTitle();
                if (pt != null && !pt.trim().isEmpty()) {
                    urlSub.setText(pt.trim() + " \u00b7 :" + port);
                }
            }
        });
        wv.setWebChromeClient(new WebChromeClient());
        wv.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        hostFrame.addView(wv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sheet.addView(hostFrame, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ctrl.capSheetBodyPx(460)));

        hostFrame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                WebView old = wvRef[0];
                wvRef[0] = null;
                if (old != null) {
                    try {
                        old.loadUrl("about:blank");
                        old.destroy();
                    } catch (Throwable ignored) {}
                }
            }
        });
        wv.loadUrl(url);
    }

    // --------------------------------------------------- CUSTOM PROMPT MACROS ----

    void showPromptMacrosSheet(final String workspaceLabel, final SheetsController.TextSubmitCallback onInsert) {
        final Theme th = host.theme();
        final Runnable[] reloadRef = new Runnable[1];
        TextView addBtn = UiWidgets.boldText(ctx, "+ New", 12f, th.BLUE_TEXT);
        addBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 10), Theme.dp(ctx, 5));
        addBtn.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        addBtn.setClickable(true);
        Spring.attachPressSpring(addBtn, 0.94f);

        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet("Prompt Macros", addBtn, !morph);
        final int myGen = ctrl.getModalGen();

        TextView hint = UiWidgets.text(ctx, "Tap to insert into composer. Supports {{workspace}} and {{clipboard}}.", 11.5f, th.FAINT, false);
        hint.setPadding(0, 0, 0, Theme.dp(ctx, 10));
        sheet.addView(hint);

        ScrollView sv = ctrl.makeSheetScroll(420);
        sheet.addView(sv);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        addBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            ctrl.pushSheetBack(() -> showPromptMacrosSheet(workspaceLabel, onInsert));
            showMacroEditorSheet(null, workspaceLabel, onInsert);
        });

        reloadRef[0] = () -> {
            list.removeAllViews();
            list.addView(ctrl.loadingState("Loading saved macros\u2026"));
            IO_EXEC.execute(() -> {
                try {
                    final List<Models.PromptMacroItem> macros = host.api().listPromptMacros();
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        host.onMacrosUpdated(macros);
                        list.removeAllViews();
                        if (macros.isEmpty()) {
                            list.addView(ctrl.emptyState("code", "No saved macros", "Tap + New to create a reusable / prompt template."));
                            return;
                        }
                        LinearLayout card = ctrl.makeCardBox();
                        for (int i = 0; i < macros.size(); i++) {
                            final Models.PromptMacroItem m = macros.get(i);
                            if (i > 0) card.addView(UiWidgets.hairline(ctx, th, 8));
                            LinearLayout row = new LinearLayout(ctx);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 4), Theme.dp(ctx, 10));
                            row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
                            row.setClickable(true);
                            Spring.attachPressSpring(row, 0.985f);
                            row.setOnClickListener(v -> {
                                host.haptics().confirm(v);
                                String expanded = ShareIntentHelper.expandMacroBody(ctx, m.body, workspaceLabel);
                                ctrl.closeModal();
                                if (onInsert != null) onInsert.onSubmit(expanded);
                            });

                            LinearLayout col = new LinearLayout(ctx);
                            col.setOrientation(LinearLayout.VERTICAL);
                            LinearLayout topLine = new LinearLayout(ctx);
                            topLine.setOrientation(LinearLayout.HORIZONTAL);
                            topLine.setGravity(Gravity.CENTER_VERTICAL);
                            TextView trigTv = UiWidgets.boldText(ctx, "/" + m.trigger, 12.5f, th.BLUE_TEXT);
                            trigTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                            topLine.addView(trigTv);
                            if (m.title != null && !m.title.isEmpty() && !m.title.equalsIgnoreCase(m.trigger)) {
                                TextView tTv = UiWidgets.text(ctx, " \u00b7 " + m.title, 12.5f, th.INK, true);
                                tTv.setSingleLine(true);
                                tTv.setEllipsize(TextUtils.TruncateAt.END);
                                topLine.addView(tTv);
                            }
                            col.addView(topLine);
                            TextView bodyTv = UiWidgets.text(ctx, m.body.replace("\n", " "), 11.5f, th.FAINT, false);
                            bodyTv.setMaxLines(2);
                            bodyTv.setEllipsize(TextUtils.TruncateAt.END);
                            bodyTv.setPadding(0, Theme.dp(ctx, 2), 0, 0);
                            col.addView(bodyTv);
                            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                            row.addView(UiWidgets.framelessIconBtn(ctx, th, "edit", th.MUTED, 14, 34, "Edit macro", ev -> {
                                host.haptics().tick(ev);
                                ctrl.pushSheetBack(() -> showPromptMacrosSheet(workspaceLabel, onInsert));
                                showMacroEditorSheet(m, workspaceLabel, onInsert);
                            }));
                            row.addView(UiWidgets.framelessIconBtn(ctx, th, "trash", th.FAINT, 14, 34, "Delete macro", dv -> {
                                host.haptics().dismiss(dv);
                                IO_EXEC.execute(() -> {
                                    try {
                                        List<Models.PromptMacroItem> next = host.api().deletePromptMacro(m.id);
                                        MAIN.post(() -> {
                                            host.onMacrosUpdated(next);
                                            if (ctrl.isModalAlive(myGen)) reloadRef[0].run();
                                        });
                                    } catch (Exception e) {
                                        MAIN.post(() -> Toast.makeText(ctx, "Delete failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                                    }
                                });
                            }));
                            card.addView(row);
                        }
                        list.addView(card);
                    });
                } catch (Exception e) {
                    MAIN.post(() -> {
                        if (!ctrl.isModalAlive(myGen)) return;
                        list.removeAllViews();
                        list.addView(ctrl.errorState("Failed to load macros: " + e.getMessage(), reloadRef[0]));
                    });
                }
            });
        };
        reloadRef[0].run();
    }

    private void showMacroEditorSheet(final Models.PromptMacroItem existing, final String workspaceLabel,
                                      final SheetsController.TextSubmitCallback onInsert) {
        final Theme th = host.theme();
        LinearLayout sheet = ctrl.openBottomSheet(existing != null ? "Edit Macro" : "New Macro", null, false);
        ScrollView sv = ctrl.makeSheetScroll(420);
        sheet.addView(sv);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        body.addView(ctrl.fieldTitle("Slash Trigger"));
        final EditText trigEt = ctrl.settingsInput(existing != null ? existing.trigger : "", "e.g. ship-check");
        body.addView(trigEt);

        body.addView(ctrl.fieldTitle("Title"));
        final EditText titleEt = ctrl.settingsInput(existing != null ? existing.title : "", "Short display title");
        body.addView(titleEt);

        body.addView(ctrl.fieldTitle("Prompt Template"));
        final EditText bodyEt = ctrl.settingsInput(existing != null ? existing.body : "",
            "Prompt text ({{workspace}}, {{clipboard}} supported)\u2026");
        bodyEt.setSingleLine(false);
        bodyEt.setMinLines(4);
        bodyEt.setMaxLines(8);
        bodyEt.setGravity(Gravity.TOP | Gravity.START);
        body.addView(bodyEt);

        final TextView saveBtn = UiWidgets.boldText(ctx, "Save Macro", 13f, th.ON_BLUE);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(0, Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11));
        saveBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        saveBtn.setClickable(true);
        Spring.attachPressSpring(saveBtn, 0.96f);
        saveBtn.setOnClickListener(v -> {
            String tr = trigEt.getText().toString().trim();
            String ti = titleEt.getText().toString().trim();
            String bo = bodyEt.getText().toString().trim();
            if (tr.isEmpty() || bo.isEmpty()) {
                Toast.makeText(ctx, "Trigger and template text are required", Toast.LENGTH_SHORT).show();
                return;
            }
            host.haptics().confirm(v);
            host.hideKeyboard(bodyEt);
            saveBtn.setEnabled(false);
            saveBtn.setText("Saving\u2026");
            IO_EXEC.execute(() -> {
                try {
                    List<Models.PromptMacroItem> updated = host.api().savePromptMacro(
                        existing != null ? existing.id : "", tr, ti.isEmpty() ? tr : ti, bo);
                    MAIN.post(() -> {
                        host.onMacrosUpdated(updated);
                        showPromptMacrosSheet(workspaceLabel, onInsert);
                    });
                } catch (Exception e) {
                    MAIN.post(() -> {
                        saveBtn.setEnabled(true);
                        saveBtn.setText("Save Macro");
                        Toast.makeText(ctx, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                }
            });
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Theme.dp(ctx, 14);
        body.addView(saveBtn, sLp);
    }
}
