package com.momo.assistant.catalog

import android.content.Context

/**
 * Downloadable 100+ Skills & 8 Core Plugins catalog for MOMO AI Assistant.
 * Skills and plugins must be downloaded before activation, and active items
 * directly enrich Momo's AI planning & device automation capabilities.
 */
object MomoCatalog {
    private const val PREFS_NAME = "momo_catalog_v1"
    private const val KEY_INSTALLED_SKILLS = "installed_skills"
    private const val KEY_ENABLED_SKILLS = "enabled_skills"
    private const val KEY_INSTALLED_PLUGINS = "installed_plugins"
    private const val KEY_ENABLED_PLUGINS = "enabled_plugins"

    data class SkillItem(
        val id: String,
        val name: String,
        val category: String,
        val description: String,
        val commandExample: String,
        val sizeKb: Int
    )

    data class PluginItem(
        val id: String,
        val name: String,
        val version: String,
        val badge: String,
        val description: String,
        val capabilities: List<String>,
        val sizeMb: String
    )

    val plugins: List<PluginItem> = listOf(
        PluginItem(
            id = "automation_plus",
            name = "Automation plus",
            version = "v4.2",
            badge = "CORE",
            description = "Multi-step adaptive UI engine with 30x target retry, pre-step screen reading, and smart recovery.",
            capabilities = listOf("30x Retry Engine", "Smart Scroll Search", "Multi-App Chains", "Auto Recovery"),
            sizeMb = "3.4 MB"
        ),
        PluginItem(
            id = "orderx",
            name = "ORDERX",
            version = "v2.1",
            badge = "COMMERCE",
            description = "Guided food, grocery & shopping order assistant for Amazon, Flipkart, Swiggy & Zomato with checkout confirmation.",
            capabilities = listOf("Cart Navigation", "Price Compare", "Address Check", "Safe Checkout Guard"),
            sizeMb = "2.8 MB"
        ),
        PluginItem(
            id = "momo_plus",
            name = "MOMO+",
            version = "v3.0",
            badge = "AI PRO",
            description = "Unlocks All-Time Screen Watch, Live Voice Call, Image Generation, and ChatGPT/SkyDive-style deep reasoning.",
            capabilities = listOf("All-Time Screen Read", "Live Voice Call", "Image Gen + Share", "Deep Reasoning"),
            sizeMb = "4.1 MB"
        ),
        PluginItem(
            id = "ma_174",
            name = "MA 1.7.4",
            version = "v1.7.4",
            badge = "ENGINE",
            description = "Momo Agent 1.7.4 kernel bridge for Termux bash coding, HTML/web file creation, APK install & system controls.",
            capabilities = listOf("Termux Code Runner", "HTML/File Creator", "APK Installer", "System Toggles"),
            sizeMb = "2.6 MB"
        ),
        PluginItem(
            id = "gmailx",
            name = "GMAILX",
            version = "v2.4",
            badge = "MAIL",
            description = "Smart Gmail composer, subject/body generator, inbox notification reader, and quick reply automation.",
            capabilities = listOf("Smart Compose", "Subject + Body AI", "Notification Read", "Attachment Helper"),
            sizeMb = "1.9 MB"
        ),
        PluginItem(
            id = "whatsapp",
            name = "WHATSAPP",
            version = "v3.5",
            badge = "CHAT",
            description = "Contact-aware WhatsApp messaging, unread notification replies, status/media sharing, and voice-to-text send.",
            capabilities = listOf("Contact Lookup", "Direct Send", "Quick Reply", "Image Auto-Share"),
            sizeMb = "2.3 MB"
        ),
        PluginItem(
            id = "insta_plus",
            name = "INSTA+",
            version = "v3.8",
            badge = "SOCIAL",
            description = "Precision Instagram automation: Meta AI search bar, account row targeting, Follow, Reels, Like, Comment & GIF.",
            capabilities = listOf("Search Result Target", "Profile Follow", "Latest Reel Like", "Comment + GIF"),
            sizeMb = "3.1 MB"
        ),
        PluginItem(
            id = "ytx",
            name = "YTX",
            version = "v2.9",
            badge = "MEDIA",
            description = "YouTube & YT Music power controller: instant search, play/pause/next, Shorts navigation, and video upload share.",
            capabilities = listOf("Video Search", "Playback Control", "Shorts Nav", "Share Helper"),
            sizeMb = "2.2 MB"
        )
    )

