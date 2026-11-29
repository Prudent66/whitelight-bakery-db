package com.whitelight.bakery.shared

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Install JSON negotiation once; each platform supplies its own HTTP engine. */
fun HttpClientConfig<*>.configureBakerySerialization() {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; isLenient = true })
    }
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

    private fun HttpRequestBuilder.authHeaders() {
        header("apikey", anonKey)
        header("Authorization", "Bearer ${session.accessToken.orEmpty()}")
    }

    private fun mapFailure(e: Exception): BakeryException = when (e) {
        is BakeryException -> e
        is ClientRequestException -> BakeryException(
            when (e.response.status.value) {
                401 -> "Session expired. Please sign in again."
                403 -> "Your role cannot perform this action."
                else -> "Request failed (${e.response.status.value})."
            },
        )
        is ServerResponseException -> BakeryException(
            "Supabase is unavailable right now (${e.response.status.value}).",
        )
        else -> BakeryException("Could not reach Supabase: ${e.message ?: "unknown error"}")
    }

    private suspend inline fun <reified T> restGet(
        table: String,
        vararg filters: Pair<String, String>,
    ): List<T> = try {
        client.get("$baseUrl/rest/v1/$table") {
            authHeaders()
            filters.forEach { (key, value) -> parameter(key, value) }
        }.body()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    /** Call a void-returning Postgres RPC with a typed, serializable request. */
    private suspend inline fun <reified T : Any> rpc(function: String, body: T) {
        try {
            client.post("$baseUrl/rest/v1/rpc/$function") {
                authHeaders()
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        } catch (e: Exception) {
            throw mapFailure(e)
        }
    }

    /** Call a value-returning Postgres RPC (e.g. an uuid id). */
    private suspend inline fun <reified R, reified T : Any> rpcReturning(
        function: String,
        body: T,
    ): R = try {
        client.post("$baseUrl/rest/v1/rpc/$function") {
            authHeaders()
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    } catch (e: Exception) {
        throw mapFailure(e)
    }

    suspend fun signIn(email: String, password: String) {
        try {
            val token: TokenResponse = client.post("$baseUrl/auth/v1/token?grant_type=password") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody(TokenRequest(email.trim(), password))
            }.body()

            session.accessToken = token.accessToken
            val userId = token.user?.id
                ?: throw BakeryException("Supabase did not return a user id.")
            val profiles: List<StaffProfile> = restGet(
                "profiles",
                "select" to "id,full_name,role,factory_id",
                "id" to "eq.$userId",
            )
            val profile = profiles.firstOrNull()
                ?: throw BakeryException("No staff profile exists for this account.")

            session.role = profile.role
            session.factoryId = profile.factoryId
            session.email = token.user?.email ?: email.trim()
            session.fullName = profile.fullName
        } catch (e: Exception) {
            session.clear()
            throw mapFailure(e)
        }
    }

    suspend fun signOut() {
        try {
            client.post("$baseUrl/auth/v1/logout") { authHeaders() }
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
            authHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(AttendanceInsert(employeeId, factoryId, workDate, status, notes))
        }.body<List<AttendanceRecord>>().first()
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
            authHeaders()
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(StatusPatch("approved"))
        }.body<List<PayrollRun>>().first()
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
            add("select" to "id,factory_id,warehouse_id,item_id,movement_type,quantity_change,unit_cost,balance_after,reference_type,reference_id,notes,created_at")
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

    /** General stock posting; transfer_out/in are reserved for the transfer RPCs. */
    suspend fun postStockMovement(
        factoryId: String,
        warehouseId: String,
        itemId: String,
        movementType: String,
        quantityChange: Double,
        unitCost: Double = 0.0,
        notes: String? = null,
    ): String = rpcReturning(
        "post_stock_movement",
        StockMovementRequest(factoryId, warehouseId, itemId, movementType, quantityChange, unitCost, notes),
    )

    @Serializable
    private data class TokenRequest(val email: String, val password: String)

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        val user: AuthUser? = null,
    )

    @Serializable
    private data class AuthUser(val id: String, val email: String? = null)

    @Serializable
    private data class AttendanceInsert(
        @SerialName("employee_id") val employeeId: String,
        @SerialName("factory_id") val factoryId: String,
        @SerialName("work_date") val workDate: String,
        val status: String,
        val notes: String? = null,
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
    )
}
