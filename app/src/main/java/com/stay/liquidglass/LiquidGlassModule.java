package com.stay.liquidglass;

import android.app.Activity;
import android.app.Instrumentation;

import com.stay.core.Log2;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

public final class LiquidGlassModule {

    static final String TAG = "LiquidGlass";

    private static volatile HostApp sApp = HostApp.WECHAT;

    private static volatile boolean sInstalled;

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
        try {
            Method callOnResume = Instrumentation.class.getMethod(
                    "callActivityOnResume", Activity.class);
            XposedBridge.hookMethod(callOnResume, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object arg0 = param.args.length > 0 ? param.args[0] : null;
                        if (!(arg0 instanceof Activity)) {
                            return;
                        }
                        Activity activity = (Activity) arg0;
                        if (!HostApp.WECHAT.launcherActivity.equals(activity.getClass().getName())) {
                            return;
                        }
                        GlassConfig.load(activity);
                        LiquidGlassInstaller.scheduleInstall(activity);
                    } catch (Throwable t) {
                        logErr("resume hook error", t);
                    }
                }
            });
            log(android.util.Log.INFO, "hooked Instrumentation.callActivityOnResume");
        } catch (Throwable t) {
            logErr("install resume hook failed", t);
        }
        TabBarBridge.install(HostApp.WECHAT, cl);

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

    private static Activity currentLauncherActivity() {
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
            XposedBridge.hookMethod((Member) executable, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        fn.after(new Chain(param, false));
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
            XposedBridge.hookMethod((Member) executable, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object result = fn.intercept(new Chain(param, true));
                        if (result != Chain.PROCEED) {
                            param.setResult(result);
                        }
                    } catch (Throwable t) {
                        logErr("intercept hook failed", t);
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

        static final Object PROCEED = new Object();

        private final XC_MethodHook.MethodHookParam param;
        private final boolean before;

        Chain(XC_MethodHook.MethodHookParam param, boolean before) {
            this.param = param;
            this.before = before;
        }

        Object getThisObject() {
            return param.thisObject;
        }

        List<Object> getArgs() {
            return new ArrayList<>(Arrays.asList(param.args));
        }

        Object getArg(int index) {
            return param.args[index];
        }

        void setArg(int index, Object value) {
            param.args[index] = value;
        }

        Object proceed() {
            return before ? PROCEED : null;
        }

        Object getResult() {
            return param.getResult();
        }
    }
}
