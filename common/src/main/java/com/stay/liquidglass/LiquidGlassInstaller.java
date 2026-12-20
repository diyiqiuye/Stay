package com.stay.liquidglass;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import com.stay.core.Prefs;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

final class LiquidGlassInstaller {

    private static final int MAX_ATTEMPTS = 40;
    private static final long RETRY_DELAY_MS = 250L;

    private static final int[] sLoc = new int[2];

    private static final int[] sPos = new int[2];
    private static boolean sKeepFailed;
    private static WeakReference<Activity> sActivityRef = new WeakReference<>(null);
    private static WeakReference<LiquidGlassHostLayout> sHostRef = new WeakReference<>(null);
    private static WeakReference<View> sDropletRef = new WeakReference<>(null);
    private static WeakReference<ViewGroup> sTabRowRef = new WeakReference<>(null);
    private static WeakReference<ViewGroup> sPagerRef = new WeakReference<>(null);
    private static int sLastIndex = -1;
    private static WeakReference<View> sTabViewRef = new WeakReference<>(null);
    private static WeakReference<View> sGlassRef = new WeakReference<>(null);
    private static DropletDragController sDrag;

    private static int sTabStructureSignature;
    private static boolean sTabStructureRefreshPosted;

    private static long sTabRowEmptySinceMs;
    private static final long TAB_ROW_EMPTY_GIVE_UP_MS = 2000L;

    private static int sBarHeight;

    private static int sNavigationInset;

    private static WeakReference<View> sBlurLayerRef = new WeakReference<>(null);
    private static WeakReference<View> sHairlineRef = new WeakReference<>(null);
    private static boolean sBlurRelit;

    private static float sDropletBaseY;

    private static int sDropletGeometryKey;
    private static boolean sDropletLogged;
    private static WeakReference<View> sRevealDecorRef = new WeakReference<>(null);
    private static ViewTreeObserver.OnPreDrawListener sRevealListener;

    private LiquidGlassInstaller() {
    }

    private static final long REVEAL_TIMEOUT_MS = 8000L;

    private static void removeRevealListener() {
        View decor = sRevealDecorRef.get();
        ViewTreeObserver.OnPreDrawListener listener = sRevealListener;
        if (decor != null && listener != null) {
            try {
                decor.getViewTreeObserver().removeOnPreDrawListener(listener);
            } catch (Throwable ignored) {
            }
            try {
                View bar = TabBarBridge.findTabView(decor);
                if (bar != null) {
                    if (bar.getAlpha() != 1f) {
                        bar.setAlpha(1f);
                    }
                    if (bar.getParent() instanceof ViewGroup) {
                        showOwnBlurLayers((ViewGroup) bar.getParent());
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        sRevealDecorRef = new WeakReference<>(null);
        sRevealListener = null;
    }

    private static void hideStockBarUntilInstalled(View decor) {
        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
            return;
        }
        removeRevealListener();
        final View[] barRef = new View[1];
        final long deadline =
                android.os.SystemClock.uptimeMillis() + REVEAL_TIMEOUT_MS;
        ViewTreeObserver.OnPreDrawListener listener =
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
                            if (sRevealListener == this) {
                                removeRevealListener();
                            } else {
                                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                            }
                            return true;
                        }
                        View bar = barRef[0];
                        if (bar == null || bar.getParent() == null) {
                            bar = TabBarBridge.findTabView(decor);
                            barRef[0] = bar;
                        }
                        boolean installed = bar != null
                                && bar.getParent() instanceof LiquidGlassHostLayout;
                        boolean expired =
                                android.os.SystemClock.uptimeMillis() > deadline;
                        if (installed || expired) {
                            if (bar != null && !installed) {
                                bar.setAlpha(1f);
                                if (bar.getParent() instanceof ViewGroup) {
                                    showOwnBlurLayers((ViewGroup) bar.getParent());
                                }
                                LiquidGlassModule.log(android.util.Log.WARN,
                                        "pill never took over, stock bar restored");
                            }
                            if (sRevealListener == this) {
                                removeRevealListener();
                            } else {
                                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                            }
                        } else if (bar != null && bar.getAlpha() != 0f) {
                            bar.setAlpha(0f);

                            if (bar.getParent() instanceof ViewGroup) {
                                hideOwnBlurLayers((ViewGroup) bar.getParent(), bar);
                            }
                        }
                        return true;
                    }
                };
        sRevealDecorRef = new WeakReference<>(decor);
        sRevealListener = listener;
        decor.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    static void scheduleInstall(Activity activity) {
        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
            return;
        }
        sActivityRef = new WeakReference<>(activity);
        View decor = activity.getWindow().getDecorView();
        if (sHostRef.get() == null) {
            hideStockBarUntilInstalled(decor);
        }
        decor.post(() -> tryInstall(activity, decor, 0));
    }

