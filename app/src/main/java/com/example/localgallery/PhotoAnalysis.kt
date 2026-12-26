package com.example.localgallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.times
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class PhotoAnalysisTool { Brush, Eraser, Browse, Box }
internal enum class BoxManipulation { Surface, Arcball }

internal class PhotoAnalysis(
    document: PhotoAnalysisDocument,
    private val onBoxDefaults: (PhotoBox) -> Unit,
    private val onChanged: (PhotoAnalysisDocument) -> Unit
) {
    private val strokes = mutableStateListOf<AnalysisStroke>()
    private val undoHistory = mutableStateListOf<AnalysisEdit>()
    private val redoHistory = mutableStateListOf<AnalysisEdit>()
    private var currentStroke by mutableStateOf<AnalysisStroke?>(null)
    private val boxes = mutableStateListOf<ProjectedBox>()
    private var boxPreview by mutableStateOf<ProjectedBox?>(null)
    private var nextBoxId = (document.boxes.maxOfOrNull { it.id } ?: 0L) + 1L

    var inkVisible by mutableStateOf(document.inkVisible)
        private set
    var boxesVisible by mutableStateOf(document.boxesVisible)
        private set
    var rotation by mutableIntStateOf(document.rotation)
        private set
    var selectedBoxId by mutableStateOf<Long?>(null)
        private set
    var creatingBox by mutableStateOf(false)
        private set
    var boxDraft by mutableStateOf<Rect?>(null)
        private set
    var boxManipulation by mutableStateOf<BoxManipulation?>(null)
        private set
    var arcballBounds: Rect? = null

    val canUndo get() = undoHistory.isNotEmpty()
    val canRedo get() = redoHistory.isNotEmpty()
    val canClear get() = strokes.isNotEmpty()
    val hasInk get() = canClear || currentStroke != null
    val hasBoxes get() = boxes.isNotEmpty()
    val selectedBox get() = boxPreview?.box ?: boxes.firstOrNull { it.box.id == selectedBoxId }?.box

    init {
        document.ink.forEach { strokes.add(AnalysisStroke.restore(it)) }
        document.boxes.forEach { boxes.add(ProjectedBox(it)) }
    }

    fun beginStroke(tool: PhotoAnalysisTool, point: Offset, style: BrushStyle) {
        val erase = tool == PhotoAnalysisTool.Eraser
        if (!inkVisible || (erase && !canClear)) return
        currentStroke = AnalysisStroke(erase, style, point)
    }

    fun extendStroke(point: Offset) {
        currentStroke?.extend(point)
    }

    fun finishStroke() {
        val stroke = currentStroke ?: return
        stroke.finish()
        currentStroke = null
        strokes.add(stroke)
        record(AnalysisEdit.AddInk(stroke))
    }

    fun cancelStroke() {
        currentStroke = null
    }

    fun undo() {
        if (boxManipulation != null) return
        val edit = undoHistory.removeLastOrNull() ?: return
        when (edit) {
            is AnalysisEdit.AddInk -> strokes.removeAt(strokes.lastIndex)
            is AnalysisEdit.ClearInk -> strokes.addAll(edit.previous)
            is AnalysisEdit.ChangeBox -> applyBoxEdit(edit, forward = false)
        }
        redoHistory.add(edit)
        save()
    }

    fun redo() {
        if (boxManipulation != null) return
        val edit = redoHistory.removeLastOrNull() ?: return
        when (edit) {
            is AnalysisEdit.AddInk -> strokes.add(edit.stroke)
            is AnalysisEdit.ClearInk -> strokes.clear()
            is AnalysisEdit.ChangeBox -> applyBoxEdit(edit, forward = true)
        }
        undoHistory.add(edit)
        save()
    }

    fun clear() {
        if (!canClear) return
        val edit = AnalysisEdit.ClearInk(strokes.toList())
        strokes.clear()
        record(edit)
    }

    fun toggleInk() {
        inkVisible = !inkVisible
        save()
    }

    fun toggleBoxes() {
        boxesVisible = !boxesVisible
        save()
    }

    fun rotatePhoto() {
        rotation = (rotation + 90) % 360
        save()
    }

    fun toggleBoxCreation() {
        creatingBox = !creatingBox
        boxDraft = null
    }

    fun cancelBoxCreation() {
        creatingBox = false
        boxDraft = null
    }

    fun addBox(plane: PhotoPlane, viewportCenter: Offset, defaults: BoxDefaults) {
        val center = plane.clamp(plane.toPhoto(viewportCenter))
        insertBox(PhotoBox(nextBoxId++, center.point(), defaults.dimensions,
            color = defaults.color, opacity = defaults.opacity))
    }

    fun updateBoxDraft(rect: Rect) {
        boxDraft = rect
    }

    fun finishBoxDraft(plane: PhotoPlane, minScreenSize: Float, defaults: BoxDefaults) {
        val rect = boxDraft ?: return
        if (rect.width < minScreenSize || rect.height < minScreenSize) return
        val top = plane.toPhoto(rect.topLeft)
        val bottom = plane.toPhoto(rect.bottomRight)
        val x = abs(bottom.x - top.x).coerceIn(MinBoxSize, MaxBoxSize)
        val y = abs(bottom.y - top.y).coerceIn(MinBoxSize, MaxBoxSize)
        val depthRatio = (defaults.dimensions.z / minOf(defaults.dimensions.x, defaults.dimensions.y)).coerceIn(0.3f, 0.85f)
        val z = (minOf(x, y) * depthRatio).coerceIn(MinBoxSize, MaxBoxSize)
        insertBox(PhotoBox(nextBoxId++, ((top + bottom) / 2f).point(), BoxVector(x, y, z),
            rotation = BoxVector(0f, 0f, 0f), color = defaults.color, opacity = defaults.opacity))
    }

    private fun insertBox(box: PhotoBox) {
        cancelBoxCreation()
        boxesVisible = true
        changeBox(boxes.size, before = null, after = box, selection = box.id)
    }

    fun duplicateBox(photoSize: Size) {
        val source = selectedBox ?: return
        val center = Offset(
            (source.center.x + 0.055f).coerceIn(0f, photoSize.width),
            (source.center.y + 0.055f).coerceIn(0f, photoSize.height)
        )
        insertBox(source.copy(id = nextBoxId++, center = center.point()))
    }

    fun deleteBox() {
        val index = boxes.indexOfFirst { it.box.id == selectedBoxId }
        if (index >= 0) {
            cancelBox()
            changeBox(index, before = boxes[index].box, after = null, selection = null)
        }
    }

    fun selectedControls(plane: PhotoPlane, density: Float): BoxControls? =
        selectedProjectedBox()?.let { BoxControls(it, plane, density) }

    private fun selectedProjectedBox(): ProjectedBox? =
        boxPreview ?: boxes.firstOrNull { it.box.id == selectedBoxId }

    fun boxAt(point: Offset): PhotoBox? {
        if (!boxesVisible) return null
        return boxes.asReversed().firstOrNull { it.hit(point) }?.box
    }

    fun restoreSelection(id: Long?) {
        selectedBoxId = id
    }

    fun beginBoxManipulation(source: BoxManipulation) {
        boxManipulation = source
    }

    fun previewBox(box: PhotoBox) {
        boxPreview = ProjectedBox(box)
    }

    fun editSelectedBox(edit: (PhotoBox) -> PhotoBox) {
        selectedBox?.let { previewBox(edit(it)) }
    }

    fun commitBox() {
        val preview = boxPreview ?: return
        boxPreview = null
        val index = boxes.indexOfFirst { it.box.id == preview.box.id }
        if (index >= 0 && boxes[index].box != preview.box) {
            val previous = boxes[index].box
            if (previous.dimensions != preview.box.dimensions || previous.color != preview.box.color ||
                previous.opacity != preview.box.opacity
            ) onBoxDefaults(preview.box)
            changeBox(index, previous, preview.box, preview.box.id)
        }
    }

    fun cancelBox() {
        boxPreview = null
        boxDraft = null
        boxManipulation = null
    }

    fun drawInk(scope: DrawScope) {
        strokes.forEach { it.draw(scope) }
        currentStroke?.draw(scope)
    }

    fun drawBoxes(scope: DrawScope, showSelection: Boolean, unitPerPixel: Float) {
        boxes.forEach { saved ->
            val projected = boxPreview?.takeIf { it.box.id == saved.box.id } ?: saved
            projected.draw(scope, showSelection && projected.box.id == selectedBoxId, unitPerPixel)
        }
    }

    private fun changeBox(index: Int, before: PhotoBox?, after: PhotoBox?, selection: Long?) {
        val edit = AnalysisEdit.ChangeBox(index, before, after, selectedBoxId, selection)
        applyBoxEdit(edit, forward = true)
        record(edit)
    }

    private fun applyBoxEdit(edit: AnalysisEdit.ChangeBox, forward: Boolean) {
        val remove = if (forward) edit.before else edit.after
        val replacement = if (forward) edit.after else edit.before
        if (remove != null) boxes.removeAt(edit.index)
        if (replacement != null) boxes.add(edit.index, ProjectedBox(replacement))
        selectedBoxId = if (forward) edit.selectionAfter else edit.selectionBefore
    }

    private fun record(edit: AnalysisEdit) {
        undoHistory.add(edit)
        redoHistory.clear()
        save()
    }

    private fun save() {
        onChanged(PhotoAnalysisDocument(strokes.map { it.record() }, boxes.map { it.box }, inkVisible, boxesVisible, rotation))
    }
}