    val skills: List<SkillItem> = buildList {
        val seeds = listOf(
            "Social" to listOf(
                "Instagram Profile Finder" to "Search any @handle below Meta AI tabs accurately",
                "Instagram Auto Follow" to "Follow or request target Instagram accounts with verification",
                "Instagram Reel Opener" to "Switch to Reels tab and open the latest reel",
                "Instagram Reel Liker" to "Like reels and verify Liked/Unlike state",
                "Instagram Comment Poster" to "Type and post custom comments on posts and reels",
                "Instagram GIF Commenter" to "Open GIF picker, search keyword, and send matching GIF",
                "Instagram Story Viewer" to "Open and advance stories on followed profiles",
                "Instagram DM Drafter" to "Draft and send direct messages with confirmation",
                "Facebook Feed Reader" to "Summarize visible Facebook posts from screen",
                "Facebook Auto Like" to "Like the focused Facebook post safely",
                "X / Twitter Post Search" to "Search trending topics and accounts on X",
                "LinkedIn Connect Helper" to "Draft personalized connection notes",
                "Telegram Channel Search" to "Open and search Telegram chats or channels",
                "Snapchat Quick Snap" to "Open Snapchat camera or chat with a friend"
            ),
            "Messaging & Mail" to listOf(
                "WhatsApp Direct Message" to "Send WhatsApp message to any synced contact",
                "WhatsApp Unread Reader" to "Read recent WhatsApp notifications aloud",
                "WhatsApp Quick Reply" to "Reply directly to incoming WhatsApp notifications",
                "WhatsApp Image Share" to "Generate AI art and share directly to WhatsApp",
                "Gmail Compose & Send" to "Write and send structured emails with subject & body",
                "Gmail Reply Drafter" to "Draft polite or professional email replies",
                "Gmail Notification Digest" to "Summarize unread Gmail alerts",
                "SMS Quick Sender" to "Send SMS messages via default messaging app",
                "Voice Call Dialer" to "Call any saved contact or phone number",
                "Missed Call Summarizer" to "List missed call notifications",
                "Meeting Invite Mailer" to "Draft calendar invite emails with agenda",
                "Contact Fuzzy Matcher" to "Match spoken nicknames to phonebook contacts",
                "Multi-Language Translator Reply" to "Translate incoming chat and reply in Bengali/Hindi/English",
                "Broadcast Message Planner" to "Prepare sequential messages with per-send confirmation"
            ),
            "Coding & GitHub" to listOf(
                "GitHub 30k+ Repo Search" to "Search top-starred GitHub repositories by topic",
                "HTML5 Website Generator" to "Create complete single-file index.html websites",
                "HTML5 Mini-Game Builder" to "Generate playable Canvas/JS games in Downloads",
                "Birthday Wish Page Maker" to "Create animated birthday wish HTML pages",
                "Kotlin / Android Helper" to "Write Jetpack Compose and Kotlin snippets",
                "Python Script Writer" to "Create and save Python automation scripts",
                "Termux Bash Executor" to "Run bash commands inside Termux with confirmation",
                "Git Repo Inspector" to "Run git status/log/diff via Termux",
                "JSON / API Formatter" to "Validate and pretty-print JSON payloads",
                "Regex Debugger" to "Test and explain regular expressions",
                "SQL Query Crafter" to "Generate optimized SQL / Firestore queries",
                "Bug Root-Cause Analyzer" to "Analyze stack traces shown on screen",
                "README & Docs Writer" to "Generate clean Markdown documentation",
                "Code Refactor Assistant" to "Suggest cleaner modular functions"
            ),
            "Device Control" to listOf(
                "Wi-Fi Settings Opener" to "Jump straight to Wi-Fi controls",
                "Bluetooth Panel Toggle" to "Open Bluetooth pairing and status",
                "Flashlight Switch" to "Turn camera torch ON or OFF instantly",
                "Volume & Mute Control" to "Adjust media or ring volume hands-free",
                "Alarm Setter" to "Create morning or reminder alarms",
                "Countdown Timer" to "Start cooking, study, or workout timers",
                "Calendar Event Creator" to "Schedule events with title and time",
                "Battery & Power Monitor" to "Inspect battery settings and usage",
                "APK Installer Helper" to "Locate downloaded APKs and launch Android installer",
                "App Uninstaller Helper" to "Open Android uninstall confirmation for any app",
                "All-Time Screen Reader" to "Continuously understand foreground app UI",
                "Notification Center Reader" to "Read and summarize active status-bar notifications",
                "Back / Home / Recents Nav" to "Navigate Android system bars via voice",
                "Screenshot Vision Q&A" to "Analyze what is currently visible on screen"
            ),
            "Media & YouTube" to listOf(
                "YouTube Video Search" to "Search and open YouTube videos by topic",
                "YouTube Play / Pause" to "Control active media playback",
                "YouTube Next / Previous" to "Skip tracks or videos hands-free",
                "Spotify Track Search" to "Search songs, artists, or playlists on Spotify",
                "YouTube Shorts Navigator" to "Scroll through Shorts on command",
                "AI Image Studio" to "Generate custom illustrations and wallpapers",
                "AI Meme & Poster Maker" to "Create shareable graphics with prompts",
                "Podcast Summary Helper" to "Summarize podcast topics on screen",
                "Screen OCR Extractor" to "Extract text from any image or app screen",
                "Image Reader Vision" to "Inspect local gallery images via Gemini Vision",
                "Wallpaper Generator" to "Generate mobile-sized wallpapers and save to Pictures",
                "Music Lyrics Finder" to "Search song lyrics via live web knowledge",
                "Play Store App Finder" to "Search apps and games on Google Play",
                "Media Share Bridge" to "Share generated visuals to YouTube/Instagram/WhatsApp"
            ),
            "Web & Research" to listOf(
                "Live Web Search" to "Fetch instant summaries via DuckDuckGo & web APIs",
                "Wikipedia Deep Lookup" to "Retrieve verified encyclopedic facts",
                "Tech News Briefing" to "Search latest AI, Android & software news",
                "Google Search Launcher" to "Open Chrome/Google search for any query",
                "Google Maps Navigator" to "Search places, routes, and nearby spots",
                "HTTPS Link Opener" to "Open verified HTTPS URLs safely",
                "Product Price Researcher" to "Compare product specs and reviews",
                "Travel Itinerary Planner" to "Plan day-by-day trips and packing lists",
                "Recipe & Cooking Guide" to "Find step-by-step recipes and timers",
                "Weather & Forecast Check" to "Look up local weather conditions",
                "Cricket & Sports Score" to "Search live match updates",
                "Movie & Anime Recommender" to "Recommend shows based on mood",
                "Fact Checker" to "Cross-check claims on screen against web sources",
                "Currency & Unit Converter" to "Convert currencies, weights, and units"
            ),
            "Productivity" to listOf(
                "File Creator (Downloads)" to "Create .txt, .md, .html, .json files in Downloads",
                "File Finder" to "Locate documents, PDFs, and APKs on storage",
                "File Deleter (Safe)" to "Delete unwanted files after confirmation",
                "Daily To-Do Planner" to "Organize daily tasks and priorities",
                "Meeting Notes Summarizer" to "Turn rough notes into action items",
                "PDF / Doc Reader" to "Summarize visible document pages on screen",
                "Pomodoro Focus Coach" to "Run 25/5 focus timer cycles",
                "Habit Streak Tracker" to "Encourage daily study and fitness habits",
                "Resume & CV Reviewer" to "Polish resume bullet points",
                "Interview Prep Coach" to "Run mock Q&A in Live Voice Call mode",
                "Expense Note Logger" to "Save daily expense logs to Downloads/expenses.txt",
                "Shopping List Builder" to "Maintain a persistent shopping checklist"
            ),
            "Study & Smart Daily" to listOf(
                "Bengali-English Tutor" to "Translate and teach Bengali, Hindi & English",
                "Math Step-by-Step Solver" to "Solve algebra, calculus & physics problems",
                "Science Concept Explainer" to "Break down complex topics simply",
                "Flashcard Quizzer" to "Quiz you by voice in Live Call mode",
                "Essay & Paragraph Writer" to "Draft structured essays and speeches",
                "Grammar & Tone Polisher" to "Fix spelling and grammar in messages",
                "Morning Briefing" to "Read notifications, weather & schedule together",
                "Bedtime Sleep Mode" to "Put Momo pet to sleep & mute notifications",
                "Pet Dance & Tricks" to "Trigger Momo Dance, Spin, Wave, Love & Hop",
                "Fling Physics Playground" to "Throw Momo across screen with wall bounce",
                "ORDERX Cart Assistant" to "Help search items on shopping & food apps",
                "Emergency Quick Dial" to "Fast access to emergency contact call"
            )
        )
        var index = 1
        for ((category, entries) in seeds) {
            for ((name, desc) in entries) {
                val id = "skill_${index}_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
                add(
                    SkillItem(
                        id = id,
                        name = name,
                        category = category,
                        description = desc,
                        commandExample = "Use $name",
                        sizeKb = 45 + (index * 7) % 180
                    )
                )
                index++
            }
        }
    }

