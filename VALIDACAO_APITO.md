# Relatório de validação — Apito

**Data da revisão:** 08/12/2026  
**Pacote:** projeto Android + Supabase, fontes corrigidas  
**Status:** **não aprovado para produção ainda**. A entrega reduz falhas críticas e prepara o fluxo de demonstração, mas não substitui deploy real, compilação Android e teste com dois aparelhos.

## 1. Escopo corrigido

- Sessão Supabase: persistência cifrada do access token e refresh token com Android Keystore; renovação serializada; chamadas REST e Edge Function usam JWT individual do usuário.
- Autorização: papel de conta é derivado do perfil remoto; troca de papel local recusada; a listagem de partidas abertas é restrita a árbitros; partidas privadas ficam visíveis aos participantes.
- Integridade de partidas: publicação sem árbitro atribuído; aceite do árbitro por RPC atômica; permissões de atualização limitadas a status e check-ins; eventos e mensagens sincronizados pelo Supabase.
- Persistência: Room funciona como cache local, não como fonte de verdade compartilhada; falhas nas operações remotas não são tratadas como sucesso local. Atualizações PATCH exigem `return=representation` e pelo menos uma linha retornada, evitando falso sucesso quando RLS não altera registro algum.
- Cobrança: criação PIX somente pela Edge Function; valor e titular são lidos no servidor; reserva impede chamadas concorrentes; QR Code só vem da resposta real do provedor; pagamento só é confirmado por webhook assinado e RPC transacional idempotente. Timeout, HTTP 5xx, resposta incompleta ou falha ao persistir a cobrança deixam o estado em conciliação e bloqueiam uma segunda cobrança; retry só é liberado após rejeição explícita 4xx.
- Segurança financeira: removidos saldo/crédito/saque fictícios; saques, custódia, split, reembolso e repasse ao árbitro não estão implementados e não são anunciados como funcionais.
- Conteúdo de demonstração: removida a geração de perfis, partidas, avaliações e transações fictícias; defaults de preço/nota não fabricam dados.
- Localização: endereço manual; sem mapa, geocodificação ou cobrança de distância.
- Fluxo antigo de contratação direta pelo perfil do árbitro: botão desativado até existir uma implementação transacional compatível.

## 2. Resultado dos testes executados neste ambiente

| Verificação | Resultado |
|---|---:|
| Testes automatizados do webhook v2 | **7/7 aprovados** |
| Política Kotlin de primeira tentativa/retry PIX (execução isolada da classe pura) | **8/8 verificações aprovadas** |
| TypeScript strict em `validator.ts` | **Aprovado** |
| Estrutura do script SQL de testes (declarações e tipos dos IDs) | **Corrigida por inspeção estática; não executada no PostgreSQL** |
| Verificação estrutural de Kotlin (uma declaração `package` por arquivo; sem `taxId` residual) | **Aprovado** |
| Busca de segredos privados no código Android | **Nenhum encontrado** |
| Parse de `supabase/config.toml` e flags JWT das Edge Functions | **Aprovado** |
| Compilação Kotlin/Android | **Não executada** — ambiente sem SDK Android e dependências Gradle |
| Execução das migrations/RPCs em PostgreSQL | **Não executada** — sem `psql`/Supabase CLI e sem conexão ao projeto |
| Pagamento real/sandbox AbacatePay | **Não executado** — faltam credenciais e configuração do webhook do proprietário |
| Teste simultâneo em dois dispositivos físicos | **Não executado** — sem aparelhos/emulador disponíveis |

## 3. Bloqueadores antes de apresentar com cobrança real

1. Aplicar as três migrations em ambiente Supabase de teste e confirmar que todas terminam sem erro.
2. Implantar `criar-cobranca` e `abacate-pay-webhook`; confirmar que o runtime injeta as variáveis Supabase padrão.
3. Configurar `ABACATEPAY_API_KEY`, `ABACATEPAY_WEBHOOK_SECRET` (mínimo 32 caracteres) e `ABACATEPAY_ALLOW_DEV_EVENTS=true` apenas no sandbox. Nunca enviar `service_role` ou chave privada para o APK ou para o chat.
4. Cadastrar o endpoint HTTPS do webhook no painel AbacatePay e testar uma cobrança sandbox ponta a ponta. O evento deve atualizar `abacate_status=PAID` e `status=aberta` somente via RPC.
5. Gerar o APK debug com Android Studio/SDK e testar login/cadastro, recuperação da sessão, publicação, pagamento, aceite concorrente, check-ins, início, mensagens e ocorrências em dois aparelhos.
6. Só depois de homologar sandbox, mudar as credenciais e configuração para produção. O código atual não implementa custódia, split, reembolso ou payout.

## 4. Roteiro de homologação em dois aparelhos

**Aparelho A — contratante**

1. Criar/entrar em uma conta Supabase com papel contratante.
2. Publicar partida com local/endereço, data futura e duração inteira de 1 a 8 horas.
3. Confirmar que a tela mostra QR Code retornado pela AbacatePay sandbox, sem botão de simulação.
4. Pagar usando o fluxo oficial de sandbox e aguardar a confirmação do webhook.
5. Confirmar que a partida aparece aberta e que a tela não declara pagamento antes do status remoto `PAID`.

**Aparelho B — árbitro**

1. Criar/entrar em outra conta Supabase com papel árbitro.
2. Encontrar a partida aberta e aceitar.
3. Repetir o aceite em uma segunda sessão concorrente: somente uma conta pode ficar atribuída.
4. Fazer check-in no aparelho do árbitro.

**Voltar ao aparelho A**

1. Confirmar a atualização de árbitro e check-ins após o polling.
2. Fazer o check-in do contratante.
3. No aparelho B, iniciar a partida; registrar uma ocorrência e enviar mensagem.
4. Confirmar que a ocorrência e a mensagem aparecem no aparelho A. Repetir com a partida finalizada.

## 5. Limitações conhecidas

- O APK não foi gerado. O projeto não inclui `gradlew` nem `gradle-wrapper.jar`; também não há Android SDK/`ANDROID_HOME`, `adb`, Gradle instalado ou rede disponível para baixar o toolchain neste ambiente. Portanto, não foi possível atestar que as 46 fontes Kotlin compilam como aplicativo Android.
- A pasta `supabase/tests/test_confirmar_pagamento_partida.sql` teve as declarações PL/pgSQL e os tipos dos IDs corrigidos, mas não foi executada aqui por ausência de PostgreSQL/Supabase CLI. Os cenários ainda precisam ser homologados no projeto Supabase.
- Sincronização entre dispositivos usa polling periódico, não Realtime.
- Cronômetro é local ao dispositivo do árbitro; não é relógio oficial sincronizado.
- Carteira é apenas informativa; avaliações permanecem apenas no dispositivo e não são sincronizadas; saque PIX, repasse, split, custódia e reembolso ainda não existem.
- Mapas/geocodificação ficaram fora do escopo; endereço é digitado manualmente.

**Conclusão:** este ZIP contém uma versão-fonte corrigida e testada parcialmente. Não deve ser descrito como APK de produção nem como integração AbacatePay/Supabase homologada até a execução dos passos acima.
