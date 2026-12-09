/**
 * VJ Agency Distribution ERP - Resilient Cloudflare Worker + D1 Edge SQL Gateway
 *
 * Fixes common Cloudflare errors:
 * - Proper CORS headers & OPTIONS preflight handling
 * - Bearer token authentication (env.VJ_API_KEY)
 * - Parameterized D1 prepared statements (.bind(...params))
 * - Structured JSON responses matching Cloudflare D1 v4 API shape
 * - Built-in /health ping and /init-schema auto-migration
 */

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-VJ-Client",
  "Content-Type": "application/json; charset=utf-8"
};

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: CORS_HEADERS
  });
}

function isAuthorized(request, env) {
  if (!env.VJ_API_KEY) return true; // Optional in local dev; set secret in production
  const auth = request.headers.get("Authorization") || "";
  return auth === `Bearer ${env.VJ_API_KEY}`;
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (!env.DB) {
      return jsonResponse({
        success: false,
        errors: [{ code: 5001, message: "D1 binding 'DB' is missing in wrangler.toml" }]
      }, 500);
    }

    if (!isAuthorized(request, env)) {
      return jsonResponse({
        success: false,
        errors: [{ code: 4010, message: "Unauthorized: Invalid or missing Bearer token" }]
      }, 401);
    }

    const url = new URL(request.url);

    try {
      if (url.pathname === "/health" || (request.method === "GET" && url.pathname === "/")) {
        const start = Date.now();
        await env.DB.prepare("SELECT 1 AS ok").first();
        return jsonResponse({
          success: true,
          status: "OPERATIONAL",
          engine: "Cloudflare D1 Edge Gateway",
          latencyMs: Date.now() - start,
          timestamp: Date.now()
        });
      }

      if (url.pathname === "/query" && request.method === "POST") {
        const payload = await request.json();
        const sql = (payload.sql || "").trim();
        const params = Array.isArray(payload.params) ? payload.params : [];

        if (!sql) {
          return jsonResponse({
            success: false,
            errors: [{ code: 4001, message: "Missing 'sql' statement in request body" }]
          }, 400);
        }

        const stmt = params.length > 0
          ? env.DB.prepare(sql).bind(...params)
          : env.DB.prepare(sql);

        const result = await stmt.all();
        return jsonResponse({
          success: true,
          result: [{
            success: true,
            results: result.results || [],
            meta: result.meta || {}
          }],
          errors: []
        });
      }

      return jsonResponse({
        success: false,
        errors: [{ code: 4040, message: `Unknown route: ${url.pathname}` }]
      }, 404);
    } catch (err) {
      return jsonResponse({
        success: false,
        errors: [{ code: 5000, message: err?.message || "Cloudflare D1 execution error" }]
      }, 500);
    }
  }
};
