@file:OptIn(ExperimentalFoundationApi::class)

package it.andreadeangelis.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlarmManager
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val Ink = Color(0xFFEDEAE4)
private val Muted = Color(0xFFB5B0A7)
private val Dim = Color(0xFF8C8880)
private val Accent = Color(0xFFE8A33D)
private val Glass = Color(0x0FFFFFFF)
private val GlassLine = Color(0x1AFFFFFF)
private val Night = Color(0xFF050506)

data class Cmd(val label: String, val run: () -> Unit)

data class Hit(
    val label: String,
    val icon: ImageBitmap?,
    val kind: String,
    val isNew: Boolean,
    val app: AppEntry?,
    val altLabel: String = "",
    val alt: (() -> Unit)? = null,
    val run: () -> Unit,
)

data class Suggestion(val app: AppEntry, val why: String)

/** Attività in corso: decide le 3 app della sezione "Attività". */
enum class Task(val label: String, val title: String) {
    Auto("Auto", "AUTO"), Ufficio("Ufficio", "UFFICIO"), Set("Set", "SET"), Gara("Gara", "GARA"), Relax("Relax", "RELAX")
}

class MainActivity : ComponentActivity() {

    private val apps = mutableStateOf<List<AppEntry>>(emptyList())
    private val newPkgs = mutableStateOf<Set<String>>(emptySet())
    private val pinned = mutableStateOf<List<String>>(emptyList())
    private val nextAlarm = mutableStateOf<String?>(null)
    private val nextEvent = mutableStateOf<String?>(null)
    private val calendarOk = mutableStateOf(false)
    private val mediaOk = mutableStateOf(false)
    private val playing = mutableStateOf<NowPlaying?>(null)
    private val musicActive = mutableStateOf(false)
    /** Stato "ottimista" subito dopo un tocco, finché il sistema non conferma. */
    private val playOverride = mutableStateOf<Boolean?>(null)
    private var playOverrideAt = 0L
    private val task = mutableStateOf(Task.Auto)
    private val nextEventTitle = mutableStateOf("")
    private val nextEventSoon = mutableStateOf(false)
    private val usageTick = mutableIntStateOf(0)
    private val resetTick = mutableIntStateOf(0)
    private val update = mutableStateOf<UpdateInfo?>(null)
    private val editMode = mutableStateOf(false)
    private val dragKey = mutableStateOf<String?>(null)
    private val dragPos = mutableStateOf(Offset.Zero)
    private val dropKey = mutableStateOf<String?>(null)
    private val cellBounds = mutableMapOf<String, Rect>()
    private val pickFor = mutableStateOf<String?>(null)
    private val taskLists = mutableStateOf<Map<String, List<String>>>(emptyMap())
    private val contacts = mutableStateOf<List<Contact>>(emptyList())
    private val contactsOk = mutableStateOf(false)
    private val weather = mutableStateOf<String?>(null)
    private val weatherOk = mutableStateOf(false)
    private var weatherAt = 0L
    private val headphones = mutableStateOf(false)
    private val hotspot = mutableStateOf(false)
    private val nextEventPlace = mutableStateOf("")
    private val dlProgress = mutableStateOf<Float?>(null)
    private val enterTick = mutableIntStateOf(0)
    private val widgets by lazy { WidgetCenter(this) }
    private val widgetsOpen = mutableStateOf(false)

    /** Ultima zona toccata: l'app si apre "crescendo" da lì. */
    private var pendingFrom: Rect? = null
    private var pendingAt = 0L

    private fun markFrom(r: Rect?) {
        pendingFrom = r
        pendingAt = android.os.SystemClock.uptimeMillis()
    }

