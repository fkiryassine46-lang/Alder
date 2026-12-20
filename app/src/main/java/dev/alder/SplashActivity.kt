package dev.alder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

class SplashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.zenstream_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            alpha = 0f
            scaleX = 0.5f
            scaleY = 0.5f
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(logo, FrameLayout.LayoutParams(dp(160), dp(160), Gravity.CENTER))
        }
        setContentView(root)

        // Zoom + fade in over 800ms
        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(logo, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(logo, View.SCALE_X, 0.5f, 1f),
                ObjectAnimator.ofFloat(logo, View.SCALE_Y, 0.5f, 1f)
            )
            duration = 800L
            interpolator = AccelerateDecelerateInterpolator()
            startDelay = 100L
        }.start()

        // 100ms start delay + 800ms in + 1000ms hold + 400ms out → launch
        logo.postDelayed({
            ObjectAnimator.ofFloat(logo, View.ALPHA, 1f, 0f).apply {
                duration = 400L
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { launch() }
                })
            }.start()
        }, 100L + 800L + 1000L)
    }

    private fun launch() {
        startActivity(Intent(this, ProfilesActivity::class.java))
        finish()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
