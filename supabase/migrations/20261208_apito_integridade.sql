BEGIN;

-- Canonical schema used by the Android app, the billing Edge Function and the webhook.
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS contractor_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS contractor_name TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS price NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'awaiting_payment';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS referee_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS location TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS address TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS modality TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS date TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS duration NUMERIC(8,2) DEFAULT 1;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS level TEXT DEFAULT 'Amador';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS contractor_checkin BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS referee_checkin BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_billing_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_billing_url TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_status TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_creation_started_at TIMESTAMPTZ;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS pix_br_code TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS pix_br_code_base64 TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS billing_expires_at TIMESTAMPTZ;

-- Migrate legacy field values without removing the old columns (rollback-safe).
DO $legacy$
BEGIN
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'organizer_id'
  ) THEN
    EXECUTE 'UPDATE public.matches SET contractor_id = organizer_id::text WHERE contractor_id IS NULL AND organizer_id IS NOT NULL';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'category'
  ) THEN
    EXECUTE 'UPDATE public.matches SET modality = category::text WHERE modality IS NULL AND category IS NOT NULL';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'match_date'
  ) THEN
    EXECUTE 'UPDATE public.matches SET date = match_date::text WHERE date IS NULL AND match_date IS NOT NULL';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'billing_id'
  ) THEN
    EXECUTE 'UPDATE public.matches SET abacate_billing_id = billing_id::text WHERE abacate_billing_id IS NULL AND billing_id IS NOT NULL';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'billing_status'
  ) THEN
    EXECUTE 'UPDATE public.matches SET abacate_status = billing_status::text WHERE abacate_status IS NULL AND billing_status IS NOT NULL';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'matches' AND column_name = 'billing_url'
  ) THEN
    EXECUTE 'UPDATE public.matches SET abacate_billing_url = billing_url::text WHERE abacate_billing_url IS NULL AND billing_url IS NOT NULL';
  END IF;
END;
$legacy$;

