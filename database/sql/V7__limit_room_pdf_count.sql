CREATE OR REPLACE FUNCTION public.reserve_r2_upload(
    p_room_id UUID,
    p_user_id UUID,
    p_object_key TEXT,
    p_title TEXT,
    p_expected_bytes BIGINT
)
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    reservation_id UUID;
    reserved_bytes BIGINT;
    room_pdf_count BIGINT;
BEGIN
    IF p_expected_bytes <= 0 OR p_expected_bytes > 8000000000 THEN
        RAISE EXCEPTION 'Invalid file size';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM public.room_members
        WHERE room_id = p_room_id AND user_id = p_user_id
    ) THEN
        RAISE EXCEPTION 'Room membership required';
    END IF;

    DELETE FROM public.r2_upload_reservations
    WHERE expires_at <= now();

    PERFORM 1
    FROM public.r2_storage_usage
    WHERE singleton = TRUE
    FOR UPDATE;

    SELECT
        (SELECT COUNT(*) FROM public.room_books WHERE room_id = p_room_id)
        + (SELECT COUNT(*)
           FROM public.r2_upload_reservations
           WHERE room_id = p_room_id AND expires_at > now())
    INTO room_pdf_count;

    IF room_pdf_count >= 3 THEN
        RAISE EXCEPTION 'Room PDF limit reached';
    END IF;

    SELECT COALESCE(SUM(expected_bytes), 0)
    INTO reserved_bytes
    FROM public.r2_upload_reservations
    WHERE expires_at > now();

    IF (SELECT used_bytes FROM public.r2_storage_usage WHERE singleton = TRUE)
       + reserved_bytes + p_expected_bytes > 8000000000 THEN
        RAISE EXCEPTION 'Shared PDF storage is full';
    END IF;

    INSERT INTO public.r2_upload_reservations (
        room_id, user_id, object_key, title, expected_bytes
    )
    VALUES (p_room_id, p_user_id, p_object_key, trim(p_title), p_expected_bytes)
    RETURNING id INTO reservation_id;

    RETURN reservation_id;
END;
$$;
