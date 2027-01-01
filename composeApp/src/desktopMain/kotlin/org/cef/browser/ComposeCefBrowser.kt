package org.cef.browser

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.ziaee.zabankhan.web.ChromiumRuntime
import org.cef.CefBrowserSettings
import org.cef.CefClient
import org.cef.callback.CefDragData
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefRenderHandler
import org.cef.handler.CefScreenInfo
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import java.awt.Component
import java.awt.Cursor
import java.awt.DisplayMode
import java.awt.EventQueue
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer
import javax.swing.JComponent
import javax.swing.Timer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The display as the web page sees it, with its real values. With a color depth of 32 and no work area,
 * YouTube stopped every video after about 45 seconds; with the real values it does so less often.
 */
internal data class CefDisplay(val bounds: Rectangle, val workArea: Rectangle, val colorDepth: Int) {
    companion object {
        fun of(device: GraphicsDevice): CefDisplay {
            val configuration = device.defaultConfiguration
            val bounds = configuration.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
            val workArea = Rectangle(
                bounds.x + insets.left, bounds.y + insets.top,
                bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom,
            )
            // The alpha channel, which some systems include, is not part of the color depth.
            return CefDisplay(bounds, workArea, configuration.colorModel.pixelSize.coerceAtMost(24))
        }
    }
}

// Chromium draws off-screen pages at 30 frames per second unless told otherwise, and at most at 60.
private fun browserSettings() = CefBrowserSettings().apply {
    val rate = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate
    windowless_frame_rate = if (rate == DisplayMode.REFRESH_RATE_UNKNOWN) 60 else rate.coerceIn(30, 60)
}

