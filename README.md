# Apito — marketplace de árbitros

Aplicativo Android nativo em Kotlin + Jetpack Compose. O projeto contém cliente Android, persistência local Room e backend Supabase (Auth, PostgREST e Edge Functions), com integração de cobrança PIX pela AbacatePay.

## Estado desta entrega

Esta versão corrige a autenticação persistente, usa o JWT individual nas chamadas protegidas, limita o diretório de perfis a campos não sensíveis, impede alteração de papel/perfil financeiro pelo cliente, integra aceite transacional de partidas, sincroniza check-ins/ocorrências/chat pelo backend e remove confirmações ou saldos fictícios. Atualizações de partidas agora exigem retorno de linha do PostgREST, evitando marcar como sucesso uma operação que RLS não aplicou. A emissão PIX usa reserva idempotente: respostas inconclusivas bloqueiam retry e exigem conciliação para reduzir risco de cobrança duplicada.

**Não é uma build de produção certificada e não foi possível gerar APK neste ambiente.** O container de edição não possui Android SDK, `adb`, Gradle instalado, `gradlew` ou `gradle-wrapper.jar`; também não possui acesso de rede para baixar o toolchain. Os testes locais executáveis do webhook foram rodados (7/7 aprovados). A implantação das migrations, configuração de segredos e teste em dois dispositivos ainda precisam ser feitos no projeto Supabase/AbacatePay do proprietário.

## Fluxo de demonstração para dois usuários

1. Criar duas contas reais no Supabase Auth: uma com papel `organizer` (contratante) e outra com papel `arbitro`.
2. O contratante publica uma partida. A cobrança PIX é solicitada ao servidor; o QR Code só aparece quando a Edge Function retorna os dados da AbacatePay.
3. Após o evento autenticado `transparent.completed` com status `PAID`, o webhook chama a RPC transacional `confirmar_pagamento_partida`. A partida então muda para `aberta`.
4. O árbitro encontra a partida em “Solicitações” e aceita por RPC atômica. O servidor atribui apenas um árbitro.
5. As duas contas fazem seus próprios check-ins. O árbitro pode iniciar a partida depois que ambos forem confirmados; ocorrências e mensagens são gravadas no Supabase e sincronizadas entre os aparelhos.

O app faz polling periódico do Supabase para sincronização; não é uma conexão realtime de baixa latência. O chat atualiza a cada quatro segundos enquanto a tela está aberta. Avaliações ainda são locais e não aparecem automaticamente no outro dispositivo. Para o ensaio, use o fluxo “Publicar partida” do contratante e aceite em “Solicitações” no perfil do árbitro. A contratação direta a partir do perfil do árbitro foi desativada na interface porque ainda não possui atribuição transacional compatível; use exclusivamente o fluxo de publicação e aceite. O chat e as ocorrências são remotos. O cronômetro ainda é controlado no dispositivo do árbitro e não deve ser tratado como relógio oficial compartilhado.

## Backend — implantação necessária

No painel/CLI do Supabase, aplique as migrations em ordem:

- `supabase/migrations/20261020_seguranca_financeira.sql`
- `supabase/migrations/20261022_confirmacao_transacional_pagamento.sql`
- `supabase/migrations/20261208_apito_integridade.sql`

Implante as Edge Functions. Com o Supabase CLI instalado e autenticado, a sequência é:

```bash
supabase login
supabase link --project-ref SEU_PROJECT_REF
supabase db push
supabase functions deploy criar-cobranca
supabase functions deploy abacate-pay-webhook
supabase secrets set ABACATEPAY_API_KEY=SEU_TOKEN ABACATEPAY_WEBHOOK_SECRET=SEU_SEGREDO ABACATEPAY_ALLOW_DEV_EVENTS=false
```

