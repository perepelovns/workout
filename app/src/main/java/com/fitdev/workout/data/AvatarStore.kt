package com.fitdev.workout.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Хранилище аватаров профиля: своё фото вместо картинки телосложения
 * и именованные наборы man1–man5 / woman1–woman5. Файлы лежат в filesDir
 * приложения: custom_avatar.jpg и каталог avatars/<слот>.jpg.
 */
internal class AvatarStore(private val context: Context) {

    // --- Своё фото профиля ---

    /** Файл загруженной фотографии; его наличие и означает, что фото установлено. */
    private fun customAvatarFile(): File = File(context.filesDir, "custom_avatar.jpg")

    /** Установлено ли своё фото вместо картинки телосложения. */
    val hasCustomAvatar: Boolean get() = customAvatarFile().exists()

    /**
     * Кэш последней декодированной аватар-картинки: файлы на диске уже ужиманы до 512 px,
     * но remember-ключи аватаров зависят от веса/роста — без кэша тот же файл декодировался
     * бы на main thread при каждом изменении. Инвалидируется при любой записи/очистке.
     */
    private var lastAvatar: Pair<String, Bitmap>? = null

    private fun decodeAvatarCached(file: File): Bitmap? {
        val path = file.absolutePath
        lastAvatar?.let { (cachedPath, bitmap) -> if (cachedPath == path) return bitmap }
        val bitmap = BitmapFactory.decodeFile(path) ?: return null
        lastAvatar = path to bitmap
        return bitmap
    }

    /** Сохранённая фотография как Bitmap для отрисовки; null — если фото нет. */
    fun customAvatarBitmap(): Bitmap? =
        customAvatarFile().takeIf { it.exists() }?.let { decodeAvatarCached(it) }

    /**
     * Сохраняет выбранную фотографию как аватар: ужимает до 512 px по большой стороне
     * и пишет JPEG. После этого вместо картинки телосложения показывается она.
     */
    fun setCustomAvatar(uri: Uri) {
        saveScaledJpeg(uri, customAvatarFile())
    }

    /** Удаляет своё фото: профиль возвращается к картинке телосложения. */
    fun clearCustomAvatar() {
        customAvatarFile().delete()
        lastAvatar = null
    }

    // --- Именованные наборы картинок телосложения (man1..man5 / woman1..woman5) ---

    /** Каталог пользовательских наборов: файлы хранятся как <слот>.jpg. */
    private fun avatarsDir(): File =
        File(context.filesDir, "avatars").apply { mkdirs() }

    /**
     * Загружает именованные наборы: имя файла — слот (man3.jpg → man3, woman1.png → woman1).
     * Файлы с другими именами, больше [MAX_AVATAR_FILE_MB] МБ или битые пропускаются —
     * для каждого пропущенного возвращается причина. Картинки ужимаются до 512 px и пишутся JPEG.
     * Повторный импорт слота заменяет предыдущую картинку.
     */
    fun importAvatarSlots(uris: List<Uri>): AvatarSlotImport {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        uris.forEach { uri ->
            val (displayName, _) = queryAvatarMeta(uri)
            if (displayName == null) {
                skipped += "Файл без имени"
                return@forEach
            }
            val base = displayName.substringBeforeLast('.', "").lowercase()
            val ext = displayName.substringAfterLast('.', "").lowercase()
            val slot = base.takeIf {
                it.matches(AVATAR_SLOT_REGEX) && ext in AVATAR_IMAGE_EXTENSIONS
            }
            if (slot == null) {
                skipped += "$displayName — имя должно быть man1–man5 или woman1–woman5"
                return@forEach
            }
            runCatching { saveScaledJpeg(uri, File(avatarsDir(), "$slot.jpg")) }
                .onSuccess { imported += slot }
                .onFailure { e -> skipped += "$displayName — ${e.message ?: "не удалось загрузить"}" }
        }
        return AvatarSlotImport(imported.distinct(), skipped)
    }

    /** Имя файла и размер в байтах из метаданных Uri; элементы могут быть null. */
    private fun queryAvatarMeta(uri: Uri): Pair<String?, Long?> = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
            null, null, null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                null to null
            } else {
                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else null
                name to size
            }
        }
    }.getOrNull() ?: (null to null)

    /** Загруженные слоты наборов, отсортированные: man1, man2, …, woman5. */
    fun avatarSlots(): List<String> =
        (avatarsDir().listFiles()?.map { it.nameWithoutExtension } ?: emptyList())
            .filter { it.matches(AVATAR_SLOT_REGEX) }
            .sorted()

    /** Картинка слота как Bitmap; null — если слот не загружен или файл повреждён. */
    fun avatarSlotBitmap(slot: String): Bitmap? {
        if (!slot.matches(AVATAR_SLOT_REGEX)) return null
        return File(avatarsDir(), "$slot.jpg")
            .takeIf { it.exists() }
            ?.let { decodeAvatarCached(it) }
    }

    /** Удаляет все именованные наборы: зоны возвращаются к дефолтным картинкам. */
    fun clearAvatarSlots() {
        avatarsDir().listFiles()?.forEach { it.delete() }
        lastAvatar = null
    }

    /**
     * Ужимает изображение до 512 px по большей стороне и пишет JPEG в [target].
     * Декодирование двухпроходное: сначала считываются только габариты без пикселей,
     * затем картинка загружается уже с inSampleSize — снимки камер в десятки мегапикселей
     * не съедают сотни мегабайт кучи. Файл больше [MAX_AVATAR_FILE_MB] МБ отклоняется.
     */
    private fun saveScaledJpeg(uri: Uri, target: File) {
        val resolver = context.contentResolver
        val (_, sizeBytes) = queryAvatarMeta(uri)
        if (sizeBytes != null && sizeBytes > MAX_AVATAR_FILE_MB * 1024 * 1024) {
            throw IllegalStateException("файл больше $MAX_AVATAR_FILE_MB МБ")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("фото повреждено или формат не поддерживается")
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) {
            sample *= 2
        }
        val decoded = BitmapFactory.Options().apply { inSampleSize = sample }
            .let { opts -> resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } }
            ?: throw IllegalStateException("фото повреждено или формат не поддерживается")
        val ratio = minOf(512f / decoded.width, 512f / decoded.height, 1f)
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else decoded
        // Атомарная запись: сначала временный файл, потом rename — обрыв записи
        // (убийство процесса, нехватка места) не оставляет пол-аватара на диске
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (!tmp.renameTo(target)) throw IllegalStateException("не удалось заменить файл аватара")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        // Файл перезаписан по тому же пути — кэш декодирования устарел
        lastAvatar = null
    }

    private companion object {
        /** Слот именованного набора картинок телосложения: man1..man5 / woman1..woman5. */
        val AVATAR_SLOT_REGEX = Regex("^(man|woman)[1-5]$")

        /** Расширения файлов наборов, принятые при импорте. */
        val AVATAR_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }
}

/** Результат импорта именованных наборов: загруженные слоты и пропущенные файлы с причинами. */
data class AvatarSlotImport(val imported: List<String>, val skipped: List<String>)

/** Максимальный размер файла фото профиля и наборов (МБ): снимки камер часто весят >10 МБ. */
const val MAX_AVATAR_FILE_MB = 10