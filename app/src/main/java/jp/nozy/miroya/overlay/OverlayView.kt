package jp.nozy.miroya.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import java.time.ZoneId

/** オーバーレイ B の View 一式。表示中は [bind] で内容だけ差し替える。 */
class OverlayView internal constructor(
    val root: View,
    internal val timeText: TextView,
    internal val labelText: TextView,
    internal val stopButton: TextView,
    private val bindContent: (Alarm) -> Unit,
) {
    fun bind(alarm: Alarm) = bindContent(alarm)
}

/**
 * オーバーレイ B の View を作る（仕様 §2、AC2）。
 *
 * 画面全体に暗色の半透明背景、中央に時刻（画面幅の約 1/3）とラベル、下部中央に高さ 64dp 以上の「停止」。
 * ステータスバーは隠さず、戻るキーや外側タップでは閉じない。
 */
class OverlayViewFactory(private val context: Context) {

    private val fallbackLabel = context.getString(R.string.notification_default_label)
    private val density = context.resources.displayMetrics.density

    fun create(alarm: Alarm, onStop: () -> Unit): OverlayView {
        val root = FrameLayout(context).apply {
            id = R.id.overlay_root
            setBackgroundColor(OverlayDesign.BACKGROUND_COLOR)
            // 外側タップを窓で吸収し、閉じない（AC2）。
            isClickable = true
            isFocusable = false
            contentDescription = context.getString(R.string.overlay_content_description)
        }

        val time = TextView(context).apply {
            id = R.id.overlay_time
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTypeface(typeface, Typeface.BOLD)
            setShadowLayer(2f, 0f, 2f, Color.BLACK)
        }
        val label = TextView(context).apply {
            id = R.id.overlay_label
            setTextColor(LABEL_COLOR)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_TEXT_SIZE_SP)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        }
        val center = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        center.addView(
            time,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        center.addView(
            label,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val stop = TextView(context).apply {
            id = R.id.overlay_stop
            setText(R.string.notification_stop)
            setTextColor(STOP_TEXT_COLOR)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, STOP_TEXT_SIZE_SP)
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(context, R.drawable.overlay_stop_button)
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(R.string.overlay_stop_description)
            setOnClickListener { onStop() }
        }

        root.addView(
            center,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ).apply { gravity = Gravity.CENTER },
        )
        root.addView(
            stop,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(OverlayDesign.STOP_BUTTON_HEIGHT_DP),
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                val horizontal = dp(24)
                leftMargin = horizontal
                rightMargin = horizontal
                bottomMargin = dp(48)
            },
        )

        // 画面幅の約 1/3 を保つ（回転しても比率が崩れない）。
        root.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val width = (right - left).coerceAtLeast(0)
            if (width > 0) {
                time.setTextSize(
                    TypedValue.COMPLEX_UNIT_PX,
                    width * OverlayDesign.TIME_TEXT_WIDTH_FRACTION,
                )
            }
        }

        val bind: (Alarm) -> Unit = { current ->
            val content = OverlayDesign.content(
                alarm = current,
                screenWidthDp = screenWidthDp(),
                fallbackLabel = fallbackLabel,
                zone = ZoneId.systemDefault(),
            )
            time.text = content.timeText
            label.text = content.label
            label.visibility = if (content.label.isBlank()) View.GONE else View.VISIBLE
            if (time.textSize == 0f) {
                time.setTextSize(TypedValue.COMPLEX_UNIT_SP, content.timeTextSizeSp)
            }
        }
        bind(alarm)

        return OverlayView(root, time, label, stop, bind)
    }

    private fun screenWidthDp(): Int {
        val metrics = context.resources.displayMetrics
        return (metrics.widthPixels / metrics.density).toInt()
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val LABEL_COLOR = 0xFFE8E8EE.toInt()
        const val LABEL_TEXT_SIZE_SP = 20f
        const val STOP_TEXT_COLOR = 0xFF101014.toInt()
        const val STOP_TEXT_SIZE_SP = 22f
    }
}
