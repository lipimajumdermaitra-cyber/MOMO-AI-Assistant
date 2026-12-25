# MOMO AI Assistant — Full Mobile Autonomy Upgrade (`DEVELOPMENT_STATUS.md`)

## Phase 1: Repository Inspection, Architecture Report & Checkpoint

- **Checkpoint Tag:** `checkpoint-v1.5.1-pre-autonomy` (`8ea62ca`)
- **Package:** `com.momo.assistant`
- **Current Version:** `v1.5.1` (`versionCode = 7`) → Target: `v1.6.0` (`versionCode = 8`)
- **Target Device:** Redmi 10 Power (Snapdragon 680, 8 GB RAM, Android 13, ARM64)

### 1. Existing Functionality (Preserved)
- **Overlay & Living Character:** `AssistantOverlayService`, `OverlayLifecycleOwner` (untouched lifecycle bridge), `OverlayUi`, `MomoLivingPet`, `MomoVectorPet` (transparent overlay, drag/fling physics, wall bounce, dance/spin/wave/love/nap/hop/wiggle).
- **AI & Knowledge:** `GeminiClient` (`gemini-3.5-flash-lite`), `WebKnowledgeClient` (GitHub 30k+ repo search & DuckDuckGo web search).
- **Voice & Audio:** `SpeechRecognizer` push-to-talk, Live Voice Call loop, wake phrase, `ElevenLabsVoicePlayer` (secure proxy + `MediaPlayer` Play/Pause/Stop/Release + system TTS fallback), `MomoSfxPlayer`.
- **Accessibility & Device Control:** `AutomationAccessibilityService` (semantic node search, `clickSearchResult`, `enterText`, `scroll`, `goBack`, Android 11+ `takeScreenshot`), `ActionExecutor` (30-attempt retry, Instagram adaptive workflow), `DeviceControl`, `ContactDirectory`, `MomoNotificationListenerService`.
- **Security, Auth & Catalog:** `SecurePrefs` (Android Keystore AES-GCM 5-slot vault), `MomoAuthManager` (Google Credential Manager + Firebase Auth/Firestore), `MomoCatalog` (108 downloadable skills + 8 plugins).

### 2. Missing / To-Be-Upgraded Autonomy Functionality
1. **Phase 2 (Gemini Brain & Provider Abstraction):**
   - `AiProvider` interface + `GeminiProvider` implementation with configurable model ID (`gemini-3.5-flash-lite` default, `gemini-2.5-flash-lite` / `gemini-2.5-flash` selectable), streaming/multi-turn tool execution, and automatic error analysis.
   - Add `PLANNING` and `EXECUTING` states to `AssistantState` + `AssistantStateMachine`.
2. **Phase 3 (Modular Accessibility & Screen-Control Engine):**
   - Refactor/wrap `AutomationAccessibilityService` capabilities cleanly into dedicated components without breaking existing methods:
     - `UIHierarchyParser` (structured JSON/summary tree of buttons, inputs, menus)
     - `ScreenObserver` (foreground app + on-demand screenshot/text observation)
     - `GestureController` (tap, swipe, vertical/horizontal scroll, long press, back, controlled coordinate fallback)
     - `AppLauncher` (installed app discovery & launching)
     - `ScreenVerificationEngine` (post-action UI verification)
     - `AccessibilityController` (unified facade)
3. **Phase 4 & 5 (Autonomous Agent Loop & Voice-First States):**
   - `AutonomousAgentEngine` with bounded iteration limit, task timeout, step checkpoints, recovery, and `PLANNING`/`EXECUTING` state transitions.
4. **Phase 6 (Native Tool Registry & Markdown Skill System):**
   - `ToolRegistry` implementing `screen.*`, `ui.*`, `app.*`, `device.*`, `calendar.*`, `clipboard.*`, `notification.read`, `browser.*`, `memory.*`, `task.*` (no arbitrary unrestricted shell).
   - Import/export of user-created Markdown skills (`SkillMarkdownCodec`) alongside `MomoCatalog`.
