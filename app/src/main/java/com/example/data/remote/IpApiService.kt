package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class IpWhoResponse(
    val ip: String? = null,
    val success: Boolean? = null,
    val message: String? = null,
    val type: String? = null,
    val continent: String? = null,
    val country: String? = null,
    @Json(name = "country_code") val countryCode: String? = null,
    val region: String? = null,
    val city: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val connection: IpWhoConnection? = null,
    val timezone: IpWhoTimezone? = null,
    val security: IpWhoSecurity? = null
)

@JsonClass(generateAdapter = true)
data class IpWhoConnection(
    val asn: Long? = null,
    val org: String? = null,
    val isp: String? = null,
    val domain: String? = null
)

@JsonClass(generateAdapter = true)
data class IpWhoTimezone(
    val id: String? = null,
    val abbr: String? = null,
    val utc: String? = null
)

@JsonClass(generateAdapter = true)
data class IpWhoSecurity(
    val anonymous: Boolean? = null,
    val proxy: Boolean? = null,
    val vpn: Boolean? = null,
    val tor: Boolean? = null,
    val hosting: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class IpifyResponse(
    val ip: String? = null
)

@JsonClass(generateAdapter = true)
data class DohResponse(
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "Answer") val answer: List<DohAnswer>? = null
)

@JsonClass(generateAdapter = true)
data class DohAnswer(
    val name: String? = null,
    val type: Int? = null,
    @Json(name = "TTL") val ttl: Int? = null,
    val data: String? = null
)

interface IpWhoApiService {
    @GET("/")
    suspend fun getMyIp(): IpWhoResponse

    @GET("/{ip}")
    suspend fun lookupIp(@Path("ip") ip: String): IpWhoResponse
}

interface IpifyApiService {
    @GET("/")
    suspend fun getIp(@Query("format") format: String = "json"): IpifyResponse
}

interface DohApiService {
    @GET("resolve")
    suspend fun resolve(
        @Query("name") name: String,
        @Query("type") type: String = "A"
    ): DohResponse
}
