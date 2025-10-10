package com.smarttoolfactory.cropper.draw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.smarttoolfactory.cropper.model.CropImageMask
import com.smarttoolfactory.cropper.model.CropOutline
import com.smarttoolfactory.cropper.model.CropPath
import com.smarttoolfactory.cropper.model.CropShape
import com.smarttoolfactory.cropper.util.drawGrid
import com.smarttoolfactory.cropper.util.drawWithLayer
import com.smarttoolfactory.cropper.util.scaleAndTranslatePath

/**
 * Draw overlay composed of 9 rectangles. When [drawHandles]
 * is set draw handles for changing drawing rectangle
 */
@Composable
internal fun DrawingOverlay(
    modifier: Modifier,
    drawOverlay: Boolean,
    rect: Rect,
    cropOutline: CropOutline,
    drawGrid: Boolean,
    transparentColor: Color,
    overlayColor: Color,
    handleColor: Color,
    gridStrokeWidth: Dp,
    drawHandles: Boolean,
    handleSize: Float,
    handleStrokeWidth: Dp,
    handleStrokeCap: StrokeCap,
    handleStrokeJoin: StrokeJoin,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
    topLeftHandleDescription: String? = null,
    topRightHandleDescription: String? = null,
    bottomLeftHandleDescription: String? = null,
    bottomRightHandleDescription: String? = null,
) {
    val density = LocalDensity.current
    val layoutDirection: LayoutDirection = LocalLayoutDirection.current

    val strokeWidthPx = density.run { gridStrokeWidth.toPx() }
    val handleStrokeWidthPx = density.run { handleStrokeWidth.toPx() }

    val pathHandles = remember {
        Path()
    }

    Box(modifier = modifier) {
        when (cropOutline) {
            is CropShape -> {

                val outline = remember(rect, cropOutline) {
                    cropOutline.shape.createOutline(rect.size, layoutDirection, density)
                }

                DrawingOverlayImpl(
                    modifier = Modifier.fillMaxSize(),
                    drawOverlay = drawOverlay,
                    rect = rect,
                    drawGrid = drawGrid,
                    transparentColor = transparentColor,
                    overlayColor = overlayColor,
                    handleColor = handleColor,
                    strokeWidth = strokeWidthPx,
                    drawHandles = drawHandles,
                    handleSize = handleSize,
                    pathHandles = pathHandles,
                    handleStrokeWidth = handleStrokeWidthPx,
                    handleStrokeCap = handleStrokeCap,
                    handleStrokeJoin = handleStrokeJoin,
                    outline = outline,
                    onDrawGrid = onDrawGrid,
                )
            }
            is CropPath -> {
                val path = remember(rect, cropOutline) {
                    Path().apply {
                        addPath(cropOutline.path)
                        scaleAndTranslatePath(rect.width, rect.height)
                    }
                }


                DrawingOverlayImpl(
                    modifier = Modifier.fillMaxSize(),
                    drawOverlay = drawOverlay,
                    rect = rect,
                    drawGrid = drawGrid,
                    transparentColor = transparentColor,
                    overlayColor = overlayColor,
                    handleColor = handleColor,
                    strokeWidth = strokeWidthPx,
                    drawHandles = drawHandles,
                    handleSize = handleSize,
                    pathHandles = pathHandles,
                    handleStrokeWidth = handleStrokeWidthPx,
                    handleStrokeCap = handleStrokeCap,
                    handleStrokeJoin = handleStrokeJoin,
                    path = path,
                    onDrawGrid = onDrawGrid,
                )
            }
            is CropImageMask -> {
                val imageBitmap = cropOutline.image

                DrawingOverlayImpl(
                    modifier = Modifier.fillMaxSize(),
                    drawOverlay = drawOverlay,
                    rect = rect,
                    drawGrid = drawGrid,
                    transparentColor = transparentColor,
                    overlayColor = overlayColor,
                    handleColor = handleColor,
                    strokeWidth = strokeWidthPx,
                    drawHandles = drawHandles,
                    handleSize = handleSize,
                    pathHandles = pathHandles,
                    handleStrokeWidth = handleStrokeWidthPx,
                    handleStrokeCap = handleStrokeCap,
                    handleStrokeJoin = handleStrokeJoin,
                    image = imageBitmap,
                    onDrawGrid = onDrawGrid,
                )
            }
        }

        // Add accessibility overlays for each handle when handles are enabled
        if (drawHandles && rect != Rect.Zero) {
            val accessibilityBoxSize = 44.dp
            val density = LocalDensity.current

            // Top Left Handle
            topLeftHandleDescription?.let { description ->
                Box(
                    modifier = Modifier
                        .size(accessibilityBoxSize)
                        .offset(
                            x = with(density) { rect.left.toDp() } - accessibilityBoxSize / 2,
                            y = with(density) { rect.top.toDp() } - accessibilityBoxSize / 2
                        )
                        .semantics {
                            contentDescription = description
                        }
                )
            }

            // Top Right Handle
            topRightHandleDescription?.let { description ->
                Box(
                    modifier = Modifier
                        .size(accessibilityBoxSize)
                        .offset(
                            x = with(density) { rect.right.toDp() } - accessibilityBoxSize / 2,
                            y = with(density) { rect.top.toDp() } - accessibilityBoxSize / 2
                        )
                        .semantics {
                            contentDescription = description
                        }
                )
            }

            // Bottom Left Handle
            bottomLeftHandleDescription?.let { description ->
                Box(
                    modifier = Modifier
                        .size(accessibilityBoxSize)
                        .offset(
                            x = with(density) { rect.left.toDp() } - accessibilityBoxSize / 2,
                            y = with(density) { rect.bottom.toDp() } - accessibilityBoxSize / 2
                        )
                        .semantics {
                            contentDescription = description
                        }
                )
            }

            // Bottom Right Handle
            bottomRightHandleDescription?.let { description ->
                Box(
                    modifier = Modifier
                        .size(accessibilityBoxSize)
                        .offset(
                            x = with(density) { rect.right.toDp() } - accessibilityBoxSize / 2,
                            y = with(density) { rect.bottom.toDp() } - accessibilityBoxSize / 2
                        )
                        .semantics {
                            contentDescription = description
                        }
                )
            }
        }
    }
}

