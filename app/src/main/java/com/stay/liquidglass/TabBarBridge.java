package com.stay.liquidglass;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

final class TabBarBridge {

    private static volatile boolean sHooked;

    private TabBarBridge() {
    }

    static void install(HostApp app, ClassLoader cl) {
        if (sHooked) {
            return;
        }
        int hooked = 0;
        Set<Method> bound = new HashSet<>();
        for (String className : app.tabViewClasses) {
            Class<?> cls;
            try {
                cls = cl.loadClass(className);
            } catch (Throwable t) {

                LiquidGlassModule.log(android.util.Log.INFO,
                        "tab bar class absent in this build: " + className);
                continue;
            }
            for (String methodName : app.tabSwitchMethods) {
                try {
                    Method m = switchMethod(cls, methodName);

                    boolean shared = m.getDeclaringClass() != cls;
                    if (!bound.add(m)) {
                        continue;
                    }
                    LiquidGlassModule.hookAfter(m, chain -> {
                        Object thiz = chain.getThisObject();
                        Object arg0 = chain.getArg(0);
                        if (thiz instanceof View && arg0 instanceof Integer
                                && (!shared || isTabView((View) thiz))) {
                            LiquidGlassInstaller.onTabChanged((View) thiz, (Integer) arg0);
                        }
                    });
                    hooked++;
                    LiquidGlassModule.log(android.util.Log.INFO,
                            "hooked " + className + "." + methodName + "(int)"
                                    + (shared ? " via " + m.getDeclaringClass().getName() : ""));
                } catch (Throwable t) {
                    LiquidGlassModule.log(android.util.Log.WARN,
                            "no " + methodName + "(int) on " + className + ": " + t);
                }
            }
        }
        sHooked = hooked > 0;
        if (!sHooked) {
            LiquidGlassModule.log(android.util.Log.WARN,
                    "tab bar bridge unavailable for " + app + " (layout changed?);"
                            + " falling back to polling alone");
        }
    }

    private static Method switchMethod(Class<?> cls, String name)
            throws NoSuchMethodException {
        try {
            return cls.getDeclaredMethod(name, int.class);
        } catch (NoSuchMethodException e) {
            return cls.getMethod(name, int.class);
        }
    }

    static boolean isTabView(View v) {
        HostApp app = LiquidGlassModule.app();
        return v != null && app != null && app.isTabViewClass(v.getClass().getName());
    }

    private static final int MIN_TABS = 3;
    private static final int MAX_TABS = 5;

    private static final float MIN_TAB_HEIGHT_DP = 32f;

    static ViewGroup locateTabView(View root) {
        ViewGroup byName = findTabView(root);
        if (byName != null) {
            return byName;
        }
        ViewGroup row = findTabRowByShape(root);
        if (row == null) {
            return null;
        }
        ViewGroup host = tightestWrapper(row);
        LiquidGlassModule.log(android.util.Log.WARN,
                "tab bar class not found; matched by shape instead: "
                        + host.getClass().getName()
                        + " tabs=" + row.getChildCount());
        return host;
    }