private sealed interface AnalysisEdit {
    data class AddInk(val stroke: AnalysisStroke) : AnalysisEdit
    data class ClearInk(val previous: List<AnalysisStroke>) : AnalysisEdit
    data class ChangeBox(
        val index: Int, val before: PhotoBox?, val after: PhotoBox?,
        val selectionBefore: Long?, val selectionAfter: Long?
    ) : AnalysisEdit
}

private fun Offset.point() = PhotoPoint(x, y)

private class AnalysisStroke(private val erase: Boolean, private val style: BrushStyle, private val start: Offset) {
    private val samples = mutableListOf(start.point())
    private val path = Path().apply { moveTo(start.x, start.y) }
    private val previewPath = Path()
    private var previous: Offset? = null
    private var latest = start
    private var finished = false
    private var revision by mutableIntStateOf(0)

    fun extend(point: Offset) {
        val nextVector = point - latest
        if (nextVector.getDistanceSquared() < 0.00000004f) return
        val midpoint = (latest + point) / 2f
        val before = previous
        if (before == null) {
            path.lineTo(midpoint.x, midpoint.y)
        } else {
            val incoming = latest - before
            val cosine = (incoming.x * nextVector.x + incoming.y * nextVector.y) /
                (incoming.getDistance() * nextVector.getDistance())
            if (cosine < 0.5f) {
                path.lineTo(latest.x, latest.y)
                path.lineTo(midpoint.x, midpoint.y)
            } else {
                path.quadraticTo(latest.x, latest.y, midpoint.x, midpoint.y)
            }
        }
        previous = latest
        latest = point
        samples.add(point.point())
        revision++
    }

