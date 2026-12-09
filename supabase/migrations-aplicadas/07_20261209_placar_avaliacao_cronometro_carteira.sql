-- Migration 7 — placar, avaliações, cronômetro e carteira (2026-12-09).
-- NÃO APLICADA NO SUPABASE: arquivo pronto para aplicar via SQL Editor.
-- Motivo: validação ao vivo de 2026-12-09 (partida 0568a7e6, "Arena Teste Guilherme"):
--   1. Placar final ausente: match_events não tem time do gol, então não dá
--      para derivar Casa x Visitante. Adiciona a coluna `team`.
--   2. Feedback invisível: a tabela public.reviews NÃO EXISTE (ERROR 42P01) —
--      o app só guardava a avaliação no Room local, então o outro participante
--      nunca via. Cria a tabela com RLS.
--   3. Cronômetro zerado: o timer é só memória local, nunca persistido.
--      Adiciona started_at/finished_at em matches. O trigger
--      apito_guard_match_update bloqueava qualquer campo fora de
--      status/checkins/referee_id, então ele é atualizado para permitir
--      esses dois campos (só participantes da partida podem alterá-los,
--      como os demais campos permitidos).
--   4. Carteira: nenhum DDL necessário — wallets já existe e o trigger de
--      custódia (migration 4) já creditou pending_balance 115.00 ao árbitro
--      da partida de teste. A correção da carteira é só no app (ler o saldo).
BEGIN;

-- 1) Tabela de avaliações (o app lia/escrevia `ratings`, que nunca existiu;
--    a tabela passa a se chamar `reviews`, como o restante do código espera).
CREATE TABLE IF NOT EXISTS public.reviews (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  match_id TEXT NOT NULL,
  reviewer_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  target_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  rating NUMERIC(3,1) NOT NULL CHECK (rating >= 0 AND rating <= 5),
  punctuality NUMERIC(3,1) NOT NULL DEFAULT 0 CHECK (punctuality >= 0 AND punctuality <= 5),
  professionalism NUMERIC(3,1) NOT NULL DEFAULT 0 CHECK (professionalism >= 0 AND professionalism <= 5),
  comment TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- Uma avaliação por avaliador, por alvo, por partida.
CREATE UNIQUE INDEX IF NOT EXISTS uq_reviews_match_reviewer_target
  ON public.reviews (match_id, reviewer_id, target_id);
CREATE INDEX IF NOT EXISTS idx_reviews_match_id ON public.reviews (match_id);
CREATE INDEX IF NOT EXISTS idx_reviews_target_id ON public.reviews (target_id);

ALTER TABLE public.reviews ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reviews_participant_read ON public.reviews;
CREATE POLICY reviews_participant_read ON public.reviews
FOR SELECT TO authenticated
USING (
  EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = reviews.match_id
      AND (m.contractor_id = auth.uid() OR m.referee_id = auth.uid())
  )
);
DROP POLICY IF EXISTS reviews_participant_insert ON public.reviews;
CREATE POLICY reviews_participant_insert ON public.reviews
FOR INSERT TO authenticated
WITH CHECK (
  reviewer_id = auth.uid()
  AND EXISTS (
    SELECT 1 FROM public.matches m
    WHERE m.id::text = reviews.match_id
      AND (m.contractor_id = auth.uid() OR m.referee_id = auth.uid())
      AND m.status = 'finalizada'
  )
);
REVOKE ALL ON TABLE public.reviews FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.reviews TO authenticated;
GRANT INSERT (match_id, reviewer_id, target_id, rating, punctuality, professionalism, comment)
  ON TABLE public.reviews TO authenticated;

-- 2) Time do gol na súmula (para derivar o placar Casa x Visitante).
--    Gol sem time definido conta para a Casa (regra do app).
ALTER TABLE public.match_events
  ADD COLUMN IF NOT EXISTS team TEXT CHECK (team IN ('casa', 'visitante'));
