-- Chạy sau khi dừng backend cũ và trước khi khởi động bản mới.
ALTER TABLE IF EXISTS tbl_chapter_chat_message DROP COLUMN IF EXISTS input_tokens;
ALTER TABLE IF EXISTS tbl_chapter_chat_message DROP COLUMN IF EXISTS output_tokens;
