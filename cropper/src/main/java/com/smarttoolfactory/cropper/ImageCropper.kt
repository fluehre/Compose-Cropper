package com.smarttoolfactory.cropper

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.smarttoolfactory.cropper.crop.CropAgent
import com.smarttoolfactory.cropper.draw.DrawingOverlay
import com.smarttoolfactory.cropper.draw.ImageDrawCanvas
import com.smarttoolfactory.cropper.image.ImageWithConstraints
import com.smarttoolfactory.cropper.image.getScaledImageBitmap
import com.smarttoolfactory.cropper.model.CropData
import com.smarttoolfactory.cropper.model.CropOutline
import com.smarttoolfactory.cropper.settings.CropDefaults
import com.smarttoolfactory.cropper.settings.CropProperties
import com.smarttoolfactory.cropper.settings.CropStyle
import com.smarttoolfactory.cropper.settings.CropType
import com.smarttoolfactory.cropper.state.DynamicCropState
import com.smarttoolfactory.cropper.state.cropData
import com.smarttoolfactory.cropper.state.rememberCropState
import com.smarttoolfactory.cropper.util.drawWithLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

@Composable
fun ImageCropper(
    modifier: Modifier = Modifier,
    imageBitmap: ImageBitmap,
    contentDescription: String?,
    cropStyle: CropStyle = CropDefaults.style(),
    cropProperties: CropProperties,
    filterQuality: FilterQuality = DrawScope.DefaultFilterQuality,
    crop: Boolean = false,
    backgroundColor: Color = Color.Black,
    animateVisibility: Boolean = true,
    snapToState: MutableState<CropData?>? = null,
    snapRequiresKeysChange: MutableState<Boolean>? = null,
    imageSizeVersion: Int = 0,
    onCropStateChanged: ((CropData) -> Unit)? = null,
    onCropStart: (Rect) -> Unit,
    onCropSuccess: (ImageBitmap) -> Unit,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)? = null,
) {

    ImageWithConstraints(
        modifier = modifier.clipToBounds(),
        contentScale = cropProperties.contentScale,
        contentDescription = contentDescription,
        filterQuality = filterQuality,
        imageBitmap = imageBitmap,
        drawImage = false
    ) {

        // No crop operation is applied by ScalableImage so rect points to bounds of original
        // bitmap
        val scaledImageBitmap = getScaledImageBitmap(
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            rect = rect,
            bitmap = imageBitmap,
            contentScale = cropProperties.contentScale,
        )

        // Container Dimensions
        val containerWidthPx = constraints.maxWidth
        val containerHeightPx = constraints.maxHeight

        val containerWidth: Dp
        val containerHeight: Dp

        // Bitmap Dimensions
        val bitmapWidth = scaledImageBitmap.width
        val bitmapHeight = scaledImageBitmap.height

        // Dimensions of Composable that displays Bitmap
        val imageWidthPx: Int
        val imageHeightPx: Int

        with(LocalDensity.current) {
            imageWidthPx = imageWidth.roundToPx()
            imageHeightPx = imageHeight.roundToPx()
            containerWidth = containerWidthPx.toDp()
            containerHeight = containerHeightPx.toDp()
        }

        val cropType = cropProperties.cropType
        val contentScale = cropProperties.contentScale
        val fixedAspectRatio = cropProperties.fixedAspectRatio
        val cropOutline = cropProperties.cropOutlineProperty.cropOutline

        // Allow client to force a given crop state (e.g. undo/redo).
        // We need this earlier to track pending rotation snaps.
        var pendingSnap by remember { mutableStateOf<CropData?>(null) }

        // Hold last stable dimensions to avoid creating a new crop state while a pending
        // rotation snap is waiting to be applied. This prevents a transient state from drawing.
        var lastImageWidthPx by remember { mutableIntStateOf(imageWidthPx) }
        var lastImageHeightPx by remember { mutableIntStateOf(imageHeightPx) }
        val hasPendingRotation = (snapRequiresKeysChange?.value == true) && (pendingSnap != null)
        val effImageWidthPx = if (hasPendingRotation) lastImageWidthPx else imageWidthPx
        val effImageHeightPx = if (hasPendingRotation) lastImageHeightPx else imageHeightPx

        // these keys are for resetting cropper when image width/height, contentScale or
        // overlay aspect ratio changes (use effective width/height during pending rotation)
        val resetKeys =
            getResetKeys(
                effImageWidthPx,
                effImageHeightPx,
                contentScale,
                cropType,
                fixedAspectRatio
            )

        // On keys change (e.g., rotation), start with null to force reapply of lastAppliedData
        val cropData = remember(resetKeys) { mutableStateOf<CropData?>(null) }
        var lastAppliedData by remember { mutableStateOf<CropData?>(null) }
        var suppressNextUpdateProps by remember { mutableStateOf(false) }
        // Reset readiness immediately when reset keys change to avoid one-frame draws
        var isCropStateReady by remember(resetKeys) { mutableStateOf(false) }

        val initialOverlayForReset = if (hasPendingRotation) null else snapToState?.value?.overlayRect?.toRect()

        val cropState = rememberCropState(
            imageSize = IntSize(bitmapWidth, bitmapHeight),
            containerSize = IntSize(containerWidthPx, containerHeightPx),
            drawAreaSize = IntSize(effImageWidthPx, effImageHeightPx),
            cropProperties = cropProperties,
            keys = resetKeys,
            onCropStateChanged = {
                if (cropData.value != it) {
                    cropData.value = it
                    onCropStateChanged?.invoke(it)
                }
            },
            initialOverlayRect = initialOverlayForReset
        )

        LaunchedEffect(Unit) {
            // Never render until we've applied a stable state
            isCropStateReady = false
            cropData.value?.let { saved ->
                cropState.resetToData(saved)
                isCropStateReady = true
            } ?: run {
                // If we have a previously applied data (e.g., from pending snap), re-apply it
                lastAppliedData?.let { applied ->
                    cropState.requestSkipClampOnce()
                    cropState.resetToData(applied)
                    isCropStateReady = true
                } ?: run {
                    onCropStateChanged?.invoke(cropState.cropData)
                    isCropStateReady = true
                }
            }
        }

        LaunchedEffect(snapToState?.value) {
            snapToState?.value?.let { incoming ->
                val mustWait = (snapRequiresKeysChange?.value == true)
                if (mustWait) {
                    pendingSnap = incoming
                } else if (incoming != cropState.cropData) {
                    // Ensure resetToData does not clamp/realign for this incoming state
                    cropState.requestSkipClampOnce()
                    cropState.resetToData(incoming)
                    lastAppliedData = incoming
                    suppressNextUpdateProps = true
                }
            }
        }

        LaunchedEffect(resetKeys) {
            // Keys changed (likely rotation). Hold rendering until we apply the right state.
            pendingSnap?.let { data ->
                if (data != cropState.cropData) {
                    cropState.requestSkipClampOnce()
                    cropState.resetToData(data)
                    lastAppliedData = data
                    suppressNextUpdateProps = true
                }
                snapToState?.value = null
                snapRequiresKeysChange?.value = false
                pendingSnap = null
                isCropStateReady = true
            } ?: run {
                // No pending snap; re-apply last stable state if exists
                lastAppliedData?.let { applied ->
                    cropState.requestSkipClampOnce()
                    cropState.resetToData(applied)
                    suppressNextUpdateProps = true
                    isCropStateReady = true
                } ?: run {
                    // Nothing to apply; allow rendering
                    isCropStateReady = true
                }
            }
        }

        LaunchedEffect(imageSizeVersion) {
            pendingSnap?.let { data ->
                if (data != cropState.cropData) {
                    cropState.requestSkipClampOnce()
                    cropState.resetToData(data)
                    lastAppliedData = data
                    suppressNextUpdateProps = true
                }
                snapToState?.value = null
                snapRequiresKeysChange?.value = false
                pendingSnap = null
            }
        }

        val isHandleTouched by remember(cropState) {
            derivedStateOf {
                cropState is DynamicCropState && handlesTouched(cropState.touchRegion)
            }
        }

        // Track last stable draw area size to keep reset keys steady during pending rotation.
        LaunchedEffect(imageWidthPx, imageHeightPx, hasPendingRotation) {
            if (!hasPendingRotation) {
                lastImageWidthPx = imageWidthPx
                lastImageHeightPx = imageHeightPx
            }
        }

        val pressedStateColor = remember(cropStyle.backgroundColor){
            cropStyle.backgroundColor
                .copy(cropStyle.backgroundColor.alpha * .7f)
        }

        val transparentColor by animateColorAsState(
            animationSpec = tween(300, easing = LinearEasing),
            targetValue = if (isHandleTouched) pressedStateColor else cropStyle.backgroundColor
        )

        // Crops image when user invokes crop operation
        Crop(
            crop,
            scaledImageBitmap,
            cropState.cropRect,
            cropOutline,
            onCropStart,
            onCropSuccess,
            cropProperties.requiredSize,
            cropState.rotation
        )

        val imageModifier = Modifier
            .size(containerWidth, containerHeight)
            .crop(
                keys = resetKeys,
                cropState = cropState
            )

        LaunchedEffect(key1 = cropProperties) {
            val waiting = (snapRequiresKeysChange?.value == true) || (pendingSnap != null)
            if (waiting || suppressNextUpdateProps) {
                suppressNextUpdateProps = false
            } else {
                cropState.updateProperties(cropProperties)
            }
        }

        /// Create a MutableTransitionState<Boolean> for the AnimatedVisibility.
        var visible by remember { mutableStateOf(!animateVisibility) }

        LaunchedEffect(Unit) {
            if (animateVisibility) {
                delay(100)
                visible = true
            }
        }

        // During reset/apply, keep drawing last applied overlay rect to avoid a transient
        // full-image overlay flicker.
        val drawingOverlayRect = if (isCropStateReady) {
            cropState.overlayRect
        } else {
            lastAppliedData?.overlayRect?.toRect() ?: cropState.overlayRect
        }

        ImageCropper(
            modifier = imageModifier,
            visible = visible && isCropStateReady,
            animateVisibility = animateVisibility,
            imageBitmap = imageBitmap,
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            imageWidthPx = imageWidthPx,
            imageHeightPx = imageHeightPx,
            handleSize = cropProperties.handleSize,
            overlayRect = drawingOverlayRect,
            cropType = cropType,
            cropOutline = cropOutline,
            cropStyle = cropStyle,
            transparentColor = transparentColor,
            backgroundColor = backgroundColor,
            onDrawGrid = onDrawGrid,
        )
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun ImageCropper(
    modifier: Modifier,
    visible: Boolean,
    animateVisibility: Boolean,
    imageBitmap: ImageBitmap,
    containerWidth: Dp,
    containerHeight: Dp,
    imageWidthPx: Int,
    imageHeightPx: Int,
    handleSize: Float,
    cropType: CropType,
    cropOutline: CropOutline,
    cropStyle: CropStyle,
    overlayRect: Rect,
    transparentColor: Color,
    backgroundColor: Color,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {

        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(tween(if (animateVisibility) 500 else 0))
        ) {

            ImageCropperImpl(
                modifier = modifier,
                imageBitmap = imageBitmap,
                containerWidth = containerWidth,
                containerHeight = containerHeight,
                imageWidthPx = imageWidthPx,
                imageHeightPx = imageHeightPx,
                cropType = cropType,
                cropOutline = cropOutline,
                handleSize = handleSize,
                cropStyle = cropStyle,
                rectOverlay = overlayRect,
                transparentColor = transparentColor,
                onDrawGrid = onDrawGrid,
            )
        }

        // TODO Remove this text when cropper is complete. This is for debugging
//            val rectCrop = cropState.cropRect
//            val drawAreaRect = cropState.drawAreaRect
//            val pan = cropState.pan
//            val zoom = cropState.zoom
//            Text(
//                modifier = Modifier.align(Alignment.TopStart),
//                color = Color.White,
//                fontSize = 10.sp,
//                text = "imageWidthInPx: $imageWidthPx, imageHeightInPx: $imageHeightPx\n" +
//                        "bitmapWidth: $bitmapWidth, bitmapHeight: $bitmapHeight\n" +
//                        "zoom: $zoom, pan: $pan\n" +
//                        "drawAreaRect: $drawAreaRect, size: ${drawAreaRect.size}\n" +
//                        "overlayRect: ${cropState.overlayRect}, size: ${cropState.overlayRect.size}\n" +
//                        "cropRect: $rectCrop, size: ${rectCrop.size}"
//            )
    }
}

@Composable
private fun ImageCropperImpl(
    modifier: Modifier,
    imageBitmap: ImageBitmap,
    containerWidth: Dp,
    containerHeight: Dp,
    imageWidthPx: Int,
    imageHeightPx: Int,
    cropType: CropType,
    cropOutline: CropOutline,
    handleSize: Float,
    cropStyle: CropStyle,
    transparentColor: Color,
    rectOverlay: Rect,
    onDrawGrid: (DrawScope.(rect: Rect, strokeWidth: Float, color: Color) -> Unit)?,
) {

    Box(contentAlignment = Alignment.Center) {

        // Draw Image
        ImageDrawCanvas(
            modifier = modifier,
            imageBitmap = imageBitmap,
            imageWidth = imageWidthPx,
            imageHeight = imageHeightPx
        )

        // Mask out anything outside the base fit box so zoomed-outside areas are not visible
        // Visible area window = base fit rect. Overlay will further intersect this window.
        Canvas(modifier = Modifier.size(containerWidth, containerHeight)) {
            val baseLeft = (size.width - imageWidthPx) / 2f
            val baseTop = (size.height - imageHeightPx) / 2f
            val baseWidth = imageWidthPx.toFloat()
            val baseHeight = imageHeightPx.toFloat()

            drawWithLayer {
                // Cover entire container with scrim
                drawRect(color = transparentColor)
                // Cut a rectangular hole for the base image fit box
                drawRect(
                    color = Color.Transparent,
                    topLeft = Offset(baseLeft, baseTop),
                    size = Size(baseWidth, baseHeight),
                    blendMode = BlendMode.SrcOut
                )
            }
        }

        val drawOverlay = cropStyle.drawOverlay

        val drawGrid = cropStyle.drawGrid
        val overlayColor = cropStyle.overlayColor
        val handleColor = cropStyle.handleColor
        val drawHandles = cropType == CropType.Dynamic
        val strokeWidth = cropStyle.gridStrokeWidth
        val handleStrokeWidth = cropStyle.handleStrokeWidth
        val handleStrokeCap = cropStyle.handleStrokeCap
        val handleStrokeJoin = cropStyle.handleStrokeJoin

        DrawingOverlay(
            modifier = Modifier.size(containerWidth, containerHeight),
            drawOverlay = drawOverlay,
            rect = rectOverlay,
            cropOutline = cropOutline,
            drawGrid = drawGrid,
            overlayColor = overlayColor,
            handleColor = handleColor,
            gridStrokeWidth = strokeWidth,
            drawHandles = drawHandles,
            handleSize = handleSize,
            handleStrokeWidth = handleStrokeWidth,
            handleStrokeCap = handleStrokeCap,
            handleStrokeJoin = handleStrokeJoin,
            transparentColor = transparentColor,
            onDrawGrid = onDrawGrid,
            topLeftHandleDescription = cropStyle.topLeftHandleDescription,
            topRightHandleDescription = cropStyle.topRightHandleDescription,
            bottomLeftHandleDescription = cropStyle.bottomLeftHandleDescription,
            bottomRightHandleDescription = cropStyle.bottomRightHandleDescription,
        )

    }
}

@Composable
private fun Crop(
    crop: Boolean,
    scaledImageBitmap: ImageBitmap,
    cropRect: Rect,
    cropOutline: CropOutline,
    onCropStart: (Rect) -> Unit,
    onCropSuccess: (ImageBitmap) -> Unit,
    requiredSize: IntSize?,
    rotation: Float
) {

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    // Crop Agent is responsible for cropping image
    val cropAgent = remember { CropAgent() }

    LaunchedEffect(crop) {
        if (crop) {
            flow {
                val croppedImageBitmap = cropAgent.crop(
                    scaledImageBitmap,
                    cropRect,
                    cropOutline,
                    layoutDirection,
                    density,
                    rotation
                )
                if (requiredSize != null) {
                    emit(
                        cropAgent.resize(
                            croppedImageBitmap,
                            requiredSize.width,
                            requiredSize.height,
                        )
                    )
                } else {
                    emit(croppedImageBitmap)
                }
            }
                .flowOn(Dispatchers.Default)
                .onStart {
                    onCropStart(cropRect)
                }
                .onEach {
                    onCropSuccess(it)
                }
                .launchIn(this)
        }
    }
}

@Composable
private fun getResetKeys(
    imageWidthPx: Int,
    imageHeightPx: Int,
    contentScale: ContentScale,
    cropType: CropType,
    fixedAspectRatio: Boolean,
) = remember(
    imageWidthPx,
    imageHeightPx,
    contentScale,
    cropType,
    fixedAspectRatio,
) {
    arrayOf(
        imageWidthPx,
        imageHeightPx,
        contentScale,
        cropType,
        fixedAspectRatio,
    )
}