    fun finish() {
        path.lineTo(latest.x, latest.y)
        finished = true
    }

    fun record() = PhotoInk(erase, style, samples)

    fun draw(scope: DrawScope) = with(scope) {
        val color = if (erase) Color.Black else Color(style.color).copy(alpha = style.opacity)
        val blend = if (erase) BlendMode.Clear else BlendMode.SrcOver
        val width = if (erase) 0.045f else style.width
        if (revision == 0) {
            drawCircle(color, radius = width / 2f, center = start, blendMode = blend)
        } else {
            val visiblePath = if (finished) path else previewPath.apply {
                rewind()
                addPath(path)
                lineTo(latest.x, latest.y)
            }
            drawPath(visiblePath, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = blend)
        }
    }

    companion object {
        fun restore(record: PhotoInk): AnalysisStroke {
            val first = record.points.first()
            return AnalysisStroke(record.eraser, record.style, Offset(first.x, first.y)).apply {
                record.points.drop(1).forEach { extend(Offset(it.x, it.y)) }
                finish()
            }
        }
    }
}

internal class PhotoViewport {
    var sourceSize by mutableStateOf(Size.Unspecified)
    var viewportSize by mutableStateOf(IntSize.Zero)
    var positionInRoot = Offset.Zero
    var zoom by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set
    val ready get() = fittedPhotoSize(viewportSize.toSize(), sourceSize) != null

    fun plane(rotation: Int, viewport: Size = viewportSize.toSize()): PhotoPlane? =
        photoPlane(viewport, sourceSize, zoom, pan, rotation)

    fun reset() {
        zoom = 1f
        pan = Offset.Zero
    }

    fun toggleZoom() {
        zoom = if (zoom > 1f) 1f else 2f
        pan = Offset.Zero
    }

    fun transform(factor: Float, movement: Offset, centroid: Offset, rotation: Int) {
        val viewport = viewportSize.toSize()
        if (viewport.isEmpty()) return
        val next = (zoom * factor).coerceIn(1f, 5f)
        val ratio = next / zoom
        val anchor = if (centroid.isSpecified) centroid - viewport.center else Offset.Zero
        val proposed = pan * ratio + anchor * (1f - ratio) + movement
        val bounds = photoAnalysisBounds(viewport, sourceSize, next, Offset.Zero, rotation)?.size ?: viewport * next
        val maxX = ((bounds.width - viewport.width) / 2).coerceAtLeast(0f)
        val maxY = ((bounds.height - viewport.height) / 2).coerceAtLeast(0f)
        zoom = next
        pan = Offset(proposed.x.coerceIn(-maxX, maxX), proposed.y.coerceIn(-maxY, maxY))
    }
}

