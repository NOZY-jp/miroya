# miroya の作業ルール

## 対象と正本

- リポジトリ: `NOZY-jp/miroya`（Android ネイティブ、public）。
- 仕様の正本は `docs/spec-v0.1.md` と `docs/spec-v0.2.md`。実装はこの 2 文書に従い、仕様と実装が食い違ったら仕様を確認する。
- 依頼された Issue の範囲だけを変更する。範囲外の機能（アラーム DB・ドメインロジック・通知・オーバーレイ・画面本実装など）を先行実装しない。

## スタック

- Android ネイティブ / Kotlin + Gradle Kotlin DSL + Jetpack Compose / Material 3。
- 端末のダーク/ライト設定に追従する（`isSystemInDarkTheme()`）。
- `minSdk = 34`。`compileSdk` と `targetSdk` は 34 以上（現在 37）。
- AGP 9 の内蔵 Kotlin を使う。`org.jetbrains.kotlin.android` は適用しない（AGP 9 の新 DSL と非互換）。Compose コンパイラは `org.jetbrains.kotlin.plugin.compose` を同じバージョンで適用する。
- 依存のバージョンは `gradle/libs.versions.toml` だけで管理する。

## データ層（仕様 §4.1）

- 保存形式は `docs/data-model.md`。`alarms` テーブルは仕様の 11 列そのもの。発火状態は `alarm_occurrences`（`occurrence_id` 単位）。
- Room を使う。コード生成は KSP（`com.google.devtools.ksp`）。スキーマは `app/schemas/` に出力し、コミットする。
- **列を変えるときは** `MiroyaDatabase` の version を上げ、`Migration` を書いて `addMigrations(...)` に渡す。破壊的マイグレーション（`fallbackToDestructiveMigration`）は使わない。
- ドメイン側（`Alarm`・`AlarmRules`・`SingleShotTriggerCalculator`・`AlarmRepository`）は Android に依存させない。規則は JVM 単体テストで固定する。
- 発火・停止の規則は `DefaultAlarmRepository` に集約する。`AlarmStorage` の実装（Room / テスト用メモリ）に規則を分散させない。

## アラーム層（`alarm/`、仕様 §4・§6）

- 予約は `AlarmScheduler`、保存・削除との整合は `AlarmScheduleCoordinator` を通す。画面から `AlarmManager` を直接呼ばない。
- `AlarmManager` を包むのは `AlarmClockGateway` だけ。規則（未許可・対象外・取消）は `AlarmScheduler` に置き、フェイクで JVM テストする。
- 発火は `AlarmFireReceiver` → `AlarmFireUseCase` → `AlarmFireCoordinator` の順。通知 A・オーバーレイ B・振動は **#5 で `AlarmFireCoordinator` の実装を接続する**（#4 の範囲外）。
- 発火の照合条件（削除・無効・`occurrence_id` 一致・`trigger_at` 一致・`PENDING`）を緩めない（AC3 / AC10 / AC17）。
- 電池最適化の除外要求はしない（§6）。音声は出さない（AC5）。

## 検証コマンド

```bash
./gradlew test :app:lintDebug :app:assembleDebug
```

- 端末・エミュレータ上のテストは AVD を起動したときだけ `./gradlew :app:connectedDebugAndroidTest`。
- Windows は `.\gradlew.bat`。
- 検証が通るまで PR を出さない。`DONE` を返す前に GitHub Actions の `ci` が pass していることを `gh pr checks <PR番号>` で確認する。

## jj（Jujutsu）運用

- 1 プロジェクト 1 スレッド。miroya の作業は miroya のプロジェクトスレッドで続ける。
- `main` への直接 push は禁止。作業ブランチは bookmark で切る（例 `feat/<issue>-<slug>`）。
- 履歴は `jj` で扱う。1 作業単位で小さくコミットし、Conventional Commits 風のメッセージを書く。
- push は `jj git push --bookmark <name>`。新しい bookmark の作成も同じコマンドで行う。
- force push と履歴改変はしない。`jj` の colocate 構成（`.git` と `.jj` が同居）を前提とする。

## 秘密情報と制約

- public リポジトリ。署名鍵（`*.jks` / `*.keystore`）、トークン、API キー、実在個人情報をコミットしない。
- `local.properties` はコミットしない（`.gitignore` 済み）。
- 音声出力は禁止（AC5）。音声リソース（`res/raw`）・音声再生 API（`MediaPlayer` / `SoundPool` / `ToneGenerator` 等）を追加しない。
