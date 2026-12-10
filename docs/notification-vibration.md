# 無音通知 A・順次発火キュー・振動（v0.1 #5）

仕様の正本は [`docs/spec-v0.1.md`](spec-v0.1.md) §2・§3・§4・§5・§8。この文書は実装の対応表。

## 部品

| クラス | 役割 |
| --- | --- |
| `notification/AlarmNotifier` | 通知 A の境界（投稿・取消） |
| `notification/SystemAlarmNotifier` | 無音チャンネル `alarm_fire` に 1 予約 1 件で投稿。停止アクション付き |
| `notification/AlarmStopIntent` / `AlarmStopReceiver` | 通知の「停止」→ `occurrence_id` 指定で停止 |
| `notification/SystemNotificationAvailability` | 通知権限・通知有効・チャンネル重要度から経路 A の可否を判定 |
| `service/AlarmFireQueue` | 発火日時順・同時刻は登録順の順次発火キュー。先頭 1 件だけをアクティブにする |
| `service/AlarmForegroundCoordinator` | `AlarmFireCoordinator` の実装。通知 A・オーバーレイ B・振動・前面サービスを結線 |
| `service/AlarmForegroundService` | 発火中だけ動く前面サービス（`specialUse`）。音は出さない |
| `alarm/AlarmStopUseCase` | 停止の入り口。状態遷移＋通知の取消＋表示の終了＋振動の停止 |
| `vibration/VibrationController` | アプリで 1 つだけの振動制御。1 秒パターンを 30 秒ごとに 1 回 |
| `vibration/VibrationPolicy` | 経路 × スイッチ × 端末モードから振動の可否を決める |
| `vibration/SystemVibrationAvailability` | 端末モード・振動設定・DND と経路の可否を読む |
| `vibration/HandlerPulseScheduler` | Handler による 1 回だけの遅延実行（`AlarmManager` は使わない） |
| `overlay/OverlayController` | オーバーレイ B の表示制御と停止経路（[`overlay.md`](overlay.md)） |

## 通知 A（§2・§3、AC1 / AC5 / AC11）

- チャンネル `alarm_fire` は `IMPORTANCE_HIGH`・`setSound(null, null)`・`enableVibration(false)`。通知にも音・自動振動を付けない。
- 1 予約 1 件。通知 ID は `occurrence_id` から作るので、同じ予約の再投稿は置き換わる（再催促しない）。
- 「停止」は `AlarmStopReceiver` 宛ての明示的 `PendingIntent`。停止は `AlarmStopUseCase` を通り、その 1 件だけを `STOPPED` にする。
- 権限が無い・チャンネルが無効でも落とさない。経路 A の可否を false として振動の判定に渡す（AC9 / AC12）。

## 順次発火キュー（§4、AC8）

- 同時刻に複数件発火したら、全件を `FIRING` にし、全件に通知 A を出す。
- オーバーレイ B と振動は、発火日時順・同時刻なら登録順（`alarm_occurrences.created_at`）の先頭 1 件だけ。
- 待機中の 1 件を止めても先頭はそのまま（振動も継続）。先頭を止めると次の 1 件が昇格し、その時点で初回の振動を再生する。
- 発火中の無効化・削除も `AlarmStopUseCase` を通す（`AlarmScheduleCoordinator` の保存・削除から接続）。

## 振動（§5、AC12 / AC13 / AC14 / AC15）

- 1 パターン 1 秒: `150ms 振動 → 150ms 休み → 150ms 振動 → 150ms 休み → 400ms 振動`（`VibrationPattern.waveform`）。
- 発火時（または昇格時）に 1 回、その後は停止まで 30 秒ごとに 1 回。予定時刻は固定の刻みで進め、遅れた周期は 1 回だけ再生して過ぎた分を飛ばす。
- 可否は `VibrationPolicy` が決める。利用できる経路（A/B）のうち、対応するスイッチが ON のものが 1 つ以上あるときだけ振動する。両方 ON でも 1 周期 1 パターン。
- 端末モードは 通常／バイブのみ／サイレント／DND を分けて扱い、端末の振動設定と DND の許可に従う。DND の例外要求・設定の書き換えはしない。
- 停止・取消・抑止モードへの変化では、再生中の振動を即時に打ち切り、次回の予定も取り消す。

## 前面サービス

- 発火中だけ `AlarmForegroundService`（`foregroundServiceType="specialUse"`）でプロセスを維持する。
- 30 秒周期は Handler で回し、正確なアラームの繰り返し登録はしない。
- 独自の状態通知（チャンネル `alarm_service`、`IMPORTANCE_LOW`・無音）を 1 件だけ出す。音は出さない。

## 端末状態の変化（#6 で追加）

- 発火中は `service/AlarmStateChangeWatcher` が端末モード・DND・ロック解除を購読する。
  モードと DND の変化では振動を再判定して即時に打ち切り、ロック解除ではオーバーレイ B を表示し直す。

## #7 でつなぐ場所

- 3 画面 UI（一覧・編集・設定）から `AlarmRuntime.scheduleCoordinator` / `AlarmStopUseCase` を呼ぶ。
- S3 で `SYSTEM_ALERT_WINDOW` の許可導線と未許可バナーを出す。
