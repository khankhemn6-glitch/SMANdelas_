package com.smandelas.batam.monitor.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.smandelas.batam.monitor.R

object IosMotion {

    private val EASE_OUT = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private val EASE_IN = PathInterpolator(0.32f, 0f, 0.67f, 0f)

    fun isReducedMotion(context: Context): Boolean {
        return try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }

    fun animateEntrance(vararg views: View) {
        if (views.isEmpty()) return
        val reduced = isReducedMotion(views[0].context)
        val dp = views[0].resources.displayMetrics.density
        views.forEachIndexed { idx, v ->
            v.animate().cancel()
            if (reduced) {
                v.alpha = 1f
                v.translationY = 0f
                v.scaleX = 1f
                v.scaleY = 1f
                return@forEachIndexed
            }
            v.alpha = 0f
            v.translationY = 12f * dp
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((idx * 45L).coerceAtMost(180L))
                .setDuration(320L)
                .setInterpolator(EASE_OUT)
                .start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachPressScale(vararg views: View) {
        for (v in views) {
            val reduced = isReducedMotion(v.context)
            v.setOnTouchListener { view, event ->
                if (!view.isEnabled || reduced) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        view.animate().cancel()
                        view.animate()
                            .scaleX(0.97f)
                            .scaleY(0.97f)
                            .alpha(0.90f)
                            .setDuration(110L)
                            .setInterpolator(EASE_OUT)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.animate().cancel()
                        view.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(160L)
                            .setInterpolator(EASE_OUT)
                            .start()
                    }
                }
                false
            }
        }
    }

    fun showModalOverlay(backdrop: View, sheet: View) {
        backdrop.animate().cancel()
        sheet.animate().cancel()
        backdrop.visibility = View.VISIBLE
        if (isReducedMotion(backdrop.context)) {
            backdrop.alpha = 1f
            sheet.alpha = 1f
            sheet.scaleX = 1f
            sheet.scaleY = 1f
            sheet.translationY = 0f
            return
        }
        val dp = backdrop.resources.displayMetrics.density
        backdrop.alpha = 0f
        sheet.alpha = 0f
        sheet.scaleX = 0.92f
        sheet.scaleY = 0.92f
        sheet.translationY = 18f * dp

        backdrop.animate()
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(EASE_OUT)
            .start()

        sheet.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(320L)
            .setInterpolator(EASE_OUT)
            .start()
    }

    fun hideModalOverlay(backdrop: View, sheet: View, onEnd: () -> Unit = {}) {
        backdrop.animate().cancel()
        sheet.animate().cancel()
        if (backdrop.visibility != View.VISIBLE || isReducedMotion(backdrop.context)) {
            backdrop.visibility = View.GONE
            onEnd()
            return
        }
        val dp = backdrop.resources.displayMetrics.density
        backdrop.animate()
            .alpha(0f)
            .setDuration(180L)
            .setInterpolator(EASE_IN)
            .start()
        sheet.animate()
            .alpha(0f)
            .scaleX(0.94f)
            .scaleY(0.94f)
            .translationY(10f * dp)
            .setDuration(180L)
            .setInterpolator(EASE_IN)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    sheet.animate().setListener(null)
                    backdrop.visibility = View.GONE
                    onEnd()
                }
            })
            .start()
    }

    fun revealPanel(view: View) {
        if (view.visibility == View.VISIBLE && view.alpha >= 0.99f) return
        view.animate().cancel()
        view.visibility = View.VISIBLE
        if (isReducedMotion(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        val dp = view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = 8f * dp
        view.scaleX = 0.98f
        view.scaleY = 0.98f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260L)
            .setInterpolator(EASE_OUT)
            .start()
    }

    fun crossfadeSections(outView: View, inView: View) {
        outView.animate().cancel()
        inView.animate().cancel()
        outView.visibility = View.GONE
        revealPanel(inView)
    }

    fun showIosAlert(
        activity: Activity,
        title: String,
        message: String,
        confirmText: String,
        cancelText: String? = "Batal",
        requireInputHint: String? = null,
        onDismiss: () -> Unit = {},
        onConfirm: (input: String, dismissNow: () -> Unit) -> Unit
    ): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LayoutInflater.from(activity).inflate(R.layout.dialog_ios_alert, null)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setWindowAnimations(0)
        }
        dialog.setCancelable(cancelText != null)

        val backdrop = root.findViewById<View>(R.id.dialogBackdrop)
        val sheet = root.findViewById<View>(R.id.dialogSheet)
        val tvTitle = root.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = root.findViewById<TextView>(R.id.tvDialogMessage)
        val etInput = root.findViewById<EditText>(R.id.etDialogInput)
        val btnCancel = root.findViewById<Button>(R.id.btnDialogCancel)
        val btnConfirm = root.findViewById<Button>(R.id.btnDialogConfirm)

        tvTitle.text = title
        tvMessage.text = message
        btnConfirm.text = confirmText
        if (cancelText == null) {
            btnCancel.visibility = View.GONE
        } else {
            btnCancel.text = cancelText
        }

        if (requireInputHint != null) {
            etInput.visibility = View.VISIBLE
            etInput.hint = requireInputHint
        }

        attachPressScale(btnCancel, btnConfirm)

        val closeAnimated = {
            hideModalOverlay(backdrop, sheet) {
                if (!activity.isFinishing && !activity.isDestroyed && dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }

        if (cancelText != null) {
            backdrop.setOnClickListener { closeAnimated() }
            sheet.setOnClickListener { /* absorb tap inside modal */ }
            btnCancel.setOnClickListener { closeAnimated() }
        }

        btnConfirm.setOnClickListener {
            val typed = etInput.text?.toString()?.trim().orEmpty()
            if (requireInputHint != null) {
                onConfirm(typed) { closeAnimated() }
            } else {
                closeAnimated()
                onConfirm(typed) {}
            }
        }

        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
        showModalOverlay(backdrop, sheet)
        return dialog
    }
}
