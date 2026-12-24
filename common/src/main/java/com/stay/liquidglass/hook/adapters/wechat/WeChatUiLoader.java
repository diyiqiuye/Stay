package com.stay.liquidglass.hook.adapters.wechat;

final class WeChatUiLoader {
    private WeChatUiLoader() {}

    static boolean canLoad(ClassLoader loader, String name, Class<?> expected) {
        try {
            return expected.isAssignableFrom(Class.forName(name, false, loader));
        } catch (ClassNotFoundException | LinkageError | SecurityException ignored) {
            return false;
        }
    }

    static ClassLoader resolve(Class<?> owner, ClassLoader context) {
        ClassLoader defining = owner.getClassLoader();
        if (context != null && context != defining) {
            try {
                if (Class.forName(owner.getName(), false, context) == owner) return context;
            } catch (ClassNotFoundException | LinkageError | SecurityException ignored) {
            }
        }
        return defining;
    }

    static ClassLoader resolveNavigation(Class<?> activity, Class<?> tab, Class<?> pager,
                                         ClassLoader viewContext, ClassLoader activityContext,
                                         ClassLoader applicationContext) {
        ClassLoader[] loaders = {viewContext, activityContext, applicationContext, tab.getClassLoader(),
                                 pager.getClassLoader(), activity.getClassLoader()};
        ClassLoader best = null;
        for (ClassLoader loader : loaders) {
            if (loader == null || loader == best) continue;
            try {
                if (best != null && !descendsFrom(loader, best)) continue;
                if (Class.forName(activity.getName(), false, loader) == activity &&
                    Class.forName(tab.getName(), false, loader) == tab &&
                    Class.forName(pager.getName(), false, loader) == pager) best = loader;
            } catch (ClassNotFoundException | LinkageError | SecurityException ignored) {
            }
        }
        return best;
    }

    private static boolean descendsFrom(ClassLoader child, ClassLoader parent) {
        for (int i = 0; i < 8 && child != null; i++) {
            child = child.getParent();
            if (child == parent) return true;
        }
        return false;
    }
}
