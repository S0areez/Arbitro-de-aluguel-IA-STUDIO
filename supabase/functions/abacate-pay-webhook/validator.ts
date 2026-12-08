/**
 * Validação do webhook v2 da AbacatePay.
 * Segredo compartilhado (URL/header) autentica a origem; a chave pública fixa
 * abaixo valida a assinatura HMAC-SHA256 do corpo bruto, conforme o contrato v2.
 */

export interface WebhookAuthResult {
  ok: boolean;
  status: number;
  error?: string;
}

export interface WebhookValidationResult {
  ok: boolean;
  status: number;
  error?: string;
  isBillingPaid: boolean;
  event?: string;
  billingId?: string;
  amount?: number;
  eventId?: string;
  devMode?: boolean;
}

export const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-webhook-secret, x-webhook-signature",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

// Chave pública oficial usada pela AbacatePay para a assinatura HMAC dos webhooks.
// Não é segredo da conta nem substitui ABACATEPAY_WEBHOOK_SECRET.
export const ABACATEPAY_HMAC_PUBLIC_KEY =
  "t9dXRhHHo3yDEj5pVDYz0frf7q6bMKyMRmxxCPIPp3RCplBfXRxqlC6ZpiWmOqj4L63qEaeUOtrCI8P0VMUgo6iIga2ri9ogaHFs0WIIywSMg0q7RmBfybe1E5XJcfC4IW3alNqym0tXoAKkzvfEjZxV6bE0oG2zJrNNYmUCKZyV0KZ3JS8Votf9EAWWYdiDkMkpbMdPggfh1EqHlVkMiTady6jOR3hyzGEHrIz2Ret0xHKMbiqkr9HS1JhNHDX9";

export function timingSafeEqualStr(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let difference = 0;
  for (let i = 0; i < a.length; i++) {
    difference |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return difference === 0;
}

export async function computeHmacSha256(
  rawBody: string | Uint8Array,
): Promise<string> {
  const bodyBytes = typeof rawBody === "string" ? new TextEncoder().encode(rawBody) : rawBody;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(ABACATEPAY_HMAC_PUBLIC_KEY),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key, bodyBytes));
  let binary = "";
  for (const byte of signature) binary += String.fromCharCode(byte);
  return btoa(binary);
}

function headerValue(headers: Headers | Record<string, string | null | undefined>, name: string): string | null {
  if (headers instanceof Headers) return headers.get(name);
  const h = headers as Record<string, string | null | undefined>;
  return h[name.toLowerCase()] ?? h[name] ?? null;
}

/** Aceita o segredo compartilhado no header oficial ou no parâmetro da URL.
 * Se os dois forem enviados, ambos precisam corresponder ao segredo configurado.
 */
export function validateWebhookOriginAuth(
  method: string,
  urlStr: string,
  headers: Headers | Record<string, string | null | undefined>,
  expectedSecret: string | undefined,
): WebhookAuthResult {
  if (method === "OPTIONS") return { ok: true, status: 200 };
  if (method !== "POST") {
    return { ok: false, status: 405, error: "O webhook aceita apenas POST." };
  }
  if (!expectedSecret || expectedSecret.trim().length < 32) {
    return { ok: false, status: 500, error: "ABACATEPAY_WEBHOOK_SECRET ausente ou menor que 32 caracteres." };
  }

  let querySecret: string | null;
  try {
    querySecret = new URL(urlStr).searchParams.get("webhookSecret");
  } catch {
    return { ok: false, status: 400, error: "URL de webhook inválida." };
  }

  const suppliedHeader = headerValue(headers, "x-webhook-secret");
  const suppliedQuery = querySecret;
  if (!suppliedHeader && !suppliedQuery) {
    return { ok: false, status: 401, error: "Segredo do webhook ausente." };
  }
  if (suppliedHeader && !timingSafeEqualStr(suppliedHeader, expectedSecret)) {
    return { ok: false, status: 401, error: "X-Webhook-Secret inválido." };
  }
  if (suppliedQuery && !timingSafeEqualStr(suppliedQuery, expectedSecret)) {
    return { ok: false, status: 401, error: "Parâmetro webhookSecret inválido." };
  }
  return { ok: true, status: 200 };
}

