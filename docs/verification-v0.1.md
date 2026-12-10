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
| 操作 | 主に `adb`（root は権限・DB・時刻設定の検証時のみ）、画面は `screencap` と `uiautomator` |

AVD 実測の生ログ・スクリーンショットはリポジトリ外の
`C:\Users\nozyc\OpenBot\Shared\dev\screenshots\miroya\8\` に保存した（リポジトリにはコミットしない）。
主なファイル: `ac13-screen-on-vibrations.txt`, `ac13-screen-off-raw.txt`, `ac15-dnd-change.txt`,
`ac7-pin-locked-raw.txt`, `ac7-doze-raw.txt`, `ac8-before-stop-raw.txt`, `ac8-fixed-raw.txt`,
`ac2-overlay.png`, `ac2-unlock-redisplay.txt`。

## 2. 自動テスト・ビルド結果

| コマンド | 結果 |
| --- | --- |
| `.\gradlew.bat test :app:lintDebug :app:assembleDebug` | **BUILD SUCCESSFUL** / JVM 212 件 0 失敗 0 スキップ / lint error 0 / `app/build/outputs/apk/debug/app-debug.apk` 生成（約 30MB） |
| `.\gradlew.bat :app:connectedDebugAndroidTest`（`miroyaApi34` Android 14） | **BUILD SUCCESSFUL** / 76 件 0 失敗 0 スキップ（132 秒） |
| GitHub Actions `test-lint-assemble` | PR の最新 head で pass（結果は PR コメント／報告参照） |

計装テスト 76 件の内訳（すべて pass）:

- `AlarmFireReceiverTest` 6、`ExactAlarmRestoreOnceTest` 3、`RoomAlarmRepositoryTest` 10、
  `AlarmNotificationTest` 6、`OverlayWindowTest` 9、`AlarmForegroundServiceTest` 3、
  `AlarmStateChangeWatcherRegistrationTest` 4、`MainActivityFlowTest` 2、`MainActivityLaunchTest` 1、
  `MiroyaAppTest` 6、`AlarmEditScreenTest` 10、`AlarmListScreenTest` 8、`PermissionScreenTest` 6、
  `VibrationCadenceTest` 2。

## 3. 本検証で修正した不具合

| 内容 | テスト | 修正 |
| --- | --- | --- |
| 起動・Activity 再生成のたびに復元が走る（#7 QA Medium、AC6） | `ExactAlarmRestoreOnceTest`（3）、`ExactAlarmRecoveryTest.restoresOnlyOnceWhenTheScreenIsRecreated` | 復元の入り口を `AlarmRuntime.exactAlarmRecovery` のプロセス単一インスタンスに寄せ、`MainActivity.onCreate` の重複復元を削除。再生成 1 回で復元回数は 1 のまま |
| 未発火で無効にした行が「停止済み」と出る（#7 QA Low） | `AlarmRowsTest`（OFF 表示・期限切れ優先）、`AlarmListScreenTest.showsTheSwitchStateOfDisabledAlarms` | `AlarmScheduleLabel.OFF` と文言「オフ」を追加。期限切れは従来どおり優先 |
| 初回 S3 を戻るキーで閉じると初回フラグが立たない（#7 QA Low） | `MiroyaAppTest.pressingBackOnTheFirstGuideMarksItShownAndShowsTheList` | S3 に `BackHandler` を置き、「一覧へ進む」と同じ処理に統一 |
| ロック解除後にオーバーレイ B が再表示されない（本検証で発見） | `AlarmStateChangeWatcherRegistrationTest.receivesASystemStyleBroadcastFromAnotherUid` | `USER_PRESENT` は SystemUI（別アプリ UID）発のため `RECEIVER_NOT_EXPORTED` では届かない。保護されたシステム broadcast のみを購読する動的レシーバーを `RECEIVER_EXPORTED` に変更 |
| 同時刻 2 件の到着順が逆転すると振動が 2 回開始される（本検証で発見、AC8/AC14） | `AlarmForegroundCoordinatorTest.simultaneousFiresArrivingOutOfOrderKeepOnePulseForTheHead`、`VibrationControllerTest`（3） | 既に先頭がいる状態で、それより前の 1 件が届いて先頭が入れ替わった場合は `VibrationController.onActiveInserted` で対象だけ差し替え、同じ発火バッチのパルスを再開しない。停止による昇格は従来どおり初回パルスを再生 |

## 4. AC1〜AC17 の検証結果

凡例: **確認済み（AVD）** = Android 14 AVD で実測、**確認済み（テスト）** = JVM／計装テストで固定、
**一部未確認** = AVD で確認できた範囲と、実機確認へ送る範囲を明記。

| AC | 結果 | 根拠 |
| --- | --- | --- |
| AC1 | 確認済み（AVD・テスト） | 正確なアラーム許可・通知許可の AVD で、`setAlarmClock` 登録 → 発火記録 `updated_at` が予約時刻 +18ms、通知 A が投稿され `channel=alarm_fire`・`sound=null`・`vibrate=null`・停止アクション付き。通知チャンネルは音量・サイレントに依存しない無音設定（`AlarmNotificationTest`）。※サイレントモードでの実発火そのものは未確認（下記 6） |
| AC2 | 確認済み（AVD・テスト） | ロック解除済み＋重ね表示許可で、画面全体の暗色半透明オーバーレイ（`miroya-alarm-overlay`、`TYPE_APPLICATION_OVERLAY`）が表示。戻るキー・外側タップ・スワイプ・画面回転のいずれでも表示と `FIRING` が維持され、停止ボタンで解除。PIN ロック＋消灯中は B を出さず通知 A のみ（下記 5）。解除後に B を再表示し、停止できることを確認。ステータスバー非隠蔽・時刻約 1/3・停止 64dp は `OverlayDesignTest`／`OverlayWindowTest` で固定 |
| AC3 | 確認済み（AVD・テスト） | 停止で該当 1 件の状態が `STOPPED`、通知 A・オーバーレイ B・前面サービス・振動が終了（AVD、下記 5）。重複停止・古い発火通知・無効化/削除からの発火無視は `AlarmNotificationTest`・`AlarmFireReceiverTest`・`AlarmFiringStopIntegrationTest`・`AlarmRestorerTest`。回転後も維持。再起動後の `FIRING` は再発火させない（`AlarmRestorerTest`） |
| AC4 | 確認済み（AVD・テスト） | AVD 再起動実測: 再起動直後〜初回ロック解除前は復元なし、ロック解除後に `BOOT_COMPLETED` で将来の `PENDING` 1 件が `RTC_WAKEUP` で再登録され、期限切れは `EXPIRED`、論理削除行は予約されないことを確認。タイムゾーン変更では発火の瞬間（`trigger_at`）を変えず表示だけが変わることを `SingleShotTriggerCalculatorTest`・`AlarmRowsTest` で固定。※タイムゾーンの実機切替表示は未確認 |
| AC5 | 確認済み（テスト・静的） | 音声再生 API（`MediaPlayer`/`SoundPool`/`ToneGenerator`/`Ringtone`/`AudioTrack`）と `res/raw` は 0 件。通知チャンネル・通知本体・前面サービス通知は `sound=null`・自動振動なし（`AlarmNotificationTest`・`AlarmForegroundServiceTest`）。AVD では `-no-audio` で実行し、アプリ由来の音声出力なし。※実機の物理音声出力の計測は実機確認へ |
| AC6 | 確認済み（AVD・テスト） | 権限未許可ごとのバナー・S3 の説明と導線、A/B 両方不可の警告を `PermissionStatusTest`・`AlarmListScreenTest`・`PermissionScreenTest`・`MiroyaAppTest` で固定。`SCHEDULE_EXACT_ALARM` 回復時の復元は `AlarmRestorerTest`・`ExactAlarmRecoveryTest`、起動・再生成で 1 回だけの復元は `ExactAlarmRestoreOnceTest`（AVD 3 件）で確認 |
| AC7 | 一部未確認（AVD 実測＋テスト、下記 5・6） | 通常発火、PIN ロック＋消灯（通知 A 投稿・B 抑止・解除後停止）、画面消灯（`mWakefulness=Asleep`）での発火を AVD で確認。**Doze の deep idle 中の発火は未確認**（予約アラームが近いと `force-idle` が `INACTIVE` 止まり）。**オーバーレイを抑止する前面アプリでの確認は未確認**（該当アプリ未用意。表示失敗時の通知 A フォールバックは `OverlayWindowTest`・`OverlayControllerTest` で固定） |
| AC8 | 確認済み（AVD・テスト） | 同時刻 2 件を AVD で実測: 2 件とも `FIRING`、通知 A 2 件、B は先頭 1 件。待機中の 1 件を停止すると先頭は `FIRING` のまま・通知 1 件・B 維持。先頭を停止すると次の 1 件へ切替（初回振動あり）、最後の停止で通知・B・サービスが消える。到着順逆転時の単一パルスは修正後に AVD で再確認 |
| AC9 | 確認済み（AVD・テスト） | PIN ロック＋消灯中は B を出さず通知 A で停止可能。重ね表示未許可・ロック中・`addView` 失敗で例外にせず通知 A へ退避（`OverlayWindowTest` の未許可時 false、`OverlayControllerTest`）。A/B 両方不可の警告と一覧からの停止は `AlarmListScreenTest` で固定 |
| AC10 | 確認済み（テスト） | 発火前の無効化で予約取消、元の日時より前の再有効化で同一 `trigger_at`・`occurrence_id`、期限切れ・停止済みは編集画面で明示的に再予約。`AlarmRulesTest`・`AlarmScheduleCoordinatorTest`・`AlarmListActionsTest`・`RoomAlarmRepositoryTest` で固定 |
| AC11 | 確認済み（AVD・テスト） | 通知 A の停止アクションは対応する `occurrence_id` のみ `STOPPED` にし、その通知だけ消す（`AlarmNotificationTest`）。AVD の同時発火で待機中 1 件を停止しても先頭の状態・通知・B が維持されることを確認。オーバーレイ停止は表示中の最新 1 件を指す（`OverlayControllerTest`・`OverlayWindowTest`） |
| AC12 | 確認済み（テスト・AVD一部） | 4 通りのスイッチ（A のみ/B のみ/両方/両方 OFF）と経路可否の組み合わせを `VibrationPolicyTest`・`VibrationControllerTest` で固定。編集画面の 2 スイッチ既定 ON・切替は `AlarmEditScreenTest`。AVD では端末振動 OFF（`vibrate_on=0`）で発火しても振動しないこと、経路なし時の振動なしを確認 |
| AC13 | 確認済み（AVD・計装） | 点灯中: 発火時刻 04:17:53.000 → 更新 +18ms、振動開始 04:17:53.145 / 04:18:23.152（+30.007s）/ 04:18:53.169（+30.017s）、各 1 秒パターン。消灯中（`mWakefulness=Asleep`）: 04:23:42.128 / 04:24:12.156（+30.028s）/ 04:24:42.155（+29.999s）、各 1 秒、通知 A 維持。計装 `VibrationCadenceTest` も実時間 62 秒で ±2 秒以内・パターン 3 回を確認。※実機の実際の振動と体感時刻は実機確認へ |
| AC14 | 確認済み（AVD・テスト） | 両方 ON でも 1 周期 1 パターン（`VibrationControllerTest`・`VibrationCadenceTest`・AVD 実測）。再表示・重複イベント・同時発火の到着順逆転でも二重再生しないことを `AlarmForegroundCoordinatorTest`・`VibrationControllerTest` と AVD 実測（修正後 1 パルスのみ）で確認 |
| AC15 | 確認済み（テスト・AVD） | 4 モード（通常/バイブのみ/サイレント/DND）の可否と端末振動設定の反映を `VibrationPolicyTest` で固定。AVD 実測: DND 切替で再生中パルスが 357ms で即時取消（`cancelled_by_settings_update`）、以後 62 秒再開なし。停止（04:19:39）後 62 秒再開なし。`vibrate_on=0` では発火してもパルスなし。モード/DND の実ブロードキャスト受信は `AlarmStateChangeWatcherRegistrationTest` と AVD で確認。※バイブのみ/サイレントへの実機切替そのものは AVD コマンド制約で未確認（テストで補完） |
| AC16 | 確認済み（AVD・テスト） | 編集画面の削除は確認ダイアログ経由（`AlarmEditScreenTest`・`MainActivityFlowTest`）。論理削除で一覧から消え、再起動・再オープン後も復活せず `deleted_at` が残る（`RoomAlarmRepositoryTest`、AVD 再起動後も削除行が残り予約されないことを確認） |
| AC17 | 確認済み（テスト） | ラベル・振動のみの変更では `id`・`occurrence_id`・`trigger_at` を維持し `updated_at` を更新。日時変更・明示再予約で新 `occurrence_id` を作り旧予約を取消。`AlarmRulesTest`・`AlarmEditDraftTest`・`RoomAlarmRepositoryTest`・`AlarmFireUseCaseTest` で固定 |

## 5. AVD 実測の詳細（主要ログ）

### 通常発火・停止・オーバーレイ（AC1 / AC2 / AC3 / AC11 / AC13）

- 予約 `trigger_at=1797653873000`（04:17:53.000 UTC）→ `alarm_occurrences.updated_at=1797653873018`（+18ms）、`state=FIRING`。
- 通知 A: `channel=alarm_fire`、`importance=4`、`sound=null`、`vibrate=null`、`actions=1`（「停止」）。前面サービス通知 `channel=alarm_service` も同時に存在。
- オーバーレイ: `WindowManager` に `miroya-alarm-overlay`（`package=jp.nozy.miroya`、`appop=SYSTEM_ALERT_WINDOW`）。
- 戻るキー（`KEYCODE_BACK`）→ 外側タップ（200,400）→ 上方向スワイプ → 画面回転（`ROTATION_90`→戻し）の各操作後も `FIRING`・通知 1 件・オーバーレイあり。停止ボタン（540,2190）押下で `STOPPED`・通知 0・オーバーレイ 0。
- 停止時刻 04:19:39、直前パルス 04:19:23、停止後 04:20:43 まで新規パルスなし。

### PIN ロック＋消灯（AC2 / AC7 / AC9）

- `locksettings set-pin 1234`、画面消灯（`mWakefulness=Asleep`、`isKeyguardShowing=true`）で発火。
- 予約 04:25:30.000 → `FIRING`（+18ms）、通知 A 1 件（停止アクション付き）、オーバーレイ窓 0（ロック中のため B 抑止）、振動パルス 04:25:30.110（1 秒）。
- ロック解除後、修正前は B が再表示されなかったが、`USER_PRESENT` を `RECEIVER_EXPORTED` で受ける修正後に B が再表示され、停止できることを確認。

### 画面消灯中の振動（AC13 消灯中）

- `trigger_at=04:23:42.000`、消灯状態（`mWakefulness=Dozing`→`Asleep`）で 3 パルス:
  04:23:42.128（1.002s）、04:24:12.156（+30.028s）、04:24:42.155（+29.999s）。
- 解除後に B が再表示され、停止可能。

### Doze・前面アプリ抑止（AC7 未確認範囲）

- Doze: `dumpsys battery unplug` + `dumpsys deviceidle force-idle` を実施。画面消灯（`Asleep`）での発火は確認したが、
  予約アラームが近い状態では `force-idle` が `INACTIVE` 止まりとなり、**deep idle 中の発火は未確認**。
  （アラーム未登録の単独 `force-idle` では `IDLE` 到達を確認。）
- オーバーレイ抑止前面アプリ: 該当アプリを用意できず、**実測未確認**。
  表示失敗時の通知 A フォールバックはテストで固定。

### DND 切替・停止後の継続（AC15）

- 発火 04:21:57.017、振動開始 04:21:57.131。04:21:57.436 に `cmd notification set_dnd on` 相当で DND へ切替。
- 再生中パルスは 04:21:57.488 に終了（357ms、`cancelled_by_settings_update`）、04:23:02 まで 62 秒新規パルスなし。
- `settings put system vibrate_on 0` では、04:49:31 の発火で `FIRING`・通知 A・オーバーレイは出るが振動パルスなし。

### 同時発火・停止経路（AC8 / AC11 / AC14）

- 同時刻 2 件（登録順 A→B）を予約し、AVD で両方 `FIRING`・通知 A 2 件・B 1 件を確認。
- 待機中 B を停止 → A は `FIRING`、通知 1 件、B は維持。
- 先頭 A をオーバーレイ停止 → A `STOPPED`、B が昇格して `FIRING`、通知 1 件、同じオーバーレイを維持し、昇格時に初回パルスを再生（旧実装で 04:43:56.805 に 1.001 秒を確認）。
- 最後の B を停止 → 通知 0・オーバーレイ 0・前面サービスなし。
- 到着順逆転（B が先に処理され、後から登録順の先 A が到着）で修正前はパルスが 2 回（559ms 取消 + 1.002 秒）だったが、修正後は 04:44:34.113 の 1 回（1.002 秒）のみ。

### 再起動後の復元（AC4 / AC16）

- 再起動直後（ロック解除前）は `dumpsys alarm` の自アプリ予約 0、アプリデータは Direct Boot 外のため未復元。
- PIN 解除後、`BOOT_COMPLETED` 受信により将来の有効予約 1 件が `RTC_WAKEUP`（`2026-12-20 04:45:11`、`exactAllowReason=permission`）で再登録。
- 期限切れ行は `EXPIRED` のまま、論理削除行は `deleted_at` を保持し予約対象外。

## 6. 未確認事項・実機確認へ送る項目

1. **実機の物理振動・体感時刻・機種固有の省電力/ロック画面挙動**（AC13・AC7 の実機確認）。
2. **Doze deep idle 中の発火実測**（AVD では予約アラームが近いと `force-idle` が `INACTIVE` 止まり）。
3. **オーバーレイを抑止する前面アプリ上での表示確認**（AC7。抑止アプリ未用意。コードのフォールバックはテスト済み）。
4. **バイブのみ・サイレントモードへの端末 UI からの実切替**（AC15 の AVD 実測。4 モードの判定とブロードキャスト受信はテスト済み、DND と端末振動 OFF は AVD 実測済み）。
5. **サイレントモード・音量 0 での実発火**（AC1。通知チャンネルが無音で音量に依存しないことはテスト・設定で確認、通常モードでの +18ms 発火は AVD 実測済み）。
6. **タイムゾーン変更時の画面表示の実機確認**（AC4。計算・表示ロジックは単体テストで固定）。
7. **ロック画面の通知アクションを直接タップする操作**（AC2。通知 A に停止アクションが付くこと、解除後の停止は AVD 実測済み）。
