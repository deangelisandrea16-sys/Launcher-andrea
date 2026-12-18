package it.andreadeangelis.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Un widget sulla pagina: larghezza in metà pagina (1 o 2) e altezza in dp. */
data class PlacedWidget(val id: Int, val span: Int, val heightDp: Int)

data class WidgetChoice(val info: AppWidgetProviderInfo, val app: String, val label: String, val icon: ImageBitmap?)

private const val MIN_H = 100
private const val MAX_H = 640
private const val STEP_H = 40

object WidgetStore {
    const val HOST_ID = 4207

    private fun prefs(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun load(c: Context): List<PlacedWidget> =
        (prefs(c).getString("placed", "") ?: "").split("|").mapNotNull { e ->
            val p = e.split(",").mapNotNull { it.toIntOrNull() }
            if (p.size == 3) PlacedWidget(p[0], p[1].coerceIn(1, 2), p[2].coerceIn(MIN_H, MAX_H)) else null
        }

    fun save(c: Context, list: List<PlacedWidget>) {
        prefs(c).edit().putString("placed", list.joinToString("|") { "${it.id},${it.span},${it.heightDp}" }).apply()
    }

    /** Aggiunge in fondo, con una misura iniziale presa da quella minima del widget. */
    fun add(c: Context, id: Int, info: AppWidgetProviderInfo?) {
        val cur = load(c)
        if (cur.any { it.id == id }) return
        val d = c.resources.displayMetrics.density
        val w = ((info?.minWidth ?: 0) / d).toInt()
        val h = ((info?.minHeight ?: 0) / d).toInt()
        save(c, cur + PlacedWidget(id, if (w in 1..179) 1 else 2, h.coerceIn(200, 420)))
    }

    /** Id in attesa di permesso o configurazione: resta anche se il launcher viene chiuso nel frattempo. */
    fun pending(c: Context): Int = prefs(c).getInt("pending", AppWidgetManager.INVALID_APPWIDGET_ID)

    fun setPending(c: Context, id: Int) {
        prefs(c).edit().putInt("pending", id).apply()
    }
}

/** Collega il launcher al sistema dei widget di Android. */
class WidgetCenter(private val activity: Activity) {
    private val manager = AppWidgetManager.getInstance(activity)
    private val host = AppWidgetHost(activity.applicationContext, WidgetStore.HOST_ID)

    val placed = mutableStateOf<List<PlacedWidget>>(emptyList())

    fun reload() {
        placed.value = WidgetStore.load(activity)
    }

    fun start() {
        try { host.startListening() } catch (e: Exception) { }
    }

    fun stop() {
        try { host.stopListening() } catch (e: Exception) { }
    }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    fun view(context: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView = host.createView(context, id, info)

    fun choices(): List<WidgetChoice> {
        val pm = activity.packageManager
        val density = activity.resources.displayMetrics.densityDpi
        val px = (36 * activity.resources.displayMetrics.density).toInt()
        return manager.installedProviders
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .mapNotNull { i ->
                try {
                    val app = pm.getApplicationLabel(pm.getApplicationInfo(i.provider.packageName, 0)).toString()
                    val icon = try { i.loadIcon(activity, density)?.toBitmap(px, px)?.asImageBitmap() } catch (e: Exception) { null }
                    WidgetChoice(i, app, i.loadLabel(pm) ?: app, icon)
                } catch (e: Exception) {
                    null
                }
            }
            .sortedWith(compareBy({ if (it.info.provider.packageName == "com.anthropic.claude") 0 else 1 }, { normalize(it.app) }, { normalize(it.label) }))
    }

    /** Scelto dall'elenco: permesso di Android, eventuale configurazione, poi sulla pagina. */
    fun add(info: AppWidgetProviderInfo) {
        dropPending()
        val id = host.allocateAppWidgetId()
        WidgetStore.setPending(activity, id)
        if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            configure(id)
            return
        }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(ask, REQ_BIND)
        } catch (e: Exception) {
            fail()
        }
    }

