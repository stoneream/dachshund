---
title: GET /spam-check/excluded
---

## 概要

スパム判定で除外したリリースを表示する。
誤って除外したリリースは、除外を取り消して playlist に追加できる。

判定の流れは [user-release-spam-check](../job/user-release-spam-check.md)、除外の条件は [user-new-release-events-sync](../job/user-new-release-events-sync.md) を参照する。

## 応答

ログイン済みの場合は除外履歴画面を表示する。
未ログインの場合は `/spotify/auth/login` へ redirect する。

次のリリースを表示する。

- `SPAM` と判定し、ユーザーがまだ除外を取り消していないリリース
- [保留中画面](spam-check-pending.md)でユーザーが除外したリリース

保留中画面で除外したリリースには、判定理由の列にその旨を表示する。
判定を待ちきれずに、判定より前に新着リリースイベントを作成したリリースは表示しない。

一覧の構成は保留中画面と同じで、操作の列には「除外を取り消す」ボタンだけを表示する。
表示件数は最大 200 件とする。

## 除外を取り消す

`POST /spam-check/excluded/<spam_check_id>/restore` は、除外したリリースについて新着リリースイベントを作成し、`/spam-check/excluded` へ redirect する。
新着リリース通知用の playlist 設定が有効な場合は、同じ transaction で playlist 通知キューも作成する。

保留中画面の追加と同じく、リリース日が 30 日より前のリリースも作成する。
作成したイベントの `detection_sync_code` は `spam-check-excluded-restore` とする。
`user_release_spam_check` の `user_decision` は `ADD_TO_PLAYLIST` にする。

ほかのユーザーの判定、除外していない判定、存在しない判定を指定した場合は、何も変えずに `/spam-check/excluded` へ redirect し、flash でエラーを表示する。
`spam_check_id` が正の整数でない場合は 400 を返す。
