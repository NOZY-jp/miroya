# v0.1 受け入れ検証レポート（Android 14 AVD）

検証日: 2026-12-19（JST）
対象: Issue #8（v0.1 受け入れ条件 AC1〜AC17、Android 14 AVD での端末テスト、デバッグ APK 確認）
仕様の正本: [`docs/spec-v0.1.md`](spec-v0.1.md)

## 1. 検証環境

| 項目 | 値 |
| --- | --- |
| AVD | `miroyaApi34`（Pixel 6 / 1080x2400 / 420dpi / `system-images;android-34;google_apis;x86_64`） |
| OS | Android 14（API 34） |
| アプリ | `jp.nozy.miroya` / versionName 0.1.0 / compileSdk 37・targetSdk 37・minSdk 34 |
| ビルド | AGP 9.3.3、Gradle 9.5.0、JDK 17 ターゲット、Windows `.\gradlew.bat` |
| 操作 | `adb`（root は権限・DB・時刻設定の検証時のみ）、画面は `screencap` と `uiautomator` |

AVD 実測の生ログ・スクリーンショットはリポジトリ外の
`C:\Users\nozyc\OpenBot\Shared\dev\screenshots\miroya\8\` に保存した（リポジトリにはコミットしない）。
主なファイル: `ac4-denied-coldstart-db.txt`, `ac4-denied-list-ui.xml`, `ac4-tz-db.txt`,
`ac7-doze-far-idle.txt`, `ac7-doze-deep2-timeline.txt`, `ac7-doze-deep2-db.txt`,
`ac7-overlay-blocker-windows.txt`, `ac7-overlay-blocker-notifications.txt`,
`ac2-lock-fire-notification.txt`, `ac1-volume0-dnd-notifications.txt`, `ac15-vibrate-fire-vibrator.txt`。

## 2. 自動テスト・ビルド結果

| コマンド | 結果 |
| --- | --- |
| `.\gradlew.bat test :app:lintDebug :app:assembleDebug` | **BUILD SUCCESSFUL** / JVM 214 件 0 失敗 0 スキップ / lint error 0 / `app/build/outputs/apk/debug/app-debug.apk` 生成（約 30MB） |
| `.\gradlew.bat :app:connectedDebugAndroidTest`（`miroyaApi34` Android 14） | **BUILD SUCCESSFUL** / 78 件 0 失敗 0 スキップ（2 分 31 秒） |
| GitHub Actions `test-lint-assemble` | PR の最新 head で pass（結果は PR コメント／報告参照） |

計装テスト 78 件の内訳（すべて pass）:

- `AlarmFireReceiverTest` 6、`ExactAlarmRestoreOnceTest` 4、`RoomAlarmRepositoryTest` 10、
  `AlarmNotificationTest` 6、`OverlayWindowTest` 9、`AlarmForegroundServiceTest` 3、
  `AlarmStateChangeWatcherRegistrationTest` 4、`MainActivityFlowTest` 2、`MainActivityLaunchTest` 1、
  `MiroyaAppTest` 7、`AlarmEditScreenTest` 10、`AlarmListScreenTest` 8、`PermissionScreenTest` 6、
  `VibrationCadenceTest` 2。

AVD テスト安定化のため、実ブロードキャストで発火させたテストの後始末（共有キュー・前面サービスの停止）と、
通知投稿直後の active notification 待機を追加した（テストのみの変更）。

## 3. レビュー差し戻し（NOGO）対応

| 指摘 | 対応 | テスト・実測 |
| --- | --- | --- |
| [High] AC7 の Doze・オーバーレイ抑止前面アプリが未確認 | コード修正ではなく AVD 実測を追加。Doze は `force-idle` で deep idle に入れて発火、前面抑止は `Window.setHideOverlayWindows(true)` を使う検証アプリ（リポジトリ外の `Shared/dev/miroya-overlay-blocker`）を前面にして通知 A フォールバックと停止を確認 | `ac7-doze-*`, `ac7-overlay-blocker-*`（§5） |
| [Medium] 正確なアラーム未許可時のコールドスタートで期限切れ処理が走らない退行（AC4） | `ExactAlarmRecovery` の初回チェックを許可状態に関係なく実行するよう修正。未許可でも `AlarmRestorer` が期限切れだけ反映し、未来分の登録は `ExactAlarmNotAllowed` でブロックする。回転・再生成防止の単一入口は維持 | JVM `ExactAlarmRecoveryTest`（8 件）、AVD `ExactAlarmRestoreOnceTest.deniedFirstCheckStillExpiresPastPendingThroughRuntime`、`MiroyaAppTest.deniedColdStartExpiresPastPendingAndShowsExpired`、AVD 実測 `ac4-denied-*` |
| [Low] 権限回復時に `AlarmRestoreReceiver` と `ExactAlarmRecovery.onResume` の両方で復元が走る余地 | `AlarmRestoreReceiver` の `BOOT_COMPLETED`・許可回復の両方を `AlarmRuntime.exactAlarmRecovery(context).onResume(canScheduleExactAlarms(), now)` に統一。プロセス生存中は同じ状態遷移として重複しない | JVM `ExactAlarmRecoveryTest.restoresOnceWhenThePermissionIsRecovered`、AVD の許可回復実測 |
| [Low] 動的レシーバーを `RECEIVER_EXPORTED` にした点 | 購読 action は OS 保護のシステムブロードキャスト（`USER_PRESENT` / `RINGER_MODE_CHANGED` / `INTERRUPTION_FILTER_CHANGED`）のみで、第三者アプリから送出できない。action フィルタと `dispatch` の既知 action 判定は維持 | `AlarmStateChangeWatcherTest`、`AlarmStateChangeWatcherRegistrationTest`、AVD のロック解除再表示実測 |
| [Low] レポートの未確認項目 | AC1 サイレント＋音量 0、AC15 バイブのみ実切替、AC4 タイムゾーン表示、ロック画面の通知アクション直接タップを AVD で実測（残りは §6 に整理） | §4・§5 |

## 4. 本検証で修正した不具合

| 内容 | テスト | 修正 |
| --- | --- | --- |
| 起動・Activity 再生成のたびに復元が走る（#7 QA Medium、AC6） | `ExactAlarmRestoreOnceTest`（4）、`ExactAlarmRecoveryTest.restoresOnlyOnceWhenTheScreenIsRecreated` | 復元の入り口を `AlarmRuntime.exactAlarmRecovery` のプロセス単一インスタンスに寄せ、`MainActivity.onCreate` の重複復元を削除。再生成 1 回で復元回数は 1 のまま |
| 未発火で無効にした行が「停止済み」と出る（#7 QA Low） | `AlarmRowsTest`（OFF 表示・期限切れ優先）、`AlarmListScreenTest.showsTheSwitchStateOfDisabledAlarms` | `AlarmScheduleLabel.OFF` と文言「オフ」を追加。期限切れは従来どおり優先 |
| 初回 S3 を戻るキーで閉じると初回フラグが立たない（#7 QA Low） | `MiroyaAppTest.pressingBackOnTheFirstGuideMarksItShownAndShowsTheList` | S3 に `BackHandler` を置き、「一覧へ進む」と同じ処理に統一 |
| ロック解除後にオーバーレイ B が再表示されない（本検証で発見） | `AlarmStateChangeWatcherRegistrationTest.receivesASystemStyleBroadcastFromAnotherUid` | `USER_PRESENT` は SystemUI（別アプリ UID）発のため `RECEIVER_NOT_EXPORTED` では届かない。保護されたシステム broadcast のみを購読する動的レシーバーを `RECEIVER_EXPORTED` に変更 |
| 同時刻 2 件の到着順が逆転すると振動が 2 回開始される（本検証で発見、AC8/AC14） | `AlarmForegroundCoordinatorTest.simultaneousFiresArrivingOutOfOrderKeepOnePulseForTheHead`、`VibrationControllerTest`（3） | 既に先頭がいる状態で、それより前の 1 件が届いて先頭が入れ替わった場合は `VibrationController.onActiveInserted` で対象だけ差し替え、同じ発火バッチのパルスを再開しない。停止による昇格は従来どおり初回パルスを再生 |
| 正確なアラーム未許可のコールドスタートで期限切れが反映されない（NOGO Medium、AC4） | `ExactAlarmRecoveryTest`（8）、`ExactAlarmRestoreOnceTest`（4）、`MiroyaAppTest`（7） | `ExactAlarmRecovery` の初回は未許可でも復元を実行し、`AlarmRestorer` が期限切れ反映と未来分のブロックを分担。`AlarmRestoreReceiver` も同じ入口に統一 |

## 5. AC1〜AC17 の検証結果

凡例: **確認済み（AVD）** = Android 14 AVD で実測、**確認済み（テスト）** = JVM／計装テストで固定、
**一部未確認** = AVD で確認できた範囲と実機確認へ送る範囲を明記。

| AC | 結果 | 根拠 |
| --- | --- | --- |
| AC1 | 確認済み（AVD・テスト） | 通常条件で `setAlarmClock` 登録 → 発火記録 `updated_at` が予約時刻 +18ms、通知 A（`channel=alarm_fire`・`sound=null`・`vibrate=null`・停止アクション）。**音量 0＋RingerMode=SILENT＋ZEN_MODE_NO_INTERRUPTIONS** でも予約 06:52:51.418 → `FIRING` +15ms、通知 A 投稿（actions=1）を実測（`ac1-volume0-dnd-*`）。通知チャンネルは音量・サイレントに依存しない無音設定（`AlarmNotificationTest`） |
| AC2 | 確認済み（AVD・テスト） | ロック解除済み＋重ね表示許可でオーバーレイ B（`miroya-alarm-overlay`）が表示。戻る・外側タップ・スワイプ・画面回転で `FIRING` と B を維持し、停止ボタンで解除。**PIN ロック＋消灯**では B を出さず通知 A のみ投稿（予約 +16ms）、解除後に B 再表示。**ロック画面の通知を展開して「停止」を直接タップ** → `STOPPED`・通知 0・B 0 を実測（`ac2-lock-*`）。ステータスバー非隠蔽・時刻約 1/3・停止 64dp は `OverlayDesignTest`／`OverlayWindowTest` で固定 |
| AC3 | 確認済み（AVD・テスト） | 停止で該当 1 件の状態が `STOPPED`、通知 A・オーバーレイ B・前面サービス・振動が終了（AVD）。重複停止・古い発火通知・無効化/削除からの発火無視は `AlarmNotificationTest`・`AlarmFireReceiverTest`・`AlarmFiringStopIntegrationTest`・`AlarmRestorerTest`。回転後も維持。再起動後の `FIRING` は再発火させない（`AlarmRestorerTest`） |
| AC4 | 確認済み（AVD・テスト） | **未許可コールドスタート**: `appops ignore` で再起動すると過去の `PENDING` は `EXPIRED`（`updated_at` 更新）、未来の `PENDING` は `PENDING` のまま「予約できていません」表示で自アプリの `RTC_WAKEUP` 0 件。その後 `appops allow` で未来分が `RTC_WAKEUP` 再登録（`ac4-denied-*`）。**タイムゾーン**: 同じ `trigger_at=1797724800000` のまま GMT 表示 00:00 → Asia/Tokyo 表示 09:00、発火瞬間の epoch は不変（`ac4-tz-*`）。**再起動復元**は初回ロック解除後に将来分を再登録、期限切れは `EXPIRED`、論理削除行は対象外。計算・表示は `SingleShotTriggerCalculatorTest`・`AlarmRowsTest` で固定 |
| AC5 | 確認済み（テスト・静的・AVD） | 音声再生 API（`MediaPlayer`/`SoundPool`/`ToneGenerator`/`Ringtone`/`AudioTrack`）と `res/raw` は 0 件。通知チャンネル・通知本体・前面サービス通知は `sound=null`・自動振動なし（`AlarmNotificationTest`・`AlarmForegroundServiceTest`）。AVD は `-no-audio` で実行しアプリ由来の音声出力なし。※実機の物理音声計測は実機確認へ |
| AC6 | 確認済み（AVD・テスト） | 権限未許可ごとのバナー・S3 の説明と導線、A/B 両方不可の警告を `PermissionStatusTest`・`AlarmListScreenTest`・`PermissionScreenTest`・`MiroyaAppTest` で固定。未許可でも初回復元で期限切れを反映し未来分はブロック（上記 AC4）。`SCHEDULE_EXACT_ALARM` 回復時は `AlarmRestoreReceiver` と `ExactAlarmRecovery` が同じ入口を通り、プロセス生存中も復元は状態遷移ごとに 1 回（`ExactAlarmRecoveryTest`）。起動・再生成で 1 回の復元は `ExactAlarmRestoreOnceTest`（AVD 4 件）で確認 |
| AC7 | 確認済み（AVD・テスト） | **通常**: 予約時刻 +18ms 発火・通知 A・B 表示維持・停止。**PIN ロック＋消灯**: 予約 +16ms 発火、通知 A（停止アクション）、B 抑止（窓 0）、解除後に B 再表示、ロック画面から直接停止。**Doze**: `force-idle deep` で `mState=IDLE mLightState=OVERRIDE` 到達（`ac7-doze-far-idle.txt`）、forced deep idle のメンテナンス窓 `IDLE_MAINTENANCE` 中に予約 06:40:22.870 → `FIRING` +20ms、FGS 起動 06:40:22.933、振動パルス 06:40:22.980（1.002 秒）、通知 A・B を実測（`ac7-doze-deep2-*`）。**オーバーレイ抑止前面アプリ**: `setHideOverlayWindows(true)` の前面アプリ上で予約 06:49:16.268 → `FIRING` +15ms、B は `mForceHideNonSystemOverlayWindow=true`・`shown=false`・`isVisible=false` で非表示、通知 A は投稿され、通知シェードの「停止」タップで `STOPPED`・通知 0・B 窓 0・サービス 0 を実測（`ac7-overlay-blocker-*`） |
| AC8 | 確認済み（AVD・テスト） | 同時刻 2 件を AVD で実測: 2 件とも `FIRING`、通知 A 2 件、B は先頭 1 件。待機中 1 件を停止すると先頭は `FIRING` のまま・通知 1 件・B 維持。先頭を停止すると次の 1 件へ切替（初回振動あり）、最後の停止で通知・B・サービスが消える。到着順逆転時の単一パルスは修正後に AVD 再確認（1 パルスのみ） |
| AC9 | 確認済み（AVD・テスト） | 重ね表示未許可・ロック中・前面アプリ抑止で B を出さず通知 A に退避。AVD の前面抑止アプリ実測で B 非表示のまま通知 A の「停止」から停止可能（上記 AC7）。PIN ロック＋消灯中も通知 A で停止可能。A/B 両方不可の警告と一覧からの停止は `AlarmListScreenTest` で固定 |
| AC10 | 確認済み（テスト） | 発火前の無効化で予約取消、元の日時より前の再有効化で同一 `trigger_at`・`occurrence_id`、期限切れ・停止済みは編集画面で明示的に再予約。`AlarmRulesTest`・`AlarmScheduleCoordinatorTest`・`AlarmListActionsTest`・`RoomAlarmRepositoryTest` で固定 |
| AC11 | 確認済み（AVD・テスト） | 通知 A の停止アクションは対応する `occurrence_id` のみ `STOPPED` にし、その通知だけ消す（`AlarmNotificationTest`）。AVD の同時発火で待機中 1 件を停止しても先頭の状態・通知・B が維持されることを確認。オーバーレイ停止は表示中の最新 1 件を指す（`OverlayControllerTest`・`OverlayWindowTest`） |
| AC12 | 確認済み（テスト・AVD） | 4 通りのスイッチ（A のみ/B のみ/両方/両方 OFF）と経路可否の組み合わせを `VibrationPolicyTest`・`VibrationControllerTest` で固定。編集画面の 2 スイッチ既定 ON・切替は `AlarmEditScreenTest`。AVD では端末振動 OFF（`vibrate_on=0`）で発火しても振動せず、経路なし時は振動しないことを確認 |
| AC13 | 確認済み（AVD・計装） | 点灯中: 発火時刻 04:17:53.000 → 更新 +18ms、振動開始 04:17:53.145 / 04:18:23.152（+30.007s）/ 04:18:53.169（+30.017s）、各 1 秒パターン。消灯中（`mWakefulness=Asleep`）: 04:23:42.128 / 04:24:12.156（+30.028s）/ 04:24:42.155（+29.999s）、各 1 秒、通知 A 維持。計装 `VibrationCadenceTest` も実時間 62 秒で ±2 秒以内・パターン 3 回を確認。※実機の実際の振動と体感時刻は実機確認へ |
| AC14 | 確認済み（AVD・テスト） | 両方 ON でも 1 周期 1 パターン（`VibrationControllerTest`・`VibrationCadenceTest`・AVD 実測）。再表示・重複イベント・同時発火の到着順逆転でも二重再生しないことを `AlarmForegroundCoordinatorTest`・`VibrationControllerTest` と AVD 実測（修正後 1 パルスのみ）で確認 |
| AC15 | 一部未確認（AVD・テスト） | **通常・バイブのみ・DND**は AVD 実測: RingerMode=VIBRATE で予約 06:51:50.554 → `FIRING` +14ms、振動 06:51:50.685（1002ms、パターン 1 周期）を確認（`ac15-vibrate-fire-*`）。DND 切替で再生中パルスが 357ms で即時取消（`cancelled_by_settings_update`）、以後 62 秒再開なし（`ac15-dnd-change.txt`）。停止後 62 秒再開なし。`vibrate_on=0` では発火してもパルスなし。**サイレント**は AVD シェルでは DND と同時にしか RingerMode=SILENT にできず、`SILENT＋DND＋volume 0` で通知 A 投稿は確認したが DND 抑制が優先されるため純粋な SILENT 単独の実振動は未確認。4 モードの判定そのものは `VibrationPolicyTest` で固定 |
| AC16 | 確認済み（AVD・テスト） | 編集画面の削除は確認ダイアログ経由（`AlarmEditScreenTest`・`MainActivityFlowTest`）。論理削除で一覧から消え、再起動・再オープン後も復活せず `deleted_at` が残る（`RoomAlarmRepositoryTest`、AVD 再起動後も削除行が残り予約されないことを確認） |
| AC17 | 確認済み（テスト） | ラベル・振動のみの変更では `id`・`occurrence_id`・`trigger_at` を維持し `updated_at` を更新。日時変更・明示再予約で新 `occurrence_id` を作り旧予約を取消。`AlarmRulesTest`・`AlarmEditDraftTest`・`RoomAlarmRepositoryTest`・`AlarmFireUseCaseTest` で固定 |

## 6. AVD 実測の詳細（主要ログ）

### AC4 未許可コールドスタート・権限回復・タイムゾーン

- 未許可コールドスタート（`appops set jp.nozy.miroya SCHEDULE_EXACT_ALARM ignore`）:
  過去 `PENDING`（06:28:46.031）は `EXPIRED` に更新（`updated_at=1797661812378`）、未来 `PENDING`（07:29:46.031）は
  `PENDING` のまま、`dumpsys alarm` の自アプリ予約 0 件。一覧 UI は「期限切れ / Past」「予約できていません / Future」と
  正確なアラーム未許可バナーを表示（`ac4-denied-coldstart-db.txt`, `ac4-denied-coldstart-alarms.txt`, `ac4-denied-list-ui.xml`）。
- その後 `appops allow` に戻すと `AlarmRestoreReceiver` 経由で未来分が
  `RTC_WAKEUP origWhen=1797665386031` として再登録（`ac4-denied-after-grant-alarms.txt`）。
- タイムゾーン: `trigger_at=1797724800000`（2026-12-20 00:00 UTC）を GMT で表示「00:00」、Asia/Tokyo 変更後「09:00」。
  DB の `trigger_at` は不変、`dumpsys alarm` の `origWhen` は同じ epoch のまま表示だけが変わる
  （`ac4-tz-utc-ui.xml`, `ac4-tz-tokyo-ui.xml`, `ac4-tz-db.txt`）。

### AC7 Doze deep idle 中の発火

- `device_config put device_idle min_time_to_alarm 1000` で予約近接時の deep idle 抑止を緩和し、画面消灯・充電なしで
  `dumpsys deviceidle force-idle deep` を実行。「Now forced in to deep idle mode」（`ac7-doze-deep2-force.txt`）を確認。
  別途 `force-idle` 直後に `mState=IDLE mLightState=OVERRIDE` を記録（`ac7-doze-far-idle.txt`）。
- forced deep idle 中のメンテナンス窓（`mState=IDLE_MAINTENANCE mLightState=OVERRIDE`）で、
  予約 `origWhen=06:40:22.870` → DB `FIRING`（`updated_at` +20ms）、FGS 起動ログ 06:40:22.933、
  振動パルス 06:40:22.980（1002ms、パターンは通常の 150/150/150/150/400）、通知 A・オーバーレイ B を確認
  （`ac7-doze-deep2-scheduled.txt`, `ac7-doze-deep2-db.txt`, `ac7-doze-deep2-timeline.txt`,
  `ac7-doze-deep2-vibrator.txt`, `ac7-doze-deep2-logcat.txt`, `ac7-doze-deep2-overlay.txt`）。

### AC7 オーバーレイ抑止前面アプリ

- 検証アプリ `jp.nozy.miroya.overlayblocker`（`HIDE_OVERLAY_WINDOWS` 権限＋`Window.setHideOverlayWindows(true)`）を前面にし、
  予約 06:49:16.268 で発火。DB は `FIRING`（+15ms）。
- `dumpsys window windows`: `miroya-alarm-overlay` は `mPolicyVisibility=false`、`mForceHideNonSystemOverlayWindow=true`、
  `Surface shown=false alpha=0.0`、`isVisible=false`、`isOnScreen=false`。`Hiding System Alert Windows: #0 ... BlockerActivity`。
