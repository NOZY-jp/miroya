package jp.nozy.miroya

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import jp.nozy.miroya.ui.MiroyaPlaceholderScreen
import jp.nozy.miroya.ui.theme.MiroyaTheme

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
    }
}
