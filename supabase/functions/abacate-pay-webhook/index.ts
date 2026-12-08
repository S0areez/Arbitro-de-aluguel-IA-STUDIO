import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.0";
import { handleWebhookRequest } from "./validator.ts";

serve(async (req: Request) => {
  const supabaseUrl = Deno.env.get("SUPABASE_URL") || "";
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
  const webhookSecret = Deno.env.get("ABACATEPAY_WEBHOOK_SECRET") || "";
  const allowDevEvents = Deno.env.get("ABACATEPAY_ALLOW_DEV_EVENTS") === "true";

  if (!supabaseUrl || !serviceRoleKey || webhookSecret.length < 32) {
    return new Response(JSON.stringify({ error: "Configuração segura do webhook incompleta." }), {
      status: 500,
      headers: { "Content-Type": "application/json" },
    });
  }

  const adminClient = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  return handleWebhookRequest(req, { webhookSecret, allowDevEvents }, adminClient);
});
