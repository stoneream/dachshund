---
title: user-release-spam-check
---

## 概要

スパム判定を有効にしたユーザーについて、新着リリースがフォロー中のアーティスト本人のものかを Claude API で判定し、結果を `user_release_spam_check` に保存する。

`UNKNOWN` と判定したリリースは、`user-new-release-events-sync` が新着リリースイベントを作成せずに保留する。
保留したリリースは[保留中画面](../web/spam-check-pending.md)に表示し、ユーザーが playlist に追加するか除外するかを選ぶ。
`SPAM` と判定したリリースも新着リリースイベントを作成せずに除外し、[除外履歴画面](../web/spam-check-excluded.md)に表示する。ユーザーは除外を取り消せる。
ユーザーが webhook を登録している場合は、保留したリリースや判定を続けられない問題を通知キューに積み、[user-webhook-notification-delivery](user-webhook-notification-delivery.md) が送る。
設計は [新着リリースのスパム判定](../discussion/新着リリースのスパム判定.md) を参照する。

## 判定の対象

次の条件をすべて満たすリリースを、ユーザーごとに判定する。

- ユーザーが Anthropic の API キーを設定画面で登録している
- ユーザーがフォローしているアーティストのリリースで、リリース日が 30 日前以降である
- `artist_release` への保存が、API キーの登録より後である

API キーを登録する前に保存したリリースは判定しない。

## 処理の流れ

1 回の実行で、次の処理を順に行う。

1. 処理中のままロック期限を過ぎた対象を、判定待ちに戻す。
2. 新しい判定対象を `user_release_spam_check` に積む。
3. 判定待ちの対象を `batch-size` 件まで取り出す。
4. ユーザーごとに API キーを復号し、対象を 1 件ずつ判定する。
5. ユーザーごとに、通知する結果を webhook の通知キューに積む。通知キューに積めなくても、判定結果には影響させない。

判定には、ユーザーが選んだ Claude のモデルを使う。
モデルには、リリース名、種別、リリース日、レーベル、著作権表記、リリースと各曲のアーティスト名義、同じアーティストの過去のリリース 10 件を渡す。
出力は構造化出力で、判定（`SPAM`、`NOT_SPAM`、`UNKNOWN`）、短い理由、詳細な理由に限定する。

## 失敗時の扱い

| 失敗 | 状態 | `last_error_type` |
| --- | --- | --- |
| API キーが無効 | `BLOCKED`。同じユーザーの残りの対象も判定せずに終える | `invalid_api_key` |
| API キーで選んだモデルを使えない | `BLOCKED`。同じユーザーの残りの対象も判定せずに終える | `model_not_available` |
| API キーを復号できない | `BLOCKED` | `api_key_unavailable` |
| 判定を拒否された | `SKIPPED` | `refused` |
| rate limit、サーバーエラー、接続の失敗、出力が形式に合わない、出力が途中で終わった | 再試行する。初回を含めて 3 回失敗したら `SKIPPED` | `rate_limited`、`server_error`、`network`、`schema_enforcement_failed`、`incomplete_output`、`invalid_output` |
| 判定の前にスパム判定の設定が削除された | `SKIPPED` | `spam_check_disabled` |

再試行の間隔は 1 分から始めて倍にし、30 分を上限とする。
Claude API への呼び出し自体は再試行せず、再試行はキューで行う。
