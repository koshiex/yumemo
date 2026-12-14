package yum.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorNotConnectedToInternet

internal actual fun platformClient() =
    HttpClient(Darwin) {
        configureLookup()
        engine {
            configureSession {
                setURLCache(null)
                setHTTPCookieStorage(null)
            }
        }
    }

internal actual fun Exception.isOffline() =
    this is DarwinHttpRequestException && origin.code == NSURLErrorNotConnectedToInternet
