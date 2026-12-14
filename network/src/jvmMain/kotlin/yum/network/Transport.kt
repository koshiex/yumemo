package yum.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.NoRouteToHostException
import java.net.UnknownHostException

internal actual fun platformClient() =
    HttpClient(OkHttp) {
        configureLookup()
        engine {
            config {
                retryOnConnectionFailure(false)
                followRedirects(false)
            }
        }
    }

internal actual fun Exception.isOffline() =
    this is UnknownHostException || this is NoRouteToHostException
