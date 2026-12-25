package app.pineapple.pilot

import android.util.Base64
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * "Sign in with ChatGPT" for apps, so Pilot can use the plan someone already pays for. OpenAI registers each installation
 * itself; no other app's identity is borrowed. The flow follows Freedive,
 * Copyright (c) 2026 Larry Wang, MIT (github.com/LarryWg/freedive); its licence is in assets/licenses/freedive.txt.
 */
class ChatGpt(private val safe: Safe) {
    private val issuer = "https://auth.openai.com/api/accounts"
    private val resource = "https://api.openai.com/v1"
    private val scope = "chatgpt.tokens.use.direct"
    private var access: String? = null
    private var until = 0L

    val signedIn get() = safe.secret("chatgpt") != null

    /** One attempt. Open [address] in a tab, then wait for [finish]. */
    inner class Attempt : Closeable {
        private val door = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        private val back = "http://127.0.0.1:${door.localPort}/auth/callback"
        private val state = random(); private val verifier = random(); private val nonce = random()
        private val known = safe.text("client")
        val address = "$issuer/authorize?" + form(
            "state" to state, "code_challenge" to digest(verifier), "code_challenge_method" to "S256", "response_type" to "code", "redirect_uri" to back, "nonce" to nonce,
            "scope" to "openid profile email offline_access resource.invoke $scope", "client_id" to (known ?: "dynamic_agent_client"), "resource" to resource,
            "ext_agent_host_id" to (safe.text("host") ?: "urn:uuid:${UUID.randomUUID()}".also { safe.put("host", it) }),
        ) + if (known == null) "&agent_name_hint=Pineapple" else ""

        /** Blocking, for up to five minutes. False if the user said no. */
        fun finish(): Boolean {
            val end = System.nanoTime() + 300_000_000_000
            while (true) {
                val left = (end - System.nanoTime()) / 1_000_000
                if (left <= 0) throw BrainError("The sign-in took too long. Try again")
                door.soTimeout = left.toInt()
                val got = try { door.accept() } catch (_: SocketTimeoutException) { continue }
                val answer = got.use { peer ->
                    peer.soTimeout = 3000
                    val line = runCatching { peer.getInputStream().bufferedReader().readLine() }.getOrNull()
                    val r = line?.let { callback(it, state) }
                    val page = "<!doctype html><meta name=viewport content='width=device-width'><meta name=color-scheme content='light dark'><body style='font:18px system-ui;padding:40px'>" + if (r == null) "Nothing here." else "You can go back to Pilot."
                    runCatching { peer.getOutputStream().write("HTTP/1.1 ${if (r == null) "404 Not Found" else "200 OK"}\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: ${page.toByteArray().size}\r\n\r\n$page".toByteArray()) }
                    r
                } ?: continue
                val code = answer.first ?: return false
                val client = answer.second ?: known ?: throw BrainError("ChatGPT didn't finish the sign-in. Try again")
                val reply = try {
                    post("$issuer/oauth/token", form("grant_type" to "authorization_code", "code" to code, "code_verifier" to verifier, "client_id" to client, "redirect_uri" to back, "resource" to resource))
                } catch (e: BrainError) { safe.put("client", null); throw e }
                val claims = JSONObject(String(Base64.decode(reply.optString("id_token").split('.').getOrElse(1) { "" }, Base64.URL_SAFE)).ifEmpty { "{}" })
                if (claims.optString("nonce") != nonce) throw BrainError("The sign-in didn't match this phone. Try again")
                safe.put("client", client)
                take(reply)
                return true
            }
        }

        override fun close() = door.close()
    }

    /** Blocking. A pass that is good for at least a minute. */
    @Synchronized fun bearer(): String {
        access?.takeIf { System.currentTimeMillis() < until - 60_000 }?.let { return it }
        val refresh = safe.secret("chatgpt") ?: throw BrainError("Sign in to ChatGPT first", true)
        try {
            take(post("$issuer/oauth/token", form("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to safe.text("client").orEmpty(), "resource" to resource)))
        } catch (e: BrainError) { if (e.signedOut) { access = null; safe.keep("chatgpt", null) }; throw e }
        return access!!
    }

    private fun take(r: JSONObject) {
        if (scope !in r.optString("scope").split(' ')) throw BrainError("ChatGPT was signed in without permission to use your plan. Sign in again and allow it", true)
        access = r.getString("access_token"); until = System.currentTimeMillis() + r.optLong("expires_in", 600) * 1000
        r.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { safe.keep("chatgpt", it) }
    }

    /** Blocking. */
    @Synchronized fun signOut() {
        val old = safe.secret("chatgpt"); val client = safe.text("client")
        access = null; safe.keep("chatgpt", null); safe.put("client", null)
        if (old != null) runCatching { post("$issuer/oauth/revoke", form("token" to old, "token_type_hint" to "refresh_token", "client_id" to client.orEmpty())) }
    }

    private fun post(to: String, body: String): JSONObject {
        val c = URL(to).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 15_000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded"); c.setRequestProperty("Accept", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code == 400 || code == 401 || code == 403) throw BrainError("ChatGPT needs you to sign in again", true)
            if (code != 200) throw BrainError("ChatGPT's sign-in isn't answering ($code)")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() }.ifEmpty { "{}" })
        } catch (e: BrainError) { throw e } catch (e: IOException) { throw BrainError("ChatGPT can't be reached") } finally { c.disconnect() }
    }

    companion object {
        private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        private fun random() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        private fun digest(s: String) = encode(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))
        internal fun form(vararg p: Pair<String, String>) = p.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }

        /** The code and the installation's own identity, or a null code when the user said no. Null for anything that isn't the answer we are waiting for. */
        internal fun callback(line: String, state: String): Pair<String?, String?>? {
            val path = Regex("GET (/auth/callback\\?\\S+) HTTP/1\\.[01]").matchEntire(line)?.groupValues?.get(1) ?: return null
            val all = path.substringAfter('?').split('&').groupBy({ it.substringBefore('=') }, { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") })
            if (all.values.any { it.size != 1 } || all["state"]?.single() != state) return null
            if ("error" in all) return null to null
            val code = all["code"]?.single()?.takeIf { it.isNotEmpty() } ?: return null
            return code to all["client_id"]?.single()?.also { if (!it.matches(Regex("[A-Za-z0-9_-]{1,256}"))) return null }
        }
    }
}
