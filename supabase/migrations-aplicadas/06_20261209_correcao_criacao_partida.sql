-- Migration 6 — correção da criação de partida (22P02) e telefone do perfil.
-- Data: 2026-12-09. NÃO aplicada ainda — aplicar via SQL Editor no projeto
-- loueswohgxxhstqjmvgp depois de revisar.
--
-- CAUSA RAIZ DO 22P02 (preview AI Studio, 2026-12-09):
-- O INSERT de `matches` feito pelo app falhava com Postgres 22P02
-- (invalid_text_representation) e nenhuma partida era criada. Reproduzido
-- em Postgres 16 local com a mesma semântica do PostgREST
-- (jsonb_populate_record): dois campos do payload do app podem gerar 22P02,
-- dependendo do DDL real da tabela (que pré-existe no projeto e não está
-- versionado aqui):
--   1) `duration`: o app enviava 1.0 (Double). Se a coluna for INTEGER,
--      o erro é `invalid input syntax for type integer: "1.0"`. O payload
--      que funcionou no teste sandbox de 2026-12-08 enviava `"duration": 1`.
--   2) `modality`: o app enviava o rótulo "Society 7" (e o caminho de
--      Ligas, "society" minúsculo). Se a coluna for ENUM com os nomes de
--      exibição, ambos são rejeitados com 22P02; o único valor comprovado
--      no banco é "Futebol" (payload do teste de 2026-12-08).
-- A correção é no app (ApitoRepository.toSupabaseMatch + canonicalMatchModality):
-- duração como inteiro e modalidade normalizada para "Futebol"/"Futsal"/
-- "Society". Nenhum trigger consegue corrigir isso no servidor, porque a
-- conversão de tipos falha antes de qualquer trigger BEFORE INSERT rodar.
-- O campo `date` ("2026-12-09 20:30:00") foi testado e é aceito por colunas
-- TEXT, DATE e TIMESTAMPTZ — não era a causa.
--
-- ANTES DE APLICAR, CONFIRMAR O DDL REAL (rode no SQL Editor e confira):
--   SELECT column_name, data_type, udt_name
--   FROM information_schema.columns
--   WHERE table_schema = 'public' AND table_name = 'matches'
--   AND column_name IN ('id','contractor_id','referee_id','date','duration','modality','price','latitude','longitude');
-- Se `duration` for integer e `modality` for enum, o diagnóstico acima está
-- confirmado. Se forem numeric/text, a correção do app continua válida
-- (o payload corrigido funciona nos dois casos).

BEGIN;

-- Telefone do perfil: o app salvava o telefone no cadastro (via trigger de
-- Auth), mas nunca o exibia — a concessão SELECT de profiles (migration 3)
-- não incluía a coluna `phone` e a API nem a pedia. Incluir `phone` na
-- concessão. Atenção: a política de leitura de profiles é USING (TRUE) para
-- autenticados, então o telefone passa a ser legível por qualquer usuário
-- autenticado — é o comportamento esperado, pois o app usa o telefone como
-- contato via WhatsApp entre contratante e árbitro.
REVOKE ALL ON TABLE public.profiles FROM PUBLIC, anon, authenticated;
GRANT SELECT (id, full_name, avatar_url, role, user_type, city, phone, bio, rating, matches_completed, modalities, equipment, hourly_rate, level, availability, certifications, contractor_type, updated_at) ON TABLE public.profiles TO authenticated;
GRANT UPDATE (full_name, avatar_url, phone, city, bio, modalities, equipment, hourly_rate, availability, contractor_type) ON TABLE public.profiles TO authenticated;

COMMIT;
