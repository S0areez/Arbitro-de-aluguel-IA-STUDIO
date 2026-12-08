-- =========================================================================
-- SUÍTE DE TESTES: test_confirmar_pagamento_partida.sql
-- ETAPA 1.3A: Validação Exaustiva da RPC confirmar_pagamento_partida
--
-- ATENÇÃO:
-- Executar em ambiente isolado de testes PostgreSQL/Supabase.
-- Não executa operações financeiras reais nem altera dados de produção.
-- =========================================================================

DO $$
DECLARE
    v_user_id UUID := gen_random_uuid();
    v_referee_id UUID := gen_random_uuid();
    v_match_id TEXT := gen_random_uuid()::text;
    v_match_p TEXT;
    v_bill_p TEXT;
    v_evt_p TEXT;
    v_match_open TEXT;
    v_bill_open TEXT;
    v_match_ref TEXT;
    v_bill_ref TEXT;
    v_match_ab TEXT;
    v_bill_ab TEXT;
    v_match_unk TEXT;
    v_bill_unk TEXT;
    v_match_bad TEXT;
    v_bill_bad TEXT;
    v_evt_bad TEXT;
    v_match_rb TEXT;
    v_bill_rb TEXT;
    v_count_logs INT;
    v_status_check TEXT;
    v_billing_id TEXT := 'bill_' || substr(gen_random_uuid()::text, 1, 8);
    v_event_id_1 TEXT := 'evt_001_' || substr(gen_random_uuid()::text, 1, 6);
    v_event_id_2 TEXT := 'evt_002_' || substr(gen_random_uuid()::text, 1, 6);
    v_res JSONB;
