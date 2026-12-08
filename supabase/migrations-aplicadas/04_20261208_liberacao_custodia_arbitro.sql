-- Migration 4 — liberação da custódia para o árbitro.
-- Problema encontrado no teste sandbox de 2026-12-08: o pagamento era
-- confirmado (confirmar_pagamento_partida só registra o pagamento e abre a
-- partida) e a partida era finalizada, mas nenhum código creditava o valor
-- na carteira do árbitro — wallets não tinha nem linha para ele.
-- Decisão de desenho: o valor fica em custódia até a partida terminar.
-- Ele NÃO é creditado na confirmação do pagamento (nessa hora ainda não
-- há árbitro atribuído) e NÃO é creditado no aceite (a partida pode ser
-- cancelada depois). Ele é creditado em pending_balance — não em balance —
-- quando a partida é finalizada, porque o saque PIX ainda não existe e o
-- saldo não é liquidado nem transferível até haver payout.
-- A liberação é idempotente (um registro custody.released por partida) e
-- só acontece se a partida estiver finalizada, paga (abacate_status PAID)
-- e com árbitro atribuído. Se a partida for cancelada, nada é creditado.
-- Dois caminhos usam a mesma lógica interna:
--  1. Trigger AFTER UPDATE em matches: ao virar finalizada, libera
--     automaticamente, sem mudança no app.
--  2. RPC liberar_custodia_arbitro, só service_role: reconciliação manual
--     (ex.: partidas já finalizadas antes deste deploy).
-- Aplicada em 2026-12-08 via SQL Editor no projeto loueswohgxxhstqjmvgp.

BEGIN;

-- Lógica interna compartilhada. SECURITY DEFINER, sem checagem de papel:
-- quem decide o papel é quem chama (trigger ou RPC com service_role).
CREATE OR REPLACE FUNCTION public.apito_creditar_custodia_arbitro(p_match_id TEXT)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $release$
DECLARE
  v_match public.matches%ROWTYPE;
  v_amount_cents BIGINT;
  v_pending NUMERIC(12,2);
BEGIN
  SELECT m.* INTO v_match
  FROM public.matches m
  WHERE m.id::text = p_match_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'PARTIDA_NAO_ENCONTRADA' USING ERRCODE = 'P0002';
  END IF;
  IF v_match.referee_id IS NULL THEN
    RAISE EXCEPTION 'ARBITRO_NAO_ATRIBUIDO';
  END IF;
  IF COALESCE(v_match.abacate_status, '') <> 'PAID' THEN
    RAISE EXCEPTION 'PAGAMENTO_NAO_CONFIRMADO';
  END IF;
  IF v_match.status IS DISTINCT FROM 'finalizada' THEN
    RAISE EXCEPTION 'PARTIDA_NAO_FINALIZADA';
  END IF;

  v_amount_cents := ROUND(v_match.price * 100)::BIGINT;
  IF v_amount_cents IS NULL OR v_amount_cents <= 0 THEN
    RAISE EXCEPTION 'VALOR_INVALIDO';
  END IF;

  -- Idempotência: uma liberação por partida. Reentrega devolve o registro.
  IF EXISTS (
    SELECT 1 FROM public.payment_logs l
    WHERE l.match_id = v_match.id
      AND l.event_type = 'custody.released'
  ) THEN
    SELECT w.pending_balance INTO v_pending
    FROM public.wallets w WHERE w.user_id = v_match.referee_id;
    RETURN pg_catalog.jsonb_build_object(
      'success', true, 'action', 'ALREADY_RELEASED', 'idempotent', true,
      'match_id', v_match.id, 'referee_id', v_match.referee_id,
      'amount_cents', v_amount_cents,
      'pending_balance', v_pending
    );
  END IF;

  INSERT INTO public.payment_logs (
    match_id, contractor_id, billing_id, amount_cents, status, event_type, event_id
  ) VALUES (
    v_match.id, v_match.contractor_id, v_match.abacate_billing_id,
    v_amount_cents, 'PENDING_RELEASE', 'custody.released',
    'release:' || v_match.id::text
  );

  INSERT INTO public.wallets (id, user_id, balance, pending_balance)
  VALUES (gen_random_uuid(), v_match.referee_id, 0, v_match.price)
  ON CONFLICT (user_id) DO UPDATE
    SET pending_balance = public.wallets.pending_balance + EXCLUDED.pending_balance,
        updated_at = NOW();

  SELECT w.pending_balance INTO v_pending
  FROM public.wallets w WHERE w.user_id = v_match.referee_id;

  RETURN pg_catalog.jsonb_build_object(
    'success', true, 'action', 'RELEASED', 'idempotent', false,
    'match_id', v_match.id, 'referee_id', v_match.referee_id,
    'amount_cents', v_amount_cents,
    'pending_balance', v_pending
  );
END;
$release$;
REVOKE ALL ON FUNCTION public.apito_creditar_custodia_arbitro(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.apito_creditar_custodia_arbitro(TEXT) TO service_role;

-- Entrada pública para reconciliação manual. Só service_role.
CREATE OR REPLACE FUNCTION public.liberar_custodia_arbitro(p_match_id TEXT)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $rpc$
BEGIN
  IF COALESCE(auth.jwt() ->> 'role', '') <> 'service_role' THEN
    RAISE EXCEPTION 'SERVICE_ROLE_REQUIRED';
  END IF;
  RETURN public.apito_creditar_custodia_arbitro(p_match_id);
END;
$rpc$;
REVOKE ALL ON FUNCTION public.liberar_custodia_arbitro(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.liberar_custodia_arbitro(TEXT) TO service_role;

-- Liberação automática ao finalizar. Roda como dono da função (SECURITY
-- DEFINER), por isso chama o helper interno, não o RPC com service_role.
CREATE OR REPLACE FUNCTION public.apito_liberar_custodia_ao_finalizar()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $trigger$
BEGIN
  IF OLD.status IS DISTINCT FROM NEW.status AND NEW.status = 'finalizada' THEN
    -- Se a partida não estiver paga ou sem árbitro, o helper levanta
    -- exceção — mas uma falha aqui não pode desfazer a finalização feita
    -- pelo árbitro no app. Por isso o erro é contido e registrado em log
    -- do servidor, e a liberação fica para reconciliação manual via RPC.
    BEGIN
      PERFORM public.apito_creditar_custodia_arbitro(NEW.id::text);
    EXCEPTION WHEN OTHERS THEN
      RAISE WARNING 'liberacao_custodia falhou para partida %: %', NEW.id, SQLERRM;
    END;
  END IF;
  RETURN NEW;
END;
$trigger$;

DROP TRIGGER IF EXISTS apito_match_finalizada_liberar_custodia ON public.matches;
CREATE TRIGGER apito_match_finalizada_liberar_custodia
AFTER UPDATE ON public.matches
FOR EACH ROW
EXECUTE FUNCTION public.apito_liberar_custodia_ao_finalizar();

COMMIT;
