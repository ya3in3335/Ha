package com.jeeb.app.data.remote

/** A user-presentable (Arabic) error from a backend operation. */
class RemoteError(message: String, val code: String, cause: Throwable? = null) : Exception(message, cause)
