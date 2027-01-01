package com.joeysretro.joey64.sync

import com.joeysretro.joey64.BuildConfig
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

/**
 * A service Joey64 is registered with. [id] and [secret] come from the build (local.properties, never in the source): a build
 * without them doesn't offer the service. [secret]: only where the service asks an installed app for one; it protects nothing.
 * [sign]: where a sign-in is asked for. [token]: where it is turned into a key for requests. [api], [files]: where those go.
 */
internal class OnlineService(val kind: Kind, val id: String, val secret: String?, val scope: String, val sign: HttpUrl, val token: HttpUrl, val api: HttpUrl, val files: HttpUrl = api) {
    /** [key]: what it is called in the settings, so it stays. */
    enum class Kind(val key: String, val title: String, val folders: List<String>) { OneDrive("onedrive", "OneDrive", listOf("Apps", "Joey64")), Dropbox("dropbox", "Dropbox", listOf("Apps", "Joey64")), Google("google", "Google Drive", listOf("Joey64")) }

    companion object {
        fun of(kind: Kind): OnlineService = when (kind) {
            // Accounts of persons: a company's or school's has no folder of an app's own.
            Kind.OneDrive -> "https://login.microsoftonline.com/consumers/oauth2/v2.0/".let { at ->
                OnlineService(kind, BuildConfig.ONEDRIVE_ID, null, "Files.ReadWrite.AppFolder offline_access openid email", "${at}devicecode".toHttpUrl(), "${at}token".toHttpUrl(), "https://graph.microsoft.com/v1.0/".toHttpUrl())
            }
            // What it may do is set where Joey64 is registered: its own folder, and whose account it is.
            Kind.Dropbox -> OnlineService(kind, BuildConfig.DROPBOX_KEY, null, "", "https://www.dropbox.com/oauth2/authorize".toHttpUrl(), "https://api.dropboxapi.com/oauth2/token".toHttpUrl(), "https://api.dropboxapi.com/2/".toHttpUrl(), "https://content.dropboxapi.com/2/".toHttpUrl())
            // Only what Joey64 puts there itself.
            Kind.Google -> OnlineService(kind, BuildConfig.GOOGLE_ID, BuildConfig.GOOGLE_SECRET, "https://www.googleapis.com/auth/drive.file", "https://oauth2.googleapis.com/device/code".toHttpUrl(), "https://oauth2.googleapis.com/token".toHttpUrl(), "https://www.googleapis.com/drive/v3/".toHttpUrl(), "https://www.googleapis.com/upload/drive/v3/".toHttpUrl())
        }
        /** [kind] with everything at one address of this device's own, for tests. */
        fun at(kind: Kind, base: HttpUrl): OnlineService {
            val s = of(kind)
            fun u(p: String) = base.resolve(p)!!
            return OnlineService(kind, "joey64-test", s.secret?.let { "test" }, s.scope, u("sign"), u("token"), u("api/"), u("files/"))
        }
        /** The services this build can sign in to. */
        fun all(): List<OnlineService> = Kind.entries.map(::of).filter { it.id.isNotEmpty() && it.secret != "" }
    }
}

/** An answer's words; one that isn't what it should be is as good as none. */
internal fun words(what: String, b: ByteArray): JSONObject = try { JSONObject(String(b, Charsets.UTF_8)) } catch (e: JSONException) { throw PlaceOffline("$what: not an answer") }
/** [key]'s text, or null: org.json gives "" or "null" for one that isn't there. */
internal fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

/**
 * A sign-in that is kept: the long-lived key ([refresh]) gets a new short-lived one when that runs out. A service can give a
 * new long-lived one with it, which is kept ([keep]) before anything else is done with it.
 */
internal class OnlineAccount(val service: OnlineService, private var refresh: String, private val now: () -> Long = System::currentTimeMillis, private val keep: (String) -> Unit) {
    private var key: String? = null
    private var until = 0L

