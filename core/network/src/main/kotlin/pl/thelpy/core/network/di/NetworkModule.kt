package pl.thelpy.core.network.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import pl.thelpy.core.network.auth.AuthInterceptor
import pl.thelpy.core.network.auth.TokenAuthenticator
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.api.ConfigApi
import pl.thelpy.core.network.generated.api.HelplinesApi
import pl.thelpy.core.network.generated.api.MomentsApi
import pl.thelpy.core.network.generated.api.PatientApi
import pl.thelpy.core.network.generated.api.SessionsApi
import pl.thelpy.core.network.generated.api.TasksApi
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface NetworkBindings {
    /** Empty unless a flavor contributes interceptors. */
    @Multibinds
    @AppInterceptors
    fun appInterceptors(): Set<Interceptor>
}

/**
 * Retrofit/OkHttp wiring. Needs from `:app`: `@BaseUrl String` and an `AuthTokenStore` (implemented in
 * `:core:data`); flavors may contribute `@AppInterceptors` interceptors.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object NetworkModule {
    @Provides
    @Singleton
    @AuthlessClient
    fun authlessClient(
        authInterceptor: AuthInterceptor,
        @AppInterceptors appInterceptors: Set<@JvmSuppressWildcards Interceptor>,
    ): OkHttpClient = NetworkFactory.authlessClient(authInterceptor, appInterceptors)

    @Provides
    @Singleton
    fun okHttpClient(
        @AuthlessClient authless: OkHttpClient,
        authenticator: TokenAuthenticator,
    ): OkHttpClient = NetworkFactory.authenticatedClient(authless, authenticator)

    @Provides
    @Singleton
    fun retrofit(
        @BaseUrl origin: String,
        client: OkHttpClient,
    ): Retrofit = NetworkFactory.retrofit(origin, client)

    @Provides
    @Singleton
    @RefreshApi
    fun refreshApi(
        @BaseUrl origin: String,
        @AuthlessClient authless: OkHttpClient,
    ): AuthApi = NetworkFactory.retrofit(origin, NetworkFactory.refreshClient(authless)).create(AuthApi::class.java)
}

/** One generated Retrofit service per contract tag. */
@Module
@InstallIn(SingletonComponent::class)
internal object ApiServicesModule {
    @Provides
    @Singleton
    fun authApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)

    @Provides
    @Singleton
    fun configApi(retrofit: Retrofit): ConfigApi = retrofit.create(ConfigApi::class.java)

    @Provides
    @Singleton
    fun tasksApi(retrofit: Retrofit): TasksApi = retrofit.create(TasksApi::class.java)

    @Provides
    @Singleton
    fun momentsApi(retrofit: Retrofit): MomentsApi = retrofit.create(MomentsApi::class.java)

    @Provides
    @Singleton
    fun sessionsApi(retrofit: Retrofit): SessionsApi = retrofit.create(SessionsApi::class.java)

    @Provides
    @Singleton
    fun helplinesApi(retrofit: Retrofit): HelplinesApi = retrofit.create(HelplinesApi::class.java)

    @Provides
    @Singleton
    fun patientApi(retrofit: Retrofit): PatientApi = retrofit.create(PatientApi::class.java)
}
