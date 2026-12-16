package com.example.aromepistmalo

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Un lieu de prévision (favori). */
data class Spot(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double
)

/** Résultat d'une recherche de lieu par nom. */
data class GeoResult(
    val label: String,
    val name: String,
    val lat: Double,
    val lon: Double
)

/** Favoris enregistrés sur le téléphone (SharedPreferences, JSON). */
class FavoritesStore(context: Context) {

    private val prefs = context.getSharedPreferences("favoris_v12", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        val DEFAULT = Spot("choisir", "CLIQUEZ SUR ☰ POUR CHOISIR UN SPOT", 48.6650, -2.0350)
    }

    fun load(): MutableList<Spot> {
        val json = prefs.getString("spots", null)
        if (json != null) {
            try {
                val type = object : TypeToken<List<Spot>>() {}.type
                val list: List<Spot>? = gson.fromJson(json, type)
                if (!list.isNullOrEmpty()) return list.toMutableList()
            } catch (_: Exception) {
            }
        }
        return mutableListOf(DEFAULT)
    }

    fun save(list: List<Spot>) {
        prefs.edit().putString("spots", gson.toJson(list)).apply()
    }

    fun activeId(): String? = prefs.getString("active", null)

    fun setActive(id: String) {
        prefs.edit().putString("active", id).apply()
    }
}
