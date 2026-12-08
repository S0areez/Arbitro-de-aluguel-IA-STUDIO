import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.0";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ success: false, error: "Método não permitido." }, 405);

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL") || "";
    const supabaseAnonKey = Deno.env.get("SUPABASE_ANON_KEY") || "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
    const abacateApiKey = Deno.env.get("ABACATEPAY_API_KEY") || "";

    if (!supabaseUrl || !supabaseAnonKey || !serviceRoleKey || !abacateApiKey) {
      return json({ success: false, error: "Configuração de servidor incompleta." }, 500);
    }

    const authorization = req.headers.get("Authorization");
    if (!authorization?.startsWith("Bearer ")) {
      return json({ success: false, error: "Sessão do usuário ausente." }, 401);
    }

    const token = authorization.slice("Bearer ".length).trim();
    if (!token) return json({ success: false, error: "Sessão do usuário ausente." }, 401);

    const userClient = createClient(supabaseUrl, supabaseAnonKey, {
      global: { headers: { Authorization: authorization } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    // getUser() sem argumento usa a sessão armazenada, que não existe com
    // persistSession: false — por isso um JWT válido era rejeitado com 401.
    // Passar o token do header valida a sessão do chamador.
    const { data: { user }, error: userError } = await userClient.auth.getUser(token);
    if (userError || !user) return json({ success: false, error: "Sessão inválida ou expirada." }, 401);

    const body = await req.json().catch(() => null);
    const matchId = typeof body?.matchId === "string" ? body.matchId.trim() : "";
    if (!matchId) return json({ success: false, error: "matchId é obrigatório." }, 400);

    const admin = createClient(supabaseUrl, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const { data: match, error: matchError } = await admin
      .from("matches")
      .select("id,contractor_id,contractor_name,referee_id,modality,date,price,status,abacate_billing_id,abacate_status")
      .eq("id", matchId)
      .maybeSingle();

    if (matchError || !match) return json({ success: false, error: "Partida não encontrada." }, 404);
    if (match.contractor_id !== user.id) {
      return json({ success: false, error: "Somente o contratante proprietário pode gerar esta cobrança." }, 403);
    }
    if (match.referee_id) return json({ success: false, error: "Esta partida já foi atribuída a um árbitro." }, 409);
    if (match.status !== "awaiting_payment" && match.status !== "pendente") {
      return json({ success: false, error: "A partida não está aguardando pagamento." }, 409);
    }
    if (match.abacate_billing_id || match.abacate_status === "PAID") {
      return json({ success: false, error: "Esta partida já possui uma cobrança associada. Não crie outra." }, 409);
    }

    const amountCents = Math.round(Number(match.price) * 100);
    if (!Number.isSafeInteger(amountCents) || amountCents < 100) {
      return json({ success: false, error: "Valor de cobrança inválido." }, 400);
    }

    // Reserva transacional: duas requisições simultâneas não conseguem emitir duas cobranças.
    const { data: reserved, error: reserveError } = await admin.rpc(
      "apito_reservar_criacao_cobranca",
      { p_match_id: match.id },
    );
    if (reserveError || reserved !== true) {
      return json({ success: false, error: "Esta partida já possui uma cobrança em criação ou vinculada." }, 409);
    }

    const description = `Arbitragem ${String(match.modality || "esportiva").toUpperCase()} - ${String(match.date || "Apito")}`.slice(0, 100);
    const gatewayResponse = await fetch("https://api.abacatepay.com/v2/transparents/create", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${abacateApiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        method: "PIX",
        data: { amount: amountCents, description, expiresIn: 1800 },
      }),
      signal: AbortSignal.timeout(15_000),
    });

    const gatewayJson = await gatewayResponse.json().catch(() => null);
    const payment = gatewayJson?.data;
    if (!gatewayResponse.ok) {
      // 4xx é rejeição explícita do pedido. 5xx/timeout/resposta truncada não
      // prova que o gateway deixou de criar a cobrança: bloquear retry evita PIX duplicado.
      const definitiveRejection = gatewayResponse.status >= 400 && gatewayResponse.status < 500;
      if (definitiveRejection) {
        await admin.from("matches").update({
          abacate_status: "ERROR",
          abacate_creation_started_at: null,
        }).eq("id", match.id);
      } else {
        await admin.from("matches").update({
          abacate_status: "RECONCILIATION_REQUIRED",
        }).eq("id", match.id);
      }
      console.error("Resposta de falha do gateway AbacatePay", {
        matchId,
        status: gatewayResponse.status,
        definitiveRejection,
      });
      return json({
        success: false,
        error: definitiveRejection
          ? "A AbacatePay rejeitou a solicitação. Verifique os dados e tente novamente."
          : "A resposta da AbacatePay foi inconclusiva. Não tente gerar outro PIX; a cobrança precisa ser conciliada pelo suporte.",
        reconciliationRequired: !definitiveRejection,
      }, 502);
    }

    if (!payment?.id || !payment?.brCode) {
      await admin.from("matches").update({
        abacate_status: "RECONCILIATION_REQUIRED",
      }).eq("id", match.id);
      console.error("Resposta 2xx sem os dados mínimos da cobrança", { matchId });
      return json({
        success: false,
        error: "A AbacatePay respondeu sem os dados da cobrança. Não gere outro PIX; solicite conciliação antes de continuar.",
        reconciliationRequired: true,
      }, 502);
    }

    const { error: persistError } = await admin
      .from("matches")
      .update({
        abacate_billing_id: payment.id,
        abacate_billing_url: null,
        abacate_status: payment.status || "PENDING",
        abacate_creation_started_at: null,
        pix_br_code: payment.brCode,
        pix_br_code_base64: payment.brCodeBase64 || null,
        billing_expires_at: payment.expiresAt || null,
      })
      .eq("id", match.id)
      .eq("contractor_id", user.id);

    if (persistError) {
      // O gateway pode ter criado a cobrança: não gere outra automaticamente.
      console.error("Cobrança criada, mas falhou a persistência no banco", { matchId, billingId: payment.id, persistError });
      return json({ success: false, error: "Cobrança criada no provedor, mas não foi possível vinculá-la à partida. Contate o suporte antes de tentar novamente." }, 500);
    }

    const { error: logError } = await admin.from("payment_logs").insert({
      match_id: match.id,
      contractor_id: user.id,
      billing_id: payment.id,
      amount_cents: amountCents,
      status: payment.status || "PENDING",
      event_type: "transparent.created",
    });
    if (logError) console.error("Falha ao registrar log de criação da cobrança", logError);

    return json({
      success: true,
      billingId: payment.id,
      brCode: payment.brCode,
      brCodeBase64: payment.brCodeBase64 || null,
      amount: amountCents,
      status: payment.status || "PENDING",
      expiresAt: payment.expiresAt || null,
      devMode: gatewayJson?.devMode ?? false,
    });
  } catch (error) {
    console.error("Erro interno ao criar cobrança", error);
    return json({ success: false, error: "Erro interno ao gerar cobrança PIX." }, 500);
  }
});
