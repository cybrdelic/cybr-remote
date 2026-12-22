package com.cybrdelic.antigravity;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Unified physical gesture helpers with VelocityTracker + Spring snapping:
 * - Drag-to-dismiss bottom sheets (with live backdrop blur scrubbing)
 * - Edge & chat-body swipe-back navigation from Chat to Home (with parallax reveal)
 * - Horizontal row swipe shortcuts on Home feed (Pin / Archive)
 * - Pull-to-refresh floating Liquid Glass orb on Home
 */
final class GestureHelper {
    private static final int[] TMP_LOC = new int[2];

    private GestureHelper() {}

    interface SheetDragListener {
        void onDragProgress(float openFraction);
        void onDismiss();
        default void onSnapBack() { onDragProgress(1f); }
    }

    interface SwipeBackListener {
        void onCommitBack();
    }

    interface RowSwipeListener {
        void onSwipeRightPin();
        void onSwipeLeftStar();
    }

    private static void addRawMovement(VelocityTracker vt, MotionEvent ev) {
        if (vt == null || ev == null) return;
        MotionEvent rawEv = MotionEvent.obtain(ev);
        rawEv.offsetLocation(ev.getRawX() - ev.getX(), ev.getRawY() - ev.getY());
        vt.addMovement(rawEv);
        rawEv.recycle();
    }

