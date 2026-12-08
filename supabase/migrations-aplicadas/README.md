# Migrations aplicadas no Supabase

Estas são as versões **efetivamente aplicadas** no projeto Supabase `loueswohgxxhstqjmvgp` (Apito / ApitaJa) em 2026-12-08, via SQL Editor.

As migrations originais estão em `supabase/migrations/`. Elas foram escritas para um projeto novo, com IDs como TEXT. O projeto do Guilherme já existia, com IDs UUID (`matches.id`, `matches.contractor_id`, `matches.referee_id`, `payment_logs.match_id`, `payment_logs.contractor_id`), e sem as tabelas `profiles`, `match_messages` e `match_events`. A versão original da migration 1 falhou com `ERROR 42883: operator does not exist: uuid = text`.

Por isso, as versões aplicadas foram adaptadas:
- Tabelas existentes **não** são recriadas; só são adicionadas as colunas que faltam (`ADD COLUMN IF NOT EXISTS`).
- Comparações de participante usam `auth.uid()` direto (UUID), não `auth.uid()::text`.
- Nas funções `apito_guard_match_update` e `accept_match_as_referee`, `v_uid` é `UUID := auth.uid()`, não TEXT.
- `wallets` ganhou `user_id UUID` e `pending_balance`; `matches` ganhou `address`, `level`, `billing_id`, `billing_url`, `billing_status`, `pix_br_code`, `pix_br_code_base64`, `abacate_creation_started_at` e `billing_expires_at`.

Ordem de aplicação (todas retornaram `Success. No rows returned`):
1. `01_20261020_seguranca_financeira_UUID.sql` — colunas de cobrança, RLS, 4 políticas, função de preço.
2. `02_20261022_confirmacao_transacional_pagamento.sql` — igual à original; índice único da cobrança e função `confirmar_pagamento_partida` (só `service_role`).
3. `03a_20261208_apito_integridade_parteA_UUID.sql` — `profiles` com trigger de Auth, políticas de `matches`, aceite atômico.
4. `03b_20261208_apito_integridade_parteB_UUID.sql` — chat `match_messages`, eventos `match_events`, reserva de cobrança.

Edge Functions implantadas no mesmo projeto: `criar-cobranca` (verify_jwt = true) e `abacate-pay-webhook` (verify_jwt = false, com `validator.ts`).

Ainda pendente, fora do banco: configurar os segredos da AbacatePay no Supabase (`ABACATEPAY_API_KEY`, `ABACATEPAY_WEBHOOK_SECRET` com no mínimo 32 caracteres, `ABACATEPAY_ALLOW_DEV_EVENTS=true` só em sandbox), cadastrar o webhook na AbacatePay e testar uma cobrança sandbox ponta a ponta. Nunca coloque chaves privadas ou `service_role` no código, no APK ou no chat.
