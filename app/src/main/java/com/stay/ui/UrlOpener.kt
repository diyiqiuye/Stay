package com.stay.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri

object UrlOpener {

    fun open(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            val resolved = context.packageManager.resolveActivity(intent, 0)
            val packageName = resolved?.activityInfo?.packageName
            if (!packageName.isNullOrBlank() && packageName != context.packageName) {
                intent.setPackage(packageName)
            }
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