    private fun configure(id: Int) {
        val info = info(id) ?: return fail()
        val optional = Build.VERSION.SDK_INT >= 28 &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) return finish(id)
        try {
            host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, null)
        } catch (e: Exception) {
            fail()
        }
    }

    /** true se la risposta era per noi. */
    fun onResult(request: Int, result: Int): Boolean {
        if (request != REQ_BIND && request != REQ_CONFIG) return false
        val id = WidgetStore.pending(activity)
        when {
            id == AppWidgetManager.INVALID_APPWIDGET_ID -> Unit
            result != Activity.RESULT_OK -> dropPending()
            request == REQ_BIND -> configure(id)
            else -> finish(id)
        }
        return true
    }

    private fun finish(id: Int) {
        WidgetStore.add(activity, id, info(id))
        WidgetStore.setPending(activity, AppWidgetManager.INVALID_APPWIDGET_ID)
        reload()
    }

    private fun fail() {
        dropPending()
        Toast.makeText(activity, "Widget non aggiunto", Toast.LENGTH_SHORT).show()
    }

    private fun dropPending() {
        val id = WidgetStore.pending(activity)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (WidgetStore.load(activity).none { it.id == id }) host.deleteAppWidgetId(id)
        WidgetStore.setPending(activity, AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    fun change(change: (List<PlacedWidget>) -> List<PlacedWidget>) {
        val next = change(placed.value)
        placed.value = next
        WidgetStore.save(activity, next)
    }

    fun remove(id: Int) {
        change { l -> l.filter { it.id != id } }
        host.deleteAppWidgetId(id)
    }

    companion object {
        private const val REQ_BIND = 7301
        private const val REQ_CONFIG = 7302
    }
}

private val Ink = Color(0xFFEDEAE4)
private val Muted = Color(0xFFB5B0A7)
private val Dim = Color(0xFF8C8880)
private val Accent = Color(0xFFE8A33D)
private val Danger = Color(0xFFFF8A80)

/** Righe della pagina: due mezzi widget vicini stanno sulla stessa riga. */
private fun rowsOf(list: List<PlacedWidget>): List<List<PlacedWidget>> {
    val rows = mutableListOf<List<PlacedWidget>>()
    var i = 0
    while (i < list.size) {
        val a = list[i]
        val b = list.getOrNull(i + 1)
        if (a.span == 1 && b?.span == 1) { rows += listOf(a, b); i += 2 } else { rows += listOf(a); i++ }
    }
    return rows
}

@Composable
fun WidgetsPage(center: WidgetCenter, onClose: () -> Unit) {
    var edit by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val list = center.placed.value

    androidx.activity.compose.BackHandler(enabled = true) {
        when {
            picking -> picking = false
            edit -> edit = false
            else -> onClose()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF5050506))
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > 160f) onClose() },
                ) { _, dx -> total += dx }
            }
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(if (picking) "Scegli un widget" else "Widget", fontSize = 24.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            if (!picking) {
                if (list.isNotEmpty()) TextKey(if (edit) "Fine" else "Modifica", if (edit) Ink else Accent) { edit = !edit }
                TextKey("Aggiungi", Accent) { edit = false; picking = true }
            }
            TextKey("Chiudi", Muted) { if (picking) picking = false else onClose() }
        }

        if (picking) {
            Picker(center) { picking = false; center.add(it) }
        } else if (list.isEmpty()) {
            Text("Nessun widget. Tocca Aggiungi per scegliere il primo.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            ) {
                rowsOf(list).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { w -> key(w.id) { Box(Modifier.weight(1f)) { WidgetCell(center, w, edit) } } }
                        if (row.size == 1 && row[0].span == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TextKey(text: String, color: Color, onClick: () -> Unit) {
    Text(text, color = color, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(10.dp))
}

@Composable
private fun WidgetCell(center: WidgetCenter, w: PlacedWidget, edit: Boolean) {
    val info = remember(w.id) { center.info(w.id) }
    Column {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(w.heightDp.dp)
                .then(if (edit) Modifier.border(1.dp, Accent, RoundedCornerShape(20.dp)) else Modifier),
        ) {
            val wide = maxWidth.value
            val high = w.heightDp.toFloat()
            if (info == null) {
                Text("Widget non disponibile. Toglilo con Modifica.", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c -> center.view(c, w.id, info) },
                    update = { v -> resize(v, wide, high) },
                )
            }
        }
        if (edit) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                EditKey("↑", Ink) { center.change { l -> shift(l, w.id, -1) } }
                EditKey("↓", Ink) { center.change { l -> shift(l, w.id, 1) } }
                EditKey("−", Ink) { center.change { l -> l.map { if (it.id == w.id) it.copy(heightDp = (it.heightDp - STEP_H).coerceAtLeast(MIN_H)) else it } } }
                EditKey("+", Ink) { center.change { l -> l.map { if (it.id == w.id) it.copy(heightDp = (it.heightDp + STEP_H).coerceAtMost(MAX_H)) else it } } }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                EditKey(if (w.span == 2) "Metà" else "Intero", Accent) { center.change { l -> l.map { if (it.id == w.id) it.copy(span = 3 - it.span) else it } } }
                EditKey("Togli", Danger) { center.remove(w.id) }
            }
        }
    }
}

@Composable
private fun EditKey(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x22FFFFFF)).clickable { onClick() }.padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

private fun shift(list: List<PlacedWidget>, id: Int, dir: Int): List<PlacedWidget> {
    val i = list.indexOfFirst { it.id == id }
    val j = i + dir
    if (i < 0 || j !in list.indices) return list
    return list.toMutableList().also { it[i] = list[j]; it[j] = list[i] }
}

/** Dice al widget quanto spazio ha, solo quando cambia. */
private fun resize(v: AppWidgetHostView, w: Float, h: Float) {
    val size = SizeF(w, h)
    if (v.tag == size) return
    v.tag = size
    if (Build.VERSION.SDK_INT >= 31) {
        v.updateAppWidgetSize(Bundle(), listOf(size))
    } else {
        @Suppress("DEPRECATION")
        v.updateAppWidgetSize(null, w.toInt(), h.toInt(), w.toInt(), h.toInt())
    }
}

@Composable
private fun Picker(center: WidgetCenter, onPick: (AppWidgetProviderInfo) -> Unit) {
    var all by remember { mutableStateOf<List<WidgetChoice>?>(null) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.Default) { center.choices() } }
    val list = all
    if (list == null) {
        Text("Cerco i widget…", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(list) { c ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(c.info) }.padding(8.dp),
            ) {
                if (c.icon != null) Image(c.icon, contentDescription = null, modifier = Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(c.app, fontSize = 12.sp, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
