package com.example.aromepistmalo

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.Toast
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.OverScroller
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.net.URLEncoder
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import android.widget.FrameLayout
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    companion object {
        private const val ALERT_ROW_H = 40
    }

    private var modeleActif = 0
    private var dernierModelePrevision = 0
    private var stationActive: AnemometerStation? = null
    private var dernierAnemometre: AnemometerStation? = null

    // --- v1.2 : favoris ---
    private lateinit var favStore: FavoritesStore
    private var favorites: MutableList<Spot> = mutableListOf()
    private var spot: Spot = FavoritesStore.DEFAULT
    private var stationsProches: List<AnemometerStation> = emptyList()

    private lateinit var backBtn: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var headerTitleView: TextView
    private lateinit var headerInfoView: TextView
    private lateinit var btnAromePi: Button
    private lateinit var btnAromeHd: Button
    private lateinit var btnGfs: Button
    private lateinit var btnAnemos: Button
    private lateinit var graphTitleView: TextView
    private lateinit var windGraphView: WindChartView
    private lateinit var labelsCol: LinearLayout
    private lateinit var hScroll: HorizontalScrollView
    private lateinit var wgGridContainer: LinearLayout
    private lateinit var tabsBar: LinearLayout
    private lateinit var graphBox: LinearLayout
    private lateinit var graphScroll: DirectionalHorizontalScrollView
    private lateinit var wgWrapper: LinearLayout
    private lateinit var tideChartView: TideChartView
    private var isAnemometerLabels = false
    private var labelsHadAlertRow = false
    private var hasAlertRow = false
    /** Créneau à encadrer (ouverture depuis une notification ou le rappel). */
    private var focusSlot: Pair<LocalDateTime, LocalDateTime>? = null
    private lateinit var reminderView: TextView
    private lateinit var spotMap: SpotMapBand
    private lateinit var focusOverlay: View
    private val paris: ZoneId = ZoneId.of("Europe/Paris")
    private val density get() = resources.displayMetrics.density

    private val api: OpenMeteoMultiApi get() = MeteoClient.api

    private val anemometerRepo: AnemometerRepository by lazy {
        AnemometerRepository(api)
    }

    private val stationFinder: StationFinder by lazy { StationFinder(api) }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (stationActive != null) {
                selectionnerModele(dernierModelePrevision)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favStore = FavoritesStore(this)
        favorites = favStore.load()
        spot = favorites.firstOrNull { it.id == favStore.activeId() } ?: favorites.first()
        onBackPressedDispatcher.addCallback(this, backCallback)
        AlertScheduler.ensure(this)

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181C20"))
            fitsSystemWindows = true
            setPadding(20, 64, 20, 20)
        }

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(20 + bars.left, max(64, bars.top + 20), 20 + bars.right, 20 + bars.bottom)
            insets
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#22272E"))
            setPadding(24, 16, 24, 14)
        }

        val density = resources.displayMetrics.density
        val topBtnW = (40 * density).toInt()
        val topBtnH = (36 * density).toInt()

        backBtn = TextView(this).apply {
            text = "←"
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke(2, Color.parseColor("#444C56"))
                cornerRadius = 12f * density
            }
            layoutParams = LinearLayout.LayoutParams(topBtnW, topBtnH).apply { rightMargin = (12 * density).toInt() }
            setOnClickListener { selectionnerModele(dernierModelePrevision) }
        }
        topBar.addView(backBtn)

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitleView = TextView(this).apply {
            text = spot.name.uppercase()
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF9800"))
        }
        titleBox.addView(headerTitleView)

        headerInfoView = TextView(this).apply {
            text = if (spot.id == "choisir") "Touchez le menu (☰) pour choisir votre spot" else "Chargement du run..."
            textSize = 11.5f
            setTextColor(Color.parseColor("#CDD9E5"))
            setPadding(0, 4, 0, 0)
        }
        titleBox.addView(headerInfoView)

        topBar.addView(titleBox)
        val optionsBtn = TextView(this).apply {
            text = "☰"
            textSize = 20f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke(2, Color.parseColor("#444C56"))
                cornerRadius = 12f * density
            }
            layoutParams = LinearLayout.LayoutParams(topBtnW, topBtnH).apply { leftMargin = (10 * density).toInt() }
            setOnClickListener { ouvrirOptions() }
        }
        topBar.addView(optionsBtn)
        rootLayout.addView(topBar)

        reminderView = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#CDD9E5"))
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke((1.5f * density).toInt(), Color.parseColor("#FF9800"))
                cornerRadius = 8f * density
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, (6 * density).toInt(), 0, (6 * density).toInt()) }
            visibility = View.GONE
            setOnClickListener {
                val r = Reminders.current(AlertStore(this@MainActivity).reminders(), AlertStore(this@MainActivity).load(),
                    spot.lat, spot.lon, LocalDateTime.now(paris)) ?: return@setOnClickListener
                val st = runCatching { LocalDateTime.parse(r.start) }.getOrNull() ?: return@setOnClickListener
                val en = runCatching { LocalDateTime.parse(r.end) }.getOrNull() ?: return@setOnClickListener
                focusSlot = st to en
                selectionnerModele(1, keepFocus = true)
            }
        }
        rootLayout.addView(reminderView)

        tabsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#22272E"))
            setPadding((12 * density).toInt(), 0, (12 * density).toInt(), (12 * density).toInt())
        }
        btnAromePi = createTab("AROME-PI (15m)") { selectionnerModele(0) }
        btnAromeHd = createTab("AROME HD (48h)") { selectionnerModele(1) }
        btnGfs = createTab("GFS (14j)") { selectionnerModele(2) }
        btnAnemos = createTab("Anémos ▾") {
            val st = stationActive
            val last = dernierAnemometre
            if (st != null) {
                ouvrirMenuAnemometres()
            } else if (last != null) {
                stationActive = last
                dernierAnemometre = last
                backCallback.isEnabled = true
                backBtn.visibility = View.VISIBLE
                updateTabsVisual(3)
                buildLabelsColumn(isAnemometer = true)
                chargerAnemometre(last)
            } else {
                ouvrirMenuAnemometres()
            }
        }
        tabsBar.addView(btnAromePi)
        tabsBar.addView(btnAromeHd)
        tabsBar.addView(btnGfs)
        tabsBar.addView(btnAnemos)
        rootLayout.addView(tabsBar)

        swipeRefresh = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(Color.parseColor("#FF9800"))
            setProgressBackgroundColorSchemeColor(Color.parseColor("#22272E"))
            setOnRefreshListener {
                val st = stationActive
                if (st != null) chargerAnemometre(st) else chargerPrevisions()
            }
        }

        val mainScroll = ScrollView(this)
        val contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 0)
        }

        graphBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#22272E"))
            setPadding(16, 16, 16, 12)
        }
        graphTitleView = TextView(this).apply {
            text = "GRAPHIQUE : VENT MOYEN & RAFALES"
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(8, 0, 0, 8)
        }
        graphScroll = DirectionalHorizontalScrollView(this, swipeRefresh).apply {
            isHorizontalScrollBarEnabled = true
        }
        windGraphView = WindChartView(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, 320)
        }
        graphScroll.addView(windGraphView)
        graphBox.addView(graphTitleView)
        graphBox.addView(graphScroll)
        spotMap = SpotMapBand(this)
        contentColumn.addView(spotMap.view)
        contentColumn.addView(graphBox)

        wgWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#22272E"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = 16 }
        }

        labelsCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#2D333B"))
        }
        buildLabelsColumn(isAnemometer = false, forceRebuild = true)
        wgWrapper.addView(labelsCol)

        hScroll = DirectionalHorizontalScrollView(this, swipeRefresh).apply { isHorizontalScrollBarEnabled = true }
        val hScrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        wgGridContainer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tideChartView = TideChartView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 360)
        }
        focusOverlay = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(6, Color.parseColor("#FF9800"))
                cornerRadius = 10f
            }
            visibility = View.GONE
        }
        val gridFrame = FrameLayout(this).apply {
            addView(wgGridContainer)
            addView(focusOverlay, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        hScrollContent.addView(gridFrame)
        hScrollContent.addView(tideChartView)
        hScroll.addView(hScrollContent)
        wgWrapper.addView(hScroll)

        val touchListener = View.OnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    var p = v.parent
                    while (p != null) {
                        p.requestDisallowInterceptTouchEvent(true)
                        p = p.parent
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    var p = v.parent
                    while (p != null) {
                        p.requestDisallowInterceptTouchEvent(false)
                        p = p.parent
                    }
                }
            }
            false
        }
        graphScroll.setOnTouchListener(touchListener)
        hScroll.setOnTouchListener(touchListener)

        contentColumn.addView(wgWrapper)

        mainScroll.addView(contentColumn)

        swipeRefresh.addView(mainScroll)
        swipeRefresh.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        rootLayout.addView(swipeRefresh)


        val footerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, (6 * density).toInt(), 0, (4 * density).toInt())
        }

        val footerText = TextView(this).apply {
            text = "Pétole Radar v1.0 • Bidouillé avec amour par Dédé 🚩"
            textSize = 10.5f
            setTextColor(Color.parseColor("#636E7B"))
            gravity = Gravity.CENTER
        }
        footerLayout.addView(footerText)

        val paypalLink = TextView(this).apply {
            text = "☕ Offrir une bière ou un café (PayPal)"
            textSize = 10.5f
            setTextColor(Color.parseColor("#79C0FF"))
            gravity = Gravity.CENTER
            setPadding(0, (2 * density).toInt(), 0, 0)
            setOnClickListener {
                val paypalUrl = "https://paypal.me/dedecontrebasse"
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(paypalUrl))
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Impossible d'ouvrir le navigateur", Toast.LENGTH_SHORT).show()
                }
            }
        }
        footerLayout.addView(paypalLink)

        rootLayout.addView(footerLayout)

        setContentView(rootLayout)

        if (spot.id == "choisir") {
            tabsBar.visibility = View.GONE
            graphBox.visibility = View.GONE
            wgWrapper.visibility = View.GONE
            spotMap.view.visibility = View.GONE
            headerTitleView.text = "CHOISIR UN SPOT"
            headerInfoView.text = "Touchez le menu (☰) pour choisir votre premier spot"
        } else {
            selectionnerModele(0)
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    stationFinder.preloadMasterCatalogs()
                    val liste = stationFinder.find(spot)
                    stationsProches = liste
                    liste.take(10).map { st ->
                        async { runCatching { anemometerRepo.fetchReport(st) } }
                    }.awaitAll()
                }
            }
        }
        handleAlertIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlertIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        spotMap.onResume()
        majRappel()
    }

    override fun onPause() {
        super.onPause()
        spotMap.onPause()
    }

    /** Appui sur une notification d'alerte : spot, onglet AROME HD, créneau encadré. */
    private fun handleAlertIntent(intent: Intent?) {
        val i = intent ?: return
        val id = i.getStringExtra(AlertWorker.EXTRA_ALERT) ?: return
        val lat = i.getDoubleExtra(AlertWorker.EXTRA_LAT, Double.NaN)
        val lon = i.getDoubleExtra(AlertWorker.EXTRA_LON, Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return
        val name = i.getStringExtra(AlertWorker.EXTRA_SPOT) ?: "Spot"
        val st = i.getStringExtra(AlertWorker.EXTRA_START)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val en = i.getStringExtra(AlertWorker.EXTRA_END)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        i.removeExtra(AlertWorker.EXTRA_ALERT) // pas de nouveau saut après une rotation
        val s = favorites.firstOrNull { kotlin.math.abs(it.lat - lat) < 1e-4 && kotlin.math.abs(it.lon - lon) < 1e-4 }
            ?: Spot("alerte_$id", name, lat, lon)
        choisirLieu(s, modele = 1, focus = if (st != null && en != null) st to en else null)
    }

    /** Rappel orange sous l'en-tête : prochain créneau notifié d'une alerte active du spot. */
    private fun majRappel() {
        if (!::reminderView.isInitialized) return
        val store = AlertStore(this)
        val r = if (stationActive == null && spot.id != "choisir")
            Reminders.current(store.reminders(), store.load(), spot.lat, spot.lon, LocalDateTime.now(paris)) else null
        reminderView.text = r?.let { "🔔 " + it.text } ?: ""
        reminderView.visibility = if (r != null) View.VISIBLE else View.GONE
    }

    private fun buildLabelsColumn(isAnemometer: Boolean, forceRebuild: Boolean = false) {
        if (::spotMap.isInitialized) {
            spotMap.view.visibility = if (isAnemometer || spot.id == "choisir") View.GONE else View.VISIBLE
        }
        if (isAnemometer && ::reminderView.isInitialized) reminderView.visibility = View.GONE
        if (isAnemometer && ::focusOverlay.isInitialized) focusOverlay.visibility = View.GONE
        val alertRow = !isAnemometer && hasAlertRow
        if (!forceRebuild && isAnemometer == isAnemometerLabels && alertRow == labelsHadAlertRow) return
        isAnemometerLabels = isAnemometer
        labelsHadAlertRow = alertRow
        labelsCol.removeAllViews()

        val rowNames = if (isAnemometer) {
            arrayOf("Jour", "Heure", "Min (knt)", "Vent (knt)", "Rafales", "Direction", "Temp (°C)")
        } else if (alertRow) {
            arrayOf("Jour", "Heure", "Alertes", "Vent (knt)", "Rafales", "Direction", "Vagues (m)", "Période (s)", "Temp (°C)", "Pluie (mm)", "Marée (m)")
        } else {
            arrayOf("Jour", "Heure", "Vent (knt)", "Rafales", "Direction", "Vagues (m)", "Période (s)", "Temp (°C)", "Pluie (mm)", "Marée (m)")
        }
        val rowHeights = if (isAnemometer) {
            intArrayOf(50, 56, 60, 68, 68, 78, 60)
        } else if (alertRow) {
            intArrayOf(50, 56, ALERT_ROW_H, 68, 68, 78, 64, 60, 60, 60, 360)
        } else {
            intArrayOf(50, 56, 68, 68, 78, 64, 60, 60, 60, 360)
        }

        for (rIdx in rowNames.indices) {
            labelsCol.addView(TextView(this).apply {
                text = rowNames[rIdx]
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (rowNames[rIdx] == "Alertes") "#FF7B72" else "#ADBAC7"))
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(18, 0, 18, 0)
                layoutParams = LinearLayout.LayoutParams(215, rowHeights[rIdx])
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2D333B"))
                    setStroke(1, Color.parseColor("#181C20"))
                }
            })
        }
    }

    private fun createTab(titre: String, action: () -> Unit): Button = Button(this).apply {
        text = titre
        textSize = 11.5f
        setTypeface(null, Typeface.BOLD)
        isAllCaps = false
        gravity = Gravity.CENTER
        minHeight = (42 * density).toInt()
        setPadding((4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt())
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins((3 * density).toInt(), 0, (3 * density).toInt(), 0)
        }
        setOnClickListener { action() }
    }

    private fun updateTabsVisual(activeIndex: Int) {
        val boutons = arrayOf(btnAromePi, btnAromeHd, btnGfs, btnAnemos)
        for (i in boutons.indices) {
            val actif = (i == activeIndex)
            boutons[i].setTextColor(if (actif) Color.BLACK else Color.parseColor("#ADBAC7"))
            boutons[i].background = GradientDrawable().apply {
                setColor(if (actif) Color.parseColor("#FF9800") else Color.parseColor("#2D333B"))
                cornerRadius = 14f
            }
        }
        val st = stationActive
        val last = dernierAnemometre
        btnAnemos.text = if (st != null) {
            "${st.shortName} ▾"
        } else if (last != null) {
            "${last.shortName} ▾"
        } else {
            "Anémos ▾"
        }
        if (activeIndex == 3 && st != null) {
            val rep = anemometerRepo.getCachedReport(st.id)
            if (rep != null && rep.hasNoData()) {
                btnAnemos.setTextColor(Color.parseColor("#FF5252"))
                btnAnemos.paintFlags = btnAnemos.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                btnAnemos.paintFlags = btnAnemos.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
        } else {
            btnAnemos.paintFlags = btnAnemos.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
    }

    private fun selectionnerModele(index: Int, keepFocus: Boolean = false) {
        if (!keepFocus) focusSlot = null
        modeleActif = index
        dernierModelePrevision = index
        stationActive = null
        backCallback.isEnabled = false
        backBtn.visibility = View.GONE
        headerTitleView.text = spot.name.uppercase()
        headerTitleView.setTextColor(Color.parseColor("#FF9800"))
        headerTitleView.paintFlags = headerTitleView.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        btnAnemos.paintFlags = btnAnemos.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        updateTabsVisual(index)
        buildLabelsColumn(isAnemometer = false)
        if (spot.id != "choisir") spotMap.setSpot(spot.lat, spot.lon)
        majRappel()
        chargerPrevisions()
    }

    private fun ouvrirMenuAnemometres() {
        val cached = stationsProches
        if (cached.isNotEmpty()) {
            afficherMenuAnemometres(cached)
        } else {
            afficherMenuAnemometres(emptyList())
        }
    }

    private fun afficherMenuAnemometres(stations: List<AnemometerStation>) {
        val dialogContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181C20"))
            setPadding(28, 28, 28, 20)
        }

        dialogContainer.addView(TextView(this).apply {
            text = "ANÉMOMÈTRES PROCHES — ${spot.name.uppercase()}"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF9800"))
        })
        dialogContainer.addView(TextView(this).apply {
            text = "Choisir une balise pour afficher ses relevés"
            textSize = 11.5f
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(0, 6, 0, 18)
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.55f).roundToInt()
            )
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        var dialog: AlertDialog? = null

        fun renderStations(currentStations: List<AnemometerStation>, loading: Boolean) {
            listLayout.removeAllViews()
            if (loading) {
                val loadingBox = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(16, 40, 16, 40)
                }
                loadingBox.addView(android.widget.ProgressBar(this).apply {
                    isIndeterminate = true
                    indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FF9800"))
                    layoutParams = LinearLayout.LayoutParams(64, 64).apply { rightMargin = 16 }
                })
                loadingBox.addView(TextView(this).apply {
                    text = "Recherche des balises proches…"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                })
                listLayout.addView(loadingBox)
                return
            }

            if (currentStations.isEmpty()) {
                listLayout.addView(TextView(this).apply {
                    text = "Aucune balise trouvée à moins de ${StationFinder.RADIUS_KM.toInt()} km de ${spot.name}."
                    textSize = 12f
                    setTextColor(Color.parseColor("#8B949E"))
                    setPadding(8, 8, 8, 8)
                })
                return
            }

            class StationHolder(
                val titleTv: TextView,
                val infoTv: TextView,
                val rightBadge: LinearLayout,
                val isSelected: Boolean
            )
            val stationHolders = HashMap<String, StationHolder>()

            for (station in currentStations) {
                val isSelected = stationActive?.id == station.id
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 12 }
                    background = GradientDrawable().apply {
                        setColor(if (isSelected) Color.parseColor("#2D333B") else Color.parseColor("#22272E"))
                        setStroke(
                            if (isSelected) 3 else 1,
                            if (isSelected) Color.parseColor("#FF9800") else Color.parseColor("#373E47")
                        )
                        cornerRadius = 16f
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialog?.dismiss()
                        ouvrirPageAnemometre(station)
                    }
                }

                val leftCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 }
                }

                val titleTv = TextView(this).apply {
                    text = station.name
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (isSelected) Color.parseColor("#FF9800") else Color.WHITE)
                }
                leftCol.addView(titleTv)

                val infoTv = TextView(this).apply {
                    text = "${station.distanceLabel} • ${station.source.label}"
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#58A6FF"))
                    setPadding(0, 2, 0, 0)
                }
                leftCol.addView(infoTv)

                leftCol.addView(TextView(this).apply {
                    text = station.subtitle
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#8B949E"))
                    setPadding(0, 4, 0, 0)
                })

                card.addView(leftCol)

                val rightBadge = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                card.addView(rightBadge)

                updateStationTile(station, anemometerRepo.getCachedReport(station.id), titleTv, infoTv, rightBadge, isSelected)

                listLayout.addView(card)
                stationHolders[station.id] = StationHolder(titleTv, infoTv, rightBadge, isSelected)
            }

            lifecycleScope.launch {
                val deferred = currentStations.map { st ->
                    async(Dispatchers.IO) {
                        try {
                            st to anemometerRepo.fetchReport(st)
                        } catch (_: Exception) {
                            st to null
                        }
                    }
                }
                val results = deferred.awaitAll()
                for ((st, rep) in results) {
                    val holder = stationHolders[st.id] ?: continue
                    updateStationTile(st, rep, holder.titleTv, holder.infoTv, holder.rightBadge, holder.isSelected)
                }
            }
        }

        val hasCache = stations.isNotEmpty()
        renderStations(stations, loading = !hasCache)

        scroll.addView(listLayout)
        dialogContainer.addView(scroll)

        val closeBtn = Button(this).apply {
            text = "Fermer"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.parseColor("#CDD9E5"))
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke(1, Color.parseColor("#444C56"))
                cornerRadius = 12f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
            setOnClickListener { dialog?.dismiss() }
        }
        dialogContainer.addView(closeBtn)

        dialog = AlertDialog.Builder(this)
            .setView(dialogContainer)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(Color.parseColor("#181C20"))
            cornerRadius = 24f
        })

        if (!hasCache) {
            val sp = spot
            lifecycleScope.launch {
                val liste = try {
                    stationFinder.find(sp)
                } catch (_: Exception) {
                    emptyList()
                }
                if (spot.id != sp.id || dialog?.isShowing != true) return@launch
                stationsProches = liste
                renderStations(liste, loading = false)
            }
        }
    }

    private fun updateStationTile(
        station: AnemometerStation,
        rep: AnemometerReport?,
        titleTv: TextView,
        infoTv: TextView,
        rightBadge: LinearLayout,
        isSelected: Boolean
    ) {
        rightBadge.removeAllViews()
        if (rep == null) {
            titleTv.text = station.name
            titleTv.setTextColor(if (isSelected) Color.parseColor("#FF9800") else Color.WHITE)
            titleTv.paintFlags = titleTv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            infoTv.text = "${station.distanceLabel} • ${station.source.label}"
            infoTv.setTextColor(Color.parseColor("#58A6FF"))
            return
        }

        val noData = rep.hasNoData()
        val is1h = rep.isWithinOneHour()
        val summary = rep.getShortLiveSummary { degresVersDirection(it) }

        if (noData) {
            titleTv.text = station.name
            titleTv.setTextColor(Color.parseColor("#FF5252"))
            titleTv.paintFlags = titleTv.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            infoTv.text = "${station.distanceLabel} • Hors ligne (>2h)"
            infoTv.setTextColor(Color.parseColor("#FF5252"))

            val offBox = TextView(this).apply {
                text = "HORS LIGNE"
                textSize = 9.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#FF5252"))
                gravity = Gravity.CENTER
                setPadding(18, 12, 18, 12)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2B1D20"))
                    setStroke(2, Color.parseColor("#6E2020"))
                    cornerRadius = 14f
                }
            }
            rightBadge.addView(offBox)
            return
        }

        if (is1h && !summary.isNullOrEmpty()) {
            titleTv.text = "${station.name} ($summary)"
            titleTv.setTextColor(if (isSelected) Color.parseColor("#FF9800") else Color.WHITE)
            titleTv.paintFlags = titleTv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            infoTv.text = "${station.distanceLabel} • Direct < 1h"
            infoTv.setTextColor(Color.parseColor("#54E2C6"))
        } else {
            titleTv.text = station.name
            titleTv.setTextColor(if (isSelected) Color.parseColor("#FF9800") else Color.WHITE)
            titleTv.paintFlags = titleTv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            infoTv.text = "${station.distanceLabel} • ${station.source.label}"
            infoTv.setTextColor(Color.parseColor("#58A6FF"))
        }

        val avg = rep.latestAvgKnt
        val gust = rep.latestGustKnt
        val dirDeg = rep.latestDirDeg

        if (avg != null) {
            val singleTile = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(20, 12, 20, 12)
                background = GradientDrawable().apply {
                    setColor(getWindguruColor(avg))
                    cornerRadius = 14f
                }
            }

            val ventTexte = if (gust != null && gust > avg) "$avg ($gust) knt" else "$avg knt"
            singleTile.addView(TextView(this).apply {
                text = ventTexte
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.BLACK)
                gravity = Gravity.CENTER
            })

            if (dirDeg != null) {
                singleTile.addView(WindArrowView(this, dirDeg, Color.BLACK).apply {
                    layoutParams = LinearLayout.LayoutParams(26, 26).apply { leftMargin = 10 }
                })
            }

            rightBadge.addView(singleTile)
        }
    }

    private fun ouvrirPageAnemometre(station: AnemometerStation) {
        stationActive = station
        dernierAnemometre = station
        backCallback.isEnabled = true
        backBtn.visibility = View.VISIBLE
        headerTitleView.text = "ANÉMO — ${station.name.uppercase()}"
        if (anemometerRepo.hasNoData(station.id)) {
            headerTitleView.setTextColor(Color.parseColor("#FF5252"))
            headerTitleView.paintFlags = headerTitleView.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            headerTitleView.setTextColor(Color.parseColor("#FF9800"))
            headerTitleView.paintFlags = headerTitleView.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        updateTabsVisual(3)
        buildLabelsColumn(isAnemometer = true)
        chargerAnemometre(station)
    }

    private fun chargerAnemometre(station: AnemometerStation) {
        if (spot.id == "choisir") return
        headerInfoView.text = "Chargement des relevés (${station.source.label})..."
        graphTitleView.text = "${station.shortName.uppercase()} : CHARGEMENT..."
        windGraphView.setData(emptyArray(), IntArray(0), IntArray(0))
        wgGridContainer.removeAllViews()
        tideChartView.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val report = anemometerRepo.fetchReport(station)
                if (stationActive?.id != station.id) return@launch

                val noData = report.hasNoData()
                val is1h = report.isWithinOneHour()
                val liveSummary = report.getShortLiveSummary { degresVersDirection(it) }

                if (noData) {
                    headerTitleView.text = "ANÉMO — ${station.name.uppercase()}"
                    headerTitleView.setTextColor(Color.parseColor("#FF5252"))
                    headerTitleView.paintFlags = headerTitleView.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG

                    btnAnemos.setTextColor(Color.parseColor("#FF5252"))
                    btnAnemos.paintFlags = btnAnemos.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                } else {
                    headerTitleView.setTextColor(Color.parseColor("#FF9800"))
                    headerTitleView.paintFlags = headerTitleView.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

                    btnAnemos.setTextColor(Color.BLACK)
                    btnAnemos.paintFlags = btnAnemos.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

                    if (is1h && !liveSummary.isNullOrEmpty()) {
                        headerTitleView.text = "ANÉMO — ${station.name.uppercase()} ($liveSummary)"
                    } else {
                        headerTitleView.text = "ANÉMO — ${station.name.uppercase()}"
                    }
                }

                val fmtHeure = SimpleDateFormat("HH:mm", Locale.FRANCE).apply {
                    timeZone = TimeZone.getTimeZone("Europe/Paris")
                }
                val heureObs = report.latestTimestampMs?.let { fmtHeure.format(Date(it)) } ?: "N/A"
                val ventLive = report.latestAvgKnt?.toString() ?: "-"
                val rafLive = report.latestGustKnt?.toString() ?: ventLive
                val dirLive = report.latestDirDeg?.let { "${degresVersDirection(it)} ($it°)" } ?: "VRB"

                headerInfoView.text = buildString {
                    if (report.latestAvgKnt != null) {
                        append("${station.source.label} (${station.distanceLabel})  |  Direct $heureObs : $ventLive/$rafLive knt $dirLive")
                    } else {
                        append("${station.source.label} (${station.distanceLabel})  |  Pas de relevé récent (< 2h)")
                    }
                    if (!report.statusMessage.isNullOrBlank()) {
                        append("\n⚠ ${report.statusMessage}")
                    }
                }

                val slots = report.slots
                if (slots.isEmpty()) {
                    graphTitleView.text = "${station.shortName.uppercase()} : PAS DE DONNÉES DEPUIS > 2H"
                    return@launch
                }

                val screenWidth = resources.displayMetrics.widthPixels
                graphScroll.disableHorizontalScroll = true
                graphScroll.scrollTo(0, 0)
                windGraphView.layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    640
                )
                windGraphView.setPreferredWidth(screenWidth)

                val timestamps = LongArray(slots.size) { i -> slots[i].timestampMs }
                val dayLabels = Array(slots.size) { i -> slots[i].dayLabel }

                windGraphView.setData(
                    Array(slots.size) { i -> slots[i].timeLabel },
                    IntArray(slots.size) { i -> slots[i].windAvgKnt },
                    IntArray(slots.size) { i -> slots[i].windGustKnt ?: slots[i].windAvgKnt },
                    IntArray(slots.size) { i -> slots[i].windMinKnt ?: slots[i].windAvgKnt },
                    d = IntArray(slots.size) { i -> slots[i].windDirDeg ?: -1 },
                    anemometerMode = true,
                    timestamps = timestamps,
                    dayLabels = dayLabels
                )
                graphTitleView.text = "RELEVÉS ${station.shortName.uppercase()} (HISTORIQUE 48H) : VENT MOYEN, RAFALES & VENT MIN"
                hScroll.post { hScroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT) }

                wgGridContainer.removeAllViews()
                var dernierJour = ""
                for (slot in slots) {
                    val col = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(128, LinearLayout.LayoutParams.WRAP_CONTENT)
                    }

                    val nouveauJour = slot.dayLabel != dernierJour
                    if (nouveauJour) dernierJour = slot.dayLabel
                    val heurePile = slot.timeLabel.endsWith(":00")

                    col.addView(
                        cell(
                            if (nouveauJour) slot.dayLabel else "",
                            if (nouveauJour) Color.parseColor("#373E47") else Color.parseColor("#22272E"),
                            Color.parseColor("#FF9800"),
                            true,
                            50
                        )
                    )
                    col.addView(
                        cell(
                            slot.timeLabel,
                            if (heurePile) Color.parseColor("#30363D") else Color.parseColor("#22272E"),
                            if (heurePile) Color.WHITE else Color.parseColor("#ADBAC7"),
                            heurePile,
                            56
                        )
                    )

                    val minW = slot.windMinKnt
                    if (minW != null) {
                        col.addView(cell("$minW", getWindguruColor(minW), Color.BLACK, false, 60))
                    } else {
                        col.addView(cell("-", Color.parseColor("#22272E"), Color.parseColor("#636E7B"), false, 60))
                    }

                    col.addView(cell("${slot.windAvgKnt}", getWindguruColor(slot.windAvgKnt), Color.BLACK, true, 68))

                    val gust = slot.windGustKnt
                    if (gust != null) {
                        col.addView(cell("$gust", getWindguruColor(gust), Color.BLACK, true, 68))
                    } else {
                        col.addView(cell("-", Color.parseColor("#22272E"), Color.parseColor("#636E7B"), false, 68))
                    }

                    val dirBox = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(128, 78)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#22272E"))
                            setStroke(1, Color.parseColor("#181C20"))
                        }
                    }
                    val dirDeg = slot.windDirDeg
                    if (dirDeg != null) {
                        dirBox.addView(WindArrowView(this@MainActivity, dirDeg).apply {
                            layoutParams = LinearLayout.LayoutParams(38, 38)
                        })
                        dirBox.addView(TextView(this@MainActivity).apply {
                            text = "${degresVersDirection(dirDeg)} $dirDeg°"
                            textSize = 9.5f
                            setTextColor(Color.parseColor("#ADBAC7"))
                            gravity = Gravity.CENTER
                        })
                    } else {
                        dirBox.addView(TextView(this@MainActivity).apply {
                            text = "VRB"
                            textSize = 11f
                            setTextColor(Color.parseColor("#8B949E"))
                            gravity = Gravity.CENTER
                        })
                    }
                    col.addView(dirBox)

                    val temp = slot.tempC
                    col.addView(
                        cell(
                            if (temp != null) String.format(Locale.FRANCE, "%.1f°", temp) else "-",
                            Color.parseColor("#282E36"),
                            if (temp != null) Color.WHITE else Color.parseColor("#636E7B"),
                            false,
                            60
                        )
                    )

                    wgGridContainer.addView(col)
                }

                hScroll.post { hScroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT) }
            } catch (e: Exception) {
                if (stationActive?.id == station.id) {
                    headerInfoView.text = "Erreur station ${station.shortName} : ${e.message}"
                    graphTitleView.text = "${station.shortName.uppercase()} : ERREUR DE CHARGEMENT"
                }
            } finally {
                swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun chargerPrevisions() {
        if (spot.id == "choisir") return
        graphScroll.disableHorizontalScroll = false
        val currentModele = modeleActif
        val currentSpot = spot
        headerInfoView.text = "Chargement vent & vagues..."
        lifecycleScope.launch {
            try {
                val res = when (currentModele) {
                    0 -> api.getAromePi(currentSpot.lat, currentSpot.lon)
                    1 -> api.getAromeHd(currentSpot.lat, currentSpot.lon)
                    else -> api.getGfs(currentSpot.lat, currentSpot.lon)
                }
                if (stationActive != null || modeleActif != currentModele || spot.id != currentSpot.id) return@launch

                val series = if (currentModele == 0) res.minutely15 else res.hourly
                if (series == null) { headerInfoView.text = "Données indisponibles"; return@launch }

                val marineUrl = listOf("https", "://", "marine-api.", "open-meteo", ".com/v1/marine").joinToString("")
                val mHourly = try { api.getMarineWaves(marineUrl, currentSpot.lat, currentSpot.lon).hourly } catch (_: Exception) { null }
                if (stationActive != null || modeleActif != currentModele || spot.id != currentSpot.id) return@launch

                val infoRun = recupererHeureRun(currentModele)
                val maj = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date())
                val pasTexte = when (currentModele) { 0 -> "Pas : 15m"; 1 -> "Pas : 1h"; else -> "Pas : 3h" }
                headerInfoView.text = "Run : $infoRun  |  MàJ : $maj  |  $pasTexte"

                val margeMs = if (currentModele == 0) 15 * 60 * 1000L else 60 * 60 * 1000L
                val maintenantMs = System.currentTimeMillis() - margeMs
                val parserIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
                val formatJour = SimpleDateFormat("EEE dd", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }

                val pasIndice = if (currentModele == 2) 3 else 1
                val maxCol = when (currentModele) { 0 -> 96; 1 -> 48; else -> 112 }

                val joursArr = Array(maxCol) { "" }
                val heuresArr = Array(maxCol) { "" }
                val tempsArr = DoubleArray(maxCol)
                val pluiesArr = DoubleArray(maxCol)
                val ventsArr = IntArray(maxCol)
                val rafalesArr = IntArray(maxCol)
                val degresArr = IntArray(maxCol)
                val waveHArr = DoubleArray(maxCol) { -1.0 }
                val wavePArr = DoubleArray(maxCol) { -1.0 }

                val colTimestamps = LongArray(maxCol)

                var startIdx = 0
                while (startIdx < series.time.size) {
                    val dateCreneau = parserIso.parse(series.time[startIdx])
                    if (dateCreneau != null && dateCreneau.time >= maintenantMs) break
                    startIdx++
                }

                var count = 0
                var i = startIdx
                while (i < series.time.size && count < maxCol) {
                    val timeStr = series.time[i]
                    val dateCreneau = parserIso.parse(timeStr)
                    if (dateCreneau != null && dateCreneau.time >= maintenantMs) {
                        colTimestamps[count] = dateCreneau.time
                        joursArr[count] = formatJour.format(dateCreneau).replaceFirstChar { c -> c.uppercase() }
                        heuresArr[count] = timeStr.substringAfter("T")
                        tempsArr[count] = series.temperature2m[i]
                        pluiesArr[count] = series.precipitation[i]
                        ventsArr[count] = series.windSpeed10m[i].roundToInt()
                        rafalesArr[count] = series.windGusts10m[i].roundToInt()
                        degresArr[count] = series.windDirection10m[i]
                        if (mHourly != null) {
                            val hourKey = timeStr.substringBefore(":")
                            for (k in mHourly.time.indices) {
                                if (mHourly.time[k].startsWith(hourKey)) {
                                    waveHArr[count] = mHourly.waveHeight[k] ?: -1.0
                                    wavePArr[count] = mHourly.wavePeriod[k] ?: -1.0
                                    break
                                }
                            }
                        }
                        count++
                    }
                    i += pasIndice
                }

                val arrowFmt = SimpleDateFormat("EEE HH'h'", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
                fun majFleche(idx: Int) {
                    if (idx !in 0 until count) return
                    val lbl = arrowFmt.format(Date(colTimestamps[idx])) + " · " + ventsArr[idx] + " kt " + degresVersDirection(degresArr[idx])
                    spotMap.setWind(lbl, ventsArr[idx], degresArr[idx])
                }
                majFleche(0)

                val stepMs = if (count > 1) (colTimestamps[1] - colTimestamps[0]) else 3600_000L
                val maxForecastTimeMs = if (count > 0) colTimestamps[count - 1] + stepMs else Long.MAX_VALUE

                data class GraphSample(
                    val ts: Long,
                    val timeLabel: String,
                    val avgWind: Int,
                    val maxGust: Int,
                    val dirDeg: Int
                )

                val graphSamples = ArrayList<GraphSample>()
                var idxSample = 0
                while (idxSample < series.time.size) {
                    val timeStr = series.time[idxSample]
                    val dateCreneau = parserIso.parse(timeStr)
                    if (dateCreneau != null && dateCreneau.time >= maintenantMs && dateCreneau.time < maxForecastTimeMs) {
                        val ts = dateCreneau.time
                        val timeLbl = timeStr.substringAfter("T").substringBeforeLast(":") + "h"
                        val w = series.windSpeed10m[idxSample].roundToInt()
                        val g = series.windGusts10m[idxSample].roundToInt()
                        val d = series.windDirection10m[idxSample]
                        graphSamples.add(GraphSample(ts, timeLbl, w, g, d))
                    }
                    idxSample++
                }

                val dayFmtGroup = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }

                val grouped: Map<Long, List<GraphSample>> = if (currentModele == 2) {
                    graphSamples.groupBy { dayFmtGroup.format(Date(it.ts)) }.values.associateBy { it.first().ts }
                } else {
                    val bucketMs = if (currentModele == 0) 3600L * 1000L else 3L * 3600L * 1000L
                    graphSamples.groupBy { (it.ts / bucketMs) * bucketMs }
                }
                val sortedBuckets = grouped.keys.sorted()

                val graphLabels = ArrayList<String>()
                val graphVents = ArrayList<Int>()
                val graphRafs = ArrayList<Int>()
                val graphDirs = ArrayList<Int>()

                val dayFmtArome = SimpleDateFormat("EEE.", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
                val numFmtGfs = SimpleDateFormat("dd", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
                val hourFmt = SimpleDateFormat("HH'h'", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }

                val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Paris"))
                var lastDayOfYear = -1

                for (bTs in sortedBuckets) {
                    val group = grouped.getValue(bTs)
                    val avgW = if (currentModele == 2) {
                        group.map { it.avgWind }.maxOrNull() ?: 0
                    } else {
                        group.map { it.avgWind }.average().roundToInt()
                    }
                    val maxG = group.map { it.maxGust }.maxOrNull() ?: avgW
                    val meanDir = circularMeanDegrees(group.map { it.dirDeg })
                    val date = Date(bTs)

                    val lbl = if (currentModele == 2) {
                        val dName = dayFmtArome.format(date).replaceFirstChar { c -> c.uppercase() }
                        val dNum = numFmtGfs.format(date)
                        "$dName\n$dNum"
                    } else {
                        cal.time = date
                        val currentDayOfYear = cal.get(Calendar.DAY_OF_YEAR)
                        val hourStr = hourFmt.format(date)
                        val dayStr = dayFmtArome.format(date).replaceFirstChar { c -> c.uppercase() }

                        if (lastDayOfYear == -1 || currentDayOfYear != lastDayOfYear) {
                            "$hourStr\n$dayStr"
                        } else {
                            hourStr
                        }
                    }
                    cal.time = date
                    lastDayOfYear = cal.get(Calendar.DAY_OF_YEAR)

                    graphLabels.add(lbl)
                    graphVents.add(avgW)
                    graphRafs.add(maxG)
                    graphDirs.add(meanDir)
                }

                val prefW = if (currentModele == 1) {
                    max(resources.displayMetrics.widthPixels, graphLabels.size * 96)
                } else {
                    0
                }
                windGraphView.layoutParams = android.widget.FrameLayout.LayoutParams(
                    if (prefW > 0) prefW else android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    320
                )
                windGraphView.setPreferredWidth(prefW)
                windGraphView.setData(
                    graphLabels.toTypedArray(),
                    graphVents.toIntArray(),
                    graphRafs.toIntArray(),
                    d = graphDirs.toIntArray(),
                    anemometerMode = false,
                    customColW = if (currentModele == 1) 96f else 0f
                )

                windGraphView.onGraphTapListener = { touchX ->
                    val padLeft = 16f
                    val padRight = 16f
                    val chartW = windGraphView.width - padLeft - padRight
                    val numBuckets = sortedBuckets.size
                    if (chartW > 0f && count > 0 && numBuckets > 0) {
                        val colW = if (currentModele == 1) 96f else (chartW / numBuckets)
                        val clickedGraphIdx = ((touchX - padLeft) / colW).toInt().coerceIn(0, numBuckets - 1)
                        val targetTs = sortedBuckets[clickedGraphIdx]

                        var bestIdx = 0
                        var minDiff = Long.MAX_VALUE
                        for (i in 0 until count) {
                            val diff = kotlin.math.abs(colTimestamps[i] - targetTs)
                            if (diff < minDiff) {
                                minDiff = diff
                                bestIdx = i
                            }
                        }
                        hScroll.smoothScrollTo(bestIdx * 128, 0)
                        majFleche(bestIdx)
                    }
                }

                graphTitleView.text = when (currentModele) {
                    0 -> "AROME-PI (24H, MOYENNE 1H) : VENT MOYEN & RAFALES"
                    1 -> "AROME HD (48H, MOYENNE 3H) : VENT MOYEN & RAFALES"
                    else -> "GFS (14 JOURS) : TENDANCE MAX PAR JOUR"
                }

                // --- Marées ---
                if (count > 0) {
                    val minTimeMs = colTimestamps[0]
                    val totalDurationMs = maxForecastTimeMs - minTimeMs

                    val tideData = TideCalculator.computeTides(currentSpot.lat, currentSpot.lon, minTimeMs, totalDurationMs)
                    val totalWGrid = count * 128
                    tideChartView.layoutParams = LinearLayout.LayoutParams(totalWGrid, 360)
                    tideChartView.visibility = View.VISIBLE
                    tideChartView.setData(tideData.timestamps, tideData.heights, tideData.tideEvents, minTimeMs, maxForecastTimeMs)
                } else {
                    tideChartView.visibility = View.GONE
                }

                // --- Alertes : colonnes où une alerte active du spot est remplie (valeurs affichées) ---
                val spotAlerts = AlertStore(this@MainActivity).load().filter {
                    it.enabled && kotlin.math.abs(it.lat - currentSpot.lat) < 1e-4 && kotlin.math.abs(it.lon - currentSpot.lon) < 1e-4
                }
                val stepMin = when (currentModele) { 0 -> 15L; 1 -> 60L; else -> 180L }
                val colTimes = (0 until count).map { Instant.ofEpochMilli(colTimestamps[it]).atZone(paris).toLocalDateTime() }
                // Même prévision et mêmes critères que les notifications, déjà notifié ou non.
                val alertWindows = if (spotAlerts.isEmpty()) emptyList() else try {
                    val hours = fetchAlertHours(currentSpot.lat, currentSpot.lon)
                    val today = LocalDate.now(paris)
                    spotAlerts.flatMap { AlertChecker.findWindows(it, hours, today) }
                } catch (_: Exception) {
                    emptyList()
                }
                if (stationActive != null || modeleActif != currentModele || spot.id != currentSpot.id) return@launch
                val alertFlags = AlertChecker.windowFlags(alertWindows, colTimes, stepMin)
                hasAlertRow = spotAlerts.isNotEmpty()
                buildLabelsColumn(isAnemometer = false)

                wgGridContainer.removeAllViews()
                var dernierJour = ""
                for (idx in 0 until count) {
                    val col = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(128, LinearLayout.LayoutParams.WRAP_CONTENT)
                        isClickable = true
                        setOnClickListener {
                            hScroll.smoothScrollTo(idx * 128, 0)
                            majFleche(idx)
                        }
                    }
                    val nouveauJour = joursArr[idx] != dernierJour
                    if (nouveauJour) dernierJour = joursArr[idx]
                    val heurePile = heuresArr[idx].endsWith(":00")

                    col.addView(cell(if (nouveauJour) joursArr[idx] else "", if (nouveauJour) Color.parseColor("#373E47") else Color.parseColor("#22272E"), Color.parseColor("#FF9800"), true, 50))
                    col.addView(cell(heuresArr[idx], if (heurePile && currentModele == 0) Color.parseColor("#30363D") else Color.parseColor("#22272E"), if (heurePile) Color.WHITE else Color.parseColor("#ADBAC7"), heurePile, 56))
                    if (hasAlertRow) {
                        val alertCell = FrameLayout(this@MainActivity).apply {
                            layoutParams = LinearLayout.LayoutParams(128, ALERT_ROW_H)
                            setBackgroundColor(Color.parseColor("#1C2126"))
                        }
                        if (alertFlags[idx]) {
                            val debut = idx == 0 || !alertFlags[idx - 1]
                            val fin = idx == count - 1 || !alertFlags[idx + 1]
                            val r = 8f
                            alertCell.addView(View(this@MainActivity).apply {
                                background = GradientDrawable().apply {
                                    setColor(Color.parseColor("#E5534B"))
                                    cornerRadii = floatArrayOf(
                                        if (debut) r else 0f, if (debut) r else 0f, if (fin) r else 0f, if (fin) r else 0f,
                                        if (fin) r else 0f, if (fin) r else 0f, if (debut) r else 0f, if (debut) r else 0f
                                    )
                                }
                            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 16, Gravity.CENTER_VERTICAL).apply {
                                leftMargin = if (debut) 14 else 0
                                rightMargin = if (fin) 14 else 0
                            })
                        }
                        col.addView(alertCell)
                    }
                    col.addView(cell("${ventsArr[idx]}", getWindguruColor(ventsArr[idx]), Color.BLACK, true, 68))
                    col.addView(cell("${rafalesArr[idx]}", getWindguruColor(rafalesArr[idx]), Color.BLACK, true, 68))

                    val dirBox = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(128, 78)
                        background = GradientDrawable().apply { setColor(Color.parseColor("#22272E")); setStroke(1, Color.parseColor("#181C20")) }
                    }
                    dirBox.addView(WindArrowView(this@MainActivity, degresArr[idx]).apply { layoutParams = LinearLayout.LayoutParams(38, 38) })
                    dirBox.addView(TextView(this@MainActivity).apply { text = degresVersDirection(degresArr[idx]); textSize = 10f; setTextColor(Color.parseColor("#ADBAC7")); gravity = Gravity.CENTER })
                    col.addView(dirBox)

                    val hasW = waveHArr[idx] >= 0.0
                    col.addView(cell(if (hasW) String.format(Locale.FRANCE, "%.1f", waveHArr[idx]) else "-", if (hasW) getWaveColor(waveHArr[idx]) else Color.parseColor("#22272E"), if (hasW) Color.BLACK else Color.parseColor("#636E7B"), hasW, 64))

                    val hasP = wavePArr[idx] >= 0.0
                    col.addView(cell(if (hasP) "${wavePArr[idx].roundToInt()}s" else "-", Color.parseColor("#252B33"), if (hasP && wavePArr[idx] >= 10.0) Color.parseColor("#58A6FF") else Color.parseColor("#CDD9E5"), hasP && wavePArr[idx] >= 10.0, 60))

                    col.addView(cell(String.format(Locale.FRANCE, "%.1f°", tempsArr[idx]), Color.parseColor("#282E36"), Color.WHITE, false, 60))

                    val hasPluie = pluiesArr[idx] > 0.0
                    col.addView(cell(if (hasPluie) String.format(Locale.FRANCE, "%.1f", pluiesArr[idx]) else "-", if (hasPluie) Color.parseColor("#1F6FEB") else Color.parseColor("#22272E"), if (hasPluie) Color.WHITE else Color.parseColor("#636E7B"), hasPluie, 60))

                    wgGridContainer.addView(col)
                }

                // Créneau à encadrer (notification ou rappel) : colonnes [début, fin[
                val slot = focusSlot
                val first = if (slot == null) -1 else colTimes.indexOfFirst { !it.isBefore(slot.first) && it.isBefore(slot.second) }
                if (slot != null && first >= 0) {
                    val last = colTimes.indexOfLast { !it.isBefore(slot.first) && it.isBefore(slot.second) }
                    focusOverlay.layoutParams = FrameLayout.LayoutParams((last - first + 1) * 128, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                        leftMargin = first * 128
                    }
                    focusOverlay.visibility = View.VISIBLE
                    majFleche(first)
                    hScroll.post { hScroll.scrollTo(max(0, (first - 1) * 128), 0) }
                } else {
                    focusOverlay.visibility = View.GONE
                    hScroll.post { hScroll.scrollTo(0, 0) }
                }
            } catch (e: Exception) {
                if (stationActive == null && modeleActif == currentModele && spot.id == currentSpot.id) {
                    headerInfoView.text = "Erreur réseau : ${e.message}"
                }
            } finally {
                swipeRefresh.isRefreshing = false
            }
        }
    }

    // ------------------------------------------------------------------
    // v1.2 : menu Options, favoris, carte
    // ------------------------------------------------------------------

    private fun choisirLieu(s: Spot, modele: Int = modeleActif, focus: Pair<LocalDateTime, LocalDateTime>? = null) {
        spot = s
        favStore.setActive(s.id)
        stationsProches = emptyList()
        stationActive = null
        dernierAnemometre = null
        tabsBar.visibility = View.VISIBLE
        graphBox.visibility = View.VISIBLE
        wgWrapper.visibility = View.VISIBLE
        headerTitleView.text = s.name.uppercase()
        focusSlot = focus
        selectionnerModele(modele, keepFocus = focus != null)

        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val liste = stationFinder.find(s)
                stationsProches = liste
                liste.take(10).map { st ->
                    async { runCatching { anemometerRepo.fetchReport(st) } }
                }.awaitAll()
            }
        }
    }

    private fun supprimerFavori(s: Spot) {
        favorites.removeAll { it.id == s.id }
        if (favorites.isEmpty()) favorites.add(FavoritesStore.DEFAULT)
        favStore.save(favorites)
        if (s.id == spot.id) choisirLieu(favorites.first())
    }

    private fun ajouterFavori(nom: String, lat: Double, lon: Double) {
        val s = Spot("u${System.currentTimeMillis()}", nom, lat, lon)
        favorites.add(s)
        favStore.save(favorites)
        choisirLieu(s)
        Toast.makeText(this, "★ « $nom » ajouté aux favoris", Toast.LENGTH_SHORT).show()
    }

    private fun ouvrirCarte() {
        MapPicker(
            activity = this,
            favorites = favorites.toList(),
            startLat = spot.lat,
            startLon = spot.lon,
            geocode = { q -> rechercherLieu(q) },
            onAdd = { nom, lat, lon -> ajouterFavori(nom, lat, lon) }
        ).show()
    }

    private suspend fun rechercherLieu(q: String): List<GeoResult> {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
            URLEncoder.encode(q, "UTF-8") + "&count=6&language=fr&format=json"
        val resp = api.getRawText(url)
        if (!resp.isSuccessful) return emptyList()
        val arr = JsonParser().parse(resp.body()?.string().orEmpty())
            .asJsonObject.getAsJsonArray("results") ?: return emptyList()
        val out = ArrayList<GeoResult>()
        for (el in arr) {
            val o = el.asJsonObject
            val name = o.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
            val lat = o.get("latitude")?.takeIf { it.isJsonPrimitive }?.asDouble ?: continue
            val lon = o.get("longitude")?.takeIf { it.isJsonPrimitive }?.asDouble ?: continue
            val zone = o.get("admin1")?.takeIf { it.isJsonPrimitive }?.asString
                ?: o.get("country")?.takeIf { it.isJsonPrimitive }?.asString
            out.add(GeoResult(if (zone != null) "$name ($zone)" else name, name, lat, lon))
        }
        return out
    }

    private fun ouvrirOptions() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181C20"))
            setPadding(28, 28, 28, 20)
        }
        box.addView(TextView(this).apply {
            text = "OPTIONS"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF9800"))
        })
        box.addView(TextView(this).apply {
            text = "★ Mes lieux favoris — touchez un lieu pour voir ses prévisions et ses balises proches"
            textSize = 11.5f
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(0, 6, 0, 18)
        })

        var dialog: AlertDialog? = null

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun rebuild() {
            list.removeAllViews()
            for (f in favorites.toList()) {
                val actif = f.id == spot.id
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 12 }
                    background = GradientDrawable().apply {
                        setColor(if (actif) Color.parseColor("#2D333B") else Color.parseColor("#22272E"))
                        setStroke(
                            if (actif) 3 else 1,
                            if (actif) Color.parseColor("#FF9800") else Color.parseColor("#373E47")
                        )
                        cornerRadius = 16f
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialog?.dismiss()
                        choisirLieu(f)
                    }
                }
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(this).apply {
                    text = f.name
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (actif) Color.parseColor("#FF9800") else Color.WHITE)
                })
                col.addView(TextView(this).apply {
                    text = String.format(Locale.US, "%.4f, %.4f", f.lat, f.lon) + if (actif) "  •  affiché" else ""
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#8B949E"))
                    setPadding(0, 4, 0, 0)
                })
                card.addView(col)
                card.addView(TextView(this).apply {
                    text = "✕"
                    textSize = 17f
                    setTextColor(Color.parseColor("#8B949E"))
                    setPadding(28, 8, 8, 8)
                    setOnClickListener {
                        supprimerFavori(f)
                        rebuild()
                    }
                })
                list.addView(card)
            }
        }
        rebuild()
        scroll.addView(list)
        box.addView(scroll)

        box.addView(Button(this).apply {
            text = "🔔 Mes alertes vent"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.parseColor("#CDD9E5"))
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke(1, Color.parseColor("#FF9800"))
                cornerRadius = 12f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
            setOnClickListener {
                dialog?.dismiss()
                AlertsScreen(this@MainActivity, favorites.toList()).show()
            }
        })
        box.addView(Button(this).apply {
            text = "＋ Choisir un lieu sur la carte"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF9800"))
                cornerRadius = 12f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
            setOnClickListener {
                dialog?.dismiss()
                ouvrirCarte()
            }
        })
        box.addView(Button(this).apply {
            text = "Fermer"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.parseColor("#CDD9E5"))
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D333B"))
                setStroke(1, Color.parseColor("#444C56"))
                cornerRadius = 12f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
            setOnClickListener { dialog?.dismiss() }
        })

        dialog = AlertDialog.Builder(this).setView(box).create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(Color.parseColor("#181C20"))
            cornerRadius = 24f
        })
    }

    private fun cell(txt: String, bg: Int, fg: Int, bold: Boolean, h: Int): TextView = TextView(this).apply {
        text = txt
        textSize = 12f
        setTextColor(fg)
        setTypeface(null, if (bold) Typeface.BOLD else Typeface.NORMAL)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h)
        background = GradientDrawable().apply { setColor(bg); setStroke(1, Color.parseColor("#181C20")) }
    }

    private suspend fun recupererHeureRun(modele: Int): String = try {
        val meta = when (modele) { 0 -> api.getMetaAromePi(); 1 -> api.getMetaAromeHd(); else -> api.getMetaGfs() }
        val dateRun = Date(meta.lastRunInitTime * 1000L)
        val fLoc = SimpleDateFormat("HH'h'mm", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
        val fUtc = SimpleDateFormat("HH'Z'", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("UTC") }
        "${fLoc.format(dateRun)} (${fUtc.format(dateRun)})"
    } catch (_: Exception) { "N/A" }

    private fun degresVersDirection(degres: Int): String {
        val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO")
        val norm = ((degres % 360) + 360) % 360
        return dirs[(norm / 22.5).roundToInt() % 16]
    }

    private fun circularMeanDegrees(angles: List<Int>): Int {
        if (angles.isEmpty()) return 0
        var sinSum = 0.0
        var cosSum = 0.0
        for (deg in angles) {
            val rad = Math.toRadians(deg.toDouble())
            sinSum += sin(rad)
            cosSum += cos(rad)
        }
        var avgDeg = Math.toDegrees(atan2(sinSum, cosSum)).roundToInt()
        if (avgDeg < 0) avgDeg += 360
        return avgDeg % 360
    }
}