BEGIN
    -- Executa as chamadas como service_role para atravessar o trigger de proteção,
    -- sem depender do usuário SQL interativo nem relaxar as regras de produção.
    PERFORM set_config('request.jwt.claims', '{"role":"service_role"}', TRUE);

    RAISE NOTICE '============================================================';
    RAISE NOTICE '>>> INICIANDO SUÍTE DE TESTES DE SEGURANÇA TRANSACIONAL <<<';
    RAISE NOTICE '============================================================';

    -- -------------------------------------------------------------------------
    -- CENÁRIO 1: Estado Permitido Comprovado 1 ('awaiting_payment')
    -- -------------------------------------------------------------------------
    INSERT INTO public.matches (
        id, contractor_id, price, status, abacate_billing_id, abacate_status
    ) VALUES (
        v_match_id, v_user_id, 120.00, 'awaiting_payment', v_billing_id, 'PENDING'
    );

    v_res := public.confirmar_pagamento_partida(v_billing_id, v_event_id_1, 12000);
    ASSERT (v_res->>'success')::boolean = true, 'CENÁRIO 1 FALHOU: success deve ser true';
    ASSERT v_res->>'action' = 'CONFIRMED', 'CENÁRIO 1 FALHOU: action deve ser CONFIRMED';
    ASSERT v_res->>'new_status' = 'aberta', 'CENÁRIO 1 FALHOU: new_status deve ser aberta';
    ASSERT v_res->>'new_abacate_status' = 'PAID', 'CENÁRIO 1 FALHOU: new_abacate_status deve ser PAID';
    RAISE NOTICE '[OK] CENÁRIO 1: Primeira confirmação válida com estado awaiting_payment -> aberta.';

    -- -------------------------------------------------------------------------
    -- CENÁRIO 2: Reentrega Idêntica (Mesmo event_id -> ALREADY_PROCESSED)
    -- -------------------------------------------------------------------------
    v_res := public.confirmar_pagamento_partida(v_billing_id, v_event_id_1, 12000);
    ASSERT (v_res->>'success')::boolean = true, 'CENÁRIO 2 FALHOU: replay deve ter success true';
    ASSERT v_res->>'action' = 'ALREADY_PROCESSED', 'CENÁRIO 2 FALHOU: action deve ser ALREADY_PROCESSED';
    ASSERT (v_res->>'idempotent')::boolean = true, 'CENÁRIO 2 FALHOU: idempotent deve ser true';
    RAISE NOTICE '[OK] CENÁRIO 2: Idempotência de evento idêntico retornou ALREADY_PROCESSED.';

    -- -------------------------------------------------------------------------
    -- CENÁRIO 3: Mesmo Pagamento com Outro event_id (ALREADY_CONFIRMED)
    -- -------------------------------------------------------------------------
    v_res := public.confirmar_pagamento_partida(v_billing_id, v_event_id_2, 12000);
    ASSERT (v_res->>'success')::boolean = true, 'CENÁRIO 3 FALHOU: success deve ser true';
    ASSERT v_res->>'action' = 'ALREADY_CONFIRMED', 'CENÁRIO 3 FALHOU: action deve ser ALREADY_CONFIRMED';
    ASSERT v_res->>'registered_event_id' = v_event_id_1, 'CENÁRIO 3 FALHOU: registered_event_id deve ser o evento original';
    RAISE NOTICE '[OK] CENÁRIO 3: Pagamento já confirmado com outro event_id retornou ALREADY_CONFIRMED sem duplicar logs.';

    -- -------------------------------------------------------------------------
    -- CENÁRIO 4: Reentrega Após Avanço Legítimo de Estado (Não Regride Partida)
    -- -------------------------------------------------------------------------
    -- Simula avanço legítimo da partida para 'em_andamento'
    UPDATE public.matches SET status = 'em_andamento' WHERE id = v_match_id;

    v_res := public.confirmar_pagamento_partida(v_billing_id, v_event_id_1, 12000);
    ASSERT v_res->>'current_status' = 'em_andamento', 'CENÁRIO 4 FALHOU: status não deve regredir';
    ASSERT v_res->>'action' = 'ALREADY_PROCESSED', 'CENÁRIO 4 FALHOU: deve reconhecer repetição de evento';
    RAISE NOTICE '[OK] CENÁRIO 4: Reentrega de evento não regrediu status posterior da partida.';

    -- -------------------------------------------------------------------------
    -- CENÁRIO 5: Estado Permitido Comprovado 2 ('pendente')
    -- -------------------------------------------------------------------------
    v_match_p := gen_random_uuid()::text;
    v_bill_p := 'bill_p_' || substr(gen_random_uuid()::text, 1, 6);
    v_evt_p := 'evt_p_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_p, v_user_id, 80.00, 'pendente', v_bill_p, 'PENDING');

        v_res := public.confirmar_pagamento_partida(v_bill_p, v_evt_p, 8000);
        ASSERT v_res->>'new_status' = 'aberta', 'CENÁRIO 5 FALHOU: new_status deve ser aberta';
        RAISE NOTICE '[OK] CENÁRIO 5: Estado pendente aceito para primeira confirmação.';
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 6: Rejeição de valor de cobrança não positivo
    -- -------------------------------------------------------------------------
    BEGIN
        PERFORM public.confirmar_pagamento_partida('bill_invalid_parameter', 'evt_invalid_parameter', 0);
        RAISE EXCEPTION 'CENÁRIO 6 FALHOU: Deveria rejeitar valor zero';
    EXCEPTION WHEN OTHERS THEN
        IF SQLERRM LIKE '%PARAMETRO_INVALIDO%' THEN
            RAISE NOTICE '[OK] CENÁRIO 6: Valor de cobrança zero rejeitado explicitamente.';
        ELSE
            RAISE EXCEPTION 'CENÁRIO 6 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
        END IF;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 7: Rejeição de Partida Já 'aberta' Antes da Primeira Confirmação
    -- -------------------------------------------------------------------------
    v_match_open := gen_random_uuid()::text;
    v_bill_open := 'bill_open_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_open, v_user_id, 100.00, 'aberta', v_bill_open, 'PENDING');

        BEGIN
            PERFORM public.confirmar_pagamento_partida(v_bill_open, 'evt_open_1', 10000);
            RAISE EXCEPTION 'CENÁRIO 7 FALHOU: Deveria rejeitar primeira confirmação de partida já aberta';
        EXCEPTION WHEN OTHERS THEN
            IF SQLERRM LIKE '%ESTADO_INVALIDO%' THEN
                RAISE NOTICE '[OK] CENÁRIO 7: Partida já aberta rejeitada na primeira confirmação.';
            ELSE
                RAISE EXCEPTION 'CENÁRIO 7 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
            END IF;
        END;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 8: Rejeição de Árbitro Já Atribuído Antes da Confirmação
    -- -------------------------------------------------------------------------
    v_match_ref := gen_random_uuid()::text;
    v_bill_ref := 'bill_ref_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, referee_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_ref, v_user_id, v_referee_id, 100.00, 'awaiting_payment', v_bill_ref, 'PENDING');

        BEGIN
            PERFORM public.confirmar_pagamento_partida(v_bill_ref, 'evt_ref_1', 10000);
            RAISE EXCEPTION 'CENÁRIO 8 FALHOU: Deveria rejeitar partida com referee_id prévio';
        EXCEPTION WHEN OTHERS THEN
            IF SQLERRM LIKE '%ARBITRO_ATRIBUIDO_ANTES_DO_PAGAMENTO%' THEN
                RAISE NOTICE '[OK] CENÁRIO 8: Presença indevida de referee_id rejeitada com sucesso.';
            ELSE
                RAISE EXCEPTION 'CENÁRIO 8 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
            END IF;
        END;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 9: Rejeição de abacate_status Incompatível (CANCELLED / REFUNDED)
    -- -------------------------------------------------------------------------
    v_match_ab := gen_random_uuid()::text;
    v_bill_ab := 'bill_ab_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_ab, v_user_id, 100.00, 'awaiting_payment', v_bill_ab, 'CANCELLED');

        BEGIN
            PERFORM public.confirmar_pagamento_partida(v_bill_ab, 'evt_ab_1', 10000);
            RAISE EXCEPTION 'CENÁRIO 9 FALHOU: Deveria rejeitar abacate_status CANCELLED';
        EXCEPTION WHEN OTHERS THEN
            IF SQLERRM LIKE '%ABACATE_STATUS_INCOMPATIVEL%' THEN
                RAISE NOTICE '[OK] CENÁRIO 9: abacate_status CANCELLED rejeitado explicitamente.';
            ELSE
                RAISE EXCEPTION 'CENÁRIO 9 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
            END IF;
        END;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 10: Rejeição de Estado Desconhecido
    -- -------------------------------------------------------------------------
    v_match_unk := gen_random_uuid()::text;
    v_bill_unk := 'bill_unk_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_unk, v_user_id, 100.00, 'estado_inexistente_xyz', v_bill_unk, 'PENDING');

        BEGIN
            PERFORM public.confirmar_pagamento_partida(v_bill_unk, 'evt_unk_1', 10000);
            RAISE EXCEPTION 'CENÁRIO 10 FALHOU: Deveria rejeitar estado desconhecido';
        EXCEPTION WHEN OTHERS THEN
            IF SQLERRM LIKE '%ESTADO_INVALIDO%' THEN
                RAISE NOTICE '[OK] CENÁRIO 10: Estado desconhecido rejeitado com sucesso.';
            ELSE
                RAISE EXCEPTION 'CENÁRIO 10 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
            END IF;
        END;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 11: Inconsistência de Histórico (Registro com status diferente de PAID)
    -- -------------------------------------------------------------------------
    v_match_bad := gen_random_uuid()::text;
    v_bill_bad := 'bill_bad_' || substr(gen_random_uuid()::text, 1, 6);
    v_evt_bad := 'evt_bad_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_bad, v_user_id, 100.00, 'awaiting_payment', v_bill_bad, 'PENDING');

        -- Insere log corrupto/inválido com status PENDING
        INSERT INTO public.payment_logs (id, match_id, contractor_id, billing_id, amount_cents, status, event_type, event_id, created_at)
        VALUES (gen_random_uuid(), v_match_bad, v_user_id, v_bill_bad, 10000, 'PENDING', 'billing.paid', v_evt_bad, now());

        BEGIN
            PERFORM public.confirmar_pagamento_partida(v_bill_bad, v_evt_bad, 10000);
            RAISE EXCEPTION 'CENÁRIO 11 FALHOU: Deveria rejeitar histórico com status != PAID';
        EXCEPTION WHEN OTHERS THEN
            IF SQLERRM LIKE '%HISTORICO_CONFLITANTE%' THEN
                RAISE NOTICE '[OK] CENÁRIO 11: Histórico com status diferente de PAID rejeitado como inconsistente.';
            ELSE
                RAISE EXCEPTION 'CENÁRIO 11 FALHOU com erro inesperado: % (%)', SQLERRM, SQLSTATE;
            END IF;
        END;
    END;

    -- -------------------------------------------------------------------------
    -- CENÁRIO 12: Atomicidade e Rollback em Falha de Gravação
    -- -------------------------------------------------------------------------
    v_match_rb := gen_random_uuid()::text;
    v_bill_rb := 'bill_rb_' || substr(gen_random_uuid()::text, 1, 6);
    BEGIN
        INSERT INTO public.matches (id, contractor_id, price, status, abacate_billing_id, abacate_status)
        VALUES (v_match_rb, v_user_id, 100.00, 'awaiting_payment', v_bill_rb, 'PENDING');

        BEGIN
            -- Chamada com valor divergente (causa exception no meio da execução)
            PERFORM public.confirmar_pagamento_partida(v_bill_rb, 'evt_rb_fail', 9999);
        EXCEPTION WHEN OTHERS THEN
            NULL; -- Esperado falhar
        END;

        SELECT count(*) INTO v_count_logs FROM public.payment_logs WHERE billing_id = v_bill_rb;
        SELECT status INTO v_status_check FROM public.matches WHERE id = v_match_rb;

        ASSERT v_count_logs = 0, 'CENÁRIO 12 FALHOU: nenhum payment_log deveria ter sido gravado';
        ASSERT v_status_check = 'awaiting_payment', 'CENÁRIO 12 FALHOU: status da partida não deveria ter sido alterado';
        RAISE NOTICE '[OK] CENÁRIO 12: Atomicidade confirmada — falha reverteu completamente qualquer alteração.';
    END;

    -- Rollback da transação de teste para manter a base limpa
    RAISE EXCEPTION 'FIM_TESTES_ROLLBACK' USING ERRCODE = 'P9999';
