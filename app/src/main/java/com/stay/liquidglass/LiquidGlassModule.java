package com.stay.liquidglass;

import android.app.Activity;
import android.app.Instrumentation;

import com.stay.core.Hooks;
import com.stay.core.Log2;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;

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
            hookAfter(callOnResume, chain -> {
                Object arg0 = chain.getArg(0);
                if (!(arg0 instanceof Activity)) {
                    return;
                }
                Activity activity = (Activity) arg0;
                if (!HostApp.WECHAT.launcherActivity.equals(activity.getClass().getName())) {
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
            Hooks.INSTANCE.getModule().hook(executable).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    fn.after(new Chain(chain, result));
                } catch (Throwable t) {
                    logErr("after-hook failed", t);
                }
                return result;
            });
        } catch (Throwable t) {
            logErr("hookAfter failed: " + executable, t);
        }
    }

    static void hookIntercept(Executable executable, InterceptCallback fn) {
        try {
            Hooks.INSTANCE.getModule().hook(executable).intercept(chain -> {
                try {
                    return fn.intercept(new Chain(chain, null));
                } catch (Throwable t) {
                    logErr("intercept hook failed", t);
                    return chain.proceed();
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

        private final XposedInterface.Chain chain;
        private final Object result;

        Chain(XposedInterface.Chain chain, Object result) {
            this.chain = chain;
            this.result = result;
        }

        Object getThisObject() {
            return chain.getThisObject();
        }

        List<Object> getArgs() {
            return new ArrayList<>(chain.getArgs());
        }

        Object getArg(int index) {
            return chain.getArg(index);
        }

        Object proceed() throws Throwable {
            return chain.proceed();
        }

        Object getResult() {
            return result;
        }
    }
}
