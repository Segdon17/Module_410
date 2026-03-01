package com.example.module_410

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class LocationState {
    object Idle : LocationState()
    object Loading : LocationState()
    data class Success(val address: String, val lat: Double, val lng: Double) : LocationState()
    data class Error(val message: String) : LocationState()
}

class LocationViewModel : ViewModel() {
    private val _state = MutableStateFlow<LocationState>(LocationState.Idle)
    val state: StateFlow<LocationState> = _state

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    fun initialize(context: Context) {
        if (!::fusedLocationClient.isInitialized) {
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        }
    }

    fun fetchLocation(context: Context) {
        viewModelScope.launch {
            _state.value = LocationState.Loading
            try {
                val location = getCurrentLocation()
                val address = reverseGeocode(context, location.latitude, location.longitude)
                _state.value = LocationState.Success(
                    address = address,
                    lat = location.latitude,
                    lng = location.longitude
                )
            } catch (e: Exception) {
                _state.value = LocationState.Error(e.message ?: "Unknown error")
            }
        }
    }

    private suspend fun getCurrentLocation(): Location =
        suspendCancellableCoroutine { continuation ->

            val cancellationTokenSource = CancellationTokenSource()

            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                cancellationTokenSource.token
            )
                .addOnSuccessListener { location: Location? ->
                    if (location != null) {
                        continuation.resume(location)
                    } else {
                        continuation.resumeWithException(Exception("Location not available"))
                    }
                }
                .addOnFailureListener { exception ->
                    continuation.resumeWithException(exception)
                }

            continuation.invokeOnCancellation {
                cancellationTokenSource.cancel()
            }
        }

    private suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String =
        suspendCancellableCoroutine { continuation ->
            val geocoder = Geocoder(context, Locale.getDefault())
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(lat, lng, 1) { addresses ->
                    if (addresses.isNotEmpty()) {
                        val address = formatAddress(addresses[0])
                        continuation.resume(address)
                    } else {
                        continuation.resumeWithException(Exception("No address found"))
                    }
                }
            } else {
                try {
                    val addresses = geocoder.getFromLocation(lat, lng, 1)
                    if (!addresses.isNullOrEmpty()) {
                        val address = formatAddress(addresses[0])
                        continuation.resume(address)
                    } else {
                        continuation.resumeWithException(Exception("No address found"))
                    }
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }
        }

    private fun formatAddress(address: Address): String {
        val parts = mutableListOf<String>()
        address.getAddressLine(0)?.let { parts.add(it) }
        if (parts.isEmpty()) {
            address.subThoroughfare?.let { parts.add(it) }
            address.thoroughfare?.let { parts.add(it) }
            address.locality?.let { parts.add(it) }
            address.adminArea?.let { parts.add(it) }
            address.countryName?.let { parts.add(it) }
            address.postalCode?.let { parts.add(it) }
        }
        return if (parts.isNotEmpty()) parts.joinToString(", ") else "Unknown address"
    }
}