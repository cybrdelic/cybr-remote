package com.cybrdelic.antigravity;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicReference;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Antigravity modal sheets & right/bottom drawers:
 * - Overview Panel (Review, Files, Media, Usage + Tasks, Subagents, Background Tasks, Artifacts, Links, Session)
 * - Usage & Context Window Meter Sheet (This Chat Context + 5h/7d/All-Time Local Telemetry)
 * - Workspace & Artifact Files Browser + Rich File Previewer
 * - Media Gallery Grid Sheet
 * - Review Changes Diff Viewer (Agent Edits tab + Git Uncommitted tab + Tap-to-Quote/Comment)
 * - Artifact Reader (+ Image/PDF handoff + Plan Proceed/Request Changes) & Tool Inspector
 * - Model & Composer Target Picker + Settings Sheet + Manage Conversation Sheet
 */
final class SheetsController {
    interface Host {
        Theme theme();
        Haptics haptics();
        ApiClient api();
        SharedPreferences prefs();
        void onNewConversation();
        void onSelectConversation(Models.ConversationItem item);
        void onOpenSettings();
        void onOpenSearch();
        void onOpenUsageSheet();
        void onSetModel(String modelId, String modelLabel);
        String getModelId();
        String getModelLabel();
        default String getSelectedProvider() { return "gemini"; }
        default void setSelectedProvider(String provider) {}
        default String getSelectedEffort() { return ""; }
        default void setSelectedEffort(String effort) {}
        default String getSelectedApprovalMode() { return "ask"; }
        default void setSelectedApprovalMode(String mode) {}
        default String getProviderApprovalMode(String provider) { return getSelectedApprovalMode(); }
        default String getProviderEffort(String provider) { return getSelectedEffort(); }
        default String getProviderModelId(String provider) { return getModelId(); }
        default void setProviderApprovalMode(String provider, String mode) { setSelectedApprovalMode(mode); }
        default void setProviderSettings(String provider, String engine, String model, String effort, String approvalMode) {}
        default void setYoloAllProviders(boolean yolo) {}
        default void loadProviderSettings(Runnable onLoaded) { if (onLoaded != null) onLoaded.run(); }
        default void onOpenProviderSettingsSheet(String focusProvider) {}
        default String getSelectedWorkspace() { return ""; }
        default void setSelectedWorkspace(String cwd) {}
        default void onForkConversation(String convId) {}
        default void loadProviderModels(boolean forceRefresh, ProviderModelsCallback cb) {}
        default void loadProviderLimits(ProviderLimitsCallback cb) {}
        default void probeProviderLimits(ProviderLimitsCallback cb) {}
        default void loadWorkspaces(WorkspacesCallback cb) {}
        String getComposerTarget();
        void setComposerTarget(String target);
        long getUsageBudgetTokens();
        void setUsageBudgetTokens(long tokens);
        void onSetTheme(String themeId, String accentId, boolean keepThemeSheet, String category, int scrollY);
        void onOpenThemeSheet();
        void onPrefsChanged();
        void onTestBridge(String lan, String ts, String token);
        default void onTestBridge(String lan, String ts, String token, int settingsGen) {
            onTestBridge(lan, ts, token);
        }
        default void onTestBridge(String lan, String ts, String token, int settingsGen, int restoreScrollY) {
            onTestBridge(lan, ts, token, settingsGen);
        }
        void onToggleAnnotation(String convId, String key, boolean value);
        void onRenameConversation(String convId, String title);
        void onDeleteConversation(String convId);
        void onProceedWithPlan(Models.ArtifactMeta artifact);
        void onRequestPlanChanges(Models.ArtifactMeta artifact, String feedback);
        void onQuoteIntoComposer(String label, String quoteText);
        void onOpenUrl(String url);
        void onOpenImageGallery(String convId, List<Models.MediaItem> gallery, int startIdx);
        void onOpenPdf(String convId, String title, String urlPath, String fileName);
        void onOpenSubagent(Models.SubagentItem subagent);
        void loadArtifactText(String convId, String filename, ArtifactCallback cb);
        void loadFilePreview(String convId, String path, FilePreviewCallback cb);
        void loadFilesListing(String convId, String query, FilesListingCallback cb);
        void loadGitDiff(String convId, GitDiffCallback cb);
        void loadUsageSummary(UsageCallback cb);
        void hideKeyboard(View v);
        List<Models.ConversationItem> getConversations();
        int getInsetTop();
        int getInsetBottom();
        boolean isKeepAwake();
        void setKeepAwake(boolean v);
        boolean isShowThinking();
        void setShowThinking(boolean v);
        boolean isShowTools();
        void setShowTools(boolean v);
        default boolean isFullProgressMode() { return true; }
        default void setFullProgressMode(boolean full) {}
        default void onOpenFindInChat() {}
        default void onOpenManageCurrentConversation() {}
        default void loadFullStepDetail(String convId, String stepId, FullStepCallback cb) {}
        default boolean isNotifyOnComplete() { return false; }
        default void setNotifyOnComplete(boolean v) {}
        default String getOpenConvId() { return ""; }
        default void loadSubagentTranscript(String convId, String subagentId, SubagentTranscriptCallback cb) {}
        default void onSendMessageToSubagent(String subagentConvId, String text, Runnable onSent) {}
        default void runGitAction(String convId, String workspace, String action, String filePath, String message, boolean stageAll, GitDiffCallback cb) {}
        default void onRunSlashCommand(String convId, String command) {}
        default void onClearQueue(String convId) {}
        default void onForkConversationWithPrompt(String convId, String prompt) {}
        default void onQueueOrEditPrompt(String prompt) {}
        boolean isHomeSortByRecent();
        void setHomeSortByRecent(boolean v);
        String getChatEngine();
        void setChatEngine(String engine);
        void onSendBtwToMainChat(String text);
        void onBackdropBlurProgress(float progress);
        View getBlurStageView();
        GiBackdropView getGiBackdropView();
        String getGlassMode();
        void setGlassMode(String mode);
        default boolean isTransparentGlass() { return true; }
        default void setTransparentGlass(boolean on) {}
        default Models.ConversationItem getOpenConversationItem() { return null; }
        default void onHandoffConversation(String convId, String targetProvider, String targetModel, String prompt) {}
        default void onTakeoverInAcp(Models.ConversationItem conv) {}
        default void runExtendedGitAction(String convId, String workspace, String action, String filePath, String message, boolean stageAll, String branch, boolean confirm, GitDiffCallback cb) {
            runGitAction(convId, workspace, action, filePath, message, stageAll, cb);
        }
        default void onClaimBankedReset(String resetId, ProviderLimitsCallback cb) {}
        default void onRunReviewScope(String convId, String scope, String arg) {}
        default void onRevertCodexTurn(String convId, String turnId) {}
        default void onExportConversationMarkdown(Models.ConversationItem conv, boolean share) {}
        default boolean isBackgroundMonitorEnabled() { return false; }
        default void setBackgroundMonitorEnabled(boolean v) {}
        default void onEnterHomeSelectMode(String initialId) {}
        default void onEnterChatTurnSelectMode() {}
        default void onOpenSwitchThreadSheet() {}
        default void loadFilesListing(String convId, String query, String cwd, String dir, String scope, FilesListingCallback cb) {
            loadFilesListing(convId, query, cb);
        }
        default void onAttachFileEntry(String convId, Models.FileEntry entry) {}
        default void onUploadFilesRequested(String convId, String workspaceDir, Runnable onComplete) {}
        default void onDeleteUploadedFile(String convId, String filePath, Runnable onDeleted) {}
        default void saveFileContent(String convId, String filePath, String content, long expectedMtimeMs, FileSaveCallback cb) {}
        default void runGitHunkAction(String convId, String workspace, String action, String filePath, int hunkIndex, boolean confirm, GitDiffCallback cb) {}
        default void onMacrosUpdated(List<Models.PromptMacroItem> macros) {}
        default void onInsertMacroText(String expandedText) {}
    }

    interface FileSaveCallback { void onSaved(long newMtimeMs, String error); }

    interface ThreadPickCallback { void onPick(Models.ConversationItem conv); }
    interface TextSubmitCallback { void onSubmit(String value); }

    interface ArtifactCallback { void onLoaded(String content, String error); }
    interface FilePreviewCallback { void onLoaded(Models.FilePreview preview, String error); }
    interface FilesListingCallback { void onLoaded(ApiClient.FilesListing listing, String error); }
    interface GitDiffCallback { void onLoaded(List<Models.GitRepoChanges> repos, String error); }
    interface UsageCallback { void onLoaded(Models.UsageSummary usage, String error); }
    interface FullStepCallback { void onLoaded(Models.FullStepDetail detail, String error); }
    interface ProviderModelsCallback { void onLoaded(List<Models.ProviderModelCatalog> catalogs, String error); }
    interface ProviderLimitsCallback { void onLoaded(List<ProviderLimits.Account> accounts, String error); }
    interface WorkspacesCallback { void onLoaded(ApiClient.WorkspacesListing listing, String error); }
    interface SubagentTranscriptCallback { void onLoaded(Models.TranscriptPayload payload, String error); }
    interface QueuedEditCallback {
        void onSave(String newText);
        void onSendNow(String mode);
        default void onSendNow(String mode, String editedText) { onSendNow(mode); }
    }

