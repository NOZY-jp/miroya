# データモデル（v0.1）

仕様の正本は [`docs/spec-v0.1.md`](spec-v0.1.md) §4・§4.1。この文書は実装の対応表。

## `alarms`（仕様 §4.1 の 11 列）

`app/src/main/java/jp/nozy/miroya/data/AlarmEntity.kt`

| 列 | SQLite 型 | Kotlin 型（domain） | 内容 |
| --- | --- | --- | --- |
| `id` | TEXT (PK) | `String` | アラームの UUID。編集しても維持する |
| `occurrence_id` | TEXT | `String` | 1 回分の予約の UUID。発火日時の変更・明示的な再予約で更新、ラベル・振動のみの変更では維持 |
| `trigger_at` | INTEGER | `Instant` | 発火日時（UTC epoch ms）。保存後にタイムゾーンが変わっても動かさない |
| `time_zone` | TEXT | `ZoneId` | 入力に使った IANA タイムゾーン ID |
| `label` | TEXT | `String` | 任意ラベル（20 文字まで、前後の空白は除去） |
| `enabled` | INTEGER | `Boolean` | 1 = 有効 / 0 = 無効 |
| `vibrate_notification` | INTEGER | `Boolean` | 通知 A の振動（既定 1） |
| `vibrate_overlay` | INTEGER | `Boolean` | オーバーレイ B の振動（既定 1） |
| `updated_at` | INTEGER | `Instant` | 更新時刻（UTC epoch ms） |
| `deleted_at` | INTEGER / NULL | `Instant?` | 論理削除の墓石。NULL 以外は一覧から除外し、行は残す（AC16） |
| `origin` | TEXT | `String` | v0.1 は `local` |

インデックス: `trigger_at`・`deleted_at`・`occurrence_id`。

## `alarm_occurrences`（`occurrence_id` ごとの発火状態）

`app/src/main/java/jp/nozy/miroya/data/AlarmOccurrenceEntity.kt`

| 列 | 内容 |
| --- | --- |
| `occurrence_id` | TEXT (PK) |
| `alarm_id` | TEXT。`alarms.id` を親に持つ（ON DELETE CASCADE） |
| `trigger_at` | INTEGER。この予約の発火日時（UTC epoch ms） |
| `state` | TEXT。`PENDING` / `FIRING` / `STOPPED` / `EXPIRED` |
| `updated_at` | INTEGER。状態を最後に変えた時刻 |
| `created_at` | INTEGER。登録順（同時刻に複数件あるときの並び順）に使う |

- 待機中のアラームも `FIRING` として記録する（同時刻に複数件が発火した場合を含む）。
- 発火は `PENDING` → `FIRING` へ一度だけ。停止済み・期限切れは明示的な再予約で新しい `occurrence_id` を作る。
- 再予約すると旧 `occurrence_id` の行は残る。発火要求が来たら「アラームの現在の `occurrence_id` と一致するか」
  「状態が `PENDING` か」「保存済みの `trigger_at` と届いた `trigger_at` が一致するか」を確認し、
  古い通知・日時が食い違う通知・無効化や削除の直後の通知は発火しない（§4.1、AC3、AC17）。

## 振る舞いの置き場所

| 関心事 | クラス | テスト |
| --- | --- | --- |
| 単発の発火日時の決定（今日/翌日・DST 重複・DST 欠損） | `domain/SingleShotTriggerCalculator` | JVM 単体（`SingleShotTriggerCalculatorTest`） |
| ラベル・振動のみの編集、再予約、無効化/再有効化、論理削除 | `domain/AlarmRules` | JVM 単体（`AlarmRulesTest`） |
| 発火・停止・期限切れ・論理削除の判定（DB を問わない規則） | `domain/DefaultAlarmRepository` | JVM 単体（`AlarmRepositoryTest`、メモリ内 `AlarmStorage`） |
| OS への予約登録・取消、発火通知の照合、再起動時の復元 | `alarm/`（[`alarm-scheduling.md`](alarm-scheduling.md)） | JVM 単体（`AlarmSchedulerTest` ほか）と AVD（`AlarmFireReceiverTest`） |
| SQL とドメインモデルの変換 | `data/RoomAlarmStorage` / `AlarmDao` | AVD（`RoomAlarmRepositoryTest`） |

## スキーマの変更

1. エンティティを変更する。
2. `MiroyaDatabase` の `version` を上げ、`Migration` を書いて `create()` の `addMigrations(...)` に渡す。
3. `./gradlew :app:assembleDebug` で `app/schemas/<クラス名>/<version>.json` を更新し、コミットする。
4. 破壊的マイグレーション（`fallbackToDestructiveMigration`）は使わない。