fun getWindguruColor(knt: Int): Int {
    val paliers = intArrayOf(0, 5, 10, 13, 16, 19, 22, 26, 30, 35, 45)
    val couleurs = intArrayOf(
        Color.parseColor("#FFFFFF"), Color.parseColor("#FFFFFF"), Color.parseColor("#92D5FF"),
        Color.parseColor("#54E2C6"), Color.parseColor("#73EB54"), Color.parseColor("#D4F52C"),
        Color.parseColor("#FFEB00"), Color.parseColor("#FF9900"), Color.parseColor("#FF2600"),
        Color.parseColor("#F50087"), Color.parseColor("#9E00FF")
    )
    if (knt <= paliers.first()) return couleurs.first()
    if (knt >= paliers.last()) return couleurs.last()
    for (i in 0 until paliers.size - 1) {
        if (knt >= paliers[i] && knt <= paliers[i + 1]) {
            val ratio = (knt - paliers[i]).toFloat() / (paliers[i + 1] - paliers[i]).toFloat()
            return ColorUtils.blendARGB(couleurs[i], couleurs[i + 1], ratio)
        }
    }
    return couleurs.first()
}

fun getWaveColor(metres: Double): Int {
    val paliers = doubleArrayOf(0.0, 0.3, 0.7, 1.1, 1.6, 2.2, 2.8, 3.5, 4.5)
    val couleurs = intArrayOf(
        Color.parseColor("#FFFFFF"), Color.parseColor("#E3F3FF"), Color.parseColor("#8CCBFF"),
        Color.parseColor("#4CE0C2"), Color.parseColor("#6CE858"), Color.parseColor("#FFEB00"),
        Color.parseColor("#FF9900"), Color.parseColor("#FF2600"), Color.parseColor("#F50087")
    )
    if (metres <= paliers.first()) return couleurs.first()
    if (metres >= paliers.last()) return couleurs.last()
    for (i in 0 until paliers.size - 1) {
        if (metres >= paliers[i] && metres <= paliers[i + 1]) {
            val ratio = ((metres - paliers[i]) / (paliers[i + 1] - paliers[i])).toFloat()
            return ColorUtils.blendARGB(couleurs[i], couleurs[i + 1], ratio)
        }
    }
    return couleurs.first()
}

