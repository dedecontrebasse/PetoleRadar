package com.example.aromepistmalo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** Photo aérienne IGN (Géoplateforme, WMTS, sans clé). Pas de dalle sur la mer (404). */
private class IgnOrthoSource : OnlineTileSourceBase(
    "IGN-Ortho", 0, 19, 256, ".jpg", arrayOf("https://data.geopf.fr/wmts"), "© IGN"
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        baseUrl + "?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=ORTHOIMAGERY.ORTHOPHOTOS" +
            "&STYLE=normal&FORMAT=image/jpeg&TILEMATRIXSET=PM" +
            "&TILEMATRIX=${MapTileIndex.getZoom(pMapTileIndex)}" +
            "&TILEROW=${MapTileIndex.getY(pMapTileIndex)}" +
            "&TILECOL=${MapTileIndex.getX(pMapTileIndex)}"
}

/**
 * Bandeau repliable au-dessus de la courbe : carte fixe centrée sur le spot et grosse flèche du vent.
 * Fond OpenStreetMap (il dessine la mer), photo IGN par-dessus en France.
 */
class SpotMapBand(private val activity: ComponentActivity) {

    companion object {
        private const val DEFAULT_ZOOM = 13
        private const val MIN_ZOOM = 9
        private const val MAX_ZOOM = 17
    }

    private val density = activity.resources.displayMetrics.density
    private val prefs = activity.getSharedPreferences("petole_ui", Context.MODE_PRIVATE)
    private val osm = XYTileSource(
        "OSM", 0, 19, 256, ".png", arrayOf("https://tile.openstreetmap.org/"), "© OpenStreetMap"
    )

    private val title: TextView
    private val frame: FrameLayout
    private val map: MapView
    private val ignLayer: TilesOverlay
    private val arrow: WindArrowOverlay
    val view: LinearLayout

    init {
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = "Mozilla/5.0 (Android; Mobile) PetoleRadar/1.0 (contact: dedecontrebasse@gmail.com)"
        cfg.osmdroidBasePath = File(activity.cacheDir, "osmdroid-osm")
        cfg.osmdroidTileCache = File(activity.cacheDir, "osmdroid-osm/tiles")

        view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#22272E"))
            setPadding(16, 12, 16, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        title = TextView(activity).apply {
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(8, 8, 8, 8)
            minHeight = (32 * density).toInt()
            setOnClickListener { setCollapsed(!collapsed()) }
        }
        map = createMap()
        ignLayer = TilesOverlay(MapTileProviderBasic(activity, IgnOrthoSource()), activity).apply {
            loadingBackgroundColor = Color.TRANSPARENT
            loadingLineColor = Color.TRANSPARENT
        }
        map.overlays.add(0, ignLayer)
        arrow = WindArrowOverlay(activity)
        frame = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (120 * density).toInt()
            )
            addView(map, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(arrow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            val zooms = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(zoomButton("+", "Zoomer") { setZoom(zoom() + 1) })
                addView(zoomButton("−", "Dézoomer") { setZoom(zoom() - 1) })
            }
            addView(zooms, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP or android.view.Gravity.END
            ).apply { setMargins(0, (4 * density).toInt(), (4 * density).toInt(), 0) })
        }
        view.addView(title)
        view.addView(frame)
        setCollapsed(collapsed())
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createMap(): MapView = MapView(activity).apply {
        setTileSource(osm)
        setMultiTouchControls(false)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        isTilesScaledToDpi = true
        controller.setZoom(DEFAULT_ZOOM.toDouble())
        // Carte fixe : elle ne doit pas voler le défilement de la page.
        setOnTouchListener { _, _ -> true }
    }

