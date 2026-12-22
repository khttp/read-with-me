ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS username TEXT;

UPDATE public.profiles
SET username = 'reader_' || substr(replace(id::text, '-', ''), 1, 12)
WHERE username IS NULL OR trim(username) = '';

ALTER TABLE public.profiles
    ALTER COLUMN username SET NOT NULL;

ALTER TABLE public.profiles
    DROP CONSTRAINT IF EXISTS profiles_username_format_check;

ALTER TABLE public.profiles
    ADD CONSTRAINT profiles_username_format_check
        CHECK (username ~ '^[a-zA-Z0-9_]{3,24}$');

CREATE UNIQUE INDEX IF NOT EXISTS profiles_username_lower_unique
    ON public.profiles (lower(username));

CREATE TABLE IF NOT EXISTS public.room_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES public.reading_rooms (id) ON DELETE CASCADE,
    inviter_id UUID NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    invitee_id UUID REFERENCES auth.users (id) ON DELETE CASCADE,
    request_type TEXT NOT NULL CHECK (request_type IN ('username_invite', 'code_request')),
    status TEXT NOT NULL DEFAULT 'pending'
        CHECK (status IN ('pending', 'accepted', 'declined', 'cancelled')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    responded_at TIMESTAMPTZ,
    CHECK (
        (request_type = 'username_invite' AND invitee_id IS NOT NULL)
        OR (request_type = 'code_request' AND invitee_id IS NULL)
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS room_invitations_pending_username_unique
    ON public.room_invitations (room_id, invitee_id)
    WHERE status = 'pending' AND request_type = 'username_invite';

CREATE UNIQUE INDEX IF NOT EXISTS room_invitations_pending_code_request_unique
    ON public.room_invitations (room_id, inviter_id)
    WHERE status = 'pending' AND request_type = 'code_request';

CREATE INDEX IF NOT EXISTS room_invitations_invitee_pending_idx
    ON public.room_invitations (invitee_id, created_at DESC)
    WHERE status = 'pending' AND request_type = 'username_invite';

ALTER TABLE public.room_invitations ENABLE ROW LEVEL SECURITY;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.room_invitations TO service_role;
REVOKE ALL ON public.room_invitations FROM anon, authenticated;

CREATE OR REPLACE FUNCTION public.is_room_member(p_room_id UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.room_members
        WHERE room_id = p_room_id
          AND user_id = (SELECT auth.uid())
    );
$$;

REVOKE ALL ON FUNCTION public.is_room_member(UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.is_room_member(UUID) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.respond_room_invitation(
    p_invitation_id UUID,
    p_user_id UUID,
    p_action TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    invitation public.room_invitations;
    target_user_id UUID;
BEGIN
    IF p_action NOT IN ('accepted', 'declined') THEN
        RAISE EXCEPTION 'Invalid invitation action';
    END IF;

    SELECT *
    INTO invitation
    FROM public.room_invitations
    WHERE id = p_invitation_id AND status = 'pending'
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Invitation is no longer pending';
    END IF;

    IF invitation.request_type = 'username_invite' THEN
        IF invitation.invitee_id IS DISTINCT FROM p_user_id THEN
            RAISE EXCEPTION 'Only the invited user can respond';
        END IF;
        target_user_id := p_user_id;
    ELSE
        IF NOT EXISTS (
            SELECT 1
            FROM public.room_members
            WHERE room_id = invitation.room_id
              AND user_id = p_user_id
              AND role = 'owner'
        ) THEN
            RAISE EXCEPTION 'Only room owners can approve join requests';
        END IF;
        target_user_id := invitation.inviter_id;
    END IF;

    IF p_action = 'accepted' THEN
        INSERT INTO public.room_members (room_id, user_id, role)
        VALUES (invitation.room_id, target_user_id, 'member')
        ON CONFLICT (room_id, user_id) DO NOTHING;
    END IF;

    UPDATE public.room_invitations
    SET status = p_action, responded_at = now()
    WHERE id = invitation.id;
END;
$$;

REVOKE ALL ON FUNCTION public.respond_room_invitation(UUID, UUID, TEXT)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.respond_room_invitation(UUID, UUID, TEXT) TO service_role;

ALTER TABLE public.room_members ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS room_members_select_self ON public.room_members;
DROP POLICY IF EXISTS room_members_select_member ON public.room_members;
CREATE POLICY room_members_select_member
    ON public.room_members
    FOR SELECT
    TO authenticated
    USING (public.is_room_member(room_id));

REVOKE ALL ON FUNCTION public.join_reading_room(TEXT)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.join_reading_room(TEXT) TO service_role;