@Composable
private fun DrawingOverlayImpl(
    modifier: Modifier,
    drawOverlay: Boolean,
    rect: Rect,
    drawGrid: Boolean,
    transparentColor: Color,
    overlayColor: Color,
    handleColor: Color,
    strokeWidth: Float,
    drawHandles: Boolean,
    handleSize: Float,
    pathHandles: Path,
    handleStrokeWidth: Float,
    handleStrokeCap: StrokeCap,
    handleStrokeJoin: StrokeJoin,
    outline: Outline,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
) {
    Canvas(modifier = modifier) {
        drawOverlay(
            drawOverlay,
            rect,
            drawGrid,
            transparentColor,
            overlayColor,
            handleColor,
            strokeWidth,
            drawHandles,
            handleSize,
            handleStrokeWidth,
            pathHandles,
            handleStrokeCap,
            handleStrokeJoin,
            onDrawGrid,
        ) {
            drawCropOutline(outline = outline)
        }
    }
}

@Composable
private fun DrawingOverlayImpl(
    modifier: Modifier,
    drawOverlay: Boolean,
    rect: Rect,
    drawGrid: Boolean,
    transparentColor: Color,
    overlayColor: Color,
    handleColor: Color,
    strokeWidth: Float,
    drawHandles: Boolean,
    handleSize: Float,
    pathHandles: Path,
    handleStrokeWidth: Float,
    handleStrokeCap: StrokeCap,
    handleStrokeJoin: StrokeJoin,
    path: Path,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
) {
    Canvas(modifier = modifier) {
        drawOverlay(
            drawOverlay,
            rect,
            drawGrid,
            transparentColor,
            overlayColor,
            handleColor,
            strokeWidth,
            drawHandles,
            handleSize,
            handleStrokeWidth,
            pathHandles,
            handleStrokeCap,
            handleStrokeJoin,
            onDrawGrid,
        ) {
            drawCropPath(path)
        }
    }
}

