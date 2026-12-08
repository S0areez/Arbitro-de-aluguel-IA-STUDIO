-- Migration 3, parte B, adaptada para o esquema UUID existente no projeto loueswohgxxhstqjmvgp.
-- Original: supabase/migrations/20261208_apito_integridade.sql (segunda metade)
-- Aplicada em 2026-12-08 via SQL Editor. Resultado: Success. No rows returned.
-- Adaptacao: contractor_id / referee_id (UUID) comparados com auth.uid(), nao auth.uid()::text.
BEGIN;

CREATE TABLE IF NOT EXISTS public.match_messages (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  match_id TEXT NOT NULL,
  sender_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  body TEXT NOT NULL CHECK (char_length(body) BETWEEN 1 AND 2000),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.match_messages ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS match_messages_participant_read ON public.match_messages;
CREATE POLICY match_messages_participant_read ON public.match_messages
FOR SELECT TO authenticated
USING (
  EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = match_messages.match_id
      AND (m.contractor_id = auth.uid() OR m.referee_id = auth.uid())
  )
);
DROP POLICY IF EXISTS match_messages_participant_insert ON public.match_messages;
CREATE POLICY match_messages_participant_insert ON public.match_messages
FOR INSERT TO authenticated
WITH CHECK (
  sender_id = auth.uid()
  AND EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = match_messages.match_id
      AND (m.contractor_id = auth.uid() OR m.referee_id = auth.uid())
      AND m.status IN ('aceita', 'em_andamento', 'finalizada')
  )
);
REVOKE ALL ON TABLE public.match_messages FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.match_messages TO authenticated;
GRANT INSERT (match_id, sender_id, body) ON TABLE public.match_messages TO authenticated;
CREATE INDEX IF NOT EXISTS idx_match_messages_match_created ON public.match_messages (match_id, created_at);

CREATE OR REPLACE FUNCTION public.apito_reservar_criacao_cobranca(p_match_id TEXT)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $reserve$
DECLARE
  v_reserved BOOLEAN := FALSE;
BEGIN
  IF COALESCE(auth.jwt() ->> 'role', '') <> 'service_role' THEN
    RAISE EXCEPTION 'SERVICE_ROLE_REQUIRED';
  END IF;
  UPDATE public.matches
  SET abacate_status = 'CREATING',
      abacate_creation_started_at = NOW()
  WHERE id::text = p_match_id
    AND status IN ('awaiting_payment', 'pendente')
    AND abacate_billing_id IS NULL
    AND COALESCE(abacate_status, '') IN ('', 'ERROR')
  RETURNING TRUE INTO v_reserved;
  RETURN COALESCE(v_reserved, FALSE);
END;
$reserve$;
REVOKE ALL ON FUNCTION public.apito_reservar_criacao_cobranca(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.apito_reservar_criacao_cobranca(TEXT) TO service_role;

CREATE TABLE IF NOT EXISTS public.match_events (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  match_id TEXT NOT NULL,
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  type TEXT NOT NULL,
  minute INTEGER NOT NULL CHECK (minute >= 0),
  description TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.match_events ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS match_events_participant_read ON public.match_events;
CREATE POLICY match_events_participant_read ON public.match_events
FOR SELECT TO authenticated
USING (
  EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = match_events.match_id
      AND (m.contractor_id = auth.uid() OR m.referee_id = auth.uid())
  )
);
DROP POLICY IF EXISTS match_events_referee_insert ON public.match_events;
CREATE POLICY match_events_referee_insert ON public.match_events
FOR INSERT TO authenticated
WITH CHECK (
  user_id::text = auth.uid()::text
  AND EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = match_events.match_id
      AND m.referee_id = auth.uid()
      AND m.status IN ('aceita', 'em_andamento')
  )
);

CREATE INDEX IF NOT EXISTS idx_matches_contractor_id ON public.matches (contractor_id);
CREATE INDEX IF NOT EXISTS idx_matches_referee_id ON public.matches (referee_id);
CREATE INDEX IF NOT EXISTS idx_matches_status ON public.matches (status);
CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_abacate_billing_id ON public.matches (abacate_billing_id) WHERE abacate_billing_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_match_events_match_id_created_at ON public.match_events (match_id, created_at);
REVOKE ALL ON TABLE public.match_events FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.match_events TO authenticated;
GRANT INSERT (match_id, user_id, type, minute, description) ON TABLE public.match_events TO authenticated;

COMMIT;
