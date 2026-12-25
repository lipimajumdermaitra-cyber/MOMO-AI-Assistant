const http = require("http");

const PORT = Number(process.env.PORT || 8787);
const ELEVENLABS_API_KEY = (process.env.ELEVENLABS_API_KEY || "").trim();
const DEFAULT_VOICE_ID = (process.env.ELEVENLABS_VOICE_ID || "7b9mYhmnp0y2qSH1FnBL").trim();
const PROXY_AUTH_TOKEN = (process.env.PROXY_AUTH_TOKEN || "").trim();

function sendJson(res, status, payload) {
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify(payload));
}

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    return sendJson(res, 200, {
      ok: true,
      apiKeyConfigured: Boolean(ELEVENLABS_API_KEY),
      defaultVoiceId: DEFAULT_VOICE_ID
    });
  }

  if (req.method !== "POST" || req.url !== "/api/tts") {
    return sendJson(res, 404, { error: "Not found" });
  }

  if (PROXY_AUTH_TOKEN) {
    const token = (req.headers["x-momo-proxy-token"] || "").toString().trim();
    if (token !== PROXY_AUTH_TOKEN) {
      return sendJson(res, 401, { error: "Unauthorized" });
    }
  }

  if (!ELEVENLABS_API_KEY) {
    return sendJson(res, 500, { error: "Server ELEVENLABS_API_KEY is not configured." });
  }

  try {
    const chunks = [];
    let totalBytes = 0;
    for await (const chunk of req) {
      totalBytes += chunk.length;
      if (totalBytes > 64 * 1024) {
        return sendJson(res, 413, { error: "Payload too large" });
      }
      chunks.push(chunk);
    }

    const body = JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}");
    const text = (body.text || "").toString().trim();
    if (!text) {
      return sendJson(res, 400, { error: "Text is required" });
    }

    const voiceId = (body.voiceId || DEFAULT_VOICE_ID).toString().replace(/[^A-Za-z0-9_-]/g, "") || DEFAULT_VOICE_ID;
    const upstreamPayload = {
      text: text.slice(0, 2500),
      model_id: "eleven_multilingual_v2",
      voice_settings: {
        stability: 0.42,
        similarity_boost: 0.78,
        style: 0.30,
        use_speaker_boost: true
      }
    };

    const upstream = await fetch(
      `https://api.elevenlabs.io/v1/text-to-speech/${voiceId}/stream?optimize_streaming_latency=2`,
      {
        method: "POST",
        headers: {
          "xi-api-key": ELEVENLABS_API_KEY,
          "Content-Type": "application/json",
          Accept: "audio/mpeg"
        },
        body: JSON.stringify(upstreamPayload)
      }
    );

    if (!upstream.ok) {
      return sendJson(res, upstream.status, {
        error: `ElevenLabs upstream error (${upstream.status})`
      });
    }

    const audioBuffer = Buffer.from(await upstream.arrayBuffer());
    res.writeHead(200, {
      "Content-Type": "audio/mpeg",
      "Content-Length": audioBuffer.length,
      "Cache-Control": "no-store"
    });
    res.end(audioBuffer);
  } catch {
    return sendJson(res, 502, { error: "Proxy TTS request failed" });
  }
});

server.listen(PORT, () => {
  console.log(`MOMO ElevenLabs proxy listening on port ${PORT}`);
});
