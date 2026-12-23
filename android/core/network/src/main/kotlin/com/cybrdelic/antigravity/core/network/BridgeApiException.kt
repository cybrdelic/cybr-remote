package com.cybrdelic.antigravity.core.network

import java.io.IOException

/** Structured exception hierarchy for Bridge HTTP & transport errors. */
sealed class BridgeApiException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class Unconfigured(message: String = "Bridge URL is not configured") : BridgeApiException(message)
    class Unauthorized(message: String = "Unauthorized — check bridge token") : BridgeApiException(message)
    class HttpStatus(val code: Int, message: String) : BridgeApiException(message)
    class Transport(message: String, cause: Throwable? = null) : BridgeApiException(message, cause)
}
