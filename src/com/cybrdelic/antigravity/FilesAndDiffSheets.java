package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Files browser, file/code preview, review changes, and Git action sheets. */
final class FilesAndDiffSheets {
    private final SheetsController ctrl;
    private final Context ctx;
    private final SheetsController.Host host;

    FilesAndDiffSheets(SheetsController ctrl) {
        this.ctrl = ctrl;
        this.ctx = ctrl.ctx;
        this.host = ctrl.host;
    }

    void showFilesBrowserSheet(final String rawConvId) {
        final String convId = (rawConvId != null && !rawConvId.isEmpty()) ? rawConvId : "_workspace";
        final Theme th = host.theme();
        final String[] curScope = {"all"};
        final String[] curDir = {""};
        final String[] activeWsRoot = {host.getSelectedWorkspace() != null ? host.getSelectedWorkspace() : ""};
        final Runnable[] reloadRef = new Runnable[1];

        LinearLayout hdrTrail = new LinearLayout(ctx);
        hdrTrail.setOrientation(LinearLayout.HORIZONTAL);
        hdrTrail.setGravity(Gravity.CENTER_VERTICAL);
        TextView uploadBtn = UiWidgets.text(ctx, "+ Upload", 12f, th.BLUE_TEXT, true);
        uploadBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 10), Theme.dp(ctx, 5));
        uploadBtn.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        Spring.attachPressSpring(uploadBtn, 0.94f);
        final int[] browserGen = {0};
        uploadBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            host.onUploadFilesRequested(convId, activeWsRoot[0], () -> {
                if (ctrl.isModalAlive(browserGen[0]) && reloadRef[0] != null) reloadRef[0].run();
            });
        });
        hdrTrail.addView(uploadBtn);

        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet("Files & Uploads", hdrTrail, !morph);
        browserGen[0] = ctrl.getModalGen();

        // Clean borderless segmented scope filter: All | Uploads | Workspace
        LinearLayout seg = new LinearLayout(ctx);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        seg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = Theme.dp(ctx, 8);
        final String[] scopeIds = {"all", "uploads", "workspace"};
        final String[] scopeLabels = {"All", "Uploads", "Workspace"};
        final TextView[] scopeTabs = new TextView[3];
        for (int sIdx = 0; sIdx < 3; sIdx++) {
            final int i = sIdx;
            TextView tv = UiWidgets.text(ctx, scopeLabels[i], 12f, i == 0 ? th.INK : th.FAINT, i == 0);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
            if (i == 0) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                curScope[0] = scopeIds[i];
                if ("uploads".equals(curScope[0])) curDir[0] = "";
                for (int j = 0; j < 3; j++) {
                    boolean active = (j == i);
                    scopeTabs[j].setBackground(active ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)) : null);
                    scopeTabs[j].setTextColor(active ? th.INK : th.FAINT);
                    scopeTabs[j].setTypeface(active ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                }
                if (reloadRef[0] != null) reloadRef[0].run();
            });
            scopeTabs[i] = tv;
            seg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        sheet.addView(seg, segLp);

        LinearLayout filterBar = new LinearLayout(ctx);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        filterBar.setGravity(Gravity.CENTER_VERTICAL);
        filterBar.setPadding(Theme.dp(ctx, 10), 0, Theme.dp(ctx, 4), 0);
        filterBar.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        ImageView filterIc = new ImageView(ctx);
        filterIc.setImageDrawable(new AgIcons("search", th.FAINT).size(Theme.dp(ctx, 15)));
        filterBar.addView(filterIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15)));
        final EditText filterEt = ctrl.settingsInput("", "Filter files by name or path\u2026");
        filterEt.setBackground(null);
        filterEt.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        filterBar.addView(filterEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final FrameLayout clearFilterBtn = UiWidgets.framelessIconBtn(ctx, th, "close", th.MUTED, 14, 36, "Clear filter", v -> {
            host.haptics().tick(v);
            filterEt.setText("");
        });
        clearFilterBtn.setVisibility(View.GONE);
        filterBar.addView(clearFilterBtn);
        sheet.addView(filterBar);

        final HorizontalScrollView crumbScroll = new HorizontalScrollView(ctx);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbScroll.setHorizontalFadingEdgeEnabled(true);
        crumbScroll.setFadingEdgeLength(Theme.dp(ctx, 18));
        crumbScroll.setVisibility(View.GONE);
        final LinearLayout crumbRow = new LinearLayout(ctx);
        crumbRow.setOrientation(LinearLayout.HORIZONTAL);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        crumbRow.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 2));
        crumbScroll.addView(crumbRow);
        sheet.addView(crumbScroll);

        final TextView wsTv = UiWidgets.text(ctx, "Loading workspaces\u2026", 11.5f, th.FAINT, false);
        wsTv.setPadding(0, Theme.dp(ctx, 5), 0, Theme.dp(ctx, 6));
        sheet.addView(wsTv);

        ScrollView sv = ctrl.makeSheetScroll(410);
        sheet.addView(sv);

        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        list.addView(ctrl.loadingState("Loading files\u2026"));

        final int[] reqSeq = {0};
        reloadRef[0] = () -> {
            final int mySeq = ++reqSeq[0];
            final String q = filterEt.getText().toString().trim();
            final String reqDir = q.isEmpty() ? curDir[0] : "";
            final String reqScope = curScope[0];
            host.loadFilesListing(convId, q, activeWsRoot[0], reqDir, reqScope, (listing, error) -> {
                if (!ctrl.isModalAlive(browserGen[0]) || mySeq != reqSeq[0]) return;
                float dens = ctx.getResources().getDisplayMetrics().density;
                FlipAnimator.Snapshot snap = FlipAnimator.capture(list);
                list.removeAllViews();
                crumbRow.removeAllViews();

                if (error != null || listing == null) {
                    crumbScroll.setVisibility(View.GONE);
                    wsTv.setText("Error loading files");
                    list.addView(ctrl.errorState(error != null ? error : "Unknown error", () -> {
                        if (reloadRef[0] != null) reloadRef[0].run();
                    }));
                    FlipAnimator.play(list, snap, FlipAnimator.listConfig(8f, dens));
                    return;
                }

                if (activeWsRoot[0].isEmpty() && !listing.workspaces.isEmpty()) {
                    activeWsRoot[0] = listing.workspaces.get(0);
                }
                if (q.isEmpty() && !curDir[0].isEmpty()) {
                    crumbScroll.setVisibility(View.VISIBLE);
                    TextView rootCrumb = UiWidgets.text(ctx, "Root", 12f, th.BLUE_TEXT, true);
                    rootCrumb.setMinimumHeight(Theme.dp(ctx, 36));
                    rootCrumb.setGravity(Gravity.CENTER_VERTICAL);
                    rootCrumb.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 6), Theme.dp(ctx, 8), Theme.dp(ctx, 6));
                    rootCrumb.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                    rootCrumb.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        curDir[0] = "";
                        reloadRef[0].run();
                    });
                    crumbRow.addView(rootCrumb);
                    String[] parts = curDir[0].split("/");
                    StringBuilder acc = new StringBuilder();
                    for (int pIdx = 0; pIdx < parts.length; pIdx++) {
                        if (parts[pIdx].isEmpty()) continue;
                        if (acc.length() > 0) acc.append('/');
                        acc.append(parts[pIdx]);
                        final String targetRel = acc.toString();
                        crumbRow.addView(UiWidgets.text(ctx, "/", 11.5f, th.FAINT, false));
                        boolean isLast = (pIdx == parts.length - 1);
                        TextView segTv = UiWidgets.text(ctx, parts[pIdx], 12f, isLast ? th.INK : th.BLUE_TEXT, isLast);
                        segTv.setMinimumHeight(Theme.dp(ctx, 36));
                        segTv.setGravity(Gravity.CENTER_VERTICAL);
                        segTv.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 6), Theme.dp(ctx, 8), Theme.dp(ctx, 6));
                        if (!isLast) {
                            segTv.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                            segTv.setOnClickListener(v -> {
                                host.haptics().tick(v);
                                curDir[0] = targetRel;
                                reloadRef[0].run();
                            });
                        }
                        crumbRow.addView(segTv);
                    }
                    crumbScroll.post(() -> crumbScroll.fullScroll(View.FOCUS_RIGHT));
                } else {
                    crumbScroll.setVisibility(View.GONE);
                }

                List<String> wsNames = new ArrayList<>();
                for (String w : listing.workspaces) {
                    int sep = Math.max(w.lastIndexOf('/'), w.lastIndexOf('\\'));
                    wsNames.add(sep >= 0 && sep + 1 < w.length() ? w.substring(sep + 1) : w);
                }
                String wsDesc = wsNames.isEmpty() ? "" : (" \u00b7 " + TextUtils.join(", ", wsNames));
                wsTv.setText(listing.files.size() + " files"
                    + (listing.directories.isEmpty() ? "" : (" \u00b7 " + listing.directories.size() + " folders"))
                    + wsDesc);

                if (listing.directories.isEmpty() && listing.files.isEmpty()) {
                    list.addView(ctrl.emptyState("folder",
                        "uploads".equals(reqScope) ? "No uploads yet" : "No matching files",
                        "uploads".equals(reqScope) ? "Tap + Upload above to share photos or files with the bridge." : "Try a different filter or folder."));
                    FlipAnimator.play(list, snap, FlipAnimator.listConfig(8f, dens));
                    return;
                }

                for (final Models.FileEntry dirEntry : listing.directories) {
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8));
                    row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    row.setClickable(true);
                    Spring.attachPressSpring(row, 0.985f);
                    FlipAnimator.tag(row, "dir:" + dirEntry.relPath);

                    ImageView fIc = new ImageView(ctx);
                    fIc.setImageDrawable(new AgIcons("folder", th.BLUE_TEXT).size(Theme.dp(ctx, 18)));
                    row.addView(fIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 24), Theme.dp(ctx, 24)));

                    LinearLayout col = new LinearLayout(ctx);
                    col.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    cLp.leftMargin = Theme.dp(ctx, 10);
                    col.setLayoutParams(cLp);
                    TextView dTv = UiWidgets.text(ctx, dirEntry.name + "/", 13.5f, th.INK, true);
                    dTv.setSingleLine(true);
                    col.addView(dTv);
                    TextView rTv = UiWidgets.text(ctx, dirEntry.root + " folder", 11f, th.FAINT, false);
                    col.addView(rTv);
                    row.addView(col);

                    row.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        curDir[0] = dirEntry.relPath;
                        reloadRef[0].run();
                    });
                    list.addView(row);
                }

                for (final Models.FileEntry fe : listing.files) {
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8));
                    row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    row.setClickable(true);
                    Spring.attachPressSpring(row, 0.985f);
                    FlipAnimator.tag(row, "file:" + fe.path);

                    if (!fe.thumbUrlPath.isEmpty()) {
                        final ImageView thumbIv = new ImageView(ctx);
                        thumbIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        thumbIv.setClipToOutline(true);
                        thumbIv.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                        thumbIv.setImageDrawable(new AgIcons("image".equals(fe.kind) ? "image" : "file", th.FAINT).size(Theme.dp(ctx, 16)));
                        row.addView(thumbIv, new LinearLayout.LayoutParams(Theme.dp(ctx, 34), Theme.dp(ctx, 34)));
                        final String tUrl = fe.thumbUrlPath;
                        Bitmap memHit = host.api().getCachedBitmapMemoryOnly(tUrl, 128);
                        if (memHit != null) {
                            thumbIv.setImageBitmap(memHit);
                        } else {
                            SheetsController.SHEET_THUMB_EXEC.execute(() -> {
                                if (!ctrl.isModalAlive(browserGen[0])) return;
                                try {
                                    Bitmap bmp = host.api().fetchBitmap(tUrl, 128);
                                    if (bmp != null) {
                                        SheetsController.MAIN_HANDLER.post(() -> {
                                            if (ctrl.isModalAlive(browserGen[0]) && thumbIv.isAttachedToWindow()) {
                                                thumbIv.setImageBitmap(bmp);
                                            }
                                        });
                                    }
                                } catch (Exception ignored) {}
                            });
                        }
                    } else {
                        row.addView(UiWidgets.fileExtensionBadge(ctx, fe.name, th));
                    }

                    LinearLayout col = new LinearLayout(ctx);
                    col.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    cLp.leftMargin = Theme.dp(ctx, 10);
                    col.setLayoutParams(cLp);
                    TextView nTv = UiWidgets.text(ctx, fe.name, 13.5f, th.INK, true);
                    nTv.setSingleLine(true);
                    nTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    col.addView(nTv);
                    String prefixTag = fe.isUpload ? "Upload" : (fe.isArtifact ? "Artifact" : fe.root);
                    String detail = fe.isUpload ? (prefixTag + " \u00b7 " + Models.formatBytesCompact(fe.sizeBytes))
                        : (prefixTag + " \u00b7 " + fe.relPath + " \u00b7 " + Models.formatBytesCompact(fe.sizeBytes));
                    TextView pTv = UiWidgets.text(ctx, detail, 11f, fe.isUpload ? th.BLUE_TEXT : th.FAINT, false);
                    pTv.setSingleLine(true);
                    pTv.setEllipsize(TextUtils.TruncateAt.START);
                    col.addView(pTv);
                    row.addView(col);

                    row.addView(UiWidgets.framelessIconBtn(ctx, th, "attach", th.MUTED, 15, 36, "Attach file", av -> {
                        host.haptics().confirm(av);
                        ctrl.closeModal();
                        host.onAttachFileEntry(convId, fe);
                    }));

                    row.addView(UiWidgets.framelessIconBtn(ctx, th, "more", th.FAINT, 15, 36, "File actions", mv -> {
                        host.haptics().tick(mv);
                        ctrl.pushSheetBack(() -> showFilesBrowserSheet(convId));
                        showFileItemActionsSheet(convId, fe, reloadRef[0]);
                    }));

                    row.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        ctrl.pushSheetBack(() -> showFilesBrowserSheet(convId));
                        showFilePreviewSheet(convId, fe.path, fe.relPath);
                    });
                    row.setOnLongClickListener(v -> {
                        host.haptics().tick(v);
                        ctrl.pushSheetBack(() -> showFilesBrowserSheet(convId));
                        showFileItemActionsSheet(convId, fe, reloadRef[0]);
                        return true;
                    });
                    list.addView(row);
                }
                FlipAnimator.play(list, snap, FlipAnimator.listConfig(8f, dens));
            });
        };

        final Runnable deb = () -> {
            if (ctrl.isModalAlive(browserGen[0]) && reloadRef[0] != null) reloadRef[0].run();
        };
        filterEt.addTextChangedListener(MainIoAndExport.afterTextChanged(s -> {
            clearFilterBtn.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
            SheetsController.MAIN_HANDLER.removeCallbacks(deb);
            SheetsController.MAIN_HANDLER.postDelayed(deb, 220);
        }));
        filterEt.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                SheetsController.MAIN_HANDLER.removeCallbacks(deb);
            }
        });
        reloadRef[0].run();
    }

    private void showFileItemActionsSheet(final String convId, final Models.FileEntry fe, final Runnable onReload) {
        final Theme th = host.theme();
        LinearLayout outer = ctrl.openBottomSheet(fe.name, null, !ctrl.isModalAlive());
        final int actGen = ctrl.getModalGen();
        ScrollView sv = ctrl.makeSheetScroll(380);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        TextView pathTv = UiWidgets.text(ctx, fe.path, 11f, th.FAINT, false);
        pathTv.setPadding(0, 0, 0, Theme.dp(ctx, 10));
        sheet.addView(pathTv);

        sheet.addView(actionItemRow("Preview File", "Open reader / media viewer", th.INK, v -> {
            showFilePreviewSheet(convId, fe.path, fe.relPath);
        }));
        sheet.addView(actionItemRow("Attach to Composer", "Include as file attachment in your next prompt", th.BLUE_TEXT, v -> {
            ctrl.closeModal();
            host.onAttachFileEntry(convId, fe);
        }));
        sheet.addView(actionItemRow("Quote @path", "Insert inline file reference", th.INK, v -> {
            ctrl.closeModal();
            host.onQuoteIntoComposer("File: " + fe.name, fe.path);
        }));
        sheet.addView(actionItemRow("Copy Full Path", fe.path, th.INK, v -> {
            UiWidgets.copyText(ctx, fe.path);
            ctrl.closeModal();
        }));
        if (fe.canDelete) {
            sheet.addView(UiWidgets.hairline(ctx, th, 4));
            sheet.addView(actionItemRow("Delete Upload", "Remove from bridge uploads folder", th.RED, v -> {
                ctrl.showConfirmSheet("Delete Uploaded File?",
                    "Permanently delete \"" + fe.name + "\" from bridge uploads?",
                    "Delete", true, () -> {
                        host.onDeleteUploadedFile(convId, fe.path, () -> {
                            showFilesBrowserSheet(convId);
                        });
                    });
            }));
        }
    }

    private View actionItemRow(String title, String sub, int color, View.OnClickListener onClick) {
        Theme th = host.theme();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 11), Theme.dp(ctx, 6), Theme.dp(ctx, 11));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);
        row.addView(UiWidgets.text(ctx, title, 14f, color, true));
        if (sub != null && !sub.isEmpty()) {
            TextView sTv = UiWidgets.text(ctx, sub, 11.5f, th.FAINT, false);
            sTv.setSingleLine(true);
            sTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(sTv);
        }
        row.setOnClickListener(v -> {
            host.haptics().tick(v);
            onClick.onClick(v);
        });
        return row;
    }

    void showFilePreviewSheet(final String rawConvId, final String path, final String title) {
        final String convId = (rawConvId != null && !rawConvId.isEmpty()) ? rawConvId : "_workspace";
        final Theme th = host.theme();
        String displayTitle = (title != null && !title.isEmpty()) ? title : path;
        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet(displayTitle, null, !morph);
        final int gen = ctrl.getModalGen();
        final View loadingView = ctrl.loadingState("Loading file\u2026");
        sheet.addView(loadingView);

        host.loadFilePreview(convId, path, (fp, error) -> {
            if (!ctrl.isModalAlive(gen)) return;
            if (error != null || fp == null) {
                sheet.removeView(loadingView);
                sheet.addView(ctrl.errorState("Failed to open file: " + (error != null ? error : "unknown"),
                    () -> showFilePreviewSheet(convId, path, title)));
                return;
            }
            if (fp.isImage || fp.isVideo || fp.isAudio) {
                Models.MediaItem mi = new Models.MediaItem();
                mi.name = fp.name;
                mi.path = fp.path;
                mi.mimeType = fp.mimeType;
                mi.mediaKind = fp.isVideo ? "video" : (fp.isAudio ? "audio" : "image");
                mi.sizeBytes = fp.sizeBytes;
                mi.urlPath = fp.urlPath;
                mi.thumbUrlPath = fp.thumbUrlPath;
                ctrl.closeModal();
                host.onOpenImageGallery(convId, Collections.singletonList(mi), 0);
                return;
            }
            if (fp.isPdf) {
                ctrl.closeModal();
                host.onOpenPdf(convId, fp.name, fp.urlPath, fp.name);
                return;
            }

            if (fp.isBinary) {
                LinearLayout binSheet = ctrl.openBottomSheet(fp.name.isEmpty() ? displayTitle : fp.name, null, false);
                TextView meta = UiWidgets.text(ctx,
                    fp.path + " \u00b7 " + Models.formatBytesCompact(fp.sizeBytes),
                    11f, th.FAINT, false);
                meta.setSingleLine(true);
                meta.setEllipsize(TextUtils.TruncateAt.START);
                meta.setPadding(0, 0, 0, Theme.dp(ctx, 8));
                binSheet.addView(meta);
                TextView bin = UiWidgets.text(ctx, "Binary file (" + fp.mimeType + ") cannot be displayed as text.",
                    13f, th.MUTED, false);
                binSheet.addView(bin);
                TextView attBtn = UiWidgets.boldText(ctx, "Attach to Composer", 13f, th.BLUE_TEXT);
                attBtn.setGravity(Gravity.CENTER);
                attBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 10), Theme.dp(ctx, 14), Theme.dp(ctx, 10));
                attBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
                LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                abLp.topMargin = Theme.dp(ctx, 12);
                attBtn.setOnClickListener(av -> {
                    host.haptics().confirm(av);
                    Models.FileEntry entry = new Models.FileEntry();
                    entry.name = fp.name;
                    entry.relPath = displayTitle;
                    entry.path = fp.path;
                    entry.mimeType = fp.mimeType;
                    entry.sizeBytes = fp.sizeBytes;
                    entry.urlPath = fp.urlPath;
                    ctrl.closeModal();
                    host.onAttachFileEntry(convId, entry);
                });
                binSheet.addView(attBtn, abLp);
                return;
            }

            final String lowerName = fp.name.toLowerCase(Locale.US);
            final boolean isMd = lowerName.endsWith(".md");
            final boolean isTxt = lowerName.endsWith(".txt");
            final boolean isHtml = lowerName.endsWith(".html") || lowerName.endsWith(".htm");
            final String[] curContent = {fp.content != null ? fp.content : ""};
            final long[] curMtime = {fp.mtimeMs};
            final int totalLineCount = Math.max(1, curContent[0].replace("\r\n", "\n").split("\n", -1).length);
            final boolean[] wrapOn = {isTxt};
            final boolean[] htmlPreviewOn = {false};
            final boolean[] mdSourceOn = {false};
            final boolean[] editModeOn = {false};
            final EditText[] editorEtRef = new EditText[1];
            final TextView[] codeTvRef = new TextView[1];
            final WebView[] activeWebView = new WebView[1];
            final ScrollView sv = ctrl.makeSheetScroll(420);
            final FrameLayout webHost = new FrameLayout(ctx);
            webHost.setVisibility(View.GONE);
            webHost.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ctrl.capSheetBodyPx(400)));
            final LinearLayout body = new LinearLayout(ctx);
            final Runnable[] renderCodeRef = new Runnable[1];

            final LinearLayout jumpBar = new LinearLayout(ctx);
            jumpBar.setOrientation(LinearLayout.HORIZONTAL);
            jumpBar.setGravity(Gravity.CENTER_VERTICAL);
            jumpBar.setVisibility(View.GONE);
            LinearLayout.LayoutParams jbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            jbLp.bottomMargin = Theme.dp(ctx, 8);
            final EditText jumpEt = ctrl.settingsInput("", "Line 1\u2013" + totalLineCount);
            jumpEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            jumpEt.setImeOptions(EditorInfo.IME_ACTION_GO);
            jumpBar.addView(jumpEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final Runnable executeJump = () -> {
                host.hideKeyboard(jumpEt);
                try {
                    int lineNum = Math.max(1, Math.min(totalLineCount, Integer.parseInt(jumpEt.getText().toString().trim())));
                    TextView tv = codeTvRef[0];
                    if (tv != null && tv.getLayout() != null) {
                        CharSequence txt = tv.getText();
                        int off = 0;
                        int curLine = 1;
                        while (curLine < lineNum && off < txt.length()) {
                            if (txt.charAt(off) == '\n') curLine++;
                            off++;
                        }
                        int visualLine = tv.getLayout().getLineForOffset(Math.min(off, txt.length()));
                        int y = tv.getLayout().getLineTop(Math.max(0, visualLine));
                        sv.smoothScrollTo(0, y);
                    }
                    jumpBar.setVisibility(View.GONE);
                } catch (Exception ignored) {
                    Toast.makeText(ctx, "Enter a line between 1 and " + totalLineCount, Toast.LENGTH_SHORT).show();
                }
            };
            jumpEt.setOnEditorActionListener((v, actionId, ev) -> {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    executeJump.run();
                    return true;
                }
                return false;
            });
            TextView goBtn = UiWidgets.boldText(ctx, "Go", 12.5f, th.ON_BLUE);
            goBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 9), Theme.dp(ctx, 14), Theme.dp(ctx, 9));
            goBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gLp.leftMargin = Theme.dp(ctx, 8);
            jumpBar.addView(goBtn, gLp);
            goBtn.setOnClickListener(gv -> {
                host.haptics().tick(gv);
                executeJump.run();
            });
            jumpBar.addView(UiWidgets.framelessIconBtn(ctx, th, "close", th.MUTED, 14, 36, "Close line jump", v -> {
                host.haptics().tick(v);
                jumpBar.setVisibility(View.GONE);
                host.hideKeyboard(jumpEt);
            }));

            // Keep header clean (only Title + Back/Close); place preview actions in a scrollable toolbar below path!
            LinearLayout newSheet = ctrl.openBottomSheet(fp.name.isEmpty() ? displayTitle : fp.name, null, false);
            TextView meta = UiWidgets.text(ctx,
                fp.path + " \u00b7 " + Models.formatBytesCompact(fp.sizeBytes) + (fp.truncated ? " (truncated)" : ""),
                11f, th.FAINT, false);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.START);
            meta.setPadding(0, 0, 0, Theme.dp(ctx, 8));
            newSheet.addView(meta);

            HorizontalScrollView toolbarHsv = new HorizontalScrollView(ctx);
            toolbarHsv.setHorizontalScrollBarEnabled(false);
            toolbarHsv.setHorizontalFadingEdgeEnabled(true);
            toolbarHsv.setFadingEdgeLength(Theme.dp(ctx, 18));
            LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tbLp.bottomMargin = Theme.dp(ctx, 8);
            LinearLayout toolbar = new LinearLayout(ctx);
            toolbar.setOrientation(LinearLayout.HORIZONTAL);
            toolbar.setGravity(Gravity.CENTER_VERTICAL);
            toolbarHsv.addView(toolbar);

            toolbar.addView(makePreviewToolChip("attach", "Attach", th.BLUE_TEXT, th.BLUE_SUBTLE, av -> {
                host.haptics().confirm(av);
                Models.FileEntry entry = new Models.FileEntry();
                entry.name = fp.name;
                entry.relPath = displayTitle;
                entry.path = fp.path;
                entry.mimeType = fp.mimeType;
                entry.sizeBytes = fp.sizeBytes;
                entry.urlPath = fp.urlPath;
                ctrl.closeModal();
                host.onAttachFileEntry(convId, entry);
            }));

            final LinearLayout wrapChip = makePreviewToolChip("doc", wrapOn[0] ? "Wrap: On" : "Wrap",
                wrapOn[0] ? th.BLUE_TEXT : th.MUTED, wrapOn[0] ? th.BLUE_SUBTLE : th.SURFACE, null);
            final LinearLayout lineChip = makePreviewToolChip("code", "Line", th.MUTED, th.SURFACE, v -> {
                host.haptics().tick(v);
                if (jumpBar.getVisibility() == View.VISIBLE) {
                    jumpBar.setVisibility(View.GONE);
                    host.hideKeyboard(jumpEt);
                } else {
                    jumpBar.setVisibility(View.VISIBLE);
                    jumpEt.requestFocus();
                }
            });
            wrapChip.setVisibility((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE);
            lineChip.setVisibility((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE);
            toolbar.addView(wrapChip);
            toolbar.addView(lineChip);

            final LinearLayout editChip = makePreviewToolChip("edit", "Edit", th.INK, th.SURFACE, null);
            final LinearLayout saveChip = makePreviewToolChip("check", "Save", th.ON_BLUE, th.BLUE, null);
            saveChip.setVisibility(View.GONE);
            if (!fp.truncated && fp.path != null && !fp.path.isEmpty()) {
                toolbar.addView(editChip);
                toolbar.addView(saveChip);
            }

            toolbar.addView(makePreviewToolChip("quote", "Quote", th.MUTED, th.SURFACE, v -> {
                host.haptics().tick(v);
                String sn = curContent[0].length() > 360 ? curContent[0].substring(0, 360) + "\u2026" : curContent[0];
                ctrl.closeModal();
                host.onQuoteIntoComposer("File: " + fp.name, sn);
            }));
            toolbar.addView(makePreviewToolChip("copy", "Copy", th.MUTED, th.SURFACE, v -> {
                host.haptics().tick(v);
                UiWidgets.copyText(ctx, curContent[0]);
            }));
            newSheet.addView(toolbarHsv, tbLp);
            newSheet.addView(jumpBar, jbLp);

            editChip.setOnClickListener(v -> {
                host.haptics().tick(v);
                editModeOn[0] = !editModeOn[0];
                if (editChip.getChildCount() > 1 && editChip.getChildAt(1) instanceof TextView) {
                    ((TextView) editChip.getChildAt(1)).setText(editModeOn[0] ? "Cancel" : "Edit");
                }
                saveChip.setVisibility(editModeOn[0] ? View.VISIBLE : View.GONE);
                wrapChip.setVisibility(editModeOn[0] ? View.GONE : ((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE));
                lineChip.setVisibility(editModeOn[0] ? View.GONE : ((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE));
                if (editModeOn[0]) {
                    jumpBar.setVisibility(View.GONE);
                } else {
                    if (editorEtRef[0] != null) host.hideKeyboard(editorEtRef[0]);
                }
                if (renderCodeRef[0] != null) renderCodeRef[0].run();
            });
            saveChip.setOnClickListener(v -> {
                if (editorEtRef[0] == null) return;
                final String nextText = editorEtRef[0].getText().toString();
                if (nextText.equals(curContent[0])) {
                    Toast.makeText(ctx, "No changes to save", Toast.LENGTH_SHORT).show();
                    return;
                }
                host.haptics().confirm(v);
                host.hideKeyboard(editorEtRef[0]);
                saveChip.setEnabled(false);
                if (saveChip.getChildCount() > 1 && saveChip.getChildAt(1) instanceof TextView) {
                    ((TextView) saveChip.getChildAt(1)).setText("Saving\u2026");
                }
                host.saveFileContent(convId, fp.path, nextText, curMtime[0], (newMtime, saveErr) -> {
                    saveChip.setEnabled(true);
                    if (saveChip.getChildCount() > 1 && saveChip.getChildAt(1) instanceof TextView) {
                        ((TextView) saveChip.getChildAt(1)).setText("Save");
                    }
                    if (saveErr != null && !saveErr.isEmpty()) {
                        Toast.makeText(ctx, "Save failed: " + saveErr, Toast.LENGTH_LONG).show();
                        return;
                    }
                    curContent[0] = nextText;
                    if (newMtime > 0L) curMtime[0] = newMtime;
                    editModeOn[0] = false;
                    if (editChip.getChildCount() > 1 && editChip.getChildAt(1) instanceof TextView) {
                        ((TextView) editChip.getChildAt(1)).setText("Edit");
                    }
                    saveChip.setVisibility(View.GONE);
                    wrapChip.setVisibility((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE);
                    lineChip.setVisibility((isMd && !mdSourceOn[0]) ? View.GONE : View.VISIBLE);
                    Toast.makeText(ctx, "Saved " + fp.name, Toast.LENGTH_SHORT).show();
                    if (renderCodeRef[0] != null) renderCodeRef[0].run();
                });
            });

            if (isHtml || isMd) {
                LinearLayout seg = new LinearLayout(ctx);
                seg.setOrientation(LinearLayout.HORIZONTAL);
                seg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
                seg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
                LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                segLp.bottomMargin = Theme.dp(ctx, 8);
                final TextView tabA = UiWidgets.text(ctx, isMd ? "Rendered" : "Source", 12f, th.INK, true);
                final TextView tabB = UiWidgets.text(ctx, isMd ? "Source" : "Preview", 12f, th.FAINT, false);
                tabA.setGravity(Gravity.CENTER);
                tabB.setGravity(Gravity.CENTER);
                tabA.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
                tabB.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
                tabA.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                seg.addView(tabA, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                seg.addView(tabB, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                newSheet.addView(seg, segLp);

                tabA.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    if (isMd) mdSourceOn[0] = false;
                    else htmlPreviewOn[0] = false;
                    tabA.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                    tabA.setTextColor(th.INK);
                    tabA.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    tabB.setBackground(null);
                    tabB.setTextColor(th.FAINT);
                    tabB.setTypeface(Typeface.DEFAULT);
                    wrapChip.setVisibility(isMd ? View.GONE : View.VISIBLE);
                    lineChip.setVisibility(isMd ? View.GONE : View.VISIBLE);
                    if (isMd) jumpBar.setVisibility(View.GONE);
                    if (renderCodeRef[0] != null) renderCodeRef[0].run();
                });
                tabB.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    if (isMd) mdSourceOn[0] = true;
                    else htmlPreviewOn[0] = true;
                    tabB.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                    tabB.setTextColor(th.INK);
                    tabB.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    tabA.setBackground(null);
                    tabA.setTextColor(th.FAINT);
                    tabA.setTypeface(Typeface.DEFAULT);
                    wrapChip.setVisibility(isHtml ? View.GONE : View.VISIBLE);
                    lineChip.setVisibility(isHtml ? View.GONE : View.VISIBLE);
                    if (isHtml) jumpBar.setVisibility(View.GONE);
                    if (renderCodeRef[0] != null) renderCodeRef[0].run();
                });
            }

            body.setOrientation(LinearLayout.VERTICAL);
            sv.addView(body);

            final Runnable destroyActiveWebView = () -> {
                WebView oldWv = activeWebView[0];
                activeWebView[0] = null;
                if (oldWv != null) {
                    try {
                        if (oldWv.getParent() instanceof ViewGroup) ((ViewGroup) oldWv.getParent()).removeView(oldWv);
                        oldWv.loadUrl("about:blank");
                        oldWv.destroy();
                    } catch (Throwable ignored) {}
                }
            };
            sv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { destroyActiveWebView.run(); }
            });

            renderCodeRef[0] = () -> {
                destroyActiveWebView.run();
                webHost.removeAllViews();
                body.removeAllViews();
                if (editModeOn[0]) {
                    webHost.setVisibility(View.GONE);
                    sv.setVisibility(View.VISIBLE);
                    EditText editor = new EditText(ctx);
                    editor.setText(curContent[0]);
                    editor.setTypeface(Typeface.MONOSPACE);
                    editor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    editor.setTextColor(th.INK);
                    editor.setGravity(Gravity.TOP | Gravity.START);
                    editor.setSingleLine(false);
                    editor.setMinLines(12);
                    editor.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 10), Theme.dp(ctx, 11), Theme.dp(ctx, 10));
                    editor.setBackground(Theme.rect(th.BG, th.BLUE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 10)));
                    editorEtRef[0] = editor;
                    body.addView(editor, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    editor.requestFocus();
                } else if (isHtml && htmlPreviewOn[0]) {
                    sv.setVisibility(View.GONE);
                    webHost.setVisibility(View.VISIBLE);
                    WebView wv = new WebView(ctx);
                    activeWebView[0] = wv;
                    WebSettings ws = wv.getSettings();
                    ws.setJavaScriptEnabled(false);
                    ws.setAllowFileAccess(false);
                    ws.setAllowContentAccess(false);
                    ws.setBuiltInZoomControls(true);
                    ws.setDisplayZoomControls(false);
                    wv.setOnTouchListener((v, ev) -> {
                        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        return false;
                    });
                    wv.loadDataWithBaseURL("about:blank", curContent[0], "text/html", "utf-8", null);
                    webHost.addView(wv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                } else {
                    webHost.setVisibility(View.GONE);
                    sv.setVisibility(View.VISIBLE);
                    if (isMd && !mdSourceOn[0]) {
                        float dens = ctx.getResources().getDisplayMetrics().density;
                        MarkdownRenderer.renderInto(ctx, body, convId, host.api(), curContent[0], th, dens, host.haptics(),
                            ctrl.makeRichCallbacks(convId));
                    } else {
                        codeTvRef[0] = addNumberedCodeView(body, curContent[0], fp.name, wrapOn[0], !isTxt);
                    }
                }
            };
            renderCodeRef[0].run();

            wrapChip.setOnClickListener(v -> {
                host.haptics().tick(v);
                wrapOn[0] = !wrapOn[0];
                wrapChip.setBackground(Theme.hoverBg(wrapOn[0] ? th.BLUE_SUBTLE : th.SURFACE, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                if (wrapChip.getChildCount() > 1 && wrapChip.getChildAt(1) instanceof TextView) {
                    TextView wt = (TextView) wrapChip.getChildAt(1);
                    wt.setText(wrapOn[0] ? "Wrap: On" : "Wrap");
                    wt.setTextColor(wrapOn[0] ? th.BLUE_TEXT : th.MUTED);
                }
                if (renderCodeRef[0] != null) renderCodeRef[0].run();
            });

            newSheet.addView(sv);
            newSheet.addView(webHost);
        });
    }

    private LinearLayout makePreviewToolChip(String icon, String label, int fg, int bg, View.OnClickListener onClick) {
        Theme th = host.theme();
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(Theme.dp(ctx, 36));
        chip.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 11), Theme.dp(ctx, 6));
        chip.setBackground(Theme.hoverBg(bg, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
        chip.setClickable(true);
        Spring.attachPressSpring(chip, 0.94f);
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(icon, fg).size(Theme.dp(ctx, 14)));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
        iLp.rightMargin = Theme.dp(ctx, 5);
        chip.addView(iv, iLp);
        chip.addView(UiWidgets.text(ctx, label, 12f, fg, true));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.rightMargin = Theme.dp(ctx, 6);
        chip.setLayoutParams(cLp);
        if (onClick != null) chip.setOnClickListener(onClick);
        return chip;
    }

    private TextView addNumberedCodeView(LinearLayout target, String code, String fileName, boolean wrapLines, boolean syntaxHighlight) {
        Theme th = host.theme();
        SpannableStringBuilder ssb = SyntaxHighlighter.highlightNumberedCode(code, fileName, th, syntaxHighlight);
        TextView tv = new TextView(ctx);
        tv.setText(ssb);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTextColor(th.INK);
        tv.setTextIsSelectable(true);

        if (wrapLines) {
            tv.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
            tv.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10));
            target.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            HorizontalScrollView hsv = new HorizontalScrollView(ctx);
            hsv.setHorizontalFadingEdgeEnabled(true);
            hsv.setFadingEdgeLength(Theme.dp(ctx, 18));
            hsv.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
            hsv.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10));
            hsv.addView(tv);
            target.addView(hsv);
        }
        return tv;
    }

    /**
     * Syntax-highlighted unified diff block with single-tap line commenting directly into composer.
     */
    private void addInteractiveDiffBlock(LinearLayout target, final String fileLabel, final String diff) {
        final Theme th = host.theme();
        final float dens = ctx.getResources().getDisplayMetrics().density;
        final String cleanDiff = diff != null ? diff.replace("\r\n", "\n") : "";
        final String[] rawLines = cleanDiff.split("\n", -1);

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Theme.rect(th.SURFACE_ALT, th.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 12)));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 5), Theme.dp(ctx, 8), Theme.dp(ctx, 5));
        TextView hintTv = UiWidgets.text(ctx, "Tap any line to comment", 11f, th.FAINT, false);
        hdr.addView(hintTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView copyTv = UiWidgets.text(ctx, "Copy", 11.5f, th.MUTED, true);
        copyTv.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
        copyTv.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
        copyTv.setClickable(true);
        copyTv.setOnClickListener(v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, cleanDiff);
            copyTv.setText("Copied");
            copyTv.setTextColor(th.GREEN);
            copyTv.postDelayed(() -> {
                if (copyTv.isAttachedToWindow()) {
                    copyTv.setText("Copy");
                    copyTv.setTextColor(th.MUTED);
                }
            }, 1300L);
        });
        hdr.addView(copyTv);
        box.addView(hdr);

        View div = new View(ctx);
        div.setBackgroundColor(th.BORDER_SUBTLE);
        box.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(ctx, 1f))));

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalFadingEdgeEnabled(true);
        hsv.setFadingEdgeLength(Theme.dp(ctx, 20));
        hsv.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 10));

        final TextView tv = new TextView(ctx);
        tv.setText(SyntaxHighlighter.formatDiff(cleanDiff, fileLabel, th));
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        tv.setLineSpacing(Math.round(3 * dens), 1.08f);
        tv.setTextColor(th.INK);
        tv.setTextIsSelectable(true);

        final int touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        final long longPressMs = ViewConfiguration.getLongPressTimeout();
        tv.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            long downTime;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    downX = ev.getX();
                    downY = ev.getY();
                    downTime = ev.getEventTime();
                } else if (act == MotionEvent.ACTION_UP) {
                    float dx = Math.abs(ev.getX() - downX);
                    float dy = Math.abs(ev.getY() - downY);
                    long dt = ev.getEventTime() - downTime;
                    if (dx < touchSlop && dy < touchSlop && dt < longPressMs && !tv.hasSelection()) {
                        Layout layout = tv.getLayout();
                        if (layout != null) {
                            int y = (int) ev.getY() - tv.getTotalPaddingTop() + tv.getScrollY();
                            if (y >= 0 && y < layout.getHeight()) {
                                int lineIdx = layout.getLineForVertical(y);
                                if (lineIdx >= 0 && lineIdx < rawLines.length) {
                                    String tappedLine = rawLines[lineIdx];
                                    if (!tappedLine.trim().isEmpty()) {
                                        int lineNo = SyntaxHighlighter.resolveDiffLineNumber(cleanDiff, lineIdx);
                                        String label = lineNo > 0
                                            ? (fileLabel + ":" + lineNo)
                                            : ("Comment on " + fileLabel);
                                        StringBuilder snippet = new StringBuilder();
                                        int from = Math.max(0, lineIdx - 1);
                                        int to = Math.min(rawLines.length - 1, lineIdx + 1);
                                        for (int k = from; k <= to; k++) {
                                            if (snippet.length() > 0) snippet.append('\n');
                                            snippet.append(rawLines[k]);
                                        }
                                        String sn = snippet.toString();
                                        if (sn.length() > 360) sn = sn.substring(0, 360) + "\u2026";
                                        host.haptics().confirm(v);
                                        ctrl.closeModal();
                                        host.onQuoteIntoComposer(label, sn);
                                        return true;
                                    }
                                }
                            }
                        }
                    }
                }
                return false;
            }
        });
        hsv.addView(tv);
        box.addView(hsv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(ctx, 4);
        lp.bottomMargin = Theme.dp(ctx, 10);
        target.addView(box, lp);
    }

    void showReviewChangesSheet(final String convId, final List<Models.FileChangeItem> agentChanges) {
        showReviewChangesSheet(convId, agentChanges, agentChanges == null || agentChanges.isEmpty());
    }

    void showReviewChangesSheet(final String convId, final List<Models.FileChangeItem> agentChanges, final boolean startOnGitTab) {
        final Theme th = host.theme();
        boolean morph = ctrl.isModalAlive();
        LinearLayout sheet = ctrl.openBottomSheet("Review Changes", null, !morph);
        final int gen = ctrl.getModalGen();

        // Two-tab segmented toggle: Agent Edits vs Git Uncommitted
        LinearLayout seg = new LinearLayout(ctx);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        seg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 11)));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = Theme.dp(ctx, 10);
        sheet.addView(seg, segLp);

        ScrollView sv = ctrl.makeSheetScroll(460);
        sheet.addView(sv);

        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        final List<Models.FileChangeItem> safeAgentChanges = agentChanges != null ? agentChanges : Collections.emptyList();
        final TextView tabAgent = UiWidgets.text(ctx, "Agent Edits (" + safeAgentChanges.size() + ")", 12.5f, th.INK, true);
        final TextView tabGit = UiWidgets.text(ctx, "Git Uncommitted", 12.5f, th.MUTED, false);
        tabAgent.setGravity(Gravity.CENTER);
        tabGit.setGravity(Gravity.CENTER);
        tabAgent.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
        tabGit.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
        seg.addView(tabAgent, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        seg.addView(tabGit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final boolean[] gitTabActive = {false};
        final Map<String, String> draftCommitMsgs = new HashMap<>();
        final Runnable renderAgent = () -> {
            gitTabActive[0] = false;
            tabAgent.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            tabAgent.setTextColor(th.INK);
            tabAgent.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tabGit.setBackground(null);
            tabGit.setTextColor(th.FAINT);
            tabGit.setTypeface(Typeface.DEFAULT);
            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot snap = FlipAnimator.capture(body);
            body.removeAllViews();
            if (safeAgentChanges.isEmpty()) {
                body.addView(ctrl.emptyState("diff", "No agent file edits yet",
                    "Switch to Git Uncommitted to inspect working tree changes."));
                FlipAnimator.play(body, snap, FlipAnimator.listConfig(10f, dens));
                return;
            }
            final boolean defaultCollapsed = safeAgentChanges.size() > 4;
            final List<Runnable> expandAllList = new ArrayList<>();
            final List<Runnable> collapseAllList = new ArrayList<>();
            if (safeAgentChanges.size() > 2) {
                LinearLayout ctrlRow = new LinearLayout(ctx);
                ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
                ctrlRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                ctrlRow.setPadding(0, 0, 0, Theme.dp(ctx, 4));
                final boolean[] allOpen = {!defaultCollapsed};
                final TextView toggleAllBtn = UiWidgets.boldText(ctx, allOpen[0] ? "Collapse all" : "Expand all", 11.5f, th.BLUE_TEXT);
                toggleAllBtn.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 5), Theme.dp(ctx, 8), Theme.dp(ctx, 5));
                toggleAllBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                toggleAllBtn.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    allOpen[0] = !allOpen[0];
                    toggleAllBtn.setText(allOpen[0] ? "Collapse all" : "Expand all");
                    for (Runnable r : allOpen[0] ? expandAllList : collapseAllList) r.run();
                });
                ctrlRow.addView(toggleAllBtn);
                body.addView(ctrlRow);
            }
            for (final Models.FileChangeItem fc : safeAgentChanges) {
                addDiffItemBlock(body, convId, safeAgentChanges, fc.name, fc.path, fc.added, fc.removed, fc.diff,
                    !defaultCollapsed, expandAllList, collapseAllList);
            }
            FlipAnimator.play(body, snap, FlipAnimator.listConfig(10f, dens));
        };

        final Runnable[] renderGitRef = new Runnable[1];
        renderGitRef[0] = () -> {
            gitTabActive[0] = true;
            tabGit.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            tabGit.setTextColor(th.INK);
            tabGit.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tabAgent.setBackground(null);
            tabAgent.setTextColor(th.FAINT);
            tabAgent.setTypeface(Typeface.DEFAULT);
            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot loadSnap = FlipAnimator.capture(body);
            body.removeAllViews();
            body.addView(ctrl.loadingState("Inspecting git repository\u2026"));
            FlipAnimator.play(body, loadSnap, FlipAnimator.listConfig(8f, dens));

            final AtomicReference<List<Models.GitRepoChanges>> lastRepos = new AtomicReference<>();
            final SheetsController.GitDiffCallback[] applyRepos = new SheetsController.GitDiffCallback[1];
            applyRepos[0] = (repos, error) -> {
                if (!ctrl.isModalAlive(gen) || !gitTabActive[0]) return;
                if (error != null && lastRepos.get() != null) {
                    Toast.makeText(ctx, error, Toast.LENGTH_LONG).show();
                    repos = lastRepos.get();
                } else if (repos != null) {
                    lastRepos.set(repos);
                }
                FlipAnimator.Snapshot snap = FlipAnimator.capture(body);
                body.removeAllViews();
                if (repos == null) {
                    body.addView(ctrl.errorState("Git error: " + (error != null ? error : "unknown"), renderGitRef[0]));
                    FlipAnimator.play(body, snap, FlipAnimator.listConfig(10f, dens));
                    return;
                }
                if (repos.isEmpty()) {
                    body.addView(ctrl.emptyState("code", "No git repositories linked", "Open a chat in a git workspace to stage and commit changes."));
                    FlipAnimator.play(body, snap, FlipAnimator.listConfig(10f, dens));
                    return;
                }
                for (final Models.GitRepoChanges rc : repos) {
                    LinearLayout repoHdr = new LinearLayout(ctx);
                    repoHdr.setOrientation(LinearLayout.HORIZONTAL);
                    repoHdr.setGravity(Gravity.CENTER_VERTICAL);
                    repoHdr.setPadding(0, Theme.dp(ctx, 8), 0, Theme.dp(ctx, 6));
                    String hdr = rc.workspaceName + (rc.branch.isEmpty() ? "" : (" \u00b7 " + rc.branch));
                    if (rc.ahead > 0 || rc.behind > 0) {
                        hdr += " (" + (rc.ahead > 0 ? "\u2191" + rc.ahead : "")
                            + (rc.ahead > 0 && rc.behind > 0 ? " " : "")
                            + (rc.behind > 0 ? "\u2193" + rc.behind : "") + ")";
                    }
                    TextView rhTv = UiWidgets.boldText(ctx, hdr, 12.5f, th.INK);
                    rhTv.setSingleLine(true);
                    rhTv.setEllipsize(TextUtils.TruncateAt.END);
                    repoHdr.addView(rhTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    if (!rc.files.isEmpty()) {
                        boolean anyUnstaged = rc.unstagedCount > 0 || rc.stagedCount < rc.files.size();
                        TextView stageAllBtn = UiWidgets.boldText(ctx, anyUnstaged ? "Stage All" : "Unstage All", 11.5f, th.BLUE_TEXT);
                        stageAllBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
                        stageAllBtn.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
                        Spring.attachPressSpring(stageAllBtn, 0.94f);
                        stageAllBtn.setOnClickListener(v -> {
                            host.haptics().tick(v);
                            stageAllBtn.setEnabled(false);
                            host.runGitAction(convId, rc.workspace, anyUnstaged ? "stage_all" : "unstage_all", "", "", false, applyRepos[0]);
                        });
                        repoHdr.addView(stageAllBtn);
                    }
                    repoHdr.addView(UiWidgets.framelessIconBtn(ctx, th, "more", th.MUTED, 16, 38, "Repository actions", v -> {
                        host.haptics().tick(v);
                        ctrl.pushSheetBack(() -> showReviewChangesSheet(convId, safeAgentChanges, true));
                        showGitRepoActionsSheet(convId, safeAgentChanges, rc, applyRepos[0]);
                    }));
                    body.addView(repoHdr);

                    if (!rc.files.isEmpty()) {
                        LinearLayout commitCard = ctrl.makeCardBox();
                        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        ccLp.bottomMargin = Theme.dp(ctx, 8);
                        body.addView(commitCard, ccLp);

                        final String wsKey = rc.workspace != null ? rc.workspace : "";
                        String initDraft = draftCommitMsgs.containsKey(wsKey) ? draftCommitMsgs.get(wsKey) : "";
                        final EditText commitEt = ctrl.settingsInput(
                            initDraft,
                            "Commit message (" + rc.stagedCount + " staged / " + rc.files.size() + " changed)");
                        commitCard.addView(commitEt);

                        LinearLayout cBtnRow = new LinearLayout(ctx);
                        cBtnRow.setOrientation(LinearLayout.HORIZONTAL);
                        cBtnRow.setGravity(Gravity.RIGHT);
                        LinearLayout.LayoutParams cbrLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        cbrLp.topMargin = Theme.dp(ctx, 8);
                        commitCard.addView(cBtnRow, cbrLp);

                        String commitLbl = rc.stagedCount > 0
                            ? ("Commit " + rc.stagedCount + " Staged")
                            : ("Stage All & Commit (" + rc.files.size() + ")");
                        final TextView commitBtn = UiWidgets.boldText(ctx, commitLbl, 12f, th.ON_BLUE);
                        commitBtn.setPadding(Theme.dp(ctx, 13), Theme.dp(ctx, 8), Theme.dp(ctx, 13), Theme.dp(ctx, 8));
                        commitBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                        commitBtn.setAlpha(initDraft.trim().isEmpty() ? 0.55f : 1f);
                        Spring.attachPressSpring(commitBtn, 0.95f);
                        commitEt.addTextChangedListener(MainIoAndExport.afterTextChanged(s -> {
                            String cur = s != null ? s.toString() : "";
                            draftCommitMsgs.put(wsKey, cur);
                            commitBtn.setAlpha(cur.trim().isEmpty() ? 0.55f : 1f);
                        }));
                        commitBtn.setOnClickListener(v -> {
                            String msg = commitEt.getText().toString().trim();
                            if (msg.isEmpty()) {
                                Toast.makeText(ctx, "Enter a commit message first", Toast.LENGTH_SHORT).show();
                                commitEt.requestFocus();
                                return;
                            }
                            draftCommitMsgs.put(wsKey, msg);
                            host.haptics().confirm(v);
                            host.hideKeyboard(commitEt);
                            commitBtn.setEnabled(false);
                            commitBtn.setText("Committing\u2026");
                            host.runGitAction(convId, rc.workspace, "commit", "", msg, rc.stagedCount == 0, (r2, e2) -> {
                                if (e2 == null) draftCommitMsgs.remove(wsKey);
                                applyRepos[0].onLoaded(r2, e2);
                            });
                        });
                        cBtnRow.addView(commitBtn);

                        final boolean gitDefaultCollapsed = rc.files.size() > 4;
                        final List<Runnable> gExp = new ArrayList<>();
                        final List<Runnable> gCol = new ArrayList<>();
                        if (rc.files.size() > 2) {
                            LinearLayout gCtrl = new LinearLayout(ctx);
                            gCtrl.setOrientation(LinearLayout.HORIZONTAL);
                            gCtrl.setGravity(Gravity.END);
                            final boolean[] gAllOpen = {!gitDefaultCollapsed};
                            final TextView gToggle = UiWidgets.boldText(ctx, gAllOpen[0] ? "Collapse diffs" : "Expand diffs", 11.5f, th.BLUE_TEXT);
                            gToggle.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
                            gToggle.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                            gToggle.setOnClickListener(v -> {
                                host.haptics().tick(v);
                                gAllOpen[0] = !gAllOpen[0];
                                gToggle.setText(gAllOpen[0] ? "Collapse diffs" : "Expand diffs");
                                for (Runnable r : gAllOpen[0] ? gExp : gCol) r.run();
                            });
                            gCtrl.addView(gToggle);
                            body.addView(gCtrl);
                        }

                        for (final Models.GitFileChange gf : rc.files) {
                            addGitDiffItemBlock(body, convId, safeAgentChanges, rc.workspace, gf, applyRepos[0],
                                !gitDefaultCollapsed, gExp, gCol);
                        }
                    } else {
                        body.addView(ctrl.emptyState("check_circle", "Working tree clean", "No uncommitted changes in " + rc.workspaceName + "."));
                    }

                    if (!rc.recentCommits.isEmpty()) {
                        body.addView(ctrl.sectionHeader("Recent Commits"));
                        LinearLayout logCard = ctrl.makeCardBox();
                        body.addView(logCard);
                        for (int ci = 0; ci < rc.recentCommits.size(); ci++) {
                            if (ci > 0) logCard.addView(UiWidgets.hairline(ctx, th, 0));
                            Models.GitCommitItem cm = rc.recentCommits.get(ci);
                            LinearLayout crow = new LinearLayout(ctx);
                            crow.setOrientation(LinearLayout.VERTICAL);
                            crow.setPadding(0, Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6));
                            crow.addView(UiWidgets.text(ctx, cm.message, 12.5f, th.INK, true));
                            crow.addView(UiWidgets.text(ctx, cm.hash + " \u00b7 " + cm.author + " \u00b7 " + cm.relativeTime, 11f, th.FAINT, false));
                            logCard.addView(crow);
                        }
                    }
                }
                FlipAnimator.play(body, snap, FlipAnimator.listConfig(10f, dens));
            };

            host.loadGitDiff(convId, applyRepos[0]);
        };
        final Runnable renderGit = renderGitRef[0];

        tabAgent.setOnClickListener(v -> { host.haptics().tick(v); renderAgent.run(); });
        tabGit.setOnClickListener(v -> { host.haptics().tick(v); renderGit.run(); });

        if (!startOnGitTab && !safeAgentChanges.isEmpty()) renderAgent.run();
        else renderGit.run();
    }

    private void addDiffItemBlock(LinearLayout body, final String convId, final List<Models.FileChangeItem> agentChanges,
                                  final String title, final String path,
                                  int added, int removed, final String diff,
                                  boolean initialExpanded, List<Runnable> expandAllList, List<Runnable> collapseAllList) {
        final Theme th = host.theme();
        final boolean hasDiff = diff != null && !diff.isEmpty();
        final boolean[] expanded = {initialExpanded};

        LinearLayout fHdr = new LinearLayout(ctx);
        fHdr.setOrientation(LinearLayout.HORIZONTAL);
        fHdr.setGravity(Gravity.CENTER_VERTICAL);
        fHdr.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 2), Theme.dp(ctx, 6));
        fHdr.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
        FlipAnimator.tag(fHdr, "diff_hdr:" + title);
        fHdr.addView(UiWidgets.fileExtensionBadge(ctx, title, th));

        TextView nTv = UiWidgets.boldText(ctx, title, 13f, th.INK);
        nTv.setSingleLine(true);
        nTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nLp.leftMargin = Theme.dp(ctx, 8);
        fHdr.addView(nTv, nLp);
        if (added > 0) fHdr.addView(UiWidgets.text(ctx, "+" + added + " ", 11.5f, th.GREEN, true));
        if (removed > 0) fHdr.addView(UiWidgets.text(ctx, "-" + removed + " ", 11.5f, th.RED, true));

        final ImageView chev = new ImageView(ctx);
        if (hasDiff) {
            chev.setImageDrawable(new AgIcons(expanded[0] ? "chevron_down" : "chevron_right", th.FAINT).size(Theme.dp(ctx, 14)));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
            chLp.leftMargin = Theme.dp(ctx, 4);
            chLp.rightMargin = Theme.dp(ctx, 4);
            fHdr.addView(chev, chLp);
        }

        if (path != null && !path.isEmpty()) {
            fHdr.addView(UiWidgets.framelessIconBtn(ctx, th, "doc", th.MUTED, 14, 34, "Open file", v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showReviewChangesSheet(convId, agentChanges, false));
                showFilePreviewSheet(convId, path, title);
            }));
        }

        fHdr.addView(UiWidgets.framelessIconBtn(ctx, th, "copy", th.MUTED, 14, 34, "Copy diff", v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, hasDiff ? diff : title);
        }));

        fHdr.addView(UiWidgets.framelessIconBtn(ctx, th, "quote", th.BLUE_TEXT, 14, 34, "Quote diff", v -> {
            host.haptics().tick(v);
            String sn = hasDiff
                ? (diff.length() > 360 ? diff.substring(0, 360) + "\u2026" : diff)
                : path;
            ctrl.closeModal();
            host.onQuoteIntoComposer("Comment on " + title, sn);
        }));

        body.addView(fHdr);
        if (hasDiff) {
            final LinearLayout diffWrap = new LinearLayout(ctx);
            diffWrap.setOrientation(LinearLayout.VERTICAL);
            final boolean[] inflated = {false};
            final Runnable syncState = () -> {
                if (expanded[0] && !inflated[0]) {
                    inflated[0] = true;
                    addInteractiveDiffBlock(diffWrap, title, diff);
                }
                diffWrap.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
                chev.setImageDrawable(new AgIcons(expanded[0] ? "chevron_down" : "chevron_right", th.FAINT).size(Theme.dp(ctx, 14)));
            };
            syncState.run();
            if (expandAllList != null) expandAllList.add(() -> { expanded[0] = true; syncState.run(); });
            if (collapseAllList != null) collapseAllList.add(() -> { expanded[0] = false; syncState.run(); });
            fHdr.setOnClickListener(v -> {
                host.haptics().tick(v);
                expanded[0] = !expanded[0];
                syncState.run();
            });
            body.addView(diffWrap);
        }
    }

    private void addGitDiffItemBlock(LinearLayout body, final String convId, final List<Models.FileChangeItem> agentChanges,
                                     final String workspace, final Models.GitFileChange gf,
                                     final SheetsController.GitDiffCallback refreshCb,
                                     boolean initialExpanded, List<Runnable> expandAllList, List<Runnable> collapseAllList) {
        final Theme th = host.theme();
        final boolean hasDiff = gf.diff != null && !gf.diff.isEmpty();
        final boolean[] expanded = {initialExpanded};

        // 2-line Git file card header so long paths NEVER crush!
        LinearLayout fHdr = new LinearLayout(ctx);
        fHdr.setOrientation(LinearLayout.VERTICAL);
        fHdr.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 6), Theme.dp(ctx, 7));
        fHdr.setBackground(Theme.hoverBg(th.SURFACE, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams fhLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fhLp.topMargin = Theme.dp(ctx, 6);
        fhLp.bottomMargin = Theme.dp(ctx, 4);

        LinearLayout line1 = new LinearLayout(ctx);
        line1.setOrientation(LinearLayout.HORIZONTAL);
        line1.setGravity(Gravity.CENTER_VERTICAL);
        line1.addView(UiWidgets.fileExtensionBadge(ctx, gf.name, th));

        TextView statusTag = UiWidgets.boldText(ctx, gf.status, 10.5f,
            "D".equals(gf.status) ? th.RED : ("A".equals(gf.status) || "?".equals(gf.status) ? th.GREEN : th.AMBER));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = Theme.dp(ctx, 7);
        line1.addView(statusTag, stLp);

        TextView nTv = UiWidgets.boldText(ctx, gf.name != null && !gf.name.isEmpty() ? gf.name : gf.relPath, 13f, th.INK);
        nTv.setSingleLine(true);
        nTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nLp.leftMargin = Theme.dp(ctx, 6);
        line1.addView(nTv, nLp);

        final ImageView chev = new ImageView(ctx);
        if (hasDiff) {
            chev.setImageDrawable(new AgIcons(expanded[0] ? "chevron_down" : "chevron_right", th.FAINT).size(Theme.dp(ctx, 14)));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
            chLp.leftMargin = Theme.dp(ctx, 6);
            chLp.rightMargin = Theme.dp(ctx, 4);
            line1.addView(chev, chLp);
        }
        fHdr.addView(line1);

        LinearLayout line2 = new LinearLayout(ctx);
        line2.setOrientation(LinearLayout.HORIZONTAL);
        line2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams l2Lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2Lp.topMargin = Theme.dp(ctx, 4);

        TextView pathTv = UiWidgets.text(ctx, gf.relPath, 11f, th.FAINT, false);
        pathTv.setSingleLine(true);
        pathTv.setEllipsize(TextUtils.TruncateAt.START);
        line2.addView(pathTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (gf.added > 0) line2.addView(UiWidgets.text(ctx, " +" + gf.added, 11f, th.GREEN, true));
        if (gf.removed > 0) line2.addView(UiWidgets.text(ctx, " -" + gf.removed, 11f, th.RED, true));

        TextView stageBtn = UiWidgets.boldText(ctx, gf.staged ? "Staged" : "Stage", 11.5f, gf.staged ? th.GREEN : th.BLUE_TEXT);
        stageBtn.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 5), Theme.dp(ctx, 9), Theme.dp(ctx, 5));
        stageBtn.setBackground(Theme.rect(gf.staged ? th.GREEN_BG : th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
        Spring.attachPressSpring(stageBtn, 0.92f);
        stageBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            stageBtn.setEnabled(false);
            host.runGitAction(convId, workspace, gf.staged ? "unstage" : "stage", gf.relPath, "", false, refreshCb);
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = Theme.dp(ctx, 8);
        sLp.rightMargin = Theme.dp(ctx, 2);
        line2.addView(stageBtn, sLp);

        line2.addView(UiWidgets.framelessIconBtn(ctx, th, "more", th.MUTED, 15, 36, "File diff actions", v -> {
            host.haptics().tick(v);
            ctrl.pushSheetBack(() -> showReviewChangesSheet(convId, agentChanges, true));
            showFileDiffActionsSheet(convId, agentChanges, workspace, gf, refreshCb);
        }));
        fHdr.addView(line2, l2Lp);

        body.addView(fHdr, fhLp);
        if (hasDiff) {
            final LinearLayout diffWrap = new LinearLayout(ctx);
            diffWrap.setOrientation(LinearLayout.VERTICAL);
            final boolean[] inflated = {false};
            final Runnable syncState = () -> {
                if (expanded[0] && !inflated[0]) {
                    inflated[0] = true;
                    List<String> hunks = Models.parseUnifiedDiffHunkHeaders(gf.diff);
                    if (gf.unstaged && !"??".equals(gf.status) && !"?".equals(gf.status) && !hunks.isEmpty()) {
                        addGitHunkActionStrip(diffWrap, convId, agentChanges, workspace, gf, hunks, refreshCb);
                    }
                    addInteractiveDiffBlock(diffWrap, gf.relPath != null && !gf.relPath.isEmpty() ? gf.relPath : gf.name, gf.diff);
                }
                diffWrap.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
                chev.setImageDrawable(new AgIcons(expanded[0] ? "chevron_down" : "chevron_right", th.FAINT).size(Theme.dp(ctx, 14)));
            };
            syncState.run();
            if (expandAllList != null) expandAllList.add(() -> { expanded[0] = true; syncState.run(); });
            if (collapseAllList != null) collapseAllList.add(() -> { expanded[0] = false; syncState.run(); });
            fHdr.setOnClickListener(v -> {
                host.haptics().tick(v);
                expanded[0] = !expanded[0];
                syncState.run();
            });
            body.addView(diffWrap);
        } else if (gf.path != null && !gf.path.isEmpty()) {
            fHdr.setOnClickListener(v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showReviewChangesSheet(convId, agentChanges, true));
                showFilePreviewSheet(convId, gf.path, gf.relPath);
            });
        }
    }

    private SheetsController.GitDiffCallback makeRefreshingGitActionCb(final String convId,
                                                                       final List<Models.FileChangeItem> agentChanges,
                                                                       final String successMsg,
                                                                       final SheetsController.GitDiffCallback innerCb) {
        return (repos, error) -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(ctx, "Git error: " + error, Toast.LENGTH_LONG).show();
            } else if (successMsg != null && !successMsg.isEmpty()) {
                Toast.makeText(ctx, successMsg, Toast.LENGTH_SHORT).show();
            }
            if (ctrl.isModalAlive()) {
                showReviewChangesSheet(convId, agentChanges, true);
            } else if (innerCb != null) {
                innerCb.onLoaded(repos, error);
            }
        };
    }

    private void showGitRepoActionsSheet(final String convId, final List<Models.FileChangeItem> agentChanges,
                                         final Models.GitRepoChanges rc, final SheetsController.GitDiffCallback cb) {
        final Theme th = host.theme();
        LinearLayout sheet = ctrl.openBottomSheet(rc.workspaceName + " \u00b7 Git", null, false);
        if (!rc.branches.isEmpty()) {
            sheet.addView(ctrl.overviewRow("code", "Switch branch", rc.branch.isEmpty() ? "HEAD" : rc.branch, th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showGitRepoActionsSheet(convId, agentChanges, rc, cb));
                showGitBranchSheet(convId, agentChanges, rc, cb);
            }));
            sheet.addView(UiWidgets.hairline(ctx, th, 8));
        }
        sheet.addView(ctrl.overviewRow("download", "Pull latest (fast-forward)", "", th.INK, v -> {
            host.haptics().confirm(v);
            Toast.makeText(ctx, "Pulling latest\u2026", Toast.LENGTH_SHORT).show();
            host.runExtendedGitAction(convId, rc.workspace, "pull", "", "", false, "", false,
                makeRefreshingGitActionCb(convId, agentChanges, "Pulled latest changes", cb));
        }));
        if (!rc.files.isEmpty()) {
            sheet.addView(UiWidgets.hairline(ctx, th, 8));
            sheet.addView(ctrl.overviewRow("archive", "Stash working changes", "", th.MUTED, v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showGitRepoActionsSheet(convId, agentChanges, rc, cb));
                ctrl.showConfirmSheet("Stash Working Changes?",
                    "Save " + rc.files.size() + " modified file(s) to the git stash and clean the working tree?",
                    "Stash", false, () -> {
                        host.runExtendedGitAction(convId, rc.workspace, "stash", "", "", false, "", false,
                            makeRefreshingGitActionCb(convId, agentChanges, "Working changes stashed", cb));
                    });
            }));
        }
        if (rc.stashCount > 0) {
            sheet.addView(UiWidgets.hairline(ctx, th, 8));
            sheet.addView(ctrl.overviewRow("refresh", "Pop latest stash", rc.stashCount + " stashed", th.AMBER, v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showGitRepoActionsSheet(convId, agentChanges, rc, cb));
                ctrl.showConfirmSheet("Pop Latest Stash?",
                    "Apply and drop the most recent stash entry onto " + (rc.branch.isEmpty() ? "HEAD" : rc.branch) + "?",
                    "Pop Stash", false, () -> {
                        host.runExtendedGitAction(convId, rc.workspace, "stash_pop", "", "", false, "", false,
                            makeRefreshingGitActionCb(convId, agentChanges, "Popped latest stash", cb));
                    });
            }));
        }
    }

    private void showGitBranchSheet(final String convId, final List<Models.FileChangeItem> agentChanges,
                                    final Models.GitRepoChanges rc, final SheetsController.GitDiffCallback cb) {
        final Theme th = host.theme();
        LinearLayout sheet = ctrl.openBottomSheet("Switch Branch", null, false);
        ScrollView sv = ctrl.makeSheetScroll(360);
        sheet.addView(sv);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        for (int i = 0; i < rc.branches.size(); i++) {
            final String br = rc.branches.get(i);
            if (i > 0) list.addView(UiWidgets.hairline(ctx, th, 8));
            boolean cur = br.equals(rc.branch);
            list.addView(ctrl.overviewRow("code", br, cur ? "Current" : "", cur ? th.GREEN : th.FAINT, v -> {
                if (cur) return;
                host.haptics().confirm(v);
                Runnable doCheckout = () -> host.runExtendedGitAction(convId, rc.workspace, "checkout", "", "", false, br, false,
                    makeRefreshingGitActionCb(convId, agentChanges, "Switched to " + br, cb));
                if (!rc.files.isEmpty()) {
                    ctrl.pushSheetBack(() -> showGitBranchSheet(convId, agentChanges, rc, cb));
                    ctrl.showConfirmSheet("Switch to " + br + "?",
                        "You have " + rc.files.size() + " uncommitted file(s). Switch branch anyway?",
                        "Switch Branch", false, doCheckout);
                } else {
                    doCheckout.run();
                }
            }));
        }
    }

    private void showFileDiffActionsSheet(final String convId, final List<Models.FileChangeItem> agentChanges,
                                          final String workspace, final Models.GitFileChange gf,
                                          final SheetsController.GitDiffCallback cb) {
        final Theme th = host.theme();
        LinearLayout sheet = ctrl.openBottomSheet(gf.name, null, false);
        if (gf.path != null && !gf.path.isEmpty()) {
            sheet.addView(ctrl.overviewRow("doc", "Open full file", gf.relPath, th.FAINT, v -> {
                host.haptics().tick(v);
                ctrl.pushSheetBack(() -> showFileDiffActionsSheet(convId, agentChanges, workspace, gf, cb));
                showFilePreviewSheet(convId, gf.path, gf.relPath);
            }));
            sheet.addView(UiWidgets.hairline(ctx, th, 8));
        }
        sheet.addView(ctrl.overviewRow("copy", "Copy diff patch", "", th.FAINT, v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, (gf.diff != null && !gf.diff.isEmpty()) ? gf.diff : gf.relPath);
            ctrl.closeModal();
        }));
        sheet.addView(UiWidgets.hairline(ctx, th, 8));
        sheet.addView(ctrl.overviewRow("quote", "Comment on file in composer", "", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            String sn = (gf.diff != null && !gf.diff.isEmpty())
                ? (gf.diff.length() > 360 ? gf.diff.substring(0, 360) + "\u2026" : gf.diff)
                : gf.path;
            ctrl.closeModal();
            host.onQuoteIntoComposer("Comment on " + gf.relPath, sn);
        }));
        sheet.addView(UiWidgets.hairline(ctx, th, 8));
        LinearLayout discRow = (LinearLayout) ctrl.overviewRow("trash", "Discard local changes", "", th.RED, v -> {
            host.haptics().dismiss(v);
            ctrl.pushSheetBack(() -> showFileDiffActionsSheet(convId, agentChanges, workspace, gf, cb));
            ctrl.showConfirmSheet("Discard Changes?",
                "Revert all local edits to " + gf.relPath + "? This cannot be undone.",
                "Discard", true, () -> {
                    host.runExtendedGitAction(convId, workspace, "discard", gf.relPath, "", false, "", true,
                        makeRefreshingGitActionCb(convId, agentChanges, "Discarded " + gf.name, cb));
                });
        });
        if (discRow.getChildAt(1) instanceof TextView) ((TextView) discRow.getChildAt(1)).setTextColor(th.RED);
        if (discRow.getChildAt(0) instanceof ImageView) ((ImageView) discRow.getChildAt(0)).setImageDrawable(new AgIcons("trash", th.RED).size(Theme.dp(ctx, 16)));
        sheet.addView(discRow);
    }

    private void addGitHunkActionStrip(LinearLayout target, final String convId, final List<Models.FileChangeItem> agentChanges,
                                       final String workspace, final Models.GitFileChange gf,
                                       final List<String> hunks, final SheetsController.GitDiffCallback refreshCb) {
        final Theme th = host.theme();
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setHorizontalFadingEdgeEnabled(true);
        hsv.setFadingEdgeLength(Theme.dp(ctx, 18));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Theme.dp(ctx, 2), 0, Theme.dp(ctx, 4));
        int cap = Math.min(hunks.size(), 12);
        for (int i = 0; i < cap; i++) {
            final int hIdx = i;
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 4), Theme.dp(ctx, 4));
            chip.setBackground(Theme.rect(th.SURFACE, th.BORDER_SUBTLE, Math.max(1, Theme.dp(ctx, 1)), Theme.dp(ctx, 8)));

            TextView stageTv = UiWidgets.boldText(ctx, "Stage Hunk " + (hIdx + 1), 11f, th.BLUE_TEXT);
            stageTv.setPadding(Theme.dp(ctx, 2), Theme.dp(ctx, 2), Theme.dp(ctx, 6), Theme.dp(ctx, 2));
            stageTv.setClickable(true);
            stageTv.setOnClickListener(v -> {
                host.haptics().tick(v);
                stageTv.setEnabled(false);
                host.runGitHunkAction(convId, workspace, "stage_hunk", gf.relPath, hIdx, false, refreshCb);
            });
            chip.addView(stageTv);

            FrameLayout discBtn = UiWidgets.framelessIconBtn(ctx, th, "close", th.RED, 12, 26,
                "Discard hunk " + (hIdx + 1), v -> {
                    host.haptics().dismiss(v);
                    ctrl.pushSheetBack(() -> showReviewChangesSheet(convId, agentChanges, true));
                    ctrl.showConfirmSheet("Discard Hunk " + (hIdx + 1) + "?",
                        "Revert hunk " + (hIdx + 1) + " in " + gf.relPath + "?",
                        "Discard Hunk", true, () -> {
                            host.runGitHunkAction(convId, workspace, "discard_hunk", gf.relPath, hIdx, true,
                                makeRefreshingGitActionCb(convId, agentChanges, "Discarded hunk " + (hIdx + 1), refreshCb));
                        });
                });
            chip.addView(discBtn);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Theme.dp(ctx, 6);
            row.addView(chip, lp);
        }
        hsv.addView(row);
        target.addView(hsv);
    }
}
