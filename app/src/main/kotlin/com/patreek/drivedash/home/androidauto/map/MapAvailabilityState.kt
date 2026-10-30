package com.patreek.drivedash.home.androidauto.map

sealed class MapAvailabilityState {
    data object Loading : MapAvailabilityState()
    data object Available : MapAvailabilityState()
    data object OfflineUnavailable : MapAvailabilityState()
    data class Error(val reason: String) : MapAvailabilityState()
}
