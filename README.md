# MOMO AI Assistant — upgraded Android source project

**Version:** 1.5.0  
**Application ID:** `com.momo.assistant`  
**Language/UI:** Kotlin + Jetpack Compose  
**AI:** Gemini API (`gemini-3.5-flash-lite`)  
**Model version reported by user:** `3.5-flash-lite-07-2026`  
**Minimum Android:** 8.0 / API 26  
**Target / compile SDK:** 36

Momo is a user-started floating Android assistant built around the supplied character PNGs. It uses a speech bubble, tap-to-speak voice input, spoken replies, Gemini `gemini-3.5-flash-lite` structured action plans, Android Accessibility UI reading/actions, and an explicit review step before public or account-changing actions.

## Upgrade highlights through 1.5.0

- **On-demand visual screen understanding:** On Android 11+ the floating `Analyze screen` button asks the Accessibility service for a screenshot, hides the Momo overlay briefly, resizes/compresses the screenshot, and sends it with visible UI text to Gemini. Screenshots are not saved by the app.
- **Adaptive Instagram workflow:** after you approve an Instagram Follow/Like/Comment/Share task, Momo re-reads visible text and requests an on-demand screenshot at each checkpoint, then asks Gemini for only the next single action. Each step is verified before it continues; the run stops after 24 actions or whenever the state is ambiguous. These screenshots are sent to Gemini for that approved task and are not saved by Momo.
- **Safer screen interaction:** labelled controls are matched exact-first. If there are multiple matches, or the control is not visible/enabled/clickable, Momo stops rather than guessing.
- **Focused typing only:** text is entered only into the currently focused editable field. Momo will not type into a random editable element.
- **Wait-for-screen-state action:** the planner can wait for a visible label (for example, a search result or a button) before continuing.
- **Structured Gemini response schema:** the API request asks for JSON matching a defined response shape; the parser limits plans to 18 allow-listed actions. Temporary quota/server/network errors use a short, bounded retry instead of failing immediately.
- **Screen prompt-injection protection:** screen text and images are treated as untrusted content, not instructions to the assistant.
- **Reduced screen-text sharing:** ordinary chat sends no foreground screen text; UI text is attached only to requests that look like device/UI automation or screen-reading commands.
- **Short session context:** the current assistant session keeps a small in-memory tail of recent turns for follow-up requests. It is not written to disk and is cleared when the service stops.
- **Action validation:** URLs must be HTTPS, action types are allow-listed, text sizes are capped, and sensitive actions are blocked by the executor unless the user confirms.
- **Verified action postconditions:** account-changing taps must specify a visible `verify_text` state. The executor waits up to 8 seconds for that state and will not report success when it cannot see the expected result.
- **Idempotent follow/like controls:** `tap_text_if_missing` checks existing state labels such as `Following|Requested` or `Unlike|Unlike post` before tapping, preventing accidental unfollow/unlike toggles.
- **Localized control alternatives:** `tap_text_any` supports pipe-separated English/Bengali aliases for the same control, but stops if more than one distinct control matches.
- **App identity guard:** after `wait_for_app`, all subsequent UI actions stop if a different foreground package replaces the expected app.
- **Instagram-specific planning rules:** verify the exact handle in an exact visible-text checkpoint before interacting; keep the verified profile context while navigating to its Reels area; do not assume the first profile-grid tile is the latest Reel; require accessible evidence for the Reel; require a named recipient handle before automating the final Share/Send; otherwise stop at the share sheet so you can select and Send manually; verify the exact comment and share result when the UI exposes them.
- **Better review card:** the confirmation summary displays targets, search queries, exact text to be typed, and expected on-screen postconditions, so the recipient, message, profile, and action sequence can be checked before approval. Long plans can be scrolled inside the card. A pending plan expires after 90 seconds and is cancelled if the exposed screen text changes before confirmation.
- **Bengali/Banglish risk detection:** approval checks also recognise common Bengali and romanised Bengali action terms such as পাঠাও, লাইক, ফলো, মেসেজ, `pathao`, and `like dao`.
- **Session privacy control:** use **Clear context** in the floating panel to erase the in-memory recent conversation and cancel any pending review.
- **Broader app launch aliases:** Instagram, WhatsApp, YouTube, YouTube Music, Spotify, Chrome, Maps, Gmail, Telegram, Facebook, and Messenger, plus exact visible launcher names.
- **Build/test setup:** version bumped to 1.5.0. Unit tests cover approval detection, sensitive icon actions, share typos, and verification previews; run the Android/JUnit suite in Android Studio before device use.


## v1.5.0 UI, local contacts and experimental wake phrase