- 通知 A は投稿（`alarm_fire`、importance=4、actions=1「停止」、sound=null）。通知シェードを開き「停止」をタップ →
  `STOPPED`、通知 0、オーバーレイ窓 0、前面サービスなし（`ac7-overlay-blocker-*`）。
- 検証アプリはリポジトリ外の `C:\Users\nozyc\OpenBot\Shared\dev\miroya-overlay-blocker` でビルドし、検証後にアンインストール。

### AC2 PIN ロック＋消灯・ロック画面の通知停止

- PIN `1234` を設定し、画面消灯（`mAwake=false`、`isKeyguardShowing=true`）で予約 06:54:04.805 → `FIRING` +16ms、
  B 窓 0、通知 A 1 件（「停止」アクション付き、`vis=PUBLIC`）。
- 画面を点けてロック画面を表示し、通知の「展開」→「停止」を直接タップ → `STOPPED`、通知 0、B 0。
  その後 PIN でロック解除し、PIN を削除（`ac2-lock-fire-*`, `ac2-lock-ui.xml`, `ac2-lock-expanded-ui.xml`, `ac2-lock-stop-db.txt`）。

### AC1 音量 0・サイレント（＋DND）での発火

- `cmd media_session volume --stream 2 --set 0` と `cmd notification set_dnd on` により
  RingerMode=SILENT、ZEN_MODE_NO_INTERRUPTIONS、リング音量 0 の状態を確認（`ac1-volume0-dnd-before.txt`）。
