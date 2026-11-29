package pe.edu.unmsm.siderurgica.data.documents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Prepara la foto o la firma de la entrega: orienta, reduce y guarda como JPEG en filesDir/documentos,
 * la carpeta que acepta DispatchEvidenceRepository (igual que las fotos de recepción). Sin OCR.
 */
object DispatchImageStore {
    private const val MAX_SIDE = 1600
    private const val LIMIT = 10 * 1024 * 1024

    suspend fun fromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0) { "No se pudo leer la imagen. Prueba otra fotografía." }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("No se pudo abrir la imagen.")
        val exif = context.contentResolver.openInputStream(uri).use { stream -> stream?.let { androidx.exifinterface.media.ExifInterface(it) } }
        val transform = android.graphics.Matrix().apply {
            if (exif?.isFlipped == true) postScale(-1f, 1f)
            postRotate((exif?.rotationDegrees ?: 0).toFloat())
        }
        val bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
        if (bitmap !== decoded) decoded.recycle()
        try { save(context, bitmap) } finally { bitmap.recycle() }
    }

    /** La firma llega ya dibujada sobre fondo blanco, para reutilizar la regla de Storage (JPEG). */
    suspend fun fromBitmap(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) { save(context, bitmap) }

    private fun save(context: Context, bitmap: Bitmap): String {
        val file = File(context.filesDir, "documentos/${java.util.UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        check(file.length() in 1 until LIMIT) { file.delete(); "La imagen supera 10 MB. Toma otra con menos detalle." }
        return file.absolutePath
    }
}