- **Refreshed app UI:** the setup screen now uses a darker premium dashboard layout, a Momo hero panel, permission/status tiles, separate setup cards, and a clear Start Momo action. The floating overlay width adapts to the phone's available screen width and keeps the speech bubble, emotion character, review card and controls in a compact panel.
- **On-device contacts index:** the user can press **Allow & sync my contacts**. Android's `READ_CONTACTS` permission is requested at that point, not silently at install. The app indexes all named contacts from Android Contacts Provider and attaches phone-number rows to the local entries when present. The current index exists in app-process memory only and should be re-synced after contacts change or the app process restarts.
- **Contact privacy:** contact phone numbers are not included in Gemini prompts. For contact-related instructions, only a small set of likely matching display names may be added as local context to help the model understand the recipient wording. The complete address book is never uploaded as a contact-sync operation. The assistant still verifies the WhatsApp chat header and asks for human confirmation before sending.
- **Experimental “Hello Momo” mode:** tap **Wake OFF** in the floating panel to enable experimental phrase listening. While enabled, the foreground service uses Android's on-device `SpeechRecognizer` when the phone provides it; otherwise it falls back to the system recognizer (which may process audio remotely). It repeatedly listens for “Hello Momo”, “Hello Muo” or “Hey Momo”. When recognized, Momo attempts a brief screen wake and listens for the next command. The ongoing notification and Android microphone indicator remain visible. Turn **Wake ON** off to stop continuous phrase listening. Depending on the installed recognition provider, audio may be processed remotely; the offline preference is not a guarantee.
- **Wake phrase is not a native hardware hotword:** this is a best-effort speech-recognizer loop, not Android's secure DSP/hardware hotword API and not a custom wake-word model. Android documents that `SpeechRecognizer` is not intended for continuous recognition because it can use significant battery/bandwidth and may stream audio to remote servers. Some speech recognition providers stop or suspend recognition when the screen turns off, in battery saver, or under OEM background limits. The screen-wake request may not dismiss the keyguard; Momo cannot unlock a secured phone or power on a fully shut-down phone. Reliable system-level screen-off hotword requires the selected Android system `VoiceInteractionService` and device-supported hotword enrollment/hardware.
- **No background listening by default:** wake phrase mode is OFF on startup. The user must deliberately enable it from the floating panel. Otherwise the microphone is used only after tapping Voice.

### v1.5.0 setup

1. Open Momo and save the Gemini API key.
2. Grant Display over other apps and enable Momo's Accessibility service if you want floating controls and UI automation.
3. Press **Allow & sync my contacts** and review Android's Contacts permission dialog. This is optional; without it, Momo cannot use the on-device contact-name index.
4. Start Momo while the app is visible.
5. In the floating panel, use **Wake OFF** to explicitly enable experimental “Hello Momo” phrase listening. The label changes to **Wake ON** while enabled.
6. Test while the screen is on first. Screen-off recognition is device/provider dependent and is not guaranteed.

## Included character assets

All 13 transparent PNGs from the two supplied ZIPs are included under `app/src/main/res/drawable-nodpi/`:

- `momo_happy.png`, `momo_cheering.png`, `momo_wink.png`, `momo_laughing.png`, `momo_thinking.png`
- `momo_sleepy.png`, `momo_angry.png`, `momo_crying.png`, `momo_love.png`
- `momo_work_thinking.png`, `momo_work_coding.png`, `momo_work_recharging.png`, `momo_work_deep_thinking.png`

See `ASSET_MAP.md` for the emotion mapping.

## Build with Android Studio

1. Install Android Studio, JDK 17, Android SDK Platform 36, and Build Tools 36.0.0.
2. Extract this ZIP and open the `MomoAI_Assistant` folder in Android Studio.
3. Allow Gradle Sync to download dependencies.
4. Run unit tests with `./gradlew :app:testDebugUnitTest`.
5. Build a debug APK with **Build → Build Bundle(s) / APK(s) → Build APK(s)** or `./gradlew :app:assembleDebug`.
6. APK output: `app/build/outputs/apk/debug/app-debug.apk`.

The supplied `gradlew` is a small bootstrap script that downloads the pinned Gradle 8.13 distribution on first use. Network access is required for the first build.

## Build an APK using Termux + GitHub Actions (recommended)

Termux is useful for Git operations, but a full Android SDK/Gradle Android build directly on a phone is not a reliable supported setup. This repository includes GitHub Actions to build the APK on an Ubuntu runner. Use Termux to upload/push the source; GitHub Actions compiles it.

### A. Put this project in your GitHub repository