    fun installedSkillIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_INSTALLED_SKILLS, emptySet())
            ?.toSet()
            ?: emptySet()

    fun enabledSkillIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ENABLED_SKILLS, emptySet())
            ?.toSet()
            ?: emptySet()

    fun installedPluginIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_INSTALLED_PLUGINS, emptySet())
            ?.toSet()
            ?: emptySet()

    fun enabledPluginIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ENABLED_PLUGINS, emptySet())
            ?.toSet()
            ?: emptySet()

    fun markSkillInstalled(context: Context, id: String, enabled: Boolean = true) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val installed = installedSkillIds(context).toMutableSet().apply { add(id) }
        val enabledSet = enabledSkillIds(context).toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        prefs.edit()
            .putStringSet(KEY_INSTALLED_SKILLS, installed)
            .putStringSet(KEY_ENABLED_SKILLS, enabledSet)
            .apply()
    }

    fun toggleSkillEnabled(context: Context, id: String, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabledSet = enabledSkillIds(context).toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        prefs.edit().putStringSet(KEY_ENABLED_SKILLS, enabledSet).apply()
    }

    fun markPluginInstalled(context: Context, id: String, enabled: Boolean = true) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val installed = installedPluginIds(context).toMutableSet().apply { add(id) }
        val enabledSet = enabledPluginIds(context).toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        prefs.edit()
            .putStringSet(KEY_INSTALLED_PLUGINS, installed)
            .putStringSet(KEY_ENABLED_PLUGINS, enabledSet)
            .apply()
    }

    fun togglePluginEnabled(context: Context, id: String, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabledSet = enabledPluginIds(context).toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        prefs.edit().putStringSet(KEY_ENABLED_PLUGINS, enabledSet).apply()
    }

    fun activePromptContext(context: Context): String {
        val activePlugins = plugins.filter { it.id in enabledPluginIds(context) }
        val activeSkillCount = enabledSkillIds(context).size
        return buildString {
            if (activePlugins.isNotEmpty()) {
                append("ACTIVE DOWNLOADED PLUGINS: ")
                append(activePlugins.joinToString(", ") { "${it.name} (${it.version})" })
                append('\n')
            }
            if (activeSkillCount > 0) {
                val sampleSkills = skills.filter { it.id in enabledSkillIds(context) }.take(12)
                append("ACTIVE SKILLS ($activeSkillCount installed): ")
                append(sampleSkills.joinToString(", ") { it.name })
                append('\n')
            }
        }.trim()
    }
}