class WindArrowView @JvmOverloads constructor(
    context: Context,
    private val degres: Int,
    arrowColor: Int = Color.parseColor("#CDD9E5")
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = arrowColor; style = Paint.Style.FILL }
    private val path = Path()
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f; val r = width * 0.38f
        canvas.save(); canvas.rotate((degres + 180).toFloat(), cx, cy)
        path.reset(); path.moveTo(cx, cy - r); path.lineTo(cx + r * 0.65f, cy + r); path.lineTo(cx, cy + r * 0.45f); path.lineTo(cx - r * 0.65f, cy + r); path.close()
        canvas.drawPath(path, paint); canvas.restore()
    }
}

class WindChartView(context: Context) : View(context) {
    private var labels = arrayOf("")
    private var vents = IntArray(0)
    private var rafales = IntArray(0)
    private var mins: IntArray? = null
    private var dirs: IntArray? = null
    private var timestamps: LongArray? = null
    private var dayLabels: Array<String>? = null
    private var isAnemometerMode = false
    private var fixedColW = 0f

    private var preferredWidth = 0

    // Time window bounds for anemometer mode
    private var tStartMs: Long = 0L
    private var tEndMs: Long = 0L
    private var tMinMs: Long = 0L
    private var tMaxMs: Long = 0L
    private var minVisibleMs: Long = 30L * 60L * 1000L // 30 minutes minimum zoom
    private var maxVisibleMs: Long = 48L * 3600L * 1000L // 48 hours maximum zoom

