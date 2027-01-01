package com.whitelight.bakery.shared

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Shared, lenient JSON configuration: Supabase may add fields at any time. */
private val BakeryJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/** Install JSON negotiation once; each platform supplies its own HTTP engine. */
fun HttpClientConfig<*>.configureBakerySerialization() {
    // We inspect every status ourselves so PostgREST/GoTrue error JSON is parsed
    // before any array/object decoding is attempted.
    expectSuccess = false
    install(ContentNegotiation) {
        json(BakeryJson)
    }
    // Installed without defaults so engine timeouts stay unchanged; individual
    // calls opt into a longer timeout with `timeout { ... }` (see postStockMovement).
    install(HttpTimeout)
}

/**
 * Only a real JWT may be sent as a bearer token. A publishable `sb_publishable_...`
 * key is an API key (apikey header), never an Authorization credential.
 */
private fun isJwt(value: String?): Boolean {
    val token = value?.trim().orEmpty()
    return token.startsWith("eyJ") && token.count { it == '.' } == 2
}

private const val MAX_TRANSIENT_RETRIES = 3
private const val INITIAL_BACKOFF_MS = 400L
private const val TOKEN_REFRESH_MARGIN_MS = 50L * 60L * 1000L

/** Longer per-request timeout for stock postings; the RPC can be slow under load. */
private const val STOCK_MOVEMENT_TIMEOUT_MS = 60_000L

/** True when the client gave up waiting, so the server may already have committed. */
private fun Throwable.isTimeoutFailure(): Boolean {
    if (this is SocketTimeoutException || this is HttpRequestTimeoutException) return true
    val text = message?.lowercase() ?: return false
    return text.contains("timed out") || text.contains("timeout") || text.contains("took too long")
}

private fun isTransientNetworkFailure(e: Throwable): Boolean = when (e) {
    is UnknownHostException, is SocketTimeoutException, is ConnectException -> true
    else -> false
}

/** Retry DNS, connection and timeout failures with modest exponential backoff. */
private suspend fun <T> retryTransientNetwork(block: suspend () -> T): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (e: Exception) {
            if (!isTransientNetworkFailure(e) || attempt >= MAX_TRANSIENT_RETRIES) throw e
            delay(INITIAL_BACKOFF_MS * (1L shl attempt))
            attempt++
        }
    }
}

/** Friendly, URL-free messages for connectivity and validation failures. */
private fun friendlyNetworkMessage(e: Exception): String = when (e) {
    is UnknownHostException -> "No internet connection. Check your connection and try again."
    is SocketTimeoutException, is HttpRequestTimeoutException ->
        "The server took too long to respond. Please try again."
    is ConnectException -> "Cannot connect to the server. Check your connection and try again."
    else -> "Unable to reach the server. Check your connection and try again."
}

/** Never leak raw URLs, exception class names or internal timeout strings to the UI. */
private fun sanitizeUserMessage(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val lower = value.lowercase()
    return when {
        lower.contains("http://") || lower.contains("https://") ->
            "Unable to reach the server. Check your connection and try again."
        lower.contains("timeout") || lower.contains("timed out") ->
            "The server took too long to respond. Please try again."
        lower.contains("unknownhost") || lower.contains("connectexception") ->
            "No internet connection. Check your connection and try again."
        lower.contains("email not confirmed") || lower.contains("email_not_confirmed") ->
            "This account is waiting for owner approval. Ask the owner to approve it in Users."
        lower.contains("user already registered") ||
            (lower.contains("already") && lower.contains("email")) ||
            (lower.contains("already registered") && lower.contains("email")) ||
            lower.contains("email address already") ||
            lower.contains("already been registered") ->
            "This email already has an account. Ask the owner to restore / re-approve it from Users " +
                "instead of registering again."
        else -> value
    }
}

/** Pull the most useful human-readable message out of a Supabase JSON error body. */
private fun errorMessage(json: JsonObject?): String? {
    if (json == null) return null
    return listOf("message", "error_description", "error", "msg", "details", "hint")
        .mapNotNull { key -> sanitizeUserMessage((json[key] as? JsonPrimitive)?.content) }
        .firstOrNull()
}

/**
 * Thin Supabase REST client: Auth (/auth/v1) + PostgREST (/rest/v1).
 * URL and anon key are supplied by the caller (BuildConfig on Android, env on desktop).
 * All data reads/writes are performed with the signed-in user's JWT so RLS applies.
 */
