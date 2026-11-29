package com.whitelight.bakery.desktop

import com.whitelight.bakery.shared.BakeryRepository
import com.whitelight.bakery.shared.configureBakerySerialization
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

/** Desktop reads Supabase config from the environment/JVM properties; no keys in source. */
object DesktopAppContainer {
    private fun config(envName: String, propertyName: String): String =
        System.getenv(envName)?.takeIf { it.isNotBlank() }
            ?: System.getProperty(propertyName)?.takeIf { it.isNotBlank() }
            ?: ""

    val supabaseUrl: String = config("SUPABASE_URL", "whitelight.supabaseUrl")
    val anonKey: String = config("SUPABASE_ANON_KEY", "whitelight.supabaseAnonKey")

    val hasConfig: Boolean get() = supabaseUrl.isNotBlank() && anonKey.isNotBlank()

    val repository: BakeryRepository by lazy {
        BakeryRepository(
            client = HttpClient(CIO) { configureBakerySerialization() },
            supabaseUrl = supabaseUrl,
            anonKey = anonKey,
        )
    }
}
