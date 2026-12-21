package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class CapturedLocation(
    val latitude: Double,
    val longitude: Double,
    val addressLabel: String,
) {
    val mapsUrl: String
        get() = String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)

    val coordsLabel: String
        get() = String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

    fun toMessageText(customNote: String = ""): String {
        val label = customNote.trim().ifBlank { addressLabel.trim() }.ifBlank { "موقعي الحالي" }
        return "$label\n$mapsUrl".take(1000)
    }
}

data class ParsedLocationMessage(
    val label: String,
    val latitude: Double?,
    val longitude: Double?,
    val mapsUrl: String?,
) {
    val hasCoordinates: Boolean get() = latitude != null && longitude != null
}

object LocationShareHelper {
    private val coordsRegex = Regex("""(-?\d{1,3}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
    private val urlRegex = Regex("""https?://\S+""")

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(context: Context): Result<CapturedLocation> {
        if (!hasLocationPermission(context)) {
            return Result.failure(SecurityException("يرجى السماح بصلاحية الموقع الجغرافي أولاً."))
        }
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val tokenSource = CancellationTokenSource()
            val location = try {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token).await()
            } catch (_: Exception) {
                null
            } ?: client.lastLocation.await()

            if (location == null) {
                return Result.failure(
                    IllegalStateException("تعذّر تحديد موقعك حالياً. تأكد من تشغيل GPS على هاتفك وحاول مجدداً.")
                )
            }

            val label = reverseGeocode(context.applicationContext, location.latitude, location.longitude)
            Result.success(
                CapturedLocation(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    addressLabel = label,
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("تعذّر جلب الموقع الحالي. تأكد من تفعيل خدمة الموقع (GPS)."))
        }
    }

    private suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext "موقعي الحالي"
            try {
                val geocoder = Geocoder(context, Locale.forLanguageTag("ar"))
                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lng, 1) { list ->
                            cont.resume(list.firstOrNull())
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                }
                if (address == null) {
                    "موقعي الحالي"
                } else {
                    val parts = listOfNotNull(
                        address.featureName?.takeIf { it.isNotBlank() && !it.matches(Regex("""^\d+$""")) },
                        address.subLocality?.takeIf { it.isNotBlank() },
                        address.locality?.takeIf { it.isNotBlank() },
                        address.countryName?.takeIf { it.isNotBlank() },
                    ).distinct()
                    parts.joinToString("، ").ifBlank {
                        address.getAddressLine(0).orEmpty().ifBlank { "موقعي الحالي" }
                    }.take(180)
                }
            } catch (_: Exception) {
                "موقعي الحالي"
            }
        }

    fun parseLocationMessage(text: String): ParsedLocationMessage {
        val raw = text.trim()
        val urlMatch = urlRegex.find(raw)?.value
        val coordsMatch = coordsRegex.find(raw)
        val lat = coordsMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
        val lng = coordsMatch?.groupValues?.getOrNull(2)?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }

        val label = raw
            .lines()
            .map { line -> if (urlMatch != null) line.replace(urlMatch, "") else line }
            .joinToString(" ")
            .trim()
            .ifBlank { if (lat != null && lng != null) "موقع مشترك على الخرائط" else raw }

        val finalUrl = urlMatch ?: if (lat != null && lng != null) {
            String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", lat, lng)
        } else {
            null
        }
        return ParsedLocationMessage(
            label = label,
            latitude = lat,
            longitude = lng,
            mapsUrl = finalUrl,
        )
    }

    fun openInMaps(context: Context, text: String): Result<Unit> {
        val parsed = parseLocationMessage(text)
        val candidates = buildList {
            if (parsed.latitude != null && parsed.longitude != null) {
                val encodedLabel = Uri.encode(parsed.label)
                add(
                    Uri.parse(
                        String.format(
                            Locale.US,
                            "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
                            parsed.latitude,
                            parsed.longitude,
                            parsed.latitude,
                            parsed.longitude,
                            encodedLabel,
                        )
                    )
                )
            }
            if (!parsed.mapsUrl.isNullOrBlank()) {
                add(Uri.parse(parsed.mapsUrl))
            } else {
                add(Uri.parse("geo:0,0?q=${Uri.encode(parsed.label)}"))
                add(Uri.parse("https://maps.google.com/?q=${Uri.encode(parsed.label)}"))
            }
        }

        candidates.forEach { uri ->
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return Result.success(Unit)
            } catch (_: ActivityNotFoundException) {
            } catch (_: Exception) {
            }
        }
        return Result.failure(IllegalStateException("لا يوجد تطبيق خرائط متاح لفتح هذا الموقع."))
    }

    fun openMapsApp(context: Context): Result<Unit> {
        val uris = listOf(
            Uri.parse("geo:0,0?z=15"),
            Uri.parse("https://maps.google.com/"),
        )
        uris.forEach { uri ->
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return Result.success(Unit)
            } catch (_: Exception) {
            }
        }
        return Result.failure(IllegalStateException("تعذّر فتح تطبيق الخرائط على هذا الجهاز."))
    }
}
