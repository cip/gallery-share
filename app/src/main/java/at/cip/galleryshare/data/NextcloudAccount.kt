package at.cip.galleryshare.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** People may sign in with an email address, but DAV file paths need the internal user ID. */
object NextcloudAccount {
    private val defaultClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()

    fun request(settings: NextcloudSettings): Request {
        // Any valid path yields the authorization header and validates the server address.
        val target = davTarget(settings.server, settings.username, settings.appPassword, "/account")
            ?: throw ShareStopped(ShareFailure.SETUP)
        return Request.Builder().url(settings.server.trim().trimEnd('/') + "/ocs/v2.php/cloud/user?format=json")
            .header("Authorization", target.second).header("OCS-APIRequest", "true").get().build()
    }

    fun parse(response: Response): String {
        if (response.code == 404 || response.code in 300..399) throw ShareStopped(ShareFailure.NOT_NEXTCLOUD)
        if (response.code != 200) throw ShareStopped(statusFailure(response.code))
        val body = response.peekBody(65536).string()
        return try {
            JSONObject(body).getJSONObject("ocs").getJSONObject("data").getString("id")
        } catch (_: JSONException) {
            throw ShareStopped(ShareFailure.NOT_NEXTCLOUD)
        }
    }

    fun resolve(settings: NextcloudSettings, http: OkHttpClient = defaultClient): NextcloudSettings =
        settings.copy(userId = http.newCall(request(settings)).execute().use(::parse))
}