-- Ensure Auth signups become visible profiles instead of local-only profiles.
CREATE TABLE IF NOT EXISTS public.profiles (
  id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  full_name TEXT NOT NULL DEFAULT '',
  avatar_url TEXT,
  role TEXT,
  user_type TEXT,
  city TEXT,
  phone TEXT,
  bio TEXT,
  rating NUMERIC(4,2) NOT NULL DEFAULT 0,
  matches_completed INTEGER NOT NULL DEFAULT 0,
  modalities TEXT NOT NULL DEFAULT '',
  equipment TEXT NOT NULL DEFAULT '',
  hourly_rate NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (hourly_rate >= 0 AND hourly_rate <= 10000),
  level TEXT NOT NULL DEFAULT 'bronze',
  availability TEXT NOT NULL DEFAULT '',
  certifications TEXT NOT NULL DEFAULT '',
  contractor_type TEXT NOT NULL DEFAULT 'Amador',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS full_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS avatar_url TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS role TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS user_type TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS city TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS phone TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS bio TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS rating NUMERIC(4,2) NOT NULL DEFAULT 0;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS matches_completed INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS modalities TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS equipment TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS hourly_rate NUMERIC(10,2) NOT NULL DEFAULT 0;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS level TEXT NOT NULL DEFAULT 'bronze';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS availability TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS certifications TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS contractor_type TEXT NOT NULL DEFAULT 'Amador';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE OR REPLACE FUNCTION public.apito_create_profile_for_auth_user()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $profile_trigger$
DECLARE
  v_requested_role TEXT := COALESCE(NEW.raw_user_meta_data ->> 'role', NEW.raw_user_meta_data ->> 'user_type', 'arbitro');
  v_role TEXT := CASE WHEN v_requested_role IN ('organizer', 'contratante', 'contractor') THEN 'organizer' ELSE 'arbitro' END;
BEGIN
  INSERT INTO public.profiles (id, full_name, role, user_type, phone, city, bio)
  VALUES (
    NEW.id,
    COALESCE(NEW.raw_user_meta_data ->> 'full_name', ''),
    v_role,
    v_role,
    NEW.raw_user_meta_data ->> 'phone',
    NEW.raw_user_meta_data ->> 'city',
    ''
  )
  ON CONFLICT (id) DO NOTHING;
  RETURN NEW;
END;
$profile_trigger$;

DROP TRIGGER IF EXISTS apito_auth_user_profile_trigger ON auth.users;
CREATE TRIGGER apito_auth_user_profile_trigger
AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.apito_create_profile_for_auth_user();

-- Backfill para contas Auth que já existiam antes da instalação desta migration.
INSERT INTO public.profiles (id, full_name, role, user_type, phone, city, bio)
SELECT
  u.id,
  COALESCE(u.raw_user_meta_data ->> 'full_name', ''),
  CASE
    WHEN COALESCE(u.raw_user_meta_data ->> 'role', u.raw_user_meta_data ->> 'user_type', '')
      IN ('organizer', 'contratante', 'contractor') THEN 'organizer'
    ELSE 'arbitro'
  END,
  CASE
    WHEN COALESCE(u.raw_user_meta_data ->> 'role', u.raw_user_meta_data ->> 'user_type', '')
      IN ('organizer', 'contratante', 'contractor') THEN 'organizer'
    ELSE 'arbitro'
  END,
  u.raw_user_meta_data ->> 'phone',
  u.raw_user_meta_data ->> 'city',
  ''
FROM auth.users u
ON CONFLICT (id) DO NOTHING;

ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS profiles_read_authenticated ON public.profiles;
CREATE POLICY profiles_read_authenticated ON public.profiles
FOR SELECT TO authenticated USING (TRUE);
DROP POLICY IF EXISTS profiles_update_self ON public.profiles;
CREATE POLICY profiles_update_self ON public.profiles
FOR UPDATE TO authenticated
USING (id::text = auth.uid()::text)
WITH CHECK (id::text = auth.uid()::text);

-- Phone numbers and role fields are not exposed by the public referee directory.
REVOKE ALL ON TABLE public.profiles FROM PUBLIC, anon, authenticated;
GRANT SELECT (id, full_name, avatar_url, role, user_type, city, bio, rating, matches_completed, modalities, equipment, hourly_rate, level, availability, certifications, contractor_type, updated_at)
ON TABLE public.profiles TO authenticated;
GRANT UPDATE (full_name, avatar_url, phone, city, bio, modalities, equipment, hourly_rate, availability, contractor_type)
ON TABLE public.profiles TO authenticated;

CREATE OR REPLACE FUNCTION public.apito_guard_profile_update()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $profile_guard$
BEGIN
  IF COALESCE(auth.jwt() ->> 'role', '') = 'service_role' THEN
    RETURN NEW;
  END IF;
  IF OLD.id IS DISTINCT FROM NEW.id
     OR OLD.role IS DISTINCT FROM NEW.role
     OR OLD.user_type IS DISTINCT FROM NEW.user_type
     OR OLD.rating IS DISTINCT FROM NEW.rating
     OR OLD.matches_completed IS DISTINCT FROM NEW.matches_completed THEN
    RAISE EXCEPTION 'Identidade, papel e métricas de confiança só podem ser alterados pelo servidor.';
  END IF;
  NEW.updated_at := NOW();
  RETURN NEW;
END;
$profile_guard$;
DROP TRIGGER IF EXISTS apito_profile_update_guard ON public.profiles;
CREATE TRIGGER apito_profile_update_guard
BEFORE UPDATE ON public.profiles
FOR EACH ROW EXECUTE FUNCTION public.apito_guard_profile_update();

-- Public/open matches are discoverable; private matches are limited to their participants.
ALTER TABLE public.matches ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Qualquer usuário autenticado pode ler partidas" ON public.matches;
DROP POLICY IF EXISTS matches_participant_or_open_read ON public.matches;
CREATE POLICY matches_participant_or_open_read ON public.matches
FOR SELECT TO authenticated
USING (
  (
    status = 'aberta'
    AND EXISTS (
      SELECT 1 FROM public.profiles p
      WHERE p.id::text = auth.uid()::text
        AND p.role IN ('arbitro', 'referee')
    )
  )
  OR contractor_id = auth.uid()::text
  OR referee_id = auth.uid()::text
);
DROP POLICY IF EXISTS "Contratante pode criar partida" ON public.matches;
DROP POLICY IF EXISTS matches_contractor_insert ON public.matches;
CREATE POLICY matches_contractor_insert ON public.matches
FOR INSERT TO authenticated
WITH CHECK (
  contractor_id = auth.uid()::text
  AND EXISTS (
    SELECT 1 FROM public.profiles p
    WHERE p.id::text = auth.uid()::text
      AND p.role IN ('organizer', 'contratante', 'contractor')
  )
  AND referee_id IS NULL
  AND status IN ('awaiting_payment', 'pendente')
  AND price >= 1
);
DROP POLICY IF EXISTS matches_participant_update ON public.matches;
CREATE POLICY matches_participant_update ON public.matches
FOR UPDATE TO authenticated
USING (contractor_id = auth.uid()::text OR referee_id = auth.uid()::text)
WITH CHECK (contractor_id = auth.uid()::text OR referee_id = auth.uid()::text);

-- Permissões por coluna: clientes não podem alterar preço, titular, status financeiro,
-- billing ID, cobrança PIX ou atribuir um árbitro diretamente.
REVOKE ALL ON TABLE public.matches FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.matches TO authenticated;
GRANT INSERT (id, contractor_id, contractor_name, location, address, modality, price, status, duration, date, level)
ON TABLE public.matches TO authenticated;
GRANT UPDATE (status, contractor_checkin, referee_checkin)
ON TABLE public.matches TO authenticated;

CREATE OR REPLACE FUNCTION public.apito_guard_match_update()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $guard$
DECLARE
  v_uid TEXT := auth.uid()::text;
  v_accepting_referee BOOLEAN := COALESCE(current_setting('apito.accepting_referee', TRUE), '') = '1';
BEGIN
  -- SECURITY DEFINER executa como proprietário da função; current_user='postgres'
  -- não é prova de que a chamada veio do servidor. Só o claim service_role bypassa.
  IF COALESCE(auth.jwt() ->> 'role', '') = 'service_role' THEN
    RETURN NEW;
  END IF;

  -- Bloqueia qualquer coluna não explicitamente liberada, inclusive colunas que
  -- venham a ser adicionadas em migrações futuras. referee_id é validado abaixo.
  IF (to_jsonb(OLD) - ARRAY['status', 'contractor_checkin', 'referee_checkin', 'referee_id'])
     IS DISTINCT FROM
     (to_jsonb(NEW) - ARRAY['status', 'contractor_checkin', 'referee_checkin', 'referee_id']) THEN
    RAISE EXCEPTION 'Dados da contratação e campos financeiros são somente leitura para participantes.';
  END IF;

  IF OLD.referee_id IS DISTINCT FROM NEW.referee_id AND NOT v_accepting_referee THEN
    RAISE EXCEPTION 'A atribuição do árbitro deve ocorrer pela função transacional de aceite.';
  END IF;
  IF v_accepting_referee THEN
    IF OLD.status <> 'aberta' OR OLD.referee_id IS NOT NULL
       OR NEW.referee_id IS DISTINCT FROM v_uid
       OR NEW.status <> 'aceita'
       OR OLD.contractor_checkin IS DISTINCT FROM NEW.contractor_checkin
       OR OLD.referee_checkin IS DISTINCT FROM NEW.referee_checkin THEN
      RAISE EXCEPTION 'Aceite de partida inválido.';
    END IF;
    RETURN NEW;
  END IF;

  IF OLD.contractor_checkin IS DISTINCT FROM NEW.contractor_checkin THEN
    IF OLD.contractor_id IS DISTINCT FROM v_uid
       OR OLD.contractor_checkin IS TRUE
       OR NEW.contractor_checkin IS NOT TRUE
       OR OLD.status NOT IN ('aceita', 'em_andamento') THEN
      RAISE EXCEPTION 'Check-in do contratante inválido.';
    END IF;
  END IF;

  IF OLD.referee_checkin IS DISTINCT FROM NEW.referee_checkin THEN
    IF OLD.referee_id IS DISTINCT FROM v_uid
       OR OLD.referee_checkin IS TRUE
       OR NEW.referee_checkin IS NOT TRUE
       OR OLD.status NOT IN ('aceita', 'em_andamento') THEN
      RAISE EXCEPTION 'Check-in do árbitro inválido.';
    END IF;
  END IF;

  IF OLD.status IS DISTINCT FROM NEW.status THEN
    IF OLD.contractor_id = v_uid THEN
      IF NOT (NEW.status = 'cancelada'
              AND OLD.status IN ('awaiting_payment', 'pendente', 'aberta', 'aceita')
              AND COALESCE(OLD.abacate_status, '') <> 'PAID') THEN
        RAISE EXCEPTION 'Cancelamento indisponível. Partidas pagas exigem fluxo de reembolso.';
      END IF;
    ELSIF OLD.referee_id = v_uid THEN
      IF NOT (
        (OLD.status = 'aceita' AND NEW.status = 'em_andamento'
          AND OLD.contractor_checkin IS TRUE AND OLD.referee_checkin IS TRUE)
        OR (OLD.status = 'em_andamento' AND NEW.status = 'finalizada')
        OR (OLD.status = 'aceita' AND NEW.status = 'cancelada' AND COALESCE(OLD.abacate_status, '') <> 'PAID')
      ) THEN
        RAISE EXCEPTION 'Transição de estado não permitida para este árbitro.';
      END IF;
    ELSE
      RAISE EXCEPTION 'Somente participantes podem alterar a partida.';
    END IF;
  END IF;

  IF OLD.contractor_id IS DISTINCT FROM v_uid AND OLD.referee_id IS DISTINCT FROM v_uid THEN
    RAISE EXCEPTION 'Somente participantes podem atualizar a partida.';
  END IF;
  RETURN NEW;
END;
$guard$;

DROP TRIGGER IF EXISTS trigger_proteger_edicao_partida ON public.matches;
DROP TRIGGER IF EXISTS apito_match_update_guard ON public.matches;
CREATE TRIGGER apito_match_update_guard
BEFORE UPDATE ON public.matches
FOR EACH ROW EXECUTE FUNCTION public.apito_guard_match_update();

CREATE OR REPLACE FUNCTION public.accept_match_as_referee(p_match_id TEXT)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $accept$
DECLARE
  v_uid TEXT := auth.uid()::text;
  v_role TEXT;
  v_match_id TEXT;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'AUTH_REQUIRED'; END IF;
  SELECT p.role INTO v_role
  FROM public.profiles p
  WHERE p.id::text = v_uid;
  IF COALESCE(v_role, '') NOT IN ('arbitro', 'referee') THEN
    RAISE EXCEPTION 'ONLY_REFEREES_CAN_ACCEPT';
  END IF;

  PERFORM pg_catalog.set_config('apito.accepting_referee', '1', TRUE);
  UPDATE public.matches m
  SET referee_id = v_uid,
      status = 'aceita'
  WHERE m.id::text = p_match_id
    AND m.status = 'aberta'
    AND m.referee_id IS NULL
  RETURNING m.id::text INTO v_match_id;

  IF v_match_id IS NULL THEN
    RAISE EXCEPTION 'MATCH_ALREADY_TAKEN_OR_NOT_OPEN';
  END IF;
  RETURN pg_catalog.jsonb_build_object('success', TRUE, 'match_id', v_match_id, 'referee_id', v_uid);
END;
$accept$;
REVOKE ALL ON FUNCTION public.accept_match_as_referee(TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.accept_match_as_referee(TEXT) TO authenticated;


-- Somente leitura da própria carteira e dos próprios logs; nenhuma mutação financeira pelo APK.
REVOKE ALL ON TABLE public.wallets FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.wallets TO authenticated;
REVOKE ALL ON TABLE public.payment_logs FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.payment_logs TO authenticated;

-- Chat simples entre os dois participantes; sem mensagens fictícias ou acesso público.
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
      AND (m.contractor_id = auth.uid()::text OR m.referee_id = auth.uid()::text)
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
      AND (m.contractor_id = auth.uid()::text OR m.referee_id = auth.uid()::text)
      AND m.status IN ('aceita', 'em_andamento', 'finalizada')
  )
);
REVOKE ALL ON TABLE public.match_messages FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.match_messages TO authenticated;
GRANT INSERT (match_id, sender_id, body) ON TABLE public.match_messages TO authenticated;
CREATE INDEX IF NOT EXISTS idx_match_messages_match_created
  ON public.match_messages (match_id, created_at);

-- A cobrança só pode ser reservada uma vez. Se a resposta do gateway se perder,
-- a linha permanece CREATING para conciliação manual, evitando cobrar duas vezes.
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

-- Remote match events are the shared source of truth for both devices.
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
      AND (m.contractor_id = auth.uid()::text OR m.referee_id = auth.uid()::text)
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
      AND m.referee_id = auth.uid()::text
      AND m.status IN ('aceita', 'em_andamento')
  )
);

CREATE INDEX IF NOT EXISTS idx_matches_contractor_id ON public.matches (contractor_id);
CREATE INDEX IF NOT EXISTS idx_matches_referee_id ON public.matches (referee_id);
CREATE INDEX IF NOT EXISTS idx_matches_status ON public.matches (status);
CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_abacate_billing_id
  ON public.matches (abacate_billing_id)
  WHERE abacate_billing_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_match_events_match_id_created_at
  ON public.match_events (match_id, created_at);
REVOKE ALL ON TABLE public.match_events FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.match_events TO authenticated;
GRANT INSERT (match_id, user_id, type, minute, description) ON TABLE public.match_events TO authenticated;

COMMIT;