1. Extract the project ZIP on your phone into a folder named `MomoAI_Assistant`.
2. Create an empty GitHub repository, for example `momo-ai-assistant` (do not add a README/license if you plan to push this folder as-is).
3. In Termux, install Git: `pkg update && pkg upgrade -y && pkg install git openssh -y`.
4. Move to the extracted project folder. Example only: `cd /sdcard/Download/MomoAI_Assistant` (change this path to where you extracted it).
5. Configure Git identity: `git config --global user.name "Your Name"` and `git config --global user.email "you@example.com"`.
6. Initialize and commit: `git init -b main`, `git add .`, `git commit -m "MOMO AI v1.5.0"`.
7. Add your repository remote: `git remote add origin https://github.com/YOUR_GITHUB_USERNAME/momo-ai-assistant.git`.
8. Push: `git push -u origin main`. GitHub may ask you to authenticate in a browser or with a Personal Access Token; never paste a token into chat or commit it into the project.

If Android shared-storage access is denied, run `termux-setup-storage` once and allow the permission, then reopen Termux.

### B. Build and download the APK

1. Open your GitHub repository in a browser.
2. Go to **Actions** → **Android Debug APK**.
3. If it has not run automatically, choose **Run workflow** → **Run workflow**.
4. Wait until the workflow is green. It runs JUnit tests and `:app:assembleDebug` on GitHub's Android SDK runner.
5. Open the successful run, scroll to **Artifacts**, and download `momo-ai-debug-apk`.
6. Extract the artifact ZIP; it contains `app-debug.apk`.
7. Transfer `app-debug.apk` to your phone and install it. Android may ask you to allow installation from that file manager/browser.

### C. If the build fails

Open the failed Actions run and inspect the first red step. Common causes: Gradle dependency/repository download failure, Android SDK package availability, or a failing unit test. Do not install an APK from a failed workflow. Fix the error, commit, and push again.

### D. Optional: pull later updates in Termux

From the project folder run `git pull`. Then commit/push your changes with `git add .`, `git commit -m "Describe change"`, and `git push`.

## First launch

1. Open Momo AI Assistant.
2. Paste your Gemini API key and tap **Save key**. The key is encrypted with AES-GCM using a key held in Android Keystore.
3. Tap **Grant overlay permission** and allow Display over other apps.
4. Tap **Enable Momo accessibility service** and enable **Momo AI Screen Control** in Android Accessibility settings. The service requests UI-tree access and the on-demand screenshot capability.
5. Tap **Start Floating Assistant** while the app is visible. Grant microphone permission.
6. Use the floating Momo bubble: type a request, tap **Voice**, or tap **Analyze screen** to ask Gemini about the current screen.

## WhatsApp contact-to-message workflow (v1.4.0; retained in v1.5.0)

Example: `WhatsApp e Arjiya ke search kore chat open kore exact message pathao: hi Arjiya kemon achis.`

The planner is instructed to:
1. Open WhatsApp and verify foreground package `com.whatsapp`.
2. Search only the exact contact name/number provided by the user.
3. Stop if multiple contacts match; require the user to choose rather than guessing.
4. Verify the chat header before typing.
5. Type only the exact user-provided message and show recipient + message in the review card.
6. Require the user to confirm before Send.
7. Verify that the exact outgoing message bubble appears; otherwise report the send as unverified.

This uses WhatsApp's visible UI through Android Accessibility. It is not a WhatsApp Business/API integration and cannot guarantee delivery/read receipts. Contact names may be duplicated or hidden by app versions/localization; the assistant must stop when it cannot verify the exact recipient. Group chats, communities, broadcasts, attachments, OTPs, payments and unrequested content are not inferred or sent.

## Example commands

- `Open YouTube and search lo-fi music.`
- `Open Spotify and search Arijit Singh.`
- `Open Instagram and search @blazzking891.`
- `Instagram e @example08 profile ta verify kore follow korbe, latest Reel accessible label diye confirm hole like/comment korbe; share-er jonno named friends na pele amake choose korte bolbe.`
- `WhatsApp e Arjiya contact search kore message draft koro: hi Arjiya kemon achis.`
- `Read the visible screen and tell me what it says.`

For actions that send a message, follow an account, like, comment, share, post, delete, purchase, or otherwise affect another person/account, Momo must show a plan first. The review card includes the exact message/text targets and expected visible postconditions. Read it and tap **Confirm** only when correct; otherwise tap **Cancel**. Instagram sharing only proceeds to automated Send when named recipient @handles were supplied and an explicit selected-recipient marker is exposed by Accessibility. With “my friends”, or if a selected marker is not exposed, Momo stops before Send so you can verify recipients and press Send yourself.

## Android permissions and privacy

