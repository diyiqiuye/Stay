package com.stay.ui

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.stay.R
import com.stay.core.Core
import kotlin.concurrent.thread

class AvatarPickerActivity : ComponentActivity() {

    private var username: String = ""
    private var display: String = ""

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) {
            finish()
            return@registerForActivityResult
        }
        val targetUser = username
        val targetDisplay = display
        val appContext = applicationContext
        thread(name = "Stay-AvatarPicker") {
            val base64 = runCatching { uiEncodeAvatar(appContext, uri) }.getOrNull()
            if (base64.isNullOrBlank()) {
                Log.e("ShanhaiAvatar", "encode failed, uri=$uri")
                runOnUiThread {
                    Toast.makeText(appContext, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                    finish()
                }
                return@thread
            }
            runCatching { uiSaveCustomAvatar(appContext, targetUser, targetDisplay, base64) }
                .onSuccess {
                    Log.i("ShanhaiAvatar", "avatar saved for $targetUser, base64=${base64.length}")
                    runOnUiThread {
                        Toast.makeText(appContext, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
                .onFailure {
                    Log.e("ShanhaiAvatar", "save failed for $targetUser", it)
                    runOnUiThread {
                        Toast.makeText(appContext, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        username = intent?.getStringExtra(Core.EXTRA_AVATAR_USERNAME).orEmpty()
        display = intent?.getStringExtra(Core.EXTRA_AVATAR_DISPLAY).orEmpty().ifBlank { username }
        if (username.isBlank()) {
            finish()
            return
        }
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}
