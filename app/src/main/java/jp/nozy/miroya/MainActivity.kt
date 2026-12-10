package jp.nozy.miroya

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import jp.nozy.miroya.alarm.AlarmRuntime
import jp.nozy.miroya.ui.MiroyaPlaceholderScreen
import jp.nozy.miroya.ui.theme.MiroyaTheme
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * アプリの唯一の Activity。
 *
 * 画面は Jetpack Compose で組み立てる。実装済みの画面はまだ無く、現在はプレースホルダを表示する。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MiroyaTheme {
                MiroyaPlaceholderScreen()
            }
        }

        // アプリ復帰時の再点検（AC4 / AC6）。再起動時と同じ復元処理を 1 回走らせる。
        lifecycleScope.launch {
            AlarmRuntime.restore(applicationContext, Instant.now())
        }
        // 通知・重ね表示・端末モードが変わっている可能性があるので振動の可否を判定し直す（AC12 / AC15）。
        AlarmRuntime.recheckVibrationConditions(applicationContext)
    }
}