    static final ExecutorService SHEET_THUMB_EXEC = Executors.newFixedThreadPool(3);
    static final ExecutorService SHEET_RPC_EXEC = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "cybr-sheet-rpc");
        t.setDaemon(true);
        return t;
    });
    static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    final Context ctx;
    final Host host;
    private final SettingsThemeSheets settingsSheets;
    private final FilesAndDiffSheets filesSheets;
    private final TerminalAndPreviewSheets terminalPreviewSheets;
    private final FrameLayout modalOverlay;
    private FrameLayout currentSheetFrame;
    private LiquidGlassLensView currentSheetLens;
    private LinearLayout currentSheetCard;
    private LinearLayout currentSheetHdr;
    private int currentInsetTop = 0;
    private int currentInsetBottom = 0;
    private int currentImeBottom = 0;
    private int modalGen = 0;
    private boolean modalClosing = false;
    private float backdropBlurProgress = 0f;
    private ValueAnimator backdropBlurAnim;
    private final ArrayDeque<Runnable> sheetBackStack = new ArrayDeque<>();

    final class MaxHeightScrollView extends ScrollView {
        private final int desiredDp;
        MaxHeightScrollView(Context c, int desiredDp) {
            super(c);
            this.desiredDp = desiredDp;
            setFillViewport(false);
            setNestedScrollingEnabled(true);
            setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        }
        @Override
        protected FrameLayout.LayoutParams generateDefaultLayoutParams() {
            return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxPx = capSheetBodyPx(desiredDp);
            int mode = View.MeasureSpec.getMode(heightMeasureSpec);
            int size = View.MeasureSpec.getSize(heightMeasureSpec);
            int clamped = (mode == View.MeasureSpec.UNSPECIFIED || size > maxPx)
                ? View.MeasureSpec.makeMeasureSpec(maxPx, View.MeasureSpec.AT_MOST)
                : heightMeasureSpec;
            super.onMeasure(widthMeasureSpec, clamped);
        }
    }

    ScrollView makeSheetScroll(int desiredDp) {
        MaxHeightScrollView sv = new MaxHeightScrollView(ctx, desiredDp);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    void pushSheetBack(Runnable onBack) {
        if (onBack != null) sheetBackStack.push(onBack);
    }

    void clearSheetBack() {
        sheetBackStack.clear();
    }

    boolean popSheetBack() {
        if (sheetBackStack.isEmpty()) return false;
        Runnable prev = sheetBackStack.pop();
        if (prev != null) prev.run();
        return true;
    }

    private void setBackdropBlurImmediate(float p) {
        if (backdropBlurAnim != null) {
            backdropBlurAnim.cancel();
            backdropBlurAnim = null;
        }
        backdropBlurProgress = Math.max(0f, Math.min(1f, p));
        host.onBackdropBlurProgress(backdropBlurProgress);
    }

    private void animateBackdropBlur(float target) {
        final float clamped = Math.max(0f, Math.min(1f, target));
        if (backdropBlurAnim != null) {
            backdropBlurAnim.cancel();
            backdropBlurAnim = null;
        }
        if (Math.abs(clamped - backdropBlurProgress) < 0.01f) {
            backdropBlurProgress = clamped;
            host.onBackdropBlurProgress(clamped);
            return;
        }
        backdropBlurAnim = ValueAnimator.ofFloat(backdropBlurProgress, clamped);
        backdropBlurAnim.setDuration(clamped > backdropBlurProgress ? 220 : 180);
        backdropBlurAnim.addUpdateListener(anim -> {
            backdropBlurProgress = (Float) anim.getAnimatedValue();
            host.onBackdropBlurProgress(backdropBlurProgress);
        });
        backdropBlurAnim.start();
    }

    private static ScrollView findFirstScrollView(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                ScrollView sv = findFirstScrollView(vg.getChildAt(i));
                if (sv != null) return sv;
            }
        }
        return null;
    }

    SheetsController(Context ctx, Host host, FrameLayout rootFrame) {
        this.ctx = ctx;
        this.host = host;
        this.settingsSheets = new SettingsThemeSheets(this);
        this.filesSheets = new FilesAndDiffSheets(this);
        this.terminalPreviewSheets = new TerminalAndPreviewSheets(this);

        modalOverlay = new FrameLayout(ctx);
        modalOverlay.setVisibility(View.GONE);
        modalOverlay.setClickable(true);
        modalOverlay.setElevation(Theme.dp(ctx, 40));
        modalOverlay.setOnClickListener(v -> closeModal());
        rootFrame.addView(modalOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void showTerminalSheet(String cwd) {
        terminalPreviewSheets.showTerminalSheet(cwd);
    }

    void showDevPreviewSheet(int optionalPort) {
        terminalPreviewSheets.showDevPreviewSheet(optionalPort);
    }

    void showPromptMacrosSheet(String workspaceLabel, TextSubmitCallback onInsert) {
        terminalPreviewSheets.showPromptMacrosSheet(workspaceLabel, onInsert);
    }

    void onTerminalSseEvent(String sessionId, String chunk, boolean done, Integer exitCode) {
        terminalPreviewSheets.onTerminalSseEvent(sessionId, chunk, done, exitCode);
    }

    boolean isAnyOpen() {
        return modalOverlay.getVisibility() == View.VISIBLE && !modalClosing;
    }

    void updateInsets(int top, int bottom, int imeBottom) {
        currentInsetTop = top;
        currentInsetBottom = bottom;
        currentImeBottom = Math.max(0, imeBottom);
        if (modalOverlay != null) {
            if (modalOverlay.getPaddingBottom() != currentImeBottom) {
                modalOverlay.setPadding(0, 0, 0, currentImeBottom);
            }
        }
        if (currentSheetCard != null) {
            int padBot = Theme.dp(ctx, 18) + (currentImeBottom > 0 ? 0 : currentInsetBottom);
            if (currentSheetCard.getPaddingBottom() != padBot) {
                currentSheetCard.setPadding(
                    currentSheetCard.getPaddingLeft(),
                    currentSheetCard.getPaddingTop(),
                    currentSheetCard.getPaddingRight(),
                    padBot);
            }
            ScrollView sv = findFirstScrollView(currentSheetCard);
            if (sv instanceof MaxHeightScrollView) {
                sv.requestLayout();
            } else if (sv != null && sv.getLayoutParams() != null && sv.getLayoutParams().height > 0) {
                int maxH = capSheetBodyPx(520);
                if (sv.getLayoutParams().height > maxH) {
                    sv.getLayoutParams().height = maxH;
                    sv.requestLayout();
                }
            }
        }
    }

    void onGlassModeChanged(String glassMode) {
        if (currentSheetLens != null) {
            Theme th = host.theme();
            currentSheetLens.setOptics(Theme.R_SHEET, Theme.R_SHEET, 16, 16,
                "subtle".equals(glassMode) ? Theme.dp(ctx, 10) : Theme.dp(ctx, 16),
                20f, 3.8f,
                Theme.withAlpha(th.GLASS_SHEET, th.lightMode ? 226 : 196), th.BLUE, th.lightMode);
            currentSheetLens.setTranslucentBackdrop(host.isTransparentGlass());
            currentSheetLens.requestRefresh();
        }
    }

    boolean closeTopmost() {
        if (modalOverlay.getVisibility() == View.VISIBLE) {
            if (modalClosing) {
                modalClosing = false;
                modalGen++;
                Spring.cancelAll(modalOverlay);
                if (currentSheetFrame != null) Spring.cancelAll(currentSheetFrame);
                setBackdropBlurImmediate(0f);
                modalOverlay.setVisibility(View.GONE);
                modalOverlay.setAlpha(1f);
                modalOverlay.setClickable(false);
                modalOverlay.removeAllViews();
                currentSheetFrame = null;
                currentSheetLens = null;
                currentSheetCard = null;
                currentSheetHdr = null;
                return true;
            }
            if (!sheetBackStack.isEmpty()) {
                popSheetBack();
                return true;
            }
            closeModal();
            return true;
        }
        return false;
    }

    void closeModal() {
        sheetBackStack.clear();
        if (modalOverlay.getVisibility() != View.VISIBLE || modalClosing) return;
        modalClosing = true;
        modalOverlay.setClickable(false);
        final int gen = ++modalGen;
        animateBackdropBlur(0f);
        if (currentSheetFrame != null) {
            Spring.springTranslate(currentSheetFrame, 0f, Theme.dp(ctx, 44), 820f, 36f);
            Spring.springScale(currentSheetFrame, 0.95f, 820f, 36f);
            Spring.springAlpha(currentSheetFrame, 0f, 760f, 36f, null);
        }
        Spring.springAlpha(modalOverlay, 0f, 760f, 36f, () -> {
            if (modalGen == gen && modalClosing) {
                modalClosing = false;
                modalOverlay.setVisibility(View.GONE);
                modalOverlay.setAlpha(1f);
                modalOverlay.removeAllViews();
                currentSheetFrame = null;
                currentSheetLens = null;
                currentSheetCard = null;
                currentSheetHdr = null;
            }
        });
    }

    MarkdownRenderer.RichCallbacks makeRichCallbacks(final String convId) {
        return new MarkdownRenderer.RichCallbacks() {
            @Override
            public void onImageClick(String urlOrPath, String title) {
                Models.MediaItem mi = makeMediaItemFromUrl(convId, urlOrPath, title);
                closeModal();
                host.onOpenImageGallery(convId, Collections.singletonList(mi), 0);
            }

            @Override
            public void onFileClick(String pathOrUrl, String title) {
                if (convId != null && !convId.isEmpty()) {
                    showFilePreviewSheet(convId, pathOrUrl, title);
                }
            }

            @Override
            public void onLinkClick(String url) {
                host.onOpenUrl(url);
            }
        };
    }

    // --------------------------------------------------------- MODAL SHELL ----

    boolean isModalAlive() {
        return modalOverlay.getVisibility() == View.VISIBLE && !modalClosing;
    }

    int getModalGen() {
        return modalGen;
    }

    boolean isModalAlive(int expectedGen) {
        return isModalAlive() && modalGen == expectedGen;
    }

    int capSheetBodyPx(int targetDp) {
        int desired = Theme.dp(ctx, targetDp);
        int topIn = Math.max(currentInsetTop, host.getInsetTop());
        int botIn = currentImeBottom > 0 ? currentImeBottom : Math.max(currentInsetBottom, host.getInsetBottom());
        int chromeReserve = Theme.dp(ctx, currentImeBottom > 0 ? 148 : 128);
        int avail = (modalOverlay != null && modalOverlay.getHeight() > Theme.dp(ctx, 260))
            ? (modalOverlay.getHeight() - topIn - botIn - chromeReserve)
            : (Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.62f) - currentImeBottom);
        int floor = currentImeBottom > 0 ? Theme.dp(ctx, 140) : Theme.dp(ctx, 190);
        return Math.max(floor, Math.min(desired, avail));
    }

    LinearLayout openBottomSheet(String title, View trailingAction) {
        return openBottomSheet(title, trailingAction, true);
    }

    LinearLayout openBottomSheet(String title, View trailingAction, boolean animateEntrance) {
        Theme th = host.theme();
        if (animateEntrance) host.hideKeyboard(modalOverlay);
        modalClosing = false;
        modalGen++;
        Spring.cancelAll(modalOverlay);
        modalOverlay.setClickable(true);
        modalOverlay.setPadding(0, 0, 0, currentImeBottom);
        modalOverlay.setBackgroundColor(!th.lightMode ? 0x78000000 : 0x44000000);

        boolean morphInPlace = !animateEntrance && isModalAlive()
            && currentSheetFrame != null && currentSheetFrame.getParent() == modalOverlay
            && currentSheetCard != null;

        if (morphInPlace) {
            Spring.cancelAll(currentSheetFrame);
            modalOverlay.setAlpha(1f);
            animateBackdropBlur(1f);
            currentSheetFrame.setAlpha(1f);
            currentSheetFrame.setScaleX(1f);
            currentSheetFrame.setScaleY(1f);
            currentSheetFrame.setTranslationY(0f);

            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot snap = FlipAnimator.capture(modalOverlay);
            int count = currentSheetCard.getChildCount();
            if (count > 1) {
                currentSheetCard.removeViews(1, count - 1);
            }
            populateSheetHeader(currentSheetHdr, title, trailingAction, th);
            FlipAnimator.play(modalOverlay, snap, FlipAnimator.layoutConfig(8f, dens));
            final FrameLayout frameRef = currentSheetFrame;
            final LinearLayout sheetRef = currentSheetCard;
            final LiquidGlassLensView lensRef = currentSheetLens;
            final View handleRef = currentSheetCard.getChildCount() > 0 ? currentSheetCard.getChildAt(0) : currentSheetHdr;
            frameRef.post(() -> {
                if (lensRef != null) lensRef.requestRefresh();
                GestureHelper.attachSheetDragDismiss(
                    frameRef, handleRef, findFirstScrollView(sheetRef), host.haptics(),
                    new GestureHelper.SheetDragListener() {
                        @Override public void onDragProgress(float openFraction) {
                            modalOverlay.setAlpha(0.3f + 0.7f * openFraction);
                            setBackdropBlurImmediate(openFraction);
                        }
                        @Override public void onSnapBack() {
                            animateBackdropBlur(1f);
                            if (lensRef != null) lensRef.requestRefresh();
                        }
                        @Override public void onDismiss() {
                            closeModal();
                        }
                    });
            });
            return currentSheetCard;
        }

        modalOverlay.removeAllViews();

        FrameLayout sheetWrap = new FrameLayout(ctx);
        sheetWrap.setClickable(true);
        sheetWrap.setElevation(Theme.dp(ctx, 22));

        LiquidGlassLensView sheetLens = new LiquidGlassLensView(ctx);
        sheetLens.setSources(host.getGiBackdropView(), host.getBlurStageView());
        sheetLens.setTranslucentBackdrop(host.isTransparentGlass());
        sheetLens.setOptics(Theme.R_SHEET, Theme.R_SHEET, 16, 16,
            "subtle".equals(host.getGlassMode()) ? Theme.dp(ctx, 10) : Theme.dp(ctx, 16),
            20f, 3.8f,
            Theme.withAlpha(th.GLASS_SHEET, th.lightMode ? 226 : 196), th.BLUE, th.lightMode);
        sheetWrap.addView(sheetLens, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(Color.TRANSPARENT);
        sheet.setPadding(Theme.dp(ctx, 18), Theme.dp(ctx, 10), Theme.dp(ctx, 18),
            Theme.dp(ctx, 18) + (currentImeBottom > 0 ? 0 : host.getInsetBottom()));
        sheetWrap.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headerArea = new LinearLayout(ctx);
        headerArea.setOrientation(LinearLayout.VERTICAL);

        View grabHandle = new View(ctx);
        grabHandle.setBackground(Theme.rect(Theme.withAlpha(th.INK, th.lightMode ? 56 : 68), Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 38), Theme.dp(ctx, 4));
        ghLp.gravity = Gravity.CENTER_HORIZONTAL;
        ghLp.topMargin = Theme.dp(ctx, 2);
        ghLp.bottomMargin = Theme.dp(ctx, 8);
        headerArea.addView(grabHandle, ghLp);

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(0, 0, 0, Theme.dp(ctx, 10));
        FlipAnimator.tag(hdr, "sheet_hdr");
        populateSheetHeader(hdr, title, trailingAction, th);
        headerArea.addView(hdr);
        sheet.addView(headerArea);

        currentSheetFrame = sheetWrap;
        currentSheetLens = sheetLens;
        currentSheetCard = sheet;
        currentSheetHdr = hdr;

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.leftMargin = Theme.dp(ctx, 8);
        lp.rightMargin = Theme.dp(ctx, 8);
        lp.bottomMargin = Theme.dp(ctx, 6);
        modalOverlay.addView(sheetWrap, lp);
        modalOverlay.setVisibility(View.VISIBLE);
        animateBackdropBlur(1f);
        sheetWrap.post(() -> {
            sheetLens.requestRefresh();
            GestureHelper.attachSheetDragDismiss(
                sheetWrap, headerArea, findFirstScrollView(sheet), host.haptics(),
                new GestureHelper.SheetDragListener() {
                    @Override public void onDragProgress(float openFraction) {
                        modalOverlay.setAlpha(0.3f + 0.7f * openFraction);
                        setBackdropBlurImmediate(openFraction);
                    }
                    @Override public void onSnapBack() {
                        animateBackdropBlur(1f);
                        sheetLens.requestRefresh();
                    }
                    @Override public void onDismiss() {
                        closeModal();
                    }
                });
        });

        if (animateEntrance) {
            modalOverlay.setAlpha(0f);
            Spring.springAlpha(modalOverlay, 1f, 700f, 34f, null);
            sheetWrap.setAlpha(0f);
            sheetWrap.setTranslationY(Theme.dp(ctx, 44));
            sheetWrap.setScaleX(0.96f);
            sheetWrap.setScaleY(0.96f);
            Spring.springAlpha(sheetWrap, 1f, 740f, 34f, null);
            Spring.springTranslate(sheetWrap, 0f, 0f, 800f, 34f);
            Spring.springScale(sheetWrap, 1f, 820f, 32f);
        } else {
            modalOverlay.setAlpha(1f);
            sheetWrap.setAlpha(1f);
            sheetWrap.setTranslationY(0f);
            sheetWrap.setScaleX(1f);
            sheetWrap.setScaleY(1f);
        }
        return sheet;
    }

    private void populateSheetHeader(LinearLayout hdr, String title, View trailingAction, Theme th) {
        hdr.removeAllViews();
        if (!sheetBackStack.isEmpty()) {
            FrameLayout backBtn = UiWidgets.framelessIconBtn(ctx, th, "chevron_left", th.MUTED, 18, 44, "Back", v -> {
                host.haptics().tick(v);
                if (!popSheetBack()) closeModal();
            });
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 44), Theme.dp(ctx, 44));
            bLp.leftMargin = -Theme.dp(ctx, 10);
            bLp.rightMargin = Theme.dp(ctx, 2);
            hdr.addView(backBtn, bLp);
        }
        TextView tTv = UiWidgets.boldText(ctx, title, 16f, th.INK);
        tTv.setSingleLine(true);
        tTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        hdr.addView(tTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailingAction != null) {
            if (trailingAction.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) trailingAction.getLayoutParams()).rightMargin =
                    Math.max(((ViewGroup.MarginLayoutParams) trailingAction.getLayoutParams()).rightMargin, Theme.dp(ctx, 4));
                hdr.addView(trailingAction);
            } else {
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tLp.rightMargin = Theme.dp(ctx, 4);
                hdr.addView(trailingAction, tLp);
            }
        }

        FrameLayout closeBtn = UiWidgets.framelessIconBtn(ctx, th, "close", th.MUTED, 16, 44, "Close", v -> {
            host.haptics().tick(v);
            closeModal();
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 44), Theme.dp(ctx, 44));
        cLp.rightMargin = -Theme.dp(ctx, 8);
        hdr.addView(closeBtn, cLp);
    }

    // --------------------------------------------------------- USAGE METER ----

    void showUsageSheet(final Models.TranscriptPayload currentChat, final Models.UsageSummary initialUsage) {
        final Theme th = host.theme();
        final FrameLayout[] refHolder = new FrameLayout[1];
        refHolder[0] = UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 16, 42, "Refresh usage", v -> {
            host.haptics().tick(v);
            v.setRotation(0f);
            Spring.springRotation(v, 360f, 520f, 28f);
            showUsageSheet(currentChat, null);
        });
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Usage & Credits", refHolder[0], !morph);
        final int gen = modalGen;

        ScrollView sv = makeSheetScroll(540);
        sheet.addView(sv);

        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        // Live Credits & Account Quotas FIRST (most actionable at a glance!)
        final LinearLayout limitsHolder = new LinearLayout(ctx);
        limitsHolder.setOrientation(LinearLayout.VERTICAL);
        body.addView(limitsHolder);

        // Current Chat Context Window right below live quotas
        if (currentChat != null && currentChat.context != null) {
            Models.ContextInfo cx = currentChat.context;
            body.addView(sectionHeader("This chat \u00b7 Context"));
            LinearLayout card = makeCardBox();
            body.addView(card);

            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            String mLabel = Models.formatModelHuman(cx.activeModel);
            top.addView(UiWidgets.boldText(ctx, mLabel, 13.5f, th.INK),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            String pctStr = String.format(Locale.US, "%.1f%%", cx.contextPct);
            int pctColor = cx.contextPct >= 90 ? th.RED : (cx.contextPct >= 75 ? th.AMBER : th.BLUE_TEXT);
            TextView pctTv = UiWidgets.boldText(ctx, pctStr, 13.5f, pctColor);
            pctTv.setFontFeatureSettings("tnum");
            top.addView(pctTv);
            card.addView(top);

            String ratio = Models.formatTokensCompact(cx.contextUsedTokens)
                + " / " + Models.formatTokensCompact(cx.contextLimitTokens) + " tokens";
            TextView rTv = UiWidgets.text(ctx, ratio, 12f, th.MUTED, false);
            rTv.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 7));
            card.addView(rTv);

            View bar = UiWidgets.buildContextMeterBar(ctx, th, cx.contextPct);
            card.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 3)));

            card.addView(statSpacer());
            long chatIn = cx.inputTokens;
            long chatCache = cx.cacheReadTokens;
            long cacheDenom = chatIn + chatCache;
            String cachePct = cacheDenom > 0 ? String.format(Locale.US, " (%.0f%% cached)", (chatCache * 100.0) / cacheDenom) : "";
            card.addView(diagLine("Latest Turn", Models.formatTokensCompact(chatIn) + " in \u00b7 "
                + Models.formatTokensCompact(cx.outputTokens) + " out" + cachePct));
            card.addView(diagLine("Chat Total",
                Models.formatTokensCompact(cx.cumulativeInputTokens + cx.cumulativeOutputTokens)
                    + " tok \u00b7 " + cx.turnCount + " turns"));
        }

        final LinearLayout globalHolder = new LinearLayout(ctx);
        globalHolder.setOrientation(LinearLayout.VERTICAL);
        body.addView(globalHolder);

        final AtomicReference<List<ProviderLimits.Account>> limitsState = new AtomicReference<>();
        final String[] limitsErrState = new String[]{null};
        final Models.UsageSummary[] usageState = new Models.UsageSummary[]{initialUsage};

        final Runnable[] renderLimitsBox = new Runnable[1];
        final Runnable refreshUsageNow = () -> host.loadUsageSummary((usage, error) -> {
            if (!isModalAlive(gen)) return;
            if (usage != null) {
                usageState[0] = usage;
                if (limitsState.get() != null || limitsErrState[0] != null) {
                    renderLimitsBox[0].run();
                }
            }
            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot snap = FlipAnimator.capture(globalHolder);
            globalHolder.removeAllViews();
            if (usage != null) {
                populateUsageSummary(globalHolder, usage, currentChat);
            } else if (error != null && initialUsage == null) {
                globalHolder.addView(errorState("Failed to load usage telemetry: " + error, () -> showUsageSheet(currentChat, null)));
            } else if (initialUsage != null) {
                populateUsageSummary(globalHolder, initialUsage, currentChat);
            }
            FlipAnimator.play(globalHolder, snap, FlipAnimator.listConfig(10f, dens));
        });

        renderLimitsBox[0] = () -> {
            if (!isModalAlive(gen)) return;
            float dens = ctx.getResources().getDisplayMetrics().density;
            FlipAnimator.Snapshot snap = FlipAnimator.capture(limitsHolder);
            limitsHolder.removeAllViews();
            if (limitsState.get() == null && limitsErrState[0] == null) {
                limitsHolder.addView(loadingState("Checking Codex, Claude & Gemini account limits\u2026"));
            } else {
                populateProviderLimitsSection(limitsHolder, limitsState.get(), limitsErrState[0], usageState[0], () -> {
                    host.haptics().tick(limitsHolder);
                    float d = ctx.getResources().getDisplayMetrics().density;
                    FlipAnimator.Snapshot s2 = FlipAnimator.capture(limitsHolder);
                    limitsHolder.removeAllViews();
                    limitsHolder.addView(loadingState("Probing live Antigravity, Codex & Claude limits\u2026"));
                    FlipAnimator.play(limitsHolder, s2, FlipAnimator.listConfig(10f, d));
                    host.probeProviderLimits((accs2, err2) -> {
                        if (!isModalAlive(gen)) return;
                        limitsState.set(accs2);
                        limitsErrState[0] = err2;
                        renderLimitsBox[0].run();
                        refreshUsageNow.run();
                    });
                });
            }
            FlipAnimator.play(limitsHolder, snap, FlipAnimator.listConfig(10f, dens));
        };

        renderLimitsBox[0].run();
        host.loadProviderLimits((accounts, err) -> {
            if (!isModalAlive(gen)) return;
            limitsState.set(accounts);
            limitsErrState[0] = err;
            renderLimitsBox[0].run();
        });

        if (initialUsage != null) {
            populateUsageSummary(globalHolder, initialUsage, currentChat);
        } else {
            globalHolder.addView(loadingState("Measuring 5h / 7d local telemetry across providers\u2026"));
        }
        refreshUsageNow.run();
    }

    private static String formatResetCountdown(Instant now, Instant reset) {
        long mins = Math.max(1L, Duration.between(now, reset).toMinutes());
        if (mins >= 1440) return (mins / 1440) + "d " + ((mins % 1440) / 60) + "h";
        if (mins >= 60) return (mins / 60) + "h " + (mins % 60) + "m";
        return mins + "m";
    }

    private Models.ProviderUsageEntry findProviderUsage(Models.UsageSummary usage, String accountId) {
        if (usage == null || usage.byProvider == null) return null;
        String match = "claude-code".equals(accountId) ? "claude" : accountId;
        for (Models.ProviderUsageEntry pe : usage.byProvider) {
            if (match.equalsIgnoreCase(pe.id) || accountId.equalsIgnoreCase(pe.id)) {
                return pe;
            }
        }
        return null;
    }

    private void populateProviderLimitsSection(LinearLayout target, List<ProviderLimits.Account> accounts, String error,
                                               Models.UsageSummary usage, final Runnable onProbeClick) {
        final Theme th = host.theme();
        LinearLayout hdrBar = new LinearLayout(ctx);
        hdrBar.setOrientation(LinearLayout.HORIZONTAL);
        hdrBar.setGravity(Gravity.CENTER_VERTICAL);
        hdrBar.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 8));
        hdrBar.addView(UiWidgets.boldText(ctx, "AI CREDITS & ACCOUNT QUOTAS", 11f, th.FAINT),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (onProbeClick != null) {
            TextView refBtn = UiWidgets.text(ctx, "Check Live", 11f, th.BLUE_TEXT, true);
            refBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 4), Theme.dp(ctx, 10), Theme.dp(ctx, 4));
            refBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 99)));
            Spring.attachPressSpring(refBtn, 0.94f);
            refBtn.setOnClickListener(v -> onProbeClick.run());
            hdrBar.addView(refBtn);
        }
        target.addView(hdrBar);

        if (error != null && !error.isEmpty() && (accounts == null || accounts.isEmpty())) {
            target.addView(UiWidgets.text(ctx, "Limits unavailable: " + error, 12f, th.FAINT, false));
            return;
        }
        if (accounts == null || accounts.isEmpty()) {
            target.addView(UiWidgets.text(ctx, "No provider quota windows reported yet.", 12f, th.FAINT, false));
            return;
        }
        Instant now = Instant.now();
        long budget = host.getUsageBudgetTokens();
        for (int i = 0; i < accounts.size(); i++) {
            ProviderLimits.Account acc = accounts.get(i);
            Models.ProviderUsageEntry provStats = findProviderUsage(usage, acc.id);

            LinearLayout card = makeCardBox();
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            if (i > 0) lp.topMargin = Theme.dp(ctx, 8);
            target.addView(card);

            LinearLayout hdr = new LinearLayout(ctx);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            hdr.setGravity(Gravity.CENTER_VERTICAL);
            hdr.addView(UiWidgets.buildProviderChip(ctx, th, acc.id, false));
            if (!acc.plan.isEmpty()) {
                TextView planTv = UiWidgets.text(ctx, " \u00b7 " + acc.plan, 11f, th.MUTED, true);
                planTv.setSingleLine(true);
                planTv.setEllipsize(TextUtils.TruncateAt.END);
                hdr.addView(planTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                hdr.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            }

            boolean isGeminiLocal = "gemini".equals(acc.id) && acc.windows.isEmpty();
            boolean isOk = "ok".equals(acc.status) || "partial".equals(acc.status);
            int stCol = isOk ? th.GREEN : ("stale".equals(acc.status) ? th.AMBER : (isGeminiLocal ? th.BLUE_TEXT : th.FAINT));
            int stBg = isOk ? th.GREEN_BG : ("stale".equals(acc.status) ? th.AMBER_BG : (isGeminiLocal ? th.BLUE_SUBTLE : th.CHIP_BG));
            String stLabel;
            if ("auth_required".equals(acc.status)) stLabel = "Sign in";
            else if ("ok".equals(acc.status)) stLabel = "Live";
            else if ("partial".equals(acc.status)) stLabel = "Partial";
            else if ("stale".equals(acc.status)) {
                String ago = acc.observed != null ? Models.formatIsoRelativeShort(acc.observed.toString()) : "";
                stLabel = ago.isEmpty() ? "Cached" : ("Cached " + ago);
            } else if (isGeminiLocal) {
                stLabel = "Local Load";
            } else if ("claude-code".equals(acc.id) && acc.windows.isEmpty()) {
                stLabel = "Tap Check Live";
            } else {
                stLabel = acc.status.toUpperCase(Locale.US);
            }
            TextView stTv = UiWidgets.boldText(ctx, stLabel, 10.5f, stCol);
            hdr.addView(stTv);
            card.addView(hdr);

            // Structured AI Credits Hero Block (Google AI Credits, Codex Credits, Claude Extra Usage)
            if (acc.credits != null && acc.credits.available) {
                LinearLayout crWrap = new LinearLayout(ctx);
                crWrap.setOrientation(LinearLayout.VERTICAL);
                crWrap.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 8), Theme.dp(ctx, 10), Theme.dp(ctx, 8));
                crWrap.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
                LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                crLp.topMargin = Theme.dp(ctx, 8);

                LinearLayout crTop = new LinearLayout(ctx);
                crTop.setOrientation(LinearLayout.HORIZONTAL);
                crTop.setGravity(Gravity.CENTER_VERTICAL);
                String crLabel = !acc.credits.primaryLabel.isEmpty() ? acc.credits.primaryLabel : "AI Credits";
                crTop.addView(UiWidgets.text(ctx, crLabel, 11.5f, th.MUTED, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                String bigVal;
                int valCol = th.INK;
                if (acc.credits.unlimited) {
                    bigVal = "Unlimited";
                    valCol = th.GREEN;
                } else if ("claude-code".equals(acc.id)) {
                    if (acc.credits.primaryBalance != null) {
                        bigVal = Models.formatUsdCompact(acc.credits.primaryBalance) + " left";
                        valCol = th.GREEN;
                    } else if (acc.credits.isUsingOverage) {
                        bigVal = "Using Overage";
                        valCol = th.AMBER;
                    } else if (acc.credits.overageAllowed) {
                        bigVal = "Enabled";
                        valCol = th.GREEN;
                    } else {
                        bigVal = "Overage Off";
                        valCol = th.FAINT;
                    }
                } else if (acc.credits.primaryBalance != null) {
                    bigVal = Models.formatCreditsNumber(acc.credits.primaryBalance) + " cr";
                    valCol = acc.credits.primaryBalance <= 100 ? th.AMBER : th.INK;
                } else {
                    bigVal = "Active";
                }
                TextView bigTv = UiWidgets.boldText(ctx, bigVal, 17f, valCol);
                bigTv.setFontFeatureSettings("tnum");
                crTop.addView(bigTv);
                crWrap.addView(crTop);

                StringBuilder crSub = new StringBuilder();
                if (acc.credits.promptCredits != null) {
                    crSub.append(Models.formatCreditsNumber(acc.credits.promptCredits));
                    if (acc.credits.monthlyPromptCredits != null) {
                        crSub.append(" / ").append(Models.formatTokensCompact(Math.round(acc.credits.monthlyPromptCredits)));
                    }
                    crSub.append(" prompt");
                }
                if (acc.credits.flowCredits != null) {
                    if (crSub.length() > 0) crSub.append(" \u00b7 ");
                    crSub.append(Models.formatCreditsNumber(acc.credits.flowCredits));
                    if (acc.credits.monthlyFlowCredits != null) {
                        crSub.append(" / ").append(Models.formatTokensCompact(Math.round(acc.credits.monthlyFlowCredits)));
                    }
                    crSub.append(" flow");
                }
                if ("codex".equals(acc.id) && !acc.credits.unlimited && !acc.credits.hasCredits) {
                    if (crSub.length() > 0) crSub.append(" \u00b7 ");
                    crSub.append("Included in subscription quota");
                }
                if ("claude-code".equals(acc.id) && acc.credits.usedCredits != null && acc.credits.monthlyLimit != null) {
                    if (crSub.length() > 0) crSub.append(" \u00b7 ");
                    crSub.append(Models.formatUsdCompact(acc.credits.usedCredits)).append(" / ")
                        .append(Models.formatUsdCompact(acc.credits.monthlyLimit)).append(" used");
                }
                String burnKey = "claude-code".equals(acc.id) ? "claude" : acc.id;
                Models.CreditBurnEntry burn = usage != null ? usage.creditBurn.get(burnKey) : null;
                if (burn != null && burn.spent24h > 0) {
                    if (crSub.length() > 0) crSub.append(" \u00b7 ");
                    crSub.append("-").append(Models.formatCreditsNumber(burn.spent24h)).append(" today");
                    if (burn.runwayHours != null && burn.runwayHours > 0 && burn.runwayHours < 720) {
                        crSub.append(String.format(Locale.US, " (~%.0fh left)", burn.runwayHours));
                    }
                }
                if (crSub.length() > 0) {
                    TextView subTv = UiWidgets.text(ctx, crSub.toString(), 10.5f, th.FAINT, false);
                    subTv.setPadding(0, Theme.dp(ctx, 3), 0, 0);
                    crWrap.addView(subTv);
                }
                card.addView(crWrap, crLp);
            }

            if (!acc.windows.isEmpty()) {
                for (ProviderLimits.Window w : acc.windows) {
                    Double usedVal = w.usedForMeter();
                    double usedPct = usedVal != null ? usedVal : 0.0;
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(0, Theme.dp(ctx, 8), 0, Theme.dp(ctx, 2));

                    LinearLayout rowTop = new LinearLayout(ctx);
                    rowTop.setOrientation(LinearLayout.HORIZONTAL);
                    rowTop.addView(UiWidgets.text(ctx, w.label, 12.5f, th.INK, true),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    int pCol = usedPct >= 90 ? th.RED : (usedPct >= 75 ? th.AMBER : th.BLUE_TEXT);
                    String pctFmt = Math.abs(usedPct - Math.rint(usedPct)) < 0.05 ? "%.0f%% used" : "%.1f%% used";
                    TextView pctTv = UiWidgets.boldText(ctx, String.format(Locale.US, pctFmt, usedPct), 12f, pCol);
                    pctTv.setFontFeatureSettings("tnum");
                    rowTop.addView(pctTv);
                    row.addView(rowTop);

                    View bar = UiWidgets.buildContextMeterBar(ctx, th, usedPct);
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 3));
                    bLp.topMargin = Theme.dp(ctx, 4);
                    row.addView(bar, bLp);

                    if (w.reset != null && w.reset.isAfter(now)) {
                        TextView rTv = UiWidgets.text(ctx, "Resets in " + formatResetCountdown(now, w.reset),
                            10.5f, th.FAINT, false);
                        rTv.setPadding(0, Theme.dp(ctx, 3), 0, 0);
                        row.addView(rTv);
                    }
                    card.addView(row);
                }
            } else {
                String msg = !acc.note.isEmpty() ? acc.note
                    : ("auth_required".equals(acc.status)
                        ? "Sign in on PC CLI to enable quota reporting."
                        : ("claude-code".equals(acc.id)
                            ? "Tap Check Live or send a Claude message to pull 5h & 7d rate limits."
                            : "Antigravity CLI hides account %; check /usage on desktop or 5h token load below."));
                TextView emptyTv = UiWidgets.text(ctx, msg, 11.5f, th.FAINT, false);
                emptyTv.setPadding(0, Theme.dp(ctx, 6), 0, 0);
                card.addView(emptyTv);
                if (isGeminiLocal && provStats != null && budget > 0) {
                    double bp = Math.min(100.0, (provStats.window5h.totalTokens * 100.0) / budget);
                    LinearLayout bRow = new LinearLayout(ctx);
                    bRow.setOrientation(LinearLayout.HORIZONTAL);
                    bRow.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 2));
                    bRow.addView(UiWidgets.text(ctx, "5h Token Budget", 11.5f, th.MUTED, true),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    bRow.addView(UiWidgets.boldText(ctx,
                        Models.formatTokensCompact(provStats.window5h.totalTokens) + " / "
                            + Models.formatTokensCompact(budget) + String.format(Locale.US, " (%.0f%%)", bp),
                        11.5f, th.BLUE_TEXT));
                    card.addView(bRow);
                    View bBar = UiWidgets.buildContextMeterBar(ctx, th, bp);
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 4));
                    bLp.topMargin = Theme.dp(ctx, 3);
                    card.addView(bBar, bLp);
                }
            }

            if (provStats != null) {
                card.addView(statSpacer());
                LinearLayout actRow = new LinearLayout(ctx);
                actRow.setOrientation(LinearLayout.HORIZONTAL);
                String s24 = provStats.window24h.estCostUsd >= 0.005
                    ? ("24h: " + Models.formatUsdCompact(provStats.window24h.estCostUsd) + " \u00b7 " + Models.formatTokensCompact(provStats.window24h.totalTokens))
                    : ("5h: " + Models.formatTokensCompact(provStats.window5h.totalTokens) + " (" + provStats.window5h.turns + "t)");
                String s7d = "7d: " + Models.formatTokensCompact(provStats.window7d.totalTokens)
                    + (provStats.window7d.estCostUsd >= 0.01 ? (" \u00b7 " + Models.formatUsdCompact(provStats.window7d.estCostUsd)) : "");
                actRow.addView(UiWidgets.text(ctx, s24, 11f, th.MUTED, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                actRow.addView(UiWidgets.text(ctx, s7d, 11f, th.MUTED, false));
                card.addView(actRow);
                if (!provStats.window7d.byModel.isEmpty()) {
                    Models.ModelUsageRow topM = provStats.window7d.byModel.get(0);
                    String cacheNote = provStats.window7d.cacheHitPct >= 5
                        ? String.format(Locale.US, " \u00b7 %.0f%% cache hit", provStats.window7d.cacheHitPct) : "";
                    String topModelLine = "Top (7d): " + Models.formatModelHuman(topM.model)
                        + " \u00b7 " + Models.formatTokensCompact(topM.totalTokens) + cacheNote;
                    TextView tmTv = UiWidgets.text(ctx, topModelLine, 10.5f, th.FAINT, false);
                    tmTv.setPadding(0, Theme.dp(ctx, 2), 0, 0);
                    card.addView(tmTv);
                }
            }

            if ("gemini".equals(acc.id)) {
                List<ProviderLimits.BankedReset> banked = host.api().getLastGeminiBankedResets();
                if (!banked.isEmpty()) {
                    card.addView(statSpacer());
                    for (final ProviderLimits.BankedReset br : banked) {
                        LinearLayout bRow = new LinearLayout(ctx);
                        bRow.setOrientation(LinearLayout.HORIZONTAL);
                        bRow.setGravity(Gravity.CENTER_VERTICAL);
                        bRow.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 2));
                        LinearLayout bCol = new LinearLayout(ctx);
                        bCol.setOrientation(LinearLayout.VERTICAL);
                        bCol.addView(UiWidgets.boldText(ctx,
                            br.displayLabel.isEmpty() ? "Banked Quota Reset" : br.displayLabel, 11.5f, th.INK));
                        String sub = br.claimable
                            ? ("Available resets: " + Math.max(1, br.remainingCount))
                            : (!br.ineligibleReason.isEmpty() ? br.ineligibleReason : "Not currently eligible");
                        bCol.addView(UiWidgets.text(ctx, sub, 10.5f, th.FAINT, false));
                        bRow.addView(bCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                        if (br.claimable) {
                            TextView claimBtn = UiWidgets.boldText(ctx, "Claim", 11.5f, th.BLUE_TEXT);
                            claimBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 10), Theme.dp(ctx, 5));
                            claimBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                            Spring.attachPressSpring(claimBtn, 0.94f);
                            claimBtn.setOnClickListener(v -> {
                                host.haptics().confirm(v);
                                claimBtn.setEnabled(false);
                                claimBtn.setText("Claiming\u2026");
                                final int claimGen = modalGen;
                                host.onClaimBankedReset(br.resetId, (accountsOut, err) -> {
                                    if (!isModalAlive(claimGen)) return;
                                    if (err != null) {
                                        Toast.makeText(ctx, err, Toast.LENGTH_LONG).show();
                                        claimBtn.setEnabled(true);
                                        claimBtn.setText("Claim Reset");
                                    } else {
                                        Toast.makeText(ctx, "Quota reset claimed", Toast.LENGTH_SHORT).show();
                                        host.onOpenUsageSheet();
                                    }
                                });
                            });
                            bRow.addView(claimBtn);
                        }
                        card.addView(bRow);
                    }
                }
            }
        }
    }

    private void populateUsageSummary(final LinearLayout target, final Models.UsageSummary usage,
                                      final Models.TranscriptPayload currentChat) {
        final Theme th = host.theme();
        TextView hdr0 = sectionHeader("Spend & cache savings");
        FlipAnimator.tag(hdr0, "usg:hdr");
        target.addView(hdr0);

        // 3-column borderless spend & cache efficiency hero row
        LinearLayout kpiRow = new LinearLayout(ctx);
        kpiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams kpLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kpLp.bottomMargin = Theme.dp(ctx, 10);
        String todayUsd = Models.formatUsdCompact(usage.window24h.estCostUsd);
        String w7Usd = Models.formatUsdCompact(usage.window7d.estCostUsd);
        String savedUsd = Models.formatUsdCompact(usage.window7d.cacheSavingsUsd);
        kpiRow.addView(makeKpiTile("24h Est.", todayUsd,
            Models.formatTokensCompact(usage.window24h.totalTokens) + " tok", th.INK),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout k2 = makeKpiTile("7-Day Est.", w7Usd,
            Models.formatTokensCompact(usage.window7d.totalTokens) + " tok", th.BLUE_TEXT);
        LinearLayout.LayoutParams k2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        k2Lp.leftMargin = Theme.dp(ctx, 7);
        kpiRow.addView(k2, k2Lp);
        LinearLayout k3 = makeKpiTile("Cache Saved", savedUsd,
            String.format(Locale.US, "%.0f%% hit (7d)", usage.window7d.cacheHitPct), th.GREEN);
        LinearLayout.LayoutParams k3Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        k3Lp.leftMargin = Theme.dp(ctx, 7);
        kpiRow.addView(k3, k3Lp);
        target.addView(kpiRow, kpLp);

        // Top-draining chats across Gemini, Codex & Claude (7d)
        if (!usage.topConversations.isEmpty()) {
            LinearLayout topCard = makeCardBox();
            LinearLayout.LayoutParams tcLp = (LinearLayout.LayoutParams) topCard.getLayoutParams();
            tcLp.bottomMargin = Theme.dp(ctx, 10);
            topCard.addView(UiWidgets.boldText(ctx, "Top Usage Chats (7d)", 12.5f, th.INK));
            int cap = Math.min(5, usage.topConversations.size());
            List<Models.ConversationItem> knownConvs = host.getConversations();
            for (int i = 0; i < cap; i++) {
                Models.TopConversationSpend tc = usage.topConversations.get(i);
                String dispTitle = tc.label;
                Models.ConversationItem matchedConv = null;
                if (knownConvs != null) {
                    for (Models.ConversationItem ci : knownConvs) {
                        if (ci.id.equals(tc.id) || (tc.id.startsWith("codex:") && ci.id.endsWith(tc.id.substring(6)))
                                || (tc.id.startsWith("claude:") && ci.id.endsWith(tc.id.substring(7)))) {
                            dispTitle = ci.displayTitle();
                            matchedConv = ci;
                            break;
                        }
                    }
                }
                final Models.ConversationItem targetConv = matchedConv;
                LinearLayout r = new LinearLayout(ctx);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 7), Theme.dp(ctx, 4), Theme.dp(ctx, 7));
                if (targetConv != null) {
                    r.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    r.setClickable(true);
                    Spring.attachPressSpring(r, 0.985f);
                    r.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        closeModal();
                        host.onSelectConversation(targetConv);
                    });
                }
                String pIc = "codex".equals(tc.provider) ? "codex" : ("claude".equals(tc.provider) ? "claude" : "gemini");
                int pCol = "codex".equals(tc.provider) ? th.GREEN : ("claude".equals(tc.provider) ? th.AMBER : th.BLUE_TEXT);
                ImageView pi = new ImageView(ctx);
                pi.setImageDrawable(new AgIcons(pIc, pCol).size(Theme.dp(ctx, 12)));
                r.addView(pi, new LinearLayout.LayoutParams(Theme.dp(ctx, 12), Theme.dp(ctx, 12)));
                TextView tTv = UiWidgets.text(ctx, dispTitle, 12f, th.INK, false);
                tTv.setSingleLine(true);
                tTv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tLp.leftMargin = Theme.dp(ctx, 7);
                tLp.rightMargin = Theme.dp(ctx, 8);
                r.addView(tTv, tLp);
                TextView vTv = UiWidgets.text(ctx,
                    Models.formatTokensCompact(tc.tokens) + " \u00b7 " + Models.formatUsdCompact(tc.estCostUsd),
                    11f, th.MUTED, false);
                vTv.setFontFeatureSettings("tnum");
                r.addView(vTv);
                if (targetConv != null) {
                    ImageView chev = new ImageView(ctx);
                    chev.setImageDrawable(new AgIcons("chevron_right", th.FAINT).size(Theme.dp(ctx, 12)));
                    LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 12), Theme.dp(ctx, 12));
                    chLp.leftMargin = Theme.dp(ctx, 4);
                    r.addView(chev, chLp);
                }
                topCard.addView(r);
            }
            target.addView(topCard);
        }

        TextView disc = UiWidgets.text(ctx,
            "Combined across Gemini, Codex & Claude Code ("
                + usage.conversationCount + " chats, " + usage.runningCount + " active).",
            11.5f, th.FAINT, false);
        disc.setPadding(0, 0, 0, Theme.dp(ctx, 8));
        FlipAnimator.tag(disc, "usg:disc");
        target.addView(disc);

        // 5-hour window card with optional user alert budget bar
        LinearLayout w5Card = makeCardBox();
        FlipAnimator.tag(w5Card, "usg:w5");
        target.addView(w5Card);
        long budget = host.getUsageBudgetTokens();
        LinearLayout w5Top = new LinearLayout(ctx);
        w5Top.setOrientation(LinearLayout.HORIZONTAL);
        w5Top.addView(UiWidgets.boldText(ctx, "5-Hour Window", 13.5f, th.INK),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String w5Right = Models.formatTokensCompact(usage.window5h.totalTokens) + " tokens";
        if (budget > 0) {
            double bp = Math.min(999.0, (usage.window5h.totalTokens * 100.0) / budget);
            w5Right = Models.formatTokensCompact(usage.window5h.totalTokens) + " / "
                + Models.formatTokensCompact(budget) + String.format(Locale.US, " (%.0f%%)", bp);
        }
        w5Top.addView(UiWidgets.boldText(ctx, w5Right, 12.5f, th.BLUE_TEXT));
        w5Card.addView(w5Top);

        if (budget > 0) {
            double bp = Math.min(100.0, (usage.window5h.totalTokens * 100.0) / budget);
            View b = UiWidgets.buildContextMeterBar(ctx, th, bp);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 5));
            bLp.topMargin = Theme.dp(ctx, 7);
            bLp.bottomMargin = Theme.dp(ctx, 7);
            w5Card.addView(b, bLp);
        } else {
            w5Card.addView(statSpacer());
        }
        w5Card.addView(diagLine("Responses / Turns", usage.window5h.responses + " responses \u00b7 " + usage.window5h.turns + " turns"));
        w5Card.addView(diagLine("Uncached Input", Models.formatTokensCompact(usage.window5h.inputTokens)));
        w5Card.addView(diagLine("Cache Read", Models.formatTokensCompact(usage.window5h.cacheReadTokens)));
        w5Card.addView(diagLine("Output", Models.formatTokensCompact(usage.window5h.outputTokens)));
        addModelBreakdownRows(w5Card, usage.window5h);

        // 7-day window card
        LinearLayout w7Card = makeCardBox();
        FlipAnimator.tag(w7Card, "usg:w7");
        LinearLayout.LayoutParams w7Lp = (LinearLayout.LayoutParams) w7Card.getLayoutParams();
        w7Lp.topMargin = Theme.dp(ctx, 10);
        target.addView(w7Card);

        LinearLayout w7Top = new LinearLayout(ctx);
        w7Top.setOrientation(LinearLayout.HORIZONTAL);
        w7Top.addView(UiWidgets.boldText(ctx, "7-Day Window", 13.5f, th.INK),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        w7Top.addView(UiWidgets.boldText(ctx,
            Models.formatTokensCompact(usage.window7d.totalTokens) + " tokens", 12.5f, th.GREEN));
        w7Card.addView(w7Top);
        w7Card.addView(statSpacer());
        w7Card.addView(diagLine("Responses / Turns", usage.window7d.responses + " responses \u00b7 " + usage.window7d.turns + " turns"));
        w7Card.addView(diagLine("All-Time Tracked", Models.formatTokensCompact(usage.allTime.totalTokens) + " tokens"));
        addModelBreakdownRows(w7Card, usage.window7d);

        // Alert threshold chip bar (in-place FLIP update, scrollable on narrow screens!)
        TextView thHdr = sectionHeader("5h Alert Threshold");
        FlipAnimator.tag(thHdr, "usg:thhdr");
        target.addView(thHdr);
        HorizontalScrollView chipsHsv = new HorizontalScrollView(ctx);
        chipsHsv.setHorizontalScrollBarEnabled(false);
        chipsHsv.setHorizontalFadingEdgeEnabled(true);
        chipsHsv.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        FlipAnimator.tag(chips, "usg:chips");
        long[] vals = {0L, 5_000_000L, 20_000_000L, 50_000_000L, 100_000_000L};
        String[] labels = {"Off", "5M", "20M", "50M", "100M"};
        for (int i = 0; i < vals.length; i++) {
            final long val = vals[i];
            boolean sel = budget == val;
            TextView ch = UiWidgets.text(ctx, labels[i], 12f, sel ? th.ON_BLUE : th.MUTED, sel);
            ch.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 7), Theme.dp(ctx, 12), Theme.dp(ctx, 7));
            ch.setBackground(Theme.rect(sel ? th.BLUE : th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = Theme.dp(ctx, 6);
            ch.setLayoutParams(cLp);
            Spring.attachPressSpring(ch, 0.94f);
            ch.setOnClickListener(v -> {
                host.haptics().tick(v);
                host.setUsageBudgetTokens(val);
                float dens = ctx.getResources().getDisplayMetrics().density;
                FlipAnimator.Snapshot snap = FlipAnimator.capture(target);
                target.removeAllViews();
                populateUsageSummary(target, usage, currentChat);
                FlipAnimator.play(target, snap, FlipAnimator.layoutConfig(6f, dens));
            });
            chips.addView(ch);
        }
        chipsHsv.addView(chips);
        target.addView(chipsHsv);
    }

    private void addModelBreakdownRows(LinearLayout card, Models.UsageWindow win) {
        if (win.byModel.isEmpty()) return;
        Theme th = host.theme();
        card.addView(UiWidgets.hairline(ctx, th, 0));
        TextView hdr = UiWidgets.text(ctx, "By Model", 11.5f, th.FAINT, true);
        hdr.setPadding(0, Theme.dp(ctx, 6), 0, Theme.dp(ctx, 4));
        card.addView(hdr);

        long maxTok = Math.max(1L, win.totalTokens);
        int limit = Math.min(6, win.byModel.size());
        for (int i = 0; i < limit; i++) {
            Models.ModelUsageRow mr = win.byModel.get(i);
            LinearLayout r = new LinearLayout(ctx);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 5));

            LinearLayout rowTop = new LinearLayout(ctx);
            rowTop.setOrientation(LinearLayout.HORIZONTAL);
            rowTop.addView(UiWidgets.text(ctx, Models.formatModelHuman(mr.model), 12f, th.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            rowTop.addView(UiWidgets.text(ctx,
                Models.formatTokensCompact(mr.totalTokens) + " (" + mr.responses + ")", 11.5f, th.MUTED, false));
            r.addView(rowTop);

            double pct = Math.min(100.0, (mr.totalTokens * 100.0) / maxTok);
            View b = UiWidgets.buildContextMeterBar(ctx, th, pct);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 3));
            bLp.topMargin = Theme.dp(ctx, 3);
            r.addView(b, bLp);
            card.addView(r);
        }
    }

    // ------------------------------------------------------- OVERVIEW PANEL ----

    void showOverviewPanel(final Models.TranscriptPayload payload) {
        if (payload == null) return;
        Theme th = host.theme();
        final String convId = payload.conversation != null ? payload.conversation.id : "";
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Overview", null, !morph);

        ScrollView sv = makeSheetScroll(490);
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        // Launcher rows
        int totAdd = 0, totRem = 0;
        for (Models.FileChangeItem fc : payload.filesChanged) {
            totAdd += fc.added;
            totRem += fc.removed;
        }
        String reviewBadge = payload.filesChanged.isEmpty()
            ? "Check Git & Edits"
            : (payload.filesChanged.size() + " files  +" + totAdd + " -" + totRem);

        body.addView(overviewRow("diff", "Review Changes", reviewBadge,
            payload.filesChanged.isEmpty() ? th.MUTED : th.GREEN, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showOverviewPanel(payload));
                showReviewChangesSheet(convId, payload.filesChanged);
            }));

        body.addView(overviewRow("folder", "Files & Workspace", "Browse", th.MUTED, v -> {
            host.haptics().tick(v);
            pushSheetBack(() -> showOverviewPanel(payload));
            showFilesBrowserSheet(convId);
        }));

        if (!payload.media.isEmpty()) {
            body.addView(overviewRow("image", "Media & Screenshots", payload.media.size() + " items", th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showOverviewPanel(payload));
                showMediaGallerySheet(convId, payload.media);
            }));
        }

        String ctxRight = payload.context != null
            ? (String.format(Locale.US, "%.0f%%  %s", payload.context.contextPct,
                Models.formatTokensCompact(payload.context.contextUsedTokens)))
            : "Meters";
        body.addView(overviewRow("gauge", "Usage & Credits", ctxRight, th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            pushSheetBack(() -> showOverviewPanel(payload));
            showUsageSheet(payload, null);
        }));

        body.addView(overviewRow("search", "Find in Chat", "Search turns", th.MUTED, v -> {
            host.haptics().tick(v);
            closeModal();
            host.onOpenFindInChat();
        }));

        final boolean curFull = host.isFullProgressMode();
        body.addView(overviewRow("workflow", "Progress Timeline",
            curFull ? "Full Stream" : "Compact", curFull ? th.GREEN : th.MUTED, v -> {
                host.haptics().tick(v);
                host.setFullProgressMode(!curFull);
                closeModal();
            }));

        if (payload.conversation != null) {
            body.addView(overviewRow("more", "Manage, Rename & Export", "Actions", th.MUTED, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showOverviewPanel(payload));
                showManageConversationSheet(payload.conversation);
            }));
        }

        // Active Steps / Tasks
        if (!payload.activeSteps.isEmpty()) {
            int done = 0;
            for (Models.StepItem s : payload.activeSteps) {
                if ("done".equals(s.status) || "completed".equals(s.status)) done++;
            }
            body.addView(sectionHeader("Tasks  " + done + "/" + payload.activeSteps.size()));
            for (Models.StepItem s : payload.activeSteps) {
                LinearLayout r = new LinearLayout(ctx);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 6), Theme.dp(ctx, 4), Theme.dp(ctx, 6));
                ImageView iv = new ImageView(ctx);
                iv.setImageDrawable(new AgIcons(UiWidgets.stepIconName(s.status),
                    UiWidgets.stepIconColor(th, s.status)).size(Theme.dp(ctx, 15)));
                r.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15)));
                boolean muted = "done".equals(s.status) || "skipped".equals(s.status);
                TextView stTv = UiWidgets.text(ctx, s.title, 13f, muted ? th.MUTED : th.INK, "in_progress".equals(s.status));
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                stLp.leftMargin = Theme.dp(ctx, 10);
                r.addView(stTv, stLp);
                body.addView(r);
            }
        }

        // Subagents (rich multi-agent live overview)
        if (!payload.subagents.isEmpty()) {
            int liveAgents = 0;
            for (Models.SubagentItem sa : payload.subagents) {
                if ("running".equalsIgnoreCase(sa.derivedState)) liveAgents++;
            }
            String saHdr = liveAgents > 0
                ? ("Subagents  " + liveAgents + " live / " + payload.subagents.size())
                : ("Subagents  " + payload.subagents.size());
            body.addView(sectionHeader(saHdr));
            for (final Models.SubagentItem sa : payload.subagents) {
                String label = !sa.role.isEmpty() ? sa.role : ("Subagent " + sa.id.substring(0, Math.min(8, sa.id.length())));
                boolean saRun = "running".equalsIgnoreCase(sa.derivedState);
                StringBuilder metaLine = new StringBuilder();
                if (!sa.typeName.isEmpty()) metaLine.append(sa.typeName);
                if (!sa.model.isEmpty()) {
                    if (metaLine.length() > 0) metaLine.append(" \u00b7 ");
                    metaLine.append(Models.formatModelHuman(sa.model));
                }
                if (sa.stepCount > 0) {
                    if (metaLine.length() > 0) metaLine.append(" \u00b7 ");
                    metaLine.append(sa.stepCount).append(sa.stepCount == 1 ? " step" : " steps");
                }
                String detail = !sa.activeTool.isEmpty() ? sa.activeTool
                    : (!sa.focus.isEmpty() ? sa.focus
                    : (!sa.replySnippet.isEmpty() ? sa.replySnippet : sa.promptPreview));
                if (detail != null && !detail.isEmpty()) {
                    if (metaLine.length() > 0) metaLine.append(" \u00b7 ");
                    metaLine.append(detail.trim().replaceAll("\\s+", " "));
                }
                String right;
                if (saRun && sa.startedMs > 0L) {
                    int sec = (int) Math.max(0L, (System.currentTimeMillis() - sa.startedMs) / 1000L);
                    right = "LIVE " + Models.formatDuration(sec);
                } else if (saRun) {
                    right = "LIVE";
                } else if (sa.durationSec > 0) {
                    right = "Done \u00b7 " + Models.formatDuration(sa.durationSec);
                } else {
                    right = !sa.status.isEmpty() ? sa.status : sa.derivedState;
                }
                int rColor = saRun ? th.GREEN : ("stopped".equalsIgnoreCase(sa.derivedState) ? th.STOPPED
                    : ("error".equalsIgnoreCase(sa.derivedState) ? th.RED : th.FAINT));

                LinearLayout saRow = new LinearLayout(ctx);
                saRow.setOrientation(LinearLayout.HORIZONTAL);
                saRow.setGravity(Gravity.CENTER_VERTICAL);
                saRow.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 9), Theme.dp(ctx, 8), Theme.dp(ctx, 9));
                saRow.setBackground(Theme.hoverBg(saRun ? Theme.withAlpha(th.GREEN, 16) : Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 9)));
                saRow.setClickable(true);
                Spring.attachPressSpring(saRow, 0.985f);
                saRow.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    String overviewParent = (payload.conversation != null && !payload.conversation.id.isEmpty())
                        ? payload.conversation.id : host.getOpenConvId();
                    pushSheetBack(() -> showOverviewPanel(payload));
                    showSubagentSheet(overviewParent, sa);
                });

                ImageView saIc = new ImageView(ctx);
                saIc.setImageDrawable(new AgIcons("subagent", saRun ? th.GREEN : th.BLUE_TEXT).size(Theme.dp(ctx, 16)));
                saRow.addView(saIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

                LinearLayout saCol = new LinearLayout(ctx);
                saCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                scLp.leftMargin = Theme.dp(ctx, 10);
                scLp.rightMargin = Theme.dp(ctx, 8);
                TextView saTitle = UiWidgets.text(ctx, label, 13f, th.INK, true);
                saTitle.setSingleLine(true);
                saTitle.setEllipsize(TextUtils.TruncateAt.END);
                saCol.addView(saTitle);
                if (metaLine.length() > 0) {
                    TextView saSub = UiWidgets.text(ctx, metaLine.toString(), 11f, saRun ? th.MUTED : th.FAINT, false);
                    saSub.setSingleLine(true);
                    saSub.setEllipsize(TextUtils.TruncateAt.END);
                    saCol.addView(saSub);
                }
                saRow.addView(saCol, scLp);

                TextView rTv = UiWidgets.boldText(ctx, right, 11f, rColor);
                rTv.setFontFeatureSettings("tnum");
                rTv.setSingleLine(true);
                saRow.addView(rTv);
                body.addView(saRow);
            }
        }

        // Background tasks (concrete process mode, exact command, exit code & freshness)
        if (!payload.backgroundTasks.isEmpty()) {
            int liveBg = 0;
            for (Models.BgTaskItem bt : payload.backgroundTasks) {
                if ("RUNNING".equalsIgnoreCase(bt.status) || "DAEMON".equalsIgnoreCase(bt.status) || bt.isDaemon) liveBg++;
            }
            String bgHdr = liveBg > 0
                ? ("Processes & Tasks  " + liveBg + " active / " + payload.backgroundTasks.size())
                : ("Processes & Tasks  " + payload.backgroundTasks.size());
            body.addView(sectionHeader(bgHdr));
            final LinearLayout bgList = new LinearLayout(ctx);
            bgList.setOrientation(LinearLayout.VERTICAL);
            body.addView(bgList);
            final boolean[] bgExpanded = {false};
            final Runnable[] renderBg = new Runnable[1];
            renderBg[0] = () -> {
                bgList.removeAllViews();
                int capBg = bgExpanded[0] ? payload.backgroundTasks.size() : Math.min(10, payload.backgroundTasks.size());
                for (int bi = 0; bi < capBg; bi++) {
                    final Models.BgTaskItem bt = payload.backgroundTasks.get(bi);
                    final String title = !bt.summary.isEmpty() ? bt.summary : (!bt.commandLine.isEmpty() ? bt.commandLine : bt.taskId);
                    boolean isRun = "RUNNING".equalsIgnoreCase(bt.status);
                    boolean isDm = "DAEMON".equalsIgnoreCase(bt.status) || bt.isDaemon;
                    boolean isErr = "ERROR".equalsIgnoreCase(bt.status) || (bt.exitCode != null && bt.exitCode != 0);
                    boolean isStop = "STOPPED".equalsIgnoreCase(bt.status);
                    int c = isRun ? th.GREEN : (isDm ? th.BLUE_TEXT : (isErr ? th.RED : (isStop ? th.STOPPED : th.FAINT)));
                    String statusRight;
                    if (isRun) {
                        String fresh = Models.formatFreshnessAgo(bt.logMtimeMs);
                        statusRight = !fresh.isEmpty() ? ("LIVE \u00b7 " + fresh) : "LIVE \u00b7 Stream";
                    } else if (isDm) {
                        String fresh = Models.formatFreshnessAgo(bt.logMtimeMs);
                        statusRight = !fresh.isEmpty() ? ("DAEMON \u00b7 " + fresh) : "DAEMON";
                    } else if (bt.exitCode != null) {
                        statusRight = "EXIT " + bt.exitCode;
                    } else {
                        statusRight = !bt.status.isEmpty() ? bt.status : "DONE";
                    }

                    LinearLayout btRow = new LinearLayout(ctx);
                    btRow.setOrientation(LinearLayout.HORIZONTAL);
                    btRow.setGravity(Gravity.CENTER_VERTICAL);
                    btRow.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 9), Theme.dp(ctx, 8), Theme.dp(ctx, 9));
                    btRow.setBackground(Theme.hoverBg(isRun ? Theme.withAlpha(th.GREEN, 14) : Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 9)));
                    btRow.setClickable(true);
                    Spring.attachPressSpring(btRow, 0.985f);
                    btRow.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        pushSheetBack(() -> showOverviewPanel(payload));
                        if (bt.taskId != null && !bt.taskId.isEmpty() && !convId.isEmpty()) {
                            showLiveLogDrawerSheet(convId, bt.taskId, title);
                            return;
                        }
                        LinearLayout s = openBottomSheet(title, null, false);
                        ScrollView oSv = makeSheetScroll(380);
                        LinearLayout oBody = new LinearLayout(ctx);
                        oBody.setOrientation(LinearLayout.VERTICAL);
                        String logText = (bt.output != null && !bt.output.isEmpty())
                            ? bt.output : ("Task ID: " + bt.taskId + "\nStatus: " + bt.status + "\nNo output captured yet.");
                        MarkdownRenderer.addCodeBlock(ctx, oBody, "text", logText, th,
                            ctx.getResources().getDisplayMetrics().density, host.haptics());
                        oSv.addView(oBody);
                        s.addView(oSv);
                    });

                    ImageView btIc = new ImageView(ctx);
                    btIc.setImageDrawable(new AgIcons("terminal", c).size(Theme.dp(ctx, 16)));
                    btRow.addView(btIc, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

                    LinearLayout btCol = new LinearLayout(ctx);
                    btCol.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    bcLp.leftMargin = Theme.dp(ctx, 10);
                    bcLp.rightMargin = Theme.dp(ctx, 8);
                    TextView btTitle = UiWidgets.text(ctx, title, 13f, th.INK, true);
                    btTitle.setSingleLine(true);
                    btTitle.setEllipsize(TextUtils.TruncateAt.END);
                    btCol.addView(btTitle);
                    String subLine = !bt.commandLine.isEmpty() && !bt.commandLine.equals(title)
                        ? ("$ " + bt.commandLine)
                        : (!bt.lastOutputLine.isEmpty() ? bt.lastOutputLine : "");
                    if (!subLine.isEmpty()) {
                        TextView btSub = UiWidgets.text(ctx, subLine, 11f, th.FAINT, false);
                        btSub.setTypeface(Typeface.MONOSPACE);
                        btSub.setSingleLine(true);
                        btSub.setEllipsize(TextUtils.TruncateAt.END);
                        btCol.addView(btSub);
                    }
                    btRow.addView(btCol, bcLp);

                    TextView rTv = UiWidgets.boldText(ctx, statusRight, 10.5f, c);
                    rTv.setFontFeatureSettings("tnum");
                    rTv.setSingleLine(true);
                    btRow.addView(rTv);
                    bgList.addView(btRow);
                }
                if (!bgExpanded[0] && payload.backgroundTasks.size() > 10) {
                    TextView moreTv = UiWidgets.boldText(ctx,
                        "Show all " + payload.backgroundTasks.size() + " tasks (+ " + (payload.backgroundTasks.size() - 10) + " more)",
                        12f, th.BLUE_TEXT);
                    moreTv.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8));
                    moreTv.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    moreTv.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        bgExpanded[0] = true;
                        renderBg[0].run();
                    });
                    bgList.addView(moreTv);
                }
            };
            renderBg[0].run();
        }

        // Artifacts
        if (!payload.artifacts.isEmpty()) {
            body.addView(sectionHeader("Artifacts  " + payload.artifacts.size()));
            for (final Models.ArtifactMeta am : payload.artifacts) {
                String ic = "walkthrough".equals(am.kind) ? "book"
                    : ("image".equals(am.kind) ? "image"
                    : ("video".equals(am.kind) ? "video"
                    : ("audio".equals(am.kind) ? "audio" : "doc")));
                String title = (am.title != null && !am.title.isEmpty()) ? am.title : am.name;
                body.addView(overviewRow(ic, title, Models.formatBytesCompact(am.sizeBytes), th.FAINT, v -> {
                    host.haptics().tick(v);
                    pushSheetBack(() -> showOverviewPanel(payload));
                    openArtifactSmart(convId, am);
                }));
            }
        }

        // Extracted links
        if (!payload.links.isEmpty()) {
            body.addView(sectionHeader("Links  " + payload.links.size()));
            final LinearLayout linksList = new LinearLayout(ctx);
            linksList.setOrientation(LinearLayout.VERTICAL);
            body.addView(linksList);
            final boolean[] linksExpanded = {false};
            final Runnable[] renderLinks = new Runnable[1];
            renderLinks[0] = () -> {
                linksList.removeAllViews();
                int capL = linksExpanded[0] ? payload.links.size() : Math.min(10, payload.links.size());
                for (int i = 0; i < capL; i++) {
                    final Models.LinkItem li = payload.links.get(i);
                    String t = (li.title != null && !li.title.isEmpty()) ? li.title : li.url;
                    linksList.addView(overviewRow("link", t, "Open", th.BLUE_TEXT, v -> {
                        host.haptics().tick(v);
                        if (li.url.startsWith("http://") || li.url.startsWith("https://")) {
                            host.onOpenUrl(li.url);
                        } else if (li.url.startsWith("file://") || MarkdownRenderer.looksLikeLocalPath(li.url)) {
                            pushSheetBack(() -> showOverviewPanel(payload));
                            showFilePreviewSheet(convId, MarkdownRenderer.stripFileScheme(li.url), t);
                        } else {
                            UiWidgets.copyText(ctx, li.url);
                        }
                    }));
                }
                if (!linksExpanded[0] && payload.links.size() > 10) {
                    TextView moreL = UiWidgets.boldText(ctx,
                        "Show all " + payload.links.size() + " links (+" + (payload.links.size() - 10) + " more)",
                        12f, th.BLUE_TEXT);
                    moreL.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8), Theme.dp(ctx, 8));
                    moreL.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    moreL.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        linksExpanded[0] = true;
                        renderLinks[0].run();
                    });
                    linksList.addView(moreL);
                }
            };
            renderLinks[0].run();
        }

        if (payload.conversation != null) {
            Models.ConversationItem c = payload.conversation;
            body.addView(UiWidgets.hairline(ctx, th, 0));
            body.addView(sectionHeader("Tools"));
            LinearLayout toolsCard = makeCardBox();
            toolsCard.addView(overviewRow("terminal", "PC Terminal", "Run shell commands directly", th.MUTED, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showOverviewPanel(payload));
                showTerminalSheet(c.cwd != null && !c.cwd.isEmpty() ? c.cwd : host.getSelectedWorkspace());
            }));
            toolsCard.addView(UiWidgets.hairline(ctx, th, 8));
            toolsCard.addView(overviewRow("globe", "Localhost Preview", "View PC dev servers on phone", th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showOverviewPanel(payload));
                showDevPreviewSheet(0);
            }));
            body.addView(toolsCard);

            body.addView(sectionHeader("Session"));
            String projLabel = (c.projectId == null || c.projectId.isEmpty() || "outside-of-project".equalsIgnoreCase(c.projectId))
                ? "General" : c.projectId;
            body.addView(diagLine("Project", projLabel));
            body.addView(diagLine("Status", payload.statusLabel
                + (payload.statusDetail.isEmpty() ? "" : (" \u00b7 " + payload.statusDetail))));
            if (!c.activeModel.isEmpty()) body.addView(diagLine("Model", Models.formatModelHuman(c.activeModel)));
            body.addView(diagLine("ID", c.id));
        }
        FlipAnimator.staggerIn(body, 12, 0f, Theme.dp(ctx, 10), 0.97f);
    }

    private static Models.MediaItem makeMediaItemFromUrl(String convId, String urlOrPath, String title) {
        Models.MediaItem mi = new Models.MediaItem();
        boolean isVid = MarkdownRenderer.looksLikeVideo(urlOrPath);
        boolean isAud = !isVid && MarkdownRenderer.looksLikeAudio(urlOrPath);
        mi.mediaKind = isVid ? "video" : (isAud ? "audio" : "image");
        mi.mimeType = isVid ? "video/mp4" : (isAud ? "audio/mpeg" : "image/png");
        mi.name = title != null && !title.isEmpty() ? title : (isVid ? "Video" : (isAud ? "Audio" : "Image"));
        mi.urlPath = urlOrPath != null ? urlOrPath : "";
        mi.thumbUrlPath = isVid ? MarkdownRenderer.resolveVideoThumbUrl(convId, mi.urlPath) : "";
        return mi;
    }

    void openArtifactSmart(String convId, Models.ArtifactMeta am) {
        if ("image".equals(am.kind) || "video".equals(am.kind) || "audio".equals(am.kind)) {
            Models.MediaItem mi = new Models.MediaItem();
            mi.name = !am.name.isEmpty() ? am.name : am.fileName;
            mi.path = am.path;
            mi.mimeType = am.mimeType;
            mi.mediaKind = am.kind;
            mi.sizeBytes = am.sizeBytes;
            mi.urlPath = !am.urlPath.isEmpty() ? am.urlPath : MarkdownRenderer.resolveImageUrl(convId, am.path);
            mi.thumbUrlPath = !am.thumbUrlPath.isEmpty()
                ? am.thumbUrlPath
                : ("video".equals(am.kind) ? MarkdownRenderer.resolveVideoThumbUrl(convId, am.path) : "");
            closeModal();
            host.onOpenImageGallery(convId, Collections.singletonList(mi), 0);
            return;
        }
        if ("pdf".equals(am.kind)) {
            String url = !am.urlPath.isEmpty() ? am.urlPath : MarkdownRenderer.resolveImageUrl(convId, am.path);
            String title = !am.title.isEmpty() ? am.title : am.name;
            closeModal();
            host.onOpenPdf(convId, title, url, am.fileName.isEmpty() ? am.name : am.fileName);
            return;
        }
        showArtifactReader(convId, am);
    }

    // --------------------------------------------------- FILES & PREVIEW ----

    void showFilesBrowserSheet(final String rawConvId) {
        filesSheets.showFilesBrowserSheet(rawConvId);
    }

    void showFilePreviewSheet(final String convId, final String path, final String title) {
        filesSheets.showFilePreviewSheet(convId, path, title);
    }

    void showMediaGallerySheet(final String convId, final List<Models.MediaItem> mediaList) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Media & Screenshots (" + mediaList.size() + ")", null, !morph);

        ScrollView sv = makeSheetScroll(470);
        sheet.addView(sv);

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);

        int cols = 3;
        LinearLayout row = null;
        for (int i = 0; i < mediaList.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = Theme.dp(ctx, 8);
                grid.addView(row, rLp);
            }
            final int idx = i;
            final Models.MediaItem mi = mediaList.get(i);
            final boolean isVid = mi.isVideo();
            final boolean isAud = !isVid && mi.isAudio();

            LinearLayout cell = new LinearLayout(ctx);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
            cell.setClipToOutline(true);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % cols < cols - 1) cLp.rightMargin = Theme.dp(ctx, 8);
            cell.setLayoutParams(cLp);

            FrameLayout mediaBox = new FrameLayout(ctx);
            mediaBox.setBackgroundColor(isVid ? 0xFF0E1015 : th.SURFACE);
            final ImageView iv = new ImageView(ctx);
            iv.setScaleType(isAud ? ImageView.ScaleType.CENTER : ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(new AgIcons(isVid ? "video" : (isAud ? "audio" : "image"),
                isAud ? th.GREEN : th.FAINT).size(Theme.dp(ctx, 24)));
            mediaBox.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            if (isVid) {
                FrameLayout playRing = new FrameLayout(ctx);
                playRing.setBackground(Theme.circle(0xB80A0B0E, 0x66FFFFFF, Math.max(1, Theme.dp(ctx, 1f))));
                ImageView playIc = new ImageView(ctx);
                playIc.setImageDrawable(new AgIcons("play", 0xFFFFFFFF).size(Theme.dp(ctx, 16)));
                playRing.addView(playIc, new FrameLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16), Gravity.CENTER));
                mediaBox.addView(playRing, new FrameLayout.LayoutParams(
                    Theme.dp(ctx, 34), Theme.dp(ctx, 34), Gravity.CENTER));

                TextView vidTag = UiWidgets.boldText(ctx, "VID", 8.5f, 0xFFF4F4F5);
                vidTag.setPadding(Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f));
                vidTag.setBackground(Theme.rect(0xC00A0B0E, Color.TRANSPARENT, 0, Theme.dp(ctx, 4)));
                FrameLayout.LayoutParams vtLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
                vtLp.topMargin = Theme.dp(ctx, 5);
                vtLp.rightMargin = Theme.dp(ctx, 5);
                mediaBox.addView(vidTag, vtLp);
            } else if (isAud) {
                TextView audTag = UiWidgets.boldText(ctx, "AUD", 8.5f, th.GREEN);
                audTag.setPadding(Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 5), Theme.dp(ctx, 1.5f));
                audTag.setBackground(Theme.rect(th.GREEN_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 4)));
                FrameLayout.LayoutParams atLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
                atLp.topMargin = Theme.dp(ctx, 5);
                atLp.rightMargin = Theme.dp(ctx, 5);
                mediaBox.addView(audTag, atLp);
            }
            cell.addView(mediaBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 96)));

            TextView cap = UiWidgets.text(ctx, mi.name, 10.5f, th.MUTED, false);
            cap.setSingleLine(true);
            cap.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            cap.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 4), Theme.dp(ctx, 6), Theme.dp(ctx, 5));
            cell.addView(cap);

            cell.setClickable(true);
            Spring.attachPressSpring(cell, 0.96f);
            cell.setOnClickListener(v -> {
                host.haptics().tick(v);
                closeModal();
                host.onOpenImageGallery(convId, mediaList, idx);
            });
            row.addView(cell);

            final String thumbUrl = isVid
                ? (!mi.thumbUrlPath.isEmpty() ? mi.thumbUrlPath
                    : MarkdownRenderer.resolveVideoThumbUrl(convId, !mi.path.isEmpty() ? mi.path : mi.urlPath))
                : (isAud ? "" : (!mi.urlPath.isEmpty() ? mi.urlPath : MarkdownRenderer.resolveImageUrl(convId, mi.path)));
            if (!thumbUrl.isEmpty()) {
                iv.setTag(thumbUrl);
                final int mediaGen = modalGen;
                Bitmap memHit = host.api().getCachedBitmapMemoryOnly(thumbUrl, 380);
                if (memHit != null) {
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setAlpha(1f);
                    iv.setImageBitmap(memHit);
                } else {
                    SHEET_THUMB_EXEC.execute(() -> {
                        if (!isModalAlive(mediaGen)) return;
                        try {
                            Bitmap bmp = host.api().fetchBitmap(thumbUrl, 380);
                            MAIN_HANDLER.post(() -> {
                                if (isModalAlive(mediaGen) && iv.isAttachedToWindow() && thumbUrl.equals(iv.getTag())) {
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
        int rem = mediaList.size() % cols;
        if (rem != 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                View blank = new View(ctx);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, Theme.dp(ctx, 10), 1f);
                if (k < cols - 1) bLp.rightMargin = Theme.dp(ctx, 8);
                row.addView(blank, bLp);
            }
        }
        FlipAnimator.staggerIn(grid, 18, 0f, Theme.dp(ctx, 12), 0.92f);
    }

    // --------------------------------------------------------- SUBAGENT SHEET ----

    void showSubagentSheet(final Models.SubagentItem sa) {
        showSubagentSheet(host.getOpenConvId(), sa);
    }

    void showSubagentSheet(final String explicitParentId, final Models.SubagentItem sa) {
        if (sa == null) return;
        final Theme th = host.theme();
        final String title = !sa.role.isEmpty() ? sa.role
            : (!sa.typeName.isEmpty() ? sa.typeName : "Subagent");
        final Runnable[] fetchRef = new Runnable[1];
        FrameLayout refreshBtn = UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 16, 40, "Refresh subagent", v -> {
            host.haptics().tick(v);
            v.setRotation(0f);
            Spring.springRotation(v, 360f, 520f, 28f);
            if (fetchRef[0] != null) fetchRef[0].run();
        });
        boolean morph = isModalAlive() && currentSheetHdr != null;
        final LinearLayout sheet = openBottomSheet(title, refreshBtn, !morph);
        final int gen = modalGen;

        // Compact header card: live status badge, ticking timer, type/provider/model pills & task brief
        final LinearLayout card = makeCardBox();
        sheet.addView(card);

        final LinearLayout hdrRow = new LinearLayout(ctx);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        final boolean initialRun = "running".equalsIgnoreCase(sa.derivedState);
        final FrameLayout badgeSlot = new FrameLayout(ctx);
        badgeSlot.addView(UiWidgets.buildStatusBadge(ctx, th, sa.derivedState,
            !sa.status.isEmpty() ? sa.status : (initialRun ? "Live" : sa.derivedState)));
        hdrRow.addView(badgeSlot);

        StringBuilder metaChips = new StringBuilder();
        if (!sa.typeName.isEmpty()) metaChips.append(sa.typeName);
        if (!sa.provider.isEmpty() && !sa.provider.equalsIgnoreCase(sa.typeName)) {
            if (metaChips.length() > 0) metaChips.append(" \u00b7 ");
            metaChips.append(sa.provider);
        }
        if (!sa.model.isEmpty()) {
            if (metaChips.length() > 0) metaChips.append(" \u00b7 ");
            metaChips.append(Models.formatModelHuman(sa.model));
        }
        if (metaChips.length() > 0) {
            TextView mTv = UiWidgets.text(ctx, metaChips.toString(), 11f, th.MUTED, true);
            mTv.setSingleLine(true);
            mTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mLp.leftMargin = Theme.dp(ctx, 8);
            mLp.rightMargin = Theme.dp(ctx, 6);
            hdrRow.addView(mTv, mLp);
        } else {
            hdrRow.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        final TextView timerTv = UiWidgets.boldText(ctx, "", 11f, initialRun ? th.GREEN : th.FAINT);
        timerTv.setFontFeatureSettings("tnum");
        if (initialRun && sa.startedMs > 0L) {
            int sec = (int) Math.max(0L, (System.currentTimeMillis() - sa.startedMs) / 1000L);
            timerTv.setText("Live \u00b7 " + Models.formatDuration(sec));
            timerTv.setTag("live_timer:" + sa.startedMs);
        } else if (sa.durationSec > 0) {
            timerTv.setText(Models.formatDuration(sa.durationSec));
        } else if (sa.stepCount > 0) {
            timerTv.setText(sa.stepCount + (sa.stepCount == 1 ? " step" : " steps"));
        }
        hdrRow.addView(timerTv);
        card.addView(hdrRow);

        final TextView focusTv = UiWidgets.text(ctx,
            !sa.activeTool.isEmpty() ? sa.activeTool : (!sa.focus.isEmpty() ? sa.focus : ""),
            11.5f, initialRun ? th.INK : th.MUTED, false);
        focusTv.setMaxLines(2);
        focusTv.setEllipsize(TextUtils.TruncateAt.END);
        focusTv.setPadding(0, Theme.dp(ctx, 6), 0, 0);
        focusTv.setVisibility(focusTv.getText().length() > 0 ? View.VISIBLE : View.GONE);
        card.addView(focusTv);

        if (!sa.promptPreview.isEmpty()) {
            TextView briefTv = UiWidgets.text(ctx, "\u201c" + sa.promptPreview.trim() + "\u201d", 11.5f, th.FAINT, false);
            briefTv.setMaxLines(3);
            briefTv.setEllipsize(TextUtils.TruncateAt.END);
            briefTv.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 5), Theme.dp(ctx, 8), Theme.dp(ctx, 5));
            briefTv.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = Theme.dp(ctx, 7);
            card.addView(briefTv, bLp);
        }

        final String parentId = (explicitParentId != null && !explicitParentId.isEmpty())
            ? explicitParentId : host.getOpenConvId();
        final boolean addressable = !sa.id.isEmpty() && !sa.id.contains(":agent:");
        final String transcriptTargetId = addressable ? sa.id : parentId;
        final boolean[] alive = {true};
        final boolean[] livePollRunning = {initialRun};
        final String[] lastSig = {""};

        if (parentId != null && !parentId.isEmpty() && !sa.id.isEmpty()) {
            LinearLayout trHdr = new LinearLayout(ctx);
            trHdr.setOrientation(LinearLayout.HORIZONTAL);
            trHdr.setGravity(Gravity.CENTER_VERTICAL);
            trHdr.setPadding(0, Theme.dp(ctx, 10), 0, Theme.dp(ctx, 4));
            trHdr.addView(UiWidgets.text(ctx, "LIVE ACTIVITY & TRANSCRIPT", 11f, th.FAINT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView liveNoteTv = UiWidgets.text(ctx, initialRun ? "Auto-updating" : "", 10.5f, th.GREEN, true);
            trHdr.addView(liveNoteTv);
            sheet.addView(trHdr);

            final ScrollView trSv = makeSheetScroll(addressable ? 290 : 340);
            sheet.addView(trSv);

            final LinearLayout trCol = new LinearLayout(ctx);
            trCol.setOrientation(LinearLayout.VERTICAL);
            trSv.addView(trCol);
            trCol.addView(loadingState("Loading subagent transcript\u2026"));

            final float dens = ctx.getResources().getDisplayMetrics().density;
            final Set<Integer> subExpandedSteps = new HashSet<>();
            final Set<String> subExpandedExplore = new HashSet<>();
            final Set<String> subExpandedInline = new HashSet<>();
            final Models.TranscriptPayload[] lastPayloadRef = new Models.TranscriptPayload[1];
            final Runnable[] renderPayloadRef = new Runnable[1];

            final UiWidgets.ToolClickListener subToolListener = tool -> showToolInspector(transcriptTargetId, tool);
            final UiWidgets.StepActionListener subStepListener = new UiWidgets.StepActionListener() {
                @Override public void onMediaClick(List<Models.MediaItem> gallery, int index) {
                    closeModal();
                    host.onOpenImageGallery(transcriptTargetId, gallery, index);
                }
                @Override public void onSubagentClick(String nestedId, String nestedTitle) {
                    Models.SubagentItem nested = new Models.SubagentItem();
                    nested.id = nestedId;
                    nested.role = nestedTitle;
                    showSubagentSheet(transcriptTargetId, nested);
                }
                @Override public void onInspectSubagent(Models.SubagentItem nested) {
                    showSubagentSheet(transcriptTargetId, nested);
                }
                @Override public void onTaskLogClick(String taskId, String logTitle) {
                    showLiveLogDrawerSheet(transcriptTargetId, taskId, logTitle);
                }
            };

            renderPayloadRef[0] = () -> {
                Models.TranscriptPayload payload = lastPayloadRef[0];
                if (payload == null || !isModalAlive(gen)) return;
                boolean wasNearBottom = trCol.getHeight() <= trSv.getHeight()
                    || (trCol.getHeight() - (trSv.getScrollY() + trSv.getHeight())) < Theme.dp(ctx, 120);

                String ds = !payload.derivedState.isEmpty() ? payload.derivedState : sa.derivedState;
                boolean isNowWorking = payload.isWorking || "running".equalsIgnoreCase(ds);
                livePollRunning[0] = isNowWorking;
                liveNoteTv.setText(isNowWorking ? "Auto-updating" : (payload.items.size() + " turns"));
                liveNoteTv.setTextColor(isNowWorking ? th.GREEN : th.FAINT);

                badgeSlot.removeAllViews();
                badgeSlot.addView(UiWidgets.buildStatusBadge(ctx, th, ds,
                    !payload.statusLabel.isEmpty() ? payload.statusLabel : (isNowWorking ? "Live" : ds)));

                if (isNowWorking && (payload.activeSinceMs > 0L || sa.startedMs > 0L)) {
                    long baseMs = payload.activeSinceMs > 0L ? payload.activeSinceMs : sa.startedMs;
                    int sec = (int) Math.max(0L, (System.currentTimeMillis() - baseMs) / 1000L);
                    timerTv.setText("Live \u00b7 " + Models.formatDuration(sec));
                    timerTv.setTextColor(th.GREEN);
                    timerTv.setTag("live_timer:" + baseMs);
                } else {
                    timerTv.setTag(null);
                    int dur = (payload.context != null && payload.context.totalDurationSec > 0)
                        ? payload.context.totalDurationSec : sa.durationSec;
                    timerTv.setText(dur > 0 ? Models.formatDuration(dur) : (payload.totalSteps > 0 ? (payload.totalSteps + " steps") : ""));
                    timerTv.setTextColor(th.FAINT);
                }
                if (!payload.latestFocus.isEmpty()) {
                    focusTv.setText(payload.latestFocus);
                    focusTv.setVisibility(View.VISIBLE);
                }

                trCol.removeAllViews();
                if (payload.items.isEmpty()) {
                    if (isNowWorking) {
                        trCol.addView(UiWidgets.buildTurnLiveIndicator(ctx, th, "Working",
                            !payload.latestFocus.isEmpty() ? payload.latestFocus : sa.focus,
                            payload.activeSinceMs > 0L ? payload.activeSinceMs : sa.startedMs, 0, 0, 0L, null));
                    } else {
                        trCol.addView(emptyState("subagent", "No messages yet", "Subagent activity will appear here once it responds."));
                    }
                    return;
                }
                Map<String, Models.SubagentItem> nestedMap = new HashMap<>();
                for (Models.SubagentItem nsa : payload.subagents) {
                    if (nsa.id != null && !nsa.id.isEmpty()) nestedMap.put(nsa.id, nsa);
                }
                for (Models.TimelineItem ti : payload.items) {
                    if ("user".equals(ti.kind)) {
                        trCol.addView(UiWidgets.buildUserBubble(ctx, th, ti.text));
                    } else {
                        View actV = UiWidgets.buildTurnActivityView(
                            ctx, th, host.api(), transcriptTargetId, ti,
                            ti.isLive ? payload.latestFocus : "",
                            host.isShowThinking(), true,
                            subExpandedSteps, subExpandedExplore,
                            () -> { lastSig[0] = ""; renderPayloadRef[0].run(); },
                            subToolListener, subStepListener, host.haptics(), nestedMap,
                            true, subExpandedInline);
                        if (actV != null) trCol.addView(actV);
                        if (ti.text != null && !ti.text.isEmpty()) {
                            LinearLayout mdHost = new LinearLayout(ctx);
                            mdHost.setOrientation(LinearLayout.VERTICAL);
                            MarkdownRenderer.renderInto(ctx, mdHost, transcriptTargetId, host.api(), ti.text,
                                th, dens, host.haptics(), makeRichCallbacks(transcriptTargetId));
                            trCol.addView(mdHost);
                        }
                    }
                }
                if (isNowWorking) {
                    Models.TimelineItem last = payload.items.get(payload.items.size() - 1);
                    boolean hasLive = "assistant".equals(last.kind) && last.isLive;
                    if (!hasLive) {
                        trCol.addView(UiWidgets.buildTurnLiveIndicator(ctx, th, "Working", payload.latestFocus,
                            payload.activeSinceMs > 0L ? payload.activeSinceMs : sa.startedMs, 0, 0, 0L, null));
                    }
                }
                if (wasNearBottom) {
                    trSv.post(() -> trSv.scrollTo(0, Math.max(0, trCol.getHeight() - trSv.getHeight())));
                }
            };

            final Runnable timerTick = new Runnable() {
                @Override public void run() {
                    if (!alive[0] || !isModalAlive(gen)) return;
                    UiWidgets.updateLiveTimers(sheet);
                    if (livePollRunning[0]) MAIN_HANDLER.postDelayed(this, 1000L);
                }
            };

            final Runnable pollTick = new Runnable() {
                @Override public void run() {
                    if (!alive[0] || !isModalAlive(gen)) return;
                    if (fetchRef[0] != null) fetchRef[0].run();
                }
            };

            fetchRef[0] = () -> {
                if (!alive[0] || !isModalAlive(gen)) return;
                host.loadSubagentTranscript(parentId, sa.id, (payload, error) -> {
                    if (!alive[0] || !isModalAlive(gen)) return;
                    if (error != null || payload == null) {
                        if (lastPayloadRef[0] == null) {
                            trCol.removeAllViews();
                            trCol.addView(errorState(error != null ? error : "Subagent transcript unavailable", () -> {
                                if (fetchRef[0] != null) fetchRef[0].run();
                            }));
                        }
                        if (livePollRunning[0]) {
                            MAIN_HANDLER.removeCallbacks(pollTick);
                            MAIN_HANDLER.postDelayed(pollTick, 3500L);
                        }
                        return;
                    }
                    StringBuilder sig = new StringBuilder();
                    sig.append(payload.derivedState).append('|').append(payload.isWorking)
                       .append('|').append(payload.totalSteps).append('|').append(payload.items.size())
                       .append('|').append(payload.latestFocus);
                    if (!payload.items.isEmpty()) {
                        Models.TimelineItem tail = payload.items.get(payload.items.size() - 1);
                        sig.append('|').append(tail.text != null ? tail.text.hashCode() : 0);
                        if (tail.activity != null) {
                            sig.append('|').append(tail.activity.steps.size());
                            for (Models.ToolCallItem st : tail.activity.steps) {
                                sig.append(':').append(st.status).append(':').append(st.logMtimeMs)
                                   .append(':').append(st.lastOutputLine != null ? st.lastOutputLine.hashCode() : 0);
                            }
                        }
                    }
                    String nextSig = sig.toString();
                    lastPayloadRef[0] = payload;
                    if (!nextSig.equals(lastSig[0])) {
                        lastSig[0] = nextSig;
                        renderPayloadRef[0].run();
                    }
                    MAIN_HANDLER.removeCallbacks(pollTick);
                    if (payload.isWorking || "running".equalsIgnoreCase(payload.derivedState)) {
                        livePollRunning[0] = true;
                        MAIN_HANDLER.postDelayed(pollTick, 2500L);
                        MAIN_HANDLER.removeCallbacks(timerTick);
                        MAIN_HANDLER.postDelayed(timerTick, 1000L);
                    } else {
                        livePollRunning[0] = false;
                    }
                });
            };

            trSv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) {
                    alive[0] = false;
                    MAIN_HANDLER.removeCallbacks(pollTick);
                    MAIN_HANDLER.removeCallbacks(timerTick);
                }
            });
            fetchRef[0].run();
            if (initialRun) MAIN_HANDLER.postDelayed(timerTick, 1000L);
        }

        if (addressable) {
            LinearLayout msgRow = new LinearLayout(ctx);
            msgRow.setOrientation(LinearLayout.HORIZONTAL);
            msgRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mrLp.topMargin = Theme.dp(ctx, 10);

            final EditText steerEt = settingsInput("", "Message or steer this subagent\u2026");
            msgRow.addView(steerEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView sendBtn = UiWidgets.boldText(ctx, "Send", 12.5f, th.ON_BLUE);
            sendBtn.setPadding(Theme.dp(ctx, 13), Theme.dp(ctx, 9), Theme.dp(ctx, 13), Theme.dp(ctx, 9));
            sendBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            sendBtn.setClickable(true);
            Spring.attachPressSpring(sendBtn, 0.94f);
            sendBtn.setOnClickListener(v -> {
                String txt = steerEt.getText().toString().trim();
                if (txt.isEmpty()) return;
                host.haptics().confirm(v);
                host.hideKeyboard(steerEt);
                steerEt.setText("");
                sendBtn.setEnabled(false);
                sendBtn.setAlpha(0.6f);
                host.onSendMessageToSubagent(sa.id, txt, () -> {
                    if (!isModalAlive(gen)) return;
                    sendBtn.setEnabled(true);
                    sendBtn.setAlpha(1f);
                    lastSig[0] = "";
                    livePollRunning[0] = true;
                    if (fetchRef[0] != null) fetchRef[0].run();
                });
            });
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sbLp.leftMargin = Theme.dp(ctx, 8);
            msgRow.addView(sendBtn, sbLp);
            sheet.addView(msgRow, mrLp);

            TextView openBtn = UiWidgets.boldText(ctx, "Open Full Subagent Thread", 13f, th.BLUE_TEXT);
            openBtn.setGravity(Gravity.CENTER);
            openBtn.setPadding(0, Theme.dp(ctx, 9), 0, Theme.dp(ctx, 9));
            openBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
            openBtn.setClickable(true);
            Spring.attachPressSpring(openBtn, 0.96f);
            openBtn.setOnClickListener(v -> {
                host.haptics().confirm(v);
                closeModal();
                host.onOpenSubagent(sa);
            });
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            oLp.topMargin = Theme.dp(ctx, 8);
            sheet.addView(openBtn, oLp);
        }
    }

    // ------------------------------------------------- REVIEW CHANGES / DIFF ----

    void showReviewChangesSheet(final String convId, final List<Models.FileChangeItem> agentChanges) {
        filesSheets.showReviewChangesSheet(convId, agentChanges);
    }

    // --------------------------------------------------- ARTIFACT & INSPECTOR ----

    void showArtifactReader(final String convId, final Models.ArtifactMeta am) {
        final Theme th = host.theme();
        String title = (am.title != null && !am.title.isEmpty()) ? am.title : am.name;
        boolean morph = isModalAlive() && currentSheetHdr != null;
        final LinearLayout sheet = openBottomSheet(title, null, !morph);
        final int gen = modalGen;
        final View loadingView = loadingState("Loading artifact\u2026");
        sheet.addView(loadingView);

        host.loadArtifactText(convId, am.name, (content, error) -> {
            if (!isModalAlive(gen)) return;
            if (error != null) {
                sheet.removeView(loadingView);
                sheet.addView(errorState("Failed to load: " + error, () -> showArtifactReader(convId, am)));
                return;
            }
            FrameLayout copyBtn = UiWidgets.framelessIconBtn(ctx, th, "copy", th.MUTED, 16, 42, "Copy artifact", v -> {
                host.haptics().tick(v);
                UiWidgets.copyText(ctx, content);
            });
            String t = (am.title != null && !am.title.isEmpty()) ? am.title : am.name;
            LinearLayout newSheet = openBottomSheet(t, copyBtn, false);

            ScrollView sv = makeSheetScroll(450);
            newSheet.addView(sv);

            LinearLayout mdCol = new LinearLayout(ctx);
            mdCol.setOrientation(LinearLayout.VERTICAL);
            MarkdownRenderer.renderInto(ctx, mdCol, convId, host.api(), content, th,
                ctx.getResources().getDisplayMetrics().density, host.haptics(), makeRichCallbacks(convId));
            sv.addView(mdCol);

            if ("plan".equals(am.kind)) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = Theme.dp(ctx, 10);

                TextView pBtn = UiWidgets.boldText(ctx, "Proceed with Plan", 13f, th.ON_BLUE);
                pBtn.setGravity(Gravity.CENTER);
                pBtn.setPadding(0, Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11));
                pBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
                pBtn.setClickable(true);
                pBtn.setOnClickListener(v -> {
                    host.haptics().confirm(v);
                    closeModal();
                    host.onProceedWithPlan(am);
                });
                row.addView(pBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView cBtn = UiWidgets.boldText(ctx, "Request Changes", 13f, th.INK);
                cBtn.setGravity(Gravity.CENTER);
                cBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 11), Theme.dp(ctx, 14), Theme.dp(ctx, 11));
                cBtn.setBackground(Theme.hoverBg(th.SURFACE_ALT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
                cBtn.setClickable(true);
                cBtn.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    showRequestChangesDialog(am);
                });
                LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cbLp.leftMargin = Theme.dp(ctx, 8);
                row.addView(cBtn, cbLp);
                newSheet.addView(row, rLp);
            }
        });
    }

    void showRequestChangesDialog(final Models.ArtifactMeta am) {
        final Theme th = host.theme();
        String title = "Request Changes \u00b7 " + (!am.title.isEmpty() ? am.title : am.name);
        LinearLayout sheet = openBottomSheet(title, null);

        final EditText fbEt = settingsInput("", "Describe what to change in this plan\u2026");
        fbEt.setSingleLine(false);
        fbEt.setMinLines(3);
        fbEt.setMaxLines(6);
        fbEt.setGravity(Gravity.TOP | Gravity.LEFT);
        sheet.addView(fbEt);

        TextView sendBtn = UiWidgets.boldText(ctx, "Send Plan Feedback", 13.5f, th.ON_BLUE);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setPadding(0, Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11));
        sendBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        sendBtn.setClickable(true);
        sendBtn.setOnClickListener(v -> {
            String fb = fbEt.getText().toString().trim();
            if (fb.isEmpty()) {
                Toast.makeText(ctx, "Enter feedback first", Toast.LENGTH_SHORT).show();
                return;
            }
            host.haptics().confirm(v);
            host.hideKeyboard(fbEt);
            closeModal();
            host.onRequestPlanChanges(am, fb);
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Theme.dp(ctx, 10);
        sheet.addView(sendBtn, sLp);
    }

    void showToolInspector(final String rawConvId, final Models.ToolCallItem tc) {
        if (tc == null) return;
        final String convId = rawConvId != null ? rawConvId : "";
        Theme th = host.theme();
        final String[] curDiff = { tc.diffSnippet != null ? tc.diffSnippet : "" };
        final String[] curArgs = { tc.args != null ? tc.args : "" };
        final String[] curOut = { tc.output != null ? tc.output : "" };
        FrameLayout copyBtn = UiWidgets.framelessIconBtn(ctx, th, "copy", th.MUTED, 16, 42, "Copy tool output", v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, (curArgs[0] + "\n\n" + curOut[0]).trim());
        });
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet(tc.label + " \u00B7 " + tc.summary, copyBtn, !morph);
        final int gen = modalGen;

        ScrollView sv = makeSheetScroll(430);
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        // Action bar (horizontally scrollable so badges + actions never crowd off-screen)
        HorizontalScrollView topActScroll = new HorizontalScrollView(ctx);
        topActScroll.setHorizontalScrollBarEnabled(false);
        topActScroll.setHorizontalFadingEdgeEnabled(true);
        topActScroll.setFadingEdgeLength(Theme.dp(ctx, 18));
        LinearLayout topActions = new LinearLayout(ctx);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.CENTER_VERTICAL);
        topActions.setPadding(0, 0, 0, Theme.dp(ctx, 10));
        if ("STOPPED".equalsIgnoreCase(tc.status)) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, "stopped", "Stopped"));
        } else if ("RUNNING".equalsIgnoreCase(tc.status)) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, "running", "Running"));
        } else if ("WAITING".equalsIgnoreCase(tc.status)) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, "waiting_input", "Needs Answer"));
        } else if ("DAEMON".equalsIgnoreCase(tc.status)) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, "waiting_input", "Background Daemon"));
        } else if ("ERROR".equalsIgnoreCase(tc.status)) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, "error", tc.exitCode != null ? ("Exit " + tc.exitCode) : "Error"));
        } else if (tc.exitCode != null) {
            topActions.addView(UiWidgets.buildStatusBadge(ctx, th, tc.exitCode == 0 ? "idle" : "error", "Exit " + tc.exitCode));
        }

        final String extractedTaskId = !tc.taskId.isEmpty() ? tc.taskId : extractTaskIdFromText(tc.output);
        if (!extractedTaskId.isEmpty() && !convId.isEmpty()) {
            TextView liveLogBtn = UiWidgets.boldText(ctx, "Live Log", 12f, th.GREEN);
            liveLogBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
            liveLogBtn.setBackground(Theme.rect(th.GREEN_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            LinearLayout.LayoutParams llLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llLp.leftMargin = Theme.dp(ctx, 8);
            liveLogBtn.setLayoutParams(llLp);
            liveLogBtn.setOnClickListener(v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showToolInspector(convId, tc));
                showLiveLogDrawerSheet(convId, extractedTaskId, tc.summary.isEmpty() ? tc.label : tc.summary);
            });
            topActions.addView(liveLogBtn);
        }
        if (!tc.filePath.isEmpty() && !convId.isEmpty()) {
            TextView openFile = UiWidgets.boldText(ctx, "Open File", 12f, th.BLUE_TEXT);
            openFile.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
            openFile.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            LinearLayout.LayoutParams ofLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ofLp.leftMargin = Theme.dp(ctx, 8);
            openFile.setLayoutParams(ofLp);
            openFile.setOnClickListener(v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showToolInspector(convId, tc));
                showFilePreviewSheet(convId, tc.filePath, tc.fileName.isEmpty() ? tc.summary : tc.fileName);
            });
            topActions.addView(openFile);
        }
        if (!tc.subagentConvId.isEmpty()) {
            TextView openSa = UiWidgets.boldText(ctx, "Inspect Subagent \u203a", 12f, th.BLUE_TEXT);
            openSa.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
            openSa.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            LinearLayout.LayoutParams osLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            osLp.leftMargin = Theme.dp(ctx, 8);
            openSa.setLayoutParams(osLp);
            openSa.setOnClickListener(v -> {
                host.haptics().tick(v);
                Models.SubagentItem sa = new Models.SubagentItem();
                sa.id = tc.subagentConvId;
                sa.role = !tc.agentRole.isEmpty() ? tc.agentRole : tc.summary;
                sa.typeName = tc.agentType;
                sa.model = tc.agentModel;
                sa.promptPreview = tc.agentPrompt;
                sa.derivedState = "RUNNING".equalsIgnoreCase(tc.status) ? "running" : "idle";
                sa.startedMs = tc.startedMs;
                pushSheetBack(() -> showToolInspector(convId, tc));
                showSubagentSheet(convId, sa);
            });
            topActions.addView(openSa);
        }
        if (topActions.getChildCount() > 0) {
            topActScroll.addView(topActions);
            body.addView(topActScroll);
        }

        // Structured metadata summary for commands & multi-agent steps
        if (!tc.commandLine.isEmpty() || !tc.agentRole.isEmpty() || !tc.agentModel.isEmpty() || !tc.agentPrompt.isEmpty()) {
            LinearLayout metaCard = makeCardBox();
            LinearLayout.LayoutParams mcLp = (LinearLayout.LayoutParams) metaCard.getLayoutParams();
            mcLp.bottomMargin = Theme.dp(ctx, 10);
            if (!tc.agentRole.isEmpty()) metaCard.addView(diagLine("Agent", tc.agentRole));
            if (!tc.agentType.isEmpty()) metaCard.addView(diagLine("Type", tc.agentType));
            if (!tc.agentModel.isEmpty()) metaCard.addView(diagLine("Model", Models.formatModelHuman(tc.agentModel)));
            if (!tc.commandLine.isEmpty()) {
                TextView cmdTv = UiWidgets.text(ctx, "$ " + tc.commandLine, 11.5f, th.INK, false);
                cmdTv.setTypeface(Typeface.MONOSPACE);
                cmdTv.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 2));
                cmdTv.setTextIsSelectable(true);
                metaCard.addView(cmdTv);
            }
            if (!tc.agentPrompt.isEmpty()) {
                TextView prTv = UiWidgets.text(ctx, tc.agentPrompt, 11.5f, th.MUTED, false);
                prTv.setPadding(0, Theme.dp(ctx, 4), 0, 0);
                prTv.setTextIsSelectable(true);
                metaCard.addView(prTv);
            }
            if (tc.logMtimeMs > 0L) {
                metaCard.addView(diagLine("Log Activity", Models.formatFreshnessAgo(tc.logMtimeMs)));
            }
            body.addView(metaCard);
        }

        if (!tc.questions.isEmpty()) {
            for (Models.QuestionSpec q : tc.questions) {
                LinearLayout qBox = makeCardBox();
                LinearLayout.LayoutParams qLp = (LinearLayout.LayoutParams) qBox.getLayoutParams();
                qLp.bottomMargin = Theme.dp(ctx, 10);
                qBox.addView(UiWidgets.boldText(ctx, q.question, 13.5f, th.INK));
                for (int oi = 0; oi < q.options.size(); oi++) {
                    TextView optTv = UiWidgets.text(ctx, (oi + 1) + ". " + q.options.get(oi), 12.5f, th.MUTED, false);
                    optTv.setPadding(0, Theme.dp(ctx, 4), 0, 0);
                    qBox.addView(optTv);
                }
                body.addView(qBox);
            }
        }

        if (!tc.media.isEmpty()) {
            body.addView(UiWidgets.text(ctx, "Media (" + tc.media.size() + ")", 12f, th.FAINT, true));
            View strip = UiWidgets.buildInlineMediaStrip(ctx, th, host.api(), convId, tc.media, 120, 88,
                new UiWidgets.StepActionListener() {
                    @Override
                    public void onMediaClick(List<Models.MediaItem> gallery, int index) {
                        closeModal();
                        host.onOpenImageGallery(convId, gallery, index);
                    }
                    @Override public void onSubagentClick(String id, String t) {}
                }, host.haptics());
            if (strip != null) body.addView(strip);
        }

        final float dens = ctx.getResources().getDisplayMetrics().density;
        final LinearLayout contentBlocks = new LinearLayout(ctx);
        contentBlocks.setOrientation(LinearLayout.VERTICAL);
        body.addView(contentBlocks);

        final Runnable[] renderBlocks = new Runnable[1];
        renderBlocks[0] = () -> {
            contentBlocks.removeAllViews();
            if (!curDiff[0].isEmpty()) {
                MarkdownRenderer.addCodeBlock(ctx, contentBlocks, "diff", curDiff[0], th, dens, host.haptics());
            }
            if (!curArgs[0].isEmpty()) {
                contentBlocks.addView(UiWidgets.text(ctx, "Arguments", 12f, th.FAINT, true));
                MarkdownRenderer.addCodeBlock(ctx, contentBlocks, "json", curArgs[0], th, dens, host.haptics());
            }
            if (!curOut[0].isEmpty()) {
                contentBlocks.addView(UiWidgets.text(ctx, "Output", 12f, th.FAINT, true));
                MarkdownRenderer.addCodeBlock(ctx, contentBlocks, "text", curOut[0], th, dens, host.haptics());
            }
        };
        renderBlocks[0].run();

        if ((tc.argsTruncated || tc.outputTruncated) && !tc.stepId.isEmpty() && !convId.isEmpty()) {
            final TextView loadFullBtn = UiWidgets.boldText(ctx, "Load Full Untruncated Output", 12.5f, th.BLUE_TEXT);
            loadFullBtn.setGravity(Gravity.CENTER);
            loadFullBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 10), Theme.dp(ctx, 14), Theme.dp(ctx, 10));
            loadFullBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
            LinearLayout.LayoutParams lfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lfLp.topMargin = Theme.dp(ctx, 8);
            Spring.attachPressSpring(loadFullBtn, 0.96f);
            loadFullBtn.setOnClickListener(v -> {
                host.haptics().tick(v);
                loadFullBtn.setEnabled(false);
                loadFullBtn.setText("Loading full untruncated step\u2026");
                host.loadFullStepDetail(convId, tc.stepId, (detail, err) -> {
                    if (!isModalAlive(gen)) return;
                    if (err != null || detail == null) {
                        loadFullBtn.setEnabled(true);
                        loadFullBtn.setText("Retry loading full output");
                        Toast.makeText(ctx, err != null ? err : "Full step detail unavailable", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!detail.diffSnippet.isEmpty()) curDiff[0] = detail.diffSnippet;
                    if (!detail.args.isEmpty()) curArgs[0] = detail.args;
                    if (!detail.output.isEmpty()) curOut[0] = detail.output;
                    renderBlocks[0].run();
                    loadFullBtn.setVisibility(View.GONE);
                });
            });
            body.addView(loadFullBtn, lfLp);
        }
    }

    // ----------------------------------- PROVIDER, MODEL, EFFORT & WORKSPACE ----

    void showModelPicker(final boolean inActiveChat) {
        showModelPicker(inActiveChat, null, false);
    }

    void showModelPicker(final boolean inActiveChat, final String overrideProvider, final boolean forceRefresh) {
        final Theme th = host.theme();
        final String activeProv = overrideProvider != null && !overrideProvider.isEmpty()
            ? overrideProvider
            : host.getSelectedProvider();

        FrameLayout refreshBtn = UiWidgets.framelessIconBtn(ctx, th, "refresh", th.MUTED, 16, 42, "Refresh models", v -> {
            host.haptics().tick(v);
            v.setRotation(0f);
            Spring.springRotation(v, 360f, 520f, 28f);
            showModelPicker(inActiveChat, activeProv, true);
        });
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Provider, Model & Mode", refreshBtn, !morph);
        final int gen = modalGen;

        ScrollView sv = makeSheetScroll(510);
        sheet.addView(sv);

        final LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        sv.addView(content);

        if (inActiveChat) {
            TextView ctHdr = UiWidgets.text(ctx, "Composer Target", 12f, th.MUTED, true);
            ctHdr.setPadding(0, 0, 0, Theme.dp(ctx, 6));
            content.addView(ctHdr);

            LinearLayout seg = new LinearLayout(ctx);
            seg.setOrientation(LinearLayout.HORIZONTAL);
            seg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
            seg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 11)));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.bottomMargin = Theme.dp(ctx, 10);
            content.addView(seg, sLp);

            final String[][] targets = {
                {"reply", "Reply in chat"},
                {"new", "New chat"},
                {"followup", "Follow-up"}
            };
            final TextView[] segViews = new TextView[targets.length];
            for (int idx = 0; idx < targets.length; idx++) {
                final int pos = idx;
                final String[] tg = targets[idx];
                boolean active = tg[0].equals(host.getComposerTarget());
                TextView t = UiWidgets.text(ctx, tg[1], 12f, active ? th.INK : th.FAINT, active);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6));
                if (active) t.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                Spring.attachPressSpring(t, 0.96f);
                t.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    host.setComposerTarget(tg[0]);
                    for (int k = 0; k < segViews.length; k++) {
                        boolean a = (k == pos);
                        segViews[k].setTextColor(a ? th.INK : th.FAINT);
                        segViews[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                        segViews[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)) : null);
                    }
                });
                segViews[idx] = t;
                seg.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
        }

        // Provider Selector Tabs
        TextView pHdr = UiWidgets.text(ctx, "Runtime Provider", 12f, th.MUTED, true);
        pHdr.setPadding(0, 0, 0, Theme.dp(ctx, 6));
        content.addView(pHdr);

        LinearLayout pSeg = new LinearLayout(ctx);
        pSeg.setOrientation(LinearLayout.HORIZONTAL);
        pSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        pSeg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 11)));
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.bottomMargin = Theme.dp(ctx, 12);
        content.addView(pSeg, psLp);

        final String[][] provs = {
            {"gemini", "Gemini", "gemini"},
            {"codex", "Codex", "codex"},
            {"claude-code", "Claude Code", "claude"}
        };
        final String normalizedActiveProv = "claude".equalsIgnoreCase(activeProv) || "claude-code".equalsIgnoreCase(activeProv)
            ? "claude-code" : ("codex".equalsIgnoreCase(activeProv) ? "codex" : "gemini");

        for (final String[] pv : provs) {
            boolean act = pv[0].equals(normalizedActiveProv);
            LinearLayout tab = new LinearLayout(ctx);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 7), Theme.dp(ctx, 4), Theme.dp(ctx, 7));
            if (act) tab.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            tab.setClickable(true);
            Spring.attachPressSpring(tab, 0.95f);

            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(new AgIcons(pv[2], act ? th.INK : th.FAINT).size(Theme.dp(ctx, 13)));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 13), Theme.dp(ctx, 13));
            iLp.rightMargin = Theme.dp(ctx, 5);
            tab.addView(iv, iLp);
            TextView pTabTv = UiWidgets.text(ctx, pv[1], 12f, act ? th.INK : th.FAINT, act);
            pTabTv.setSingleLine(true);
            pTabTv.setEllipsize(TextUtils.TruncateAt.END);
            tab.addView(pTabTv);

            tab.setOnClickListener(v -> {
                host.haptics().tick(v);
                showModelPicker(inActiveChat, pv[0], false);
            });
            pSeg.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        final LinearLayout modelsHolder = new LinearLayout(ctx);
        modelsHolder.setOrientation(LinearLayout.VERTICAL);
        content.addView(modelsHolder);

        List<Models.ProviderModelCatalog> cached = host.api().getCachedProviderModels();
        boolean cachedHasActiveModels = false;
        if (cached != null) {
            for (Models.ProviderModelCatalog c : cached) {
                if (normalizedActiveProv.equals(c.id) && !c.models.isEmpty()) {
                    cachedHasActiveModels = true;
                    break;
                }
            }
        }
        boolean autoRecoverEmpty = !forceRefresh && cached != null && !cachedHasActiveModels && !"gemini".equals(normalizedActiveProv);
        boolean cacheFresh = host.api().isProviderModelsCacheFresh();
        if (!forceRefresh && !autoRecoverEmpty && cacheFresh && cached != null && !cached.isEmpty()) {
            populateProviderModelsBody(modelsHolder, inActiveChat, normalizedActiveProv, cached, null);
        } else {
            modelsHolder.addView(loadingState("Loading models from host bridge\u2026"));
            host.loadProviderModels(forceRefresh || autoRecoverEmpty, (catalogs, err) -> {
                if (!isModalAlive(gen)) return;
                float dens = ctx.getResources().getDisplayMetrics().density;
                FlipAnimator.Snapshot snap = FlipAnimator.capture(modelsHolder);
                modelsHolder.removeAllViews();
                populateProviderModelsBody(modelsHolder, inActiveChat, normalizedActiveProv, catalogs, err);
                FlipAnimator.play(modelsHolder, snap, FlipAnimator.listConfig(8f, dens));
            });
        }
    }

    private void populateProviderModelsBody(final LinearLayout target, final boolean inActiveChat,
                                            final String provId, final List<Models.ProviderModelCatalog> catalogs,
                                            final String error) {
        final Theme th = host.theme();
        Models.ProviderModelCatalog cat = null;
        if (catalogs != null) {
            for (Models.ProviderModelCatalog c : catalogs) {
                if (provId.equals(c.id)) { cat = c; break; }
            }
        }

        List<Models.ProviderModelSpec> specs = new ArrayList<>();
        if (cat != null && !cat.models.isEmpty()) {
            specs.addAll(cat.models);
        } else if ("gemini".equals(provId)) {
            String[][] fallbacks = {
                {"gemini-4-neon-high", "Gemini 4 Neon (High)", "Deep reasoning and complex architecture"},
                {"gemini-4-neon-xhigh", "Gemini 4 Neon (XHigh)", "Maximum frontier reasoning and architecture"},
                {"gemini-4-carbon-high", "Gemini 4 Carbon (High)", "High-precision synthesis and audits"},
                {"orchestrator", "Orchestrator", "Planner + fast executor handoff"},
                {"gemini-4-hydrogen-high", "Gemini 4 Hydrogen (High)", "Fast everyday coding"},
                {"flash", "Flash", "Low-latency execution"},
                {"flash_lite", "Flash Lite", "Ultra-fast lightweight tasks"}
            };
            for (String[] f : fallbacks) {
                Models.ProviderModelSpec s = new Models.ProviderModelSpec();
                s.id = f[0]; s.label = f[1]; s.description = f[2];
                specs.add(s);
            }
        } else {
            String hint = error != null && !error.isEmpty() ? error
                : (cat != null ? ("Status: " + cat.status + " (" + cat.reason + ")") : "Runtime not detected on bridge.");
            target.addView(UiWidgets.text(ctx, hint, 12.5f, th.AMBER, false));
        }

        final String provKey = Models.normalizeProviderKey(provId);
        String curModel = host.getProviderModelId(provKey);
        if (curModel == null || curModel.isEmpty()) curModel = host.getModelId();
        Models.ProviderModelSpec selectedSpec = null;
        for (Models.ProviderModelSpec s : specs) {
            if (s.id.equals(curModel)) { selectedSpec = s; break; }
        }
        if (selectedSpec == null && !specs.isEmpty()) {
            for (Models.ProviderModelSpec s : specs) {
                if (s.isDefault) { selectedSpec = s; break; }
            }
            if (selectedSpec == null) selectedSpec = specs.get(0);
        }

        for (final Models.ProviderModelSpec m : specs) {
            boolean sel = selectedSpec != null && m.id.equals(selectedSpec.id) && m.id.equals(curModel);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 9), Theme.dp(ctx, 12), Theme.dp(ctx, 9));
            row.setBackground(Theme.hoverBg(sel ? th.SURFACE_HOVER : Color.TRANSPARENT,
                th.SURFACE_HOVER, Theme.dp(ctx, 10)));
            row.setClickable(true);
            Spring.attachPressSpring(row, 0.98f);

            row.setOnClickListener(v -> {
                host.haptics().tick(v);
                String chosenProv = "claude-code".equals(provId) ? "claude" : provId;
                host.setSelectedProvider(chosenProv);
                String nextEff = host.getSelectedEffort();
                if (!m.efforts.isEmpty() && (nextEff.isEmpty() || !m.efforts.contains(nextEff))) {
                    nextEff = !m.defaultEffort.isEmpty() ? m.defaultEffort : m.efforts.get(0);
                }
                if (m.efforts.isEmpty()) nextEff = "";
                host.setSelectedEffort(nextEff);
                String chosenLabel = (m.label != null && !m.label.trim().isEmpty())
                    ? m.label.trim()
                    : Models.formatModelHuman(m.id);
                host.onSetModel(m.id, chosenLabel);
                if (m.efforts.isEmpty()) {
                    closeModal();
                } else {
                    showModelPicker(inActiveChat, provId, false);
                }
            });

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout titleLine = new LinearLayout(ctx);
            titleLine.setOrientation(LinearLayout.HORIZONTAL);
            titleLine.setGravity(Gravity.CENTER_VERTICAL);
            String titleStr = (m.label != null && !m.label.trim().isEmpty())
                ? m.label.trim()
                : Models.formatModelHuman(m.id);
            titleLine.addView(UiWidgets.text(ctx, titleStr, 14f, th.INK, true));
            if (m.isDefault) {
                TextView defTag = UiWidgets.boldText(ctx, "Default", 9.5f, th.BLUE_TEXT);
                defTag.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 1.5f), Theme.dp(ctx, 6), Theme.dp(ctx, 1.5f));
                defTag.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 5)));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = Theme.dp(ctx, 7);
                titleLine.addView(defTag, dlp);
            }
            col.addView(titleLine);

            String sub = !m.description.isEmpty() ? m.description : m.id;
            if (!m.efforts.isEmpty()) sub += " \u00b7 Supports reasoning effort";
            TextView subTv = UiWidgets.text(ctx, sub, 11.5f, th.FAINT, false);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(subTv);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (sel) {
                ImageView ck = new ImageView(ctx);
                ck.setImageDrawable(new AgIcons("check", th.BLUE_TEXT).size(Theme.dp(ctx, 16)));
                row.addView(ck, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));
            }
            target.addView(row);
        }

        // Reasoning Effort chips when selected model supports effort levels
        if (selectedSpec != null && !selectedSpec.efforts.isEmpty()) {
            target.addView(sectionHeader("Reasoning Effort"));
            HorizontalScrollView hsv = new HorizontalScrollView(ctx);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.setHorizontalFadingEdgeEnabled(true);
            hsv.setFadingEdgeLength(Theme.dp(ctx, 20));
            LinearLayout chips = new LinearLayout(ctx);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String curEff = host.getProviderEffort(provKey);
            if (curEff == null || curEff.isEmpty() || !selectedSpec.efforts.contains(curEff)) {
                curEff = !selectedSpec.defaultEffort.isEmpty() ? selectedSpec.defaultEffort : selectedSpec.efforts.get(0);
            }
            for (final String eff : selectedSpec.efforts) {
                boolean selEff = eff.equals(curEff);
                TextView ch = UiWidgets.text(ctx, eff, 12f, selEff ? th.ON_BLUE : th.MUTED, selEff);
                ch.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 7), Theme.dp(ctx, 12), Theme.dp(ctx, 7));
                ch.setBackground(Theme.rect(selEff ? th.BLUE : th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = Theme.dp(ctx, 6);
                ch.setLayoutParams(clp);
                Spring.attachPressSpring(ch, 0.94f);
                ch.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    String chosenProv = "claude-code".equals(provId) ? "claude" : provId;
                    host.setSelectedProvider(chosenProv);
                    host.setSelectedEffort(eff);
                    showModelPicker(inActiveChat, provId, false);
                });
                chips.addView(ch);
            }
            hsv.addView(chips);
            target.addView(hsv);
        }

        // Permission & Approval Mode for ALL providers (Gemini ACP, Codex, Claude Code)
        target.addView(sectionHeader("Permission Mode"));
        HorizontalScrollView hsvAppr = new HorizontalScrollView(ctx);
        hsvAppr.setHorizontalScrollBarEnabled(false);
        hsvAppr.setHorizontalFadingEdgeEnabled(true);
        hsvAppr.setFadingEdgeLength(Theme.dp(ctx, 20));
        LinearLayout mChips = new LinearLayout(ctx);
        mChips.setOrientation(LinearLayout.HORIZONTAL);
        final String curAppr = Models.normalizeApprovalMode(host.getProviderApprovalMode(provKey));
        final String[][] modes = {
            {"ask", "Ask Approvals"},
            {"auto", "Auto Edits"},
            {"plan", "Plan / Read-Only"},
            {"yolo", "YOLO Bypass"}
        };
        for (final String[] md : modes) {
            final boolean selM = md[0].equals(curAppr);
            final boolean isYoloChip = "yolo".equals(md[0]);
            int fg = selM ? (isYoloChip ? Theme.contrastOn(th.AMBER) : th.ON_BLUE) : (isYoloChip ? th.AMBER : th.MUTED);
            int bg = selM ? (isYoloChip ? th.AMBER : th.BLUE) : (isYoloChip ? th.AMBER_BG : th.SURFACE);
            TextView ch = UiWidgets.text(ctx, md[1], 11.5f, fg, selM || isYoloChip);
            ch.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 7), Theme.dp(ctx, 11), Theme.dp(ctx, 7));
            ch.setBackground(Theme.rect(bg, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = Theme.dp(ctx, 6);
            ch.setLayoutParams(clp);
            Spring.attachPressSpring(ch, 0.94f);
            ch.setOnClickListener(v -> {
                host.haptics().tick(v);
                String chosenProv = "claude-code".equals(provId) ? "claude" : provId;
                host.setSelectedProvider(chosenProv);
                host.setSelectedApprovalMode(md[0]);
                showModelPicker(inActiveChat, provId, false);
            });
            mChips.addView(ch);
        }
        hsvAppr.addView(mChips);
        target.addView(hsvAppr);

        boolean isClaudeProv = "claude".equals(provKey);
        boolean isCodexProv = "codex".equals(provKey);
        boolean isGeminiProv = "gemini".equals(provKey);
        if (isClaudeProv && "yolo".equals(curAppr)) {
            TextView yoloNote = UiWidgets.text(ctx,
                "YOLO (bypassPermissions) auto-approves all tools and skips AskUserQuestion prompts.",
                11f, th.AMBER, false);
            LinearLayout.LayoutParams ynLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ynLp.topMargin = Theme.dp(ctx, 6);
            target.addView(yoloNote, ynLp);
        } else if (isCodexProv && "yolo".equals(curAppr)) {
            TextView codexYoloNote = UiWidgets.text(ctx,
                "YOLO active: Codex runs with approvalPolicy=never & sandbox=danger-full-access.",
                11f, th.AMBER, false);
            LinearLayout.LayoutParams ynLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ynLp.topMargin = Theme.dp(ctx, 6);
            target.addView(codexYoloNote, ynLp);
        } else if (isGeminiProv) {
            boolean isAcpEng = "acp".equalsIgnoreCase(host.getChatEngine());
            if (!isAcpEng && ("yolo".equals(curAppr) || "plan".equals(curAppr) || "auto".equals(curAppr))) {
                TextView switchAcp = UiWidgets.text(ctx,
                    "New chats use Desktop Sync (PC IDE policy). Tap to switch to Interactive ACP for phone YOLO & approvals \u203a",
                    11f, th.AMBER, true);
                switchAcp.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 7), Theme.dp(ctx, 10), Theme.dp(ctx, 7));
                switchAcp.setBackground(Theme.rect(th.SURFACE, th.AMBER, Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 8)));
                switchAcp.setClickable(true);
                Spring.attachPressSpring(switchAcp, 0.97f);
                switchAcp.setOnClickListener(v -> {
                    host.haptics().confirm(v);
                    host.setChatEngine("acp");
                    showModelPicker(inActiveChat, provId, false);
                });
                LinearLayout.LayoutParams ynLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ynLp.topMargin = Theme.dp(ctx, 6);
                target.addView(switchAcp, ynLp);
            } else {
                String gHint = isAcpEng
                    ? ("yolo".equals(curAppr)
                        ? "Interactive ACP YOLO: tool requests auto-approve remotely while questions stay interactive."
                        : "Interactive ACP applies mode (" + Models.approvalModeHumanLabel(curAppr) + ") and thinking level live.")
                    : "Desktop Sync mirrors your PC Antigravity IDE.";
                TextView gTv = UiWidgets.text(ctx, gHint, 11f, "yolo".equals(curAppr) ? th.AMBER : th.FAINT, false);
                LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                gLp.topMargin = Theme.dp(ctx, 6);
                target.addView(gTv, gLp);
            }
        }

        target.addView(overviewRow("settings", "All Provider Settings & Defaults",
            "Configure Gemini, Codex & Claude YOLO/effort defaults", th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showModelPicker(inActiveChat, provId, false));
                settingsSheets.showProviderSettingsSheet(provKey);
            }));

        target.addView(UiWidgets.hairline(ctx, th, 6));
        if (inActiveChat) {
            Models.ConversationItem openC = host.getOpenConversationItem();
            final String curConvId = host.getOpenConvId();
            boolean isDesktopGemini = openC != null && !openC.isCodex() && !openC.isClaude() && !openC.id.startsWith("acp:");
            if (isDesktopGemini && selectedSpec != null && !selectedSpec.id.equals(openC.activeModel)
                    && !"acp".equalsIgnoreCase(host.getChatEngine())) {
                final String targetMId = selectedSpec.id;
                final String targetMLabel = !selectedSpec.label.isEmpty() ? selectedSpec.label : Models.formatModelHuman(targetMId);
                target.addView(overviewRow("fork", "Continue in " + targetMLabel,
                    "Hand off Desktop context to selected model", th.BLUE_TEXT, v -> {
                        host.haptics().confirm(v);
                        pushSheetBack(() -> showModelPicker(inActiveChat, provId, false));
                        showHandoffSheet(curConvId, "gemini", targetMId);
                    }));
            }
            if (openC != null && !curConvId.isEmpty()) {
                target.addView(overviewRow("fork", "Continue in Another Agent",
                    "Hand off to Codex, Claude, or Gemini", th.BLUE_TEXT, v -> {
                        host.haptics().tick(v);
                        pushSheetBack(() -> showModelPicker(inActiveChat, provId, false));
                        showHandoffSheet(curConvId, openC.isCodex() ? "claude" : "codex", "");
                    }));
            }
        }
        if (!inActiveChat) {
            String curWs = host.getSelectedWorkspace();
            String wsDisp = (curWs == null || curWs.isEmpty()) ? "Default Scratch" : curWs;
            target.addView(overviewRow("folder", "Workspace Directory", wsDisp, th.MUTED, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showModelPicker(false, provId, false));
                showWorkspacePickerSheet(true);
            }));
        }
        target.addView(overviewRow("gauge", "View Usage & Account Limits", "5h / 7d meters", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            closeModal();
            host.onOpenUsageSheet();
        }));
    }

    void showWorkspacePickerSheet(final boolean returnToModelPicker) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Select Workspace", null, !morph);
        final int gen = modalGen;

        LinearLayout customRow = new LinearLayout(ctx);
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText pathEt = settingsInput(host.getSelectedWorkspace(), "C:\\path\\to\\project");
        customRow.addView(pathEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView useBtn = UiWidgets.boldText(ctx, "Use", 12.5f, th.ON_BLUE);
        useBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 9), Theme.dp(ctx, 14), Theme.dp(ctx, 9));
        useBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        useBtn.setClickable(true);
        Spring.attachPressSpring(useBtn, 0.94f);
        useBtn.setOnClickListener(v -> {
            host.haptics().confirm(v);
            host.hideKeyboard(pathEt);
            host.setSelectedWorkspace(pathEt.getText().toString().trim());
            if (returnToModelPicker) showModelPicker(false);
            else closeModal();
        });
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.leftMargin = Theme.dp(ctx, 8);
        customRow.addView(useBtn, uLp);
        sheet.addView(customRow);

        ScrollView sv = makeSheetScroll(390);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svLp.topMargin = Theme.dp(ctx, 10);
        sv.setLayoutParams(svLp);
        sheet.addView(sv);

        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        list.addView(loadingState("Scanning project workspaces\u2026"));

        host.loadWorkspaces((listing, err) -> {
            if (!isModalAlive(gen)) return;
            list.removeAllViews();
            String curWs = host.getSelectedWorkspace();
            if (err != null || listing == null) {
                list.addView(errorState("Failed to list workspaces: " + (err != null ? err : "Unknown error"),
                    () -> showWorkspacePickerSheet(returnToModelPicker)));
                return;
            }
            if (listing.workspaces.isEmpty()) {
                list.addView(emptyState("folder", "No workspaces found", "Enter a custom project path above."));
                return;
            }
            for (final Models.WorkspaceInfo ws : listing.workspaces) {
                boolean sel = ws.path.equalsIgnoreCase(curWs);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 10), Theme.dp(ctx, 8), Theme.dp(ctx, 10));
                row.setBackground(Theme.hoverBg(sel ? th.SURFACE_HOVER : Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                row.setClickable(true);
                Spring.attachPressSpring(row, 0.985f);

                ImageView fi = new ImageView(ctx);
                fi.setImageDrawable(new AgIcons("folder", sel ? th.BLUE_TEXT : th.MUTED).size(Theme.dp(ctx, 16)));
                row.addView(fi, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

                LinearLayout col = new LinearLayout(ctx);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = Theme.dp(ctx, 10);
                String title = ws.name + (!ws.branch.isEmpty() ? (" \u00b7 " + ws.branch) : "");
                col.addView(UiWidgets.text(ctx, title, 13.5f, th.INK, true));
                TextView pTv = UiWidgets.text(ctx, ws.path, 11f, th.FAINT, false);
                pTv.setSingleLine(true);
                pTv.setEllipsize(TextUtils.TruncateAt.START);
                col.addView(pTv);
                row.addView(col, cLp);

                if (!ws.providers.isEmpty()) {
                    TextView provsTv = UiWidgets.text(ctx, TextUtils.join(" \u00b7 ", ws.providers), 10.5f, th.MUTED, false);
                    row.addView(provsTv);
                }

                row.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    host.setSelectedWorkspace(ws.path);
                    if (returnToModelPicker) showModelPicker(false);
                    else closeModal();
                });
                list.addView(row);
            }
        });
    }

    // ---------------------------------------------- THEME & COLORS STUDIO ----

    void showThemeSheet() {
        settingsSheets.showThemeSheet();
    }

    void showThemeSheet(final String initialCategory, final int restoreScrollY, boolean animateEntrance) {
        settingsSheets.showThemeSheet(initialCategory, restoreScrollY, animateEntrance);
    }

    void showSettingsSheet() {
        settingsSheets.showSettingsSheet(0);
    }

    void showSettingsSheet(int restoreScrollY) {
        settingsSheets.showSettingsSheet(restoreScrollY);
    }

    void showProviderSettingsSheet(final String focusProvider) {
        settingsSheets.showProviderSettingsSheet(focusProvider);
    }

    // --------------------------------------------------- ISOLATED /BTW SHEET ----

    void showBtwSheet(final String convId, final String initialQuestion) {
        final Theme th = host.theme();
        LinearLayout sheet = openBottomSheet("Side Question (/btw)", null);
        final int gen = modalGen;

        TextView sub = UiWidgets.text(ctx,
            "Isolated via unmodified agy -p \u2014 will not modify main chat history.",
            11.5f, th.FAINT, false);
        sub.setPadding(0, 0, 0, Theme.dp(ctx, 10));
        sheet.addView(sub);

        ScrollView sv = makeSheetScroll(360);
        sheet.addView(sv);

        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        final LinearLayout footerRow = new LinearLayout(ctx);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frLp.topMargin = Theme.dp(ctx, 10);

        final EditText qEt = settingsInput(initialQuestion != null ? initialQuestion : "", "Ask a quick side question\u2026");
        qEt.setSingleLine(false);
        qEt.setMaxLines(3);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qEt.setLayoutParams(qLp);
        footerRow.addView(qEt);

        final TextView askBtn = UiWidgets.boldText(ctx, "Ask", 12.5f, th.ON_BLUE);
        askBtn.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 10), Theme.dp(ctx, 14), Theme.dp(ctx, 10));
        askBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
        askBtn.setClickable(true);
        Spring.attachPressSpring(askBtn, 0.94f);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.leftMargin = Theme.dp(ctx, 8);
        footerRow.addView(askBtn, abLp);
        sheet.addView(footerRow, frLp);

        final float dens = ctx.getResources().getDisplayMetrics().density;
        final View[] emptyPlaceholder = {null};
        final Runnable[] runQuery = new Runnable[1];
        runQuery[0] = () -> {
            final String q = qEt.getText().toString().trim();
            if (q.isEmpty()) {
                if (body.getChildCount() == 0) {
                    emptyPlaceholder[0] = emptyState("code", "Side Question", "Ask a quick question without modifying your main chat history.");
                    body.addView(emptyPlaceholder[0]);
                }
                qEt.post(() -> {
                    qEt.requestFocus();
                    android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(qEt, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                });
                return;
            }
            if (emptyPlaceholder[0] != null) {
                body.removeView(emptyPlaceholder[0]);
                emptyPlaceholder[0] = null;
            }
            host.hideKeyboard(qEt);
            qEt.setText("");
            askBtn.setEnabled(false);
            askBtn.setAlpha(0.6f);

            final LinearLayout turnWrap = new LinearLayout(ctx);
            turnWrap.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams twLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (body.getChildCount() > 0) twLp.topMargin = Theme.dp(ctx, 12);
            LinearLayout qCard = makeCardBox();
            qCard.addView(UiWidgets.text(ctx, q, 13.5f, th.INK, true));
            turnWrap.addView(qCard);

            final View waitView = loadingState("Running isolated side question\u2026");
            turnWrap.addView(waitView);
            body.addView(turnWrap, twLp);
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));

            SHEET_RPC_EXEC.execute(() -> {
                Models.BtwResult res;
                String errMsg = null;
                try {
                    res = host.api().sendBtw(convId, q);
                } catch (Exception e) {
                    res = null;
                    errMsg = e.getMessage();
                }
                final Models.BtwResult finalRes = res;
                final String finalErr = errMsg;
                MAIN_HANDLER.post(() -> {
                    if (!isModalAlive(gen)) return;
                    askBtn.setEnabled(true);
                    askBtn.setAlpha(1f);
                    turnWrap.removeView(waitView);

                    if (finalErr != null || finalRes == null || !finalRes.ok) {
                        String msg = finalErr != null ? finalErr : (finalRes != null && !finalRes.error.isEmpty() ? finalRes.error : "Failed");
                        if (finalRes != null && finalRes.needsAgyLogin) {
                            msg = "Sign in with 'agy' once on your PC to enable isolated /btw.\n(" + msg + ")";
                        }
                        turnWrap.addView(errorState(msg, () -> {
                            qEt.setText(q);
                            runQuery[0].run();
                        }));
                        return;
                    }

                    LinearLayout ansBox = new LinearLayout(ctx);
                    ansBox.setOrientation(LinearLayout.VERTICAL);
                    ansBox.setPadding(0, Theme.dp(ctx, 10), 0, Theme.dp(ctx, 8));
                    String ans = finalRes.response != null ? finalRes.response : "";
                    MarkdownRenderer.renderInto(ctx, ansBox, convId != null ? convId : "", host.api(), ans,
                        th, dens, host.haptics(), makeRichCallbacks(convId != null ? convId : ""));
                    turnWrap.addView(ansBox);

                    String meta = String.format(Locale.US, "%.1fs \u00b7 %s tokens",
                        finalRes.durationSeconds, Models.formatTokensCompact(finalRes.totalTokens));
                    turnWrap.addView(UiWidgets.text(ctx, meta, 11.5f, th.FAINT, false));

                    LinearLayout actions = new LinearLayout(ctx);
                    actions.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    actLp.topMargin = Theme.dp(ctx, 10);

                    TextView copyBtn = UiWidgets.boldText(ctx, "Copy", 12f, th.INK);
                    copyBtn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 8), Theme.dp(ctx, 12), Theme.dp(ctx, 8));
                    copyBtn.setBackground(Theme.hoverBg(th.SURFACE_ALT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
                    Spring.attachPressSpring(copyBtn, 0.95f);
                    copyBtn.setOnClickListener(v -> {
                        host.haptics().tick(v);
                        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("btw", ans));
                        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show();
                    });
                    actions.addView(copyBtn);

                    if (convId != null && !convId.isEmpty()) {
                        TextView insBtn = UiWidgets.boldText(ctx, "Send to Main Chat", 12f, th.BLUE_TEXT);
                        insBtn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 8), Theme.dp(ctx, 12), Theme.dp(ctx, 8));
                        insBtn.setBackground(Theme.rect(th.BLUE_SUBTLE, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
                        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        iLp.leftMargin = Theme.dp(ctx, 8);
                        Spring.attachPressSpring(insBtn, 0.95f);
                        insBtn.setOnClickListener(v -> {
                            host.haptics().confirm(v);
                            closeModal();
                            host.onSendBtwToMainChat("Side note (" + q + "):\n" + ans);
                        });
                        actions.addView(insBtn, iLp);
                    }
                    turnWrap.addView(actions, actLp);
                    sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                });
            });
        };

        askBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            runQuery[0].run();
        });
        runQuery[0].run();
    }

    // ------------------------------------------- CONVERSATION ACTIONS SHEET ----

    void showManageConversationSheet(final Models.ConversationItem conv) {
        if (conv == null) return;
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout outer = openBottomSheet("Conversation", null, !morph);

        ScrollView sv = makeSheetScroll(480);
        outer.addView(sv);

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        if (conv.canRename) {
            final EditText titleEt = settingsInput(conv.displayTitle(), "Conversation title");
            sheet.addView(titleEt);

            TextView saveBtn = UiWidgets.boldText(ctx, "Rename", 13f, th.ON_BLUE);
            saveBtn.setGravity(Gravity.CENTER);
            saveBtn.setPadding(0, Theme.dp(ctx, 9), 0, Theme.dp(ctx, 9));
            saveBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
            saveBtn.setClickable(true);
            Spring.attachPressSpring(saveBtn, 0.96f);
            saveBtn.setOnClickListener(v -> {
                String nt = titleEt.getText().toString().trim();
                if (nt.isEmpty()) return;
                host.haptics().confirm(v);
                host.hideKeyboard(titleEt);
                host.onRenameConversation(conv.id, nt);
                closeModal();
            });
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = Theme.dp(ctx, 8);
            sLp.bottomMargin = Theme.dp(ctx, 10);
            sheet.addView(saveBtn, sLp);
        }

        sheet.addView(overviewRow(conv.pinned ? "pin_filled" : "pin",
            conv.pinned ? "Unpin conversation" : "Pin conversation", "", th.FAINT, v -> {
                host.haptics().tick(v);
                host.onToggleAnnotation(conv.id, "pinned", !conv.pinned);
                closeModal();
            }));
        sheet.addView(overviewRow(conv.starred ? "star_filled" : "star",
            conv.starred ? "Remove star" : "Star conversation", "", th.FAINT, v -> {
                host.haptics().tick(v);
                host.onToggleAnnotation(conv.id, "starred", !conv.starred);
                closeModal();
            }));
        if (conv.canArchive) {
            sheet.addView(overviewRow("archive",
                conv.archived ? "Unarchive conversation" : "Archive conversation", "", th.FAINT, v -> {
                    host.haptics().tick(v);
                    host.onToggleAnnotation(conv.id, "archived", !conv.archived);
                    closeModal();
                }));
        }
        if (conv.canFork) {
            sheet.addView(overviewRow("fork", "Fork / Branch conversation", "", th.BLUE_TEXT, v -> {
                host.haptics().tick(v);
                closeModal();
                host.onForkConversation(conv.id);
            }));
        }
        if (conv.isCodex() || conv.isClaude()) {
            sheet.addView(overviewRow("sliders", "Compact context window", "", th.BLUE_TEXT, v -> {
                host.haptics().confirm(v);
                closeModal();
                host.onRunSlashCommand(conv.id, "compact");
            }));
            sheet.addView(overviewRow("diff", "Review workspace changes\u2026", "", th.GREEN, v -> {
                host.haptics().tick(v);
                if (conv.isCodex()) {
                    pushSheetBack(() -> showManageConversationSheet(conv));
                    showReviewScopeSheet(conv.id);
                } else {
                    closeModal();
                    host.onRunSlashCommand(conv.id, "review");
                }
            }));
        }
        if (conv.isCodex()) {
            sheet.addView(overviewRow("rewind", "Revert before a turn\u2026", "", th.AMBER, v -> {
                host.haptics().tick(v);
                pushSheetBack(() -> showManageConversationSheet(conv));
                showRevertTurnSheet(conv.id);
            }));
        }
        sheet.addView(overviewRow("share", "Export / Share Markdown transcript", "", th.INK, v -> {
            host.haptics().tick(v);
            closeModal();
            host.onExportConversationMarkdown(conv, true);
        }));
        if (!host.getOpenConvId().isEmpty() && host.getOpenConvId().equals(conv.id)) {
            sheet.addView(overviewRow("edit", "Select & export turns", "", th.MUTED, v -> {
                host.haptics().tick(v);
                closeModal();
                host.onEnterChatTurnSelectMode();
            }));
            sheet.addView(overviewRow("sidebar", "Switch conversation", "", th.MUTED, v -> {
                host.haptics().tick(v);
                host.onOpenSwitchThreadSheet();
            }));
        } else {
            sheet.addView(overviewRow("check", "Select multiple conversations", "", th.MUTED, v -> {
                host.haptics().tick(v);
                closeModal();
                host.onEnterHomeSelectMode(conv.id);
            }));
        }
        boolean isDesktopGemini = !conv.isCodex() && !conv.isClaude() && !"acp".equalsIgnoreCase(conv.source);
        if (isDesktopGemini) {
            sheet.addView(overviewRow("fork", "Continue on Phone (Interactive)", "Approvals, questions & mid-chat model switch", th.BLUE_TEXT, v -> {
                host.haptics().confirm(v);
                closeModal();
                host.onTakeoverInAcp(conv);
            }));
        }
        sheet.addView(overviewRow("fork", "Continue in another agent", "Codex / Claude / Gemini", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            pushSheetBack(() -> showManageConversationSheet(conv));
            showHandoffSheet(conv.id, conv.isCodex() ? "claude" : "codex", "");
        }));
        if (conv.queuedCount > 0) {
            sheet.addView(overviewRow("close", "Clear queued messages (" + conv.queuedCount + ")", "", th.AMBER, v -> {
                host.haptics().dismiss(v);
                pushSheetBack(() -> showManageConversationSheet(conv));
                showConfirmSheet("Clear Queue?",
                    "Remove all " + conv.queuedCount + " queued messages from this chat?",
                    "Clear Queue", true, () -> host.onClearQueue(conv.id));
            }));
        }
        sheet.addView(overviewRow("copy", "Copy conversation ID", "", th.FAINT, v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, conv.id);
            closeModal();
        }));

        if (conv.canDelete) {
            View dangerSep = UiWidgets.hairline(ctx, th, 0);
            LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(ctx, 1f)));
            dsLp.topMargin = Theme.dp(ctx, 10);
            dsLp.bottomMargin = Theme.dp(ctx, 6);
            sheet.addView(dangerSep, dsLp);

            LinearLayout delRow = (LinearLayout) overviewRow("trash", "Delete permanently", "", th.RED, v -> {
                host.haptics().dismiss(v);
                pushSheetBack(() -> showManageConversationSheet(conv));
                showConfirmSheet("Delete Conversation?",
                    "Permanently delete \"" + conv.displayTitle() + "\"? This cannot be undone.",
                    "Delete", true, () -> host.onDeleteConversation(conv.id));
            });
            if (delRow.getChildAt(1) instanceof TextView) ((TextView) delRow.getChildAt(1)).setTextColor(th.RED);
            if (delRow.getChildAt(0) instanceof ImageView) ((ImageView) delRow.getChildAt(0)).setImageDrawable(new AgIcons("trash", th.RED).size(Theme.dp(ctx, 16)));
            sheet.addView(delRow);
        }
    }

    void showEditQueuedSheet(final Models.QueuedMessage qm, final boolean supportsSteer, final QueuedEditCallback cb) {
        if (qm == null) return;
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout outer = openBottomSheet("Edit Queued Prompt", null, !morph);
        ScrollView sv = makeSheetScroll(360);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);
        final EditText et = settingsInput(qm.text, "Queued message\u2026");
        et.setMinLines(3);
        et.setMaxLines(8);
        et.setSingleLine(false);
        sheet.addView(et);

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = Theme.dp(ctx, 12);
        sheet.addView(btnRow, brLp);

        TextView sendNowBtn = UiWidgets.boldText(ctx, supportsSteer ? "Steer Now" : "Send Now", 13f, th.INK);
        sendNowBtn.setGravity(Gravity.CENTER);
        sendNowBtn.setPadding(0, Theme.dp(ctx, 10), 0, Theme.dp(ctx, 10));
        sendNowBtn.setBackground(Theme.hoverBg(th.SURFACE_ALT, th.SURFACE_HOVER, Theme.dp(ctx, 9)));
        Spring.attachPressSpring(sendNowBtn, 0.96f);
        sendNowBtn.setOnClickListener(v -> {
            String edited = et.getText().toString().trim();
            if (edited.isEmpty()) return;
            host.haptics().confirm(v);
            host.hideKeyboard(et);
            closeModal();
            if (cb != null) cb.onSendNow(supportsSteer ? "steer" : "send_now", edited);
        });
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        snLp.rightMargin = Theme.dp(ctx, 8);
        btnRow.addView(sendNowBtn, snLp);

        TextView saveBtn = UiWidgets.boldText(ctx, "Save Queue", 13f, th.ON_BLUE);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(0, Theme.dp(ctx, 10), 0, Theme.dp(ctx, 10));
        saveBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 9)));
        Spring.attachPressSpring(saveBtn, 0.96f);
        saveBtn.setOnClickListener(v -> {
            String next = et.getText().toString().trim();
            if (next.isEmpty()) return;
            host.haptics().confirm(v);
            host.hideKeyboard(et);
            closeModal();
            if (cb != null) cb.onSave(next);
        });
        btnRow.addView(saveBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    void showUserPromptActionsSheet(final Models.ConversationItem conv, final String promptText) {
        if (promptText == null || promptText.trim().isEmpty()) return;
        final Theme th = host.theme();
        LinearLayout sheet = openBottomSheet("User Prompt", null);

        LinearLayout preview = makeCardBox();
        TextView tv = UiWidgets.text(ctx, promptText.trim(), 13f, th.MUTED, false);
        tv.setMaxLines(4);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        preview.addView(tv);
        sheet.addView(preview);

        View sp = new View(ctx);
        sp.setLayoutParams(new LinearLayout.LayoutParams(1, Theme.dp(ctx, 8)));
        sheet.addView(sp);

        sheet.addView(overviewRow("copy", "Copy prompt text", "", th.FAINT, v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, promptText.trim());
            closeModal();
        }));
        sheet.addView(overviewRow("edit", "Load into composer (Edit / Queue)", "", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            closeModal();
            host.onQueueOrEditPrompt(promptText.trim());
        }));
        if (conv != null && conv.canFork) {
            sheet.addView(overviewRow("fork", "Fork & retry from new branch", "", th.GREEN, v -> {
                host.haptics().confirm(v);
                closeModal();
                host.onForkConversationWithPrompt(conv.id, promptText.trim());
            }));
        }
    }

    // --------------------------------------------------- SHARED SHEET HELPERS ----

    private LinearLayout makeKpiTile(String label, String value, String sub, int valueColor) {
        Theme th = host.theme();
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 9), Theme.dp(ctx, 11), Theme.dp(ctx, 9));
        tile.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 12)));
        tile.addView(UiWidgets.text(ctx, label, 10.5f, th.FAINT, true));
        TextView vTv = UiWidgets.boldText(ctx, value, 16f, valueColor);
        vTv.setFontFeatureSettings("tnum");
        vTv.setSingleLine(true);
        vTv.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 2));
        tile.addView(vTv);
        TextView sTv = UiWidgets.text(ctx, sub, 10f, th.MUTED, false);
        sTv.setSingleLine(true);
        sTv.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(sTv);
        return tile;
    }

    View loadingState(String msg) {
        return UiWidgets.buildSkeletonList(ctx, host.theme(), 3, msg != null ? msg : "Loading\u2026");
    }

    interface IntCallback {
        void onPick(int index);
    }

    /**
     * Prompt Jumper / Turn Scrubber sheet: lists user prompts, plan milestones, and stopped/error turns
     * so long chats can be navigated with one tap.
     */
    void showTurnJumperSheet(final Models.TranscriptPayload payload, final IntCallback onJumpToItemIndex) {
        if (payload == null || payload.items == null) return;
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Jump to Turn", null, !morph);

        ScrollView sv = makeSheetScroll(460);
        sheet.addView(sv);

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        int promptNum = 0;
        int rowsAdded = 0;
        for (int i = 0; i < payload.items.size(); i++) {
            final int itemIdx = i;
            Models.TimelineItem ti = payload.items.get(i);
            boolean isUser = "user".equals(ti.kind);
            boolean hasPlan = false;
            if (!isUser && ti.artifacts != null) {
                for (Models.ArtifactMeta am : ti.artifacts) {
                    if (am != null && "plan".equals(am.kind)) { hasPlan = true; break; }
                }
            }
            boolean isStopped = ti.wasStopped;
            if (!isUser && !hasPlan && !isStopped) continue;

            if (isUser) promptNum++;
            if (rowsAdded > 0) list.addView(UiWidgets.hairline(ctx, th, 8));
            rowsAdded++;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 10), Theme.dp(ctx, 8), Theme.dp(ctx, 10));
            row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
            row.setClickable(true);
            Spring.attachPressSpring(row, 0.985f);
            row.setOnClickListener(v -> {
                host.haptics().tick(v);
                closeModal();
                if (onJumpToItemIndex != null) onJumpToItemIndex.onPick(itemIdx);
            });

            String badgeTxt = isUser ? String.valueOf(promptNum) : (hasPlan ? "Plan" : "Stop");
            int badgeFg = isUser ? th.INK : (hasPlan ? th.BLUE_TEXT : th.STOPPED);
            int badgeBg = isUser ? th.SURFACE_ALT : (hasPlan ? th.BLUE_SUBTLE : th.STOPPED_BG);
            TextView badge = UiWidgets.boldText(ctx, badgeTxt, 11f, badgeFg);
            badge.setGravity(Gravity.CENTER);
            badge.setMinWidth(Theme.dp(ctx, isUser ? 26 : 38));
            badge.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 4), Theme.dp(ctx, 6), Theme.dp(ctx, 4));
            badge.setBackground(Theme.rect(badgeBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 7)));
            badge.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.rightMargin = Theme.dp(ctx, 10);
            row.addView(badge, bLp);

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            String preview = ti.text != null ? ti.text.trim().replaceAll("\\s+", " ") : "";
            if (preview.isEmpty()) {
                preview = hasPlan ? "Implementation plan" : (isStopped ? "Stopped turn" : "Prompt #" + promptNum);
            }
            TextView pTv = UiWidgets.text(ctx, preview, 13.5f, th.INK, isUser);
            pTv.setMaxLines(2);
            pTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(pTv);

            StringBuilder meta = new StringBuilder();
            String ago = Models.formatIsoAgo(ti.timestamp);
            if (!ago.isEmpty()) meta.append(ago);
            // Peek next assistant turn if this is a user prompt to show edits/plan badge
            if (isUser && i + 1 < payload.items.size()) {
                Models.TimelineItem next = payload.items.get(i + 1);
                if (!"user".equals(next.kind)) {
                    if (next.filesChanged != null && !next.filesChanged.isEmpty()) {
                        if (meta.length() > 0) meta.append(" \u00b7 ");
                        meta.append(next.filesChanged.size()).append(next.filesChanged.size() == 1 ? " file" : " files");
                    }
                    if (next.wasStopped) {
                        if (meta.length() > 0) meta.append(" \u00b7 ");
                        meta.append("Stopped");
                    }
                }
            }
            if (meta.length() > 0) {
                TextView mTv = UiWidgets.text(ctx, meta.toString(), 11f, th.FAINT, false);
                mTv.setPadding(0, Theme.dp(ctx, 2), 0, 0);
                col.addView(mTv);
            }
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            list.addView(row);
        }

        if (rowsAdded == 0) {
            list.addView(emptyState("list", "No turns yet", "Prompts and milestones in this conversation will appear here."));
        } else {
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        }
    }

    View errorState(String msg, final Runnable onRetry) {
        Theme th = host.theme();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 10), Theme.dp(ctx, 12), Theme.dp(ctx, 10));
        box.setBackground(Theme.rect(Theme.withAlpha(th.RED, th.lightMode ? 18 : 26),
            Theme.withAlpha(th.RED, 95), Math.max(1, Theme.dp(ctx, 1f)), Theme.dp(ctx, 12)));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Theme.dp(ctx, 6);
        bLp.bottomMargin = Theme.dp(ctx, 6);
        box.setLayoutParams(bLp);

        TextView tv = UiWidgets.text(ctx, msg != null && !msg.isEmpty() ? msg : "Something went wrong", 12.5f, th.RED, false);
        box.addView(tv);
        if (onRetry != null) {
            TextView retryBtn = UiWidgets.boldText(ctx, "Retry", 12.5f, th.BLUE_TEXT);
            retryBtn.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 7), Theme.dp(ctx, 12), Theme.dp(ctx, 7));
            retryBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
            retryBtn.setClickable(true);
            Spring.attachPressSpring(retryBtn, 0.94f);
            retryBtn.setOnClickListener(v -> {
                host.haptics().tick(v);
                onRetry.run();
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.topMargin = Theme.dp(ctx, 8);
            box.addView(retryBtn, rLp);
        }
        return box;
    }

    View emptyState(String iconName, String title, String subtitle) {
        Theme th = host.theme();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Theme.dp(ctx, 16), Theme.dp(ctx, 22), Theme.dp(ctx, 16), Theme.dp(ctx, 22));
        if (iconName != null && !iconName.isEmpty()) {
            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(new AgIcons(iconName, th.FAINT).size(Theme.dp(ctx, 24)));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 24), Theme.dp(ctx, 24));
            iLp.bottomMargin = Theme.dp(ctx, 8);
            box.addView(iv, iLp);
        }
        if (title != null && !title.isEmpty()) {
            TextView tTv = UiWidgets.boldText(ctx, title, 13.5f, th.MUTED);
            tTv.setGravity(Gravity.CENTER);
            box.addView(tTv);
        }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = UiWidgets.text(ctx, subtitle, 12f, th.FAINT, false);
            sTv.setGravity(Gravity.CENTER);
            sTv.setPadding(0, Theme.dp(ctx, 4), 0, 0);
            box.addView(sTv);
        }
        return box;
    }

    LinearLayout makeCardBox() {
        Theme th = host.theme();
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Theme.dp(ctx, 13), Theme.dp(ctx, 12), Theme.dp(ctx, 13), Theme.dp(ctx, 12));
        card.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 14)));
        card.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    TextView sectionHeader(String title) {
        TextView tv = UiWidgets.text(ctx, title, 12f, host.theme().FAINT, true);
        tv.setPadding(0, Theme.dp(ctx, 12), 0, Theme.dp(ctx, 5));
        return tv;
    }

    private View statSpacer() {
        return new View(ctx) {{
            setLayoutParams(new LinearLayout.LayoutParams(1, Theme.dp(ctx, 4)));
        }};
    }

    View overviewRow(String iconName, String title, String rightText, int rightColor, View.OnClickListener onClick) {
        Theme th = host.theme();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);
        row.setOnClickListener(onClick);

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new AgIcons(iconName, th.MUTED).size(Theme.dp(ctx, 16)));
        row.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

        boolean longSubtitle = rightText != null && rightText.length() > 20;
        if (longSubtitle) {
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView tTv = UiWidgets.text(ctx, title, 13.5f, th.INK, true);
            tTv.setSingleLine(true);
            tTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(tTv);
            TextView subTv = UiWidgets.text(ctx, rightText, 11.5f, rightColor, false);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(subTv);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cLp.leftMargin = Theme.dp(ctx, 10);
            cLp.rightMargin = Theme.dp(ctx, 6);
            row.addView(col, cLp);
        } else {
            TextView tTv = UiWidgets.text(ctx, title, 13.5f, th.INK, true);
            tTv.setSingleLine(true);
            tTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tLp.leftMargin = Theme.dp(ctx, 10);
            tLp.rightMargin = Theme.dp(ctx, 6);
            row.addView(tTv, tLp);

            if (rightText != null && !rightText.isEmpty()) {
                TextView rTv = UiWidgets.text(ctx, rightText, 12f, rightColor, false);
                rTv.setSingleLine(true);
                rTv.setMaxWidth(Theme.dp(ctx, 140));
                rTv.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(rTv);
            }
        }
        return row;
    }

    interface SwitchToggleListener {
        void onToggle(boolean newState);
    }

    View switchRow(String title, String sub, boolean initialOn, final SwitchToggleListener listener) {
        final Theme th = host.theme();
        final boolean[] state = { initialOn };
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 11), Theme.dp(ctx, 12), Theme.dp(ctx, 11));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(UiWidgets.text(ctx, title, 13.5f, th.INK, true));
        col.addView(UiWidgets.text(ctx, sub, 11.5f, th.FAINT, false));
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = Theme.dp(ctx, 12);
        row.addView(col, colLp);

        final FrameLayout track = new FrameLayout(ctx);
        track.setBackground(Theme.rect(initialOn ? th.BLUE : th.CHIP_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
        final View knob = new View(ctx);
        knob.setBackground(Theme.circle(initialOn ? th.ON_BLUE : th.MUTED, Color.TRANSPARENT, 0));
        FrameLayout.LayoutParams kLp = new FrameLayout.LayoutParams(
            Theme.dp(ctx, 16), Theme.dp(ctx, 16), Gravity.LEFT | Gravity.CENTER_VERTICAL);
        kLp.leftMargin = Theme.dp(ctx, 3);
        knob.setTranslationX(initialOn ? Theme.dp(ctx, 16) : 0f);
        track.addView(knob, kLp);
        row.addView(track, new LinearLayout.LayoutParams(Theme.dp(ctx, 38), Theme.dp(ctx, 22)));

        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View hostView, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(hostView, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(state[0]);
            }
        });

        row.setOnClickListener(v -> {
            host.haptics().tick(v);
            boolean next = !state[0];
            state[0] = next;
            track.setBackground(Theme.rect(next ? th.BLUE : th.CHIP_BG, Color.TRANSPARENT, 0, Theme.dp(ctx, 99)));
            knob.setBackground(Theme.circle(next ? th.ON_BLUE : th.MUTED, Color.TRANSPARENT, 0));
            Spring.springTranslate(knob, next ? Theme.dp(ctx, 16) : 0f, 0f, 880f, 30f);
            v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
            if (listener != null) listener.onToggle(next);
        });
        return row;
    }

    TextView fieldTitle(String s) {
        TextView tv = UiWidgets.text(ctx, s, 11.5f, host.theme().FAINT, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(ctx, 10);
        lp.bottomMargin = Theme.dp(ctx, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    EditText settingsInput(String val, String hint) {
        Theme th = host.theme();
        EditText et = new EditText(ctx);
        et.setText(val);
        et.setHint(hint);
        et.setHintTextColor(th.FAINT);
        et.setTextColor(th.INK);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        et.setSingleLine(true);
        et.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 9), Theme.dp(ctx, 11), Theme.dp(ctx, 9));
        et.setBackground(Theme.rect(th.SURFACE_ALT, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        return et;
    }

    View diagLine(String k, String v) {
        Theme th = host.theme();
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, Theme.dp(ctx, 3), 0, Theme.dp(ctx, 3));
        r.addView(UiWidgets.text(ctx, k, 12f, th.FAINT, false),
            new LinearLayout.LayoutParams(Theme.dp(ctx, 125), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView vt = UiWidgets.text(ctx, v, 12f, th.MUTED, false);
        vt.setSingleLine(true);
        vt.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        r.addView(vt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return r;
    }

    private static String extractTaskIdFromText(String txt) {
        if (txt == null || txt.isEmpty()) return "";
        Matcher m = Pattern.compile("(?:tasks[/\\\\]|\\btask\\s*id[:\\s=\"']+|\\(task\\s+)([a-zA-Z0-9_-]{3,40})(?:\\.(?:log|output))?", Pattern.CASE_INSENSITIVE).matcher(txt);
        return m.find() ? m.group(1) : "";
    }

    void showLiveLogDrawerSheet(final String convId, final String taskId, final String title) {
        final Theme th = host.theme();
        final StringBuilder buf = new StringBuilder();
        final long[] offset = {-1L};
        final boolean[] follow = {true};
        final boolean[] alive = {true};

        LinearLayout trail = new LinearLayout(ctx);
        trail.setOrientation(LinearLayout.HORIZONTAL);
        trail.setGravity(Gravity.CENTER_VERTICAL);
        final TextView followBtn = UiWidgets.boldText(ctx, "Following", 11.5f, th.GREEN);
        followBtn.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
        followBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
        trail.addView(followBtn);
        trail.addView(UiWidgets.framelessIconBtn(ctx, th, "copy", th.MUTED, 15, 38, "Copy log", v -> {
            host.haptics().tick(v);
            UiWidgets.copyText(ctx, buf.toString());
        }));

        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet(title != null && !title.isEmpty() ? title : ("Log " + taskId), trail, !morph);
        final int gen = modalGen;
        final TextView metaTv = UiWidgets.text(ctx, "Connecting live log\u2026", 11.5f, th.FAINT, false);
        metaTv.setPadding(0, 0, 0, Theme.dp(ctx, 8));
        sheet.addView(metaTv);

        final ScrollView sv = makeSheetScroll(430);
        sv.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        sv.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10), Theme.dp(ctx, 10));
        sheet.addView(sv);

        final HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalFadingEdgeEnabled(true);
        hsv.setFadingEdgeLength(Theme.dp(ctx, 18));
        final TextView logTv = new TextView(ctx);
        logTv.setTypeface(Typeface.MONOSPACE);
        logTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        logTv.setTextColor(th.INK);
        logTv.setTextIsSelectable(true);
        hsv.addView(logTv);
        sv.addView(hsv);

        sv.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (follow[0] && scrollY < oldScrollY - Theme.dp(ctx, 8)) {
                View child = sv.getChildAt(0);
                if (child != null && (child.getHeight() - (scrollY + sv.getHeight())) > Theme.dp(ctx, 48)) {
                    follow[0] = false;
                    followBtn.setText("Paused");
                    followBtn.setTextColor(th.MUTED);
                }
            }
        });

        followBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            follow[0] = !follow[0];
            followBtn.setText(follow[0] ? "Following" : "Paused");
            followBtn.setTextColor(follow[0] ? th.GREEN : th.MUTED);
            if (follow[0]) sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        });

        final int[] missingRetries = {0};
        final Runnable[] tickRef = new Runnable[1];
        tickRef[0] = () -> {
            if (!alive[0] || !isModalAlive(gen)) return;
            SHEET_RPC_EXEC.execute(() -> {
                try {
                    final Models.TaskLogChunk chunk = host.api().getTaskLog(convId, taskId, offset[0]);
                    MAIN_HANDLER.post(() -> {
                        if (!alive[0] || !isModalAlive(gen)) return;
                        if (chunk.nextOffset > offset[0]) offset[0] = chunk.nextOffset;
                        if (chunk.content != null && !chunk.content.isEmpty()) {
                            if (buf.length() > 160_000) buf.delete(0, buf.length() - 80_000);
                            buf.append(chunk.content);
                            logTv.setText(buf.toString());
                            if (follow[0]) sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                        }
                        if (!chunk.exists && !chunk.running) {
                            missingRetries[0]++;
                            if (missingRetries[0] >= 5) {
                                metaTv.setText("Log file not found");
                                metaTv.setTextColor(th.MUTED);
                                return;
                            }
                        } else {
                            missingRetries[0] = 0;
                        }
                        String fresh = Models.formatFreshnessAgo(chunk.mtimeMs);
                        String meta = (chunk.running ? "Streaming \u00b7 " : "Finished \u00b7 ")
                            + Models.formatBytesCompact(chunk.sizeBytes)
                            + (!fresh.isEmpty() ? (" \u00b7 " + fresh) : "");
                        metaTv.setText(meta);
                        metaTv.setTextColor(chunk.running ? th.GREEN : th.FAINT);
                        if (chunk.running || !chunk.exists) {
                            MAIN_HANDLER.postDelayed(tickRef[0], 1100L);
                        }
                    });
                } catch (Exception e) {
                    MAIN_HANDLER.post(() -> {
                        if (!alive[0] || !isModalAlive(gen)) return;
                        metaTv.setText("Log error: " + e.getMessage());
                        metaTv.setTextColor(th.RED);
                        MAIN_HANDLER.postDelayed(tickRef[0], 2500L);
                    });
                }
            });
        };
        sv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                alive[0] = false;
                MAIN_HANDLER.removeCallbacks(tickRef[0]);
            }
        });
        tickRef[0].run();
    }

    void showConfirmSheet(String title, String message, String confirmLabel, boolean destructive, final Runnable onConfirm) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet(title, null, !morph);
        if (message != null && !message.isEmpty()) {
            TextView msgTv = UiWidgets.text(ctx, message, 13f, th.MUTED, false);
            msgTv.setPadding(0, 0, 0, Theme.dp(ctx, 14));
            sheet.addView(msgTv);
        }
        int confirmBg = destructive ? th.RED : th.BLUE;
        int confirmFg = destructive ? Theme.contrastOn(th.RED) : th.ON_BLUE;
        TextView confirmBtn = UiWidgets.boldText(ctx, confirmLabel, 13.5f, confirmFg);
        confirmBtn.setGravity(Gravity.CENTER);
        confirmBtn.setPadding(0, Theme.dp(ctx, 12), 0, Theme.dp(ctx, 12));
        confirmBtn.setBackground(Theme.rect(confirmBg, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        Spring.attachPressSpring(confirmBtn, 0.96f);
        confirmBtn.setOnClickListener(v -> {
            host.haptics().dismiss(v);
            closeModal();
            if (onConfirm != null) onConfirm.run();
        });
        sheet.addView(confirmBtn);

        TextView cancelBtn = UiWidgets.text(ctx, "Cancel", 13f, th.MUTED, true);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setPadding(0, Theme.dp(ctx, 12), 0, Theme.dp(ctx, 4));
        cancelBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 8)));
        cancelBtn.setOnClickListener(v -> {
            host.haptics().tick(v);
            closeModal();
        });
        sheet.addView(cancelBtn);
    }

    void showTextInputSheet(String title, String hint, String prefill, String submitLabel, boolean numeric, final TextSubmitCallback cb) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet(title, null, !morph);
        final EditText et = settingsInput(prefill, hint);
        if (numeric) et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        sheet.addView(et);
        TextView goBtn = UiWidgets.boldText(ctx, submitLabel, 13.5f, th.ON_BLUE);
        goBtn.setGravity(Gravity.CENTER);
        goBtn.setPadding(0, Theme.dp(ctx, 10), 0, Theme.dp(ctx, 10));
        goBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = Theme.dp(ctx, 10);
        Spring.attachPressSpring(goBtn, 0.96f);
        goBtn.setOnClickListener(v -> {
            host.haptics().confirm(v);
            host.hideKeyboard(et);
            String val = et.getText().toString().trim();
            closeModal();
            if (cb != null && !val.isEmpty()) cb.onSubmit(val);
        });
        sheet.addView(goBtn, glp);
    }

    void showSwitchThreadSheet(final List<Models.ConversationItem> pool, final String currentId,
                               final Set<String> unreadDoneIds, final ThreadPickCallback cb) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Switch Conversation", null, !morph);
        if (pool == null || pool.isEmpty()) {
            sheet.addView(emptyState("sidebar", "No other conversations", "Start a new chat from Home to see more threads here."));
            return;
        }
        ScrollView sv = makeSheetScroll(400);
        sheet.addView(sv);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        for (int i = 0; i < pool.size(); i++) {
            final Models.ConversationItem c = pool.get(i);
            if (c.id.equals(currentId)) continue;
            if (list.getChildCount() > 0) list.addView(UiWidgets.hairline(ctx, th, 8));
            String ic = c.isCodex() ? "codex" : (c.isClaude() ? "claude" : "gemini");
            String tag;
            int col;
            if (c.isWaiting()) {
                boolean isPerm = c.statusLabel != null && c.statusLabel.contains("Approval");
                tag = isPerm ? "Approve" : "Needs input";
                col = isPerm ? th.AMBER : th.BLUE_TEXT;
            } else if (c.isRunning()) {
                tag = "Working";
                col = th.GREEN;
            } else if (c.isStopping()) {
                tag = "Stopping";
                col = th.AMBER;
            } else if (unreadDoneIds != null && unreadDoneIds.contains(c.id)) {
                tag = "Done";
                col = th.BLUE_TEXT;
            } else {
                tag = Models.formatIsoRelativeShort(c.updateTime);
                col = th.FAINT;
            }
            list.addView(overviewRow(ic, c.displayTitle(), tag, col, v -> {
                host.haptics().tick(v);
                closeModal();
                if (cb != null) cb.onPick(c);
            }));
        }
    }


    void showHandoffSheet(final String convId, final String defaultProv, final String defaultModel) {
        if (convId == null || convId.isEmpty()) return;
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout outer = openBottomSheet("Hand Off With Context", null, !morph);
        ScrollView sv = makeSheetScroll(420);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        sheet.addView(UiWidgets.text(ctx,
            "Starts a new thread on the chosen agent with this workspace path and recent conversation summary.",
            12f, th.MUTED, false));

        final String[] selProv = {defaultProv != null && !defaultProv.isEmpty() ? defaultProv : "codex"};
        LinearLayout pSeg = new LinearLayout(ctx);
        pSeg.setOrientation(LinearLayout.HORIZONTAL);
        pSeg.setPadding(Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3), Theme.dp(ctx, 3));
        pSeg.setBackground(Theme.rect(th.SURFACE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prLp.topMargin = Theme.dp(ctx, 10);
        prLp.bottomMargin = Theme.dp(ctx, 10);
        String[][] provOpts = {{"codex", "Codex"}, {"claude", "Claude"}, {"gemini", "Gemini"}};
        final TextView[] btns = new TextView[provOpts.length];
        for (int i = 0; i < provOpts.length; i++) {
            final int pos = i;
            final String[] po = provOpts[i];
            boolean act = po[0].equals(selProv[0]);
            TextView tv = UiWidgets.text(ctx, po[1], 12.5f, act ? th.INK : th.FAINT, act);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Theme.dp(ctx, 7), 0, Theme.dp(ctx, 7));
            if (act) tv.setBackground(Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)));
            Spring.attachPressSpring(tv, 0.96f);
            tv.setOnClickListener(v -> {
                host.haptics().tick(v);
                selProv[0] = po[0];
                for (int k = 0; k < btns.length; k++) {
                    boolean a = (k == pos);
                    btns[k].setTextColor(a ? th.INK : th.FAINT);
                    btns[k].setTypeface(a ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                    btns[k].setBackground(a ? Theme.rect(th.SURFACE_HOVER, Color.TRANSPARENT, 0, Theme.dp(ctx, 8)) : null);
                }
            });
            btns[i] = tv;
            pSeg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        sheet.addView(pSeg, prLp);

        final EditText instEt = settingsInput("", "Optional instruction for next agent\u2026");
        instEt.setSingleLine(false);
        instEt.setMinLines(2);
        instEt.setMaxLines(4);
        sheet.addView(instEt);

        TextView goBtn = UiWidgets.boldText(ctx, "Continue & Open Thread", 13.5f, th.ON_BLUE);
        goBtn.setGravity(Gravity.CENTER);
        goBtn.setPadding(0, Theme.dp(ctx, 11), 0, Theme.dp(ctx, 11));
        goBtn.setBackground(Theme.rect(th.BLUE, Color.TRANSPARENT, 0, Theme.dp(ctx, 10)));
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.topMargin = Theme.dp(ctx, 12);
        Spring.attachPressSpring(goBtn, 0.96f);
        goBtn.setOnClickListener(v -> {
            host.haptics().confirm(v);
            host.hideKeyboard(instEt);
            String p = instEt.getText().toString().trim();
            closeModal();
            host.onHandoffConversation(convId, selProv[0],
                selProv[0].equals(defaultProv) ? defaultModel : "", p);
        });
        sheet.addView(goBtn, gLp);
    }

    void showReviewScopeSheet(final String convId) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout outer = openBottomSheet("Codex AI Code Review", null, !morph);
        ScrollView sv = makeSheetScroll(420);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        sheet.addView(overviewRow("diff", "Review uncommitted changes", "Working tree + staged diff", th.GREEN, v -> {
            host.haptics().confirm(v);
            closeModal();
            host.onRunReviewScope(convId, "uncommitted", "");
        }));
        sheet.addView(UiWidgets.hairline(ctx, th, 8));

        final EditText argEt = settingsInput("", "Branch name, commit SHA, or custom instructions");
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.topMargin = Theme.dp(ctx, 8);
        aLp.bottomMargin = Theme.dp(ctx, 6);
        sheet.addView(argEt, aLp);

        String[][] scopes = {
            {"code", "baseBranch", "Review diff against branch", "Uses branch name above"},
            {"clock", "commit", "Review specific commit SHA", "Uses commit hash above"},
            {"edit", "custom", "Custom review instructions", "Uses prompt above"}
        };
        for (int i = 0; i < scopes.length; i++) {
            final String[] sc = scopes[i];
            if (i > 0) sheet.addView(UiWidgets.hairline(ctx, th, 8));
            sheet.addView(overviewRow(sc[0], sc[2], sc[3], th.FAINT, v -> {
                String val = argEt.getText().toString().trim();
                if (val.isEmpty()) {
                    Toast.makeText(ctx, "Enter value above first", Toast.LENGTH_SHORT).show();
                    return;
                }
                host.haptics().confirm(v);
                host.hideKeyboard(argEt);
                closeModal();
                host.onRunReviewScope(convId, sc[1], val);
            }));
        }
    }

    interface HomeFilterCallback {
        void onSelectFilter(String filterKey);
        void onToggleGroupByProject(boolean enabled);
    }

    interface ComposerActionsCallback {
        void onAttach();
        void onBrowseFiles();
        void onInsertSlash();
        void onInsertMention();
        void onSetTarget(String target);
        void onOpenProviderSettings();
    }

    interface QueueSheetCallback {
        void onTogglePause(boolean paused);
        void onClearAll();
        void onUpdateText(String qid, String newText);
        void onMoveUp(String qid);
        void onSendNow(String qid, String mode);
        default void onSendNow(String qid, String mode, String editedText) { onSendNow(qid, mode); }
        void onRemove(String qid);
    }

    void showHomeFiltersSheet(final String currentFilter, int todayCount, int stoppedCount,
                              int pinnedCount, int starredCount, int archivedCount,
                              final boolean groupByProject, final HomeFilterCallback cb) {
        showHomeFiltersSheet(currentFilter, 0, 0, todayCount, stoppedCount, pinnedCount, starredCount, archivedCount, groupByProject, cb);
    }

    void showHomeFiltersSheet(final String currentFilter, int runningCount, int attentionCount,
                              int todayCount, int stoppedCount,
                              int pinnedCount, int starredCount, int archivedCount,
                              final boolean groupByProject, final HomeFilterCallback cb) {
        final Theme th = host.theme();
        LinearLayout outer = openBottomSheet("Filters & View", null);
        ScrollView sv = makeSheetScroll(490);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        sheet.addView(sectionHeader("Filter by"));
        LinearLayout filterCard = makeCardBox();
        String[][] items = {
            {"running", "Running", String.valueOf(runningCount), "workflow"},
            {"attention", "Needs Attention", String.valueOf(attentionCount), "alert"},
            {"today", "Today", String.valueOf(todayCount), "clock"},
            {"pinned", "Pinned", String.valueOf(pinnedCount), "pin_filled"},
            {"starred", "Starred", String.valueOf(starredCount), "star_filled"},
            {"stopped", "Stopped", String.valueOf(stoppedCount), "stop_circle"},
            {"archived", "Archived", String.valueOf(archivedCount), "archive"}
        };
        for (int i = 0; i < items.length; i++) {
            final String key = items[i][0];
            final String label = items[i][1];
            final int cnt = Integer.parseInt(items[i][2]);
            final String iconName = items[i][3];
            final boolean sel = key.equals(currentFilter);
            if (i > 0) filterCard.addView(UiWidgets.hairline(ctx, th, 8));

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 11), Theme.dp(ctx, 12), Theme.dp(ctx, 11));
            row.setBackground(Theme.hoverBg(sel ? th.BLUE_SUBTLE : Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
            row.setClickable(true);
            Spring.attachPressSpring(row, 0.985f);
            row.setOnClickListener(v -> {
                host.haptics().tick(v);
                closeModal();
                if (cb != null) cb.onSelectFilter(sel ? "all" : key);
            });

            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(new AgIcons(iconName, sel ? th.BLUE_TEXT : th.MUTED).size(Theme.dp(ctx, 15)));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 15), Theme.dp(ctx, 15));
            iLp.rightMargin = Theme.dp(ctx, 10);
            row.addView(iv, iLp);

            TextView tTv = UiWidgets.text(ctx, label, 13.5f, sel ? th.BLUE_TEXT : th.INK, sel);
            row.addView(tTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (cnt > 0) {
                TextView cTv = UiWidgets.text(ctx, String.valueOf(cnt), 12f, sel ? th.BLUE_TEXT : th.FAINT, true);
                cTv.setFontFeatureSettings("tnum");
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.rightMargin = Theme.dp(ctx, 8);
                row.addView(cTv, cLp);
            }
            if (sel) {
                ImageView chk = new ImageView(ctx);
                chk.setImageDrawable(new AgIcons("check", th.BLUE_TEXT).size(Theme.dp(ctx, 14)));
                row.addView(chk, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));
            }
            filterCard.addView(row);
        }
        sheet.addView(filterCard);

        sheet.addView(sectionHeader("Feed layout"));
        LinearLayout viewCard = makeCardBox();
        viewCard.addView(switchRow("Group by Project", "Organize threads into collapsible project folders",
            groupByProject, on -> {
                if (cb != null) cb.onToggleGroupByProject(on);
            }));
        viewCard.addView(UiWidgets.hairline(ctx, th, 8));
        viewCard.addView(switchRow("Sort Strictly by Recent", "Pure chronological order (ignores pinned & active boosting)",
            host.isHomeSortByRecent(), on -> host.setHomeSortByRecent(on)));
        sheet.addView(viewCard);

        sheet.addView(sectionHeader("PC tools"));
        LinearLayout pcCard = makeCardBox();
        pcCard.addView(overviewRow("terminal", "PC Terminal", "Run shell commands directly", th.MUTED, v -> {
            host.haptics().tick(v);
            showTerminalSheet(host.getSelectedWorkspace());
        }));
        pcCard.addView(UiWidgets.hairline(ctx, th, 8));
        pcCard.addView(overviewRow("globe", "Localhost Preview", "Open PC dev server on phone", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            showDevPreviewSheet(0);
        }));
        sheet.addView(pcCard);
    }

    void showComposerActionsSheet(final boolean existingChat, final String currentTarget,
                                  final ComposerActionsCallback cb) {
        final Theme th = host.theme();
        LinearLayout outer = openBottomSheet("Actions", null);
        ScrollView sv = makeSheetScroll(480);
        outer.addView(sv);
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sv.addView(sheet);

        LinearLayout actCard = makeCardBox();
        actCard.addView(overviewRow("attach", "Attach Photo or File", "Upload images, PDFs, logs, or code from device", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            closeModal();
            if (cb != null) cb.onAttach();
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("folder", "Browse Workspace Files", "Attach or inspect files from the workspace", th.MUTED, v -> {
            host.haptics().tick(v);
            closeModal();
            if (cb != null) cb.onBrowseFiles();
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("code", "Insert / Command", "Run /compact, /review, /diff, /btw, or provider skills", th.MUTED, v -> {
            host.haptics().tick(v);
            closeModal();
            if (cb != null) cb.onInsertSlash();
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("link", "Mention @ File or Chat", "Reference a workspace file, artifact, or thread", th.MUTED, v -> {
            host.haptics().tick(v);
            closeModal();
            if (cb != null) cb.onInsertMention();
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("terminal", "PC Terminal", "Run shell commands without using an agent turn", th.MUTED, v -> {
            host.haptics().tick(v);
            Models.ConversationItem openC = host.getOpenConversationItem();
            String cwd = (openC != null && openC.cwd != null && !openC.cwd.isEmpty()) ? openC.cwd : host.getSelectedWorkspace();
            showTerminalSheet(cwd);
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("globe", "Localhost Preview", "Preview PC dev servers (Vite, Next, etc.)", th.BLUE_TEXT, v -> {
            host.haptics().tick(v);
            showDevPreviewSheet(0);
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("list", "Prompt Macros", "Insert or manage reusable / templates", th.MUTED, v -> {
            host.haptics().tick(v);
            Models.ConversationItem openC = host.getOpenConversationItem();
            String wsLbl = (openC != null && openC.projectId != null && !openC.projectId.isEmpty())
                ? openC.projectId : host.getSelectedWorkspace();
            showPromptMacrosSheet(wsLbl, text -> host.onInsertMacroText(text));
        }));
        actCard.addView(UiWidgets.hairline(ctx, th, 8));
        actCard.addView(overviewRow("settings", "Provider & Approval Mode", "Configure Ask / Auto / YOLO & reasoning effort", th.AMBER, v -> {
            host.haptics().tick(v);
            closeModal();
            if (cb != null) cb.onOpenProviderSettings();
        }));
        sheet.addView(actCard);

        if (existingChat) {
            sheet.addView(sectionHeader("Composer target"));
            LinearLayout tgtCard = makeCardBox();
            String[][] targets = {
                {"reply", "Reply in chat", "Continue current thread (queues if busy)"},
                {"followup", "Follow-up", "Fork a branch carrying context forward"},
                {"new", "New chat", "Start a fresh thread with selected provider"}
            };
            for (int i = 0; i < targets.length; i++) {
                final String tKey = targets[i][0];
                final boolean sel = tKey.equals(currentTarget);
                if (i > 0) tgtCard.addView(UiWidgets.hairline(ctx, th, 8));
                LinearLayout r = new LinearLayout(ctx);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Theme.dp(ctx, 12), Theme.dp(ctx, 10), Theme.dp(ctx, 12), Theme.dp(ctx, 10));
                r.setBackground(Theme.hoverBg(sel ? th.BLUE_SUBTLE : Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 10)));
                r.setClickable(true);
                Spring.attachPressSpring(r, 0.985f);
                r.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    closeModal();
                    if (cb != null) cb.onSetTarget(tKey);
                });
                LinearLayout col = new LinearLayout(ctx);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(UiWidgets.text(ctx, targets[i][1], 13f, sel ? th.BLUE_TEXT : th.INK, true));
                col.addView(UiWidgets.text(ctx, targets[i][2], 11f, th.FAINT, false));
                r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (sel) {
                    ImageView chk = new ImageView(ctx);
                    chk.setImageDrawable(new AgIcons("check", th.BLUE_TEXT).size(Theme.dp(ctx, 14)));
                    r.addView(chk, new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14)));
                }
                tgtCard.addView(r);
            }
            sheet.addView(tgtCard);
        }
    }

    void showTasksAndQueueSheet(final List<Models.StepItem> activeSteps, final Models.QueueState queue,
                                final boolean supportsSteer, final QueueSheetCallback cb) {
        final Theme th = host.theme();
        boolean hasTasks = activeSteps != null && !activeSteps.isEmpty();
        boolean hasQueue = queue != null && !queue.items.isEmpty();
        String title = (hasTasks && hasQueue) ? "Tasks & Queue"
            : (hasQueue ? "Message Queue" : "Task Progress");
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet(title, null, !morph);

        ScrollView sv = makeSheetScroll(460);
        sv.setVerticalScrollBarEnabled(false);
        sheet.addView(sv);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);

        if (!hasTasks && !hasQueue) {
            body.addView(emptyState("check_circle", "Nothing queued or pending", "Active task steps and queued prompts will appear here."));
            return;
        }

        if (hasTasks) {
            int done = 0;
            for (Models.StepItem s : activeSteps) if ("done".equals(s.status) || "completed".equals(s.status)) done++;
            body.addView(sectionHeader("Checklist \u00b7 " + done + " / " + activeSteps.size()));
            LinearLayout tCard = makeCardBox();
            for (int i = 0; i < activeSteps.size(); i++) {
                Models.StepItem s = activeSteps.get(i);
                if (i > 0) tCard.addView(UiWidgets.hairline(ctx, th, 8));
                LinearLayout r = new LinearLayout(ctx);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 8), Theme.dp(ctx, 10), Theme.dp(ctx, 8));
                boolean isDone = "done".equals(s.status) || "completed".equals(s.status);
                boolean isInProg = "in_progress".equals(s.status);
                String icName = isDone ? "check_circle" : (isInProg ? "clock" : "circle_outline");
                int icCol = isDone ? th.GREEN : (isInProg ? th.BLUE_TEXT : th.FAINT);
                ImageView iv = new ImageView(ctx);
                iv.setImageDrawable(new AgIcons(icName, icCol).size(Theme.dp(ctx, 14)));
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
                iLp.rightMargin = Theme.dp(ctx, 9);
                r.addView(iv, iLp);
                TextView tv = UiWidgets.text(ctx, s.title, 13f, isDone ? th.FAINT : th.INK, isInProg);
                r.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                tCard.addView(r);
            }
            body.addView(tCard);
        }

        if (hasQueue) {
            LinearLayout qHdr = new LinearLayout(ctx);
            qHdr.setOrientation(LinearLayout.HORIZONTAL);
            qHdr.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams qhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qhLp.topMargin = hasTasks ? Theme.dp(ctx, 14) : Theme.dp(ctx, 4);
            qhLp.bottomMargin = Theme.dp(ctx, 6);
            TextView qLbl = UiWidgets.boldText(ctx,
                queue.paused ? ("QUEUE PAUSED \u00b7 " + queue.items.size()) : ("QUEUED MESSAGES \u00b7 " + queue.items.size()),
                11f, queue.paused ? th.AMBER : th.FAINT);
            qHdr.addView(qLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView pauseBtn = UiWidgets.boldText(ctx, queue.paused ? "Resume" : "Pause", 11.5f,
                queue.paused ? th.BLUE_TEXT : th.MUTED);
            pauseBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
            pauseBtn.setBackground(Theme.hoverBg(th.SURFACE, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
            pauseBtn.setOnClickListener(v -> {
                host.haptics().tick(v);
                boolean nextPaused = !queue.paused;
                queue.paused = nextPaused;
                if (cb != null) cb.onTogglePause(nextPaused);
                showTasksAndQueueSheet(activeSteps, queue, supportsSteer, cb);
            });
            qHdr.addView(pauseBtn);

            TextView clearBtn = UiWidgets.boldText(ctx, "Clear", 11.5f, th.RED);
            clearBtn.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6), Theme.dp(ctx, 10), Theme.dp(ctx, 6));
            clearBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cbLp.leftMargin = Theme.dp(ctx, 6);
            clearBtn.setOnClickListener(v -> {
                host.haptics().dismiss(v);
                pushSheetBack(() -> showTasksAndQueueSheet(activeSteps, queue, supportsSteer, cb));
                showConfirmSheet("Clear Message Queue?",
                    "Remove all " + queue.items.size() + " queued messages?",
                    "Clear Queue", true, () -> {
                        if (cb != null) cb.onClearAll();
                    });
            });
            qHdr.addView(clearBtn, cbLp);
            body.addView(qHdr, qhLp);

            LinearLayout qCard = makeCardBox();
            for (int i = 0; i < queue.items.size(); i++) {
                final int idx = i;
                final Models.QueuedMessage qm = queue.items.get(i);
                if (i > 0) qCard.addView(UiWidgets.hairline(ctx, th, 8));

                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 9), Theme.dp(ctx, 6), Theme.dp(ctx, 9));

                TextView idxTv = UiWidgets.boldText(ctx, (idx + 1) + ".", 11.5f, th.FAINT);
                LinearLayout.LayoutParams idLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                idLp.rightMargin = Theme.dp(ctx, 7);
                row.addView(idxTv, idLp);

                LinearLayout editTap = new LinearLayout(ctx);
                editTap.setOrientation(LinearLayout.HORIZONTAL);
                editTap.setGravity(Gravity.CENTER_VERTICAL);
                editTap.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 4), Theme.dp(ctx, 6), Theme.dp(ctx, 4));
                editTap.setBackground(Theme.hoverBg(Color.TRANSPARENT, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                editTap.setClickable(true);
                TextView msgTv = UiWidgets.text(ctx, qm.text, 13f, th.INK, false);
                msgTv.setMaxLines(2);
                msgTv.setEllipsize(TextUtils.TruncateAt.END);
                editTap.addView(msgTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                ImageView edIc = new ImageView(ctx);
                edIc.setImageDrawable(new AgIcons("edit", th.FAINT).size(Theme.dp(ctx, 12)));
                LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 12), Theme.dp(ctx, 12));
                edLp.leftMargin = Theme.dp(ctx, 5);
                editTap.addView(edIc, edLp);
                editTap.setOnClickListener(v -> {
                    host.haptics().tick(v);
                    pushSheetBack(() -> showTasksAndQueueSheet(activeSteps, queue, supportsSteer, cb));
                    showEditQueuedSheet(qm, supportsSteer, new QueuedEditCallback() {
                        @Override public void onSave(String newText) { if (cb != null) cb.onUpdateText(qm.id, newText); }
                        @Override public void onSendNow(String mode) { if (cb != null) cb.onSendNow(qm.id, mode); }
                        @Override public void onSendNow(String mode, String editedText) { if (cb != null) cb.onSendNow(qm.id, mode, editedText); }
                    });
                });
                row.addView(editTap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (idx > 0) {
                    row.addView(UiWidgets.framelessIconBtn(ctx, th, "chevron_up", th.MUTED, 15, 36, "Move up", v -> {
                        host.haptics().tick(v);
                        if (cb != null) cb.onMoveUp(qm.id);
                        if (idx > 0 && idx < queue.items.size()) {
                            Collections.swap(queue.items, idx, idx - 1);
                            showTasksAndQueueSheet(activeSteps, queue, supportsSteer, cb);
                        }
                    }));
                }

                TextView nowBtn = UiWidgets.boldText(ctx, supportsSteer ? "Steer" : "Send", 11.5f, th.BLUE_TEXT);
                nowBtn.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 6), Theme.dp(ctx, 9), Theme.dp(ctx, 6));
                nowBtn.setBackground(Theme.hoverBg(th.BLUE_SUBTLE, th.SURFACE_HOVER, Theme.dp(ctx, 7)));
                LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nbLp.leftMargin = Theme.dp(ctx, 4);
                nbLp.rightMargin = Theme.dp(ctx, 4);
                nowBtn.setOnClickListener(v -> {
                    host.haptics().confirm(v);
                    closeModal();
                    if (cb != null) cb.onSendNow(qm.id, supportsSteer ? "steer" : "send_now");
                });
                row.addView(nowBtn, nbLp);

                row.addView(UiWidgets.framelessIconBtn(ctx, th, "close", th.FAINT, 14, 36, "Remove queued message", v -> {
                    host.haptics().dismiss(v);
                    pushSheetBack(() -> showTasksAndQueueSheet(activeSteps, queue, supportsSteer, cb));
                    showConfirmSheet("Remove Queued Prompt?",
                        "Remove \"" + (qm.text.length() > 80 ? qm.text.substring(0, 80) + "\u2026" : qm.text) + "\" from queue?",
                        "Remove", true, () -> {
                            if (cb != null) cb.onRemove(qm.id);
                        });
                }));
                qCard.addView(row);
            }
            body.addView(qCard);
        }
    }

    void showRevertTurnSheet(final String convId) {
        final Theme th = host.theme();
        boolean morph = isModalAlive() && currentSheetHdr != null;
        LinearLayout sheet = openBottomSheet("Revert Codex Thread", null, !morph);
        final int gen = modalGen;
        final View loadingView = loadingState("Loading thread checkpoints\u2026");
        sheet.addView(loadingView);
        final TextView infoTv = UiWidgets.text(ctx, "", 12.5f, th.FAINT, false);
        infoTv.setVisibility(View.GONE);
        sheet.addView(infoTv);

        ScrollView sv = makeSheetScroll(380);
        sheet.addView(sv);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        SHEET_RPC_EXEC.execute(() -> {
            try {
                final Models.ProviderCommandsResult res = host.api().getConversationCommands(convId);
                MAIN_HANDLER.post(() -> {
                    if (!isModalAlive(gen)) return;
                    sheet.removeView(loadingView);
                    if (res.revertPoints.isEmpty()) {
                        list.addView(emptyState("rewind", "No checkpoints available", "Codex turn checkpoints will appear here after at least one turn completes."));
                        return;
                    }
                    infoTv.setText("Tap a checkpoint to revert conversation state before that turn:");
                    infoTv.setVisibility(View.VISIBLE);
                    for (int i = res.revertPoints.size() - 1; i >= 0; i--) {
                        final Models.RevertPoint rp = res.revertPoints.get(i);
                        list.addView(overviewRow("rewind", "Before Turn " + rp.index, rp.preview, th.AMBER, v -> {
                            host.haptics().dismiss(v);
                            pushSheetBack(() -> showRevertTurnSheet(convId));
                            showConfirmSheet("Revert Before Turn " + rp.index + "?",
                                "Roll thread state back before \"" + rp.preview + "\"?",
                                "Revert", true, () -> {
                                    host.onRevertCodexTurn(convId, rp.turnId);
                                });
                        }));
                    }
                });
            } catch (Exception e) {
                MAIN_HANDLER.post(() -> {
                    if (!isModalAlive(gen)) return;
                    sheet.removeView(loadingView);
                    list.addView(errorState("Failed to load turns: " + e.getMessage(), () -> showRevertTurnSheet(convId)));
                });
            }
        });
    }
}
