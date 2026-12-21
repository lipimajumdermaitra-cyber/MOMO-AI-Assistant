# MOMO AI Assistant — Complete Project Documentation & Changelog (`momo.md`)

**App:** MOMO AI Assistant  
**Package ID:** `com.momo.assistant`  
**Version:** `v1.5.1` (`versionCode = 7`)  
**Repository:** `https://github.com/lipimajumdermaitra-cyber/MOMO-AI-Assistant` (`main`)  
**Target / Compile SDK:** 36 (Min SDK 26 / Android 8.0+)  
**Architecture:** Native Kotlin + Jetpack Compose + WindowManager Overlay + AccessibilityService + NotificationListenerService + Android Keystore AES-GCM  

---

## 1. Complete Development Timeline (First Task → Current Build)

### Phase 1: Initial Audit, Lifecycle Preservation & Asset Library
- Audited the existing `MOMO-AI-Assistant` repository (`4cea885` baseline) and preserved `OverlayLifecycleOwner.kt` (fixing `ViewTreeLifecycleOwner` / `SavedStateRegistryOwner` / `ViewModelStoreOwner` ordering).
- Built an original MOMO asset library under `assets/`:
  - **25 original 44.1 kHz WAV sound effects** (`assets/sfx/`), with **12 compact cues** bundled in `app/src/main/res/raw/` and played via `MomoSfxPlayer` (`SoundPool`).
  - **Adaptive Android Launcher Icon** (`mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml`, vector foreground/background/monochrome) + notification icon `ic_stat_momo.xml`.
  - Original branding SVGs, GFX HUD/waveform SVGs, color/animation metadata, and `asset_manifest.json`.
- Added authoritative `AssistantState` / `AssistantStateMachine` (`state/AssistantState.kt`) and versioned `AssistantSettings` (`data/AssistantSettings.kt`).

### Phase 2: AntiGem-Style Living AI Pet & Physics
- Studied `antigem/antigem` (`PetSim.kt` & `docs/teams/07-pets.md`) and implemented MOMO's own living pet physics engine:
  - `MomoLivingPet.kt`: damped harmonic springs (`Spring1`) for body squash-and-stretch, drag lean/tilt, **springy sprout antenna lag**, **dangling feet swing**, gravity hops, wall-bounce impact reactions (`onWallBounce()`), shake-to-dizzy, autonomous idle tricks (`HOP`, `WIGGLE`, `WAVE`, `YAWN`, `DANCE`, `SPIN`, `LOVE`), auto-nap with rising `Zzz`s, and a zero-allocation particle pool (`HEART`, `SPARKLE`, `ZZZ`, `DOT`, `NOTE`).
  - `MomoVectorPet.kt`: crisp DPI-independent procedural vector dumpling pet with swaying AI sprout, Red-White signature collar, natural blinking, gaze tracking, and live animated speaking mouth.
  - Added **fling-to-throw physics** in `AssistantOverlayService.kt` + `OverlayUi.kt`: throwing MOMO across the screen glides with friction and bounces off screen edges with squash & sparks.

### Phase 3: Red + White Professional UI Redesign
- Redesigned `MainScreen.kt`, `styles.xml`, and `OverlayUi.kt` to a crisp **Red (`#D92332`) + White (`#FFFFFF`)** theme.
- Removed persistent idle pill clutter — only the transparent living character floats when idle (tap = voice, double-tap/hold = chat panel, drag/throw = move).
- Added a **sticky Confirm/Cancel review card** inside the floating chat panel and automatic panel minimization during UI automation so MOMO never blocks target app buttons.

### Phase 4: Instagram, WhatsApp, Email, Voice & 10+20 Retry Engine
- **Instagram Search & Profile Click Fix:**
  - Fixed `"Search with Meta AI"` / `"Ask Meta AI or Search"` tap handling before `type_and_submit`.
  - Fixed the search-result click bug shown in user screenshots (where MOMO tapped the top `@username` search header instead of the account row below the `For you / Accounts` tabs) by adding `AutomationAccessibilityService.clickSearchResult()` (`minY >= 20%` of screen, skipping `EditText` headers) + `tap_search_result`.
  - Added `Liked|Unlike|Unlike reel|Unlike post|Remove like` verification for Reels Likes and `dispatchGesture()` single-tap fallback for unclickable Reel/GIF tiles.