    // Primitive FloatArray buffers to eliminate allocation in onDraw
    private var xArr = FloatArray(0)
    private var yVArr = FloatArray(0)
    private var yGArr = FloatArray(0)
    private var yMArr = FloatArray(0)

    // Reusable Path instances
    private val fillPath = Path()
    private val gustFillPath = Path()
    private val segPath = Path()
    private val gSegPath = Path()
    private val minSegPath = Path()

    // Inertia Fling & Velocity state
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null
    private var lastFlingX = 0

    private val scrollerRunnable = object : Runnable {
        override fun run() {
            if (scroller.computeScrollOffset()) {
                val currX = scroller.currX
                val dx = (currX - lastFlingX).toFloat()
                lastFlingX = currX

                val padLeft = 56f
                val padRight = 24f
                val chartW = (width - padLeft - padRight).coerceAtLeast(1f)
                val currentDuration = tMaxMs - tMinMs
                if (currentDuration > 0 && chartW > 0) {
                    val dt = (-dx / chartW * currentDuration).toLong()

                    var newMin = tMinMs + dt
                    var newMax = tMaxMs + dt

                    if (newMin < tStartMs) {
                        newMin = tStartMs
                        newMax = newMin + currentDuration
                    }
                    if (newMax > tEndMs) {
                        newMax = tEndMs
                        newMin = newMax - currentDuration
                    }

                    tMinMs = newMin.coerceIn(tStartMs, tEndMs)
                    tMaxMs = newMax.coerceIn(tStartMs, tEndMs)
                    invalidate()
                    postOnAnimation(this)
                }
            }
        }
    }

