-- Đồi trường của rate từ Double -> Integer
ALTER TABLE IF EXISTS tbl_review
ALTER COLUMN rate TYPE integer USING ROUND(rate)::integer;
