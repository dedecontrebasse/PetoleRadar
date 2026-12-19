package com.example.aromepistmalo

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** Liste et édition des alertes vent (menu ☰ → Mes alertes vent). */
class AlertsScreen(private val activity: ComponentActivity, favorites: List<Spot>) {

    private val spots = favorites.filter { it.id != "choisir" }
    private val store = AlertStore(activity)
    private val density = activity.resources.displayMetrics.density

    private companion object {
        const val BG = "#181C20"
        const val CARD = "#22272E"
        const val BORDER = "#373E47"
        const val ACCENT = "#FF9800"
        const val MUTED = "#8B949E"
        const val TEXT = "#CDD9E5"
        val BLOCK_LABELS = arrayOf("0-3", "3-6", "6-9", "9-12", "12-15", "15-18", "18-21", "21-24")
        val DAY_LABELS = arrayOf("L", "M", "M", "J", "V", "S", "D")
        // Rose des vents en grille 3×3 : NO N NE / O · E / SO S SE  (-1 = case vide)
        val ROSE = intArrayOf(7, 0, 1, 6, -1, 2, 5, 4, 3)
    }

    // ------------------------------------------------------------------ liste

    fun show() {
        val box = column().apply { setPadding(28, 28, 28, 20) }
        box.addView(title("ALERTES VENT"))
        box.addView(hint("Notification quand la prévision correspond à vos conditions. Vérification environ toutes les 3 h."))

        val banners = column()
        box.addView(banners)
        fun refreshBanners() {
            banners.removeAllViews()
            if (!AlertScheduler.canNotify(activity)) {
                banners.addView(banner(
                    "⚠ Notifications bloquées : aucune alerte ne s'affichera. Touchez ici pour les autoriser.",
                    "#8E1519", "#DA3633"
                ) { openNotificationSettings() })
            }
            if (!AlertScheduler.batteryUnrestricted(activity)) {
                banners.addView(banner(
                    "🔋 L'économie de batterie peut retarder les vérifications. Touchez ici, puis Batterie → « Non restreinte ».",
                    "#5A3E00", "#D29922"
                ) { openAppSettings() })
            }
        }
        refreshBanners()

        var dialog: AlertDialog? = null
        val list = column()

        fun rebuild() {
            list.removeAllViews()
            val alerts = store.load()
            if (alerts.isEmpty()) list.addView(hint("Aucune alerte pour l'instant."))
            for (a in alerts) {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(22, 16, 12, 16)
                    background = rounded(CARD, BORDER, 1)
                    layoutParams = matchWrap().apply { bottomMargin = 12 }
                    setOnClickListener { dialog?.dismiss(); edit(a) }
                }
                val col = column().apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
                col.addView(TextView(activity).apply {
                    text = a.spotName
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (a.enabled) Color.WHITE else Color.parseColor(MUTED))
                })
                col.addView(TextView(activity).apply {
                    text = summary(a)
                    textSize = 10.5f
                    setTextColor(Color.parseColor(MUTED))
                    setPadding(0, 4, 0, 0)
                })
                card.addView(col)
                card.addView(Switch(activity).apply {
                    isChecked = a.enabled
                    setOnCheckedChangeListener { _, on ->
                        store.save(store.load().map { if (it.id == a.id) it.copy(enabled = on) else it })
                        rebuild()
                    }
                })
                card.addView(TextView(activity).apply {
                    text = "✕"
                    textSize = 17f
                    setTextColor(Color.parseColor(MUTED))
                    setPadding(20, 8, 8, 8)
                    setOnClickListener {
                        AlertDialog.Builder(activity)
                            .setMessage("Supprimer l'alerte « ${a.spotName} » ?")
                            .setPositiveButton("Supprimer") { _, _ ->
                                store.save(store.load().filter { it.id != a.id })
                                rebuild()
                            }
                            .setNegativeButton("Annuler", null)
                            .show()
                    }
                })
                list.addView(card)
            }
        }
        rebuild()
        box.addView(ScrollView(activity).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        box.addView(button("＋ Nouvelle alerte", primary = true) {
            if (spots.isEmpty()) {
                Toast.makeText(activity, "Ajoutez d'abord un spot favori (menu ☰ → carte)", Toast.LENGTH_LONG).show()
            } else {
                dialog?.dismiss(); edit(null)
            }
        })
        box.addView(button("Tester maintenant", primary = false) {
            if (!AlertScheduler.canNotify(activity)) {
                Toast.makeText(activity, "Autorisez d'abord les notifications (bandeau rouge)", Toast.LENGTH_LONG).show()
            } else {
                AlertScheduler.runNow(activity)
                Toast.makeText(activity, "Vérification lancée : résultat en notification", Toast.LENGTH_SHORT).show()
            }
        })
        box.addView(button("Fermer", primary = false) { dialog?.dismiss() })

        dialog = showDialog(box)
        // Retour de la demande d'autorisation ou des réglages : on recalcule les bandeaux.
        dialog.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { focus ->
            if (focus) refreshBanners()
        }
    }

    private fun banner(t: String, fill: String, stroke: String, onClick: () -> Unit) = TextView(activity).apply {
        text = t
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding(20, 16, 20, 16)
        background = rounded(fill, stroke, 1)
        setOnClickListener { onClick() }
        layoutParams = matchWrap().apply { bottomMargin = 14 }
    }

    private fun openAppSettings() {
        runCatching {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${activity.packageName}"))
            )
        }
    }

    private fun summary(a: WindAlert): String {
        val dirs = if (a.sectors.size == 8) "toutes directions" else a.sectors.sorted().joinToString(",") { AlertChecker.sectorLabel(it) }
        val horizon = if (a.horizonFrom == a.horizonTo) "J${a.horizonFrom}" else "J${a.horizonFrom}-J${a.horizonTo}"
        return "${a.minKt}-${a.maxKt} kt · $dirs · ≥${a.minHours}h · $horizon"
    }

    // ---------------------------------------------------------------- édition

    private fun edit(existing: WindAlert?) {
        var a = existing ?: spots.first().let {
            WindAlert(id = "al${System.currentTimeMillis()}", spotName = it.name, lat = it.lat, lon = it.lon)
        }
        // Le texte suit les réglages tant qu'on ne l'a pas modifié à la main.
        var textAuto = a.text.isBlank() || a.text == AlertChecker.defaultText(a)

        val box = column().apply { setPadding(28, 28, 28, 20) }
        box.addView(title(if (existing == null) "NOUVELLE ALERTE" else "MODIFIER L'ALERTE"))
        val form = column()
        val textField = EditText(activity)

        fun refreshText() {
            if (textAuto) {
                textField.tag = "auto"
                textField.setText(AlertChecker.defaultText(a))
                textField.tag = null
            }
        }

        // Spot
        form.addView(label("Spot"))
        val spotNames = spots.map { it.name }.toMutableList()
        val known = spots.indexOfFirst { it.lat == a.lat && it.lon == a.lon }
        if (known < 0) spotNames.add(0, "${a.spotName} (favori supprimé)")
        form.addView(Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, spotNames)
            setSelection(if (known < 0) 0 else known)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    (v as? TextView)?.setTextColor(Color.WHITE)
                    val idx = if (known < 0) pos - 1 else pos
                    val s = spots.getOrNull(idx) ?: return
                    a = a.copy(spotName = s.name, lat = s.lat, lon = s.lon)
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        // Force du vent
        val forceLabel = label("")
        fun refreshForce() { forceLabel.text = "Vent moyen entre ${a.minKt} et ${a.maxKt} kt" }
        form.addView(forceLabel)
        val minBar = SeekBar(activity)
        val maxBar = SeekBar(activity)
        minBar.max = 50; maxBar.max = 50
        minBar.progress = a.minKt; maxBar.progress = a.maxKt
        minBar.setOnSeekBarChangeListener(seek { v ->
            if (v > maxBar.progress) maxBar.progress = v
            a = a.copy(minKt = v, maxKt = maxBar.progress); refreshForce(); refreshText()
        })
        maxBar.setOnSeekBarChangeListener(seek { v ->
            if (v < minBar.progress) minBar.progress = v
            a = a.copy(maxKt = v, minKt = minBar.progress); refreshForce(); refreshText()
        })
        form.addView(small("min")); form.addView(minBar)
        form.addView(small("max")); form.addView(maxBar)
        refreshForce()

        // Directions en rose des vents
        form.addView(label("Directions"))
        val rose = GridLayout(activity).apply { columnCount = 3; rowCount = 3 }
        val dirChips = HashMap<Int, TextView>()
        fun paintDirs() = dirChips.forEach { (s, v) -> styleChip(v, s in a.sectors) }
        for (s in ROSE) {
            val v = chip(if (s < 0) "" else AlertChecker.sectorLabel(s), 64)
            if (s < 0) v.visibility = View.INVISIBLE else {
                dirChips[s] = v
                v.setOnClickListener {
                    a = a.copy(sectors = a.sectors.toggle(s)); paintDirs(); refreshText()
                }
            }
            rose.addView(v)
        }
        val roseRow = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        roseRow.addView(rose)
        roseRow.addView(button("Tout", primary = false, wide = false) {
            a = a.copy(sectors = if (a.sectors.size == 8) emptySet() else (0..7).toSet()); paintDirs(); refreshText()
        }.apply { (layoutParams as LinearLayout.LayoutParams).leftMargin = (16 * density).toInt() })
        form.addView(roseRow)
        paintDirs()

        // Durée minimale
        form.addView(label("Durée minimale des conditions"))
        val durRow = row()
        val durChips = listOf(3, 6, 9).associateWith { chip("≥ ${it} h", 0) }
        fun paintDur() = durChips.forEach { (h, v) -> styleChip(v, h == a.minHours) }
        durChips.forEach { (h, v) -> v.setOnClickListener { a = a.copy(minHours = h); paintDur() }; durRow.addView(v, weighted()) }
        form.addView(durRow); paintDur()

        // Tranches horaires
        form.addView(label("Heures"))
        val blockGrid = GridLayout(activity).apply { columnCount = 4 }
        val blockChips = BLOCK_LABELS.indices.associateWith { chip(BLOCK_LABELS[it], 0) }
        fun paintBlocks() = blockChips.forEach { (b, v) -> styleChip(v, b in a.blocks) }
        blockChips.forEach { (b, v) ->
            v.setOnClickListener { a = a.copy(blocks = a.blocks.toggle(b)); paintBlocks() }
            blockGrid.addView(v, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0 })
        }
        form.addView(blockGrid); paintBlocks()

        // Jours
        form.addView(label("Jours"))
        val dayRow = row()
        val dayChips = (1..7).associateWith { chip(DAY_LABELS[it - 1], 0) }
        fun paintDays() = dayChips.forEach { (d, v) -> styleChip(v, d in a.days) }
        dayChips.forEach { (d, v) -> v.setOnClickListener { a = a.copy(days = a.days.toggle(d)); paintDays() }; dayRow.addView(v, weighted()) }
        form.addView(dayRow); paintDays()

        // Horizon
        val horizonLabel = label("")
        form.addView(horizonLabel)
        val fromRow = row(); val toRow = row()
        val fromChips = (1..4).associateWith { chip("J$it", 0) }
        val toChips = (1..4).associateWith { chip("J$it", 0) }
        fun paintHorizon() {
            horizonLabel.text = "Prévision du jour ${a.horizonFrom} au jour ${a.horizonTo} (J1 = aujourd'hui)"
            fromChips.forEach { (d, v) -> styleChip(v, d == a.horizonFrom) }
            toChips.forEach { (d, v) -> styleChip(v, d == a.horizonTo) }
        }
        fromChips.forEach { (d, v) -> v.setOnClickListener { a = a.copy(horizonFrom = d, horizonTo = maxOf(d, a.horizonTo)); paintHorizon() }; fromRow.addView(v, weighted()) }
        toChips.forEach { (d, v) -> v.setOnClickListener { a = a.copy(horizonTo = d, horizonFrom = minOf(d, a.horizonFrom)); paintHorizon() }; toRow.addView(v, weighted()) }
        form.addView(small("du")); form.addView(fromRow)
        form.addView(small("au")); form.addView(toRow)
        paintHorizon()

        // Texte
        form.addView(label("Titre de la notification"))
        textField.apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor(MUTED))
            background = rounded(CARD, BORDER, 1)
            setPadding(18, 14, 18, 14)
            setText(a.text.ifBlank { AlertChecker.defaultText(a) })
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { if (tag == null) textAuto = false }
            })
        }
        form.addView(textField)

        box.addView(ScrollView(activity).apply {
            addView(form)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        var dialog: AlertDialog? = null
        val actions = row()
        actions.addView(button("Annuler", primary = false, wide = false) { dialog?.dismiss(); show() }, weighted())
        actions.addView(button("✓ Enregistrer", primary = true, wide = false) {
            val missing = when {
                a.sectors.isEmpty() -> "une direction"
                a.blocks.isEmpty() -> "une tranche horaire"
                a.days.isEmpty() -> "un jour"
                else -> null
            }
            if (missing != null) {
                Toast.makeText(activity, "Choisissez au moins $missing", Toast.LENGTH_SHORT).show()
                return@button
            }
            val text = textField.text.toString().trim()
            val saved = a.copy(text = if (textAuto || text.isEmpty()) "" else text)
            val all = store.load()
            val i = all.indexOfFirst { it.id == saved.id }
            if (i >= 0) all[i] = saved else all.add(saved)
            store.save(all)
            askNotificationPermission()
            AlertScheduler.ensure(activity)
            dialog?.dismiss()
            show()
        }, weighted().apply { leftMargin = 12 })
        box.addView(actions)

        dialog = showDialog(box)
    }

    // -------------------------------------------------------------- outils UI

    private fun Set<Int>.toggle(v: Int): Set<Int> = if (v in this) this - v else this + v

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4242)
        }
    }

    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${activity.packageName}"))
        }
        runCatching { activity.startActivity(intent) }
    }

    private fun showDialog(content: View): AlertDialog {
        val d = AlertDialog.Builder(activity).setView(content).create()
        d.show()
        d.window?.setBackgroundDrawable(GradientDrawable().apply { setColor(Color.parseColor(BG)); cornerRadius = 24f })
        return d
    }

    private fun seek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) { if (fromUser) onChange(v) }
        override fun onStartTrackingTouch(s: SeekBar?) {}
        override fun onStopTrackingTouch(s: SeekBar?) {}
    }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = matchWrap() }
    private fun matchWrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    private fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun rounded(fill: String, stroke: String, w: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(fill)); setStroke(w, Color.parseColor(stroke)); cornerRadius = 14f
    }

    private fun title(t: String) = TextView(activity).apply {
        text = t; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(ACCENT))
    }

    private fun hint(t: String) = TextView(activity).apply {
        text = t; textSize = 11.5f; setTextColor(Color.parseColor(MUTED)); setPadding(0, 6, 0, 16)
    }

    private fun label(t: String) = TextView(activity).apply {
        text = t; textSize = 12.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(TEXT)); setPadding(0, 22, 0, 8)
    }

    private fun small(t: String) = TextView(activity).apply {
        text = t; textSize = 10.5f; setTextColor(Color.parseColor(MUTED)); setPadding(0, 4, 0, 0)
    }

    /** Pastille sélectionnable ; sizeDp > 0 = carrée de cette taille. */
    private fun chip(t: String, sizeDp: Int) = TextView(activity).apply {
        text = t
        textSize = 12f
        gravity = Gravity.CENTER
        setPadding(6, 18, 6, 18)
        val m = (3 * density).toInt()
        layoutParams = if (sizeDp > 0) {
            val px = (sizeDp * density * 0.6f).toInt()
            GridLayout.LayoutParams().apply { width = px; height = px; setMargins(m, m, m, m) }
        } else {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(m, m, m, m) }
        }
    }

    private fun styleChip(v: TextView, on: Boolean) {
        v.background = rounded(if (on) ACCENT else CARD, if (on) ACCENT else BORDER, 1)
        v.setTextColor(if (on) Color.BLACK else Color.parseColor(TEXT))
        v.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun button(t: String, primary: Boolean, wide: Boolean = true, onClick: () -> Unit) = Button(activity).apply {
        text = t
        textSize = 12.5f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(if (primary) Color.BLACK else Color.parseColor(TEXT))
        background = rounded(if (primary) ACCENT else "#2D333B", if (primary) ACCENT else "#444C56", 1)
        layoutParams = (if (wide) matchWrap() else LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            .apply { topMargin = 10 }
        setOnClickListener { onClick() }
    }
}