    // Touch gesture state
    private var isScaling = false
    private var isHorizontalDrag = false
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var touchStartX = 0f
    private var touchStartY = 0f

    fun setPreferredWidth(w: Int) {
        preferredWidth = max(resources.displayMetrics.widthPixels, w)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = if (preferredWidth > 0) preferredWidth else MeasureSpec.getSize(widthMeasureSpec)
        val h = if (isAnemometerMode) 640 else 320
        setMeasuredDimension(w, h)
    }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            if (!isAnemometerMode) return false
            isScaling = true
            disallowParentIntercept(true)
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (!isAnemometerMode) return false
            val factor = detector.scaleFactor
            if (factor == 1.0f || factor.isNaN()) return true

            val focusX = detector.focusX
            val padLeft = 56f
            val padRight = 24f
            val chartW = (width - padLeft - padRight).coerceAtLeast(1f)

            val currentDuration = max(1L, tMaxMs - tMinMs)
            val focusRatio = ((focusX - padLeft) / chartW).coerceIn(0f, 1f)
            val tFocus = tMinMs + (focusRatio * currentDuration).toLong()

            val newDuration = (currentDuration / factor).toLong().coerceIn(minVisibleMs, maxVisibleMs)

            var newMin = tFocus - (focusRatio * newDuration).toLong()
            var newMax = newMin + newDuration

