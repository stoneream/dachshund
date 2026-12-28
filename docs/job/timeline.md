---
title: ジョブのタイムライン
---

## 概要

新着リリースがユーザーの playlist に追加されるまでに、どのジョブがどの順番で、どれくらいの間隔で動くかをまとめる。
各ジョブの処理内容は個別のドキュメント、共通の実行方式は [README](README.md) を参照する。
図中の間隔は `daemon/src/main/resources/application.conf` の既定値である。

## 流れ

各ジョブは、DB から処理対象を取得して処理し、設定された間隔だけ待つ、というループを繰り返す。

```mermaid
flowchart LR
    boot([daemon 起動]) --> run["ジョブが DB から処理対象を取得して処理する"]
    run --> wait["ジョブが設定された間隔だけ待つ"]
    wait --> run
```

各ジョブは他のジョブを直接呼び出さない。
前段のジョブが DB に書き込んだデータを、後段のジョブが自分の次回実行時に取得する。
そのため、データが後段のジョブへ渡るたびに、最大で後段のジョブの実行間隔（図中の `↻`）分の待ちが生じる。

```mermaid
flowchart TD
    day([日本時間 0:00 に日付が変わる])
    FQ["followed-artists-sync-queue<br/>フォロー中アーティスト同期のキューを作成<br/>↻ 1m"]
    FS["followed-artists-sync<br/>Spotify からフォロー中アーティストを取得<br/>↻ 1h"]
    AQ["artist-release-sync-queue<br/>リリース同期のキューを作成<br/>↻ 1m"]
    AS["artist-releases-sync<br/>Spotify からリリースを取得<br/>↻ 1m"]
    EV["user-new-release-events-sync<br/>ユーザーごとの新着リリースを作成<br/>↻ 1m"]
    ND["user-new-release-notification-delivery-queue<br/>新着リリースをユーザーの playlist に追加<br/>↻ 1m"]
    SC["user-release-spam-check<br/>新着リリースをスパム判定<br/>↻ 1m"]
    WH["user-webhook-notification-delivery<br/>判定結果を webhook で通知<br/>↻ 1m"]

    day -.->|当日分のキューを作成| FQ
    day -.->|当日分のキューを作成| AQ
    FQ -->|キュー| FS
    FS -->|新しくフォローしたアーティスト| AQ
    AQ -->|キュー| AS
    AS -->|リリース| EV
    EV -->|通知キュー| ND
    AS -->|リリース| SC
    SC -.->|判定結果| EV
    SC -->|通知キュー| WH
```

`followed-artists-sync-queue` と `artist-release-sync-queue` は、日本時間 0:00 に日付が変わると当日分のキューを作成する。
そのため、フォロー中アーティストの同期とアーティストのリリースの同期は、それぞれ 1 日 1 回行われる。

ユーザーがすでにフォローしているアーティストについては、`artist-release-sync-queue` から `user-new-release-notification-delivery-queue` までの 4 つのジョブが、リリースを取得して playlist に追加する。
これらのジョブは 1 分間隔で実行され、0:00 以降に順に処理を進める。

ユーザーが新しくフォローしたアーティストについては、1 時間間隔の `followed-artists-sync` がフォローを取り込んだあとで、後続のジョブがリリースを取得する。
そのため、すでにフォローしているアーティストより、リリースが playlist に追加されるまでに時間がかかる。

`user-release-spam-check` は、スパム判定を有効にしたユーザーの新着リリースを判定する。
スパム判定を有効にしたユーザーについては、`user-new-release-events-sync` が判定を最大 24 時間待ち、`UNKNOWN` と判定したリリースは保留し、`SPAM` と判定したリリースは除外する。
そのため、判定が有効なユーザーでは、playlist に追加されるまでの時間が判定の分だけ延びる。

## 補足

Spotify API が rate limit を返した場合、`followed-artists-sync`、`artist-releases-sync`、`user-new-release-notification-delivery-queue` は未処理のキューを次回以降の実行に回す。
詳細は [Spotify Web API のリクエスト制御](<../blog/Spotify Web API のリクエスト制御.md>) を参照する。