export async function verifyWebhookHmacSignature(
  headers: Headers | Record<string, string | null | undefined>,
  rawBody: string | Uint8Array,
): Promise<WebhookAuthResult> {
  const suppliedSignature = headerValue(headers, "x-webhook-signature");
  if (!suppliedSignature) {
    return { ok: false, status: 401, error: "X-Webhook-Signature ausente." };
  }
  const expectedSignature = await computeHmacSha256(rawBody);
  const normalized = suppliedSignature.trim().replace(/^sha256=/i, "");
  if (!timingSafeEqualStr(normalized, expectedSignature)) {
    return { ok: false, status: 401, error: "Assinatura HMAC inválida para o corpo recebido." };
  }
  return { ok: true, status: 200 };
}

export function validateWebhookPayload(rawBody: string, allowDevEvents = false): WebhookValidationResult {
  let parsed: any;
  try {
    parsed = JSON.parse(rawBody);
  } catch {
    return { ok: false, status: 400, isBillingPaid: false, error: "JSON malformado." };
  }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    return { ok: false, status: 400, isBillingPaid: false, error: "Payload inválido." };
  }

  const eventName = typeof parsed.event === "string" ? parsed.event.trim() : "";
  if (!eventName) {
    return { ok: false, status: 400, isBillingPaid: false, error: "Campo event ausente." };
  }
  if (eventName !== "transparent.completed") {
    return { ok: true, status: 200, isBillingPaid: false, event: eventName };
  }

  const eventId = typeof parsed.id === "string" ? parsed.id.trim() : "";
  const transparent = parsed?.data?.transparent;
  if (!eventId || !transparent || typeof transparent !== "object" || Array.isArray(transparent)) {
    return { ok: false, status: 400, isBillingPaid: false, event: eventName, error: "Envelope v2 incompleto." };
  }

  const devMode = parsed.devMode === true;
  if (devMode && !allowDevEvents) {
    return { ok: false, status: 403, isBillingPaid: false, event: eventName, error: "Evento de teste bloqueado neste endpoint de produção." };
  }

  const billingId = typeof transparent.id === "string" ? transparent.id.trim() : "";
  if (!billingId) {
    return { ok: false, status: 400, isBillingPaid: false, event: eventName, error: "ID da transação PIX ausente." };
  }
  if (transparent.status !== "PAID") {
    // Evento válido, porém ainda não liquidado: nunca confirmar por aproximação.
    return { ok: true, status: 200, isBillingPaid: false, event: eventName, devMode };
  }

  const amount = typeof transparent.amount === "number" && Number.isSafeInteger(transparent.amount)
    ? transparent.amount
    : undefined;
  if (amount === undefined || amount <= 0) {
    return { ok: false, status: 400, isBillingPaid: false, event: eventName, error: "Valor em centavos ausente ou inválido." };
  }

  return { ok: true, status: 200, isBillingPaid: true, event: eventName, billingId, amount, eventId, devMode };
}

export async function handleWebhookRequest(
  req: Request,
  env: { webhookSecret?: string; allowDevEvents?: boolean },
  dbClient?: { rpc: (name: string, args: Record<string, unknown>) => Promise<{ data: any; error: any }> },
): Promise<Response> {
  const jsonResponse = (body: unknown, status: number) => new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });

  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  const originAuth = validateWebhookOriginAuth(req.method, req.url, req.headers, env.webhookSecret);
  if (!originAuth.ok) return jsonResponse({ error: originAuth.error }, originAuth.status);

  let rawBytes: Uint8Array;
  try {
    rawBytes = new Uint8Array(await req.arrayBuffer());
  } catch {
    return jsonResponse({ error: "Não foi possível ler o corpo do webhook." }, 400);
  }

  const signatureAuth = await verifyWebhookHmacSignature(req.headers, rawBytes);
  if (!signatureAuth.ok) return jsonResponse({ error: signatureAuth.error }, signatureAuth.status);

  const rawBody = new TextDecoder().decode(rawBytes);
  const payload = validateWebhookPayload(rawBody, env.allowDevEvents === true);
  if (!payload.ok) return jsonResponse({ error: payload.error }, payload.status);
  if (!payload.isBillingPaid) {
    return jsonResponse({ message: "Evento autenticado sem confirmação de pagamento.", event: payload.event }, 200);
  }
  if (!dbClient) return jsonResponse({ error: "Backend de confirmação indisponível." }, 500);

  const { data, error } = await dbClient.rpc("confirmar_pagamento_partida", {
    p_billing_id: payload.billingId,
    p_event_id: payload.eventId,
    p_amount_cents: payload.amount,
  });
  if (error) {
    // Resposta não-2xx instrui o provedor a reenviar o evento; não confirmar localmente.
    return jsonResponse({ error: "A confirmação transacional falhou e será reprocessada." }, 409);
  }
  return jsonResponse({ success: true, result: data }, 200);
}
