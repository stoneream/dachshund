---
title: GET /spam-check/pending
---

## 概要

スパム判定で `UNKNOWN` と判定したため、playlist への追加を保留しているリリースを表示する。
ユーザーは、playlist への追加と除外のどちらかをリリースごとに選ぶ。

判定の流れは [user-release-spam-check](../job/user-release-spam-check.md)、保留の条件は [user-new-release-events-sync](../job/user-new-release-events-sync.md) を参照する。

## 応答

ログイン済みの場合は保留中画面を表示する。
未ログインの場合は `/spotify/auth/login` へ redirect する。

一覧は、トップページの新着リリース一覧と同じ表の後ろに、判定理由と操作の列を加えたものである。
リリース月ごとにまとめ、リリース日の新しいものから並べる。
判定理由の列には短い理由を表示し、行を開くと詳しい理由を表示する。
表示件数は最大 200 件とする。

次のリリースは表示しない。

- ユーザーが追加または除外を選んだリリース
- 判定を待ちきれずに、判定より前に新着リリースイベントを作成したリリース

## プレイリストに追加する

`POST /spam-check/pending/<spam_check_id>/approve` は、保留中のリリースについて新着リリースイベントを作成し、`/spam-check/pending` へ redirect する。
新着リリース通知用の playlist 設定が有効な場合は、同じ transaction で playlist 通知キューも作成する。

通常の新着リリースイベントの作成と違い、リリース日が 30 日より前のリリースも作成する。
判断まで時間がかかったリリースも、playlist へ追加するためである。
作成したイベントの `detection_sync_code` は `spam-check-pending-approve` とする。

## 除外

`POST /spam-check/pending/<spam_check_id>/exclude` は、保留中のリリースを除外し、`/spam-check/pending` へ redirect する。
新着リリースイベントは作成しない。

除外したリリースは[除外履歴画面](spam-check-excluded.md)に表示し、除外を取り消せる。

## 操作できない場合

ほかのユーザーの判定、保留中でない判定、存在しない判定を指定した場合は、何も変えずに `/spam-check/pending` へ redirect し、flash でエラーを表示する。
`spam_check_id` が正の整数でない場合は 400 を返す。

## 保存

ユーザーが選んだ扱いは、`user_release_spam_check` の `user_decision`（`ADD_TO_PLAYLIST` または `EXCLUDE`）と `user_decided_at` に保存する。
