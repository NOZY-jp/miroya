package jp.nozy.miroya.domain

/**
 * アプリ名とバージョンを画面表示用の1行にまとめる。
 *
 * 骨格の動作確認用の小さな純 Kotlin ヘルパー。Android に依存しないため単体テストで検証できる。
 */
object AppInfo {
    /**
     * 例: versionName が "0.1.0" なら "みろや 0.1.0"、空なら "みろや"。
     */
    fun versionLabel(appName: String, versionName: String): String {
        val name = appName.trim()
        val version = versionName.trim()
        return if (version.isEmpty()) name else "$name $version"
    }
}