- 予約 06:52:51.418 → `FIRING` +15ms。通知 A（`channel=alarm_fire`、`sound=null`、`vibrate=null`、actions=1「停止」）が投稿された
  （`ac1-volume0-dnd-db.txt`, `ac1-volume0-dnd-notifications.txt`）。この状態では振動パルスなし。

### AC15 バイブのみ・DND 切替・停止後 62 秒

- RingerMode=VIBRATE（`settings get global mode_ringer=1`、ZEN_MODE_OFF、`vibrate_on=1`）で、予約 06:51:50.554 →
  `FIRING` +14ms、振動 06:51:50.685（1002ms、1 周期パターン）、通知 A を確認（`ac15-vibrate-*`）。
- DND 切替: 発火 04:21:57.017、振動開始 04:21:57.131、04:21:57.436 に DND 切替 → 04:21:57.488 に
  `cancelled_by_settings_update`（357ms）で即時停止、以後 62 秒新規パルスなし（`ac15-dnd-change.txt`, `ac15-dnd-after-62s.txt`）。
- 停止 04:19:39 後 62 秒新規パルスなし（`ac15-after-stop-62s.txt`）。`vibrate_on=0` では発火してもパルスなし
  （`ac15-vibrate-off-raw.txt`）。

### AC8 / AC11 同時発火・停止

