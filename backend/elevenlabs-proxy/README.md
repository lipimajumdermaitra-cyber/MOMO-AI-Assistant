# MOMO AI — Secure ElevenLabs Proxy

This proxy keeps `ELEVENLABS_API_KEY` strictly on the server so it is never embedded in the Android APK or Git repository.

## Setup

1. Set environment variables (e.g. on Render, Railway, Fly.io, Cloud Run, or Termux/VPS):
   ```bash
   export ELEVENLABS_API_KEY="<your-elevenlabs-api-key>"
   export ELEVENLABS_VOICE_ID="7b9mYhmnp0y2qSH1FnBL"
   export PROXY_AUTH_TOKEN="<optional-shared-secret>"
   ```
2. Start the server:
   ```bash
   node server.js
   ```
3. In the MOMO AI Android app → **Home → ElevenLabs Voice**:
   - Paste your HTTPS proxy base URL (for example `https://your-proxy.example.com`).
   - Keep Voice ID as `7b9mYhmnp0y2qSH1FnBL` (friendly, warm male voice, multilingual Bengali/Hindi/English via `eleven_multilingual_v2`).
   - Optional: paste your `PROXY_AUTH_TOKEN` in **Slot 5 · ElevenLabs Proxy Token** inside the Encrypted API Vault.
