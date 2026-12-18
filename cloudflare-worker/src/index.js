const QF_AUTH = "https://oauth2.quran.foundation";
const QF_API = "https://apis.quran.foundation/content/api/v4";
let qfTokenCache = { token: "", expiresAt: 0 };
const rateBuckets = new Map();

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Access-Control-Max-Age": "86400"
};

function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...corsHeaders, ...extra }
  });
}

function rateLimit(request, limit = 20) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const now = Date.now();
  const bucket = rateBuckets.get(ip);
  if (!bucket || now - bucket.start > 60_000) {
    rateBuckets.set(ip, { start: now, count: 1 });
    if (rateBuckets.size > 5000) {
      for (const [key, value] of rateBuckets) if (now - value.start > 120_000) rateBuckets.delete(key);
    }
    return true;
  }
  bucket.count += 1;
  return bucket.count <= limit;
}

async function getQfToken(env) {
  if (!env.QF_CLIENT_ID || !env.QF_CLIENT_SECRET) throw new Error("Quran Foundation secrets are missing.");
  if (qfTokenCache.token && Date.now() < qfTokenCache.expiresAt - 60_000) return qfTokenCache.token;

  const credentials = btoa(env.QF_CLIENT_ID + ":" + env.QF_CLIENT_SECRET);
  const body = new URLSearchParams({
    grant_type: "client_credentials",
    scope: "content.quran.read content.translations.read content.audio.read"
  });
  const response = await fetch(QF_AUTH + "/oauth2/token", {
    method: "POST",
    headers: {
      "Authorization": "Basic " + credentials,
      "Content-Type": "application/x-www-form-urlencoded"
    },
    body
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok || !data.access_token) {
    throw new Error("Quran Foundation token request failed (" + response.status + "): " + (data.error_description || data.message || data.error || "unknown error"));
  }
  qfTokenCache = {
    token: data.access_token,
    expiresAt: Date.now() + (Number(data.expires_in) || 3600) * 1000
  };
  return qfTokenCache.token;
}

async function qfFetch(env, path, retry = true) {
  const token = await getQfToken(env);
  const response = await fetch(QF_API + path, {
    headers: {
      "x-auth-token": token,
      "x-client-id": env.QF_CLIENT_ID,
      "User-Agent": "EzanVakti/1.0"
    }
  });
  if (response.status === 401 && retry) {
    qfTokenCache = { token: "", expiresAt: 0 };
    return qfFetch(env, path, false);
  }
  const text = await response.text();
  if (!response.ok) {
    return new Response(text || JSON.stringify({ error: "Quran Foundation request failed" }), {
      status: response.status,
      headers: { "Content-Type": response.headers.get("Content-Type") || "application/json", ...corsHeaders }
    });
  }
  return new Response(text, {
    status: 200,
    headers: { "Content-Type": response.headers.get("Content-Type") || "application/json", ...corsHeaders }
  });
}

async function geminiModel(env) {
  if (env.GEMINI_MODEL) return env.GEMINI_MODEL.replace(/^models\//, "");
  const response = await fetch("https://generativelanguage.googleapis.com/v1beta/models", {
    headers: { "x-goog-api-key": env.GEMINI_API_KEY }
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok || !Array.isArray(data.models)) {
    throw new Error("Gemini model list could not be loaded (" + response.status + "). Set GEMINI_MODEL to a model available to your API key.");
  }
  const available = data.models.filter(m => (m.supportedGenerationMethods || []).includes("generateContent"));
  const priorities = ["gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite"];
  for (const name of priorities) {
    const found = available.find(m => m.name === "models/" + name);
    if (found) return name;
  }
  if (available.length) return available[0].name.replace(/^models\//, "");
  throw new Error("No Gemini model supporting generateContent is available for this API key.");
}

async function askGemini(env, payload) {
  if (!env.GEMINI_API_KEY) throw new Error("GEMINI_API_KEY secret is missing.");
  const message = typeof payload.message === "string" ? payload.message.trim() : "";
  if (!message || message.length > 6000) throw new Error("Message must be between 1 and 6000 characters.");
  const model = await geminiModel(env);
  const history = Array.isArray(payload.history) ? payload.history.slice(-10) : [];
  const contents = [];
  for (const item of history) {
    if (!item || !["user", "model"].includes(item.role) || typeof item.text !== "string") continue;
    contents.push({ role: item.role, parts: [{ text: item.text.slice(0, 3000) }] });
  }
  contents.push({ role: "user", parts: [{ text: message }] });

  const response = await fetch("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": env.GEMINI_API_KEY
    },
    body: JSON.stringify({
      systemInstruction: {
        parts: [{
          text: "Sen Ezan Vakti uygulamasının Türkçe konuşan dini bilgi asistanısın. Saygılı, açık ve tarafsız ol. Kur'an ayeti, hadis, dua veya dini hüküm uydurma; emin olmadığında bunu açıkça söyle ve doğrulanabilir kaynak öner. Mezhep farklılıklarını belirt. Kişiye özel kesin fetva verme; karmaşık veya hassas konularda ehil bir din görevlisine danışmasını öner. Sağlık, hukuk veya güvenlik konularında dini cevabı profesyonel yardımın yerine koyma. Kullanıcıya sıcak ama ölçülü bir dille yanıt ver."
        }]
      },
      contents,
      generationConfig: { temperature: 0.4, maxOutputTokens: 1200 }
    })
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new Error("Gemini request failed (" + response.status + "): " + (data.error?.message || "unknown error"));
  }
  const answer = (data.candidates?.[0]?.content?.parts || []).map(p => p.text || "").join("").trim();
  if (!answer) throw new Error("Gemini returned an empty answer.");
  return { answer, model };
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders });
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/$/, "") || "/";

    if (path === "/health" && request.method === "GET") {
      return json({ ok: true, service: "Ezan Vakti API", version: "1.0.0" });
    }

    if (path === "/ai" && request.method === "POST") {
      if (!rateLimit(request, 12)) return json({ error: "Too many requests. Please wait a minute." }, 429);
      const length = Number(request.headers.get("Content-Length") || 0);
      if (length > 20_000) return json({ error: "Request is too large." }, 413);
      try {
        const payload = await request.json();
        return json(await askGemini(env, payload));
      } catch (error) {
        return json({ error: error.message || "AI request failed." }, 400);
      }
    }

    if (path.startsWith("/quran/") && request.method === "GET") {
      if (!rateLimit(request, 60)) return json({ error: "Too many requests. Please wait a minute." }, 429);
      try {
        if (path === "/quran/chapters") {
          const language = url.searchParams.get("language") || "tr";
          return await qfFetch(env, "/chapters?language=" + encodeURIComponent(language));
        }
        if (path === "/quran/translations") {
          const language = url.searchParams.get("language") || "tr";
          return await qfFetch(env, "/resources/translations?language=" + encodeURIComponent(language));
        }
        if (path === "/quran/verses") {
          const chapter = Number(url.searchParams.get("chapter"));
          if (!Number.isInteger(chapter) || chapter < 1 || chapter > 114) {
            return json({ error: "chapter must be an integer from 1 to 114." }, 400);
          }
          const page = Math.max(1, Math.min(1000, Number(url.searchParams.get("page")) || 1));
          const perPage = Math.max(1, Math.min(50, Number(url.searchParams.get("per_page")) || 50));
          const language = url.searchParams.get("language") || "tr";
          const words = url.searchParams.get("words") === "true" ? "true" : "false";
          const params = new URLSearchParams({ language, words, page: String(page), per_page: String(perPage), fields: "text_uthmani", word_fields: "text_uthmani" });
          const translations = url.searchParams.get("translations");
          if (translations && /^[0-9,]+$/.test(translations)) params.set("translations", translations);
          return await qfFetch(env, "/verses/by_chapter/" + chapter + "?" + params.toString());
        }
      } catch (error) {
        return json({ error: error.message || "Quran request failed." }, 502);
      }
    }
    return json({ error: "Not found", routes: ["/health", "POST /ai", "/quran/chapters", "/quran/translations", "/quran/verses?chapter=1&words=true&language=tr"] }, 404);
  }
};