    private val askCalendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val askContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) { weatherAt = 0L; refresh() }

    private val commands: List<Cmd> by lazy {
        listOf(
            Cmd("Widget") { widgetsOpen.value = true },
            Cmd("Agenda vocale") { openAgenda() },
            Cmd("Cambia link Agenda (dagli appunti)") { saveAgendaLink() },
            Cmd("Sveglia") { openAlarms() },
            Cmd("Hotspot") { openHotspot() },
            Cmd("Controllo PC (spegni, riavvia)") { openPc() },
            Cmd("Wi-Fi") { openSettings(Settings.ACTION_WIFI_SETTINGS) },
            Cmd("Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
            Cmd("Notifiche") { expandNotifications() },
            Cmd("Impostazioni") { openSettings(Settings.ACTION_SETTINGS) },
            Cmd("Controlla aggiornamenti") { checkUpdate(force = true) },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetsOpen.value = intent?.getBooleanExtra(EXTRA_WIDGETS, false) == true
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var n = 0
                while (true) {
                    if (n++ % 7 == 0) readContext()
                    val np = withContext(Dispatchers.Default) { Media.current(this@MainActivity) }
                    playing.value = np
                    musicActive.value = getSystemService(AudioManager::class.java)?.isMusicActive == true
                    if (android.os.SystemClock.uptimeMillis() - playOverrideAt > 2500) playOverride.value = null
                    delay(700)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val p = getSharedPreferences("launcher", MODE_PRIVATE)
            if (!p.getBoolean("askedNotif", false)) {
                p.edit().putBoolean("askedNotif", true).apply()
                askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        setContent {
            CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = Grotesk, color = Ink)) { Root() }
        }
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
    }

    override fun onStop() {
        widgets.stop()
        super.onStop()
    }

    @Deprecated("Serve per permesso e configurazione dei widget")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (widgets.onResult(requestCode, resultCode)) return
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onResume() {
        super.onResume()
        widgets.reload()
        enterTick.intValue = enterTick.intValue + 1
        refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        resetTick.intValue = resetTick.intValue + 1
        widgetsOpen.value = intent.getBooleanExtra(EXTRA_WIDGETS, false)
    }

    private fun refresh() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.Default) { AppStore.load(this@MainActivity) }
            apps.value = list
            newPkgs.value = AppStore.newPackages(this@MainActivity, list)
            pinned.value = AppStore.pinned(this@MainActivity, list)
            nextAlarm.value = alarmText()
            calendarOk.value = CalendarRepo.granted(this@MainActivity)
            mediaOk.value = Media.hasAccess(this@MainActivity)
            checkUpdate(force = false)
            taskLists.value = Task.values().associate { t -> t.name to (AppStore.taskList(this@MainActivity, t.name) ?: emptyList()) }
            contactsOk.value = Contacts.granted(this@MainActivity)
            if (contactsOk.value) contacts.value = withContext(Dispatchers.IO) { Contacts.load(this@MainActivity) }
            weatherOk.value = Weather.granted(this@MainActivity)
            if (weatherOk.value && System.currentTimeMillis() - weatherAt > 30 * 60 * 1000L) {
                val w = withContext(Dispatchers.IO) { Weather.now(this@MainActivity) }
                if (w != null) { weather.value = w; weatherAt = System.currentTimeMillis() }
            }
            val ev = withContext(Dispatchers.IO) { CalendarRepo.next(this@MainActivity) }
            nextEventPlace.value = ev?.location ?: ""
            nextEventTitle.value = ev?.title ?: ""
            nextEventSoon.value = ev != null && ev.begin - System.currentTimeMillis() < 3 * 3600 * 1000L
            nextEvent.value = ev?.let { "${SimpleDateFormat("HH:mm", Locale.ITALY).format(Date(it.begin))} · ${it.title}" }
        }
    }

    // ---------- Contesto ----------

    private fun readContext() {
        val am = getSystemService(AudioManager::class.java)
        val outs = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val heads = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, 26, // 26 = BLE headset
        )
        headphones.value = outs.any { it.type in heads }
        hotspot.value = try {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            wm?.javaClass?.getMethod("isWifiApEnabled")?.invoke(wm) as? Boolean ?: false
        } catch (e: Exception) {
            false
        }
    }

    private fun openPc() {
        val a = apps.value.firstOrNull { normalize(it.label).contains("controllo pc") }
        if (a != null) launch(a) else toast("Aggiungi la webapp Controllo PC alla schermata Home del telefono")
    }

    private fun openMaps(place: String) = safeStart(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(place))),
        "Mappe non disponibili",
    )

    private fun webSearch(q: String) = safeStart(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))),
        "Browser non disponibile",
    )

    /** Link di claude.ai negli appunti, oppure null. */
    private fun claudeLinkFromClipboard(): String? {
        val text = getSystemService(ClipboardManager::class.java)?.primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return null
        val u = Uri.parse(text)
        return if (u.scheme == "https" && u.host == "claude.ai" && (u.path?.length ?: 0) > 1) text else null
    }

    private fun saveAgendaLink(): String? {
        val link = claudeLinkFromClipboard()
        if (link == null) {
            toast("Copia prima il link del progetto Agenda, poi riprova")
            return null
        }
        getSharedPreferences("launcher", MODE_PRIVATE).edit().putString("agendaLink", link).apply()
        toast("Link Agenda salvato")
        return link
    }

    /** Apre il progetto Agenda in Claude. Al primo tocco prende il link dagli appunti. */
    private fun openAgenda() {
        val link = getSharedPreferences("launcher", MODE_PRIVATE).getString("agendaLink", null) ?: saveAgendaLink() ?: return
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(Intent(view).setPackage("com.anthropic.claude"))
        } catch (e: Exception) {
            safeStart(view, "Claude non disponibile")
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("risultato", text))
        toast("Copiato: $text")
    }

    // ---------- Modifica ----------

    private fun move(list: List<String>, pkg: String, dir: Int): List<String> {
        val i = list.indexOf(pkg)
        val j = i + dir
        if (i < 0 || j < 0 || j >= list.size) return list
        val m = list.toMutableList()
        m[i] = m[j].also { m[j] = m[i] }
        return m
    }

    private fun moveTo(list: List<String>, pkg: String, index: Int): List<String> {
        if (pkg !in list) return list
        val m = list.toMutableList()
        m.remove(pkg)
        m.add(index.coerceIn(0, m.size), pkg)
        return m
    }

    /** Lista attuale di un'Attività (personalizzata o automatica). */
    private fun currentTaskList(t: Task): List<String> =
        taskLists.value[t.name].orEmpty().ifEmpty { activityApps(t).map { it.pkg } }

    private fun editList(target: String, change: (List<String>) -> List<String>) {
        if (target == "ess") {
            val next = change(pinned.value)
            pinned.value = next
            AppStore.setPinned(this, next)
        } else {
            val t = Task.valueOf(target)
            val cur = taskLists.value[target].orEmpty().ifEmpty { activityApps(t).map { it.pkg } }
            val next = change(cur)
            taskLists.value = taskLists.value + (target to next)
            AppStore.setTaskList(this, target, next)
        }
        usageTick.intValue = usageTick.intValue + 1
    }

    // ---------- Aggiornamenti ----------

    private fun checkUpdate(force: Boolean) {
        if (packageName.endsWith(".prova")) return // la copia di prova non si aggiorna
        lifecycleScope.launch {
            val u = withContext(Dispatchers.IO) { Updater.check(this@MainActivity, force) }
            update.value = u
            if (u != null) Updater.notifyOnce(this@MainActivity, u)
            else if (force) toast("Hai già l'ultima versione")
        }
    }

    private fun startUpdate() {
        val u = update.value ?: return
        if (dlProgress.value != null) return
        if (!packageManager.canRequestPackageInstalls()) {
            toast("Consenti l'installazione, poi torna indietro e tocca di nuovo Installa")
            safeStart(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                "Impostazione non disponibile",
            )
            return
        }
        dlProgress.value = 0f
        lifecycleScope.launch {
            val f = withContext(Dispatchers.IO) {
                Updater.download(this@MainActivity, u) { p -> dlProgress.value = p }
            }
            dlProgress.value = null
            if (f == null) toast("Download non riuscito, riprova") else Updater.install(this@MainActivity, f)
        }
    }

    @Composable
    private fun UpdateBanner() {
        val u = update.value ?: return
        val prog = dlProgress.value
        val shape = RoundedCornerShape(16.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .clip(shape)
                .background(Color(0x26E8A33D))
                .border(1.dp, Accent, shape)
                .clickable { startUpdate() }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Aggiornamento ${u.tag}", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (prog == null) "Tocca per installare" else "Download ${(prog * 100).toInt()}%",
                    fontFamily = Mono, fontSize = 11.sp, color = Muted,
                )
            }
            Text(if (prog == null) "Installa" else "…", color = Accent, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        }
    }

    // ---------- Azioni ----------

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun safeStart(i: Intent, fail: String) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast(fail)
        }
    }

    private fun launch(a: AppEntry) {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(a.pkg, a.activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val from = if (android.os.SystemClock.uptimeMillis() - pendingAt < 600) pendingFrom else null
        pendingFrom = null
        val opts = from?.let {
            ActivityOptions.makeScaleUpAnimation(
                window.decorView, it.left.toInt(), it.top.toInt(),
                it.width.toInt().coerceAtLeast(1), it.height.toInt().coerceAtLeast(1),
            ).toBundle()
        }
        try {
            startActivity(i, opts)
        } catch (e: Exception) {
            toast("Impossibile aprire ${a.label}")
        }
        AppStore.markSeen(this, a.pkg)
        Usage.record(this, a.pkg)
        newPkgs.value = newPkgs.value - a.pkg
        usageTick.intValue = usageTick.intValue + 1
    }

    private fun launchPkg(pkg: String, name: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) toast("$name non è installata") else safeStart(i, "Impossibile aprire $name")
    }

    private fun openAlarms() = safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS), "Sveglia non disponibile")

    private fun openSettings(action: String) = safeStart(Intent(action), "Impostazione non disponibile")

    private fun openHotspot() {
        try {
            startActivity(
                Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            openSettings(Settings.ACTION_WIRELESS_SETTINGS)
        }
    }

    @SuppressLint("WrongConstant")
    private fun expandNotifications() {
        try {
            val sb = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        } catch (e: Exception) {
            // Alcune versioni non lo permettono: nessun problema.
        }
    }

    private fun appInfo(pkg: String) = safeStart(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
        "Info non disponibili",
    )

    private fun uninstall(pkg: String) = safeStart(
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")),
        "Impossibile disinstallare",
    )

    private fun togglePin(pkg: String) {
        val cur = pinned.value
        val next = if (pkg in cur) cur - pkg else cur + pkg
        pinned.value = next
        AppStore.setPinned(this, next)
    }

    private fun mediaKey(code: Int) {
        val am = getSystemService(AudioManager::class.java) ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun alarmText(): String? {
        val am = getSystemService(AlarmManager::class.java) ?: return null
        val t = am.nextAlarmClock?.triggerTime ?: return null
        val alarm = Calendar.getInstance().apply { timeInMillis = t }
        val now = Calendar.getInstance()
        val sameDay = alarm.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            alarm.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val fmt = if (sameDay) "HH:mm" else "EEE HH:mm"
        return "Sveglia " + SimpleDateFormat(fmt, Locale.ITALY).format(Date(t))
    }

    /** In Auto: prima il calendario, poi l'ora del giorno. */
    private fun resolveTask(): Pair<Task, String> {
        val t = task.value
        if (t != Task.Auto) return t to "scelta da te"
        val title = normalize(nextEventTitle.value)
        if (nextEventSoon.value && title.isNotEmpty()) {
            if (listOf("gara", "wsk", "kart", "trofeo", "circuito", "race").any { title.contains(it) }) return Task.Gara to "dal calendario"
            if (listOf("ripres", "set", "shoot", "video", "foto", "sopralluogo").any { title.contains(it) }) return Task.Set to "dal calendario"
        }
        if (hotspot.value) return Task.Ufficio to "hotspot attivo"
        if (headphones.value) return Task.Relax to "cuffie collegate"
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (h in 8..18) Task.Ufficio to "dall'ora" else Task.Relax to "dall'ora"
    }

    private fun find(spec: String): AppEntry? {
        val list = apps.value
        return if (spec.startsWith("pkg:")) list.firstOrNull { it.pkg == spec.removePrefix("pkg:") }
        else list.firstOrNull { it.label.equals(spec.removePrefix("label:"), ignoreCase = true) }
    }

    private fun defaults(t: Task): List<String> = when (t) {
        Task.Ufficio -> listOf(
            "label:AndreaOS", "pkg:com.google.android.gm", "pkg:com.google.android.apps.docs", "pkg:com.google.android.calendar",
            "pkg:com.google.android.apps.docs.editors.docs", "pkg:com.google.android.apps.docs.editors.sheets",
            "pkg:com.whatsapp", "pkg:com.whatsapp.w4b", "pkg:com.mi.android.globalFileexplorer", "pkg:com.android.chrome",
        )
        Task.Set -> listOf("pkg:com.android.camera", "pkg:dji.go.v5", "pkg:jp.co.sony.ips.portalapp", "pkg:com.miui.gallery", "pkg:com.google.android.apps.photos")
        Task.Gara -> listOf("label:Race Tracker", "label:RT Prova", "pkg:com.android.camera", "pkg:dji.go.v5", "pkg:com.miui.gallery")
        Task.Relax -> listOf(
            "pkg:com.instagram.android", "pkg:com.apple.android.music", "pkg:com.google.android.youtube", "pkg:com.netflix.mediaclient",
            "pkg:com.zhiliaoapp.musically", "pkg:com.facebook.katana", "pkg:com.android.chrome",
        )
        Task.Auto -> emptyList()
    }

    private fun activityApps(t: Task): List<AppEntry> {
        val custom = taskLists.value[t.name].orEmpty()
        if (custom.isNotEmpty()) {
            val byPkg = apps.value.associateBy { it.pkg }
            return custom.mapNotNull { byPkg[it] }
        }
        val out = mutableListOf<AppEntry>()
        val ess = pinned.value.toSet()
        if (task.value == Task.Auto) {
            Usage.top(this, 4).forEach { pkg ->
                if (pkg !in ess) apps.value.firstOrNull { it.pkg == pkg }?.let { out += it }
            }
        }
        defaults(t).forEach { spec ->
            find(spec)?.let { a -> if (a.pkg !in ess && out.none { it.pkg == a.pkg }) out += a }
        }
        return out.take(4)
    }

    private fun search(query: String): List<Hit> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val cmdHits = commands
            .filter { normalize(it.label).contains(q) }
            .map { c -> Hit(c.label, null, "Comando", false, null) { c.run() } }
        val appHits = apps.value
            .filter { it.search.contains(q) }
            .sortedBy { if (it.search.startsWith(q)) 0 else 1 }
            .map { a -> Hit(a.label, a.icon, "App", a.pkg in newPkgs.value, a) { launch(a) } }
        val calc = Calc.evaluate(query)?.let { v -> listOf(Hit("= $v", null, "Calcolo", false, null) { copy(v) }) }.orEmpty()
        val contactHits = contacts.value
            .filter { it.search.contains(q) }
            .take(6)
            .map { ct ->
                Hit(
                    ct.name, null, "Contatto", false, null,
                    altLabel = "WhatsApp",
                    alt = { safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + Contacts.waNumber(ct.number))), "WhatsApp non disponibile") },
                ) { safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ct.number))), "Telefono non disponibile") }
            }
        val web = listOf(Hit("Cerca sul web: $query", null, "Web", false, null) { webSearch(query) })
        return calc + appHits + contactHits + cmdHits + web
    }

    private fun letterOf(a: AppEntry): String {
        val c = a.search.firstOrNull() ?: return "#"
        return if (c in 'a'..'z') c.uppercaseChar().toString() else "#"
    }

    // ---------- Interfaccia ----------

    @Composable
    private fun Root() {
        var searchOpen by remember { mutableStateOf(false) }
        var drawerOpen by remember { mutableStateOf(false) }
        var railLetter by remember { mutableStateOf<String?>(null) }
        val tick = resetTick.intValue

        LaunchedEffect(tick) {
            searchOpen = false
            drawerOpen = false
            railLetter = null
        }
        LaunchedEffect(tick) { editMode.value = false; pickFor.value = null }
        LaunchedEffect(editMode.value) { if (!editMode.value) { cellBounds.clear(); dragKey.value = null } }
        BackHandler(enabled = searchOpen || drawerOpen || railLetter != null || editMode.value || pickFor.value != null) {
            when {
                pickFor.value != null -> pickFor.value = null
                railLetter != null -> railLetter = null
                editMode.value && !searchOpen && !drawerOpen -> editMode.value = false
                searchOpen -> searchOpen = false
                else -> drawerOpen = false
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x99050506), Color(0xF2050506))))
        ) {
            // Luce calda d'ambiente
            Box(
                Modifier
                    .offset(x = (-140).dp, y = (-160).dp)
                    .size(460.dp)
                    .background(Brush.radialGradient(listOf(Accent.copy(alpha = 0.22f), Color.Transparent)))
            )

            val enter = remember { Animatable(1f) }
            LaunchedEffect(enterTick.intValue) {
                enter.snapTo(0f)
                enter.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val v = enter.value
                        alpha = 0.2f + 0.8f * v
                        scaleX = 0.94f + 0.06f * v
                        scaleY = 0.94f + 0.06f * v
                        translationY = (1f - v) * 60f
                    }
                    .systemBarsPadding()
                    .padding(start = 20.dp, end = 52.dp, top = 12.dp, bottom = 16.dp)
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { editMode.value = true }) }
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (!editMode.value) {
                                    if (total < -120f) drawerOpen = true
                                    if (total > 120f) expandNotifications()
                                }
                            },
                        ) { _, dy -> total += dy }
                    }
                    .pointerInput(Unit) {
                        // Scorri verso sinistra: pagina Widget
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = { if (!editMode.value && total < -120f) widgetsOpen.value = true },
                        ) { _, dx -> total += dx }
                    }
            ) {
                UpdateBanner()
                if (editMode.value) EditBar() else TaskChips()
                Spacer(Modifier.height(20.dp))
                ClockBlock()
                Spacer(Modifier.weight(1f))
                Essentials()
                Spacer(Modifier.height(18.dp))
                ActivityRow()
                Spacer(Modifier.height(14.dp))
                MusicRow()
                Spacer(Modifier.height(14.dp))
                BottomBar { searchOpen = true }
            }

            Rail(railLetter) { railLetter = it }

            AnimatedVisibility(
                visible = widgetsOpen.value,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) { WidgetsPage(widgets) { widgetsOpen.value = false } }

            AnimatedVisibility(
                visible = searchOpen,
                enter = fadeIn() + slideInVertically { it / 6 },
                exit = fadeOut(),
            ) { SearchScreen { searchOpen = false } }

            AnimatedVisibility(
                visible = drawerOpen,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) { Drawer(null) { drawerOpen = false } }

            AnimatedVisibility(
                visible = pickFor.value != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Drawer(pickFor.value) { pickFor.value = null }
            }
        }
    }

    @Composable
    private fun EditBar() {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(34.dp)) {
            Text("MODIFICA · trascina per spostare, ✕ per togliere", fontFamily = Mono, fontSize = 10.sp, color = Accent, modifier = Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(17.dp)).background(Ink).clickable { editMode.value = false }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text("Fine", color = Night, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
        }
    }

    @Composable
    private fun EditControls(target: String, pkg: String) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("✕" to 0).forEach { (g, d) ->
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0x22FFFFFF))
                        .clickable { cellBounds.remove("$target|$pkg"); editList(target) { l -> if (d == 0) l - pkg else move(l, pkg, d) } },
                    contentAlignment = Alignment.Center,
                ) { Text(g, fontSize = 13.sp, color = if (d == 0) Color(0xFFFF8A80) else Ink) }
            }
        }
    }

    @Composable
    private fun AddTile(target: String, sizeDp: Int) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { pickFor.value = target }.padding(vertical = 4.dp),
        ) {
            Box(
                Modifier.size(sizeDp.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, Accent, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("+", fontSize = 26.sp, color = Accent, fontWeight = FontWeight.Light) }
            Spacer(Modifier.height(5.dp))
            Text("Aggiungi", fontSize = 11.sp, color = Accent)
        }
    }

    @Composable
    private fun TaskChips() {
        val current = task.value
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Task.values().forEach { t ->
                val on = t == current
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(if (on) Ink else Color.Transparent)
                        .border(1.dp, if (on) Ink else Color(0x24FFFFFF), RoundedCornerShape(17.dp))
                        .clickable { task.value = t; usageTick.intValue = usageTick.intValue + 1 }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t.label, fontFamily = Mono, fontSize = 11.sp, color = if (on) Night else Muted)
                }
            }
        }
    }

    @Composable
    private fun ClockBlock() {
        var now by remember { mutableStateOf(Date()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = Date()
                delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
        Text(
            SimpleDateFormat("HH:mm", Locale.ITALY).format(now),
            fontSize = 88.sp, fontWeight = FontWeight.Light, letterSpacing = (-4).sp, lineHeight = 86.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                SimpleDateFormat("EEEE d MMMM", Locale.ITALY).format(now).uppercase(Locale.ITALY),
                fontFamily = Mono, fontSize = 12.sp, letterSpacing = 2.sp, color = Muted, modifier = Modifier.weight(1f),
            )
            Text(
                "Widget", color = Accent, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { widgetsOpen.value = true }.padding(6.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        when {
            !weatherOk.value -> InfoLine("Mostra il meteo") { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
            weather.value != null -> InfoLine(weather.value!!) { webSearch("meteo") }
        }
        nextAlarm.value?.let { InfoLine(it) { openAlarms() } }
        when {
            !calendarOk.value -> InfoLine("Mostra i tuoi eventi") { askCalendar.launch(Manifest.permission.READ_CALENDAR) }
            nextEvent.value != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) { InfoLine(nextEvent.value!!) { launchPkg("com.google.android.calendar", "Calendar") } }
                if (nextEventPlace.value.isNotBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Indicazioni", color = Accent, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { openMaps(nextEventPlace.value) }.padding(6.dp),
                    )
                }
            }
            else -> InfoLine("Nessun evento in arrivo") { launchPkg("com.google.android.calendar", "Calendar") }
        }
    }

    @Composable
    private fun InfoLine(text: String, onClick: () -> Unit) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(vertical = 4.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Accent))
            Spacer(Modifier.width(10.dp))
            Text(text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun Essentials() {
        val byPkg = apps.value.associateBy { it.pkg }
        val list = pinned.value.mapNotNull { byPkg[it] }
        val edit = editMode.value
        if (list.isEmpty() && !edit) return
        Text("ESSENZIALI", fontFamily = Mono, fontSize = 11.sp, letterSpacing = 2.sp, color = Dim)
        Spacer(Modifier.height(10.dp))
        val count = list.size + if (edit) 1 else 0
        val cols = if (count > 8) 5 else 4
        val iconDp = if (cols == 5) 46 else 52
        val cells: List<AppEntry?> = list + if (edit) listOf(null) else emptyList()
        cells.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                row.forEach { a ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (a == null) AddTile("ess", iconDp) else AppIcon(a, iconDp, true, if (edit) "ess" else null)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    @Composable
    private fun ActivityRow() {
        val tick = usageTick.intValue
        val (t, why) = resolveTask()
        val list = remember(t, apps.value, pinned.value, tick, taskLists.value) { activityApps(t) }
        val edit = editMode.value
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Glass)
                .border(1.dp, GlassLine, shape)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ATTIVITÀ · ${t.title}", fontFamily = Mono, fontSize = 11.sp, letterSpacing = 2.sp, color = Accent, modifier = Modifier.weight(1f))
                Text(why, fontFamily = Mono, fontSize = 10.sp, color = Dim)
            }
            Spacer(Modifier.height(10.dp))
            val cells: List<AppEntry?> = list + if (edit) listOf(null) else emptyList()
            cells.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { a ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (a == null) AddTile(t.name, 44) else AppIcon(a, 44, true, if (edit) t.name else null)
                        }
                    }
                    repeat((4 - row.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun AppIcon(a: AppEntry, sizeDp: Int, label: Boolean, editTarget: String? = null) {
        var menu by remember { mutableStateOf(false) }
        val bounds = remember { mutableStateOf<Rect?>(null) }
        Box {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned {
                        val b = it.boundsInWindow()
                        bounds.value = b
                        if (editTarget != null) cellBounds["$editTarget|${a.pkg}"] = b
                    }
                    .zIndex(if (dragKey.value == "$editTarget|${a.pkg}") 1f else 0f)
                    .graphicsLayer {
                        val me = "$editTarget|${a.pkg}"
                        val b = bounds.value
                        if (editTarget != null && dragKey.value == me && b != null) {
                            translationX = dragPos.value.x - b.center.x
                            translationY = dragPos.value.y - b.center.y
                            scaleX = 1.12f
                            scaleY = 1.12f
                            alpha = 0.9f
                        }
                    }
                    .pointerInput(editTarget, a.pkg) {
                        if (editTarget == null) return@pointerInput
                        val me = "$editTarget|${a.pkg}"
                        detectDragGestures(
                            onDragStart = { off ->
                                bounds.value?.let { b ->
                                    dragKey.value = me
                                    dragPos.value = Offset(b.left + off.x, b.top + off.y)
                                }
                            },
                            onDragEnd = {
                                // Lascia l'app sulla posizione dell'icona sotto il dito
                                val over = dropKey.value?.substringAfter("|")
                                if (over != null) editList(editTarget) { l -> moveTo(l, a.pkg, l.indexOf(over)) }
                                dragKey.value = null
                                dropKey.value = null
                            },
                            onDragCancel = { dragKey.value = null; dropKey.value = null },
                        ) { change, amount ->
                            change.consume()
                            dragPos.value = dragPos.value + amount
                            dropKey.value = cellBounds.entries.firstOrNull { (k, rect) ->
                                k.startsWith("$editTarget|") && k != me && rect.contains(dragPos.value)
                            }?.key
                        }
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { if (editTarget == null) { markFrom(bounds.value); launch(a) } },
                        onLongClick = { if (editTarget == null) menu = true },
                    )
                    .padding(vertical = 4.dp),
            ) {
                val isDrop = editTarget != null && dropKey.value == "$editTarget|${a.pkg}"
                Image(
                    a.icon, contentDescription = a.label,
                    modifier = Modifier
                        .size(sizeDp.dp)
                        .then(if (isDrop) Modifier.border(2.dp, Accent, RoundedCornerShape(14.dp)) else Modifier),
                )
                if (editTarget != null) {
                    Spacer(Modifier.height(4.dp))
                    EditControls(editTarget, a.pkg)
                } else if (label) {
                    Spacer(Modifier.height(5.dp))
                    Text(a.label, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            AppMenu(a, menu) { menu = false }
        }
    }

    @Composable
    private fun Chevron() {
        Canvas(Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            drawPath(
                Path().apply { moveTo(w * 0.35f, h * 0.15f); lineTo(w * 0.75f, h * 0.5f); lineTo(w * 0.35f, h * 0.85f) },
                Dim, style = Stroke(width = w * 0.14f),
            )
        }
    }

    @Composable
    private fun MusicRow() {
        val np = playing.value
        val isPlaying = playOverride.value ?: (np?.playing == true || musicActive.value)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wave(isPlaying)
            Spacer(Modifier.width(12.dp))
            val label = when {
                !mediaOk.value -> "Attiva il controllo musica"
                np != null && np.title.isNotBlank() -> if (np.artist.isNotBlank()) "${np.title} — ${np.artist}" else np.title
                else -> "Apple Music · tocca per riprendere"
            }
            Text(
                label, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        when {
                            !mediaOk.value -> openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            np != null -> launchPkg(np.pkg, "L'app musicale")
                            else -> launchPkg("com.apple.android.music", "Apple Music")
                        }
                    }
                    .padding(vertical = 8.dp),
            )
            MediaButton(Glyph.Prev, false) { mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
            MediaButton(if (isPlaying) Glyph.Pause else Glyph.Play, true) {
                playOverride.value = !isPlaying
                playOverrideAt = android.os.SystemClock.uptimeMillis()
                mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            }
            MediaButton(Glyph.Next, false) { mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
        }
    }

    @Composable
    private fun Wave(active: Boolean) {
        val t = rememberInfiniteTransition(label = "wave")
        val speeds = listOf(900, 1150, 800, 1300, 1000)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(18.dp)) {
            speeds.forEach { ms ->
                val v by t.animateFloat(
                    initialValue = 0.25f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse),
                    label = "bar",
                )
                val hgt = if (active) v else 0.25f
                Box(Modifier.width(3.dp).fillMaxHeight(hgt).clip(RoundedCornerShape(2.dp)).background(Accent))
            }
        }
    }

    private enum class Glyph { Prev, Play, Pause, Next }

    @Composable
    private fun MediaButton(g: Glyph, primary: Boolean, onClick: () -> Unit) {
        val fg = if (primary) Night else Ink
        Box(
            Modifier
                .size(if (primary) 40.dp else 36.dp)
                .clip(CircleShape)
                .background(if (primary) Ink else Color.Transparent)
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(13.dp)) {
                val w = size.width
                val h = size.height
                when (g) {
                    Glyph.Play -> drawPath(Path().apply { moveTo(w * 0.2f, 0f); lineTo(w, h / 2); lineTo(w * 0.2f, h); close() }, fg)
                    Glyph.Pause -> {
                        drawRect(fg, Offset(w * 0.15f, 0f), androidx.compose.ui.geometry.Size(w * 0.25f, h))
                        drawRect(fg, Offset(w * 0.6f, 0f), androidx.compose.ui.geometry.Size(w * 0.25f, h))
                    }
                    Glyph.Next -> {
                        drawPath(Path().apply { moveTo(0f, 0f); lineTo(w * 0.75f, h / 2); lineTo(0f, h); close() }, fg)
                        drawLine(fg, Offset(w * 0.9f, 0f), Offset(w * 0.9f, h), strokeWidth = w * 0.16f)
                    }
                    Glyph.Prev -> {
                        drawPath(Path().apply { moveTo(w, 0f); lineTo(w * 0.25f, h / 2); lineTo(w, h); close() }, fg)
                        drawLine(fg, Offset(w * 0.1f, 0f), Offset(w * 0.1f, h), strokeWidth = w * 0.16f)
                    }
                }
            }
        }
    }

    @Composable
    private fun BottomBar(onSearch: () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, GlassLine, RoundedCornerShape(28.dp))
                    .clickable { onSearch() }
                    .padding(horizontal = 18.dp),
            ) {
                SearchGlyph()
                Spacer(Modifier.width(10.dp))
                Text("Cerca", fontSize = 15.sp, color = Dim, maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            AgendaKey()
            Spacer(Modifier.width(12.dp))
            ShazamOrb()
        }
    }

    @Composable
    private fun SearchGlyph() {
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            drawCircle(Muted, radius = w * 0.32f, center = Offset(w * 0.42f, w * 0.42f), style = Stroke(width = w * 0.11f))
            drawLine(Muted, Offset(w * 0.66f, w * 0.66f), Offset(w * 0.95f, w * 0.95f), strokeWidth = w * 0.11f)
        }
    }

    @Composable
    private fun AgendaKey() {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Ink)
                .combinedClickable(onClickLabel = "Agenda vocale", onLongClickLabel = "Cambia link Agenda", onLongClick = { saveAgendaLink() }) { openAgenda() },
            contentAlignment = Alignment.Center,
        ) {
            // Microfono
            Canvas(Modifier.size(24.dp)) {
                val w = size.width
                val line = w * 0.09f
                drawRoundRect(
                    Night, Offset(w * 0.36f, w * 0.06f), androidx.compose.ui.geometry.Size(w * 0.28f, w * 0.5f),
                    androidx.compose.ui.geometry.CornerRadius(w * 0.14f),
                )
                drawArc(
                    Night, 0f, 180f, false, Offset(w * 0.22f, w * 0.14f), androidx.compose.ui.geometry.Size(w * 0.56f, w * 0.56f),
                    style = Stroke(width = line),
                )
                drawLine(Night, Offset(w * 0.5f, w * 0.7f), Offset(w * 0.5f, w * 0.92f), strokeWidth = line)
                drawLine(Night, Offset(w * 0.32f, w * 0.92f), Offset(w * 0.68f, w * 0.92f), strokeWidth = line)
            }
        }
    }

    @Composable
    private fun ShazamOrb() {
        val t = rememberInfiniteTransition(label = "orb")
        val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "pulse")
        val extra = with(LocalDensity.current) { 18.dp.toPx() }
        Box(
            Modifier
                .size(56.dp)
                .drawBehind {
                    drawCircle(Accent.copy(alpha = 0.45f * (1f - p)), radius = size.minDimension / 2 + extra * p)
                }
                .clip(CircleShape)
                .background(Accent)
                .clickable { launchPkg("com.shazam.android", "Shazam") },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(22.dp)) {
                val w = size.width
                val xs = listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)
                val hs = listOf(0.1f, 0.35f, 0.6f, 0.35f, 0.1f)
                xs.forEachIndexed { i, x ->
                    val half = w * hs[i]
                    drawLine(Night, Offset(w * x, w / 2 - half), Offset(w * x, w / 2 + half), strokeWidth = w * 0.1f)
                }
            }
        }
    }

    /** La fila di lettere: scorri col pollice, scegli la lettera, poi spostati a sinistra sull'app e lascia. */
    @Composable
    private fun Rail(letter: String?, onLetter: (String?) -> Unit) {
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        val all = apps.value
        val letters = remember(all) { all.map { letterOf(it) }.distinct().sorted() }
        val groups = remember(all) { all.groupBy { letterOf(it) } }
        var hover by remember { mutableIntStateOf(-1) }
        val latestLetter by rememberUpdatedState(letter)
        val rowPx = with(density) { 52.dp.toPx() }
        val headerPx = with(density) { 56.dp.toPx() }
        val leftLimit = with(density) { (-28).dp.toPx() }

        if (letter != null) {
            // Tocca ovunque fuori dal pannello per chiudere
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onLetter(null) }
            )
        }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(top = 150.dp, bottom = 150.dp)
        ) {
            val railH = constraints.maxHeight.toFloat()
            val n = letters.size.coerceAtLeast(1)
            val list = letter?.let { groups[it] }.orEmpty().take(8)
            val idx = letter?.let { letters.indexOf(it) } ?: 0
            val panelH = headerPx + rowPx * list.size
            val centerY = (idx + 0.5f) * railH / n
            val panelTop = (centerY - headerPx / 2).coerceIn(0f, (railH - panelH).coerceAtLeast(0f))

            if (letter != null) {
                Column(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, panelTop.roundToInt()) }
                        .padding(end = 50.dp)
                        .width(230.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xF0161619))
                        .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp)
                ) {
                    Row(Modifier.height(56.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(letter, fontSize = 30.sp, fontWeight = FontWeight.Light, color = Accent, modifier = Modifier.weight(1f))
                        Text("${groups[letter]?.size ?: 0}", fontFamily = Mono, fontSize = 11.sp, color = Dim)
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { onLetter(null) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(Modifier.size(14.dp)) {
                                val w = size.width
                                drawLine(Muted, Offset(0f, 0f), Offset(w, w), strokeWidth = w * 0.14f)
                                drawLine(Muted, Offset(w, 0f), Offset(0f, w), strokeWidth = w * 0.14f)
                            }
                        }
                    }
                    list.forEachIndexed { i, a ->
                        RailRow(a, i == hover) { onLetter(null) }
                    }
                }
            }

            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(40.dp)
                    .fillMaxHeight()
                    .pointerInput(letters, groups) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var current: String? = null
                            var target = -1
                            fun track(pos: Offset) {
                                if (pos.x >= leftLimit) {
                                    val i = ((pos.y / size.height) * letters.size).toInt().coerceIn(0, letters.size - 1)
                                    val l = letters.getOrNull(i)
                                    if (l != null && l != current) {
                                        current = l
                                        onLetter(l)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    target = -1
                                } else {
                                    val cnt = (current?.let { groups[it]?.size } ?: 0).coerceAtMost(8)
                                    val ci = current?.let { letters.indexOf(it) } ?: 0
                                    val cy = (ci + 0.5f) * size.height / letters.size
                                    val ph = headerPx + rowPx * cnt
                                    val top = (cy - headerPx / 2).coerceIn(0f, (size.height - ph).coerceAtLeast(0f))
                                    val r = ((pos.y - top - headerPx) / rowPx).toInt()
                                    val nt = if (pos.y >= top + headerPx && r in 0 until cnt) r else -1
                                    if (nt != target && nt >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    target = nt
                                }
                                hover = target
                            }
                            val before = latestLetter
                            var moved = false
                            track(down.position)
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull() ?: break
                                if (!ch.pressed) break
                                if ((ch.position - down.position).getDistance() > 12f) moved = true
                                track(ch.position)
                                ch.consume()
                            }
                            val l = current
                            if (target >= 0 && l != null) {
                                groups[l]?.getOrNull(target)?.let { a -> onLetter(null); launch(a) }
                            }
                            if (!moved && target < 0 && before != null && before == current) onLetter(null)
                            hover = -1
                        }
                    },
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                letters.forEach { l ->
                    val on = l == letter
                    Text(
                        l,
                        fontFamily = Mono,
                        fontSize = if (on) 17.sp else 11.sp,
                        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                        color = if (on) Accent else Dim,
                    )
                }
            }
        }
    }

    @Composable
    private fun SearchField(value: String, hint: String, focus: FocusRequester?, onChange: (String) -> Unit, onGo: () -> Unit) {
        val shape = RoundedCornerShape(28.dp)
        var mod = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(Color(0x14FFFFFF))
            .border(1.dp, GlassLine, shape)
            .padding(horizontal = 18.dp)
        if (focus != null) mod = mod.focusRequester(focus)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Ink, fontSize = 16.sp, fontFamily = Grotesk),
            cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = mod,
            decorationBox = { inner ->
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    SearchGlyph()
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(hint, color = Dim, fontSize = 16.sp)
                        inner()
                    }
                }
            },
        )
    }

    @Composable
    private fun SearchScreen(onClose: () -> Unit) {
        var query by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        val results = remember(query, apps.value, newPkgs.value, contacts.value) { search(query) }
        LaunchedEffect(Unit) {
            delay(80)
            try { focus.requestFocus() } catch (e: Exception) { }
        }
        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xF2050506))
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    SearchField(query, "App, contatti, calcoli, web", focus, { query = it }) { results.firstOrNull()?.let { h -> onClose(); h.run() } }
                }
                Text(
                    "Chiudi", color = Accent, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onClose() }.padding(12.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (query.isBlank()) {
                    if (!contactsOk.value) {
                        item { HitRow(Hit("Cerca anche nei contatti", null, "Permesso", false, null) { askContacts.launch(Manifest.permission.READ_CONTACTS) }) }
                    }
                    item { SectionLabel("COMANDI") }
                    items(commands) { c -> HitRow(Hit(c.label, null, "Comando", false, null) { onClose(); c.run() }) }
                } else {
                    items(results) { h -> HitRow(h.copy(run = { onClose(); h.run() })) }
                    if (results.isEmpty()) {
                        item { Text("Nessun risultato", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(12.dp)) }
                    }
                }
            }
        }
    }

    @Composable
    private fun RailRow(a: AppEntry, highlighted: Boolean, close: () -> Unit) {
        var menu by remember { mutableStateOf(false) }
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (highlighted) Color(0x26E8A33D) else Color.Transparent)
                    .combinedClickable(onClick = { close(); launch(a) }, onLongClick = { menu = true })
                    .padding(horizontal = 8.dp),
            ) {
                Image(a.icon, contentDescription = null, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text(a.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            AppMenu(a, menu) { menu = false }
        }
    }

    @Composable
    private fun AppMenu(a: AppEntry, open: Boolean, onDismiss: () -> Unit) {
        DropdownMenu(
            expanded = open,
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(16.dp),
            containerColor = Color(0xFF1C1C1F),
            modifier = Modifier.border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(16.dp)),
        ) {
            val isPinned = a.pkg in pinned.value
            DropdownMenuItem(
                text = { Text(if (isPinned) "Rimuovi dagli essenziali" else "Aggiungi agli essenziali", color = Ink, fontSize = 15.sp) },
                onClick = {
                    togglePin(a.pkg)
                    toast(if (isPinned) "Tolta dagli essenziali" else "Aggiunta agli essenziali")
                    onDismiss()
                },
            )
            listOf(Task.Ufficio, Task.Set, Task.Gara, Task.Relax).forEach { t ->
                val inside = a.pkg in currentTaskList(t)
                DropdownMenuItem(
                    text = { Text(if (inside) "Togli da ${t.label}" else "Aggiungi a ${t.label}", color = Ink, fontSize = 15.sp) },
                    onClick = {
                        editList(t.name) { l -> if (a.pkg in l) l - a.pkg else l + a.pkg }
                        toast(if (inside) "Tolta da ${t.label}" else "Aggiunta a ${t.label}")
                        onDismiss()
                    },
                )
            }
            DropdownMenuItem(text = { Text("Info app", color = Ink, fontSize = 15.sp) }, onClick = { appInfo(a.pkg); onDismiss() })
            DropdownMenuItem(text = { Text("Disinstalla", color = Color(0xFFFF8A80), fontSize = 15.sp) }, onClick = { uninstall(a.pkg); onDismiss() })
        }
    }

    @Composable
    private fun HitRow(h: Hit) {
        var menu by remember { mutableStateOf(false) }
        val bounds = remember { mutableStateOf<Rect?>(null) }
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { bounds.value = it.boundsInWindow() }
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = { markFrom(bounds.value); h.run() }, onLongClick = { if (h.app != null) menu = true })
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                if (h.icon != null) {
                    Image(h.icon, contentDescription = null, modifier = Modifier.size(40.dp))
                } else {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1F)),
                        contentAlignment = Alignment.Center,
                    ) { Text(h.label.take(1), color = Accent, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.width(14.dp))
                Text(h.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (h.isNew) {
                    Text(
                        "Nuova", color = Night, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Accent).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (h.alt != null) {
                    Text(
                        h.altLabel, color = Accent, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Accent, RoundedCornerShape(10.dp))
                            .clickable { h.alt.invoke() }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(h.kind, fontFamily = Mono, color = Dim, fontSize = 11.sp)
            }
            if (h.app != null) AppMenu(h.app, menu) { menu = false }
        }
    }

    @Composable
    private fun Drawer(pick: String?, onClose: () -> Unit) {
        var q by remember { mutableStateOf("") }
        val all = apps.value
        val nq = normalize(q)
        val shown = if (nq.isEmpty()) all else all.filter { it.search.contains(nq) }
        val fresh = shown.filter { it.pkg in newPkgs.value }
        val rest = shown.filter { it.pkg !in newPkgs.value }

        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xF5050506))
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = { if (total > 120f) onClose() },
                        ) { _, dy -> total += dy }
                    }
                    .padding(vertical = 16.dp),
            ) {
                Text(if (pick == null) "Tutte le app" else "Scegli un'app", fontSize = 24.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                Text(
                    "Chiudi", color = Accent, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onClose() }.padding(10.dp),
                )
            }
            val act: (AppEntry) -> Unit = { a ->
                if (pick == null) launch(a) else { editList(pick) { l -> if (a.pkg in l) l else l + a.pkg }; onClose() }
            }
            SearchField(q, "Cerca tra ${all.size} app", null, { q = it }) { shown.firstOrNull()?.let { act(it) } }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (fresh.isNotEmpty()) {
                    item { SectionLabel("NUOVE") }
                    items(fresh, key = { "n" + it.key }) { a -> HitRow(Hit(a.label, a.icon, "", true, a) { act(a) }) }
                    item { SectionLabel("TUTTE") }
                }
                items(rest, key = { it.key }) { a -> HitRow(Hit(a.label, a.icon, "", false, a) { act(a) }) }
            }
        }
    }

    @Composable
    private fun SectionLabel(t: String) {
        Text(
            t, fontFamily = Mono, color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
            modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
        )
    }

    companion object {
        const val EXTRA_WIDGETS = "it.andreadeangelis.launcher.WIDGETS"
    }
}
