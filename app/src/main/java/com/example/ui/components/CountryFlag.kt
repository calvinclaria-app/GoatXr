package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest

/**
 * Validates ISO 3166-1 alpha-2 country codes and generates RestCountries SVG flag URLs.
 * Never infers country from device locale, language, or emoji characters.
 */
object CountryFlagUtils {
    const val BASE_SVG_URL = "https://flags.restcountries.com/v5/svg/"

    private val NON_COUNTRY_PLACEHOLDERS = setOf(
        "un", "xx", "zz", "a1", "a2", "o1", "ap", "eu", "??"
    )

    fun normalizeIsoCode(rawCode: String?): String? {
        val cleaned = rawCode?.trim()?.lowercase() ?: return null
        if (cleaned.length != 2) return null
        if (!cleaned[0].isAsciiLetter() || !cleaned[1].isAsciiLetter()) return null
        if (cleaned in NON_COUNTRY_PLACEHOLDERS) return null
        return cleaned
    }

    fun isValidIsoCode(rawCode: String?): Boolean = normalizeIsoCode(rawCode) != null

    fun buildFlagSvgUrl(rawCode: String?): String? {
        val code = normalizeIsoCode(rawCode) ?: return null
        return "$BASE_SVG_URL$code.svg"
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z'
}

/**
 * Reusable SVG country flag component backed by Coil SvgDecoder + memory/disk cache.
 * Falls back cleanly to a readable ISO-2 badge or globe icon when country code is unknown,
 * invalid, or the device is offline.
 */
@Composable
fun CountryFlag(
    countryCode: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    circular: Boolean = true,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val normalized = remember(countryCode) { CountryFlagUtils.normalizeIsoCode(countryCode) }
    val svgUrl = remember(normalized) { CountryFlagUtils.buildFlagSvgUrl(normalized) }
    val shape: Shape = if (circular) CircleShape else RoundedCornerShape(8.dp)
    val a11yLabel = contentDescription ?: normalized?.uppercase() ?: "Unknown"

    if (svgUrl == null || normalized == null) {
        FlagFallbackBadge(
            isoUppercase = null,
            size = size,
            shape = shape,
            contentDescription = a11yLabel,
            modifier = modifier
        )
        return
    }

    val request = remember(svgUrl, context) {
        ImageRequest.Builder(context)
            .data(svgUrl)
            .decoderFactory(SvgDecoder.Factory())
            .memoryCacheKey("flag_svg_$normalized")
            .diskCacheKey("flag_svg_$normalized")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), shape)
            .semantics { this.contentDescription = a11yLabel },
        contentAlignment = Alignment.Center
    ) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = a11yLabel,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {
                FlagFallbackContent(isoUppercase = normalized.uppercase(), size = size)
            },
            error = {
                FlagFallbackContent(isoUppercase = normalized.uppercase(), size = size)
            }
        )
    }
}

@Composable
private fun FlagFallbackBadge(
    isoUppercase: String?,
    size: Dp,
    shape: Shape,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), shape)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        FlagFallbackContent(isoUppercase = isoUppercase, size = size)
    }
}

@Composable
private fun FlagFallbackContent(
    isoUppercase: String?,
    size: Dp
) {
    if (isoUppercase != null) {
        Text(
            text = isoUppercase,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (size < 26.dp) 9.sp else 11.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size((size.value * 0.56f).dp)
        )
    }
}
