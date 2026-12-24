package ua.musicenergy.player

import android.animation.ValueAnimator
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.BitmapShader
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity() {
    private val gold = Color.rgb(255, 204, 74)
    private val goldLight = Color.rgb(255, 224, 133)
    private val backgroundGold = Color.rgb(43, 31, 17)
    private val surfaceGold = Color.rgb(58, 42, 22)
    private val ink = Color.rgb(255, 224, 133)
    private val deleteRed = Color.rgb(220, 82, 70)
    private val tracks = mutableListOf<Track>()
    private val folders = mutableListOf<Folder>()
    private var player: MediaPlayer? = null
    private var playerPrepared = false
    private var trackGeneration = 0
    
    
    private var currentUri: String? = null
    private var currentFolder: String? = null
    private var coverTarget: String? = null
    private var draftFolderCover: String? = null
    private var draftCoverLabel: TextView? = null
    private var seeking = false
    private var shuffleEnabled = false
    private var repeatEnabled = false
    private lateinit var content: LinearLayout
    private lateinit var nowPlaying: TextView
    private lateinit var disc: AlbumDiscView
    private lateinit var playButton: TextView
    private lateinit var favoriteButton: TextView
    private lateinit var progress: SeekBar
    private lateinit var timeLabel: TextView
    private lateinit var spectrum: SpectrumView
    private lateinit var mainScroll: ScrollView
    private val handler = Handler(Looper.getMainLooper())
    private val pickAudio = 10
    private val pickCover = 11
    private val pickDraftCover = 12

    data class Track(
        val uri: String,
        val name: String,
        var folder: String = "",
        var favorite: Boolean = false,
        var cover: String = ""
    )

    data class Folder(val name: String, var cover: String = "")

    private val progressUpdater = object : Runnable {
        override fun run() {
            val active = player
            if (active != null) {
                if (!seeking) {
                    try {
                        progress.max = active.duration.coerceAtLeast(1)
                        progress.progress = active.currentPosition
                        timeLabel.text = "${formatTime(active.currentPosition)} / ${formatTime(active.duration)}"
                    } catch (e: IllegalStateException) {
                        Log.w("MusicEnergy", "Player progress is not ready", e)
                    }
                }
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(35, 25, 12)
        window.navigationBarColor = Color.rgb(35, 25, 12)
        loadState()
        buildUi()
        render()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun background(color: Int, radiusDp: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun text(
        value: String,
        size: Float,
        color: Int = ink,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    private fun action(
        value: String,
        action: () -> Unit,
        color: Int = gold,
        textColor: Int = Color.rgb(30, 25, 12),
        size: Float = 15f
    ): TextView = text(value, size, textColor, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(13), dp(9), dp(13), dp(9))
        background = background(color, 14)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(backgroundGold)
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                val topInset: Int
                val bottomInset: Int
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    topInset = bars.top
                    bottomInset = bars.bottom
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        topInset = insets.systemWindowInsetTop
                        bottomInset = insets.systemWindowInsetBottom
                    }
                }
                view.setPadding(0, topInset + dp(12), 0, bottomInset + dp(18))
                insets
            }
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(content, FrameLayout.LayoutParams(-1, -2))

        val banner = ImageView(this).apply {
            setImageResource(R.drawable.music_banner)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "MusicEnergy.UA — українські пісні"
        }
        content.addView(
            banner,
            LinearLayout.LayoutParams(-1, dp(210))
        )
        content.addView(
            text("ТВОЯ МУЗИКА • ТВОЇ ПРАВИЛА", 12f, ink, true).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.12f
            },
            LinearLayout.LayoutParams(-1, dp(24))
        )

        disc = AlbumDiscView(this)
        content.addView(
            disc,
            LinearLayout.LayoutParams(dp(210), dp(210)).apply {
                topMargin = dp(8)
            }
        )
        nowPlaying = text("Оберіть пісню", 17f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(2))
        }
        content.addView(nowPlaying, LinearLayout.LayoutParams(-1, -2))
        content.addView(
            action("＋ ДОДАТИ ОБКЛАДИНКУ", { chooseCoverForCurrentTrack() }, surfaceGold, ink, 12f),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(7) }
        )

        spectrum = SpectrumView(this)
        content.addView(
            spectrum,
            LinearLayout.LayoutParams(-1, dp(42)).apply {
                topMargin = dp(5)
                bottomMargin = dp(2)
            }
        )

        val playerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(12))
            background = background(Color.rgb(49, 37, 20), 18)
        }
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        timeLabel = text("0:00 / 0:00", 11f, ink)
        timeRow.addView(timeLabel, LinearLayout.LayoutParams(dp(78), -2))
        progress = SeekBar(this).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(ink)
            thumbTintList = android.content.res.ColorStateList.valueOf(ink)
            max = 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    seeking = true
                }
                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    try {
                        player?.seekTo(seekBar.progress)
                    } catch (e: IllegalStateException) {
                        Log.w("MusicEnergy", "Could not seek in current track", e)
                    }
                    seeking = false
                }
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) = Unit
            })
        }
        timeRow.addView(progress, LinearLayout.LayoutParams(0, dp(42), 1f))
        playerCard.addView(timeRow)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun playerControl(label: String, description: String, callback: () -> Unit) =
            action(label, callback, surfaceGold, goldLight, 18f).apply {
                contentDescription = description
                setPadding(dp(5), dp(7), dp(5), dp(7))
                background = background(surfaceGold, 14).apply { setStroke(dp(1), gold) }
            }
        controls.addView(playerControl("⤨", "Випадковий порядок") {
            shuffleEnabled = !shuffleEnabled
            Toast.makeText(this, if (shuffleEnabled) "Випадковий порядок увімкнено" else "Звичайний порядок", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(dp(39), dp(46)))
        controls.addView(playerControl("⏮", "Попередня пісня", { previous() }), LinearLayout.LayoutParams(dp(39), dp(46)))
        controls.addView(
            playerControl("▶", "Відтворити або призупинити", { togglePlay() }).also { playButton = it },
            LinearLayout.LayoutParams(dp(54), dp(52)).apply { leftMargin = dp(4); rightMargin = dp(4) }
        )
        controls.addView(playerControl("＋", "Додати пісні", { chooseAudio() }), LinearLayout.LayoutParams(dp(39), dp(46)))
        controls.addView(
            playerControl("♡", "Додати пісню в обране") {
                val track = currentTrack()
                if (track == null) {
                    Toast.makeText(this, "Спочатку оберіть пісню", Toast.LENGTH_SHORT).show()
                } else {
                    track.favorite = !track.favorite
                    saveState()
                    render()
                }
            }.also { favoriteButton = it },
            LinearLayout.LayoutParams(dp(39), dp(46)).apply { leftMargin = dp(4); rightMargin = dp(4) }
        )
        controls.addView(playerControl("⏭", "Наступна пісня", { next() }), LinearLayout.LayoutParams(dp(39), dp(46)))
        controls.addView(playerControl("↻", "Повторювати пісню", {
            repeatEnabled = !repeatEnabled
            Toast.makeText(this, if (repeatEnabled) "Повтор увімкнено" else "Повтор вимкнено", Toast.LENGTH_SHORT).show()
        }), LinearLayout.LayoutParams(dp(39), dp(46)))
        playerCard.addView(controls)
        content.addView(
            playerCard,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        )

        val libraryHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(5))
        }
        libraryHeading.addView(
            text("МОЯ МУЗИКА", 17f, ink, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        libraryHeading.addView(action("＋ Додати пісні", { chooseAudio() }, gold, ink, 13f))
        content.addView(libraryHeading, LinearLayout.LayoutParams(-1, -2))

        val folderActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        folderActions.addView(
            action("＋ Нова папка", { addFolder() }, surfaceGold, ink, 13f)
        )
        content.addView(folderActions, LinearLayout.LayoutParams(-1, -2))
        val folderScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        folderStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        folderScroll.addView(folderStrip)
        content.addView(folderScroll, LinearLayout.LayoutParams(-1, dp(48)))

        selectedFolderTools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        content.addView(selectedFolderTools, LinearLayout.LayoutParams(-1, -2))

        songList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(5), 0, dp(18))
        }
        content.addView(songList, LinearLayout.LayoutParams(-1, -2))
        mainScroll = scroll
        setContentView(scroll)
    }

    private lateinit var folderStrip: LinearLayout
    private lateinit var selectedFolderTools: LinearLayout
    private lateinit var songList: LinearLayout

    private fun chooseAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(Intent.createChooser(intent, "Обери пісні"), pickAudio)
        } catch (e: android.content.ActivityNotFoundException) {
            Log.e("MusicEnergy", "No Android file picker is available", e)
            Toast.makeText(this, "Не вдалося відкрити вибір музики", Toast.LENGTH_LONG).show()
        }
    }

    private fun chooseCoverForCurrentTrack() {
        val track = currentTrack()
        if (track == null) {
            Toast.makeText(this, "Спочатку оберіть пісню", Toast.LENGTH_SHORT).show()
            return
        }
        coverTarget = "track:${track.uri}"
        chooseCover()
    }

    private fun chooseFolderCover(folder: Folder) {
        coverTarget = "folder:${folder.name}"
        chooseCover()
    }

    private fun chooseCover() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(intent, pickCover)
    }

    private fun chooseDraftFolderCover() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(intent, "Обкладинка папки"), pickDraftCover)
    }

    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) {
            if (requestCode == pickCover) scrollToFolderSection()
            return
        }
        if (requestCode == pickDraftCover) {
            val uri = data?.data
            if (uri == null) return
            persistReadPermission(uri, data.flags)
            draftFolderCover = uri.toString()
            draftCoverLabel?.text = "ФОТО ОБРАНО"
            draftCoverLabel?.setTextColor(gold)
            return
        }
        if (data == null) {
            if (requestCode == pickAudio) {
                Toast.makeText(this, "Не вдалося отримати вибрані пісні", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (requestCode == pickAudio) {
            val selected = mutableListOf<Uri>()
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) selected.add(clip.getItemAt(i).uri)
            }
            data.data?.let { if (selected.isEmpty()) selected.add(it) }
            val destinationFolder = currentFolder?.takeIf { folder ->
                folder != FAVORITES && folders.any { it.name == folder }
            } ?: ""
            var addedCount = 0
            selected.forEach { uri ->
                persistReadPermission(uri, data.flags)
                val value = uri.toString()
                if (tracks.none { it.uri == value }) {
                    tracks.add(Track(value, displayName(uri), folder = destinationFolder))
                    addedCount += 1
                }
            }
            if (selected.isEmpty()) {
                Toast.makeText(this, "Не вибрано жодної пісні", Toast.LENGTH_SHORT).show()
            }
            if (currentFolder == FAVORITES) currentFolder = null
            saveState()
            render()
            if (addedCount > 0) {
                Toast.makeText(this, "Додано пісень: $addedCount", Toast.LENGTH_SHORT).show()
            } else if (selected.isNotEmpty()) {
                Toast.makeText(this, "Ці пісні вже є у списку", Toast.LENGTH_SHORT).show()
            }
        } else if (requestCode == pickCover) {
            val uri = data.data ?: return
            persistReadPermission(uri, data.flags)
            when (val target = coverTarget) {
                null -> Unit
                else -> when {
                    target.startsWith("track:") -> {
                        val key = target.removePrefix("track:")
                        tracks.find { it.uri == key }?.cover = uri.toString()
                        if (currentUri == key) disc.setCover(uri.toString())
                    }
                    target.startsWith("folder:") -> {
                        val name = target.removePrefix("folder:")
                        folders.find { it.name == name }?.cover = uri.toString()
                    }
                }
            }
            coverTarget = null
            saveState()
            render()
        }
    }

    private fun persistReadPermission(uri: Uri, flags: Int) {
        if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            Log.w("MusicEnergy", "Provider did not allow persistent access to $uri", e)
        } catch (e: UnsupportedOperationException) {
            Log.w("MusicEnergy", "Provider does not support persistent access to $uri", e)
        }
    }

    private fun displayName(uri: Uri): String {
        var cursor: Cursor? = null
        return try {
            cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else {
                uri.lastPathSegment?.substringAfterLast('/') ?: "Музичний файл"
            }
        } catch (e: RuntimeException) {
            Log.w("MusicEnergy", "Could not read audio file name for $uri", e)
            uri.lastPathSegment?.substringAfterLast('/') ?: "Музичний файл"
        } finally {
            cursor?.close()
        }
    }

    private fun addFolder() {
        draftFolderCover = null
        val input = EditText(this).apply {
            hint = "Наприклад: Улюблені пісні"
            setSingleLine(true)
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
        }
        form.addView(
            text("Назва папки", 12f, ink, true),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }
        )
        form.addView(
            input,
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(12) }
        )
        draftCoverLabel = text("ФОТО НЕ ОБРАНО", 12f, ink, true).apply { gravity = Gravity.CENTER }
        form.addView(
            draftCoverLabel,
            LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(6) }
        )
        form.addView(
            action("＋ ОБРАТИ ФОТО ПАПКИ", { chooseDraftFolderCover() }, gold, ink, 13f),
            LinearLayout.LayoutParams(-1, dp(46))
        )
        AlertDialog.Builder(this)
            .setTitle("Нова папка")
            .setView(form)
            .setPositiveButton("ЗБЕРЕГТИ ПАПКУ") { _, _ ->
                val name = input.text.toString().trim()
                when {
                    name.isEmpty() -> Toast.makeText(this, "Введіть назву папки", Toast.LENGTH_SHORT).show()
                    folders.any { it.name.equals(name, ignoreCase = true) } ->
                        Toast.makeText(this, "Така папка вже є", Toast.LENGTH_SHORT).show()
                    draftFolderCover.isNullOrBlank() ->
                        Toast.makeText(this, "Оберіть фото для папки", Toast.LENGTH_SHORT).show()
                    else -> {
                        folders.add(Folder(name, draftFolderCover!!))
                        currentFolder = name
                        saveState()
                        render()
                        scrollToFolderSection()
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun render() {
        val oldScrollY = mainScroll.scrollY
        folderStrip.removeAllViews()
        addFolderChip("Усі пісні", null)
        addFolderChip("♥ Обране", FAVORITES)
        folders.forEach { addFolderChip("♫ ${it.name}", it.name) }

        selectedFolderTools.removeAllViews()
        if (currentFolder != null && currentFolder != FAVORITES) {
            val folder = folders.find { it.name == currentFolder }
            if (folder != null) {
                selectedFolderTools.addView(
                    text("ПАПКА: ${folder.name}", 14f, ink, true),
                    LinearLayout.LayoutParams(-1, dp(34))
                )
                val folderButtons = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                folderButtons.addView(action("＋ Додати пісні", { chooseAudio() }, gold, ink, 12f))
                folderButtons.addView(
                    action("▧ Фото папки", { chooseFolderCover(folder) }, surfaceGold, ink, 12f),
                    LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) }
                )
                folderButtons.addView(
                    action("×", { confirmDeleteFolder(folder) }, surfaceGold, deleteRed, 17f),
                    LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(6) }
                )
                selectedFolderTools.addView(folderButtons)
            }
        }

        songList.removeAllViews()
        val visible = tracks.withIndex().filter { (_, track) ->
            when (currentFolder) {
                null -> true
                FAVORITES -> track.favorite
                else -> track.folder == currentFolder
            }
        }
        if (visible.isEmpty()) {
            val message = if (currentFolder == FAVORITES) {
                "Тут будуть пісні, які ти додаси в обране."
            } else if (currentFolder != null) {
                "Папка поки порожня. Додай пісні кнопкою вище."
            } else {
                "Додай пісні кнопкою «＋ Пісні» або створи папку."
            }
            songList.addView(
                text(message, 14f, ink).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(22), dp(12), dp(22))
                    background = background(surfaceGold, 16)
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            )
        }
        visible.forEach { indexed -> songList.addView(trackRow(indexed.index, indexed.value)) }

        currentTrack()?.let {
            nowPlaying.text = it.name
            disc.setCover(it.cover)
        } ?: run {
            nowPlaying.text = "Оберіть пісню"
            disc.setCover(null)
        }
        updatePlaybackControls()
        mainScroll.post {
            val contentHeight = mainScroll.getChildAt(0)?.height ?: 0
            mainScroll.scrollTo(0, oldScrollY.coerceAtMost((contentHeight - mainScroll.height).coerceAtLeast(0)))
        }
    }

    private fun scrollToFolderSection() {
        mainScroll.post {
            val rect = Rect()
            folderStrip.getDrawingRect(rect)
            mainScroll.offsetDescendantRectToMyCoords(folderStrip, rect)
            mainScroll.smoothScrollTo(0, rect.top.coerceAtLeast(0))
        }
    }

    private fun addFolderChip(label: String, folder: String?) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val folderInfo = folders.find { it.name == folder }
        if (folderInfo != null) {
            val coverView = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageURI(Uri.parse(folderInfo.cover))
                isClickable = true
                isFocusable = true
                setOnClickListener { currentFolder = folder; render() }
                background = GradientDrawable().apply {
                    setColor(surfaceGold)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(if (currentFolder == folder) 3 else 1), if (currentFolder == folder) gold else goldLight)
                }
                contentDescription = folderInfo.name
            }
            item.addView(coverView, LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                rightMargin = dp(6)
            })
        } else {
            val chip = action(
                label,
                { currentFolder = folder; render() },
                if (currentFolder == folder) gold else surfaceGold,
                ink,
                12f
            )
            chip.setPadding(dp(10), dp(8), dp(10), dp(8))
            item.addView(chip, LinearLayout.LayoutParams(-2, -2))
        }
        if (folder != null && folder != FAVORITES) {
            item.addView(
                smallAction("×", {
                    folders.find { it.name == folder }?.let { confirmDeleteFolder(it) }
                }, deleteRed),
                LinearLayout.LayoutParams(dp(36), dp(42))
            )
        }
        folderStrip.addView(item, LinearLayout.LayoutParams(-2, -2).apply {
            rightMargin = dp(7)
            topMargin = dp(5)
            bottomMargin = dp(5)
        })
        if (folder != null && folder != FAVORITES) {
            item.setOnLongClickListener {
                folders.find { it.name == folder }?.let { showFolderMenu(it) }
                true
            }
        }
    }

    private fun trackRow(index: Int, track: Track): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(8), dp(7), dp(8))
            background = background(surfaceGold, 15)
            if (track.uri == currentUri) {
                foreground = GradientDrawable().apply {
                    setStroke(dp(3), gold)
                    cornerRadius = dp(15).toFloat()
                }
            }
        }
        val cover = AlbumDiscView(this).apply {
            setCover(track.cover)
            rotation = 0f
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = text(track.name, 14f, ink, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { startTrack(index) }
        }
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f).apply {
            leftMargin = dp(10)
            rightMargin = dp(4)
        })
        row.addView(smallAction(if (track.favorite) "♥" else "♡", {
            track.favorite = !track.favorite
            saveState()
            render()
        }, if (track.favorite) goldLight else ink))
        row.addView(smallAction("＋", { showFolderPicker(track) }, ink))
        row.addView(smallAction("⋮", { showTrackMenu(track) }, ink))
        row.addView(smallAction("×", { confirmDeleteTrack(track) }, deleteRed))
        row.setOnClickListener { startTrack(index) }
        return row.apply {
            val params = LinearLayout.LayoutParams(-1, -2)
            params.topMargin = dp(6)
            layoutParams = params
        }
    }

    private fun smallAction(value: String, action: () -> Unit, color: Int): TextView =
        text(value, 20f, color, true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(37)
            minHeight = dp(42)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun showFolderMenu(folder: Folder) {
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(arrayOf("Змінити обкладинку", "Видалити папку")) { _, which ->
                if (which == 0) chooseFolderCover(folder) else confirmDeleteFolder(folder)
            }
            .show()
    }

    private fun confirmDeleteFolder(folder: Folder) {
        val songsInFolder = tracks.count { it.folder == folder.name }
        AlertDialog.Builder(this)
            .setTitle("Видалити папку «${folder.name}»?")
            .setMessage("Пісень у папці: $songsInFolder. Вони залишаться у «Усі пісні», але будуть прибрані з папки.")
            .setPositiveButton("Видалити папку") { _, _ ->
                tracks.filter { it.folder == folder.name }.forEach { it.folder = "" }
                folders.remove(folder)
                if (currentFolder == folder.name) currentFolder = null
                saveState()
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun showFolderPicker(track: Track) {
        val names = arrayOf("Без папки") + folders.map { it.name }
        AlertDialog.Builder(this)
            .setTitle("Додати «${track.name}» у папку")
            .setItems(names) { _, selected ->
                track.folder = if (selected == 0) "" else names[selected]
                saveState()
                render()
            }
            .show()
    }

    private fun showTrackMenu(track: Track) {
        AlertDialog.Builder(this)
            .setTitle(track.name)
            .setItems(arrayOf("Відтворити", "Обкладинка диска", "Додати в папку", "Поділитися через…", "Видалити пісню")) { _, which ->
                when (which) {
                    0 -> startTrack(tracks.indexOf(track))
                    1 -> {
                        coverTarget = "track:${track.uri}"
                        chooseCover()
                    }
                    2 -> showFolderPicker(track)
                    3 -> shareTrack(track)
                    4 -> confirmDeleteTrack(track)
                }
            }
            .show()
    }

    private fun confirmDeleteTrack(track: Track) {
        AlertDialog.Builder(this)
            .setTitle("Видалити пісню?")
            .setMessage("«${track.name}» буде прибрана з MusicEnergy.UA. Оригінальний файл у телефоні не видаляється.")
            .setPositiveButton("Видалити") { _, _ ->
                if (currentUri == track.uri) stopPlayback()
                tracks.remove(track)
                saveState()
                render()
            }
            .setNegativeButton("Скасувати", null)
            .show()
    }

    private fun currentTrack(): Track? = tracks.find { it.uri == currentUri }

    private fun startTrack(index: Int) {
        if (index !in tracks.indices) return
        val generation = ++trackGeneration
        val track = tracks[index]
        try {
            handler.removeCallbacks(progressUpdater)
            playerPrepared = false
            player?.release()
            player = null
            currentUri = track.uri
            disc.setCover(track.cover)
            nowPlaying.text = track.name
            progress.progress = 0
            timeLabel.text = "0:00 / 0:00"
            val nextPlayer = MediaPlayer()
            player = nextPlayer
            nextPlayer.setOnPreparedListener { media ->
    if (generation != trackGeneration || media !== player) {
        media.release()
        return@setOnPreparedListener
    }
    playerPrepared = true
    media.start()
            
                setPlaying(true)
                handler.post(progressUpdater)
            }
            nextPlayer.setOnCompletionListener {
    if (generation == trackGeneration && nextPlayer === player) {
                if (repeatEnabled) startTrack(tracks.indexOfFirst { it.uri == track.uri })
else next()
}
}
                
            
            nextPlayer.setOnErrorListener { _, what, extra ->
    if (generation == trackGeneration && nextPlayer === player) {
        Log.e("MusicEnergy", "Playback error: what=$what extra=$extra")
        stopPlayback()
        Toast.makeText(this, "Не вдалося відтворити цю пісню", Toast.LENGTH_LONG).show()
    }
    true
}
                
                
                
                
            
            nextPlayer.setDataSource(this, Uri.parse(track.uri))
            nextPlayer.prepareAsync()
            updatePlaybackControls()
            saveState()
        } catch (e: Exception) {
            Log.e("MusicEnergy", "Could not start playback for ${track.uri}", e)
            stopPlayback()
            Toast.makeText(this, "Не вдалося відкрити аудіофайл", Toast.LENGTH_LONG).show()
        }
    }

    private fun togglePlay() {
        val active = player
        try {
            if (active?.isPlaying == true) {
                active.pause()
                handler.removeCallbacks(progressUpdater)
                setPlaying(false)
            } else if (active != null) {
                    if (!playerPrepared) {
        Toast.makeText(this, "Пісня ще завантажується, зачекай", Toast.LENGTH_SHORT).show()
        return
    }
                active.start()
                setPlaying(true)
                handler.post(progressUpdater)
            } else if (tracks.isNotEmpty()) {
                val index = tracks.indexOfFirst { it.uri == currentUri }.takeIf { it >= 0 } ?: 0
                startTrack(index)
            } else {
                chooseAudio()
            }
        } catch (e: IllegalStateException) {
            Log.e("MusicEnergy", "Could not toggle playback", e)
            Toast.makeText(this, "Не вдалося керувати відтворенням", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setPlaying(playing: Boolean) {
        playButton.text = if (playing) "Ⅱ" else "▶"
        disc.setSpinning(playing)
        spectrum.setPlaying(playing)
    }

    private fun updatePlaybackControls() {
        val isPlaying = player?.isPlaying == true
        playButton.text = if (isPlaying) "Ⅱ" else "▶"
        favoriteButton.text = if (currentTrack()?.favorite == true) "♥" else "♡"
        disc.setSpinning(isPlaying)
        spectrum.setPlaying(isPlaying)
    }

    private fun previous() {
        val index = tracks.indexOfFirst { it.uri == currentUri }
        if (tracks.isEmpty()) return
        if (shuffleEnabled && tracks.size > 1) {
            startTrack((tracks.indices.filter { it != index }).random())
        } else {
            startTrack(if (index <= 0) tracks.lastIndex else index - 1)
        }
    }

    private fun next() {
        if (tracks.isEmpty()) {
            stopPlayback()
            return
        }
        val index = tracks.indexOfFirst { it.uri == currentUri }
        if (shuffleEnabled && tracks.size > 1) {
            startTrack((tracks.indices.filter { it != index }).random())
        } else {
            startTrack(if (index < 0 || index >= tracks.lastIndex) 0 else index + 1)
        }
    }

    private fun stopPlayback() {
        handler.removeCallbacks(progressUpdater)
        trackGeneration++
        playerPrepared = false
        player?.release()
        player = null
        currentUri = null
        progress.progress = 0
        progress.max = 1
        timeLabel.text = "0:00 / 0:00"
        nowPlaying.text = "Оберіть пісню"
        disc.setCover(null)
        setPlaying(false)
    }

    private fun shareCurrent() {
        val track = currentTrack()
        if (track == null) {
            Toast.makeText(this, "Спочатку оберіть пісню", Toast.LENGTH_SHORT).show()
            return
        }
        shareTrack(track)
    }

    private fun shareTrack(track: Track) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(track.uri))
            putExtra(Intent.EXTRA_SUBJECT, track.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Поділитися піснею через…"))
    }

    private fun formatTime(milliseconds: Int): String {
        val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
        return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
    }

    private fun saveState() {
        val savedTracks = JSONArray()
        tracks.forEach { track ->
            savedTracks.put(
                JSONObject()
                    .put("uri", track.uri)
                    .put("name", track.name)
                    .put("folder", track.folder)
                    .put("favorite", track.favorite)
                    .put("cover", track.cover)
            )
        }
        val savedFolders = JSONArray()
        folders.forEach { folder ->
            savedFolders.put(JSONObject().put("name", folder.name).put("cover", folder.cover))
        }
        getSharedPreferences("music", MODE_PRIVATE).edit()
            .putString("tracks", savedTracks.toString())
            .putString("folders", savedFolders.toString())
            .apply()
    }

    private fun loadState() {
        val prefs = getSharedPreferences("music", MODE_PRIVATE)
        try {
            val savedTracks = JSONArray(prefs.getString("tracks", "[]"))
            for (i in 0 until savedTracks.length()) {
                val item = savedTracks.getJSONObject(i)
                val savedFolder = item.optString("folder", "")
                tracks.add(
                    Track(
                        item.getString("uri"),
                        item.getString("name"),
                        if (savedFolder == "Усі пісні") "" else savedFolder,
                        item.optBoolean("favorite"),
                        item.optString("cover", "")
                    )
                )
            }
        } catch (e: org.json.JSONException) {
            Log.e("MusicEnergy", "Saved song list is invalid", e)
        }
        try {
            val savedFolders = JSONArray(prefs.getString("folders", "[]"))
            for (i in 0 until savedFolders.length()) {
                val item = savedFolders.getJSONObject(i)
                folders.add(Folder(item.getString("name"), item.optString("cover", "")))
            }
        } catch (e: org.json.JSONException) {
            Log.e("MusicEnergy", "Saved folders are invalid", e)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressUpdater)
        player?.release()
        player = null
        super.onDestroy()
    }

    private class AlbumDiscView(activity: Activity) : View(activity) {
        private val density = resources.displayMetrics.density
        private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = Color.argb(105, 255, 225, 125)
        }
        private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 204, 74) }
        private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 204, 74)
            textAlign = Paint.Align.CENTER
            textSize = 48f * density
        }
        private var bitmap: Bitmap? = null
        private var bitmapShader: BitmapShader? = null
        private var rotationAnimator: ObjectAnimator? = null
        private var coverRotation = 0f

        fun setCover(value: String?) {
            val key = value?.takeIf { it.isNotBlank() } ?: DEFAULT_COVER_KEY
            bitmap = CoverCache.get(key) ?: run {
                val loaded = if (key == DEFAULT_COVER_KEY) {
                    BitmapFactory.decodeResource(
                        resources,
                        R.drawable.music_disc,
                        BitmapFactory.Options().apply { inSampleSize = 4 }
                    )
                } else {
                    decodeCover(key)
                }
                if (loaded != null) CoverCache.put(key, loaded)
                loaded
            }
            bitmapShader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            invalidate()
        }

        fun setSpinning(spinning: Boolean) {
            if (spinning && rotationAnimator == null) {
                rotationAnimator = ObjectAnimator.ofFloat(this, "coverRotation", 0f, 360f).apply {
                    duration = 7000
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    start()
                }
            } else if (!spinning) {
                rotationAnimator?.cancel()
                rotationAnimator = null
                coverRotation = 0f
                invalidate()
            }
        }

        fun setCoverRotation(value: Float) {
            coverRotation = value
            invalidate()
        }

        private fun decodeCover(value: String): Bitmap? {
            return try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(Uri.parse(value))?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val longest = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (longest / sample > 512) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(Uri.parse(value))?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            } catch (e: Exception) {
                Log.w("MusicEnergy", "Could not load cover $value", e)
                null
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = min(width, height) * 0.48f
            discPaint.color = Color.rgb(66, 49, 16)
            canvas.drawCircle(cx, cy, radius, discPaint)
            val coverRadius = radius * 0.78f
            val source = bitmap
            val shader = bitmapShader
            if (source != null && shader != null) {
                val scale = maxOf(coverRadius * 2 / source.width, coverRadius * 2 / source.height)
                val dx = (coverRadius * 2 - source.width * scale) / 2f
                val dy = (coverRadius * 2 - source.height * scale) / 2f
                shader.setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(cx - coverRadius - dx, cy - coverRadius - dy)
                })
                coverPaint.shader = shader
                canvas.save()
                canvas.rotate(coverRotation, cx, cy)
                canvas.drawCircle(cx, cy, coverRadius, coverPaint)
                canvas.restore()
                coverPaint.shader = null
            } else {
                discPaint.color = Color.rgb(113, 85, 25)
                canvas.save()
                canvas.rotate(coverRotation, cx, cy)
                canvas.drawCircle(cx, cy, coverRadius, discPaint)
                canvas.drawText("♫", cx, cy + placeholderPaint.textSize * 0.35f, placeholderPaint)
                canvas.restore()
            }
            for (ring in 0..3) {
                canvas.drawCircle(cx, cy, radius * (0.25f + ring * 0.14f), ringPaint)
            }
            canvas.drawCircle(cx, cy, radius * 0.12f, centerPaint)
            discPaint.color = Color.rgb(67, 45, 10)
            canvas.drawCircle(cx, cy, radius * 0.035f, discPaint)
        }
    }

    private class SpectrumView(activity: Activity) : View(activity) {
        private val bars = 16
        private val segments = 9
        private val segmentColors = intArrayOf(
            Color.rgb(179, 126, 28),
            Color.rgb(201, 150, 44),
            Color.rgb(224, 178, 57),
            Color.rgb(242, 195, 70),
            Color.rgb(255, 210, 82),
            Color.rgb(255, 220, 112),
            Color.rgb(255, 229, 145),
            Color.rgb(255, 205, 92),
            Color.rgb(240, 184, 55)
        )
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var phase = 0f
        private var playing = false
        private var animator: ValueAnimator? = null

        fun setPlaying(value: Boolean) {
            playing = value
            if (playing && animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 800
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        phase += 0.12f
                        invalidate()
                    }
                    start()
                }
            } else if (!playing) {
                animator?.cancel()
                animator = null
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val barGap = width * 0.012f
            val barWidth = (width - barGap * (bars - 1)) / bars
            val maxHeight = height * 0.9f
            val segmentGap = height * 0.035f
            val segmentHeight = (maxHeight - segmentGap * (segments - 1)) / segments
            for (i in 0 until bars) {
                val activeSegments = if (playing) {
                    val lowWave = 0.5f + 0.5f * sin(phase + i * 0.58f)
                    val highWave = 0.5f + 0.5f * sin(phase * 1.7f + i * 1.05f)
                    (1 + ((segments - 1) * (0.62f * lowWave + 0.38f * highWave))).toInt()
                } else {
                    1 + (i % 3)
                }
                val left = i * (barWidth + barGap)
                for (segment in 0 until activeSegments.coerceAtMost(segments)) {
                    val bottom = height - segment * (segmentHeight + segmentGap)
                    val top = bottom - segmentHeight
                    paint.color = segmentColors[segment]
                    canvas.drawRoundRect(
                        RectF(left, top, left + barWidth, bottom),
                        barWidth / 2f,
                        barWidth / 2f,
                        paint
                    )
                }
            }
        }
    }

    companion object {
        private const val FAVORITES = "__favorites__"
        private const val DEFAULT_COVER_KEY = "__default_musicenergy_cover__"

        private object CoverCache {
            private val cache = object : LruCache<String, Bitmap>(8 * 1024) {
                override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
            }

            fun get(key: String): Bitmap? = cache.get(key)
            fun put(key: String, bitmap: Bitmap) = cache.put(key, bitmap)
        }
    }
}
