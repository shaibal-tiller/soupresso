package com.soupresso.cashregister.data.api

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

const val BASE_URL = "https://soupresso.vercel.app"

object ApiClient {
    private var retrofit: Retrofit? = null
    private lateinit var cookieJar: PersistentCookieJar

    // Emits when the server rejects our session (expired / secret rotated) so the UI can go back to login.
    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired = _sessionExpired.asSharedFlow()

    fun hasSession(): Boolean = ::cookieJar.isInitialized && cookieJar.hasSession()
    fun clearSession() { if (::cookieJar.isInitialized) cookieJar.clear() }

    fun init(context: Context) {
        cookieJar = PersistentCookieJar(context)
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val client = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.code == 401 && !chain.request().url.encodedPath.contains("/auth/login")) {
                    clearSession()
                    _sessionExpired.tryEmit(Unit)
                }
                response
            }
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        retrofit = Retrofit.Builder()
            .baseUrl("$BASE_URL/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    private fun get(): Retrofit = retrofit ?: error("ApiClient not initialized")

    fun auth(): AuthApi = get().create(AuthApi::class.java)
    fun entries(): EntriesApi = get().create(EntriesApi::class.java)
    fun bazar(): BazarApi = get().create(BazarApi::class.java)
    fun dashboard(): DashboardApi = get().create(DashboardApi::class.java)
    fun cashInHand(): CashInHandApi = get().create(CashInHandApi::class.java)
    fun paymentAccounts(): PaymentAccountsApi = get().create(PaymentAccountsApi::class.java)
    fun expenses(): ExpensesApi = get().create(ExpensesApi::class.java)
    fun investments(): InvestmentsApi = get().create(InvestmentsApi::class.java)
    fun salesTally(): SalesTallyApi = get().create(SalesTallyApi::class.java)
    fun tasks(): TasksApi = get().create(TasksApi::class.java)
    fun products(): ProductsApi = get().create(ProductsApi::class.java)
    fun drafts(): DraftsApi = get().create(DraftsApi::class.java)
}