- 同時刻 2 件（登録順 A→B）で両方 `FIRING`・通知 A 2 件・B 1 件。待機中 B を停止 → A は `FIRING`・通知 1 件・B 維持。
  先頭 A をオーバーレイ停止 → A `STOPPED`・B が昇格して `FIRING`・初回パルス再生、最後の B 停止で通知 0・B 0・サービスなし。
- 到着順逆転（B 先行→A 到着）で修正前はパルス 2 回（559ms 取消＋1.002 秒）だったが、修正後は 1 パルスのみ（04:44:34.113、1.002 秒）。

### AC13 点灯・消灯の 0/30/60 秒

- 点灯中: 04:17:53.000 発火（+18ms）→ 04:17:53.145 / 04:18:23.152（+30.007s）/ 04:18:53.169（+30.017s）、各約 1 秒。
- 消灯中（`mWakefulness=Asleep`）: 04:23:42.128 / 04:24:12.156（+30.028s）/ 04:24:42.155（+29.999s）、各約 1 秒。
- 計装 `VibrationCadenceTest.pulsesAtStartThirtySecondsAndSixtySeconds` も実時間 62 秒で確認。

### AC4 / AC16 再起動後の復元

- 再起動直後（ロック解除前）は自アプリ予約 0。初回ロック解除後 `BOOT_COMPLETED` で将来の有効予約 1 件が
  `RTC_WAKEUP` 再登録。期限切れは `EXPIRED`、論理削除行は `deleted_at` を保持して対象外（`ac4-reboot*`, `ac4-before-reboot.txt`）。