5. **Phase 7 (Memory System, MCP Client & Long-Running Tasks):**
   - `MemoryStore` (encrypted/persistent short-term, user-approved long-term, task history, workflow memory; view/edit/delete; password/OTP filter).
   - `McpClientManager` (server config, tool discovery, permission control, execution logs, disconnect, JSON import/export; untrusted by default).
   - `TaskQueueManager` (WorkManager + persistent task checkpoints, pause/resume/cancel, execution logs).
6. **Phase 8 (Safety Modes & Dark Neon / Red-White Theme + Snapdragon 680 Perf):**
   - `SafetyMode`: `OBSERVE`, `ASSISTED`, `AUTONOMOUS` + persistent STOP control.
   - UI Theme switcher: **Dark Neon (Purple + Cyan)** & **Crisp Red + White**, plus task timeline & memory/MCP management panels.
7. **Phase 9 (Tests, Version Bump & Release Verification):**
   - Unit tests for all new engines (`ToolRegistry`, `MemoryStore`, `McpClientManager`, `SafetyMode`, `UIHierarchyParser`, `SkillMarkdownCodec`, `AiProvider`), `versionCode = 8`, `versionName = "1.6.0"`, CI verification, and APK artifact check.

### 3. Technical Risks & Android 13 Constraints
- **Protected Screens / Banking / System Pin:** Android blocks `AccessibilityService` and `takeScreenshot()` on `FLAG_SECURE` windows; Momo must detect and report refusal cleanly rather than claiming control.
- **Background Execution:** Android 13 restricts background mic/overlay starts and may defer `WorkManager` under Doze; foreground service (`microphone`) is used only during active user sessions.
- **Snapdragon 680 (8 GB RAM):** Keep Accessibility tree traversal depth-bounded (`<= 36`), avoid continuous screenshot loops, and compress on-demand screenshots to JPEG `<= 1080px`.

- **Exact Files Created / Modified (Phases 2–9 Complete):**
  - `app/build.gradle.kts` (`versionCode = 8`, `versionName = "1.6.0"`, `work-runtime-ktx:2.10.0`)
  - `app/src/main/java/com/momo/assistant/state/AssistantState.kt` (`PLANNING`, `EXECUTING`)
  - `app/src/main/java/com/momo/assistant/ai/AiProvider.kt` (`AiProvider`, `GeminiProvider`, `AiProviderRegistry`)
  - `app/src/main/java/com/momo/assistant/ai/GeminiClient.kt` (configurable `modelOverride`)
  - `app/src/main/java/com/momo/assistant/data/AssistantSettings.kt` (`SafetyMode`, `geminiModel`, `darkNeonTheme`)
  - `app/src/main/java/com/momo/assistant/automation/AutomationAccessibilityService.kt` (`longPressVisibleText`, `swipe`, `tapCoordinates`, `getHierarchyRoots`)
  - `app/src/main/java/com/momo/assistant/automation/engine/AutonomyEngine.kt` (`UIHierarchyParser`, `ScreenObserver`, `GestureController`, `AppLauncher`, `ScreenVerificationEngine`, `AccessibilityController`, `AutonomousAgentEngine`)
  - `app/src/main/java/com/momo/assistant/tools/ToolRegistry.kt` (28 permission-scoped native tools)
  - `app/src/main/java/com/momo/assistant/catalog/SkillMarkdownCodec.kt` (sandboxed Markdown skill import/export)
  - `app/src/main/java/com/momo/assistant/memory/MemoryStore.kt` (short/long-term & workflow memory + secret guard)
  - `app/src/main/java/com/momo/assistant/mcp/McpClientManager.kt` (HTTPS-only MCP client registry, untrusted by default)
  - `app/src/main/java/com/momo/assistant/tasks/TaskQueueManager.kt` (WorkManager + persistent task checkpoints)
  - `app/src/main/java/com/momo/assistant/ui/MainScreen.kt` & `MainActivity.kt` (Autonomy & Safety Control hub)
  - `app/src/test/java/com/momo/assistant/AutonomyUpgradeTest.kt` (unit tests for Phases 2–8)
