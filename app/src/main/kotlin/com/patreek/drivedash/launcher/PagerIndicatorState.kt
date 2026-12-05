package com.patreek.drivedash.launcher

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Numero di pagine "visibili" della home attiva (pagine griglia CarPlay; sempre 1 per Android
 * Auto), così la dash OBD può mostrare lo stesso pill a puntini della home con un puntino in
 * più per sé stessa: l'utente vede un'unica sequenza griglia… → dash, e capisce che swipando
 * cambia schermata. Solo in memoria: reimpostato a 1 a ogni MainActivity.onCreate (anche al
 * cambio stile home) e aggiornato da CarPlayHomeFragment quando cambia il numero di pagine.
 */
object PagerIndicatorState {
    private val _homePageCount = MutableStateFlow(1)
    val homePageCount: StateFlow<Int> = _homePageCount

    fun setHomePageCount(count: Int) {
        _homePageCount.value = count.coerceAtLeast(1)
    }
}
