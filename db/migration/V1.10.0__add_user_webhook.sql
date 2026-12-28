-- スパム判定の結果をユーザーに知らせる Discord または Slack の webhook を、ユーザーごとに保存する。
-- URL を知っていれば誰でも投稿できるため、URL は暗号化して保存する。
-- webhook を削除した場合は、URL の暗号文を残さないよう行を物理削除する。
CREATE TABLE user_webhook_setting (
  id SERIAL PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL COMMENT 'ユーザーID',
  provider VARCHAR(255) NOT NULL COMMENT '送信先の種類(DISCORD, SLACK)',
  webhook_url_cipher VARBINARY(4096) NOT NULL COMMENT '暗号化webhook URL',
  webhook_url_nonce VARBINARY(12) NOT NULL COMMENT 'webhook URL Nonce',
  webhook_url_tag VARBINARY(16) NOT NULL COMMENT 'webhook URL認証タグ',
  encryption_algorithm VARCHAR(255) NOT NULL COMMENT '暗号化方式',
  encryption_key_version VARCHAR(255) NOT NULL COMMENT '暗号化キーバージョン',
  created_at DATETIME NOT NULL COMMENT '作成日時',
  updated_at DATETIME NOT NULL COMMENT '更新日時',
  deleted_at DATETIME NULL COMMENT '削除日時',
  created_user VARCHAR(255) NOT NULL COMMENT '作成者',
  updated_user VARCHAR(255) NOT NULL COMMENT '更新者',
  deleted_user VARCHAR(255) NOT NULL DEFAULT '' COMMENT '削除者',
  deleted BIGINT NOT NULL DEFAULT 0 COMMENT '論理削除フラグ(0=有効、1=無効)',
  lock_version BIGINT NOT NULL DEFAULT 0 COMMENT '楽観ロックバージョン'
) COMMENT='ユーザー別webhook設定'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE user_webhook_setting
  ADD CONSTRAINT fk_user_webhook_setting_user_id
  FOREIGN KEY (user_id) REFERENCES user (id);

CREATE UNIQUE INDEX uq_user_webhook_setting_user_id
  ON user_webhook_setting (user_id);

-- webhook で送る通知のキュー。本文は送信先の種類によらない平文で保存し、送信の時点で送信先の形式へ整形する。
CREATE TABLE user_webhook_notification_queue (
  id SERIAL PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL COMMENT 'ユーザーID',
  notification_type VARCHAR(255) NOT NULL COMMENT '通知種別(SPAM_CHECK_PENDING, SPAM_CHECK_GAVE_UP, SPAM_CHECK_INVALID_API_KEY, SPAM_CHECK_MODEL_NOT_AVAILABLE)',
  message_text TEXT NOT NULL COMMENT '通知本文',
  dedupe_key VARCHAR(255) NULL COMMENT '重複送信を防ぐキー。同じユーザーで同じ値の通知は1件だけ作成する。不要な場合はNULL',
  status VARCHAR(255) NOT NULL DEFAULT 'SCHEDULED' COMMENT 'キュー状態(SCHEDULED, PROCESSING, SUCCEEDED, FAILED, SKIPPED)',
  next_attempt_at DATETIME NOT NULL COMMENT '次回試行日時',
  attempt_count INT NOT NULL DEFAULT 0 COMMENT '試行回数',
  last_failed_at DATETIME NULL COMMENT '最終失敗日時',
  last_error_type VARCHAR(255) NOT NULL DEFAULT '' COMMENT '最終エラー種別',
  lock_token VARCHAR(255) NOT NULL DEFAULT '' COMMENT '処理ロックトークン',
  locked_until DATETIME NULL COMMENT '処理ロック期限',
  last_attempted_at DATETIME NULL COMMENT '最終試行日時',
  completed_at DATETIME NULL COMMENT '処理完了日時',
  created_at DATETIME NOT NULL COMMENT '作成日時',
  updated_at DATETIME NOT NULL COMMENT '更新日時',
  deleted_at DATETIME NULL COMMENT '削除日時',
  created_user VARCHAR(255) NOT NULL COMMENT '作成者',
  updated_user VARCHAR(255) NOT NULL COMMENT '更新者',
  deleted_user VARCHAR(255) NOT NULL DEFAULT '' COMMENT '削除者',
  deleted BIGINT NOT NULL DEFAULT 0 COMMENT '論理削除フラグ(0=有効、1=無効)',
  lock_version BIGINT NOT NULL DEFAULT 0 COMMENT '楽観ロックバージョン'
) COMMENT='ユーザー別webhook通知キュー'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE user_webhook_notification_queue
  ADD CONSTRAINT fk_user_webhook_notification_queue_user_id
  FOREIGN KEY (user_id) REFERENCES user (id);

CREATE UNIQUE INDEX uq_user_webhook_notification_queue_dedupe
  ON user_webhook_notification_queue (user_id, dedupe_key);

CREATE INDEX idx_user_webhook_notification_queue_target
  ON user_webhook_notification_queue (deleted, status, next_attempt_at, id);