    private fun zoomButton(label: String, desc: String, action: () -> Unit) = TextView(activity).apply {
        text = label
        contentDescription = desc
        textSize = 18f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        gravity = android.view.Gravity.CENTER
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.parseColor("#CC181C20"))
            cornerRadius = 6f * density
        }
        layoutParams = LinearLayout.LayoutParams((40 * density).toInt(), (40 * density).toInt()).apply {
            bottomMargin = (4 * density).toInt()
        }
        setOnClickListener { action() }
    }

    private fun zoom() = prefs.getInt("carte_zoom", DEFAULT_ZOOM)

    private fun setZoom(z: Int) {
        val v = z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        prefs.edit().putInt("carte_zoom", v).apply()
        map.controller.setZoom(v.toDouble())
    }

    private fun collapsed() = prefs.getBoolean("carte_repliee", false)

    private fun setCollapsed(c: Boolean) {
        prefs.edit().putBoolean("carte_repliee", c).apply()
        frame.visibility = if (c) View.GONE else View.VISIBLE
        title.text = if (c) "CARTE DU SPOT ▸" else "CARTE DU SPOT ▾"
    }

    fun setSpot(lat: Double, lon: Double) {
        val france = lat in 41.0..51.5 && lon in -5.5..10.0
        ignLayer.isEnabled = france
        arrow.credit = if (france) "© IGN · © OpenStreetMap" else "© OpenStreetMap"
        map.controller.setZoom(zoom().toDouble())
        map.controller.setCenter(GeoPoint(lat, lon))
        map.invalidate()
        arrow.invalidate()
    }

    fun setWind(label: String, kt: Int, dirDeg: Int) {
        arrow.label = label
        arrow.kt = kt
        arrow.dirDeg = dirDeg
        arrow.invalidate()
    }

    fun onResume() = map.onResume()
    fun onPause() = map.onPause()
}

/** Flèche dessinée au centre (le spot), dans le sens où va le vent. */
private class WindArrowOverlay(context: Context) : View(context) {
    var label: String = ""
    var kt: Int = -1
    var dirDeg: Int = 0
    var credit: String = "© IGN"

    private val d = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 2.5f * d; strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 12f * d; typeface = Typeface.DEFAULT_BOLD
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 9f * d }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CC181C20") }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, 4f * d, dot)
        canvas.drawCircle(cx, cy, 4f * d, stroke)

        if (kt >= 0) {
            // Le vent vient de dirDeg : la flèche pointe vers dirDeg + 180.
            val a = Math.toRadians((dirDeg + 180).toDouble())
            val len = height * 0.36f
            val ux = sin(a).toFloat()
            val uy = -cos(a).toFloat()
            val px = -uy
            val py = ux
            val tipX = cx + ux * len
            val tipY = cy + uy * len
            val tailX = cx - ux * len
            val tailY = cy - uy * len
            val headL = 20f * d
            val headW = 13f * d
            val shaft = 5f * d
            val bx = tipX - ux * headL
            val by = tipY - uy * headL
            val path = Path().apply {
                moveTo(tailX + px * shaft, tailY + py * shaft)
                lineTo(bx + px * shaft, by + py * shaft)
                lineTo(bx + px * headW, by + py * headW)
                lineTo(tipX, tipY)
                lineTo(bx - px * headW, by - py * headW)
                lineTo(bx - px * shaft, by - py * shaft)
                lineTo(tailX - px * shaft, tailY - py * shaft)
                close()
            }
            fill.color = getWindguruColor(kt)
            canvas.drawPath(path, fill)
            canvas.drawPath(path, stroke)
        }

        if (label.isNotEmpty()) {
            val pad = 6f * d
            val w = text.measureText(label) + 2 * pad
            val h = text.textSize + 2 * pad
            val r = RectF(8f * d, height - h - 8f * d, 8f * d + w, height - 8f * d)
            canvas.drawRoundRect(r, 6f * d, 6f * d, pill)
            canvas.drawText(label, r.left + pad, r.bottom - pad - 2f * d, text)
        }
        val cw = small.measureText(credit) + 8f * d
        val cr = RectF(width - cw - 4f * d, height - small.textSize - 10f * d, width - 4f * d, height - 4f * d)
        canvas.drawRoundRect(cr, 4f * d, 4f * d, pill)
        canvas.drawText(credit, cr.left + 4f * d, cr.bottom - 4f * d, small)
    }
}
