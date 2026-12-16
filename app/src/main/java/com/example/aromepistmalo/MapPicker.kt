package com.example.aromepistmalo

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.util.Locale

/**
 * Carte plein écran (OpenStreetMap via osmdroid, sans clé d'API) :
 * on touche la carte (ou on cherche une ville) puis on ajoute le lieu aux favoris.
 */
class MapPicker(
    private val activity: ComponentActivity,
    private val favorites: List<Spot>,
    private val startLat: Double,
    private val startLon: Double,
    private val geocode: suspend (String) -> List<GeoResult>,
    private val onAdd: (name: String, lat: Double, lon: Double) -> Unit
) {

    private fun roundedBg(fill: String, stroke: String) = GradientDrawable().apply {
        setColor(Color.parseColor(fill))
        setStroke(2, Color.parseColor(stroke))
        cornerRadius = 12f
    }

    private fun darkButton(label: String, accent: Boolean = false): Button = Button(activity).apply {
        text = label
        textSize = 12.5f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(if (accent) Color.BLACK else Color.parseColor("#CDD9E5"))
        background = if (accent) roundedBg("#FF9800", "#FF9800") else roundedBg("#2D333B", "#444C56")
    }

    fun show() {
        // Effacer l'ancien cache osmdroid pour supprimer les tuiles 403 bloquées stockées sur le disque
        try {
            File(activity.cacheDir, "osmdroid").deleteRecursively()
        } catch (_: Exception) {}

        val cfg = Configuration.getInstance()
        cfg.userAgentValue = "Mozilla/5.0 (Android; Mobile) PetoleRadar/1.0 (contact: dedecontrebasse@gmail.com)"
        cfg.osmdroidBasePath = File(activity.cacheDir, "osmdroid")
        cfg.osmdroidTileCache = File(activity.cacheDir, "osmdroid/tiles")

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181C20"))
            setPadding(16, 72, 16, 24)
        }

        // --- Titre + recherche ---
        root.addView(TextView(activity).apply {
            text = "CHOISIR UN LIEU"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF9800"))
            setPadding(8, 0, 0, 10)
        })

        val searchRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val input = EditText(activity).apply {
            hint = "Rechercher une ville, une plage…"
            setHintTextColor(Color.parseColor("#636E7B"))
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(24, 16, 24, 16)
            background = roundedBg("#22272E", "#373E47")
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val searchBtn = darkButton("Chercher").apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = 12 }
        }
        searchRow.addView(input)
        searchRow.addView(searchBtn)
        root.addView(searchRow)

        // Source de tuiles OpenStreetMap France (100% gratuite, sans clé API, ultra fluide)
        val osmFrTileSource = XYTileSource(
            "OSMFR",
            0, 19, 256, ".png",
            arrayOf(
                "https://a.tile.openstreetmap.fr/osmfr/",
                "https://b.tile.openstreetmap.fr/osmfr/",
                "https://c.tile.openstreetmap.fr/osmfr/"
            ),
            "© OpenStreetMap France, © OpenStreetMap contributors"
        )

        // --- Carte ---
        val map = MapView(activity).apply {
            setTileSource(osmFrTileSource)
            setMultiTouchControls(true)
            controller.setZoom(10.0)
            controller.setCenter(GeoPoint(startLat, startLon))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = 14; bottomMargin = 14 }
        }

        val info = TextView(activity).apply {
            text = "Touchez la carte pour choisir un lieu"
            textSize = 12f
            setTextColor(Color.parseColor("#CDD9E5"))
            setPadding(8, 0, 0, 10)
        }

        var selected: GeoPoint? = null
        var selectedName: String? = null
        val selMarker = Marker(map).apply {
            title = "Lieu choisi"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }

        fun select(p: GeoPoint, name: String?) {
            selected = p
            selectedName = name
            selMarker.title = name ?: "Lieu choisi"
            selMarker.position = p
            if (!map.overlays.contains(selMarker)) map.overlays.add(selMarker)
            selMarker.showInfoWindow()
            map.invalidate()
            info.text = String.format(
                Locale.US, "📍 %s%.4f, %.4f",
                if (name != null) "$name  •  " else "", p.latitude, p.longitude
            )
        }

        // Les favoris existants
        for (f in favorites) {
            if (f.id == "choisir") continue
            val m = Marker(map).apply {
                position = GeoPoint(f.lat, f.lon)
                title = f.name
                alpha = 0.8f
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(m)
            map.post { m.showInfoWindow() }
        }
        // Touche sur la carte (en dessous des marqueurs pour qu'ils gardent la priorité)
        map.overlays.add(0, MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (p == null) return false
                select(p, null)
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        }))
        root.addView(map)
        root.addView(info)

        // --- Recherche par nom ---
        fun aller(r: GeoResult) {
            val p = GeoPoint(r.lat, r.lon)
            map.controller.setZoom(11.0)
            map.controller.animateTo(p)
            select(p, r.name)
        }

        fun rechercher() {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return
            (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(input.windowToken, 0)
            activity.lifecycleScope.launch {
                val res = try {
                    geocode(q)
                } catch (_: Exception) {
                    emptyList()
                }
                when {
                    res.isEmpty() ->
                        Toast.makeText(activity, "Aucun résultat pour « $q »", Toast.LENGTH_SHORT).show()
                    res.size == 1 -> aller(res[0])
                    else -> AlertDialog.Builder(activity)
                        .setTitle("Résultats")
                        .setItems(res.map { it.label }.toTypedArray()) { _, i -> aller(res[i]) }
                        .show()
                }
            }
        }
        searchBtn.setOnClickListener { rechercher() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                rechercher(); true
            } else false
        }

        // --- Boutons du bas ---
        val bottom = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val closeBtn = darkButton("Fermer").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = 8 }
            setOnClickListener { dialog.dismiss() }
        }
        val addBtn = darkButton("★ Ajouter aux favoris", accent = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)
                .apply { leftMargin = 8 }
            setOnClickListener {
                val p = selected
                if (p == null) {
                    Toast.makeText(activity, "Touchez d'abord la carte pour choisir un lieu", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val nameInput = EditText(activity).apply {
                    setText(
                        selectedName ?: String.format(Locale.FRANCE, "Lieu %.3f, %.3f", p.latitude, p.longitude)
                    )
                    setSelectAllOnFocus(true)
                    setSingleLine(true)
                }
                AlertDialog.Builder(activity)
                    .setTitle("Nom du favori")
                    .setView(nameInput)
                    .setPositiveButton("Ajouter") { _, _ ->
                        val nom = nameInput.text.toString().trim().ifEmpty { "Lieu" }
                        val lat = Math.round(p.latitude * 10000.0) / 10000.0
                        val lon = Math.round(p.longitude * 10000.0) / 10000.0
                        dialog.dismiss()
                        onAdd(nom, lat, lon)
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
        }
        bottom.addView(closeBtn)
        bottom.addView(addBtn)
        root.addView(bottom)

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            map.onPause()
            map.onDetach()
        }
        dialog.show()
        map.onResume()
    }
}
