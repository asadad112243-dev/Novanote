package com.novanote.app

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.novanote.app.ui.NovaApp
import com.novanote.app.ui.theme.NovaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If the app crashed last time, show the report instead of starting normally.
        CrashReporter.pending(this)?.let { showCrashReport(it); return }

        val container = try {
            (application as NovaApplication).container
        } catch (t: Throwable) {
            CrashReporter.record(this, t, "startup")
            showCrashReport(CrashReporter.pending(this) ?: t.toString())
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent { NovaTheme { NovaApp(container) } }
    }

    /** Plain Android views on purpose: this screen must work even if Compose itself is the problem. */
    private fun showCrashReport(report: String) {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val title = TextView(this).apply {
            text = "Nova Note stopped last time. Copy this report and send it to get it fixed."
            setTextColor(Color.WHITE)
            textSize = 16f
        }
        val copy = Button(this).apply {
            text = "Copy report"
            setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("Nova Note crash report", report))
            }
        }
        val retry = Button(this).apply {
            text = "Clear and try again"
            setOnClickListener { CrashReporter.clear(this@MainActivity); recreate() }
        }
        val body = TextView(this).apply {
            text = report
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setTextIsSelectable(true)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
            addView(title)
            addView(copy)
            addView(retry)
            addView(body)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(column)
        })
    }
}