            if (newMin < tStartMs) {
                newMin = tStartMs
                newMax = (newMin + newDuration).coerceAtMost(tEndMs)
            }
            if (newMax > tEndMs) {
                newMax = tEndMs
                newMin = (newMax - newDuration).coerceAtLeast(tStartMs)
            }

            tMinMs = newMin
            tMaxMs = newMax
            invalidate()
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            isScaling = false
        }
    })

    var onGraphTapListener: ((Float) -> Unit)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isAnemometerMode) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> return true
                MotionEvent.ACTION_UP -> {
                    onGraphTapListener?.invoke(event.x)
                    performClick()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        scaleDetector.onTouchEvent(event)

        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                removeCallbacks(scrollerRunnable)

                lastTouchX = event.x
                lastTouchY = event.y
                touchStartX = event.x
                touchStartY = event.y
                isHorizontalDrag = false
                isScaling = false
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isScaling = true
                disallowParentIntercept(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                lastTouchX = event.x
                lastTouchY = event.y

                val totalDx = kotlin.math.abs(event.x - touchStartX)
                val totalDy = kotlin.math.abs(event.y - touchStartY)

                if (!isHorizontalDrag && !isScaling) {
                    if (totalDx > 15f && totalDx > totalDy) {
                        isHorizontalDrag = true
                        disallowParentIntercept(true)
                    } else if (totalDy > 15f && totalDy > totalDx) {
                        disallowParentIntercept(false)
                        return false
                    }
                }

                if (isScaling) {
                    disallowParentIntercept(true)
                } else if (isHorizontalDrag && event.pointerCount == 1) {
                    disallowParentIntercept(true)
                    val padLeft = 56f
                    val padRight = 24f
                    val chartW = (width - padLeft - padRight).coerceAtLeast(1f)
                    val currentDuration = tMaxMs - tMinMs
                    if (currentDuration > 0 && chartW > 0) {
                        val dt = (-dx / chartW * currentDuration).toLong()

                        var newMin = tMinMs + dt
                        var newMax = tMaxMs + dt

                        if (newMin < tStartMs) {
                            newMin = tStartMs
                            newMax = newMin + currentDuration
                        }
                        if (newMax > tEndMs) {
                            newMax = tEndMs
                            newMin = newMax - currentDuration
                        }

                        tMinMs = newMin.coerceIn(tStartMs, tEndMs)
                        tMaxMs = newMax.coerceIn(tStartMs, tEndMs)
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                disallowParentIntercept(false)
                if (event.action == MotionEvent.ACTION_UP) {
                    if (isHorizontalDrag && !isScaling) {
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        if (kotlin.math.abs(vx) > 300f) {
                            lastFlingX = 0
                            scroller.fling(0, 0, vx.toInt(), 0, -20000, 20000, 0, 0)
                            postOnAnimation(scrollerRunnable)
                        }
                    } else if (!isHorizontalDrag && !isScaling) {
                        performClick()
                    }
                }
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
        }
        return true
    }

    private fun disallowParentIntercept(disallow: Boolean) {
        var p = parent
        while (p != null) {
            if (p is SwipeRefreshLayout) p.isEnabled = !disallow
            p.requestDisallowInterceptTouchEvent(disallow)
            p = p.parent
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private val arrowPath = Path()
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun drawWindArrow(canvas: Canvas, cx: Float, cy: Float, radius: Float, degres: Int, color: Int) {
        if (degres !in 0..360) return
        canvas.save()
        canvas.rotate((degres + 180).toFloat(), cx, cy)
        arrowPath.reset()
        arrowPath.moveTo(cx, cy - radius)
        arrowPath.lineTo(cx + radius * 0.65f, cy + radius)
        arrowPath.lineTo(cx, cy + radius * 0.45f)
        arrowPath.lineTo(cx - radius * 0.65f, cy + radius)
        arrowPath.close()
        arrowPaint.color = color
        canvas.drawPath(arrowPath, arrowPaint)
        canvas.restore()
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gustLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 4f; style = Paint.Style.STROKE }
    private val gustDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#373E47"); strokeWidth = 2f }
    private val dayGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); strokeWidth = 2.5f; pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 10f), 0f) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 25f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val barTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 24f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ADBAC7"); textSize = 23f; textAlign = Paint.Align.CENTER }
    private val dayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = 22f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

    private val yAxisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = 20f; textAlign = Paint.Align.RIGHT }
    private val yAxisPanelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.parseColor("#22272E") }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gustFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val avgLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#54E2C6"); strokeWidth = 5.5f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val gustCurveLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); strokeWidth = 5.5f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val minLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); strokeWidth = 3.5f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }

    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2D333B"); style = Paint.Style.FILL }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ADBAC7"); textSize = 21f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

    fun setData(
        l: Array<String>,
        v: IntArray,
        r: IntArray,
        m: IntArray? = null,
        d: IntArray? = null,
        anemometerMode: Boolean = false,
        customColW: Float = 0f,
        timestamps: LongArray? = null,
        dayLabels: Array<String>? = null
    ) {
        labels = l
        vents = v
        rafales = r
        mins = m
        dirs = d
        isAnemometerMode = anemometerMode
        fixedColW = customColW
        this.timestamps = timestamps
        this.dayLabels = dayLabels

        if (fixedColW > 0f && !anemometerMode) {
            preferredWidth = max(resources.displayMetrics.widthPixels, (32f + fixedColW * v.size).toInt())
            requestLayout()
        } else if (anemometerMode) {
            preferredWidth = resources.displayMetrics.widthPixels
            requestLayout()
        }

        if (anemometerMode && timestamps != null && timestamps.isNotEmpty()) {
            tStartMs = timestamps.first()
            tEndMs = timestamps.last()
            val totalSpanMs = max(1L, tEndMs - tStartMs)

            val defaultVisibleMs = 4L * 3600L * 1000L // 4 hours at opening
            maxVisibleMs = max(defaultVisibleMs, totalSpanMs)
            minVisibleMs = 30L * 60L * 1000L // 30 minutes minimum zoom
            val initialVisibleMs = min(defaultVisibleMs, totalSpanMs)

            // Show latest data at right end
            tMaxMs = tEndMs
            tMinMs = max(tStartMs, tMaxMs - initialVisibleMs)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (vents.isEmpty()) return

        if (isAnemometerMode) {
            onDrawAnemometerMode(canvas)
        } else {
            onDrawForecastMode(canvas)
        }
    }

    private fun onDrawForecastMode(canvas: Canvas) {
        val padLeft = 16f; val padRight = 16f; val padTop = 48f; val padBottom = 92f
        val chartW = width - padLeft - padRight; val chartH = height - padTop - padBottom
        var maxRafale = 0
        for (r in rafales) { if (r > maxRafale) maxRafale = r }
        val maxVal = max(25, (maxRafale * 1.15).roundToInt()).toFloat()
        for (seuil in floatArrayOf(10f, 20f)) {
            if (seuil < maxVal) {
                val y = padTop + chartH * (1f - seuil / maxVal)
                canvas.drawLine(padLeft, y, width - padRight, y, gridPaint)
            }
        }
        val colW = if (fixedColW > 0f) fixedColW else (chartW / vents.size)
        val barW = min(colW * 0.50f, 110f)

        for (idx in vents.indices) {
            val centerX = padLeft + colW * idx + colW / 2f
            val v = vents[idx]
            val barH = (v / maxVal) * chartH; val barBottom = padTop + chartH
            barPaint.color = getWindguruColor(v)
            canvas.drawRoundRect(centerX - barW / 2f, barBottom - barH, centerX + barW / 2f, barBottom, 8f, 8f, barPaint)
            canvas.drawText("$v", centerX, barBottom - 10f, barTextPaint)
            val lbl = labels[idx]
            val parts = lbl.split("\n")
            canvas.drawText(parts[0], centerX, height - 34f, subTextPaint)
            if (parts.size > 1) {
                canvas.drawText(parts[1], centerX, height - 12f, subTextPaint)
            }

            dirs?.getOrNull(idx)?.let { deg ->
                if (deg in 0..360) {
                    val arrowY = height - 64f
                    drawWindArrow(canvas, centerX, arrowY, 10f, deg, getWindguruColor(v))
                }
            }
        }

        for (idx in 0 until vents.size - 1) {
            val centerX1 = padLeft + colW * idx + colW / 2f
            val gustY1 = padTop + chartH - (rafales[idx] / maxVal) * chartH
            val centerX2 = padLeft + colW * (idx + 1) + colW / 2f
            val gustY2 = padTop + chartH - (rafales[idx + 1] / maxVal) * chartH
            val avgG = (rafales[idx] + rafales[idx + 1]) / 2
            gustLinePaint.color = getWindguruColor(avgG)
            canvas.drawLine(centerX1, gustY1, centerX2, gustY2, gustLinePaint)
        }

        for (idx in vents.indices) {
            val centerX = padLeft + colW * idx + colW / 2f
            val r = rafales[idx]
            val gustY = padTop + chartH - (rafales[idx] / maxVal) * chartH
            val rColor = getWindguruColor(r)
            gustDotPaint.color = rColor
            textPaint.color = rColor
            canvas.drawCircle(centerX, gustY, 7f, gustDotPaint)
            canvas.drawText("$r", centerX, gustY - 14f, textPaint)
        }
    }

    private fun onDrawAnemometerMode(canvas: Canvas) {
        val padLeft = 52f
        val padRight = 24f
        val padTop = 48f
        val padBottom = 80f
        val chartW = width - padLeft - padRight
        val chartH = height - padTop - padBottom
        val bottomY = padTop + chartH

        val ts = timestamps
        val n = vents.size
        if (n < 2 || ts == null || ts.size != n) return

        if (xArr.size != n) {
            xArr = FloatArray(n)
            yVArr = FloatArray(n)
            yGArr = FloatArray(n)
            yMArr = FloatArray(n)
        }

        var maxRafale = 0
        for (i in 0 until n) {
            val r = rafales[i]
            if (r > maxRafale) maxRafale = r
        }
        val maxVal = max(25f, maxRafale * 1.25f)

        // Draw horizontal grid lines across chart plot area
        for (s in floatArrayOf(10f, 20f, 30f, 40f, 50f, 60f)) {
            if (s < maxVal) {
                val y = padTop + chartH * (1f - s / maxVal)
                canvas.drawLine(padLeft, y, width - padRight, y, gridPaint)
            }
        }

        val currentDuration = max(1L, tMaxMs - tMinMs)
        val doubleDur = currentDuration.toDouble()
        val doubleMin = tMinMs.toDouble()

        for (i in 0 until n) {
            val t = ts[i]
            xArr[i] = (padLeft + ((t.toDouble() - doubleMin) / doubleDur) * chartW).toFloat()
            yVArr[i] = padTop + chartH * (1f - vents[i].toFloat() / maxVal)
            yGArr[i] = padTop + chartH * (1f - rafales[i].toFloat() / maxVal)
            val m = mins?.getOrNull(i)
            yMArr[i] = if (m != null) padTop + chartH * (1f - m.toFloat() / maxVal) else yVArr[i]
        }

        var startIdx = 0
        while (startIdx < n - 1 && xArr[startIdx + 1] < padLeft - 60f) {
            startIdx++
        }
        var endIdx = n - 1
        while (endIdx > 0 && xArr[endIdx - 1] > width - padRight + 60f) {
            endIdx--
        }

        if (startIdx >= endIdx) return

        val smoothness = 0.18f
        fun getCPX(p0x: Float, p1x: Float, p2x: Float): Float = p1x + (p2x - p0x) * smoothness
        fun getCPY(p0y: Float, p1y: Float, p2y: Float): Float = p1y + (p2y - p0y) * smoothness
        fun getCP2X(p1x: Float, p2x: Float, p3x: Float): Float = p2x - (p3x - p1x) * smoothness
        fun getCP2Y(p1y: Float, p2y: Float, p3y: Float): Float = p2y - (p3y - p1y) * smoothness

        // Clip plot area for curves
        canvas.save()
        canvas.clipRect(padLeft, padTop - 15f, width - padRight, bottomY)

        for (idx in startIdx until endIdx) {
            val p1x = xArr[idx]; val p1y = yVArr[idx]
            val p2x = xArr[idx + 1]; val p2y = yVArr[idx + 1]

            val p0x = if (idx > 0) xArr[idx - 1] else p1x
            val p0y = if (idx > 0) yVArr[idx - 1] else p1y
            val p3x = if (idx + 2 < n) xArr[idx + 2] else p2x
            val p3y = if (idx + 2 < n) yVArr[idx + 2] else p2y

            val cp1x = getCPX(p0x, p1x, p2x); val cp1y = getCPY(p0y, p1y, p2y)
            val cp2x = getCP2X(p1x, p2x, p3x); val cp2y = getCP2Y(p1y, p2y, p3y)

            val avgV = (vents[idx] + vents[idx + 1]) / 2
            val avgG = (rafales[idx] + rafales[idx + 1]) / 2
            val vColor = getWindguruColor(avgV)
            val gColor = getWindguruColor(avgG)

            // 1. Color gradient fill under Vent Moyen for this segment
            fillPath.reset()
            fillPath.moveTo(p1x, bottomY)
            fillPath.lineTo(p1x, p1y)
            fillPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y)
            fillPath.lineTo(p2x, bottomY)
            fillPath.close()

            val segGradient = android.graphics.LinearGradient(
                0f, padTop,
                0f, bottomY,
                ColorUtils.setAlphaComponent(vColor, 120),
                ColorUtils.setAlphaComponent(vColor, 5),
                android.graphics.Shader.TileMode.CLAMP
            )
            fillPaint.shader = segGradient
            canvas.drawPath(fillPath, fillPaint)
            fillPaint.shader = null

            // 2. Translucent fill between Vent Moyen and Rafales for this segment
            val p1Gy = yGArr[idx]
            val p2Gy = yGArr[idx + 1]
            val p0Gy = if (idx > 0) yGArr[idx - 1] else p1Gy
            val p3Gy = if (idx + 2 < n) yGArr[idx + 2] else p2Gy

            val cp1Gy = getCPY(p0Gy, p1Gy, p2Gy)
            val cp2Gy = getCP2Y(p1Gy, p2Gy, p3Gy)

            gustFillPath.reset()
            gustFillPath.moveTo(p1x, p1y)
            gustFillPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y)
            gustFillPath.lineTo(p2x, p2Gy)
            gustFillPath.cubicTo(cp2x, cp2Gy, cp1x, cp1Gy, p1x, p1Gy)
            gustFillPath.close()

            gustFillPaint.color = ColorUtils.setAlphaComponent(gColor, 55)
            canvas.drawPath(gustFillPath, gustFillPaint)

            // 3. Vent Min curve segment
            if (mins != null && mins!!.size == n) {
                val p1My = yMArr[idx]
                val p2My = yMArr[idx + 1]
                val p0My = if (idx > 0) yMArr[idx - 1] else p1My
                val p3My = if (idx + 2 < n) yMArr[idx + 2] else p2My

                val cp1My = getCPY(p0My, p1My, p2My)
                val cp2My = getCP2Y(p1My, p2My, p3My)

                minSegPath.reset()
                minSegPath.moveTo(p1x, p1My)
                minSegPath.cubicTo(cp1x, cp1My, cp2x, cp2My, p2x, p2My)
                canvas.drawPath(minSegPath, minLinePaint)
            }

            // 4. Vent Moyen curve segment (colored by Windguru scale)
            segPath.reset()
            segPath.moveTo(p1x, p1y)
            segPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y)
            avgLinePaint.color = vColor
            canvas.drawPath(segPath, avgLinePaint)

            // 5. Rafales curve segment (colored by Windguru scale)
            gSegPath.reset()
            gSegPath.moveTo(p1x, p1Gy)
            gSegPath.cubicTo(cp1x, cp1Gy, cp2x, cp2Gy, p2x, p2Gy)
            gustCurveLinePaint.color = gColor
            canvas.drawPath(gSegPath, gustCurveLinePaint)
        }

        // Step for values/labels
        val visibleDurationHours = (currentDuration / (3600L * 1000L)).toFloat()
        val labelStep = when {
            visibleDurationHours <= 2.5f -> 1
            visibleDurationHours <= 6f -> 2
            visibleDurationHours <= 12f -> 4
            visibleDurationHours <= 24f -> 8
            else -> 16
        }

        // Gust values & dots
        for (idx in startIdx..endIdx) {
            val gx = xArr[idx]; val gy = yGArr[idx]
            if (gx in padLeft..(width - padRight)) {
                if (idx % labelStep == 0 || idx == n - 1) {
                    val g = rafales[idx]
                    val color = getWindguruColor(g)
                    gustDotPaint.color = color
                    textPaint.color = color
                    canvas.drawCircle(gx, gy, 5f, gustDotPaint)
                    canvas.drawText("$g", gx, gy - 12f, textPaint)
                }
            }
        }

        // Highlight peak gust
        var peakIdx = -1
        var maxVisibleGust = -1
        for (idx in startIdx..endIdx) {
            val x = xArr[idx]
            if (x in padLeft..(width - padRight)) {
                if (rafales[idx] > maxVisibleGust) {
                    maxVisibleGust = rafales[idx]
                    peakIdx = idx
                }
            }
        }
        if (peakIdx >= 0) {
            val peakX = xArr[peakIdx]
            val peakY = yGArr[peakIdx]
            val maxColor = getWindguruColor(rafales[peakIdx])
            gustDotPaint.color = maxColor
            textPaint.color = maxColor
            canvas.drawCircle(peakX, peakY, 7.5f, gustDotPaint)
            canvas.drawText("${rafales[peakIdx]}", peakX, peakY - 14f, textPaint)
        }

        // Vertical day boundary lines
        val days = dayLabels
        if (days != null && days.size == n) {
            var lastDay = ""
            for (idx in startIdx..endIdx) {
                val dLbl = days[idx]
                if (dLbl != lastDay) {
                    if (lastDay.isNotEmpty()) {
                        val x = xArr[idx]
                        if (x in padLeft..(width - padRight)) {
                            canvas.drawLine(x, padTop, x, bottomY, dayGridPaint)
                        }
                    }
                    lastDay = dLbl
                }
            }
        }

        canvas.restore() // End plot clip

        // Draw fixed left Y-axis background panel and labels
        canvas.drawRect(0f, 0f, padLeft, height.toFloat(), yAxisPanelPaint)
        for (s in floatArrayOf(10f, 20f, 30f, 40f, 50f, 60f)) {
            if (s < maxVal) {
                val y = padTop + chartH * (1f - s / maxVal)
                canvas.drawText("${s.toInt()}", padLeft - 10f, y + 6f, yAxisTextPaint)
            }
        }

        // Draw X-axis time labels & direction arrows
        canvas.save()
        canvas.clipRect(padLeft, bottomY, width - padRight, height.toFloat())

        dirs?.let { dArray ->
            if (dArray.size == n) {
                var prevDay = ""
                for (idx in startIdx..endIdx) {
                    val ptX = xArr[idx]
                    if (ptX in (padLeft - 10f)..(width - padRight + 10f)) {
                        val dLbl = days?.getOrNull(idx).orEmpty()
                        val newDay = dLbl.isNotEmpty() && dLbl != prevDay
                        if (newDay) prevDay = dLbl

                        if (idx % labelStep == 0 || idx == n - 1 || newDay) {
                            val deg = dArray[idx]
                            val timeLabel = labels.getOrNull(idx).orEmpty()

                            if (deg in 0..360) {
                                val arrowColor = getWindguruColor(vents[idx])
                                drawWindArrow(canvas, ptX, bottomY + 22f, 9.5f, deg, arrowColor)
                            }
                            canvas.drawText(timeLabel, ptX, bottomY + 44f, subTextPaint)
                            if (newDay) {
                                canvas.drawText(dLbl, ptX, bottomY + 66f, dayTextPaint)
                            }
                        }
                    }
                }
            }
        }

        canvas.restore()

        // Draw Zoom Badge
        val hours = currentDuration / (3600L * 1000L)
        val minsVal = (currentDuration % (3600L * 1000L)) / (60L * 1000L)
        val durStr = if (minsVal == 0L) "${hours}h" else "${hours}h${minsVal}m"
        val badgeText = "$durStr visible"
        val badgeW = badgeTextPaint.measureText(badgeText) + 20f
        val badgeH = 32f
        val badgeRight = width - padRight
        val badgeLeft = badgeRight - badgeW
        val badgeTop = 10f
        val badgeBottom = badgeTop + badgeH

        canvas.drawRoundRect(RectF(badgeLeft, badgeTop, badgeRight, badgeBottom), 8f, 8f, badgePaint)
        canvas.drawText(badgeText, badgeLeft + 10f, badgeTop + 22f, badgeTextPaint)
    }
}

