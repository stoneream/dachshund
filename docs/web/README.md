---
title: Webサーバーについて
---

## 概要

このドキュメントでは、Web endpoint 全体に共通する処理の流れと endpoint 一覧について記載する。

## 処理の流れ

Web endpoint は `route`、`controller`、`handler`、`usecase`、`renderer` の順に処理される。

`route` は HTTP method と path を controller に対応付ける。
`controller` は Play の `Action` と共通 error handling を担当する。
`handler` は HTTP request から `UseCaseInput` を作成する。
`usecase` はアプリケーションとして実行する処理を担当する。
`renderer` は `UseCaseOutput` や usecase exception を HTTP response に変換する。

```mermaid
flowchart TD
    request[HTTP request] --> route[route]
    route --> controller[controller]
    controller --> handler[handler]
    handler --> usecase[usecase]
    usecase --> renderer[renderer]
    renderer --> response[HTTP response]
```

## endpoint 一覧

| method | path | 概要                                 |
| --- | --- |--------------------------------------|
| `GET` | `/` | トップページを表示する。             |
| `GET` | `/job/status` | 対象ジョブ一覧を表示する。           |
| `GET` | `/job/status/<job-name>` | 指定したジョブの処理状態を表示する。 |
| `GET` | `/spotify/auth/login` | Spotify 認可を開始する。             |
| `GET` | `/spotify/auth/callback` | Spotify 認可 callback を処理する。   |
| `GET` | `/spotify/search-track` | Spotify の楽曲を検索する。 |
| `GET` | `/spotify/track/detail/<track_id>` | [楽曲の基本情報と音響指標](spotify-track-detail.md)を表示する。 |
| `GET` | `/user-settings` | ユーザー設定を表示する。             |
| `POST` | `/user-settings` | ユーザー設定を保存する。             |
| `POST` | `/user-settings/spam-check` | [スパム判定の設定](user-settings.md#スパム判定の設定)を保存する。 |
| `POST` | `/user-settings/spam-check/delete` | [スパム判定の設定](user-settings.md#スパム判定の設定)を削除する。 |
| `POST` | `/user-settings/webhook` | [webhook](user-settings.md#webhook-の設定)を登録する。 |
| `POST` | `/user-settings/webhook/delete` | [webhook](user-settings.md#webhook-の設定)を削除する。 |
| `GET` | `/spam-check/pending` | [スパム判定で保留中のリリース](spam-check-pending.md)を表示する。 |
| `POST` | `/spam-check/pending/<spam_check_id>/approve` | [保留中のリリースを playlist に追加する](spam-check-pending.md#プレイリストに追加する)。 |
| `POST` | `/spam-check/pending/<spam_check_id>/exclude` | [保留中のリリースを除外する](spam-check-pending.md#除外)。 |
| `GET` | `/spam-check/excluded` | [スパム判定で除外したリリース](spam-check-excluded.md)を表示する。 |
| `POST` | `/spam-check/excluded/<spam_check_id>/restore` | [除外を取り消す](spam-check-excluded.md#除外を取り消す)。 |

## Cookie

Web endpoint では、ログイン状態の解決と Spotify 認可 callback の検証に Cookie を使用する。

Cookie 名や属性は `application/src/main/resources/application.conf` の `cookie` 設定から読み込まれる。

| 設定 | 責務 |
| --- | --- |
| `cookie.session.name` | ログイン済みユーザーを識別するための session を保持する。Spotify 認可完了後に発行され、以降の Web request でユーザーコンテキストを解決するために使う。 |
| `cookie.external-auth-state.name` | Spotify 認可開始と callback を対応づけるための一時的な state を保持する。Spotify 認可 callback の検証に使い、ログイン状態の保持には使わない。 |

session cookie はアプリケーションの session を表すものであり、Spotify access token そのものではない。

## 補足

`GET /assets/*file` は、Play Framework が `server/src/main/public` 以下の静的 asset を配信するための route である。
ユーザー操作を受け付けるアプリケーション endpoint ではないため、個別の endpoint ドキュメントは作成しない。
