// Cipher Talk — guest session provisioning.
//
// Creates a guest account, device, public crypto material and a 30-day guest
// session, then mints a short-lived JWT so PostgREST/RLS can identify the
// guest. Supabase Auth is intentionally not used for guests.
//
// Deploy: supabase functions deploy guest-session --no-verify-jwt
// Secret: supabase secrets set SUPABASE_JWT_SECRET=<project JWT secret>

import { createClient } from "npm:@supabase/supabase-js@2";
import { SignJWT } from "npm:jose@5";

const MAX_BODY_BYTES = 64 * 1024;
const MAX_ONE_TIME_PREKEYS = 100;
const GUEST_TOKEN_TTL_SECONDS = 3600;
const RATE_LIMIT_PER_HOUR = 10;
const PLATFORMS = new Set(["android", "ios", "windows", "macos", "linux", "web"]);

function corsHeaders(): HeadersInit {
  return {
    "access-control-allow-origin": Deno.env.get("ALLOWED_ORIGIN") ?? "*",
    "access-control-allow-headers": "authorization, x-client-info, apikey, content-type",
    "access-control-allow-methods": "POST, OPTIONS",
    "access-control-max-age": "86400",
  };
}

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders(), "content-type": "application/json; charset=utf-8" },
  });
}

function error(status: number, code: string, message: string): Response {
  return json(status, { error: code, message });
}

function decodeBase64(value: unknown, expectedLength: number): Uint8Array | null {
  if (typeof value !== "string" || value.length === 0) return null;
  try {
    const binary = atob(value);
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
    return bytes.length === expectedLength ? bytes : null;
  } catch {
    return null;
  }
}

function toBytea(bytes: Uint8Array): string {
  let hex = "";
  for (const byte of bytes) hex += byte.toString(16).padStart(2, "0");
  return `\\x${hex}`;
}

function stringField(value: unknown, min: number, max: number): string | null {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length >= min && trimmed.length <= max ? trimmed : null;
}

type OneTimePrekey = { key_id: number; public_key: string };

function parseOneTimePrekeys(value: unknown): OneTimePrekey[] | null {
  if (!Array.isArray(value) || value.length < 1 || value.length > MAX_ONE_TIME_PREKEYS) {
    return null;
  }
  const seen = new Set<number>();
  const result: OneTimePrekey[] = [];
  for (const item of value) {
    if (typeof item !== "object" || item === null) return null;
    const keyId = (item as Record<string, unknown>).key_id;
    if (typeof keyId !== "number" || !Number.isInteger(keyId) || keyId < 1) return null;
    if (seen.has(keyId)) return null;
    seen.add(keyId);
    const bytes = decodeBase64((item as Record<string, unknown>).public_key, 32);
    if (bytes === null) return null;
    result.push({ key_id: keyId, public_key: toBytea(bytes) });
  }
  return result;
}