    static void onConfigDisabled() {
        boolean active = sHostRef.get() != null || sRevealDecorRef.get() != null;
        removeRevealListener();
        if (!active) {
            return;
        }
        LiquidGlassHostLayout host = sHostRef.get();
        if (host != null) {
            try {
                host.detach();
            } catch (Throwable ignored) {
            }
        }
        resetState();
        Activity activity = sActivityRef.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            activity = LiquidGlassModule.currentLauncherActivity();
        }
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            LiquidGlassModule.log(android.util.Log.INFO,
                    "liquid glass disabled, recreating launcher for stock bar");
            activity.recreate();
        }
    }

    private static void tryInstall(Activity activity, View decor, int attempt) {
        try {
            if (!Prefs.INSTANCE.liquidGlassEnabled()) {
                return;
            }
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }

            LiquidGlassHostLayout live = sHostRef.get();
            if (live != null && live.isAttachedToWindow()
                    && live.getRootView() == decor.getRootView()) {

                reassertBottom(activity);
                return;
            }
            if (live != null) {
                resetState();
            }
            ViewGroup tabView = TabBarBridge.locateTabView(decor);
            if (tabView == null) {
                if (attempt < MAX_ATTEMPTS) {
                    decor.postDelayed(
                            () -> tryInstall(activity, decor, attempt + 1),
                            RETRY_DELAY_MS);
                } else {
                    LiquidGlassModule.log(android.util.Log.WARN,
                            "tab bar not found after " + MAX_ATTEMPTS
                                    + " attempts, giving up; tree="
                                    + TabBarBridge.describeTree(decor));
                }
                return;
            }
            install(tabView);
        } catch (Throwable t) {
            LiquidGlassModule.logErr("install failed", t);
        }
    }

    private static void resetState() {
        sHostRef = new WeakReference<>(null);
        sTabViewRef = new WeakReference<>(null);
        sGlassRef = new WeakReference<>(null);
        sDropletRef = new WeakReference<>(null);
        sTabRowRef = new WeakReference<>(null);
        sPagerRef = new WeakReference<>(null);
        sDrag = null;
        sTabStructureSignature = 0;
        sTabStructureRefreshPosted = false;
        sTabRowEmptySinceMs = 0L;
        sBarHeight = 0;
        sBlurLayerRef = new WeakReference<>(null);
        sHairlineRef = new WeakReference<>(null);
        sNavBgRef = new WeakReference<>(null);
        sBlurRelit = false;
        sLastIndex = -1;
        sDropletBaseY = 0f;
        sDropletGeometryKey = 0;
        sDropletLogged = false;
        sPaddedScrollers.clear();
        sScrollerPad = 0;
        sPageBarDisagreeSinceMs = 0L;
        LiquidGlassModule.log(android.util.Log.INFO,
                "stale host from a previous Activity dropped, reinstalling");
    }

    static ViewGroup currentPager() {
        return sPagerRef.get();
    }

    private static void install(ViewGroup tabView) {
        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
            return;
        }
        ViewGroup parent = tabView.getParent() instanceof ViewGroup
                ? (ViewGroup) tabView.getParent() : null;
        if (parent == null) {
            return;
        }
        if (parent instanceof LiquidGlassHostLayout) {
            return;
        }

        ViewGroup backdrop = findBackdrop(parent, tabView);
        if (backdrop == null) {
            LiquidGlassModule.log(android.util.Log.WARN,
                    "no backdrop sibling found, glass would refract nothing");
            return;
        }

        int index = parent.indexOfChild(tabView);
        if (index < 0) {
            return;
        }
        ViewGroup.LayoutParams originalLp = tabView.getLayoutParams();

        Context ctx = tabView.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int bottomOffset = Math.round(density * GlassConfig.barOffsetDp);

        int navigationInset = rememberNavigationInset(parent);

        LiquidGlassHostLayout host = new LiquidGlassHostLayout(ctx, backdrop, tabView);

        int navReserve = tabView.getPaddingBottom();

        ViewGroup tabRow = TabBarBridge.findTabRow(tabView);
        int barHeight = contentBarHeight(tabRow, tabView.getHeight() - navReserve);

        host.setupShadow(density, isNight(ctx));
        int shadowPad = host.shadowPad();

        TabGeometrySnapshot geometry = new TabGeometrySnapshot(tabView, tabRow);
        FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);

        hostLp.bottomMargin = bottomOffset - shadowPad;
        FrameLayout.LayoutParams tabLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                barHeight > 0 ? barHeight : ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);

        try {
            parent.removeView(tabView);
            parent.addView(host, index, hostLp);
            host.addView(tabView, tabLp);
        } catch (Throwable t) {
            restoreAfterFailedReparent(parent, tabView, host, index, originalLp);
            LiquidGlassModule.logErr("could not reparent the stock tab bar", t);
            return;
        }

        try {
            dropNavReserve(tabView);
            int barWidth = hugContentWidth(tabRow, density);
            if (barWidth > 0) {
                hostLp.width = barWidth + shadowPad * 2;
                host.setLayoutParams(hostLp);
            }
        } catch (Throwable t) {
            try {
                geometry.restore(density);
            } catch (Throwable restoreError) {
                LiquidGlassModule.logErr("could not restore stock tab geometry",
                        restoreError);
            }
            restoreAfterFailedReparent(parent, tabView, host, index, originalLp);
            LiquidGlassModule.logErr("could not size the floating tab bar", t);
            return;
        }

        tabView.setAlpha(1f);

        sHostRef = new WeakReference<>(host);
        sTabViewRef = new WeakReference<>(tabView);
        sTabRowRef = new WeakReference<>(tabRow);
        sTabStructureSignature = tabStructureSignature(tabRow);
        sTabStructureRefreshPosted = false;
        sPagerRef = new WeakReference<>(backdrop);
        sBarHeight = barHeight;
        sLastIndex = -1;

        TabBarBridge.tryHookPager(backdrop);

        try {
            hideOwnBlurLayers(parent, tabView);
            hideBarHairline(parent, tabView);
            stripSolidBackgrounds(tabView);
            disableTabWidgetStrips(tabView);
        } catch (Throwable t) {
            LiquidGlassModule.logErr("could not remove all stock tab chrome", t);
        }

        boolean insetCounts = extendUnderNavBar(ctx)
                || LiquidGlassModule.app() == HostApp.QQ;
        if (insetCounts) {
            hostLp.bottomMargin = bottomOffset - shadowPad + navigationInset;
            host.setLayoutParams(hostLp);

            host.post(() -> syncHostBottomInset(host, sNavigationInset));
        }

        unclipAncestors(parent);
        attachRenderer(ctx, host, backdrop, density);
        installSelectionWatcher(host);
        watchBottomInset(host, backdrop);

        host.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    private boolean done;

                    @Override
                    public void onGlobalLayout() {
                        if (done) {
                            return;
                        }
                        done = true;
                        host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        host.attach();
                        syncDropletSize(TabBarBridge.currentIndex(tabView));
                        extendPagesToBottom(backdrop);

                        host.postDelayed(() -> extendPagesToBottom(backdrop), 500L);
                        LiquidGlassModule.log(android.util.Log.INFO,
                                "liquid glass installed: hostW=" + host.getWidth()
                                        + " hostH=" + host.getHeight()
                                        + " barH=" + tabView.getHeight()
                                        + " children=" + host.getChildCount());
                    }
                });
    }

    private static void restoreAfterFailedReparent(
            ViewGroup parent, View tabView, LiquidGlassHostLayout host,
            int index, ViewGroup.LayoutParams originalLp) {
        try {
            if (tabView.getParent() instanceof ViewGroup
                    && tabView.getParent() != parent) {
                ((ViewGroup) tabView.getParent()).removeView(tabView);
            }
            if (host.getParent() instanceof ViewGroup) {
                ((ViewGroup) host.getParent()).removeView(host);
            }
            if (tabView.getParent() == null) {
                int safeIndex = Math.max(0, Math.min(index, parent.getChildCount()));
                if (originalLp != null) {
                    parent.addView(tabView, safeIndex, originalLp);
                } else {
                    parent.addView(tabView, safeIndex);
                }
            }
            tabView.setAlpha(1f);
        } catch (Throwable restoreError) {
            LiquidGlassModule.logErr("could not restore the stock tab bar", restoreError);
        }
    }

    private static final class TabGeometrySnapshot {
        private final View mTabView;
        private final int[] mTabPadding = new int[4];
        private final ViewGroup mRow;
        private final int[] mRowPadding = new int[4];
        private final View[] mTabs;
        private final int[] mWidths;
        private final float[] mWeights;
        private final boolean[] mHadLayoutParams;

        TabGeometrySnapshot(View tabView, ViewGroup row) {
            mTabView = tabView;
            mTabPadding[0] = tabView.getPaddingLeft();
            mTabPadding[1] = tabView.getPaddingTop();
            mTabPadding[2] = tabView.getPaddingRight();
            mTabPadding[3] = tabView.getPaddingBottom();
            mRow = row;
            int count = row == null ? 0 : row.getChildCount();
            mTabs = new View[count];
            mWidths = new int[count];
            mWeights = new float[count];
            mHadLayoutParams = new boolean[count];
            if (row == null) {
                return;
            }
            mRowPadding[0] = row.getPaddingLeft();
            mRowPadding[1] = row.getPaddingTop();
            mRowPadding[2] = row.getPaddingRight();
            mRowPadding[3] = row.getPaddingBottom();
            for (int i = 0; i < count; i++) {
                View tab = row.getChildAt(i);
                mTabs[i] = tab;
                ViewGroup.LayoutParams lp = tab.getLayoutParams();
                if (lp == null) {
                    continue;
                }
                mHadLayoutParams[i] = true;
                mWidths[i] = lp.width;
                mWeights[i] = lp instanceof android.widget.LinearLayout.LayoutParams
                        ? ((android.widget.LinearLayout.LayoutParams) lp).weight : 0f;
            }
        }

        void restore(float density) {
            mTabView.setPadding(mTabPadding[0], mTabPadding[1],
                    mTabPadding[2], mTabPadding[3]);
            if (mRow == null) {
                return;
            }
            applyQqIconOnlyAlignment(mRow, false, density);
            mRow.setPadding(mRowPadding[0], mRowPadding[1],
                    mRowPadding[2], mRowPadding[3]);
            for (int i = 0; i < mTabs.length; i++) {
                if (!mHadLayoutParams[i]) {
                    continue;
                }
                View tab = mTabs[i];
                ViewGroup.LayoutParams lp = tab.getLayoutParams();
                if (lp == null) {
                    continue;
                }
                lp.width = mWidths[i];
                if (lp instanceof android.widget.LinearLayout.LayoutParams) {
                    ((android.widget.LinearLayout.LayoutParams) lp).weight = mWeights[i];
                }
                tab.setLayoutParams(lp);
            }
        }
    }

    private static final int EXTEND_TAG_KEY = 0x7F5A0001;

    private static void extendPagesToBottom(ViewGroup pager) {
        if (pager == null) {
            return;
        }

        ViewGroup pagerParent = pager.getParent() instanceof ViewGroup
                ? (ViewGroup) pager.getParent() : null;
        if (pagerParent != null) {
            stretchToBottom(pager, pagerParent.getHeight());
        }
        int target = pager.getHeight();
        for (int i = 0; i < pager.getChildCount(); i++) {
            View page = pager.getChildAt(i);
            if (page instanceof ViewGroup) {

                dropBottomFrost(page);
                stretchToBottom(page, target);
                extendOnePage((ViewGroup) page, target);
            }
        }
    }

    private static void dropBottomFrostAll() {
        ViewGroup pager = sPagerRef.get();
        if (pager == null) {
            return;
        }
        for (int i = 0; i < pager.getChildCount(); i++) {
            dropBottomFrost(pager.getChildAt(i));
        }
    }

    private static final java.util.HashMap<Class<?>, Method[]> sFrostMethods =
            new java.util.HashMap<>();
    private static final java.util.HashSet<Class<?>> sNoFrostClasses =
            new java.util.HashSet<>();
    private static boolean sFrostLogged;

    private static void dropBottomFrost(View page) {
        Class<?> pageClass = page.getClass();
        Method[] methods = sFrostMethods.get(pageClass);
        if (methods == null && !sNoFrostClasses.contains(pageClass)) {
            try {
                methods = new Method[]{
                        pageClass.getMethod("getBottomBlurAreaHeight"),
                        pageClass.getMethod("setBottomBlurAreaHeight", int.class),
                };
                sFrostMethods.put(pageClass, methods);
            } catch (NoSuchMethodException e) {
                sNoFrostClasses.add(pageClass);
            } catch (Throwable t) {
                sNoFrostClasses.add(pageClass);
                LiquidGlassModule.logErr("frosted band lookup", t);
            }
        }
        if (methods == null) {
            return;
        }
        try {
            Object h = methods[0].invoke(page);
            if (!(h instanceof Integer) || (Integer) h == 0) {
                return;
            }
            methods[1].invoke(page, 0);
            if (!sFrostLogged) {
                sFrostLogged = true;
                LiquidGlassModule.log(android.util.Log.INFO,
                        "dropping the pages' " + h + "px frosted bottom band");
            }
        } catch (Throwable ignored) {

        }
    }

    private static void extendOnePage(ViewGroup pg, int targetHeight) {
        int pageHeight = Math.max(pg.getHeight(), targetHeight);
        if (pageHeight <= 0) {
            return;
        }

        if (pg.getPaddingBottom() > 0) {
            pg.setClipToPadding(false);
            pg.setPadding(pg.getPaddingLeft(), pg.getPaddingTop(),
                    pg.getPaddingRight(), 0);
        }
        for (int i = 0; i < pg.getChildCount(); i++) {
            View c = pg.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE
                    || c.getHeight() < pageHeight / 2) {
                continue;
            }
            stretchToBottom(c, pageHeight);
            keepStretchedToBottom(c);
        }
        padScrollersBottom(pg, bottomReserve(pg), 0);
    }

    private static final float LAST_ROW_GAP_DP = 8f;

    private static int bottomReserve(View anchor) {
        LiquidGlassHostLayout host = sHostRef.get();
        if (host == null || host.getHeight() <= 0) {
            return 0;
        }

        ViewGeom.unscaledScreenPos(host, sLoc);

        float pillTop = sLoc[1] - host.getTranslationY() + host.getPaddingTop();
        View root = host.getRootView();
        if (root == null || root.getHeight() <= 0) {
            return 0;
        }
        root.getLocationOnScreen(sLoc);
        float density = anchor.getResources().getDisplayMetrics().density;
        float reserve = (sLoc[1] + root.getHeight()) - pillTop
                + LAST_ROW_GAP_DP * density;
        return reserve > 0f ? Math.round(reserve) : 0;
    }

    private static void stretchToBottom(View c, int pageHeight) {
        if (pageHeight <= 0) {
            return;
        }
        int gap = pageHeight - c.getBottom();
        if (gap <= 8) {
            return;
        }
        ViewGroup.LayoutParams lp = c.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
        boolean changed = false;
        if (mlp.bottomMargin != 0) {
            mlp.bottomMargin = 0;
            changed = true;
        }
        if (mlp.height >= 0) {
            mlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            changed = true;
        }
        if (changed) {
            c.setLayoutParams(mlp);
        }
    }

    private static void keepStretchedToBottom(View c) {
        if (Boolean.TRUE.equals(c.getTag(EXTEND_TAG_KEY))) {
            return;
        }
        c.setTag(EXTEND_TAG_KEY, Boolean.TRUE);
        c.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            ViewGroup parent = v.getParent() instanceof ViewGroup
                    ? (ViewGroup) v.getParent() : null;
            if (parent == null) {
                return;
            }
            dropParentBottomReserve(parent, v);
            ViewGroup grand = parent.getParent() instanceof ViewGroup
                    ? (ViewGroup) parent.getParent() : null;
            if (grand != null) {
                stretchToBottom(parent, grand.getHeight());
            }
            stretchToBottom(v, Math.max(parent.getHeight(),
                    grand == null ? 0 : grand.getHeight()));
        });
    }

    private static void dropParentBottomReserve(ViewGroup parent, View child) {
        int gap = parent.getHeight() - child.getBottom();
        int reserve = parent.getPaddingBottom();
        ViewGroup pager = sPagerRef.get();
        int pageHeight = pager == null ? parent.getHeight() : pager.getHeight();
        if (child.getTop() > 8 || gap <= 8 || reserve <= 0
                || Math.abs(parent.getHeight() - pageHeight) > 8
                || (sBarHeight > 0 && Math.abs(gap - sBarHeight) > 8)
                || Math.abs(reserve - gap) > 8) {
            return;
        }
        int remaining = Math.max(0, reserve - gap);
        parent.setClipToPadding(false);
        parent.setPadding(parent.getPaddingLeft(), parent.getPaddingTop(),
                parent.getPaddingRight(), remaining);
    }

    private static final java.util.ArrayList<WeakReference<ViewGroup>> sPaddedScrollers =
            new java.util.ArrayList<>();
    private static int sScrollerPad;
    private static final int MAX_TRACKED_SCROLLERS = 16;

    private static void maintainScrollerPadding() {
        int pad = sScrollerPad;
        if (pad <= 0) {
            return;
        }
        for (int i = 0; i < sPaddedScrollers.size(); i++) {
            ViewGroup v = sPaddedScrollers.get(i).get();
            if (v == null) {
                continue;
            }
            if (v.getClipToPadding()) {
                v.setClipToPadding(false);
            }
            if (v.getPaddingBottom() != pad) {
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                        v.getPaddingRight(), pad);
            }
        }
    }

    private static void trackPaddedScroller(ViewGroup scroller) {
        for (int i = 0; i < sPaddedScrollers.size(); i++) {
            if (sPaddedScrollers.get(i).get() == scroller) {
                return;
            }
        }
        if (sPaddedScrollers.size() >= MAX_TRACKED_SCROLLERS) {
            sPaddedScrollers.remove(0);
        }
        sPaddedScrollers.add(new WeakReference<>(scroller));
    }

    private static void padScrollersBottom(ViewGroup root, int pad, int depth) {
        if (depth > 12) {
            return;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            View c = root.getChildAt(i);

            if (isViewPagerRecycler(c)) {
                padScrollersBottom((ViewGroup) c, pad, depth + 1);
            } else if (isScroller(c)) {
                ViewGroup sv = (ViewGroup) c;

                int parentHeight = root.getHeight();
                if (c.getTop() <= 8 && parentHeight - c.getBottom() > 8) {
                    dropParentBottomReserve(root, c);
                    stretchToBottom(c, parentHeight);
                    keepStretchedToBottom(c);
                }

                if (sv.getClipToPadding()) {
                    sv.setClipToPadding(false);
                }
                if (sv.getPaddingBottom() != pad) {
                    sv.setPadding(sv.getPaddingLeft(), sv.getPaddingTop(),
                            sv.getPaddingRight(), pad);
                }
                if (pad > 0) {
                    sScrollerPad = pad;
                    trackPaddedScroller(sv);
                }
            } else if (c instanceof ViewGroup) {
                padScrollersBottom((ViewGroup) c, pad, depth + 1);
            }
        }
    }

    private static boolean isViewPagerRecycler(View v) {
        if (!(v instanceof ViewGroup)) {
            return false;
        }
        for (Class<?> k = v.getClass(); k != null; k = k.getSuperclass()) {
            if ("androidx.viewpager2.widget.ViewPager2$RecyclerViewImpl"
                    .equals(k.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isScroller(View v) {
        if (!(v instanceof ViewGroup)) {
            return false;
        }
        if (v instanceof android.widget.ScrollView
                || v instanceof android.widget.AbsListView) {
            return true;
        }
        for (Class<?> k = v.getClass(); k != null; k = k.getSuperclass()) {
            String n = k.getName();
            if ("androidx.recyclerview.widget.RecyclerView".equals(n)
                    || "androidx.core.widget.NestedScrollView".equals(n)) {
                return true;
            }
        }
        return false;
    }

    private static void unclipAncestors(ViewGroup from) {
        ViewGroup v = from;
        for (int i = 0; i < 12 && v != null; i++) {
            v.setClipChildren(false);
            v.setClipToPadding(false);
            if (v.getId() == android.R.id.content) {
                return;
            }
            android.view.ViewParent p = v.getParent();
            v = p instanceof ViewGroup ? (ViewGroup) p : null;
        }
    }

    private static final int ICON_ONLY_TRANSLATION_TAG_KEY = 0x7F5A0003;

    private static android.widget.TextView findTabTitle(View v) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView text = (android.widget.TextView) v;
            CharSequence value = text.getText();
            String name = v.getClass().getName();
            boolean nonEmpty = value != null && value.toString().trim().length() > 0;
            boolean badge = name.contains("Badge") || name.contains("RedTouch");
            Object tag = v.getTag();
            if (nonEmpty && !badge
                    && (tag instanceof CharSequence
                    || name.contains("BlendTextView")
                    || v.getBackground() == null)) {
                return text;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.TextView found = findTabTitle(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean hasUsableTabTitle(View tab) {
        android.widget.TextView title = findTabTitle(tab);
        if (title == null || title.getVisibility() != View.VISIBLE) {
            return false;
        }
        ViewGroup.LayoutParams lp = title.getLayoutParams();
        return lp == null || (lp.width != 0 && lp.height != 0);
    }

    private static View findTabIcon(View v) {
        HostApp app = LiquidGlassModule.app();
        if (app != null && app.isTabIconClass(v.getClass().getName())) {
            return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findTabIcon(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean isQqIconOnlyRow(ViewGroup tabRow) {
        if (LiquidGlassModule.app() != HostApp.QQ || tabRow == null) {
            return false;
        }
        int icons = 0;
        int titles = 0;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() == View.GONE || findTabIcon(tab) == null) {
                continue;
            }
            icons++;
            if (hasUsableTabTitle(tab)) {
                titles++;
            }
        }
        return icons > 0 && titles == 0;
    }

    private static void setIconOnlyTranslation(View v, boolean iconOnly, float offset) {
        Object saved = v.getTag(ICON_ONLY_TRANSLATION_TAG_KEY);
        if (iconOnly) {
            float base;
            if (saved instanceof Float) {
                base = (Float) saved;
            } else {
                base = v.getTranslationY();
                v.setTag(ICON_ONLY_TRANSLATION_TAG_KEY, base);
            }
            float desired = base + offset;
            if (Math.abs(v.getTranslationY() - desired) > 0.5f) {
                v.setTranslationY(desired);
            }
        } else if (saved instanceof Float) {
            v.setTranslationY((Float) saved);
            v.setTag(ICON_ONLY_TRANSLATION_TAG_KEY, null);
        }
    }

    private static void alignQqIconOnlyContent(View v, boolean iconOnly, float offset) {
        String name = v.getClass().getName();
        HostApp app = LiquidGlassModule.app();
        if ((app != null && app.isTabIconClass(name))
                || name.contains("Badge")) {
            setIconOnlyTranslation(v, iconOnly, offset);
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                alignQqIconOnlyContent(group.getChildAt(i), iconOnly, offset);
            }
        }
    }

    private static void applyQqIconOnlyAlignment(
            ViewGroup tabRow, boolean iconOnly, float density) {
        float offset = density * 7.5f;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() != View.GONE) {
                alignQqIconOnlyContent(tab, iconOnly, offset);
            }
        }
    }

    private static int leafContentWidth(View v) {
        if (v.getVisibility() != View.VISIBLE) {
            return 0;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            int widest = 0;
            for (int i = 0; i < g.getChildCount(); i++) {
                widest = Math.max(widest, leafContentWidth(g.getChildAt(i)));
            }
            return widest;
        }

        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null && lp.width == ViewGroup.LayoutParams.MATCH_PARENT) {
            return 0;
        }
        return v.getWidth();
    }

    private static int hugContentWidth(ViewGroup tabRow, float density) {
        if (tabRow == null || tabRow.getChildCount() == 0) {
            return 0;
        }
        boolean iconOnly = isQqIconOnlyRow(tabRow);
        applyQqIconOnlyAlignment(tabRow, iconOnly, density);
        int childCount = tabRow.getChildCount();
        int count = 0;
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int measured = 0;
        int leaf = 0;
        int slot = 0;
        for (int i = 0; i < childCount; i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() == View.GONE) {
                continue;
            }
            count++;
            tab.measure(unspecified, unspecified);
            measured = Math.max(measured, tab.getMeasuredWidth());
            leaf = Math.max(leaf, leafContentWidth(tab));
            slot = Math.max(slot, tab.getWidth());
        }
        if (count == 0) {
            return 0;
        }

        if (slot > 0 && measured > slot) {
            LiquidGlassModule.log(android.util.Log.INFO,
                    "unbounded measure returned " + measured + " for a " + slot
                            + "px column; using the leaf width instead");
            measured = 0;
        }

        int widest = iconOnly ? Math.round(density * 24f) : Math.max(measured, leaf);
        if (widest <= 0) {
            return 0;
        }

        int pad = Math.round(density * 4f);
        int tabWidth = widest + Math.round(density * 32f);
        int screen = tabRow.getResources().getDisplayMetrics().widthPixels;
        int maxTotal = screen - Math.round(density * 24f);
        if (tabWidth * count + pad * 2 > maxTotal) {
            tabWidth = (maxTotal - pad * 2) / count;
        }
        for (int i = 0; i < childCount; i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() == View.GONE) {
                continue;
            }
            ViewGroup.LayoutParams lp = tab.getLayoutParams();
            if (lp == null) {
                continue;
            }
            lp.width = tabWidth;
            if (lp instanceof android.widget.LinearLayout.LayoutParams) {
                ((android.widget.LinearLayout.LayoutParams) lp).weight = 0f;
            }
            tab.setLayoutParams(lp);
        }

        tabRow.setPadding(pad, 0, pad, 0);
        int total = tabWidth * count + pad * 2;
        LiquidGlassModule.log(android.util.Log.INFO,
                "tab row hugged: content=" + widest
                        + " (measured=" + measured + " leaf=" + leaf + ")"
                        + " mode=" + (iconOnly ? "icon-only" : "title")
                        + " tabWidth=" + tabWidth
                        + " total=" + total + " screen=" + screen);
        return total;
    }

    private static float hideShortfall(LiquidGlassHostLayout host, View tabView) {
        float travel = tabView.getHeight();
        if (travel <= 0f) {
            return 0f;
        }
        host.getLocationOnScreen(sLoc);

        float pillTop = sLoc[1] - host.getTranslationY() + host.getPaddingTop();
        View root = host.getRootView();
        root.getLocationOnScreen(sLoc);
        float need = sLoc[1] + root.getHeight() - pillTop;
        return Math.max(0f, need / travel - 1f);
    }

    private static void followBarOffset(LiquidGlassHostLayout host) {
        View tabView = sTabViewRef.get();
        if (tabView == null) {
            return;
        }

        if (tabView.getBackground() != null) {
            stripSolidBackgrounds(tabView);
        }
        float ty = tabView.getTranslationY();
        float alpha = tabView.getAlpha();
        boolean gone = tabView.getVisibility() != View.VISIBLE;

        host.setTranslationY(ty == 0f ? 0f : hideShortfall(host, tabView) * ty);

        View glass = sGlassRef.get();
        if (glass != null && glass.getTranslationY() != ty) {
            glass.setTranslationY(ty);
        }
        View droplet = sDropletRef.get();
        if (droplet != null) {
            droplet.setTranslationY(sDropletBaseY + ty);
            droplet.setAlpha(gone ? 0f : alpha);
        }
        if (glass != null) {
            glass.setAlpha(gone ? 0f : alpha);
        }
        host.setShadowOffsetY(gone ? Float.MAX_VALUE : ty, alpha);
    }

    private static void holdHidden(View v, boolean report) {
        if (v == null || v.getVisibility() == View.GONE) {
            return;
        }
        v.setVisibility(View.GONE);
        if (report && !sBlurRelit) {
            sBlurRelit = true;
            LiquidGlassModule.log(android.util.Log.INFO,
                    "the app re-lit its own blur layer; holding it hidden");
        }
    }

    private static void holdOwnBarChromeHidden(LiquidGlassHostLayout host) {
        android.view.ViewParent rawParent = host.getParent();
        HostApp app = LiquidGlassModule.app();
        if (rawParent instanceof ViewGroup
                && app != null && app.hiddenSiblings.length > 0) {
            ViewGroup parent = (ViewGroup) rawParent;
            View tabView = sTabViewRef.get();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View c = parent.getChildAt(i);
                if (c != tabView && app.isHiddenSibling(c.getClass().getName())) {
                    sBlurLayerRef = new WeakReference<>(c);
                    holdHidden(c, true);
                }
            }
        } else {
            holdHidden(sBlurLayerRef.get(), true);
        }
        holdHidden(sHairlineRef.get(), false);
    }

    private static WeakReference<View> sNavBgRef = new WeakReference<>(null);
    private static int sNavBgId = -1;

    private static View navBarBackground(View decor) {
        View v = sNavBgRef.get();
        if (v != null && v.getParent() != null
                && v.getRootView() == decor.getRootView()) {
            return v;
        }
        if (sNavBgId == -1) {
            sNavBgId = decor.getResources().getIdentifier(
                    "navigationBarBackground", "id", "android");
        }
        if (sNavBgId == 0) {
            return null;
        }
        v = decor.findViewById(sNavBgId);
        sNavBgRef = new WeakReference<>(v);
        return v;
    }

    private static void keepNavBarClear() {
        Activity a = sActivityRef.get();
        if (a == null) {
            return;
        }
        View decor = a.getWindow().getDecorView();
        View navBg = navBarBackground(decor);
        if (navBg != null && navBg.getVisibility() != View.GONE) {
            navBg.setVisibility(View.GONE);
        }

        int vis = decor.getSystemUiVisibility();
        if ((vis & View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION) == 0) {
            decor.setSystemUiVisibility(
                    vis | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private static int tabStructureSignature(ViewGroup tabRow) {
        if (tabRow == null) {
            return 0;
        }
        int signature = System.identityHashCode(tabRow);
        signature = signature * 31 + tabRow.getVisibility();
        signature = signature * 31 + tabRow.getChildCount();
        signature = signature * 31 + (isQqIconOnlyRow(tabRow) ? 1 : 0);
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            signature = signature * 31 + System.identityHashCode(tab);
            signature = signature * 31 + tab.getVisibility();
            ViewGroup.LayoutParams lp = tab.getLayoutParams();
            signature = signature * 31 + System.identityHashCode(lp);
            boolean equalWeight = lp != null && lp.width == 0;
            if (lp instanceof android.widget.LinearLayout.LayoutParams) {
                equalWeight |= ((android.widget.LinearLayout.LayoutParams) lp).weight != 0f;
            }
            signature = signature * 31 + (equalWeight ? 1 : 0);
            if (tab instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) tab;
                signature = signature * 31 + group.getChildCount();
                for (int j = 0; j < group.getChildCount(); j++) {
                    View child = group.getChildAt(j);
                    signature = signature * 31 + System.identityHashCode(child);
                    signature = signature * 31 + child.getVisibility();
                }
            }
        }
        return signature;
    }

    private static boolean scheduleTabStructureRefreshIfNeeded(
            LiquidGlassHostLayout host) {
        View tabView = sTabViewRef.get();
        if (!(tabView instanceof ViewGroup)) {
            return false;
        }
        ViewGroup current = TabBarBridge.findTabRow((ViewGroup) tabView);
        if (current == null || current.getVisibility() != View.VISIBLE
                || TabBarBridge.tabCount(current) == 0) {

            ViewGroup bound = sTabRowRef.get();
            boolean boundUsable = bound != null && bound.isAttachedToWindow()
                    && bound.getVisibility() == View.VISIBLE
                    && TabBarBridge.tabCount(bound) > 0;
            if (boundUsable) {
                sTabRowEmptySinceMs = 0L;
                return true;
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (sTabRowEmptySinceMs == 0L) {
                sTabRowEmptySinceMs = now;
            }
            return now - sTabRowEmptySinceMs < TAB_ROW_EMPTY_GIVE_UP_MS;
        }
        sTabRowEmptySinceMs = 0L;
        if (sTabStructureRefreshPosted) {
            return true;
        }
        int signature = tabStructureSignature(current);
        if (current == sTabRowRef.get() && signature == sTabStructureSignature) {
            return false;
        }
        sTabStructureRefreshPosted = true;
        host.post(() -> refreshTabStructure(host));
        return true;
    }

    private static void refreshTabStructure(LiquidGlassHostLayout host) {
        try {
            if (host != sHostRef.get() || host.getParent() == null) {
                return;
            }
            View tabView = sTabViewRef.get();
            if (!(tabView instanceof ViewGroup)) {
                return;
            }
            ViewGroup tabRow = TabBarBridge.findTabRow((ViewGroup) tabView);
            if (tabRow == null || tabRow.getVisibility() != View.VISIBLE
                    || TabBarBridge.tabCount(tabRow) == 0) {
                return;
            }

            stripSolidBackgrounds(tabView);
            disableTabWidgetStrips(tabView);
            dropNavReserve(tabView);
            ViewGroup.LayoutParams tabLp = tabView.getLayoutParams();
            if (tabLp != null && sBarHeight > 0 && tabLp.height != sBarHeight) {
                tabLp.height = sBarHeight;
                tabView.setLayoutParams(tabLp);
            }
            float density = host.getResources().getDisplayMetrics().density;
            int barWidth = hugContentWidth(tabRow, density);
            if (barWidth <= 0) {
                return;
            }
            ViewGroup.LayoutParams lp = host.getLayoutParams();
            int desired = barWidth + host.shadowPad() * 2;
            if (lp != null && lp.width != desired) {
                lp.width = desired;
                host.setLayoutParams(lp);
            }

            sTabRowRef = new WeakReference<>(tabRow);
            sTabStructureSignature = tabStructureSignature(tabRow);
            View droplet = sDropletRef.get();
            if (droplet instanceof DropletPanel) {
                ((DropletPanel) droplet).setTabRow(tabRow);
            }
            if (sDrag != null) {
                sDrag.setTabRow(tabRow);
            }

            sLastIndex = -1;
            tabRow.requestLayout();
            tabView.requestLayout();
            host.requestLayout();
            LiquidGlassModule.log(android.util.Log.INFO,
                    "tab structure rebound: row=" + tabRow.getClass().getName()
                            + " children=" + tabRow.getChildCount()
                            + " hostWidth=" + (lp == null ? 0 : lp.width)
                            + " barHeight=" + sBarHeight);
        } catch (Throwable t) {
            LiquidGlassModule.logErr("tab structure refresh failed", t);
        } finally {
            sTabStructureRefreshPosted = false;
        }
    }

    private static boolean restoreBarContentHeight(LiquidGlassHostLayout host) {
        View tabView = sTabViewRef.get();
        if (tabView == null) {
            return false;
        }
        boolean changed = dropNavReserve(tabView) > 0;
        ViewGroup.LayoutParams lp = tabView.getLayoutParams();
        if (lp != null && sBarHeight > 0 && lp.height != sBarHeight) {
            lp.height = sBarHeight;
            tabView.setLayoutParams(lp);
            changed = true;
        }
        if (changed) {
            tabView.requestLayout();
            host.requestLayout();
            LiquidGlassModule.log(android.util.Log.INFO,
                    "bar content height restored after host relayout: "
                            + sBarHeight);
        }
        return changed;
    }

    private static void installSelectionWatcher(LiquidGlassHostLayout host) {
        host.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (host != sHostRef.get() || !host.isAttachedToWindow()) {
                return true;
            }

            try {
                keepNavBarClear();
                dropBottomFrostAll();
                holdOwnBarChromeHidden(host);
            } catch (Throwable t) {

                if (!sKeepFailed) {
                    sKeepFailed = true;
                    LiquidGlassModule.logErr("keepNavBarClear failed", t);
                }
            }
            try {
                if (restoreBarContentHeight(host)) {
                    return true;
                }
                followBarOffset(host);
                if (scheduleTabStructureRefreshIfNeeded(host)) {
                    return true;
                }

                maintainScrollerPadding();
                sPageExtent.request();
                maintainDropletGeometry();
                ViewGroup tabRow = sTabRowRef.get();
                int sel = visibleTabSelection(tabRow);
                if (sel >= 0 && sel != sLastIndex) {
                    boolean first = sLastIndex < 0;
                    sLastIndex = sel;
                    syncDropletSize(sel);
                    if (sDrag != null) {

                        sDrag.animateToIndex(sel, first);
                    }
                    ViewGroup pgr = sPagerRef.get();
                    if (pgr != null) {
                        pgr.post(() -> extendPagesToBottom(pgr));
                    }
                }
            } catch (Throwable ignored) {
            }
            return true;
        });
    }

    private static final long PAGE_BAR_SETTLE_MS = 250L;

    private static long sPageBarDisagreeSinceMs;
    private static boolean sPageWonLogged;

    private static final Runnable sPageBarSettle = () -> {
        LiquidGlassHostLayout host = sHostRef.get();
        if (host != null && sPageBarDisagreeSinceMs != 0L) {
            host.invalidate();
        }
    };

    private static int visibleTabSelection(ViewGroup tabRow) {
        int selected = TabBarBridge.selectedIndex(tabRow);
        int page = TabBarBridge.pageSlot(sPagerRef.get(), tabRow);
        LiquidGlassHostLayout host = sHostRef.get();
        if (page < 0 || page == selected) {
            if (sPageBarDisagreeSinceMs != 0L && host != null) {
                host.removeCallbacks(sPageBarSettle);
            }
            sPageBarDisagreeSinceMs = 0L;
            return selected;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (sPageBarDisagreeSinceMs == 0L) {
            sPageBarDisagreeSinceMs = now;
            if (host != null) {
                host.postDelayed(sPageBarSettle, PAGE_BAR_SETTLE_MS + 16L);
            }
            return selected;
        }
        if (now - sPageBarDisagreeSinceMs < PAGE_BAR_SETTLE_MS) {
            return selected;
        }
        if (!sPageWonLogged) {
            sPageWonLogged = true;
            LiquidGlassModule.log(android.util.Log.INFO,
                    "bar still reports tab " + selected + " while page " + page
                            + " is on screen; following the page");
        }
        return page;
    }

    private static final ClockThrottle sPageExtent = new ClockThrottle(500L, () -> {
        ViewGroup pager = sPagerRef.get();
        if (pager != null && pager.isAttachedToWindow()) {
            extendPagesToBottom(pager);
        }
    });

    private static ViewGroup findBackdrop(ViewGroup parent, View tabView) {
        ViewGroup best = null;
        int bestArea = 0;
        HostApp app = LiquidGlassModule.app();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c == tabView || !(c instanceof ViewGroup)
                    || c.getVisibility() != View.VISIBLE
                    || (app != null && app.isHiddenSibling(c.getClass().getName()))) {
                continue;
            }
            int area = c.getWidth() * c.getHeight();
            if (area > bestArea) {
                bestArea = area;
                best = (ViewGroup) c;
            }
        }
        return best;
    }

    private static void stripSolidBackgrounds(View v) {

        if (v.getBackground() != null) {
            v.setBackground(null);
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;

            for (int i = 0; i < vg.getChildCount(); i++) {
                View c = vg.getChildAt(i);
                if (c.getBackground() != null) {
                    c.setBackground(null);
                }
                if (c instanceof ViewGroup) {
                    ViewGroup row = (ViewGroup) c;
                    for (int j = 0; j < row.getChildCount(); j++) {
                        View tab = row.getChildAt(j);
                        if (tab.getBackground() != null) {
                            tab.setBackground(null);
                        }
                    }
                }
            }
        }
    }

    private static void hideOwnBlurLayers(ViewGroup parent, View tabView) {
        HostApp app = LiquidGlassModule.app();
        if (app == null || app.hiddenSiblings.length == 0) {
            return;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c != tabView && app.isHiddenSibling(c.getClass().getName())) {
                sBlurLayerRef = new WeakReference<>(c);
                if (c.getVisibility() != View.GONE) {
                    c.setVisibility(View.GONE);
                    LiquidGlassModule.log(android.util.Log.INFO,
                            "hid the app's own blur layer: "
                                    + c.getClass().getName());
                }
            }
        }
    }

    private static void showOwnBlurLayers(ViewGroup parent) {
        HostApp app = LiquidGlassModule.app();
        if (app == null || app.hiddenSiblings.length == 0) {
            return;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c.getVisibility() == View.GONE
                    && app.isHiddenSibling(c.getClass().getName())) {
                c.setVisibility(View.VISIBLE);
            }
        }
    }

    private static void hideBarHairline(ViewGroup parent, View tabView) {
        float density = parent.getResources().getDisplayMetrics().density;
        int maxThickness = Math.max(2, Math.round(density * 1.5f));
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c == tabView || c.getVisibility() != View.VISIBLE
                    || c instanceof ViewGroup) {
                continue;
            }
            if (c.getHeight() > 0 && c.getHeight() <= maxThickness
                    && c.getWidth() >= parent.getWidth() * 0.9f
                    && c.getBackground() != null) {
                c.setVisibility(View.GONE);
                sHairlineRef = new WeakReference<>(c);
                LiquidGlassModule.log(android.util.Log.INFO,
                        "hid the bar's " + c.getHeight() + "px hairline");
            }
        }
    }

    private static void disableTabWidgetStrips(View tabView) {
        if (tabView instanceof android.widget.TabWidget) {
            android.widget.TabWidget tw = (android.widget.TabWidget) tabView;
            tw.setStripEnabled(false);
            tw.setDividerDrawable(null);
        }
    }

    private static int contentBarHeight(ViewGroup tabRow, int fallback) {
        if (tabRow == null || fallback <= 0) {
            return fallback;
        }
        int top = Integer.MAX_VALUE;
        int bottom = 0;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() != View.VISIBLE) {
                continue;
            }
            int[] b = {Integer.MAX_VALUE, 0};
            leafBounds(tab, 0, b);
            if (b[0] < b[1]) {
                int base = tabRow.getTop() + tab.getTop();
                top = Math.min(top, base + b[0]);
                bottom = Math.max(bottom, base + b[1]);
            }
        }
        if (top == Integer.MAX_VALUE || bottom <= top) {
            return fallback;
        }
        int symmetric = bottom + top;
        LiquidGlassModule.log(android.util.Log.INFO,
                "bar height: content " + top + ".." + bottom
                        + " -> " + symmetric + " (bar reports " + fallback + ")");
        return symmetric > 0 && symmetric < fallback ? symmetric : fallback;
    }

    private static void leafBounds(View v, int offset, int[] out) {
        if (v.getVisibility() != View.VISIBLE) {
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                leafBounds(c, offset + c.getTop(), out);
            }
            return;
        }
        if (v.getWidth() <= 0 || v.getHeight() <= 0) {
            return;
        }
        out[0] = Math.min(out[0], offset);
        out[1] = Math.max(out[1], offset + v.getHeight());
    }

    private static int dropNavReserve(View tabView) {
        int reserve = tabView.getPaddingBottom();
        if (reserve <= 0) {
            return 0;
        }
        tabView.setPadding(tabView.getPaddingLeft(), tabView.getPaddingTop(),
                tabView.getPaddingRight(), 0);
        LiquidGlassModule.log(android.util.Log.INFO,
                "dropped the bar's " + reserve + "px navigation reserve");
        return reserve;
    }

    private static final int EDGE_TAG_KEY = 0x7F5A0002;

    private static boolean extendUnderNavBar(Context ctx) {
        if (Build.VERSION.SDK_INT < 30) {
            return false;
        }
        if (LiquidGlassModule.app() == HostApp.QQ) {
            return false;
        }
        try {
            Activity activity = activityOf(ctx);
            if (activity == null) {
                activity = sActivityRef.get();
            }
            if (activity == null) {
                LiquidGlassModule.log(android.util.Log.WARN,
                        "no Activity for the window, bottom strip stays blank");
                return false;
            }
            android.view.Window w = activity.getWindow();
            View decor = w.getDecorView();
            boolean first = !Boolean.TRUE.equals(decor.getTag(EDGE_TAG_KEY));

            w.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
            w.setNavigationBarContrastEnforced(false);
            android.view.WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {

                int light = android.view.WindowInsetsController
                        .APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(isNight(ctx) ? 0 : light, light);
            }
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            if (first) {
                decor.setTag(EDGE_TAG_KEY, Boolean.TRUE);
                decor.setOnApplyWindowInsetsListener((v, insets) -> {
                    int inset = rememberNavigationInset(insets);
                    LiquidGlassHostLayout host = sHostRef.get();
                    if (host != null
                            && host.getRootView() == v.getRootView()) {
                        syncHostBottomInset(host, inset);
                    }
                    WindowInsets stripped = new WindowInsets.Builder(insets)
                            .setInsets(WindowInsets.Type.navigationBars(),
                                    android.graphics.Insets.NONE)
                            .build();
                    return v.onApplyWindowInsets(stripped);
                });
                LiquidGlassModule.log(android.util.Log.INFO,
                        "window extended under the navigation bar, inset="
                                + navInset(decor));
            }
            decor.requestApplyInsets();
            return true;
        } catch (Throwable t) {
            LiquidGlassModule.logErr("could not extend under the nav bar", t);
            return false;
        }
    }

    private static void watchBottomInset(LiquidGlassHostLayout host, ViewGroup backdrop) {
        backdrop.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            extendPagesToBottom(backdrop);

            keepNavBarClear();
        });
        host.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (!hasFocus) {
                return;
            }
            Activity a = sActivityRef.get();
            if (a != null) {
                reassertBottom(a);
            }
        });
    }

    private static void reassertBottom(Activity activity) {
        if (!extendUnderNavBar(activity)) {
            return;
        }
        ViewGroup pager = sPagerRef.get();
        if (pager == null) {
            return;
        }
        pager.post(() -> extendPagesToBottom(pager));

        pager.postDelayed(() -> extendPagesToBottom(pager), 400L);
    }

    private static Activity activityOf(Context ctx) {
        while (ctx instanceof android.content.ContextWrapper) {
            if (ctx instanceof Activity) {
                return (Activity) ctx;
            }
            ctx = ((android.content.ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    private static int navInset(View anchor) {
        try {
            WindowInsets insets = anchor.getRootWindowInsets();
            return insets == null ? 0 : navigationInset(insets);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int rememberNavigationInset(View anchor) {
        int inset = navInset(anchor);
        if (inset > 0) {
            sNavigationInset = inset;
        }
        return inset > 0 ? inset : sNavigationInset;
    }

    private static int rememberNavigationInset(WindowInsets insets) {
        int inset = navigationInset(insets);

        if (inset > 0 || sNavigationInset == 0) {
            sNavigationInset = inset;
        }
        return inset > 0 ? inset : sNavigationInset;
    }

    private static int navigationInset(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            return insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars()).bottom;
        }
        return insets.getSystemWindowInsetBottom();
    }

    private static void syncHostBottomInset(LiquidGlassHostLayout host, int inset) {
        ViewGroup.LayoutParams raw = host.getLayoutParams();
        if (!(raw instanceof FrameLayout.LayoutParams)) {
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
        float density = host.getResources().getDisplayMetrics().density;
        int desired = Math.round(density * GlassConfig.barOffsetDp)
                - host.shadowPad() + Math.max(0, inset);
        if (lp.bottomMargin == desired) {
            return;
        }
        lp.bottomMargin = desired;
        host.setLayoutParams(lp);
        LiquidGlassModule.log(android.util.Log.INFO,
                "pill bottom anchor refreshed: inset=" + inset
                        + " margin=" + desired);
    }

    private static boolean isNight(Context ctx) {
        return (ctx.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private static void attachRenderer(Context ctx, LiquidGlassHostLayout host,
                                       ViewGroup backdrop, float density) {

        if (Build.VERSION.SDK_INT < LiquidGlassPanel.MIN_SDK) {
            LiquidGlassModule.log(android.util.Log.INFO,
                    "SDK < " + LiquidGlassPanel.MIN_SDK
                            + ", staying on the legacy frost path");
            return;
        }
        try {
            boolean night = isNight(ctx);

            final LiquidGlassPanel glass =
                    new LiquidGlassPanel(ctx, backdrop, density, night);
            host.addView(glass, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            final DropletPanel droplet = new DropletPanel(
                    ctx, backdrop, sTabRowRef.get(), density, night);
            droplet.setVisibility(View.INVISIBLE);
            host.addView(droplet, new FrameLayout.LayoutParams(0, 0,
                    android.view.Gravity.TOP | android.view.Gravity.START));
            droplet.setPill(glass);
            sDropletRef = new WeakReference<>(droplet);

            host.setClipChildren(false);
            host.setClipToPadding(false);
            sGlassRef = new WeakReference<>(glass);

            host.setGlassTuner(new LiquidGlassHostLayout.GlassTuner() {
                @Override
                public void onSize(int w, int h, float cornerRadius) {
                    glass.invalidate();
                }

                @Override
                public void onTheme(boolean dark) {
                    glass.setTheme(dark);
                    droplet.setTheme(dark);
                }
            });

            ViewGroup tabRow = sTabRowRef.get();
            if (tabRow != null) {
                sDrag = new DropletDragController(droplet, tabRow, density, night);
                sDrag.setPill(glass);
                sDrag.setHost(host);
                host.setDragHandler(sDrag);
            }

            LiquidGlassModule.log(android.util.Log.INFO,
                    "renderer=KernelSU-style glass (saturation+blur"
                            + (glass.hasLens() ? "+SDF refraction)" : ", no lens)")
                            + " drag=" + (tabRow != null));
        } catch (Throwable t) {
            LiquidGlassModule.logErr("glass renderer unavailable", t);
        }
    }

    private static int resolveTabSlot(int appIndex) {
        ViewGroup tabRow = sTabRowRef.get();
        int selected = TabBarBridge.selectedIndex(tabRow);
        return selected >= 0 ? selected : TabBarBridge.slotForIndex(tabRow, appIndex);
    }

    static void onTabChanged(View tabView, int index) {
        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
            return;
        }
        LiquidGlassHostLayout host = sHostRef.get();
        if (host != null && !host.isAttachedToWindow()) {
            resetState();
            host = null;
        }
        if (host == null || host.getParent() == null || tabView.getParent() != host) {

            if (tabView instanceof ViewGroup && tabView.getParent() != null) {
                tabView.post(() -> {
                    try {
                        install((ViewGroup) tabView);
                        syncDropletSize(resolveTabSlot(index));
                    } catch (Throwable t) {
                        LiquidGlassModule.logErr("install from setTo failed", t);
                    }
                });
            }
            return;
        }
        LiquidGlassHostLayout installedHost = host;
        installedHost.post(() -> {
            if (scheduleTabStructureRefreshIfNeeded(installedHost)) {
                return;
            }
            int slot = resolveTabSlot(index);
            if (slot < 0) {
                return;
            }
            syncDropletSize(slot);
            if (sDrag != null) {
                sDrag.animateToIndex(slot, false);
            }
        });
    }

    private static void syncDropletSize(int index) {
        try {
            View droplet = sDropletRef.get();
            ViewGroup tabRow = sTabRowRef.get();
            LiquidGlassHostLayout host = sHostRef.get();
            if (droplet == null || tabRow == null || host == null || index < 0) {
                return;
            }
            View tab = TabBarBridge.tabAt(tabRow, index);
            if (tab == null || tab.getWidth() == 0) {
                return;
            }

            int pillTop = host.getPaddingTop();
            int pillBottom = host.getHeight() - host.getPaddingBottom();
            if (pillBottom <= pillTop || !ViewGeom.positionIn(tab, host, sPos)) {
                return;
            }
            float density = host.getResources().getDisplayMetrics().density;

            int inset = Math.round(density * 4f);
            int w = tab.getWidth();

            int slot = Math.min(tab.getHeight(), pillBottom - pillTop);
            int h = slot - inset * 2;
            if (w <= 0 || h <= 0) {
                return;
            }
            int top = sPos[1] + inset;
            if (top + h > pillBottom) {
                top = pillBottom - h;
            }
            if (top < pillTop) {
                top = pillTop;
            }
            ViewGroup.LayoutParams lp = droplet.getLayoutParams();
            if (lp.width != w || lp.height != h) {
                lp.width = w;
                lp.height = h;
                droplet.setLayoutParams(lp);
            }
            sDropletBaseY = top - pillTop;
            droplet.setTranslationY(sDropletBaseY);
            droplet.setVisibility(View.VISIBLE);
            sDropletGeometryKey = dropletGeometryKey(host, tab);
            if (!sDropletLogged) {
                sDropletLogged = true;
                LiquidGlassModule.log(android.util.Log.INFO,
                        "droplet placed: tab=" + sPos[0] + "," + sPos[1]
                                + " size=" + w + "x" + h
                                + " pill=" + pillTop + ".." + pillBottom
                                + " hostPad=" + host.getPaddingLeft()
                                + "," + host.getPaddingTop()
                                + " tabH=" + tab.getHeight());
            }
        } catch (Throwable t) {
            LiquidGlassModule.logErr("droplet sizing failed", t);
        }
    }

    private static int dropletGeometryKey(LiquidGlassHostLayout host, View tab) {
        int key = tab.getWidth();
        key = key * 131 + tab.getHeight();
        key = key * 131 + sPos[1];
        key = key * 131 + host.getHeight();
        return key;
    }

    private static void maintainDropletGeometry() {
        if (sLastIndex < 0 || sDropletRef.get() == null) {
            return;
        }
        ViewGroup tabRow = sTabRowRef.get();
        LiquidGlassHostLayout host = sHostRef.get();
        if (tabRow == null || host == null) {
            return;
        }
        View tab = TabBarBridge.tabAt(tabRow, sLastIndex);
        if (tab == null || !ViewGeom.positionIn(tab, host, sPos)) {
            return;
        }
        if (dropletGeometryKey(host, tab) == sDropletGeometryKey) {
            return;
        }
        syncDropletSize(sLastIndex);
    }
}