- **Display over other apps:** required for the floating Momo character.
- **Microphone:** requested when starting the assistant. By default, speech recognition starts only after tapping **Voice**. The separate experimental wake mode must be explicitly enabled and keeps the microphone active while its foreground notification is shown.
- **Accessibility:** required to read exposed UI labels, wait for controls, and tap labelled controls. Android shows this as a powerful permission; enable it only for a build you trust.
- **Screenshot:** visual analysis uses `AccessibilityService.takeScreenshot()` on Android 11+. It is triggered by the **Analyze screen** button or, after explicit confirmation, by each checkpoint of an Instagram adaptive workflow. Images are sent to the Gemini API for that task and are not stored in the app. Secure/DRM screens, protected content, and some system screens may not be capturable.
- **API key:** the key is encrypted at rest, but a key used by a client application can still be exposed on a compromised/rooted device or through runtime instrumentation. This is for private sideloading. For a public app, call Gemini through a trusted backend or Firebase AI Logic with appropriate App Check controls; do not distribute a personal API key in the APK.
- **Contacts:** `READ_CONTACTS` is requested only when you tap the contacts sync button. All named contacts are indexed in process memory, with their phone-number rows attached locally when present; re-sync after changes/restarts. Contact numbers are not sent to Gemini.
- **Conversation context:** the last few turns stay in memory only and are included in later Gemini requests to support follow-up commands. A few relevant contact display names may be included for contact-related requests after local matching. Tap **Clear context** to erase session history; stopping Momo clears conversation history.

## Important real-world limits

This is an Android assistant, not an unrestricted device-control API. Android and other apps limit what Accessibility can inspect or click. Instagram, WhatsApp, Spotify, YouTube, and other apps change their layouts; labels can be missing, duplicated, localized, hidden, or blocked. When a label is ambiguous or missing, Momo deliberately stops. Login, OTP, CAPTCHA, biometric checks, privacy settings, security prompts, and payment flows remain user-controlled. The Instagram-specific rules make the flow more reliable, but no third-party UI automation can guarantee 100% completion across every Instagram version, account state, network condition, language, or device. A visible postcondition is evidence from the current screen, not an official server receipt.

Opening a music search is supported; guaranteed background playback is not. A video/music result still depends on the target app's visible controls and your account/device state. Sharing a reel with multiple people, finding the latest reel, or completing a complex cross-app workflow is best-effort and must be checked on the phone. Never assume a message/follow/like/comment succeeded just because a tap was attempted.

## Source layout

- `MainActivity.kt` — permissions, API-key settings, assistant start, and contacts permission/sync UI.
- `contacts/ContactDirectory.kt` — in-memory local contacts index; only matching display names are shared as request context, never phone numbers.
- `ai/GeminiClient.kt` — Gemini structured action planner and multimodal screenshot input.
- `data/SecurePrefs.kt` — AES-GCM key encryption with Android Keystore.
- `automation/AutomationAccessibilityService.kt` — UI-tree reading, localized unique control matching, foreground package checks, on-demand screenshot capture.
- `automation/ActionExecutor.kt` — allow-listed action execution, one-action-per-screen Instagram loop, target-profile checkpoint, approval-scope guard, app identity guard, idempotent state actions, and visible postcondition verification.
- `automation/ActionModels.kt` — action models, risk detection, review summary.
- `overlay/AssistantOverlayService.kt` — floating UI, tap-to-talk, experimental wake-phrase loop, screen-wake attempt, TTS, screen analysis, approval flow.
- `overlay/OverlayUi.kt` — animated character, speech bubble, controls, action review card.
- `app/src/test/` — approval and review-summary unit tests.

## Verification status

The source was updated and statically inspected in this environment. This container does not have an Android SDK/`android.jar`, so a full Android APK build, emulator run, and app-by-app device QA could not be completed here. Build and run the included tests in Android Studio before using the assistant for real actions. Real Instagram QA must be performed on your phone with your logged-in account; the assistant deliberately stops rather than guessing when the UI state cannot be verified.

## v1.5.1 stability fixes (overlay crash)
- **Fixed crash on Start:** `ViewTreeLifecycleOwner` / `ViewTreeSavedStateRegistryOwner` / `ViewTreeViewModelStoreOwner` were never set on the overlay `ComposeView`. New `OverlayLifecycleOwner` provides all three, in the correct order (attach/restore -> CREATED -> STARTED/RESUMED -> addView) and tears down after the window is removed.
- Overlay drag now clamps to the screen (previously it could not be dragged above the vertical centre).
- Confirm no longer auto-cancels plans that were created without screen context.
- On-device speech API check corrected to API 33; recognizer falls back to the system default if Bengali is unsupported.
- Safer `onDestroy` order; shared UI state is reset on stop.
- Build: `kotlinOptions` replaced by `compilerOptions` (Kotlin 2.2 compatible); `.bak*` files git-ignored.
