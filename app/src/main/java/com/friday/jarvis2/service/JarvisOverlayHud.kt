package com.friday.jarvis2.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class JarvisOverlayHud(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var hudContainer: LinearLayout? = null
    private var hudLabel: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var currentAlpha = 0.82f

    fun setOpacity(opacityPercent: Int) {
        currentAlpha = (opacityPercent.coerceIn(35, 100) / 100f)
        handler.post { hudContainer?.alpha = currentAlpha }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showStatus(message: String, autoHideMs: Long = 0L) {
        if (!Settings.canDrawOverlays(context)) return

        handler.post {
            try {
                if (hudContainer == null) {
                    val container = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        alpha = currentAlpha
                        setPadding(28, 16, 28, 16)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#B3050911"))
                            cornerRadius = 999f
                            setStroke(2, Color.parseColor("#6622D3EE"))
                        }
                    }

                    val orbDot = TextView(context).apply {
                        text = "◉ "
                        setTextColor(Color.parseColor("#22D3EE"))
                        textSize = 14f
                    }
                    val label = TextView(context).apply {
                        setTextColor(Color.parseColor("#E0F2FE"))
                        textSize = 12f
                        maxLines = 1
                    }
                    container.addView(orbDot)
                    container.addView(label)

                    val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    }
                    val lp = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        layoutType,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        x = 40
                        y = 140
                    }

                    var initialX = 0
                    var initialY = 0
                    var touchX = 0f
                    var touchY = 0f
                    container.setOnTouchListener { _, event ->
                        when (event.action) {
                            MotionEvent.ACTION_DOWN -> {
                                initialX = lp.x
                                initialY = lp.y
                                touchX = event.rawX
                                touchY = event.rawY
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                lp.x = initialX + (event.rawX - touchX).toInt()
                                lp.y = initialY + (event.rawY - touchY).toInt()
                                try {
                                    windowManager.updateViewLayout(container, lp)
                                } catch (_: Exception) {
                                }
                                true
                            }
                            else -> false
                        }
                    }

                    windowManager.addView(container, lp)
                    hudContainer = container
                    hudLabel = label
                    params = lp
                }

                hudLabel?.text = message.take(56)
                handler.removeCallbacks(hideRunnable)
                if (autoHideMs > 0L) {
                    handler.postDelayed(hideRunnable, autoHideMs)
                }
            } catch (_: Exception) {
            }
        }
    }

    private val hideRunnable = Runnable { hide() }

    fun hide() {
        handler.post {
            try {
                hudContainer?.let { windowManager.removeView(it) }
            } catch (_: Exception) {
            } finally {
                hudContainer = null
                hudLabel = null
                params = null
            }
        }
    }
}