REVOKE ALL ON TABLE public.match_events FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.match_events TO authenticated;
GRANT INSERT (match_id, user_id, type, minute, description, team)
  ON TABLE public.match_events TO authenticated;

-- 3) Início/fim da partida (para o cronômetro persistir e a duração ficar registrada).
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS started_at TIMESTAMPTZ;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS finished_at TIMESTAMPTZ;

-- O guardião de UPDATE rejeitava qualquer campo fora de
-- status/checkins/referee_id. Permite started_at/finished_at (o resto da
-- regra — só participantes alteram a partida — continua igual).
CREATE OR REPLACE FUNCTION public.apito_guard_match_update()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $guard$
DECLARE
  v_uid UUID := auth.uid();
  v_accepting_referee BOOLEAN := COALESCE(current_setting('apito.accepting_referee', TRUE), '') = '1';
BEGIN
  IF COALESCE(auth.jwt() ->> 'role', '') = 'service_role' THEN RETURN NEW; END IF;
  IF (to_jsonb(OLD) - ARRAY['status', 'contractor_checkin', 'referee_checkin', 'referee_id', 'started_at', 'finished_at']) IS DISTINCT FROM (to_jsonb(NEW) - ARRAY['status', 'contractor_checkin', 'referee_checkin', 'referee_id', 'started_at', 'finished_at']) THEN
    RAISE EXCEPTION 'Dados da contratação e campos financeiros são somente leitura para participantes.';
  END IF;
  IF OLD.referee_id IS DISTINCT FROM NEW.referee_id AND NOT v_accepting_referee THEN
    RAISE EXCEPTION 'A atribuição do árbitro deve ocorrer pela função transacional de aceite.';
  END IF;
  IF v_accepting_referee THEN
    IF OLD.status <> 'aberta' OR OLD.referee_id IS NOT NULL OR NEW.referee_id IS DISTINCT FROM v_uid OR NEW.status <> 'aceita' OR OLD.contractor_checkin IS DISTINCT FROM NEW.contractor_checkin OR OLD.referee_checkin IS DISTINCT FROM NEW.referee_checkin THEN
      RAISE EXCEPTION 'Aceite de partida inválido.';
    END IF;
    RETURN NEW;
  END IF;
  IF OLD.contractor_checkin IS DISTINCT FROM NEW.contractor_checkin THEN
    IF OLD.contractor_id IS DISTINCT FROM v_uid OR OLD.contractor_checkin IS TRUE OR NEW.contractor_checkin IS NOT TRUE OR OLD.status NOT IN ('aceita', 'em_andamento') THEN
      RAISE EXCEPTION 'Check-in do contratante inválido.';
    END IF;
  END IF;
  IF OLD.referee_checkin IS DISTINCT FROM NEW.referee_checkin THEN
    IF OLD.referee_id IS DISTINCT FROM v_uid OR OLD.referee_checkin IS TRUE OR NEW.referee_checkin IS NOT TRUE OR OLD.status NOT IN ('aceita', 'em_andamento') THEN
      RAISE EXCEPTION 'Check-in do árbitro inválido.';
    END IF;
  END IF;
  IF OLD.status IS DISTINCT FROM NEW.status THEN
    IF OLD.contractor_id = v_uid THEN
      IF NOT (NEW.status = 'cancelada' AND OLD.status IN ('awaiting_payment', 'pendente', 'aberta', 'aceita') AND COALESCE(OLD.abacate_status, '') <> 'PAID') THEN
        RAISE EXCEPTION 'Cancelamento indisponível. Partidas pagas exigem fluxo de reembolso.';
      END IF;
    ELSIF OLD.referee_id = v_uid THEN
      IF NOT ((OLD.status = 'aceita' AND NEW.status = 'em_andamento' AND OLD.contractor_checkin IS TRUE AND OLD.referee_checkin IS TRUE) OR (OLD.status = 'em_andamento' AND NEW.status = 'finalizada') OR (OLD.status = 'aceita' AND NEW.status = 'cancelada' AND COALESCE(OLD.abacate_status, '') <> 'PAID')) THEN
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

COMMIT;
