# アラームの予約・発火・復元（v0.1）

仕様の正本は [`docs/spec-v0.1.md`](spec-v0.1.md) §4・§6。この文書は実装の対応表。

## 部品

| クラス | 役割 |
| --- | --- |
| `alarm/AlarmRequest` | OS に渡す 1 回分の予約（`alarmId` / `occurrenceId` / `triggerAt` / `label`） |
| `alarm/AlarmClockGateway` | `AlarmManager` の境界（`canScheduleExactAlarms` / `setAlarmClock` / `cancel`）。実装は `SystemAlarmClockGateway` |
| `alarm/AlarmScheduler` | `setAlarmClock` での登録・取消。未許可・対象外の扱いを決める |
| `alarm/AlarmScheduleCoordinator` | 保存・削除と OS の予約を一致させる（画面 #6 の入り口） |
| `alarm/AlarmFireIntent` | 発火通知の Intent 契約（`alarm_id` / `occurrence_id` / `trigger_at`） |
| `alarm/AlarmFireReceiver` | 発火通知を受け、`AlarmFireUseCase` に渡す |
| `alarm/AlarmFireUseCase` | DB の最新状態と照合し、合致したら `PENDING` → `FIRING` に 1 度だけ遷移させる |
| `alarm/AlarmFireCoordinator` | 発火後の処理（通知 A・オーバーレイ B・振動）への境界。実装は `service/AlarmForegroundCoordinator` |
| `alarm/AlarmRestorer` | 再起動・権限回復・アプリ復帰時の復元 |
| `alarm/AlarmRestoreReceiver` | `BOOT_COMPLETED` と `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` を受けて復元する |

## 予約（AC1 / AC6 / AC7）

- 正確な予約は `AlarmManager.setAlarmClock`。`PendingIntent` の要求コードは `occurrence_id` から作るため、
  同じ `occurrence_id` の登録は置き換わり、取消は同じ `occurrence_id` で一致する。
- `SCHEDULE_EXACT_ALARM` が未許可なら登録せず `ScheduleResult.ExactAlarmNotAllowed` を返す（例外にしない）。保存は妨げない。
  画面では「予約できていません」として扱い、S3 で許可を案内する（#7）。
- 無効化・削除・発火日時の変更では、旧 `occurrence_id` の予約を `AlarmManager.cancel` で取り消す。
- 電池最適化の除外は要求しない。

## 発火（AC3 / AC10 / AC17）

発火通知が届いたら、次をすべて満たすときだけ発火する（1 つでも外れたら何もしない）。

1. `occurrence_id` の予約行が存在し、その `alarm_id` が Intent の `alarm_id` と一致する
2. アラームが論理削除されていない
3. アラームが有効（`enabled`）
4. アラームの現在の `occurrence_id` が Intent のものと一致する（再予約前の古い通知は無効）
5. 保存済みの `trigger_at` が Intent の `trigger_at` と一致する
6. 予約の状態が `PENDING`（`FIRING` は重複発火、`STOPPED` / `EXPIRED` は対象外）

## 復元（AC3 / AC4 / AC6）

`AlarmRestorer.restore(now)` は `deleted_at IS NULL` のアラームを走査する。

| 状態 | 扱い |
| --- | --- |
| 有効・`PENDING`・発火日時が未来 | 予約を登録し直す（同じ `occurrence_id` なので重複しない） |
| 有効・`PENDING`・発火日時が過去 | `EXPIRED` にし、遅れて発火させない |
| `PENDING` だが未許可で登録できない | `PENDING` のまま残し、`blockedByPermission` として数える（許可が戻ったら復元） |
| `FIRING`（発火中に再起動） | 再発火させない |
| `STOPPED` / `EXPIRED` / 無効 / 論理削除 | 何もしない |

呼び出し経路は 3 つ。`BOOT_COMPLETED`（初回ロック解除後。Direct Boot 非対応）、
`SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`、アプリ復帰時（`MainActivity.onCreate`）。

## Manifest

```xml
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

通知（`POST_NOTIFICATIONS`）・オーバーレイ（`SYSTEM_ALERT_WINDOW`）は #5 / #7 で追加する。

## 発火後の処理（#5 で接続済み）

`AlarmFireReceiver` → `AlarmFireUseCase` → `AlarmFireCoordinator.onFired(alarm)` →
`service/AlarmForegroundCoordinator`（通知 A・順次発火キュー・振動・前面サービス）。
詳細は [`notification-vibration.md`](notification-vibration.md)。

停止は `alarm/AlarmStopUseCase` に集約し、通知の「停止」・オーバーレイ B の停止・発火中の無効化・削除が同じ道を通る。
