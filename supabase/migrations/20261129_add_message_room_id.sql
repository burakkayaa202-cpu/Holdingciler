-- Holdingciler: room-scoped messages migration
-- Run this once in Supabase SQL Editor before using the room-aware app build.
BEGIN;
ALTER TABLE public.messages ADD COLUMN IF NOT EXISTS room_id text;
UPDATE public.messages SET room_id = 'room:general' WHERE room_id IS NULL;
ALTER TABLE public.messages ALTER COLUMN room_id SET DEFAULT 'room:general';
ALTER TABLE public.messages ALTER COLUMN room_id SET NOT NULL;
CREATE INDEX IF NOT EXISTS messages_room_created_at_idx
  ON public.messages (room_id, created_at DESC);
COMMIT;
