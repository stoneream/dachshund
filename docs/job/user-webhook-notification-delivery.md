---
title: user-webhook-notification-delivery
---

## 概要

`user_webhook_notification_queue` に積んだ通知を、ユーザーが[設定画面](../web/user-settings.md#webhook-の設定)で登録した Discord または Slack の webhook に送る。

通知は [user-release-spam-check](user-release-spam-check.md) が積む。
送信の失敗は、playlist への追加と保留には影響させない。

## 通知種別

| 通知種別 | 積むきっかけ | 本文 |
| --- | --- | --- |
| `SPAM_CHECK_PENDING` | 1 回の判定ジョブ実行で、`UNKNOWN` と判定したリリースがある | 件数、保留中画面の URL、リリースごとのアーティスト名、リリース名、短い理由、Spotify の URL（10 件まで） |
| `SPAM_CHECK_GAVE_UP` | 1 回の判定ジョブ実行で、再試行の上限に達して判定せずに終えたリリースがある | 件数と原因 |
| `SPAM_CHECK_INVALID_API_KEY` | API キーが認証エラーになった | API キーを登録し直す必要があること、設定画面の URL |
| `SPAM_CHECK_MODEL_NOT_AVAILABLE` | 選んだモデルを API キーで使えなかった | モデルを変更する必要があること、設定画面の URL |

`SPAM_CHECK_INVALID_API_KEY` と `SPAM_CHECK_MODEL_NOT_AVAILABLE` は、スパム判定の設定を保存し直すまで 1 回だけ積む。
同じ設定で繰り返し失敗しても、`dedupe_key` が同じ通知は積まない。

webhook を登録していないユーザーの通知は積まない。
判定を待ちきれずに新着リリースとして通知済みのリリースは、`SPAM_CHECK_PENDING` に含めない。

画面の URL は、環境変数 `DACHSHUND_APP_BASE_URL` を起点に作る。
未設定の場合は、本文に画面の URL を載せない。

## 処理の流れ

1 回の実行で、次の処理を順に行う。

1. 処理中のままロック期限を過ぎた通知を、送信待ちに戻す。
2. 送信待ちの通知を `batch-size` 件まで取り出す。
3. ユーザーの webhook の URL を復号し、通知を 1 件ずつ送る。

本文は送信先の種類によらない平文で保存し、送信の時点で送信先の形式へ整形する。

| 送信先 | 整形 |
| --- | --- |
| Discord | `content` に入れ、`allowed_mentions` でメンションを通知しない。URL 以外の記号をエスケープし、2000 文字に切り詰める |
| Slack | `text` に入れ、`&`、`<`、`>` を実体参照にする。3000 文字に切り詰める |

リリース名などは第三者が自由に設定できるため、メンションやリンクの記法として機能しないようにしている。
送信ではリダイレクトに従わず、URL をログに出力しない。

## 失敗時の扱い

| 失敗 | 状態 | `last_error_type` |
| --- | --- | --- |
| webhook が削除された | `SKIPPED` | `webhook_not_registered` |
| URL を復号できない | `FAILED` | `url_unavailable` |
| 送信先が 2xx、429、5xx 以外を返した（webhook の削除、リダイレクトなど） | `FAILED` | `rejected` |
| 送信先が 429 または 5xx を返した、接続に失敗した | 再送する。初回を含めて 3 回失敗したら `FAILED` | `rate_limited`、`server_error`、`network` |

再送の間隔は 1 分から始めて倍にし、30 分を上限とする。

## 設定

| 設定 | 既定値 | 内容 |
| --- | --- | --- |
| `interval` | `1m` | 実行間隔 |
| `timeout` | `5m` | 1 回の実行のタイムアウト |
| `batch-size` | `50` | 1 回の実行で送る通知の上限 |
| `processing-lease` | `5m` | 処理中の通知を、ほかの実行が取り出さないようにする期間 |
| `enabled` | `true` | 環境変数 `DAEMON_JOB_USER_WEBHOOK_NOTIFICATION_DELIVERY_ENABLED` で変更する |