- **10 + 20 (30-Attempt) Screen Reader & Target Retry Engine:**
  - `AutomationAccessibilityService.readVisibleText()` scans all visible non-MOMO windows (depth 36, `text`, `contentDescription`, `hintText`, `stateDescription`, `paneTitle`, `[INPUT/FOCUSED/BTN@zone]`, and `id:...` resource IDs).
  - `ActionExecutor.retryFindAndExecute()` explicitly reads the screen before each step and retries up to **10 fast attempts + 20 extended attempts (30 total)** with adaptive scrolling.
- **WhatsApp, Email, Calls & SMS:**
  - `ContactDirectory.kt` indexes both **phone numbers and email addresses** locally.
  - `ActionExecutor` implements native `send_whatsapp` (deep link + Accessibility Send + in-app search fallback), `send_email` (`mailto:` + inline email extraction + Accessibility Send), `make_call`, and `send_sms`.
- **Voice Listening & Live Voice Call Mode:**
  - Fixed `SpeechRecognizer.cancel()` race condition, removed forced offline mode, added `EXTRA_CALLING_PACKAGE`, `3000ms` silence window, live `onRmsChanged` amplitude ring, partial-speech fallback, automatic `en-IN` fallback, TTS watchdog, and **1-tap Live Voice Call** (`Call` / `End Call` continuous hands-free loop).

### Phase 5: File Creation/Deletion, HTML Coding, Image Gen, Termux, App Install/Uninstall & Notifications
- **Files & HTML Generation:** `create_file` (writes complete HTML/CSS/JS games, websites, birthday cards, etc. to `Downloads/MOMO/` and opens them) and `delete_file` (with confirmation), plus `find_file` across MediaStore & Downloads.
- **Image Generation & Sharing:** `GeminiClient.generateImage()` + `DeviceControl.saveGeneratedImageAndShare()` saves PNGs to `Pictures/MOMO/` and shares directly to WhatsApp, Instagram, YouTube, or the Android share sheet.
- **App Install / Uninstall:** `install_apk` (opens Android APK installer) and `uninstall_app` (opens Android uninstall confirmation dialog), both confirmation-gated.
- **Termux Coding Bridge:** `run_termux` sends bash commands to `com.termux.app.RunCommandService` when Termux is installed & enabled.
- **Notification Reader & Reply:** `MomoNotificationListenerService` reads active notifications and supports `reply_notification` via `RemoteInput`.
- **4 Encrypted API Key Slots (`SecurePrefs.kt`):**
  1. `GEMINI_PRIMARY` — Chat, Vision, Screen & Action Planning
  2. `GEMINI_LIVE_CALL` — Real-time Voice Call & Image Gen (lockable/hideable)
  3. `GROQ_SUPPORT` — Groq External Support (lockable/hideable)
  4. `MANUS_CODING` — Manus AI Coding (lockable/hideable)
  > **Security Note:** Private API keys are **never** hardcoded into source control or the APK (per security rules and GitHub Push Protection). Instead, all 4 slots are stored encrypted on-device via Android Keystore AES-GCM with a **Lock & Hide** switch in the app UI.

---

## 2. User's Latest Prompt Requirements (Tracked Context)
- Fix Instagram search result selection (click the actual account row below the tabs, not the top `@query` bar).
- Add richer AntiGem-style pet animations (`dance`, `spin`, `wave`, `love`, `hop`, `nap`) and realistic screen-throw/wall-bounce physics.
- Expand retry resilience (`10` initial tries + `20` extended retries = `30` attempts) with pre-step screen reading.
- Fix WhatsApp & Email sending reliably.
- Enable Image Reading, Image Generation + auto-sharing to WhatsApp/Instagram/YouTube.
- Enable File Creation (including full HTML games/websites/birthday cards like `index.html`) & File Deletion.
- Enable App Install / Uninstall flows, Termux command execution, Notification reading & replying, and Real-time Live Voice Call mode.
- Provide 4 API key slots (Primary + 3 lockable/hideable slots for Gemini Live, Groq, and Manus) — implemented securely via Android Keystore AES-GCM on-device.
- Clean **Red + White** professional UI with full permission controls and `10k+` automation combinations.
