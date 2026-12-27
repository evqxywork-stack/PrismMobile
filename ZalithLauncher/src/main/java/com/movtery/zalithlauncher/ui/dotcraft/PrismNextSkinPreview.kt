package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import com.movtery.zalithlauncher.feature.skins.SkinBrush
import com.movtery.zalithlauncher.feature.skins.SkinDocument
import com.movtery.zalithlauncher.feature.skins.SkinDraft
import com.movtery.zalithlauncher.feature.skins.SkinEditState
import com.movtery.zalithlauncher.feature.skins.SkinLayout
import com.movtery.zalithlauncher.feature.skins.SkinModel
import com.movtery.zalithlauncher.feature.skins.SkinPng
import com.movtery.zalithlauncher.feature.skins.SkinPreviewView
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.utils.path.PathManager
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Read-only portrait data for Next: never starts a download or changes an account or studio draft. */
internal object PrismNextSkinSource {
    enum class Kind { DRAFT, ACCOUNT_CACHE, STEVE, NEUTRAL }
    data class Source(val draft: SkinDraft, val kind: Kind)

    // Exactly the studio's binary format. Do not call AtomicFile.openRead(): recovery
    // can rename a legacy backup or remove a pending file; the dashboard must not do that.
    internal fun readDraft(directory: File): SkinDraft? {
        val dir = directory.toPath()
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return null
        // A legacy backup, if one exists, is the committed version. Never read draft.v1.new.
        for (fileName in listOf("draft.v1.bak", "draft.v1")) {
            val p = dir.resolve(fileName)
            val draft = runCatching {
                if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.size(p) != 4L + 1L + 4096L * 4L)
                    return@runCatching null
                DataInputStream(BufferedInputStream(Files.newInputStream(p, LinkOption.NOFOLLOW_LINKS))).use { data ->
                    if (data.readInt() != 0x534B494E) return@use null
                    val model = SkinModel.entries.getOrNull(data.readUnsignedByte()) ?: return@use null
                    val pixels = IntArray(4096) { data.readInt() }
                    if (data.read() != -1) return@use null
                    SkinDraft(pixels, model)
                }
            }.getOrNull()
            if (draft != null) return draft
        }
        return null
    }

    private fun currentCachedSkin(): SkinDraft? = runCatching {
        // AccountsManager.currentAccount has a fallback setter. Read just the selected
        // UUID setting instead, without touching account JSON, tokens or avatar downloads.
        val id = AllSettings.currentAccount.getValue()
        if (UUID.fromString(id).toString() != id) return@runCatching null
        val directory = PathManager.DIR_USER_SKIN.toPath()
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return@runCatching null
        val path = directory.resolve("$id.png")
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 1_048_576L)
            return@runCatching null
        val (pixels, _) = SkinPng.decode(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS))
        // Cache has no reliable classic/slim model metadata. Match Studio's legacy default.
        SkinDraft(pixels, SkinModel.CLASSIC)
    }.getOrNull()

    fun load(context: Context): Source {
        readDraft(File(context.filesDir, "skin_studio"))?.let { return Source(it, Kind.DRAFT) }
        currentCachedSkin()?.let { return Source(it, Kind.ACCOUNT_CACHE) }
        val template = runCatching { SkinPng.decode(context.assets.open("steve.png")).first }.getOrNull()
        if (template != null) return Source(SkinDraft(template, SkinModel.CLASSIC), Kind.STEVE)
        return Source(SkinDraft(SkinLayout.blank(SkinModel.CLASSIC), SkinModel.CLASSIC), Kind.NEUTRAL)
    }
}

/** Lightweight, interactive model on the home screen. Only a copied texture is rendered. */
class PrismNextSkinPreview(context: Context, onOpen: () -> Unit) : LinearLayout(context) {
    private val ui = DesktopUi(context)
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var request: Future<*>? = null
    private val state = SkinEditState().apply { paint3D = false }
    private val document = SkinDocument(SkinLayout.blank(state.model))
    internal val preview: SkinPreviewView = SkinPreviewView(context, document, state, SkinBrush(document, state) {}) {
        invalidatePreview()
    }
    private val source = ui.text(ui.tr("Neutral template", "Пустой шаблон"), 11, DesktopUi.MUTED).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    private fun invalidatePreview() { preview.invalidate() }

    init {
        orientation = VERTICAL
        background = ui.modernBox(DesktopUi.MODERN_SURFACE, 0, DesktopUi.EDGE)
        setPadding(ui.dp(9), ui.dp(8), ui.dp(9), ui.dp(8))
        val header = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ui.text(ui.tr("Skin", "Скин"), 14, DesktopUi.TEXT, true), LayoutParams(0, -2, 1f))
        val reset = ui.button(ui.tr("Reset", "Сброс")) {
            state.yaw = 25f
            state.pitch = -10f
            state.zoom = 1f
            preview.invalidate()
        }.apply {
            minHeight = ui.dp(36)
            minimumHeight = ui.dp(36)
            setPadding(ui.dp(8), 0, ui.dp(8), 0)
            contentDescription = ui.tr("Reset skin rotation and zoom", "Сбросить вращение и масштаб скина")
        }
        header.addView(reset, LayoutParams(-2, ui.dp(38)))
        addView(header, LayoutParams(-1, -2))
        source.setPadding(0, ui.dp(1), 0, ui.dp(5))
        addView(source, LayoutParams(-1, -2))
        addView(preview, LayoutParams(-1, ui.dp(156)))
        val open = ui.button(ui.tr("Skin Studio", "Студия скинов"), action = onOpen).apply {
            contentDescription = ui.tr("Open Skin Studio", "Открыть студию скинов")
        }
        addView(open, LayoutParams(-1, ui.dp(44)).apply { topMargin = ui.dp(7) })
    }

    /** Call on returning from Studio or when the selected account changes. */
    fun reload() {
        if (!isAttachedToWindow) return
        val serial = ++generation
        request?.cancel(true)
        val app = context.applicationContext ?: context
        request = worker.submit {
            val loaded = runCatching { PrismNextSkinSource.load(app) }.getOrElse {
                PrismNextSkinSource.Source(
                    SkinDraft(SkinLayout.blank(SkinModel.CLASSIC), SkinModel.CLASSIC),
                    PrismNextSkinSource.Kind.NEUTRAL
                )
            }
            main.post {
                if (!isAttachedToWindow || serial != generation) return@post
                // Always orbit only. Do not carry paint state into a preview.
                document.replace(loaded.draft.pixels, false)
                state.model = loaded.draft.model
                state.paint3D = false
                state.outerVisible = true
                source.text = when (loaded.kind) {
                    PrismNextSkinSource.Kind.DRAFT -> ui.tr("Studio draft", "Черновик студии")
                    PrismNextSkinSource.Kind.ACCOUNT_CACHE -> ui.tr("Cached account skin", "Скин аккаунта · кэш")
                    PrismNextSkinSource.Kind.STEVE -> ui.tr("Steve template", "Шаблон Стива")
                    PrismNextSkinSource.Kind.NEUTRAL -> ui.tr("Neutral template", "Пустой шаблон")
                }
                preview.invalidate()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        reload()
    }

    override fun onDetachedFromWindow() {
        generation++
        request?.cancel(true)
        request = null
        super.onDetachedFromWindow()
    }

    companion object {
        private val worker = Executors.newSingleThreadExecutor { job ->
            Thread(job, "PrismNextSkin").apply { isDaemon = true }
        }
    }
}
