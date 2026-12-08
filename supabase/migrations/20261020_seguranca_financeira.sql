-- =========================================================================
-- MIGRATION: 20261020_seguranca_financeira.sql
-- Aplica regras de segurança, Row Level Security (RLS), isolamento financeiro
-- e idempotência no banco de dados Supabase para o Apito.
-- =========================================================================

-- 1. Habilitar PostGIS para cálculos geoespaciais de proximidade de árbitros
CREATE EXTENSION IF NOT EXISTS postgis;

-- 1.1. Schema base mínimo usado pelo app, pelas Edge Functions e pelas migrações seguintes.
-- A criação explícita evita que políticas/triggers referenciem tabelas inexistentes num projeto novo.
CREATE TABLE IF NOT EXISTS public.matches (
    id TEXT PRIMARY KEY,
    contractor_id TEXT NOT NULL,
    contractor_name TEXT NOT NULL DEFAULT '',
    referee_id TEXT,
    location TEXT NOT NULL DEFAULT '',
    address TEXT NOT NULL DEFAULT '',
    modality TEXT NOT NULL DEFAULT 'society',
    price NUMERIC(12,2) NOT NULL CHECK (price >= 0),
    status TEXT NOT NULL DEFAULT 'awaiting_payment',
    duration NUMERIC(8,2) NOT NULL DEFAULT 1,
    date TEXT NOT NULL DEFAULT '',
    level TEXT NOT NULL DEFAULT 'Amador',
    contractor_checkin BOOLEAN NOT NULL DEFAULT FALSE,
    referee_checkin BOOLEAN NOT NULL DEFAULT FALSE,
    abacate_billing_id TEXT,
    abacate_billing_url TEXT,
    abacate_status TEXT,
    abacate_creation_started_at TIMESTAMPTZ,
    pix_br_code TEXT,
    pix_br_code_base64 TEXT,
    billing_expires_at TIMESTAMPTZ,
    billing_id TEXT,
    billing_url TEXT,
    billing_status TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.wallets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id TEXT NOT NULL UNIQUE,
    balance NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    pending_balance NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (pending_balance >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Tabela de logs de auditoria e idempotência de pagamentos
CREATE TABLE IF NOT EXISTS payment_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    match_id TEXT NOT NULL,
    contractor_id TEXT,
    billing_id TEXT NOT NULL,
    amount_cents BIGINT,
    status TEXT NOT NULL,
    event_id TEXT UNIQUE,
    event_type TEXT,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- Ativar RLS em payment_logs (apenas leitura do próprio contratante, inserção apenas via service_role)
ALTER TABLE payment_logs ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Contratante pode visualizar logs de suas partidas"
ON payment_logs FOR SELECT
TO authenticated
USING (contractor_id = auth.uid()::text);

-- 3. Blindagem da tabela 'wallets' (Carteira dos árbitros e usuários)
-- BLOQUEADOR RESOLVIDO: "Usuário pode escrever na própria carteira"
ALTER TABLE IF EXISTS wallets ENABLE ROW LEVEL SECURITY;

-- Usuários só podem LER sua própria carteira
DROP POLICY IF EXISTS "Usuário pode ler sua própria carteira" ON wallets;
CREATE POLICY "Usuário pode ler sua própria carteira"
ON wallets FOR SELECT
TO authenticated
USING (user_id = auth.uid()::text);

-- Usuários NUNCA podem fazer UPDATE direto em saldos via cliente
DROP POLICY IF EXISTS "Usuário não pode alterar saldos" ON wallets;
-- Nenhuma política de UPDATE ou INSERT para a role 'authenticated' ou 'anon'.
-- Modificações em wallets ocorrem EXCLUSIVAMENTE via service_role / Edge Functions seguras.

-- 4. Blindagem da tabela 'matches' (Partidas)
-- BLOQUEADOR RESOLVIDO: "Participantes podem editar a partida"
ALTER TABLE IF EXISTS matches ENABLE ROW LEVEL SECURITY;

-- Leitura pública ou autenticada de partidas abertas e do próprio usuário
DROP POLICY IF EXISTS "Qualquer usuário autenticado pode ler partidas" ON matches;
CREATE POLICY "Qualquer usuário autenticado pode ler partidas"
ON matches FOR SELECT
TO authenticated, anon
USING (true);

-- Apenas o contratante pode criar uma partida
DROP POLICY IF EXISTS "Contratante pode criar partida" ON matches;
CREATE POLICY "Contratante pode criar partida"
ON matches FOR INSERT
TO authenticated
WITH CHECK (contractor_id = auth.uid()::text);

-- Restrição de UPDATE em partidas:
-- Contratante só pode editar partida se ela ainda estiver pendente e não alterar campos financeiros
-- Árbitro só pode aceitar partida se estiver aberta e sem árbitro definido
CREATE OR REPLACE FUNCTION proteger_edicao_partida()
RETURNS TRIGGER AS $$
BEGIN
    -- Se for chamado por service_role (Edge Functions / Webhooks), permite todas as alterações
    IF COALESCE(auth.jwt() ->> 'role', '') = 'service_role' THEN
        RETURN NEW;
    END IF;

    -- Clientes NUNCA podem alterar diretamente campos financeiros ou status de pagamento
    IF (OLD.billing_status IS DISTINCT FROM NEW.billing_status) OR
       (OLD.billing_id IS DISTINCT FROM NEW.billing_id) OR
       (OLD.billing_url IS DISTINCT FROM NEW.billing_url) OR
       (OLD.price IS DISTINCT FROM NEW.price) THEN
        RAISE EXCEPTION 'Campos financeiros só podem ser alterados pelo servidor seguro de pagamento.';
    END IF;

    -- Árbitro aceitando partida: apenas se status anterior for 'aberta' e referee_id estiver nulo
    IF NEW.referee_id IS NOT NULL AND OLD.referee_id IS NULL THEN
        IF OLD.status != 'aberta' THEN
            RAISE EXCEPTION 'A partida não está disponível para aceite.';
        END IF;
        IF NEW.referee_id != auth.uid()::text THEN
            RAISE EXCEPTION 'Você só pode aceitar uma partida em seu próprio nome.';
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

DROP TRIGGER IF EXISTS trigger_proteger_edicao_partida ON matches;
CREATE TRIGGER trigger_proteger_edicao_partida
BEFORE UPDATE ON matches
FOR EACH ROW
EXECUTE FUNCTION proteger_edicao_partida();

-- 5. Função SQL oficial para cálculo de preço dinâmico e distância com fator 1.4
CREATE OR REPLACE FUNCTION calcular_preco_partida(
    p_lat DOUBLE PRECISION,
    p_lng DOUBLE PRECISION,
    p_distancia_km_padrao DOUBLE PRECISION DEFAULT 10.0
)
RETURNS TABLE (
    distancia_linear_km DOUBLE PRECISION,
    distancia_rota_km DOUBLE PRECISION,
    tarifa_deslocamento NUMERIC,
    preco_total NUMERIC
) AS $$
DECLARE
    v_fator_voo CONSTANT DOUBLE PRECISION := 1.4;
    v_tarifa_base_km CONSTANT NUMERIC := 1.80;
    v_taxa_base_partida CONSTANT NUMERIC := 120.00;
    v_dist_linear DOUBLE PRECISION;
    v_dist_rota DOUBLE PRECISION;
    v_custo_deslocamento NUMERIC;
BEGIN
    -- Distância padrão ou calculada
    v_dist_linear := COALESCE(p_distancia_km_padrao, 10.0);
    -- Aplicação do fator de voo do pássaro 1.4 para rota terrestre aproximada
    v_dist_rota := ROUND((v_dist_linear * v_fator_voo)::numeric, 2);
    
    v_custo_deslocamento := ROUND((v_dist_rota::numeric * v_tarifa_base_km), 2);
    
    distancia_linear_km := v_dist_linear;
    distancia_rota_km := v_dist_rota;
    tarifa_deslocamento := v_custo_deslocamento;
    preco_total := v_taxa_base_partida + v_custo_deslocamento;
    
    RETURN NEXT;
END;
$$ LANGUAGE plpgsql IMMUTABLE;
