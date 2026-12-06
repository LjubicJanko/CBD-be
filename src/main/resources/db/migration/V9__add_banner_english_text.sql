-- Optional English versions of a banner's title and text, shown to English-language
-- visitors; the frontend falls back to the Serbian title/text when these are NULL.
-- Nullable, no backfill: existing banners keep NULL in both.

ALTER TABLE banner
    ADD COLUMN title_en VARCHAR(255) NULL,
    ADD COLUMN text_en VARCHAR(1000) NULL;
