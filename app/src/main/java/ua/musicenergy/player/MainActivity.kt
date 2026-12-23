package ua.musicenergy.player

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private val gold = Color.rgb(255, 196, 45)
    private val blue = Color.rgb(5, 28, 90)
    private val tracks = mutableListOf<Track>()
    private val folders = mutableListOf<Folder>()
    private var player: MediaPlayer? = null
    private var current = -1
    private var currentFolder = "Усі пісні"
    private lateinit var list: LinearLayout
    private lateinit var now: TextView
    private lateinit var disc: TextView
    private lateinit var play: Button
    private lateinit var root: LinearLayout
    private val pickAudio = 10
    private val pickCover = 11

    data class Track(val uri: String, val name: String, var folder: String = "Усі пісні", var favorite: Boolean = false)
    data class Folder(val name: String, var cover: String = "")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        buildUi()
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float = 16f): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
    }
    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text; setTextColor(Color.BLACK); setBackgroundColor(gold); setOnClickListener { action() }
    }
    private fun buildUi() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(18), dp(14), dp(12)); setBackgroundColor(blue) }
        val title = label("♫ MusicEnergy.UA ♫", 27f).apply { setTextColor(gold); typeface = Typeface.DEFAULT_BOLD }
        root.addView(title, LinearLayout.LayoutParams(-1, dp(58)))
        root.addView(label("УКРАЇНСЬКІ ПІСНІ • ОФЛАЙН", 12f), LinearLayout.LayoutParams(-1, dp(28)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(button("＋ Пісні") { chooseAudio() }, LinearLayout.LayoutParams(0, dp(50), 1f))
        actions.addView(button("＋ Папка") { addFolder() }, LinearLayout.LayoutParams(0, dp(50), 1f))
        root.addView(actions)
        val folderRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        folderRow.addView(button("Усі пісні") { currentFolder = "Усі пісні"; render() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        folderRow.addView(button("♥ Обрані") { currentFolder = "♥ Обрані"; render() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(folderRow)
        val folderScroll = HorizontalScrollView(this)
        val folderBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        folders.forEach { f -> folderBar.addView(button(f.name) { currentFolder = f.name; render() }) }
        folderScroll.addView(folderBar); root.addView(folderScroll, LinearLayout.LayoutParams(-1, dp(48)))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this); scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val playerPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(4)) }
        disc = label("♫", 48f).apply { setTextColor(gold); setBackgroundColor(Color.rgb(8, 55, 140)) }
        playerPanel.addView(disc, LinearLayout.LayoutParams(dp(112), dp(112)))
        now = label("Оберіть пісню", 14f)
        playerPanel.addView(now, LinearLayout.LayoutParams(-1, dp(34)))
        val eq = label("▂ ▄ ▆ ▇ ▅ ▃ ▆ ▄ ▇ ▅ ▂", 25f).apply { setTextColor(gold) }
        playerPanel.addView(eq, LinearLayout.LayoutParams(-1, dp(38)))
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addView(button("⏮") { previous() })
        play = button("▶") { togglePlay() }; controls.addView(play)
        controls.addView(button("⏭") { next() })
        controls.addView(button("Поділитися") { shareCurrent() })
        playerPanel.addView(controls)
        root.addView(playerPanel)
        setContentView(root)
    }

    private fun chooseAudio() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "audio/*"; addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }
        startActivityForResult(i, pickAudio)
    }
    private fun chooseCover(folder: String) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        pendingCover = folder; startActivityForResult(i, pickCover)
    }
    private var pendingCover = ""
    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == pickAudio) {
            val found = mutableListOf<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) found.add(clip.getItemAt(i).uri) }
            data.data?.let { if (found.isEmpty()) found.add(it) }
            found.forEach { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Музичний файл"
                if (tracks.none { it.uri == uri.toString() }) tracks.add(Track(uri.toString(), name))
            }
            saveState(); render()
        } else if (requestCode == pickCover) {
            try { contentResolver.takePersistableUriPermission(data.data!!, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            folders.find { it.name == pendingCover }?.cover = data.data.toString(); saveState(); render()
        }
    }
    private fun addFolder() {
        val input = EditText(this).apply { hint = "Назва папки" }
        AlertDialog.Builder(this).setTitle("Нова музична папка").setView(input).setPositiveButton("Створити") { _, _ ->
            val n = input.text.toString().trim(); if (n.isNotEmpty() && folders.none { it.name == n }) { folders.add(Folder(n)); currentFolder = n; saveState(); render(); chooseCover(n) }
        }.setNegativeButton("Скасувати", null).show()
    }
    private fun render() {
        list.removeAllViews()
        tracks.forEachIndexed { index, t ->
            if (currentFolder == "♥ Обрані" && !t.favorite) return@forEachIndexed
            if (currentFolder != "Усі пісні" && currentFolder != "♥ Обрані" && t.folder != currentFolder) return@forEachIndexed
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val name = TextView(this).apply { text = t.name; setTextColor(Color.WHITE); textSize = 14f; setPadding(dp(8), dp(12), dp(4), dp(12)); setOnClickListener { startTrack(index) } }
            row.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(if (t.favorite) "♥" else "♡") { t.favorite = !t.favorite; saveState(); render() })
            row.addView(button("＋") { showFolderPicker(index) })
            row.addView(button("▶") { startTrack(index) })
            list.addView(row)
            val line = View(this).apply { setBackgroundColor(Color.rgb(50, 85, 150)) }; list.addView(line, LinearLayout.LayoutParams(-1, dp(1)))
        }
        if (list.childCount == 0) list.addView(label("Додайте музику кнопкою «＋ Пісні»", 14f))
        if (currentFolder != "Усі пісні" && currentFolder != "♥ Обрані") {
            val folder = folders.find { it.name == currentFolder }
            folder?.let { list.addView(button("Обкладинка папки: вибрати фото") { chooseCover(it.name) }, 0) }
        }
    }
    private fun showFolderPicker(index: Int) {
        val names = folders.map { it.name }.toTypedArray()
        if (names.isEmpty()) { Toast.makeText(this, "Спочатку створіть папку", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Додати до папки").setItems(names) { _, which -> tracks[index].folder = names[which]; saveState(); render() }.show()
    }
    private fun startTrack(index: Int) {
        try {
            player?.release(); current = index
            player = MediaPlayer().apply { setDataSource(this@MainActivity, Uri.parse(tracks[index].uri)); setOnCompletionListener { next() }; prepare(); start() }
            now.text = tracks[index].name; play.text = "Ⅱ"; disc.startAnimation(android.view.animation.RotateAnimation(0f, 360f, 1, .5f, 1, .5f).apply { duration = 5000; repeatCount = -1; interpolator = LinearInterpolator() })
        } catch (e: Exception) { Toast.makeText(this, "Не вдалося відкрити аудіофайл", Toast.LENGTH_LONG).show() }
    }
    private fun togglePlay() { if (player?.isPlaying == true) { player?.pause(); play.text = "▶"; disc.clearAnimation() } else if (player != null) { player?.start(); play.text = "Ⅱ" } else if (tracks.isNotEmpty()) startTrack(0) }
    private fun previous() { if (tracks.isNotEmpty()) startTrack(if (current <= 0) tracks.lastIndex else current - 1) }
    private fun next() { if (tracks.isNotEmpty()) startTrack(if (current < 0 || current >= tracks.lastIndex) 0 else current + 1) }
    private fun shareCurrent() {
        if (current < 0) { Toast.makeText(this, "Спочатку оберіть пісню", Toast.LENGTH_SHORT).show(); return }
        val send = Intent(Intent.ACTION_SEND).apply { type = "audio/*"; putExtra(Intent.EXTRA_STREAM, Uri.parse(tracks[current].uri)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(send, "Поділитися піснею"))
    }
    private fun saveState() {
        val a = JSONArray(); tracks.forEach { a.put(JSONObject().put("uri", it.uri).put("name", it.name).put("folder", it.folder).put("favorite", it.favorite)) }
        val f = JSONArray(); folders.forEach { f.put(JSONObject().put("name", it.name).put("cover", it.cover)) }
        getSharedPreferences("music", MODE_PRIVATE).edit().putString("tracks", a.toString()).putString("folders", f.toString()).apply()
    }
    private fun loadState() {
        val p = getSharedPreferences("music", MODE_PRIVATE)
        try { val a = JSONArray(p.getString("tracks", "[]")); for (i in 0 until a.length()) { val o = a.getJSONObject(i); tracks.add(Track(o.getString("uri"), o.getString("name"), o.optString("folder", "Усі пісні"), o.optBoolean("favorite"))) } } catch (_: Exception) {}
        try { val a = JSONArray(p.getString("folders", "[]")); for (i in 0 until a.length()) { val o = a.getJSONObject(i); folders.add(Folder(o.getString("name"), o.optString("cover"))) } } catch (_: Exception) {}
    }
    override fun onDestroy() { player?.release(); player = null; super.onDestroy() }
}
