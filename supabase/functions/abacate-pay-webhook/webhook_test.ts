import { test } from "node:test";
import assert from "node:assert/strict";
import { computeHmacSha256, handleWebhookRequest } from "./validator.ts";

const SHARED_SECRET = "apito-demo-webhook-secret-mais-de-32-caracteres";
const EVENT = JSON.stringify({
  id: "log_01JAPITO000000000000000001",
  event: "transparent.completed",
  apiVersion: 2,
  devMode: false,
  data: {
    transparent: {
      id: "pix_01JAPITO000000000000000001",
      status: "PAID",
      amount: 15000,
    },
  },
});

function mockDb() {
  const state = { calls: 0, name: "", args: {} as Record<string, unknown> };
  return {
    state,
    async rpc(name: string, args: Record<string, unknown>) {
      state.calls += 1;
      state.name = name;
      state.args = args;
      return { data: { success: true, action: "CONFIRMED" }, error: null };
    },
  };
}

async function signedRequest(body: string, overrides: { devMode?: boolean; secretHeader?: string; querySecret?: string; signatureBody?: string } = {}) {
  const signature = await computeHmacSha256(overrides.signatureBody ?? body);
  const url = new URL("https://example.supabase.co/functions/v1/abacate-pay-webhook");
  const querySecret = overrides.querySecret ?? SHARED_SECRET;
  if (querySecret) url.searchParams.set("webhookSecret", querySecret);
  const headers = new Headers({ "content-type": "application/json", "x-webhook-signature": signature });
  const secretHeader = overrides.secretHeader ?? SHARED_SECRET;
  if (secretHeader) headers.set("x-webhook-secret", secretHeader);
  return new Request(url, { method: "POST", headers, body });
}

test("confirma transparent.completed via RPC transacional e passa o valor em centavos", async () => {
  const db = mockDb();
  const req = await signedRequest(EVENT);
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET }, db);
  const result = await response.json();
  assert.equal(response.status, 200);
  assert.equal(result.success, true);
  assert.equal(db.state.calls, 1);
  assert.equal(db.state.name, "confirmar_pagamento_partida");
  assert.deepEqual(db.state.args, {
    p_billing_id: "pix_01JAPITO000000000000000001",
    p_event_id: "log_01JAPITO000000000000000001",
    p_amount_cents: 15000,
  });
});

test("rejeita corpo adulterado, mesmo com segredo de origem válido", async () => {
  const db = mockDb();
  const altered = EVENT.replace("15000", "99999");
  const req = await signedRequest(altered, { signatureBody: EVENT });
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET }, db);
  assert.equal(response.status, 401);
  assert.equal(db.state.calls, 0);
});

test("rejeita segredo compartilhado ausente", async () => {
  const db = mockDb();
  const req = await signedRequest(EVENT, { secretHeader: "", querySecret: "" });
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET }, db);
  assert.equal(response.status, 401);
  assert.equal(db.state.calls, 0);
});

test("exige correspondência dos dois meios quando header e query são enviados", async () => {
  const db = mockDb();
  const req = await signedRequest(EVENT, { secretHeader: "segredo-errado" });
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET }, db);
  assert.equal(response.status, 401);
  assert.equal(db.state.calls, 0);
});

test("ignora evento autenticado que não representa pagamento concluído", async () => {
  const db = mockDb();
  const body = JSON.stringify({ id: "log_other", event: "transparent.created", apiVersion: 2, data: {} });
  const req = await signedRequest(body);
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET }, db);
  assert.equal(response.status, 200);
  assert.equal(db.state.calls, 0);
});

test("bloqueia eventos de teste em endpoint configurado para produção", async () => {
  const db = mockDb();
  const body = EVENT.replace('"devMode":false', '"devMode":true');
  const req = await signedRequest(body);
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET, allowDevEvents: false }, db);
  assert.equal(response.status, 403);
  assert.equal(db.state.calls, 0);
});

test("aceita evento de teste somente com configuração explícita de sandbox", async () => {
  const db = mockDb();
  const body = EVENT.replace('"devMode":false', '"devMode":true');
  const req = await signedRequest(body);
  const response = await handleWebhookRequest(req, { webhookSecret: SHARED_SECRET, allowDevEvents: true }, db);
  assert.equal(response.status, 200);
  assert.equal(db.state.calls, 1);
});
