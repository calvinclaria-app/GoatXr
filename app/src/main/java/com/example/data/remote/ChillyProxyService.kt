package com.example.data.remote

import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ApiResponseFormat

data class ApiFetchResult(
    val sourceId: String,
    val proxies: List<ProxyProfileEntity>,
    val statusMessage: String,
    val error: String? = null
)

/**
 * Compatibility facade delegating custom & built-in API scraping to ProxyProviderRepository.
 */
class ProxyApiScraperService(
    private val providerRepository: ProxyProviderRepository = ProxyProviderRepository()
) {
    suspend fun fetchFromSource(source: ApiSourceEntity): ApiFetchResult {
        val outcome = providerRepository.fetchSingleProvider(source)
        return ApiFetchResult(
            sourceId = outcome.sourceId,
            proxies = outcome.proxies,
            statusMessage = outcome.statusMessage,
            error = outcome.error
        )
    }

    internal fun parseResponse(
        rawText: String,
        format: ApiResponseFormat,
        source: ApiSourceEntity
    ): List<ProxyProfileEntity> {
        return providerRepository.parseResponse(rawText, format, source)
    }
}