    private static boolean looksLikeTabRow(View v) {
        if (!(v instanceof ViewGroup) || v.getVisibility() != View.VISIBLE
                || v.getWidth() <= 0 || v.getHeight() <= 0) {
            return false;
        }
        ViewGroup g = (ViewGroup) v;
        View first = null;
        int prevRight = Integer.MIN_VALUE;
        int tabs = 0;
        int selected = 0;
        boolean indexTagged = true;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (first == null) {
                first = c;
            } else if (Math.abs(c.getWidth() - first.getWidth()) > 2) {
                return false;
            }
            if (c.getLeft() < prevRight) {
                return false;
            }
            prevRight = c.getRight();
            Object tag = c.getTag();
            if (!(tag instanceof Integer) || (Integer) tag != i) {
                indexTagged = false;
            }
            if (c.isSelected()) {
                selected++;
            }
            tabs++;
        }
        if (first == null || tabs < MIN_TABS || tabs > MAX_TABS) {
            return false;
        }
        View root = v.getRootView();
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) {
            return false;
        }
        if (v.getWidth() < root.getWidth() * 0.6f) {
            return false;
        }
        float density = v.getResources().getDisplayMetrics().density;
        if (first.getHeight() < MIN_TAB_HEIGHT_DP * density) {
            return false;
        }
        int[] loc = new int[2];
        int[] rootLoc = new int[2];
        v.getLocationOnScreen(loc);
        root.getLocationOnScreen(rootLoc);
        float fromBottom = (rootLoc[1] + root.getHeight()) - (loc[1] + v.getHeight());
        if (fromBottom > root.getHeight() * 0.25f) {
            return false;
        }
        return indexTagged || selected == 1;
    }

    private static ViewGroup findTabRowByShape(View root) {
        if (root == null || root.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (root instanceof LiquidGlassHostLayout) {
            return null;
        }
        ViewGroup best = looksLikeTabRow(root) ? (ViewGroup) root : null;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                ViewGroup found = findTabRowByShape(g.getChildAt(i));
                if (found != null && (best == null || lowerOnScreen(found, best))) {
                    best = found;
                }
            }
        }
        return best;
    }

    private static boolean lowerOnScreen(View a, View b) {
        int[] la = new int[2];
        int[] lb = new int[2];
        a.getLocationOnScreen(la);
        b.getLocationOnScreen(lb);
        return la[1] + a.getHeight() > lb[1] + b.getHeight();
    }

    private static ViewGroup tightestWrapper(ViewGroup row) {
        ViewGroup best = row;
        android.view.ViewParent p = row.getParent();
        while (p instanceof ViewGroup && !(p instanceof LiquidGlassHostLayout)) {
            ViewGroup g = (ViewGroup) p;
            if (g.getHeight() > row.getHeight() * 1.6f) {
                break;
            }
            best = g;
            p = g.getParent();
        }
        return best;
    }

    static ViewGroup findTabView(View root) {
        if (isTabView(root)) {
            return root instanceof ViewGroup ? (ViewGroup) root : null;
        }
        if (!(root instanceof ViewGroup)) {
            return null;
        }
        ViewGroup vg = (ViewGroup) root;
        for (int i = 0; i < vg.getChildCount(); i++) {
            ViewGroup found = findTabView(vg.getChildAt(i));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    static ViewGroup findTabRow(ViewGroup tabView) {
        if (tabView == null) {
            return null;
        }
        ViewGroup hiddenFallback = null;
        for (int i = 0; i < tabView.getChildCount(); i++) {
            View c = tabView.getChildAt(i);
            if (c instanceof LinearLayout
                    && ((LinearLayout) c).getOrientation() == LinearLayout.HORIZONTAL
                    && ((ViewGroup) c).getChildCount() >= 2) {
                if (c.getVisibility() == View.VISIBLE) {
                    return (ViewGroup) c;
                }
                if (hiddenFallback == null) {
                    hiddenFallback = (ViewGroup) c;
                }
            }
        }

        if (tabView instanceof LinearLayout
                && ((LinearLayout) tabView).getOrientation() == LinearLayout.HORIZONTAL
                && tabView.getChildCount() >= 2) {
            return tabView;
        }
        if (looksLikeTabRow(tabView)) {
            return tabView;
        }
        return hiddenFallback;
    }

    static int tabCount(ViewGroup tabRow) {
        if (tabRow == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            if (tabRow.getChildAt(i).getVisibility() != View.GONE) {
                count++;
            }
        }
        return count;
    }

    static View tabAt(ViewGroup tabRow, int slot) {
        if (tabRow == null || slot < 0) {
            return null;
        }
        int current = 0;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View c = tabRow.getChildAt(i);
            if (c.getVisibility() == View.GONE) {
                continue;
            }
            if (current == slot) {
                return c;
            }
            current++;
        }
        return null;
    }

    static int slotForIndex(ViewGroup tabRow, int index) {
        if (tabRow == null || index < 0) {
            return -1;
        }
        int slot = 0;
        int rawSlot = -1;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View c = tabRow.getChildAt(i);
            if (c.getVisibility() == View.GONE) {
                continue;
            }
            Object tag = c.getTag();
            if (tag instanceof Integer && (Integer) tag == index) {
                return slot;
            }
            if (i == index) {
                rawSlot = slot;
            }
            slot++;
        }
        return rawSlot;
    }

    static String describeTree(View root) {
        StringBuilder sb = new StringBuilder();
        HostApp app = LiquidGlassModule.app();
        collectNames(root, sb, 0, app == null ? "com.tencent." : app.uiPrefix);
        return sb.length() == 0 ? "(no host-app views)" : sb.toString();
    }

    private static void collectNames(View v, StringBuilder sb, int depth, String prefix) {
        if (v == null || depth > 30 || sb.length() > 2000) {
            return;
        }
        String n = v.getClass().getName();
        if (n.startsWith(prefix) || n.contains("TabView") || n.contains("TabWidget")) {
            sb.append(depth).append(':').append(n).append(' ');
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectNames(vg.getChildAt(i), sb, depth + 1, prefix);
            }
        }
    }

    static int selectedIndex(ViewGroup tabRow) {
        if (tabRow == null) {
            return -1;
        }
        int slot = 0;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View c = tabRow.getChildAt(i);
            if (c.getVisibility() == View.GONE) {
                continue;
            }
            if (c.isSelected()) {
                return slot;
            }
            slot++;
        }
        return -1;
    }

    static int currentIndex(View tabView) {
        HostApp app = LiquidGlassModule.app();
        if (app == null) {
            return -1;
        }
        ViewGroup row = tabView instanceof ViewGroup
                ? findTabRow((ViewGroup) tabView) : null;
        int selected = selectedIndex(row);
        if (selected >= 0) {
            return selected;
        }
        try {
            Method m = tabView.getClass().getMethod(app.currentIndexMethod);
            Object v = m.invoke(tabView);
            if (v instanceof Integer) {
                int slot = slotForIndex(row, (Integer) v);
                if (slot >= 0) {
                    return slot;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static volatile boolean sHookedPager;

    static int pageSlot(ViewGroup pager, ViewGroup tabRow) {
        if (pager == null || tabRow == null
                || tabCount(tabRow) != tabRow.getChildCount()) {
            return -1;
        }
        int index = currentItem(pager);
        return index >= 0 && tabAt(tabRow, index) != null ? index : -1;
    }

    static int currentItem(Object pager) {
        if (pager == null) {
            return -1;
        }
        Method getter = pageGetter(pager.getClass());
        if (getter == null) {
            return -1;
        }
        try {
            Object value = getter.invoke(pager);
            if (value instanceof Integer) {
                return (Integer) value;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static final java.util.HashMap<Class<?>, Method> sPageGetters =
            new java.util.HashMap<>();
    private static final java.util.HashSet<Class<?>> sNotAPager = new java.util.HashSet<>();

    private static Method pageGetter(Class<?> pagerClass) {
        Method cached = sPageGetters.get(pagerClass);
        if (cached != null) {
            return cached;
        }
        if (sNotAPager.contains(pagerClass)) {
            return null;
        }
        Method found = null;
        try {
            found = pagerClass.getMethod("getCurrentItem");
        } catch (Throwable ignored) {

        }
        if (found == null) {
            sNotAPager.add(pagerClass);
        } else {
            sPageGetters.put(pagerClass, found);
        }
        return found;
    }

    static void tryHookPager(ViewGroup pager) {
        if (sHookedPager || pager == null) return;
        try {
            Class<?> cls = pager.getClass();
            Method setItemBool = null;
            while (cls != null && cls != Object.class) {
                try {
                    setItemBool = cls.getDeclaredMethod("setCurrentItem", int.class, boolean.class);
                    break;
                } catch (NoSuchMethodException ignored) {}
                cls = cls.getSuperclass();
            }
            if (setItemBool != null) {
                final Method setItemSmooth = setItemBool;
                LiquidGlassModule.hookIntercept(setItemSmooth, chain -> {

                    Object self = chain.getThisObject();
                    if (self != LiquidGlassInstaller.currentPager()) {
                        return chain.proceed();
                    }
                    Object[] args = chain.getArgs().toArray();
                    if (args.length >= 2 && args[1] instanceof Boolean
                            && (Boolean) args[1]) {
                        return chain.proceed();
                    }
                    if (args.length < 1 || !(args[0] instanceof Integer)) {
                        return chain.proceed();
                    }
                    int target = (Integer) args[0];
                    int current = currentItem(self);
                    if (current < 0) {
                        return chain.proceed();
                    }
                    int distance = Math.abs(target - current);
                    if (distance == 0) {
                        return chain.proceed();
                    }

                    sJumpTarget = -1;
                    if (distance > 1) {

                        if (!(self instanceof ViewGroup)
                                || !holdIntermediateSettles((ViewGroup) self)) {
                            if (!sFilterRefused) {
                                sFilterRefused = true;
                                LiquidGlassModule.log(android.util.Log.WARN,
                                        "no page callbacks to filter on "
                                                + self.getClass().getName()
                                                + "; jumps over more than one page"
                                                + " keep the app's hard cut");
                            }
                            return chain.proceed();
                        }
                        sJumpTarget = target;
                        sJumpDeadlineMs = android.os.SystemClock.uptimeMillis()
                                + JUMP_WINDOW_MS;
                        LiquidGlassModule.log(android.util.Log.INFO,
                                "sliding " + current + " -> " + target
                                        + " with the settled pages held back");
                    }

                    setItemSmooth.invoke(self, args[0], true);
                    return null;
                });
                sHookedPager = true;
                LiquidGlassModule.log(android.util.Log.INFO,
                        "hooked " + setItemBool.getDeclaringClass().getName()
                                + ".setCurrentItem(int, boolean) for the backdrop's"
                                + " page transition");
            } else {
                LiquidGlassModule.log(android.util.Log.WARN,
                        "no setCurrentItem(int, boolean) on " + pager.getClass()
                                + ", pages will hard-cut between tabs");
            }
        } catch (Throwable t) {
            LiquidGlassModule.log(android.util.Log.WARN,
                    "could not hook the backdrop pager: " + t);
        }
    }

    private static volatile int sJumpTarget = -1;

    private static volatile long sJumpDeadlineMs;

    private static final long JUMP_WINDOW_MS = 800L;

    private static final java.util.HashSet<Class<?>> sFilteredListeners =
            new java.util.HashSet<>();
    private static boolean sFilterLogged;
    private static boolean sFilterRefused;

    private static boolean holdIntermediateSettles(ViewGroup pager) {
        java.util.ArrayList<Object> listeners = pageListeners(pager);
        if (listeners.isEmpty()) {
            return false;
        }
        boolean ready = true;
        for (int i = 0; i < listeners.size(); i++) {
            Class<?> cls = listeners.get(i).getClass();
            if (sFilteredListeners.contains(cls)) {
                continue;
            }
            Method scrolled = pageCallback(cls, "onPageScrolled",
                    int.class, float.class, int.class);
            if (scrolled == null) {
                ready = false;
                continue;
            }
            try {
                LiquidGlassModule.hookIntercept(scrolled, chain -> {
                    int target = sJumpTarget;
                    if (target >= 0) {
                        if (android.os.SystemClock.uptimeMillis() > sJumpDeadlineMs) {
                            sJumpTarget = -1;
                        } else {
                            Object[] args = chain.getArgs().toArray();
                            int page = args.length > 0 && args[0] instanceof Integer
                                    ? (Integer) args[0] : Integer.MIN_VALUE;
                            float offset = args.length > 1 && args[1] instanceof Float
                                    ? (Float) args[1] : -1f;
                            if (offset == 0f) {
                                if (page != target) {
                                    LiquidGlassModule.log(android.util.Log.INFO,
                                            "settle of page " + page
                                                    + " held back (sliding to "
                                                    + target + ")");
                                    return null;
                                }
                                sJumpTarget = -1;
                                LiquidGlassModule.log(android.util.Log.INFO,
                                        "settle of page " + page
                                                + " passed through; slide done");
                            }
                        }
                    } else if (chain.getArgs().size() > 1
                            && chain.getArg(1) instanceof Float
                            && (Float) chain.getArg(1) == 0f) {

                        LiquidGlassModule.log(android.util.Log.INFO,
                                "settle of page " + chain.getArg(0));
                    }
                    return chain.proceed();
                });
                Method stateChanged = pageCallback(cls,
                        "onPageScrollStateChanged", int.class);
                if (stateChanged != null) {
                    LiquidGlassModule.hookIntercept(stateChanged, chain -> {
                        Object[] args = chain.getArgs().toArray();
                        if (args.length > 0 && args[0] instanceof Integer) {
                            int state = (Integer) args[0];
                            LiquidGlassModule.log(android.util.Log.INFO,
                                    "scroll state " + state
                                            + (sJumpTarget >= 0
                                                    ? " (jump to " + sJumpTarget + ")"
                                                    : ""));
                            if (state == 1) {

                                sJumpTarget = -1;
                            }
                        }
                        return chain.proceed();
                    });
                }
                sFilteredListeners.add(cls);
                if (!sFilterLogged) {
                    sFilterLogged = true;
                    LiquidGlassModule.log(android.util.Log.INFO,
                            "page callbacks filtered on " + cls.getName()
                                    + "; long tab jumps will slide");
                }
            } catch (Throwable t) {
                LiquidGlassModule.logErr("could not filter page callbacks", t);
                ready = false;
            }
        }
        return ready;
    }

    private static java.util.ArrayList<Object> pageListeners(ViewGroup pager) {
        java.util.ArrayList<Object> found = new java.util.ArrayList<>(2);
        for (Class<?> k = pager.getClass(); k != null && k != Object.class;
                k = k.getSuperclass()) {
            java.lang.reflect.Field[] fields;
            try {
                fields = k.getDeclaredFields();
            } catch (Throwable t) {
                continue;
            }
            for (java.lang.reflect.Field f : fields) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Object value;
                try {
                    f.setAccessible(true);
                    value = f.get(pager);
                } catch (Throwable t) {
                    continue;
                }
                if (value instanceof java.util.List) {
                    try {
                        for (Object item : (java.util.List<?>) value) {
                            if (isPageListener(item)) {
                                found.add(item);
                            }
                        }
                    } catch (Throwable ignored) {

                    }
                } else if (isPageListener(value)) {
                    found.add(value);
                }
            }
        }
        return found;
    }

    private static boolean isPageListener(Object o) {
        return o != null
                && !o.getClass().getName().startsWith("android")
                && pageCallback(o.getClass(), "onPageScrolled",
                        int.class, float.class, int.class) != null;
    }

    private static Method pageCallback(Class<?> cls, String name, Class<?>... params) {
        for (Class<?> k = cls; k != null && k != Object.class; k = k.getSuperclass()) {
            if (k.getName().startsWith("android")) {
                return null;
            }
            try {
                return k.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
