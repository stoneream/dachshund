---
title: ジョブのタイムライン
---

## 概要

このドキュメントでは、daemon のジョブが時間の経過に沿ってどのようにデータを受け渡し、新着リリースがユーザーの playlist に追加されるまで進むかを記載する。
ジョブごとの処理内容は個別のドキュメント、ジョブ全体に共通する実行方式と設定値は [README](README.md) を参照する。

記載している実行間隔やバッチサイズは `daemon/src/main/resources/application.conf` の既定値である。
環境変数や設定ファイルで値を変更した場合は、このドキュメントの所要時間も変わる。

## ジョブとデータの流れ

ジョブ同士は直接呼び出し合わず、前段のジョブが DB に書き込んだデータを後段のジョブが次回実行時に読み取る。
新着リリースが通知されるまでのデータの流れは次のとおりである。

```mermaid
flowchart TD
    user[(user)]
    FQ[followed-artists-sync-queue]
    fasq[(followed_artist_sync_queue)]
    FS[followed-artists-sync]
    ufa[(user_followed_artist)]
    AQ[artist-release-sync-queue]
    arsq[(artist_release_sync_queue)]
    AS[artist-releases-sync]
    ar[(artist_release)]
    EV[user-new-release-events-sync]
    ev[(user_new_release_event)]
    nq[(user_new_release_notification_delivery_queue)]
    ND[user-new-release-notification-delivery-queue]
    playlist[Spotify playlist]

    user --> FQ --> fasq --> FS --> ufa
    ufa --> AQ --> arsq --> AS --> ar
    ar --> EV
    ufa --> EV
    EV --> ev
    EV --> nq --> ND --> playlist
```

`spotify-access-token-refresh` もジョブとして同時に起動されるが、この流れのキューやデータは作成しない。
各同期ジョブは Spotify API の呼び出し時に有効なアクセストークンを個別に取得するため、`spotify-access-token-refresh` の実行タイミングは上記の流れの順序に影響しない。

## 実行間隔と 1 回あたりの処理量

| ジョブ | `interval` | `timeout` | 1 回の実行で処理する範囲 |
| --- | --- | --- | --- |
| `spotify-access-token-refresh` | 30m | 5m | 最大 50 件の認可情報 |
| `followed-artists-sync-queue` | 1m | 5m | 有効なユーザーのうち、当日分のキューがないユーザー全員 |
| `followed-artists-sync` | 1h | 10m | 最大 25 ユーザー。1 ユーザーにつき最終ページまで取得する |
| `artist-release-sync-queue` | 1m | 5m | 有効なユーザーがフォローしているアーティスト全員 |
| `artist-releases-sync` | 1m | 10m | 最大 50 アーティスト。1 アーティストにつき 1 ページ（10 件）だけ取得する |
| `user-new-release-events-sync` | 1m | 5m | 未作成の新着リリースイベント最大 500 件 |
| `user-new-release-notification-delivery-queue` | 1m | 10m | 最大 25 件の通知キュー |

`interval` は前回の実行が終わってから次の実行を始めるまでの待ち時間である。
実行時間と再試行の待ち時間は `interval` に含まれないため、実際の実行周期は `interval` より長くなる。

キューを処理するジョブは、`processing-lease`（既定値 1h）を処理中キューのロック期限として使う。
処理中に daemon が停止した場合、そのキューは `PROCESSING` のまま残り、ロック期限を過ぎたあとの次回実行で `SCHEDULED` に戻ってから再取得される。

## 1 日のタイムライン

日付の判定には `Asia/Tokyo` の日付を使う。
そのため、同期の 1 日は日本時間の 0:00 に切り替わる。

### 0:00 以降の最初の実行

`followed-artists-sync-queue` は 0:00 以降の最初の実行で、有効なユーザーごとに当日の `sync_date` を持つキューを作成する。
キューはユーザーと `sync_date` の組み合わせで 1 件だけ作成するため、同じ日の 2 回目以降の実行では、新しく有効になったユーザーの分だけを作成する。

`artist-release-sync-queue` も 0:00 以降の最初の実行で、前日以前に `SUCCEEDED` になったキューを `SCHEDULED` に戻し、取得位置を先頭に戻す。
`FAILED`、`SKIPPED`、または削除済みのキューは日付に関係なく実行ごとに `SCHEDULED` に戻す。
当日すでに `SUCCEEDED` になったキューは翌日まで `SCHEDULED` に戻らないため、各アーティストのリリース一覧は 1 日 1 回走査される。
`BLOCKED` のキューは自動では `SCHEDULED` に戻らない。

### フォロー中アーティストの同期

`followed-artists-sync` は 1 時間ごとに実行され、1 回の実行で最大 25 ユーザー分のキューを処理する。
そのため、当日のフォロー中アーティスト同期が全ユーザー分終わるまでには、有効なユーザー数を 25 で割って切り上げた回数の実行が必要になる。
たとえば有効なユーザーが 60 人の場合、0:00 以降の 3 回目の実行で全員分の同期が終わる。

一時的な失敗で `SCHEDULED` に戻ったキューは、再試行時刻を過ぎていても次回実行まで取得されないため、再試行は最短でも 1 時間後になる。

### アーティストのリリース同期

`artist-release-sync-queue` は 1 分ごとに実行されるため、フォロー中アーティスト同期で新しく追加されたアーティストのキューは、追加から 1 回の実行間隔のうちに作成される。

`artist-releases-sync` は 1 回の実行で 1 アーティストにつき 1 ページだけを取得する。
最終ページでなければキューを `SCHEDULED` に戻し、残りのページは次回以降の実行で取得する。
キューは `next_attempt_at` が古い順に取得するため、0:00 に `SCHEDULED` へ戻ったアーティストの 1 ページ目がすべて取得されてから、2 ページ目以降の取得が進む。

