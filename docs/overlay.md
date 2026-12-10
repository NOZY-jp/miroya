# オーバーレイ B（重ね表示）と停止経路の統合（v0.1 #6）

仕様の正本は [`docs/spec-v0.1.md`](spec-v0.1.md) §2・§3・§5。この文書は実装の対応表。

## 部品

| クラス | 役割 |
| --- | --- |
| `overlay/OverlayPresenter` | 発火中の先頭 1 件を受け取る境界（#5 で用意） |
| `overlay/OverlayController` | 表示可否の判断と 1 窓の管理。「停止」を停止経路へ渡す |
| `overlay/OverlayWindow` | 表示の実行役（窓の追加・内容の差し替え・除去） |
| `overlay/WindowManagerOverlayWindow` | `TYPE_APPLICATION_OVERLAY` の実装。窓と View の操作は必ずメインスレッドで行う |
| `overlay/OverlayViewFactory` / `OverlayView` | View の組み立て。表示中は内容だけ差し替える |
| `overlay/OverlayDesign` | 暗色半透明・時刻 1/3・停止 64dp・閉じない規則（View を作らずに決める） |
| `overlay/SystemOverlayAvailability` | 許可（`canDrawOverlays`）とロック解除の状態 |
| `service/AlarmStateChangeWatcher` | 端末モード・DND・ロック解除の変化の購読（AC15 / AC2） |

## 表示の条件（AC2 / AC9）

- `SYSTEM_ALERT_WINDOW` が許可され、**ロック解除済み**のときだけ表示する。ロック中のオーバーレイ・強制画面点灯・full-screen intent は v0.1 の必須外として行わない。
- 未許可・ロック中・`addView` 失敗は例外にせず、通知 A の経路だけを使う。表示に失敗した発火では、振動の可否（B 経路）も「使えない」として扱う。
- 許可されたかは `OverlayAvailability` を通じて `SystemVibrationAvailability` にも渡す。B のみ ON で B が使えないなら振動しない（AC12）。

## 見た目と操作（AC2 / AC3）

- 画面全体に暗色の半透明（`#CC101014`）背景。ステータスバーは隠さない（`FLAG_FULLSCREEN` も `FLAG_LAYOUT_IN_SCREEN` も付けない）。
- 時刻は画面幅の約 1/3（View の幅が変わると比率を保って拡大・縮小する）、任意ラベル、下部中央に高さ 64dp の「停止」。
- `FLAG_NOT_FOCUSABLE` で戻るキーを奪わない。背景はクリックを受け取るだけなので、外側タップ・スワイプでは閉じない。回転でもサービスは作り直されず、窓はそのまま残る。

## 停止経路の統合（AC3 / AC8 / AC11）

- B の「停止」は `AlarmStopUseCase` を通り、その 1 件の通知 A・B・振動を終了する。停止ボタンは表示した時点の 1 件に固定せず、押された時点で表示している 1 件（`OverlayController` が持つ最新の `occurrence_id`）を停止する。窓が無いときの停止操作は何もしない。待機中の 1 件が残っていれば、同じ窓の中身を次の 1 件へ差し替える（閉じて開き直さない）。
- 通知 A の「停止」や、発火中の無効化・削除でも同じ経路を通るため、先頭の 1 件なら B も即座に消える。
- 待機中の 1 件を止めても、表示中の先頭の B は消さない。

## スレッド（AC2 / AC9）

- 窓と View の操作は `WindowManagerOverlayWindow` の中でメインスレッドに寄せる。呼び出し元はアラーム受信（IO）・復元・停止・ロック解除（Default）などバックグラウンドなので、メインスレッドへ渡して完了を待ち、`show` は成否を返す。
- すでにメインスレッドなら同期実行する。渡せない・待ち切れない場合も例外にせず false（`update` / `hide` は何もしない）にし、落とさない。

## 端末状態の変化（AC15 / AC2 / AC14）

- 発火中の前面サービスが、端末モード（`RINGER_MODE_CHANGED`）・DND（`INTERRUPTION_FILTER_CHANGED`）・ロック解除（`USER_PRESENT`）を動的レシーバーで購読する。サービス終了時に解除する。
- モード・DND の変化では振動の可否を再判定し、再生中の振動を即時に打ち切る。
- ロック解除では B を表示し直す。このとき振動は再生し直さない（再表示で二重に鳴らさない）。

## #7 でつなぐ場所

- S3（設定）で `SYSTEM_ALERT_WINDOW` の許可導線と、未許可バナーの表示。
