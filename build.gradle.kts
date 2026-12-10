// ルートのビルド定義。プラグインのバージョンは gradle/libs.versions.toml で管理する。
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