Deno.serve(async (request: Request): Promise<Response> => {
  if (request.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: corsHeaders() });
  }
  if (request.method !== "POST") {
    return error(405, "method_not_allowed", "Use POST");
  }

  const raw = await request.text();
  if (new TextEncoder().encode(raw).length > MAX_BODY_BYTES) {
    return error(413, "payload_too_large", "Request body is too large");
  }

  let body: Record<string, unknown>;
  try {
    const parsed = JSON.parse(raw);
    if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
      return error(400, "invalid_body", "Expected a JSON object");
    }
    body = parsed as Record<string, unknown>;
  } catch {
    return error(400, "invalid_json", "Malformed JSON");
  }

  const displayName = stringField(body.display_name, 1, 64);
  if (displayName === null) {
    return error(422, "invalid_display_name", "display_name must be 1..64 characters");
  }

  const device = body.device;
  if (typeof device !== "object" || device === null || Array.isArray(device)) {
    return error(422, "invalid_device", "device object is required");
  }
  const deviceRecord = device as Record<string, unknown>;
  const deviceName = stringField(deviceRecord.name, 1, 64);
  const platform = deviceRecord.platform;
  if (deviceName === null) {
    return error(422, "invalid_device_name", "device.name must be 1..64 characters");
  }
  if (typeof platform !== "string" || !PLATFORMS.has(platform)) {
    return error(422, "invalid_platform", "Unsupported device.platform");
  }

  const identityKey = decodeBase64(deviceRecord.identity_key_public, 32);
  const signingKey = decodeBase64(deviceRecord.signing_key_public, 32);
  const signedPrekey = deviceRecord.signed_prekey;
  if (identityKey === null || signingKey === null) {
    return error(422, "invalid_keys", "Identity and signing keys must be 32 bytes");
  }
  if (typeof signedPrekey !== "object" || signedPrekey === null) {
    return error(422, "invalid_signed_prekey", "device.signed_prekey is required");
  }
  const signedPrekeyRecord = signedPrekey as Record<string, unknown>;
  const signedPrekeyId = signedPrekeyRecord.id;
  if (typeof signedPrekeyId !== "number" || !Number.isInteger(signedPrekeyId) || signedPrekeyId < 1) {
    return error(422, "invalid_signed_prekey", "signed_prekey.id must be a positive integer");
  }
  const signedPrekeyPublic = decodeBase64(signedPrekeyRecord.public_key, 32);
  const signedPrekeySignature = decodeBase64(signedPrekeyRecord.signature, 64);
  if (signedPrekeyPublic === null || signedPrekeySignature === null) {
    return error(422, "invalid_signed_prekey", "Signed prekey or signature has the wrong length");
  }

  const oneTimePrekeys = parseOneTimePrekeys(body.one_time_prekeys);
  if (oneTimePrekeys === null) {
    return error(
      422,
      "invalid_one_time_prekeys",
      `one_time_prekeys must be 1..${MAX_ONE_TIME_PREKEYS} unique 32-byte keys`,
    );
  }

  const jwtSecret = Deno.env.get("SUPABASE_JWT_SECRET") ?? Deno.env.get("JWT_SECRET");
  if (!jwtSecret) {
    console.error("guest-session: SUPABASE_JWT_SECRET is not configured");
    return error(500, "server_misconfigured", "Guest sign-in is not configured");
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL") ?? "",
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
    { auth: { persistSession: false } },
  );

  const forwardedFor = request.headers.get("x-forwarded-for");
  const ip = forwardedFor?.split(",")[0]?.trim() ?? null;

  const { data: allowed, error: rateError } = await supabase.rpc(
    "consume_guest_rate_limit",
    { p_ip: ip, p_limit: RATE_LIMIT_PER_HOUR },
  );
  if (rateError) {
    console.error("guest-session: rate limiter failed", rateError.message);
    return error(500, "rate_limiter_failed", "Try again later");
  }
  if (allowed !== true) {
    return error(429, "rate_limited", "Too many guest sessions from this address");
  }

  const { data, error: rpcError } = await supabase.rpc("create_guest_session", {
    p_display_name: displayName,
    p_device_name: deviceName,
    p_platform: platform,
    p_identity_key_public: toBytea(identityKey),
    p_signing_key_public: toBytea(signingKey),
    p_signed_prekey_id: signedPrekeyId,
    p_signed_prekey_public: toBytea(signedPrekeyPublic),
    p_signed_prekey_signature: toBytea(signedPrekeySignature),
    p_one_time_prekeys: oneTimePrekeys,
  });

  if (rpcError) {
    console.error("guest-session: create_guest_session failed", rpcError.message);
    return error(500, "guest_creation_failed", "Could not create a guest session");
  }

  const row = Array.isArray(data) ? data[0] : data;
  if (!row || typeof row.guest_id !== "string" || typeof row.device_id !== "string") {
    console.error("guest-session: unexpected RPC result");
    return error(500, "guest_creation_failed", "Could not create a guest session");
  }

  const issuedAt = Math.floor(Date.now() / 1000);
  const accessToken = await new SignJWT({
    role: "authenticated",
    is_guest: true,
    device_id: row.device_id,
  })
    .setProtectedHeader({ alg: "HS256", typ: "JWT" })
    .setSubject(row.guest_id)
    .setAudience("authenticated")
    .setIssuer("supabase")
    .setIssuedAt(issuedAt)
    .setExpirationTime(issuedAt + GUEST_TOKEN_TTL_SECONDS)
    .sign(new TextEncoder().encode(jwtSecret));

  return json(201, {
    guest_id: row.guest_id,
    device_id: row.device_id,
    access_token: accessToken,
    token_type: "bearer",
    expires_in: GUEST_TOKEN_TTL_SECONDS,
    cleanup_after: row.cleanup_after,
  });
});
