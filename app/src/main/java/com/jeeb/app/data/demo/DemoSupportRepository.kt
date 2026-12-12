package com.jeeb.app.data.demo

import com.jeeb.app.domain.model.ActivationRequest
import com.jeeb.app.domain.model.Support
import com.jeeb.app.domain.model.SupportMessage
import com.jeeb.app.domain.repository.SupportRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Demo support chat: a welcome message, and an automatic answer to each message. */
@Singleton
class DemoSupportRepository @Inject constructor() : SupportRepository {
    private val list = MutableStateFlow(listOf(
        SupportMessage("w", true, "مرحبا بيك في دعم «جيب» 👋 اكتبلنا أي سؤال، ولا اطلب تفعيل خطة من صفحة الخطط.", System.currentTimeMillis() - 86_400_000),
    ))
    private val _unread = MutableStateFlow(false)
    override val messages: Flow<List<SupportMessage>> = list
    override val unread: Flow<Boolean> = _unread

    override suspend fun send(text: String, request: ActivationRequest?) {
        val body = text.trim().take(Support.MAX_TEXT)
        if (body.isEmpty()) throw DemoError("اكتب رسالتك أولاً")
        val now = System.currentTimeMillis()
        val answer = if (request != null) "وصلنا طلبك ✅ نفعّلولك «${request.tier.labelAr}» في أقرب وقت (عادةً في نفس النهار)."
        else "شكراً، وصلت رسالتك. نردّو عليك في أقرب وقت."
        list.value = list.value + SupportMessage("u$now", false, body, now, request) + SupportMessage("s$now", true, answer, now + 1)
    }

    override suspend fun markRead() { _unread.value = false }
}
