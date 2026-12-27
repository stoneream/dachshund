-- スパム判定に使う OpenRouter の API キーとモデルを、ユーザーごとに保存する。
-- API キーを削除した場合は、鍵の情報を残さないよう行を物理削除する。
CREATE TABLE user_spam_check_setting (
  id SERIAL PRIMARY KEY,
  user_id BIGINT UNSIGNED NOT NULL COMMENT 'ユーザーID',
  openrouter_api_key_cipher VARBINARY(4096) NOT NULL COMMENT '暗号化OpenRouter APIキー',
  openrouter_api_key_nonce VARBINARY(12) NOT NULL COMMENT 'OpenRouter APIキーNonce',
  openrouter_api_key_tag VARBINARY(16) NOT NULL COMMENT 'OpenRouter APIキー認証タグ',
  encryption_algorithm VARCHAR(255) NOT NULL COMMENT '暗号化方式',
  encryption_key_version VARCHAR(255) NOT NULL COMMENT '暗号化キーバージョン',
  model_code VARCHAR(255) NOT NULL COMMENT 'OpenRouterモデルID',
  created_at DATETIME NOT NULL COMMENT '作成日時',
  updated_at DATETIME NOT NULL COMMENT '更新日時',
  deleted_at DATETIME NULL COMMENT '削除日時',
  created_user VARCHAR(255) NOT NULL COMMENT '作成者',
  updated_user VARCHAR(255) NOT NULL COMMENT '更新者',
  deleted_user VARCHAR(255) NOT NULL DEFAULT '' COMMENT '削除者',
  deleted BIGINT NOT NULL DEFAULT 0 COMMENT '論理削除フラグ(0=有効、1=無効)',
  lock_version BIGINT NOT NULL DEFAULT 0 COMMENT '楽観ロックバージョン'
) COMMENT='ユーザー別スパム判定設定'
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE user_spam_check_setting
  ADD CONSTRAINT fk_user_spam_check_setting_user_id
  FOREIGN KEY (user_id) REFERENCES user (id);

CREATE UNIQUE INDEX uq_user_spam_check_setting_user_id
  ON user_spam_check_setting (user_id);