    @Synchronized fun key(calls: ServerCalls): String {
        key?.let { if (now() < until) return it }
        val asked = now()
        val a = ask(service, calls, "refresh", service.token, mapOf("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to service.id, "client_secret" to service.secret))
        val new = a.text("access_token")
        if (new == null) {
            // Only what says that this sign-in is over ends it; a service that isn't well, or a registration that isn't, doesn't.
            if (a.text("error") in OVER) throw PlaceDenied("refresh: ${a.text("error")}")
            throw PlaceOffline("refresh: ${a.text("error")?.filter { it.isLetterOrDigit() || it == '_' }?.take(40)}")
        }
        a.text("refresh_token")?.takeIf { it != refresh }?.let { keep(it); refresh = it }
        until = asked + (a.optLong("expires_in", 600L) - 120L).coerceAtLeast(30L) * 1000
        key = new
        return new
    }

    /** [old] wasn't taken. */
    @Synchronized fun drop(old: String) { if (key == old) key = null }

    companion object {
        private val OVER = setOf("invalid_grant", "interaction_required", "consent_required", "login_required")

        /** One question to a service's sign-in, whose answer has words for a refusal too. */
        fun ask(s: OnlineService, calls: ServerCalls, what: String, at: HttpUrl, form: Map<String, String?>): JSONObject {
            val body = FormBody.Builder(Charsets.UTF_8).apply { form.forEach { (k, v) -> if (v != null) add(k, v) } }.build()
            return calls.run(what, Request.Builder().url(at).post(body).header("User-Agent", "Joey64").header("Accept", "application/json").build()) { r ->
                if (r.code !in 200..299 && r.code !in listOf(400, 401, 403, 428)) throw PlaceOffline("$what: ${r.code}")
                words(what, ServerCalls.text(r))
            }
        }
    }
}

/** What signing in gave: the key to keep, and who it is. [who] tells one account from another, [name] is for showing and can be empty. */
internal class SignedIn(val refresh: String, val who: String, val name: String)

/** Signing in with a short code on another device: the player opens [page] there and types [code]. Each call blocks. */
internal class DeviceSignIn private constructor(private val service: OnlineService, val page: String, val code: String, private val device: String, private val calls: ServerCalls, private var every: Long, val lasts: Long, private val until: Long, private val now: () -> Long) {
    enum class Step { Waiting, Signed, Late, Refused }
    var signed: SignedIn? = null; private set
    /** How long to wait before the next [look], in ms. */
    val wait get() = every * 1000

    /** Whether the player has signed in by now. No answer is a reason to look again, not an end. */
    fun look(): Step {
        if (now() >= until) return Step.Late
        val a = try { OnlineAccount.ask(service, calls, "sign-in", service.token, mapOf("grant_type" to "urn:ietf:params:oauth:grant-type:device_code", "device_code" to device, "client_id" to service.id, "client_secret" to service.secret)) }
            catch (e: PlaceOffline) { return Step.Waiting }
        val key = a.text("access_token"); val refresh = a.text("refresh_token")
        if (key != null && refresh != null) { signed = if (service.kind == OnlineService.Kind.Google) asked(key, refresh) else SignedIn(refresh, who(a), name(a)); return Step.Signed }
        return when (a.text("error")) {
            "authorization_pending" -> Step.Waiting
            "slow_down" -> { every += 5; Step.Waiting }
            "authorization_declined", "access_denied" -> Step.Refused
            else -> Step.Late
        }
    }

    /** Google says whose account it is only when it's asked. Without an answer the name stays empty. */
    private fun asked(key: String, refresh: String): SignedIn {
        val u = try { calls.run("account", Request.Builder().url(service.api.resolve("about?fields=user(permissionId,emailAddress)")!!).header("User-Agent", "Joey64").header("Authorization", "Bearer $key").build()) { r -> if (r.code == 200) words("account", ServerCalls.text(r)).optJSONObject("user") else null } } catch (e: IOException) { null }
        return SignedIn(refresh, u?.text("permissionId").orEmpty(), u?.text("emailAddress").orEmpty())
    }

    fun stop() = calls.stop()

    companion object {
        fun start(service: OnlineService, calls: ServerCalls = ServerCalls(), now: () -> Long = System::currentTimeMillis): DeviceSignIn {
            val asked = now()
            val a = OnlineAccount.ask(service, calls, "sign-in", service.sign, mapOf("client_id" to service.id, "scope" to service.scope))
            val page = a.text("verification_uri") ?: a.text("verification_url"); val code = a.text("user_code"); val device = a.text("device_code")
            // The player is sent there, and the browser opened on it.
            if (page == null || code == null || device == null || !page.startsWith("https://")) throw PlaceOffline("sign-in: no code")
            val lasts = a.optLong("expires_in", 900L).coerceIn(60L, 3600L)
            return DeviceSignIn(service, page, code, device, calls, a.optLong("interval", 5L).coerceIn(1L, 60L), lasts, asked + lasts * 1000, now)
        }

        /** What the service says of the account beside the keys. It came straight from the service, so its seal isn't looked at. */
        private fun said(a: JSONObject): JSONObject? = try { a.text("id_token")?.split('.')?.getOrNull(1)?.let { JSONObject(String(Base64.getUrlDecoder().decode(it), Charsets.UTF_8)) } } catch (e: Exception) { null }
        private fun who(a: JSONObject) = said(a)?.text("sub").orEmpty()
        private fun name(a: JSONObject) = said(a)?.let { it.text("email") ?: it.text("preferred_username") }.orEmpty()
    }
}

/**
 * Signing in on the service's own page, for one that has no short code. The page either comes back to Joey64 ([back]) or shows
 * a long code to paste. [verifier] never leaves this device before the code is turned in, so the code alone is worth nothing
 * to another app that sees it.
 */
internal class LinkSignIn(private val service: OnlineService, val verifier: String = random(), val state: String = random()) {
    /** Where the service's page sends the player afterwards. It has to be in the registration just like this. */
    val back get() = back(service)

    fun page(comesBack: Boolean): HttpUrl = service.sign.newBuilder().addQueryParameter("client_id", service.id).addQueryParameter("response_type", "code").addQueryParameter("code_challenge_method", "S256")
        .addQueryParameter("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))).addQueryParameter("token_access_type", "offline")
        .apply { if (comesBack) { addQueryParameter("redirect_uri", back); addQueryParameter("state", state) } }.build()

    /** The code in the address the page sent the player to, or null when it isn't an answer to this sign-in. */
    fun code(address: String): String? {
        if (!address.startsWith("$back?")) return null
        val q = ("http://x/?" + address.substringAfter('?')).toHttpUrlOrNull() ?: return null
        return q.queryParameter("code")?.takeIf { q.queryParameter("state") == state }
    }

    /** Turns [code] in. Null: the service doesn't take it. Blocks. */
    fun turnIn(code: String, comesBack: Boolean, calls: ServerCalls = ServerCalls()): SignedIn? {
        val a = OnlineAccount.ask(service, calls, "sign-in", service.token, mapOf("grant_type" to "authorization_code", "code" to code.trim(), "code_verifier" to verifier, "client_id" to service.id, "redirect_uri" to back.takeIf { comesBack }))
        val key = a.text("access_token"); val refresh = a.text("refresh_token")
        if (key == null || refresh == null) { if (a.text("error") == "invalid_grant" || a.text("error") == "invalid_request") return null; throw PlaceOffline("sign-in: no key") }
        return SignedIn(refresh, a.text("account_id").orEmpty(), name(key, calls))
    }

    /** Only for showing whose account it is, so it can stay empty. */
    private fun name(key: String, calls: ServerCalls): String = try {
        calls.run("account", Request.Builder().url(service.api.resolve("users/get_current_account")!!).post("null".toRequestBody("application/json".toMediaType())).header("User-Agent", "Joey64").header("Authorization", "Bearer $key").build()) { r -> if (r.code == 200) words("account", ServerCalls.text(r)).text("email").orEmpty() else "" }
    } catch (e: IOException) { "" }

    companion object {
        /** The address a service's page came back with, until the sign-in that waits for it has looked at it. */
        val came = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        fun back(s: OnlineService) = "db-${s.id}://2/token"
        private fun random() = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
    }
}
