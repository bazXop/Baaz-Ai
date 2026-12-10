package com.baaz.ai

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

class JarvisOrbManager(
    private val context: Context,
    private val onOrbTap: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var orbContainer: FrameLayout? = null
    private var glowHalo: View? = null
    private var coreView: View? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var isShown = false

    fun show() {
        if (isShown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            return
        }

        val density = context.resources.displayMetrics.density
        val totalSize = (46 * density).toInt()
        val coreSize = (30 * density).toInt()

        val container = FrameLayout(context)

        // Outer soft neon glow halo
        val halo = View(context).apply {
            background = createGlowHalo(Color.parseColor("#8000E5FF"))
        }
        val haloParams = FrameLayout.LayoutParams(totalSize, totalSize, Gravity.CENTER)
        container.addView(halo, haloParams)

        // Inner bright glowing core
        val core = View(context).apply {
            background = createOrbCore(
                outerRing = Color.parseColor("#00E5FF"),
                midGlow = Color.parseColor("#0091EA"),
                innerCore = Color.parseColor("#E0F7FA")
            )
            elevation = 10 * density
        }
        val coreParams = FrameLayout.LayoutParams(coreSize, coreSize, Gravity.CENTER)
        container.addView(core, coreParams)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            totalSize,
            totalSize,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (200 * density).toInt()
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
            glowHalo = halo
            coreView = core
            isShown = true
            startPulse()
        } catch (_: Exception) {}
    }

    fun setListeningState(active: Boolean, speaking: Boolean = false) {
        val core = coreView ?: return
        val halo = glowHalo ?: return
        core.post {
            when {
                speaking -> {
                    halo.background = createGlowHalo(Color.parseColor("#99E040FB"))
                    core.background = createOrbCore(
                        outerRing = Color.parseColor("#EA80FC"),
                        midGlow = Color.parseColor("#AA00FF"),
                        innerCore = Color.parseColor("#F3E5F5")
                    )
                }
                active -> {
                    halo.background = createGlowHalo(Color.parseColor("#9900E5FF"))
                    core.background = createOrbCore(
                        outerRing = Color.parseColor("#00E5FF"),
                        midGlow = Color.parseColor("#0091EA"),
                        innerCore = Color.parseColor("#E0F7FA")
                    )
                }
                else -> {
                    halo.background = createGlowHalo(Color.parseColor("#44546E7A"))
                    core.background = createOrbCore(
                        outerRing = Color.parseColor("#78909C"),
                        midGlow = Color.parseColor("#37474F"),
                        innerCore = Color.parseColor("#B0BEC5")
                    )
                }
            }
        }
    }

    private fun createGlowHalo(glowColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 65f
            colors = intArrayOf(glowColor, Color.TRANSPARENT)
        }
    }

    private fun createOrbCore(outerRing: Int, midGlow: Int, innerCore: Int): LayerDrawable {
        val outer = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 45f
            colors = intArrayOf(innerCore, midGlow, outerRing)
            setStroke(3, Color.WHITE)
        }
        return LayerDrawable(arrayOf(outer))
    }

    private fun startPulse() {
        val halo = glowHalo ?: return
        val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 0.85f, 1.25f)
        val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.85f, 1.25f)
        val alpha = PropertyValuesHolder.ofFloat(View.ALPHA, 0.55f, 1.0f)
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(halo, scaleX, scaleY, alpha).apply {
            duration = 850L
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
        glowHalo = null
        coreView = null
        isShown = false
    }
}
