package com.blinkbot.wear.server

import fi.iki.elonen.NanoHTTPD

class ParentSettingsServer(
    private val api: SettingsApi,
    port: Int = 8080,
) : NanoHTTPD(port) {
    override fun serve(session: IHTTPSession): Response {
        val body = readBody(session)
        val headers = session.headers.mapKeys { it.key }
        val query = session.parms ?: emptyMap()
        val result = api.handle(
            method = session.method.name,
            path = session.uri ?: "/",
            headers = headers,
            body = body,
            query = query,
        )
        val response = newFixedLengthResponse(
            Response.Status.lookup(result.status) ?: Response.Status.OK,
            result.contentType,
            result.body,
        )
        result.setCookie?.let { response.addHeader("Set-Cookie", it) }
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    private fun readBody(session: IHTTPSession): String {
        return try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            files["postData"].orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}
