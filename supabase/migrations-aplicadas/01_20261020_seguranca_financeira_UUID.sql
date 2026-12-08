-- Migration 1 adaptada para o esquema UUID existente no projeto loueswohgxxhstqjmvgp.
-- Original: supabase/migrations/20261020_seguranca_financeira.sql
-- Aplicada em 2026-12-08 via SQL Editor. Resultado: Success. No rows returned.
-- Adaptacao: tabelas existentes nao sao recriadas; comparacoes usam auth.uid() (UUID), nao auth.uid()::text.
CREATE EXTENSION IF NOT EXISTS postgis;

ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS address TEXT NOT NULL DEFAULT '';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS level TEXT NOT NULL DEFAULT 'Amador';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS billing_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS billing_url TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS billing_status TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS pix_br_code TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS pix_br_code_base64 TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_creation_started_at TIMESTAMPTZ;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS billing_expires_at TIMESTAMPTZ;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_billing_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_billing_url TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS abacate_status TEXT;

ALTER TABLE public.wallets ADD COLUMN IF NOT EXISTS user_id UUID UNIQUE;
ALTER TABLE public.wallets ADD COLUMN IF NOT EXISTS pending_balance NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (pending_balance >= 0);

ALTER TABLE public.payment_logs ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Contratante pode visualizar logs de suas partidas" ON payment_logs;
CREATE POLICY "Contratante pode visualizar logs de suas partidas"
ON payment_logs FOR SELECT
TO authenticated
USING (contractor_id = auth.uid());

ALTER TABLE public.wallets ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Usuário pode ler sua própria carteira" ON wallets;
CREATE POLICY "Usuário pode ler sua própria carteira"
ON wallets FOR SELECT
TO authenticated
USING (user_id = auth.uid());

ALTER TABLE public.matches ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Qualquer usuário autenticado pode ler partidas" ON matches;
CREATE POLICY "Qualquer usuário autenticado pode ler partidas"
ON matches FOR SELECT
TO authenticated, anon
USING (true);

DROP POLICY IF EXISTS "Contratante pode criar partida" ON matches;
CREATE POLICY "Contratante pode criar partida"
ON matches FOR INSERT
TO authenticated
WITH CHECK (contractor_id = auth.uid());

CREATE OR REPLACE FUNCTION proteger_edicao_partida()
RETURNS TRIGGER AS $$
BEGIN
    IF COALESCE(auth.jwt() ->> 'role', '') = 'service_role' THEN
        RETURN NEW;
    END IF;
    IF (OLD.billing_status IS DISTINCT FROM NEW.billing_status) OR
       (OLD.billing_id IS DISTINCT FROM NEW.billing_id) OR
       (OLD.billing_url IS DISTINCT FROM NEW.billing_url) OR
       (OLD.price IS DISTINCT FROM NEW.price) THEN
        RAISE EXCEPTION 'Campos financeiros só podem ser alterados pelo servidor seguro de pagamento.';
    END IF;
    IF NEW.referee_id IS NOT NULL AND OLD.referee_id IS NULL THEN
        IF OLD.status != 'aberta' THEN
            RAISE EXCEPTION 'A partida não está disponível para aceite.';
        END IF;
        IF NEW.referee_id != auth.uid() THEN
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
    v_dist_linear := COALESCE(p_distancia_km_padrao, 10.0);
    v_dist_rota := ROUND((v_dist_linear * v_fator_voo)::numeric, 2);
    v_custo_deslocamento := ROUND((v_dist_rota::numeric * v_tarifa_base_km), 2);
    distancia_linear_km := v_dist_linear;
    distancia_rota_km := v_dist_rota;
    tarifa_deslocamento := v_custo_deslocamento;
    preco_total := v_taxa_base_partida + v_custo_deslocamento;
    RETURN NEXT;
END;
$$ LANGUAGE plpgsql IMMUTABLE;
