BEGIN;

SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

-- Garante uma única partida por cobrança.
DO $indice$
DECLARE
  v_oid oid :=
    pg_catalog.to_regclass('public.uq_matches_abacate_billing_id');
BEGIN
  IF v_oid IS NULL THEN
    CREATE UNIQUE INDEX uq_matches_abacate_billing_id
      ON public.matches (abacate_billing_id)
      WHERE abacate_billing_id IS NOT NULL;

  ELSIF NOT EXISTS (
    SELECT 1
    FROM pg_catalog.pg_index i
    JOIN pg_catalog.pg_attribute a
      ON a.attrelid = i.indrelid
      AND a.attname = 'abacate_billing_id'
      AND NOT a.attisdropped
    WHERE i.indexrelid = v_oid
      AND i.indrelid = 'public.matches'::regclass
      AND i.indisunique
      AND i.indisvalid
      AND i.indisready
      AND i.indnkeyatts = 1
      AND i.indnatts = 1
      AND i.indkey[0] = a.attnum
      AND i.indexprs IS NULL
      AND (
        i.indpred IS NULL
        OR pg_catalog.pg_get_expr(i.indpred, i.indrelid)
          = '(abacate_billing_id IS NOT NULL)'
      )
  ) THEN
    RAISE EXCEPTION
      'Indice uq_matches_abacate_billing_id incompativel. Nenhuma alteracao sera aplicada.';
  END IF;
END;
$indice$;

CREATE OR REPLACE FUNCTION public.confirmar_pagamento_partida(
  p_billing_id TEXT,
  p_event_id TEXT,
  p_amount_cents BIGINT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $funcao$
DECLARE
  v_match public.matches%ROWTYPE;
  v_log public.payment_logs%ROWTYPE;
  v_action TEXT;
BEGIN
  IF p_billing_id IS NULL
     OR pg_catalog.btrim(p_billing_id) = ''
     OR p_event_id IS NULL
     OR pg_catalog.btrim(p_event_id) = ''
     OR p_amount_cents IS NULL
     OR p_amount_cents <= 0 THEN
    RAISE EXCEPTION 'PARAMETRO_INVALIDO'
      USING ERRCODE = '22023';
  END IF;

  -- Serializa confirmações da mesma partida.
  SELECT m.* INTO v_match
  FROM public.matches m
  WHERE m.abacate_billing_id = p_billing_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'PARTIDA_NAO_ENCONTRADA'
      USING ERRCODE = 'P0002';
  END IF;

  IF v_match.contractor_id IS NULL THEN
    RAISE EXCEPTION 'PARTIDA_SEM_CONTRATANTE';
  END IF;

  -- Comparação exata: reais NUMERIC versus centavos inteiros.
  IF (v_match.price * 100)
     IS DISTINCT FROM p_amount_cents::NUMERIC THEN
    RAISE EXCEPTION 'VALOR_DIVERGENTE'
      USING ERRCODE = '22003';
  END IF;

  SELECT l.* INTO v_log
  FROM public.payment_logs l
  WHERE l.event_id = p_event_id;

  IF FOUND THEN
    v_action := 'ALREADY_PROCESSED';
  ELSE
    BEGIN
      SELECT l.* INTO STRICT v_log
      FROM public.payment_logs l
      WHERE l.billing_id = p_billing_id
        AND l.event_type = 'billing.paid';

      v_action := 'ALREADY_CONFIRMED';

    EXCEPTION
      WHEN no_data_found THEN
        v_log := NULL;

      WHEN too_many_rows THEN
        RAISE EXCEPTION
          'HISTORICO_DUPLICADO_REQUER_CONCILIACAO';
    END;
  END IF;

  IF v_action IS NOT NULL THEN
    IF v_log.match_id IS DISTINCT FROM v_match.id
       OR v_log.contractor_id
          IS DISTINCT FROM v_match.contractor_id
       OR v_log.billing_id IS DISTINCT FROM p_billing_id
       OR v_log.amount_cents IS DISTINCT FROM p_amount_cents
       OR v_log.event_type IS DISTINCT FROM 'billing.paid'
       OR v_log.status IS DISTINCT FROM 'PAID' THEN
      RAISE EXCEPTION 'HISTORICO_CONFLITANTE';
    END IF;

    -- Reentrega não desfaz avanços ou reembolsos posteriores.
    RETURN pg_catalog.jsonb_build_object(
      'success', true,
      'action', v_action,
      'idempotent', true,
      'match_id', v_match.id,
      'billing_id', p_billing_id,
      'event_id', p_event_id,
      'registered_event_id', v_log.event_id,
      'amount_cents', p_amount_cents,
      'current_status', v_match.status,
      'current_abacate_status', v_match.abacate_status
    );
  END IF;

  IF v_match.abacate_status = 'PAID' THEN
    RAISE EXCEPTION
      'PAGAMENTO_SEM_HISTORICO_REQUER_CONCILIACAO';
  END IF;

  IF v_match.status IS NULL
     OR v_match.status NOT IN ('awaiting_payment', 'pendente') THEN
    RAISE EXCEPTION
      'ESTADO_INVALIDO_PARA_PRIMEIRA_CONFIRMACAO';
  END IF;

  IF v_match.referee_id IS NOT NULL THEN
    RAISE EXCEPTION
      'ARBITRO_ATRIBUIDO_ANTES_DO_PAGAMENTO';
  END IF;

  IF v_match.abacate_status IS NOT NULL
     AND v_match.abacate_status NOT IN ('PENDING', 'PENDENTE') THEN
    RAISE EXCEPTION 'ABACATE_STATUS_INCOMPATIVEL';
  END IF;

  -- Registro e atualização pertencem à mesma transação.
  INSERT INTO public.payment_logs (
    match_id,
    contractor_id,
    billing_id,
    amount_cents,
    status,
    event_type,
    event_id
  ) VALUES (
    v_match.id,
    v_match.contractor_id,
    p_billing_id,
    p_amount_cents,
    'PAID',
    'billing.paid',
    p_event_id
  );

  UPDATE public.matches
  SET status = 'aberta',
      abacate_status = 'PAID',
      pix_br_code = NULL,
      pix_br_code_base64 = NULL
  WHERE id = v_match.id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'FALHA_AO_CONFIRMAR_PARTIDA';
  END IF;

  RETURN pg_catalog.jsonb_build_object(
    'success', true,
    'action', 'CONFIRMED',
    'idempotent', false,
    'match_id', v_match.id,
    'billing_id', p_billing_id,
    'event_id', p_event_id,
    'amount_cents', p_amount_cents,
    'previous_status', v_match.status,
    'new_status', 'aberta',
    'previous_abacate_status', v_match.abacate_status,
    'new_abacate_status', 'PAID'
  );
END;
$funcao$;

REVOKE ALL PRIVILEGES
ON FUNCTION public.confirmar_pagamento_partida(TEXT, TEXT, BIGINT)
FROM PUBLIC, anon, authenticated;

GRANT EXECUTE
ON FUNCTION public.confirmar_pagamento_partida(TEXT, TEXT, BIGINT)
TO service_role;

COMMIT;