internal class PhotoPlane(
    val origin: Offset,
    val pixelsPerUnit: Float,
    val photoSize: Size,
    val rotation: Int
) {
    fun toPhoto(point: Offset): Offset = (point - origin).quarterTurn(360 - rotation) / pixelsPerUnit
    fun toScreen(point: Offset): Offset = origin + (point * pixelsPerUnit).quarterTurn(rotation)
    fun clamp(point: Offset): Offset = Offset(point.x.coerceIn(0f, photoSize.width), point.y.coerceIn(0f, photoSize.height))
    fun contains(point: Offset): Boolean = point.x in 0f..photoSize.width && point.y in 0f..photoSize.height
}

private fun Offset.quarterTurn(degrees: Int): Offset = when (degrees % 360) {
    90 -> Offset(-y, x)
    180 -> Offset(-x, -y)
    270 -> Offset(y, -x)
    else -> this
}

private fun fittedPhotoSize(viewport: Size, photoSize: Size): Size? {
    if (viewport.isEmpty() || !photoSize.isSpecified || photoSize.isEmpty() ||
        !photoSize.width.isFinite() || !photoSize.height.isFinite()
    ) return null
    return photoSize * ContentScale.Fit.computeScaleFactor(photoSize, viewport)
}

internal fun photoRotationFit(viewport: Size, photoSize: Size, rotation: Int): Float {
    if (rotation % 180 == 0) return 1f
    val fitted = fittedPhotoSize(viewport, photoSize) ?: return 1f
    return minOf(viewport.width / fitted.height, viewport.height / fitted.width)
}

internal fun photoPlane(viewport: Size, photoSize: Size, zoom: Float, pan: Offset, rotation: Int): PhotoPlane? {
    val fitted = fittedPhotoSize(viewport, photoSize) ?: return null
    val origin = Alignment.Center.align(
        IntSize(fitted.width.roundToInt(), fitted.height.roundToInt()),
        IntSize(viewport.width.roundToInt(), viewport.height.roundToInt()),
        LayoutDirection.Ltr
    )
    val scale = zoom * photoRotationFit(viewport, photoSize, rotation)
    val relativePosition = Offset(origin.x.toFloat(), origin.y.toFloat()) - viewport.center
    val screenOrigin = viewport.center + (relativePosition * scale).quarterTurn(rotation) + pan
    return PhotoPlane(screenOrigin, fitted.minDimension * scale, fitted / fitted.minDimension, rotation)
}

internal fun photoAnalysisBounds(viewport: Size, photoSize: Size, zoom: Float, pan: Offset, rotation: Int = 0): Rect? {
    val plane = photoPlane(viewport, photoSize, zoom, pan, rotation) ?: return null
    val start = plane.origin
    val end = plane.toScreen(Offset(plane.photoSize.width, plane.photoSize.height))
    return Rect(minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y))
}

