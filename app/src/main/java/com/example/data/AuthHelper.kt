package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun getDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return try {
        context.getString(resId).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (com.google.firebase.auth.FirebaseUser) -> Unit,
    onUnauthenticated: () -> Unit,
    onAuthError: (String) -> Unit = {},
    scope: CoroutineScope,
) {
    Firebase.auth.currentUser?.let { existing ->
        onAuthSuccess(existing)
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = getDefaultWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(false)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val result = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = result.user ?: Firebase.auth.currentUser
                if (user != null) {
                    onAuthSuccess(user)
                } else {
                    onAuthError("تعذّر إكمال تسجيل الدخول بحساب Google. يرجى المحاولة يدوياً.")
                    onUnauthenticated()
                }
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.d("Auth", "Auto sign-in cancelled: ${e.message}")
            onUnauthenticated()
        } catch (e: Exception) {
            Log.w("Auth", "Auto sign-in failed", e)
            // Only surface an error if Credential Manager returned a real token/auth failure
            if (e is com.google.firebase.auth.FirebaseAuthException) {
                onAuthError(formatAuthError(e))
            }
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (com.google.firebase.auth.FirebaseUser) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    Firebase.auth.currentUser?.let { existing ->
        onAuthSuccess(existing)
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("تعذّر تشغيل تسجيل الدخول من هذه الشاشة.")
        return
    }
    val clientId = getDefaultWebClientId(context) ?: run {
        onAuthError("إعداد تسجيل الدخول بحساب Google غير مكتمل في هذه النسخة.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val result = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = result.user ?: Firebase.auth.currentUser
                if (user != null) {
                    onAuthSuccess(user)
                } else {
                    onAuthError("تعذّر حفظ جلسة الدخول. يرجى المحاولة مرة أخرى.")
                }
            } else {
                onAuthError("نوع بيانات الاعتماد غير مدعوم.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(formatAuthError(e))
        }
    }
}

private fun formatAuthError(error: Exception): String {
    val msg = error.message.orEmpty()
    return when {
        msg.contains("10:", ignoreCase = true) ||
            msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            msg.contains("SHA-1", ignoreCase = true) ->
            "تعذّر التحقق من بصمة التطبيق (SHA-1) في Google. يرجى التأكد من إضافة بصمة APK في Firebase."
        msg.contains("network", ignoreCase = true) ||
            msg.contains("timeout", ignoreCase = true) ->
            "تعذّر الاتصال بخوادم Google. تحقق من اتصال الإنترنت وحاول مجدداً."
        msg.contains("NoCredentialException", ignoreCase = true) ||
            msg.contains("no credential", ignoreCase = true) ->
            "لا يوجد حساب Google متاح على الجهاز حالياً. تأكد من تسجيل الدخول في إعدادات الهاتف."
        else -> error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "تعذّر تسجيل الدخول بحساب Google."
    }
}

fun performSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