`SUPABASE_URL`, `SUPABASE_ANON_KEY` e `SUPABASE_SERVICE_ROLE_KEY` são variáveis fornecidas pelo ambiente das Edge Functions do Supabase. Confirme que estão disponíveis na configuração do projeto; nunca copie a `service_role` para o APK. Na AbacatePay, cadastre a URL HTTPS da função de webhook e o mesmo segredo compartilhado configurado no Supabase.

Configure os seguintes Edge Function Secrets exclusivamente no backend:

| Segredo | Finalidade |
|---|---|
| `SUPABASE_URL` | URL do projeto Supabase (variável padrão da plataforma) |
| `SUPABASE_ANON_KEY` | Chave pública do Supabase (variável padrão da plataforma) usada para validar a sessão do usuário |
| `SUPABASE_SERVICE_ROLE_KEY` | Chave administrativa fornecida ao ambiente da Edge Function; nunca inserir no APK |
| `ABACATEPAY_API_KEY` | Chave privada da API AbacatePay; nunca inserir no APK |
| `ABACATEPAY_WEBHOOK_SECRET` | Segredo aleatório com pelo menos 32 caracteres, idêntico na configuração do webhook e no secret do Supabase |
| `ABACATEPAY_ALLOW_DEV_EVENTS` | `true` apenas no sandbox; `false` ou ausente em produção |

Registre no painel AbacatePay o endpoint público HTTPS da função `abacate-pay-webhook`. O contrato espera eventos v2 `transparent.completed`; eventos `devMode=true` são rejeitados por padrão. Use uma conta/credencial de sandbox para ensaio e só habilite produção após concluir a verificação comercial e os requisitos do provedor. A conta do gateway e suas chaves devem pertencer ao titular ou à empresa legalmente habilitada que opera o serviço, conforme os termos do provedor; não use identidade de terceiros sem autorização nem tente contornar verificações de titularidade.

## Limites financeiros desta versão

- A tela PIX exibe o QR Code retornado pela AbacatePay e não possui botão de simulação.
- A confirmação do pagamento depende do webhook assinado e da RPC transacional; abrir a tela, copiar o código ou terminar uma partida não confirma pagamento.
- Custódia/escrow, split, reembolso e repasse ao árbitro não foram implementados.
- Saques PIX estão desabilitados. A carteira é informativa e não representa saldo liquidado ou transferível.
- Uma partida paga não pode ser cancelada pelo cliente enquanto não houver fluxo de reembolso.
- Uma falha ambígua na criação PIX (`CREATING`/`RECONCILIATION_REQUIRED`) não libera nova tentativa automática; o operador deve conciliar no painel do provedor antes de qualquer nova cobrança. Retry manual só ocorre após rejeição explícita e estado `ERROR`.

## Localização e mapas

A partida aceita endereço/local digitado manualmente. A integração de mapa e geocodificação ficou fora desta entrega; não é necessária para o teste de dois usuários.

## Build Android

Requisitos: Android Studio/SDK API 36, JDK 21 e Gradle 9.3.1. Depois de restaurar/gerar os arquivos padrão do Gradle Wrapper e configurar o SDK:

```bash
./gradlew assembleDebug
```

O artefato esperado é `app/build/outputs/apk/debug/app-debug.apk`. Esta pasta de trabalho não inclui um APK pronto porque não foi possível compilar neste container.

## Testes disponíveis

Com Node.js 22 ou superior:

```bash
node --experimental-strip-types --test supabase/functions/abacate-pay-webhook/webhook_test.ts
```

Os testes executáveis cobrem HMAC, segredo de origem, payload v2, sandbox e encaminhamento da confirmação para a RPC (7/7); a política Kotlin que bloqueia cobranças duplicadas passou em 8/8 verificações isoladas. O validador TypeScript passou em modo estrito. O script PL/pgSQL foi corrigido estruturalmente, mas não executado. Esses testes não substituem um teste de integração real com Supabase/AbacatePay nem o ensaio simultâneo em dois dispositivos.
