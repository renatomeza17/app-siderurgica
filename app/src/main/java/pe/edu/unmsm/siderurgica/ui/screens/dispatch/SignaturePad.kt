package pe.edu.unmsm.siderurgica.ui.screens.dispatch

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.data.documents.DispatchImageStore
import pe.edu.unmsm.siderurgica.ui.common.*

/** Firma dibujada en Canvas y exportada a JPEG sobre fondo blanco (reutiliza la regla de Storage de la foto). */
@Composable internal fun SignaturePad(path: String, onSigned: (String) -> Unit, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf("") }
    fun finish() { if (current.isNotEmpty()) strokes.add(current); current = emptyList() }
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Firma del receptor", style = MaterialTheme.typography.titleMedium)
        Text("Pide al receptor que firme con el dedo dentro del recuadro y pulsa «Usar esta firma».")
        Canvas(Modifier.fillMaxWidth().height(180.dp).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outline)
            .onSizeChanged { size = it }
            .pointerInput(Unit) { detectDragGestures(
                onDragStart = { offset -> current = listOf(offset) },
                onDrag = { change, _ -> current = current + change.position; change.consume() },
                onDragEnd = { finish() }, onDragCancel = { finish() }) }) {
            val width = 4.dp.toPx()
            (strokes + listOf(current)).forEach { points ->
                if (points.size == 1) drawCircle(Color.Black, width / 2, points.first())
                else if (points.size > 1) drawPath(Path().apply { moveTo(points.first().x, points.first().y); points.drop(1).forEach { lineTo(it.x, it.y) } },
                    Color.Black, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { strokes.clear(); current = emptyList(); message = ""; onSigned("") }, enabled = !busy) { Text("Borrar") }
            Button(onClick = {
                val points = strokes.sumOf { it.size }
                if (points < 8 || size.width <= 0 || size.height <= 0) { message = "La firma es demasiado corta. Pide al receptor que firme de nuevo."; return@Button }
                busy = true; onBusy(true); message = ""
                scope.launch {
                    try {
                        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(bitmap); canvas.drawColor(android.graphics.Color.WHITE)
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.BLACK; style = android.graphics.Paint.Style.STROKE
                            strokeWidth = 5f; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND }
                        strokes.forEach { pts ->
                            if (pts.size == 1) canvas.drawPoint(pts.first().x, pts.first().y, paint)
                            else canvas.drawPath(android.graphics.Path().apply { moveTo(pts.first().x, pts.first().y); pts.drop(1).forEach { lineTo(it.x, it.y) } }, paint)
                        }
                        try { onSigned(DispatchImageStore.fromBitmap(context, bitmap)); message = "Firma lista." } finally { bitmap.recycle() }
                    } catch (e: Exception) { if (e is CancellationException) throw e; message = userMessage(e) }
                    finally { busy = false; onBusy(false) }
                }
            }, enabled = !busy && strokes.isNotEmpty()) { Text("Usar esta firma") }
        }
        if (path.isNotBlank()) Text("Firma guardada. Se enviará con la entrega.", style = MaterialTheme.typography.bodySmall)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Notice(message)
    } }
}
