# 3 画面（一覧・編集・権限案内）と権限状態の点検（v0.1 #7）

仕様の正本は [`docs/spec-v0.1.md`](spec-v0.1.md) §1・§5・§6。この文書は実装の対応表。

## 画面と遷移

```mermaid
graph LR
  S1[S1 一覧] -->|FAB ＋| S2[S2 編集（新規）]
  S1 -->|行タップ| S2E[S2 編集（既存）]
  S1 -->|初回起動 / バナー| S3[S3 権限案内]
  S3 -->|一覧へ進む / 戻る| S1
  S2 -->|保存| S1
  S2E -->|保存 / 削除して確認| S1
```

`ui/MiroyaApp.kt` が 3 画面を切り替える。画面は**状態とコールバックだけ**を受け取り、判断は
`ui/model/`（純粋な Kotlin）と `ui/action/`（保存・停止の入り口）に置く。

| 層 | クラス | 役割 |
| --- | --- | --- |
| 表示 | `ui/list/AlarmListScreen` | S1。時刻・状態・ラベル・スイッチ・停止・権限バナー |
| 表示 | `ui/edit/AlarmEditScreen` | S2。時刻入力・発火日の確認・ラベル・鳴らし方・削除・破棄確認 |
| 表示 | `ui/permissions/PermissionScreen` | S3。3 権限の説明と「許可する」「一覧へ進む」 |
| 判断 | `ui/model/AlarmRows` | 行の時刻・今日/明日/日付・停止済み/期限切れ/予約できていません |
| 判断 | `ui/model/AlarmEditDraft` | 入力状態、発火日のプレビュー、`occurrence_id` を維持するか |
| 判断 | `ui/model/PermissionStatus` / `PermissionGuide` | 未許可の個別表示、A/B 両方不可の警告、S3 の並び |
| 操作 | `ui/action/AlarmListActions` | 一覧の取得、有効/無効、停止 |
| 操作 | `ui/action/AlarmEditActions` | 読み込み、保存、論理削除 |
| 操作 | `alarm/ExactAlarmRecovery` | 正確なアラームの許可が戻ったときの 1 回だけの復元 |

## S1 アラーム一覧

- 時刻（`HH:mm`、48sp）を最も大きく、その下に状態（今日／明日／`M/d(E)`／停止済み／期限切れ／予約できていません）とラベル。
- 時刻と本文のタップで S2、スイッチで一覧に留まったまま有効/無効、発火中の行だけ「停止」を出す。
- 有効化は `AlarmRules.enableAgain` に従い、発火前なら同じ `trigger_at`・`occurrence_id` で戻す。
  発火日時が過ぎている・停止済み・期限切れは `NeedsReschedule` として S2 を開く（AC10）。
- 空のときは「アラームがありません」＋「アラームを追加」。
- 権限バナーは未許可の項目ごとに出し、通知 A・重ねて表示 B の両方が使えないときは
  「画面の外で気づく手段がありません」を添える（AC6 / AC9）。タップで S3。
- 保存後は一覧へ戻り、保存した行を約 1 秒ハイライトする。

## S2 アラーム編集

- 時計盤（`TimePicker`）と数字入力（`TimeInput`）を同じ `TimePickerState` で切り替えるので、時刻は保たれる。
- 保存前に「発火: M月d日(E) HH:mm」を出し、夏時間でその時刻が無い日は選び直しを案内する。
- ラベルは 20 文字まで（入力は 40 文字まで許して保存時に丸める）。
- 「鳴らし方」に「通知のバイブ」「オーバーレイのバイブ」の 2 スイッチ（既定 ON、AC12）。
- 保存の規則（AC17）:
  - ラベル・振動だけの変更 → `AlarmRules.withDetails`（`trigger_at`・`occurrence_id` を維持、`updated_at` を更新）
  - 時刻の変更・停止済み/期限切れの再利用 → `AlarmRules.rescheduled`（新しい `occurrence_id`、有効に戻す）
  - 新規 → `Alarm.create`
- 既存の編集だけ「削除」を出し、確認ダイアログを経て論理削除＋予約取消（AC16）。
- 変更したまま戻ると破棄確認を出す（「変更を保存していません」「破棄」「編集を続ける」）。

## S3 権限案内

- 初回起動時に 1 度だけ表示し、完了を `SharedPreferencesFirstRunStore` に残す。以後は S1 のバナーから開く。
- 権限ごとに 1 文と「許可する」。通知は実行時要求（`POST_NOTIFICATIONS`）とチャンネル設定、
  正確なアラーム・重ねて表示は OS の設定画面へ送る。許可済みは「許可済み」と表示する。
- 許可しなくても「一覧へ進む」で S1 へ進める。電池最適化の除外は要求しない。

## 権限の再点検と復元

- 起動時と `ON_RESUME`（設定画面から戻ったとき）に `PermissionStatusSource` で 4 つの状態を読み直す。
- `ExactAlarmRecovery` は「初回」と「未許可 → 許可」の変化のときだけ `AlarmRestorer.restore` を呼ぶ。
  同じ状態が続く間は何もしないので、復帰のたびに予約を登録し直さない（AC6）。
- 正確なアラームが未許可の間、有効な未発火の行は「予約できていません」として示す（§6）。

## テスト

- JVM: `AlarmRowsTest`、`PermissionStatusTest`、`AlarmEditDraftTest`、`AlarmListActionsTest`、
  `AlarmEditActionsTest`、`ExactAlarmRecoveryTest`。
- AVD: `AlarmListScreenTest`、`AlarmEditScreenTest`、`PermissionScreenTest`、`MiroyaAppTest`、
  `MainActivityLaunchTest`（Compose UI テスト）。