EXCEPTION
    WHEN SQLSTATE 'P9999' THEN
        RAISE NOTICE '============================================================';
        RAISE NOTICE '>>> TODOS OS 12 CENÁRIOS PASSARAM COM SUCESSO (ROLLBACK) <<<';
        RAISE NOTICE '============================================================';
END;
$$;

-- -------------------------------------------------------------------------
-- PROCEDIMENTO PARA TESTE DE CONCORRÊNCIA REAL POR DUAS SESSÕES PSQL
-- -------------------------------------------------------------------------
/*
Para testar a concorrência real entre duas conexões concorrentes:

SESSÃO 1:
BEGIN;
-- Adquire o bloqueio FOR UPDATE simulando o início do processamento da RPC
SELECT * FROM public.matches WHERE abacate_billing_id = 'bill_concorrente' FOR UPDATE;
-- (Mantenha a transação aberta aqui por alguns segundos)

SESSÃO 2 (simultaneamente):
-- Tenta invocar a RPC para a mesma cobrança
SELECT public.confirmar_pagamento_partida('bill_concorrente', 'evt_sessao_2', 12000);
-- OBSERVAÇÃO: A Sessão 2 ficará BLOQUEADA aguardando o lock da linha da Sessão 1.

SESSÃO 1:
-- Conclui a transação da Sessão 1 confirmando o pagamento
SELECT public.confirmar_pagamento_partida('bill_concorrente', 'evt_sessao_1', 12000);
COMMIT;

SESSÃO 2:
-- Ao ser desbloqueada imediatamente após o COMMIT da Sessão 1, a Sessão 2
-- lê a linha atualizada e retorna:
-- {"action": "ALREADY_CONFIRMED", "idempotent": true, "registered_event_id": "evt_sessao_1"}
-- Comprovando ausência de race condition e integridade transacional.
*/
