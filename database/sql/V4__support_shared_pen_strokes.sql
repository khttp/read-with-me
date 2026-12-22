ALTER TABLE public.shared_highlights
    ADD COLUMN IF NOT EXISTS stroke_type TEXT NOT NULL DEFAULT 'highlighter';

ALTER TABLE public.shared_highlights
    DROP CONSTRAINT IF EXISTS shared_highlights_stroke_width_ratio_check;

ALTER TABLE public.shared_highlights
    ADD CONSTRAINT shared_highlights_stroke_width_ratio_check
        CHECK (stroke_width_ratio BETWEEN 0.002 AND 0.05);

ALTER TABLE public.shared_highlights
    DROP CONSTRAINT IF EXISTS shared_highlights_stroke_type_check;

ALTER TABLE public.shared_highlights
    ADD CONSTRAINT shared_highlights_stroke_type_check
        CHECK (stroke_type IN ('pen', 'highlighter'));
