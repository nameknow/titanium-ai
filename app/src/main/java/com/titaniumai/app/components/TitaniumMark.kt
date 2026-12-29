package com.titaniumai.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun TitaniumMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalTitaniumPalette.current.onBackground
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        val leftWing = Path().apply {
            moveTo(w * 0.14f, h * 0.16f)
            lineTo(w * 0.54f, h * 0.16f)
            lineTo(w * 0.42f, h * 0.31f)
            lineTo(w * 0.14f, h * 0.31f)
            close()
        }

        val mainStem = Path().apply {
            moveTo(w * 0.61f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.31f)
            lineTo(w * 0.57f, h * 0.31f)
            lineTo(w * 0.57f, h * 0.86f)
            lineTo(w * 0.43f, h * 0.86f)
            lineTo(w * 0.43f, h * 0.36f)
            close()
        }

        drawPath(path = leftWing, color = tint)
        drawPath(path = mainStem, color = tint)
    }
}
