package com.jayra.app.util

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Immutable
data class InAppPipSession(
    val videoUrl: String,
    val title: String,
    val startPositionMs: Long = 0L
)

object JayraPipManager {
    var isInSystemPip by mutableStateOf(false)
    var isActiveVideoPlaying by mutableStateOf(false)
    var videoBoundsRect by mutableStateOf<Rect?>(null)
    var inAppSession by mutableStateOf<InAppPipSession?>(null)

    fun isSystemPipSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        }.getOrDefault(false)
    }

    tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    fun enterSystemPip(context: Context, bounds: Rect? = videoBoundsRect): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val activity = context.findActivity() ?: return false
        if (!isSystemPipSupported(activity)) return false
        return runCatching {
            isInSystemPip = true
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
            if (bounds != null && !bounds.isEmpty) {
                builder.setSourceRectHint(bounds)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(isActiveVideoPlaying)
            }
            val entered = activity.enterPictureInPictureMode(builder.build())
            if (!entered) {
                isInSystemPip = false
            }
            entered
        }.getOrElse {
            isInSystemPip = false
            false
        }
    }

    fun updateAutoPipParams(context: Context, playing: Boolean, bounds: Rect? = videoBoundsRect) {
        isActiveVideoPlaying = playing
        if (bounds != null && !bounds.isEmpty) {
            videoBoundsRect = bounds
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val activity = context.findActivity() ?: return
            if (!isSystemPipSupported(activity)) return
            runCatching {
                val builder = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setAutoEnterEnabled(playing)
                val targetRect = bounds ?: videoBoundsRect
                if (targetRect != null && !targetRect.isEmpty) {
                    builder.setSourceRectHint(targetRect)
                }
                activity.setPictureInPictureParams(builder.build())
            }
        }
    }

    fun startInAppPip(videoUrl: String, title: String, startPositionMs: Long) {
        if (videoUrl.isBlank()) return
        inAppSession = InAppPipSession(
            videoUrl = videoUrl,
            title = title,
            startPositionMs = startPositionMs.coerceAtLeast(0L)
        )
    }

    fun dismissInAppPip() {
        inAppSession = null
    }
}
