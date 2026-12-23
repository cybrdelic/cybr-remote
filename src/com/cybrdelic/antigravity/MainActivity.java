package com.cybrdelic.antigravity;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class MainActivity extends Activity implements SheetsController.Host {
    private static final int REQ_VOICE = 4091;
    private static final int REQ_ATTACH_FILE = 4092;
    private static final int MAX_UPLOAD_BYTES = 48 * 1024 * 1024;

    private Theme theme;
    private SharedPreferences prefs;
    private ApiClient api;
    private Haptics haptics;
    private SheetsController sheets;
    private MediaViewer mediaViewer;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService netExec = Executors.newCachedThreadPool();
    private final ExecutorService transcriptExec = Executors.newFixedThreadPool(2);
    private final ExecutorService prewarmExec = Executors.newSingleThreadExecutor();
    private final Set<String> prewarmedConvKeys = Collections.synchronizedSet(new HashSet<>());
    private volatile boolean destroyed;
    private volatile boolean resumed;
    private volatile boolean hasCompletedAnyFetch;

    // Preferences
    private boolean keepAwake = true;
    private boolean showThinking = true;
    private boolean showTools = true;
    private boolean fullProgressMode = true;
    private boolean notifyOnComplete = true;
    private boolean groupByProject = false;
    private boolean homeSortByRecent = true;
    private String selectedProvider = "gemini"; // gemini | codex | claude
    private String selectedModelId = "orchestrator";
    private String selectedModelLabel = "Orchestrator";
    private String selectedEffort = "";
    private String selectedApprovalMode = "ask";
    private String selectedProject = "outside-of-project";
    private String selectedWorkspace = "";
    private String composerTarget = "reply"; // reply (default inside open chat), new, followup
    private String chatEngine = "desktop"; // desktop | acp
    private String glassMode = "full"; // full | subtle
    private boolean transparentGlass = true;
    private boolean crossWindowBlurEnabled = true;
    private java.util.function.Consumer<Boolean> blurEnabledListener;
    private long usageBudgetTokens = 20_000_000L;

    // Workspace state
    private final List<Models.ConversationItem> conversations = new ArrayList<>();
    private final List<Models.ConversationItem> archivedConversations = new ArrayList<>();
    private final List<Models.ConversationItem> remoteSearchResults = new ArrayList<>();
    private String remoteSearchQuery = "";
    private final Set<String> collapsedProjects = new LinkedHashSet<>();
    private final Set<String> expandedHomeAccordions = new LinkedHashSet<>();
    private final Set<String> collapsedHomeAccordions = new LinkedHashSet<>();
    private String listFilter = "all"; // all, attention, gemini, codex, claude, running, stopped, pinned, starred, archived
    private String searchQuery = "";
    private boolean searchVisible = false;
    private boolean loadingList = false;
    private String listError = "";
    private Models.UsageSummary cachedUsage = null;
    private final Set<String> prevRunningIds = new LinkedHashSet<>();
    private final Set<String> unreadFinishedIds = new LinkedHashSet<>();
    private boolean homeSelectMode = false;
    private final Set<String> selectedHomeIds = new LinkedHashSet<>();
    private LinearLayout homeSelectBar;
    private TextView homeSelectCountTv;
    private TextView homeSelectArchiveBtn;
    private final List<Models.SlashCommand> cachedConvCommands = new ArrayList<>();
    private String cachedCommandsConvId = "";
    private volatile ApiClient.SseSubscription activeSse;
    private final List<String[]> pendingOfflineDrafts = new ArrayList<>();
    private boolean replayingOffline = false;
    private LinearLayout offlineReplayBanner;
    private TextView offlineReplayTv;
    private boolean turnSelectMode = false;
    private final Set<Integer> selectedTurnIndices = new LinkedHashSet<>();
    private LinearLayout turnSelectBar;
    private TextView turnSelectCountTv;
    private int promptJumpCursor = -1;
    private long lastLiveTimerTickMs = 0L;

    // Chat state
    private boolean inChatScreen = false;
    private String openConvId = null;
    private long openConvGen = 0L;
    private Models.TranscriptPayload activeTranscript = null;
    private Models.TranscriptPayload lastServerTranscriptRef = null;
    private String lastRenderedSig = "";
    private String lastHomeListSig = "";
    private String lastFilterStripSig = "";
    private String lastHeaderSig = "";
    private String lastChecklistSig = "";
    private String lastQuestionSig = "";
    private View cachedQuestionView = null;
    private final Set<String> answeredQuestionSigs = new HashSet<>();
    private final Map<String, String> lastQuestionAnswerByConvId = new HashMap<>();
    private String lastPermSig = "";
    private View cachedPermView = null;
    private View stoppedBannerView = null;
    private View takeoverBannerView = null;
    private View loadEarlierView = null;
    private View localOlderBannerView = null;
    private boolean hydratingLocalOlder = false;
    private final List<Models.TimelineItem> olderPrefixItems = new ArrayList<>();
    private String olderNextCursor = "";
    private boolean olderPagesExhausted = false;
    private boolean loadingOlderTurns = false;
    private final Set<String> resolvedPermIds = new HashSet<>();
    private boolean chatAutoFollowBottom = true;
    private final List<String> renderedTurnSigs = new ArrayList<>();
    private final List<String> renderedTurnKeys = new ArrayList<>();
    private final List<View> renderedTurnViews = new ArrayList<>();
    private int oldestUnmountedIdx = -1;
    private long chunkScheduledGen = -1L;
    private final Map<String, HomeRowHolder> homeRowHolders = new HashMap<>();
    private final List<String> renderedHomeIds = new ArrayList<>();
    private final List<String> renderedHomeFlatKeys = new ArrayList<>();
    private final List<String> renderedHomeGroupKeys = new ArrayList<>();
    private boolean lastHomeGrouped = false;
    private boolean homeScrollTouching = false;
    private boolean pendingHomeStructuralRender = false;
    private long lastConvOpenedAtMs = 0L;
    private boolean checklistExpanded = false;
    private final Set<Integer> expandedActivitySteps = new LinkedHashSet<>();
    private final Set<String> expandedExploreGroups = new LinkedHashSet<>();
    private final Set<String> expandedInlineBlocks = new LinkedHashSet<>();
    private final Map<String, String> draftTexts = new LinkedHashMap<>();
    private final Map<String, List<Models.AttachmentDraft>> draftAttachmentsByConv = new HashMap<>();
    private final List<Models.AttachmentDraft> draftAttachments = new ArrayList<>();
    private final Map<String, Bitmap> attachThumbs = new HashMap<>();
    private final AtomicBoolean listFetchInFlight = new AtomicBoolean(false);
    private volatile boolean listFetchQueued = false;
    private final AtomicBoolean transcriptFetchInFlight = new AtomicBoolean(false);
    private volatile String transcriptFetchInFlightConvId = null;
    private volatile String transcriptFetchQueuedId = null;
    private volatile boolean transcriptScrollQueued = false;
    private volatile boolean sseConnected = false;
    private long createdAtMs = 0L;
    private boolean startupMetaLoaded = false;
    private ConnectivityManager.NetworkCallback connectivityCallback;
    private boolean connectivityCallbackPrimed = false;
    private final Runnable networkRecoveryDebounce = this::onNetworkRecoveryTriggered;
    private String pendingUploadConvId = null;
    private String pendingUploadWorkspace = "";
    private Runnable pendingUploadCallback = null;
    private Runnable pendingAutoSend = null;
    private String pendingAutoSendConvKey = "";
    private final Map<String, Models.ConversationItem> recentLocalConvs = new LinkedHashMap<>();
    private final Map<String, Long> recentLocalConvExpiry = new HashMap<>();
    private String optimisticTurnConvId = "";
    private Models.TimelineItem optimisticUserItem = null;
    private int optimisticPrevTotalSteps = 0;
    private int optimisticPrevLastStepIndex = -1;
    private int optimisticPrevItemCount = 0;
    private long optimisticTurnUntilMs = 0L;
    private List<Models.FileEntry> cachedWorkspaceFiles = new ArrayList<>();
    private String cachedFilesConvId = "";
    private String inFlightFilesConvId = "";
    private long lastFilesFetchMs = 0L;
    private boolean forkOrHandoffInFlight = false;

    // Insets
    private int insetTop, insetBottom, insetLeft, insetRight, imeBottom;
    private int lastImeBottom = 0;
    private boolean imeVisible;

    // Root & Home views
    private FrameLayout rootFrame;

    private void buildPendingIntentCheck(Intent intent) {
        if (intent == null) return;
        String widgetAction = intent.getStringExtra(CybrWidgetProvider.EXTRA_WIDGET_ACTION);
        if (widgetAction != null && !widgetAction.isEmpty()) {
            intent.removeExtra(CybrWidgetProvider.EXTRA_WIDGET_ACTION);
            if (CybrWidgetProvider.ACTION_NEW_CHAT.equals(widgetAction)) {
                openNewChatCanvas();
                return;
            }
            if (CybrWidgetProvider.ACTION_VOICE_CHAT.equals(widgetAction)) {
                openNewChatCanvas();
                main.postDelayed(() -> { if (!destroyed) launchVoiceDictation(); }, 260L);
                return;
            }
        }
        ShareIntentHelper.SharePayload share = ShareIntentHelper.extractSharePayload(intent);
        if (!share.isEmpty()) {
            intent.setAction(Intent.ACTION_MAIN);
            if (!inChatScreen) openNewChatCanvas();
            if (share.text != null && !share.text.isEmpty() && chatInput != null) {
                String cur = chatInput.getText().toString();
                String next = cur.isEmpty() ? share.text : (cur + "\n" + share.text);
                chatInput.setText(next);
                chatInput.setSelection(next.length());
                chatInput.requestFocus();
            }
            for (Uri u : share.uris) {
                handlePickedAttachmentUri(u);
            }
            return;
        }
        String targetConv = intent.getStringExtra(BridgeMonitorService.EXTRA_OPEN_CONV_ID);
        if (targetConv == null || targetConv.isEmpty()) return;
        intent.removeExtra(BridgeMonitorService.EXTRA_OPEN_CONV_ID);
        netExec.execute(() -> {
            try {
                List<Models.ConversationItem> list = api.listConversations(false);
                Models.ConversationItem found = null;
                for (Models.ConversationItem c : list) {
                    if (targetConv.equals(c.id)) { found = c; break; }
                }
                if (found == null) {
                    found = new Models.ConversationItem();
                    found.id = targetConv;
                    found.title = targetConv;
                }
                final Models.ConversationItem openMe = found;
                main.post(() -> {
                    if (!destroyed) openConversation(openMe);
                });
            } catch (Exception e) {
                Log.w("CybrRemote", "Pending intent openConversation lookup failed for " + targetConv + ": " + e.getMessage());
            }
        });
    }
    private GiBackdropView giBackdrop;
    private FrameLayout contentStage;
    private float lastBlurPx = -1f;
    private final float[] edgeSwipeState = new float[4];
    private final VelocityTracker[] edgeVt = new VelocityTracker[1];
    private final float[] chatBodySwipeState = new float[3];
    private final VelocityTracker[] chatBodyVt = new VelocityTracker[1];
    private FrameLayout homeScreen;
    private ScrollView homeScroll;
    private LiveBlurBackdropView homeTopBlur;
    private final List<LiquidGlassLensView> homeLenses = new ArrayList<>();
    private final List<LiquidGlassLensView> chatLenses = new ArrayList<>();
    private LiquidGlassLensView homeSearchLens;
    private LiquidGlassLensView homeSwitchLens;
    private LiquidGlassLensView homeQuickLens;
    private LiquidGlassLensView homeRefreshLens;
    private LinearLayout homeTopChrome;
    private LinearLayout homeTopBar;
    private View homeFilterIsland;
    private boolean homeFilterTucked = false;
    private int homeScrollAccumDy = 0;
    private View homeBottomFade;
    private LinearLayout homeBottomDock;
    private View homeDockActiveDot;
    private Theme.HaloDotDrawable homeDockActiveHalo;
    private FrameLayout homeFabWrap;
    private ImageView homeFabProviderIcon;
    private FrameLayout homeRefreshOrb;
    private View homeConnDot;
    private TextView homeConnLabel;
    private TextView homeCreditBadgeTv;
    private String lastCreditBadgeText = "";
    private List<ProviderLimits.Account> badgeAccounts;
    private int lastCreditBadgeColor = 0;
    private long lastCreditBadgeFetchMs = 0L;
    private LinearLayout searchBarContainer;
    private EditText searchInput;
    private View searchClearBtn;
    private HorizontalScrollView filterScroll;
    private LinearLayout filterRow;
    private View filterIndicator;
    private final Map<String, TextView> filterTabViews = new LinkedHashMap<>();
    private LinearLayout homeFilterMoreBtn;
    private TextView homeFilterMoreLabel;
    private ImageView homeFilterMoreIcon;
    private LinearLayout homeListCol;
    private LinearLayout homeUndoBanner;
    private TextView homeUndoMsgTv;
    private TextView homeUndoActionBtn;
    private Runnable homeUndoHideRunnable;

    // Chat views
    private FrameLayout chatScreen;
    private LiveBlurBackdropView chatTopBlur;
    private LiveBlurBackdropView chatBottomBlur;
    private LiquidGlassLensView chatComposerLens;
    private LiquidGlassLensView chatScrollOrbLens;
    private LinearLayout chatTopChrome;
    private LinearLayout chatBottomChrome;
    private LinearLayout chatHeaderRow;
    private View chatStatusDot;
    private Theme.HaloDotDrawable chatStatusHalo;
    private TextView chatTitleTv;
    private TextView chatSubtitleTv;
    private LinearLayout chatFindBar;
    private EditText chatFindInput;
    private TextView chatFindCountTv;
    private final List<Integer> chatFindMatchIndices = new ArrayList<>();
    private int chatFindCursor = 0;
    private String chatFindQuery = "";
    private FrameLayout chatOverviewBtn;
    private View chatOverviewDot;
    private FrameLayout chatCtxBarHost;
    private UiWidgets.HeaderProgressLine chatHeaderProgressLine;
    private View liveWorkingStreamRow;
    private ScrollView chatScroll;
    private LinearLayout chatStreamCol;
    private FrameLayout scrollDownBtn;
    private LinearLayout chatLiveDock;
    private View chatLiveDockDot;
    private TextView chatLiveDockTitle;
    private TextView chatLiveDockTime;
    private HorizontalScrollView chatSwarmStripScroll;
    private LinearLayout chatSwarmStripCol;
    private String lastSwarmStripSig = "";
    private LinearLayout bottomPeekStrip;
    private String lastBottomPeekSig = "";
    private boolean wasOpenConvRunning = false;
    private boolean chatDotShouldPulse = false;
    private long lastManualModelChangeAtMs = 0L;
    private String lastManualModelConvId = "";
    private String manualModelConvId = "";
    private LinearLayout autocompleteBox;
    private LinearLayout autocompleteList;
    private LinearLayout projectBarRow;
    private TextView projectBarLabel;
    private HorizontalScrollView attachStripScroll;
    private LinearLayout attachStripCol;
    private LinearLayout composerCard;
    private LinearLayout composerToolbar;
    private EditText chatInput;
    private TextView composerTargetChip;
    private LinearLayout composerModelPill;
    private ImageView composerModelIcon;
    private TextView composerModelLabel;
    private FrameLayout composerStopBtn;
    private FrameLayout composerSendBtn;
    private ImageView composerSendIcon;
    private FrameLayout composerMicBtn;
    private boolean voiceAutoSend = false;
    private final List<Models.PromptMacroItem> cachedPromptMacros = new ArrayList<>();
    private TextView liveDeltaTextView = null;
    private String liveDeltaConvId = "";
    private int liveDeltaStepIndex = -1;
    private long lastTranscriptDeltaMs = 0L;
    private final Set<String> sendingConvIds = new HashSet<>();
    private final Set<String> stoppingConvIds = new HashSet<>();
    private String lastComposerTargetSig = "";
    private String lastComposerSendSig = "";
    private int screenTransGen = 0;
    private boolean lastComposerSendActive = false;

    private ValueAnimator pulseAnim;

    private final Runnable remoteSearchRunnable = new Runnable() {
        @Override
        public void run() {
            final String q = searchQuery.trim();
            if (q.length() < 2) {
                remoteSearchResults.clear();
                remoteSearchQuery = "";
                return;
            }
            netExec.execute(() -> {
                try {
                    final List<Models.ConversationItem> hits = api.searchConversations(q);
                    main.post(() -> {
                        if (destroyed || !q.equals(searchQuery.trim())) return;
                        remoteSearchQuery = q;
                        remoteSearchResults.clear();
                        remoteSearchResults.addAll(hits);
                        renderHomeList();
                    });
                } catch (Exception e) {
                    Log.w("CybrRemote", "Remote conversation search failed for query \"" + q + "\": " + e.getMessage());
                }
            });
        }
    };

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !resumed) return;
            if (inChatScreen && openConvId != null && !openConvId.startsWith("_pending_")) {
                fetchTranscript(openConvId, false);
                if (activeTranscript != null && activeTranscript.conversation != null) {
                    refreshLiveStatusUi(activeTranscript.conversation, activeTranscript);
                }
                boolean running = wasOpenConvRunning || (activeTranscript != null
                    && (activeTranscript.isWorking || "running".equals(activeTranscript.derivedState)
                    || (activeTranscript.conversation != null && activeTranscript.conversation.isRunning())));
                long delay = sseConnected ? (running ? 8000L : 15000L) : (running ? 1400L : 4200L);
                main.postDelayed(this, delay);
            } else if (!inChatScreen) {
                fetchConversations(false);
                boolean active = anyHomeConversationActive();
                long delay = sseConnected ? (active ? 9000L : 16000L) : (active ? 1800L : 3500L);
                main.postDelayed(this, delay);
            } else {
                main.postDelayed(this, 1500L);
            }
        }
    };

    private boolean anyHomeConversationActive() {
        for (Models.ConversationItem c : conversations) {
            if (!c.archived && (c.isRunning() || c.isStopping() || c.isWaiting())) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("antigravity-native", MODE_PRIVATE);
        api = new ApiClient(this);
        haptics = new Haptics(this);

        String themeId = prefs.getString("themeId", "");
        if (themeId.isEmpty()) {
            themeId = prefs.getBoolean("lightMode", false) ? "light" : "obsidian";
        }
        String accentId = prefs.getString("accentId", "auto");
        keepAwake = prefs.getBoolean("keepAwake", true);
        showThinking = prefs.getBoolean("showThinking", true);
        showTools = prefs.getBoolean("showToolCalls", true);
        fullProgressMode = prefs.getBoolean("fullProgressMode", true);
        notifyOnComplete = prefs.getBoolean("notifyOnComplete", true);
        groupByProject = prefs.getBoolean("groupByProject", false);
        voiceAutoSend = prefs.getBoolean("voiceAutoSend", false);
        if (!prefs.getBoolean("homeSortV39Migrated", false)) {
            homeSortByRecent = true;
            prefs.edit()
                .putBoolean("homeSortByRecent", true)
                .putBoolean("homeSortV39Migrated", true)
                .apply();
        } else {
            homeSortByRecent = prefs.getBoolean("homeSortByRecent", true);
        }
        selectedProvider = Models.normalizeProviderKey(prefs.getString("selectedProvider", "gemini"));
        String prefMdl = prefs.getString("preferredModel_" + selectedProvider, "");
        selectedModelId = !prefMdl.isEmpty() ? prefMdl : prefs.getString("modelId", Models.defaultModelIdForProvider(selectedProvider));
        if (selectedModelId.contains("-tiered-") || !Models.isModelCompatibleWithProvider(selectedModelId, selectedProvider)) {
            selectedModelId = Models.defaultModelIdForProvider(selectedProvider);
        }
        selectedModelLabel = formatCatalogOrHumanLabel(selectedProvider, selectedModelId);
        selectedEffort = prefs.getString("preferredEffort_" + selectedProvider, prefs.getString("selectedEffort", ""));
        selectedApprovalMode = Models.normalizeApprovalMode(
            prefs.getString("preferredApprovalMode_" + selectedProvider, prefs.getString("selectedApprovalMode", "ask")));
        selectedWorkspace = prefs.getString("selectedWorkspace", "");
        if (!prefs.getBoolean("composerTargetV31Migrated", false)) {
            composerTarget = "reply";
            prefs.edit()
                .putString("composerTarget", "reply")
                .putBoolean("composerTargetV31Migrated", true)
                .apply();
        } else {
            composerTarget = prefs.getString("composerTarget", "reply");
        }
        chatEngine = prefs.getString("chatEngine", "desktop");
        glassMode = prefs.getString("glassMode", "full");
        transparentGlass = prefs.getBoolean("transparentGlass", true);
        usageBudgetTokens = prefs.getLong("usageBudgetTokens", 20_000_000L);
        String savedFilter = prefs.getString("listFilter", "all");
        if (savedFilter != null && !savedFilter.isEmpty()) listFilter = savedFilter;

        createdAtMs = android.os.SystemClock.elapsedRealtime();
        Typography.ensureInit(this);
        theme = new Theme(themeId, accentId);
        applyKeepAwakeFlag();
        buildUi();
        setupEdgeToEdge();
        preloadDiskConversations();
        fetchConversations(true);
        buildPendingIntentCheck(getIntent());
        registerConnectivityMonitor();
        if (BridgeMonitorService.isEnabled(this)) {
            BridgeMonitorService.syncServiceState(this, true);
        }
    }

    private void registerConnectivityMonitor() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (cm == null) return;
            connectivityCallbackPrimed = false;
            connectivityCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    if (!connectivityCallbackPrimed) {
                        connectivityCallbackPrimed = true;
                        return;
                    }
                    scheduleConnectivityRecovery();
                }

                @Override
                public void onLost(Network network) {
                    api.onConnectivityChanged();
                }

                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        api.onConnectivityChanged();
                    }
                }
            };
            cm.registerDefaultNetworkCallback(connectivityCallback);
        } catch (Throwable ignored) {}
    }

    private void scheduleConnectivityRecovery() {
        main.removeCallbacks(networkRecoveryDebounce);
        main.postDelayed(networkRecoveryDebounce, 350L);
    }

    private void onNetworkRecoveryTriggered() {
        if (destroyed) return;
        api.onConnectivityChanged();
        if (!resumed) return;
        stopSseStream();
        startSseStream();
        main.removeCallbacks(pollRunnable);
        fetchConversations(false);
        if (inChatScreen && openConvId != null) {
            fetchTranscript(openConvId, false);
        }
        main.postDelayed(pollRunnable, 2200L);
    }

    private void reconnectBridgeNow(final boolean showToast) {
        if (destroyed) return;
        api.onConnectivityChanged();
        if (homeConnDot != null && homeConnLabel != null) {
            homeConnDot.setBackground(Theme.circle(theme.AMBER, Color.TRANSPARENT, 0));
            homeConnLabel.setText("Reconnecting\u2026");
            homeConnLabel.setTextColor(theme.FAINT);
        }
        netExec.execute(() -> {
            final Models.HealthInfo info = api.checkHealth();
            main.post(() -> {
                if (destroyed) return;
                if (info.ok) {
                    listError = "";
                    if (resumed) {
                        stopSseStream();
                        startSseStream();
                        fetchConversations(false);
                        if (inChatScreen && openConvId != null) {
                            fetchTranscript(openConvId, false);
                        }
                    }
                    if (showToast) {
                        haptics.connected(rootFrame);
                        toast("Connected via " + info.endpointLabel + " (" + info.latencyMs + "ms)");
                    }
                } else {
                    if (showToast) {
                        toast("Bridge unreachable: " + info.error);
                    }
                }
                updateHomeConnState();
                renderHomeList();
            });
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        buildPendingIntentCheck(intent);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 4421) {
            boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                BridgeMonitorService.syncServiceState(this, true);
                toast("Background monitor enabled");
            } else {
                BridgeMonitorService.syncServiceState(this, false);
                toast("Notification permission denied");
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        BridgeMonitorService.appForeground = true;
        BridgeMonitorService.foregroundConvId = (inChatScreen && openConvId != null) ? openConvId : "";
        api.onConnectivityChanged();
        if (mediaViewer != null) mediaViewer.onHostResume();
        if (giBackdrop != null) giBackdrop.setPaused(false);
        if (chatHeaderProgressLine != null) chatHeaderProgressLine.setPaused(false);
        if (pulseAnim != null && pulseAnim.isPaused()) pulseAnim.resume();
        boolean coldBooting = !hasCompletedAnyFetch
            && (android.os.SystemClock.elapsedRealtime() - createdAtMs) < 1200L;
        if (!coldBooting) {
            startSseStream();
        }
        main.removeCallbacks(pollRunnable);
        if (!coldBooting) {
            if ("Offline".equals(api.getActiveLabel()) || !listError.isEmpty()) {
                reconnectBridgeNow(false);
            } else {
                fetchConversations(false);
                if (inChatScreen && openConvId != null) {
                    fetchTranscript(openConvId, false);
                } else {
                    refreshHomeCreditBadge(false);
                }
            }
        }
        main.postDelayed(pollRunnable, sseConnected ? 8000L : 2200L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        BridgeMonitorService.appForeground = false;
        if (mediaViewer != null) mediaViewer.onHostPause();
        if (giBackdrop != null) giBackdrop.setPaused(true);
        if (chatHeaderProgressLine != null) chatHeaderProgressLine.setPaused(true);
        if (pulseAnim != null && pulseAnim.isRunning()) pulseAnim.pause();
        stopSseStream();
        saveCurrentDraft();
        main.removeCallbacks(pollRunnable);
        main.removeCallbacks(remoteSearchRunnable);
        main.removeCallbacks(networkRecoveryDebounce);
        main.removeCallbacks(sseReconnectRunnable);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        lastFilterStripSig = "";
        if (rootFrame != null) rootFrame.requestApplyInsets();
        updateFilterStrip();
        refreshHomeBlurs();
        refreshChatBlurs();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (api != null) api.clearBitmapCache();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (connectivityCallback != null) {
            try {
                ConnectivityManager cm = getSystemService(ConnectivityManager.class);
                if (cm != null) cm.unregisterNetworkCallback(connectivityCallback);
            } catch (Throwable ignored) {}
            connectivityCallback = null;
        }
        stopSseStream();
        main.removeCallbacksAndMessages(null);
        if (mediaViewer != null) mediaViewer.release();
        if (pulseAnim != null) pulseAnim.cancel();
        netExec.shutdownNow();
        transcriptExec.shutdownNow();
        prewarmExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK && data != null) {
            ArrayList<String> res = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res != null && !res.isEmpty()) {
                String first = res.get(0);
                String spoken = ShareIntentHelper.cleanVoicePrompt(first);
                EditText activeEt = chatInput;
                if (!spoken.isEmpty() && activeEt != null) {
                    String cur = activeEt.getText().toString();
                    String next = cur.isEmpty() ? spoken : (cur + " " + spoken);
                    activeEt.setText(next);
                    activeEt.setSelection(next.length());
                    if (voiceAutoSend && inChatScreen) {
                        submitComposer();
                    }
                }
            }
        } else if (requestCode == REQ_ATTACH_FILE) {
            final String targetConv = pendingUploadConvId;
            final String targetWs = pendingUploadWorkspace;
            final Runnable doneCb = pendingUploadCallback;
            pendingUploadConvId = null;
            pendingUploadWorkspace = "";
            pendingUploadCallback = null;
            if (resultCode != RESULT_OK || data == null) return;
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) return;
            final boolean intoComposer = (doneCb == null);
            final java.util.concurrent.atomic.AtomicInteger remaining = new java.util.concurrent.atomic.AtomicInteger(uris.size());
            for (Uri u : uris) {
                handlePickedAttachmentUri(u, targetConv, targetWs, intoComposer, () -> {
                    if (doneCb != null && remaining.decrementAndGet() <= 0) {
                        doneCb.run();
                    }
                });
            }
        }
    }

    private void applyKeepAwakeFlag() {
        Window w = getWindow();
        if (w == null) return;
        if (keepAwake) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                WindowManager wm = getWindowManager();
                if (wm != null) {
                    crossWindowBlurEnabled = wm.isCrossWindowBlurEnabled();
                    if (blurEnabledListener == null) {
                        blurEnabledListener = enabled -> {
                            crossWindowBlurEnabled = Boolean.TRUE.equals(enabled);
                            if (!destroyed) applyWindowGlassBackdrop();
                        };
                    }
                    wm.addCrossWindowBlurEnabledListener(blurEnabledListener);
                }
            } catch (Throwable ignored) {}
        }
        applyWindowGlassBackdrop();
    }

    @Override
    public void onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 31 && blurEnabledListener != null) {
            try {
                WindowManager wm = getWindowManager();
                if (wm != null) wm.removeCrossWindowBlurEnabledListener(blurEnabledListener);
            } catch (Throwable ignored) {}
        }
        super.onDetachedFromWindow();
    }

    private void setupEdgeToEdge() {
        Window w = getWindow();
        if (w == null) return;
        applyWindowGlassBackdrop();
        applySystemBarsCompat(w);
    }

    private boolean tryApplySamsungWindowBlur(View target, boolean enable, int blurRadius, int tintColor, boolean lightMode) {
        if (target == null) return false;
        try {
            Class<?> infoCls = Class.forName("android.view.SemBlurInfo");
            java.lang.reflect.Method setBlur = View.class.getMethod("semSetBlurInfo", infoCls);
            if (!enable) {
                setBlur.invoke(target, new Object[]{null});
                return true;
            }
            Class<?> builderCls = Class.forName("android.view.SemBlurInfo$Builder");
            Object builder = builderCls.getConstructor(int.class).newInstance(0); // BLUR_MODE_WINDOW = 0
            builderCls.getMethod("setRadius", int.class).invoke(builder, blurRadius);
            boolean appliedCurve = false;
            try {
                // Use One UI's subtle dark/light frosted glass color curve when available
                Class<?> ccCls = Class.forName("android.view.SemBlurInfo$ColorCurve");
                Object cc = lightMode
                    ? ccCls.getConstructor(float.class, float.class, float.class, float.class, float.class, float.class)
                        .newInstance(0f, 95f, 255f, 245f, 16f, 0.35f)
                    : ccCls.getConstructor(float.class, float.class, float.class, float.class, float.class, float.class)
                        .newInstance(5f, 16f, 250f, 128f, -24f, 0.45f);
                builderCls.getMethod("setColorCurve", ccCls).invoke(builder, cc);
                appliedCurve = true;
            } catch (Throwable ignored) {}
            if (!appliedCurve) {
                try {
                    builderCls.getMethod("setBackgroundColor", int.class).invoke(builder, tintColor);
                } catch (Throwable ignored) {}
            }
            Object info = builderCls.getMethod("build").invoke(builder);
            setBlur.invoke(target, info);
            return true;
        } catch (Throwable t) {
            Log.d("CybrRemote", "SemBlurInfo unavailable: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            return false;
        }
    }

    private void applyWindowGlassBackdrop() {
        Window w = getWindow();
        if (w == null || theme == null) return;
        w.setFormat(PixelFormat.TRANSLUCENT);
        View decor = w.getDecorView();
        // Clear any blur on DecorView so BlurRegion is cleanly owned by giBackdrop child View
        tryApplySamsungWindowBlur(decor, false, 0, Color.TRANSPARENT, theme.lightMode);
        if (transparentGlass && Build.VERSION.SDK_INT >= 31) {
            try {
                WindowManager wm = getWindowManager();
                if (wm != null) crossWindowBlurEnabled = wm.isCrossWindowBlurEnabled();
            } catch (Throwable ignored) {}
            int aospBlurPx = dp("subtle".equals(glassMode) ? 24 : 40);
            int semBlurRadius = "subtle".equals(glassMode) ? 150 : 250;
            int semTint = Theme.withAlpha(theme.BG, theme.lightMode ? 148 : 126);
            boolean semBlurOk = giBackdrop != null
                && tryApplySamsungWindowBlur(giBackdrop, true, semBlurRadius, semTint, theme.lightMode);
            boolean anyHardwareBlur = crossWindowBlurEnabled || semBlurOk;
            int veilAlpha = semBlurOk
                ? (theme.lightMode ? 68 : 76)
                : (anyHardwareBlur ? (theme.lightMode ? 156 : 128) : (theme.lightMode ? 228 : 216));
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(aospBlurPx);
            lp.dimAmount = 0f;
            w.setAttributes(lp);
            w.setBackgroundDrawable(new ColorDrawable(Theme.withAlpha(theme.BG, veilAlpha)));
            try { w.setBackgroundBlurRadius(aospBlurPx); } catch (Throwable ignored) {}
            Log.i("CybrRemote", "Window glass blur: sem=" + semBlurOk + " aosp=" + crossWindowBlurEnabled + " semR=" + semBlurRadius);
        } else {
            if (giBackdrop != null) tryApplySamsungWindowBlur(giBackdrop, false, 0, Color.TRANSPARENT, theme.lightMode);
            w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            if (Build.VERSION.SDK_INT >= 31) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(0);
                w.setAttributes(lp);
                try { w.setBackgroundBlurRadius(0); } catch (Throwable ignored) {}
            }
            w.setBackgroundDrawable(new ColorDrawable(theme.BG));
        }
        boolean hardwareTranslucent = transparentGlass && Build.VERSION.SDK_INT >= 31;
        if (rootFrame != null) {
            rootFrame.setBackgroundColor(hardwareTranslucent ? Color.TRANSPARENT : theme.BG);
        }
        if (giBackdrop != null) {
            giBackdrop.setTranslucentMode(hardwareTranslucent, crossWindowBlurEnabled);
        }
        for (LiquidGlassLensView l : homeLenses) {
            if (l != null) l.setTranslucentBackdrop(hardwareTranslucent);
        }
        for (LiquidGlassLensView l : chatLenses) {
            if (l != null) l.setTranslucentBackdrop(hardwareTranslucent);
        }
        if (homeRefreshLens != null) homeRefreshLens.setTranslucentBackdrop(hardwareTranslucent);
        if (chatScrollOrbLens != null) chatScrollOrbLens.setTranslucentBackdrop(hardwareTranslucent);
        updateHomeBottomFadeDrawable();
    }

    private void updateHomeBottomFadeDrawable() {
        if (homeBottomFade == null || theme == null) return;
        if (transparentGlass && Build.VERSION.SDK_INT >= 31) {
            homeBottomFade.setVisibility(View.GONE);
            return;
        }
        homeBottomFade.setVisibility(imeVisible ? View.GONE : View.VISIBLE);
        int midA = theme.lightMode ? 175 : 190;
        android.graphics.drawable.GradientDrawable fadeGd = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.TRANSPARENT, Theme.withAlpha(theme.BG, midA), theme.BG});
        homeBottomFade.setBackground(fadeGd);
    }

    @SuppressWarnings("deprecation")
    private void extractLegacyWindowInsets(WindowInsets insets) {
        insetLeft = insets.getSystemWindowInsetLeft();
        insetTop = insets.getSystemWindowInsetTop();
        insetRight = insets.getSystemWindowInsetRight();
        insetBottom = insets.getSystemWindowInsetBottom();
        imeBottom = 0;
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarsCompat(Window w) {
        if (Build.VERSION.SDK_INT >= 30) {
            if (Build.VERSION.SDK_INT < 35) {
                w.setDecorFitsSystemWindows(false);
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.TRANSPARENT);
            }
            WindowInsetsController ic = w.getInsetsController();
            if (ic != null) {
                int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ic.setSystemBarsAppearance(theme.lightMode ? flags : 0, flags);
            }
        } else {
            w.setStatusBarColor(theme.BG);
            w.setNavigationBarColor(theme.BG);
        }
    }

    // -------------------------------------------------------------- BUILD UI ----

    private void buildUi() {
        if (mediaViewer != null) {
            mediaViewer.release();
            mediaViewer = null;
        }
        rootFrame = new FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                int act = ev.getActionMasked();
                if (giBackdrop != null) {
                    if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
                        giBackdrop.setTouchPoint(ev.getX(), ev.getY(), true);
                    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        giBackdrop.setTouchPoint(ev.getX(), ev.getY(), false);
                    }
                }
                boolean overlayOpen = (mediaViewer != null && mediaViewer.isVisible())
                    || (sheets != null && sheets.isAnyOpen());
                if (!inChatScreen && !overlayOpen) {
                    if (act == MotionEvent.ACTION_DOWN) {
                        homeScrollTouching = true;
                    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        homeScrollTouching = false;
                        if (pendingHomeStructuralRender) {
                            pendingHomeStructuralRender = false;
                            main.post(() -> {
                                if (!destroyed && !inChatScreen && !homeScrollTouching) {
                                    renderHomeList(false);
                                }
                            });
                        }
                    }
                } else if (homeScrollTouching) {
                    homeScrollTouching = false;
                }
                if (edgeSwipeState[2] > 0.5f || chatBodySwipeState[2] > 1.5f || (!overlayOpen && inChatScreen)) {
                    boolean prevEdgeDrag = edgeSwipeState[2] > 0.5f;
                    if (inChatScreen && GestureHelper.handleEdgeSwipeBackTouch(
                            ev, chatScreen, homeScreen, edgeSwipeState, edgeVt, haptics,
                            () -> { if (inChatScreen) closeChatToHome(); })) {
                        if (!prevEdgeDrag && edgeSwipeState[2] > 0.5f) {
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                        }
                        return true;
                    }
                    boolean prevBodyConsumed = chatBodySwipeState[2] > 1.5f;
                    int bottomTopLocal = chatBottomChrome != null ? chatBottomChrome.getTop() : -1;
                    if (edgeSwipeState[3] < 0.5f && sheets != null && GestureHelper.handleChatBodySwipe(
                            ev, chatScreen, homeScreen, imeVisible ? imeBottom : 0, bottomTopLocal,
                            chatBodySwipeState, chatBodyVt, haptics,
                            () -> {
                                hideKeyboard(chatInput);
                                closeChatToHome();
                            },
                            () -> {
                                hideKeyboard(chatInput);
                                if (activeTranscript != null) sheets.showOverviewPanel(activeTranscript);
                                else onOpenUsageSheet();
                            })) {
                        if (!prevBodyConsumed && chatBodySwipeState[2] > 1.5f) {
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                        }
                        return true;
                    }
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        rootFrame.setBackgroundColor(transparentGlass ? Color.TRANSPARENT : theme.BG);

        giBackdrop = new GiBackdropView(this);
        giBackdrop.applyTheme(theme);
        giBackdrop.setTranslucentMode(transparentGlass, crossWindowBlurEnabled);
        giBackdrop.setIntensity("subtle".equals(glassMode) ? 0.45f : 1.0f);
        giBackdrop.setPaused(!resumed);
        rootFrame.addView(giBackdrop, matchFrame());

        contentStage = new FrameLayout(this);
        contentStage.setBackgroundColor(Color.TRANSPARENT);
        lastBlurPx = -1f;
        onBackdropBlurProgress(0f);

        homeScreen = buildHomeScreen();
        chatScreen = buildChatScreen();

        homeScreen.setVisibility(inChatScreen ? View.GONE : View.VISIBLE);
        chatScreen.setVisibility(inChatScreen ? View.VISIBLE : View.GONE);

        contentStage.addView(homeScreen, matchFrame());
        contentStage.addView(chatScreen, matchFrame());
        rootFrame.addView(contentStage, matchFrame());

        screenTransGen++;
        lastComposerSendActive = false;

        sheets = new SheetsController(this, this, rootFrame);
        mediaViewer = new MediaViewer(this, rootFrame, api, haptics, main, netExec, insetTop, insetBottom);

        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                insetLeft = bars.left;
                insetTop = bars.top;
                insetRight = bars.right;
                insetBottom = bars.bottom;
                imeBottom = ime.bottom;
            } else {
                extractLegacyWindowInsets(insets);
            }
            int prevIme = lastImeBottom;
            boolean nearBottomBeforeIme = inChatScreen && (chatAutoFollowBottom || chatDistanceFromBottomPx() < dp(200));
            lastImeBottom = imeBottom;
            imeVisible = imeBottom > dp(80);
            applyInsets();
            if (imeBottom > prevIme && imeVisible && nearBottomBeforeIme && chatScroll != null) {
                chatScroll.post(() -> scrollChatToBottom(false));
            }
            return insets;
        });

        setContentView(rootFrame);
        startPulseAnimation();
        lastHomeListSig = "";
        lastFilterStripSig = "";
        lastHeaderSig = "";
        lastBottomPeekSig = "";
        lastSwarmStripSig = "";
        lastComposerTargetSig = "";
        lastComposerSendSig = "";
        oldestUnmountedIdx = -1;
        chunkScheduledGen = -1L;
        hydratingLocalOlder = false;
        renderedTurnSigs.clear();
        renderedTurnKeys.clear();
        renderedTurnViews.clear();
        homeRowHolders.clear();
        renderedHomeIds.clear();
        renderedHomeFlatKeys.clear();
        renderedHomeGroupKeys.clear();
        lastHomeGrouped = false;
        homeScrollTouching = false;
        pendingHomeStructuralRender = false;
        homeFilterTucked = false;
        homeScrollAccumDy = 0;
        cachedQuestionView = null;
        lastPermSig = "";
        cachedPermView = null;
        stoppedBannerView = null;
        takeoverBannerView = null;
        loadEarlierView = null;
        localOlderBannerView = null;
        liveWorkingStreamRow = null;
        clearLiveDeltaTarget();
        if (homeSelectBar != null) {
            homeSelectBar.setVisibility(homeSelectMode ? View.VISIBLE : View.GONE);
            updateHomeSelectBarCount();
        }
        if (turnSelectBar != null) {
            turnSelectBar.setVisibility(turnSelectMode ? View.VISIBLE : View.GONE);
            updateTurnSelectBarCount();
        }
        if (chatFindBar != null && !chatFindQuery.isEmpty()) {
            chatFindBar.setVisibility(View.VISIBLE);
            if (chatFindInput != null) chatFindInput.setText(chatFindQuery);
        }
        updateOfflineReplayBanner();
        updateHomeConnState();
        updateFilterStrip();
        renderHomeList();
        if (inChatScreen) {
            restoreDraftForCurrent();
        } else {
            renderAttachmentStrip();
        }
        applyInsets();

        if (inChatScreen) {
            if (openConvId != null && activeTranscript != null) {
                lastRenderedSig = "";
                lastChecklistSig = "";
                lastQuestionSig = "";
                renderTranscriptUI(activeTranscript, false, false);
            } else if (openConvId != null) {
                if (projectBarRow != null) projectBarRow.setVisibility(View.GONE);
                chatStreamCol.removeAllViews();
                chatStreamCol.addView(UiWidgets.buildTranscriptSkeleton(this, theme));
                fetchTranscript(openConvId, false);
            } else {
                if (projectBarRow != null) projectBarRow.setVisibility(View.VISIBLE);
                renderEmptyChatCanvas();
            }
        }
    }

    private void applyInsets() {
        int bot = imeVisible ? imeBottom : insetBottom;
        if (homeScreen != null) {
            homeScreen.setPadding(insetLeft, 0, insetRight, 0);
        }
        if (homeTopChrome != null) {
            homeTopChrome.setPadding(0, insetTop, 0, dp(2));
        }
        if (homeBottomDock != null && homeBottomDock.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams dockLp = (FrameLayout.LayoutParams) homeBottomDock.getLayoutParams();
            int targetBot = bot + dp(14);
            if (dockLp.bottomMargin != targetBot) {
                dockLp.bottomMargin = targetBot;
                homeBottomDock.setLayoutParams(dockLp);
            }
        }
        if (homeBottomFade != null && homeBottomFade.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams fLp = (FrameLayout.LayoutParams) homeBottomFade.getLayoutParams();
            int targetH = insetBottom + dp(78);
            if (fLp.height != targetH) {
                fLp.height = targetH;
                homeBottomFade.setLayoutParams(fLp);
            }
            homeBottomFade.setVisibility((imeVisible || (transparentGlass && Build.VERSION.SDK_INT >= 31)) ? View.GONE : View.VISIBLE);
        }
        if (homeUndoBanner != null && homeUndoBanner.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams uLp = (FrameLayout.LayoutParams) homeUndoBanner.getLayoutParams();
            int targetUndoBot = bot + dp(74);
            if (uLp.bottomMargin != targetUndoBot) {
                uLp.bottomMargin = targetUndoBot;
                homeUndoBanner.setLayoutParams(uLp);
            }
        }
        if (homeRefreshOrb != null && homeRefreshOrb.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) homeRefreshOrb.getLayoutParams();
            int targetTop = (homeTopChrome != null && homeTopChrome.getHeight() > 0)
                ? homeTopChrome.getHeight() - dp(12)
                : insetTop + dp(78);
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop;
                homeRefreshOrb.setLayoutParams(lp);
            }
        }
        if (chatScreen != null) {
            chatScreen.setPadding(insetLeft, 0, insetRight, 0);
        }
        if (chatTopChrome != null) {
            chatTopChrome.setPadding(0, insetTop, 0, 0);
        }
        if (chatBottomChrome != null) {
            chatBottomChrome.setPadding(0, dp(6), 0, bot + dp(8));
        }
        syncHomeScrollPadding();
        syncChatScrollPadding();
        if (sheets != null) {
            sheets.updateInsets(insetTop, insetBottom, imeVisible ? imeBottom : 0);
        }
        if (mediaViewer != null) {
            mediaViewer.updateInsets(insetTop, insetBottom);
        }
    }

    private void syncBlurHeight(final LiveBlurBackdropView blurView, final int targetH, final int targetBottomMargin) {
        if (blurView == null || targetH <= 0) return;
        ViewGroup.LayoutParams lp = blurView.getLayoutParams();
        boolean marginDiff = (lp instanceof FrameLayout.LayoutParams)
            && targetBottomMargin >= 0
            && ((FrameLayout.LayoutParams) lp).bottomMargin != targetBottomMargin;
        if (lp != null && (lp.height != targetH || marginDiff)) {
            lp.height = targetH;
            if (marginDiff) ((FrameLayout.LayoutParams) lp).bottomMargin = targetBottomMargin;
            blurView.post(() -> {
                if (blurView.getParent() != null) {
                    blurView.setLayoutParams(lp);
                    blurView.requestRefresh();
                }
            });
        } else {
            blurView.requestRefresh();
        }
    }

    /**
     * ScrollView with strict canvas bounds clipping (immune to parent clipChildren=false)
     * and silky top/bottom hardware fading edges so scrolled content never collides behind
     * floating Liquid Glass headers, docks, or composer islands.
     */
    private static final class EdgeFadeScrollView extends ScrollView {
        EdgeFadeScrollView(android.content.Context ctx) {
            super(ctx);
            setVerticalFadingEdgeEnabled(true);
            setFadingEdgeLength(Theme.dp(ctx, 20));
            setClipToOutline(true);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            int save = canvas.save();
            canvas.clipRect(getScrollX(), getScrollY(), getScrollX() + getWidth(), getScrollY() + getHeight());
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }
    }

    private void syncHomeScrollPadding() {
        if (homeScroll == null) return;
        int topH = (homeTopChrome != null && homeTopChrome.getHeight() > 0)
            ? homeTopChrome.getHeight() : (insetTop + dp(96));
        int barBottom = (homeTopBar != null && homeTopBar.getHeight() > 0)
            ? (insetTop + homeTopBar.getHeight()) : (insetTop + dp(56));
        int extraTopPad = Math.max(dp(6), topH - barBottom + dp(6));
        int botMargin = (imeVisible ? imeBottom : insetBottom) + dp(68);
        if (homeScroll.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final FrameLayout.LayoutParams sLp = (FrameLayout.LayoutParams) homeScroll.getLayoutParams();
            if (sLp.topMargin != barBottom || sLp.bottomMargin != botMargin) {
                sLp.topMargin = barBottom;
                sLp.bottomMargin = botMargin;
                if (homeScroll.isInLayout()) {
                    homeScroll.post(() -> {
                        if (homeScroll != null && homeScroll.getParent() != null) {
                            homeScroll.setLayoutParams(sLp);
                        }
                    });
                } else {
                    homeScroll.setLayoutParams(sLp);
                }
            }
        }
        homeScroll.setPadding(0, extraTopPad, 0, dp(10));
        if (homeRefreshOrb != null && homeRefreshOrb.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) homeRefreshOrb.getLayoutParams();
            final int targetTop = Math.max(insetTop + dp(50), topH - dp(12));
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop;
                homeRefreshOrb.post(() -> {
                    if (homeRefreshOrb != null && homeRefreshOrb.getParent() != null) {
                        homeRefreshOrb.setLayoutParams(lp);
                    }
                });
            }
        }
        for (LiquidGlassLensView l : homeLenses) {
            if (l != null) l.requestRefresh();
        }
    }

    private void setHomeFilterTucked(boolean tucked) {
        if (homeFilterIsland == null) return;
        if (tucked && (searchVisible || homeSelectMode || (homeScroll != null && homeScroll.getScrollY() < dp(24)))) {
            return;
        }
        if (homeFilterTucked == tucked) return;
        homeFilterTucked = tucked;
        Spring.cancelAll(homeFilterIsland);
        int topH = (homeTopChrome != null && homeTopChrome.getHeight() > 0)
            ? homeTopChrome.getHeight() : (insetTop + dp(96));
        int compactTopH = (homeTopBar != null && homeTopBar.getHeight() > 0)
            ? (insetTop + homeTopBar.getHeight()) : (insetTop + dp(56));
        if (tucked) {
            homeFilterIsland.setClickable(false);
            Spring.springTranslate(homeFilterIsland, 0f, -dp(20), 740f, 38f);
            Spring.springScaleXY(homeFilterIsland, 0.96f, 0.88f, 740f, 38f);
            Spring.springAlpha(homeFilterIsland, 0f, 760f, 40f, () -> {
                if (homeFilterTucked && homeFilterIsland != null) {
                    homeFilterIsland.setVisibility(View.INVISIBLE);
                }
            });
            syncBlurHeight(homeTopBlur, compactTopH + dp(4), -1);
        } else {
            homeFilterIsland.setVisibility(View.VISIBLE);
            homeFilterIsland.setClickable(true);
            Spring.springTranslate(homeFilterIsland, 0f, 0f, 780f, 36f);
            Spring.springScaleXY(homeFilterIsland, 1f, 1f, 780f, 36f);
            Spring.springAlpha(homeFilterIsland, 1f, 780f, 38f, null);
            syncBlurHeight(homeTopBlur, topH + dp(4), -1);
            if (homeFilterIsland instanceof LiquidGlassContainer) {
                ((LiquidGlassContainer) homeFilterIsland).getLens().requestRefresh();
            }
        }
    }

    private void syncChatScrollPadding() {
        if (chatScroll == null) return;
        int bot = imeVisible ? imeBottom : insetBottom;
        int topH = (chatTopChrome != null && chatTopChrome.getHeight() > 0)
            ? chatTopChrome.getHeight() : (insetTop + dp(56));
        int botH = (chatBottomChrome != null && chatBottomChrome.getHeight() > 0)
            ? chatBottomChrome.getHeight() : (bot + dp(104));
        if (chatScroll.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final FrameLayout.LayoutParams sLp = (FrameLayout.LayoutParams) chatScroll.getLayoutParams();
            if (sLp.topMargin != topH || sLp.bottomMargin != botH) {
                sLp.topMargin = topH;
                sLp.bottomMargin = botH;
                if (chatScroll.isInLayout()) {
                    chatScroll.post(() -> {
                        if (chatScroll != null && chatScroll.getParent() != null) {
                            chatScroll.setLayoutParams(sLp);
                        }
                    });
                } else {
                    chatScroll.setLayoutParams(sLp);
                }
            }
        }
        chatScroll.setPadding(0, dp(6), 0, dp(10));
        for (LiquidGlassLensView l : chatLenses) {
            if (l != null) l.requestRefresh();
        }
        if (chatComposerLens != null) chatComposerLens.requestRefresh();
        if (chatScrollOrbLens != null) chatScrollOrbLens.requestRefresh();
        if (chatLiveDock != null && chatLiveDock.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final FrameLayout.LayoutParams dLp = (FrameLayout.LayoutParams) chatLiveDock.getLayoutParams();
            final int targetTop = topH + dp(8);
            if (dLp.topMargin != targetTop) {
                dLp.topMargin = targetTop;
                chatLiveDock.post(() -> {
                    if (chatLiveDock != null && chatLiveDock.getParent() != null) {
                        chatLiveDock.setLayoutParams(dLp);
                    }
                });
            }
        }
        if (scrollDownBtn != null && scrollDownBtn.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) scrollDownBtn.getLayoutParams();
            final int targetBot = botH + dp(8);
            if (lp.bottomMargin != targetBot) {
                lp.bottomMargin = targetBot;
                scrollDownBtn.post(() -> {
                    if (scrollDownBtn != null && scrollDownBtn.getParent() != null) {
                        scrollDownBtn.setLayoutParams(lp);
                    }
                });
            }
        }
    }

    private void attachHeaderDoubleTap(View header, final ScrollView targetScroll) {
        if (header == null || targetScroll == null) return;
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                haptics.tick(header);
                targetScroll.smoothScrollTo(0, 0);
                return true;
            }
        });
        header.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            return false;
        });
    }

    private void attachComposerSwipeDownHide(View composerCardView, final EditText input) {
        if (composerCardView == null || input == null) return;
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] down = new float[3];
        composerCardView.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ev.getRawX();
                    down[1] = ev.getRawY();
                    down[2] = 0f;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dy = ev.getRawY() - down[1];
                    float dx = ev.getRawX() - down[0];
                    if (down[2] < 0.5f && dy > slop * 2.2f && dy > Math.abs(dx) * 1.5f) {
                        down[2] = 1f;
                        hideKeyboard(input);
                        haptics.tick(v);
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    down[2] = 0f;
                    return false;
            }
            return false;
        });
    }

    private void attachGlassPressSpring(final View v, final float pressedScale, final LiquidGlassLensView lens) {
        if (v == null) return;
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                Spring.springScale(view, pressedScale, 1100f, 38f);
                if (lens != null) lens.setPressedState(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Spring.springScale(view, 1f, 880f, 32f);
                if (lens != null) lens.setPressedState(false);
            }
            return false;
        });
    }

    private LinearLayout buildLoadingStateRow(String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(18), dp(4), dp(18));
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(theme.BLUE));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        pLp.rightMargin = dp(10);
        row.addView(pb, pLp);
        row.addView(UiWidgets.text(this, label, 13.5f, theme.MUTED, false));
        return row;
    }

    private void showHomeUndoBanner(String message, final Runnable onUndo) {
        if (homeUndoBanner == null || homeUndoMsgTv == null || homeUndoActionBtn == null) return;
        if (homeUndoHideRunnable != null) main.removeCallbacks(homeUndoHideRunnable);
        homeUndoMsgTv.setText(message);
        homeUndoActionBtn.setOnClickListener(v -> {
            haptics.confirm(v);
            if (homeUndoHideRunnable != null) main.removeCallbacks(homeUndoHideRunnable);
            FlipAnimator.popHide(homeUndoBanner, dp(10));
            if (onUndo != null) onUndo.run();
        });
        FlipAnimator.popShow(homeUndoBanner, dp(10));
        homeUndoHideRunnable = () -> {
            if (!destroyed && homeUndoBanner != null) FlipAnimator.popHide(homeUndoBanner, dp(10));
        };
        main.postDelayed(homeUndoHideRunnable, 4200L);
    }

    // ----------------------------------------------------------- HOME SCREEN ----

    private FrameLayout buildHomeScreen() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.TRANSPARENT);
        screen.setClipChildren(false);

        // Layer 1: Edge-feathered Conversations List (never collides behind floating header or bottom glass dock)
        homeScroll = new EdgeFadeScrollView(this);
        homeScroll.setClipToPadding(false);
        homeScroll.setVerticalScrollBarEnabled(false);
        homeScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        homeScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (giBackdrop != null && !inChatScreen) {
                giBackdrop.setScrollParallax(scrollY);
            }
            if (!inChatScreen) {
                int dy = scrollY - oldScrollY;
                if (scrollY <= dp(20)) {
                    homeScrollAccumDy = 0;
                    if (homeFilterTucked) setHomeFilterTucked(false);
                } else if (!searchVisible && !homeSelectMode) {
                    if ((dy > 0 && homeScrollAccumDy < 0) || (dy < 0 && homeScrollAccumDy > 0)) {
                        homeScrollAccumDy = dy;
                    } else {
                        homeScrollAccumDy += dy;
                    }
                    if (!homeFilterTucked && scrollY > dp(48) && homeScrollAccumDy > dp(28)) {
                        homeScrollAccumDy = 0;
                        setHomeFilterTucked(true);
                    } else if (homeFilterTucked && homeScrollAccumDy < -dp(16)) {
                        homeScrollAccumDy = 0;
                        setHomeFilterTucked(false);
                    }
                }
                if (homeTopBlur != null) homeTopBlur.notifyScrollMoved();
                for (LiquidGlassLensView l : homeLenses) {
                    if (l != null) l.notifyScrollMoved();
                }
            }
        });
        screen.addView(homeScroll, matchFrame());

        homeListCol = new LinearLayout(this);
        homeListCol.setOrientation(LinearLayout.VERTICAL);
        homeListCol.setClipChildren(false);
        homeListCol.setPadding(0, dp(4), 0, dp(16));
        homeScroll.addView(homeListCol, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Layer 2a: Kept hidden (real hardware window blur + per-island lenses eliminate muddy top smog)
        homeLenses.clear();
        float initBlur = "subtle".equals(glassMode) ? 14f : 22f;
        float initLensBlur = "subtle".equals(glassMode) ? 10f : 16f;
        int glassTint = Theme.withAlpha(theme.GLASS_SHEET, theme.lightMode ? 186 : 126);
        int glassAccentTint = Theme.withAlpha(
            Theme.blendColor(theme.GLASS_SHEET, theme.BLUE, theme.lightMode ? 0.10f : 0.16f),
            theme.lightMode ? 196 : 142);

        homeTopBlur = new LiveBlurBackdropView(this);
        homeTopBlur.setBlurRadiusPx(initBlur);
        homeTopBlur.setSources(giBackdrop, homeScroll, true);
        homeTopBlur.setVisibility(View.GONE);
        screen.addView(homeTopBlur, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, insetTop + dp(96), Gravity.TOP));

        // Layer 2b: Airy Transparent Floating Chrome (frameless brand + sleek glass utility capsule + borderless filter track)
        homeTopChrome = new LinearLayout(this);
        homeTopChrome.setOrientation(LinearLayout.VERTICAL);
        homeTopChrome.setBackgroundColor(Color.TRANSPARENT);
        homeTopChrome.setClipChildren(false);
        homeTopChrome.setClipToPadding(false);
        homeTopChrome.setElevation(0f);
        homeTopChrome.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot)) syncHomeScrollPadding();
        });
        screen.addView(homeTopChrome, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Row 1: Frameless Editorial Brand + Live Status <---open glass---> Ultra-slim Utility Capsule
        LinearLayout topBar = new LinearLayout(this);
        homeTopBar = topBar;
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setClipChildren(false);
        topBar.setPadding(dp(18), dp(6), dp(14), dp(8));
        attachHeaderDoubleTap(topBar, homeScroll);
        homeTopChrome.addView(topBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Left Frameless Editorial Brand & Live Status (zero boxy outer pill)
        LinearLayout brandInner = new LinearLayout(this);
        brandInner.setOrientation(LinearLayout.HORIZONTAL);
        brandInner.setGravity(Gravity.CENTER_VERTICAL);
        brandInner.setPadding(dp(2), dp(4), dp(10), dp(4));
        brandInner.setBackground(Theme.hoverBg(Color.TRANSPARENT, Theme.withAlpha(theme.INK, 14), dp(14)));
        brandInner.setClickable(true);
        Spring.attachPressSpring(brandInner, 0.96f);
        brandInner.setOnClickListener(v -> {
            haptics.tick(v);
            if ("Offline".equals(api.getActiveLabel()) || !listError.isEmpty()) {
                reconnectBridgeNow(true);
                return;
            }
            if (homeScroll != null && homeScroll.getScrollY() > dp(24)) {
                setHomeFilterTucked(false);
                homeScroll.smoothScrollTo(0, 0);
                return;
            }
            List<Models.ConversationItem> runningNow = new ArrayList<>();
            for (Models.ConversationItem c : conversations) {
                if (!c.archived && c.isRunning()) runningNow.add(c);
            }
            if (runningNow.size() == 1) {
                openConversation(runningNow.get(0));
            } else if (runningNow.size() > 1) {
                sheets.showSwitchThreadSheet(runningNow, "", unreadFinishedIds, conv -> openConversation(conv));
            } else {
                sheets.showSettingsSheet();
            }
        });

        ImageView logo = new ImageView(this);
        logo.setImageDrawable(new AgIcons("brand", theme.INK).size(dp(18)));
        brandInner.addView(logo, new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout brandStack = new LinearLayout(this);
        brandStack.setOrientation(LinearLayout.VERTICAL);
        brandStack.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsLp.leftMargin = dp(9);
        brandInner.addView(brandStack, bsLp);

        TextView brand = UiWidgets.boldText(this, "CybrRemote", 17f, theme.INK);
        Typography.styleDisplay(brand);
        brand.setSingleLine(true);
        brandStack.addView(brand);

        LinearLayout connRow = new LinearLayout(this);
        connRow.setOrientation(LinearLayout.HORIZONTAL);
        connRow.setGravity(Gravity.CENTER_VERTICAL);
        brandStack.addView(connRow);

        homeConnDot = new View(this);
        homeConnDot.setBackground(Theme.circle(theme.FAINT, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(5), dp(5));
        dLp.rightMargin = dp(5);
        connRow.addView(homeConnDot, dLp);

        homeConnLabel = UiWidgets.text(this, "Connecting", 10.8f, theme.FAINT, false);
        homeConnLabel.setFontFeatureSettings("tnum");
        homeConnLabel.setSingleLine(true);
        homeConnLabel.setEllipsize(TextUtils.TruncateAt.END);
        homeConnLabel.setMaxWidth(dp(150));
        connRow.addView(homeConnLabel);

        topBar.addView(brandInner, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Open breathing space so CybrLauncher & scrolling content shine cleanly across the top
        topBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Right Slim Floating Liquid Glass Utility Capsule ([Credits  Settings], zero clunky divider sticks)
        LiquidGlassContainer utilIsland = new LiquidGlassContainer(
            this, giBackdrop, homeScroll, 99, initLensBlur, 15f, glassTint, theme.BLUE, theme.lightMode);
        utilIsland.setTranslucentBackdrop(transparentGlass);
        homeLenses.add(utilIsland.getLens());

        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        utilRow.setGravity(Gravity.CENTER_VERTICAL);
        utilRow.setPadding(dp(4), dp(2), dp(3), dp(2));
        utilIsland.addView(utilRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout quotaBtn = new LinearLayout(this);
        quotaBtn.setOrientation(LinearLayout.HORIZONTAL);
        quotaBtn.setGravity(Gravity.CENTER_VERTICAL);
        quotaBtn.setMinimumHeight(dp(34));
        quotaBtn.setPadding(dp(9), dp(4), dp(8), dp(4));
        quotaBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, Theme.withAlpha(theme.INK, 14), dp(99)));
        quotaBtn.setContentDescription("Usage and credits");
        quotaBtn.setClickable(true);
        Spring.attachPressSpring(quotaBtn, 0.92f);
        quotaBtn.setOnClickListener(v -> {
            haptics.tick(v);
            onOpenUsageSheet();
        });
        ImageView gIc = new ImageView(this);
        gIc.setImageDrawable(new AgIcons("gauge", theme.INK).size(dp(15)));
        quotaBtn.addView(gIc, new LinearLayout.LayoutParams(dp(15), dp(15)));
        homeCreditBadgeTv = UiWidgets.text(this, lastCreditBadgeText, 11.2f,
            lastCreditBadgeColor != 0 ? lastCreditBadgeColor : theme.MUTED, true);
        homeCreditBadgeTv.setFontFeatureSettings("tnum");
        homeCreditBadgeTv.setSingleLine(true);
        homeCreditBadgeTv.setVisibility(lastCreditBadgeText.isEmpty() ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.leftMargin = dp(5);
        quotaBtn.addView(homeCreditBadgeTv, crLp);
        utilRow.addView(quotaBtn);

        utilRow.addView(UiWidgets.framelessIconBtn(this, theme, "settings", theme.INK, 16, 34, "Settings", v -> {
            haptics.tick(v);
            sheets.showSettingsSheet();
        }));
        topBar.addView(utilIsland, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Expandable Floating Liquid Glass Search Capsule
        searchBarContainer = new LinearLayout(this);
        searchBarContainer.setOrientation(LinearLayout.HORIZONTAL);
        searchBarContainer.setGravity(Gravity.CENTER_VERTICAL);
        searchBarContainer.setPadding(dp(14), 0, dp(8), 0);
        searchBarContainer.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 99, false));
        searchBarContainer.setVisibility(searchVisible || !searchQuery.isEmpty() ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        sbLp.leftMargin = dp(14);
        sbLp.rightMargin = dp(14);
        sbLp.bottomMargin = dp(8);
        homeTopChrome.addView(searchBarContainer, sbLp);

        ImageView sIc = new ImageView(this);
        sIc.setImageDrawable(new AgIcons("search", theme.FAINT).size(dp(15)));
        searchBarContainer.addView(sIc, new LinearLayout.LayoutParams(dp(15), dp(15)));

        searchInput = new EditText(this);
        searchInput.setHint("Search titles, prompts, replies, or projects\u2026");
        searchInput.setHintTextColor(theme.FAINT);
        searchInput.setTextColor(theme.INK);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        Typography.styleBody(searchInput);
        searchInput.setSingleLine(true);
        searchInput.setBackgroundColor(Color.TRANSPARENT);
        searchInput.setPadding(dp(10), 0, dp(6), 0);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        if (!searchQuery.isEmpty()) searchInput.setText(searchQuery);
        searchInput.addTextChangedListener(MainIoAndExport.afterTextChanged(s -> {
            searchQuery = s.trim();
            if (searchClearBtn != null) {
                FlipAnimator.animateVisibility(searchBarContainer, searchClearBtn,
                    !searchQuery.isEmpty(), dp(8), 0f, 0.80f);
            }
            main.removeCallbacks(remoteSearchRunnable);
            if (searchQuery.length() >= 2) {
                main.postDelayed(remoteSearchRunnable, 280L);
            } else {
                remoteSearchResults.clear();
                remoteSearchQuery = "";
            }
            renderHomeList(false);
        }));
        searchInput.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard(v);
            return true;
        });
        searchBarContainer.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        searchClearBtn = UiWidgets.framelessIconBtn(this, theme, "close", theme.FAINT, 15, 32, v -> {
            haptics.tick(v);
            searchInput.setText("");
            toggleHomeSearch(false);
        });
        searchClearBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        searchBarContainer.addView(searchClearBtn);

        // Row 2: Slim Floating Liquid Glass Filter Capsule (real curved meniscus glass, auto-tucks on scroll)
        LiquidGlassContainer filterGlassWrap = new LiquidGlassContainer(
            this, giBackdrop, homeScroll, 99, initLensBlur, 14f, glassTint, theme.BLUE, theme.lightMode);
        filterGlassWrap.setTranslucentBackdrop(transparentGlass);
        homeFilterIsland = filterGlassWrap;
        homeLenses.add(filterGlassWrap.getLens());
        LinearLayout.LayoutParams fiWrapLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        fiWrapLp.leftMargin = dp(14);
        fiWrapLp.rightMargin = dp(14);
        fiWrapLp.bottomMargin = dp(5);
        homeTopChrome.addView(filterGlassWrap, fiWrapLp);

        LinearLayout stripBar = new LinearLayout(this);
        stripBar.setOrientation(LinearLayout.HORIZONTAL);
        stripBar.setGravity(Gravity.CENTER_VERTICAL);
        stripBar.setPadding(dp(4), dp(3), dp(4), dp(3));
        filterGlassWrap.addView(stripBar, matchFrame());

        filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setHorizontalFadingEdgeEnabled(true);
        filterScroll.setFadingEdgeLength(dp(22));
        stripBar.addView(filterScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        FrameLayout tabsHost = new FrameLayout(this);
        filterScroll.addView(tabsHost, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Sliding borderless luminous inner pill behind active tab
        filterIndicator = new View(this);
        filterIndicator.setBackground(Theme.innerGlassLens(theme.lightMode, dp(99)));
        FrameLayout.LayoutParams fiLp = new FrameLayout.LayoutParams(
            dp(48), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        fiLp.topMargin = dp(1);
        fiLp.bottomMargin = dp(1);
        tabsHost.addView(filterIndicator, fiLp);

        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsHost.addView(filterRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        filterTabViews.clear();
        String[][] tabs = {
            {"all", "All"}, {"active", "Active"}, {"gemini", "Gemini"}, {"codex", "Codex"}, {"claude", "Claude"}
        };
        for (final String[] t : tabs) {
            TextView tv = UiWidgets.text(this, t[1], 12.5f, theme.FAINT, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(11), 0, dp(11), 0);
            tv.setClickable(true);
            Spring.attachPressSpring(tv, 0.94f);
            tv.setOnClickListener(v -> {
                haptics.tick(v);
                listFilter = t[0];
                applyCreditBadgeFromAccounts(badgeAccounts);
                prefs.edit().putString("listFilter", listFilter).apply();
                updateFilterStrip();
                renderHomeList(true);
            });
            filterRow.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            filterTabViews.put(t[0], tv);
        }

        // Secondary Filters & View button (Today, Pinned, Starred, Stopped, Archived, Group by Project)
        homeFilterMoreBtn = new LinearLayout(this);
        homeFilterMoreBtn.setOrientation(LinearLayout.HORIZONTAL);
        homeFilterMoreBtn.setGravity(Gravity.CENTER_VERTICAL);
        homeFilterMoreBtn.setPadding(dp(9), 0, dp(9), 0);
        homeFilterMoreBtn.setContentDescription("More filters and view options");
        homeFilterMoreBtn.setClickable(true);
        Spring.attachPressSpring(homeFilterMoreBtn, 0.92f);
        homeFilterMoreIcon = new ImageView(this);
        homeFilterMoreIcon.setImageDrawable(new AgIcons("sliders", theme.FAINT).size(dp(13)));
        homeFilterMoreBtn.addView(homeFilterMoreIcon, new LinearLayout.LayoutParams(dp(13), dp(13)));
        homeFilterMoreLabel = UiWidgets.text(this, "", 11.2f, theme.BLUE_TEXT, true);
        homeFilterMoreLabel.setSingleLine(true);
        homeFilterMoreLabel.setVisibility(View.GONE);
        LinearLayout.LayoutParams fmlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fmlLp.leftMargin = dp(5);
        homeFilterMoreBtn.addView(homeFilterMoreLabel, fmlLp);
        homeFilterMoreBtn.setOnClickListener(v -> {
            haptics.tick(v);
            openHomeFiltersSheet();
        });
        LinearLayout.LayoutParams fmBtnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        fmBtnLp.leftMargin = dp(4);
        stripBar.addView(homeFilterMoreBtn, fmBtnLp);

        // Frameless Batch Multi-Select Cleanup Bar (Archive / Delete)
        homeSelectBar = new LinearLayout(this);
        homeSelectBar.setOrientation(LinearLayout.HORIZONTAL);
        homeSelectBar.setGravity(Gravity.CENTER_VERTICAL);
        homeSelectBar.setPadding(dp(14), dp(6), dp(12), dp(8));
        homeSelectBar.setVisibility(View.GONE);
        homeSelectCountTv = UiWidgets.boldText(this, "0 selected", 12.5f, theme.INK);
        homeSelectBar.addView(homeSelectCountTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView hArchBtn = UiWidgets.boldText(this, "archived".equals(listFilter) ? "Unarchive" : "Archive", 12f, theme.BLUE_TEXT);
        hArchBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        hArchBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        hArchBtn.setOnClickListener(v -> { haptics.confirm(v); performBatchHomeArchive(); });
        homeSelectArchiveBtn = hArchBtn;
        homeSelectBar.addView(hArchBtn);
        TextView hDelBtn = UiWidgets.boldText(this, "Delete", 12f, theme.RED);
        hDelBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        hDelBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        hDelBtn.setOnClickListener(v -> { haptics.dismiss(v); performBatchHomeDelete(); });
        homeSelectBar.addView(hDelBtn);
        TextView hCancelBtn = UiWidgets.text(this, "Done", 12f, theme.MUTED, true);
        hCancelBtn.setPadding(dp(10), dp(5), dp(6), dp(5));
        hCancelBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        hCancelBtn.setOnClickListener(v -> { haptics.tick(v); toggleHomeSelectMode(false); });
        homeSelectBar.addView(hCancelBtn);
        homeTopChrome.addView(homeSelectBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Layer 3: Pull-to-Refresh Refracting Liquid Glass Orb
        homeRefreshOrb = new FrameLayout(this);
        homeRefreshOrb.setElevation(dp(6));
        homeRefreshOrb.setOutlineProvider(Theme.roundOutline(dp(20)));
        homeRefreshOrb.setClipToOutline(true);
        homeRefreshOrb.setVisibility(View.GONE);
        homeRefreshLens = new LiquidGlassLensView(this);
        homeRefreshLens.setSources(giBackdrop, homeScroll);
        homeRefreshLens.setTranslucentBackdrop(transparentGlass);
        homeRefreshLens.setOptics(99, 99, 99, 99, 12f, 18f, 1.0f,
            Theme.withAlpha(theme.GLASS_SHEET, theme.lightMode ? 196 : 150), theme.BLUE, theme.lightMode);
        homeRefreshOrb.addView(homeRefreshLens, matchFrame());
        ImageView orbIc = new ImageView(this);
        orbIc.setImageDrawable(new AgIcons("refresh", theme.INK).size(dp(17)));
        homeRefreshOrb.addView(orbIc, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        FrameLayout.LayoutParams orbLp = new FrameLayout.LayoutParams(
            dp(40), dp(40), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        orbLp.topMargin = insetTop + dp(78);
        screen.addView(homeRefreshOrb, orbLp);

        GestureHelper.attachPullToRefresh(homeScroll, homeRefreshOrb, haptics, () -> {
            fetchConversations(true);
            refreshHomeCreditBadge(true);
            toast("Refreshing\u2026");
        });

        // Layer 3b: Floating In-App Undo Pill (for Swipe-to-Archive)
        homeUndoBanner = new LinearLayout(this);
        homeUndoBanner.setOrientation(LinearLayout.HORIZONTAL);
        homeUndoBanner.setGravity(Gravity.CENTER_VERTICAL);
        homeUndoBanner.setPadding(dp(16), dp(10), dp(10), dp(10));
        homeUndoBanner.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 99, false));
        homeUndoBanner.setElevation(dp(12));
        homeUndoBanner.setVisibility(View.GONE);
        homeUndoMsgTv = UiWidgets.text(this, "Archived", 13f, theme.INK, false);
        homeUndoBanner.addView(homeUndoMsgTv);
        homeUndoActionBtn = UiWidgets.boldText(this, "Undo", 13f, theme.BLUE_TEXT);
        homeUndoActionBtn.setPadding(dp(12), dp(4), dp(8), dp(4));
        homeUndoActionBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.BLUE_SUBTLE, dp(99)));
        homeUndoActionBtn.setClickable(true);
        LinearLayout.LayoutParams uaLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uaLp.leftMargin = dp(8);
        homeUndoBanner.addView(homeUndoActionBtn, uaLp);
        FrameLayout.LayoutParams undoLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        undoLp.bottomMargin = insetBottom + dp(74);
        screen.addView(homeUndoBanner, undoLp);

        // Whisper-light bottom edge fade beneath floating Liquid Glass dock & system nav bar
        homeBottomFade = new View(this);
        updateHomeBottomFadeDrawable();
        screen.addView(homeBottomFade, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, insetBottom + dp(78), Gravity.BOTTOM));

        // Layer 4: Sleek Ultra-Clean Floating Liquid Glass Bottom Dock
        homeBottomDock = new LinearLayout(this);
        homeBottomDock.setOrientation(LinearLayout.HORIZONTAL);
        homeBottomDock.setGravity(Gravity.CENTER_VERTICAL);
        homeBottomDock.setClipChildren(false);

        // Left Grouped Floating Liquid Glass Capsule ([Search  Switch  Terminal], zero divider sticks)
        LiquidGlassContainer leftToolsIsland = new LiquidGlassContainer(
            this, giBackdrop, homeScroll, 99, initLensBlur, 16f, glassTint, theme.BLUE, theme.lightMode);
        leftToolsIsland.setTranslucentBackdrop(transparentGlass);
        homeSearchLens = leftToolsIsland.getLens();
        homeSwitchLens = null;
        homeLenses.add(leftToolsIsland.getLens());

        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        toolsRow.setPadding(dp(4), dp(2), dp(4), dp(2));
        leftToolsIsland.addView(toolsRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        toolsRow.addView(UiWidgets.framelessIconBtn(this, theme, "search", theme.INK, 16, 38, "Search conversations", v -> {
            haptics.tick(v);
            toggleHomeSearch(!searchVisible);
        }));

        FrameLayout dockSwitchBtn = new FrameLayout(this);
        dockSwitchBtn.setClickable(true);
        dockSwitchBtn.setContentDescription("Jump to active or switch conversation");
        dockSwitchBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, Theme.withAlpha(theme.INK, 14), dp(99)));
        Spring.attachPressSpring(dockSwitchBtn, 0.90f);
        ImageView swIc = new ImageView(this);
        swIc.setImageDrawable(new AgIcons("switch_arrows", theme.INK).size(dp(15)));
        dockSwitchBtn.addView(swIc, new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
        homeDockActiveDot = new View(this);
        homeDockActiveHalo = new Theme.HaloDotDrawable(theme.GREEN, true);
        homeDockActiveDot.setBackground(homeDockActiveHalo);
        homeDockActiveDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams dadLp = new FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP | Gravity.RIGHT);
        dadLp.topMargin = dp(6);
        dadLp.rightMargin = dp(6);
        dockSwitchBtn.addView(homeDockActiveDot, dadLp);
        dockSwitchBtn.setOnClickListener(v -> {
            haptics.tick(v);
            List<Models.ConversationItem> priority = new ArrayList<>();
            for (Models.ConversationItem c : conversations) {
                if (!c.archived && (c.isWaiting() || c.isRunning())) priority.add(c);
            }
            if (priority.size() == 1) {
                openConversation(priority.get(0));
            } else {
                showThreadSwitcherDialog();
            }
        });
        toolsRow.addView(dockSwitchBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        toolsRow.addView(UiWidgets.framelessIconBtn(this, theme, "terminal", theme.INK, 15, 38, "PC Terminal", v -> {
            haptics.tick(v);
            sheets.showTerminalSheet(selectedWorkspace);
        }));

        homeBottomDock.addView(leftToolsIsland, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Open breathing center gap so the feed & CybrLauncher flow visibly between the two bottom islands
        homeBottomDock.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Right Slim Floating Liquid Glass New Chat Pill
        LiquidGlassContainer fabIsland = new LiquidGlassContainer(
            this, giBackdrop, homeScroll, 99, initLensBlur, 16f, glassAccentTint, theme.BLUE, theme.lightMode);
        fabIsland.setTranslucentBackdrop(transparentGlass);
        homeFabWrap = fabIsland;
        homeQuickLens = fabIsland.getLens();
        homeLenses.add(homeQuickLens);
        homeFabWrap.setClickable(true);
        homeFabWrap.setContentDescription("New chat (swipe up to search)");
        GestureHelper.attachSwipeUpAction(homeFabWrap, homeQuickLens, haptics, () -> toggleHomeSearch(true));

        LinearLayout fabContent = new LinearLayout(this);
        fabContent.setOrientation(LinearLayout.HORIZONTAL);
        fabContent.setGravity(Gravity.CENTER_VERTICAL);
        fabContent.setPadding(dp(15), dp(11), dp(17), dp(11));
        homeFabProviderIcon = new ImageView(this);
        fabContent.addView(homeFabProviderIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));

        TextView fabTxt = UiWidgets.boldText(this, "New Chat", 13.5f, theme.INK);
        LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftLp.leftMargin = dp(7);
        fabContent.addView(fabTxt, ftLp);
        homeFabWrap.addView(fabContent, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        homeFabWrap.setOnClickListener(v -> {
            haptics.tick(v);
            openNewChatCanvas();
        });
        homeFabWrap.setOnLongClickListener(v -> {
            haptics.tick(v);
            sheets.showModelPicker(false);
            return true;
        });

        homeBottomDock.addView(homeFabWrap, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM);
        dockLp.leftMargin = dp(16);
        dockLp.rightMargin = dp(16);
        dockLp.bottomMargin = insetBottom + dp(14);
        screen.addView(homeBottomDock, dockLp);

        syncComposerLabels();
        return screen;
    }

    private void openHomeFiltersSheet() {
        long todayStartMs = Models.startOfLocalDayMs(System.currentTimeMillis());
        int runningCount = 0, attentionCount = 0;
        int todayCount = 0, stoppedCount = 0, pinnedCount = 0, starredCount = 0;
        for (Models.ConversationItem c : conversations) {
            if (!c.archived) {
                if (c.isRunning()) runningCount++;
                if (c.isNeedsAttention()) attentionCount++;
                if (Models.isConversationToday(c, todayStartMs)) todayCount++;
                if (c.isStopped()) stoppedCount++;
                if (c.pinned) pinnedCount++;
                if (c.starred) starredCount++;
            }
        }
        sheets.showHomeFiltersSheet(listFilter, runningCount, attentionCount, todayCount, stoppedCount, pinnedCount, starredCount,
            archivedConversations.size(), groupByProject, new SheetsController.HomeFilterCallback() {
                @Override public void onSelectFilter(String filterKey) {
                    boolean loadArch = "archived".equals(filterKey) && archivedConversations.isEmpty();
                    listFilter = filterKey;
                    applyCreditBadgeFromAccounts(badgeAccounts);
                    prefs.edit().putString("listFilter", listFilter).apply();
                    updateHomeConnState();
                    updateFilterStrip();
                    updateHomeSelectBarCount();
                    if (loadArch) fetchConversations(true);
                    else renderHomeList(true);
                }
                @Override public void onToggleGroupByProject(boolean enabled) {
                    groupByProject = enabled;
                    prefs.edit().putBoolean("groupByProject", groupByProject).apply();
                    updateFilterStrip();
                    renderHomeList(true);
                }
            });
    }

    private void refreshHomeCreditBadge(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && (now - lastCreditBadgeFetchMs) < 45_000L && !lastCreditBadgeText.isEmpty()) return;
        lastCreditBadgeFetchMs = now;
        netExec.execute(() -> {
            try {
                final List<ProviderLimits.Account> accs = api.getProviderLimits();
                main.post(() -> {
                    if (!destroyed) applyCreditBadgeFromAccounts(accs);
                });
            } catch (Exception e) {
                Log.w("CybrRemote", "refreshHomeCreditBadge failed: " + e.getMessage());
            }
        });
    }

    private void toggleHomeSearch(boolean show) {
        searchVisible = show;
        if (show) setHomeFilterTucked(false);
        if (searchBarContainer != null) {
            FlipAnimator.animateVisibility(homeTopChrome != null ? homeTopChrome : homeScreen,
                searchBarContainer, show, 0f, -dp(12), 0.96f);
        }
        if (show && searchInput != null) {
            searchInput.post(() -> {
                if (searchInput != null && searchVisible) {
                    searchInput.requestFocus();
                    showKeyboard(searchInput);
                }
            });
        } else if (!show && searchInput != null) {
            searchQuery = "";
            remoteSearchQuery = "";
            remoteSearchResults.clear();
            searchInput.setText("");
            hideKeyboard(searchInput);
            renderHomeList(false);
        }
    }

    private void updateFilterStrip() {
        int allCount = 0;
        int activeCount = 0;
        int geminiCount = 0;
        int runningCount = 0;
        int codexCount = 0;
        int claudeCount = 0;
        for (Models.ConversationItem c : conversations) {
            if (!c.archived) {
                allCount++;
                if (c.isRunning()) runningCount++;
                if (c.isRunning() || c.isStopping() || c.isNeedsAttention()) activeCount++;
                if (c.isCodex()) codexCount++;
                else if (c.isClaude()) claudeCount++;
                else geminiCount++;
            }
        }
        if (giBackdrop != null) {
            giBackdrop.setAgentActive(runningCount > 0);
        }
        String fSig = allCount + "|" + activeCount + "|" + geminiCount + "|" + runningCount
            + "|" + codexCount + "|" + claudeCount + "|" + listFilter + "|" + groupByProject;
        if (fSig.equals(lastFilterStripSig)) return;
        lastFilterStripSig = fSig;

        TextView allTab = filterTabViews.get("all");
        if (allTab != null) allTab.setText(allCount > 0 ? ("All " + allCount) : "All");
        TextView actTab = filterTabViews.get("active");
        if (actTab != null) actTab.setText(activeCount > 0 ? ("Active " + activeCount) : "Active");
        TextView geminiTab = filterTabViews.get("gemini");
        if (geminiTab != null) geminiTab.setText(geminiCount > 0 ? ("Gemini " + geminiCount) : "Gemini");
        TextView codexTab = filterTabViews.get("codex");
        if (codexTab != null) codexTab.setText(codexCount > 0 ? ("Codex " + codexCount) : "Codex");
        TextView claudeTab = filterTabViews.get("claude");
        if (claudeTab != null) claudeTab.setText(claudeCount > 0 ? ("Claude " + claudeCount) : "Claude");

        for (Map.Entry<String, TextView> e : filterTabViews.entrySet()) {
            boolean sel = e.getKey().equals(listFilter);
            e.getValue().setTextColor(sel ? theme.INK : theme.FAINT);
        }
        final TextView active = filterTabViews.get(listFilter);
        if (filterIndicator != null && filterRow != null) {
            if (active != null) {
                filterIndicator.setAlpha(1f);
                final Runnable moveInd = () -> {
                    int w = active.getWidth();
                    if (w <= 0) return;
                    Spring.springWidth(filterIndicator, w, 760f, 36f);
                    Spring.springTranslate(filterIndicator, active.getLeft(), 0f, 760f, 36f);
                    if (filterScroll != null) {
                        filterScroll.smoothScrollTo(Math.max(0, active.getLeft() - dp(32)), 0);
                    }
                };
                filterRow.requestLayout();
                final ViewTreeObserver vto = filterRow.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                        @Override
                        public boolean onPreDraw() {
                            ViewTreeObserver cur = filterRow.getViewTreeObserver();
                            if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                            moveInd.run();
                            return true;
                        }
                    });
                } else {
                    filterRow.post(moveInd);
                }
            } else {
                filterIndicator.setAlpha(0f);
            }
        }

        if (homeFilterMoreBtn != null && homeFilterMoreIcon != null && homeFilterMoreLabel != null) {
            String secLabel = "";
            if ("today".equals(listFilter)) secLabel = "Today";
            else if ("pinned".equals(listFilter)) secLabel = "Pinned";
            else if ("starred".equals(listFilter)) secLabel = "Starred";
            else if ("stopped".equals(listFilter)) secLabel = "Stopped";
            else if ("archived".equals(listFilter)) secLabel = "Archived";
            else if ("attention".equals(listFilter)) secLabel = "Attention";
            else if ("running".equals(listFilter)) secLabel = "Running";
            boolean hasSec = !secLabel.isEmpty();
            boolean highlight = hasSec || groupByProject;
            homeFilterMoreBtn.setBackground(Theme.hoverBg(
                hasSec ? theme.BLUE_SUBTLE : (groupByProject ? theme.SURFACE_HOVER : Color.TRANSPARENT),
                theme.SURFACE_HOVER, dp(99)));
            homeFilterMoreIcon.setImageDrawable(new AgIcons(
                "sliders", highlight ? theme.BLUE_TEXT : theme.FAINT).size(dp(14)));
            homeFilterMoreLabel.setText(secLabel);
            homeFilterMoreLabel.setVisibility(hasSec ? View.VISIBLE : View.GONE);
        }
    }

    private static final class HomeRowHolder {
        View row;
        LinearLayout childrenWrap;
        View childrenRail;
        LinearLayout childrenCol;
        View hairline;
        View statusDot;
        Theme.HaloDotDrawable statusDotHalo;
        TextView titleTv;
        ImageView providerIcon;
        TextView stateTagTv;
        TextView metaSepTv;
        ImageView pinIcon;
        ImageView starIcon;
        TextView timeTv;
        TextView previewTv;
        TextView pinPeekTv;
        TextView starPeekTv;
        LinearLayout accordionToggle;
        ImageView accordionIcon;
        TextView accordionLabelTv;
        TextView accordionLiveTv;
        ImageView accordionChevron;
        Models.ConversationItem boundItem;
        List<Models.ConversationItem> boundChildConvs;
        boolean boundForceExpand;
        boolean accordionHasLiveChild;
        String lastRenderSig = "";
        String lastAccordionSig = "";
    }

    private boolean isHomeAccordionExpanded(String parentId, boolean hasLiveChild, boolean forceOpen) {
        if (collapsedHomeAccordions.contains(parentId)) return false;
        if (forceOpen) return true;
        return expandedHomeAccordions.contains(parentId);
    }

    private void toggleHomeAccordion(String parentId, boolean currentlyExpanded, boolean hasLiveChild) {
        if (parentId == null || parentId.isEmpty()) return;
        if (currentlyExpanded) {
            expandedHomeAccordions.remove(parentId);
            collapsedHomeAccordions.add(parentId);
        } else {
            collapsedHomeAccordions.remove(parentId);
            expandedHomeAccordions.add(parentId);
        }
        renderHomeList(true);
    }

    private static boolean hasRunningChild(List<Models.ConversationItem> kids) {
        if (kids == null) return false;
        for (Models.ConversationItem k : kids) {
            if (k != null && (k.isRunning() || k.isStopping())) return true;
        }
        return false;
    }

    private static boolean hasWaitingChild(List<Models.ConversationItem> kids) {
        if (kids == null) return false;
        for (Models.ConversationItem k : kids) {
            if (k != null && k.isWaiting()) return true;
        }
        return false;
    }

    private void sortConversationsList(List<Models.ConversationItem> list) {
        MainIoAndExport.sortConversationsList(list, homeSortByRecent);
    }

    private void refreshHomeBlurs() {
        if (homeTopBlur != null) homeTopBlur.post(() -> { if (homeTopBlur != null) homeTopBlur.requestRefresh(); });
        for (final LiquidGlassLensView l : homeLenses) {
            if (l != null) l.post(() -> { if (l.isAttachedToWindow()) l.requestRefresh(); });
        }
    }

    private void refreshChatBlurs() {
        if (chatTopBlur != null) chatTopBlur.post(() -> { if (chatTopBlur != null) chatTopBlur.requestRefresh(); });
        if (chatBottomBlur != null) chatBottomBlur.post(() -> { if (chatBottomBlur != null) chatBottomBlur.requestRefresh(); });
        for (final LiquidGlassLensView l : chatLenses) {
            if (l != null) l.post(() -> { if (l.isAttachedToWindow()) l.requestRefresh(); });
        }
        if (chatScrollOrbLens != null) chatScrollOrbLens.post(() -> { if (chatScrollOrbLens != null) chatScrollOrbLens.requestRefresh(); });
    }

    private void renderHomeList() {
        renderHomeList(false);
    }

    private void renderHomeList(boolean animateFlip) {
        if (homeListCol == null) return;
        if (animateFlip) {
            float dens = getResources().getDisplayMetrics().density;
            FlipAnimator.morph(homeListCol, () -> renderHomeListInternal(), FlipAnimator.listConfig(8f, dens));
        } else {
            renderHomeListInternal();
        }
        refreshHomeBlurs();
    }

    private boolean matchesListFilter(Models.ConversationItem c, long todayStartMs) {
        return MainIoAndExport.matchesListFilter(c, listFilter, todayStartMs);
    }

    private void renderHomeListInternal() {
        if (homeListCol == null) return;
        List<Models.ConversationItem> src = "archived".equals(listFilter) ? archivedConversations : conversations;
        List<Models.ConversationItem> filtered = new ArrayList<>();
        String q = searchQuery.toLowerCase(Locale.US);
        long todayStartMs = Models.startOfLocalDayMs(System.currentTimeMillis());

        if (!q.isEmpty() && q.equalsIgnoreCase(remoteSearchQuery) && !remoteSearchResults.isEmpty()) {
            for (Models.ConversationItem c : remoteSearchResults) {
                if (matchesListFilter(c, todayStartMs)) filtered.add(c);
            }
        } else {
            for (Models.ConversationItem c : src) {
                if (!matchesListFilter(c, todayStartMs)) continue;
                if (!q.isEmpty()) {
                    String hay = (c.displayTitle() + " " + c.providerLabel + " " + c.projectId + " " + c.cwd + " " + c.displayPreview() + " " + c.currentFocus)
                        .toLowerCase(Locale.US);
                    if (!hay.contains(q)) continue;
                }
                filtered.add(c);
            }
        }
        sortConversationsList(filtered);

        if (filtered.isEmpty()) {
            String emptySig = "EMPTY|" + loadingList + "|" + listError + "|" + conversations.size();
            if (emptySig.equals(lastHomeListSig)) return;
            lastHomeListSig = emptySig;
            renderedHomeIds.clear();
            lastHomeGrouped = groupByProject;
            homeListCol.removeAllViews();

            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(48), dp(24), dp(32));
            if (!listError.isEmpty() && conversations.isEmpty()) {
                empty.addView(UiWidgets.text(this, "Bridge offline", 15.5f, theme.INK, true));
                TextView msg = UiWidgets.text(this, listError + "\nCheck LAN / Tailscale settings.", 13f, theme.MUTED, false);
                msg.setGravity(Gravity.CENTER);
                msg.setPadding(0, dp(6), 0, dp(16));
                empty.addView(msg);

                TextView btn = UiWidgets.boldText(this, "Bridge Settings", 13f, theme.ON_BLUE);
                btn.setPadding(dp(18), dp(9), dp(18), dp(9));
                btn.setBackground(Theme.rect(theme.BLUE, Color.TRANSPARENT, 0, dp(99)));
                btn.setClickable(true);
                Spring.attachPressSpring(btn, 0.95f);
                btn.setOnClickListener(v -> {
                    haptics.tick(v);
                    sheets.showSettingsSheet();
                });
                empty.addView(btn);
            } else {
                String msg = loadingList ? "Syncing conversations\u2026" : "No conversations found";
                empty.addView(UiWidgets.text(this, msg, 14f, theme.FAINT, false));
                if (!loadingList && (!"all".equals(listFilter) || !searchQuery.isEmpty())) {
                    TextView clrBtn = UiWidgets.boldText(this, "Clear filter", 13f, theme.BLUE_TEXT);
                    clrBtn.setPadding(dp(16), dp(9), dp(16), dp(9));
                    clrBtn.setBackground(Theme.hoverBorderedBg(theme.BLUE_SUBTLE, theme.SURFACE_HOVER,
                        Theme.withAlpha(theme.BLUE, 80), Math.max(1, dp(1)), dp(99)));
                    clrBtn.setClickable(true);
                    Spring.attachPressSpring(clrBtn, 0.95f);
                    clrBtn.setOnClickListener(v -> {
                        haptics.tick(v);
                        listFilter = "all";
                        prefs.edit().putString("listFilter", "all").apply();
                        if (searchVisible || !searchQuery.isEmpty()) toggleHomeSearch(false);
                        applyCreditBadgeFromAccounts(badgeAccounts);
                        updateFilterStrip();
                        renderHomeList(true);
                    });
                    LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cbLp.topMargin = dp(14);
                    empty.addView(clrBtn, cbLp);
                }
            }
            homeListCol.addView(empty);
            return;
        }

        if (homeRowHolders.size() > 150) {
            Set<String> keepIds = new HashSet<>();
            for (Models.ConversationItem c : conversations) if (c.id != null) keepIds.add(c.id);
            for (Models.ConversationItem c : archivedConversations) if (c.id != null) keepIds.add(c.id);
            for (Models.ConversationItem c : remoteSearchResults) if (c.id != null) keepIds.add(c.id);
            homeRowHolders.keySet().retainAll(keepIds);
        }

        // Build Orchestrator parent -> child conversation tree (ACP handoffs, forks, Codex/Claude child threads).
        // Also attach non-archived children from `src` whose visible parent is in `filtered` so filters like
        // Active / Gemini / Today still display spawned ACP/Codex/Claude child chats under their parent accordion.
        Map<String, Models.ConversationItem> filteredById = new HashMap<>(filtered.size());
        for (Models.ConversationItem c : filtered) {
            if (c.id != null && !c.id.isEmpty()) filteredById.put(c.id, c);
        }
        Map<String, Models.ConversationItem> allSrcById = new HashMap<>(src.size());
        for (Models.ConversationItem c : src) {
            if (c.id != null && !c.id.isEmpty()) allSrcById.put(c.id, c);
        }
        Map<String, List<Models.ConversationItem>> childConvsByParent = new HashMap<>();
        Map<String, Set<String>> childIdsAddedByParent = new HashMap<>();
        Set<String> nestedChildIds = new HashSet<>();
        for (Models.ConversationItem c : filtered) {
            if (c.parentConversationId == null || c.parentConversationId.isEmpty() || c.parentConversationId.equals(c.id)) {
                continue;
            }
            // Climb to visible top-level ancestor (with cycle guard)
            String ancestor = c.parentConversationId;
            Set<String> visited = new HashSet<>();
            visited.add(c.id);
            String visibleRoot = "";
            while (ancestor != null && !ancestor.isEmpty() && !visited.contains(ancestor)) {
                visited.add(ancestor);
                Models.ConversationItem pObj = filteredById.get(ancestor);
                if (pObj == null) pObj = allSrcById.get(ancestor);
                if (pObj == null) break;
                if (filteredById.containsKey(pObj.id)) visibleRoot = pObj.id;
                ancestor = pObj.parentConversationId;
            }
            if (!visibleRoot.isEmpty() && !visibleRoot.equals(c.id)) {
                List<Models.ConversationItem> kids = childConvsByParent.get(visibleRoot);
                if (kids == null) {
                    kids = new ArrayList<>();
                    childConvsByParent.put(visibleRoot, kids);
                }
                Set<String> added = childIdsAddedByParent.get(visibleRoot);
                if (added == null) {
                    added = new HashSet<>();
                    childIdsAddedByParent.put(visibleRoot, added);
                }
                if (added.add(c.id)) kids.add(c);
                nestedChildIds.add(c.id);
            }
        }
        if (q.isEmpty() && !"archived".equals(listFilter)) {
            for (Models.ConversationItem c : src) {
                if (c.archived || c.id == null || c.id.isEmpty() || nestedChildIds.contains(c.id)) continue;
                if (c.parentConversationId == null || c.parentConversationId.isEmpty() || c.parentConversationId.equals(c.id)) continue;
                String ancestor = c.parentConversationId;
                Set<String> visited = new HashSet<>();
                visited.add(c.id);
                String visibleRoot = "";
                while (ancestor != null && !ancestor.isEmpty() && !visited.contains(ancestor)) {
                    visited.add(ancestor);
                    Models.ConversationItem pObj = allSrcById.get(ancestor);
                    if (pObj == null) break;
                    if (filteredById.containsKey(pObj.id)) visibleRoot = pObj.id;
                    ancestor = pObj.parentConversationId;
                }
                if (!visibleRoot.isEmpty() && !visibleRoot.equals(c.id)) {
                    List<Models.ConversationItem> kids = childConvsByParent.get(visibleRoot);
                    if (kids == null) {
                        kids = new ArrayList<>();
                        childConvsByParent.put(visibleRoot, kids);
                    }
                    Set<String> added = childIdsAddedByParent.get(visibleRoot);
                    if (added == null) {
                        added = new HashSet<>();
                        childIdsAddedByParent.put(visibleRoot, added);
                    }
                    if (added.add(c.id)) kids.add(c);
                }
            }
        }
        List<Models.ConversationItem> topLevelFiltered = new ArrayList<>(filtered.size());
        for (Models.ConversationItem c : filtered) {
            if (!nestedChildIds.contains(c.id)) topLevelFiltered.add(c);
        }
        for (List<Models.ConversationItem> kids : childConvsByParent.values()) {
            if (kids != null && kids.size() > 1) {
                sortConversationsList(kids);
            }
        }
        if (!childConvsByParent.isEmpty()) {
            Collections.sort(topLevelFiltered, (a, b) -> {
                if (!homeSortByRecent) {
                    if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                    boolean ra = a.isRunning() || a.isStopping() || hasRunningChild(childConvsByParent.get(a.id));
                    boolean rb = b.isRunning() || b.isStopping() || hasRunningChild(childConvsByParent.get(b.id));
                    if (ra != rb) return ra ? -1 : 1;
                    boolean wa = a.isWaiting() || hasWaitingChild(childConvsByParent.get(a.id));
                    boolean wb = b.isWaiting() || hasWaitingChild(childConvsByParent.get(b.id));
                    if (wa != wb) return wa ? -1 : 1;
                }
                long ua = MainIoAndExport.effectiveTreeActivityMs(a, childConvsByParent.get(a.id));
                long ub = MainIoAndExport.effectiveTreeActivityMs(b, childConvsByParent.get(b.id));
                int cmp = Long.compare(ub, ua);
                return cmp != 0 ? cmp : a.id.compareTo(b.id);
            });
        }
        final boolean hasActiveSearch = !q.isEmpty();

        // Update Home bottom dock active indicator dot
        if (homeDockActiveDot != null) {
            boolean anyWait = false;
            boolean anyRun = false;
            for (Models.ConversationItem c : conversations) {
                if (!c.archived) {
                    if (c.isWaiting()) anyWait = true;
                    if (c.isRunning()) anyRun = true;
                }
            }
            if (anyWait || anyRun) {
                if (homeDockActiveHalo == null) {
                    homeDockActiveHalo = new Theme.HaloDotDrawable(anyWait ? theme.AMBER : theme.GREEN, true);
                    homeDockActiveDot.setBackground(homeDockActiveHalo);
                } else {
                    homeDockActiveHalo.setDotColor(anyWait ? theme.AMBER : theme.GREEN, true);
                }
                homeDockActiveDot.setVisibility(View.VISIBLE);
            } else {
                homeDockActiveDot.setVisibility(View.GONE);
            }
        }

        // Collect waiting threads for top Mission Control "Needs Action" banner
        final List<Models.ConversationItem> waitingAttention = new ArrayList<>();
        if (!hasActiveSearch && !"archived".equals(listFilter)) {
            for (Models.ConversationItem c : conversations) {
                if (!c.archived && c.isWaiting()) waitingAttention.add(c);
            }
        }
        String attentionKey = "";
        if (!waitingAttention.isEmpty()) {
            Models.ConversationItem firstW = waitingAttention.get(0);
            attentionKey = "ATT:" + waitingAttention.size() + ":" + firstW.id + ":"
                + firstW.displayTitle() + ":" + firstW.statusLabel;
        }

        if (!groupByProject) {
            boolean showTimeSections = homeSortByRecent && !hasActiveSearch && !"archived".equals(listFilter);
            List<String> newFlatKeys = new ArrayList<>(topLevelFiltered.size() + 6);
            if (!attentionKey.isEmpty()) newFlatKeys.add(attentionKey);
            String prevBucket = "";
            for (Models.ConversationItem c : topLevelFiltered) {
                if (showTimeSections) {
                    long actMs = MainIoAndExport.effectiveTreeActivityMs(c, childConvsByParent.get(c.id));
                    String bucket = Models.timeSectionLabel(actMs, todayStartMs);
                    if (!bucket.equals(prevBucket)) {
                        newFlatKeys.add("SEC:" + bucket);
                        prevBucket = bucket;
                    }
                }
                newFlatKeys.add("C:" + c.id);
            }
            boolean sameOrderInPlace = !lastHomeGrouped && newFlatKeys.equals(renderedHomeFlatKeys)
                && homeListCol.getChildCount() > 0;
            if (sameOrderInPlace) {
                for (Models.ConversationItem c : topLevelFiltered) {
                    HomeRowHolder h = getOrCreateHomeHolder(c);
                    bindHomeRow(h, c, childConvsByParent.get(c.id), hasActiveSearch);
                }
                lastHomeListSig = "";
                return;
            }
            // Never tear down ScrollView children mid-touch/scroll; update visible holders in place and defer reorder.
            if (homeScrollTouching && !lastHomeGrouped && !renderedHomeFlatKeys.isEmpty()) {
                pendingHomeStructuralRender = true;
                for (Models.ConversationItem c : topLevelFiltered) {
                    HomeRowHolder existing = homeRowHolders.get(c.id);
                    if (existing != null && existing.row != null && existing.row.getParent() == homeListCol) {
                        bindHomeRow(existing, c, childConvsByParent.get(c.id), hasActiveSearch);
                    }
                }
                return;
            }
            renderedHomeIds.clear();
            for (Models.ConversationItem c : topLevelFiltered) renderedHomeIds.add(c.id);
            renderedHomeFlatKeys.clear();
            renderedHomeFlatKeys.addAll(newFlatKeys);
            renderedHomeGroupKeys.clear();
            lastHomeGrouped = false;
            lastHomeListSig = "";
            homeListCol.removeAllViews();
            if (!waitingAttention.isEmpty()) {
                homeListCol.addView(buildHomeAttentionBanner(waitingAttention));
            }
            String emittedBucket = "";
            for (Models.ConversationItem c : topLevelFiltered) {
                if (showTimeSections) {
                    long actMs = MainIoAndExport.effectiveTreeActivityMs(c, childConvsByParent.get(c.id));
                    String bucket = Models.timeSectionLabel(actMs, todayStartMs);
                    if (!bucket.equals(emittedBucket)) {
                        homeListCol.addView(buildHomeTimeSectionHeader(bucket, !emittedBucket.isEmpty()));
                        emittedBucket = bucket;
                    }
                }
                HomeRowHolder h = getOrCreateHomeHolder(c);
                resetHomeRowSwipe(h);
                bindHomeRow(h, c, childConvsByParent.get(c.id), hasActiveSearch);
                detachFromParent(h.row);
                detachFromParent(h.childrenWrap);
                detachFromParent(h.hairline);
                homeListCol.addView(h.row);
                homeListCol.addView(h.childrenWrap);
                homeListCol.addView(h.hairline);
            }
            return;
        }

        Map<String, List<Models.ConversationItem>> groups = new LinkedHashMap<>();
        for (Models.ConversationItem c : topLevelFiltered) {
            String proj = (c.projectId == null || c.projectId.isEmpty() || "outside-of-project".equals(c.projectId))
                ? "General" : c.projectId;
            List<Models.ConversationItem> bucket = groups.get(proj);
            if (bucket == null) {
                bucket = new ArrayList<>();
                groups.put(proj, bucket);
            }
            bucket.add(c);
        }

        List<String> newGroupKeys = new ArrayList<>();
        for (Map.Entry<String, List<Models.ConversationItem>> e : groups.entrySet()) {
            String projName = e.getKey();
            boolean collapsed = collapsedProjects.contains(projName);
            newGroupKeys.add("P:" + projName + ":" + e.getValue().size() + ":" + collapsed);
            if (!collapsed) {
                for (Models.ConversationItem c : e.getValue()) newGroupKeys.add("C:" + c.id);
            }
        }
        // Fast in-place update for grouped mode so live progress/SSE ticks NEVER call removeAllViews() during scroll!
        if (lastHomeGrouped && newGroupKeys.equals(renderedHomeGroupKeys) && homeListCol.getChildCount() > 0) {
            for (Map.Entry<String, List<Models.ConversationItem>> e : groups.entrySet()) {
                if (!collapsedProjects.contains(e.getKey())) {
                    for (Models.ConversationItem c : e.getValue()) {
                        HomeRowHolder h = getOrCreateHomeHolder(c);
                        bindHomeRow(h, c, childConvsByParent.get(c.id), hasActiveSearch);
                    }
                }
            }
            return;
        }
        if (homeScrollTouching && lastHomeGrouped && !renderedHomeGroupKeys.isEmpty()) {
            pendingHomeStructuralRender = true;
            for (Models.ConversationItem c : topLevelFiltered) {
                HomeRowHolder existing = homeRowHolders.get(c.id);
                if (existing != null && existing.row != null && existing.row.getParent() == homeListCol) {
                    bindHomeRow(existing, c, childConvsByParent.get(c.id), hasActiveSearch);
                }
            }
            return;
        }

        renderedHomeGroupKeys.clear();
        renderedHomeGroupKeys.addAll(newGroupKeys);
        renderedHomeFlatKeys.clear();
        lastHomeListSig = "";
        lastHomeGrouped = true;
        renderedHomeIds.clear();

        homeListCol.removeAllViews();
        if (!waitingAttention.isEmpty()) {
            homeListCol.addView(buildHomeAttentionBanner(waitingAttention));
        }
        for (Map.Entry<String, List<Models.ConversationItem>> e : groups.entrySet()) {
            final String projName = e.getKey();
            final boolean collapsed = collapsedProjects.contains(projName);

            LinearLayout pHdr = new LinearLayout(this);
            FlipAnimator.tag(pHdr, "proj:" + projName);
            pHdr.setOrientation(LinearLayout.HORIZONTAL);
            pHdr.setGravity(Gravity.CENTER_VERTICAL);
            pHdr.setPadding(dp(18), dp(11), dp(16), dp(8));
            pHdr.setClickable(true);
            Spring.attachPressSpring(pHdr, 0.985f);
            pHdr.setOnClickListener(v -> {
                haptics.tick(v);
                if (collapsed) collapsedProjects.remove(projName);
                else collapsedProjects.add(projName);
                renderHomeList(true);
            });
            ImageView fi = new ImageView(this);
            fi.setImageDrawable(new AgIcons("folder", theme.FAINT).size(dp(14)));
            pHdr.addView(fi, new LinearLayout.LayoutParams(dp(14), dp(14)));

            TextView pTv = UiWidgets.text(this, projName + " (" + e.getValue().size() + ")", 12.5f, theme.MUTED, true);
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ptLp.leftMargin = dp(8);
            pHdr.addView(pTv, ptLp);

            ImageView ch = new ImageView(this);
            ch.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(dp(14)));
            ch.setRotation(collapsed ? 0f : 90f);
            pHdr.addView(ch, new LinearLayout.LayoutParams(dp(14), dp(14)));
            homeListCol.addView(pHdr);

            if (!collapsed) {
                for (Models.ConversationItem c : e.getValue()) {
                    HomeRowHolder h = getOrCreateHomeHolder(c);
                    resetHomeRowSwipe(h);
                    bindHomeRow(h, c, childConvsByParent.get(c.id), hasActiveSearch);
                    detachFromParent(h.row);
                    detachFromParent(h.childrenWrap);
                    detachFromParent(h.hairline);
                    homeListCol.addView(h.row);
                    homeListCol.addView(h.childrenWrap);
                    homeListCol.addView(h.hairline);
                }
            }
        }
    }

    private View buildHomeTimeSectionHeader(String label, boolean addTopGap) {
        TextView tv = UiWidgets.text(this, label, 11.5f, theme.FAINT, true);
        tv.setPadding(dp(18), dp(addTopGap ? 14 : 6), dp(18), dp(4));
        FlipAnimator.tag(tv, "sec:" + label);
        return tv;
    }

    private View buildHomeAttentionBanner(final List<Models.ConversationItem> waitingList) {
        final Models.ConversationItem first = waitingList.get(0);
        boolean isPerm = first.statusLabel != null && first.statusLabel.contains("Approval");
        int accent = isPerm ? theme.AMBER : theme.BLUE_TEXT;
        int bg = isPerm ? theme.AMBER_BG : theme.BLUE_SUBTLE;
        int border = Theme.withAlpha(accent, theme.lightMode ? 95 : 115);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(13), dp(10), dp(10), dp(10));
        card.setBackground(GlassSurfaceDrawable.card(this, theme, 18, accent));
        card.setClickable(true);
        Spring.attachPressSpring(card, 0.985f);
        FlipAnimator.tag(card, "home_attention");
        card.setOnClickListener(v -> {
            haptics.tick(v);
            openConversation(first);
        });

        View dot = new View(this);
        dot.setBackground(new Theme.HaloDotDrawable(accent, true));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        dLp.rightMargin = dp(8);
        card.addView(dot, dLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String reason = isPerm ? "Approval needed" : "Waiting for answer";
        if (waitingList.size() > 1) reason += " \u00b7 +" + (waitingList.size() - 1) + " more";
        TextView rTv = UiWidgets.boldText(this, reason, 11.4f, accent);
        rTv.setSingleLine(true);
        col.addView(rTv);

        TextView tTv = UiWidgets.text(this, first.displayTitle(), 13.4f, theme.INK, true);
        tTv.setSingleLine(true);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        tTv.setPadding(0, dp(1), 0, 0);
        col.addView(tTv);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView openBtn = UiWidgets.boldText(this, isPerm ? "Review" : "Answer", 11.8f, accent);
        openBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
        openBtn.setBackground(Theme.rect(
            Theme.withAlpha(accent, theme.lightMode ? 28 : 38),
            Theme.withAlpha(accent, theme.lightMode ? 84 : 78),
            Math.max(1, dp(0.75f)), dp(99)));
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        obLp.leftMargin = dp(10);
        card.addView(openBtn, obLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = dp(14);
        cLp.rightMargin = dp(14);
        cLp.topMargin = dp(4);
        cLp.bottomMargin = dp(8);
        card.setLayoutParams(cLp);
        return card;
    }

    private void detachFromParent(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    private void resetHomeRowSwipe(HomeRowHolder h) {
        if (h == null) return;
        View[] wrappers = {h.row, h.childrenWrap, h.hairline};
        for (View w : wrappers) {
            if (w == null) continue;
            Spring.cancelAll(w);
            w.setAlpha(1f);
            w.setScaleX(1f);
            w.setScaleY(1f);
            w.setTranslationX(0f);
            w.setTranslationY(0f);
        }
        if (h.row instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) h.row;
            int cnt = vg.getChildCount();
            for (int i = 0; i < cnt; i++) {
                View ch = vg.getChildAt(i);
                Spring.cancelAll(ch);
                ch.setTranslationX(0f);
                ch.setTranslationY(0f);
                ch.setScaleX(1f);
                ch.setScaleY(1f);
                if (i == cnt - 1) {
                    ch.setAlpha(1f);
                } else {
                    ch.setAlpha(0f);
                    ch.setVisibility(View.INVISIBLE);
                }
            }
        }
    }

    private HomeRowHolder getOrCreateHomeHolder(Models.ConversationItem c) {
        HomeRowHolder existing = homeRowHolders.get(c.id);
        if (existing != null) return existing;

        final HomeRowHolder h = new HomeRowHolder();
        h.boundItem = c;

        FrameLayout rowWrap = new FrameLayout(this);
        FlipAnimator.tag(rowWrap, "conv:" + c.id);

        // Swipe-right Pin reveal badge (borderless tonal pill)
        LinearLayout leftReveal = new LinearLayout(this);
        leftReveal.setOrientation(LinearLayout.HORIZONTAL);
        leftReveal.setGravity(Gravity.CENTER_VERTICAL);
        leftReveal.setPadding(dp(11), dp(6), dp(12), dp(6));
        leftReveal.setBackground(Theme.rect(theme.BLUE_SUBTLE, Color.TRANSPARENT, 0, dp(99)));
        ImageView pRevIc = new ImageView(this);
        pRevIc.setImageDrawable(new AgIcons("pin_filled", theme.BLUE_TEXT).size(dp(13)));
        leftReveal.addView(pRevIc, new LinearLayout.LayoutParams(dp(13), dp(13)));
        h.pinPeekTv = UiWidgets.text(this, c.pinned ? "Unpin" : "Pin", 11.5f, theme.BLUE_TEXT, true);
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ppLp.leftMargin = dp(5);
        leftReveal.addView(h.pinPeekTv, ppLp);
        FrameLayout.LayoutParams lrLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        lrLp.leftMargin = dp(16);
        rowWrap.addView(leftReveal, lrLp);

        // Swipe-left Archive reveal badge (borderless tonal pill)
        LinearLayout rightReveal = new LinearLayout(this);
        rightReveal.setOrientation(LinearLayout.HORIZONTAL);
        rightReveal.setGravity(Gravity.CENTER_VERTICAL);
        rightReveal.setPadding(dp(12), dp(6), dp(11), dp(6));
        rightReveal.setBackground(Theme.rect(theme.AMBER_BG, Color.TRANSPARENT, 0, dp(99)));
        h.starPeekTv = UiWidgets.text(this, c.archived ? "Unarchive" : "Archive", 11.5f, theme.AMBER, true);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.rightMargin = dp(5);
        rightReveal.addView(h.starPeekTv, spLp);
        ImageView sRevIc = new ImageView(this);
        sRevIc.setImageDrawable(new AgIcons("archive", theme.AMBER).size(dp(13)));
        rightReveal.addView(sRevIc, new LinearLayout.LayoutParams(dp(13), dp(13)));
        FrameLayout.LayoutParams rrLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        rrLp.rightMargin = dp(16);
        rowWrap.addView(rightReveal, rrLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(13), dp(18), dp(13));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, Theme.withAlpha(theme.INK, theme.lightMode ? 12 : 14), dp(12)));
        row.setClickable(true);
        row.setOnClickListener(v -> {
            if (h.boundItem == null) return;
            haptics.tick(v);
            if (homeSelectMode) {
                if (selectedHomeIds.contains(h.boundItem.id)) selectedHomeIds.remove(h.boundItem.id);
                else selectedHomeIds.add(h.boundItem.id);
                h.lastRenderSig = "";
                bindHomeRow(h, h.boundItem);
                updateHomeSelectBarCount();
                return;
            }
            openConversation(h.boundItem);
        });
        row.setOnLongClickListener(v -> {
            if (h.boundItem == null) return false;
            haptics.tick(v);
            sheets.showManageConversationSheet(h.boundItem);
            return true;
        });
        GestureHelper.attachRowSwipeActions(row, leftReveal, rightReveal, haptics, new GestureHelper.RowSwipeListener() {
            @Override public void onSwipeRightPin() {
                if (h.boundItem == null) return;
                boolean next = !h.boundItem.pinned;
                onToggleAnnotation(h.boundItem.id, "pinned", next);
                toast(next ? "Pinned" : "Unpinned");
            }
            @Override public void onSwipeLeftStar() {
                if (h.boundItem == null) return;
                final String targetId = h.boundItem.id;
                final boolean prevArch = h.boundItem.archived;
                final boolean next = !prevArch;
                onToggleAnnotation(targetId, "archived", next);
                showHomeUndoBanner(next ? "Conversation archived" : "Restored from archive",
                    () -> onToggleAnnotation(targetId, "archived", prevArch));
            }
        });

        // Clean 2-Line Editorial Feed Row (Aligned title axis — status indicator sits on Line 2)
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(top);

        h.titleTv = new TextView(this);
        h.titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        h.titleTv.setTextColor(theme.INK);
        Typography.styleTitle(h.titleTv);
        h.titleTv.setSingleLine(true);
        h.titleTv.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(h.titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        h.pinIcon = new ImageView(this);
        h.pinIcon.setImageDrawable(new AgIcons("pin_filled", theme.FAINT).size(dp(11)));
        h.pinIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        pLp.leftMargin = dp(6);
        top.addView(h.pinIcon, pLp);

        h.starIcon = new ImageView(this);
        h.starIcon.setImageDrawable(new AgIcons("star_filled", theme.AMBER).size(dp(11)));
        h.starIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        sLp.leftMargin = dp(5);
        top.addView(h.starIcon, sLp);

        h.timeTv = UiWidgets.text(this, "", 12f, theme.FAINT, false);
        h.timeTv.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.leftMargin = dp(8);
        top.addView(h.timeTv, rLp);

        // Line 2: Provider micro-icon + optional live dot + plain colored status label + focus/snippet
        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(4);
        row.addView(subRow, srLp);

        h.providerIcon = new ImageView(this);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        pvLp.rightMargin = dp(6);
        subRow.addView(h.providerIcon, pvLp);

        h.statusDot = new View(this);
        h.statusDotHalo = new Theme.HaloDotDrawable(theme.GREEN, false);
        h.statusDot.setBackground(h.statusDotHalo);
        h.statusDot.setVisibility(View.GONE);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        dotLp.rightMargin = dp(4);
        subRow.addView(h.statusDot, dotLp);

        h.stateTagTv = UiWidgets.text(this, "", 12f, theme.FAINT, true);
        h.stateTagTv.setSingleLine(true);
        h.stateTagTv.setVisibility(View.GONE);
        subRow.addView(h.stateTagTv);

        h.metaSepTv = UiWidgets.text(this, " \u00b7 ", 12f, theme.FAINT, false);
        h.metaSepTv.setVisibility(View.GONE);
        subRow.addView(h.metaSepTv);

        h.previewTv = new TextView(this);
        h.previewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        h.previewTv.setTextColor(theme.MUTED);
        Typography.styleBody(h.previewTv);
        h.previewTv.setSingleLine(true);
        h.previewTv.setEllipsize(TextUtils.TruncateAt.END);
        subRow.addView(h.previewTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Slim inline translucent glass micro-chip for nested subagents / chats
        h.accordionToggle = new LinearLayout(this);
        h.accordionToggle.setOrientation(LinearLayout.HORIZONTAL);
        h.accordionToggle.setGravity(Gravity.CENTER_VERTICAL);
        h.accordionToggle.setMinimumHeight(dp(20));
        h.accordionToggle.setPadding(dp(7), dp(2), dp(6), dp(2));
        h.accordionToggle.setBackground(Theme.hoverBg(
            Theme.withAlpha(theme.INK, theme.lightMode ? 11 : 14), theme.SURFACE_HOVER, dp(99)));
        h.accordionToggle.setContentDescription("Toggle nested subagents and spawned chats");
        h.accordionToggle.setClickable(true);
        h.accordionToggle.setVisibility(View.GONE);
        Spring.attachPressSpring(h.accordionToggle, 0.96f);
        h.accordionToggle.setOnClickListener(v -> {
            if (h.boundItem == null) return;
            haptics.tick(v);
            boolean hasInlineItems = (h.boundChildConvs != null && !h.boundChildConvs.isEmpty())
                || (h.boundItem.subagents != null && !h.boundItem.subagents.isEmpty());
            if (!hasInlineItems) {
                openConversation(h.boundItem);
                return;
            }
            boolean curExp = h.childrenWrap != null && h.childrenWrap.getVisibility() == View.VISIBLE;
            toggleHomeAccordion(h.boundItem.id, curExp, h.accordionHasLiveChild);
        });

        h.accordionIcon = new ImageView(this);
        h.accordionIcon.setImageDrawable(new AgIcons("subagent", theme.BLUE_TEXT).size(dp(11)));
        LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        aiLp.rightMargin = dp(4);
        h.accordionToggle.addView(h.accordionIcon, aiLp);

        h.accordionLabelTv = UiWidgets.text(this, "", 10.8f, theme.MUTED, true);
        h.accordionLabelTv.setSingleLine(true);
        h.accordionToggle.addView(h.accordionLabelTv);

        h.accordionLiveTv = UiWidgets.boldText(this, "", 10.6f, theme.GREEN);
        h.accordionLiveTv.setSingleLine(true);
        h.accordionLiveTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alLp.leftMargin = dp(4);
        h.accordionToggle.addView(h.accordionLiveTv, alLp);

        h.accordionChevron = new ImageView(this);
        h.accordionChevron.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(dp(11)));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        acLp.leftMargin = dp(3);
        h.accordionToggle.addView(h.accordionChevron, acLp);

        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.topMargin = dp(6);
        row.addView(h.accordionToggle, atLp);

        rowWrap.addView(row, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.row = rowWrap;

        // Indented Accordion Children Container (rendered directly beneath parent row with left accent rail)
        h.childrenWrap = new LinearLayout(this);
        h.childrenWrap.setOrientation(LinearLayout.HORIZONTAL);
        h.childrenWrap.setPadding(dp(24), dp(2), dp(16), dp(10));
        h.childrenWrap.setVisibility(View.GONE);
        FlipAnimator.tag(h.childrenWrap, "acc_kids:" + c.id);

        h.childrenRail = new View(this);
        h.childrenRail.setBackground(Theme.rect(theme.BORDER_SUBTLE, Color.TRANSPARENT, 0, dp(2)));
        LinearLayout.LayoutParams railLp = new LinearLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT);
        railLp.rightMargin = dp(11);
        railLp.topMargin = dp(2);
        railLp.bottomMargin = dp(2);
        h.childrenWrap.addView(h.childrenRail, railLp);

        h.childrenCol = new LinearLayout(this);
        h.childrenCol.setOrientation(LinearLayout.VERTICAL);
        h.childrenWrap.addView(h.childrenCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        h.hairline = UiWidgets.hairline(this, theme, 18);
        homeRowHolders.put(c.id, h);
        return h;
    }

    private String conversationProgressSig(Models.ConversationItem c) {
        String rel = Models.formatEpochRelativeShort(Models.effectiveActivityMs(c));
        String preview = c.displayPreview();
        String title = c.displayTitle();
        int saHash = 0;
        for (Models.SubagentItem sa : c.subagents) {
            if (sa != null) {
                saHash = saHash * 31 + sa.id.hashCode() + sa.derivedState.hashCode()
                    + sa.focus.hashCode() + sa.activeTool.hashCode() + sa.replySnippet.hashCode();
            }
        }
        return title + "|" + c.provider + "|" + c.source + "|" + c.derivedState + "|" + c.statusLabel + "|" + c.statusDetail
            + "|" + c.currentFocus + "|" + c.lastTool + "|" + c.stepCount + "|" + c.activeSteps.size()
            + "|" + c.isRunning() + "|" + c.isStopping() + "|" + c.isWaiting() + "|" + c.queuedCount
            + "|" + c.activeModel + "|" + Math.round(c.contextPct) + "|" + rel + "|" + preview
            + "|" + c.pinned + "|" + c.starred + "|" + c.archived + "|" + unreadFinishedIds.contains(c.id)
            + "|" + c.parentConversationId + "|" + c.spawnedBy
            + "|" + c.subagentCount + "|" + c.liveSubagentCount + "|" + c.subagents.size() + "|" + saHash;
    }

    private void bindHomeRow(HomeRowHolder h, Models.ConversationItem c) {
        bindHomeRow(h, c, h.boundChildConvs, h.boundForceExpand);
    }

    private void bindHomeRow(HomeRowHolder h, Models.ConversationItem c,
                             List<Models.ConversationItem> childConvs, boolean forceExpandForSearch) {
        h.boundItem = c;
        h.boundChildConvs = childConvs;
        h.boundForceExpand = forceExpandForSearch;
        String rel = Models.formatEpochRelativeShort(MainIoAndExport.effectiveTreeActivityMs(c, childConvs));
        String preview = c.displayPreview();
        String title = c.displayTitle();
        String rowSig = conversationProgressSig(c) + "|" + rel
            + "|" + homeSelectMode + "|" + selectedHomeIds.contains(c.id) + "|" + searchQuery;
        if (!rowSig.equals(h.lastRenderSig)) {
            h.lastRenderSig = rowSig;
            if (h.row != null) {
                boolean sel = homeSelectMode && selectedHomeIds.contains(c.id);
                h.row.setBackgroundColor(sel ? Theme.withAlpha(theme.BLUE, theme.lightMode ? 36 : 42) : Color.TRANSPARENT);
            }
            if (h.pinPeekTv != null) h.pinPeekTv.setText(c.pinned ? "Unpin" : "Pin");
            if (h.starPeekTv != null) h.starPeekTv.setText(c.archived ? "Unarchive" : "Archive");

            h.titleTv.setText(UiWidgets.highlightQuery(title, searchQuery, theme));

            if (h.providerIcon != null) {
                boolean isCodex = c.isCodex();
                boolean isClaude = c.isClaude();
                String pvIcon = isCodex ? "codex" : (isClaude ? "claude" : "gemini");
                int tint = isCodex ? theme.GREEN : (isClaude ? theme.AMBER : theme.BLUE_TEXT);
                h.providerIcon.setImageDrawable(new AgIcons(pvIcon, tint).size(dp(11)));
            }

            boolean running = c.isRunning();
            boolean waiting = c.isWaiting();
            boolean stopping = c.isStopping();
            boolean stopped = c.isStopped();
            boolean unreadDone = unreadFinishedIds.contains(c.id);

            if (running || waiting || stopping || stopped || unreadDone) {
                int dotCol = waiting ? (c.statusLabel != null && c.statusLabel.contains("Approval") ? theme.AMBER : theme.BLUE)
                    : (running ? theme.GREEN : (stopped ? theme.STOPPED : (unreadDone ? theme.BLUE : theme.AMBER)));
                boolean breathe = running || waiting || stopping;
                if (h.statusDotHalo == null) {
                    h.statusDotHalo = new Theme.HaloDotDrawable(dotCol, breathe);
                    h.statusDot.setBackground(h.statusDotHalo);
                } else {
                    h.statusDotHalo.setDotColor(dotCol, breathe);
                }
                h.statusDot.setVisibility(View.VISIBLE);
            } else {
                h.statusDot.setVisibility(View.GONE);
            }

            boolean hasStateText = false;
            if (waiting) {
                boolean isPerm = c.statusLabel != null && c.statusLabel.contains("Approval");
                h.stateTagTv.setText(isPerm ? "Approve" : "Needs answer");
                h.stateTagTv.setTextColor(isPerm ? theme.AMBER : theme.BLUE_TEXT);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else if (running) {
                String lbl = c.queuedCount > 0 ? ("Working \u00b7 " + c.queuedCount + " queued") : "Working";
                h.stateTagTv.setText(lbl);
                h.stateTagTv.setTextColor(theme.GREEN);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else if (stopping) {
                h.stateTagTv.setText("Stopping");
                h.stateTagTv.setTextColor(theme.AMBER);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else if (stopped) {
                h.stateTagTv.setText("Stopped");
                h.stateTagTv.setTextColor(theme.STOPPED);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else if (unreadDone) {
                h.stateTagTv.setText("Done");
                h.stateTagTv.setTextColor(theme.BLUE_TEXT);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else if (c.queuedCount > 0) {
                h.stateTagTv.setText(c.queuedCount + " queued");
                h.stateTagTv.setTextColor(theme.MUTED);
                h.stateTagTv.setVisibility(View.VISIBLE);
                hasStateText = true;
            } else {
                h.stateTagTv.setVisibility(View.GONE);
            }

            h.pinIcon.setVisibility(c.pinned ? View.VISIBLE : View.GONE);
            h.starIcon.setVisibility(c.starred ? View.VISIBLE : View.GONE);

            h.timeTv.setText(rel);
            h.timeTv.setVisibility(rel.isEmpty() ? View.GONE : View.VISIBLE);

            boolean hasPreview = !preview.isEmpty();
            if (h.metaSepTv != null) {
                h.metaSepTv.setVisibility(hasStateText && hasPreview ? View.VISIBLE : View.GONE);
            }
            if (hasPreview) {
                h.previewTv.setText(UiWidgets.highlightQuery(preview, searchQuery, theme));
                h.previewTv.setTextColor(theme.MUTED);
                h.previewTv.setVisibility(View.VISIBLE);
            } else if (!hasStateText) {
                String fallback = c.isCodex() ? "Codex" : (c.isClaude() ? "Claude" : (c.isAcp() ? "Gemini ACP" : "Gemini"));
                if (c.activeModel != null && !c.activeModel.isEmpty()) {
                    fallback = fallback + " \u00b7 " + Models.formatModelHuman(c.activeModel);
                }
                h.previewTv.setText(fallback);
                h.previewTv.setTextColor(theme.FAINT);
                h.previewTv.setVisibility(View.VISIBLE);
            } else {
                h.previewTv.setVisibility(View.GONE);
            }
        }

        // Orchestrator Accordion Pill + Nested Child Rows (ACP handoffs, forks, Codex/Claude threads, subagents)
        List<Models.ConversationItem> kids = childConvs != null ? childConvs : Collections.emptyList();
        Set<String> kidIds = new HashSet<>();
        int acpChildCount = 0;
        int liveChildCount = 0;
        int waitChildCount = 0;
        for (Models.ConversationItem kc : kids) {
            if (kc.id != null) kidIds.add(kc.id);
            if (kc.isAcp()) acpChildCount++;
            if (kc.isRunning()) liveChildCount++;
            if (kc.isWaiting()) waitChildCount++;
        }
        List<Models.SubagentItem> extraSubs = new ArrayList<>();
        for (Models.SubagentItem sa : c.subagents) {
            if (sa == null || sa.id == null || sa.id.isEmpty() || kidIds.contains(sa.id)) continue;
            extraSubs.add(sa);
            if ("running".equalsIgnoreCase(sa.derivedState)) liveChildCount++;
        }
        int totalChildren = kids.size() + extraSubs.size();
        int effectiveSubCount = Math.max(extraSubs.size(), c.subagentCount);
        int effectiveLiveCount = Math.max(liveChildCount, c.liveSubagentCount);
        boolean hasLiveOrWaitChild = effectiveLiveCount > 0 || waitChildCount > 0;
        h.accordionHasLiveChild = hasLiveOrWaitChild;

        if (totalChildren == 0 && effectiveSubCount == 0) {
            if (h.accordionToggle != null) h.accordionToggle.setVisibility(View.GONE);
            if (h.childrenWrap != null) h.childrenWrap.setVisibility(View.GONE);
            h.lastAccordionSig = "";
            return;
        }

        boolean expanded = totalChildren > 0 && isHomeAccordionExpanded(c.id, hasLiveOrWaitChild, forceExpandForSearch && !kids.isEmpty());
        StringBuilder accSig = new StringBuilder();
        accSig.append(expanded).append('|').append(totalChildren).append('|').append(effectiveSubCount)
              .append('|').append(effectiveLiveCount).append('|').append(waitChildCount).append('|').append(acpChildCount)
              .append('|').append(homeSelectMode).append('|').append(searchQuery);
        for (Models.ConversationItem kc : kids) {
            accSig.append(';').append(kc.id).append('|').append(selectedHomeIds.contains(kc.id))
                  .append('|').append(conversationProgressSig(kc));
        }
        for (Models.SubagentItem sa : extraSubs) {
            accSig.append('#').append(sa.id).append('|').append(sa.role).append('|').append(sa.derivedState)
                  .append('|').append(sa.focus).append('|').append(sa.activeTool).append('|')
                  .append(sa.replySnippet.hashCode()).append('|').append(sa.updateTime);
        }
        String nextAccSig = accSig.toString();
        if (nextAccSig.equals(h.lastAccordionSig)) return;
        h.lastAccordionSig = nextAccSig;

        if (h.accordionToggle != null) {
            h.accordionToggle.setVisibility(View.VISIBLE);
            int pillBg = effectiveLiveCount > 0 ? Theme.withAlpha(theme.GREEN, theme.lightMode ? 24 : 28)
                : (waitChildCount > 0 ? Theme.withAlpha(theme.BLUE, theme.lightMode ? 24 : 28)
                : Theme.withAlpha(theme.INK, theme.lightMode ? 11 : 15));
            int pillBorder = effectiveLiveCount > 0 ? Theme.withAlpha(theme.GREEN, 68)
                : (waitChildCount > 0 ? Theme.withAlpha(theme.BLUE, 72) : Color.TRANSPARENT);
            int icTint = effectiveLiveCount > 0 ? theme.GREEN : theme.BLUE_TEXT;
            h.accordionToggle.setBackground(pillBorder != Color.TRANSPARENT
                ? Theme.hoverBorderedBg(pillBg, theme.SURFACE_HOVER, pillBorder, Math.max(1, dp(0.75f)), dp(99))
                : Theme.hoverBg(pillBg, theme.SURFACE_HOVER, dp(99)));
            if (h.accordionIcon != null) {
                h.accordionIcon.setImageDrawable(new AgIcons("subagent", icTint).size(dp(12)));
            }
            int showSubs = extraSubs.isEmpty() ? effectiveSubCount : extraSubs.size();
            String countLabel;
            if (!kids.isEmpty() && showSubs > 0) {
                countLabel = (acpChildCount == kids.size() ? (kids.size() + " ACP") : (kids.size() + (kids.size() == 1 ? " chat" : " chats")))
                    + " \u00b7 " + showSubs + (showSubs == 1 ? " subagent" : " subagents");
            } else if (!kids.isEmpty()) {
                if (acpChildCount == kids.size()) {
                    countLabel = kids.size() + (kids.size() == 1 ? " ACP chat" : " ACP chats");
                } else {
                    countLabel = kids.size() + (kids.size() == 1 ? " spawned chat" : " spawned chats");
                }
            } else {
                countLabel = showSubs + (showSubs == 1 ? " subagent" : " subagents");
            }
            if (h.accordionLabelTv != null) {
                h.accordionLabelTv.setText(countLabel);
                h.accordionLabelTv.setTextColor(effectiveLiveCount > 0 ? theme.INK : (waitChildCount > 0 ? theme.BLUE_TEXT : theme.MUTED));
            }
            if (h.accordionLiveTv != null) {
                if (effectiveLiveCount > 0) {
                    h.accordionLiveTv.setText("\u00b7 " + effectiveLiveCount + " live");
                    h.accordionLiveTv.setTextColor(theme.GREEN);
                    h.accordionLiveTv.setVisibility(View.VISIBLE);
                } else if (waitChildCount > 0) {
                    h.accordionLiveTv.setText("\u00b7 " + waitChildCount + " waiting");
                    h.accordionLiveTv.setTextColor(theme.BLUE_TEXT);
                    h.accordionLiveTv.setVisibility(View.VISIBLE);
                } else {
                    h.accordionLiveTv.setVisibility(View.GONE);
                }
            }
            if (h.accordionChevron != null) {
                h.accordionChevron.setRotation(expanded ? 90f : 0f);
            }
        }

        if (h.childrenWrap != null && h.childrenCol != null) {
            if (!expanded) {
                h.childrenWrap.setVisibility(View.GONE);
                return;
            }
            h.childrenWrap.setVisibility(View.VISIBLE);
            int railCol = liveChildCount > 0 ? Theme.withAlpha(theme.GREEN, 160)
                : (waitChildCount > 0 ? Theme.withAlpha(theme.BLUE, 160) : theme.BORDER_SUBTLE);
            if (h.childrenRail != null) {
                h.childrenRail.setBackground(Theme.rect(railCol, Color.TRANSPARENT, 0, dp(2)));
            }
            h.childrenCol.removeAllViews();
            String parentTitleNorm = c.displayTitle().trim();
            for (Models.ConversationItem kc : kids) {
                h.childrenCol.addView(buildHomeNestedConvRow(kc, parentTitleNorm));
            }
            for (Models.SubagentItem sa : extraSubs) {
                h.childrenCol.addView(buildHomeNestedSubagentRow(c, sa));
            }
        }
    }

    private View buildHomeNestedConvRow(final Models.ConversationItem child, final String parentTitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(11), dp(8), dp(11), dp(8));
        boolean running = child.isRunning();
        boolean waiting = child.isWaiting();
        boolean stopped = child.isStopped();
        boolean selected = homeSelectMode && selectedHomeIds.contains(child.id);
        int bgCol = selected ? Theme.withAlpha(theme.BLUE, theme.lightMode ? 36 : 42)
            : Theme.withAlpha(theme.INK, theme.lightMode ? 10 : 14);
        int borderCol = selected ? Theme.withAlpha(theme.BLUE, 140)
            : (running ? Theme.withAlpha(theme.GREEN, 78)
            : (waiting ? Theme.withAlpha(theme.BLUE, 84) : Color.TRANSPARENT));
        card.setBackground(borderCol != Color.TRANSPARENT
            ? Theme.rect(bgCol, borderCol, Math.max(1, dp(0.75f)), dp(11))
            : Theme.hoverBg(bgCol, Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 22), dp(11)));
        card.setClickable(true);
        Spring.attachPressSpring(card, 0.985f);
        card.setOnClickListener(v -> {
            haptics.tick(v);
            if (homeSelectMode) {
                if (selectedHomeIds.contains(child.id)) selectedHomeIds.remove(child.id);
                else selectedHomeIds.add(child.id);
                updateHomeSelectBarCount();
                renderHomeList(false);
                return;
            }
            openConversation(child);
        });
        card.setOnLongClickListener(v -> {
            haptics.tick(v);
            sheets.showManageConversationSheet(child);
            return true;
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        String pvIcon = child.isCodex() ? "codex" : (child.isClaude() ? "claude" : "gemini");
        int pvTint = child.isCodex() ? theme.GREEN : (child.isClaude() ? theme.AMBER : theme.BLUE_TEXT);
        ImageView pIc = new ImageView(this);
        pIc.setImageDrawable(new AgIcons(pvIcon, pvTint).size(dp(11)));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        pLp.rightMargin = dp(6);
        top.addView(pIc, pLp);

        String tagText = child.isAcp() ? "ACP"
            : ("fork".equalsIgnoreCase(child.spawnedBy) ? "FORK"
            : ("handoff".equalsIgnoreCase(child.spawnedBy) ? "HANDOFF"
            : (child.isCodex() ? "CODEX" : (child.isClaude() ? "CLAUDE" : "CHAT"))));
        int tagFg = running ? theme.GREEN : (waiting ? theme.BLUE_TEXT : pvTint);
        int tagBg = running ? theme.GREEN_BG : (waiting ? theme.BLUE_SUBTLE : theme.SURFACE);
        TextView tagTv = UiWidgets.boldText(this, tagText, 9f, tagFg);
        tagTv.setPadding(dp(5), dp(1), dp(5), dp(1));
        tagTv.setBackground(Theme.rect(tagBg, Color.TRANSPARENT, 0, dp(4)));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.rightMargin = dp(6);
        top.addView(tagTv, tLp);

        String displayT = Models.shortenInlinePaths(child.displayTitle());
        if (!parentTitle.isEmpty() && displayT.length() > parentTitle.length() + 2
                && displayT.toLowerCase(Locale.US).startsWith(parentTitle.toLowerCase(Locale.US))) {
            String trimmed = displayT.substring(parentTitle.length()).replaceFirst("^[\\s\u00b7\\-:]+", "").trim();
            if (!trimmed.isEmpty()) displayT = trimmed;
        }
        TextView titleTv = UiWidgets.text(this, "", 13f, theme.INK, true);
        titleTv.setText(UiWidgets.highlightQuery(displayT, searchQuery, theme));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String rightStr;
        if (running && child.activeSinceMs > 0L) {
            int sec = (int) Math.max(0L, (System.currentTimeMillis() - child.activeSinceMs) / 1000L);
            rightStr = "Live \u00b7 " + Models.formatDuration(sec);
        } else {
            rightStr = running ? "Working" : (waiting ? "Needs answer" : (stopped ? "Stopped" : Models.formatIsoRelativeShort(child.updateTime)));
        }
        int rightCol = running ? theme.GREEN : (waiting ? theme.BLUE_TEXT : (stopped ? theme.STOPPED : theme.FAINT));
        if (!rightStr.isEmpty()) {
            TextView rTv = UiWidgets.text(this, rightStr, 10.8f, rightCol, running || waiting);
            rTv.setFontFeatureSettings("tnum");
            if (running && child.activeSinceMs > 0L) rTv.setTag("live_timer:" + child.activeSinceMs);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.leftMargin = dp(6);
            top.addView(rTv, rLp);
        }
        if (running && !child.isStopping() && child.id != null && !stoppingConvIds.contains(child.id)) {
            FrameLayout stopBtn = new FrameLayout(this);
            stopBtn.setClickable(true);
            stopBtn.setContentDescription("Stop " + displayT);
            stopBtn.setBackground(Theme.circle(theme.RED_BG, Color.TRANSPARENT, 0));
            Spring.attachPressSpring(stopBtn, 0.88f);
            ImageView sIc = new ImageView(this);
            sIc.setImageDrawable(new AgIcons("stop", theme.RED).size(dp(11)));
            stopBtn.addView(sIc, new FrameLayout.LayoutParams(dp(11), dp(11), Gravity.CENTER));
            stopBtn.setOnClickListener(v -> {
                haptics.confirm(v);
                stopSpecificConversation(child.id);
            });
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            sbLp.leftMargin = dp(6);
            top.addView(stopBtn, sbLp);
        }
        card.addView(top);

        String prev = child.displayPreview();
        if (!prev.isEmpty()) {
            TextView prevTv = UiWidgets.text(this, "", 11.5f, waiting ? theme.BLUE_TEXT : theme.MUTED, false);
            prevTv.setText(UiWidgets.highlightQuery(prev, searchQuery, theme));
            prevTv.setSingleLine(true);
            prevTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prLp.topMargin = dp(3);
            card.addView(prevTv, prLp);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(5);
        card.setLayoutParams(lp);
        return card;
    }

    private View buildHomeNestedSubagentRow(final Models.ConversationItem parent, final Models.SubagentItem sa) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(11), dp(7), dp(11), dp(7));
        final boolean running = "running".equalsIgnoreCase(sa.derivedState);
        final boolean error = "error".equalsIgnoreCase(sa.derivedState);
        int subBg = Theme.withAlpha(theme.INK, theme.lightMode ? 10 : 14);
        int borderCol = running ? Theme.withAlpha(theme.GREEN, 78)
            : (error ? Theme.withAlpha(theme.RED, 78) : Color.TRANSPARENT);
        card.setBackground(borderCol != Color.TRANSPARENT
            ? Theme.rect(subBg, borderCol, Math.max(1, dp(0.75f)), dp(10))
            : Theme.hoverBg(subBg, Theme.withAlpha(theme.INK, theme.lightMode ? 18 : 22), dp(10)));
        card.setClickable(true);
        Spring.attachPressSpring(card, 0.985f);
        card.setOnClickListener(v -> {
            haptics.tick(v);
            boolean synthetic = sa.id.startsWith("cli:") || sa.id.startsWith("wf:")
                || sa.id.startsWith("swarm:") || sa.id.startsWith("sub:") || sa.id.startsWith("acp-step:");
            if (synthetic) {
                openConversation(parent);
            } else {
                sheets.showSubagentSheet(parent.id, sa);
            }
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        String tnLow = sa.typeName != null ? sa.typeName.toLowerCase(Locale.US) : "";
        String icName = "browser".equals(tnLow) ? "globe"
            : ("workflow".equals(tnLow) ? "workflow"
            : ("codex".equals(tnLow) ? "codex"
            : ("claude".equals(tnLow) ? "claude"
            : ("cli".equals(tnLow) ? "terminal" : "subagent"))));
        int icTint = running ? theme.GREEN : (error ? theme.RED : theme.BLUE_TEXT);
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(new AgIcons(icName, icTint).size(dp(12)));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(12), dp(12));
        iLp.rightMargin = dp(7);
        top.addView(ic, iLp);

        String roleLbl = (sa.role != null && !sa.role.isEmpty()) ? sa.role : (!sa.typeName.isEmpty() ? sa.typeName : "Subagent");
        TextView roleTv = UiWidgets.text(this, roleLbl, 12.5f, theme.INK, true);
        roleTv.setSingleLine(true);
        roleTv.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(roleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (running) {
            String liveTxt = sa.startedMs > 0L
                ? ("Live \u00b7 " + Models.formatDuration((int) Math.max(0L, (System.currentTimeMillis() - sa.startedMs) / 1000L)))
                : "Live";
            TextView lTv = UiWidgets.boldText(this, liveTxt, 10.5f, theme.GREEN);
            lTv.setFontFeatureSettings("tnum");
            if (sa.startedMs > 0L) lTv.setTag("live_timer:" + sa.startedMs);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.leftMargin = dp(6);
            top.addView(lTv, lLp);
        } else if (error) {
            TextView eTv = UiWidgets.boldText(this, "Error", 10.5f, theme.RED);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.leftMargin = dp(6);
            top.addView(eTv, eLp);
        } else {
            String rel = Models.formatIsoRelativeShort(sa.updateTime);
            String doneTxt = !rel.isEmpty() ? rel : "Done";
            TextView dTv = UiWidgets.text(this, doneTxt, 10.5f, theme.FAINT, false);
            dTv.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = dp(6);
            top.addView(dTv, dLp);
        }
        card.addView(top);

        String subFocus = !sa.activeTool.isEmpty() ? sa.activeTool
            : (!sa.replySnippet.isEmpty() ? sa.replySnippet
            : (!sa.focus.isEmpty() ? sa.focus : sa.promptPreview));
        StringBuilder subLine = new StringBuilder();
        if (sa.typeName != null && !sa.typeName.isEmpty() && !sa.typeName.equalsIgnoreCase(roleLbl)) {
            subLine.append(sa.typeName);
        }
        if (sa.model != null && !sa.model.isEmpty() && !"inherit".equalsIgnoreCase(sa.model)) {
            if (subLine.length() > 0) subLine.append(" \u00b7 ");
            subLine.append(Models.formatModelHuman(sa.model));
        }
        if (subFocus != null && !subFocus.trim().isEmpty()) {
            if (subLine.length() > 0) subLine.append(" \u00b7 ");
            subLine.append(Models.shortenInlinePaths(subFocus.trim().replaceAll("\\s+", " ")));
        }
        if (subLine.length() > 0) {
            TextView fTv = UiWidgets.text(this, subLine.toString(), 11.2f, running ? theme.INK : theme.MUTED, false);
            fTv.setSingleLine(true);
            fTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.topMargin = dp(2);
            card.addView(fTv, fLp);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(4);
        card.setLayoutParams(lp);
        return card;
    }

    // ----------------------------------------------------------- CHAT SCREEN ----

    private FrameLayout buildChatScreen() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.TRANSPARENT);
        screen.setClipChildren(false);

        // Layer 1: Edge-feathered Message Stream (strictly clipped & faded cleanly between top header and bottom composer)
        chatScroll = new EdgeFadeScrollView(this);
        chatScroll.setClipToPadding(false);
        chatScroll.setVerticalScrollBarEnabled(false);
        chatScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        screen.addView(chatScroll, matchFrame());

        chatStreamCol = new LinearLayout(this);
        chatStreamCol.setOrientation(LinearLayout.VERTICAL);
        chatStreamCol.setClipChildren(false);
        chatStreamCol.setPadding(dp(16), dp(10), dp(16), dp(18));
        chatScroll.addView(chatStreamCol, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Layer 2a: Kept hidden (real hardware window blur + per-island lenses eliminate muddy gray blur bands)
        chatLenses.clear();
        float initBlur = "subtle".equals(glassMode) ? 14f : 22f;
        float initLensBlur = "subtle".equals(glassMode) ? 10f : 16f;
        int chatGlassTint = Theme.withAlpha(theme.GLASS_SHEET, theme.lightMode ? 186 : 126);
        chatTopBlur = new LiveBlurBackdropView(this);
        chatTopBlur.setBlurRadiusPx(initBlur);
        chatTopBlur.setSources(giBackdrop, chatScroll, true);
        chatTopBlur.setVisibility(View.GONE);
        screen.addView(chatTopBlur, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, insetTop + dp(70), Gravity.TOP));

        // Layer 2b: Sleek Floating Chat Header Islands ((<-) [Title · Model] (Overview))
        chatTopChrome = new LinearLayout(this);
        chatTopChrome.setOrientation(LinearLayout.VERTICAL);
        chatTopChrome.setBackgroundColor(Color.TRANSPARENT);
        chatTopChrome.setClipChildren(false);
        chatTopChrome.setClipToPadding(false);
        chatTopChrome.setElevation(0f);
        chatTopChrome.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot)) syncChatScrollPadding();
        });
        screen.addView(chatTopChrome, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        chatHeaderRow = new LinearLayout(this);
        LinearLayout hdr = chatHeaderRow;
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setClipChildren(false);
        hdr.setPadding(dp(12), dp(6), dp(12), dp(6));
        attachHeaderDoubleTap(hdr, chatScroll);
        chatTopChrome.addView(hdr, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Left Slim Floating Liquid Glass Back Orb (40dp)
        LiquidGlassContainer backOrb = new LiquidGlassContainer(
            this, giBackdrop, chatScroll, 99, initLensBlur, 15f, chatGlassTint, theme.BLUE, theme.lightMode);
        backOrb.setTranslucentBackdrop(transparentGlass);
        chatLenses.add(backOrb.getLens());
        backOrb.setClickable(true);
        backOrb.setContentDescription("Back to conversations");
        attachGlassPressSpring(backOrb, 0.90f, backOrb.getLens());
        ImageView bkIc = new ImageView(this);
        bkIc.setImageDrawable(new AgIcons("back", theme.INK).size(dp(17)));
        backOrb.addView(bkIc, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        backOrb.setOnClickListener(v -> {
            haptics.tick(v);
            closeChatToHome();
        });
        hdr.addView(backOrb, new LinearLayout.LayoutParams(dp(40), dp(40)));

        // Center Slim Floating Liquid Glass Title Capsule (with context hairline cleanly tucked inside bottom edge)
        LiquidGlassContainer titleIsland = new LiquidGlassContainer(
            this, giBackdrop, chatScroll, 99, initLensBlur, 15f, chatGlassTint, theme.BLUE, theme.lightMode);
        titleIsland.setTranslucentBackdrop(transparentGlass);
        chatLenses.add(titleIsland.getLens());
        titleIsland.setClickable(true);
        titleIsland.setContentDescription("Conversation details and actions");
        attachGlassPressSpring(titleIsland, 0.97f, titleIsland.getLens());
        titleIsland.setOnClickListener(v -> {
            if (activeTranscript != null && activeTranscript.conversation != null) {
                haptics.tick(v);
                sheets.showManageConversationSheet(activeTranscript.conversation);
            } else {
                haptics.tick(v);
                onOpenUsageSheet();
            }
        });
        titleIsland.setOnLongClickListener(v -> {
            haptics.confirm(v);
            showThreadSwitcherDialog();
            return true;
        });

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setMinimumHeight(dp(40));
        titleRow.setPadding(dp(13), dp(4), dp(13), dp(5));
        titleIsland.addView(titleRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        chatStatusDot = new View(this);
        chatStatusHalo = new Theme.HaloDotDrawable(theme.GREEN, true);
        chatStatusDot.setBackground(chatStatusHalo);
        chatStatusDot.setVisibility(View.GONE);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        sdLp.rightMargin = dp(6);
        titleRow.addView(chatStatusDot, sdLp);

        LinearLayout titleStack = new LinearLayout(this);
        titleStack.setOrientation(LinearLayout.VERTICAL);
        titleStack.setGravity(Gravity.CENTER_VERTICAL);
        chatTitleTv = UiWidgets.boldText(this, "New Conversation", 14f, theme.INK);
        chatTitleTv.setSingleLine(true);
        chatTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleStack.addView(chatTitleTv);

        chatSubtitleTv = UiWidgets.text(this, "", 10.5f, theme.MUTED, false);
        chatSubtitleTv.setFontFeatureSettings("tnum");
        chatSubtitleTv.setSingleLine(true);
        chatSubtitleTv.setEllipsize(TextUtils.TruncateAt.END);
        chatSubtitleTv.setPadding(0, dp(1), 0, 0);
        chatSubtitleTv.setVisibility(View.GONE);
        titleStack.addView(chatSubtitleTv);
        titleRow.addView(titleStack, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Delicate progress hairline nested INSIDE the bottom curve of Title Island (never colliding over text)
        chatCtxBarHost = new FrameLayout(this);
        chatCtxBarHost.setOutlineProvider(Theme.roundOutline(dp(2)));
        chatCtxBarHost.setClipToOutline(true);
        chatHeaderProgressLine = new UiWidgets.HeaderProgressLine(this, theme);
        chatCtxBarHost.addView(chatHeaderProgressLine, matchFrame());
        FrameLayout.LayoutParams ctxInLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, dp(1.8f)), Gravity.BOTTOM);
        ctxInLp.leftMargin = dp(18);
        ctxInLp.rightMargin = dp(18);
        titleIsland.addView(chatCtxBarHost, ctxInLp);

        LinearLayout.LayoutParams tiLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tiLp.leftMargin = dp(8);
        tiLp.rightMargin = dp(8);
        hdr.addView(titleIsland, tiLp);

        // Right Slim Floating Liquid Glass Overview Orb (40dp)
        LiquidGlassContainer overviewOrb = new LiquidGlassContainer(
            this, giBackdrop, chatScroll, 99, initLensBlur, 15f, chatGlassTint, theme.BLUE, theme.lightMode);
        overviewOrb.setTranslucentBackdrop(transparentGlass);
        chatLenses.add(overviewOrb.getLens());
        chatOverviewBtn = overviewOrb;
        overviewOrb.setClickable(true);
        overviewOrb.setContentDescription("Conversation overview");
        attachGlassPressSpring(overviewOrb, 0.90f, overviewOrb.getLens());
        ImageView ovIc = new ImageView(this);
        ovIc.setImageDrawable(new AgIcons("overview", theme.INK).size(dp(16)));
        overviewOrb.addView(ovIc, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        chatOverviewDot = new View(this);
        chatOverviewDot.setBackground(Theme.circle(theme.BLUE, Color.TRANSPARENT, 0));
        chatOverviewDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams odLp = new FrameLayout.LayoutParams(dp(6), dp(6), Gravity.TOP | Gravity.RIGHT);
        odLp.topMargin = dp(8);
        odLp.rightMargin = dp(8);
        overviewOrb.addView(chatOverviewDot, odLp);
        overviewOrb.setOnClickListener(v -> {
            haptics.tick(v);
            if (activeTranscript != null) {
                sheets.showOverviewPanel(activeTranscript);
            } else {
                onOpenUsageSheet();
            }
        });
        hdr.addView(overviewOrb, new LinearLayout.LayoutParams(dp(40), dp(40)));

        // Inline Find-in-Chat search bar under header (borderless recessed surface)
        chatFindBar = new LinearLayout(this);
        chatFindBar.setOrientation(LinearLayout.HORIZONTAL);
        chatFindBar.setGravity(Gravity.CENTER_VERTICAL);
        chatFindBar.setPadding(dp(10), dp(4), dp(8), dp(6));
        chatFindBar.setVisibility(View.GONE);
        LinearLayout findWrap = new LinearLayout(this);
        findWrap.setOrientation(LinearLayout.HORIZONTAL);
        findWrap.setGravity(Gravity.CENTER_VERTICAL);
        findWrap.setPadding(dp(12), dp(5), dp(8), dp(5));
        findWrap.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 99, false));
        chatFindInput = new EditText(this);
        chatFindInput.setHint("Find in conversation\u2026");
        chatFindInput.setHintTextColor(theme.FAINT);
        chatFindInput.setTextColor(theme.INK);
        chatFindInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        chatFindInput.setSingleLine(true);
        chatFindInput.setBackgroundColor(Color.TRANSPARENT);
        chatFindInput.addTextChangedListener(MainIoAndExport.afterTextChanged(this::performChatFind));
        findWrap.addView(chatFindInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chatFindCountTv = UiWidgets.text(this, "", 11f, theme.MUTED, true);
        chatFindCountTv.setPadding(dp(6), 0, dp(4), 0);
        findWrap.addView(chatFindCountTv);
        findWrap.addView(UiWidgets.framelessIconBtn(this, theme, "list", theme.MUTED, 15, 36, "Jump to turn", v -> {
            haptics.tick(v);
            if (activeTranscript != null) {
                sheets.showTurnJumperSheet(activeTranscript, this::jumpToTurnItemIndex);
            }
        }));
        findWrap.addView(UiWidgets.framelessIconBtn(this, theme, "chevron_up", theme.MUTED, 15, 36, "Previous match", v -> {
            haptics.tick(v);
            if (chatFindInput != null && chatFindInput.getText().toString().trim().isEmpty()) {
                jumpUserPrompt(-1);
            } else {
                jumpChatFind(-1);
            }
        }));
        findWrap.addView(UiWidgets.framelessIconBtn(this, theme, "chevron_down", theme.MUTED, 15, 36, "Next match", v -> {
            haptics.tick(v);
            if (chatFindInput != null && chatFindInput.getText().toString().trim().isEmpty()) {
                jumpUserPrompt(1);
            } else {
                jumpChatFind(1);
            }
        }));
        findWrap.addView(UiWidgets.framelessIconBtn(this, theme, "close", theme.FAINT, 15, 36, "Close search", v -> {
            haptics.tick(v);
            toggleChatFind(false, "");
        }));
        chatFindBar.addView(findWrap, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chatTopChrome.addView(chatFindBar);

        // Frameless Multi-Select Turn Export bar
        turnSelectBar = new LinearLayout(this);
        turnSelectBar.setOrientation(LinearLayout.HORIZONTAL);
        turnSelectBar.setGravity(Gravity.CENTER_VERTICAL);
        turnSelectBar.setPadding(dp(14), dp(6), dp(12), dp(6));
        turnSelectBar.setVisibility(View.GONE);
        turnSelectCountTv = UiWidgets.boldText(this, "0 selected", 12.5f, theme.INK);
        turnSelectBar.addView(turnSelectCountTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView copyMdBtn = UiWidgets.boldText(this, "Copy", 12f, theme.BLUE_TEXT);
        copyMdBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        copyMdBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        copyMdBtn.setOnClickListener(v -> { haptics.confirm(v); exportSelectedTurnsMarkdown(false); });
        turnSelectBar.addView(copyMdBtn);
        TextView shareMdBtn = UiWidgets.boldText(this, "Share", 12f, theme.BLUE_TEXT);
        shareMdBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        shareMdBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        shareMdBtn.setOnClickListener(v -> { haptics.confirm(v); exportSelectedTurnsMarkdown(true); });
        turnSelectBar.addView(shareMdBtn);
        TextView doneSelBtn = UiWidgets.text(this, "Done", 12f, theme.MUTED, true);
        doneSelBtn.setPadding(dp(10), dp(5), dp(6), dp(5));
        doneSelBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        doneSelBtn.setOnClickListener(v -> { haptics.tick(v); toggleTurnSelectMode(false); });
        turnSelectBar.addView(doneSelBtn);
        chatTopChrome.addView(turnSelectBar);

        // Subtle Offline Reconnect Draft Replay notice
        offlineReplayBanner = new LinearLayout(this);
        offlineReplayBanner.setOrientation(LinearLayout.HORIZONTAL);
        offlineReplayBanner.setGravity(Gravity.CENTER_VERTICAL);
        offlineReplayBanner.setPadding(dp(14), dp(4), dp(12), dp(5));
        offlineReplayBanner.setVisibility(View.GONE);
        offlineReplayTv = UiWidgets.text(this, "", 11.5f, theme.AMBER, true);
        offlineReplayBanner.addView(offlineReplayTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView retryNowBtn = UiWidgets.boldText(this, "Retry", 11.5f, theme.BLUE_TEXT);
        retryNowBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        retryNowBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(7)));
        retryNowBtn.setOnClickListener(v -> { haptics.tick(v); flushPendingOfflineDrafts(); });
        offlineReplayBanner.addView(retryNowBtn);
        chatTopChrome.addView(offlineReplayBanner);
        refreshChatContextBar(0.0, false);

        // Layer 2c: Floating Live Activity Dock (shown beneath top bar when working AND user scrolled up)
        chatLiveDock = new LinearLayout(this);
        chatLiveDock.setOrientation(LinearLayout.HORIZONTAL);
        chatLiveDock.setGravity(Gravity.CENTER_VERTICAL);
        chatLiveDock.setPadding(dp(12), dp(7), dp(10), dp(7));
        chatLiveDock.setBackground(GlassSurfaceDrawable.card(this, theme, 99, theme.GREEN));
        chatLiveDock.setElevation(dp(9));
        chatLiveDock.setClickable(true);
        chatLiveDock.setVisibility(View.GONE);
        chatLiveDock.setContentDescription("Agent working, tap to jump to live output");
        Spring.attachPressSpring(chatLiveDock, 0.96f);
        chatLiveDock.setOnClickListener(v -> {
            haptics.tick(v);
            chatAutoFollowBottom = true;
            scrollChatToBottom(true);
        });
        chatLiveDockDot = new View(this);
        chatLiveDockDot.setBackground(Theme.circle(theme.GREEN, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams lddLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        lddLp.rightMargin = dp(8);
        chatLiveDock.addView(chatLiveDockDot, lddLp);

        chatLiveDockTitle = UiWidgets.text(this, "Working", 12f, theme.INK, true);
        chatLiveDockTitle.setSingleLine(true);
        chatLiveDockTitle.setEllipsize(TextUtils.TruncateAt.END);
        chatLiveDockTitle.setMaxWidth(dp(180));
        chatLiveDock.addView(chatLiveDockTitle);

        chatLiveDockTime = UiWidgets.text(this, "", 11.5f, theme.GREEN, true);
        chatLiveDockTime.setFontFeatureSettings("tnum");
        chatLiveDockTime.setSingleLine(true);
        LinearLayout.LayoutParams ldtLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ldtLp.leftMargin = dp(7);
        chatLiveDock.addView(chatLiveDockTime, ldtLp);

        ImageView ldArrow = new ImageView(this);
        ldArrow.setImageDrawable(new AgIcons("arrow_down", theme.MUTED).size(dp(13)));
        LinearLayout.LayoutParams ldaLp = new LinearLayout.LayoutParams(dp(13), dp(13));
        ldaLp.leftMargin = dp(7);
        chatLiveDock.addView(ldArrow, ldaLp);

        FrameLayout.LayoutParams liveDockLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        liveDockLp.topMargin = insetTop + dp(72);
        screen.addView(chatLiveDock, liveDockLp);

        // Layer 3: Refracting Liquid Glass Scroll-to-Bottom Orb (long-press opens Turn Jumper)
        scrollDownBtn = new FrameLayout(this);
        scrollDownBtn.setClickable(true);
        scrollDownBtn.setContentDescription("Scroll to latest message (long press to jump to a turn)");
        scrollDownBtn.setVisibility(View.GONE);
        scrollDownBtn.setElevation(dp(8));
        scrollDownBtn.setOutlineProvider(Theme.roundOutline(dp(22)));
        scrollDownBtn.setClipToOutline(true);
        chatScrollOrbLens = new LiquidGlassLensView(this);
        chatScrollOrbLens.setSources(giBackdrop, chatScroll);
        chatScrollOrbLens.setTranslucentBackdrop(transparentGlass);
        chatScrollOrbLens.setOptics(99, 99, 99, 99, 12f, 18f, 1.0f,
            Theme.withAlpha(theme.GLASS_SHEET, theme.lightMode ? 196 : 150), theme.BLUE, theme.lightMode);
        scrollDownBtn.addView(chatScrollOrbLens, matchFrame());
        attachGlassPressSpring(scrollDownBtn, 0.88f, chatScrollOrbLens);
        ImageView ad = new ImageView(this);
        ad.setImageDrawable(new AgIcons("arrow_down", theme.INK).size(dp(17)));
        scrollDownBtn.addView(ad, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        scrollDownBtn.setOnClickListener(v -> {
            haptics.tick(v);
            chatAutoFollowBottom = true;
            scrollChatToBottom(true);
        });
        scrollDownBtn.setOnLongClickListener(v -> {
            if (activeTranscript != null && !activeTranscript.items.isEmpty()) {
                haptics.confirm(v);
                sheets.showTurnJumperSheet(activeTranscript, this::jumpToTurnItemIndex);
                return true;
            }
            return false;
        });
        FrameLayout.LayoutParams sdBtnLp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.RIGHT);
        sdBtnLp.rightMargin = dp(16);
        sdBtnLp.bottomMargin = dp(120);
        screen.addView(scrollDownBtn, sdBtnLp);

        chatScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (giBackdrop != null && inChatScreen) {
                giBackdrop.setScrollParallax(scrollY);
            }
            if (inChatScreen) {
                if (chatTopBlur != null) chatTopBlur.notifyScrollMoved();
                if (chatBottomBlur != null) chatBottomBlur.notifyScrollMoved();
                for (LiquidGlassLensView l : chatLenses) {
                    if (l != null) l.notifyScrollMoved();
                }
                if (chatScrollOrbLens != null) chatScrollOrbLens.notifyScrollMoved();
            }
            if (openConvId == null || chatStreamCol == null) {
                FlipAnimator.popHide(scrollDownBtn, dp(12));
                updateChatLiveDockVisibility(0);
                return;
            }
            int diff = chatDistanceFromBottomPx();
            if (scrollY < oldScrollY && diff > dp(60)) {
                chatAutoFollowBottom = false;
            } else if (diff <= dp(60)) {
                chatAutoFollowBottom = true;
            }
            if (diff > dp(180)) {
                FlipAnimator.popShow(scrollDownBtn, dp(12));
            } else {
                FlipAnimator.popHide(scrollDownBtn, dp(12));
            }
            updateChatLiveDockVisibility(diff);
            // Viewport-windowed lazy hydration: mount older turns only when user approaches the top!
            if (oldestUnmountedIdx >= 0 && !hydratingLocalOlder && scrollY < dp(680)) {
                hydrateOlderTurnsBatch(openConvId, openConvGen, 4, null);
            }
        });

        // Layer 4a: Kept hidden (real hardware window blur + composer glass lens eliminate muddy bottom bar)
        chatBottomBlur = new LiveBlurBackdropView(this);
        chatBottomBlur.setBlurRadiusPx(initBlur);
        chatBottomBlur.setSources(giBackdrop, chatScroll, false);
        chatBottomBlur.setVisibility(View.GONE);
        screen.addView(chatBottomBlur, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, insetBottom + dp(116), Gravity.BOTTOM));

        // Layer 4b: Transparent Floating Bottom Container (messages scroll & refract freely around the Composer Island)
        chatBottomChrome = new LinearLayout(this);
        chatBottomChrome.setOrientation(LinearLayout.VERTICAL);
        chatBottomChrome.setBackgroundColor(Color.TRANSPARENT);
        chatBottomChrome.setClipChildren(false);
        chatBottomChrome.setClipToPadding(false);
        chatBottomChrome.setElevation(0f);
        chatBottomChrome.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot)) syncChatScrollPadding();
        });
        screen.addView(chatBottomChrome, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        // Floating "/" & "@" Autocomplete Menu right above composer (capped max-height scrollable list)
        autocompleteBox = new LinearLayout(this);
        autocompleteBox.setOrientation(LinearLayout.VERTICAL);
        autocompleteBox.setPadding(dp(8), dp(6), dp(8), dp(6));
        autocompleteBox.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 16, false));
        autocompleteBox.setElevation(dp(6));
        autocompleteBox.setVisibility(View.GONE);
        ScrollView acScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(220);
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                if (mode == MeasureSpec.UNSPECIFIED || size > maxH) {
                    heightMeasureSpec = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST);
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        acScroll.setVerticalScrollBarEnabled(false);
        autocompleteList = new LinearLayout(this);
        autocompleteList.setOrientation(LinearLayout.VERTICAL);
        acScroll.addView(autocompleteList, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        autocompleteBox.addView(acScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.leftMargin = dp(12);
        acLp.rightMargin = dp(12);
        acLp.bottomMargin = dp(6);
        chatBottomChrome.addView(autocompleteBox, acLp);

        // Live Subagent & Background Task Strip above composer (visible only when subagents or bg tasks are live)
        chatSwarmStripScroll = new HorizontalScrollView(this);
        chatSwarmStripScroll.setHorizontalScrollBarEnabled(false);
        chatSwarmStripScroll.setHorizontalFadingEdgeEnabled(true);
        chatSwarmStripScroll.setFadingEdgeLength(dp(18));
        chatSwarmStripScroll.setVisibility(View.GONE);
        chatSwarmStripCol = new LinearLayout(this);
        chatSwarmStripCol.setOrientation(LinearLayout.HORIZONTAL);
        chatSwarmStripCol.setGravity(Gravity.CENTER_VERTICAL);
        chatSwarmStripCol.setPadding(dp(12), dp(2), dp(12), dp(5));
        chatSwarmStripScroll.addView(chatSwarmStripCol);
        chatBottomChrome.addView(chatSwarmStripScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Unified Borderless Bottom Peek Strip (Checklist + Queue collapsed into ONE clean single-line strip)
        bottomPeekStrip = new LinearLayout(this);
        bottomPeekStrip.setOrientation(LinearLayout.HORIZONTAL);
        bottomPeekStrip.setGravity(Gravity.CENTER_VERTICAL);
        bottomPeekStrip.setPadding(dp(12), dp(8), dp(10), dp(8));
        bottomPeekStrip.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 14, false));
        bottomPeekStrip.setClickable(true);
        Spring.attachPressSpring(bottomPeekStrip, 0.985f);
        bottomPeekStrip.setVisibility(View.GONE);
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpLp.leftMargin = dp(12);
        bpLp.rightMargin = dp(12);
        bpLp.bottomMargin = dp(5);
        chatBottomChrome.addView(bottomPeekStrip, bpLp);

        // Project Selector Strip above composer when creating a New Conversation
        projectBarRow = new LinearLayout(this);
        projectBarRow.setOrientation(LinearLayout.HORIZONTAL);
        projectBarRow.setGravity(Gravity.CENTER_VERTICAL);
        projectBarRow.setPadding(dp(14), dp(2), dp(14), dp(6));
        projectBarRow.setVisibility(View.GONE);
        LinearLayout projBtn = new LinearLayout(this);
        projBtn.setOrientation(LinearLayout.HORIZONTAL);
        projBtn.setGravity(Gravity.CENTER_VERTICAL);
        projBtn.setPadding(dp(8), dp(4), dp(10), dp(4));
        projBtn.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(8)));
        projBtn.setClickable(true);
        Spring.attachPressSpring(projBtn, 0.95f);
        projBtn.setOnClickListener(v -> {
            haptics.tick(v);
            sheets.showWorkspacePickerSheet(false);
        });
        ImageView pFi = new ImageView(this);
        pFi.setImageDrawable(new AgIcons("folder", theme.MUTED).size(dp(14)));
        projBtn.addView(pFi, new LinearLayout.LayoutParams(dp(14), dp(14)));
        projectBarLabel = UiWidgets.text(this, selectedProject, 12.5f, theme.MUTED, false);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.leftMargin = dp(6);
        pbLp.rightMargin = dp(4);
        projBtn.addView(projectBarLabel, pbLp);
        ImageView pCh = new ImageView(this);
        pCh.setImageDrawable(new AgIcons("chevron_down", theme.FAINT).size(dp(12)));
        projBtn.addView(pCh, new LinearLayout.LayoutParams(dp(12), dp(12)));
        projectBarRow.addView(projBtn);
        chatBottomChrome.addView(projectBarRow);

        // Attachment & Quote Draft Chips Strip above composer
        attachStripScroll = new HorizontalScrollView(this);
        attachStripScroll.setHorizontalScrollBarEnabled(false);
        attachStripScroll.setVisibility(View.GONE);
        attachStripCol = new LinearLayout(this);
        attachStripCol.setOrientation(LinearLayout.HORIZONTAL);
        attachStripCol.setClipChildren(false);
        attachStripCol.setPadding(dp(12), dp(2), dp(12), dp(6));
        attachStripScroll.addView(attachStripCol);
        chatBottomChrome.addView(attachStripScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Sleek Floating Translucent Liquid Glass Composer Island (full curved meniscus glass)
        LiquidGlassContainer chatComposerWrap = new LiquidGlassContainer(
            this, giBackdrop, chatScroll, 22, initLensBlur, 15f,
            Theme.withAlpha(theme.GLASS_SHEET, theme.lightMode ? 196 : 138), theme.BLUE, theme.lightMode);
        chatComposerWrap.setTranslucentBackdrop(transparentGlass);
        chatComposerLens = chatComposerWrap.getLens();
        chatLenses.add(chatComposerLens);

        composerCard = new LinearLayout(this);
        composerCard.setOrientation(LinearLayout.VERTICAL);
        composerCard.setPadding(dp(14), dp(10), dp(10), dp(8));
        composerCard.setBackgroundColor(Color.TRANSPARENT);
        chatComposerWrap.addView(composerCard, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.leftMargin = dp(12);
        ccLp.rightMargin = dp(12);
        ccLp.topMargin = dp(2);
        chatBottomChrome.addView(chatComposerWrap, ccLp);

        chatInput = new EditText(this);
        chatInput.setHintTextColor(theme.FAINT);
        chatInput.setTextColor(theme.INK);
        chatInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.8f);
        Typography.styleBody(chatInput);
        chatInput.setMaxLines(5);
        chatInput.setBackgroundColor(Color.TRANSPARENT);
        chatInput.setPadding(dp(2), dp(2), dp(4), dp(8));
        chatInput.addTextChangedListener(MainIoAndExport.afterTextChanged(s -> {
            updateComposerSendVisual();
            updateAutocompleteMenu(s);
        }));
        composerCard.addView(chatInput, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        attachComposerSwipeDownHide(composerCard, chatInput);

        // De-crowded Composer Toolbar: [+] [optional non-reply target badge] [Model · Mode pill] --- [Mic] [Smart Send/Stop/Queue]
        composerToolbar = new LinearLayout(this);
        LinearLayout toolbar = composerToolbar;
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        composerCard.addView(toolbar);

        toolbar.addView(UiWidgets.framelessIconBtn(this, theme, "plus", theme.MUTED, 17, 36, "More actions", v -> {
            haptics.tick(v);
            openComposerActionsSheet();
        }));

        // Compact non-default target indicator (only visible when target != "reply" inside an open chat)
        composerTargetChip = UiWidgets.text(this, "", 11f, theme.BLUE_TEXT, true);
        composerTargetChip.setPadding(dp(8), dp(5), dp(8), dp(5));
        composerTargetChip.setBackground(Theme.rect(theme.BLUE_SUBTLE, Color.TRANSPARENT, 0, dp(99)));
        composerTargetChip.setClickable(true);
        composerTargetChip.setVisibility(View.GONE);
        Spring.attachPressSpring(composerTargetChip, 0.94f);
        composerTargetChip.setOnClickListener(v -> {
            haptics.tick(v);
            cycleComposerTarget();
        });
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctLp.leftMargin = dp(4);
        toolbar.addView(composerTargetChip, ctLp);

        // Flex container so Model · Mode pill shrinks cleanly on narrow screens and NEVER clips [Mic][Stop][Send]
        FrameLayout modelPillSlot = new FrameLayout(this);
        LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slotLp.leftMargin = dp(4);
        slotLp.rightMargin = dp(6);
        toolbar.addView(modelPillSlot, slotLp);

        // Borderless Whisper Model · Mode Chip (no chunky boxed outline nested inside composer!)
        composerModelPill = new LinearLayout(this);
        composerModelPill.setOrientation(LinearLayout.HORIZONTAL);
        composerModelPill.setGravity(Gravity.CENTER_VERTICAL);
        composerModelPill.setMinimumHeight(dp(32));
        composerModelPill.setPadding(dp(8), dp(4), dp(7), dp(4));
        composerModelPill.setBackground(Theme.hoverBg(Color.TRANSPARENT, Theme.withAlpha(theme.INK, 16), dp(99)));
        composerModelPill.setContentDescription("Model and approval mode");
        composerModelPill.setClickable(true);
        Spring.attachPressSpring(composerModelPill, 0.95f);
        composerModelPill.setOnClickListener(v -> {
            haptics.tick(v);
            sheets.showModelPicker(openConvId != null);
        });
        composerModelPill.setOnLongClickListener(v -> {
            toggleQuickYoloForActiveProvider();
            return true;
        });
        composerModelIcon = new ImageView(this);
        composerModelPill.addView(composerModelIcon, new LinearLayout.LayoutParams(dp(12), dp(12)));
        composerModelLabel = UiWidgets.text(this, selectedModelLabel, 11.8f, theme.INK, true);
        composerModelLabel.setSingleLine(true);
        composerModelLabel.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams cmlLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cmlLp.leftMargin = dp(5);
        composerModelPill.addView(composerModelLabel, cmlLp);
        ImageView mChev = new ImageView(this);
        mChev.setImageDrawable(new AgIcons("chevron_down", theme.FAINT).size(dp(11)));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        mcLp.leftMargin = dp(3);
        composerModelPill.addView(mChev, mcLp);
        modelPillSlot.addView(composerModelPill, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        composerMicBtn = UiWidgets.framelessIconBtn(this, theme, "mic",
            voiceAutoSend ? theme.BLUE_TEXT : theme.MUTED, 16, 36, "Voice dictation (long-press for auto-send)", v -> {
                haptics.tick(v);
                launchVoiceDictation();
            });
        composerMicBtn.setOnLongClickListener(v -> {
            voiceAutoSend = !voiceAutoSend;
            prefs.edit().putBoolean("voiceAutoSend", voiceAutoSend).apply();
            haptics.confirm(v);
            updateComposerMicVisual();
            toast(voiceAutoSend ? "Voice Auto-Send ON (hands-free)" : "Voice Auto-Send OFF");
            return true;
        });
        toolbar.addView(composerMicBtn);

        // Dedicated Stop button shown beside Send whenever agent is running AND user is typing a follow-up
        composerStopBtn = new FrameLayout(this);
        composerStopBtn.setClickable(true);
        composerStopBtn.setContentDescription("Stop agent");
        composerStopBtn.setVisibility(View.GONE);
        composerStopBtn.setBackground(Theme.circle(
            Theme.withAlpha(theme.RED, theme.lightMode ? 32 : 52), Color.TRANSPARENT, 0));
        Spring.attachPressSpring(composerStopBtn, 0.88f);
        ImageView stopIc = new ImageView(this);
        stopIc.setImageDrawable(new AgIcons("stop", theme.RED).size(dp(14)));
        composerStopBtn.addView(stopIc, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        composerStopBtn.setOnClickListener(v -> {
            haptics.dismiss(v);
            triggerStopTurn();
        });
        LinearLayout.LayoutParams stpLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        stpLp.leftMargin = dp(4);
        toolbar.addView(composerStopBtn, stpLp);

        composerSendBtn = new FrameLayout(this);
        composerSendBtn.setClickable(true);
        composerSendBtn.setContentDescription("Send message");
        Spring.attachPressSpring(composerSendBtn, 0.88f);
        composerSendIcon = new ImageView(this);
        composerSendBtn.addView(composerSendIcon, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        composerSendBtn.setOnClickListener(v -> onComposerPrimaryActionClicked());
        LinearLayout.LayoutParams sbLp2 = new LinearLayout.LayoutParams(dp(36), dp(36));
        sbLp2.leftMargin = dp(6);
        toolbar.addView(composerSendBtn, sbLp2);

        syncComposerLabels();
        updateComposerMicVisual();
        updateComposerTargetUi();
        updateComposerSendVisual();
        return screen;
    }

    private void clearLiveDeltaTarget() {
        liveDeltaTextView = null;
        liveDeltaConvId = "";
        liveDeltaStepIndex = -1;
    }

    private void updateComposerMicVisual() {
        if (composerMicBtn == null || theme == null) return;
        composerMicBtn.setBackground(Theme.hoverBg(
            voiceAutoSend ? theme.BLUE_SUBTLE : Color.TRANSPARENT, theme.SURFACE_HOVER, dp(10)));
        if (composerMicBtn.getChildCount() > 0 && composerMicBtn.getChildAt(0) instanceof ImageView) {
            ((ImageView) composerMicBtn.getChildAt(0)).setImageDrawable(
                new AgIcons("mic", voiceAutoSend ? theme.BLUE_TEXT : theme.MUTED).size(dp(17)));
        }
    }

    private String currentWorkspaceShortLabel() {
        Models.ConversationItem c = getOpenConversationItem();
        String path = (c != null && c.cwd != null && !c.cwd.isEmpty()) ? c.cwd : selectedWorkspace;
        if (path == null || path.trim().isEmpty()) return "";
        String clean = path.replace('\\', '/').replaceAll("/+$", "");
        int slash = clean.lastIndexOf('/');
        return slash >= 0 ? clean.substring(slash + 1) : clean;
    }

    private void openComposerActionsSheet() {
        sheets.showComposerActionsSheet(openConvId != null, composerTarget, new SheetsController.ComposerActionsCallback() {
            @Override public void onAttach() { launchFilePicker(); }
            @Override public void onBrowseFiles() {
                sheets.showFilesBrowserSheet(openConvId != null ? openConvId : "_workspace");
            }
            @Override public void onInsertSlash() {
                if (chatInput == null) return;
                chatInput.setText("/");
                chatInput.setSelection(1);
                chatInput.requestFocus();
                showKeyboard(chatInput);
            }
            @Override public void onInsertMention() {
                if (chatInput == null) return;
                String cur = chatInput.getText().toString();
                String next = cur.isEmpty() ? "@" : (cur.endsWith(" ") ? (cur + "@") : (cur + " @"));
                chatInput.setText(next);
                chatInput.setSelection(next.length());
                chatInput.requestFocus();
                showKeyboard(chatInput);
            }
            @Override public void onSetTarget(String target) { setComposerTarget(target); }
            @Override public void onOpenProviderSettings() { sheets.showProviderSettingsSheet(selectedProvider); }
        });
    }

    private static boolean isWaitingDerivedState(String ds) {
        return "waiting_input".equals(ds) || "waiting_permission".equals(ds) || "waiting_question".equals(ds);
    }

    private static boolean isNonWorkingDerivedState(String ds) {
        return isWaitingDerivedState(ds) || "stopping".equals(ds) || "stopped".equals(ds)
            || "error".equals(ds) || "completed".equals(ds) || "idle".equals(ds);
    }

    private boolean isSendingForCurrentChat() {
        return sendingConvIds.contains(currentDraftKey());
    }

    private boolean isStoppingForCurrentChat() {
        return openConvId != null && stoppingConvIds.contains(openConvId);
    }

    private int chatDistanceFromBottomPx() {
        if (chatScroll == null || chatStreamCol == null) return 0;
        int maxScroll = Math.max(0, chatStreamCol.getHeight()
            + chatScroll.getPaddingTop() + chatScroll.getPaddingBottom() - chatScroll.getHeight());
        return Math.max(0, maxScroll - chatScroll.getScrollY());
    }

    private void scrollChatToBottom(boolean smooth) {
        if (chatScroll == null || chatStreamCol == null) return;
        int targetY = Math.max(0, chatStreamCol.getHeight()
            + chatScroll.getPaddingTop() + chatScroll.getPaddingBottom() - chatScroll.getHeight());
        if (smooth) chatScroll.smoothScrollTo(0, targetY);
        else chatScroll.scrollTo(0, targetY);
    }

    private boolean canStopActiveTurn() {
        if (!inChatScreen || openConvId == null || isStoppingForCurrentChat()) return false;
        Models.ConversationItem conv = activeTranscript != null ? activeTranscript.conversation : null;
        if (conv == null || !conv.canStop) return false;
        String ds = activeTranscript != null ? activeTranscript.derivedState : conv.derivedState;
        if (isNonWorkingDerivedState(ds)) return false;
        return "running".equals(ds) || conv.isRunning() || (activeTranscript != null && activeTranscript.isWorking);
    }

    private boolean isComposerInStopMode() {
        if (isSendingForCurrentChat()) return false;
        if (chatInput != null && !chatInput.getText().toString().trim().isEmpty()) return false;
        if (!draftAttachments.isEmpty()) return false;
        return canStopActiveTurn();
    }

    private void onComposerPrimaryActionClicked() {
        if (isComposerInStopMode()) {
            haptics.dismiss(composerSendBtn);
            triggerStopTurn();
            return;
        }
        submitComposer();
    }

    private void refreshChatContextBar(double pct) {
        refreshChatContextBar(pct, false);
    }

    private void refreshChatContextBar(double pct, boolean working) {
        if (chatHeaderProgressLine != null) {
            chatHeaderProgressLine.setState(pct, working);
        }
    }

    private void cycleComposerTarget() {
        String next = "reply".equals(composerTarget) ? "new"
            : ("new".equals(composerTarget) ? "followup" : "reply");
        setComposerTarget(next);
    }

    private void updateComposerTargetUi() {
        boolean existingChat = (openConvId != null);
        boolean showNonDefaultTarget = existingChat && !"reply".equals(composerTarget);
        String curDs = activeTranscript != null ? activeTranscript.derivedState : "";
        boolean waitingNow = existingChat && "reply".equals(composerTarget) && isWaitingDerivedState(curDs);
        boolean busyNow = existingChat && "reply".equals(composerTarget) && !waitingNow
            && activeTranscript != null && activeTranscript.conversation != null
            && activeTranscript.conversation.isRunning();
        boolean isDesktopCtx = activeTranscript != null && activeTranscript.conversation != null
            && !activeTranscript.conversation.isCodex() && !activeTranscript.conversation.isClaude()
            && !"acp".equalsIgnoreCase(activeTranscript.conversation.source);
        String nextSig = existingChat + "|" + composerTarget + "|" + waitingNow + "|" + busyNow + "|" + isDesktopCtx;
        if (nextSig.equals(lastComposerTargetSig)) return;
        lastComposerTargetSig = nextSig;

        if (composerTargetChip != null) {
            FlipAnimator.animateLayoutChange(composerToolbar,
                FlipAnimator.horizontalConfig(6f, getResources().getDisplayMetrics().density), () -> {
                    composerTargetChip.setVisibility(showNonDefaultTarget ? View.VISIBLE : View.GONE);
                    if (showNonDefaultTarget) {
                        String label = "new".equals(composerTarget) ? "New" : "Follow-up";
                        int fg = "new".equals(composerTarget) ? theme.BLUE_TEXT : theme.MUTED;
                        int bg = "new".equals(composerTarget) ? theme.BLUE_SUBTLE : theme.CHIP_BG;
                        composerTargetChip.setText(label);
                        composerTargetChip.setTextColor(fg);
                        composerTargetChip.setBackground(Theme.rect(bg, Color.TRANSPARENT, 0, dp(99)));
                    }
                });
        }
        if (chatInput != null) {
            if (!existingChat || "new".equals(composerTarget)) {
                chatInput.setHint("Start a new chat (@ files, / actions)\u2026");
            } else if (waitingNow) {
                chatInput.setHint(isDesktopCtx
                    ? "Waiting for answer \u00b7 reply below or continue in ACP\u2026"
                    : "Approval or answer needed above\u2026");
            } else if (busyNow) {
                chatInput.setHint("Agent working \u00b7 message will queue automatically\u2026");
            } else if ("reply".equals(composerTarget)) {
                chatInput.setHint("Reply in this chat (@ files, / actions)\u2026");
            } else {
                chatInput.setHint("Start linked follow-up chat\u2026");
            }
        }
    }

    private void updateComposerSendVisual() {
        if (composerSendBtn == null || composerSendIcon == null || chatInput == null) return;
        boolean sendingNow = isSendingForCurrentChat();
        boolean stoppingNow = isStoppingForCurrentChat();
        boolean hasText = !chatInput.getText().toString().trim().isEmpty() || !draftAttachments.isEmpty();
        boolean stopMode = isComposerInStopMode();
        boolean showDedicatedStop = !stopMode && hasText && canStopActiveTurn();
        boolean activeNow = !sendingNow && (hasText || stopMode);
        String curDs = activeTranscript != null ? activeTranscript.derivedState : "";
        boolean waitingNow = isWaitingDerivedState(curDs)
            || (activeTranscript != null && activeTranscript.conversation != null && activeTranscript.conversation.isWaiting());
        boolean willQueue = inChatScreen && openConvId != null && "reply".equals(composerTarget)
            && !waitingNow && activeTranscript != null
            && ((activeTranscript.conversation != null && activeTranscript.conversation.isRunning())
                || (activeTranscript.queue != null && !activeTranscript.queue.items.isEmpty() && activeTranscript.queue.paused));
        String nextSig = sendingNow + "|" + stoppingNow + "|" + stopMode + "|" + showDedicatedStop + "|" + hasText + "|" + willQueue;
        if (nextSig.equals(lastComposerSendSig)) {
            lastComposerSendActive = activeNow;
            return;
        }
        lastComposerSendSig = nextSig;

        if (composerStopBtn != null) {
            composerStopBtn.setVisibility(showDedicatedStop ? View.VISIBLE : View.GONE);
        }
        if (sendingNow || stoppingNow) {
            composerSendBtn.setBackground(Theme.circle(theme.CHIP_BG, Color.TRANSPARENT, 0));
            composerSendBtn.setContentDescription(stoppingNow ? "Stopping" : "Sending");
            composerSendIcon.setImageDrawable(new AgIcons("clock", theme.MUTED).size(dp(16)));
        } else if (stopMode) {
            composerSendBtn.setBackground(Theme.circle(
                Theme.withAlpha(theme.RED, theme.lightMode ? 32 : 52), Color.TRANSPARENT, 0));
            composerSendBtn.setContentDescription("Stop agent");
            composerSendIcon.setImageDrawable(new AgIcons("stop", theme.RED).size(dp(16)));
        } else if (hasText) {
            composerSendBtn.setBackground(Theme.circle(theme.SEND_BG, Color.TRANSPARENT, 0));
            composerSendBtn.setContentDescription(willQueue ? "Queue message" : "Send message");
            composerSendIcon.setImageDrawable(new AgIcons(willQueue ? "clock" : "send_up", theme.SEND_FG).size(dp(17)));
            if (!lastComposerSendActive) Spring.pop(composerSendBtn, 0.84f);
        } else {
            composerSendBtn.setBackground(Theme.circle(
                Theme.withAlpha(theme.INK, theme.lightMode ? 14 : 18), Color.TRANSPARENT, 0));
            composerSendBtn.setContentDescription("Send message");
            composerSendIcon.setImageDrawable(new AgIcons("send_up", theme.FAINT).size(dp(16)));
        }
        lastComposerSendActive = activeNow;
    }

    private static boolean hasWhitespace(String s, int fromIdx) {
        if (s == null) return false;
        for (int i = Math.max(0, fromIdx); i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return true;
        }
        return false;
    }

    private void updateAutocompleteMenu(String raw) {
        if (autocompleteBox == null || autocompleteList == null) return;
        boolean wasVis = autocompleteBox.getVisibility() == View.VISIBLE;
        boolean maybeSlash = raw != null && raw.startsWith("/") && !hasWhitespace(raw, 0);
        int atIdx = raw != null ? raw.lastIndexOf('@') : -1;
        boolean maybeAt = raw != null && atIdx >= 0
            && (atIdx == 0 || Character.isWhitespace(raw.charAt(atIdx - 1)))
            && !hasWhitespace(raw, atIdx);
        if (!wasVis && !maybeSlash && !maybeAt) {
            return;
        }
        float dens = getResources().getDisplayMetrics().density;
        FlipAnimator.Snapshot snap = chatBottomChrome != null ? FlipAnimator.capture(chatBottomChrome) : null;
        autocompleteList.removeAllViews();
        if (raw == null || raw.isEmpty()) {
            autocompleteBox.setVisibility(View.GONE);
            if (wasVis && snap != null) FlipAnimator.play(chatBottomChrome, snap, FlipAnimator.listConfig(8f, dens));
            return;
        }

        // "/" slash commands (custom prompt macros + live provider & Claude SDK skills)
        if (maybeSlash) {
            String q = raw.substring(1).toLowerCase(Locale.US);
            int shown = 0;
            final String wsLbl = currentWorkspaceShortLabel();
            for (final Models.PromptMacroItem m : cachedPromptMacros) {
                if (m == null || m.trigger.isEmpty()) continue;
                String trig = "/" + m.trigger;
                if (!q.isEmpty() && !trig.toLowerCase(Locale.US).contains(q)
                        && !m.title.toLowerCase(Locale.US).contains(q)) continue;
                View r = acRow("bolt", trig, m.title.isEmpty() ? "Prompt macro" : m.title, v -> {
                    haptics.tick(v);
                    String expanded = ShareIntentHelper.expandMacroBody(MainActivity.this, m.body, wsLbl);
                    chatInput.setText(expanded);
                    chatInput.setSelection(expanded.length());
                    autocompleteBox.setVisibility(View.GONE);
                });
                autocompleteList.addView(r);
                if (++shown >= 4) break;
            }
            List<String[]> cmds = new ArrayList<>();
            if (openConvId != null && openConvId.equals(cachedCommandsConvId) && !cachedConvCommands.isEmpty()) {
                for (Models.SlashCommand sc : cachedConvCommands) {
                    String title = sc.slash + (sc.argumentHint.isEmpty() ? "" : (" " + sc.argumentHint));
                    cmds.add(new String[]{sc.slash, sc.description.isEmpty() ? title : sc.description});
                }
            } else {
                String[][] fallbackCmds = {
                    {"/queue", "Add prompt to persistent send queue"},
                    {"/steer", "Steer an active Codex turn immediately"},
                    {"/compact", "Compact conversation context on Codex / Claude"},
                    {"/review", "Run AI code review on uncommitted or branch changes"},
                    {"/revert", "Revert Codex thread before an earlier turn"},
                    {"/diff", "Open Git & Agent Diff Review sheet"},
                    {"/files", "Browse workspace and session files"},
                    {"/terminal", "Open zero-token PC remote shell"},
                    {"/preview", "Preview PC localhost dev servers"},
                    {"/macros", "Create or edit custom prompt macros"},
                    {"/find", "Search inside this conversation"},
                    {"/model", "Switch provider, model, or continue in another agent"},
                    {"/usage", "Inspect quota limits and token usage"},
                    {"/btw", "Quick side question without derailing flow"}
                };
                Collections.addAll(cmds, fallbackCmds);
            }
            for (final String[] c : cmds) {
                if (shown >= 7) break;
                if (!q.isEmpty() && !c[0].toLowerCase(Locale.US).contains(q)
                        && !c[1].toLowerCase(Locale.US).contains(q)) continue;
                View r = acRow("code", c[0], c[1], v -> {
                    haptics.tick(v);
                    String txt = c[0] + " ";
                    chatInput.setText(txt);
                    chatInput.setSelection(txt.length());
                    autocompleteBox.setVisibility(View.GONE);
                });
                autocompleteList.addView(r);
                shown++;
            }
            if (q.isEmpty() || "macros".contains(q) || "manage".contains(q)) {
                autocompleteList.addView(acRow("sliders", "Manage prompt macros\u2026", "Add or edit / templates", v -> {
                    haptics.tick(v);
                    autocompleteBox.setVisibility(View.GONE);
                    sheets.showPromptMacrosSheet(wsLbl, MainActivity.this::onInsertMacroText);
                }));
                shown++;
            }
            boolean nowVis = shown > 0;
            autocompleteBox.setVisibility(nowVis ? View.VISIBLE : View.GONE);
            if (wasVis != nowVis && snap != null) FlipAnimator.play(chatBottomChrome, snap, FlipAnimator.listConfig(8f, dens));
            return;
        }

        // "@" mention menu (workspace files + artifacts + recent chats)
        if (maybeAt) {
            final String prefix = raw.substring(0, atIdx);
            final String q = raw.substring(atIdx + 1).toLowerCase(Locale.US);

            if (openConvId != null && !openConvId.startsWith("_pending_")
                    && !openConvId.equals(inFlightFilesConvId)
                    && (!openConvId.equals(cachedFilesConvId)
                        || System.currentTimeMillis() - lastFilesFetchMs > 25_000L)) {
                lastFilesFetchMs = System.currentTimeMillis();
                final String targetId = openConvId;
                inFlightFilesConvId = targetId;
                netExec.execute(() -> {
                    try {
                        ApiClient.FilesListing listing = api.listFiles(targetId, "");
                        main.post(() -> {
                            if (targetId.equals(inFlightFilesConvId)) inFlightFilesConvId = "";
                            if (destroyed || !targetId.equals(openConvId)) return;
                            cachedFilesConvId = targetId;
                            cachedWorkspaceFiles.clear();
                            cachedWorkspaceFiles.addAll(listing.files);
                            if (chatInput != null) updateAutocompleteMenu(chatInput.getText().toString());
                        });
                    } catch (Exception e) {
                        main.post(() -> { if (targetId.equals(inFlightFilesConvId)) inFlightFilesConvId = ""; });
                        Log.w("CybrRemote", "Autocomplete file list failed for " + targetId + ": " + e.getMessage());
                    }
                });
            }

            int shown = 0;
            for (final Models.FileEntry fe : cachedWorkspaceFiles) {
                if (!q.isEmpty() && !fe.relPath.toLowerCase(Locale.US).contains(q)
                        && !fe.name.toLowerCase(Locale.US).contains(q)) continue;
                View r = acRow("file", "@" + fe.name, fe.root + " \u00b7 " + fe.relPath, v -> {
                    haptics.tick(v);
                    String next = prefix + "`" + fe.path + "` ";
                    chatInput.setText(next);
                    chatInput.setSelection(next.length());
                    autocompleteBox.setVisibility(View.GONE);
                });
                autocompleteList.addView(r);
                if (++shown >= 4) break;
            }

            if (activeTranscript != null && shown < 6) {
                for (final Models.ArtifactMeta am : activeTranscript.artifacts) {
                    if (!q.isEmpty() && !am.name.toLowerCase(Locale.US).contains(q)) continue;
                    View r = acRow("doc", am.name, "Artifact", v -> {
                        haptics.tick(v);
                        String next = prefix + "@" + am.name + " ";
                        chatInput.setText(next);
                        chatInput.setSelection(next.length());
                        autocompleteBox.setVisibility(View.GONE);
                    });
                    autocompleteList.addView(r);
                    if (++shown >= 6) break;
                }
            }
            if (shown < 6) {
                for (final Models.ConversationItem conv : conversations) {
                    if (conv.id.equals(openConvId)) continue;
                    String title = conv.displayTitle();
                    if (!q.isEmpty() && !title.toLowerCase(Locale.US).contains(q)) continue;
                    View r = acRow("folder", title,
                        conv.projectId.isEmpty() ? "Conversation" : conv.projectId, v -> {
                            haptics.tick(v);
                            String next = prefix + "[Conversation: " + conv.displayTitle() + " (" + conv.id + ")] ";
                            chatInput.setText(next);
                            chatInput.setSelection(next.length());
                            autocompleteBox.setVisibility(View.GONE);
                        });
                    autocompleteList.addView(r);
                    if (++shown >= 6) break;
                }
            }
            boolean nowVis = shown > 0;
            autocompleteBox.setVisibility(nowVis ? View.VISIBLE : View.GONE);
            if (wasVis != nowVis && snap != null) FlipAnimator.play(chatBottomChrome, snap, FlipAnimator.listConfig(8f, dens));
            return;
        }

        autocompleteBox.setVisibility(View.GONE);
        if (wasVis && snap != null) FlipAnimator.play(chatBottomChrome, snap, FlipAnimator.listConfig(8f, dens));
    }

    private View acRow(String iconName, String title, String desc, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(9), dp(10), dp(9));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(8)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);
        row.setOnClickListener(onClick);

        ImageView iv = new ImageView(this);
        String resolvedIcon = "file".equals(iconName) ? "doc" : iconName;
        iv.setImageDrawable(new AgIcons(resolvedIcon, theme.BLUE_TEXT).size(dp(15)));
        row.addView(iv, new LinearLayout.LayoutParams(dp(15), dp(15)));

        TextView tTv = UiWidgets.text(this, title, 13f, theme.INK, true);
        tTv.setSingleLine(true);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.leftMargin = dp(9);
        row.addView(tTv, tLp);

        TextView dTv = UiWidgets.text(this, desc, 12f, theme.FAINT, false);
        dTv.setSingleLine(true);
        dTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dLp.leftMargin = dp(8);
        row.addView(dTv, dLp);
        return row;
    }

    // --------------------------------------------------- NAVIGATION & CANVAS ----

    private String currentDraftKey() {
        return openConvId != null ? openConvId : "__new__";
    }

    private void saveCurrentDraft() {
        if (!inChatScreen) return;
        String key = currentDraftKey();
        if (chatInput != null) {
            String t = chatInput.getText().toString();
            if (t.isEmpty()) draftTexts.remove(key);
            else draftTexts.put(key, t);
        }
        if (draftAttachments.isEmpty()) draftAttachmentsByConv.remove(key);
        else draftAttachmentsByConv.put(key, new ArrayList<>(draftAttachments));
    }

    private void restoreDraftForCurrent() {
        String key = currentDraftKey();
        if (chatInput != null) {
            String d = draftTexts.get(key);
            chatInput.setText(d != null ? d : "");
            if (d != null && !d.isEmpty()) chatInput.setSelection(d.length());
        }
        draftAttachments.clear();
        List<Models.AttachmentDraft> savedAtts = draftAttachmentsByConv.get(key);
        if (savedAtts != null && !savedAtts.isEmpty()) {
            draftAttachments.addAll(savedAtts);
        }
        if (!key.equals(pendingAutoSendConvKey)) {
            pendingAutoSend = null;
            pendingAutoSendConvKey = "";
        }
        renderAttachmentStrip();
    }

    private void renderAttachmentStrip() {
        populateAttachmentStrip(attachStripScroll, attachStripCol, chatBottomChrome != null ? chatBottomChrome : chatScreen);
        updateComposerSendVisual();
    }

    private void updateDraftProgressVisuals(String draftId) {
        updateProgressInCol(attachStripCol, draftId);
    }

    private void updateProgressInCol(LinearLayout col, String draftId) {
        if (col == null || draftId == null) return;
        for (int i = 0; i < col.getChildCount(); i++) {
            View child = col.getChildAt(i);
            Object tag = child.getTag();
            if (draftId.equals(tag) && i < draftAttachments.size()) {
                Models.AttachmentDraft d = draftAttachments.get(i);
                TextView sub = child.findViewWithTag("sub");
                View barFill = child.findViewWithTag("bar");
                if (sub != null && "uploading".equals(d.status)) {
                    sub.setText(d.progressPct > 0 ? ("Uploading " + d.progressPct + "%") : "Uploading\u2026");
                }
                if (barFill != null && barFill.getParent() instanceof View) {
                    int maxW = ((View) barFill.getParent()).getWidth();
                    if (maxW > 0) {
                        ViewGroup.LayoutParams lp = barFill.getLayoutParams();
                        lp.width = Math.max(dp(4), Math.round(maxW * Math.min(100, Math.max(4, d.progressPct)) / 100f));
                        barFill.setLayoutParams(lp);
                    }
                }
            }
        }
    }

    private void populateAttachmentStrip(HorizontalScrollView scroll, LinearLayout col, ViewGroup parentScreen) {
        if (scroll == null || col == null) return;
        boolean wasVis = scroll.getVisibility() == View.VISIBLE;
        boolean willVis = !draftAttachments.isEmpty();
        if (!wasVis && !willVis) return;
        float dens = getResources().getDisplayMetrics().density;
        FlipAnimator.Snapshot parentSnap = (wasVis != willVis && parentScreen != null)
            ? FlipAnimator.capture(parentScreen) : null;
        FlipAnimator.Snapshot stripSnap = FlipAnimator.capture(col);

        col.removeAllViews();
        if (draftAttachments.isEmpty()) {
            scroll.setVisibility(View.GONE);
            if (parentSnap != null) {
                FlipAnimator.play(parentScreen, parentSnap, FlipAnimator.layoutConfig(8f, dens));
            }
            return;
        }
        scroll.setVisibility(View.VISIBLE);
        Map<String, Integer> seenCounts = new LinkedHashMap<>();
        for (int i = 0; i < draftAttachments.size(); i++) {
            final int idx = i;
            final Models.AttachmentDraft d = draftAttachments.get(i);
            String baseKey = (!d.id.isEmpty() ? d.id : d.name) + ":" + (d.isQuote ? d.quoteText.hashCode() : d.mimeType.hashCode());
            int occ = seenCounts.containsKey(baseKey) ? seenCounts.get(baseKey) + 1 : 0;
            seenCounts.put(baseKey, occ);

            boolean uploading = "uploading".equals(d.status);
            boolean failed = "failed".equals(d.status);
            int bgCol = failed ? Theme.withAlpha(theme.RED, 28) : theme.SURFACE_ALT;
            int bdCol = failed ? Theme.withAlpha(theme.RED, 110) : Color.TRANSPARENT;

            LinearLayout chipWrap = new LinearLayout(this);
            chipWrap.setOrientation(LinearLayout.VERTICAL);
            chipWrap.setBackground(Theme.rect(bgCol, bdCol, failed ? Math.max(1, dp(1)) : 0, dp(10)));
            chipWrap.setTag(d.id);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = dp(7);
            chipWrap.setLayoutParams(cLp);
            FlipAnimator.tag(chipWrap, "att:" + baseKey + ":" + occ);
            Spring.attachPressSpring(chipWrap, 0.96f);

            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(7), dp(5), dp(6), dp(5));
            chipWrap.addView(chip);

            Bitmap thumb = !d.id.isEmpty() ? attachThumbs.get(d.id) : null;
            if (thumb != null && !thumb.isRecycled()) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(thumb);
                iv.setClipToOutline(true);
                iv.setBackground(Theme.rect(theme.SURFACE, Color.TRANSPARENT, 0, dp(6)));
                chip.addView(iv, new LinearLayout.LayoutParams(dp(26), dp(26)));
            } else {
                String ic = d.isQuote ? "quote" : (failed ? "alert" : (d.mimeType.startsWith("image/") ? "image" : "attach"));
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(new AgIcons(ic, failed ? theme.RED : theme.BLUE_TEXT).size(dp(14)));
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(14), dp(14));
                iLp.leftMargin = dp(2);
                chip.addView(iv, iLp);
            }

            LinearLayout metaCol = new LinearLayout(this);
            metaCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.leftMargin = dp(6);
            mLp.rightMargin = dp(4);
            chip.addView(metaCol, mLp);

            TextView tv = UiWidgets.text(this, d.name, 11.5f, theme.INK, true);
            tv.setSingleLine(true);
            tv.setMaxWidth(dp(145));
            tv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            metaCol.addView(tv);

            String subText = d.isQuote ? "Quoted snippet"
                : (uploading ? (d.progressPct > 0 ? ("Uploading " + d.progressPct + "%") : "Uploading\u2026")
                : (failed ? "Failed \u00b7 Tap to retry"
                : (d.sizeBytes > 0 ? Models.formatBytesCompact(d.sizeBytes) : "Attached")));
            TextView subTv = UiWidgets.text(this, subText, 9.5f,
                failed ? theme.RED : (uploading ? theme.BLUE_TEXT : theme.FAINT), failed || uploading);
            subTv.setTag("sub");
            subTv.setSingleLine(true);
            metaCol.addView(subTv);

            chipWrap.setOnClickListener(v -> {
                haptics.tick(v);
                if (failed) {
                    retryAttachmentDraft(d);
                } else if (!uploading && !d.isQuote && !d.path.isEmpty()) {
                    String previewConv = (openConvId != null && !openConvId.isEmpty()) ? openConvId : "_mobile_uploads";
                    sheets.showFilePreviewSheet(previewConv, d.path, d.name);
                }
            });

            FrameLayout rm = UiWidgets.framelessIconBtn(this, theme, "close", theme.FAINT, 13, 34, "Remove attachment", v -> {
                haptics.tick(v);
                if (idx >= 0 && idx < draftAttachments.size()) {
                    Models.AttachmentDraft removed = draftAttachments.remove(idx);
                    removed.status = "cancelled";
                    if (!removed.id.isEmpty()) attachThumbs.remove(removed.id);
                    renderAttachmentStrip();
                    maybeFlushPendingAutoSend();
                }
            });
            chip.addView(rm);

            if (uploading) {
                FrameLayout barTrack = new FrameLayout(this);
                barTrack.setBackgroundColor(Theme.withAlpha(theme.BLUE, 35));
                LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(2));
                chipWrap.addView(barTrack, btLp);

                View barFill = new View(this);
                barFill.setTag("bar");
                barFill.setBackgroundColor(theme.BLUE);
                barTrack.addView(barFill, new FrameLayout.LayoutParams(
                    Math.max(dp(12), dp((int) (1.2f * Math.max(10, d.progressPct)))),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            }
            col.addView(chipWrap);
        }
        if (parentSnap != null) {
            FlipAnimator.play(parentScreen, parentSnap, FlipAnimator.layoutConfig(8f, dens));
        }
        FlipAnimator.play(col, stripSnap, FlipAnimator.horizontalConfig(12f, dens));
    }

    private void resetSwipeStates() {
        edgeSwipeState[2] = 0f;
        edgeSwipeState[3] = 0f;
        chatBodySwipeState[2] = 0f;
        if (edgeVt[0] != null) {
            edgeVt[0].recycle();
            edgeVt[0] = null;
        }
        if (chatBodyVt[0] != null) {
            chatBodyVt[0].recycle();
            chatBodyVt[0] = null;
        }
    }

    private void transitionToChat() {
        final int gen = ++screenTransGen;
        resetSwipeStates();
        if (homeScreen != null) Spring.cancelAll(homeScreen);
        if (chatScreen != null) Spring.cancelAll(chatScreen);

        if (chatScreen != null) {
            float shift = (rootFrame != null && rootFrame.getWidth() > 0) ? rootFrame.getWidth() * 0.14f : dp(48);
            chatScreen.setVisibility(View.VISIBLE);
            chatScreen.setAlpha(0f);
            chatScreen.setTranslationX(shift);
            chatScreen.setScaleX(0.985f);
            chatScreen.setScaleY(0.985f);
            Spring.springAlpha(chatScreen, 1f, 760f, 36f, null);
            Spring.springTranslate(chatScreen, 0f, 0f, 780f, 36f, () -> {
                if (!destroyed && screenTransGen == gen && inChatScreen) refreshChatBlurs();
            });
            Spring.springScale(chatScreen, 1f, 780f, 36f);
        }
        if (homeScreen != null && homeScreen.getVisibility() == View.VISIBLE) {
            Spring.springTranslate(homeScreen, -dp(24), 0f, 780f, 38f);
            Spring.springScale(homeScreen, 0.96f, 780f, 38f);
            Spring.springAlpha(homeScreen, 0f, 820f, 38f, () -> {
                if (screenTransGen == gen && inChatScreen && homeScreen != null) {
                    homeScreen.setVisibility(View.GONE);
                    homeScreen.setTranslationX(0f);
                    homeScreen.setScaleX(1f);
                    homeScreen.setScaleY(1f);
                    homeScreen.setAlpha(1f);
                }
            });
        }
    }

    private void transitionToHome() {
        final int gen = ++screenTransGen;
        if (homeScreen != null) Spring.cancelAll(homeScreen);
        if (chatScreen != null) Spring.cancelAll(chatScreen);

        if (homeScreen != null) {
            boolean alreadyPeeking = homeScreen.getVisibility() == View.VISIBLE && homeScreen.getAlpha() > 0.05f;
            homeScreen.setVisibility(View.VISIBLE);
            if (!alreadyPeeking) {
                homeScreen.setAlpha(0f);
                homeScreen.setTranslationX(-dp(22));
                homeScreen.setScaleX(0.96f);
                homeScreen.setScaleY(0.96f);
            }
            Spring.springAlpha(homeScreen, 1f, 760f, 36f, null);
            Spring.springTranslate(homeScreen, 0f, 0f, 780f, 36f);
            Spring.springScale(homeScreen, 1f, 780f, 36f);
            refreshHomeBlurs();
        }
        if (chatScreen != null && chatScreen.getVisibility() == View.VISIBLE) {
            float shift = (rootFrame != null && rootFrame.getWidth() > 0) ? rootFrame.getWidth() * 0.16f : dp(54);
            float targetShift = Math.max(shift, chatScreen.getTranslationX() + dp(56));
            Spring.springTranslate(chatScreen, targetShift, 0f, 780f, 38f);
            Spring.springScale(chatScreen, 0.985f, 780f, 38f);
            Spring.springAlpha(chatScreen, 0f, 820f, 38f, () -> {
                if (screenTransGen == gen && !inChatScreen && chatScreen != null) {
                    chatScreen.setVisibility(View.GONE);
                    chatScreen.setTranslationX(0f);
                    chatScreen.setScaleX(1f);
                    chatScreen.setScaleY(1f);
                    chatScreen.setAlpha(1f);
                }
            });
        }
    }

    private void openNewChatCanvas() {
        saveCurrentDraft();
        openConvGen++;
        inChatScreen = true;
        openConvId = null;
        BridgeMonitorService.foregroundConvId = "";
        activeTranscript = null;
        lastServerTranscriptRef = null;
        lastRenderedSig = "";
        lastHeaderSig = "";
        lastChecklistSig = "";
        lastQuestionSig = "";
        cachedQuestionView = null;
        lastPermSig = "";
        cachedPermView = null;
        stoppedBannerView = null;
        takeoverBannerView = null;
        loadEarlierView = null;
        liveWorkingStreamRow = null;
        clearLiveDeltaTarget();
        wasOpenConvRunning = false;
        chatDotShouldPulse = false;
        lastBottomPeekSig = "";
        chatAutoFollowBottom = true;
        olderPagesExhausted = false;
        toggleChatFind(false, "");
        if (bottomPeekStrip != null) bottomPeekStrip.setVisibility(View.GONE);
        olderPrefixItems.clear();
        olderNextCursor = "";
        loadingOlderTurns = false;
        renderedTurnSigs.clear();
        renderedTurnKeys.clear();
        renderedTurnViews.clear();
        oldestUnmountedIdx = -1;
        chunkScheduledGen = -1L;
        checklistExpanded = false;
        expandedActivitySteps.clear();
        expandedExploreGroups.clear();
        expandedInlineBlocks.clear();

        ensureSseStream();
        transitionToChat();
        applyPreferredModelForProvider(selectedProvider);
        if (chatStatusDot != null) chatStatusDot.setVisibility(View.GONE);
        if (chatTitleTv != null) chatTitleTv.setText("New Conversation");
        if (chatSubtitleTv != null) chatSubtitleTv.setVisibility(View.GONE);
        if (chatOverviewDot != null) chatOverviewDot.setVisibility(View.GONE);
        if (projectBarRow != null) projectBarRow.setVisibility(View.GONE);
        syncComposerLabels();
        if (scrollDownBtn != null) scrollDownBtn.setVisibility(View.GONE);
        refreshChatContextBar(0.0, false);
        updateComposerTargetUi();
        restoreDraftForCurrent();

        renderEmptyChatCanvas();
        main.removeCallbacks(pollRunnable);
        main.postDelayed(pollRunnable, 3000L);
    }

    private void openConversation(Models.ConversationItem item) {
        if (item == null || item.id.isEmpty()) return;
        if (inChatScreen && item.id.equals(openConvId) && activeTranscript != null) {
            fetchTranscript(item.id, false);
            return;
        }
        String prevConvId = openConvId;
        saveCurrentDraft();
        unreadFinishedIds.remove(item.id);
        turnSelectMode = false;
        selectedTurnIndices.clear();
        if (turnSelectBar != null) turnSelectBar.setVisibility(View.GONE);
        promptJumpCursor = -1;
        openConvGen++;
        final long myGen = openConvGen;
        inChatScreen = true;
        openConvId = item.id;
        BridgeMonitorService.foregroundConvId = item.id;
        if (!item.id.equals(prevConvId) && !"reply".equals(composerTarget)) {
            composerTarget = "reply";
            prefs.edit().putString("composerTarget", "reply").apply();
        }
        manualModelConvId = "";
        activeTranscript = null;
        lastServerTranscriptRef = null;
        lastRenderedSig = "";
        lastHeaderSig = "";
        lastChecklistSig = "";
        lastQuestionSig = "";
        cachedQuestionView = null;
        lastPermSig = "";
        cachedPermView = null;
        stoppedBannerView = null;
        takeoverBannerView = null;
        loadEarlierView = null;
        localOlderBannerView = null;
        liveWorkingStreamRow = null;
        clearLiveDeltaTarget();
        wasOpenConvRunning = false;
        chatDotShouldPulse = false;
        lastBottomPeekSig = "";
        lastSwarmStripSig = "";
        hydratingLocalOlder = false;
        chatAutoFollowBottom = true;
        olderPagesExhausted = false;
        cachedWorkspaceFiles.clear();
        cachedFilesConvId = "";
        inFlightFilesConvId = "";
        toggleChatFind(false, "");
        if (bottomPeekStrip != null) bottomPeekStrip.setVisibility(View.GONE);
        if (chatSwarmStripScroll != null) chatSwarmStripScroll.setVisibility(View.GONE);
        if (chatLiveDock != null) chatLiveDock.setVisibility(View.GONE);
        if (chatOverviewDot != null) chatOverviewDot.setVisibility(View.GONE);
        if (scrollDownBtn != null) scrollDownBtn.setVisibility(View.GONE);
        olderPrefixItems.clear();
        olderNextCursor = "";
        loadingOlderTurns = false;
        renderedTurnSigs.clear();
        renderedTurnKeys.clear();
        renderedTurnViews.clear();
        oldestUnmountedIdx = -1;
        chunkScheduledGen = -1L;
        checklistExpanded = false;
        expandedActivitySteps.clear();
        expandedExploreGroups.clear();
        expandedInlineBlocks.clear();

        lastConvOpenedAtMs = System.currentTimeMillis();
        final String cmdTargetId = item.id;
        main.postDelayed(() -> {
            if (!destroyed && myGen == openConvGen && cmdTargetId.equals(openConvId)) {
                fetchConversationCommands(cmdTargetId);
            }
        }, 350L);
        ensureSseStream();
        transitionToChat();
        if (item.isCodex() || item.isClaude() || !item.provider.isEmpty()) {
            String p = item.isClaude() ? "claude" : (item.isCodex() ? "codex" : "gemini");
            boolean providerChanged = !p.equals(selectedProvider);
            if (providerChanged) {
                selectedProvider = p;
                prefs.edit().putString("selectedProvider", p).apply();
            }
            if (Models.isModelCompatibleWithProvider(item.activeModel, p) && !item.activeModel.contains("-tiered-")) {
                selectedModelId = item.activeModel;
                selectedModelLabel = formatCatalogOrHumanLabel(p, item.activeModel);
            } else if (providerChanged || !Models.isModelCompatibleWithProvider(selectedModelId, p) || selectedModelId.contains("-tiered-")) {
                applyPreferredModelForProvider(p);
            }
            selectedEffort = !item.effort.isEmpty() ? item.effort : prefs.getString("preferredEffort_" + p, "");
            selectedApprovalMode = !item.approvalMode.isEmpty()
                ? Models.normalizeApprovalMode(item.approvalMode)
                : getProviderApprovalMode(p);
        }
        syncComposerLabels();
        if (projectBarRow != null) projectBarRow.setVisibility(View.GONE);
        if (chatTitleTv != null) chatTitleTv.setText(item.displayTitle());
        updateChatHeaderState(item, null);
        updateComposerTargetUi();
        restoreDraftForCurrent();

        Models.TranscriptPayload warm = api.getCachedTranscriptMemoryOnly(item.id);
        if (warm != null) {
            lastServerTranscriptRef = warm;
            activeTranscript = buildDisplayPayload(warm);
            renderTranscriptUI(activeTranscript, true);
            fetchTranscript(openConvId, false);
        } else {
            chatStreamCol.removeAllViews();
            chatStreamCol.addView(UiWidgets.buildTranscriptSkeleton(this, theme));
            final String targetId = item.id;
            transcriptExec.execute(() -> {
                Models.TranscriptPayload diskWarm = api.getCachedTranscript(targetId);
                if (diskWarm != null) {
                    main.post(() -> {
                        if (destroyed || myGen != openConvGen || !targetId.equals(openConvId) || activeTranscript != null) return;
                        lastServerTranscriptRef = diskWarm;
                        activeTranscript = buildDisplayPayload(diskWarm);
                        renderTranscriptUI(activeTranscript, true);
                    });
                }
            });
            fetchTranscript(openConvId, true);
        }
        main.removeCallbacks(pollRunnable);
        main.postDelayed(pollRunnable, 1400L);
    }

    private void closeChatToHome() {
        saveCurrentDraft();
        openConvGen++;
        inChatScreen = false;
        openConvId = null;
        BridgeMonitorService.foregroundConvId = "";
        manualModelConvId = "";
        activeTranscript = null;
        lastServerTranscriptRef = null;
        lastRenderedSig = "";
        lastHeaderSig = "";
        lastChecklistSig = "";
        lastQuestionSig = "";
        cachedQuestionView = null;
        lastPermSig = "";
        cachedPermView = null;
        stoppedBannerView = null;
        takeoverBannerView = null;
        loadEarlierView = null;
        localOlderBannerView = null;
        liveWorkingStreamRow = null;
        clearLiveDeltaTarget();
        wasOpenConvRunning = false;
        chatDotShouldPulse = false;
        lastBottomPeekSig = "";
        lastSwarmStripSig = "";
        hydratingLocalOlder = false;
        chatAutoFollowBottom = true;
        olderPagesExhausted = false;
        refreshChatContextBar(0.0, false);
        toggleChatFind(false, "");
        if (bottomPeekStrip != null) bottomPeekStrip.setVisibility(View.GONE);
        if (chatSwarmStripScroll != null) chatSwarmStripScroll.setVisibility(View.GONE);
        if (chatLiveDock != null) chatLiveDock.setVisibility(View.GONE);
        olderPrefixItems.clear();
        olderNextCursor = "";
        loadingOlderTurns = false;
        renderedTurnSigs.clear();
        renderedTurnKeys.clear();
        renderedTurnViews.clear();
        oldestUnmountedIdx = -1;
        chunkScheduledGen = -1L;
        hideKeyboard(chatInput);
        if (autocompleteBox != null) autocompleteBox.setVisibility(View.GONE);
        if (giBackdrop != null) {
            boolean anyRunning = false;
            for (Models.ConversationItem c : conversations) {
                if (!c.archived && c.isRunning()) { anyRunning = true; break; }
            }
            giBackdrop.setAgentActive(anyRunning);
        }
        resetSwipeStates();
        transitionToHome();
        applyPreferredModelForProvider(selectedProvider);
        syncComposerLabels();
        sortConversationsList(conversations);
        updateHomeConnState();
        updateFilterStrip();
        renderHomeList();
        ensureSseStream();
        fetchConversations(false);
        main.removeCallbacks(pollRunnable);
        main.postDelayed(pollRunnable, anyHomeConversationActive() ? 1500L : 3500L);
    }

    private void updateChatHeaderState(Models.ConversationItem conv, Models.TranscriptPayload payload) {
        if (conv == null) return;
        String ds = (payload != null && !payload.derivedState.isEmpty()) ? payload.derivedState : conv.derivedState;
        String sl = (payload != null && !payload.statusLabel.isEmpty()) ? payload.statusLabel : conv.statusLabel;
        String sd = (payload != null && !payload.statusDetail.isEmpty()) ? payload.statusDetail : conv.statusDetail;
        boolean waiting = isWaitingDerivedState(ds) || conv.isWaiting();
        boolean stoppingLocal = conv.id != null && stoppingConvIds.contains(conv.id);
        boolean stopping = "stopping".equals(ds) || stoppingLocal || conv.isStopping();
        boolean stopped = "stopped".equals(ds);
        boolean isErr = "error".equals(ds);
        boolean running = !waiting && !stopping && !stopped && !isErr && ("running".equals(ds) || (payload != null && payload.isWorking) || conv.isRunning());
        chatDotShouldPulse = running || waiting || stopping;
        if (!chatDotShouldPulse && chatStatusDot != null) {
            chatStatusDot.setAlpha(1f);
        }
        double ctxPct = (payload != null && payload.context != null) ? payload.context.contextPct : conv.contextPct;
        String activeModelStr = (payload != null && payload.context != null && !payload.context.activeModel.isEmpty())
            ? payload.context.activeModel : conv.activeModel;
        long sinceMs = (payload != null && payload.activeSinceMs > 0L) ? payload.activeSinceMs : conv.activeSinceMs;
        int liveSec = (running && sinceMs > 0L) ? (int) Math.max(0L, (System.currentTimeMillis() - sinceMs) / 1000L) : 0;
        boolean hasBadge = payload != null && (!payload.artifacts.isEmpty() || !payload.filesChanged.isEmpty()
            || !payload.media.isEmpty() || !payload.subagents.isEmpty() || !payload.backgroundTasks.isEmpty());

        if (giBackdrop != null && inChatScreen) {
            giBackdrop.setAgentActive(running);
        }
        String apprNorm = conv.approvalMode != null && !conv.approvalMode.isEmpty()
            ? Models.normalizeApprovalMode(conv.approvalMode) : "";
        String hSig = conv.provider + "|" + conv.source + "|" + activeModelStr + "|" + conv.effort + "|" + apprNorm + "|" + ds + "|" + sl + "|" + sd + "|" + (running ? liveSec : 0) + "|" + stopping + "|" + Math.round(ctxPct) + "|" + hasBadge;
        if (hSig.equals(lastHeaderSig)) {
            refreshLiveStatusUi(conv, payload);
            renderBottomLiveAndQueue(conv, payload);
            return;
        }
        lastHeaderSig = hSig;

        if (chatStatusDot != null) {
            chatStatusDot.setVisibility((running || waiting || stopping || stopped || isErr) ? View.VISIBLE : View.GONE);
            int c;
            if (waiting) {
                c = "waiting_permission".equals(ds) ? theme.AMBER : theme.BLUE_TEXT;
            } else if (stopping) {
                c = theme.AMBER;
            } else if (isErr) {
                c = theme.RED;
            } else if (running) {
                c = theme.GREEN;
            } else {
                c = theme.STOPPED;
            }
            if (chatStatusHalo == null) {
                chatStatusHalo = new Theme.HaloDotDrawable(c, chatDotShouldPulse);
                chatStatusDot.setBackground(chatStatusHalo);
            } else {
                chatStatusHalo.setDotColor(c, chatDotShouldPulse);
            }
            chatStatusDot.setAlpha(1f);
        }
        if (chatSubtitleTv != null) {
            SpannableStringBuilder ssb = new SpannableStringBuilder();
            String statusText = "";
            int statusCol = theme.MUTED;
            if (waiting) {
                statusText = !sl.isEmpty() ? sl : ("waiting_permission".equals(ds) ? "Approval needed" : "Needs input");
                statusCol = "waiting_permission".equals(ds) ? theme.AMBER : theme.BLUE_TEXT;
            } else if (stopping) {
                statusText = "Stopping\u2026";
                statusCol = theme.AMBER;
            } else if (isErr) {
                statusText = !sl.isEmpty() ? sl : "Error";
                statusCol = theme.RED;
            } else if (running) {
                statusText = liveSec > 0 ? ("Working " + Models.formatDuration(liveSec)) : "Working";
                statusCol = theme.GREEN;
            } else if (stopped) {
                statusText = "Stopped";
                statusCol = theme.STOPPED;
            }
            if (!statusText.isEmpty()) {
                int st = ssb.length();
                ssb.append(statusText);
                ssb.setSpan(new ForegroundColorSpan(statusCol), st, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            String modelName = (activeModelStr != null && !activeModelStr.isEmpty())
                ? Models.formatModelHuman(activeModelStr)
                : (conv.isCodex() ? "Codex" : (conv.isClaude() ? "Claude" : "Gemini"));
            if (!modelName.isEmpty()) {
                if (ssb.length() > 0) ssb.append(" \u00b7 ");
                ssb.append(modelName);
            }
            if (ctxPct > 0) {
                if (ssb.length() > 0) ssb.append(" \u00b7 ");
                ssb.append(String.format(Locale.US, "%.0f%% ctx", ctxPct));
            }
            if ("yolo".equals(apprNorm)) {
                if (ssb.length() > 0) ssb.append(" \u00b7 ");
                int ySt = ssb.length();
                ssb.append("YOLO");
                ssb.setSpan(new ForegroundColorSpan(theme.AMBER), ySt, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (ssb.length() > 0) {
                chatSubtitleTv.setVisibility(View.VISIBLE);
                chatSubtitleTv.setTextColor(theme.MUTED);
                chatSubtitleTv.setText(ssb);
            } else {
                chatSubtitleTv.setVisibility(View.GONE);
            }
            refreshChatContextBar(ctxPct, running);
        }
        if (chatOverviewDot != null && payload != null) {
            chatOverviewDot.setVisibility(hasBadge ? View.VISIBLE : View.GONE);
        }
        updateChatLiveDockData(running, payload != null ? payload.latestFocus : "", sinceMs);
        refreshLiveStatusUi(conv, payload);
        renderBottomLiveAndQueue(conv, payload);
    }

    private void updateChatLiveDockData(boolean running, String focus, long sinceMs) {
        if (chatLiveDock == null) return;
        if (!running) {
            chatLiveDock.setVisibility(View.GONE);
            return;
        }
        if (chatLiveDockTitle != null) {
            String f = (focus != null && !focus.trim().isEmpty()) ? focus.trim() : "Working";
            chatLiveDockTitle.setText(f);
        }
        if (chatLiveDockTime != null) {
            if (sinceMs > 0L) {
                int sec = (int) Math.max(0L, (System.currentTimeMillis() - sinceMs) / 1000L);
                chatLiveDockTime.setText(Models.formatDuration(sec));
                chatLiveDockTime.setTag("live_dur:" + sinceMs);
                chatLiveDockTime.setVisibility(View.VISIBLE);
            } else {
                chatLiveDockTime.setText("");
                chatLiveDockTime.setTag(null);
                chatLiveDockTime.setVisibility(View.GONE);
            }
        }
        updateChatLiveDockVisibility(chatDistanceFromBottomPx());
    }

    private void updateChatLiveDockVisibility(int distFromBottomPx) {
        if (chatLiveDock == null) return;
        boolean shouldShow = inChatScreen && openConvId != null && wasOpenConvRunning && distFromBottomPx > dp(160);
        if (shouldShow && chatLiveDock.getVisibility() != View.VISIBLE) {
            FlipAnimator.popShow(chatLiveDock, -dp(8));
        } else if (!shouldShow && chatLiveDock.getVisibility() == View.VISIBLE) {
            FlipAnimator.popHide(chatLiveDock, -dp(8));
        }
    }

    private void refreshLiveStatusUi(Models.ConversationItem conv, Models.TranscriptPayload payload) {
        updateComposerSendVisual();
    }

    private void renderBottomLiveAndQueue(final Models.ConversationItem conv, final Models.TranscriptPayload payload) {
        renderChatSwarmStrip(conv, payload);
        renderBottomPeekStrip(conv, payload);
    }

    private void renderChatSwarmStrip(final Models.ConversationItem conv, final Models.TranscriptPayload payload) {
        if (chatSwarmStripScroll == null || chatSwarmStripCol == null) return;
        final String convId = conv != null ? conv.id : openConvId;
        if (convId == null || payload == null) {
            lastSwarmStripSig = "";
            chatSwarmStripScroll.setVisibility(View.GONE);
            chatSwarmStripCol.removeAllViews();
            return;
        }
        List<Models.SubagentItem> liveSubs = new ArrayList<>();
        if (payload.subagents != null) {
            for (Models.SubagentItem sa : payload.subagents) {
                if (sa != null && "running".equalsIgnoreCase(sa.derivedState)) liveSubs.add(sa);
            }
        }
        List<Models.BgTaskItem> liveTasks = new ArrayList<>();
        if (payload.backgroundTasks != null) {
            for (Models.BgTaskItem bt : payload.backgroundTasks) {
                if (bt != null && ("RUNNING".equalsIgnoreCase(bt.status) || "DAEMON".equalsIgnoreCase(bt.status))) {
                    liveTasks.add(bt);
                }
            }
        }
        if (liveSubs.isEmpty() && liveTasks.isEmpty()) {
            if (!lastSwarmStripSig.isEmpty()) {
                lastSwarmStripSig = "";
                chatSwarmStripScroll.setVisibility(View.GONE);
                chatSwarmStripCol.removeAllViews();
            }
            return;
        }
        StringBuilder sig = new StringBuilder();
        for (Models.SubagentItem sa : liveSubs) {
            sig.append("S:").append(sa.id).append(':').append(sa.role).append(':').append(sa.startedMs).append(';');
        }
        for (Models.BgTaskItem bt : liveTasks) {
            sig.append("B:").append(bt.taskId).append(':').append(bt.status).append(':').append(bt.summary).append(';');
        }
        String nextSig = sig.toString();
        if (nextSig.equals(lastSwarmStripSig)) return;
        lastSwarmStripSig = nextSig;

        chatSwarmStripCol.removeAllViews();
        for (final Models.SubagentItem sa : liveSubs) {
            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(dp(10), dp(6), dp(11), dp(6));
            pill.setBackground(Theme.hoverBorderedBg(theme.GREEN_BG, theme.SURFACE_HOVER,
                Theme.withAlpha(theme.GREEN, 110), Math.max(1, dp(1)), dp(99)));
            pill.setClickable(true);
            Spring.attachPressSpring(pill, 0.94f);
            pill.setOnClickListener(v -> {
                haptics.tick(v);
                sheets.showSubagentSheet(convId, sa);
            });
            View dot = new View(this);
            dot.setBackground(Theme.circle(theme.GREEN, Color.TRANSPARENT, 0));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(5), dp(5));
            dLp.rightMargin = dp(6);
            pill.addView(dot, dLp);
            String label = (sa.role != null && !sa.role.isEmpty()) ? sa.role : (!sa.typeName.isEmpty() ? sa.typeName : "Subagent");
            TextView rTv = UiWidgets.text(this, label, 11.5f, theme.INK, true);
            rTv.setSingleLine(true);
            rTv.setMaxWidth(dp(135));
            rTv.setEllipsize(TextUtils.TruncateAt.END);
            pill.addView(rTv);
            if (sa.startedMs > 0L) {
                int sec = (int) Math.max(0L, (System.currentTimeMillis() - sa.startedMs) / 1000L);
                TextView tTv = UiWidgets.text(this, " \u00b7 " + Models.formatDuration(sec), 11f, theme.GREEN, true);
                tTv.setFontFeatureSettings("tnum");
                tTv.setTag("live_dot_dur:" + sa.startedMs);
                pill.addView(tTv);
            }
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = dp(6);
            chatSwarmStripCol.addView(pill, pLp);
        }
        for (final Models.BgTaskItem bt : liveTasks) {
            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(dp(10), dp(6), dp(11), dp(6));
            pill.setBackground(Theme.hoverBorderedBg(theme.SURFACE, theme.SURFACE_HOVER,
                theme.BORDER, Math.max(1, dp(1)), dp(99)));
            pill.setClickable(true);
            Spring.attachPressSpring(pill, 0.94f);
            final String tTitle = (bt.summary != null && !bt.summary.isEmpty()) ? bt.summary : bt.commandLine;
            pill.setOnClickListener(v -> {
                haptics.tick(v);
                if (bt.taskId != null && !bt.taskId.isEmpty()) {
                    sheets.showLiveLogDrawerSheet(convId, bt.taskId, tTitle);
                } else {
                    sheets.showOverviewPanel(payload);
                }
            });
            ImageView tIc = new ImageView(this);
            tIc.setImageDrawable(new AgIcons("terminal", theme.GREEN).size(dp(12)));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(12), dp(12));
            iLp.rightMargin = dp(6);
            pill.addView(tIc, iLp);
            TextView rTv = UiWidgets.text(this, tTitle != null && !tTitle.isEmpty() ? tTitle : "Background task", 11.5f, theme.INK, true);
            rTv.setSingleLine(true);
            rTv.setMaxWidth(dp(150));
            rTv.setEllipsize(TextUtils.TruncateAt.END);
            pill.addView(rTv);
            if (bt.startedMs > 0L) {
                int sec = (int) Math.max(0L, (System.currentTimeMillis() - bt.startedMs) / 1000L);
                TextView tTv = UiWidgets.text(this, " \u00b7 " + Models.formatDuration(sec), 11f, theme.GREEN, true);
                tTv.setFontFeatureSettings("tnum");
                tTv.setTag("live_dot_dur:" + bt.startedMs);
                pill.addView(tTv);
            }
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = dp(6);
            chatSwarmStripCol.addView(pill, pLp);
        }
        chatSwarmStripScroll.setVisibility(View.VISIBLE);
    }

    private void renderBottomPeekStrip(final Models.ConversationItem conv, final Models.TranscriptPayload payload) {
        if (bottomPeekStrip == null) return;
        final String convId = conv != null ? conv.id : openConvId;
        final List<Models.StepItem> steps = (payload != null && payload.activeSteps != null)
            ? payload.activeSteps : Collections.emptyList();
        final Models.QueueState qs = (payload != null && payload.queue != null)
            ? payload.queue : new Models.QueueState();
        boolean hasTasks = !steps.isEmpty();
        boolean hasQueue = !qs.items.isEmpty();
        if (convId == null || (!hasTasks && !hasQueue)) {
            lastBottomPeekSig = "";
            bottomPeekStrip.setVisibility(View.GONE);
            bottomPeekStrip.removeAllViews();
            updateComposerTargetUi();
            updateComposerSendVisual();
            return;
        }

        int doneCnt = 0;
        String curTaskTitle = "";
        for (Models.StepItem s : steps) {
            if ("done".equals(s.status)) doneCnt++;
            else if ("in_progress".equals(s.status) && curTaskTitle.isEmpty()) curTaskTitle = s.title;
        }
        if (curTaskTitle.isEmpty() && !steps.isEmpty()) {
            for (Models.StepItem s : steps) {
                if (!"done".equals(s.status)) { curTaskTitle = s.title; break; }
            }
            if (curTaskTitle.isEmpty()) curTaskTitle = steps.get(steps.size() - 1).title;
        }

        boolean supportsSteerNow = conv != null && conv.isCodex() && conv.isRunning();
        StringBuilder sig = new StringBuilder();
        sig.append(convId).append('|').append(doneCnt).append('/').append(steps.size())
           .append('|').append(curTaskTitle).append('|').append(supportsSteerNow)
           .append('|').append(qs.paused).append('|').append(qs.items.size());
        for (Models.StepItem s : steps) {
            sig.append(';').append(s.status).append(':').append(s.title != null ? s.title.hashCode() : 0);
        }
        for (Models.QueuedMessage qm : qs.items) {
            sig.append('#').append(qm.id).append(':').append(qm.text != null ? qm.text.hashCode() : 0);
        }
        String nextSig = sig.toString();
        if (nextSig.equals(lastBottomPeekSig)) {
            updateComposerTargetUi();
            updateComposerSendVisual();
            return;
        }
        lastBottomPeekSig = nextSig;

        bottomPeekStrip.removeAllViews();
        bottomPeekStrip.setVisibility(View.VISIBLE);

        // Single clean line summarizing active checklist & queued messages
        String icName = hasQueue ? "clock" : (doneCnt == steps.size() ? "check_circle" : "workflow");
        int icCol = (hasQueue && qs.paused) ? theme.AMBER
            : (hasQueue ? theme.BLUE_TEXT : (doneCnt == steps.size() ? theme.GREEN : theme.BLUE_TEXT));
        ImageView leadIc = new ImageView(this);
        leadIc.setImageDrawable(new AgIcons(icName, icCol).size(dp(14)));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lLp.rightMargin = dp(8);
        bottomPeekStrip.addView(leadIc, lLp);

        StringBuilder line = new StringBuilder();
        if (hasTasks) {
            line.append(doneCnt).append('/').append(steps.size());
            if (!curTaskTitle.isEmpty()) line.append(" \u00b7 ").append(curTaskTitle);
        }
        if (hasQueue) {
            if (line.length() > 0) line.append("  \u00b7  ");
            line.append(qs.paused ? ("Queue paused (" + qs.items.size() + ")")
                : (qs.items.size() == 1 ? ("1 queued: " + qs.items.get(0).text) : (qs.items.size() + " queued")));
        }
        TextView summaryTv = UiWidgets.text(this, line.toString(), 12.2f, theme.INK, false);
        summaryTv.setFontFeatureSettings("tnum");
        summaryTv.setSingleLine(true);
        summaryTv.setEllipsize(TextUtils.TruncateAt.END);
        bottomPeekStrip.addView(summaryTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(this);
        chev.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(dp(13)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(13), dp(13));
        cLp.leftMargin = dp(6);
        bottomPeekStrip.addView(chev, cLp);

        bottomPeekStrip.setOnClickListener(v -> {
            haptics.tick(v);
            Models.TranscriptPayload curP = activeTranscript;
            Models.ConversationItem curC = curP != null ? curP.conversation : conv;
            List<Models.StepItem> curSteps = (curP != null && curP.activeSteps != null) ? curP.activeSteps : steps;
            Models.QueueState curQs = (curP != null && curP.queue != null) ? curP.queue : qs;
            boolean curSteer = curC != null && curC.isCodex() && curC.isRunning();
            sheets.showTasksAndQueueSheet(curSteps, curQs, curSteer, new SheetsController.QueueSheetCallback() {
                @Override public void onTogglePause(boolean paused) { toggleQueuePaused(convId, paused); }
                @Override public void onClearAll() { clearQueueForConv(convId); }
                @Override public void onUpdateText(String qid, String newText) { updateQueuedText(convId, qid, newText); }
                @Override public void onMoveUp(String qid) { moveQueuedItemUp(convId, qid); }
                @Override public void onSendNow(String qid, String mode) { sendQueuedNow(convId, qid, mode, null); }
                @Override public void onSendNow(String qid, String mode, String editedText) { sendQueuedNow(convId, qid, mode, editedText); }
                @Override public void onRemove(String qid) { removeQueuedItem(convId, qid); }
            });
        });

        updateComposerTargetUi();
        updateComposerSendVisual();
    }

    private void toggleChatFind(boolean show, String initialQuery) {
        if (chatFindBar == null || chatFindInput == null) return;
        if (show) {
            chatFindBar.setVisibility(View.VISIBLE);
            if (initialQuery != null && !initialQuery.isEmpty()) {
                chatFindInput.setText(initialQuery);
                chatFindInput.setSelection(initialQuery.length());
            } else {
                chatFindInput.post(() -> {
                    if (chatFindInput != null && chatFindBar != null && chatFindBar.getVisibility() == View.VISIBLE) {
                        chatFindInput.requestFocus();
                        showKeyboard(chatFindInput);
                    }
                });
                performChatFind(chatFindInput.getText().toString());
            }
        } else {
            chatFindQuery = "";
            chatFindMatchIndices.clear();
            chatFindCursor = 0;
            chatFindInput.setText("");
            if (chatFindCountTv != null) chatFindCountTv.setText("");
            hideKeyboard(chatFindInput);
            chatFindBar.setVisibility(View.GONE);
        }
        if (chatTopChrome != null) chatTopChrome.post(this::syncChatScrollPadding);
    }

    private void performChatFind(String rawQuery) {
        chatFindQuery = rawQuery != null ? rawQuery.trim() : "";
        chatFindMatchIndices.clear();
        chatFindCursor = 0;
        if (activeTranscript == null || chatFindQuery.isEmpty()) {
            if (chatFindCountTv != null) chatFindCountTv.setText("");
            return;
        }
        String needle = chatFindQuery.toLowerCase(Locale.US);
        for (int i = 0; i < activeTranscript.items.size(); i++) {
            Models.TimelineItem it = activeTranscript.items.get(i);
            boolean hit = it.text != null && it.text.toLowerCase(Locale.US).contains(needle);
            if (!hit && it.activity != null) {
                for (String th : it.activity.thoughts) {
                    if (th != null && th.toLowerCase(Locale.US).contains(needle)) { hit = true; break; }
                }
                if (!hit) {
                    for (Models.ToolCallItem step : it.activity.steps) {
                        if ((step.summary != null && step.summary.toLowerCase(Locale.US).contains(needle))
                                || (step.output != null && step.output.toLowerCase(Locale.US).contains(needle))) {
                            hit = true;
                            break;
                        }
                    }
                }
            }
            if (hit) chatFindMatchIndices.add(i);
        }
        if (chatFindMatchIndices.isEmpty()) {
            if (chatFindCountTv != null) chatFindCountTv.setText("0/0");
            return;
        }
        chatFindCursor = chatFindMatchIndices.size() - 1;
        scrollToChatFindMatch();
    }

    private void jumpChatFind(int delta) {
        if (chatFindMatchIndices.isEmpty()) return;
        chatFindCursor = (chatFindCursor + delta + chatFindMatchIndices.size()) % chatFindMatchIndices.size();
        scrollToChatFindMatch();
    }

    private void scrollToChatFindMatch() {
        if (chatFindMatchIndices.isEmpty()) return;
        if (chatFindCountTv != null) {
            chatFindCountTv.setText((chatFindCursor + 1) + "/" + chatFindMatchIndices.size());
        }
        int itemIdx = chatFindMatchIndices.get(chatFindCursor);
        jumpToTurnItemIndex(itemIdx);
    }

    private void jumpToTurnItemIndex(final int targetIdx) {
        if (activeTranscript == null || chatScroll == null || targetIdx < 0 || targetIdx >= activeTranscript.items.size()) return;
        if (targetIdx < renderedTurnViews.size() && renderedTurnViews.get(targetIdx) != null) {
            View v = renderedTurnViews.get(targetIdx);
            if (v.getParent() != null) {
                chatAutoFollowBottom = false;
                chatScroll.smoothScrollTo(0, Math.max(0, v.getTop() - dp(16)));
                return;
            }
        }
        if (oldestUnmountedIdx >= targetIdx && openConvId != null) {
            int needed = (oldestUnmountedIdx - targetIdx) + 1;
            hydrateOlderTurnsBatch(openConvId, openConvGen, needed, () -> {
                if (targetIdx < renderedTurnViews.size() && renderedTurnViews.get(targetIdx) != null && chatScroll != null) {
                    chatAutoFollowBottom = false;
                    chatScroll.smoothScrollTo(0, Math.max(0, renderedTurnViews.get(targetIdx).getTop() - dp(16)));
                }
            });
        }
    }

    private void renderEmptyChatCanvas() {
        if (chatStreamCol == null) return;
        chatStreamCol.removeAllViews();

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        center.setClipChildren(false);
        center.setPadding(dp(12), dp(62), dp(12), dp(24));

        ImageView mark = new ImageView(this);
        mark.setImageDrawable(new AgIcons("brand", theme.FAINT).size(dp(34)));
        center.addView(mark, new LinearLayout.LayoutParams(dp(34), dp(34)));

        String wsTitle;
        if (selectedWorkspace != null && !selectedWorkspace.trim().isEmpty()) {
            String cleanWs = selectedWorkspace.trim().replace('\\', '/').replaceAll("/+$", "");
            int sl = cleanWs.lastIndexOf('/');
            wsTitle = sl >= 0 ? cleanWs.substring(sl + 1) : cleanWs;
        } else if (selectedProject != null && !selectedProject.trim().isEmpty()
                && !"outside-of-project".equalsIgnoreCase(selectedProject.trim())) {
            wsTitle = selectedProject.trim();
        } else {
            wsTitle = "Default Scratch";
        }
        TextView hi = UiWidgets.boldText(this, wsTitle, 20f, theme.INK);
        Typography.styleDisplay(hi);
        hi.setSingleLine(true);
        hi.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = dp(12);
        hLp.bottomMargin = dp(16);
        center.addView(hi, hLp);

        // Clean 1-tap Provider Selector (Gemini / Codex / Claude)
        LinearLayout provRow = new LinearLayout(this);
        provRow.setOrientation(LinearLayout.HORIZONTAL);
        provRow.setGravity(Gravity.CENTER);
        String[][] provs = {
            {"gemini", "Gemini"}, {"codex", "Codex"}, {"claude", "Claude"}
        };
        for (int i = 0; i < provs.length; i++) {
            final String pKey = provs[i][0];
            final String pName = provs[i][1];
            boolean sel = pKey.equalsIgnoreCase(selectedProvider);
            int pCol = "codex".equals(pKey) ? theme.GREEN : ("claude".equals(pKey) ? theme.AMBER : theme.BLUE_TEXT);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(13), dp(8), dp(14), dp(8));
            chip.setBackground(sel
                ? GlassSurfaceDrawable.pill(this, theme, 99, true)
                : GlassSurfaceDrawable.pill(this, theme, 99, false));
            chip.setClickable(true);
            Spring.attachPressSpring(chip, 0.94f);
            chip.setOnClickListener(v -> {
                haptics.tick(v);
                setSelectedProvider(pKey);
                renderEmptyChatCanvas();
            });
            ImageView pIc = new ImageView(this);
            pIc.setImageDrawable(new AgIcons(pKey, sel ? pCol : theme.FAINT).size(dp(13)));
            chip.addView(pIc, new LinearLayout.LayoutParams(dp(13), dp(13)));
            TextView pTv = UiWidgets.text(this, pName, 12.5f, sel ? theme.INK : theme.MUTED, sel);
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ptLp.leftMargin = dp(6);
            chip.addView(pTv, ptLp);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cLp.leftMargin = dp(8);
            provRow.addView(chip, cLp);
        }
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prLp.bottomMargin = dp(22);
        center.addView(provRow, prLp);

        // Clean Liquid Glass Session Configuration Card
        LinearLayout cfgCard = new LinearLayout(this);
        cfgCard.setOrientation(LinearLayout.VERTICAL);
        cfgCard.setBackground(GlassSurfaceDrawable.floatingComposer(this, theme, 16, false));
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cfgCard.setLayoutParams(ccLp);

        cfgCard.addView(buildEmptySessionRow("folder", "Workspace",
            (selectedWorkspace != null && !selectedWorkspace.isEmpty()) ? selectedWorkspace : "Default Scratch",
            theme.MUTED, v -> { haptics.tick(v); sheets.showWorkspacePickerSheet(false); }));
        cfgCard.addView(UiWidgets.hairline(this, theme, 12));

        String mDisp = (selectedModelLabel != null && !selectedModelLabel.isEmpty())
            ? selectedModelLabel : Models.formatModelHuman(selectedModelId);
        if (selectedEffort != null && !selectedEffort.isEmpty()) mDisp += " \u00b7 " + selectedEffort;
        cfgCard.addView(buildEmptySessionRow("sliders", "Model", mDisp, theme.INK, v -> {
            haptics.tick(v);
            sheets.showModelPicker(false);
        }));
        cfgCard.addView(UiWidgets.hairline(this, theme, 12));

        String apprNorm = Models.normalizeApprovalMode(selectedApprovalMode);
        String permVal = Models.approvalModeHumanLabel(apprNorm);
        if ("gemini".equalsIgnoreCase(selectedProvider)) {
            permVal += "acp".equalsIgnoreCase(chatEngine) ? " (ACP)" : " (Desktop)";
        }
        cfgCard.addView(buildEmptySessionRow("yolo".equals(apprNorm) ? "bolt" : "lock", "Permissions",
            permVal, "yolo".equals(apprNorm) ? theme.AMBER : theme.MUTED, v -> {
                haptics.tick(v);
                sheets.showModelPicker(false);
            }));

        center.addView(cfgCard);
        chatStreamCol.addView(center);
    }

    private View buildEmptySessionRow(String icon, String label, String value, int valueColor, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(11), dp(12), dp(11));
        row.setBackground(Theme.hoverBg(Color.TRANSPARENT, theme.SURFACE_HOVER, dp(10)));
        row.setClickable(true);
        Spring.attachPressSpring(row, 0.985f);
        row.setOnClickListener(onClick);

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new AgIcons(icon, theme.FAINT).size(dp(14)));
        row.addView(iv, new LinearLayout.LayoutParams(dp(14), dp(14)));

        TextView lTv = UiWidgets.text(this, label, 12.5f, theme.MUTED, false);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.leftMargin = dp(9);
        lLp.rightMargin = dp(10);
        row.addView(lTv, lLp);

        TextView vTv = UiWidgets.text(this, value, 12.5f, valueColor, true);
        vTv.setGravity(Gravity.END);
        vTv.setSingleLine(true);
        vTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(vTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView ch = new ImageView(this);
        ch.setImageDrawable(new AgIcons("chevron_right", theme.FAINT).size(dp(13)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(13), dp(13));
        cLp.leftMargin = dp(6);
        row.addView(ch, cLp);
        return row;
    }

    private void renderChecklistStrip(Models.TranscriptPayload payload) {
        // Unified into renderBottomPeekStrip(conv, payload)
    }

    private void renderTranscriptUI(final Models.TranscriptPayload payload, boolean scrollOnInitial) {
        renderTranscriptUI(payload, scrollOnInitial, true);
    }

    private void renderTranscriptUI(final Models.TranscriptPayload payload, boolean scrollOnInitial, boolean allowAutoScroll) {
        if (payload == null || chatStreamCol == null) return;
        final Models.ConversationItem conv = payload.conversation;
        final String convId = conv != null ? conv.id : (openConvId != null ? openConvId : "");
        if (conv != null) {
            if (chatTitleTv != null) chatTitleTv.setText(conv.displayTitle());
            updateChatHeaderState(conv, payload);
        }
        renderChecklistStrip(payload);
        renderBottomLiveAndQueue(conv, payload);

        boolean isWaitingState = isWaitingDerivedState(payload.derivedState);
        if (!isWaitingState && !convId.isEmpty()) {
            lastQuestionAnswerByConvId.remove(convId);
        }
        boolean isWorkingNow = !isNonWorkingDerivedState(payload.derivedState)
            && ("running".equals(payload.derivedState) || payload.isWorking
            || (conv != null && conv.isRunning()));
        wasOpenConvRunning = isWorkingNow;

        // Filter out already-resolved permission cards until server catches up, and prune stale resolved IDs
        List<Models.PermissionRequestItem> visiblePerms = new ArrayList<>();
        if (payload.pendingPermissions != null && !payload.pendingPermissions.isEmpty()) {
            Set<String> serverPermIds = new HashSet<>();
            for (Models.PermissionRequestItem pr : payload.pendingPermissions) {
                if (pr != null && pr.requestId != null) {
                    serverPermIds.add(pr.requestId);
                    if (!resolvedPermIds.contains(pr.requestId)) {
                        visiblePerms.add(pr);
                    }
                }
            }
            resolvedPermIds.retainAll(serverPermIds);
        } else if (!resolvedPermIds.isEmpty()) {
            resolvedPermIds.clear();
        }

        int itemCnt = payload.items.size();
        StringBuilder itemsSigSb = new StringBuilder();
        for (int tiIdx = 0; tiIdx < itemCnt; tiIdx++) {
            Models.TimelineItem ti = payload.items.get(tiIdx);
            int stepCnt = ti.activity != null ? ti.activity.steps.size() : 0;
            int thoughtCnt = ti.activity != null ? ti.activity.thoughts.size() : 0;
            int evCnt = ti.activity != null ? ti.activity.events.size() : 0;
            int lastThHash = (thoughtCnt > 0 && ti.activity.thoughts.get(thoughtCnt - 1) != null)
                ? ti.activity.thoughts.get(thoughtCnt - 1).hashCode() : 0;
            itemsSigSb.append('|').append(ti.kind).append(':').append(ti.stepIndex)
                .append(':').append(ti.isLive).append(':').append(ti.wasStopped)
                .append(':').append(ti.text != null ? (ti.text.length() + ":" + ti.text.hashCode()) : "0")
                .append(':').append(ti.filesChanged.size()).append(':').append(ti.artifacts.size())
                .append(':').append(ti.media.size()).append(':').append(ti.turnInputTokens)
                .append(':').append(ti.turnOutputTokens)
                .append(':').append(thoughtCnt).append(':').append(lastThHash)
                .append(':').append(evCnt).append(':').append(stepCnt)
                .append(':').append(ti.activity != null ? ti.activity.durationSec : 0);
            if (ti.activity != null) {
                for (Models.ToolCallItem st : ti.activity.steps) {
                    itemsSigSb.append(';').append(st.status).append(':').append(st.logMtimeMs)
                        .append(':').append(st.exitCode != null ? st.exitCode : -999)
                        .append(':').append(st.lastOutputLine != null ? st.lastOutputLine.hashCode() : 0)
                        .append(':').append(st.output != null ? st.output.hashCode() : 0);
                }
            }
        }
        StringBuilder permSigSb = new StringBuilder();
        for (Models.PermissionRequestItem pr : visiblePerms) {
            permSigSb.append(pr.requestId).append(':').append(pr.kind).append(',');
        }
        int liveAgentCount = 0;
        StringBuilder subSigSb = new StringBuilder();
        for (Models.SubagentItem sa : payload.subagents) {
            if ("running".equalsIgnoreCase(sa.derivedState)) liveAgentCount++;
            subSigSb.append(sa.id).append(':').append(sa.derivedState).append(':').append(sa.stepCount)
                .append(':').append(sa.recentSteps.size())
                .append(':').append(sa.focus.hashCode()).append(':').append(sa.activeTool.hashCode())
                .append(':').append(sa.replySnippet.hashCode()).append(',');
        }
        int liveBgCount = 0;
        long newestBgLogMtimeMs = 0L;
        StringBuilder bgSigSb = new StringBuilder();
        for (Models.BgTaskItem bt : payload.backgroundTasks) {
            boolean bgLive = "RUNNING".equalsIgnoreCase(bt.status) || "DAEMON".equalsIgnoreCase(bt.status) || bt.isDaemon;
            if (bgLive) {
                liveBgCount++;
                if (bt.logMtimeMs > newestBgLogMtimeMs) newestBgLogMtimeMs = bt.logMtimeMs;
            }
            bgSigSb.append(bt.taskId).append(':').append(bt.status).append(':').append(bt.logMtimeMs)
                .append(':').append(bt.exitCode != null ? bt.exitCode : -999).append(',');
        }
        StringBuilder sig = new StringBuilder();
        sig.append(convId).append('|').append(payload.totalSteps).append('|')
           .append(itemCnt).append('|').append(isWorkingNow).append('|')
           .append(payload.derivedState).append('|')
           .append(payload.statusDetail).append('|')
           .append(payload.latestFocus).append('|')
           .append(payload.activeSinceMs).append('|')
           .append(olderPagesExhausted).append('|').append(olderNextCursor).append('|')
           .append(itemsSigSb).append('|')
           .append(payload.context != null ? payload.context.totalDurationSec : 0).append('|')
           .append(bgSigSb).append('|')
           .append(permSigSb).append('|').append(resolvedPermIds.size()).append('|')
           .append(answeredQuestionSigs.size()).append('|')
           .append(lastQuestionAnswerByConvId.containsKey(convId) ? 1 : 0).append('|')
           .append(payload.media.size()).append('|')
           .append(payload.artifacts.size()).append('|')
           .append(subSigSb).append('|')
           .append(payload.queue != null ? payload.queue.items.size() : 0).append('|')
           .append(turnSelectMode).append('|').append(selectedTurnIndices.size()).append('|')
           .append(showThinking).append('|')
           .append(showTools).append('|')
           .append(fullProgressMode).append('|')
           .append(expandedActivitySteps.toString()).append('|')
           .append(expandedExploreGroups.toString()).append('|')
           .append(expandedInlineBlocks.toString());
        String newSig = sig.toString();
        if (newSig.equals(lastRenderedSig)) return;

        boolean wasNearBottom = true;
        if (chatScroll != null && !scrollOnInitial) {
            wasNearBottom = chatDistanceFromBottomPx() < dp(180);
        }
        lastRenderedSig = newSig;

        if (payload.items.isEmpty()) {
            renderedTurnSigs.clear();
            renderedTurnKeys.clear();
            renderedTurnViews.clear();
            oldestUnmountedIdx = -1;
            chunkScheduledGen = -1L;
            lastQuestionSig = "";
            cachedQuestionView = null;
            lastPermSig = "";
            cachedPermView = null;
            stoppedBannerView = null;
            takeoverBannerView = null;
            loadEarlierView = null;
            liveWorkingStreamRow = null;
            chatStreamCol.removeAllViews();
            if (isWorkingNow) {
                long sinceMs = payload.activeSinceMs > 0L ? payload.activeSinceMs : (conv != null ? conv.activeSinceMs : 0L);
                liveWorkingStreamRow = UiWidgets.buildTurnLiveIndicator(this, theme,
                    "Working", payload.latestFocus, sinceMs, liveAgentCount, liveBgCount, newestBgLogMtimeMs,
                    () -> sheets.showOverviewPanel(payload));
                FlipAnimator.tag(liveWorkingStreamRow, "banner:live");
                chatStreamCol.addView(liveWorkingStreamRow);
            } else {
                chatStreamCol.addView(UiWidgets.text(this, "Waiting for agent response\u2026", 13.5f, theme.FAINT, false));
            }
            return;
        }

        // Remove non-interactive trailing banners temporarily; keep unchanged interactive cards attached to preserve focus/IME
        if (loadEarlierView != null && loadEarlierView.getParent() == chatStreamCol) {
            chatStreamCol.removeView(loadEarlierView);
        }
        if (stoppedBannerView != null && stoppedBannerView.getParent() == chatStreamCol) {
            chatStreamCol.removeView(stoppedBannerView);
        }
        if (takeoverBannerView != null && takeoverBannerView.getParent() == chatStreamCol) {
            chatStreamCol.removeView(takeoverBannerView);
        }
        if (liveWorkingStreamRow != null && liveWorkingStreamRow.getParent() == chatStreamCol) {
            chatStreamCol.removeView(liveWorkingStreamRow);
        }
        liveWorkingStreamRow = null;
        String cursorToLoad = !olderNextCursor.isEmpty() ? olderNextCursor : payload.nextCursor;
        boolean showOlderBtn = !olderPagesExhausted && !cursorToLoad.isEmpty()
            && (payload.hasMoreOlder || !olderNextCursor.isEmpty());
        if (showOlderBtn) {
            final String curTok = cursorToLoad;
            loadEarlierView = UiWidgets.buildLoadEarlierPill(this, theme, v -> loadOlderTranscriptPage(convId, curTok));
            FlipAnimator.tag(loadEarlierView, "banner:older");
            if (loadEarlierView instanceof TextView && loadingOlderTurns) {
                ((TextView) loadEarlierView).setText("Loading earlier turns\u2026");
            }
            chatStreamCol.addView(loadEarlierView, 0);
        } else {
            loadEarlierView = null;
        }
        if (renderedTurnViews.isEmpty() && chatStreamCol.getChildCount() > (loadEarlierView != null ? 1 : 0)) {
            if (cachedQuestionView != null && cachedQuestionView.getParent() == chatStreamCol) {
                chatStreamCol.removeView(cachedQuestionView);
            }
            if (cachedPermView != null && cachedPermView.getParent() == chatStreamCol) {
                chatStreamCol.removeView(cachedPermView);
            }
            chatStreamCol.removeAllViews();
            if (loadEarlierView != null) chatStreamCol.addView(loadEarlierView, 0);
        }

        final TurnRenderEnv env = createTurnRenderEnv(convId, conv, payload);
        final int lastAssistantIdx = env.lastAssistantIdx;
        final String lastUserText = env.lastUserText;

        // Reconcile sliding window shifts by stable turn key (kind:stepIndex) while preserving scroll anchor
        if (!renderedTurnViews.isEmpty() && renderedTurnKeys.size() == renderedTurnViews.size() && !payload.items.isEmpty()) {
            String firstNewKey = payload.items.get(0).kind + ":" + payload.items.get(0).stepIndex;
            if (!firstNewKey.equals(renderedTurnKeys.get(0))) {
                int shiftIdx = renderedTurnKeys.indexOf(firstNewKey);
                if (shiftIdx > 0) {
                    View shiftAnchor = null;
                    for (int aIdx = shiftIdx; aIdx < renderedTurnViews.size(); aIdx++) {
                        View cand = renderedTurnViews.get(aIdx);
                        if (cand != null && cand.getParent() == chatStreamCol) {
                            shiftAnchor = cand;
                            break;
                        }
                    }
                    final View anchorRef = shiftAnchor;
                    final int prevAnchorTop = anchorRef != null ? anchorRef.getTop() : 0;
                    final int prevShiftScrollY = chatScroll != null ? chatScroll.getScrollY() : 0;
                    for (int k = 0; k < shiftIdx; k++) {
                        View rem = renderedTurnViews.remove(0);
                        renderedTurnSigs.remove(0);
                        renderedTurnKeys.remove(0);
                        if (rem != null) chatStreamCol.removeView(rem);
                    }
                    if (oldestUnmountedIdx >= 0) oldestUnmountedIdx = Math.max(-1, oldestUnmountedIdx - shiftIdx);
                    if (anchorRef != null && chatScroll != null && !wasNearBottom) {
                        final ViewTreeObserver svto = chatScroll.getViewTreeObserver();
                        if (svto.isAlive()) {
                            svto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                                @Override
                                public boolean onPreDraw() {
                                    ViewTreeObserver cur = chatScroll.getViewTreeObserver();
                                    if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                                    if (chatScroll != null && anchorRef.getParent() == chatStreamCol) {
                                        int delta = anchorRef.getTop() - prevAnchorTop;
                                        if (delta != 0) {
                                            chatScroll.setScrollY(Math.max(0, prevShiftScrollY + delta));
                                            return false;
                                        }
                                    }
                                    return true;
                                }
                            });
                        }
                    }
                }
            }
        }

        // Prune excess trailing turn boxes if history shrank
        while (renderedTurnViews.size() > payload.items.size()) {
            int last = renderedTurnViews.size() - 1;
            View rem = renderedTurnViews.remove(last);
            renderedTurnSigs.remove(last);
            if (last < renderedTurnKeys.size()) renderedTurnKeys.remove(last);
            if (rem != null) chatStreamCol.removeView(rem);
        }
        if (oldestUnmountedIdx >= renderedTurnViews.size()) {
            oldestUnmountedIdx = renderedTurnViews.size() - 1;
        }

        int initialStart = 0;
        if (renderedTurnViews.isEmpty() && payload.items.size() > 6) {
            initialStart = payload.items.size() - 6;
            for (int k = 0; k < initialStart; k++) {
                Models.TimelineItem sk = payload.items.get(k);
                renderedTurnViews.add(null);
                renderedTurnSigs.add("");
                renderedTurnKeys.add(sk.kind + ":" + sk.stepIndex);
            }
            oldestUnmountedIdx = initialStart - 1;
        }

        // Incremental per-turn diffing: completed earlier turns & unmounted chunk slots stay untouched!
        for (int i = initialStart; i < payload.items.size(); i++) {
            if (i < renderedTurnViews.size() && renderedTurnViews.get(i) == null) {
                continue;
            }
            Models.TimelineItem item = payload.items.get(i);
            String tKey = item.kind + ":" + item.stepIndex;
            String tSig = computeTurnItemSignature(item, i == env.lastAssistantIdx, env.convIdle, payload.latestFocus, env.subagentMap);
            if (i < renderedTurnViews.size() && tSig.equals(renderedTurnSigs.get(i))) {
                continue;
            }

            LinearLayout turnBox = buildTurnBox(
                convId, item, i == env.lastAssistantIdx, env.convIdle,
                item.isLive ? payload.latestFocus : "", env.dens,
                env.toolListener, env.stepActionListener, env.artListener, env.richCb, env.quoteListener, env.toggleRefresh, env.subagentMap);

            if (i < renderedTurnViews.size()) {
                View old = renderedTurnViews.set(i, turnBox);
                renderedTurnSigs.set(i, tSig);
                if (i < renderedTurnKeys.size()) renderedTurnKeys.set(i, tKey);
                else renderedTurnKeys.add(tKey);
                int childIdx = chatStreamCol.indexOfChild(old);
                if (childIdx >= 0) {
                    chatStreamCol.removeViewAt(childIdx);
                    chatStreamCol.addView(turnBox, childIdx);
                } else {
                    chatStreamCol.addView(turnBox);
                }
            } else {
                renderedTurnViews.add(turnBox);
                renderedTurnSigs.add(tSig);
                renderedTurnKeys.add(tKey);
                int qChildIdx = cachedQuestionView != null ? chatStreamCol.indexOfChild(cachedQuestionView) : -1;
                int pChildIdx = cachedPermView != null ? chatStreamCol.indexOfChild(cachedPermView) : -1;
                int insertIdx = -1;
                if (qChildIdx >= 0) insertIdx = qChildIdx;
                if (pChildIdx >= 0 && (insertIdx < 0 || pChildIdx < insertIdx)) insertIdx = pChildIdx;
                if (insertIdx >= 0) {
                    chatStreamCol.addView(turnBox, insertIdx);
                } else {
                    chatStreamCol.addView(turnBox);
                }
            }
        }

        boolean overlayNewlyCreated = false;
        boolean hasPermCards = !visiblePerms.isEmpty();

        // Interactive ask_question card on unanswered waiting turn (when not already covered by pendingPermissions)
        List<Models.QuestionSpec> pendingQs = null;
        int qStepIndex = -1;
        boolean hasLaterUserTurn = false;
        if (lastAssistantIdx >= 0) {
            for (int u = lastAssistantIdx + 1; u < payload.items.size(); u++) {
                if ("user".equals(payload.items.get(u).kind)) {
                    hasLaterUserTurn = true;
                    break;
                }
            }
        }
        if (!hasPermCards && !hasLaterUserTurn && lastAssistantIdx >= 0) {
            Models.TimelineItem lastTurn = payload.items.get(lastAssistantIdx);
            qStepIndex = lastTurn.stepIndex;
            if (lastTurn.activity != null) {
                for (int s = lastTurn.activity.steps.size() - 1; s >= 0; s--) {
                    Models.ToolCallItem tc = lastTurn.activity.steps.get(s);
                    if ("question".equals(tc.kind) && !tc.questions.isEmpty()) {
                        if (isWaitingDerivedState(payload.derivedState)
                            || (!"DONE".equalsIgnoreCase(tc.status)
                                && !"ERROR".equalsIgnoreCase(tc.status)
                                && !"STOPPED".equalsIgnoreCase(tc.status))) {
                            pendingQs = tc.questions;
                        }
                        break;
                    }
                }
            }
        }
        final boolean isDesktopThread = conv != null && !conv.isCodex() && !conv.isClaude() && !"acp".equalsIgnoreCase(conv.source);
        String nextQuestionSig = (pendingQs != null && !pendingQs.isEmpty())
            ? (convId + ":" + qStepIndex + ":" + pendingQs.get(0).question + ":" + pendingQs.get(0).options.size() + ":" + (isDesktopThread ? "desk" : "nat"))
            : "";
        if (pendingQs != null && !pendingQs.isEmpty() && !answeredQuestionSigs.contains(nextQuestionSig)) {
            final String qSig = nextQuestionSig;
            final int qIdxForSubmit = qStepIndex;
            if (!qSig.equals(lastQuestionSig) || cachedQuestionView == null) {
                if (cachedQuestionView != null && cachedQuestionView.getParent() == chatStreamCol) {
                    chatStreamCol.removeView(cachedQuestionView);
                }
                lastQuestionSig = qSig;
                final Models.ConversationItem desktopConvRef = isDesktopThread ? conv : null;
                UiWidgets.QuestionSubmitListener acpTakeoverListener = isDesktopThread
                    ? (formattedAnswer, answersMap, cb) -> {
                        if (formattedAnswer != null && !formattedAnswer.trim().isEmpty()) {
                            lastQuestionAnswerByConvId.put(convId, formattedAnswer.trim());
                        }
                        onTakeoverInAcpWithPrompt(desktopConvRef, formattedAnswer, (ok, msg) -> {
                            if (ok && !qSig.isEmpty()) {
                                answeredQuestionSigs.add(qSig);
                                lastRenderedSig = "";
                                if (activeTranscript != null) renderTranscriptUI(activeTranscript, false, false);
                            }
                            if (cb != null) cb.onComplete(ok, msg);
                        });
                    }
                    : null;
                cachedQuestionView = UiWidgets.buildQuestionCard(this, theme, pendingQs,
                    (formattedAnswer, answersMap, cb) -> submitQuestionCardAnswer(convId, qIdxForSubmit, qSig, formattedAnswer, answersMap, cb),
                    acpTakeoverListener, haptics);
                FlipAnimator.tag(cachedQuestionView, "banner:question");
                overlayNewlyCreated = true;
            }
            if (cachedQuestionView != null && cachedQuestionView.getParent() != chatStreamCol) {
                chatStreamCol.addView(cachedQuestionView);
            }
        } else {
            if (cachedQuestionView != null && cachedQuestionView.getParent() == chatStreamCol) {
                chatStreamCol.removeView(cachedQuestionView);
            }
            lastQuestionSig = "";
            cachedQuestionView = null;
        }

        // Interactive Approval / User Input card (ACP, Codex, Claude Code)
        if (hasPermCards) {
            Models.PermissionRequestItem perm = visiblePerms.get(0);
            String pSig = convId + ":" + perm.requestId + ":" + perm.kind + ":" + perm.title + ":"
                + perm.options.size() + ":" + perm.questions.size() + ":" + visiblePerms.size();
            if (!pSig.equals(lastPermSig) || cachedPermView == null) {
                if (cachedPermView != null && cachedPermView.getParent() == chatStreamCol) {
                    chatStreamCol.removeView(cachedPermView);
                }
                lastPermSig = pSig;
                cachedPermView = UiWidgets.buildPermissionCard(this, theme, perm,
                    (reqId, optId, cancelled, answers, cb) -> resolvePermissionCardAction(convId, reqId, optId, cancelled, answers, cb),
                    haptics);
                FlipAnimator.tag(cachedPermView, "banner:perm");
                overlayNewlyCreated = true;
            }
            if (cachedPermView != null && cachedPermView.getParent() != chatStreamCol) {
                chatStreamCol.addView(cachedPermView);
            }
        } else {
            if (cachedPermView != null && cachedPermView.getParent() == chatStreamCol) {
                chatStreamCol.removeView(cachedPermView);
            }
            lastPermSig = "";
            cachedPermView = null;
        }

        // Inline live progress indicator when working/rendering and no live assistant turn is visible yet
        if (isWorkingNow) {
            Models.TimelineItem lastItem = payload.items.get(payload.items.size() - 1);
            boolean hasLiveCard = "assistant".equals(lastItem.kind) && lastItem.isLive
                && ((lastItem.text != null && !lastItem.text.trim().isEmpty())
                || (lastItem.activity != null && (!lastItem.activity.steps.isEmpty() || !lastItem.activity.thoughts.isEmpty())));
            if (!hasLiveCard || liveAgentCount > 0 || liveBgCount > 0) {
                long sinceMs = payload.activeSinceMs > 0L ? payload.activeSinceMs : (conv != null ? conv.activeSinceMs : 0L);
                liveWorkingStreamRow = UiWidgets.buildTurnLiveIndicator(this, theme,
                    "Working", payload.latestFocus, sinceMs, liveAgentCount, liveBgCount, newestBgLogMtimeMs,
                    () -> sheets.showOverviewPanel(payload));
                FlipAnimator.tag(liveWorkingStreamRow, "banner:live");
                chatStreamCol.addView(liveWorkingStreamRow);
            }
        }

        // Clear Stopped Banner with 1-tap Continue / Retry
        if ("stopped".equals(payload.derivedState) && !convId.isEmpty()) {
            stoppedBannerView = UiWidgets.buildStoppedBanner(
                this, theme, payload.statusDetail,
                () -> sendDirectInCurrentChat(convId, "Continue from where you stopped and finish the remaining work."),
                () -> {
                    if (!lastUserText.isEmpty()) {
                        sendDirectInCurrentChat(convId, lastUserText);
                    } else {
                        sendDirectInCurrentChat(convId, "Retry the previous step.");
                    }
                }, haptics);
            FlipAnimator.tag(stoppedBannerView, "banner:stopped");
            chatStreamCol.addView(stoppedBannerView);
        } else {
            stoppedBannerView = null;
        }

        // Desktop Gemini stuck waiting on PC approval/popup: 1-tap promote into ACP
        boolean questionCleared = (pendingQs == null || pendingQs.isEmpty())
            || answeredQuestionSigs.contains(nextQuestionSig);
        boolean isDesktopWait = isDesktopThread
            && isWaitingDerivedState(payload.derivedState) && !hasPermCards
            && questionCleared && !convId.isEmpty();
        if (isDesktopWait) {
            final Models.ConversationItem convRef = conv;
            final String queuedAnswer = lastQuestionAnswerByConvId.get(convId);
            takeoverBannerView = UiWidgets.buildDesktopTakeoverBanner(
                this, theme, payload.latestFocus, queuedAnswer,
                () -> onTakeoverInAcpWithPrompt(convRef, queuedAnswer, null), haptics);
            FlipAnimator.tag(takeoverBannerView, "banner:takeover");
            chatStreamCol.addView(takeoverBannerView);
        } else {
            takeoverBannerView = null;
        }

        if (scrollOnInitial || (allowAutoScroll && (wasNearBottom || chatAutoFollowBottom || overlayNewlyCreated))) {
            final boolean smooth = !scrollOnInitial && !isWorkingNow;
            final View.OnLayoutChangeListener[] lcRef = new View.OnLayoutChangeListener[1];
            lcRef[0] = (v, l, t, r, b, ol, ot, or, ob) -> {
                v.removeOnLayoutChangeListener(lcRef[0]);
                if (chatScroll != null) {
                    scrollChatToBottom(smooth);
                    refreshChatBlurs();
                }
            };
            chatStreamCol.addOnLayoutChangeListener(lcRef[0]);
            chatScroll.post(() -> {
                if (chatStreamCol != null) chatStreamCol.removeOnLayoutChangeListener(lcRef[0]);
                if (chatScroll == null) return;
                scrollChatToBottom(smooth);
                refreshChatBlurs();
            });
        } else {
            refreshChatBlurs();
        }
        syncLocalOlderBanner(convId);
        if (oldestUnmountedIdx >= 0 && chatScroll != null) {
            final long myGenForFill = openConvGen;
            chatScroll.post(() -> {
                if (!destroyed && myGenForFill == openConvGen && convId.equals(openConvId)
                        && oldestUnmountedIdx >= 0 && !hydratingLocalOlder && chatStreamCol != null && chatScroll != null) {
                    // Only pre-hydrate if the initial 6 turns don't fill the screen yet
                    if (chatStreamCol.getHeight() < chatScroll.getHeight() + dp(240)) {
                        hydrateOlderTurnsBatch(convId, myGenForFill, 4, null);
                    }
                }
            });
        }
    }

    private static final class TurnRenderEnv {
        final float dens;
        final boolean convIdle;
        final int lastAssistantIdx;
        final String lastUserText;
        final Map<String, Models.SubagentItem> subagentMap;
        final UiWidgets.ToolClickListener toolListener;
        final UiWidgets.StepActionListener stepActionListener;
        final UiWidgets.ArtifactClickListener artListener;
        final MarkdownRenderer.RichCallbacks richCb;
        final UiWidgets.QuoteClickListener quoteListener;
        final Runnable toggleRefresh;

        TurnRenderEnv(float dens, boolean convIdle, int lastAssistantIdx, String lastUserText,
                      Map<String, Models.SubagentItem> subagentMap,
                      UiWidgets.ToolClickListener toolListener,
                      UiWidgets.StepActionListener stepActionListener,
                      UiWidgets.ArtifactClickListener artListener,
                      MarkdownRenderer.RichCallbacks richCb,
                      UiWidgets.QuoteClickListener quoteListener,
                      Runnable toggleRefresh) {
            this.dens = dens;
            this.convIdle = convIdle;
            this.lastAssistantIdx = lastAssistantIdx;
            this.lastUserText = lastUserText;
            this.subagentMap = subagentMap;
            this.toolListener = toolListener;
            this.stepActionListener = stepActionListener;
            this.artListener = artListener;
            this.richCb = richCb;
            this.quoteListener = quoteListener;
            this.toggleRefresh = toggleRefresh;
        }
    }

    private TurnRenderEnv createTurnRenderEnv(final String convId, Models.ConversationItem conv,
                                              final Models.TranscriptPayload payload) {
        final float dens = getResources().getDisplayMetrics().density;
        final boolean convIdle = conv == null || (!"running".equals(payload.derivedState) && !conv.isRunning());
        int lastAssistantIdx = -1;
        int lastUserIdx = -1;
        for (int i = payload.items.size() - 1; i >= 0; i--) {
            String k = payload.items.get(i).kind;
            if (lastAssistantIdx < 0 && "assistant".equals(k)) lastAssistantIdx = i;
            if (lastUserIdx < 0 && "user".equals(k)) lastUserIdx = i;
        }
        final String lastUserText = lastUserIdx >= 0 ? payload.items.get(lastUserIdx).text : "";

        Map<String, Models.SubagentItem> subagentMap = new HashMap<>();
        for (Models.SubagentItem sa : payload.subagents) {
            if (sa.id != null && !sa.id.isEmpty()) subagentMap.put(sa.id, sa);
        }

        UiWidgets.ToolClickListener toolListener = tool -> sheets.showToolInspector(convId, tool);
        UiWidgets.StepActionListener stepActionListener = new UiWidgets.StepActionListener() {
            @Override public void onMediaClick(List<Models.MediaItem> gallery, int index) {
                onOpenImageGallery(convId, gallery, index);
            }
            @Override public void onSubagentClick(String subagentConvId, String title) {
                Models.SubagentItem sa = subagentMap.get(subagentConvId);
                if (sa == null) {
                    sa = new Models.SubagentItem();
                    sa.id = subagentConvId;
                    sa.role = title;
                }
                sheets.showSubagentSheet(sa);
            }
            @Override public void onInspectSubagent(Models.SubagentItem subagent) {
                if (subagent != null) sheets.showSubagentSheet(subagent);
            }
            @Override public void onTaskLogClick(String taskId, String title) {
                if (taskId != null && !taskId.isEmpty() && convId != null && !convId.isEmpty()) {
                    sheets.showLiveLogDrawerSheet(convId, taskId, title);
                }
            }
        };
        UiWidgets.ArtifactClickListener artListener = new UiWidgets.ArtifactClickListener() {
            @Override public void onOpenArtifact(Models.ArtifactMeta artifact) {
                sheets.openArtifactSmart(convId, artifact);
            }
            @Override public void onProceedPlan(Models.ArtifactMeta artifact) {
                onProceedWithPlan(artifact);
            }
            @Override public void onRequestChangesPlan(Models.ArtifactMeta artifact) {
                sheets.showRequestChangesDialog(artifact);
            }
        };
        MarkdownRenderer.RichCallbacks richCb = new MarkdownRenderer.RichCallbacks() {
            @Override public void onImageClick(String urlOrPath, String title) {
                List<Models.MediaItem> all = payload.media;
                int found = -1;
                for (int k = 0; k < all.size(); k++) {
                    if (urlOrPath.equals(all.get(k).urlPath) || urlOrPath.contains(all.get(k).name)) {
                        found = k;
                        break;
                    }
                }
                if (found >= 0) {
                    onOpenImageGallery(convId, all, found);
                } else {
                    Models.MediaItem mi = new Models.MediaItem();
                    boolean isVid = MarkdownRenderer.looksLikeVideo(urlOrPath);
                    boolean isAud = !isVid && MarkdownRenderer.looksLikeAudio(urlOrPath);
                    mi.mediaKind = isVid ? "video" : (isAud ? "audio" : "image");
                    mi.mimeType = isVid ? "video/mp4" : (isAud ? "audio/mpeg" : "image/png");
                    mi.name = title != null && !title.isEmpty() ? title : (isVid ? "Video" : (isAud ? "Audio" : "Image"));
                    mi.urlPath = urlOrPath;
                    mi.thumbUrlPath = isVid ? MarkdownRenderer.resolveVideoThumbUrl(convId, urlOrPath) : "";
                    onOpenImageGallery(convId, Collections.singletonList(mi), 0);
                }
            }
            @Override public void onFileClick(String pathOrUrl, String title) {
                onOpenFilePreview(convId, pathOrUrl, title);
            }
            @Override public void onLinkClick(String url) {
                onOpenUrl(url);
            }
        };
        UiWidgets.QuoteClickListener quoteListener = (lbl, txt) -> onQuoteIntoComposer(lbl, txt);
        Runnable toggleRefresh = () -> {
            FlipAnimator.morph(chatStreamCol, () -> {
                lastRenderedSig = "";
                if (activeTranscript != null) renderTranscriptUI(activeTranscript, false, false);
            }, FlipAnimator.listConfig(8f, dens).animateNew(false));
        };
        return new TurnRenderEnv(dens, convIdle, lastAssistantIdx, lastUserText, subagentMap,
            toolListener, stepActionListener, artListener, richCb, quoteListener, toggleRefresh);
    }

    private String computeTurnItemSignature(Models.TimelineItem item, boolean isLastAssistant,
                                            boolean convIdle, String latestFocus,
                                            Map<String, Models.SubagentItem> subagentMap) {
        boolean showProceedAny = false;
        for (Models.ArtifactMeta am : item.artifacts) {
            if (convIdle && isLastAssistant && "plan".equals(am.kind)) {
                showProceedAny = true;
                break;
            }
        }
        return computeTurnSignature(item, isLastAssistant, showProceedAny, item.isLive ? latestFocus : "", subagentMap);
    }

    private void syncLocalOlderBanner(final String convId) {
        if (chatStreamCol == null) return;
        if (localOlderBannerView != null && localOlderBannerView.getParent() == chatStreamCol) {
            chatStreamCol.removeView(localOlderBannerView);
        }
        if (oldestUnmountedIdx < 0) {
            localOlderBannerView = null;
            return;
        }
        int remaining = oldestUnmountedIdx + 1;
        TextView tv = UiWidgets.text(this, remaining + (remaining == 1 ? " earlier turn" : " earlier turns") + " \u00b7 tap or scroll up", 12f, theme.MUTED, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        tv.setBackground(Theme.hoverBorderedBg(theme.SURFACE, theme.SURFACE_HOVER, theme.BORDER_SUBTLE, Math.max(1, dp(1)), dp(99)));
        tv.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(10);
        tv.setLayoutParams(lp);
        final long myGen = openConvGen;
        tv.setOnClickListener(v -> {
            haptics.tick(v);
            hydrateOlderTurnsBatch(convId, myGen, 6, null);
        });
        localOlderBannerView = tv;
        int insertAt = (loadEarlierView != null && loadEarlierView.getParent() == chatStreamCol) ? 1 : 0;
        chatStreamCol.addView(tv, insertAt);
    }

    private void hydrateOlderTurnsBatch(final String convId, final long reqGen, int maxCount, final Runnable onComplete) {
        if (destroyed || reqGen != openConvGen || !convId.equals(openConvId)
                || activeTranscript == null || chatStreamCol == null || chatScroll == null
                || oldestUnmountedIdx < 0 || hydratingLocalOlder) {
            if (onComplete != null) onComplete.run();
            return;
        }
        hydratingLocalOlder = true;
        Models.TranscriptPayload p = activeTranscript;
        TurnRenderEnv env = createTurnRenderEnv(convId, p.conversation, p);
        if (oldestUnmountedIdx >= p.items.size()) {
            oldestUnmountedIdx = p.items.size() - 1;
        }
        if (oldestUnmountedIdx < 0) {
            hydratingLocalOlder = false;
            syncLocalOlderBanner(convId);
            if (onComplete != null) onComplete.run();
            return;
        }

        View anchorView = null;
        for (int a = Math.max(0, oldestUnmountedIdx + 1); a < renderedTurnViews.size(); a++) {
            View cand = renderedTurnViews.get(a);
            if (cand != null && cand.getParent() == chatStreamCol) {
                anchorView = cand;
                break;
            }
        }
        final View anchorRef = anchorView;
        final int prevAnchorTop = anchorRef != null ? anchorRef.getTop() : 0;
        final int prevScrollY = chatScroll.getScrollY();
        final int prevColH = chatStreamCol.getHeight();
        final boolean wasFollowingBottom = chatAutoFollowBottom && chatDistanceFromBottomPx() <= dp(60);

        if (localOlderBannerView != null && localOlderBannerView.getParent() == chatStreamCol) {
            chatStreamCol.removeView(localOlderBannerView);
        }
        int insertBase = (loadEarlierView != null && loadEarlierView.getParent() == chatStreamCol) ? 1 : 0;
        int built = 0;
        int limit = Math.max(1, maxCount);
        while (oldestUnmountedIdx >= 0 && built < limit) {
            int idx = oldestUnmountedIdx--;
            if (idx >= renderedTurnViews.size() || renderedTurnViews.get(idx) != null) continue;
            Models.TimelineItem item = p.items.get(idx);
            String tSig = computeTurnItemSignature(item, idx == env.lastAssistantIdx, env.convIdle, p.latestFocus, env.subagentMap);
            LinearLayout turnBox = buildTurnBox(
                convId, item, idx == env.lastAssistantIdx, env.convIdle,
                item.isLive ? p.latestFocus : "", env.dens,
                env.toolListener, env.stepActionListener, env.artListener, env.richCb, env.quoteListener, env.toggleRefresh, env.subagentMap);
            renderedTurnViews.set(idx, turnBox);
            renderedTurnSigs.set(idx, tSig);
            if (idx < renderedTurnKeys.size()) renderedTurnKeys.set(idx, item.kind + ":" + item.stepIndex);
            chatStreamCol.addView(turnBox, insertBase);
            built++;
        }
        syncLocalOlderBanner(convId);

        if (built > 0) {
            final ViewTreeObserver vto = chatScroll.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        ViewTreeObserver curVto = chatScroll.getViewTreeObserver();
                        if (curVto.isAlive()) curVto.removeOnPreDrawListener(this);
                        boolean adjusted = false;
                        if (chatScroll != null && chatStreamCol != null) {
                            if (wasFollowingBottom || prevColH == 0) {
                                scrollChatToBottom(false);
                                adjusted = true;
                            } else if (anchorRef != null && anchorRef.getParent() == chatStreamCol) {
                                int delta = anchorRef.getTop() - prevAnchorTop;
                                if (delta != 0) {
                                    chatScroll.setScrollY(Math.max(0, prevScrollY + delta));
                                    adjusted = true;
                                }
                            } else {
                                int deltaH = chatStreamCol.getHeight() - prevColH;
                                if (deltaH > 0) {
                                    chatScroll.setScrollY(prevScrollY + deltaH);
                                    adjusted = true;
                                }
                            }
                        }
                        hydratingLocalOlder = false;
                        refreshChatBlurs();
                        if (onComplete != null) onComplete.run();
                        return !adjusted;
                    }
                });
                return;
            }
        }
        hydratingLocalOlder = false;
        refreshChatBlurs();
        if (onComplete != null) onComplete.run();
    }

    private String computeTurnSignature(Models.TimelineItem item, boolean isLastAssistant,
                                        boolean showProceed, String focusIfLive,
                                        Map<String, Models.SubagentItem> subagentMap) {
        StringBuilder sb = new StringBuilder();
        sb.append(item.stepIndex).append('|').append(item.kind).append('|')
          .append(item.text != null ? item.text.length() + ":" + item.text.hashCode() : "0").append('|')
          .append(item.isLive).append('|').append(item.wasStopped).append('|')
          .append(turnSelectMode).append(':').append(selectedTurnIndices.contains(item.stepIndex)).append('|')
          .append(item.media.size()).append(':').append(item.media.isEmpty() ? 0 : item.media.get(0).urlPath.hashCode()).append('|')
          .append(item.artifacts.size()).append('|')
          .append(item.filesChanged.size()).append('|').append(showProceed).append('|')
          .append(focusIfLive).append('|').append(showThinking).append('|').append(showTools)
          .append('|').append(fullProgressMode)
          .append('|').append(item.turnInputTokens).append(':').append(item.turnOutputTokens)
          .append(':').append(Math.round(item.turnEstCostUsd * 10000.0));
        if (item.activity != null) {
            int sCnt = item.activity.steps.size();
            int tCnt = item.activity.thoughts.size();
            int lastThHash = (tCnt > 0 && item.activity.thoughts.get(tCnt - 1) != null)
                ? item.activity.thoughts.get(tCnt - 1).hashCode() : 0;
            sb.append('|').append(tCnt).append(':').append(lastThHash).append('|').append(sCnt)
              .append('|').append(item.activity.events.size())
              .append('|').append(item.activity.durationSec);
            for (Models.ToolCallItem st : item.activity.steps) {
                sb.append('|').append(st.status).append(':').append(st.logMtimeMs)
                  .append(':').append(st.exitCode != null ? st.exitCode : -999)
                  .append(':').append(st.lastOutputLine != null ? st.lastOutputLine.hashCode() : 0)
                  .append(':').append(st.output != null ? st.output.hashCode() : 0);
                if (subagentMap != null && !st.subagentConvId.isEmpty()) {
                    Models.SubagentItem sa = subagentMap.get(st.subagentConvId);
                    if (sa != null) {
                        sb.append('|').append(sa.derivedState).append(':').append(sa.focus)
                          .append(':').append(sa.activeTool).append(':').append(sa.stepCount)
                          .append(':').append(sa.recentSteps.size()).append(':').append(sa.replySnippet.hashCode());
                    }
                }
            }
        }
        String liveCloseKey = "turn_live_closed:" + item.stepIndex;
        boolean defaultOpen = fullProgressMode ? (item.isLive || isLastAssistant) : item.isLive;
        boolean isExpanded = fullProgressMode
            ? (defaultOpen ? !expandedActivitySteps.contains(item.stepIndex) : expandedActivitySteps.contains(item.stepIndex))
            : (item.isLive ? !expandedInlineBlocks.contains(liveCloseKey) : expandedActivitySteps.contains(item.stepIndex));
        sb.append('|').append(isLastAssistant).append('|').append(isExpanded);
        if (isExpanded) {
            String prefix = item.stepIndex + ":";
            for (String ek : expandedExploreGroups) {
                if (ek.startsWith(prefix)) sb.append(',').append(ek);
            }
            String inTok = ":" + item.stepIndex + ":";
            for (String ik : expandedInlineBlocks) {
                if (ik.contains(inTok) || ik.equals(liveCloseKey)) sb.append(';').append(ik);
            }
        }
        return sb.toString();
    }

    private LinearLayout buildTurnBox(String convId, Models.TimelineItem item, boolean isLastAssistant,
                                      boolean convIdle, String focus, float dens,
                                      UiWidgets.ToolClickListener toolListener,
                                      UiWidgets.StepActionListener stepActionListener,
                                      UiWidgets.ArtifactClickListener artListener,
                                      MarkdownRenderer.RichCallbacks richCb,
                                      UiWidgets.QuoteClickListener quoteListener,
                                      Runnable toggleRefresh,
                                      Map<String, Models.SubagentItem> subagentMap) {
        LinearLayout box = new LinearLayout(this);
        FlipAnimator.tag(box, "turn:" + item.kind + ":" + item.stepIndex);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if ("user".equals(item.kind)) {
            View ub = UiWidgets.buildUserBubble(this, theme, item.text);
            Runnable openUserActions = () -> {
                if (turnSelectMode) {
                    toggleTurnSelection(item.stepIndex, box);
                    return;
                }
                Models.ConversationItem c = activeTranscript != null ? activeTranscript.conversation : null;
                sheets.showUserPromptActionsSheet(c, item.text);
            };
            ub.setOnClickListener(v -> {
                haptics.tick(v);
                openUserActions.run();
            });
            ub.setOnLongClickListener(v -> {
                haptics.confirm(v);
                openUserActions.run();
                return true;
            });
            box.addView(ub);
            if (!item.media.isEmpty()) {
                View userMediaStrip = UiWidgets.buildInlineMediaStrip(this, theme, api, convId,
                    item.media, 128, 90, stepActionListener, haptics);
                if (userMediaStrip != null) box.addView(userMediaStrip);
            }
            applyTurnSelectionHighlight(item.stepIndex, box);
            return box;
        }

        if (turnSelectMode) {
            box.setOnClickListener(v -> {
                haptics.tick(v);
                toggleTurnSelection(item.stepIndex, box);
            });
        }
        applyTurnSelectionHighlight(item.stepIndex, box);

        View actView = UiWidgets.buildTurnActivityView(
            this, theme, api, convId, item, focus,
            showThinking, showTools,
            expandedActivitySteps, expandedExploreGroups,
            toggleRefresh, toolListener, stepActionListener, haptics, subagentMap,
            fullProgressMode, expandedInlineBlocks, isLastAssistant);
        if (actView != null) {
            box.addView(actView);
        }

        if (item.isLive && isLastAssistant) {
            TextView streamTv = new TextView(this);
            streamTv.setText(item.text != null ? item.text : "");
            streamTv.setTextColor(theme.INK);
            streamTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.8f);
            Typography.styleBody(streamTv);
            streamTv.setLineSpacing(dp(4.5f), 1.13f);
            streamTv.setTextIsSelectable(true);
            streamTv.setPadding(0, dp(4), 0, dp(4));
            streamTv.setVisibility((item.text == null || item.text.isEmpty()) ? View.GONE : View.VISIBLE);
            box.addView(streamTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            liveDeltaTextView = streamTv;
            liveDeltaConvId = convId != null ? convId : "";
            liveDeltaStepIndex = item.stepIndex;
        } else if (item.text != null && !item.text.isEmpty()) {
            if (isLastAssistant && convId != null && convId.equals(liveDeltaConvId)) {
                clearLiveDeltaTarget();
            }
            LinearLayout mdHost = new LinearLayout(this);
            mdHost.setOrientation(LinearLayout.VERTICAL);
            MarkdownRenderer.renderInto(this, mdHost, convId, api, item.text, theme, dens, haptics, richCb);
            box.addView(mdHost);
        }

        if (!item.media.isEmpty()) {
            View turnMedia = UiWidgets.buildInlineMediaStrip(this, theme, api, convId,
                item.media, 128, 90, stepActionListener, haptics);
            if (turnMedia != null) box.addView(turnMedia);
        }

        for (Models.ArtifactMeta am : item.artifacts) {
            boolean showProceed = convIdle && isLastAssistant && "plan".equals(am.kind);
            box.addView(UiWidgets.buildArtifactCard(this, theme, am, showProceed, artListener, haptics));
        }

        if (!item.filesChanged.isEmpty()) {
            final List<Models.FileChangeItem> turnFiles = item.filesChanged;
            box.addView(UiWidgets.buildFilesChangedBar(this, theme, turnFiles,
                v -> sheets.showReviewChangesSheet(convId, turnFiles), haptics));
        }

        if (!item.isLive && item.text != null && !item.text.isEmpty()) {
            box.addView(UiWidgets.buildTurnFooter(this, theme, item.timestamp, item.text, item, quoteListener, haptics));
        }
        return box;
    }

    private void launchVoiceDictation() {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Antigravity");
            startActivityForResult(intent, REQ_VOICE);
        } catch (ActivityNotFoundException e) {
            toast("Voice dictation unavailable on this device");
        } catch (Exception e) {
            toast("Voice dictation unavailable");
        }
    }

    private void launchFilePicker() {
        launchFilePickerForTarget(null, "", null);
    }

    private void launchFilePickerForTarget(String convId, String workspaceDir, Runnable onComplete) {
        try {
            pendingUploadConvId = convId;
            pendingUploadWorkspace = workspaceDir != null ? workspaceDir : "";
            pendingUploadCallback = onComplete;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_ATTACH_FILE);
        } catch (Exception e) {
            pendingUploadConvId = null;
            pendingUploadWorkspace = "";
            pendingUploadCallback = null;
            toast("Cannot open file picker");
        }
    }

    private void handlePickedAttachmentUri(final Uri uri) {
        handlePickedAttachmentUri(uri, null, "", true, null);
    }

    private void handlePickedAttachmentUri(final Uri uri, final String targetConvOverride,
                                           final String workspaceOverride, final boolean intoComposer,
                                           final Runnable onDone) {
        final String curOpen = (openConvId != null && !openConvId.startsWith("_pending_")) ? openConvId : null;
        final String convForUpload = (targetConvOverride != null)
            ? (targetConvOverride.startsWith("_pending_") ? null : targetConvOverride)
            : ((inChatScreen && curOpen != null && !"new".equals(composerTarget)) ? curOpen : null);

        netExec.execute(() -> {
            final String fileName = MainIoAndExport.queryUriDisplayName(getContentResolver(), uri);
            final long knownSize = MainIoAndExport.queryUriSize(getContentResolver(), uri);
            String detMime = null;
            try { detMime = getContentResolver().getType(uri); } catch (Exception ignored) {}
            final String mime = (detMime != null && !detMime.isEmpty()) ? detMime : "application/octet-stream";

            main.post(() -> {
                if (destroyed) return;
                if (knownSize > MAX_UPLOAD_BYTES) {
                    toast(fileName + " exceeds 48 MB upload limit");
                    if (onDone != null) onDone.run();
                    return;
                }

                final Models.AttachmentDraft draft = new Models.AttachmentDraft();
                draft.id = UUID.randomUUID().toString();
                draft.name = fileName;
                draft.mimeType = mime;
                draft.sizeBytes = Math.max(0L, knownSize);
                draft.localUri = uri.toString();
                draft.status = "uploading";
                draft.progressPct = 4;

                if (intoComposer) {
                    draftAttachments.add(draft);
                    renderAttachmentStrip();
                } else {
                    toast("Uploading " + fileName + "\u2026");
                }

                if (mime.startsWith("image/")) {
                    netExec.execute(() -> {
                        Bitmap thumb = MainIoAndExport.decodeLocalThumb(getContentResolver(), uri);
                        if (thumb != null) {
                            main.post(() -> {
                                if (!destroyed && !"cancelled".equals(draft.status) && draftAttachments.contains(draft)) {
                                    attachThumbs.put(draft.id, thumb);
                                    renderAttachmentStrip();
                                } else {
                                    thumb.recycle();
                                }
                            });
                        }
                    });
                }

                uploadDraftWorker(draft, uri, convForUpload, workspaceOverride, intoComposer, onDone);
            });
        });
    }

    private void retryAttachmentDraft(final Models.AttachmentDraft draft) {
        if (draft == null || draft.localUri == null || draft.localUri.isEmpty()) return;
        draft.status = "uploading";
        draft.progressPct = 4;
        draft.error = "";
        renderAttachmentStrip();
        final String curOpen = (openConvId != null && !openConvId.startsWith("_pending_")) ? openConvId : null;
        final String convForUpload = (inChatScreen && curOpen != null && !"new".equals(composerTarget))
            ? curOpen : null;
        uploadDraftWorker(draft, Uri.parse(draft.localUri), convForUpload, "", true, null);
    }

    private void uploadDraftWorker(final Models.AttachmentDraft draft, final Uri uri, final String convForUpload,
                                   final String workspaceOverride, final boolean intoComposer, final Runnable onDone) {
        netExec.execute(() -> {
            final long knownSize = draft.sizeBytes > 0 ? draft.sizeBytes : MainIoAndExport.queryUriSize(getContentResolver(), uri);
            try {
                final Models.AttachmentDraft uploaded = api.uploadAttachmentStream(
                    convForUpload,
                    draft.name,
                    draft.mimeType,
                    workspaceOverride,
                    knownSize,
                    () -> getContentResolver().openInputStream(uri),
                    (sent, total) -> {
                        int pct = total > 0 ? (int) Math.min(99L, (sent * 100L) / total) : 50;
                        main.post(() -> {
                            if (destroyed || !intoComposer || "cancelled".equals(draft.status)) return;
                            draft.progressPct = Math.max(5, pct);
                            updateDraftProgressVisuals(draft.id);
                        });
                    }
                );
                main.post(() -> {
                    if (destroyed || "cancelled".equals(draft.status)) return;
                    draft.name = uploaded.name;
                    draft.path = uploaded.path;
                    draft.mimeType = uploaded.mimeType;
                    draft.sizeBytes = uploaded.sizeBytes;
                    draft.urlPath = uploaded.urlPath;
                    draft.thumbUrlPath = uploaded.thumbUrlPath;
                    draft.status = "ready";
                    draft.progressPct = 100;
                    draft.error = "";
                    if (intoComposer) {
                        renderAttachmentStrip();
                        maybeFlushPendingAutoSend();
                    } else {
                        toast("Uploaded " + uploaded.name);
                    }
                    haptics.confirm(rootFrame);
                    if (onDone != null) onDone.run();
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed || "cancelled".equals(draft.status)) return;
                    draft.status = "failed";
                    draft.error = e.getMessage() != null ? e.getMessage() : "Upload failed";
                    if (intoComposer) {
                        pendingAutoSend = null;
                        renderAttachmentStrip();
                    }
                    toast("Upload failed: " + draft.name);
                    if (onDone != null) onDone.run();
                });
            }
        });
    }

    private boolean hasUploadingAttachments() {
        for (Models.AttachmentDraft d : draftAttachments) {
            if ("uploading".equals(d.status)) return true;
        }
        return false;
    }

    private boolean hasFailedAttachments() {
        for (Models.AttachmentDraft d : draftAttachments) {
            if ("failed".equals(d.status)) return true;
        }
        return false;
    }

    private void maybeFlushPendingAutoSend() {
        if (pendingAutoSend != null && !hasUploadingAttachments()) {
            Runnable r = pendingAutoSend;
            String expectedKey = pendingAutoSendConvKey;
            pendingAutoSend = null;
            pendingAutoSendConvKey = "";
            if (!hasFailedAttachments() && currentDraftKey().equals(expectedKey)) r.run();
        }
    }

    // --------------------------------------------------------- NETWORK CALLS ----

    private <T> void runBridgeCall(Callable<T> call, Consumer<T> onOk, Consumer<String> onErr) {
        MainIoAndExport.runAsync(netExec, main, call, () -> destroyed, onOk, onErr);
    }

    private <T> void runBridgeCall(Callable<T> call, Consumer<T> onOk, final String errPrefix) {
        MainIoAndExport.runAsync(netExec, main, call, () -> destroyed, onOk, msg -> toast(errPrefix + msg));
    }

    private List<Models.ConversationItem> conversationsCopyPendingOnly() {
        List<Models.ConversationItem> pending = new ArrayList<>();
        for (Models.ConversationItem c : conversations) {
            if (c != null && c.id != null && c.id.startsWith("_pending_")) {
                pending.add(c);
            }
        }
        return pending;
    }

    private void removeConversationById(String id) {
        if (id == null || id.isEmpty()) return;
        for (int i = conversations.size() - 1; i >= 0; i--) {
            Models.ConversationItem c = conversations.get(i);
            if (c != null && id.equals(c.id)) {
                conversations.remove(i);
            }
        }
    }

    private void upsertConversationTop(Models.ConversationItem item) {
        if (item == null || item.id == null || item.id.isEmpty()) return;
        removeConversationById(item.id);
        conversations.add(0, item);
        renderHomeList();
    }

    private Models.ConversationItem beginOptimisticNewChat(String displayPrompt, String promptText,
                                                           String prov, String mdl, String eff,
                                                           String appr, String proj) {
        String tempId = "_pending_" + UUID.randomUUID().toString();
        String nowIso = java.time.Instant.now().toString();
        String cleanTitle = (displayPrompt != null ? displayPrompt : "").trim().replaceAll("\\s+", " ");
        if (cleanTitle.length() > 72) cleanTitle = cleanTitle.substring(0, 72) + "\u2026";
        if (cleanTitle.isEmpty()) cleanTitle = "New Chat";

        Models.ConversationItem temp = new Models.ConversationItem();
        temp.id = tempId;
        temp.title = cleanTitle;
        temp.summary = promptText != null ? promptText : cleanTitle;
        temp.provider = prov != null ? prov : "gemini";
        temp.providerLabel = MainIoAndExport.providerDisplayName(temp.provider);
        temp.activeModel = mdl != null ? mdl : "";
        temp.effort = eff != null ? eff : "";
        temp.approvalMode = appr != null ? appr : "";
        temp.projectId = (proj != null && !"outside-of-project".equals(proj)) ? proj : "";
        temp.runState = "RUN_STATE_RUNNING";
        temp.derivedState = "running";
        temp.statusLabel = "Starting";
        temp.currentFocus = "Starting session\u2026";
        temp.isWorking = true;
        temp.createTime = nowIso;
        temp.updateTime = nowIso;
        temp.lastReplySnippet = cleanTitle;

        upsertConversationTop(temp);

        // Open conversation canvas immediately on frame 0 with the user's message visible
        saveCurrentDraft();
        openConvGen++;
        boolean alreadyInChat = inChatScreen;
        inChatScreen = true;
        openConvId = tempId;
        lastRenderedSig = "";
        lastHeaderSig = "";
        lastChecklistSig = "";
        lastQuestionSig = "";
        cachedQuestionView = null;
        lastPermSig = "";
        cachedPermView = null;
        stoppedBannerView = null;
        loadEarlierView = null;
        wasOpenConvRunning = true;
        lastBottomPeekSig = "";
        olderPrefixItems.clear();
        olderNextCursor = "";
        loadingOlderTurns = false;
        renderedTurnSigs.clear();
        renderedTurnKeys.clear();
        renderedTurnViews.clear();
        oldestUnmountedIdx = -1;
        chunkScheduledGen = -1L;

        Models.TranscriptPayload opt = new Models.TranscriptPayload();
        opt.conversation = temp;
        opt.isWorking = true;
        opt.derivedState = "running";
        opt.activeSinceMs = System.currentTimeMillis();
        opt.latestFocus = "Starting session\u2026";
        Models.TimelineItem uItem = new Models.TimelineItem();
        uItem.kind = "user";
        uItem.stepIndex = 0;
        uItem.text = promptText != null && !promptText.isEmpty() ? promptText : cleanTitle;
        uItem.timestamp = nowIso;
        opt.items.add(uItem);
        lastServerTranscriptRef = null;
        activeTranscript = opt;

        if (!alreadyInChat) {
            transitionToChat();
        }
        syncComposerLabels();
        if (projectBarRow != null) projectBarRow.setVisibility(View.GONE);
        if (bottomPeekStrip != null) bottomPeekStrip.setVisibility(View.GONE);
        if (chatTitleTv != null) chatTitleTv.setText(temp.displayTitle());
        updateChatHeaderState(temp, opt);
        updateComposerTargetUi();
        renderTranscriptUI(opt, true);
        return temp;
    }

    private void finishOptimisticNewChat(Models.ConversationItem temp, Models.ConversationItem created) {
        if (temp == null) return;
        removeConversationById(temp.id);
        if (created == null || created.id == null || created.id.isEmpty()) {
            renderHomeList();
            return;
        }
        if (created.title.isEmpty() && created.summary.isEmpty()) created.title = temp.title;
        if (created.provider.isEmpty()) created.provider = temp.provider;
        if (created.providerLabel.isEmpty()) created.providerLabel = temp.providerLabel;
        if (created.activeModel.isEmpty()) created.activeModel = temp.activeModel;
        if (created.updateTime.isEmpty()) created.updateTime = temp.updateTime;
        if ("idle".equals(created.derivedState)) {
            created.derivedState = "running";
            created.runState = "RUN_STATE_RUNNING";
            created.isWorking = true;
        }
        upsertConversationTop(created);
        recentLocalConvs.put(created.id, created);
        recentLocalConvExpiry.put(created.id, System.currentTimeMillis() + 6500L);

        Models.TimelineItem optU = new Models.TimelineItem();
        optU.kind = "user";
        optU.stepIndex = 0;
        optU.text = !temp.summary.isEmpty() ? temp.summary : temp.title;
        optU.timestamp = !temp.createTime.isEmpty() ? temp.createTime : java.time.Instant.now().toString();
        optimisticTurnConvId = created.id;
        optimisticUserItem = optU;
        optimisticPrevTotalSteps = 0;
        optimisticPrevLastStepIndex = -1;
        optimisticPrevItemCount = 0;
        optimisticTurnUntilMs = System.currentTimeMillis() + 10_000L;

        if (inChatScreen && temp.id.equals(openConvId)) {
            openConvId = created.id;
            BridgeMonitorService.foregroundConvId = created.id;
            manualModelConvId = "";
            if (activeTranscript != null) {
                activeTranscript.conversation = created;
                updateChatHeaderState(created, activeTranscript);
            }
            if (chatTitleTv != null) chatTitleTv.setText(created.displayTitle());
            if ("new".equals(composerTarget) || "followup".equals(composerTarget)) setComposerTarget("reply");
            updateComposerTargetUi();
            startSseStream();
            fetchConversationCommands(created.id);
            fetchTranscript(created.id, true);
            main.removeCallbacks(pollRunnable);
            main.postDelayed(pollRunnable, 750L);
        }
        fetchConversations(false);
    }

    private void dismissComposerSlashInput(boolean removeDraft) {
        if (removeDraft) draftTexts.remove(currentDraftKey());
        if (chatInput != null) chatInput.setText("");
        if (autocompleteBox != null) autocompleteBox.setVisibility(View.GONE);
        hideKeyboard(chatInput);
    }

    private boolean tryHandleComposerSlashCommand(String raw) {
        if (raw.equals("/btw") || raw.startsWith("/btw ")) {
            String q = raw.length() > 4 ? raw.substring(4).trim() : "";
            dismissComposerSlashInput(true);
            sheets.showBtwSheet(openConvId, q);
            return true;
        }
        if (raw.equals("/diff") || raw.equals("/git")) {
            dismissComposerSlashInput(false);
            if (openConvId != null) {
                List<Models.FileChangeItem> fc = activeTranscript != null ? activeTranscript.filesChanged : new ArrayList<>();
                sheets.showReviewChangesSheet(openConvId, fc);
            } else {
                toast("Open a conversation first");
            }
            return true;
        }
        if (raw.equals("/files")) {
            dismissComposerSlashInput(false);
            sheets.showFilesBrowserSheet(openConvId != null ? openConvId : "_workspace");
            return true;
        }
        if (raw.equals("/terminal") || raw.equals("/sh")) {
            dismissComposerSlashInput(true);
            Models.ConversationItem c = getOpenConversationItem();
            String cwd = (c != null && c.cwd != null && !c.cwd.isEmpty()) ? c.cwd : selectedWorkspace;
            sheets.showTerminalSheet(cwd);
            return true;
        }
        if (raw.equals("/preview") || raw.equals("/localhost")) {
            dismissComposerSlashInput(true);
            sheets.showDevPreviewSheet(0);
            return true;
        }
        if (raw.equals("/macros")) {
            dismissComposerSlashInput(true);
            sheets.showPromptMacrosSheet(currentWorkspaceShortLabel(), this::onInsertMacroText);
            return true;
        }
        if (raw.equals("/model")) {
            dismissComposerSlashInput(false);
            sheets.showModelPicker(openConvId != null);
            return true;
        }
        if (raw.equals("/usage")) {
            dismissComposerSlashInput(false);
            onOpenUsageSheet();
            return true;
        }
        if (raw.equals("/find") || raw.startsWith("/find ")) {
            String fq = raw.length() > 5 ? raw.substring(5).trim() : "";
            if (chatInput != null) chatInput.setText("");
            if (autocompleteBox != null) autocompleteBox.setVisibility(View.GONE);
            toggleChatFind(true, fq);
            return true;
        }
        if (openConvId != null && (raw.equals("/revert") || raw.startsWith("/revert "))) {
            dismissComposerSlashInput(true);
            if (openConvId.startsWith("provider:native:codex:")) {
                sheets.showRevertTurnSheet(openConvId);
            } else {
                toast("/revert is supported on Codex threads");
            }
            return true;
        }
        if (openConvId != null && (raw.equals("/compact") || raw.equals("/review") || raw.startsWith("/review "))) {
            String cmd = raw.startsWith("/review") ? "review" : "compact";
            String cArgs = (cmd.equals("review") && raw.length() > 7) ? raw.substring(7).trim() : "";
            dismissComposerSlashInput(true);
            if ("review".equals(cmd) && cArgs.isEmpty() && openConvId.startsWith("provider:native:codex:")) {
                sheets.showReviewScopeSheet(openConvId);
            } else {
                executeSlashCommand(openConvId, cmd, cArgs);
            }
            return true;
        }
        if (openConvId != null && raw.startsWith("/") && !raw.startsWith("/queue") && !raw.startsWith("/steer")
                && openConvId.equals(cachedCommandsConvId)) {
            String[] parts = raw.substring(1).split("\\s+", 2);
            String typedCmd = parts[0].toLowerCase(Locale.US);
            String typedArgs = parts.length > 1 ? parts[1].trim() : "";
            for (Models.SlashCommand sc : cachedConvCommands) {
                if ("claude-sdk".equals(sc.scope) && sc.name.equalsIgnoreCase(typedCmd)) {
                    dismissComposerSlashInput(true);
                    executeSlashCommand(openConvId, sc.name, typedArgs);
                    return true;
                }
            }
        }
        return false;
    }

    private Models.TranscriptPayload shallowCopyTranscript(Models.TranscriptPayload src) {
        Models.TranscriptPayload copy = new Models.TranscriptPayload();
        if (src == null) return copy;
        copy.conversation = src.conversation != null ? src.conversation.copy() : null;
        copy.latestFocus = src.latestFocus;
        copy.totalSteps = src.totalSteps;
        copy.nextCursor = src.nextCursor;
        copy.hasMoreOlder = src.hasMoreOlder;
        copy.isWorking = src.isWorking;
        copy.activeSinceMs = src.activeSinceMs;
        copy.derivedState = src.derivedState;
        copy.statusLabel = src.statusLabel;
        copy.statusDetail = src.statusDetail;
        copy.context = src.context;
        if (src.queue != null) {
            copy.queue = new Models.QueueState();
            copy.queue.paused = src.queue.paused;
            copy.queue.items.addAll(src.queue.items);
        } else {
            copy.queue = null;
        }
        copy.activeSteps.addAll(src.activeSteps);
        copy.filesChanged.addAll(src.filesChanged);
        copy.artifacts.addAll(src.artifacts);
        copy.media.addAll(src.media);
        copy.links.addAll(src.links);
        copy.subagents.addAll(src.subagents);
        copy.backgroundTasks.addAll(src.backgroundTasks);
        copy.pendingPermissions.addAll(src.pendingPermissions);
        copy.items.addAll(src.items);
        return copy;
    }

    private boolean serverPayloadHasOptimisticTurn(Models.TranscriptPayload serverPayload, Models.TimelineItem optItem) {
        if (serverPayload == null || optItem == null) return false;
        if (serverPayload.totalSteps > optimisticPrevTotalSteps) return true;
        if (!serverPayload.items.isEmpty()) {
            Models.TimelineItem last = serverPayload.items.get(serverPayload.items.size() - 1);
            if (last.stepIndex > optimisticPrevLastStepIndex && optimisticPrevLastStepIndex >= 0) return true;
            String needle = optItem.text != null ? optItem.text.trim() : "";
            if (!needle.isEmpty()) {
                int startIdx = Math.max(0, optimisticPrevItemCount);
                for (int i = serverPayload.items.size() - 1; i >= startIdx; i--) {
                    Models.TimelineItem ti = serverPayload.items.get(i);
                    if ("user".equals(ti.kind) && ti.text != null && ti.text.trim().equals(needle)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Models.TranscriptPayload buildDisplayPayload(Models.TranscriptPayload serverPayload) {
        Models.TranscriptPayload out = shallowCopyTranscript(serverPayload);
        if (!olderPrefixItems.isEmpty()) {
            Set<String> seenKeys = new HashSet<>();
            List<Models.TimelineItem> combined = new ArrayList<>(olderPrefixItems.size() + out.items.size());
            for (Models.TimelineItem ti : olderPrefixItems) {
                String k = ti.kind + ":" + ti.stepIndex;
                if (seenKeys.add(k)) combined.add(ti);
            }
            for (Models.TimelineItem ti : out.items) {
                String k = ti.kind + ":" + ti.stepIndex;
                if (seenKeys.add(k)) combined.add(ti);
            }
            out.items.clear();
            out.items.addAll(combined);
            if (!olderNextCursor.isEmpty()) {
                out.nextCursor = olderNextCursor;
                out.hasMoreOlder = true;
            } else if (olderPagesExhausted) {
                out.nextCursor = "";
                out.hasMoreOlder = false;
            }
        }
        String convId = (out.conversation != null && !out.conversation.id.isEmpty()) ? out.conversation.id : openConvId;
        if (convId != null && convId.equals(optimisticTurnConvId) && optimisticUserItem != null) {
            boolean stillSending = sendingConvIds.contains(convId);
            if (serverPayloadHasOptimisticTurn(serverPayload, optimisticUserItem)
                    || (!stillSending && System.currentTimeMillis() >= optimisticTurnUntilMs)) {
                optimisticTurnConvId = "";
                optimisticUserItem = null;
            } else {
                out.items.add(optimisticUserItem);
                out.isWorking = true;
                out.derivedState = "running";
                if (out.activeSinceMs <= 0L) out.activeSinceMs = System.currentTimeMillis();
                if (out.latestFocus == null || out.latestFocus.isEmpty()) out.latestFocus = "Sending\u2026";
                if (out.conversation != null) {
                    out.conversation.runState = "RUN_STATE_RUNNING";
                    out.conversation.derivedState = "running";
                    out.conversation.isWorking = true;
                    out.conversation.activeSinceMs = out.activeSinceMs;
                }
            }
        }
        return out;
    }

    private Models.TimelineItem createOptimisticUserTurn(String currentConv, String prompt) {
        Models.TranscriptPayload base = lastServerTranscriptRef != null ? lastServerTranscriptRef : activeTranscript;
        if (base == null) {
            base = new Models.TranscriptPayload();
            for (Models.ConversationItem c : conversations) {
                if (currentConv.equals(c.id)) {
                    base.conversation = c.copy();
                    break;
                }
            }
        }
        optimisticPrevTotalSteps = base.totalSteps;
        optimisticPrevLastStepIndex = !base.items.isEmpty() ? base.items.get(base.items.size() - 1).stepIndex : -1;
        optimisticPrevItemCount = base.items.size();
        Models.TimelineItem optItem = new Models.TimelineItem();
        optItem.kind = "user";
        optItem.stepIndex = Math.max(base.items.size() + 1, optimisticPrevLastStepIndex + 1);
        optItem.text = prompt;
        optItem.timestamp = java.time.Instant.now().toString();
        optimisticTurnConvId = currentConv;
        optimisticUserItem = optItem;
        optimisticTurnUntilMs = System.currentTimeMillis() + 10_000L;

        for (Models.ConversationItem hc : conversations) {
            if (currentConv.equals(hc.id)) {
                hc.runState = "RUN_STATE_RUNNING";
                hc.derivedState = "running";
                hc.isWorking = true;
                hc.activeSinceMs = System.currentTimeMillis();
                hc.updateTime = optItem.timestamp;
                break;
            }
        }
        renderHomeList();
        activeTranscript = buildDisplayPayload(base);
        lastRenderedSig = "";
        renderTranscriptUI(activeTranscript, true);
        return optItem;
    }

    private void handleComposerSendFailure(Exception e, String currentConv, String prompt,
                                         String mdl, String eff, String appr, List<Models.AttachmentDraft> atts,
                                         Models.ConversationItem tempConvRef, Models.TimelineItem optItemRef,
                                         String restoreRawText, String sendMode, Models.QueuedMessage optQueuedRef,
                                         String composerMode, boolean wasQueueSend) {
        if (destroyed) return;
        sendingConvIds.remove(currentConv != null ? currentConv : "__new__");
        sendingConvIds.remove("__new__");
        if (tempConvRef != null) sendingConvIds.remove(tempConvRef.id);
        updateComposerSendVisual();
        String errMsg = e.getMessage() != null ? e.getMessage() : "Network error";
        String errLow = errMsg.toLowerCase(Locale.US);
        boolean ambiguousDelivery = e instanceof ApiClient.AmbiguousDeliveryException
            || errLow.contains("delivery is uncertain");
        boolean transientNet = !ambiguousDelivery && (errLow.contains("unreachable")
            || errLow.contains("connect") || errLow.contains("refused")
            || errLow.contains("timeout") || errLow.contains("timed out")
            || errLow.contains("socket"));
        if (optItemRef != null && optItemRef == optimisticUserItem) {
            optimisticTurnConvId = "";
            optimisticUserItem = null;
        }
        if (optQueuedRef != null && activeTranscript != null && activeTranscript.queue != null
                && currentConv != null && currentConv.equals(openConvId)) {
            activeTranscript.queue.items.remove(optQueuedRef);
            if (activeTranscript.conversation != null) {
                activeTranscript.conversation.queuedCount = activeTranscript.queue.items.size();
            }
            lastBottomPeekSig = "";
            renderBottomLiveAndQueue(activeTranscript.conversation, activeTranscript);
        }
        if (tempConvRef != null) {
            removeConversationById(tempConvRef.id);
            renderHomeList();
            if (inChatScreen && tempConvRef.id.equals(openConvId)) {
                openConvId = null;
                BridgeMonitorService.foregroundConvId = "";
                activeTranscript = null;
                lastServerTranscriptRef = null;
                renderedTurnViews.clear();
                renderedTurnSigs.clear();
                renderedTurnKeys.clear();
                oldestUnmountedIdx = -1;
                chunkScheduledGen = -1L;
                lastRenderedSig = "";
                lastHeaderSig = "";
                lastBottomPeekSig = "";
                wasOpenConvRunning = false;
                chatDotShouldPulse = false;
                if (projectBarRow != null) projectBarRow.setVisibility(View.VISIBLE);
                if (chatTitleTv != null) chatTitleTv.setText("New Conversation");
                if (chatSubtitleTv != null) chatSubtitleTv.setVisibility(View.GONE);
                if (chatStatusDot != null) chatStatusDot.setVisibility(View.GONE);
                if (bottomPeekStrip != null) bottomPeekStrip.setVisibility(View.GONE);
                refreshChatContextBar(0.0, false);
                updateComposerTargetUi();
                renderEmptyChatCanvas();
            }
        } else if (optItemRef != null && currentConv != null && currentConv.equals(openConvId)) {
            if (lastServerTranscriptRef != null) {
                activeTranscript = buildDisplayPayload(lastServerTranscriptRef);
            } else if (activeTranscript != null) {
                activeTranscript.items.remove(optItemRef);
            }
            lastRenderedSig = "";
            if (activeTranscript != null) renderTranscriptUI(activeTranscript, false, false);
        }
        boolean canOfflineReplay = "reply".equals(composerMode) && !wasQueueSend
            && currentConv != null && !currentConv.isEmpty() && atts.isEmpty();
        if (ambiguousDelivery && currentConv != null && !currentConv.isEmpty()) {
            toast("Connection dropped after send \u2014 refreshing chat");
            if (currentConv.equals(openConvId)) fetchTranscript(currentConv, false);
            fetchConversations(false);
        } else if (transientNet && canOfflineReplay) {
            pendingOfflineDrafts.add(new String[]{currentConv, prompt, mdl, eff, appr, sendMode != null ? sendMode : "send"});
            if (inChatScreen && currentConv.equals(openConvId)) {
                if (chatInput != null) chatInput.setText("");
                draftTexts.remove(currentDraftKey());
            } else {
                draftTexts.remove(currentConv);
            }
            updateOfflineReplayBanner();
            toast("Bridge offline \u2014 saved draft to replay on reconnect");
        } else {
            String targetKey = (tempConvRef != null) ? "__new__" : (currentConv != null ? currentConv : "__new__");
            boolean viewingSameTarget = inChatScreen && targetKey.equals(currentDraftKey());
            if (viewingSameTarget) {
                if (chatInput != null && chatInput.getText().toString().isEmpty() && !restoreRawText.isEmpty()) {
                    chatInput.setText(restoreRawText);
                    chatInput.setSelection(restoreRawText.length());
                }
                if (atts != null && !atts.isEmpty() && draftAttachments.isEmpty()) {
                    draftAttachments.addAll(atts);
                    renderAttachmentStrip();
                }
            } else {
                if (!restoreRawText.isEmpty() && !draftTexts.containsKey(targetKey)) {
                    draftTexts.put(targetKey, restoreRawText);
                }
                if (atts != null && !atts.isEmpty() && !draftAttachmentsByConv.containsKey(targetKey)) {
                    draftAttachmentsByConv.put(targetKey, new ArrayList<>(atts));
                }
            }
            toast("Send failed: " + errMsg);
        }
    }

    private void submitComposer() {
        if (isSendingForCurrentChat() || chatInput == null) return;
        if (openConvId != null && openConvId.startsWith("_pending_")) {
            toast("Starting session\u2026");
            return;
        }
        String raw = chatInput.getText().toString().trim();
        if (raw.isEmpty() && draftAttachments.isEmpty()) return;
        if (tryHandleComposerSlashCommand(raw)) return;

        boolean explicitQueue = false;
        boolean explicitSteer = false;
        String cleanRaw = raw;
        if (raw.equals("/queue") || raw.startsWith("/queue ")) {
            cleanRaw = raw.length() > 6 ? raw.substring(6).trim() : "";
            if (cleanRaw.isEmpty() && draftAttachments.isEmpty()) return;
            explicitQueue = true;
        } else if (raw.equals("/steer") || raw.startsWith("/steer ")) {
            cleanRaw = raw.length() > 6 ? raw.substring(6).trim() : "";
            if (cleanRaw.isEmpty() && draftAttachments.isEmpty()) return;
            explicitSteer = true;
        }

        if (hasFailedAttachments()) {
            haptics.dismiss(composerSendBtn);
            toast("Tap failed upload to retry or remove it");
            return;
        }
        if (hasUploadingAttachments()) {
            pendingAutoSend = this::submitComposer;
            pendingAutoSendConvKey = currentDraftKey();
            toast("Waiting for upload to finish\u2026");
            return;
        }
        final String prompt = MainIoAndExport.composeFinalPrompt(cleanRaw.isEmpty() ? "Inspect attached file(s)." : cleanRaw, draftAttachments);
        final List<Models.AttachmentDraft> atts = new ArrayList<>(draftAttachments);
        haptics.confirm(composerSendBtn);
        hideKeyboard(chatInput);
        if (autocompleteBox != null) autocompleteBox.setVisibility(View.GONE);
        final String sendKey = openConvId != null ? openConvId : "__new__";
        sendingConvIds.add(sendKey);
        updateComposerSendVisual();

        final String currentConv = openConvId;
        final String mode = (currentConv == null) ? "new" : composerTarget;
        final String proj = selectedProject;
        final String ws = selectedWorkspace;
        final String prov = selectedProvider;
        final String mdl = selectedModelId;
        final String eff = selectedEffort;
        final String appr = selectedApprovalMode;
        final String engineMode = ("gemini".equals(prov) && "acp".equals(chatEngine)) ? "acp" : "";
        final String curDs = activeTranscript != null ? activeTranscript.derivedState : "";
        final boolean waitingNow = isWaitingDerivedState(curDs)
            || (activeTranscript != null && activeTranscript.conversation != null && activeTranscript.conversation.isWaiting());
        final boolean convBusy = currentConv != null && activeTranscript != null && !waitingNow
            && ((activeTranscript.conversation != null && activeTranscript.conversation.isRunning())
                || (activeTranscript.queue != null && !activeTranscript.queue.items.isEmpty() && activeTranscript.queue.paused));
        final boolean shouldQueue = (currentConv != null && "reply".equals(mode) && !explicitSteer && (explicitQueue || convBusy));
        final boolean isLiveCodexSteer = explicitSteer && currentConv != null && currentConv.startsWith("provider:native:codex:");

        final boolean isNewOrFollowup = ("new".equals(mode) || ("followup".equals(mode) && currentConv != null)) && !shouldQueue;
        final String displayRaw = cleanRaw.isEmpty() ? "Inspect attached file(s)." : cleanRaw;
        draftTexts.remove(currentDraftKey());
        draftAttachmentsByConv.remove(currentDraftKey());
        if (chatInput != null) chatInput.setText("");
        for (Models.AttachmentDraft d : atts) {
            if (!d.id.isEmpty()) attachThumbs.remove(d.id);
        }
        draftAttachments.clear();
        renderAttachmentStrip();

        Models.ConversationItem tempConv = null;
        Models.TimelineItem optItem = null;
        Models.QueuedMessage optQueued = null;
        if (isNewOrFollowup) {
            tempConv = beginOptimisticNewChat(displayRaw, prompt, prov, mdl, eff, appr, proj);
            if (tempConv != null) {
                sendingConvIds.remove(sendKey);
                sendingConvIds.add(tempConv.id);
                updateComposerSendVisual();
            }
        } else if (shouldQueue && currentConv != null && activeTranscript != null) {
            if (activeTranscript.queue == null) activeTranscript.queue = new Models.QueueState();
            optQueued = new Models.QueuedMessage();
            optQueued.id = "_opt_q_" + System.currentTimeMillis();
            optQueued.text = displayRaw;
            optQueued.mode = "send";
            activeTranscript.queue.items.add(optQueued);
            if (activeTranscript.conversation != null) {
                activeTranscript.conversation.queuedCount = activeTranscript.queue.items.size();
            }
            lastBottomPeekSig = "";
            renderBottomLiveAndQueue(activeTranscript.conversation, activeTranscript);
        } else if (!shouldQueue && currentConv != null) {
            optItem = createOptimisticUserTurn(currentConv, prompt);
        }

        final Models.ConversationItem tempConvRef = tempConv;
        final Models.TimelineItem optItemRef = optItem;
        final Models.QueuedMessage optQueuedRef = optQueued;
        final String restoreRawText = cleanRaw;
        final String sendMode = isLiveCodexSteer ? "steer" : "send";

        netExec.execute(() -> {
            try {
                Models.ConversationItem opened = null;
                Models.QueueState updatedQueue = null;
                if (shouldQueue) {
                    updatedQueue = api.enqueueMessage(currentConv, prompt, mdl, eff, appr, atts, "send");
                } else if ("new".equals(mode)) {
                    opened = api.createConversation("", proj, ws, prov, mdl, eff, appr, prompt, atts, engineMode);
                } else if ("followup".equals(mode) && currentConv != null) {
                    opened = api.sendFollowup(currentConv, prompt, mdl, eff, appr, atts);
                } else if (currentConv != null) {
                    api.sendMessageInChat(currentConv, prompt, mdl, eff, appr, atts, sendMode);
                }
                final Models.ConversationItem resConv = opened;
                final Models.QueueState resQueue = updatedQueue;
                main.post(() -> {
                    if (destroyed) return;
                    sendingConvIds.remove(sendKey);
                    if (tempConvRef != null) sendingConvIds.remove(tempConvRef.id);
                    updateComposerSendVisual();
                    haptics.connected(rootFrame);
                    if (resQueue != null && activeTranscript != null && currentConv.equals(openConvId)) {
                        activeTranscript.queue = resQueue;
                        if (activeTranscript.conversation != null) activeTranscript.conversation.queuedCount = resQueue.items.size();
                        lastBottomPeekSig = "";
                        renderBottomLiveAndQueue(activeTranscript.conversation, activeTranscript);
                        toast("Queued (#" + resQueue.items.size() + ")");
                    }
                    if (tempConvRef != null) {
                        finishOptimisticNewChat(tempConvRef, resConv);
                    } else {
                        fetchConversations(false);
                        if (resConv != null && !resConv.id.isEmpty()) {
                            openConversation(resConv);
                        } else if (currentConv != null) {
                            fetchTranscript(currentConv, !shouldQueue);
                            main.removeCallbacks(pollRunnable);
                            main.postDelayed(pollRunnable, 750L);
                        }
                    }
                });
            } catch (Exception e) {
                main.post(() -> handleComposerSendFailure(
                    e, currentConv, prompt, mdl, eff, appr, atts, tempConvRef, optItemRef,
                    restoreRawText, sendMode, optQueuedRef, mode, shouldQueue));
            }
        });
    }

    private void submitQuestionCardAnswer(final String convId, final int qStepIndex, final String qSig,
                                          final String formattedAnswer,
                                          final Map<String, List<String>> answersMap,
                                          final UiWidgets.ActionCallback callback) {
        if (convId == null || convId.isEmpty()) {
            if (callback != null) callback.onComplete(false, "No conversation selected");
            return;
        }
        final String reqId = qStepIndex >= 0 ? ("askq:" + qStepIndex) : "";
        netExec.execute(() -> {
            try {
                final Models.PermissionResult res = api.resolvePermission(
                    convId, reqId, "accept", false, answersMap, false, formattedAnswer);
                if (res == null || !res.ok || !res.resolvedPopup || res.queuedMessage) {
                    throw new IllegalStateException("The answer was not confirmed. Check the chat before retrying.");
                }
                main.post(() -> {
                    if (destroyed) return;
                    if (qSig != null && !qSig.isEmpty()) answeredQuestionSigs.add(qSig);
                    if (formattedAnswer != null && !formattedAnswer.trim().isEmpty()) {
                        lastQuestionAnswerByConvId.put(convId, formattedAnswer.trim());
                    }
                    haptics.connected(rootFrame);
                    if (callback != null) callback.onComplete(true, res != null ? res.notice : "");
                    if (res != null && res.notice != null && !res.notice.isEmpty()) {
                        toast(res.notice);
                    }
                    if (convId.equals(openConvId)) {
                        fetchTranscript(convId, true);
                        fetchConversations(false);
                        main.removeCallbacks(pollRunnable);
                        main.postDelayed(pollRunnable, 700L);
                    }
                });
            } catch (Exception e) {
                final String errMsg = e.getMessage() != null ? e.getMessage() : "Request failed";
                main.post(() -> {
                    if (destroyed) return;
                    if (callback != null) callback.onComplete(false, errMsg);
                    toast("Submit failed: " + errMsg);
                });
            }
        });
    }

    private void resolvePermissionCardAction(final String convId, final String reqId, final String optId,
                                             final boolean cancelled, final Map<String, List<String>> answers,
                                             final UiWidgets.ActionCallback callback) {
        if (convId == null || convId.isEmpty()) {
            if (callback != null) callback.onComplete(false, "No conversation selected");
            return;
        }
        netExec.execute(() -> {
            try {
                final Models.PermissionResult res = api.resolvePermission(convId, reqId, optId, cancelled, answers);
                main.post(() -> {
                    if (destroyed) return;
                    if (reqId != null && !reqId.isEmpty()) resolvedPermIds.add(reqId);
                    haptics.connected(rootFrame);
                    if (callback != null) callback.onComplete(true, res != null ? res.notice : "");
                    if (res != null && res.notice != null && !res.notice.isEmpty()) {
                        toast(res.notice);
                    }
                    if (convId.equals(openConvId)) {
                        if (activeTranscript != null) {
                            activeTranscript.pendingPermissions.removeIf(p -> reqId != null && reqId.equals(p.requestId));
                            if (activeTranscript.pendingPermissions.isEmpty() && !cancelled) {
                                activeTranscript.derivedState = "running";
                                activeTranscript.isWorking = true;
                                activeTranscript.latestFocus = "Resuming\u2026";
                                if (activeTranscript.activeSinceMs <= 0L) activeTranscript.activeSinceMs = System.currentTimeMillis();
                            }
                            lastRenderedSig = "";
                            renderTranscriptUI(activeTranscript, false);
                        }
                        fetchTranscript(convId, false);
                        fetchConversations(false);
                        main.removeCallbacks(pollRunnable);
                        main.postDelayed(pollRunnable, 650L);
                    }
                });
            } catch (Exception e) {
                final String errMsg = e.getMessage() != null ? e.getMessage() : "Request failed";
                main.post(() -> {
                    if (destroyed) return;
                    if (callback != null) callback.onComplete(false, errMsg);
                    toast("Response failed: " + errMsg);
                });
            }
        });
    }

    private void sendDirectInCurrentChat(final String convId, final String rawPrompt) {
        if (convId == null || convId.isEmpty()) return;
        if (sendingConvIds.contains(convId)) {
            toast("Still sending previous message\u2026");
            return;
        }
        final String prompt = rawPrompt != null ? rawPrompt.trim() : "";
        if (prompt.isEmpty()) return;
        sendingConvIds.add(convId);
        updateComposerSendVisual();
        final Models.TimelineItem optRef = convId.equals(openConvId) ? createOptimisticUserTurn(convId, prompt) : null;
        final String mdl = selectedModelId;
        final String eff = selectedEffort;
        final String appr = selectedApprovalMode;

        netExec.execute(() -> {
            try {
                api.sendMessageInChat(convId, prompt, mdl, eff, appr, null, "send");
                main.post(() -> {
                    if (destroyed) return;
                    sendingConvIds.remove(convId);
                    updateComposerSendVisual();
                    haptics.connected(rootFrame);
                    fetchConversations(false);
                    if (convId.equals(openConvId)) {
                        fetchTranscript(convId, true);
                        main.removeCallbacks(pollRunnable);
                        main.postDelayed(pollRunnable, 700L);
                    }
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed) return;
                    sendingConvIds.remove(convId);
                    updateComposerSendVisual();
                    if (optRef != null && optRef == optimisticUserItem) {
                        optimisticTurnConvId = "";
                        optimisticUserItem = null;
                        if (convId.equals(openConvId)) {
                            if (lastServerTranscriptRef != null) {
                                activeTranscript = buildDisplayPayload(lastServerTranscriptRef);
                                lastRenderedSig = "";
                                renderTranscriptUI(activeTranscript, false, false);
                            } else if (activeTranscript != null) {
                                activeTranscript.items.remove(optRef);
                                lastRenderedSig = "";
                                renderTranscriptUI(activeTranscript, false, false);
                            }
                        }
                    }
                    toast("Send failed: " + e.getMessage());
                });
            }
        });
    }

    private void triggerStopTurn() {
        stopSpecificConversation(openConvId);
    }

    private void stopSpecificConversation(final String convId) {
        if (convId == null || convId.isEmpty() || convId.startsWith("_pending_") || stoppingConvIds.contains(convId)) return;
        stoppingConvIds.add(convId);
        if (convId.equals(openConvId)) updateComposerSendVisual();
        else renderHomeList(false);
        toast("Sending stop signal\u2026");
        netExec.execute(() -> {
            try {
                api.stopConversation(convId);
                main.post(() -> {
                    if (destroyed) return;
                    stoppingConvIds.remove(convId);
                    if (convId.equals(openConvId)) {
                        updateComposerSendVisual();
                        fetchTranscript(convId, false);
                    } else {
                        fetchConversations(false);
                    }
                    toast("Stop requested");
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed) return;
                    stoppingConvIds.remove(convId);
                    if (convId.equals(openConvId)) updateComposerSendVisual();
                    else renderHomeList(false);
                    toast("Stop signal failed: " + e.getMessage());
                });
            }
        });
    }

    private void fetchConversations(boolean forceToastIgnored) {
        if (!listFetchInFlight.compareAndSet(false, true)) {
            listFetchQueued = true;
            return;
        }
        loadingList = true;
        transcriptExec.execute(() -> {
            try {
                final List<Models.ConversationItem> active = api.listConversations(false);
                final List<Models.ConversationItem> arch = "archived".equals(listFilter)
                    ? api.listConversations(true) : archivedConversations;
                main.post(() -> {
                    listFetchInFlight.set(false);
                    if (destroyed) return;
                    hasCompletedAnyFetch = true;
                    loadingList = false;
                    listError = "";

                    Set<String> nowRunningIds = new LinkedHashSet<>();
                    for (Models.ConversationItem c : active) {
                        if (c.isRunning()) nowRunningIds.add(c.id);
                        if (c.isRunning() || c.isStopping() || c.isWaiting()) {
                            unreadFinishedIds.remove(c.id);
                        }
                    }
                    for (String prevRunId : prevRunningIds) {
                        if (api.isActiveFeedPartial()) continue;
                        if (!nowRunningIds.contains(prevRunId) && (!inChatScreen || !prevRunId.equals(openConvId))) {
                            unreadFinishedIds.add(prevRunId);
                        }
                    }
                    if (!api.isActiveFeedPartial()) prevRunningIds.clear();
                    prevRunningIds.addAll(nowRunningIds);
                    flushPendingOfflineDrafts();

                    long nowKeepMs = System.currentTimeMillis();
                    Set<String> activeIds = new HashSet<>();
                    for (Models.ConversationItem c : active) {
                        if (c.id != null) activeIds.add(c.id);
                    }
                    List<Models.ConversationItem> pendingLocal = conversationsCopyPendingOnly();
                    conversations.clear();
                    for (Models.ConversationItem c : pendingLocal) {
                        conversations.add(c);
                    }
                    java.util.Iterator<Map.Entry<String, Long>> it = recentLocalConvExpiry.entrySet().iterator();
                    while (it.hasNext()) {
                        Map.Entry<String, Long> en = it.next();
                        if (activeIds.contains(en.getKey()) || nowKeepMs > en.getValue()) {
                            it.remove();
                            recentLocalConvs.remove(en.getKey());
                        } else {
                            Models.ConversationItem lc = recentLocalConvs.get(en.getKey());
                            if (lc != null) conversations.add(lc);
                        }
                    }
                    conversations.addAll(active);
                    sortConversationsList(conversations);
                    if ("archived".equals(listFilter)) {
                        List<Models.ConversationItem> archSnapshot = new ArrayList<>(arch);
                        archivedConversations.clear();
                        for (Models.ConversationItem c : archSnapshot) {
                            if (c.archived) archivedConversations.add(c);
                        }
                        sortConversationsList(archivedConversations);
                    }
                    updateHomeConnState();
                    updateFilterStrip();
                    renderHomeList();
                    CybrWidgetProvider.updateSnapshot(MainActivity.this, conversations, api.getActiveLabel());
                    if (!startupMetaLoaded) {
                        startupMetaLoaded = true;
                        if (resumed && activeSse == null) {
                            startSseStream();
                        }
                        netExec.execute(() -> {
                            if (!api.isLastAgyInstalled()) {
                                try { api.checkHealth(); } catch (Exception e) { Log.w("CybrRemote", "Startup health check failed: " + e.getMessage()); }
                            }
                            if (api.getCachedProviderModels() == null) {
                                try {
                                    api.getProviderModels(false);
                                    main.post(() -> { if (!destroyed) syncComposerLabels(); });
                                } catch (Exception e) {
                                    Log.w("CybrRemote", "Initial model preload failed: " + e.getMessage());
                                }
                            }
                            try {
                                final List<Models.PromptMacroItem> loadedMacros = api.listPromptMacros();
                                main.post(() -> {
                                    if (!destroyed) onMacrosUpdated(loadedMacros);
                                });
                            } catch (Exception e) {
                                Log.w("CybrRemote", "Initial macros preload failed: " + e.getMessage());
                            }
                            loadProviderSettings(null);
                            refreshHomeCreditBadge(false);
                        });
                    }
                    if (listFetchQueued) {
                        listFetchQueued = false;
                        fetchConversations(false);
                    }
                });
            } catch (Exception e) {
                main.post(() -> {
                    listFetchInFlight.set(false);
                    if (destroyed) return;
                    hasCompletedAnyFetch = true;
                    loadingList = false;
                    listError = e.getMessage() != null ? e.getMessage() : "Connection failed";
                    updateHomeConnState();
                    renderHomeList();
                    if (resumed && activeSse == null) {
                        startSseStream();
                    }
                    if (listFetchQueued) {
                        listFetchQueued = false;
                        fetchConversations(false);
                    }
                });
            }
        });
    }

    private void schedulePrewarmTopChats() {
        // Transcripts load on-demand to avoid startup/home-scroll memory, CPU, and network contention.
    }

    private void fetchTranscript(final String convId, final boolean scrollOnInitial) {
        if (destroyed || convId == null || convId.isEmpty() || convId.startsWith("_pending_")) return;
        final long reqGen = openConvGen;
        if (transcriptFetchInFlight.get() && convId.equals(transcriptFetchInFlightConvId)) {
            if (!convId.equals(transcriptFetchQueuedId)) {
                transcriptFetchQueuedId = convId;
                transcriptScrollQueued = scrollOnInitial;
            } else if (scrollOnInitial) {
                transcriptScrollQueued = true;
            }
            return;
        }
        transcriptFetchInFlight.set(true);
        transcriptFetchInFlightConvId = convId;
        transcriptExec.execute(() -> {
            try {
                final Models.TranscriptPayload payload = api.getTranscript(convId, -1);
                main.post(() -> {
                    if (convId.equals(transcriptFetchInFlightConvId)) {
                        transcriptFetchInFlight.set(false);
                        transcriptFetchInFlightConvId = null;
                    }
                    if (destroyed) return;
                    if (reqGen != openConvGen || !convId.equals(openConvId)) {
                        String qId = transcriptFetchQueuedId;
                        boolean qScroll = transcriptScrollQueued;
                        transcriptFetchQueuedId = null;
                        transcriptScrollQueued = false;
                        if (qId != null && qId.equals(openConvId)) fetchTranscript(qId, qScroll);
                        return;
                    }
                    listError = "";
                    final boolean sameCachedObj = (payload == lastServerTranscriptRef);
                    if (!sameCachedObj) {
                        lastServerTranscriptRef = payload;
                    }
                    boolean hasActiveOpt = convId.equals(optimisticTurnConvId) && optimisticUserItem != null;
                    Models.TranscriptPayload display = buildDisplayPayload(payload);
                    activeTranscript = display;
                    if (hasActiveOpt && convId.equals(optimisticTurnConvId) && optimisticUserItem != null) {
                        main.removeCallbacks(pollRunnable);
                        main.postDelayed(pollRunnable, 550L);
                    }
                    if (display.context != null && !display.context.activeModel.isEmpty()
                            && !convId.equals(manualModelConvId)
                            && !(convId.equals(lastManualModelConvId) && (System.currentTimeMillis() - lastManualModelChangeAtMs) < 12000L)) {
                        String txProv = (display.conversation != null)
                            ? Models.normalizeProviderKey(display.conversation.provider)
                            : selectedProvider;
                        if (Models.isModelCompatibleWithProvider(display.context.activeModel, txProv)
                                && !display.context.activeModel.contains("-tiered-")
                                && !display.context.activeModel.equals(selectedModelId) && "reply".equals(composerTarget)) {
                            selectedModelId = display.context.activeModel;
                            selectedModelLabel = formatCatalogOrHumanLabel(txProv, display.context.activeModel);
                            syncComposerLabels();
                        }
                    }
                    boolean nowRunning = !isNonWorkingDerivedState(display.derivedState)
                        && ((display.conversation != null && display.conversation.isRunning()) || display.isWorking);
                    if (notifyOnComplete && wasOpenConvRunning && !nowRunning && !scrollOnInitial
                            && ("idle".equals(display.derivedState) || "completed".equals(display.derivedState))) {
                        haptics.confirm(rootFrame);
                    }
                    wasOpenConvRunning = nowRunning;
                    syncOpenConvToHomeList(display);
                    updateHomeConnState();
                    if (!sameCachedObj || hasActiveOpt || renderedTurnViews.isEmpty()) {
                        renderTranscriptUI(display, scrollOnInitial);
                    } else {
                        refreshLiveStatusUi(display.conversation, display);
                        renderBottomLiveAndQueue(display.conversation, display);
                    }
                    String qId = transcriptFetchQueuedId;
                    boolean qScroll = transcriptScrollQueued;
                    transcriptFetchQueuedId = null;
                    transcriptScrollQueued = false;
                    if (qId != null && qId.equals(openConvId)) {
                        fetchTranscript(qId, qScroll);
                    }
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (convId.equals(transcriptFetchInFlightConvId)) {
                        transcriptFetchInFlight.set(false);
                        transcriptFetchInFlightConvId = null;
                    }
                    if (destroyed) return;
                    if (reqGen != openConvGen || !convId.equals(openConvId)) {
                        String qId = transcriptFetchQueuedId;
                        boolean qScroll = transcriptScrollQueued;
                        transcriptFetchQueuedId = null;
                        transcriptScrollQueued = false;
                        if (qId != null && qId.equals(openConvId)) fetchTranscript(qId, qScroll);
                        return;
                    }
                    updateHomeConnState();
                    if (scrollOnInitial && activeTranscript == null && chatStreamCol != null) {
                        chatStreamCol.removeAllViews();
                        chatStreamCol.addView(UiWidgets.text(MainActivity.this,
                            "Failed to load conversation: " + e.getMessage(), 13.5f, theme.RED, false));
                    }
                    String qId = transcriptFetchQueuedId;
                    boolean qScroll = transcriptScrollQueued;
                    transcriptFetchQueuedId = null;
                    transcriptScrollQueued = false;
                    if (qId != null && qId.equals(openConvId)) {
                        fetchTranscript(qId, qScroll);
                    }
                });
            }
        });
    }

    private void syncOpenConvToHomeList(Models.TranscriptPayload payload) {
        if (payload == null || payload.conversation == null || payload.conversation.id == null || payload.conversation.id.isEmpty()) {
            return;
        }
        Models.ConversationItem updated = payload.conversation;
        List<Models.ConversationItem> targetList = updated.archived ? archivedConversations : conversations;
        Models.ConversationItem target = null;
        for (Models.ConversationItem c : targetList) {
            if (updated.id.equals(c.id)) {
                target = c;
                break;
            }
        }
        if (target == null) return;
        target.derivedState = !payload.derivedState.isEmpty() ? payload.derivedState : updated.derivedState;
        target.statusLabel = !payload.statusLabel.isEmpty() ? payload.statusLabel : updated.statusLabel;
        target.statusDetail = !payload.statusDetail.isEmpty() ? payload.statusDetail : updated.statusDetail;
        boolean nonWork = isNonWorkingDerivedState(target.derivedState);
        target.isWorking = !nonWork && (payload.isWorking || "running".equals(target.derivedState) || updated.isRunning());
        target.runState = target.isWorking ? "RUN_STATE_RUNNING"
            : ("stopping".equals(target.derivedState) ? "RUN_STATE_CANCELLING" : "RUN_STATE_IDLE");
        if (payload.activeSinceMs > 0L && target.isWorking) target.activeSinceMs = payload.activeSinceMs;
        else if (!target.isWorking) target.activeSinceMs = 0L;
        if (!payload.latestFocus.isEmpty()) target.currentFocus = payload.latestFocus;
        else if (!updated.currentFocus.isEmpty()) target.currentFocus = updated.currentFocus;
        else if (!target.isWorking) target.currentFocus = "";
        if (!updated.lastTool.isEmpty()) target.lastTool = updated.lastTool;
        if (updated.stepCount > 0) target.stepCount = updated.stepCount;
        else if (!payload.items.isEmpty()) target.stepCount = Math.max(target.stepCount, payload.items.size());
        if (!updated.lastReplySnippet.isEmpty()) target.lastReplySnippet = updated.lastReplySnippet;
        if (!updated.updateTime.isEmpty()) target.updateTime = updated.updateTime;
        if (payload.queue != null) target.queuedCount = payload.queue.items.size();
        if (payload.context != null) {
            if (!payload.context.activeModel.isEmpty()) target.activeModel = payload.context.activeModel;
            if (payload.context.contextPct > 0.0) target.contextPct = payload.context.contextPct;
        }
        if (target.isRunning()) prevRunningIds.add(target.id);
        else prevRunningIds.remove(target.id);
    }

    private void loadOlderTranscriptPage(final String convId, final String cursor) {
        if (loadingOlderTurns || cursor == null || cursor.isEmpty() || !convId.equals(openConvId)) return;
        final long reqGen = openConvGen;
        loadingOlderTurns = true;
        if (loadEarlierView instanceof TextView) {
            ((TextView) loadEarlierView).setText("Loading earlier turns\u2026");
        }
        transcriptExec.execute(() -> {
            try {
                final Models.TranscriptPayload older = api.getTranscriptPage(convId, cursor, 25);
                main.post(() -> {
                    loadingOlderTurns = false;
                    if (destroyed || reqGen != openConvGen || !convId.equals(openConvId) || activeTranscript == null) return;

                    Set<String> existingKeys = new HashSet<>();
                    for (Models.TimelineItem ti : olderPrefixItems) existingKeys.add(ti.kind + ":" + ti.stepIndex);
                    for (Models.TimelineItem ti : activeTranscript.items) existingKeys.add(ti.kind + ":" + ti.stepIndex);
                    List<Models.TimelineItem> dedupedOlder = new ArrayList<>();
                    for (Models.TimelineItem ti : older.items) {
                        String k = ti.kind + ":" + ti.stepIndex;
                        if (existingKeys.add(k)) dedupedOlder.add(ti);
                    }

                    olderNextCursor = older.nextCursor != null ? older.nextCursor : "";
                    olderPagesExhausted = olderNextCursor.isEmpty();
                    activeTranscript.nextCursor = olderNextCursor;
                    activeTranscript.hasMoreOlder = !olderPagesExhausted;

                    if (!dedupedOlder.isEmpty()) {
                        olderPrefixItems.addAll(0, dedupedOlder);
                        List<Models.TimelineItem> merged = new ArrayList<>(dedupedOlder.size() + activeTranscript.items.size());
                        merged.addAll(dedupedOlder);
                        merged.addAll(activeTranscript.items);
                        activeTranscript.items.clear();
                        activeTranscript.items.addAll(merged);

                        int addedCnt = dedupedOlder.size();
                        List<View> newViews = new ArrayList<>(addedCnt + renderedTurnViews.size());
                        List<String> newSigs = new ArrayList<>(addedCnt + renderedTurnSigs.size());
                        List<String> newKeys = new ArrayList<>(addedCnt + renderedTurnKeys.size());
                        for (Models.TimelineItem ti : dedupedOlder) {
                            newViews.add(null);
                            newSigs.add("");
                            newKeys.add(ti.kind + ":" + ti.stepIndex);
                        }
                        newViews.addAll(renderedTurnViews);
                        newSigs.addAll(renderedTurnSigs);
                        newKeys.addAll(renderedTurnKeys);
                        renderedTurnViews.clear();
                        renderedTurnViews.addAll(newViews);
                        renderedTurnSigs.clear();
                        renderedTurnSigs.addAll(newSigs);
                        renderedTurnKeys.clear();
                        renderedTurnKeys.addAll(newKeys);
                        oldestUnmountedIdx = Math.max(oldestUnmountedIdx + addedCnt, addedCnt - 1);
                        chunkScheduledGen = -1L;
                        chatAutoFollowBottom = false;
                    }
                    lastRenderedSig = "";
                    renderTranscriptUI(activeTranscript, false, false);
                });
            } catch (Exception e) {
                main.post(() -> {
                    loadingOlderTurns = false;
                    if (destroyed) return;
                    if (loadEarlierView instanceof TextView) {
                        ((TextView) loadEarlierView).setText("Load earlier turns");
                    }
                    toast("Failed to load earlier turns: " + e.getMessage());
                });
            }
        });
    }

    private void updateHomeConnState() {
        if (homeConnDot == null || homeConnLabel == null) return;
        String ep = api.getActiveLabel();
        boolean ok = !"Offline".equals(ep) && listError.isEmpty();
        boolean connecting = !ok && (!hasCompletedAnyFetch || loadingList);
        homeConnDot.setBackground(Theme.circle(ok ? theme.GREEN : (connecting ? theme.AMBER : theme.RED),
            Color.TRANSPARENT, 0));
        homeConnDot.setAlpha(1f);
        if (ok) {
            int runCt = 0;
            for (Models.ConversationItem c : conversations) {
                if (!c.archived && c.isRunning()) runCt++;
            }
            homeConnLabel.setText(api.isActiveFeedPartial() ? ep + " \u00b7 Syncing" :
                (runCt > 0 ? (ep + " \u00b7 " + runCt + " running") : ep));
            homeConnLabel.setTextColor(api.isActiveFeedPartial() ? theme.AMBER : (runCt > 0 ? theme.GREEN : theme.FAINT));
        } else if (connecting) {
            homeConnLabel.setText(conversations.isEmpty() ? "Connecting\u2026" : "Cached \u00b7 Connecting\u2026");
            homeConnLabel.setTextColor(theme.FAINT);
        } else {
            homeConnLabel.setText("Offline");
            homeConnLabel.setTextColor(theme.RED);
        }
    }

    private void startPulseAnimation() {
        if (pulseAnim != null) pulseAnim.cancel();
        pulseAnim = ValueAnimator.ofFloat(1f, 0.35f);
        pulseAnim.setDuration(950);
        pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.addUpdateListener(a -> {
            float v = (Float) a.getAnimatedValue();
            float haloPhase = Math.max(0f, Math.min(1f, (1f - v) / 0.65f));
            if (inChatScreen) {
                if (chatStatusDot != null && chatStatusDot.getVisibility() == View.VISIBLE) {
                    if (chatStatusHalo != null && chatDotShouldPulse) {
                        chatStatusHalo.setPulse(haloPhase);
                    } else {
                        chatStatusDot.setAlpha(1f);
                    }
                }
                if (liveWorkingStreamRow != null && liveWorkingStreamRow.getParent() != null) {
                    View pDot = liveWorkingStreamRow.findViewWithTag("pulse_dot");
                    if (pDot != null) pDot.setAlpha(v);
                }
                if (chatStreamCol != null && wasOpenConvRunning) {
                    View hDot = chatStreamCol.findViewWithTag("pulse_halo_dot");
                    if (hDot != null && hDot.getBackground() instanceof Theme.HaloDotDrawable) {
                        ((Theme.HaloDotDrawable) hDot.getBackground()).setPulse(haloPhase);
                    }
                }
                if (chatLiveDockDot != null && chatLiveDock != null && chatLiveDock.getVisibility() == View.VISIBLE) {
                    chatLiveDockDot.setAlpha(v);
                }
            } else {
                if (homeDockActiveDot != null && homeDockActiveDot.getVisibility() == View.VISIBLE
                        && homeDockActiveHalo != null) {
                    homeDockActiveHalo.setPulse(haloPhase);
                }
                for (HomeRowHolder h : homeRowHolders.values()) {
                    if (h.statusDot != null && h.statusDot.getVisibility() == View.VISIBLE
                            && h.statusDot.getParent() != null
                            && h.statusDotHalo != null && h.statusDotHalo.isHaloActive()) {
                        h.statusDotHalo.setPulse(haloPhase);
                    }
                }
            }
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastLiveTimerTickMs >= 950L) {
                lastLiveTimerTickMs = nowMs;
                if (inChatScreen && wasOpenConvRunning && chatStreamCol != null) {
                    UiWidgets.updateLiveTimers(chatStreamCol);
                    if (chatLiveDock != null && chatLiveDock.getVisibility() == View.VISIBLE) {
                        UiWidgets.updateLiveTimers(chatLiveDock);
                    }
                    if (chatSwarmStripCol != null && chatSwarmStripScroll != null && chatSwarmStripScroll.getVisibility() == View.VISIBLE) {
                        UiWidgets.updateLiveTimers(chatSwarmStripCol);
                    }
                    if (activeTranscript != null && activeTranscript.conversation != null) {
                        updateChatHeaderState(activeTranscript.conversation, activeTranscript);
                    }
                } else if (!inChatScreen && homeListCol != null) {
                    UiWidgets.updateLiveTimers(homeListCol);
                }
            }
        });
        pulseAnim.start();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (mediaViewer != null && mediaViewer.isVisible()) {
            mediaViewer.dismiss();
            return;
        }
        if (sheets != null && sheets.closeTopmost()) return;
        if (inChatScreen) {
            if (autocompleteBox != null && autocompleteBox.getVisibility() == View.VISIBLE) {
                autocompleteBox.setVisibility(View.GONE);
                return;
            }
            if (chatFindBar != null && chatFindBar.getVisibility() == View.VISIBLE) {
                toggleChatFind(false, "");
                return;
            }
            if (turnSelectMode) {
                toggleTurnSelectMode(false);
                return;
            }
            closeChatToHome();
            return;
        }
        if (homeSelectMode) {
            toggleHomeSelectMode(false);
            return;
        }
        if (searchVisible) {
            toggleHomeSearch(false);
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------- SHEETSCONTROLLER HOST API ----

    @Override public Theme theme() { return theme; }
    @Override public Haptics haptics() { return haptics; }
    @Override public ApiClient api() { return api; }
    @Override public SharedPreferences prefs() { return prefs; }
    @Override public List<Models.ConversationItem> getConversations() { return conversations; }
    @Override public int getInsetTop() { return insetTop; }
    @Override public int getInsetBottom() { return insetBottom; }
    @Override public boolean isKeepAwake() { return keepAwake; }
    @Override public void setKeepAwake(boolean v) {
        keepAwake = v;
        prefs.edit().putBoolean("keepAwake", v).apply();
        applyKeepAwakeFlag();
    }
    @Override public boolean isShowThinking() { return showThinking; }
    @Override public void setShowThinking(boolean v) {
        showThinking = v;
        prefs.edit().putBoolean("showThinking", v).apply();
    }
    @Override public boolean isShowTools() { return showTools; }
    @Override public void setShowTools(boolean v) {
        showTools = v;
        prefs.edit().putBoolean("showToolCalls", v).apply();
    }
    @Override public boolean isFullProgressMode() { return fullProgressMode; }
    @Override public void setFullProgressMode(boolean full) {
        fullProgressMode = full;
        prefs.edit().putBoolean("fullProgressMode", full).apply();
        expandedActivitySteps.clear();
        lastRenderedSig = "";
        if (inChatScreen && activeTranscript != null) {
            renderTranscriptUI(activeTranscript, false, false);
        }
    }
    @Override public void onOpenFindInChat() {
        if (inChatScreen) toggleChatFind(true, "");
    }
    @Override public void onOpenManageCurrentConversation() {
        if (activeTranscript != null && activeTranscript.conversation != null) {
            sheets.showManageConversationSheet(activeTranscript.conversation);
        } else {
            sheets.showSettingsSheet();
        }
    }
    @Override public void loadFullStepDetail(final String convId, final String stepId, final SheetsController.FullStepCallback cb) {
        runBridgeCall(() -> api.getFullStepDetail(convId, stepId),
            detail -> { if (cb != null) cb.onLoaded(detail, null); },
            err -> { if (cb != null) cb.onLoaded(null, err); });
    }
    @Override public boolean isNotifyOnComplete() { return notifyOnComplete; }
    @Override public void setNotifyOnComplete(boolean v) {
        notifyOnComplete = v;
        prefs.edit().putBoolean("notifyOnComplete", v).apply();
    }
    @Override public String getOpenConvId() { return openConvId != null ? openConvId : ""; }

    @Override
    public void loadSubagentTranscript(final String convId, final String subagentId, final SheetsController.SubagentTranscriptCallback cb) {
        runBridgeCall(() -> api.getSubagentTranscript(convId, subagentId),
            p -> cb.onLoaded(p, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void onSendMessageToSubagent(final String subagentConvId, final String text, final Runnable onSent) {
        if (subagentConvId == null || subagentConvId.isEmpty() || text == null || text.trim().isEmpty()) {
            if (onSent != null) onSent.run();
            return;
        }
        runBridgeCall(() -> {
            api.sendMessageInChat(subagentConvId, text.trim(), null);
            return null;
        }, ignored -> {
            haptics.connected(rootFrame);
            toast("Sent to subagent");
            if (onSent != null) onSent.run();
        }, err -> {
            toast("Subagent message failed: " + err);
            if (onSent != null) onSent.run();
        });
    }

    @Override
    public void runGitAction(final String convId, final String workspace, final String action,
                             final String filePath, final String message, final boolean stageAll,
                             final SheetsController.GitDiffCallback cb) {
        runBridgeCall(() -> api.runGitAction(convId, workspace, action, filePath, message, stageAll),
            repos -> cb.onLoaded(repos, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void onRunSlashCommand(final String convId, final String command) {
        executeSlashCommand(convId, command, "");
    }

    @Override
    public void onClearQueue(final String convId) {
        clearQueueForConv(convId);
    }

    @Override
    public void onForkConversationWithPrompt(final String convId, final String prompt) {
        if (convId == null || convId.isEmpty()) return;
        if (forkOrHandoffInFlight) {
            toast("Already in progress\u2026");
            return;
        }
        forkOrHandoffInFlight = true;
        toast("Forking branch with prompt\u2026");
        runBridgeCall(() -> api.sendFollowup(convId, prompt, selectedModelId, selectedEffort, selectedApprovalMode, null),
            forked -> {
                forkOrHandoffInFlight = false;
                fetchConversations(false);
                if (forked != null && !forked.id.isEmpty()) openConversation(forked);
            }, err -> {
                forkOrHandoffInFlight = false;
                toast("Fork failed: " + err);
            });
    }

    @Override
    public void onQueueOrEditPrompt(final String prompt) {
        if (chatInput == null || prompt == null) return;
        if (inChatScreen && openConvId != null && "new".equals(composerTarget)) {
            setComposerTarget("reply");
        }
        chatInput.setText(prompt);
        chatInput.setSelection(prompt.length());
        chatInput.requestFocus();
        showKeyboard(chatInput);
        updateComposerSendVisual();
    }

    private void executeSlashCommand(final String convId, final String command, final String args) {
        if (convId == null || convId.isEmpty()) return;
        toast("Running /" + command + "\u2026");
        runBridgeCall(() -> { api.runChatCommand(convId, command, args); return null; },
            ignored -> {
                haptics.confirm(rootFrame);
                toast("/" + command + " started");
                if (convId.equals(openConvId)) {
                    fetchTranscript(convId, false);
                    main.removeCallbacks(pollRunnable);
                    main.postDelayed(pollRunnable, 900L);
                }
            }, "/" + command + " failed: ");
    }

    private void applyQueueResult(final String convId, final Models.QueueState q) {
        if (q == null || !convId.equals(openConvId) || activeTranscript == null) return;
        activeTranscript.queue = q;
        if (activeTranscript.conversation != null) activeTranscript.conversation.queuedCount = q.items.size();
        lastBottomPeekSig = "";
        renderBottomLiveAndQueue(activeTranscript.conversation, activeTranscript);
        fetchConversations(false);
    }

    private void toggleQueuePaused(final String convId, final boolean paused) {
        runBridgeCall(() -> api.setQueuePaused(convId, paused),
            q -> applyQueueResult(convId, q), "Queue error: ");
    }

    private void clearQueueForConv(final String convId) {
        runBridgeCall(() -> api.clearQueue(convId),
            q -> applyQueueResult(convId, q), "Clear queue failed: ");
    }

    private void updateQueuedText(final String convId, final String qid, final String text) {
        runBridgeCall(() -> api.updateQueuedItem(convId, qid, text, ""),
            q -> applyQueueResult(convId, q), "Update failed: ");
    }

    private void moveQueuedItemUp(final String convId, final String qid) {
        runBridgeCall(() -> api.updateQueuedItem(convId, qid, null, "up"),
            q -> applyQueueResult(convId, q), "Move failed: ");
    }

    private void sendQueuedNow(final String convId, final String qid, final String action, final String editedText) {
        runBridgeCall(() -> api.sendQueuedItemNow(convId, qid, action, editedText),
            q -> {
                applyQueueResult(convId, q);
                if (convId.equals(openConvId)) {
                    fetchTranscript(convId, true);
                    main.removeCallbacks(pollRunnable);
                    main.postDelayed(pollRunnable, 900L);
                }
            }, "Send failed: ");
    }

    private void removeQueuedItem(final String convId, final String qid) {
        runBridgeCall(() -> api.deleteQueuedItem(convId, qid),
            q -> applyQueueResult(convId, q), "Remove failed: ");
    }
    @Override public boolean isHomeSortByRecent() { return homeSortByRecent; }
    @Override public void setHomeSortByRecent(boolean v) {
        homeSortByRecent = v;
        prefs.edit().putBoolean("homeSortByRecent", v).apply();
        sortConversationsList(conversations);
        sortConversationsList(archivedConversations);
        renderHomeList(true);
    }
    @Override public String getChatEngine() { return chatEngine; }
    @Override public void setChatEngine(String engine) {
        chatEngine = "acp".equalsIgnoreCase(engine) ? "acp" : "desktop";
        prefs.edit().putString("chatEngine", chatEngine).apply();
        syncComposerLabels();
        pushSingleProviderSettingToBridge("gemini", chatEngine, getProviderModelId("gemini"),
            getProviderEffort("gemini"), getProviderApprovalMode("gemini"));
    }
    @Override public void onSendBtwToMainChat(String text) {
        if (openConvId != null && text != null && !text.trim().isEmpty()) {
            sendDirectInCurrentChat(openConvId, text.trim());
        }
    }
    @Override public void onBackdropBlurProgress(float progress) {
        if (contentStage == null) return;
        float p = Math.max(0f, Math.min(1f, progress));
        float maxR = "subtle".equals(glassMode) ? dp(6) : dp(10);
        float targetPx = Math.round(p * maxR);
        if (Build.VERSION.SDK_INT >= 31 && (Math.abs(targetPx - lastBlurPx) >= 1.0f || (targetPx <= 0.5f && lastBlurPx > 0.5f))) {
            lastBlurPx = targetPx;
            if (targetPx <= 0.5f) {
                contentStage.setRenderEffect(null);
            } else {
                contentStage.setRenderEffect(
                    RenderEffect.createBlurEffect(targetPx, targetPx, Shader.TileMode.CLAMP));
            }
        }
        float sc = 1f - (0.024f * p);
        contentStage.setScaleX(sc);
        contentStage.setScaleY(sc);
    }
    @Override public View getBlurStageView() { return contentStage; }
    @Override public GiBackdropView getGiBackdropView() { return giBackdrop; }
    @Override public String getGlassMode() { return glassMode; }
    @Override public boolean isTransparentGlass() { return transparentGlass; }
    @Override public void setTransparentGlass(boolean on) {
        if (transparentGlass == on) return;
        transparentGlass = on;
        prefs.edit().putBoolean("transparentGlass", on).apply();
        applyWindowGlassBackdrop();
        if (sheets != null) sheets.onGlassModeChanged(glassMode);
    }
    @Override public void setGlassMode(String mode) {
        glassMode = "subtle".equals(mode) ? "subtle" : "full";
        prefs.edit().putString("glassMode", glassMode).apply();
        if (giBackdrop != null) {
            giBackdrop.setIntensity("subtle".equals(glassMode) ? 0.45f : 1.0f);
        }
        applyWindowGlassBackdrop();
        float barBlur = "subtle".equals(glassMode) ? 14f : 24f;
        float lensBlur = "subtle".equals(glassMode) ? 7f : 11f;
        if (homeTopBlur != null) homeTopBlur.setBlurRadiusPx(barBlur);
        if (chatTopBlur != null) chatTopBlur.setBlurRadiusPx(barBlur);
        if (chatBottomBlur != null) chatBottomBlur.setBlurRadiusPx(barBlur);
        for (LiquidGlassLensView l : homeLenses) {
            if (l != null) l.setBlurRadiusPx(lensBlur);
        }
        for (LiquidGlassLensView l : chatLenses) {
            if (l != null) l.setBlurRadiusPx(lensBlur);
        }
        if (homeRefreshLens != null) homeRefreshLens.setBlurRadiusPx(lensBlur);
        if (chatComposerLens != null) chatComposerLens.setBlurRadiusPx(lensBlur);
        if (chatScrollOrbLens != null) chatScrollOrbLens.setBlurRadiusPx(lensBlur);
        if (sheets != null) sheets.onGlassModeChanged(glassMode);
        lastBlurPx = -1f;
        onBackdropBlurProgress((sheets != null && sheets.isAnyOpen()) ? 1f : 0f);
    }
    private void syncComposerLabels() {
        String modelDisp = selectedModelLabel != null && !selectedModelLabel.isEmpty()
            ? selectedModelLabel : Models.formatModelHuman(selectedModelId);
        boolean showEffInChip = "codex".equalsIgnoreCase(selectedProvider)
            || "claude".equalsIgnoreCase(selectedProvider)
            || "acp".equalsIgnoreCase(chatEngine)
            || (inChatScreen && activeTranscript != null && activeTranscript.conversation != null
                && "acp".equalsIgnoreCase(activeTranscript.conversation.source));
        String effDisp = (selectedEffort != null && !selectedEffort.isEmpty() && showEffInChip)
            ? (" (" + selectedEffort + ")") : "";
        String normMode = Models.normalizeApprovalMode(selectedApprovalMode);
        boolean isYolo = "yolo".equals(normMode);
        String modeSuffix = isYolo ? " \u00b7 YOLO"
            : ("auto".equals(normMode) ? " \u00b7 Auto" : "");
        String pillLabel = modelDisp + effDisp + modeSuffix;
        String ic = "claude".equalsIgnoreCase(selectedProvider) ? "claude"
            : ("codex".equalsIgnoreCase(selectedProvider) ? "codex" : "gemini");
        int pvCol = "claude".equalsIgnoreCase(selectedProvider) ? theme.AMBER
            : ("codex".equalsIgnoreCase(selectedProvider) ? theme.GREEN : theme.BLUE_TEXT);

        if (composerModelLabel != null) {
            composerModelLabel.setText(pillLabel);
            composerModelLabel.setTextColor(isYolo && !theme.lightMode ? theme.AMBER : theme.INK);
        }
        if (composerModelIcon != null) {
            composerModelIcon.setImageDrawable(new AgIcons(isYolo ? "bolt" : ic, isYolo ? theme.AMBER : pvCol).size(dp(12)));
        }
        if (composerModelPill != null) {
            int pillBg = (isYolo && !theme.lightMode)
                ? Theme.withAlpha(theme.AMBER, 26)
                : Color.TRANSPARENT;
            composerModelPill.setBackground(Theme.hoverBg(pillBg, Theme.withAlpha(theme.INK, 16), dp(99)));
        }
        if (homeFabProviderIcon != null) {
            homeFabProviderIcon.setImageDrawable(new AgIcons(ic, pvCol).size(dp(15)));
        }
        if (projectBarLabel != null && openConvId == null) {
            String pDisp = (selectedWorkspace != null && !selectedWorkspace.isEmpty()) ? selectedWorkspace : selectedProject;
            projectBarLabel.setText(pDisp);
        }
    }

    private String formatCatalogOrHumanLabel(String provider, String modelId) {
        if (modelId == null || modelId.isEmpty()) return Models.formatModelHuman("");
        List<Models.ProviderModelCatalog> cats = api.getCachedProviderModels();
        if (cats != null) {
            String pKey = "claude".equals(Models.normalizeProviderKey(provider))
                ? "claude-code" : Models.normalizeProviderKey(provider);
            for (Models.ProviderModelCatalog cat : cats) {
                if (pKey.equals(cat.id)) {
                    for (Models.ProviderModelSpec m : cat.models) {
                        if (modelId.equals(m.id) && m.label != null && !m.label.trim().isEmpty()) {
                            return m.label.trim();
                        }
                    }
                }
            }
        }
        return Models.formatModelHuman(modelId);
    }

    private String bestDefaultModelForProvider(String provider) {
        String p = Models.normalizeProviderKey(provider);
        List<Models.ProviderModelCatalog> cats = api.getCachedProviderModels();
        if (cats != null) {
            String pKey = "claude".equals(p) ? "claude-code" : p;
            for (Models.ProviderModelCatalog cat : cats) {
                if (pKey.equals(cat.id) && !cat.models.isEmpty()) {
                    for (Models.ProviderModelSpec m : cat.models) {
                        if (m.isDefault && Models.isModelCompatibleWithProvider(m.id, p)) {
                            return m.id;
                        }
                    }
                    for (Models.ProviderModelSpec m : cat.models) {
                        if (Models.isModelCompatibleWithProvider(m.id, p)) {
                            return m.id;
                        }
                    }
                }
            }
        }
        return Models.defaultModelIdForProvider(p);
    }

    private void applyPreferredModelForProvider(String provider) {
        String p = Models.normalizeProviderKey(provider);
        String savedPref = prefs.getString("preferredModel_" + p, "");
        String nextId = (Models.isModelCompatibleWithProvider(savedPref, p) && !savedPref.contains("-tiered-"))
            ? savedPref : bestDefaultModelForProvider(p);
        selectedModelId = nextId;
        selectedModelLabel = formatCatalogOrHumanLabel(p, nextId);
    }

    @Override public String getModelId() { return selectedModelId; }
    @Override public String getModelLabel() { return selectedModelLabel; }

    @Override
    public void onSetModel(String modelId, String modelLabel) {
        selectedModelId = modelId;
        selectedModelLabel = (modelLabel != null && !modelLabel.trim().isEmpty())
            ? modelLabel.trim() : formatCatalogOrHumanLabel(selectedProvider, modelId);
        String p = Models.normalizeProviderKey(selectedProvider);
        if (openConvId != null && !openConvId.isEmpty()) {
            manualModelConvId = openConvId;
            lastManualModelConvId = openConvId;
            lastManualModelChangeAtMs = System.currentTimeMillis();
        }
        prefs.edit()
            .putString("modelId", selectedModelId)
            .putString("modelLabel", selectedModelLabel)
            .putString("preferredModel_" + p, selectedModelId)
            .apply();
        syncComposerLabels();
        syncActiveChatModelToHeaderAndBridge(true);
        pushSingleProviderSettingToBridge(p, "gemini".equals(p) ? chatEngine : "",
            selectedModelId, getProviderEffort(p), getProviderApprovalMode(p));
    }

    private void toggleQuickYoloForActiveProvider() {
        String norm = Models.normalizeApprovalMode(selectedApprovalMode);
        String next = "yolo".equals(norm) ? "ask" : "yolo";
        String pvName = "claude".equalsIgnoreCase(selectedProvider) ? "Claude"
            : ("codex".equalsIgnoreCase(selectedProvider) ? "Codex"
            : ("acp".equalsIgnoreCase(chatEngine) ? "Gemini ACP" : "Gemini"));
        Runnable applyToggle = () -> {
            if ("yolo".equals(next)) haptics.confirm(rootFrame);
            else haptics.tick(rootFrame);
            setSelectedApprovalMode(next);
            if ("yolo".equals(next)) {
                toast("YOLO Mode ON for " + pvName);
            } else {
                toast("YOLO Mode OFF \u00b7 Ask Approvals (" + pvName + ")");
            }
        };
        if ("yolo".equals(next) && sheets != null) {
            haptics.tick(rootFrame);
            sheets.showConfirmSheet(
                "Enable YOLO Mode?",
                "Auto-approve commands and file edits without prompting for " + pvName + ".",
                "Enable YOLO",
                true,
                applyToggle);
            return;
        }
        applyToggle.run();
    }

    @Override public String getSelectedProvider() { return selectedProvider; }
    @Override public void setSelectedProvider(String provider) {
        String norm = Models.normalizeProviderKey(provider);
        selectedProvider = norm;
        selectedEffort = prefs.getString("preferredEffort_" + norm, "codex".equals(norm) || "claude".equals(norm) ? "high" : "");
        selectedApprovalMode = getProviderApprovalMode(norm);
        if (!Models.isModelCompatibleWithProvider(selectedModelId, norm) || selectedModelId.contains("-tiered-")) {
            applyPreferredModelForProvider(norm);
            prefs.edit()
                .putString("selectedProvider", norm)
                .putString("modelId", selectedModelId)
                .putString("modelLabel", selectedModelLabel)
                .putString("selectedEffort", selectedEffort)
                .putString("selectedApprovalMode", selectedApprovalMode)
                .apply();
        } else {
            prefs.edit()
                .putString("selectedProvider", norm)
                .putString("selectedEffort", selectedEffort)
                .putString("selectedApprovalMode", selectedApprovalMode)
                .apply();
        }
        syncComposerLabels();
    }

    @Override public String getSelectedEffort() { return selectedEffort; }
    @Override public void setSelectedEffort(String effort) {
        selectedEffort = effort != null ? effort : "";
        String p = Models.normalizeProviderKey(selectedProvider);
        prefs.edit()
            .putString("selectedEffort", selectedEffort)
            .putString("preferredEffort_" + p, selectedEffort)
            .apply();
        syncComposerLabels();
        syncActiveChatModelToHeaderAndBridge();
        pushSingleProviderSettingToBridge(p, "gemini".equals(p) ? chatEngine : "",
            getProviderModelId(p), selectedEffort, getProviderApprovalMode(p));
    }

    @Override public String getSelectedApprovalMode() { return selectedApprovalMode; }
    @Override public void setSelectedApprovalMode(String mode) {
        selectedApprovalMode = Models.normalizeApprovalMode(mode);
        String p = Models.normalizeProviderKey(selectedProvider);
        prefs.edit()
            .putString("selectedApprovalMode", selectedApprovalMode)
            .putString("preferredApprovalMode_" + p, selectedApprovalMode)
            .apply();
        syncComposerLabels();
        syncActiveChatModelToHeaderAndBridge();
        pushSingleProviderSettingToBridge(p, "gemini".equals(p) ? chatEngine : "",
            getProviderModelId(p), getProviderEffort(p), selectedApprovalMode);
    }

    @Override public String getProviderApprovalMode(String provider) {
        String p = Models.normalizeProviderKey(provider);
        return Models.normalizeApprovalMode(prefs.getString("preferredApprovalMode_" + p,
            p.equals(Models.normalizeProviderKey(selectedProvider)) ? selectedApprovalMode : "ask"));
    }

    @Override public String getProviderEffort(String provider) {
        String p = Models.normalizeProviderKey(provider);
        String def = p.equals(Models.normalizeProviderKey(selectedProvider)) ? selectedEffort : "high";
        return prefs.getString("preferredEffort_" + p, def);
    }

    @Override public String getProviderModelId(String provider) {
        String p = Models.normalizeProviderKey(provider);
        String saved = prefs.getString("preferredModel_" + p, "");
        if (Models.isModelCompatibleWithProvider(saved, p) && !saved.contains("-tiered-")) return saved;
        if (p.equals(Models.normalizeProviderKey(selectedProvider)) && Models.isModelCompatibleWithProvider(selectedModelId, p)) {
            return selectedModelId;
        }
        return Models.defaultModelIdForProvider(p);
    }

    @Override public void setProviderApprovalMode(String provider, String mode) {
        String p = Models.normalizeProviderKey(provider);
        String norm = Models.normalizeApprovalMode(mode);
        prefs.edit().putString("preferredApprovalMode_" + p, norm).apply();
        if (p.equals(Models.normalizeProviderKey(selectedProvider))) {
            setSelectedApprovalMode(norm);
        } else {
            pushSingleProviderSettingToBridge(p, "gemini".equals(p) ? chatEngine : "",
                getProviderModelId(p), getProviderEffort(p), norm);
        }
    }

    @Override public void setProviderSettings(String provider, String engine, String model, String effort, String approvalMode) {
        String p = Models.normalizeProviderKey(provider);
        String normAppr = Models.normalizeApprovalMode(approvalMode);
        String cleanEff = effort != null ? effort.trim() : "";
        String cleanMdl = (model != null && !model.trim().isEmpty()) ? model.trim() : getProviderModelId(p);
        SharedPreferences.Editor ed = prefs.edit()
            .putString("preferredModel_" + p, cleanMdl)
            .putString("preferredEffort_" + p, cleanEff)
            .putString("preferredApprovalMode_" + p, normAppr);
        if ("gemini".equals(p) && engine != null && !engine.trim().isEmpty()) {
            chatEngine = "acp".equalsIgnoreCase(engine) ? "acp" : "desktop";
            ed.putString("chatEngine", chatEngine);
        }
        ed.apply();
        if (p.equals(Models.normalizeProviderKey(selectedProvider))) {
            boolean modelChanged = !cleanMdl.equalsIgnoreCase(selectedModelId);
            selectedModelId = cleanMdl;
            selectedModelLabel = formatCatalogOrHumanLabel(p, cleanMdl);
            selectedEffort = cleanEff;
            selectedApprovalMode = normAppr;
            prefs.edit()
                .putString("modelId", selectedModelId)
                .putString("modelLabel", selectedModelLabel)
                .putString("selectedEffort", selectedEffort)
                .putString("selectedApprovalMode", selectedApprovalMode)
                .apply();
            syncComposerLabels();
            syncActiveChatModelToHeaderAndBridge(modelChanged);
        }
        pushSingleProviderSettingToBridge(p, "gemini".equals(p) ? chatEngine : "", cleanMdl, cleanEff, normAppr);
    }

    @Override public void setYoloAllProviders(boolean yolo) {
        String next = yolo ? "yolo" : "ask";
        SharedPreferences.Editor ed = prefs.edit();
        for (String p : new String[]{"gemini", "codex", "claude"}) {
            ed.putString("preferredApprovalMode_" + p, next);
        }
        selectedApprovalMode = next;
        ed.putString("selectedApprovalMode", next).apply();
        syncComposerLabels();
        syncActiveChatModelToHeaderAndBridge();
        netExec.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("yoloAll", yolo);
                api.updateProviderSettings(body);
            } catch (Exception e) {
                Log.w("CybrRemote", "updateProviderSettings(yoloAll) failed: " + e.getMessage());
            }
        });
        toast(yolo ? "YOLO Mode enabled for all providers" : "YOLO Mode disabled (Ask Approvals)");
    }

    @Override public void loadProviderSettings(final Runnable onLoaded) {
        netExec.execute(() -> {
            try {
                Map<String, Models.ProviderSetting> map = api.getProviderSettings();
                main.post(() -> {
                    if (destroyed) return;
                    if (map != null && !map.isEmpty()) {
                        SharedPreferences.Editor ed = prefs.edit();
                        for (Models.ProviderSetting ps : map.values()) {
                            if (ps == null) continue;
                            String p = Models.normalizeProviderKey(ps.id);
                            if (!ps.model.isEmpty() && Models.isModelCompatibleWithProvider(ps.model, p)) {
                                ed.putString("preferredModel_" + p, ps.model);
                            }
                            if (ps.effort != null) ed.putString("preferredEffort_" + p, ps.effort);
                            if (!ps.approvalMode.isEmpty()) {
                                ed.putString("preferredApprovalMode_" + p, Models.normalizeApprovalMode(ps.approvalMode));
                            }
                            if ("gemini".equals(p) && !ps.engine.isEmpty()) {
                                chatEngine = "acp".equalsIgnoreCase(ps.engine) ? "acp" : "desktop";
                                ed.putString("chatEngine", chatEngine);
                            }
                        }
                        ed.apply();
                        if (!inChatScreen) {
                            String curP = Models.normalizeProviderKey(selectedProvider);
                            Models.ProviderSetting curRemote = map.get(curP);
                            if (curRemote != null) {
                                if (!curRemote.model.isEmpty() && Models.isModelCompatibleWithProvider(curRemote.model, curP)) {
                                    selectedModelId = curRemote.model;
                                    selectedModelLabel = formatCatalogOrHumanLabel(curP, selectedModelId);
                                }
                                selectedEffort = curRemote.effort != null ? curRemote.effort : selectedEffort;
                                selectedApprovalMode = !curRemote.approvalMode.isEmpty()
                                    ? Models.normalizeApprovalMode(curRemote.approvalMode) : selectedApprovalMode;
                            }
                            syncComposerLabels();
                        }
                    }
                    if (onLoaded != null) onLoaded.run();
                });
            } catch (Exception e) {
                Log.w("CybrRemote", "getProviderSettings failed: " + e.getMessage());
                if (onLoaded != null) main.post(() -> { if (!destroyed) onLoaded.run(); });
            }
        });
    }

    @Override public void onOpenProviderSettingsSheet(String focusProvider) {
        sheets.showProviderSettingsSheet(focusProvider);
    }

    private void pushSingleProviderSettingToBridge(final String prov, final String engine,
                                                   final String model, final String effort,
                                                   final String approvalMode) {
        netExec.execute(() -> {
            try {
                JSONObject s = new JSONObject();
                if ("gemini".equals(prov) && engine != null && !engine.isEmpty()) s.put("engine", engine);
                if (model != null && !model.isEmpty()) s.put("model", model);
                if (effort != null) s.put("effort", effort);
                if (approvalMode != null && !approvalMode.isEmpty()) s.put("approvalMode", approvalMode);
                JSONObject body = new JSONObject();
                body.put("provider", prov);
                body.put("settings", s);
                api.updateProviderSettings(body);
            } catch (Exception e) {
                Log.w("CybrRemote", "pushSingleProviderSettingToBridge failed: " + e.getMessage());
            }
        });
    }

    private void syncActiveChatModelToHeaderAndBridge() {
        syncActiveChatModelToHeaderAndBridge(false);
    }

    private void syncActiveChatModelToHeaderAndBridge(boolean modelChanged) {
        if (!inChatScreen || openConvId == null || activeTranscript == null || activeTranscript.conversation == null) {
            return;
        }
        final Models.ConversationItem conv = activeTranscript.conversation;
        String convProv = conv.isClaude() ? "claude" : (conv.isCodex() ? "codex" : "gemini");
        if (!convProv.equalsIgnoreCase(selectedProvider)) {
            if ("reply".equals(composerTarget)) {
                setComposerTarget("new");
                String pvName = "codex".equals(selectedProvider) ? "Codex" : ("claude".equals(selectedProvider) ? "Claude" : "Gemini");
                toast("Composer switched to New chat (" + pvName + ")");
            }
            return;
        }
        boolean isDesktopGemini = !conv.isCodex() && !conv.isClaude() && !"acp".equalsIgnoreCase(conv.source);
        if (isDesktopGemini && modelChanged) {
            if (!selectedModelId.isEmpty() && !selectedModelId.equalsIgnoreCase(conv.activeModel)) {
                if ("reply".equals(composerTarget)) {
                    setComposerTarget("followup");
                }
                toast("Next send continues in Follow-up with " + Models.formatModelHuman(selectedModelId));
                return;
            } else if (!selectedModelId.isEmpty() && selectedModelId.equalsIgnoreCase(conv.activeModel) && "followup".equals(composerTarget)) {
                setComposerTarget("reply");
            }
        }
        lastManualModelConvId = openConvId;
        lastManualModelChangeAtMs = System.currentTimeMillis();
        conv.activeModel = selectedModelId;
        conv.effort = selectedEffort;
        conv.approvalMode = selectedApprovalMode;
        if (activeTranscript.context != null) {
            activeTranscript.context.activeModel = selectedModelId;
        }
        for (Models.ConversationItem item : conversations) {
            if (openConvId.equals(item.id)) {
                item.activeModel = selectedModelId;
                item.effort = selectedEffort;
                break;
            }
        }
        lastHeaderSig = "";
        updateChatHeaderState(conv, activeTranscript);

        if (conv.isStaticSnapshot()) return;
        final String targetConvId = openConvId;
        final String mId = selectedModelId;
        final String eff = selectedEffort;
        final String appr = selectedApprovalMode;
        netExec.execute(() -> {
            try {
                org.json.JSONObject body = new org.json.JSONObject();
                if (mId != null && !mId.isEmpty()) body.put("model", mId);
                if (eff != null) body.put("effort", eff);
                if (appr != null && !appr.isEmpty()) body.put("approvalMode", appr);
                api.updateConversation(targetConvId, body);
            } catch (Exception e) {
                Log.w("CybrRemote", "syncActiveChatModelToHeaderAndBridge failed for " + targetConvId + ": " + e.getMessage());
            }
        });
    }

    @Override public String getSelectedWorkspace() { return selectedWorkspace; }
    @Override public void setSelectedWorkspace(String cwd) {
        selectedWorkspace = cwd != null ? cwd.trim() : "";
        prefs.edit().putString("selectedWorkspace", selectedWorkspace).apply();
        syncComposerLabels();
    }

    @Override
    public void onForkConversation(final String convId) {
        if (convId == null || convId.isEmpty()) return;
        if (forkOrHandoffInFlight) {
            toast("Already in progress\u2026");
            return;
        }
        forkOrHandoffInFlight = true;
        toast("Forking conversation\u2026");
        final boolean isNativeCodexOrClaude = convId.startsWith("provider:native:codex:") || convId.startsWith("provider:native:claude:");
        final String forkPrompt = isNativeCodexOrClaude ? "" : "Continue from this checkpoint cleanly.";
        runBridgeCall(() -> api.sendFollowup(convId, forkPrompt, selectedModelId, selectedEffort, selectedApprovalMode, null),
            forked -> {
                forkOrHandoffInFlight = false;
                fetchConversations(false);
                if (forked != null && !forked.id.isEmpty()) openConversation(forked);
            }, err -> {
                forkOrHandoffInFlight = false;
                toast("Fork failed: " + err);
            });
    }

    @Override public String getComposerTarget() { return composerTarget; }
    @Override public void setComposerTarget(String target) {
        composerTarget = target != null ? target : "reply";
        prefs.edit()
            .putString("composerTarget", composerTarget)
            .putBoolean("composerTargetV31Migrated", true)
            .apply();
        if ("new".equals(composerTarget)) {
            applyPreferredModelForProvider(selectedProvider);
            syncComposerLabels();
        }
        updateComposerTargetUi();
    }

    @Override public long getUsageBudgetTokens() { return usageBudgetTokens; }
    @Override public void setUsageBudgetTokens(long tokens) {
        usageBudgetTokens = Math.max(0L, tokens);
        prefs.edit().putLong("usageBudgetTokens", usageBudgetTokens).apply();
    }

    @Override public void onNewConversation() { openNewChatCanvas(); }
    @Override public void onSelectConversation(Models.ConversationItem item) { openConversation(item); }
    @Override public void onOpenSettings() { sheets.showSettingsSheet(); }
    @Override public void onOpenSearch() {
        if (inChatScreen) closeChatToHome();
        toggleHomeSearch(true);
    }
    @Override public void onOpenUsageSheet() {
        sheets.showUsageSheet(inChatScreen ? activeTranscript : null, cachedUsage);
    }

    @Override
    public void onOpenThemeSheet() {
        sheets.showThemeSheet();
    }

    @Override
    public void onSetTheme(String themeId, String accentId, boolean keepThemeSheet, String category, int scrollY) {
        saveCurrentDraft();
        final int savedHomeScrollY = homeScroll != null ? homeScroll.getScrollY() : 0;
        final int savedChatScrollY = chatScroll != null ? chatScroll.getScrollY() : 0;
        Bitmap snap = null;
        try {
            if (rootFrame != null && rootFrame.getWidth() > 0 && rootFrame.getHeight() > 0) {
                snap = Bitmap.createBitmap(rootFrame.getWidth(), rootFrame.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(snap);
                rootFrame.draw(c);
            }
        } catch (Throwable ignored) {
            snap = null;
        }

        theme.setTheme(themeId, accentId);
        prefs.edit()
            .putString("themeId", theme.themeId)
            .putString("accentId", theme.accentId)
            .putBoolean("lightMode", theme.lightMode)
            .apply();

        buildUi();
        setupEdgeToEdge();
        if (homeScroll != null && savedHomeScrollY > 0) {
            homeScroll.post(() -> { if (homeScroll != null) homeScroll.scrollTo(0, savedHomeScrollY); });
        }
        if (chatScroll != null && savedChatScrollY > 0) {
            chatScroll.post(() -> { if (chatScroll != null) chatScroll.scrollTo(0, savedChatScrollY); });
        }
        if (keepThemeSheet) {
            sheets.showThemeSheet(category, scrollY, false);
        }

        if (snap != null && rootFrame != null) {
            final Bitmap oldBmp = snap;
            final ImageView fade = new ImageView(this);
            fade.setScaleType(ImageView.ScaleType.FIT_XY);
            fade.setImageBitmap(oldBmp);
            fade.setElevation(dp(80));
            final Runnable releaseFade = () -> {
                Spring.cancelAll(fade);
                fade.setImageDrawable(null);
                if (!oldBmp.isRecycled()) oldBmp.recycle();
            };
            fade.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) {
                    v.removeOnAttachStateChangeListener(this);
                    releaseFade.run();
                }
            });
            rootFrame.addView(fade, matchFrame());
            final FrameLayout hostRoot = rootFrame;
            Spring.springAlpha(fade, 0f, 640f, 36f, () -> {
                if (fade.getParent() == hostRoot) hostRoot.removeView(fade);
                releaseFade.run();
            });
        }
    }

    @Override
    public void onPrefsChanged() {
        lastRenderedSig = "";
        if (inChatScreen && activeTranscript != null) {
            renderTranscriptUI(activeTranscript, false, false);
        }
    }

    @Override
    public void onTestBridge(String lan, String ts, String token) {
        onTestBridge(lan, ts, token, -1);
    }

    @Override
    public void onTestBridge(String lan, String ts, String token, final int settingsGen) {
        onTestBridge(lan, ts, token, settingsGen, 0);
    }

    @Override
    public void onTestBridge(String lan, String ts, String token, final int settingsGen, final int restoreScrollY) {
        api.saveConfig(lan, ts, token);
        netExec.execute(() -> {
            final Models.HealthInfo info = api.checkHealth();
            main.post(() -> {
                if (destroyed) return;
                if (info.ok) {
                    listError = "";
                    haptics.connected(rootFrame);
                    toast("Connected via " + info.endpointLabel + " (" + info.latencyMs + "ms)");
                    if (resumed) {
                        stopSseStream();
                        startSseStream();
                    }
                    loadProviderSettings(null);
                    fetchConversations(false);
                } else {
                    haptics.dismiss(rootFrame);
                    toast("Unreachable: " + info.error);
                }
                updateHomeConnState();
                if (settingsGen < 0 || (sheets != null && sheets.isModalAlive(settingsGen))) {
                    sheets.showSettingsSheet(restoreScrollY);
                }
            });
        });
    }

    @Override
    public void onToggleAnnotation(final String convId, final String key, final boolean value) {
        runBridgeCall(() -> {
            JSONObject body = new JSONObject();
            body.put(key, value);
            api.updateConversation(convId, body);
            return null;
        }, ignored -> {
            fetchConversations(false);
            if (convId.equals(openConvId)) fetchTranscript(convId, false);
        }, "Update failed: ");
    }

    @Override
    public void onRenameConversation(final String convId, final String title) {
        runBridgeCall(() -> {
            JSONObject body = new JSONObject();
            body.put("title", title);
            api.updateConversation(convId, body);
            return null;
        }, ignored -> {
            fetchConversations(false);
            if (convId.equals(openConvId)) fetchTranscript(convId, false);
        }, "Rename failed: ");
    }

    @Override
    public void onDeleteConversation(final String convId) {
        runBridgeCall(() -> { api.deleteConversation(convId); return null; },
            ignored -> {
                toast("Conversation deleted");
                if (convId.equals(openConvId)) closeChatToHome();
                else fetchConversations(false);
            }, "Delete failed: ");
    }

    @Override
    public void onProceedWithPlan(Models.ArtifactMeta artifact) {
        String title = (artifact != null && !artifact.title.isEmpty()) ? artifact.title : "the plan";
        if (openConvId != null) {
            sendDirectInCurrentChat(openConvId, "Proceed with " + title);
        } else if (chatInput != null) {
            chatInput.setText("Proceed with " + title);
            submitComposer();
        }
    }

    @Override
    public void onRequestPlanChanges(Models.ArtifactMeta artifact, String feedback) {
        String title = (artifact != null && !artifact.title.isEmpty()) ? artifact.title : "the plan";
        String msg = "Regarding " + title + " — requested changes:\n" + feedback;
        if (openConvId != null) {
            sendDirectInCurrentChat(openConvId, msg);
        } else if (chatInput != null) {
            chatInput.setText(msg);
            submitComposer();
        }
    }

    @Override
    public void onQuoteIntoComposer(String label, String quoteText) {
        Models.AttachmentDraft d = new Models.AttachmentDraft();
        d.isQuote = true;
        d.name = label != null ? label : "Quote";
        d.quoteText = quoteText != null ? quoteText : "";
        draftAttachments.add(d);
        if (inChatScreen && openConvId != null && "new".equals(composerTarget)) {
            setComposerTarget("reply");
        }
        renderAttachmentStrip();
        if (chatInput != null) {
            chatInput.requestFocus();
            showKeyboard(chatInput);
        }
    }

    @Override
    public void onOpenUrl(String url) {
        if (url == null || url.trim().isEmpty()) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()));
            startActivity(i);
        } catch (Exception e) {
            UiWidgets.copyText(this, url);
        }
    }

    public void onOpenFilePreview(String convId, String path, String title) {
        String cid = (convId != null && !convId.isEmpty()) ? convId : (openConvId != null ? openConvId : "");
        if (!cid.isEmpty()) {
            sheets.showFilePreviewSheet(cid, path, title);
        }
    }

    @Override
    public void onOpenImageGallery(String convId, List<Models.MediaItem> gallery, int startIdx) {
        if (mediaViewer != null) {
            mediaViewer.showImageGallery(convId, gallery, startIdx);
        }
    }

    @Override
    public void onOpenPdf(String convId, String title, String urlPath, String fileName) {
        if (mediaViewer != null) {
            mediaViewer.showPdf(convId, title, urlPath, fileName);
        }
    }

    @Override
    public void onOpenSubagent(Models.SubagentItem subagent) {
        if (subagent == null || subagent.id.isEmpty()) return;
        Models.ConversationItem c = new Models.ConversationItem();
        c.id = subagent.id;
        if (subagent.id.startsWith("provider:native:codex:")) c.provider = "codex";
        else if (subagent.id.startsWith("provider:native:claude:")) c.provider = "claude";
        else if (activeTranscript != null && activeTranscript.conversation != null) c.provider = activeTranscript.conversation.provider;
        c.title = !subagent.role.isEmpty() ? subagent.role : ("Subagent " + subagent.id.substring(0, Math.min(8, subagent.id.length())));
        c.derivedState = subagent.derivedState;
        c.statusLabel = subagent.status;
        openConversation(c);
    }

    @Override
    public void loadArtifactText(final String convId, final String filename, final SheetsController.ArtifactCallback cb) {
        runBridgeCall(() -> api.getArtifactContent(convId, filename),
            content -> cb.onLoaded(content, null), err -> cb.onLoaded("", err));
    }

    @Override
    public void loadFilePreview(final String convId, final String path, final SheetsController.FilePreviewCallback cb) {
        runBridgeCall(() -> api.getFilePreview(convId, path),
            fp -> cb.onLoaded(fp, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void saveFileContent(final String convId, final String filePath, final String content,
                                final long expectedMtimeMs, final SheetsController.FileSaveCallback cb) {
        runBridgeCall(() -> api.saveFileContent(convId, filePath, content, expectedMtimeMs),
            newMtime -> cb.onSaved(newMtime != null ? newMtime : 0L, null),
            err -> cb.onSaved(0L, err));
    }

    @Override
    public void onMacrosUpdated(List<Models.PromptMacroItem> macros) {
        cachedPromptMacros.clear();
        if (macros != null) cachedPromptMacros.addAll(macros);
    }

    @Override
    public void onInsertMacroText(String expandedText) {
        if (expandedText == null || expandedText.isEmpty()) return;
        if (!inChatScreen) openNewChatCanvas();
        if (chatInput == null) return;
        String cur = chatInput.getText().toString();
        String next = cur.isEmpty() ? expandedText : (cur + "\n" + expandedText);
        chatInput.setText(next);
        chatInput.setSelection(next.length());
        chatInput.requestFocus();
        showKeyboard(chatInput);
    }

    @Override
    public void loadFilesListing(final String convId, final String query, final SheetsController.FilesListingCallback cb) {
        loadFilesListing(convId, query, "", "", "all", cb);
    }

    @Override
    public void loadFilesListing(final String convId, final String query, final String cwd,
                                 final String dir, final String scope, final SheetsController.FilesListingCallback cb) {
        final String effCwd = (cwd != null && !cwd.isEmpty()) ? cwd : selectedWorkspace;
        runBridgeCall(() -> api.listFiles(convId, query, effCwd, dir, scope),
            listing -> cb.onLoaded(listing, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void onAttachFileEntry(String convId, Models.FileEntry fe) {
        if (fe == null || fe.path == null || fe.path.isEmpty()) return;
        for (Models.AttachmentDraft ex : draftAttachments) {
            if (!ex.isQuote && fe.path.equals(ex.path)) {
                toast("Already attached");
                return;
            }
        }
        Models.AttachmentDraft d = new Models.AttachmentDraft();
        d.id = UUID.randomUUID().toString();
        d.name = fe.name != null && !fe.name.isEmpty() ? fe.name : fe.relPath;
        d.path = fe.path;
        d.mimeType = fe.mimeType != null ? fe.mimeType : "";
        d.sizeBytes = fe.sizeBytes;
        d.urlPath = fe.urlPath != null ? fe.urlPath : "";
        d.thumbUrlPath = fe.thumbUrlPath != null ? fe.thumbUrlPath : "";
        d.status = "ready";
        d.progressPct = 100;
        d.isQuote = false;
        draftAttachments.add(d);
        if (inChatScreen && openConvId != null && "new".equals(composerTarget)) {
            setComposerTarget("reply");
        }
        renderAttachmentStrip();
        haptics.confirm(rootFrame);
        toast("Attached " + d.name);
        if ("image".equals(fe.kind) && !d.thumbUrlPath.isEmpty()) {
            final String draftId = d.id;
            netExec.execute(() -> {
                try {
                    Bitmap bmp = api.fetchBitmap(d.thumbUrlPath, 128);
                    if (bmp != null) {
                        main.post(() -> {
                            if (!destroyed && draftAttachments.contains(d)) {
                                attachThumbs.put(draftId, bmp);
                                renderAttachmentStrip();
                            }
                        });
                    }
                } catch (Exception e) {
                    Log.w("CybrRemote", "Attachment thumbnail fetch failed for " + draftId + ": " + e.getMessage());
                }
            });
        }
    }

    @Override
    public void onUploadFilesRequested(String convId, String workspaceDir, Runnable onComplete) {
        launchFilePickerForTarget(convId, workspaceDir, onComplete);
    }

    @Override
    public void onDeleteUploadedFile(final String convId, final String filePath, final Runnable onDeleted) {
        runBridgeCall(() -> { api.deleteUploadedFile(convId, filePath); return null; },
            ignored -> {
                haptics.tick(rootFrame);
                toast("Deleted uploaded file");
                if (onDeleted != null) onDeleted.run();
            }, "Delete failed: ");
    }

    @Override
    public void loadGitDiff(final String convId, final SheetsController.GitDiffCallback cb) {
        runBridgeCall(() -> api.getGitDiff(convId),
            repos -> cb.onLoaded(repos, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void loadUsageSummary(final SheetsController.UsageCallback cb) {
        runBridgeCall(() -> api.getUsage(),
            usage -> {
                cachedUsage = usage;
                cb.onLoaded(usage, null);
            }, err -> cb.onLoaded(null, err));
    }

    @Override
    public void loadProviderModels(final boolean forceRefresh, final SheetsController.ProviderModelsCallback cb) {
        runBridgeCall(() -> api.getProviderModels(forceRefresh),
            cats -> cb.onLoaded(cats, null), err -> cb.onLoaded(null, err));
    }

    private void applyCreditBadgeFromAccounts(List<ProviderLimits.Account> accs) {
        if (accs == null || theme == null) return;
        badgeAccounts = accs;
        String selected = "claude".equals(listFilter) ? "claude-code"
            : ("gemini".equals(listFilter) || "codex".equals(listFilter)) ? listFilter : "";
        String badgeText = "";
        int badgeColor = theme.MUTED;
        for (ProviderLimits.Account a : accs) {
            if (a != null && (selected.isEmpty() || selected.equals(a.id)) && a.credits != null && a.credits.available) {
                if ("codex".equals(a.id) && !a.credits.hasCredits && !a.credits.unlimited) continue;
                String compact = a.credits.compactBadgeText();
                if (!compact.isEmpty()) {
                    badgeText = compact;
                    badgeColor = (a.credits.primaryBalance != null && a.credits.primaryBalance >= 0 && a.credits.primaryBalance <= 200)
                        ? theme.AMBER : theme.BLUE_TEXT;
                    break;
                }
            }
        }
        if (badgeText.isEmpty()) {
            double lowestPct = 101.0;
            for (ProviderLimits.Account a : accs) {
                if (a == null || (!selected.isEmpty() && !selected.equals(a.id))) continue;
                for (ProviderLimits.Window w : a.windows) {
                    if (w.remaining != null && w.remaining >= 0.0 && w.remaining < lowestPct) {
                        lowestPct = w.remaining;
                    }
                }
            }
            if (lowestPct <= 100.0) {
                badgeText = Math.round(lowestPct) + "%";
                badgeColor = lowestPct <= 20.0 ? theme.AMBER : theme.MUTED;
            }
        }
        lastCreditBadgeText = badgeText;
        lastCreditBadgeColor = badgeColor;
        if (homeCreditBadgeTv != null) {
            homeCreditBadgeTv.setText(badgeText);
            homeCreditBadgeTv.setTextColor(badgeColor);
            homeCreditBadgeTv.setVisibility(badgeText.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    public void loadProviderLimits(final SheetsController.ProviderLimitsCallback cb) {
        runBridgeCall(() -> api.getProviderLimits(),
            accs -> {
                applyCreditBadgeFromAccounts(accs);
                cb.onLoaded(accs, null);
            }, err -> cb.onLoaded(null, err));
    }

    @Override
    public void probeProviderLimits(final SheetsController.ProviderLimitsCallback cb) {
        runBridgeCall(() -> api.probeProviderLimits(),
            accs -> {
                applyCreditBadgeFromAccounts(accs);
                cb.onLoaded(accs, null);
            }, err -> cb.onLoaded(null, err));
    }

    @Override
    public void loadWorkspaces(final SheetsController.WorkspacesCallback cb) {
        runBridgeCall(() -> api.getWorkspaces(),
            listing -> cb.onLoaded(listing, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public Models.ConversationItem getOpenConversationItem() {
        if (activeTranscript != null && activeTranscript.conversation != null) {
            return activeTranscript.conversation;
        }
        if (openConvId != null) {
            for (Models.ConversationItem c : conversations) {
                if (openConvId.equals(c.id)) return c;
            }
        }
        return null;
    }

    private void preloadDiskConversations() {
        transcriptExec.execute(() -> {
            final List<Models.ConversationItem> disk = api.getCachedConversations();
            if (disk == null || disk.isEmpty()) return;
            main.post(() -> {
                if (destroyed || hasCompletedAnyFetch || !conversations.isEmpty()) return;
                conversations.addAll(disk);
                sortConversationsList(conversations);
                updateHomeConnState();
                updateFilterStrip();
                renderHomeList();
            });
        });
    }

    @Override
    public void onHandoffConversation(final String convId, final String targetProvider,
                                      final String targetModel, final String prompt) {
        if (convId == null || convId.isEmpty()) return;
        if (forkOrHandoffInFlight) {
            toast("Already in progress\u2026");
            return;
        }
        forkOrHandoffInFlight = true;
        toast("Handing off to " + targetProvider + "\u2026");
        runBridgeCall(() -> api.handoffConversation(convId, targetProvider, targetModel, chatEngine,
                selectedWorkspace, prompt, getProviderEffort(targetProvider), getProviderApprovalMode(targetProvider)),
            created -> {
                forkOrHandoffInFlight = false;
                fetchConversations(false);
                if (created != null && !created.id.isEmpty()) openConversation(created);
                else toast("Handoff created");
            }, err -> {
                forkOrHandoffInFlight = false;
                toast("Handoff failed: " + err);
            });
    }

    @Override
    public void onTakeoverInAcp(final Models.ConversationItem conv) {
        onTakeoverInAcpWithPrompt(conv, "", null);
    }

    private void onTakeoverInAcpWithPrompt(final Models.ConversationItem conv,
                                           final String extraPrompt,
                                           final UiWidgets.ActionCallback callback) {
        if (conv == null || conv.id == null || conv.id.isEmpty()) {
            if (callback != null) callback.onComplete(false, "Conversation unavailable");
            return;
        }
        if (forkOrHandoffInFlight) {
            if (callback != null) callback.onComplete(false, "Already in progress");
            toast("Already in progress\u2026");
            return;
        }
        forkOrHandoffInFlight = true;
        toast("Moving conversation into ACP\u2026");
        final String mdl = (conv.activeModel != null && !conv.activeModel.isEmpty() && !conv.activeModel.contains("-tiered-"))
            ? conv.activeModel : selectedModelId;
        final String promptText = extraPrompt != null ? extraPrompt.trim() : "";
        final String wsDir = (conv.cwd != null && !conv.cwd.isEmpty()) ? conv.cwd : selectedWorkspace;
        netExec.execute(() -> {
            try {
                final Models.ConversationItem created = api.handoffConversation(
                    conv.id, "gemini", mdl, "acp", wsDir, promptText, selectedEffort, selectedApprovalMode);
                main.post(() -> {
                    forkOrHandoffInFlight = false;
                    if (destroyed) return;
                    if (callback != null) callback.onComplete(true, "Continued in ACP");
                    fetchConversations(false);
                    if (created != null && !created.id.isEmpty()) openConversation(created);
                    else toast("Continued in ACP");
                });
            } catch (Exception e) {
                final String msg = e.getMessage() != null ? e.getMessage() : "ACP handoff failed";
                main.post(() -> {
                    forkOrHandoffInFlight = false;
                    if (destroyed) return;
                    if (callback != null) callback.onComplete(false, msg);
                    toast("ACP takeover failed: " + msg);
                });
            }
        });
    }

    @Override
    public void runExtendedGitAction(final String convId, final String workspace, final String action,
                                       final String filePath, final String message, final boolean stageAll,
                                       final String branch, final boolean confirm,
                                       final SheetsController.GitDiffCallback cb) {
        runBridgeCall(() -> api.runGitAction(convId, workspace, action, filePath, message, stageAll, branch, confirm),
            repos -> cb.onLoaded(repos, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void runGitHunkAction(final String convId, final String workspace, final String action,
                                 final String filePath, final int hunkIndex, final boolean confirm,
                                 final SheetsController.GitDiffCallback cb) {
        runBridgeCall(() -> api.runGitAction(convId, workspace, action, filePath, "", false, "", hunkIndex, confirm),
            repos -> cb.onLoaded(repos, null), err -> cb.onLoaded(null, err));
    }

    @Override
    public void onClaimBankedReset(final String resetId, final SheetsController.ProviderLimitsCallback cb) {
        runBridgeCall(() -> api.claimAntigravityReset(resetId, ""),
            accs -> {
                applyCreditBadgeFromAccounts(accs);
                if (cb != null) cb.onLoaded(accs, null);
            },
            err -> { if (cb != null) cb.onLoaded(null, err); });
    }

    @Override
    public void onRunReviewScope(final String convId, final String scope, final String arg) {
        if (convId == null || convId.isEmpty()) return;
        toast("Starting review\u2026");
        runBridgeCall(() -> {
            JSONObject extra = new JSONObject();
            extra.put("scope", scope != null ? scope : "uncommitted");
            if ("baseBranch".equals(scope)) extra.put("branch", arg);
            else if ("commit".equals(scope)) extra.put("commitSha", arg);
            else if ("custom".equals(scope)) extra.put("instructions", arg);
            api.runChatCommand(convId, "review", "", extra);
            return null;
        }, ignored -> {
            haptics.confirm(rootFrame);
            if (convId.equals(openConvId)) fetchTranscript(convId, false);
        }, "Review failed: ");
    }

    @Override
    public void onRevertCodexTurn(final String convId, final String turnId) {
        if (convId == null || convId.isEmpty() || turnId == null || turnId.isEmpty()) return;
        toast("Reverting thread\u2026");
        runBridgeCall(() -> {
            JSONObject extra = new JSONObject();
            extra.put("beforeTurnId", turnId);
            api.runChatCommand(convId, "revert", "", extra);
            return null;
        }, ignored -> {
            haptics.confirm(rootFrame);
            toast("Thread reverted");
            if (convId.equals(openConvId)) fetchTranscript(convId, false);
        }, "Revert failed: ");
    }

    @Override
    public void onExportConversationMarkdown(final Models.ConversationItem conv, final boolean share) {
        if (conv == null || conv.id.isEmpty()) return;
        if (activeTranscript != null && conv.id.equals(openConvId) && !activeTranscript.items.isEmpty()) {
            MainIoAndExport.shareOrCopyMarkdown(
                this, conv.displayTitle(), MainIoAndExport.buildConversationMarkdown(conv.displayTitle(), activeTranscript.items), share);
            return;
        }
        toast("Loading transcript for export\u2026");
        runBridgeCall(() -> api.getTranscript(conv.id, -1),
            tp -> {
                String md = MainIoAndExport.buildConversationMarkdown(conv.displayTitle(), tp.items);
                MainIoAndExport.shareOrCopyMarkdown(this, conv.displayTitle(), md, share);
            }, "Export failed: ");
    }

    @Override
    public boolean isBackgroundMonitorEnabled() {
        return BridgeMonitorService.isEnabled(this);
    }

    @Override
    public void setBackgroundMonitorEnabled(boolean v) {
        if (v && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4421);
            return;
        }
        BridgeMonitorService.syncServiceState(this, v);
        toast(v ? "Background monitor enabled" : "Background monitor disabled");
    }

    private final Runnable sseReconnectRunnable = () -> {
        if (!destroyed && resumed) startSseStream();
    };

    private boolean homeListSseRefreshPending = false;
    private long lastHomeListSseRefreshMs = 0L;
    private final Runnable homeListSseRefreshRunnable = () -> {
        homeListSseRefreshPending = false;
        if (!destroyed && resumed && !inChatScreen) {
            lastHomeListSseRefreshMs = System.currentTimeMillis();
            fetchConversations(false);
        }
    };

    private boolean transcriptSseRefreshPending = false;
    private long lastTranscriptSseRefreshMs = 0L;
    private final Runnable transcriptSseRefreshRunnable = () -> {
        transcriptSseRefreshPending = false;
        if (!destroyed && resumed && inChatScreen && openConvId != null) {
            lastTranscriptSseRefreshMs = System.currentTimeMillis();
            fetchTranscript(openConvId, false);
        }
    };

    private void applyLiveTranscriptDelta(String convId, String delta) {
        if (delta == null || delta.isEmpty() || !inChatScreen || convId == null || !convId.equals(openConvId)) return;
        lastTranscriptDeltaMs = System.currentTimeMillis();
        if (liveDeltaTextView != null && liveDeltaTextView.isAttachedToWindow() && convId.equals(liveDeltaConvId)) {
            if (liveDeltaTextView.getVisibility() != View.VISIBLE) {
                liveDeltaTextView.setVisibility(View.VISIBLE);
            }
            liveDeltaTextView.append(delta);
            if (activeTranscript != null && !activeTranscript.items.isEmpty()) {
                for (int i = activeTranscript.items.size() - 1; i >= 0; i--) {
                    Models.TimelineItem ti = activeTranscript.items.get(i);
                    if (ti.isLive && !"user".equals(ti.kind) && (liveDeltaStepIndex < 0 || ti.stepIndex == liveDeltaStepIndex)) {
                        ti.text = (ti.text != null ? ti.text : "") + delta;
                        break;
                    }
                }
            }
            if (chatAutoFollowBottom && chatScroll != null) {
                chatScroll.post(() -> {
                    if (!destroyed && inChatScreen && chatAutoFollowBottom) scrollChatToBottom(false);
                });
            }
            return;
        }
        scheduleTranscriptSseRefresh();
    }

    private void scheduleTranscriptSseRefresh(long minGapMs) {
        if (destroyed || !resumed || !inChatScreen || openConvId == null) return;
        long now = System.currentTimeMillis();
        long elapsed = now - lastTranscriptSseRefreshMs;
        if (elapsed >= minGapMs) {
            main.removeCallbacks(transcriptSseRefreshRunnable);
            transcriptSseRefreshPending = false;
            lastTranscriptSseRefreshMs = now;
            fetchTranscript(openConvId, false);
            return;
        }
        if (!transcriptSseRefreshPending) {
            transcriptSseRefreshPending = true;
            main.postDelayed(transcriptSseRefreshRunnable, Math.max(80L, minGapMs - elapsed));
        }
    }

    private void scheduleTranscriptSseRefresh() {
        scheduleTranscriptSseRefresh(180L);
    }

    private void scheduleHomeListSseRefresh(boolean immediate) {
        if (destroyed || !resumed || inChatScreen) return;
        long now = System.currentTimeMillis();
        long elapsed = now - lastHomeListSseRefreshMs;
        if (immediate && elapsed >= 650L) {
            main.removeCallbacks(homeListSseRefreshRunnable);
            homeListSseRefreshPending = false;
            lastHomeListSseRefreshMs = now;
            fetchConversations(false);
            return;
        }
        if (!homeListSseRefreshPending) {
            homeListSseRefreshPending = true;
            long delay = immediate ? Math.max(120L, 650L - elapsed) : 700L;
            main.postDelayed(homeListSseRefreshRunnable, delay);
        }
    }

    private void ensureSseStream() {
        if (destroyed || !resumed) return;
        if (activeSse == null) startSseStream();
    }

    private void startSseStream() {
        main.removeCallbacks(sseReconnectRunnable);
        stopSseStream();
        if (destroyed || !resumed) return;
        // Keep one persistent global SSE connection across Home <-> Chat so opening a conversation never drops/re-handshakes SSE.
        final String filterConv = "";
        final ApiClient.SseSubscription[] subRef = new ApiClient.SseSubscription[1];
        subRef[0] = api.connectEventStream(filterConv, new ApiClient.SseListener() {
            @Override
            public void onEvent(final String eventType, final JSONObject data) {
                if (destroyed || !resumed) return;
                main.post(() -> {
                    if (destroyed || !resumed || subRef[0] != activeSse) return;
                    boolean wasConnected = sseConnected;
                    sseConnected = true;
                    if (!listError.isEmpty()) {
                        listError = "";
                        updateHomeConnState();
                    }
                    if ("connected".equals(eventType)) {
                        updateHomeConnState();
                        if (!wasConnected) {
                            if (inChatScreen && openConvId != null && !openConvId.startsWith("_pending_")) {
                                boolean justOpened = (System.currentTimeMillis() - lastConvOpenedAtMs) < 1500L;
                                if (!justOpened && !transcriptFetchInFlight.get()) {
                                    fetchTranscript(openConvId, false);
                                }
                            } else if (!inChatScreen) {
                                fetchConversations(false);
                            }
                        }
                    }
                    flushPendingOfflineDrafts();
                    String evConv = data != null ? data.optString("convId", "") : "";
                    if ("terminal_output".equals(eventType) && data != null) {
                        Integer exitCode = data.isNull("exitCode") ? null : data.optInt("exitCode");
                        sheets.onTerminalSseEvent(
                            data.optString("sessionId", ""),
                            data.optString("chunk", ""),
                            data.optBoolean("done", false),
                            exitCode);
                    } else if ("transcript_delta".equals(eventType) && data != null) {
                        if (inChatScreen && openConvId != null && openConvId.equals(evConv)
                                && "text".equals(data.optString("kind", ""))) {
                            applyLiveTranscriptDelta(evConv, data.optString("delta", ""));
                        }
                    } else if ("commands_changed".equals(eventType) && openConvId != null
                            && (evConv.isEmpty() || evConv.equals(openConvId))) {
                        fetchConversationCommands(openConvId);
                    } else if ("turn_completed".equals(eventType)) {
                        if (inChatScreen && openConvId != null && (evConv.isEmpty() || evConv.equals(openConvId))) {
                            main.removeCallbacks(transcriptSseRefreshRunnable);
                            transcriptSseRefreshPending = false;
                            lastTranscriptSseRefreshMs = System.currentTimeMillis();
                            fetchTranscript(openConvId, false);
                        }
                        if (!evConv.isEmpty() && (!inChatScreen || !evConv.equals(openConvId))) {
                            unreadFinishedIds.add(evConv);
                        }
                        if (!inChatScreen) {
                            scheduleHomeListSseRefresh(true);
                        }
                    } else if ("permission_request".equals(eventType)) {
                        if (inChatScreen && openConvId != null && (evConv.isEmpty() || evConv.equals(openConvId))) {
                            main.removeCallbacks(transcriptSseRefreshRunnable);
                            transcriptSseRefreshPending = false;
                            lastTranscriptSseRefreshMs = System.currentTimeMillis();
                            fetchTranscript(openConvId, false);
                        } else if (!inChatScreen) {
                            if (!evConv.isEmpty()) unreadFinishedIds.remove(evConv);
                            scheduleHomeListSseRefresh(true);
                        }
                    } else if ("transcript_dirty".equals(eventType)) {
                        if (inChatScreen && openConvId != null && (evConv.isEmpty() || evConv.equals(openConvId))) {
                            boolean activeDeltaStreaming = liveDeltaTextView != null
                                && liveDeltaTextView.isAttachedToWindow()
                                && openConvId.equals(liveDeltaConvId)
                                && (System.currentTimeMillis() - lastTranscriptDeltaMs) < 650L;
                            scheduleTranscriptSseRefresh(activeDeltaStreaming ? 750L : 180L);
                        } else if (!inChatScreen) {
                            scheduleHomeListSseRefresh(false);
                        }
                    } else if ("conversations_dirty".equals(eventType)) {
                        if (!inChatScreen) {
                            scheduleHomeListSseRefresh(true);
                        }
                    }
                });
            }

            @Override
            public void onDisconnected(Exception error) {
                main.post(() -> {
                    if (destroyed || !resumed || subRef[0] != activeSse) return;
                    sseConnected = false;
                    main.removeCallbacks(sseReconnectRunnable);
                    main.postDelayed(sseReconnectRunnable, 4000L);
                    main.removeCallbacks(pollRunnable);
                    main.postDelayed(pollRunnable, 1200L);
                });
            }
        });
        activeSse = subRef[0];
    }

    private void stopSseStream() {
        sseConnected = false;
        main.removeCallbacks(homeListSseRefreshRunnable);
        homeListSseRefreshPending = false;
        main.removeCallbacks(transcriptSseRefreshRunnable);
        transcriptSseRefreshPending = false;
        ApiClient.SseSubscription sub = activeSse;
        activeSse = null;
        if (sub != null) {
            try { sub.close(); } catch (Exception ignored) {}
        }
    }

    private void fetchConversationCommands(final String convId) {
        if (convId == null || convId.isEmpty()) return;
        netExec.execute(() -> {
            try {
                final Models.ProviderCommandsResult res = api.getConversationCommands(convId, false);
                main.post(() -> {
                    if (destroyed || !convId.equals(openConvId)) return;
                    cachedCommandsConvId = convId;
                    cachedConvCommands.clear();
                    cachedConvCommands.addAll(res.commands);
                    if (chatInput != null && chatInput.getText().toString().startsWith("/")) {
                        updateAutocompleteMenu(chatInput.getText().toString());
                    }
                });
            } catch (Exception e) {
                Log.w("CybrRemote", "fetchConversationCommands failed for " + convId + ": " + e.getMessage());
            }
        });
    }

    @Override
    public void onEnterHomeSelectMode(String initialId) {
        homeSelectMode = true;
        selectedHomeIds.clear();
        if (initialId != null && !initialId.isEmpty()) selectedHomeIds.add(initialId);
        if (homeSelectBar != null) homeSelectBar.setVisibility(View.VISIBLE);
        updateHomeSelectBarCount();
        updateFilterStrip();
        renderHomeList(true);
    }

    @Override
    public void onEnterChatTurnSelectMode() {
        toggleTurnSelectMode(true);
    }

    @Override
    public void onOpenSwitchThreadSheet() {
        showThreadSwitcherDialog();
    }

    private void toggleHomeSelectMode(boolean on) {
        homeSelectMode = on;
        if (on) setHomeFilterTucked(false);
        selectedHomeIds.clear();
        if (homeSelectBar != null) homeSelectBar.setVisibility(on ? View.VISIBLE : View.GONE);
        updateHomeSelectBarCount();
        updateFilterStrip();
        renderHomeList(true);
    }

    private void updateHomeSelectBarCount() {
        if (homeSelectCountTv != null) {
            homeSelectCountTv.setText(selectedHomeIds.size() + " selected");
        }
        if (homeSelectArchiveBtn != null) {
            homeSelectArchiveBtn.setText("archived".equals(listFilter) ? "Unarchive" : "Archive");
        }
    }

    private interface BatchHomeOp {
        void apply(String id) throws Exception;
    }

    private void runBatchHomeConversationOp(final List<String> ids, final String actionLabel,
                                            final BatchHomeOp op, final String verbPast) {
        toggleHomeSelectMode(false);
        netExec.execute(() -> {
            int ok = 0;
            for (String id : ids) {
                try {
                    op.apply(id);
                    ok++;
                } catch (Exception e) {
                    Log.w("CybrRemote", "Batch " + actionLabel + " failed for " + id + ": " + e.getMessage());
                }
            }
            final int doneCount = ok;
            main.post(() -> {
                if (destroyed) return;
                toast(verbPast + " " + doneCount + " conversations");
                fetchConversations(false);
            });
        });
    }

    private void performBatchHomeArchive() {
        if (selectedHomeIds.isEmpty()) return;
        final List<String> ids = new ArrayList<>(selectedHomeIds);
        final boolean targetArchive = !"archived".equals(listFilter);
        runBatchHomeConversationOp(ids, targetArchive ? "archive" : "unarchive", id -> {
            JSONObject body = new JSONObject();
            body.put("archived", targetArchive);
            api.updateConversation(id, body);
        }, targetArchive ? "Archived" : "Unarchived");
    }

    private void performBatchHomeDelete() {
        if (selectedHomeIds.isEmpty()) return;
        final List<String> ids = new ArrayList<>(selectedHomeIds);
        sheets.showConfirmSheet("Delete " + ids.size() + " conversations?",
            "This permanently removes the selected conversations from disk.",
            "Delete", true, () -> runBatchHomeConversationOp(ids, "delete", id -> api.deleteConversation(id), "Deleted"));
    }

    private void showThreadSwitcherDialog() {
        final List<Models.ConversationItem> pool = new ArrayList<>();
        for (Models.ConversationItem c : conversations) {
            if (!c.archived && (c.isRunning() || c.isWaiting()) && !c.id.equals(openConvId)) pool.add(c);
        }
        for (Models.ConversationItem c : conversations) {
            if (!c.archived && !c.isRunning() && !c.isWaiting() && !c.id.equals(openConvId)) {
                pool.add(c);
                if (pool.size() >= 14) break;
            }
        }
        if (pool.isEmpty()) {
            toast("No other conversations available");
            return;
        }
        sheets.showSwitchThreadSheet(pool, openConvId != null ? openConvId : "", unreadFinishedIds,
            conv -> openConversation(conv));
    }

    private void jumpUserPrompt(int delta) {
        if (activeTranscript == null || chatScroll == null || renderedTurnViews.isEmpty()) return;
        List<Integer> userViewIdx = new ArrayList<>();
        for (int i = 0; i < activeTranscript.items.size() && i < renderedTurnViews.size(); i++) {
            if ("user".equals(activeTranscript.items.get(i).kind)) {
                userViewIdx.add(i);
            }
        }
        if (userViewIdx.isEmpty()) {
            toast("No user prompts loaded yet");
            return;
        }
        if (promptJumpCursor < 0 || promptJumpCursor >= userViewIdx.size()) {
            promptJumpCursor = delta < 0 ? userViewIdx.size() - 1 : 0;
        } else {
            promptJumpCursor = Math.max(0, Math.min(userViewIdx.size() - 1, promptJumpCursor + delta));
        }
        int targetIdx = userViewIdx.get(promptJumpCursor);
        View targetView = renderedTurnViews.get(targetIdx);
        if (targetView != null) {
            int y = Math.max(0, targetView.getTop() - dp(12));
            chatScroll.smoothScrollTo(0, y);
            toast("Prompt " + (promptJumpCursor + 1) + " / " + userViewIdx.size());
        }
    }

    private void toggleTurnSelectMode(boolean on) {
        turnSelectMode = on;
        selectedTurnIndices.clear();
        if (turnSelectBar != null) turnSelectBar.setVisibility(on ? View.VISIBLE : View.GONE);
        updateTurnSelectBarCount();
        lastRenderedSig = "";
        if (activeTranscript != null) renderTranscriptUI(activeTranscript, false, false);
    }

    private void updateTurnSelectBarCount() {
        if (turnSelectCountTv != null) {
            turnSelectCountTv.setText(selectedTurnIndices.size() + " turns selected");
        }
    }

    private void toggleTurnSelection(int stepIdx, View box) {
        if (selectedTurnIndices.contains(stepIdx)) selectedTurnIndices.remove(stepIdx);
        else selectedTurnIndices.add(stepIdx);
        applyTurnSelectionHighlight(stepIdx, box);
        updateTurnSelectBarCount();
    }

    private void applyTurnSelectionHighlight(int stepIdx, View box) {
        if (box == null) return;
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        if (turnSelectMode && selectedTurnIndices.contains(stepIdx)) {
            box.setBackground(Theme.rect(Theme.withAlpha(theme.BLUE, theme.lightMode ? 22 : 28), Color.TRANSPARENT, 0, dp(10)));
        } else {
            box.setBackground(null);
        }
    }

    private void exportSelectedTurnsMarkdown(boolean share) {
        if (activeTranscript == null) return;
        List<Models.TimelineItem> chosen = new ArrayList<>();
        for (Models.TimelineItem ti : activeTranscript.items) {
            if (selectedTurnIndices.isEmpty() || selectedTurnIndices.contains(ti.stepIndex)) {
                chosen.add(ti);
            }
        }
        String title = (activeTranscript.conversation != null)
            ? activeTranscript.conversation.displayTitle() : "Conversation";
        String md = MainIoAndExport.buildConversationMarkdown(title, chosen);
        toggleTurnSelectMode(false);
        MainIoAndExport.shareOrCopyMarkdown(this, title, md, share);
    }

    private void updateOfflineReplayBanner() {
        if (offlineReplayBanner == null || offlineReplayTv == null) return;
        if (pendingOfflineDrafts.isEmpty()) {
            offlineReplayBanner.setVisibility(View.GONE);
        } else {
            offlineReplayTv.setText(pendingOfflineDrafts.size() + " offline draft(s) queued for reconnect");
            offlineReplayBanner.setVisibility(View.VISIBLE);
        }
    }

    private void flushPendingOfflineDrafts() {
        if (replayingOffline || pendingOfflineDrafts.isEmpty()) return;
        replayingOffline = true;
        final String[] head = pendingOfflineDrafts.get(0);
        final String mode = head.length > 5 && head[5] != null && !head[5].isEmpty() ? head[5] : "send";
        netExec.execute(() -> {
            try {
                api.sendMessageInChat(head[0], head[1], head[2], head[3], head[4], null, mode);
                main.post(() -> {
                    if (destroyed) return;
                    replayingOffline = false;
                    if (!pendingOfflineDrafts.isEmpty()) pendingOfflineDrafts.remove(0);
                    updateOfflineReplayBanner();
                    toast("Replayed queued offline message");
                    if (head[0].equals(openConvId)) fetchTranscript(head[0], false);
                    flushPendingOfflineDrafts();
                });
            } catch (Exception e) {
                Log.w("CybrRemote", "Offline draft replay failed for " + head[0] + ": " + e.getMessage());
                final String msg = e.getMessage() != null ? e.getMessage() : "";
                final boolean ambiguous = e instanceof ApiClient.AmbiguousDeliveryException
                    || msg.toLowerCase(Locale.US).contains("delivery is uncertain");
                final boolean permanent = ambiguous || msg.contains("HTTP 400") || msg.contains("HTTP 404") || msg.contains("HTTP 405") || msg.contains("HTTP 422");
                main.post(() -> {
                    if (destroyed) return;
                    replayingOffline = false;
                    if (permanent && !pendingOfflineDrafts.isEmpty()) {
                        pendingOfflineDrafts.remove(0);
                        updateOfflineReplayBanner();
                        if (ambiguous) {
                            toast("Offline replay delivery uncertain \u2014 refreshing chat");
                            if (head[0].equals(openConvId)) fetchTranscript(head[0], false);
                        } else {
                            toast("Dropped invalid offline draft: " + msg);
                        }
                        flushPendingOfflineDrafts();
                    }
                });
            }
        });
    }

    @Override
    public void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void showKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && v != null) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private FrameLayout.LayoutParams matchFrame() {
        return new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(float d) {
        return Math.round(d * getResources().getDisplayMetrics().density);
    }
}
