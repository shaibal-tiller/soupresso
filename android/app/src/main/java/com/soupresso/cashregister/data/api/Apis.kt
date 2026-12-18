package com.soupresso.cashregister.data.api

import com.soupresso.cashregister.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface AuthApi {
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): Response<LoginResponse>

    @POST("api/auth/logout")
    suspend fun logout(): Response<Unit>
}

interface EntriesApi {
    @GET("api/entries")
    suspend fun getEntry(@Query("date") date: String): Response<EntryApiResponse>

    @GET("api/entries")
    suspend fun getEntries(@Query("from") from: String, @Query("to") to: String): Response<EntryListResponse>

    @POST("api/entries")
    suspend fun saveEntry(@Body request: SaveEntryRequest): Response<Map<String, Any>>
}

interface BazarApi {
    @GET("api/bazar-items")
    suspend fun getItems(): Response<BazarItemsResponse>

    @POST("api/bazar-items")
    suspend fun saveItem(@Body body: Map<String, Any>): Response<Map<String, Any>>

    @PATCH("api/bazar-items")
    suspend fun updateItem(@Body body: Map<String, Any>): Response<Map<String, Any>>

    @GET("api/bazar-plan")
    suspend fun getPlan(
        @Query("date") date: String,
        @Query("kind") kind: String,
    ): Response<BazarPlanResponse>

    @POST("api/bazar-plan")
    suspend fun savePlan(@Body request: SaveBazarPlanRequest): Response<Map<String, Any>>

    @GET("api/bazar-recurring-items")
    suspend fun getRecurring(): Response<BazarRecurringResponse>

    // the catalog screen needs hidden (inactive) items too; the entry wizard only wants active ones
    @GET("api/bazar-items?all=1")
    suspend fun getAllItems(): Response<BazarItemsResponse>

    @GET("api/bazar-categories")
    suspend fun getCategories(): Response<BazarCategoriesResponse>

    @POST("api/bazar-categories")
    suspend fun createCategory(@Body body: Map<String, Any>): Response<Map<String, Any>>

    /** { id, name?, icon? } renames / re-icons; { order: [ids] } saves the category order. */
    @PATCH("api/bazar-categories")
    suspend fun updateCategory(@Body body: Map<String, Any>): Response<Map<String, Any>>

    /** Only succeeds for an empty category; otherwise 409. */
    @DELETE("api/bazar-categories")
    suspend fun deleteCategory(@Query("id") id: Int): Response<Map<String, Any>>
}

interface DashboardApi {
    @GET("api/dashboard")
    suspend fun getDashboard(
        @Query("range") range: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
    ): Response<DashboardResponse>
}

interface CashInHandApi {
    @GET("api/cash-in-hand")
    suspend fun get(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
    ): Response<CashInHandResponse>

    @POST("api/cash-in-hand/settings")
    suspend fun setSettings(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    @POST("api/cash-in-hand/adjustments")
    suspend fun addAdjustment(@Body body: Map<String, Any?>): Response<Map<String, Any>>
}

interface PaymentAccountsApi {
    @GET("api/payment-accounts")
    suspend fun getAccounts(@Query("date") date: String): Response<PaymentAccountsResponse>

    @GET("api/payment-accounts")
    suspend fun getAccountsNow(): Response<AccountsNowResponse>

    @GET("api/payment-accounts/relay")
    suspend fun getRelay(@Query("date") date: String): Response<BkashRelayResponse>

    @POST("api/payment-accounts/transfers")
    suspend fun addTransfer(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    @POST("api/payment-accounts/adjustments")
    suspend fun addAdjustment(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    @POST("api/payment-accounts/reconcile")
    suspend fun reconcile(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    @POST("api/payment-accounts")
    suspend fun createAccount(@Body body: Map<String, Any?>): Response<Map<String, Any>>
}

interface ExpensesApi {
    @GET("api/expenses")
    suspend fun getExpenses(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("range") range: String? = null,
    ): Response<ExpensesResponse>
}

interface InvestmentsApi {
    @GET("api/investments")
    suspend fun getInvestments(): Response<InvestmentListResponse>

    @POST("api/investments")
    suspend fun addInvestment(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    @DELETE("api/investments")
    suspend fun deleteInvestment(@Query("id") id: Int): Response<Map<String, Any>>

    @GET("api/investment-returns")
    suspend fun getReturns(): Response<InvestmentReturnListResponse>

    @POST("api/investment-returns")
    suspend fun addReturn(@Body body: Map<String, Any?>): Response<Map<String, Any>>
}

interface SalesTallyApi {
    @GET("api/sales-tally")
    suspend fun getTally(@Query("date") date: String): Response<SalesTallyResponse>

    @GET("api/sales-tally/summary")
    suspend fun getSummary(
        @Query("from") from: String,
        @Query("to") to: String,
    ): Response<SalesTallySummaryResponse>

    @POST("api/sales-tally/entries")
    suspend fun addEntry(@Body body: Map<String, Any>): Response<Map<String, Any>>

    @DELETE("api/sales-tally/entries")
    suspend fun deleteEntry(@Query("id") id: Int): Response<Map<String, Any>>

    @POST("api/sales-tally/bowl-count")
    suspend fun saveBowlCount(@Body body: Map<String, Any>): Response<Map<String, Any>>

    @POST("api/sales-tally/leftover")
    suspend fun saveLeftover(@Body body: Map<String, Any>): Response<Map<String, Any>>
}

interface TasksApi {
    @GET("api/tasks")
    suspend fun getTasks(): Response<TasksResponse>

    @POST("api/tasks")
    suspend fun createTask(@Body request: SaveTaskRequest): Response<Map<String, Any>>

    @PUT("api/tasks/{id}")
    suspend fun updateTask(
        @Path("id") id: Int,
        @Body request: SaveTaskRequest,
    ): Response<Map<String, Any>>

    @POST("api/tasks/{id}")
    suspend fun updateTaskStatus(
        @Path("id") id: Int,
        @Body body: Map<String, String>,
    ): Response<Map<String, Any>>
}

interface ProductsApi {
    @GET("api/products")
    suspend fun getProducts(): Response<ProductsResponse>

    @POST("api/products")
    suspend fun saveProduct(@Body body: Map<String, Any?>): Response<Map<String, Any>>

    /** Only succeeds for an item that was never used; otherwise 409 (hide it instead). */
    @DELETE("api/products")
    suspend fun deleteProduct(@Query("id") id: Int): Response<Map<String, Any>>
}

interface DraftsApi {
    @GET("api/entry-drafts")
    suspend fun getDraft(@Query("date") date: String): Response<ServerDraftResponse>

    @PUT("api/entry-drafts")
    suspend fun saveDraft(@Body request: SaveServerDraftRequest): Response<ServerDraftResponse>

    @DELETE("api/entry-drafts")
    suspend fun deleteDraft(@Query("date") date: String): Response<Map<String, Any>>
}
