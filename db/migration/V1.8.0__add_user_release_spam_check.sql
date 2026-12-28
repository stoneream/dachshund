-- ユーザーごとに、新着リリースのスパム判定の対象と結果を保存する。
-- 判定前はキューとして使い、判定後は結果を残す。
CREATE TABLE user_release_spam_check (
  id SERIAL PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL COMMENT 'ユーザーID',
  artist_release_id BIGINT UNSIGNED NOT NULL COMMENT 'アーティストリリースID',
  status VARCHAR(255) NOT NULL DEFAULT 'SCHEDULED' COMMENT 'キュー状態(SCHEDULED, PROCESSING, SUCCEEDED, FAILED, BLOCKED, SKIPPED)',
  verdict VARCHAR(255) NULL COMMENT '判定(SPAM, NOT_SPAM, UNKNOWN)。判定していない場合はNULL',
  short_reason VARCHAR(255) NOT NULL DEFAULT '' COMMENT '一覧用の短い理由',
  detail_reason TEXT NULL COMMENT '詳細な理由',
  model_code VARCHAR(255) NOT NULL DEFAULT '' COMMENT '判定に使ったClaudeモデルID',
  input_tokens INT NULL COMMENT '判定の入力トークン数',
  output_tokens INT NULL COMMENT '判定の出力トークン数',
  judged_at DATETIME NULL COMMENT '判定日時',
  next_attempt_at DATETIME NULL COMMENT '次回試行日時',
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
) COMMENT='ユーザー別新着リリースのスパム判定'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE user_release_spam_check
  ADD CONSTRAINT fk_user_release_spam_check_user_id
  FOREIGN KEY (user_id) REFERENCES user (id);

ALTER TABLE user_release_spam_check
  ADD CONSTRAINT fk_user_release_spam_check_artist_release_id
  FOREIGN KEY (artist_release_id) REFERENCES artist_release (id);

CREATE UNIQUE INDEX uq_user_release_spam_check_user_release
  ON user_release_spam_check (user_id, artist_release_id);

CREATE INDEX idx_user_release_spam_check_target
  ON user_release_spam_check (deleted, status, next_attempt_at, locked_until, id);

CREATE INDEX idx_user_release_spam_check_user_judged
  ON user_release_spam_check (user_id, status, judged_at);
