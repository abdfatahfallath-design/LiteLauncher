package com.lite.launcher

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import kotlin.random.Random

class LiteApp : Application(), Application.ActivityLifecycleCallbacks {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(a: Activity) {
        val root = a.findViewById<ViewGroup>(android.R.id.content)
        if ((0 until root.childCount).none { root.getChildAt(it) is Embers }) {
            root.addView(Embers(a), 0)
        }
    }

    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
    override fun onActivityDestroyed(a: Activity) {}
}

class Embers(context: Context) : View(context) {
    private class Dot(var x: Float, var y: Float, val r: Float, val speed: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dots = List(45) {
        Dot(Random.nextFloat(), Random.nextFloat(), 1f + Random.nextFloat() * 2.5f,
            0.001f + Random.nextFloat() * 0.003f)
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        for (p in dots) {
            p.y -= p.speed
            p.x += (Random.nextFloat() - 0.5f) * 0.003f
            if (p.y < 0f) {
                p.y = 1f
                p.x = Random.nextFloat()
            }
            paint.color = Color.argb((p.y * 230).toInt(), 255, 140, 20)
            canvas.drawCircle(p.x * width, p.y * height, p.r * d, paint)
        }
        postInvalidateDelayed(40)
    }
}