class BakeryRepository(
    private val client: HttpClient,
    private val supabaseUrl: String,
    private val anonKey: String,
) {
    val session = AuthSession()

    private val baseUrl: String get() = supabaseUrl.trimEnd('/')

    fun isSignedIn(): Boolean = session.accessToken != null

    /**
     * Always send the anon/publishable key as `apikey`. Attach `Authorization` only
     * when a valid JWT exists: first the signed-in user's access token, otherwise a
     * legacy JWT anon key. Blank tokens and `sb_publishable_...` keys never become
     * `Bearer` values (that was the cause of PGRST301).
     */
    private fun HttpRequestBuilder.supabaseHeaders() {
        header("apikey", anonKey)
        val bearer = session.accessToken?.takeIf(::isJwt)
            ?: anonKey.takeIf(::isJwt)
        if (!bearer.isNullOrBlank()) {
            header("Authorization", "Bearer $bearer")
        }
    }

    /** Turn a Supabase `{code, message, details, hint}` error body into one clear message. */
    private fun postgrestError(body: String?, status: Int): String {
        val json = try {
            body?.takeIf { it.isNotBlank() }?.let { BakeryJson.parseToJsonElement(it) as? JsonObject }
        } catch (_: Exception) {
            null
        }
        val message = errorMessage(json)
        val code = (json?.get("code") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return when {
            !message.isNullOrBlank() -> message
            !code.isNullOrBlank() -> "$code (HTTP $status)"
            else -> when (status) {
                401 -> "Session expired. Please sign in again."
                403 -> "Your role cannot perform this action."
                else -> "Supabase request failed (HTTP $status)."
            }
        }
    }

    /** Check status before decoding; never attempt array/object parsing on an error body. */
    private suspend fun HttpResponse.requireSuccessBody(): String {
        val text = try {
            body<String>()
        } catch (_: Exception) {
            ""
        }
        if (status.value == 401) {
            throw BakeryAuthException(postgrestError(text, status.value))
        }
        if (status.value !in 200..299) {
            throw BakeryException(postgrestError(text, status.value))
        }
        return text
    }

    /**
     * Supabase access tokens expire after about an hour. Refresh proactively
     * when the current token is older than the safety margin, then retry once
     * on a 401. The refresh call never recurses into this helper.
     */
    private suspend fun ensureFreshSession() {
        if (session.refreshToken.isNullOrBlank()) return
        if (session.accessToken == null) return
        val issuedAt = session.accessTokenIssuedAtMs
        if (issuedAt <= 0L) return
        if (System.currentTimeMillis() - issuedAt < TOKEN_REFRESH_MARGIN_MS) return
        refreshAccessToken()
    }

    private suspend fun refreshAccessToken(): Boolean {
        val refresh = session.refreshToken?.takeIf { it.isNotBlank() } ?: return false
        return try {
            val text = client.post("$baseUrl/auth/v1/token?grant_type=refresh_token") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody(RefreshTokenRequest(refresh))
            }.requireSuccessBody()
            val token: TokenResponse = BakeryJson.decodeFromString(text)
            val jwt = token.accessToken?.takeIf(::isJwt) ?: return false
            session.accessToken = jwt
            session.refreshToken = token.refreshToken ?: refresh
            session.accessTokenIssuedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Refresh an expired JWT before an RPC and retry the request exactly once. */
    private suspend fun executeWithAuthRefresh(request: suspend () -> HttpResponse): String {
        ensureFreshSession()
        return try {
            request().requireSuccessBody()
        } catch (e: BakeryAuthException) {
            if (!refreshAccessToken()) throw e
            request().requireSuccessBody()
        }
    }

    private suspend inline fun <reified T> HttpResponse.decodeSuccess(): T {
        val text = requireSuccessBody()
        return try {
            BakeryJson.decodeFromString<T>(text)
        } catch (e: Exception) {
            throw BakeryException("Unexpected Supabase response: ${e.message ?: "invalid JSON"}")
        }
    }

    private suspend fun responseMessage(response: HttpResponse): String? = try {
        val json: JsonObject = response.body()
        errorMessage(json)
    } catch (_: Exception) {
        null
    }

    private suspend fun mapFailure(e: Exception): BakeryException = when (e) {
        is BakeryException -> e
        is ClientRequestException -> BakeryException(
            responseMessage(e.response) ?: when (e.response.status.value) {
                401 -> "Session expired. Please sign in again."
                403 -> "Your role cannot perform this action."
                else -> "Request failed (${e.response.status.value})."
            },
        )
        is ServerResponseException -> BakeryException(
            responseMessage(e.response)
                ?: "Supabase is unavailable right now (${e.response.status.value}).",
        )
        else -> BakeryException(
            if (e is IOException) friendlyNetworkMessage(e)
            else "Something went wrong. Please try again.",
            isTimeout = e.isTimeoutFailure(),
        )
    }

    private suspend inline fun <reified T> restGet(
        table: String,
        vararg filters: Pair<String, String>,
    ): List<T> = try {
        val text = executeWithAuthRefresh {
            retryTransientNetwork {
                client.get("$baseUrl/rest/v1/$table") {
                    supabaseHeaders()
                    filters.forEach { (key, value) -> parameter(key, value) }
                }
            }
        }
        BakeryJson.decodeFromString<List<T>>(text)
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /** Call a void-returning Postgres RPC with a typed, serializable request. */
    private suspend inline fun <reified T : Any> rpc(function: String, body: T) {
        try {
            executeWithAuthRefresh {
                client.post("$baseUrl/rest/v1/rpc/$function") {
                    supabaseHeaders()
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
        } catch (e: Exception) {
            throw mapFailure(e)
        }
    }

    /** Call a value-returning Postgres RPC (e.g. an uuid id). */
    private suspend inline fun <reified R, reified T : Any> rpcReturning(
        function: String,
        body: T,
        requestTimeoutMillis: Long? = null,
    ): R = try {
        val text = executeWithAuthRefresh {
            client.post("$baseUrl/rest/v1/rpc/$function") {
                supabaseHeaders()
                contentType(ContentType.Application.Json)
                setBody(body)
                if (requestTimeoutMillis != null) {
                    timeout {
                        this.requestTimeoutMillis = requestTimeoutMillis
                        this.socketTimeoutMillis = requestTimeoutMillis
                    }
                }
            }
        }
        BakeryJson.decodeFromString<R>(text)
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /**
     * PostgREST serialises `returns table (...)` functions as a top-level JSON array,
     * never as an object. Decode explicitly as a list so callers can take the row they
     * need (`.firstOrNull()` for single-row summaries) without a "Expected object" failure.
     */
    private suspend inline fun <reified R, reified T : Any> rpcList(
        function: String,
        body: T,
    ): List<R> = try {
        val text = executeWithAuthRefresh {
            retryTransientNetwork {
                client.post("$baseUrl/rest/v1/rpc/$function") {
                    supabaseHeaders()
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
        }
        BakeryJson.decodeFromString<List<R>>(text)
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    suspend fun signIn(email: String, password: String) {
        session.clear()
        try {
            // Auth requests always carry apikey. A publishable key is NOT a bearer
            // token; only a legacy JWT anon key may be attached as Authorization.
            val authText = retryTransientNetwork {
                client.post("$baseUrl/auth/v1/token?grant_type=password") {
                    supabaseHeaders()
                    contentType(ContentType.Application.Json)
                    setBody(TokenRequest(email.trim(), password))
                }.requireSuccessBody()
            }

            val token: TokenResponse = try {
                BakeryJson.decodeFromString(authText)
            } catch (_: Exception) {
                TokenResponse()
            }
            val authError = token.authErrorMessage()
            if (authError != null) {
                throw BakeryException(authError)
            }
            val jwt = token.accessToken?.takeIf { isJwt(it) }
                ?: throw BakeryException("Supabase did not return a valid access token.")

            // Store the JWT *before* any profile/RPC read so RLS sees the signed-in user
            // and no request ever falls back to an empty Authorization header.
            session.accessToken = jwt
            session.refreshToken = token.refreshToken
            session.accessTokenIssuedAtMs = System.currentTimeMillis()

            val userId = token.user?.id
                ?: throw BakeryException("Supabase did not return a user id for this account.")
            val profiles: List<StaffProfile> = restGet(
                "profiles",
                "select" to "id,full_name,role,factory_id,is_approved,is_active,is_removed",
                "id" to "eq.$userId",
            )
            val profile = profiles.firstOrNull()
                ?: throw BakeryException("No staff profile exists for this account.")

            session.userId = userId
            session.role = profile.role
            session.factoryId = profile.factoryId
            session.email = token.user?.email ?: email.trim()
            session.fullName = profile.fullName
            session.isApproved = profile.isApproved
            session.isRemoved = profile.isRemoved
            session.allFactories = profile.role != BakeryRole.OWNER &&
            profile.role != BakeryRole.FACTORY_MANAGER &&
            profile.factoryId == null &&
            (profile.isApproved || profile.isRemoved)
        } catch (e: BakeryException) {
            session.clear()
            throw e
        } catch (e: Exception) {
            session.clear()
            throw mapFailure(e)
        }
    }

    /**
     * Re-read the signed-in user's profile without a full sign-out. Used by the
     * "Access Removed" screen so a user who has just been restored can get back
     * in without re-entering credentials.
     */
    suspend fun refreshSessionProfile() {
        val userId = session.userId
            ?: throw BakeryException("Your session has expired. Please sign in again.")
        val profiles: List<StaffProfile> = try {
            restGet(
                "profiles",
                "select" to "id,full_name,role,factory_id,is_approved,is_active,is_removed",
                "id" to "eq.$userId",
            )
        } catch (e: Exception) {
            throw mapFailure(e)
        }
        val profile = profiles.firstOrNull()
            ?: throw BakeryException("No staff profile exists for this account.")

        session.role = profile.role
        session.factoryId = profile.factoryId
        session.fullName = profile.fullName
        session.isApproved = profile.isApproved
        session.isRemoved = profile.isRemoved
        session.allFactories = profile.role != BakeryRole.OWNER &&
            profile.role != BakeryRole.FACTORY_MANAGER &&
            profile.factoryId == null &&
            (profile.isApproved || profile.isRemoved)
    }

    /**
     * Self-service registration and owner provisioning both use GoTrue's public
     * signup endpoint. The database trigger creates the profile as inactive and
     * unapproved, so the account lands in the owner's pending queue. Phase 10 also
     * auto-confirms the auth email, making owner approval the only gate.
     *
     * This deliberately does not touch [session]: an owner can create a staff
     * account without being signed out of their own desktop session.
     */
    suspend fun signUp(fullName: String, email: String, password: String): String {
        val safeName = fullName.trim()
        val safeEmail = email.trim()
        if (safeName.isBlank()) throw BakeryException("Enter the staff member's full name.")
        if (safeEmail.isBlank()) throw BakeryException("Enter an email address.")
        if (password.length < 6) throw BakeryException("Password must be at least 6 characters.")

        val authText = try {
            retryTransientNetwork {
                client.post("$baseUrl/auth/v1/signup") {
                    // Signup is a public GoTrue call; never forward the owner's JWT here.
                    header("apikey", anonKey)
                    contentType(ContentType.Application.Json)
                    setBody(SignUpRequest(safeEmail, password, SignUpMetadata(safeName)))
                }.requireSuccessBody()
            }
        } catch (e: Exception) {
            throw mapFailure(e)
        }

        val response: SignUpResponse = try {
            BakeryJson.decodeFromString(authText)
        } catch (_: Exception) {
            SignUpResponse()
        }
        response.authErrorMessage()?.let { throw BakeryException(it) }
        return response.userId()
            ?: throw BakeryException("Supabase did not return a user id for the new account.")
    }

    suspend fun signOut() {
        try {
            client.post("$baseUrl/auth/v1/logout") { supabaseHeaders() }.requireSuccessBody()
        } catch (_: Exception) {
            // Offline sign-out still clears local state.
        }
        session.clear()
    }

    /** Owner sees all 7 factories; other roles only receive their assigned factory. */
    suspend fun listFactories(): List<FactoryInfo> = restGet(
        "factories",
        "select" to "id,code,name,is_active",
        "order" to "code.asc",
    )

    suspend fun listEmployees(factoryId: String?): List<Employee> {
        val filters = buildList {
            add("select" to "id,factory_id,employee_code,full_name,role_title,phone,base_salary,status")
            add("order" to "employee_code.asc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("employees", *filters.toTypedArray())
    }

    suspend fun listAttendance(factoryId: String?, workDate: String): List<AttendanceRecord> {
        val filters = buildList {
            add("select" to "id,employee_id,factory_id,work_date,status,notes,created_at")
            add("work_date" to "eq.$workDate")
            add("order" to "created_at.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("attendance_records", *filters.toTypedArray())
    }

    /** Append only: Phase 2 RLS and triggers forbid updating/deleting a record. */
    suspend fun markAttendance(
        employeeId: String,
        factoryId: String,
        workDate: String,
        status: String,
        notes: String? = null,
    ): AttendanceRecord = try {
        client.post("$baseUrl/rest/v1/attendance_records") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(AttendanceInsert(employeeId, factoryId, workDate, status, notes))
        }.decodeSuccess<List<AttendanceRecord>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    suspend fun listPayrollRuns(factoryId: String?, periodMonth: String? = null): List<PayrollRun> {
        val filters = buildList {
            add("select" to "id,factory_id,period_month,status,created_at")
            add("order" to "period_month.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
            if (periodMonth != null) add("period_month" to "eq.$periodMonth")
        }
        return restGet("payroll_runs", *filters.toTypedArray())
    }

    suspend fun listPayrollItems(factoryId: String?): List<PayrollItem> {
        val filters = buildList {
            add("select" to "id,payroll_run_id,employee_id,basic_pay,allowances,deductions,net_pay")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("payroll_items", *filters.toTypedArray())
    }

    /** Only draft -> approved; the paid status is reachable via an explicit RPC, never here. */
    suspend fun approvePayrollRun(runId: String): PayrollRun = try {
        client.patch("$baseUrl/rest/v1/payroll_runs?id=eq.$runId") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(StatusPatch("approved"))
        }.decodeSuccess<List<PayrollRun>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /**
     * Create a draft run and one draft item per active employee. The database's
     * unique (factory_id, period_month) constraint prevents duplicate runs, and
     * payroll_status_guard ensures a run can never be created as paid.
     */
    suspend fun createPayrollRun(
        factoryId: String,
        periodMonth: String,
        employees: List<Employee>,
    ): PayrollRun = try {
        val normalizedPeriod = if (periodMonth.length == 7) "$periodMonth-01" else periodMonth
        val run = client.post("$baseUrl/rest/v1/payroll_runs") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(PayrollRunInsert(factoryId, normalizedPeriod))
        }.decodeSuccess<List<PayrollRun>>().first()

        employees.filter { it.status == "active" && it.factoryId == factoryId }.forEach { employee ->
            client.post("$baseUrl/rest/v1/payroll_items") {
                supabaseHeaders()
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody(PayrollItemInsert(run.id, factoryId, employee.id, employee.baseSalary))
            }.requireSuccessBody()
        }
        run
    } catch (e: Exception) {
        throw mapFailure(e)
    }


    // -----------------------------------------------------------------------
    // Phase 3: items, stock balances, ledger, inter-factory transfers
    // -----------------------------------------------------------------------
    suspend fun listItems(activeOnly: Boolean = true): List<Item> {
        val filters = buildList {
            add("select" to "id,code,name,kind,unit,reorder_threshold,is_optional,is_active")
            add("order" to "code.asc")
            if (activeOnly) add("is_active" to "eq.true")
        }
        return restGet("items", *filters.toTypedArray())
    }

    suspend fun listWarehouses(factoryId: String? = null): List<WarehouseInfo> {
        val filters = buildList {
            add("select" to "id,factory_id,code,name,is_main")
            add("order" to "code.asc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("warehouses", *filters.toTypedArray())
    }

    suspend fun listInventoryBalances(factoryId: String?): List<InventoryBalance> {
        val filters = buildList {
            add("select" to "id,factory_id,warehouse_id,item_id,quantity,weighted_avg_cost,updated_at")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("inventory_balances", *filters.toTypedArray())
    }

    suspend fun listStockLedger(factoryId: String?, limit: Int = 50): List<StockLedgerEntry> {
        val filters = buildList {
            add("select" to "id,factory_id,warehouse_id,item_id,movement_type,quantity_change,unit_cost,balance_after,reference_type,reference_id,notes,created_at,created_by_name,created_by_role")
            add("order" to "created_at.desc")
            add("limit" to limit.toString())
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("stock_ledger", *filters.toTypedArray())
    }

    /** RLS shows both source and destination sides; the UI filters by selected factory. */
    suspend fun listTransfers(): List<InterFactoryTransfer> = restGet(
        "inter_factory_transfers",
        "select" to "id,reference_code,item_id,quantity,source_factory_id,source_warehouse_id,destination_factory_id,destination_warehouse_id,status,notes,created_at",
        "order" to "created_at.desc",
    )

    suspend fun createTransfer(
        itemId: String,
        quantity: Double,
        sourceWarehouseId: String,
        destinationWarehouseId: String,
        notes: String? = null,
    ): String = rpcReturning(
        "create_inter_factory_transfer",
        CreateTransferRequest(itemId, quantity, sourceWarehouseId, destinationWarehouseId, notes),
    )

    suspend fun approveTransfer(transferId: String) =
        rpc("approve_inter_factory_transfer", TransferIdRequest(transferId))

    suspend fun dispatchTransfer(transferId: String) =
        rpc("dispatch_inter_factory_transfer", TransferIdRequest(transferId))

    suspend fun receiveTransfer(transferId: String) =
        rpc("receive_inter_factory_transfer", TransferIdRequest(transferId))

    suspend fun cancelTransfer(transferId: String) =
        rpc("cancel_inter_factory_transfer", TransferIdRequest(transferId))

    /**
     * General stock posting; transfer_out/in are reserved for the transfer RPCs.
     *
     * [clientRequestId] is an idempotency key: the form keeps the same UUID when
     * retrying after a timeout so a movement that already committed on Supabase is
     * returned instead of posted (and deducted) a second time.
     */
    suspend fun postStockMovement(
        factoryId: String,
        warehouseId: String,
        itemId: String,
        movementType: String,
        quantityChange: Double,
        unitCost: Double = 0.0,
        notes: String? = null,
        clientRequestId: String? = null,
    ): String = rpcReturning(
        "post_stock_movement",
        StockMovementRequest(factoryId, warehouseId, itemId, movementType, quantityChange, unitCost, notes, clientRequestId),
        requestTimeoutMillis = STOCK_MOVEMENT_TIMEOUT_MS,
    )

    // -----------------------------------------------------------------------
    // Phase 4: suppliers, purchase orders, goods receipts, supplier payments
    // -----------------------------------------------------------------------
    suspend fun listSuppliers(factoryId: String?): List<Supplier> {
        val filters = buildList {
            add("select" to "id,factory_id,code,name,contact_person,phone,email,address,payment_terms_days,is_active")
            add("order" to "code.asc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("suppliers", *filters.toTypedArray())
    }

    /** Direct supplier entry is protected by the suppliers_write_scoped RLS policy. */
    suspend fun createSupplier(
        factoryId: String,
        code: String,
        name: String,
        contactPerson: String? = null,
        phone: String? = null,
        email: String? = null,
        address: String? = null,
        paymentTermsDays: Int = 0,
        isActive: Boolean = true,
    ): Supplier = try {
        client.post("$baseUrl/rest/v1/suppliers") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                SupplierInsert(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                    paymentTermsDays = paymentTermsDays,
                    isActive = isActive,
                ),
            )
        }.decodeSuccess<List<Supplier>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    suspend fun listPurchaseOrders(factoryId: String?): List<PurchaseOrder> {
        val filters = buildList {
            add("select" to "id,factory_id,supplier_id,po_number,order_date,expected_date,status,notes,created_at")
            add("order" to "order_date.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("purchase_orders", *filters.toTypedArray())
    }

    suspend fun listPurchaseOrderItems(factoryId: String?): List<PurchaseOrderItem> {
        val filters = buildList {
            add("select" to "id,purchase_order_id,factory_id,item_id,quantity_ordered,quantity_received,unit_cost")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("purchase_order_items", *filters.toTypedArray())
    }

    suspend fun listGoodsReceipts(factoryId: String?): List<GoodsReceipt> {
        val filters = buildList {
            add("select" to "id,factory_id,supplier_id,purchase_order_id,purchase_order_item_id,receipt_number,receipt_date,warehouse_id,quantity,unit_cost,notes,created_at")
            add("order" to "created_at.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("goods_receipts", *filters.toTypedArray())
    }

    suspend fun listSupplierPayments(factoryId: String?): List<SupplierPayment> {
        val filters = buildList {
            add("select" to "id,factory_id,supplier_id,payment_number,payment_date,amount,method,reference,reference_code,notes,created_at")
            add("order" to "payment_date.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("supplier_payments", *filters.toTypedArray())
    }

    /** Outstanding is derived from receipt value minus recorded payments, never a stored flag. */
    suspend fun listSupplierBalances(factoryId: String?): List<SupplierBalance> =
        rpcList("supplier_balances", SupplierBalanceRequest(factoryId))

    suspend fun createPurchaseOrder(
        supplierId: String,
        orderDate: String,
        expectedDate: String? = null,
        notes: String? = null,
        items: List<PoItemInput>,
    ): String = rpcReturning(
        "create_purchase_order",
        CreatePurchaseOrderRequest(supplierId, orderDate, expectedDate, notes, items),
    )

    suspend fun approvePurchaseOrder(purchaseOrderId: String) =
        rpc("approve_purchase_order", PurchaseOrderIdRequest(purchaseOrderId))

    suspend fun cancelPurchaseOrder(purchaseOrderId: String) =
        rpc("cancel_purchase_order", PurchaseOrderIdRequest(purchaseOrderId))

    /** Each line is a partial delivery; the RPC posts stock via Phase 3 and blocks over-receiving. */
    suspend fun receiveGoods(
        purchaseOrderId: String,
        warehouseId: String,
        receiptDate: String,
        lines: List<ReceiptLineInput>,
        notes: String? = null,
    ): String = rpcReturning(
        "receive_goods",
        ReceiveGoodsRequest(purchaseOrderId, warehouseId, receiptDate, lines, notes),
    )

    suspend fun recordSupplierPayment(
        supplierId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String? = null,
        notes: String? = null,
    ): String = rpcReturning(
        "record_supplier_payment",
        RecordPaymentRequest(supplierId, paymentDate, amount, method, reference, notes),
    )

    // -----------------------------------------------------------------------
    // Phase 5: customers, sales orders, payments, deliveries, top distributors
    // -----------------------------------------------------------------------
    suspend fun listCustomers(factoryId: String?): List<Customer> {
        val filters = buildList {
            add("select" to "id,factory_id,code,name,customer_type,is_distributor,credit_limit,contact_person,phone,email,address,is_active")
            add("order" to "code.asc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("customers", *filters.toTypedArray())
    }

    /** Direct customer entry is protected by the customers_write_scoped RLS policy. */
    suspend fun createCustomer(
        factoryId: String,
        code: String,
        name: String,
        customerType: String,
        isDistributor: Boolean,
        creditLimit: Double = 0.0,
        contactPerson: String? = null,
        phone: String? = null,
        email: String? = null,
        address: String? = null,
    ): Customer = try {
        client.post("$baseUrl/rest/v1/customers") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                CustomerInsert(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    customerType = customerType,
                    isDistributor = isDistributor,
                    creditLimit = creditLimit,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                ),
            )
        }.decodeSuccess<List<Customer>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    suspend fun listSalesOrders(factoryId: String?): List<SalesOrder> {
        val filters = buildList {
            add("select" to "id,factory_id,customer_id,so_number,order_date,status,notes,created_at")
            add("order" to "order_date.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("sales_orders", *filters.toTypedArray())
    }

    suspend fun listSalesOrderItems(factoryId: String?): List<SalesOrderItem> {
        val filters = buildList {
            add("select" to "id,sales_order_id,factory_id,item_id,quantity_ordered,quantity_delivered,unit_price")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("sales_order_items", *filters.toTypedArray())
    }

    suspend fun listSalesPayments(factoryId: String?): List<SalesPayment> {
        val filters = buildList {
            add("select" to "id,factory_id,customer_id,payment_number,payment_date,amount,method,reference,reference_code,notes,created_at")
            add("order" to "payment_date.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("sales_payments", *filters.toTypedArray())
    }

    suspend fun listDeliveries(factoryId: String?): List<Delivery> {
        val filters = buildList {
            add("select" to "id,factory_id,sales_order_id,customer_id,sales_order_item_id,delivery_number,delivery_date,warehouse_id,quantity,unit_cost,unit_price,driver_name,status,notes,created_at")
            add("order" to "created_at.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("deliveries", *filters.toTypedArray())
    }

    /** Derived balances: delivered value minus recorded payments, never a stored flag. */
    suspend fun listCustomerBalances(factoryId: String?): List<CustomerBalance> =
        rpcList("customer_balances", CustomerBalanceRequest(factoryId))

    suspend fun listTopDistributors(factoryId: String?, limit: Int = 10): List<TopDistributor> =
        rpcList("top_distributor_sales", TopDistributorsRequest(factoryId, limit))

    suspend fun createSalesOrder(
        customerId: String,
        orderDate: String,
        notes: String? = null,
        items: List<SalesOrderItemInput>,
        factoryId: String? = null,
    ): String = rpcReturning(
        "create_sales_order",
        CreateSalesOrderRequest(customerId, orderDate, notes, items, factoryId),
    )

    suspend fun confirmSalesOrder(salesOrderId: String) =
        rpc("confirm_sales_order", SalesOrderIdRequest(salesOrderId))

    suspend fun cancelSalesOrder(salesOrderId: String) =
        rpc("cancel_sales_order", SalesOrderIdRequest(salesOrderId))

    /** Scheduling validates stock; a driver is assigned only in dispatch_delivery. */
    suspend fun createDelivery(
        salesOrderId: String,
        warehouseId: String,
        deliveryDate: String,
        lines: List<DeliveryLineInput>,
        notes: String? = null,
    ): String = rpcReturning(
        "create_delivery",
        CreateDeliveryRequest(salesOrderId, warehouseId, deliveryDate, lines, notes),
    )

    suspend fun dispatchDelivery(deliveryId: String, driverName: String) =
        rpc("dispatch_delivery", DispatchDeliveryRequest(deliveryId, driverName))

    /** Issues stock through Phase 3 and marks delivered in one transaction. */
    suspend fun completeDelivery(deliveryId: String): String =
        rpcReturning("complete_delivery", DeliveryIdRequest(deliveryId))

    suspend fun cancelDelivery(deliveryId: String) =
        rpc("cancel_delivery", DeliveryIdRequest(deliveryId))

    suspend fun recordSalesPayment(
        customerId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String? = null,
        notes: String? = null,
    ): String = rpcReturning(
        "record_sales_payment",
        RecordSalesPaymentRequest(customerId, paymentDate, amount, method, reference, notes),
    )

    // -----------------------------------------------------------------------
    // Phase 7: read-only reporting and capped audit inspection
    // -----------------------------------------------------------------------
    suspend fun listFactorySnapshots(factoryId: String?): List<FactorySnapshot> =
        rpcList("factory_snapshots", ProductionFactoryRequest(factoryId))

    /** Owner-only RPC; PostgREST returns a one-row array, not a JSON object. */
    suspend fun companySnapshot(): CompanySnapshot {
        val rows: List<CompanySnapshot> = rpcList("company_snapshot", EmptyRequest())
        return rows.firstOrNull()
            ?: throw BakeryException("Company snapshot is not available for this account.")
    }

    suspend fun listLowStockAlerts(factoryId: String?, limit: Int = 20): List<LowStockAlert> =
        rpcList("low_stock_alerts", ReportRequest(factoryId, limit))

    suspend fun listRecentAuditLogs(factoryId: String?, limit: Int = 50): List<AuditLogEntry> =
        rpcList("recent_audit_logs", AuditRequest(limit, factoryId))

    // -----------------------------------------------------------------------
    // Phase 8: owner-only account approval and role assignment
    // -----------------------------------------------------------------------
    suspend fun listManageableProfiles(): List<UserProfileInfo> =
        rpcList("manageable_profiles", EmptyRequest())

    suspend fun approveUserAccount(
        userId: String,
        role: BakeryRole,
        factoryId: String?,
        fullName: String? = null,
    ) = rpc("approve_user_account", ApproveUserRequest(userId, role.name.lowercase(), factoryId, fullName))

    suspend fun setUserAccountActive(userId: String, isActive: Boolean) =
        rpc("set_user_account_active", SetUserActiveRequest(userId, isActive))

    /** Owner-only: writes a fresh bcrypt hash to auth.users (no service-role key). */
    suspend fun setUserPassword(userId: String, password: String) =
        rpc("set_user_password", SetUserPasswordRequest(userId, password))

    // -----------------------------------------------------------------------
    // Phase 9: compliance penalties and module restrictions
    // -----------------------------------------------------------------------
    suspend fun listPenaltyRules(): List<PenaltyRule> =
        restGet("compliance_penalty_rules", "select" to "*", "order" to "role.asc")

    suspend fun listPenalties(): List<CompliancePenalty> =
        restGet("compliance_penalties", "select" to "*", "order" to "due_at.desc")

    suspend fun listModulePermissions(): List<ModulePermission> =
        rpcList("my_module_permissions", EmptyRequest())

    suspend fun listModuleRestrictions(): List<ModuleRestriction> =
        restGet("user_module_restrictions", "select" to "*", "order" to "created_at.desc")

    suspend fun createPenaltyRule(
        factoryId: String?,
        role: BakeryRole,
        module: String,
        deadlineHours: Double,
        deductionAmount: Double,
        isActive: Boolean = true,
    ): String = rpcReturning(
        "create_penalty_rule",
        PenaltyRuleRequest(factoryId, role.name.lowercase(), module, deadlineHours, deductionAmount, isActive),
    )

    suspend fun updatePenaltyRule(
        ruleId: String,
        deadlineHours: Double,
        deductionAmount: Double,
        isActive: Boolean,
    ) = rpc("update_penalty_rule", UpdatePenaltyRuleRequest(ruleId, deadlineHours, deductionAmount, isActive))

    suspend fun evaluatePenalty(
        employeeId: String,
        role: BakeryRole,
        module: String,
        notes: String? = null,
    ): String = rpcReturning(
        "evaluate_compliance_penalty",
        EvaluatePenaltyRequest(employeeId, role.name.lowercase(), module, notes),
    )

    suspend fun adjustPenaltyDeduction(penaltyId: String, amount: Double) =
        rpc("adjust_penalty_deduction", AdjustPenaltyRequest(penaltyId, amount))

    suspend fun applyPenaltyToPayroll(penaltyId: String, payrollRunId: String) =
        rpc("apply_penalty_to_payroll", ApplyPenaltyRequest(penaltyId, payrollRunId))

    suspend fun waivePenalty(penaltyId: String, reason: String? = null) =
        rpc("waive_penalty", WaivePenaltyRequest(penaltyId, reason))

    suspend fun setModuleRestriction(
        userId: String,
        module: String,
        isBlocked: Boolean,
        reason: String? = null,
    ) = rpc("set_module_restriction", ModuleRestrictionRequest(userId, module, isBlocked, reason))

    suspend fun removeUserFromApp(userId: String, reason: String? = null) =
        rpc("remove_user_from_app", RemoveUserRequest(userId, reason))

    // -----------------------------------------------------------------------
    // Phase 18: owner edit permissions, selective resets and corrections
    // -----------------------------------------------------------------------
    suspend fun listRecordEditGrants(factoryId: String?): List<RecordEditGrant> =
        rpcList("owner_list_edit_grants", OwnerListGrantsRequest(factoryId))

    suspend fun grantRecordEditPermission(
        factoryId: String?,
        role: BakeryRole?,
        userId: String?,
        recordType: String,
        allowOnce: Boolean = true,
        expiresAt: String? = null,
        notes: String? = null,
    ): String = rpcReturning(
        "owner_grant_edit_permission",
        GrantEditPermissionRequest(factoryId, role?.name?.lowercase(), userId, recordType, allowOnce, expiresAt, notes),
    )

    suspend fun revokeRecordEditPermission(grantId: String) =
        rpc("owner_revoke_edit_permission", GrantIdRequest(grantId))

    suspend fun resetItemStock(
        factoryId: String,
        warehouseId: String,
        itemIds: List<String>,
        reason: String? = null,
    ): Int = rpcReturning(
        "owner_reset_item_stock",
        ResetItemStockRequest(factoryId, warehouseId, itemIds, reason),
    )

    suspend fun ownerUpdateSalesPayment(
        paymentId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String? = null,
        notes: String? = null,
    ) = rpc(
        "owner_update_sales_payment",
        OwnerPaymentCorrectionRequest(paymentId, paymentDate, amount, method, reference, notes),
    )

    suspend fun ownerUpdateSupplierPayment(
        paymentId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String? = null,
        notes: String? = null,
    ) = rpc(
        "owner_update_supplier_payment",
        OwnerPaymentCorrectionRequest(paymentId, paymentDate, amount, method, reference, notes),
    )

    suspend fun ownerUpdateSalesOrder(
        salesOrderId: String,
        orderDate: String,
        notes: String? = null,
    ) = rpc(
        "owner_update_sales_order",
        OwnerSalesOrderCorrectionRequest(salesOrderId, orderDate, notes),
    )

    suspend fun ownerUpdatePurchaseOrder(
        purchaseOrderId: String,
        orderDate: String,
        expectedDate: String? = null,
        notes: String? = null,
        lines: List<PurchaseOrderLineCorrectionInput> = emptyList(),
    ) = rpc(
        "owner_update_purchase_order",
        OwnerPurchaseOrderCorrectionRequest(
            purchaseOrderId = purchaseOrderId,
            orderDate = orderDate,
            expectedDate = expectedDate,
            notes = notes,
            lines = lines.takeIf { it.isNotEmpty() },
        ),
    )

    // -----------------------------------------------------------------------
    // Phase 6: recipes, production batches, outputs and waste
    // -----------------------------------------------------------------------
    suspend fun listRecipes(factoryId: String?): List<Recipe> {
        val filters = buildList {
            add("select" to "id,factory_id,code,name,description,output_item_id,output_quantity,is_active")
            add("order" to "code.asc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("recipes", *filters.toTypedArray())
    }

    suspend fun listRecipeIngredients(factoryId: String?): List<RecipeIngredient> {
        val filters = buildList {
            add("select" to "id,recipe_id,factory_id,item_id,quantity,is_optional,sort_order")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("recipe_ingredients", *filters.toTypedArray())
    }

    suspend fun listProductionBatches(factoryId: String?): List<ProductionBatch> {
        val filters = buildList {
            add("select" to "id,factory_id,recipe_id,batch_number,planned_date,status,multiplier,planned_output_quantity,produced_quantity,input_warehouse_id,output_warehouse_id,started_at,completed_at,notes,created_at")
            add("order" to "planned_date.desc")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("production_batches", *filters.toTypedArray())
    }

    suspend fun listProductionConsumptions(factoryId: String?): List<ProductionConsumption> {
        val filters = buildList {
            add("select" to "id,batch_id,factory_id,recipe_ingredient_id,item_id,planned_quantity,consumed_quantity,unit_cost,is_optional,status")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("production_consumptions", *filters.toTypedArray())
    }

    suspend fun listProductionOutputs(factoryId: String?): List<ProductionOutput> {
        val filters = buildList {
            add("select" to "id,batch_id,factory_id,item_id,planned_quantity,produced_quantity,unit_cost,status")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("production_outputs", *filters.toTypedArray())
    }

    suspend fun listProductionWaste(factoryId: String?): List<ProductionWaste> {
        val filters = buildList {
            add("select" to "id,batch_id,factory_id,item_id,warehouse_id,quantity,reason,unit_cost,status,created_at")
            if (factoryId != null) add("factory_id" to "eq.$factoryId")
        }
        return restGet("production_waste", *filters.toTypedArray())
    }

    suspend fun listBatchSummaries(factoryId: String?): List<BatchSummary> =
        rpcList("production_batch_summaries", ProductionFactoryRequest(factoryId))

    // -----------------------------------------------------------------------
    // Phase 23: separate store and production raw-material balances
    // -----------------------------------------------------------------------
    suspend fun listProductionMaterialBalances(factoryId: String?): List<ProductionMaterialBalance> =
        rpcList("production_material_balances", ProductionFactoryRequest(factoryId))

    suspend fun listProductionMaterialIssues(factoryId: String?): List<ProductionMaterialIssue> =
        rpcList("production_material_issue_receipts", ProductionFactoryRequest(factoryId))

    /** Issue store stock to production. It stays pending until the supervisor approves. */
    suspend fun issueRawMaterialToProduction(
        factoryId: String,
        warehouseId: String,
        itemId: String,
        quantity: Double,
        issueDate: String,
        notes: String? = null,
    ): String {
        // Client-side guard mirroring can_issue_production_materials(): the
        // owner may dispatch for any factory; a store keeper or factory manager
        // only for the factory assigned on their profile.
        val role = session.role
        if (!canIssueProductionMaterials(role)) {
            throw BakeryException(
                "Only the owner, store keeper, or assigned factory manager can send raw materials to production.",
            )
        }
        if (role == BakeryRole.STORE_KEEPER || role == BakeryRole.FACTORY_MANAGER) {
            val assignedFactory = session.factoryId
            if (assignedFactory == null || assignedFactory != factoryId) {
                throw BakeryException(
                    "Store keepers and factory managers can only send raw materials for their assigned factory.",
                )
            }
        }
        return rpcReturning(
            "issue_raw_material_to_production",
            IssueProductionMaterialRequest(factoryId, warehouseId, itemId, quantity, issueDate, notes),
        )
    }

    suspend fun approveRawMaterialIssue(issueId: String): String {
        requireProductionMaterialAcceptance()
        return rpcReturning(
            "approve_raw_material_issue",
            ProductionMaterialIssueIdRequest(issueId),
        )
    }

    suspend fun rejectRawMaterialIssue(issueId: String, reason: String? = null): String {
        requireProductionMaterialAcceptance()
        return rpcReturning(
            "reject_raw_material_issue",
            RejectProductionMaterialRequest(issueId, reason),
        )
    }

    /** Only the production supervisor, assigned factory manager, or owner may accept/reject a store issue. */
    private fun requireProductionMaterialAcceptance() {
        if (!canApproveProductionMaterials(session.role)) {
            throw BakeryException(
                "Only the production supervisor, assigned factory manager, or owner can accept raw material issues.",
            )
        }
    }

    // -----------------------------------------------------------------------
    // Phase 29: production supervisor -> sales manager finished-output handoff
    // -----------------------------------------------------------------------
    suspend fun listProductionToSalesBalances(factoryId: String?): List<ProductionToSalesBalance> =
        rpcList("production_to_sales_balances", ProductionFactoryRequest(factoryId))

    suspend fun listProductionToSalesIssues(factoryId: String?): List<ProductionToSalesIssue> =
        rpcList("production_to_sales_issue_receipts", ProductionFactoryRequest(factoryId))

    /** Issue finished production output to sales. It stays pending until the sales role approves. */
    suspend fun issueProductionOutputToSales(
        factoryId: String,
        itemId: String,
        quantity: Double,
        issueDate: String,
        notes: String? = null,
    ): String {
        // Client-side guard mirroring can_issue_production_to_sales(): the
        // owner may issue for any factory; a production supervisor or factory
        // manager only for the factory assigned on their profile.
        val role = session.role
        if (!canIssueProductionOutputToSales(role)) {
            throw BakeryException(
                "Only the production supervisor, assigned factory manager, or owner can send production output to sales.",
            )
        }
        if (role == BakeryRole.PRODUCTION_SUPERVISOR || role == BakeryRole.FACTORY_MANAGER) {
            val assignedFactory = session.factoryId
            if (assignedFactory == null || assignedFactory != factoryId) {
                throw BakeryException(
                    "Production supervisors and factory managers can only send output for their assigned factory.",
                )
            }
        }
        return rpcReturning(
            "issue_production_output_to_sales",
            IssueProductionOutputToSalesRequest(factoryId, itemId, quantity, issueDate, notes),
        )
    }

    suspend fun approveProductionToSalesIssue(issueId: String): String {
        if (!canApproveProductionOutputToSales(session.role)) {
            throw BakeryException(
                "Only the sales manager, assigned factory manager, or owner can accept production output receipts.",
            )
        }
        return rpcReturning(
            "approve_production_to_sales_issue",
            ProductionToSalesIssueIdRequest(issueId),
        )
    }

    suspend fun createRecipe(
        factoryId: String,
        code: String,
        name: String,
        description: String?,
        outputItemId: String,
        outputQuantity: Double,
        ingredients: List<RecipeIngredientInput>,
    ): String = rpcReturning(
        "create_recipe",
        CreateRecipeRequest(factoryId, code, name, description, outputItemId, outputQuantity, ingredients),
    )

    suspend fun setRecipeActive(recipeId: String, isActive: Boolean) =
        rpc("set_recipe_active", SetRecipeActiveRequest(recipeId, isActive))

    suspend fun createProductionBatch(
        recipeId: String,
        inputWarehouseId: String,
        outputWarehouseId: String,
        plannedDate: String,
        multiplier: Double,
        notes: String? = null,
    ): String = rpcReturning(
        "create_production_batch",
        CreateProductionBatchRequest(recipeId, inputWarehouseId, outputWarehouseId, plannedDate, multiplier, notes),
    )

    suspend fun startProductionBatch(batchId: String) =
        rpc("start_production_batch", BatchIdRequest(batchId))

    suspend fun completeProductionBatch(
        batchId: String,
        producedQuantity: Double,
        wasteLines: List<WasteLineInput>,
    ) = rpc("complete_production_batch", CompleteProductionBatchRequest(batchId, producedQuantity, wasteLines))

    suspend fun cancelProductionBatch(batchId: String) =
        rpc("cancel_production_batch", BatchIdRequest(batchId))

    @Serializable
    private data class TokenRequest(val email: String, val password: String)

    @Serializable
    private data class RefreshTokenRequest(
        @SerialName("refresh_token") val refreshToken: String,
    )

    @Serializable
    private data class SignUpRequest(
        val email: String,
        val password: String,
        val data: SignUpMetadata,
    )

    @Serializable
    private data class SignUpMetadata(
        @SerialName("full_name") val fullName: String,
    )

    /**
     * GoTrue returns either a session (email confirmation disabled) or a bare
     * user object (confirmation required), so accept both shapes.
     */
    @Serializable
    private data class SignUpResponse(
        @SerialName("access_token") val accessToken: String? = null,
        val user: AuthUser? = null,
        val id: String? = null,
        val email: String? = null,
        val error: String? = null,
        @SerialName("error_description") val errorDescription: String? = null,
        @SerialName("error_code") val errorCode: String? = null,
        val message: String? = null,
        val msg: String? = null,
        val details: String? = null,
    ) {
        fun userId(): String? = user?.id ?: id

        fun authErrorMessage(): String? = listOf(
            errorDescription,
            error,
            message,
            msg,
            details,
            errorCode,
        ).mapNotNull { sanitizeUserMessage(it) }.firstOrNull()
    }

    /** GoTrue may return either a token payload or an error payload - every field is optional. */
    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("token_type") val tokenType: String? = null,
        val user: AuthUser? = null,
        val error: String? = null,
        @SerialName("error_description") val errorDescription: String? = null,
        @SerialName("error_code") val errorCode: String? = null,
        val message: String? = null,
        val msg: String? = null,
        val details: String? = null,
    ) {
        fun authErrorMessage(): String? = listOf(
            errorDescription,
            error,
            message,
            msg,
            details,
            errorCode,
        ).mapNotNull { sanitizeUserMessage(it) }.firstOrNull()
    }

    @Serializable
    private data class AuthUser(
        val id: String? = null,
        val email: String? = null,
    )

    @Serializable
    private data class AttendanceInsert(
        @SerialName("employee_id") val employeeId: String,
        @SerialName("factory_id") val factoryId: String,
        @SerialName("work_date") val workDate: String,
        val status: String,
        val notes: String? = null,
    )

    @Serializable
    private data class CustomerInsert(
        @SerialName("factory_id") val factoryId: String,
        val code: String,
        val name: String,
        @SerialName("customer_type") val customerType: String,
        @SerialName("is_distributor") val isDistributor: Boolean,
        @SerialName("credit_limit") val creditLimit: Double,
        @SerialName("contact_person") val contactPerson: String? = null,
        val phone: String? = null,
        val email: String? = null,
        val address: String? = null,
    )

    @Serializable
    private data class SupplierInsert(
        @SerialName("factory_id") val factoryId: String,
        val code: String,
        val name: String,
        @SerialName("contact_person") val contactPerson: String? = null,
        val phone: String? = null,
        val email: String? = null,
        val address: String? = null,
        @SerialName("payment_terms_days") val paymentTermsDays: Int = 0,
        @SerialName("is_active") val isActive: Boolean = true,
    )

    @Serializable
    private data class PayrollRunInsert(
        @SerialName("factory_id") val factoryId: String,
        @SerialName("period_month") val periodMonth: String,
    )

    @Serializable
    private data class PayrollItemInsert(
        @SerialName("payroll_run_id") val payrollRunId: String,
        @SerialName("factory_id") val factoryId: String,
        @SerialName("employee_id") val employeeId: String,
        @SerialName("basic_pay") val basicPay: Double,
        val allowances: Double = 0.0,
        val deductions: Double = 0.0,
    )

    @Serializable
    private data class StatusPatch(val status: String)

    @Serializable
    private data class TransferIdRequest(
        @SerialName("p_transfer_id") val transferId: String,
    )

    @Serializable
    private data class CreateTransferRequest(
        @SerialName("p_item_id") val itemId: String,
        @SerialName("p_quantity") val quantity: Double,
        @SerialName("p_source_warehouse_id") val sourceWarehouseId: String,
        @SerialName("p_destination_warehouse_id") val destinationWarehouseId: String,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class StockMovementRequest(
        @SerialName("p_factory_id") val factoryId: String,
        @SerialName("p_warehouse_id") val warehouseId: String,
        @SerialName("p_item_id") val itemId: String,
        @SerialName("p_movement_type") val movementType: String,
        @SerialName("p_quantity_change") val quantityChange: Double,
        @SerialName("p_unit_cost") val unitCost: Double = 0.0,
        @SerialName("p_notes") val notes: String? = null,
        @SerialName("p_client_request_id") val clientRequestId: String? = null,
    )

    @Serializable
    private data class SupplierBalanceRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class PurchaseOrderIdRequest(
        @SerialName("p_purchase_order_id") val purchaseOrderId: String,
    )

    @Serializable
    private data class CreatePurchaseOrderRequest(
        @SerialName("p_supplier_id") val supplierId: String,
        @SerialName("p_order_date") val orderDate: String,
        @SerialName("p_expected_date") val expectedDate: String? = null,
        @SerialName("p_notes") val notes: String? = null,
        @SerialName("p_items") val items: List<PoItemInput>,
    )

    @Serializable
    private data class ReceiveGoodsRequest(
        @SerialName("p_purchase_order_id") val purchaseOrderId: String,
        @SerialName("p_warehouse_id") val warehouseId: String,
        @SerialName("p_receipt_date") val receiptDate: String,
        @SerialName("p_lines") val lines: List<ReceiptLineInput>,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class RecordPaymentRequest(
        @SerialName("p_supplier_id") val supplierId: String,
        @SerialName("p_payment_date") val paymentDate: String,
        @SerialName("p_amount") val amount: Double,
        @SerialName("p_method") val method: String,
        @SerialName("p_reference") val reference: String? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class CustomerBalanceRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class TopDistributorsRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
        @SerialName("p_limit") val limit: Int = 10,
    )

    @Serializable
    private data class CreateSalesOrderRequest(
        @SerialName("p_customer_id") val customerId: String,
        @SerialName("p_order_date") val orderDate: String,
        @SerialName("p_notes") val notes: String? = null,
        @SerialName("p_items") val items: List<SalesOrderItemInput>,
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class SalesOrderIdRequest(
        @SerialName("p_sales_order_id") val salesOrderId: String,
    )

    @Serializable
    private data class CreateDeliveryRequest(
        @SerialName("p_sales_order_id") val salesOrderId: String,
        @SerialName("p_warehouse_id") val warehouseId: String,
        @SerialName("p_delivery_date") val deliveryDate: String,
        @SerialName("p_lines") val lines: List<DeliveryLineInput>,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class DispatchDeliveryRequest(
        @SerialName("p_delivery_id") val deliveryId: String,
        @SerialName("p_driver_name") val driverName: String,
    )

    @Serializable
    private data class DeliveryIdRequest(
        @SerialName("p_delivery_id") val deliveryId: String,
    )

    @Serializable
    private data class RecordSalesPaymentRequest(
        @SerialName("p_customer_id") val customerId: String,
        @SerialName("p_payment_date") val paymentDate: String,
        @SerialName("p_amount") val amount: Double,
        @SerialName("p_method") val method: String,
        @SerialName("p_reference") val reference: String? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class ProductionFactoryRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class IssueProductionMaterialRequest(
        @SerialName("p_factory_id") val factoryId: String,
        @SerialName("p_warehouse_id") val warehouseId: String,
        @SerialName("p_item_id") val itemId: String,
        @SerialName("p_quantity") val quantity: Double,
        @SerialName("p_issue_date") val issueDate: String,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class ProductionMaterialIssueIdRequest(
        @SerialName("p_issue_id") val issueId: String,
    )

    @Serializable
    private data class RejectProductionMaterialRequest(
        @SerialName("p_issue_id") val issueId: String,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class IssueProductionOutputToSalesRequest(
        @SerialName("p_factory_id") val factoryId: String,
        @SerialName("p_item_id") val itemId: String,
        @SerialName("p_quantity") val quantity: Double,
        @SerialName("p_issue_date") val issueDate: String,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class ProductionToSalesIssueIdRequest(
        @SerialName("p_issue_id") val issueId: String,
    )

    @Serializable
    private data class CreateRecipeRequest(
        @SerialName("p_factory_id") val factoryId: String,
        @SerialName("p_code") val code: String,
        @SerialName("p_name") val name: String,
        @SerialName("p_description") val description: String? = null,
        @SerialName("p_output_item_id") val outputItemId: String,
        @SerialName("p_output_quantity") val outputQuantity: Double,
        @SerialName("p_ingredients") val ingredients: List<RecipeIngredientInput>,
    )

    @Serializable
    private data class SetRecipeActiveRequest(
        @SerialName("p_recipe_id") val recipeId: String,
        @SerialName("p_is_active") val isActive: Boolean,
    )

    @Serializable
    private data class CreateProductionBatchRequest(
        @SerialName("p_recipe_id") val recipeId: String,
        @SerialName("p_input_warehouse_id") val inputWarehouseId: String,
        @SerialName("p_output_warehouse_id") val outputWarehouseId: String,
        @SerialName("p_planned_date") val plannedDate: String,
        @SerialName("p_multiplier") val multiplier: Double,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class BatchIdRequest(
        @SerialName("p_batch_id") val batchId: String,
    )

    @Serializable
    private data class CompleteProductionBatchRequest(
        @SerialName("p_batch_id") val batchId: String,
        @SerialName("p_produced_quantity") val producedQuantity: Double,
        @SerialName("p_waste_lines") val wasteLines: List<WasteLineInput>,
    )

    @Serializable
    private class EmptyRequest

    @Serializable
    private data class ReportRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
        @SerialName("p_limit") val limit: Int = 20,
    )

    @Serializable
    private data class AuditRequest(
        @SerialName("p_limit") val limit: Int = 50,
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class ApproveUserRequest(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_role") val role: String,
        @SerialName("p_factory_id") val factoryId: String? = null,
        @SerialName("p_full_name") val fullName: String? = null,
    )

    @Serializable
    private data class SetUserActiveRequest(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_is_active") val isActive: Boolean,
    )

    @Serializable
    private data class SetUserPasswordRequest(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_password") val password: String,
    )

    @Serializable
    private data class PenaltyRuleRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
        @SerialName("p_role") val role: String,
        @SerialName("p_module") val module: String,
        @SerialName("p_deadline_hours") val deadlineHours: Double,
        @SerialName("p_deduction_amount") val deductionAmount: Double,
        @SerialName("p_is_active") val isActive: Boolean = true,
    )

    @Serializable
    private data class UpdatePenaltyRuleRequest(
        @SerialName("p_rule_id") val ruleId: String,
        @SerialName("p_deadline_hours") val deadlineHours: Double,
        @SerialName("p_deduction_amount") val deductionAmount: Double,
        @SerialName("p_is_active") val isActive: Boolean,
    )

    @Serializable
    private data class EvaluatePenaltyRequest(
        @SerialName("p_employee_id") val employeeId: String,
        @SerialName("p_role") val role: String,
        @SerialName("p_module") val module: String,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class AdjustPenaltyRequest(
        @SerialName("p_penalty_id") val penaltyId: String,
        @SerialName("p_amount") val amount: Double,
    )

    @Serializable
    private data class ApplyPenaltyRequest(
        @SerialName("p_penalty_id") val penaltyId: String,
        @SerialName("p_payroll_run_id") val payrollRunId: String,
    )

    @Serializable
    private data class WaivePenaltyRequest(
        @SerialName("p_penalty_id") val penaltyId: String,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class ModuleRestrictionRequest(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_module") val module: String,
        @SerialName("p_is_blocked") val isBlocked: Boolean,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class RemoveUserRequest(
        @SerialName("p_target_user_id") val userId: String,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class OwnerListGrantsRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class GrantEditPermissionRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
        @SerialName("p_role") val role: String? = null,
        @SerialName("p_user_id") val userId: String? = null,
        @SerialName("p_record_type") val recordType: String,
        @SerialName("p_allow_once") val allowOnce: Boolean = true,
        @SerialName("p_expires_at") val expiresAt: String? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class GrantIdRequest(
        @SerialName("p_grant_id") val grantId: String,
    )

    @Serializable
    private data class ResetItemStockRequest(
        @SerialName("p_factory_id") val factoryId: String,
        @SerialName("p_warehouse_id") val warehouseId: String,
        @SerialName("p_item_ids") val itemIds: List<String>,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class OwnerPaymentCorrectionRequest(
        @SerialName("p_payment_id") val paymentId: String,
        @SerialName("p_payment_date") val paymentDate: String,
        @SerialName("p_amount") val amount: Double,
        @SerialName("p_method") val method: String,
        @SerialName("p_reference") val reference: String? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class OwnerSalesOrderCorrectionRequest(
        @SerialName("p_sales_order_id") val salesOrderId: String,
        @SerialName("p_order_date") val orderDate: String,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class OwnerPurchaseOrderCorrectionRequest(
        @SerialName("p_purchase_order_id") val purchaseOrderId: String,
        @SerialName("p_order_date") val orderDate: String,
        @SerialName("p_expected_date") val expectedDate: String? = null,
        @SerialName("p_notes") val notes: String? = null,
        @SerialName("p_lines") val lines: List<PurchaseOrderLineCorrectionInput>? = null,
    )

    @Serializable
    private data class MyRecordEditPermissionsRequest(
        @SerialName("p_factory_id") val factoryId: String? = null,
    )

    @Serializable
    private data class UpdatePurchaseOrderDetailsRequest(
        @SerialName("p_purchase_order_id") val purchaseOrderId: String,
        @SerialName("p_order_date") val orderDate: String,
        @SerialName("p_expected_date") val expectedDate: String? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class UpdateGoodsReceiptDetailsRequest(
        @SerialName("p_goods_receipt_id") val goodsReceiptId: String,
        @SerialName("p_receipt_date") val receiptDate: String,
        @SerialName("p_quantity") val quantity: Double? = null,
        @SerialName("p_unit_cost") val unitCost: Double? = null,
        @SerialName("p_notes") val notes: String? = null,
    )

    @Serializable
    private data class EditPurchaseOrderLineRequest(
        @SerialName("p_purchase_order_item_id") val purchaseOrderItemId: String,
        @SerialName("p_quantity_ordered") val quantityOrdered: Double,
        @SerialName("p_unit_cost") val unitCost: Double,
        @SerialName("p_reason") val reason: String? = null,
    )

    @Serializable
    private data class UpdateRecipeDetailsRequest(
        @SerialName("p_recipe_id") val recipeId: String,
        @SerialName("p_description") val description: String? = null,
        @SerialName("p_output_item_id") val outputItemId: String,
        @SerialName("p_output_quantity") val outputQuantity: Double,
        @SerialName("p_ingredients") val ingredients: List<RecipeIngredientInput>,
    )

    /** Patch data class for supplier updates. All fields optional so only provided fields are updated. */
    @Serializable
    private data class SupplierPatch(
        @SerialName("factory_id") val factoryId: String?,
        @SerialName("code") val code: String?,
        @SerialName("name") val name: String?,
        @SerialName("contact_person") val contactPerson: String?,
        @SerialName("phone") val phone: String?,
        @SerialName("email") val email: String?,
        @SerialName("address") val address: String?,
        @SerialName("payment_terms_days") val paymentTermsDays: Int?,
        @SerialName("is_active") val isActive: Boolean?,
    )

    /** Patch data class for customer updates. All fields optional so only provided fields are updated. */
    @Serializable
    private data class CustomerPatch(
        @SerialName("factory_id") val factoryId: String?,
        @SerialName("code") val code: String?,
        @SerialName("name") val name: String?,
        @SerialName("customer_type") val customerType: String?,
        @SerialName("is_distributor") val isDistributor: Boolean?,
        @SerialName("credit_limit") val creditLimit: Double?,
        @SerialName("contact_person") val contactPerson: String?,
        @SerialName("phone") val phone: String?,
        @SerialName("email") val email: String?,
        @SerialName("address") val address: String?,
    )

    /** Update an existing supplier. RLS policy suppliers_edit_scoped handles permission checks
     *  (owner or grant-based). The consume_record_edit_grant trigger fires after UPDATE. */
    suspend fun updateSupplier(
        supplierId: String,
        factoryId: String,
        code: String,
        name: String?,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
        paymentTermsDays: Int,
        isActive: Boolean,
    ): Supplier = try {
        client.patch("$baseUrl/rest/v1/suppliers?id=eq.${supplierId}") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                SupplierPatch(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                    paymentTermsDays = paymentTermsDays,
                    isActive = isActive,
                ),
            )
        }.decodeSuccess<List<Supplier>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /** Update an existing customer. RLS policy customers_edit_scoped handles permission checks. */
    suspend fun updateCustomer(
        customerId: String,
        factoryId: String,
        code: String,
        name: String,
        customerType: String,
        isDistributor: Boolean,
        creditLimit: Double,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
    ): Customer = try {
        client.patch("$baseUrl/rest/v1/customers?id=eq.${customerId}") {
            supabaseHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                CustomerPatch(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    customerType = customerType,
                    isDistributor = isDistributor,
                    creditLimit = creditLimit,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                ),
            )
        }.decodeSuccess<List<Customer>>().first()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /**
     * Update an existing recipe through the security-definer RPC because
     * recipe_ingredients is read-only through PostgREST RLS. Permission is
     * enforced in SQL (owner or active recipe grant).
     */
    suspend fun updateRecipe(
        recipeId: String,
        description: String?,
        outputItemId: String,
        outputQuantity: Double,
        ingredients: List<RecipeIngredientInput>,
    ) = rpc(
        "update_recipe_details",
        UpdateRecipeDetailsRequest(
            recipeId = recipeId,
            description = description,
            outputItemId = outputItemId,
            outputQuantity = outputQuantity,
            ingredients = ingredients,
        ),
    )

    /** Read the signed-in user's active edit permissions for the selected factory. */
    suspend fun myRecordEditPermissions(factoryId: String?): Map<String, RecordEditPermission> = rpcReturning(
        "my_record_edit_permissions",
        MyRecordEditPermissionsRequest(factoryId),
    )

    /** Owner or purchasing-grant holder can correct order dates and notes. */
    suspend fun updatePurchaseOrderDetails(
        purchaseOrderId: String,
        orderDate: String,
        expectedDate: String? = null,
        notes: String? = null,
    ) = rpc(
        "update_purchase_order_details",
        UpdatePurchaseOrderDetailsRequest(purchaseOrderId, orderDate, expectedDate, notes),
    )

    /**
     * Owner or purchasing-grant holder can correct a purchase-order line's
     * whole physical quantity and unit price. The SQL RPC reconciles receipts,
     * supplier-derived totals, stock balances, unit cost and the ledger.
     */
    suspend fun updatePurchaseOrderLine(
        purchaseOrderItemId: String,
        quantityOrdered: Double,
        unitCost: Double,
        reason: String? = null,
    ) = rpc(
        "edit_purchase_order_line",
        EditPurchaseOrderLineRequest(purchaseOrderItemId, quantityOrdered, unitCost, reason),
    )

    /**
     * Owner or purchasing-grant holder can correct receipt date, whole physical
     * quantity, unit price and notes in one atomic RPC.
     */
    suspend fun updateGoodsReceiptDetails(
        goodsReceiptId: String,
        receiptDate: String,
        quantity: Double? = null,
        unitCost: Double? = null,
        notes: String? = null,
    ) = rpc(
        "update_goods_receipt_details",
        UpdateGoodsReceiptDetailsRequest(goodsReceiptId, receiptDate, quantity, unitCost, notes),
    )
}
