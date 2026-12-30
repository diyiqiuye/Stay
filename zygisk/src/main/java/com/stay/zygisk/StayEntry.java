package com.stay.zygisk;

import android.util.Log;

import com.stay.core.Core;
import com.stay.core.ModuleLibs;
import com.v7878.r8.annotations.DoNotObfuscate;
import com.v7878.r8.annotations.DoNotObfuscateType;
import com.v7878.r8.annotations.DoNotShrink;
import com.v7878.r8.annotations.DoNotShrinkType;
import com.v7878.zygisk.ZygoteLoader;

@DoNotShrinkType
@DoNotObfuscateType
public class StayEntry {

    public static final String TAG = "StayZygisk";

    @DoNotShrink
    @DoNotObfuscate
    public static void premain() {
        Log.i(TAG, "premain package=" + ZygoteLoader.getPackageName()
                + " process=" + ZygoteLoader.getProcessName());
        String process = ZygoteLoader.getProcessName();
        if (Core.INSTANCE.isSupportedProcess(process)) {
            ModuleLibs.INSTANCE.preload(ZygoteLoader.getModuleDir());
        }
    }

    @DoNotShrink
    @DoNotObfuscate
    public static void main() {
        Log.i(TAG, "main package=" + ZygoteLoader.getPackageName()
                + " process=" + ZygoteLoader.getProcessName());
        try {
            StayLoader.INSTANCE.start();
        } catch (Throwable t) {
            Log.e(TAG, "start failed", t);
        }
    }
}
