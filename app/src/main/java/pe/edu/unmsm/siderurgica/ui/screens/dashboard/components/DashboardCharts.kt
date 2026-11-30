package pe.edu.unmsm.siderurgica.ui.screens.dashboard.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.core.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.core.cartesian.data.LineCartesianLayerModel
import pe.edu.unmsm.siderurgica.ui.common.money
import pe.edu.unmsm.siderurgica.ui.theme.LocalDashboardPalette

@Composable
fun LineChart(values: List<Pair<String, Long>>) {
    val shown = values.takeLast(7)
    val model = remember(shown) {
        CartesianChartModel(
            LineCartesianLayerModel.build { series(shown.map { it.second }) }
        )
    }
    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberLineCartesianLayer(),
            startAxis = VerticalAxis.rememberStart(),
            bottomAxis = HorizontalAxis.rememberBottom()
        ),
        model = model,
        modifier = Modifier.fillMaxWidth().height(188.dp)
    )
    ChartLabels(shown)
}

@Composable
fun ColumnChart(values: List<Pair<String, Long>>, currency: Boolean) {
    val shown = values.take(5)
    val model = remember(shown) {
        CartesianChartModel(
            ColumnCartesianLayerModel.build { series(shown.map { it.second }) }
        )
    }
    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberColumnCartesianLayer(),
            startAxis = VerticalAxis.rememberStart(),
            bottomAxis = HorizontalAxis.rememberBottom()
        ),
        model = model,
        modifier = Modifier.fillMaxWidth().height(180.dp)
    )
    ChartLabels(shown, currency)
}

@Composable
private fun ChartLabels(values: List<Pair<String, Long>>, currency: Boolean = true) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        values.forEach { (label, value) ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label.take(10), style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
                Text(
                    text = if (currency && value >= 1000) money(value) else value.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun DonutChart(values: List<Pair<String, Int>>, label: String) {
    val palette = LocalDashboardPalette.current
    val colors = listOf(palette.warning, palette.success, palette.purchase)
    val total = values.sumOf { it.second }.coerceAtLeast(1)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.size(118.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                var start = -90f
                values.forEachIndexed { index, (_, amount) ->
                    val sweep = amount.toFloat() / total * 360f
                    drawArc(
                        color = colors[index % colors.size],
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(width = 18.dp.toPx())
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(total.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            values.forEachIndexed { index, (itemLabel, amount) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(9.dp),
                        shape = RoundedCornerShape(50),
                        color = colors[index % colors.size]
                    ) {}
                    Text("$itemLabel: $amount", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
