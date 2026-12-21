-- Cloud metadata lives in Supabase; the PDF bytes live in a private R2 bucket.
CREATE TABLE IF NOT EXISTS public.reading_rooms (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_code TEXT NOT NULL UNIQUE DEFAULT (
        upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 4))
        || '-'
        || upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 4))
    ),
    name TEXT NOT NULL CHECK (char_length(trim(name)) BETWEEN 1 AND 80),
    created_by UUID NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (room_code ~ '^[A-Z0-9]{4}-[A-Z0-9]{4}$')
);

CREATE TABLE IF NOT EXISTS public.room_members (
    room_id UUID NOT NULL REFERENCES public.reading_rooms (id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    role TEXT NOT NULL DEFAULT 'member' CHECK (role IN ('owner', 'member')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (room_id, user_id)
);

CREATE INDEX IF NOT EXISTS room_members_user_id_idx
    ON public.room_members (user_id, joined_at DESC);

CREATE TABLE IF NOT EXISTS public.room_books (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES public.reading_rooms (id) ON DELETE CASCADE,
    title TEXT NOT NULL CHECK (char_length(trim(title)) BETWEEN 1 AND 240),
    object_key TEXT NOT NULL UNIQUE,
    file_size_bytes BIGINT NOT NULL CHECK (file_size_bytes > 0),
    uploaded_by UUID NOT NULL REFERENCES auth.users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS room_books_room_created_idx
    ON public.room_books (room_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.r2_storage_usage (
    singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    used_bytes BIGINT NOT NULL DEFAULT 0 CHECK (used_bytes >= 0)
);

INSERT INTO public.r2_storage_usage (singleton, used_bytes)
VALUES (TRUE, 0)
ON CONFLICT (singleton) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.r2_upload_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES public.reading_rooms (id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    object_key TEXT NOT NULL UNIQUE,
    title TEXT NOT NULL CHECK (char_length(trim(title)) BETWEEN 1 AND 240),
    expected_bytes BIGINT NOT NULL CHECK (expected_bytes > 0),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT now() + INTERVAL '30 minutes'
);

ALTER TABLE public.reading_rooms ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.room_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.room_books ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.r2_storage_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.r2_upload_reservations ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE, DELETE ON public.reading_rooms TO authenticated;
GRANT SELECT ON public.room_members TO authenticated;
GRANT SELECT ON public.room_books TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.reading_rooms TO service_role;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.room_members TO service_role;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.room_books TO service_role;
GRANT ALL ON public.r2_storage_usage TO service_role;
GRANT ALL ON public.r2_upload_reservations TO service_role;
REVOKE ALL ON public.r2_storage_usage FROM anon, authenticated;
REVOKE ALL ON public.r2_upload_reservations FROM anon, authenticated;

DROP POLICY IF EXISTS reading_rooms_select_member ON public.reading_rooms;
CREATE POLICY reading_rooms_select_member
    ON public.reading_rooms
    FOR SELECT
    TO authenticated
    USING (
        EXISTS (
            SELECT 1
            FROM public.room_members
            WHERE room_members.room_id = reading_rooms.id
              AND room_members.user_id = (SELECT auth.uid())
        )
    );

DROP POLICY IF EXISTS reading_rooms_insert_owner ON public.reading_rooms;
CREATE POLICY reading_rooms_insert_owner
    ON public.reading_rooms
    FOR INSERT
    TO authenticated
    WITH CHECK (created_by = (SELECT auth.uid()));

DROP POLICY IF EXISTS reading_rooms_update_owner ON public.reading_rooms;
CREATE POLICY reading_rooms_update_owner
    ON public.reading_rooms
    FOR UPDATE
    TO authenticated
    USING (created_by = (SELECT auth.uid()))
    WITH CHECK (created_by = (SELECT auth.uid()));

DROP POLICY IF EXISTS reading_rooms_delete_owner ON public.reading_rooms;
CREATE POLICY reading_rooms_delete_owner
    ON public.reading_rooms
    FOR DELETE
    TO authenticated
    USING (created_by = (SELECT auth.uid()));

DROP POLICY IF EXISTS room_members_select_self ON public.room_members;
CREATE POLICY room_members_select_self
    ON public.room_members
    FOR SELECT
    TO authenticated
    USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS room_books_select_member ON public.room_books;
CREATE POLICY room_books_select_member
    ON public.room_books
    FOR SELECT
    TO authenticated
    USING (
        EXISTS (
            SELECT 1
            FROM public.room_members
            WHERE room_members.room_id = room_books.room_id
              AND room_members.user_id = (SELECT auth.uid())
        )
    );

CREATE OR REPLACE FUNCTION public.add_room_creator_as_owner()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
    INSERT INTO public.room_members (room_id, user_id, role)
    VALUES (NEW.id, NEW.created_by, 'owner');
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS reading_rooms_add_owner ON public.reading_rooms;
CREATE TRIGGER reading_rooms_add_owner
    AFTER INSERT ON public.reading_rooms
    FOR EACH ROW
    EXECUTE FUNCTION public.add_room_creator_as_owner();

CREATE OR REPLACE FUNCTION public.join_reading_room(p_room_code TEXT)
RETURNS SETOF public.reading_rooms
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    target_room public.reading_rooms;
    joining_user UUID := auth.uid();
BEGIN
    IF joining_user IS NULL THEN
        RAISE EXCEPTION 'Sign in to join a room';
    END IF;

    SELECT *
    INTO target_room
    FROM public.reading_rooms
    WHERE room_code = upper(trim(p_room_code));

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Room code not found';
    END IF;

    INSERT INTO public.room_members (room_id, user_id)
    VALUES (target_room.id, joining_user)
    ON CONFLICT (room_id, user_id) DO NOTHING;

    RETURN NEXT target_room;
END;
$$;

REVOKE ALL ON FUNCTION public.join_reading_room(TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.join_reading_room(TEXT) TO authenticated;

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

CREATE OR REPLACE FUNCTION public.complete_r2_upload(
    p_reservation_id UUID,
    p_actual_bytes BIGINT
)
RETURNS public.room_books
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    reservation public.r2_upload_reservations;
    inserted_book public.room_books;
BEGIN
    PERFORM 1
    FROM public.r2_storage_usage
    WHERE singleton = TRUE
    FOR UPDATE;

    SELECT *
    INTO reservation
    FROM public.r2_upload_reservations
    WHERE id = p_reservation_id
      AND expires_at > now()
    FOR UPDATE;

    IF NOT FOUND OR reservation.expected_bytes != p_actual_bytes THEN
        RAISE EXCEPTION 'Upload reservation is invalid or file size does not match';
    END IF;

    INSERT INTO public.room_books (
        room_id, title, object_key, file_size_bytes, uploaded_by
    )
    VALUES (
        reservation.room_id,
        reservation.title,
        reservation.object_key,
        p_actual_bytes,
        reservation.user_id
    )
    RETURNING * INTO inserted_book;

    UPDATE public.r2_storage_usage
    SET used_bytes = used_bytes + p_actual_bytes
    WHERE singleton = TRUE;

    DELETE FROM public.r2_upload_reservations
    WHERE id = p_reservation_id;

    RETURN inserted_book;
END;
$$;

CREATE OR REPLACE FUNCTION public.cancel_r2_upload(p_reservation_id UUID)
RETURNS VOID
LANGUAGE sql
SECURITY DEFINER
SET search_path = ''
AS $$
    DELETE FROM public.r2_upload_reservations
    WHERE id = p_reservation_id;
$$;

CREATE OR REPLACE FUNCTION public.delete_r2_book(p_book_id UUID)
RETURNS TEXT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    deleted_key TEXT;
    deleted_size BIGINT;
BEGIN
    DELETE FROM public.room_books
    WHERE id = p_book_id
    RETURNING object_key, file_size_bytes INTO deleted_key, deleted_size;

    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    UPDATE public.r2_storage_usage
    SET used_bytes = GREATEST(0, used_bytes - deleted_size)
    WHERE singleton = TRUE;

    RETURN deleted_key;
END;
$$;

CREATE OR REPLACE FUNCTION public.delete_r2_room_books(p_room_id UUID)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    deleted_bytes BIGINT;
BEGIN
    PERFORM 1
    FROM public.r2_storage_usage
    WHERE singleton = TRUE
    FOR UPDATE;

    SELECT COALESCE(SUM(file_size_bytes), 0)
    INTO deleted_bytes
    FROM public.room_books
    WHERE room_id = p_room_id;

    DELETE FROM public.room_books
    WHERE room_id = p_room_id;

    UPDATE public.r2_storage_usage
    SET used_bytes = GREATEST(0, used_bytes - deleted_bytes)
    WHERE singleton = TRUE;
END;
$$;

REVOKE ALL ON FUNCTION public.reserve_r2_upload(UUID, UUID, TEXT, TEXT, BIGINT)
    FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.complete_r2_upload(UUID, BIGINT)
    FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.cancel_r2_upload(UUID)
    FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.delete_r2_book(UUID)
    FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.delete_r2_room_books(UUID)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.reserve_r2_upload(UUID, UUID, TEXT, TEXT, BIGINT)
    TO service_role;
GRANT EXECUTE ON FUNCTION public.complete_r2_upload(UUID, BIGINT) TO service_role;
GRANT EXECUTE ON FUNCTION public.cancel_r2_upload(UUID) TO service_role;
GRANT EXECUTE ON FUNCTION public.delete_r2_book(UUID) TO service_role;
GRANT EXECUTE ON FUNCTION public.delete_r2_room_books(UUID) TO service_role;
