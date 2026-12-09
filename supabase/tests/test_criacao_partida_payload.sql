-- Reprodução do erro 22P02 na criação de partida (Postgres 16 local).
-- Rode com: psql -d <banco> -f test_criacao_partida_payload.sql
-- Não toca no Supabase real. As tabelas criadas aqui imitam as variantes
-- plausíveis da tabela `matches` do projeto (o DDL real pré-existe e não
-- está versionado no repo).
--
-- Resultado esperado (confirmado em 2026-12-09):
--   * payload do app ANTES da correção ("duration": 1.0, "modality": "Society 7")
--     -> 22P02 em matches_e (duration INTEGER) e em matches_f (modality ENUM).
--   * payload do script de teste de 2026-12-08 ("duration": 1, "modality": "Futebol")
--     -> OK em todas as variantes.
--   * payload do app DEPOIS da correção ("duration": 1, "modality": "Society")
--     -> OK em matches_b (UUID/TEXT/NUMERIC, o schema das migrations).
--   * "date": "2026-12-09 20:30:00" é aceito por TEXT, DATE e TIMESTAMPTZ.

DROP TABLE IF EXISTS matches_a, matches_b, matches_c, matches_d, matches_e, matches_f;
DROP TYPE IF EXISTS modality_enum;

CREATE TABLE matches_a (id TEXT PRIMARY KEY, contractor_id TEXT NOT NULL, contractor_name TEXT NOT NULL DEFAULT '', referee_id TEXT, location TEXT NOT NULL DEFAULT '', address TEXT NOT NULL DEFAULT '', modality TEXT NOT NULL DEFAULT 'society', price NUMERIC(12,2) NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'awaiting_payment', duration NUMERIC(8,2) NOT NULL DEFAULT 1, date TEXT NOT NULL DEFAULT '', level TEXT NOT NULL DEFAULT 'Amador', latitude DOUBLE PRECISION, longitude DOUBLE PRECISION, contractor_checkin BOOLEAN NOT NULL DEFAULT FALSE, referee_checkin BOOLEAN NOT NULL DEFAULT FALSE, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW());
CREATE TABLE matches_b (id UUID PRIMARY KEY, contractor_id UUID NOT NULL, contractor_name TEXT NOT NULL DEFAULT '', referee_id UUID, location TEXT NOT NULL DEFAULT '', address TEXT NOT NULL DEFAULT '', modality TEXT NOT NULL DEFAULT 'society', price NUMERIC(12,2) NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'awaiting_payment', duration NUMERIC(8,2) NOT NULL DEFAULT 1, date TEXT NOT NULL DEFAULT '', level TEXT NOT NULL DEFAULT 'Amador', latitude DOUBLE PRECISION, longitude DOUBLE PRECISION, contractor_checkin BOOLEAN NOT NULL DEFAULT FALSE, referee_checkin BOOLEAN NOT NULL DEFAULT FALSE, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW());
CREATE TABLE matches_c (LIKE matches_b INCLUDING ALL);
ALTER TABLE matches_c ALTER COLUMN date DROP DEFAULT;
ALTER TABLE matches_c ALTER COLUMN date TYPE DATE USING date::date;
CREATE TABLE matches_d (LIKE matches_b INCLUDING ALL);
ALTER TABLE matches_d ALTER COLUMN date DROP DEFAULT;
ALTER TABLE matches_d ALTER COLUMN date TYPE TIMESTAMPTZ USING date::timestamptz;
CREATE TABLE matches_e (LIKE matches_b INCLUDING ALL);
ALTER TABLE matches_e ALTER COLUMN duration TYPE INTEGER USING duration::integer;
CREATE TYPE modality_enum AS ENUM ('Futebol', 'Futsal', 'Society');
CREATE TABLE matches_f (LIKE matches_b INCLUDING ALL);
ALTER TABLE matches_f ALTER COLUMN modality DROP DEFAULT;
ALTER TABLE matches_f ALTER COLUMN modality TYPE modality_enum USING modality::modality_enum;

-- Payload do app ANTES da correção: deve falhar com 22P02 em matches_e e matches_f.
INSERT INTO matches_e SELECT * FROM jsonb_populate_record(null::matches_e, '{"id":"33333333-3333-4333-8333-333333333333","contractor_id":"22222222-2222-4222-8222-222222222222","contractor_name":"Teste","location":"Arena Teste","address":"Rua Teste, 100","modality":"Futebol","price":115.0,"status":"awaiting_payment","duration":1.0,"date":"2026-12-09 20:30:00","level":"Amador","contractor_checkin":false,"referee_checkin":false,"created_at":"2026-12-09T20:30:00Z"}'::jsonb);
INSERT INTO matches_f SELECT * FROM jsonb_populate_record(null::matches_f, '{"id":"66666666-6666-4666-8666-666666666666","contractor_id":"22222222-2222-4222-8222-222222222222","contractor_name":"Teste","location":"Arena Teste","address":"Rua Teste, 100","modality":"Society 7","price":115.0,"status":"awaiting_payment","duration":1,"date":"2026-12-09","level":"Amador","contractor_checkin":false,"referee_checkin":false,"created_at":"2026-12-09T20:30:00Z"}'::jsonb);

-- Payload do app DEPOIS da correção: deve inserir em matches_b.
INSERT INTO matches_b SELECT * FROM jsonb_populate_record(null::matches_b, '{"id":"88888888-8888-4888-8888-888888888888","contractor_id":"22222222-2222-4222-8222-222222222222","contractor_name":"Teste","location":"Arena Teste","address":"Av. Paulista, 1578 - Sao Paulo","modality":"Society","price":115.0,"status":"awaiting_payment","duration":1,"date":"2026-12-09 20:30:00","level":"Amador","latitude":-23.5614,"longitude":-46.6559,"contractor_checkin":false,"referee_checkin":false,"created_at":"2026-12-09T20:30:00Z"}'::jsonb);

SELECT 'matches_b (payload corrigido)', count(*) FROM matches_b;
