package com.whitelight.bakery

import com.whitelight.bakery.shared.BakeryRepository
import com.whitelight.bakery.shared.configureBakerySerialization
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

/** Supabase config comes from BuildConfig only; no keys are hardcoded in source. */
object BakeryAppContainer {
    val hasConfig: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val repository: BakeryRepository by lazy {
        BakeryRepository(
            client = HttpClient(OkHttp) { configureBakerySerialization() },
            supabaseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
        )
    }
}