data class TideEvent(
    val isHigh: Boolean,
    val timeMs: Long,
    val heightM: Double,
    val coefficient: Int
)

data class TideData(
    val timestamps: LongArray,
    val heights: DoubleArray,
    val tideEvents: List<TideEvent>
)

object TideCalculator {
    fun computeTides(lat: Double, lon: Double, startMs: Long, durationMs: Long = 48L * 3600L * 1000L): TideData {
        val tidePeriodMs = 12L * 3600L * 1000L + 25L * 60L * 1000L
        val distToStMalo = Math.hypot(lat - 48.66, lon - (-2.03))
        val tidalAmplitude = max(0.5, 6.0 * exp(-distToStMalo * 2.0) + 1.5)
        val meanLevel = max(1.0, 5.0 + 3.0 * exp(-distToStMalo * 2.0))
        val phaseOffsetMs = (lon * 4.0 * 60L * 1000L).toLong()
        val baseHighMs = (startMs / tidePeriodMs) * tidePeriodMs + phaseOffsetMs

        val numSamples = max(300, (durationMs / (10L * 60L * 1000L)).toInt())
        val timestamps = LongArray(numSamples)
        val heights = DoubleArray(numSamples)
        val stepMs = durationMs.toDouble() / (numSamples - 1)

        for (i in 0 until numSamples) {
            val t = (startMs + i * stepMs).toLong()
            timestamps[i] = t
            val phase = (2.0 * Math.PI * (t - baseHighMs).toDouble()) / tidePeriodMs.toDouble()
            val h = meanLevel + tidalAmplitude * cos(phase) + 0.3 * tidalAmplitude * cos(2.0 * phase + 0.5)
            heights[i] = max(0.2, round(h * 100.0) / 100.0)
        }

        val events = ArrayList<TideEvent>()
        var t = baseHighMs - tidePeriodMs
        while (t < startMs + durationMs + tidePeriodMs) {
            val hTime = t
            val hHeight = round((meanLevel + tidalAmplitude + 0.3 * tidalAmplitude) * 10.0) / 10.0
            val dayCycle = (hTime / (24L * 3600L * 1000L)) % 14.7
            val coeff = (65 + 35 * cos(2.0 * Math.PI * dayCycle / 14.7)).roundToInt().coerceIn(35, 115)

            if (hTime >= startMs && hTime <= startMs + durationMs) {
                events.add(TideEvent(true, hTime, hHeight, coeff))
            }

            val lTime = hTime + tidePeriodMs / 2
            val lHeight = round(max(0.2, (meanLevel - tidalAmplitude + 0.2 * tidalAmplitude)) * 10.0) / 10.0
            if (lTime >= startMs && lTime <= startMs + durationMs) {
                events.add(TideEvent(false, lTime, lHeight, coeff))
            }

            t += tidePeriodMs
        }

        return TideData(timestamps, heights, events.sortedBy { it.timeMs })
    }
}