    static void attachSheetDragDismiss(final View sheetCard,
                                       final View dragHandleHeader,
                                       final ScrollView innerScroll,
                                       final Haptics haptics,
                                       final SheetDragListener listener) {
        if (sheetCard == null) return;
        final int slop = ViewConfiguration.get(sheetCard.getContext()).getScaledTouchSlop();
        final float maxDim = Theme.dp(sheetCard.getContext(), 280);

        if (dragHandleHeader != null) {
            final float[] hDown = new float[2];
            final boolean[] hHasDown = {false};
            final boolean[] hDragging = {false};
            final VelocityTracker[] hVt = {null};
            dragHandleHeader.setOnTouchListener((v, ev) -> {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        hDown[0] = ev.getRawX();
                        hDown[1] = ev.getRawY();
                        hHasDown[0] = true;
                        hDragging[0] = false;
                        if (hVt[0] != null) hVt[0].recycle();
                        hVt[0] = VelocityTracker.obtain();
                        addRawMovement(hVt[0], ev);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!hHasDown[0]) {
                            hDown[0] = ev.getRawX();
                            hDown[1] = ev.getRawY();
                            hHasDown[0] = true;
                            if (hVt[0] != null) hVt[0].recycle();
                            hVt[0] = VelocityTracker.obtain();
                        }
                        addRawMovement(hVt[0], ev);
                        float dy = ev.getRawY() - hDown[1];
                        float dx = ev.getRawX() - hDown[0];
                        if (!hDragging[0] && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                            hDragging[0] = true;
                            hDown[1] = ev.getRawY(); // Re-anchor cleanly to prevent slop jump
                            Spring.cancelAll(sheetCard);
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (hDragging[0]) {
                            float dragDy = ev.getRawY() - hDown[1];
                            float ty = dragDy >= 0f ? dragDy : dragDy * 0.14f;
                            sheetCard.setTranslationY(ty);
                            float frac = 1f - Math.max(0f, Math.min(1f, ty / maxDim));
                            if (listener != null) listener.onDragProgress(frac);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float curY = sheetCard.getTranslationY();
                        float vy = 0f;
                        if (hVt[0] != null) {
                            addRawMovement(hVt[0], ev);
                            hVt[0].computeCurrentVelocity(1000);
                            vy = hVt[0].getYVelocity();
                            hVt[0].recycle();
                            hVt[0] = null;
                        }
                        boolean wasDrag = hDragging[0];
                        hHasDown[0] = false;
                        hDragging[0] = false;
                        if (wasDrag) {
                            if (ev.getActionMasked() == MotionEvent.ACTION_UP
                                    && (curY > Theme.dp(sheetCard.getContext(), 110) || vy > 900f)) {
                                if (haptics != null) haptics.dismiss(sheetCard);
                                if (listener != null) listener.onDismiss();
                            } else {
                                Spring.springTranslate(sheetCard, 0f, 0f, 780f, 34f);
                                if (listener != null) listener.onSnapBack();
                            }
                        }
                        return wasDrag;
                }
                return false;
            });
        }

        if (innerScroll != null) {
            final float[] sDown = new float[2];
            final int[] sStartY = {0};
            final long[] sDownTime = {-1L};
            final boolean[] sHasDown = {false};
            final boolean[] sDragging = {false};
            final boolean[] sScrollLocked = {false};
            final boolean[] sSynthesizing = {false};
            final VelocityTracker[] sVt = {null};
            final float startThresh = Math.max(Theme.dp(sheetCard.getContext(), 18), slop * 1.8f);
            innerScroll.setOnTouchListener((v, ev) -> {
                if (sSynthesizing[0]) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_POINTER_DOWN) {
                    if (!sDragging[0]) sScrollLocked[0] = true;
                    return false;
                }
                switch (act) {
                    case MotionEvent.ACTION_DOWN:
                        sDown[0] = ev.getRawX();
                        sDown[1] = ev.getRawY();
                        sStartY[0] = innerScroll.getScrollY();
                        sDownTime[0] = ev.getDownTime();
                        sHasDown[0] = true;
                        sDragging[0] = false;
                        sScrollLocked[0] = sStartY[0] > 0 || innerScroll.canScrollVertically(-1);
                        if (sVt[0] != null) sVt[0].recycle();
                        sVt[0] = VelocityTracker.obtain();
                        addRawMovement(sVt[0], ev);
                        return false; // Let ScrollView & child rows handle tap/scroll normally
                    case MotionEvent.ACTION_MOVE:
                        // Clickable rows inside ScrollView consume ACTION_DOWN before innerScroll.onTouch runs;
                        // re-initialize whenever a new gesture (different downTime) starts so stale anchors never leak.
                        if (!sHasDown[0] || sDownTime[0] != ev.getDownTime()) {
                            sDown[0] = ev.getRawX();
                            sDown[1] = ev.getRawY();
                            sStartY[0] = innerScroll.getScrollY();
                            sDownTime[0] = ev.getDownTime();
                            sHasDown[0] = true;
                            sDragging[0] = false;
                            sScrollLocked[0] = sStartY[0] > 0 || innerScroll.canScrollVertically(-1);
                            if (sVt[0] != null) sVt[0].recycle();
                            sVt[0] = VelocityTracker.obtain();
                            addRawMovement(sVt[0], ev);
                            return false;
                        }
                        if (sScrollLocked[0]) return false;
                        addRawMovement(sVt[0], ev);
                        float dy = ev.getRawY() - sDown[1];
                        float dx = ev.getRawX() - sDown[0];
                        if (!sDragging[0]) {
                            // If user drags upward (scrolling down) or content scrolled, lock out sheet-dismiss for this gesture
                            if (dy < -slop || innerScroll.getScrollY() > 0 || innerScroll.canScrollVertically(-1)) {
                                sScrollLocked[0] = true;
                                return false;
                            }
                            if (sStartY[0] <= 0 && innerScroll.getScrollY() <= 0
                                    && dy > startThresh && dy > Math.abs(dx) * 1.6f) {
                                sDragging[0] = true;
                                sDown[1] = ev.getRawY(); // Re-anchor cleanly
                                Spring.cancelAll(sheetCard);
                                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                                // Cleanly release ScrollView internal drag/overscroll state
                                MotionEvent cancelEv = MotionEvent.obtain(ev);
                                cancelEv.setAction(MotionEvent.ACTION_CANCEL);
                                sSynthesizing[0] = true;
                                try { innerScroll.onTouchEvent(cancelEv); } finally { sSynthesizing[0] = false; }
                                cancelEv.recycle();
                            } else {
                                return false;
                            }
                        }
                        if (sDragging[0]) {
                            float dragDy = ev.getRawY() - sDown[1];
                            if (dragDy <= 0f) {
                                // User reversed direction upward — hand seamlessly back to ScrollView!
                                sDragging[0] = false;
                                sScrollLocked[0] = true;
                                sheetCard.setTranslationY(0f);
                                if (listener != null) listener.onDragProgress(1f);
                                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                                MotionEvent downEv = MotionEvent.obtain(ev);
                                downEv.setAction(MotionEvent.ACTION_DOWN);
                                sSynthesizing[0] = true;
                                try { innerScroll.onTouchEvent(downEv); } finally { sSynthesizing[0] = false; }
                                downEv.recycle();
                                return false;
                            }
                            sheetCard.setTranslationY(dragDy);
                            float frac = 1f - Math.max(0f, Math.min(1f, dragDy / maxDim));
                            if (listener != null) listener.onDragProgress(frac);
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float curY = sheetCard.getTranslationY();
                        float vy = 0f;
                        if (sVt[0] != null) {
                            addRawMovement(sVt[0], ev);
                            sVt[0].computeCurrentVelocity(1000);
                            vy = sVt[0].getYVelocity();
                            sVt[0].recycle();
                            sVt[0] = null;
                        }
                        boolean wasDrag = sDragging[0];
                        sHasDown[0] = false;
                        sDragging[0] = false;
                        sScrollLocked[0] = false;
                        sDownTime[0] = -1L;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                        if (wasDrag) {
                            if (act == MotionEvent.ACTION_UP
                                    && (curY > Theme.dp(sheetCard.getContext(), 110) || vy > 900f)) {
                                if (haptics != null) haptics.dismiss(sheetCard);
                                if (listener != null) listener.onDismiss();
                            } else {
                                Spring.springTranslate(sheetCard, 0f, 0f, 780f, 34f);
                                if (listener != null) listener.onSnapBack();
                            }
                            return true;
                        }
                        return false;
                }
                return false;
            });
        }
    }

