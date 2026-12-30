package com.example.netcellanalyzer

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Format(val label: String, val extension: String, val type: String) {
    CSV("CSV", "csv", "text/csv"),
    KML("KML", "kml", "application/vnd.google-earth.kml+xml"),
    PDF("PDF", "pdf", "application/pdf"),
}

class LogModel(private val app: Application) : AndroidViewModel(app) {
    /** Null until the first load has finished. */
    var entries by mutableStateOf<List<Entry>?>(null)
        private set
    /** One or two surveys, in the order they were chosen. */
    var chosen by mutableStateOf<List<Long>>(emptyList())
        private set
    var exporting by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)

    private val store = SurveyStore(app)
    private val cache = HashMap<Session, Entry>()

    fun refresh() {
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) {
                store.finished().map { s -> cache[s] ?: Entry(s, store.points(s.id)) }
            }
            cache.clear()
            fresh.associateByTo(cache) { it.session }
            entries = fresh
            chosen = chosen.filter { id -> fresh.any { it.session.id == id } }
                .ifEmpty { fresh.take(1).map { it.session.id } }
        }
    }

    /** A third survey takes the place of the one chosen last. */
    fun toggle(id: Long) {
        chosen = when {
            id in chosen -> if (chosen.size > 1) chosen - id else chosen
            chosen.size < 2 -> chosen + id
            else -> listOf(chosen[0], id)
        }
    }

    fun rename(entry: Entry, name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.rename(entry.session.id, name.trim().ifEmpty { null }) }
            refresh()
        }
    }

    fun delete(entry: Entry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(entry.session.id) }
            Recorder.forget(entry.session)
            refresh()
        }
    }

    /** Writes the file, then lets the person choose where it goes. */
    fun export(format: Format, picked: List<Entry>, send: (Intent) -> Unit) {
        if (exporting) return
        exporting = true
        viewModelScope.launch {
            val file = try {
                withContext(Dispatchers.IO) {
                    val folder = File(app.cacheDir, "exports")
                    folder.deleteRecursively() // earlier exports hold locations, so none pile up
                    folder.mkdirs()
                    val surveys = picked.sortedBy { it.session.started }
                        .map { it to store.points(it.session.id) }
                    val name = surveys.joinToString(" and ") { it.first.name }
                        .replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(60).ifEmpty { "Survey" }
                    File(folder, "$name.${format.extension}").also { file ->
                        when (format) {
                            Format.CSV -> file.writeText(csv(surveys))
                            Format.KML -> file.writeText(kml(surveys))
                            Format.PDF -> file.outputStream().use { Report(app).write(surveys, it) }
                        }
                    }
                }
            } catch (e: java.io.IOException) { // most likely the storage is full
                failed = true
                null
            }
            exporting = false
            if (file == null) return@launch
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.exports", file)
            send(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(format.type)
                .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, file.name)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
                    clipData = android.content.ClipData.newRawUri(file.name, uri)
                }, null))
        }
    }
}