internal class ComposeCefBrowser(
    client: CefClient,
    private val initialUrl: String,
    private val beforeDispose: () -> Unit = {},
    private val parent: ComposeCefBrowser? = null,
    private val context: CefRequestContext? = null,
    inspectAt: Point? = null,
) : CefBrowser_N(client, initialUrl, context, parent, inspectAt, browserSettings()), CefRenderHandler {
    private val eventSource = object : JComponent() {}
    private val pixelsLock = Any()
    private val view = Surface()
    private val popup = Surface()
    private var popupBounds: Rectangle? = null
    private val paintListeners = CopyOnWriteArrayList<Consumer<CefPaintEvent>>()
    private val frame = mutableIntStateOf(0)
    private val cursor = mutableIntStateOf(Cursor.DEFAULT_CURSOR)
    private val painted = mutableStateOf(false)
    val frameNumber get() = frame.intValue
    val cursorType get() = cursor.intValue

    private data class Geometry(
        val width: Int = 1,
        val height: Int = 1,
        val scale: Double = 1.0,
        val origin: Point = Point(),
        val display: CefDisplay = CefDisplay(Rectangle(1, 1), Rectangle(1, 1), 24),
    )

    @Volatile private var geometry = Geometry()
    @Volatile var disposed = false
        private set
    private var requested = false
    private var created = false
    private var focused = false
    private var resizeChecks = 0
    private val resizeCheck = Timer(150) { checkResized() }

    init {
        if (parent == null) client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
            override fun onBeforePopup(browser: CefBrowser, frame: CefFrame?, url: String?, name: String?) = true

            override fun onAfterCreated(browser: CefBrowser) {
                val composeBrowser = browser as ComposeCefBrowser
                EventQueue.invokeLater { composeBrowser.browserCreated() }
            }
        })
    }

    override fun getUIComponent(): Component = eventSource
    override fun getRenderHandler(): CefRenderHandler = this

    override fun createImmediately() {
        if (requested || disposed) return
        requested = true
        val owner = parent
        if (owner == null) createBrowser(client, 0, initialUrl, true, false, null, requestContext)
        else createDevTools(owner, client, 0, true, false, null, inspectAt)
    }

    override fun createDevToolsBrowser(
        client: CefClient, url: String, context: CefRequestContext?, parent: CefBrowser_N, inspectAt: Point?,
    ): CefBrowser_N = ComposeCefBrowser(client, url, parent = parent as ComposeCefBrowser, context = context, inspectAt = inspectAt)

    override fun doClose(): Boolean = false

    private fun browserCreated() {
        if (isClosed) return
        created = true
        if (disposed) {
            close(true)
        } else {
            val size = geometry
            wasResized(size.width, size.height)
            setFocus(focused)
        }
    }

    override fun onBeforeClose() {
        super.onBeforeClose()
        EventQueue.invokeLater {
            dispose()
            if (parent == null) {
                context?.dispose()
                ChromiumRuntime.release(client)
            }
        }
    }

    fun dispose() {
        if (disposed) return
        beforeDispose()
        disposed = true
        resizeCheck.stop()
        synchronized(pixelsLock) {
            view.close()
            popup.close()
        }
        paintListeners.clear()
        if (created) {
            close(true)
        } else if (!requested && parent == null) {
            context?.dispose()
            ChromiumRuntime.release(client)
        }
        // If creation is pending, onAfterCreated closes the browser before releasing the client.
    }

    fun resize(pixelWidth: Int, pixelHeight: Int, scale: Double, origin: Point, display: CefDisplay) {
        if (disposed || pixelWidth == 0 || pixelHeight == 0) return
        val next = Geometry(
            (pixelWidth / scale).roundToInt().coerceAtLeast(1),
            (pixelHeight / scale).roundToInt().coerceAtLeast(1),
            scale, origin, display,
        )
        val old = geometry
        geometry = next
        if (!requested) createImmediately()
        if (created && (old.width != next.width || old.height != next.height || old.scale != scale)) {
            wasResized(next.width, next.height)
            resizeChecks = 0
            resizeCheck.restart()
        }
    }

    /** Chromium can drop the repaint after a resize when the page is idle, which leaves a stretched frame. */
    private fun checkResized() {
        val size = geometry
        val image = synchronized(pixelsLock) { view.image?.let { it.width to it.height } }
        val settled = image == null ||
            (abs(image.first - size.width * size.scale) <= 2 && abs(image.second - size.height * size.scale) <= 2)
        if (disposed || settled || ++resizeChecks > 20) {
            resizeCheck.stop()
        } else {
            wasResized(size.width, size.height)
            invalidate()
        }
    }

    override fun getViewRect(browser: CefBrowser): Rectangle {
        val size = geometry
        return Rectangle(size.width, size.height)
    }

    override fun getScreenInfo(browser: CefBrowser, info: CefScreenInfo): Boolean {
        val size = geometry
        info.Set(size.scale, size.display.colorDepth, 8, false, size.display.bounds, size.display.workArea)
        return true
    }

    override fun getScreenPoint(browser: CefBrowser, point: Point): Point =
        geometry.origin.let { Point(it.x + point.x, it.y + point.y) }

    override fun onPopupShow(browser: CefBrowser, show: Boolean) {
        if (show) return
        synchronized(pixelsLock) {
            popupBounds = null
            popup.clear()
            frame.intValue++
        }
        if (!disposed) invalidate()
    }

    override fun onPopupSize(browser: CefBrowser, rect: Rectangle) {
        synchronized(pixelsLock) {
            popupBounds = Rectangle(rect)
            frame.intValue++
        }
    }

    override fun onPaint(
        browser: CefBrowser, popup: Boolean, dirty: Array<Rectangle>, buffer: ByteBuffer, width: Int, height: Int,
    ) {
        synchronized(pixelsLock) {
            if (disposed || width <= 0 || height <= 0 || (popup && popupBounds == null)) return
            val surface = if (popup) this.popup else view
            surface.copy(buffer, width, height)
            if (!popup && !painted.value) painted.value = true
            frame.intValue++
        }
        if (paintListeners.isNotEmpty()) {
            val event = CefPaintEvent(browser, popup, dirty, buffer, width, height)
            paintListeners.forEach { it.accept(event) }
        }
    }

    override fun addOnPaintListener(listener: Consumer<CefPaintEvent>) { paintListeners.add(listener) }
    override fun removeOnPaintListener(listener: Consumer<CefPaintEvent>) { paintListeners.remove(listener) }
    override fun setOnPaintListener(listener: Consumer<CefPaintEvent>) {
        paintListeners.clear()
        addOnPaintListener(listener)
    }

    override fun onCursorChange(browser: CefBrowser, type: Int): Boolean {
        cursor.intValue = type.takeIf { it in Cursor.DEFAULT_CURSOR..Cursor.MOVE_CURSOR } ?: Cursor.DEFAULT_CURSOR
        return true
    }

    // In-page selection and dragging use mouse events. Native drag-out is declined.
    override fun startDragging(browser: CefBrowser, data: CefDragData, mask: Int, x: Int, y: Int) = false
    override fun updateDragCursor(browser: CefBrowser, operation: Int) = Unit

    val hasFrame get() = painted.value

    fun draw(canvas: Canvas, width: Float, height: Float) = synchronized(pixelsLock) {
        val image = view.image ?: return@synchronized
        canvas.drawImageRect(image, Rect.makeWH(width, height))
        val bounds = popupBounds ?: return@synchronized
        val popupImage = popup.image ?: return@synchronized
        val viewport = geometry
        val sx = width / viewport.width
        val sy = height / viewport.height
        val position = popupPosition(bounds, viewport)
        canvas.drawImageRect(popupImage, Rect.makeXYWH(position.x * sx, position.y * sy, bounds.width * sx, bounds.height * sy))
    }

    private fun popupPosition(bounds: Rectangle, viewport: Geometry) = Point(
        bounds.x.coerceIn(0, (viewport.width - bounds.width).coerceAtLeast(0)),
        bounds.y.coerceIn(0, (viewport.height - bounds.height).coerceAtLeast(0)),
    )

    private fun inputPoint(x: Float, y: Float): Point {
        val viewport = geometry
        val point = Point((x / viewport.scale).roundToInt(), (y / viewport.scale).roundToInt())
        synchronized(pixelsLock) {
            val bounds = popupBounds ?: return point
            val position = popupPosition(bounds, viewport)
            if (Rectangle(position.x, position.y, bounds.width, bounds.height).contains(point)) {
                point.translate(bounds.x - position.x, bounds.y - position.y)
            }
        }
        return point
    }

    fun focus(value: Boolean) {
        focused = value
        if (created && !disposed) setFocus(value)
    }

    fun sendMouse(id: Int, x: Float, y: Float, modifiers: Int, button: Int = MouseEvent.NOBUTTON, clicks: Int = 0) {
        if (!created || disposed) return
        val p = inputPoint(x, y)
        sendMouseEvent(MouseEvent(eventSource, id, System.currentTimeMillis(), modifiers, p.x, p.y, clicks, false, button))
    }

    fun sendWheel(x: Float, y: Float, modifiers: Int, rotation: Double) {
        if (!created || disposed || rotation == 0.0) return
        val p = inputPoint(x, y)
        val steps = rotation.roundToInt().takeIf { it != 0 } ?: if (rotation > 0) 1 else -1
        // Chromium counts up and left as positive, AWT down and right; JCEF passes the number on as it is.
        sendMouseWheelEvent(MouseWheelEvent(
            eventSource, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), modifiers, p.x, p.y,
            p.x, p.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, -steps, -rotation,
        ))
    }

    fun sendKey(id: Int, code: Int, location: Int, character: Char, modifiers: Int): Boolean {
        if (!created || disposed || (id == KeyEvent.KEY_TYPED && character == KeyEvent.CHAR_UNDEFINED)) return false
        val typed = id == KeyEvent.KEY_TYPED
        sendKeyEvent(KeyEvent(
            eventSource, id, System.currentTimeMillis(), modifiers,
            if (typed) KeyEvent.VK_UNDEFINED else code, character,
            if (typed) KeyEvent.KEY_LOCATION_UNKNOWN else location,
        ))
        return true
    }

    override fun createScreenshot(nativeResolution: Boolean): CompletableFuture<BufferedImage> =
        synchronized(pixelsLock) {
            val image = view.image ?: return@synchronized CompletableFuture.failedFuture(IllegalStateException("No Chromium frame"))
            val screenshot = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB_PRE)
            val target = (screenshot.raster.dataBuffer as DataBufferInt).data
            ByteBuffer.wrap(view.bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(target)
            val viewport = geometry
            if (nativeResolution || (viewport.width == image.width && viewport.height == image.height)) {
                CompletableFuture.completedFuture(screenshot)
            } else {
                val scaled = BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_ARGB_PRE)
                val graphics = scaled.createGraphics()
                try { graphics.drawImage(screenshot, 0, 0, scaled.width, scaled.height, null) }
                finally { graphics.dispose() }
                CompletableFuture.completedFuture(scaled)
            }
        }

    private class Surface {
        private val bitmap by lazy { Bitmap() }
        var image: Image? = null
            private set
        var bytes = ByteArray(0)
            private set

        fun copy(buffer: ByteBuffer, width: Int, height: Int) {
            val size = width * height * 4
            if (bytes.size != size) bytes = ByteArray(size)
            buffer.duplicate().apply { rewind(); get(bytes) }
            val info = if (ColorType.N32 == ColorType.BGRA_8888) ImageInfo.makeN32Premul(width, height)
                else ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            check(bitmap.installPixels(info, bytes, width * 4))
            bitmap.setImmutable()
            clear()
            image = Image.makeFromBitmap(bitmap)
        }

        fun clear() {
            image?.close()
            image = null
        }

        fun close() {
            clear()
            if (bytes.isNotEmpty()) bitmap.close()
            bytes = ByteArray(0)
        }
    }
}
