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
| 永続化 | Room 2.8.5（SQLite）＋ KSP 2.3.15 |
| 主要バージョン | AGP 9.3.3 / Gradle 9.5.0 / Kotlin（AGP 内蔵）+ Compose コンパイラプラグイン 2.3.21 / Compose BOM 2026.09.00 |

## ディレクトリ構成

```
app/src/main/java/jp/nozy/miroya/
├── MainActivity.kt        # 唯一の Activity。Compose のルート
├── alarm/                 # AlarmManager 予約・発火レシーバー・再起動復元（docs/alarm-scheduling.md）
├── notification/          # 無音の通知 A と「停止」レシーバー（docs/notification-vibration.md）
├── service/               # 順次発火キューと発火中だけ動く前面サービス
├── vibration/             # 単一振動コントローラ（1 秒パターン・30 秒周期）
├── overlay/               # オーバーレイ B（重ね表示）の表示制御（docs/overlay.md）
├── data/                  # Room のエンティティ・DAO・ストレージ実装
├── domain/                # 画面に依存しないロジック（発火日時計算・編集ルール・リポジトリ契約）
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

AVD での永続化テスト（Room / SQLite）は `:app:connectedDebugAndroidTest` に含まれる。CI は単体テスト・lint・APK ビルドのみ。

## データ層（仕様 v0.1 §4.1）

- 保存形式は [`docs/data-model.md`](docs/data-model.md)。`alarms` テーブルは仕様の 11 列そのもの、`alarm_occurrences` が
  `occurrence_id` ごとの発火状態（`PENDING` / `FIRING` / `STOPPED` / `EXPIRED`）を持つ。
- 単発の発火日時は `SingleShotTriggerCalculator`（`java.time`、`Clock` 注入）で決める。夏時間で時刻が無い日は
  `TriggerTimeResult.NonexistentLocalTime` を返し、時刻の選び直しを案内できる。
- 編集・有効化・削除の規則は `AlarmRules`、発火・停止・期限切れの判定は `AlarmRepository`（実装 `DefaultAlarmRepository`）。
  Android に依存しないため JVM の単体テストで固定している。
- Room のスキーマは `app/schemas/` に出力する。**列を変えるときはバージョンを上げてマイグレーションを書き、スキーマ JSON をコミットする**
  （破壊的マイグレーションは使わない）。

`local.properties` の `sdk.dir` は各自の環境で設定し、コミットしない（`.gitignore` 済み）。

## アラームの予約・発火・復元

- `AlarmManager.setAlarmClock` で正確な予約を登録し、無効化・削除・再予約では旧予約を取り消す（[`docs/alarm-scheduling.md`](docs/alarm-scheduling.md)）。
- `SCHEDULE_EXACT_ALARM` が未許可でも保存はでき、予約は作らず「予約できていません」として扱う。
- 発火通知は `alarm_id` / `occurrence_id` / `trigger_at` を DB と照合し、一致したときだけ `PENDING` → `FIRING` に一度だけ遷移する。
  通知 A・オーバーレイ B・振動は #5 で `AlarmFireCoordinator` に接続する（現在は no-op）。
- 再起動・権限回復・アプリ復帰時に `AlarmRestorer` が復元し、発火せずに過ぎた予約は期限切れにする。

## 発火中の表示と振動

- 発火した全件に無音の通知 A を出し、その通知の「停止」で 1 件だけ止める（[`docs/notification-vibration.md`](docs/notification-vibration.md)）。
- 同時刻の複数発火は発火日時順・同時刻なら登録順の先頭 1 件だけをオーバーレイ B と振動の対象にし、停止すると次の 1 件へ移る。
- 振動は 1 秒パターンを 30 秒ごとに 1 回。経路（A/B）と各スイッチ、端末モード（通常／バイブのみ／サイレント／DND）で可否を決め、音は一切出さない。
- 発火中は前面サービスで画面から独立して維持する。重ね表示（B）が許可されていれば、画面全体に暗色の半透明で時刻とラベルと「停止」を出す。

## オーバーレイ B（重ね表示）

- `SYSTEM_ALERT_WINDOW` が許可され、ロック解除済みのときだけ表示する。未許可・ロック中・表示失敗は落とさず通知 A の経路に任せる。
- 時刻は画面幅の約 1/3、下部中央の「停止」は高さ 64dp。戻るキー・外側タップ・スワイプ・回転では閉じない（[`docs/overlay.md`](docs/overlay.md)）。
- 「停止」も通知 A と同じ停止経路を通り、その 1 件の通知・表示・振動を終了して待機中の次の 1 件へ切り替える。
- 発火中は端末モード・DND・ロック解除の変化を購読し、振動の可否を即時に見直す。

## 秘密情報・音声について

- このリポジトリは public。署名鍵・トークン・API キー・実在個人情報をコミットしない。
- 音声出力は仕様上禁止（AC5）。音声リソース（`res/raw`）と音声再生 API は追加しない。
