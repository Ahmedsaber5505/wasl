package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun friendlyErrorMessage(exception: Throwable): String {
    val root = generateSequence(exception) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull() ?: exception
    val msg = root.message.orEmpty()
    return when {
        msg.contains("Quota exceeded", ignoreCase = true) ->
            "تم بلوغ حد الاستخدام اليومي المجاني لقاعدة البيانات، سيتم التجديد غداً."
        msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
            "تعذّر إتمام العملية بسبب صلاحيات الوصول. يرجى المحاولة مجدداً."
        msg.contains("FAILED_PRECONDITION", ignoreCase = true) ->
            "تحتاج قاعدة البيانات إلى تحديث الفهرس. يرجى المحاولة بعد قليل."
        msg.contains("UNAVAILABLE", ignoreCase = true) || msg.contains("offline", ignoreCase = true) ->
            "لا يوجد اتصال بالإنترنت حالياً. تحقق من الشبكة وحاول مجدداً."
        else -> "حدث خطأ غير متوقع، يرجى المحاولة مرة أخرى."
    }
}
