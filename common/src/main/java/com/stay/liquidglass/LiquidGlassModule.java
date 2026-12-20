package com.stay.liquidglass;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Handler;
import android.os.Looper;

import com.stay.core.HookCallback;
import com.stay.core.HookParam;
import com.stay.core.Hooks;
import com.stay.core.Log2;
import com.stay.core.Prefs;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class LiquidGlassModule {

    static final String TAG = "LiquidGlass";

    private static volatile HostApp sApp = HostApp.WECHAT;

    private static volatile boolean sInstalled;
    private static volatile boolean sLastEnabled;
    private static final Handler sMain = new Handler(Looper.getMainLooper());

    private LiquidGlassModule() {
    }

    static HostApp app() {
        return sApp;
    }

    public static void install(ClassLoader cl) {
        if (sInstalled) {
            return;
        }
        sInstalled = true;
        sLastEnabled = Prefs.INSTANCE.liquidGlassEnabled();
        Prefs.INSTANCE.addConfigListener(LiquidGlassModule::onConfigChanged);
        try {
            Method callOnResume = Instrumentation.class.getMethod(
                    "callActivityOnResume", Activity.class);
            hookAfter(callOnResume, chain -> {
                Object arg0 = chain.getArg(0);
                if (!(arg0 instanceof Activity)) {
                    return;
                }
                Activity activity = (Activity) arg0;
                if (!HostApp.WECHAT.launcherActivity.equals(activity.getClass().getName())) {
                    return;
                }
                if (!Prefs.INSTANCE.liquidGlassEnabled()) {
                    LiquidGlassInstaller.onConfigDisabled();
                    return;
                }
                GlassConfig.load(activity);
                LiquidGlassInstaller.scheduleInstall(activity);
            });
            log(android.util.Log.INFO, "hooked Instrumentation.callActivityOnResume");
        } catch (Throwable t) {
            logErr("install resume hook failed", t);
        }
        TabBarBridge.install(HostApp.WECHAT, cl);

        if (!Prefs.INSTANCE.liquidGlassEnabled()) {
            log(android.util.Log.INFO, "liquid glass hooks installed, waiting for hot enable");
            return;
        }
        Activity current = currentLauncherActivity();
        if (current != null) {
            try {
                GlassConfig.load(current);
                LiquidGlassInstaller.scheduleInstall(current);
                log(android.util.Log.INFO, "scheduled install on current LauncherUI");
            } catch (Throwable t) {
                logErr("install on current LauncherUI failed", t);
            }
        }
    }

    private static void onConfigChanged() {
        boolean enabled = Prefs.INSTANCE.liquidGlassEnabled();
        if (enabled == sLastEnabled) {
            return;
        }
        sLastEnabled = enabled;
        sMain.post(() -> {
            try {
                if (enabled) {
                    Activity activity = currentLauncherActivity();
                    if (activity == null) {
                        return;
                    }
                    GlassConfig.load(activity);
                    LiquidGlassInstaller.scheduleInstall(activity);
                    log(android.util.Log.INFO, "liquid glass hot enabled");
                } else {
                    LiquidGlassInstaller.onConfigDisabled();
                    log(android.util.Log.INFO, "liquid glass hot disabled");
                }
            } catch (Throwable t) {
                logErr("hot toggle failed", t);
            }
        });
    }

    static Activity currentLauncherActivity() {
        try {
            Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
            Object activityThread = activityThreadClass.getMethod("currentActivityThread").invoke(null);
            if (activityThread == null) return null;
            Field activitiesField = activityThreadClass.getDeclaredField("mActivities");
            activitiesField.setAccessible(true);
            Object activities = activitiesField.get(activityThread);
            if (!(activities instanceof Map)) return null;
            for (Object record : ((Map<?, ?>) activities).values()) {
                if (record == null) continue;
                Field activityField = record.getClass().getDeclaredField("activity");
                activityField.setAccessible(true);
                Object value = activityField.get(record);
                if (value instanceof Activity) {
                    Activity activity = (Activity) value;
                    if (!activity.isFinishing()
                            && HostApp.WECHAT.launcherActivity.equals(activity.getClass().getName())) {
                        return activity;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static void log(int priority, String msg) {
        Log2.INSTANCE.i("[" + TAG + "] " + msg);
    }

    static void logErr(String msg, Throwable t) {
        Log2.INSTANCE.e("[" + TAG + "] " + msg, t);
    }

    static void hookAfter(Executable executable, AfterCallback fn) {
        try {
            Hooks.INSTANCE.hookMethod(executable, new HookCallback() {
                @Override
                public void afterHookedMethod(HookParam param) {
                    try {
                        fn.after(new Chain(param));
                    } catch (Throwable t) {
                        logErr("after-hook failed", t);
                    }
                }
            });
        } catch (Throwable t) {
            logErr("hookAfter failed: " + executable, t);
        }
    }

    static void hookIntercept(Executable executable, InterceptCallback fn) {
        try {
            Hooks.INSTANCE.hookMethod(executable, new HookCallback() {
                @Override
                public void beforeHookedMethod(HookParam param) {
                    try {
                        Chain chain = new Chain(param);
                        Object result = fn.intercept(chain);
                        param.setResult(result);
                    } catch (Throwable t) {
                        logErr("intercept hook failed", t);
                        param.proceed();
                    }
                }
            });
        } catch (Throwable t) {
            logErr("hookIntercept failed: " + executable, t);
        }
    }

    interface AfterCallback {
        void after(Chain chain) throws Throwable;
    }

    interface InterceptCallback {
        Object intercept(Chain chain) throws Throwable;
    }

    static final class Chain {

        private final HookParam param;

        Chain(HookParam param) {
            this.param = param;
        }

        Object getThisObject() {
            return param.getThisObject();
        }

        List<Object> getArgs() {
            return new ArrayList<>(Arrays.asList(param.getArgs()));
        }

        Object getArg(int index) {
            Object[] args = param.getArgs();
            return index >= 0 && index < args.length ? args[index] : null;
        }

        Object proceed() {
            return param.proceed();
        }

        Object getResult() {
            return param.getResult();
        }
    }
}