internal fun Modifier.photoAnalysisInput(
    analysis: PhotoAnalysis,
    tool: PhotoAnalysisTool,
    brush: () -> BrushStyle,
    boxDefaults: () -> BoxDefaults,
    viewport: PhotoViewport
) = pointerInput(analysis, tool, viewport, analysis.rotation) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val plane = viewport.plane(analysis.rotation, size.toSize())
        val start = plane?.toPhoto(down.position)
        val previousSelection = analysis.selectedBoxId
        val isBox = tool == PhotoAnalysisTool.Box
        val creating = isBox && analysis.creatingBox
        val arcball = if (isBox && !creating && analysis.boxesVisible) {
            analysis.arcballBounds?.translate(-viewport.positionInRoot)?.takeIf { it.contains(down.position) && !it.isEmpty }
                ?.let { bounds ->
                    analysis.selectedBox?.let { ArcballDrag(it, bounds, analysis.rotation, down.position) }
                }
        } else null
        val controls = if (isBox && arcball == null && !creating && analysis.boxesVisible && plane != null) {
            analysis.selectedControls(plane, density)
        } else null
        val grip = controls?.hit(down.position)
        val selected = when {
            grip != null -> analysis.selectedBox
            isBox && arcball == null && !creating && start != null -> analysis.boxAt(start)
            else -> null
        }
        val isDrawing = tool == PhotoAnalysisTool.Brush || tool == PhotoAnalysisTool.Eraser
        if (isDrawing && start != null && plane.contains(start)) analysis.beginStroke(tool, start, brush())
        val canCreate = creating && start != null && plane.contains(start)
        var transforming = false
        var finished = false
        var draggingBox = false
        try {
            do {
                val event = awaitPointerEvent()
                if (event.changes.any { it.isConsumed }) break
                if (creating && !analysis.creatingBox) break
                val change = event.changes.firstOrNull { it.id == down.id }
                if (event.changes.count { it.pressed } > 1) {
                    if (!transforming) {
                        analysis.cancelStroke()
                        analysis.cancelBox()
                        if (isBox) analysis.restoreSelection(previousSelection)
                    }
                    transforming = true
                    viewport.transform(event.calculateZoom(), event.calculatePan(),
                        event.calculateCentroid(useCurrent = false), analysis.rotation)
                } else if (!transforming && plane != null && start != null && change != null) {
                    if (isDrawing) {
                        change.historical.forEach { analysis.extendStroke(plane.toPhoto(it.position)) }
                        analysis.extendStroke(plane.toPhoto(change.position))
                        if (!change.pressed) analysis.finishStroke()
                    } else if (arcball != null) {
                        arcball.update(change.position)?.let {
                            analysis.beginBoxManipulation(BoxManipulation.Arcball)
                            analysis.previewBox(it)
                        }
                        if (!change.pressed) analysis.commitBox()
                    } else if (isBox) {
                        val distance = change.position - down.position
                        draggingBox = draggingBox || distance.getDistance() > viewConfiguration.touchSlop
                        if (draggingBox && (canCreate || selected != null)) {
                            analysis.beginBoxManipulation(BoxManipulation.Surface)
                            if (!creating) analysis.restoreSelection(selected?.id)
                            when {
                                canCreate -> analysis.updateBoxDraft(boxDraftRect(plane, down.position, change.position))
                                selected != null && grip != null ->
                                    analysis.previewBox(controls.transformBox(selected, grip, down.position, change.position, plane))
                                selected != null -> {
                                    val delta = plane.toPhoto(change.position) - start
                                    val center = Offset(selected.center.x, selected.center.y)
                                    analysis.previewBox(selected.copy(center = plane.clamp(center + delta).point()))
                                }
                            }
                        }
                        if (!change.pressed) {
                            if (canCreate) analysis.finishBoxDraft(plane, 12.dp.toPx(), boxDefaults())
                            else if (!creating) {
                                if (!draggingBox) analysis.restoreSelection(selected?.id)
                                analysis.commitBox()
                            }
                        }
                    }
                    finished = !change.pressed
                }
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        } finally {
            analysis.cancelStroke()
            analysis.cancelBox()
            if (!finished && !transforming && isBox) {
                analysis.restoreSelection(previousSelection)
            }
        }
    }
}

@Composable
internal fun PhotoAnalysisInkLayer(analysis: PhotoAnalysis, viewport: PhotoViewport, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val plane = viewport.plane(analysis.rotation, size) ?: return@Canvas
        inPhotoSpace(plane) { analysis.drawInk(this) }
    }
}

@Composable
internal fun PhotoAnalysisBoxLayer(
    analysis: PhotoAnalysis,
    viewport: PhotoViewport,
    showSelection: Boolean,
    modifier: Modifier
) {
    Canvas(modifier) {
        val plane = viewport.plane(analysis.rotation, size) ?: return@Canvas
        val showHandles = showSelection && !analysis.creatingBox
        if (analysis.boxesVisible) {
            inPhotoSpace(plane) { analysis.drawBoxes(this, showHandles, 1f / plane.pixelsPerUnit) }
            if (showHandles) analysis.selectedControls(plane, density)?.draw(this)
        }
        if (showSelection) {
            analysis.boxDraft?.let { rect ->
                val tint = Color(0xFFFFBC4A)
                drawRect(tint.copy(alpha = 0.14f), rect.topLeft, rect.size)
                drawRect(tint, rect.topLeft, rect.size, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

private fun DrawScope.inPhotoSpace(plane: PhotoPlane, draw: DrawScope.() -> Unit) {
    withTransform({
        translate(plane.origin.x, plane.origin.y)
        rotate(plane.rotation.toFloat(), Offset.Zero)
        scale(plane.pixelsPerUnit, plane.pixelsPerUnit, Offset.Zero)
    }) {
        clipRect(right = plane.photoSize.width, bottom = plane.photoSize.height, block = draw)
    }
}
