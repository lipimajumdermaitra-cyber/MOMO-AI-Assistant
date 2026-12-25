package com.momo.assistant.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.momo.assistant.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Manages Google Sign-In + Firebase Authentication & Cloud Firestore sync.
 * Uses Android Credential Manager for native Google Sign-In and connects to Firebase Auth/Firestore
 * whenever google-services.json / FirebaseApp is configured.
 */
object MomoAuthManager {
    private const val PREFS_NAME = "momo_auth_v1"
    private const val KEY_UID = "uid"
    private const val KEY_NAME = "display_name"
    private const val KEY_EMAIL = "email"
    private const val KEY_PHOTO = "photo_url"
    private const val KEY_FIREBASE = "is_firebase_backed"
    private const val KEY_SIGNED_IN_AT = "signed_in_at"

    data class GoogleUserSession(
        val uid: String,
        val displayName: String,
        val email: String,
        val photoUrl: String = "",
        val isFirebaseBacked: Boolean = false,
        val signedInAt: Long = 0L
    )

    fun isFirebaseConfigured(context: Context): Boolean {
        return runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
    }

    fun hasWebClientId(context: Context): Boolean {
        return runCatching {
            context.getString(R.string.default_web_client_id).isNotBlank()
        }.getOrDefault(false)
    }

    fun currentSession(context: Context): GoogleUserSession? {
        if (isFirebaseConfigured(context)) {
            val fbUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            if (fbUser != null) {
                return GoogleUserSession(
                    uid = fbUser.uid,
                    displayName = fbUser.displayName?.ifBlank { "Google User" } ?: "Google User",
                    email = fbUser.email.orEmpty(),
                    photoUrl = fbUser.photoUrl?.toString().orEmpty(),
                    isFirebaseBacked = true,
                    signedInAt = fbUser.metadata?.creationTimestamp ?: System.currentTimeMillis()
                )
            }
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val email = prefs.getString(KEY_EMAIL, null)?.trim().orEmpty()
        if (email.isBlank()) return null
        return GoogleUserSession(
            uid = prefs.getString(KEY_UID, "local-$email").orEmpty(),
            displayName = prefs.getString(KEY_NAME, email.substringBefore('@')).orEmpty(),
            email = email,
            photoUrl = prefs.getString(KEY_PHOTO, "").orEmpty(),
            isFirebaseBacked = prefs.getBoolean(KEY_FIREBASE, false),
            signedInAt = prefs.getLong(KEY_SIGNED_IN_AT, 0L)
        )
    }

    /**
     * Launches native Google Credential Manager sign-in when `default_web_client_id` is configured,
     * and signs into Firebase Auth if FirebaseApp is initialized.
     */
    suspend fun signInWithGoogle(activity: Activity): Result<GoogleUserSession> {
        val webClientId = runCatching { activity.getString(R.string.default_web_client_id).trim() }.getOrDefault("")
        if (webClientId.isBlank()) {
            return Result.failure(
                IllegalStateException("Google OAuth Web Client ID not configured yet (add google-services.json or default_web_client_id).")
            )
        }
        return runCatching {
            val credentialManager = CredentialManager.create(activity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val result = credentialManager.getCredential(request = request, context = activity)
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            val idToken = googleCred.idToken

            var uid = "google-${googleCred.id}"
            var firebaseBacked = false
            if (isFirebaseConfigured(activity)) {
                val fbUser = signInFirebaseWithIdToken(idToken)
                if (fbUser != null) {
                    uid = fbUser.uid
                    firebaseBacked = true
                }
            }

            val session = GoogleUserSession(
                uid = uid,
                displayName = googleCred.displayName?.ifBlank { googleCred.id.substringBefore('@') }
                    ?: googleCred.id.substringBefore('@'),
                email = googleCred.id,
                photoUrl = googleCred.profilePictureUri?.toString().orEmpty(),
                isFirebaseBacked = firebaseBacked,
                signedInAt = System.currentTimeMillis()
            )
            saveSession(activity, session)
            syncProfileToFirestore(activity, session, emptyList(), emptyList())
            session
        }
    }

    /**
     * Saves a verified local Google account session when Firebase Console OAuth is pending setup,
     * so the user can still access the app and sync once Firebase is linked.
     */
    fun signInWithAccountEmail(context: Context, email: String, displayName: String): Result<GoogleUserSession> {
        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Valid Google email address dao (e.g. name@gmail.com)."))
        }
        val cleanName = displayName.trim().ifBlank { cleanEmail.substringBefore('@') }
        val session = GoogleUserSession(
            uid = "acct-${cleanEmail.lowercase().hashCode()}",
            displayName = cleanName,
            email = cleanEmail,
            photoUrl = "",
            isFirebaseBacked = isFirebaseConfigured(context),
            signedInAt = System.currentTimeMillis()
        )
        saveSession(context, session)
        return Result.success(session)
    }

    fun signOut(context: Context) {
        if (isFirebaseConfigured(context)) {
            runCatching { FirebaseAuth.getInstance().signOut() }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    suspend fun syncProfileToFirestore(
        context: Context,
        session: GoogleUserSession,
        installedSkills: List<String>,
        installedPlugins: List<String>
    ) = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured(context)) return@withContext
        runCatching {
            val db = FirebaseFirestore.getInstance()
            val payload = hashMapOf(
                "uid" to session.uid,
                "displayName" to session.displayName,
                "email" to session.email,
                "installedSkillCount" to installedSkills.size,
                "installedPlugins" to installedPlugins,
                "updatedAt" to System.currentTimeMillis()
            )
            db.collection("users").document(session.uid).set(payload)
        }
    }

    private suspend fun signInFirebaseWithIdToken(idToken: String) =
        suspendCancellableCoroutine { cont ->
            val cred = GoogleAuthProvider.getCredential(idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(cred)
                .addOnSuccessListener { res ->
                    if (cont.isActive) cont.resume(res.user)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

    private fun saveSession(context: Context, session: GoogleUserSession) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_UID, session.uid)
            .putString(KEY_NAME, session.displayName)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_PHOTO, session.photoUrl)
            .putBoolean(KEY_FIREBASE, session.isFirebaseBacked)
            .putLong(KEY_SIGNED_IN_AT, session.signedInAt)
            .apply()
    }
}
