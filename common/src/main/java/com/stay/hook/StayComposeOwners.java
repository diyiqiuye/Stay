package com.stay.hook;

import android.view.View;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.savedstate.SavedStateRegistryOwner;

final class StayComposeOwners {
    static void attach(
            View view,
            LifecycleOwner lifecycleOwner,
            SavedStateRegistryOwner savedStateOwner,
            ViewModelStoreOwner viewModelStoreOwner
    ) {
        androidx.lifecycle.ViewTreeLifecycleOwner.set(view, lifecycleOwner);
        androidx.savedstate.ViewTreeSavedStateRegistryOwner.set(view, savedStateOwner);
        androidx.lifecycle.ViewTreeViewModelStoreOwner.set(view, viewModelStoreOwner);
    }
}
