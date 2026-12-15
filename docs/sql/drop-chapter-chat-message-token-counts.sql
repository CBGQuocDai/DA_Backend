-- Chạy trước khi đổi tên bảng
ALTER TABLE IF EXISTS tbl_chapter_chat_message DROP COLUMN IF EXISTS input_tokens;
ALTER TABLE IF EXISTS tbl_chapter_chat_message DROP COLUMN IF EXISTS output_tokens;
