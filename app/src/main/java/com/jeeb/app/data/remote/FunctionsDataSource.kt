package com.jeeb.app.data.remote

import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Thin wrapper over HTTPS callable Cloud Functions with Arabic, user-presentable errors. */
@Singleton
class FunctionsDataSource @Inject constructor(private val functions: FirebaseFunctions) {

    @Suppress("UNCHECKED_CAST")
    suspend fun call(name: String, data: Map<String, Any?>): Map<String, Any?> {
        try {
            val result = functions.getHttpsCallable(name).call(data).await()
            return (result.getData() as? Map<String, Any?>).orEmpty()
        } catch (e: FirebaseFunctionsException) {
            throw RemoteError(e.message?.takeIf { it.isNotBlank() } ?: defaultMessage(e.code), e.code.name, e)
        } catch (e: RemoteError) {
            throw e
        } catch (e: Exception) {
            throw RemoteError("تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مجدداً", "UNAVAILABLE", e)
        }
    }

    private fun defaultMessage(code: FirebaseFunctionsException.Code): String = when (code) {
        FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
            "تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مجدداً"
        FirebaseFunctionsException.Code.PERMISSION_DENIED -> "ليست لديك صلاحية لتنفيذ هذه العملية"
        FirebaseFunctionsException.Code.UNAUTHENTICATED -> "يجب تسجيل الدخول أولاً"
        else -> "حدث خطأ غير متوقع"
    }
}

class RemoteError(message: String, val code: String, cause: Throwable? = null) : Exception(message, cause)
