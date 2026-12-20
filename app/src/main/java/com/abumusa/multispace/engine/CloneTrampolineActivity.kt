package com.abumusa.multispace.engine

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings

/**
 * Runs INSIDE the isolated profile (our app is installed there as profile owner) and starts the cloned
 * application locally. This is what makes "launch cloned app from the Multi Space dashboard" real for
 * work-profile isolation without needing privileged cross-user permissions: the parent profile asks
 * Android to start this activity in the other profile, and this activity then launches the target app
 * in its own user.
 */
class CloneTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = buildTargetIntent() ?: run {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val started = runCatching { startActivity(target) }.isSuccess
        setResult(if (started) RESULT_OK else RESULT_CANCELED)
        finish()
    }

    private fun buildTargetIntent(): Intent? {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return null
        val action = intent.getStringExtra(EXTRA_ACTION) ?: ACTION_LAUNCH
        return when (action) {
            ACTION_LAUNCH -> packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            ACTION_STORE -> Intent(Intent.ACTION_VIEW).apply {
                setData(Uri.parse("market://details?id=$packageName"))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // If no store is available inside this profile the user still gets a browser listing.
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            ACTION_APP_DETAILS -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            else -> null
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "com.abumusa.multispace.extra.PACKAGE"
        const val EXTRA_ACTION = "com.abumusa.multispace.extra.ACTION"
        const val ACTION_LAUNCH = "launch"
        const val ACTION_STORE = "store"
        const val ACTION_APP_DETAILS = "app_details"
    }
}