## 7. 未確認事項・実機確認へ送る項目

1. **実機の物理振動・体感時刻・機種固有のロック画面/省電力挙動**（AC13・AC7 の実機確認）。
   AVD では振動 API の呼び出し時刻と波形、画面消灯・Doze・ロック画面を確認した。
2. **Doze の `STATE_IDLE` 瞬間に固定した発火**: `force-idle` で `mState=IDLE` 到達を確認し、deep idle 中の
   メンテナンス窓 `IDLE_MAINTENANCE` で発火を実測した。AVD の自動メンテナンス遷移のため `STATE_IDLE` の瞬間だけを
   分離した記録は未取得（どちらも deep Doze 状態）。機種固有の Doze 挙動は実機確認へ送る。
3. **RingerMode=SILENT 単独（DND を伴わない）の実切替**: AVD シェルでは `cmd notification set_dnd on` により
   RingerMode=SILENT と DND が同時に切り替わるため、SILENT 単独の実振動は未確認。SILENT＋DND＋音量 0 での通知 A 投稿、
   VIBRATE での実振動、DND での即時打ち切り、`VibrationPolicyTest` の 4 モード判定で補完。実機 UI での切替確認へ送る。
4. **実機の物理音声出力の計測**: 音声再生 API・`res/raw` は 0 件、通知チャンネル/通知は `sound=null`、AVD は `-no-audio`。
   実機スピーカーからの物理音声計測は実機確認へ送る。
5. **機種固有のロック画面通知アクション表示**: AVD ではロック画面から「停止」を直接タップして停止できることを実測。
   OS がアクションを隠す機種では解除後に A または一覧から停止する経路（テスト済み）を使う。
