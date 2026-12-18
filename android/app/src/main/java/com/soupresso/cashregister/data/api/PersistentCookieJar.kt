package com.soupresso.cashregister.data.api

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class PersistentCookieJar(context: Context) : CookieJar {
    private val prefs = context.getSharedPreferences("soupresso_cookies", Context.MODE_PRIVATE)
    private val store = mutableMapOf<String, List<Cookie>>()

    init {
        prefs.all.forEach { (host, value) ->
            if (value is String && value.isNotBlank()) {
                val cookies = decode(host, value)
                if (cookies.isNotEmpty()) store[host] = cookies
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val existing = store[url.host]?.toMutableList() ?: mutableListOf()
        cookies.forEach { new ->
            existing.removeAll { it.name == new.name }
            existing.add(new)
        }
        store[url.host] = existing
        prefs.edit().putString(url.host, encode(existing)).apply()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = store[url.host] ?: emptyList()

    fun hasSession(): Boolean = store.values.any { it.isNotEmpty() }

    fun clear() {
        store.clear()
        prefs.edit().clear().apply()
    }

    private fun encode(cookies: List<Cookie>): String = cookies.joinToString("||") { c ->
        listOf(
            c.name, c.value, c.domain, c.path,
            c.expiresAt.toString(), c.secure.toString(),
            c.httpOnly.toString(), c.hostOnly.toString(),
        ).joinToString("|")
    }

    private fun decode(host: String, s: String): List<Cookie> = s.split("||").mapNotNull { part ->
        val f = part.split("|")
        if (f.size < 8) return@mapNotNull null
        try {
            val builder = Cookie.Builder()
                .name(f[0])
                .value(f[1])
                .path(f[3].ifBlank { "/" })
                .expiresAt(f[4].toLongOrNull() ?: Long.MAX_VALUE)
                .apply { if (f[5].toBoolean()) secure() }
                .apply { if (f[6].toBoolean()) httpOnly() }
            if (f[7].toBoolean()) builder.hostOnlyDomain(host) else builder.domain(f[2].ifBlank { host })
            builder.build()
        } catch (_: Exception) { null }
    }
}
