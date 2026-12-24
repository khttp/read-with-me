-- Each account can create up to 9 shared rooms. Rooms joined as a member do not count.
-- Keep this number in sync with RoomRepository.MAX_ROOMS_PER_ACCOUNT in the app and
-- MAX_ROOMS_PER_ACCOUNT in cloudflare/worker/src/metadata.ts, which only format the message.
CREATE OR REPLACE FUNCTION public.enforce_room_limit_per_account()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
    IF (
        SELECT COUNT(*)
        FROM public.reading_rooms
        WHERE created_by = NEW.created_by
    ) >= 9 THEN
        RAISE EXCEPTION 'Room limit reached';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS reading_rooms_limit_per_account ON public.reading_rooms;
CREATE TRIGGER reading_rooms_limit_per_account
    BEFORE INSERT ON public.reading_rooms
    FOR EACH ROW
    EXECUTE FUNCTION public.enforce_room_limit_per_account();