class TideChartView(context: Context) : View(context) {
    private var timestamps = LongArray(0)
    private var heights = DoubleArray(0)
    private var tideEvents: List<TideEvent> = emptyList()
    private var minTimeMs: Long = 0L
    private var maxTimeMs: Long = 0L

    private var parentScrollView: HorizontalScrollView? = null
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener {
        invalidate()
    }

    private val textSizePx = context.resources.displayMetrics.scaledDensity * 12f
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); strokeWidth = 4f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#373E47"); strokeWidth = 1f }
    private val nowLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); strokeWidth = 3f; pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 10f), 0f) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = textSizePx; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = textSizePx * 0.85f; textAlign = Paint.Align.LEFT }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DD1C2128"); style = Paint.Style.FILL }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachScrollListener()
    }

    override fun onDetachedFromWindow() {
        detachScrollListener()
        super.onDetachedFromWindow()
    }

    private fun attachScrollListener() {
        if (parentScrollView == null) {
            var p = parent
            while (p != null) {
                if (p is HorizontalScrollView) {
                    parentScrollView = p
                    p.viewTreeObserver?.addOnScrollChangedListener(scrollListener)
                    break
                }
                p = p.parent
            }
        }
    }

    private fun detachScrollListener() {
        parentScrollView?.viewTreeObserver?.removeOnScrollChangedListener(scrollListener)
        parentScrollView = null
    }

    fun setData(ts: LongArray, h: DoubleArray, events: List<TideEvent>, minTime: Long, maxTime: Long) {
        timestamps = ts
        heights = h
        tideEvents = events
        minTimeMs = minTime
        maxTimeMs = maxTime
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (heights.size < 2 || maxTimeMs <= minTimeMs) return

        attachScrollListener()

        val totalW = width.toFloat()
        val totalH = height.toFloat()
        val padTop = 45f
        val padBottom = 45f
        val chartH = totalH - padTop - padBottom

        val scrollX = parentScrollView?.scrollX?.toFloat() ?: 0f
        val labelX = scrollX + 12f

        var minH = heights[0]
        var maxH = heights[0]
        for (h in heights) {
            if (h < minH) minH = h
            if (h > maxH) maxH = h
        }
        val minVal = floor(minH).toFloat()
        val maxVal = ceil(maxH + 0.5f).toFloat()
        val range = max(1f, maxVal - minVal)
        val durationMs = (maxTimeMs - minTimeMs).toDouble()

        // 1. Column vertical grid lines (every 128px, matching forecast table columns)
        var colX = 0f
        val colW = 128f
        while (colX <= totalW) {
            canvas.drawLine(colX, 0f, colX, totalH, gridPaint)
            colX += colW
        }

        // 2. Horizontal height grid lines with sticky label floating at left visible edge
        val step = if (range > 6f) 2f else 1f
        var v = ceil(minVal)
        while (v <= maxVal) {
            val y = padTop + chartH * (1f - (v - minVal) / range)
            canvas.drawLine(0f, y, totalW, y, gridPaint)

            val text = String.format(Locale.FRANCE, "%.1fm", v)
            val tw = axisTextPaint.measureText(text)
            val badgeRect = RectF(labelX - 4f, y - textSizePx * 0.85f - 2f, labelX + tw + 4f, y + 4f)
            canvas.drawRoundRect(badgeRect, 4f, 4f, badgeBgPaint)
            canvas.drawText(text, labelX, y, axisTextPaint)

            v += step
        }

        // 3. Tide curve path & fill (smoothed with quadratic Beziers)
        val pts = ArrayList<PointF>(heights.size)
        for (i in heights.indices) {
            val t = timestamps[i]
            val ratio = (t - minTimeMs).toDouble() / durationMs
            val x = (ratio * totalW).toFloat()
            val y = padTop + chartH * (1f - (heights[i].toFloat() - minVal) / range)
            pts.add(PointF(x, y))
        }

        val fillPath = Path()
        val linePath = Path()

        if (pts.isNotEmpty()) {
            fillPath.moveTo(pts[0].x, totalH)
            fillPath.lineTo(pts[0].x, pts[0].y)
            linePath.moveTo(pts[0].x, pts[0].y)

            for (i in 0 until pts.size - 1) {
                val p1 = pts[i]
                val p2 = pts[i + 1]
                val midX = (p1.x + p2.x) / 2f
                val midY = (p1.y + p2.y) / 2f

                if (i == 0) {
                    linePath.lineTo(midX, midY)
                    fillPath.lineTo(midX, midY)
                } else {
                    linePath.quadTo(p1.x, p1.y, midX, midY)
                    fillPath.quadTo(p1.x, p1.y, midX, midY)
                }
            }
            val last = pts.last()
            linePath.lineTo(last.x, last.y)
            fillPath.lineTo(last.x, last.y)

            fillPath.lineTo(last.x, totalH)
            fillPath.close()
        }

        fillPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#58A6FF"), 40)
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)

        // 4. "MAINTENANT" line (orange dashed line only)
        val nowMs = System.currentTimeMillis()
        if (nowMs in minTimeMs..maxTimeMs) {
            val ratio = (nowMs - minTimeMs).toDouble() / durationMs
            val nowX = (ratio * totalW).toFloat()
            canvas.drawLine(nowX, 0f, nowX, totalH, nowLinePaint)
        }

        // 5. Tide Events (PM & BM with coefficient on curve)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
        for (ev in tideEvents) {
            if (ev.timeMs in minTimeMs..maxTimeMs) {
                val ratio = (ev.timeMs - minTimeMs).toDouble() / durationMs
                val x = (ratio * totalW).toFloat()
                val y = padTop + chartH * (1f - (ev.heightM.toFloat() - minVal) / range)

                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (ev.isHigh) Color.parseColor("#FF5252") else Color.parseColor("#58A6FF")
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(x, y, 7f, dotPaint)

                val timeStr = timeFmt.format(Date(ev.timeMs))
                val label = if (ev.isHigh) "PM $timeStr (coef ${ev.coefficient})" else "BM $timeStr (coef ${ev.coefficient})"

                textPaint.color = if (ev.isHigh) Color.parseColor("#FF6B6B") else Color.parseColor("#79C0FF")
                textPaint.textSize = textSizePx

                val textY = if (ev.isHigh) (y - 14f).coerceAtLeast(padTop + textSizePx) else (y + textSizePx + 12f).coerceAtMost(totalH - 10f)

                val tw = textPaint.measureText(label)
                val badgeRect = RectF(x - tw / 2f - 8f, textY - textSizePx, x + tw / 2f + 8f, textY + 8f)
                canvas.drawRoundRect(badgeRect, 8f, 8f, badgeBgPaint)

                canvas.drawText(label, x, textY, textPaint)
            }
        }
    }
}

class DirectionalHorizontalScrollView(context: Context, private val swipeRefreshLayout: SwipeRefreshLayout? = null) : HorizontalScrollView(context) {
    // Seuil de glissement : en dessous, c'est un appui (clic sur une colonne), pas un défilement.
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    var disableHorizontalScroll = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (disableHorizontalScroll) return false
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                swipeRefreshLayout?.isEnabled = false
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(true)
                    p = p.parent
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = kotlin.math.abs(ev.x - startX)
                val dy = kotlin.math.abs(ev.y - startY)
                swipeRefreshLayout?.isEnabled = false
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(true)
                    p = p.parent
                }
                if (dx > touchSlop && dx > dy * 0.3f) {
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                swipeRefreshLayout?.isEnabled = true
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(false)
                    p = p.parent
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (disableHorizontalScroll) return false
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                swipeRefreshLayout?.isEnabled = false
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(true)
                    p = p.parent
                }
            }
            MotionEvent.ACTION_MOVE -> {
                swipeRefreshLayout?.isEnabled = false
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(true)
                    p = p.parent
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                swipeRefreshLayout?.isEnabled = true
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(false)
                    p = p.parent
                }
            }
        }
        return super.onTouchEvent(ev)
    }
}