Spotify API が rate limit を返した場合、そのバッチの残りのキューは同じ再試行時刻で `SCHEDULED` に戻る。
詳細は [Spotify Web API のリクエスト制御](<../blog/Spotify Web API のリクエスト制御.md>) を参照する。

### 新着リリースイベントの作成と通知

`user-new-release-events-sync` は 1 分ごとに、`artist_release` と `user_followed_artist` を照合して未作成の新着リリースイベントを作成する。
対象にするのは、リリース日が日単位で判明しており、実行日の 30 日前の 0:00 以降にリリースされたリリースである。
そのため、`artist-releases-sync` が古いリリースを保存しても、30 日より前のリリースはイベントにならない。

新着リリースイベントの作成時に、新着リリース通知用の playlist 設定が有効なユーザーには通知キューも作成する。
`user-new-release-notification-delivery-queue` は 1 分ごとに通知キューを取得し、対象リリースのトラックを playlist に追加する。

## リリースが playlist に追加されるまでの待ち時間

各ジョブは前段のジョブが書き込んだデータを次回実行時に処理するため、データが後段へ進むたびに最大で後段ジョブの実行間隔分の待ちが生じる。

次の図は、各段階で生じる最大の待ちを矢印に示したものである。
矢印の「1 周期」は、後段ジョブの 1 回の実行周期（括弧内の `interval` に実行時間と再試行の待ちを加えた時間）を表す。
実線はフォロー中アーティストが同期済みのアーティストのリリースが通る経路、点線は新しくフォローしたアーティストが取り込まれるまでの経路である。

```mermaid
flowchart TD
    start([0:00 の日付切り替え])
    newFollow([ユーザーがアーティストを新しくフォロー])
    FQ["followed-artists-sync-queue<br/>同期キューを作成"]
    FS["followed-artists-sync<br/>user_followed_artist を更新"]
    AQ["artist-release-sync-queue<br/>リリース同期キューを作成・再スケジュール"]
    AS["artist-releases-sync<br/>artist_release を保存"]
    EV["user-new-release-events-sync<br/>新着リリースイベントと通知キューを作成"]
    ND["user-new-release-notification-delivery-queue<br/>playlist にトラックを追加"]

    start -->|"最大 1 周期 (1m)"| AQ
    AQ -->|"最大 1 周期 (1m)<br/>50 アーティスト超・2 ページ目以降は順番待ち"| AS
    AS -->|"最大 1 周期 (1m)<br/>500 件超は順番待ち"| EV
    EV -->|"最大 1 周期 (1m)<br/>25 件超は順番待ち"| ND

    newFollow -.->|"当日の同期が完了済みなら<br/>翌日 0:00 以降のキュー作成まで待つ"| FQ
    start -.->|"最大 1 周期 (1m)"| FQ
    FQ -.->|"最大 1 周期 (1h)<br/>25 ユーザー超は順番待ち"| FS
    FS -.->|"最大 1 周期 (1m)"| AQ
```

| 段階 | 前段がデータを書き込んでから後段が処理を始めるまで |
| --- | --- |
| フォロー中アーティスト同期キューの作成 | 0:00 またはユーザーが有効になってから最大で `followed-artists-sync-queue` の 1 回の実行周期 |
| フォロー中アーティストの同期 | キュー作成から最大で `followed-artists-sync` の 1 回の実行周期。ユーザー数が 25 を超える場合は、さらに順番待ちの実行回数分 |
| アーティストリリース同期キューの作成 | フォロー中アーティストの追加から最大で `artist-release-sync-queue` の 1 回の実行周期 |
| アーティストのリリース同期 | キュー作成から最大で `artist-releases-sync` の 1 回の実行周期。50 アーティストを超える場合やページ数が多い場合は、さらに順番待ちの実行回数分 |
| 新着リリースイベントと通知キューの作成 | `artist_release` の保存から最大で `user-new-release-events-sync` の 1 回の実行周期。未作成のイベントが 500 件を超える場合は、さらに順番待ちの実行回数分 |
| playlist への追加 | 通知キューの作成から最大で `user-new-release-notification-delivery-queue` の 1 回の実行周期。通知キューが 25 件を超える場合は、さらに順番待ちの実行回数分 |

すでにフォロー中アーティストが同期済みのユーザーの場合、新しいリリースは 0:00 以降の `artist-releases-sync` でリリース一覧が走査されたときに保存され、その後 `user-new-release-events-sync` と `user-new-release-notification-delivery-queue` の 1 分間隔の実行を経て playlist に追加される。
一方、新しくフォローしたアーティストのリリースは、`followed-artists-sync` がそのフォローを取り込むまで後続のジョブに渡らない。
フォロー中アーティスト同期のキューはユーザーごとに 1 日 1 件しか作成されないため、そのユーザーの当日の同期が完了したあとにフォローしたアーティストは、翌日 0:00 以降に作成されるキューを `followed-artists-sync` が処理するまで取り込まれない。
当日の同期がまだ完了していない場合は、その同期でフォローが取り込まれる。

## daemon 起動直後

daemon 起動時は、有効なすべてのジョブが並列に初回実行される。
初回実行の順序は保証されないため、たとえば `artist-release-sync-queue` が `followed-artists-sync` より先に実行され、まだ同期されていないアーティストのキューは作成されない場合がある。
この場合も、後段のジョブは次回以降の実行で前段が書き込んだデータを処理するため、起動時の実行順序による取りこぼしは発生しない。
