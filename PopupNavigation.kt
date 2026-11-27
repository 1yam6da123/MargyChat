package com.lyambda123.margychat

import java.net.URI
import java.net.URISyntaxException

internal class PopupNavigation(private val open: (String) -> Unit) {
    private var dispatched = false

    fun intercept(address: String): Boolean {
        // Margy opens a blank window on the tap, then assigns its URL after a network request.
        if (address.substringBefore('#').equals("about:blank", ignoreCase = true)) return false
        if (dispatched) return true
        val uri = try {
            URI(address)
        } catch (_: URISyntaxException) {
            return true
        }
        val external = when (uri.scheme?.lowercase()) {
            "https", "http", "tg" -> !uri.host.isNullOrBlank() && uri.rawUserInfo == null
            else -> false
        }
        if (external) {
            dispatched = true
            open(address)
        }
        return true
    }
}