    static boolean handleEdgeSwipeBackTouch(MotionEvent ev,
                                            View chatScreen,
                                            View homeScreen,
                                            float[] state, // [0]=downX, [1]=downY, [2]=active(0/1), [3]=tracking(0/1)
                                            VelocityTracker[] vtHolder,
                                            Haptics haptics,
                                            SwipeBackListener listener) {
        if (chatScreen == null || chatScreen.getVisibility() != View.VISIBLE) return false;
        int slop = ViewConfiguration.get(chatScreen.getContext()).getScaledTouchSlop();
        float edgePx = Theme.dp(chatScreen.getContext(), 34);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                state[0] = ev.getRawX();
                state[1] = ev.getRawY();
                state[2] = 0f;
                boolean insideHScroll = isTouchInsideHorizontalScroll(chatScreen, state[0], state[1]);
                state[3] = (state[0] <= edgePx && !insideHScroll) ? 1f : 0f;
                if (state[3] > 0.5f) {
                    if (vtHolder[0] != null) vtHolder[0].recycle();
                    vtHolder[0] = VelocityTracker.obtain();
                    addRawMovement(vtHolder[0], ev);
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (state[3] < 0.5f) return false;
                addRawMovement(vtHolder[0], ev);
                float dx = ev.getRawX() - state[0];
                float dy = ev.getRawY() - state[1];
                if (state[2] < 0.5f) {
                    if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                        state[3] = 0f;
                        if (vtHolder[0] != null) { vtHolder[0].recycle(); vtHolder[0] = null; }
                        return false;
                    }
                    if (dx > slop && dx > Math.abs(dy) * 1.4f) {
                        state[2] = 1f;
                        state[0] = ev.getRawX();
                        Spring.cancelAll(chatScreen);
                        if (homeScreen != null) {
                            Spring.cancelAll(homeScreen);
                            homeScreen.setVisibility(View.VISIBLE);
                        }
                    }
                }
                if (state[2] > 0.5f) {
                    float w = Math.max(1f, chatScreen.getWidth());
                    float tx = Math.max(0f, ev.getRawX() - state[0]);
                    float prog = Math.min(1f, tx / w);
                    chatScreen.setTranslationX(tx);
                    chatScreen.setAlpha(1f - prog * 0.25f);
                    if (homeScreen != null) {
                        homeScreen.setAlpha(0.35f + 0.65f * prog);
                        homeScreen.setTranslationX(-Theme.dp(chatScreen.getContext(), 28) * (1f - prog));
                        float homeScale = 0.96f + 0.04f * prog;
                        homeScreen.setScaleX(homeScale);
                        homeScreen.setScaleY(homeScale);
                    }
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (state[3] < 0.5f && state[2] < 0.5f) return false;
                state[3] = 0f;
                float vx = 0f;
                if (vtHolder[0] != null) {
                    addRawMovement(vtHolder[0], ev);
                    vtHolder[0].computeCurrentVelocity(1000);
                    vx = vtHolder[0].getXVelocity();
                    vtHolder[0].recycle();
                    vtHolder[0] = null;
                }
                if (state[2] > 0.5f) {
                    state[2] = 0f;
                    float w = Math.max(1f, chatScreen.getWidth());
                    float tx = chatScreen.getTranslationX();
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && (tx > w * 0.30f || vx > 950f)) {
                        if (haptics != null) haptics.dismiss(chatScreen);
                        if (listener != null) listener.onCommitBack();
                    } else {
                        Spring.springTranslate(chatScreen, 0f, 0f, 800f, 36f, () -> {
                            if (homeScreen != null && chatScreen.getVisibility() == View.VISIBLE
                                    && chatScreen.getTranslationX() < 2f) {
                                homeScreen.setVisibility(View.GONE);
                                homeScreen.setAlpha(1f);
                                homeScreen.setTranslationX(0f);
                                homeScreen.setScaleX(1f);
                                homeScreen.setScaleY(1f);
                            }
                        });
                        Spring.springAlpha(chatScreen, 1f, 760f, 36f, null);
                        if (homeScreen != null) {
                            Spring.springAlpha(homeScreen, 0f, 760f, 36f, null);
                            Spring.springScale(homeScreen, 0.96f, 760f, 36f);
                        }
                    }
                    return true;
                }
                return false;
        }
        return false;
    }

    static boolean isTouchInsideHorizontalScroll(View root, float rawX, float rawY) {
        if (root == null || root.getVisibility() != View.VISIBLE) return false;
        if (root instanceof HorizontalScrollView) {
            root.getLocationOnScreen(TMP_LOC);
            if (rawX >= TMP_LOC[0] && rawX <= TMP_LOC[0] + root.getWidth()
                    && rawY >= TMP_LOC[1] && rawY <= TMP_LOC[1] + root.getHeight()) {
                return true;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (isTouchInsideHorizontalScroll(vg.getChildAt(i), rawX, rawY)) return true;
            }
        }
        return false;
    }

    private static boolean hasActiveTextSelection(View root) {
        if (root == null || root.getVisibility() != View.VISIBLE) return false;
        if (root instanceof TextView) {
            if (((TextView) root).hasSelection()) return true;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (hasActiveTextSelection(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }

    static boolean handleChatBodySwipe(MotionEvent ev,
                                         View root,
                                         float[] state, // [0]=downX, [1]=downY, [2]=0 idle / 1 armed / 2 triggered
                                         Haptics haptics,
                                         Runnable onSwipeRightHome,
                                         Runnable onSwipeLeftOverview) {
        return handleChatBodySwipe(ev, root, 0, -1, state, haptics, onSwipeRightHome, onSwipeLeftOverview);
    }

    static boolean handleChatBodySwipe(MotionEvent ev,
                                         View root,
                                         int imeBottomPx,
                                         float[] state,
                                         Haptics haptics,
                                         Runnable onSwipeRightHome,
                                         Runnable onSwipeLeftOverview) {
        return handleChatBodySwipe(ev, root, imeBottomPx, -1, state, haptics, onSwipeRightHome, onSwipeLeftOverview);
    }

    static boolean handleChatBodySwipe(MotionEvent ev,
                                         View root,
                                         int imeBottomPx,
                                         int bottomChromeTopLocalY,
                                         float[] state, // [0]=downX, [1]=downY, [2]=0 idle / 1 armed / 2 dragRight / 3 dragLeft
                                         Haptics haptics,
                                         Runnable onSwipeRightHome,
                                         Runnable onSwipeLeftOverview) {
        return handleChatBodySwipe(ev, root, null, imeBottomPx, bottomChromeTopLocalY, state, null, haptics,
            onSwipeRightHome, onSwipeLeftOverview);
    }

    static boolean handleChatBodySwipe(MotionEvent ev,
                                         View chatScreen,
                                         View homeScreen,
                                         int imeBottomPx,
                                         int bottomChromeTopLocalY,
                                         float[] state, // [0]=downX, [1]=downY, [2]=0 idle / 1 armed / 2 dragRight / 3 dragLeft
                                         VelocityTracker[] vtHolder,
                                         Haptics haptics,
                                         Runnable onSwipeRightHome,
                                         Runnable onSwipeLeftOverview) {
        if (chatScreen == null) return false;
        int slop = ViewConfiguration.get(chatScreen.getContext()).getScaledTouchSlop();
        chatScreen.getLocationOnScreen(TMP_LOC);
        float rootTopOnScreen = TMP_LOC[1];
        float leftEdgeExclude = TMP_LOC[0] + Theme.dp(chatScreen.getContext(), 34);
        float topExcludeY = rootTopOnScreen + Theme.dp(chatScreen.getContext(), 84);
        float bottomExcludeY = bottomChromeTopLocalY > 0
            ? (rootTopOnScreen + bottomChromeTopLocalY)
            : (rootTopOnScreen + chatScreen.getHeight() - Theme.dp(chatScreen.getContext(), 132) - Math.max(0, imeBottomPx));
        float engagePx = Math.max(Theme.dp(chatScreen.getContext(), 28), slop * 2.2f);
        float leftTriggerPx = Theme.dp(chatScreen.getContext(), 68);
        float maxLeftPullPx = Theme.dp(chatScreen.getContext(), 44);
        float vertDisarmPx = Math.max(slop, Theme.dp(chatScreen.getContext(), 14));

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                state[0] = ev.getRawX();
                state[1] = ev.getRawY();
                boolean eligible = state[0] > leftEdgeExclude
                    && state[1] < bottomExcludeY
                    && state[1] > topExcludeY
                    && !isTouchInsideHorizontalScroll(chatScreen, state[0], state[1])
                    && !hasActiveTextSelection(chatScreen);
                state[2] = eligible ? 1f : 0f;
                if (eligible && vtHolder != null) {
                    if (vtHolder[0] != null) vtHolder[0].recycle();
                    vtHolder[0] = VelocityTracker.obtain();
                    addRawMovement(vtHolder[0], ev);
                }
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (state[2] < 1.5f) {
                    state[2] = 0f;
                    if (vtHolder != null && vtHolder[0] != null) { vtHolder[0].recycle(); vtHolder[0] = null; }
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (state[2] < 0.5f) return false;
                if (vtHolder != null && vtHolder[0] != null) addRawMovement(vtHolder[0], ev);
                if (state[2] < 1.5f) {
                    if (ev.getPointerCount() > 1 || hasActiveTextSelection(chatScreen)) {
                        state[2] = 0f;
                        if (vtHolder != null && vtHolder[0] != null) { vtHolder[0].recycle(); vtHolder[0] = null; }
                        return false;
                    }
                    float dx = ev.getRawX() - state[0];
                    float dy = ev.getRawY() - state[1];
                    if (Math.abs(dy) > vertDisarmPx && Math.abs(dy) > Math.abs(dx) * 0.75f) {
                        state[2] = 0f;
                        if (vtHolder != null && vtHolder[0] != null) { vtHolder[0].recycle(); vtHolder[0] = null; }
                        return false;
                    }
                    if (dx > engagePx && dx > Math.abs(dy) * 2.2f) {
                        state[2] = 2f;
                        state[0] = ev.getRawX();
                        Spring.cancelAll(chatScreen);
                        if (homeScreen != null) {
                            Spring.cancelAll(homeScreen);
                            homeScreen.setVisibility(View.VISIBLE);
                        }
                    } else if (dx < -engagePx && Math.abs(dx) > Math.abs(dy) * 2.2f) {
                        state[2] = 3f;
                        state[0] = ev.getRawX();
                        Spring.cancelAll(chatScreen);
                    } else {
                        return false;
                    }
                }
                if (state[2] > 1.5f && state[2] < 2.5f) {
                    // Interactive finger-tracking right swipe -> Home parallax reveal
                    float w = Math.max(1f, chatScreen.getWidth());
                    float tx = Math.max(0f, ev.getRawX() - state[0]);
                    float prog = Math.min(1f, tx / w);
                    chatScreen.setTranslationX(tx);
                    chatScreen.setAlpha(1f - prog * 0.22f);
                    if (homeScreen != null) {
                        homeScreen.setAlpha(0.35f + 0.65f * prog);
                        homeScreen.setTranslationX(-Theme.dp(chatScreen.getContext(), 28) * (1f - prog));
                        float homeScale = 0.96f + 0.04f * prog;
                        homeScreen.setScaleX(homeScale);
                        homeScreen.setScaleY(homeScale);
                    }
                    return true;
                }
                if (state[2] > 2.5f) {
                    // Interactive damped left pull -> tactile preview before Overview opens on release
                    float rawLeft = Math.max(0f, state[0] - ev.getRawX());
                    float pull = Math.min(maxLeftPullPx, rawLeft * 0.36f);
                    chatScreen.setTranslationX(-pull);
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float mode = state[2];
                state[2] = 0f;
                float vx = 0f;
                if (vtHolder != null && vtHolder[0] != null) {
                    addRawMovement(vtHolder[0], ev);
                    vtHolder[0].computeCurrentVelocity(1000);
                    vx = vtHolder[0].getXVelocity();
                    vtHolder[0].recycle();
                    vtHolder[0] = null;
                }
                if (mode > 1.5f && mode < 2.5f) {
                    float w = Math.max(1f, chatScreen.getWidth());
                    float tx = chatScreen.getTranslationX();
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && (tx > w * 0.26f || vx > 920f)) {
                        if (haptics != null) haptics.dismiss(chatScreen);
                        if (onSwipeRightHome != null) onSwipeRightHome.run();
                    } else {
                        Spring.springTranslate(chatScreen, 0f, 0f, 800f, 36f, () -> {
                            if (homeScreen != null && chatScreen.getVisibility() == View.VISIBLE
                                    && chatScreen.getTranslationX() < 2f) {
                                homeScreen.setVisibility(View.GONE);
                                homeScreen.setAlpha(1f);
                                homeScreen.setTranslationX(0f);
                                homeScreen.setScaleX(1f);
                                homeScreen.setScaleY(1f);
                            }
                        });
                        Spring.springAlpha(chatScreen, 1f, 760f, 36f, null);
                        if (homeScreen != null) {
                            Spring.springAlpha(homeScreen, 0f, 760f, 36f, null);
                            Spring.springScale(homeScreen, 0.96f, 760f, 36f);
                        }
                    }
                    return true;
                }
                if (mode > 2.5f) {
                    float rawLeft = Math.max(0f, state[0] - ev.getRawX());
                    Spring.springTranslate(chatScreen, 0f, 0f, 820f, 36f);
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && (rawLeft >= leftTriggerPx || vx < -850f)) {
                        if (haptics != null) haptics.tick(chatScreen);
                        if (onSwipeLeftOverview != null) onSwipeLeftOverview.run();
                    }
                    return true;
                }
                return false;
        }
        return false;
    }

    /**
     * Attaches a vertical swipe-up gesture onto a clickable pill/button (e.g., Home New Chat FAB -> Search)
     * without interfering with normal taps or long-presses.
     */
    static void attachSwipeUpAction(final View target, final LiquidGlassLensView lens,
                                    final Haptics haptics, final Runnable onSwipeUp) {
        if (target == null || onSwipeUp == null) return;
        final float thresh = Theme.dp(target.getContext(), 44);
        final float[] down = new float[2];
        final boolean[] fired = {false};
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        down[0] = ev.getRawX();
                        down[1] = ev.getRawY();
                        fired[0] = false;
                        Spring.springScale(v, 0.93f, 1100f, 38f);
                        if (lens != null) lens.setPressedState(true);
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (fired[0]) return true;
                        float dy = down[1] - ev.getRawY();
                        float dx = Math.abs(ev.getRawX() - down[0]);
                        if (dy > thresh && dy > dx * 1.4f) {
                            fired[0] = true;
                            v.cancelLongPress();
                            v.setPressed(false);
                            Spring.springScale(v, 1f, 880f, 32f);
                            Spring.springTranslate(v, 0f, 0f, 820f, 34f);
                            if (lens != null) lens.setPressedState(false);
                            if (haptics != null) haptics.tick(v);
                            onSwipeUp.run();
                            return true;
                        } else if (dy > Theme.dp(v.getContext(), 10) && dy > dx * 1.2f) {
                            v.setTranslationY(-Math.min(Theme.dp(v.getContext(), 14), dy * 0.25f));
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        Spring.springScale(v, 1f, 880f, 32f);
                        Spring.springTranslate(v, 0f, 0f, 820f, 34f);
                        if (lens != null) lens.setPressedState(false);
                        return fired[0];
                }
                return false;
            }
        });
    }

    static void attachRowSwipeActions(final View row, final Haptics haptics, final RowSwipeListener listener) {
        attachRowSwipeActions(row, null, null, haptics, listener);
    }

    static void attachRowSwipeActions(final View row,
                                      final View leftReveal,
                                      final View rightReveal,
                                      final Haptics haptics,
                                      final RowSwipeListener listener) {
        if (row == null) return;
        final int slop = ViewConfiguration.get(row.getContext()).getScaledTouchSlop();
        final float thresh = Theme.dp(row.getContext(), 64);
        final float maxShift = Theme.dp(row.getContext(), 92);

        if (leftReveal != null) leftReveal.setVisibility(View.INVISIBLE);
        if (rightReveal != null) rightReveal.setVisibility(View.INVISIBLE);

        final float swipeStartPx = Math.max(Theme.dp(row.getContext(), 18), slop * 1.8f);
        row.setOnTouchListener(new View.OnTouchListener() {
            float downX = 0f;
            float downY = 0f;
            long downTime = -1L;
            boolean swiping = false;
            boolean verticalLocked = false;
            boolean buzzed = false;

            private void updateReveals(float tx) {
                if (leftReveal != null) {
                    if (tx > 2f) {
                        float p = Math.min(1f, tx / thresh);
                        if (leftReveal.getVisibility() != View.VISIBLE) leftReveal.setVisibility(View.VISIBLE);
                        leftReveal.setAlpha(0.25f + 0.75f * p);
                        leftReveal.setScaleX(0.84f + 0.16f * p);
                        leftReveal.setScaleY(0.84f + 0.16f * p);
                    } else if (leftReveal.getVisibility() != View.INVISIBLE) {
                        leftReveal.setVisibility(View.INVISIBLE);
                    }
                }
                if (rightReveal != null) {
                    if (tx < -2f) {
                        float p = Math.min(1f, Math.abs(tx) / thresh);
                        if (rightReveal.getVisibility() != View.VISIBLE) rightReveal.setVisibility(View.VISIBLE);
                        rightReveal.setAlpha(0.25f + 0.75f * p);
                        rightReveal.setScaleX(0.84f + 0.16f * p);
                        rightReveal.setScaleY(0.84f + 0.16f * p);
                    } else if (rightReveal.getVisibility() != View.INVISIBLE) {
                        rightReveal.setVisibility(View.INVISIBLE);
                    }
                }
            }

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        downTime = ev.getDownTime();
                        swiping = false;
                        verticalLocked = false;
                        buzzed = false;
                        return false;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (!swiping) verticalLocked = true;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (downTime != ev.getDownTime()) {
                            downX = ev.getRawX();
                            downY = ev.getRawY();
                            downTime = ev.getDownTime();
                            swiping = false;
                            verticalLocked = false;
                            buzzed = false;
                        }
                        if (verticalLocked) return false;
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        if (!swiping) {
                            if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) {
                                verticalLocked = true;
                                return false;
                            }
                            if (Math.abs(dx) > swipeStartPx && Math.abs(dx) > Math.abs(dy) * 2.2f) {
                                swiping = true;
                                downX = ev.getRawX();
                                row.cancelLongPress();
                                row.setPressed(false);
                                Spring.cancelAll(row);
                                row.setScaleX(1f);
                                row.setScaleY(1f);
                                if (row.getParent() != null) row.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                        }
                        if (swiping) {
                            float swipeDx = ev.getRawX() - downX;
                            float damp = Math.max(-maxShift, Math.min(maxShift, swipeDx * 0.78f));
                            row.setTranslationX(damp);
                            updateReveals(damp);
                            if (!buzzed && Math.abs(damp) >= thresh) {
                                buzzed = true;
                                if (haptics != null) haptics.tick(row);
                            } else if (buzzed && Math.abs(damp) < thresh * 0.8f) {
                                buzzed = false;
                            }
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (row.getParent() != null) row.getParent().requestDisallowInterceptTouchEvent(false);
                        downTime = -1L;
                        verticalLocked = false;
                        if (swiping) {
                            swiping = false;
                            row.cancelLongPress();
                            row.setPressed(false);
                            float curX = row.getTranslationX();
                            Spring.springTranslate(row, 0f, 0f, 760f, 34f, () -> updateReveals(0f));
                            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                                if (curX >= thresh && listener != null) {
                                    if (haptics != null) haptics.confirm(row);
                                    listener.onSwipeRightPin();
                                } else if (curX <= -thresh && listener != null) {
                                    if (haptics != null) haptics.confirm(row);
                                    listener.onSwipeLeftStar();
                                }
                            }
                            return true;
                        }
                        return false;
                }
                return false;
            }
        });
    }

    static void attachPullToRefresh(final ScrollView scrollView,
                                    final View orbIndicator,
                                    final Haptics haptics,
                                    final Runnable onRefresh) {
        if (scrollView == null || orbIndicator == null) return;
        final int slop = ViewConfiguration.get(scrollView.getContext()).getScaledTouchSlop();
        final float startPullPx = Math.max(Theme.dp(scrollView.getContext(), 22), slop * 2.2f);
        final float triggerPx = Theme.dp(scrollView.getContext(), 68);
        final float maxPullPx = Theme.dp(scrollView.getContext(), 96);

        scrollView.setOnTouchListener(new View.OnTouchListener() {
            float downX = 0f;
            float downY = 0f;
            int startScrollY = 0;
            long lastDownTime = -1L;
            boolean hasDown = false;
            boolean scrollLocked = false;
            boolean pulling = false;
            boolean triggered = false;
            boolean synthesizing = false;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (synthesizing) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_POINTER_DOWN) {
                    if (!pulling) scrollLocked = true;
                    return false;
                }
                switch (act) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        startScrollY = scrollView.getScrollY();
                        lastDownTime = ev.getDownTime();
                        hasDown = true;
                        scrollLocked = startScrollY > 0 || scrollView.canScrollVertically(-1);
                        pulling = false;
                        triggered = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        // Clickable rows inside ScrollView consume ACTION_DOWN before scrollView.onTouch runs;
                        // re-anchor cleanly whenever downTime changes so stale state never leaks across gestures.
                        if (!hasDown || lastDownTime != ev.getDownTime()) {
                            downX = ev.getRawX();
                            downY = ev.getRawY();
                            startScrollY = scrollView.getScrollY();
                            lastDownTime = ev.getDownTime();
                            hasDown = true;
                            scrollLocked = startScrollY > 0 || scrollView.canScrollVertically(-1);
                            pulling = false;
                            triggered = false;
                            return false;
                        }
                        if (scrollLocked) return false;
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        if (!pulling) {
                            if (dy < -slop || scrollView.getScrollY() > 0 || scrollView.canScrollVertically(-1)) {
                                scrollLocked = true;
                                return false;
                            }
                            if (startScrollY <= 0 && scrollView.getScrollY() <= 0
                                    && dy > startPullPx && dy > Math.abs(dx) * 1.8f) {
                                pulling = true;
                                downY = ev.getRawY();
                                Spring.cancelAll(orbIndicator);
                                orbIndicator.setVisibility(View.VISIBLE);
                                // Cleanly end ScrollView drag & release EdgeEffect stretch
                                MotionEvent cancelEv = MotionEvent.obtain(ev);
                                cancelEv.setAction(MotionEvent.ACTION_CANCEL);
                                synthesizing = true;
                                try { scrollView.onTouchEvent(cancelEv); } finally { synthesizing = false; }
                                cancelEv.recycle();
                            }
                        }
                        if (pulling) {
                            float pullDy = ev.getRawY() - downY;
                            if (pullDy <= 0f) {
                                // User reversed upward — cleanly exit pull-to-refresh and resume ScrollView scrolling
                                pulling = false;
                                triggered = false;
                                scrollLocked = true;
                                orbIndicator.setAlpha(0f);
                                orbIndicator.setTranslationY(0f);
                                orbIndicator.setVisibility(View.GONE);
                                MotionEvent downEv = MotionEvent.obtain(ev);
                                downEv.setAction(MotionEvent.ACTION_DOWN);
                                synthesizing = true;
                                try { scrollView.onTouchEvent(downEv); } finally { synthesizing = false; }
                                downEv.recycle();
                                return false;
                            }
                            float damp = Math.max(0f, Math.min(maxPullPx, pullDy * 0.42f));
                            float prog = Math.min(1f, damp / triggerPx);
                            orbIndicator.setAlpha(prog);
                            orbIndicator.setTranslationY(damp);
                            orbIndicator.setScaleX(0.68f + 0.32f * prog);
                            orbIndicator.setScaleY(0.68f + 0.32f * prog);
                            orbIndicator.setRotation(prog * 180f);
                            if (!triggered && damp >= triggerPx) {
                                triggered = true;
                                if (haptics != null) haptics.confirm(orbIndicator);
                            }
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        hasDown = false;
                        scrollLocked = false;
                        lastDownTime = -1L;
                        if (pulling) {
                            pulling = false;
                            boolean fire = triggered && act == MotionEvent.ACTION_UP;
                            triggered = false;
                            if (fire && onRefresh != null) {
                                Spring.springRotation(orbIndicator, orbIndicator.getRotation() + 360f, 520f, 26f);
                                onRefresh.run();
                            }
                            Spring.springAlpha(orbIndicator, 0f, 640f, 34f, () -> {
                                orbIndicator.setVisibility(View.GONE);
                                orbIndicator.setTranslationY(0f);
                            });
                            return true;
                        }
                        triggered = false;
                        return false;
                }
                return false;
            }
        });
    }
}
