# miroya

Android ネイティブのリマインダーアプリ。確定仕様は [`docs/spec-v0.1.md`](docs/spec-v0.1.md) と
[`docs/spec-v0.2.md`](docs/spec-v0.2.md) を正とする。

## スタック

| 項目 | 内容 |
| --- | --- |
| 形態 | Android ネイティブ（単一アプリモジュール `:app`） |
| 言語 | Kotlin |
| ビルド | Gradle Kotlin DSL + バージョンカタログ（`gradle/libs.versions.toml`）。AGP 9 の内蔵 Kotlin を使う（`org.jetbrains.kotlin.android` は適用しない） |
| UI | Jetpack Compose + Material 3（端末のダーク/ライト設定に追従） |
| minSdk / targetSdk / compileSdk | 34 / 37 / 37 |
| JDK | 21（CI）／ローカルは 17 以上 |
| 主要バージョン | AGP 9.3.3 / Gradle 9.5.0 / Kotlin（AGP 内蔵）+ Compose コンパイラプラグイン 2.3.21 / Compose BOM 2026.09.00 |

## ディレクトリ構成

```
app/src/main/java/jp/nozy/miroya/
├── MainActivity.kt        # 唯一の Activity。Compose のルート
├── data/                  # 永続化・データソース（後続 Issue で追加）
├── domain/                # 画面に依存しないロジック
└── ui/                    # Compose の画面・テーマ
    └── theme/
app/src/test/java/...      # JVM 単体テスト
app/src/androidTest/java/... # 端末/エミュレータ上のテスト（AVD 起動時のみ）
```

## ビルドとテスト

```bash
# 単体テスト・静的解析・デバッグ APK のビルド（CI と同じ）
./gradlew test :app:lintDebug :app:assembleDebug

# 端末・エミュレータ上のテスト（AVD を起動してから）
./gradlew :app:connectedDebugAndroidTest
```

Windows では `.\gradlew.bat` を使う。生成物は `app/build/outputs/apk/debug/app-debug.apk`。

`local.properties` の `sdk.dir` は各自の環境で設定し、コミットしない（`.gitignore` 済み）。

## 秘密情報・音声について

- このリポジトリは public。署名鍵・トークン・API キー・実在個人情報をコミットしない。
- 音声出力は仕様上禁止（AC5）。音声リソース（`res/raw`）と音声再生 API は追加しない。
