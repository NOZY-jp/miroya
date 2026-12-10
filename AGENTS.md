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

## 通知・振動層（`notification/`・`service/`・`vibration/`、仕様 §2・§3・§5）

- 通知 A は無音（`setSound(null, null)`）・自動振動なし。音声 API と音声リソースは追加しない（AC5）。振動は `VibrationController` だけが指示する。
- 振動の可否は `VibrationPolicy` に集約する。経路（A/B）× スイッチ × 端末モードの判定を画面や Android 実装へ散らさない。
- 1 周期 1 パターンを守る。発火・再表示・重複イベントで再生を増やさない（AC14）。30 秒周期に `AlarmManager` を使わない。
- 停止は `AlarmStopUseCase` に集約し、通知の停止・発火中の無効化・削除を同じ道にする（AC3 / AC11）。DND の例外要求や設定の書き換えはしない（AC15）。
- オーバーレイ B は `OverlayController`（可否判断・1 窓）と `OverlayWindow`（表示の実行）に分ける。可否判断を Android 実装へ散らさない。
- 停止は必ず `AlarmStopUseCase` を通す。B の「停止」・通知 A の「停止」・無効化・削除で別々の後始末を書かない（AC3 / AC11）。
- 見た目の規則（暗色半透明・時刻 1/3・停止 64dp・閉じない）は `OverlayDesign` に置き、`docs/overlay.md` と同期する。

## 画面層（`ui/`、仕様 §1・§5・§6）

- 画面は状態とコールバックだけを受け取る `@Composable` にする。判断は `ui/model/`（Android 非依存）へ置き、JVM テストで固定する。
- 保存・停止は `ui/action/` の `AlarmListActions` / `AlarmEditActions` を通す。画面から `AlarmRepository` や `AlarmManager` を直接呼ばない。
- 発火日時と `occurrence_id` の維持・更新は `ui/model/AlarmEditDraft` と `AlarmRules` の組で決める。画面側で条件分岐を書かない（AC17）。
- 権限の可否は `PermissionStatus`（通知・チャンネル・正確なアラーム・重ねて表示）に集約し、バナーと S3 の両方で同じ値を使う（AC6 / AC9）。
- 正確なアラームの許可回復時の復元は `ExactAlarmRecovery` を通し、同じ状態で繰り返し登録しない（AC6）。
- 文言は `strings.xml` に置き、日本語のみ。`docs/screens.md` と同期する。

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
