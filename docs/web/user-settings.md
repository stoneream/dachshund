---
title: GET /user-settings
---

## 概要

ユーザー設定画面を表示する。

新着リリース通知用 playlist 設定、スパム判定の設定、webhook の設定を表示する。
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

スパム判定に使う Anthropic の API キーと Claude のモデルを、ユーザーごとに登録する。
登録後に保存した新着リリースは [user-release-spam-check](../job/user-release-spam-check.md) が判定する。
`SPAM` または `UNKNOWN` と判定したリリースは playlist に追加しない。
`SPAM` は[除外履歴画面](spam-check-excluded.md)、`UNKNOWN` は[保留中画面](spam-check-pending.md)で確認できる。

### 表示

モデルの選択肢は、Claude Opus 5.6、Claude Sonnet 5.6、Claude Haiku 5.5 の 3 つで、アプリケーションのコードで管理する。
各モデルには、1 件を判定する費用の目安を表示する。

| 状態 | 表示 |
| --- | --- |
| API キーが未登録 | Claude Opus 5.6 を選択した状態で表示する |
| API キーが登録済み | 保存済みのモデルを選択し、API キーを削除するボタンを表示する。キーの値は表示しない |

### 保存

`POST /user-settings/spam-check` は、ログイン済みの場合に設定を保存し、`/user-settings` へ redirect する。
結果は flash で表示する。

| フォーム項目 | 内容 |
| --- | --- |
| `anthropicApiKey` | Anthropic の API キー。空の場合は、登録済みのキーを変えずにモデルだけを変更する |
| `spamCheckModelCode` | Claude のモデル ID |

API キーは、選んだモデルの情報を Claude API（`GET /v1/models/{model_id}`）で取得できることを確認してから、AES-256-GCM で暗号化して `user_spam_check_setting` に保存する。
確認には公式の Java SDK を使い、メッセージは送らない。
暗号化キーは環境変数 `DACHSHUND_ANTHROPIC_API_KEY_ENCRYPTION_KEY` で渡す。

次の場合は保存せず、理由を flash で表示する。

- API キーが未登録で、入力もない
- API キーが無効、または Claude API で確認できない
- API キーで、選んだモデルを使えない
- モデルが選択肢にない
- 暗号化キーが設定されていない

### 削除

`POST /user-settings/spam-check/delete` は、ログイン済みの場合に `user_spam_check_setting` の行を削除し、`/user-settings` へ redirect する。
API キーの暗号文を残さないよう、論理削除ではなく行を削除する。

## webhook の設定

スパム判定で保留したリリースなどを通知する Discord または Slack の webhook を、ユーザーごとに 1 件登録する。
通知は [user-webhook-notification-delivery](../job/user-webhook-notification-delivery.md) が送る。

### 表示

登録済みの場合は、送信先の種類（Discord または Slack）と、webhook を削除するボタンを表示する。
URL を知っていれば誰でも投稿できるため、URL は表示しない。

### 登録

`POST /user-settings/webhook` は、ログイン済みの場合に webhook を登録し、`/user-settings` へ redirect する。
結果は flash で表示する。
フォーム項目 `webhookUrl` に webhook の URL を入れる。

server から任意の宛先へ送信させないよう、次の URL だけを受け付ける。

| 送信先 | URL |
| --- | --- |
| Discord | `https://discord.com/api/webhooks/` で始まる |
| Slack | `https://hooks.slack.com/services/` で始まる |

ユーザー情報、ポート、フラグメント、空白を含む URL と、2048 文字を超える URL は受け付けない。

受け付けた URL にテストメッセージを送り、成功した場合だけ AES-256-GCM で暗号化して `user_webhook_setting` に保存する。
送信ではリダイレクトに従わない。
暗号化キーは環境変数 `DACHSHUND_WEBHOOK_URL_ENCRYPTION_KEY` で渡す。
登録済みの場合は、新しい URL で置き換える。

次の場合は保存せず、理由を flash で表示する。

- URL が Discord または Slack の webhook の URL ではない
- テストメッセージを送れなかった
- 暗号化キーが設定されていない

### 削除

`POST /user-settings/webhook/delete` は、ログイン済みの場合に `user_webhook_setting` の行を削除し、`/user-settings` へ redirect する。
URL の暗号文を残さないよう、論理削除ではなく行を削除する。
送信待ちの通知は、送信ジョブが送らずに終える。

## バージョン表示

ビルド時に埋め込んだバージョンを表示する。
release ワークフローでビルドした image では Git tag と同じ値になり、取得できない場合は `dev` を表示する。

## 補足

既存の新着リリースイベントへの通知キュー backfill はこの画面では行わない。
