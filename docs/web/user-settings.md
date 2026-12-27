---
title: GET /user-settings
---

## 概要

ユーザー設定画面を表示する。

新着リリース通知用 playlist 設定と、スパム判定の設定を表示する。
ユーザーは playlist URL / ID や playlist 名を指定しない。

あわせて、実行中の server のバージョンを表示する。

## 応答

ログイン済みの場合は設定画面を表示する。
未ログインの場合は `/spotify/auth/login` へ redirect する。

## 保存

`POST /user-settings` はログイン済みの場合に `/user-settings` へ redirect し、flash で保存完了メッセージを表示する。

`newReleasePlaylistEnabled=true` の場合、未設定なら Spotify 上に private playlist を自動作成し、`user_playlist_setting` に保存する。
既定の playlist 名は `Dachshund Radar` とする。
Spotify 上に同名 playlist が存在する場合は、`Dachshund Radar_<UUID>` で作成する。

`newReleasePlaylistEnabled` が送信されない場合は、新着リリース playlist 設定を無効化する。

## スパム判定の設定

スパム判定に使う OpenRouter の API キーとモデルを、ユーザーごとに登録する。
スパム判定の処理は未実装であり、登録した設定はまだ使われない。

### 表示

モデルの選択肢は、表示のたびに OpenRouter のモデル一覧 API（`GET /api/v1/models`）から取得する。
選択肢は構造化出力に対応したモデルだけとし、末尾が `:batch` の項目は含めない。
各モデルには、1 日の判定件数の上限まで判定した場合の費用の目安を表示する。

| 状態 | 表示 |
| --- | --- |
| API キーが未登録 | 既定のモデル（`anthropic/claude-opus-5.6`）を選択した状態で表示する |
| API キーが登録済み | 保存済みのモデルを選択し、API キーを削除するボタンを表示する。キーの値は表示しない |
| モデル一覧を取得できない | 保存フォームを表示せず、取得できなかったことを表示する。ほかの設定は表示する |

### 保存

`POST /user-settings/spam-check` は、ログイン済みの場合に設定を保存し、`/user-settings` へ redirect する。
結果は flash で表示する。

| フォーム項目 | 内容 |
| --- | --- |
| `openRouterApiKey` | OpenRouter の API キー。空の場合は、登録済みのキーを変えずにモデルだけを変更する |
| `spamCheckModelCode` | OpenRouter のモデル ID |

API キーは、OpenRouter の `GET /api/v1/key` で有効性を確認してから、AES-256-GCM で暗号化して `user_spam_check_setting` に保存する。
暗号化キーは環境変数 `DACHSHUND_OPENROUTER_API_KEY_ENCRYPTION_KEY` で渡す。

次の場合は保存せず、理由を flash で表示する。

- API キーが未登録で、入力もない
- API キーが無効、または OpenRouter で確認できない
- モデルが選択肢にない、またはモデル一覧を取得できない
- 暗号化キーが設定されていない

### 削除

`POST /user-settings/spam-check/delete` は、ログイン済みの場合に `user_spam_check_setting` の行を削除し、`/user-settings` へ redirect する。
API キーの暗号文を残さないよう、論理削除ではなく行を削除する。

## バージョン表示

ビルド時に埋め込んだバージョンを表示する。
release ワークフローでビルドした image では Git tag と同じ値になり、取得できない場合は `dev` を表示する。

## 補足

既存の新着リリースイベントへの通知キュー backfill はこの画面では行わない。
