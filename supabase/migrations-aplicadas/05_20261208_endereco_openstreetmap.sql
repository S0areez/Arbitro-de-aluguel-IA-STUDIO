-- Migration 5 — endereço com OpenStreetMap, sem Google e sem chave paga.
-- Problema: o endereço digitado no app era descartado na gravação remota
-- (ApitoRepository.createMatch enviava address = ""), e não havia
-- latitude/longitude na tabela matches. O endereço era só texto livre,
-- sem coordenadas para mapa, rota ou distância.
-- Correção: adiciona latitude/longitude (nullable) em matches e inclui
-- essas colunas na concessão de INSERT do participante, para o app
-- conseguir gravá-las via PostgREST como usuário autenticado.
-- Geocodificação e mapa são gratuitos, fora do banco: busca de endereço
-- via Nominatim (OpenStreetMap, sem chave, política de 1 req/s, com
-- User-Agent identificando o app) e abertura do local no mapa externo
-- via link do OpenStreetMap — nenhuma API do Google, nenhuma cobrança.
-- Se o usuário digitar o endereço sem escolher uma sugestão, latitude e
-- longitude ficam nulas e o endereço vai como texto, como antes.
-- Aplicada em 2026-12-08 via SQL Editor no projeto loueswohgxxhstqjmvgp.

BEGIN;

ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;

REVOKE ALL ON TABLE public.matches FROM PUBLIC, anon, authenticated;
GRANT SELECT ON TABLE public.matches TO authenticated;
GRANT INSERT (id, contractor_id, contractor_name, location, address, latitude, longitude, modality, price, status, duration, date, level) ON TABLE public.matches TO authenticated;
GRANT UPDATE (status, contractor_checkin, referee_checkin) ON TABLE public.matches TO authenticated;

COMMIT;
