package com.baaz.ai

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

class JarvisOrbManager(
    private val context: Context,
    private val onOrbTap: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var orbContainer: FrameLayout? = null
    private var coreView: View? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var isShown = false

    fun show() {
        if (isShown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            return
        }

        val density = context.resources.displayMetrics.density
        val sizePx = (58 * density).toInt()

        val container = FrameLayout(context)
        val orb = TextView(context).apply {
            text = "AI"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = createOrbDrawable(Color.parseColor("#00E5FF"), Color.parseColor("#1A237E"))
            elevation = 12 * density
        }
        container.addView(orb, FrameLayout.LayoutParams(sizePx, sizePx))

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (220 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var downTime = 0L

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    try {
                        windowManager.updateViewLayout(container, params)
                    } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = kotlin.math.abs(event.rawX - initialTouchX)
                    val dy = kotlin.math.abs(event.rawY - initialTouchY)
                    val elapsed = System.currentTimeMillis() - downTime
                    if (dx < 15 && dy < 15) {
                        if (elapsed > 650) {
                            val openApp = Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            context.startActivity(openApp)
                        } else {
                            onOrbTap()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(container, params)
            orbContainer = container
            coreView = orb
            isShown = true
            startPulse()
        } catch (_: Exception) {}
    }

    fun setListeningState(active: Boolean, speaking: Boolean = false) {
        val orb = coreView ?: return
        orb.post {
            when {
                speaking -> orb.background = createOrbDrawable(Color.parseColor("#E040FB"), Color.parseColor("#4A148C"))
                active -> orb.background = createOrbDrawable(Color.parseColor("#00E5FF"), Color.parseColor("#0D47A1"))
                else -> orb.background = createOrbDrawable(Color.parseColor("#546E7A"), Color.parseColor("#263238"))
            }
        }
    }

    private fun createOrbDrawable(ringColor: Int, centerColor: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(ringColor, centerColor)
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(5, Color.WHITE)
        }
    }

    private fun startPulse() {
        val view = coreView ?: return
        val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1.06f)
        val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1.06f)
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(view, scaleX, scaleY).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    fun hide() {
        pulseAnimator?.cancel()
        orbContainer?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        orbContainer = null
        coreView = null
        isShown = false
    }
}
