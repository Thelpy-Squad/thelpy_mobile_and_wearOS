package pl.thelpy.core.network.di

import javax.inject.Qualifier

/**
 * Backend origin with a trailing slash (`BuildConfig.BASE_URL`, e.g. `https://mock.thelpy.local/`), bound in
 * `:app`. The contract base path `api/v1/` is appended by the network layer.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class BaseUrl

/**
 * Extra OkHttp application interceptors contributed by `:app` flavors (`@IntoSet`): the mock flavor adds its
 * `MockInterceptor`, the remote flavor none. They run after [pl.thelpy.core.network.auth.AuthInterceptor].
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class AppInterceptors

/** `AuthApi` on a client without the authenticator and with its own dispatcher (token refresh only). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class RefreshApi

/** OkHttp client with auth header and app interceptors but without the token authenticator. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class AuthlessClient