@Composable
private fun DrawingOverlayImpl(
    modifier: Modifier,
    drawOverlay: Boolean,
    rect: Rect,
    drawGrid: Boolean,
    transparentColor: Color,
    overlayColor: Color,
    handleColor: Color,
    strokeWidth: Float,
    drawHandles: Boolean,
    handleSize: Float,
    pathHandles: Path,
    handleStrokeWidth: Float,
    handleStrokeCap: StrokeCap,
    handleStrokeJoin: StrokeJoin,
    image: ImageBitmap,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
) {
    Canvas(modifier = modifier) {
        drawOverlay(
            drawOverlay,
            rect,
            drawGrid,
            transparentColor,
            overlayColor,
            handleColor,
            strokeWidth,
            drawHandles,
            handleSize,
            handleStrokeWidth,
            pathHandles,
            handleStrokeCap,
            handleStrokeJoin,
            onDrawGrid,
        ) {
            drawCropImage(rect, image)
        }
    }
}

private fun DrawScope.drawOverlay(
    drawOverlay: Boolean,
    rect: Rect,
    drawGrid: Boolean,
    transparentColor: Color,
    overlayColor: Color,
    handleColor: Color,
    gridStrokeWidth: Float,
    drawHandles: Boolean,
    handleSize: Float,
    handleStrokeWidth: Float,
    pathHandles: Path,
    handleStrokeCap: StrokeCap,
    handleStrokeJoin: StrokeJoin,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
    drawBlock: DrawScope.() -> Unit,
) {
   drawWithLayer {

        // Destination
        drawRect(transparentColor)

        // Source
        translate(left = rect.left, top = rect.top) {
            drawBlock()
        }

        if (drawGrid) {
            if (onDrawGrid != null) {
                onDrawGrid(rect, gridStrokeWidth, overlayColor)
            } else {
                drawGrid(
                    rect = rect,
                    strokeWidth = gridStrokeWidth,
                    color = overlayColor,
                )
            }
        }
    }

    if (drawOverlay) {
        drawRect(
            topLeft = rect.topLeft,
            size = rect.size,
            color = overlayColor,
            style = Stroke(width = gridStrokeWidth)
        )

        if (drawHandles) {
            pathHandles.apply {
                reset()
                updateHandlePath(rect, handleSize)
            }

            drawPath(
                path = pathHandles,
                color = handleColor,
                style = Stroke(
                    width = handleStrokeWidth,
                    cap = handleStrokeCap,
                    join = handleStrokeJoin
                )
            )
        }
    }
}

private fun DrawScope.drawCropImage(
    rect: Rect,
    imageBitmap: ImageBitmap,
    blendMode: BlendMode = BlendMode.DstOut
) {
    drawImage(
        image = imageBitmap,
        dstSize = IntSize(rect.size.width.toInt(), rect.size.height.toInt()),
        blendMode = blendMode
    )
}

private fun DrawScope.drawCropOutline(
    outline: Outline,
    blendMode: BlendMode = BlendMode.SrcOut
) {
    drawOutline(
        outline = outline,
        color = Color.Transparent,
        blendMode = blendMode
    )
}

private fun DrawScope.drawCropPath(
    path: Path,
    blendMode: BlendMode = BlendMode.SrcOut
) {
    drawPath(
        path = path,
        color = Color.Transparent,
        blendMode = blendMode
    )
}

private fun Path.updateHandlePath(
    rect: Rect,
    handleSize: Float
) {
    if (rect != Rect.Zero) {
        // Top left lines
        moveTo(rect.topLeft.x, rect.topLeft.y + handleSize)
        lineTo(rect.topLeft.x, rect.topLeft.y)
        lineTo(rect.topLeft.x + handleSize, rect.topLeft.y)

        // Top right lines
        moveTo(rect.topRight.x - handleSize, rect.topRight.y)
        lineTo(rect.topRight.x, rect.topRight.y)
        lineTo(rect.topRight.x, rect.topRight.y + handleSize)

        // Bottom right lines
        moveTo(rect.bottomRight.x, rect.bottomRight.y - handleSize)
        lineTo(rect.bottomRight.x, rect.bottomRight.y)
        lineTo(rect.bottomRight.x - handleSize, rect.bottomRight.y)

        // Bottom left lines
        moveTo(rect.bottomLeft.x + handleSize, rect.bottomLeft.y)
        lineTo(rect.bottomLeft.x, rect.bottomLeft.y)
        lineTo(rect.bottomLeft.x, rect.bottomLeft.y - handleSize)
    }
}
