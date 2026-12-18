package it.andreadeangelis.launcher

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast

/** Risponde ad "Aggiungi a schermata Home" delle altre app: conferma e mette il widget sulla pagina Widget. */
class PinWidgetActivity : Activity() {

    private var request: LauncherApps.PinItemRequest? = null
    private var info: AppWidgetProviderInfo? = null
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val host by lazy { AppWidgetHost(applicationContext, WidgetStore.HOST_ID) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val r = getSystemService(LauncherApps::class.java)?.getPinItemRequest(intent)
        val i = if (r != null && r.isValid && r.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET) r.getAppWidgetProviderInfo(this) else null
        if (r == null || i == null) {
            finish()
            return
        }
        request = r
        info = i
        widgetId = savedInstanceState?.getInt(KEY_ID, widgetId) ?: widgetId
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) return // in attesa della risposta di Android
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Aggiungere il widget?")
            .setMessage("${i.loadLabel(packageManager)}\nLo trovi nella pagina Widget del launcher.")
            .setPositiveButton("Aggiungi") { _, _ -> bind() }
            .setNegativeButton("Annulla") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ID, widgetId)
    }

    private fun bind() {
        val i = info ?: return finish()
        widgetId = host.allocateAppWidgetId()
        if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, i.profile, i.provider, null)) {
            complete()
            return
        }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, i.profile)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(ask, REQ_BIND)
        } catch (e: Exception) {
            cancel()
        }
    }

    @Deprecated("Serve per la richiesta di permesso dei widget")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BIND) if (resultCode == RESULT_OK) complete() else cancel()
    }

    private fun complete() {
        val extras = Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId) }
        val ok = try { request?.accept(extras) == true } catch (e: Exception) { false }
        if (!ok) return cancel()
        WidgetStore.add(this, widgetId, info)
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_WIDGETS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    private fun cancel() {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) host.deleteAppWidgetId(widgetId)
        Toast.makeText(this, "Widget non aggiunto", Toast.LENGTH_SHORT).show()
        finish()
    }

    private companion object {
        const val KEY_ID = "widgetId"
        const val REQ_BIND = 7311
    }
}
