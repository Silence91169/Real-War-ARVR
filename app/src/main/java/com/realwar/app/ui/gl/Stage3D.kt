package com.realwar.app.ui.gl

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.KTX1Loader
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time PBR weapon rendering built on Google Filament (Apache-2.0).
 *
 * One process-wide Engine holds the studio IBL (procedurally authored HDRI, pre-filtered with cmgen),
 * the glTF asset loader and the shared ubershader materials. Each stage view only owns its Scene,
 * View, Camera, Renderer and SwapChain, so several surfaces (home hero, armory, lobby, FPS viewmodel)
 * can run at once.
 */
internal object StageCore {
    private var engineRef: Engine? = null
    private var indirect: IndirectLight? = null
    private var iblTexture: Texture? = null
    private var ubershader: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private val modelBytes = HashMap<String, ByteArray>()

    val engine: Engine get() = engineRef ?: error("StageCore.ensure() not called")
    val indirectLight: IndirectLight get() = indirect ?: error("no IBL")
    var failed = false
        private set

    /** Initialise the shared engine once. Returns false (never throws) if the GPU/GLES stack rejects Filament. */
    fun ensure(context: Context): Boolean {
        if (engineRef != null) return true
        if (failed) return false
        return try {
            Utils.init()
            val app = context.applicationContext
            val e = Engine.create()
            if (!e.isValid) { failed = true; Log.e("Stage3D", "Filament engine invalid"); return false }
            // Studio IBL: bundled KTX1 generated from our procedural HDRI (cmgen --deploy --format=ktx).
            val iblBytes = app.assets.open("env/studio_ibl.ktx").use { it.readBytes() }
            val bundle = KTX1Loader.createIndirectLight(e, iblBytes.toDirectBuffer())
            val il = bundle.indirectLight ?: error("IBL bundle missing indirect light")
            il.intensity = 31000f
            indirect = il
            iblTexture = bundle.cubemap
            val ub = UbershaderProvider(e)
            ubershader = ub
            assetLoader = AssetLoader(e, ub, EntityManager.get())
            resourceLoader = ResourceLoader(e)
            engineRef = e
            true
        } catch (t: Throwable) {
            failed = true
            Log.e("Stage3D", "Filament init failed: ${t.message}", t)
            false
        }
    }

    fun modelBytes(context: Context, assetPath: String): ByteArray =
        modelBytes.getOrPut(assetPath) {
            context.applicationContext.assets.open(assetPath).use { it.readBytes() }
        }

    fun createAsset(context: Context, assetPath: String): FilamentAsset? {
        val loader = assetLoader ?: return null
        val res = resourceLoader ?: return null
        return try {
            val asset = loader.createAsset(modelBytes(context, assetPath).toDirectBuffer()) ?: return null
            res.loadResources(asset)
            asset.releaseSourceData()
            asset
        } catch (t: Throwable) {
            Log.e("Stage3D", "createAsset failed for $assetPath: ${t.message}", t)
            null
        }
    }

    fun destroyAsset(asset: FilamentAsset?) {
        if (asset == null) return
        try {
            assetLoader?.destroyAsset(asset)
        } catch (_: Throwable) {
        }
    }
}

internal fun ByteArray.toDirectBuffer(): ByteBuffer {
    val bb = ByteBuffer.allocateDirect(size)
    bb.order(ByteOrder.nativeOrder())
    bb.put(this)
    bb.flip()
    return bb
}

/**
 * TextureView that drives a Filament render loop. In TURNTABLE mode it orbits the camera around the
 * weapon's bounding sphere (drag to spin, gentle auto-spin, fling inertia, tap pulse). In VIEWMODEL
 * mode it places the camera behind the weapon for a first-person view with recoil kick + aiming.
 */
class WeaponStageView(context: Context) : TextureView(context), UiHelper.RendererCallback {

    enum class Mode { TURNTABLE, VIEWMODEL }

    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private val choreographer = Choreographer.getInstance()

    private val engine: Engine = StageCore.engine
    private val renderer: Renderer = engine.createRenderer()
    private val scene: Scene = engine.createScene()
    private val view: View = engine.createView()
    private val cameraEntity: Int = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val lightEntities = IntArray(4)

    private var swapChain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var modelPath: String = ""
    private var running = false
    private var released = false
    private var readyFired = false
    private var lastFrameNanos = 0L

    // framing
    private val center = floatArrayOf(0f, 0f, 0f)
    private var radius = 1f
    private var aspect = 1.6f

    // orbit state
    var mode: Mode = Mode.TURNTABLE
    var autoSpinDeg = 16f
    var interactive = true
    var zoom = 1f
    var fovDeg = 30.0
    var onReady: (() -> Unit)? = null
    private var yawDeg = 158f
    private var pitchDeg = -10f
    private var flingVel = 0f
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var moved = 0f
    private var pulse = 0f
    private var clock = 0f

    // viewmodel state
    private var aim = 0f
    private var aimingTarget = 0f
    private var kickPos = 0f
    private var kickVel = 0f
    private var kickRot = 0f
    private var kickRotVel = 0f

    init {
        isOpaque = false
        uiHelper.isOpaque = false
        uiHelper.renderCallback = this
        plainView()
        view.scene = scene
        view.camera = camera
        // Calibrated studio exposure so dark gunmetal & brushed steel stay legible from every angle.
        camera.setExposure(16f, 1f / 125f, 200f)
        view.toneMapping = View.ToneMapping.ACES
        view.antiAliasing = View.AntiAliasing.FXAA
        view.dithering = View.Dithering.TEMPORAL
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = 0.16f
            threshold = true
            quality = View.QualityLevel.HIGH
        }
        scene.indirectLight = StageCore.indirectLight
        setupLights()
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        }
        uiHelper.attachTo(this)
    }

    private fun plainView() {
        // crisp edges for compact HUD sprites, subtle accent for hero stages
        view.viewport = Viewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    private fun setupLights() {
        val em = EntityManager.get()
        val lm = engine.lightManager
        // Balanced 360-degree studio rig for rotating weapon showcase (no black shadow faces):
        // 0: warm-white key (upper-front-left), 1: cool-steel fill (opposite side, lower-front-right),
        // 2: bright orange rim (rear edge separation), 3: overhead crisp softbox.
        val specs = listOf(
            Triple(floatArrayOf(0.45f, -0.68f, -0.58f), floatArrayOf(1.0f, 0.98f, 0.94f), 64_000f),
            Triple(floatArrayOf(-0.68f, -0.18f, 0.65f), floatArrayOf(0.68f, 0.86f, 1.0f), 44_000f),
            Triple(floatArrayOf(-0.28f, 0.25f, -0.92f), floatArrayOf(1.0f, 0.60f, 0.28f), 48_000f),
            Triple(floatArrayOf(0.0f, -1.0f, 0.14f), floatArrayOf(0.88f, 0.95f, 1.0f), 36_000f),
        )
        specs.forEachIndexed { i, (dir, col, lux) ->
            val e = em.create()
            lightEntities[i] = e
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(col[0], col[1], col[2])
                .intensity(lux)
                .direction(dir[0], dir[1], dir[2])
                .castShadows(false)
                .build(engine, e)
            scene.addEntity(e)
        }
    }

    /** Compose-driven configuration. Safe to call on every recomposition. */
    fun configure(
        assetPath: String,
        stageMode: Mode,
        spinDeg: Float,
        yaw0: Float,
        pitch0: Float,
        zoomValue: Float,
        canDrag: Boolean,
        fov: Double,
    ) {
        if (released) return
        autoSpinDeg = spinDeg
        interactive = canDrag
        zoom = zoomValue
        if (fov != fovDeg) {
            fovDeg = fov
            applyProjection()
        }
        if (stageMode != mode) {
            mode = stageMode
            kickPos = 0f; kickVel = 0f; kickRot = 0f; kickRotVel = 0f
        }
        if (assetPath != modelPath) {
            modelPath = assetPath
            loadModel(assetPath)
            // snap orbit to configured rest pose for the new model
            yawDeg = yaw0; pitchDeg = pitch0; flingVel = 0f; pulse = 0.6f
        }
        if (mode == Mode.TURNTABLE && !dragging && spinDeg == 0f) {
            // keep configured pose (no auto-spin)
        }
    }

    fun kick(strength: Float = 1f) {
        if (mode != Mode.VIEWMODEL) {
            pulse = max(pulse, 1f)
            flingVel += 140f * strength
            return
        }
        kickVel += 9.5f * strength
        kickRotVel += 11f * strength
    }

    fun setAiming(on: Boolean) {
        aimingTarget = if (on) 1f else 0f
    }

    private fun loadModel(path: String) {
        readyFired = false
        Log.i("Stage3D", "loadModel $path mode=$mode size=${width}x${height}")
        val prev = asset
        if (prev != null) {
            scene.removeEntities(prev.entities)
            StageCore.destroyAsset(prev)
            asset = null
        }
        val a = StageCore.createAsset(context, path)
        if (a == null) { Log.e("Stage3D", "createAsset returned null for $path"); return }
        asset = a
        Log.i("Stage3D", "asset loaded renderables=${a.renderableEntities.size} bbox center=${a.boundingBox.center.contentToString()} half=${a.boundingBox.halfExtent.contentToString()}")
        scene.addEntities(a.entities)
        val bb = a.boundingBox
        val c = bb.center
        val h = bb.halfExtent
        center[0] = c[0]; center[1] = c[1]; center[2] = c[2]
        radius = sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]).coerceAtLeast(0.05f)
        // viewmodel uses a much wider vertical FOV than the turntable
        val wantFov = if (mode == Mode.VIEWMODEL) fovDeg else 30.0
        if (wantFov != fovDeg) fovDeg = wantFov
        applyProjection()
        applyCamera(0f)
    }

    private fun applyProjection() {
        if (width <= 0 || height <= 0) return
        aspect = width.toFloat() / height.toFloat()
        camera.setProjection(fovDeg, aspect.toDouble(), 0.04, 200.0, Camera.Fov.VERTICAL)
        view.viewport = Viewport(0, 0, width, height)
    }

    private fun applyCamera(dt: Float) {
        if (asset == null) return
        val cx = center[0]; val cy = center[1]; val cz = center[2]
        if (mode == Mode.TURNTABLE) {
            val yaw = Math.toRadians(yawDeg.toDouble())
            val pitch = Math.toRadians(pitchDeg.toDouble())
            val vHalf = Math.toRadians(fovDeg / 2.0)
            val hHalf = Math.atan(Math.tan(vHalf) * aspect)
            // Fit bounding sphere in the narrower of the two half-angles.
            val half = kotlin.math.min(vHalf, hHalf)
            val dist = (radius / sin(half)) * zoom * (1f - 0.035f * pulse)
            val cp = cos(pitch)
            val ex = cx + dist * cp * cos(yaw)
            val ey = cy + dist * sin(pitch)
            val ez = cz + dist * cp * sin(yaw)
            camera.lookAt(ex, ey, ez, cx.toDouble(), cy.toDouble(), cz.toDouble(), 0.0, 1.0, 0.0)
        } else {
            // First-person viewmodel: camera sits close behind-left-above the rear of the weapon so
            // the gun fills the lower-right of its viewport and points toward the crosshair.
            val r = radius
            val aimEase = aim * aim * (3f - 2f * aim)
            val bob = sin(clock * 1.7f) * 0.018f * r
            val sway = sin(clock * 0.9f) * 0.016f * r
            val closer = 1f - 0.20f * aimEase
            val ex = cx - 0.98f * r * closer - 0.10f * r * aimEase + sway
            val ey = cy + 0.86f * r - 0.06f * r * aimEase + bob - kickPos * 0.045f * r
            val ez = cz - 1.46f * r * closer + kickPos * 0.22f * r
            val tx = cx + 0.40f * r + 0.12f * r * aimEase
            val ty = cy + 0.16f * r + 0.05f * r * aimEase + kickRot * 0.055f * r
            val tz = cz + 3.0f * r
            camera.lookAt(ex.toDouble(), ey.toDouble(), ez.toDouble(), tx.toDouble(), ty.toDouble(), tz.toDouble(), 0.12, 1.0, -0.02)
        }
    }

    override fun onNativeWindowChanged(surface: Surface) {
        if (released) return
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
        displayHelper.attach(renderer, defaultDisplay())
        Log.i("Stage3D", "native window changed, swapchain=$swapChain flags=${uiHelper.swapChainFlags} model=$modelPath")
        startLoop()
    }

    override fun onDetachedFromSurface() {
        stopLoop()
        displayHelper.detach()
        swapChain?.let {
            runCatching { engine.destroySwapChain(it) }
            swapChain = null
        }
    }

    override fun onResized(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        aspect = width.toFloat() / height.toFloat()
        camera.setProjection(fovDeg, aspect.toDouble(), 0.04, 200.0, Camera.Fov.VERTICAL)
        view.viewport = Viewport(0, 0, width, height)
    }

    private fun defaultDisplay(): Display {
        return if (Build.VERSION.SDK_INT >= 30) {
            context.display ?: fallbackDisplay()
        } else fallbackDisplay()
    }

    private fun fallbackDisplay(): Display {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.getDisplay(Display.DEFAULT_DISPLAY)
    }

    private fun startLoop() {
        if (running || released) return
        running = true
        lastFrameNanos = 0L
        choreographer.postFrameCallback(frameCallback)
    }

    private fun stopLoop() {
        if (!running) return
        running = false
        choreographer.removeFrameCallback(frameCallback)
    }

    private fun observeVisibility() {
        // A view that becomes invisible still posts frames; they are cheap no-ops because
        // beginFrame is skipped while detached, but we also pause when the window hides.
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) stopLoop() else if (swapChain != null) startLoop()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) stopLoop() else if (swapChain != null) startLoop()
    }

    private val frameCallback: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running || released) return
            // Cap the stage at ~60 fps even on 120 Hz panels to keep thermal headroom for AR/gameplay.
            if (lastFrameNanos != 0L && frameTimeNanos - lastFrameNanos < 14_500_000L) {
                choreographer.postFrameCallback(this)
                return
            }
            val sc = swapChain
            if (sc != null && uiHelper.isReadyToRender) {
                val dt = if (lastFrameNanos == 0L) 0.016f else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                lastFrameNanos = frameTimeNanos
                step(dt)
                applyCamera(dt)
                if (renderer.beginFrame(sc, frameTimeNanos)) {
                    renderer.render(view)
                    renderer.endFrame()
                    if (!readyFired) {
                        readyFired = true
                        post { onReady?.invoke() }
                    }
                }
            }
            if (running && !released) choreographer.postFrameCallback(this)
        }
    }

    private fun step(dt: Float) {
        clock += dt
        pulse = (pulse - dt * 2.2f).coerceAtLeast(0f)
        if (mode == Mode.TURNTABLE) {
            if (!dragging) {
                yawDeg += autoSpinDeg * dt + flingVel * dt
                flingVel *= (1f - 2.6f * dt).coerceIn(0f, 1f)
                if (abs(flingVel) < 0.5f) flingVel = 0f
                // ease pitch back to a pleasing angle while idling
                pitchDeg += (restPitch - pitchDeg) * (dt * 1.4f).coerceAtMost(1f)
            }
        } else {
            aim += (aimingTarget - aim) * (dt * 10f).coerceAtMost(1f)
            // spring-damper recoil
            kickVel -= kickPos * 150f * dt + kickVel * 13f * dt
            kickPos += kickVel * dt
            kickRotVel -= kickRot * 150f * dt + kickRotVel * 13f * dt
            kickRot += kickRotVel * dt
        }
    }

    var restPitch: Float = -10f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || mode != Mode.TURNTABLE) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                downX = event.x; downY = event.y; lastX = event.x; lastY = event.y
                downTime = SystemClock.uptimeMillis(); moved = 0f; flingVel = 0f
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val dx = event.x - lastX
                val dy = event.y - lastY
                lastX = event.x; lastY = event.y
                moved += abs(dx) + abs(dy)
                val dYaw = -dx * 0.42f
                yawDeg += dYaw
                pitchDeg = (pitchDeg + dy * 0.20f).coerceIn(-55f, 55f)
                flingVel = 0.6f * flingVel + 0.4f * (dYaw / 0.016f)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return true
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (moved < 14f && SystemClock.uptimeMillis() - downTime < 320) {
                    performClick()
                    pulse = 1f
                    flingVel += 120f
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) flingVel = 0f
                } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    flingVel = 0f
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    /** Detach renderable resources; the shared engine and IBL stay alive for the app process. */
    fun release() {
        if (released) return
        released = true
        stopLoop()
        runCatching { uiHelper.detach() }
        swapChain?.let { runCatching { engine.destroySwapChain(it) } }
        swapChain = null
        val a = asset
        if (a != null) {
            runCatching { scene.removeEntities(a.entities) }
            StageCore.destroyAsset(a)
            asset = null
        }
        lightEntities.forEach { e ->
            runCatching { scene.removeEntity(e) }
            runCatching { engine.lightManager.destroy(e) }
            runCatching { engine.destroyEntity(e) }
        }
        runCatching { engine.destroyCameraComponent(cameraEntity) }
        runCatching { engine.destroyEntity(cameraEntity) }
        runCatching { engine.destroyView(view) }
        runCatching { engine.destroyRenderer(renderer) }
        runCatching { engine.destroyScene(scene) }
    }
}

/**
 * Hero / armory weapon stage: real-time PBR model on the studio IBL with drag-to-spin turntable.
 */
@Composable
fun WeaponStage3D(
    assetPath: String,
    modifier: Modifier = Modifier,
    initialYaw: Float = 158f,
    initialPitch: Float = -10f,
    autoSpinDeg: Float = 16f,
    zoom: Float = 1f,
    interactive: Boolean = true,
    fov: Double = 30.0,
    onStageReady: (() -> Unit)? = null,
) {
    val ready by rememberUpdatedState(onStageReady)
    val context = androidx.compose.ui.platform.LocalContext.current
    val available = remember { StageCore.ensure(context) }
    if (!available) {
        // Graceful fallback on GPUs without usable GLES 3 / if Filament fails to initialise.
        com.realwar.app.ui.components.WeaponThumb(
            assetPath.substringAfterLast('/').substringBefore('_').let { n ->
                when {
                    n.startsWith("raptor") -> "raptor"
                    n.startsWith("hornet") -> "hornet"
                    else -> "mk17"
                }
            },
            modifier = modifier.padding(18.dp),
        )
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WeaponStageView(ctx).apply {
                restPitch = initialPitch
                this.onReady = { ready?.invoke() }
            }
        },
        update = { v ->
            v.restPitch = initialPitch
            if (v.mode == WeaponStageView.Mode.VIEWMODEL) v.mode = WeaponStageView.Mode.TURNTABLE
            v.configure(assetPath, WeaponStageView.Mode.TURNTABLE, autoSpinDeg, initialYaw, initialPitch, zoom, interactive, fov)
        },
        onRelease = { v -> v.release() },
    )
}

/**
 * First-person weapon viewmodel rendered over the solo/AR HUD. [recoilSignal] is incremented on
 * every shot to trigger a spring recoil kick; [aiming] pulls the weapon toward the centre.
 */
@Composable
fun WeaponViewmodel3D(
    assetPath: String,
    recoilSignal: Int,
    aiming: Boolean,
    modifier: Modifier = Modifier,
    fov: Double = 40.0,
) {
    val lastSignal = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(recoilSignal) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val available = remember { StageCore.ensure(context) }
    if (!available) {
        com.realwar.app.ui.components.WeaponThumb(
            assetPath.substringAfterLast('/').substringBefore('_').let { n ->
                when {
                    n.startsWith("raptor") -> "raptor"
                    n.startsWith("hornet") -> "hornet"
                    else -> "mk17"
                }
            },
            modifier = modifier,
        )
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WeaponStageView(ctx).apply {
                mode = WeaponStageView.Mode.VIEWMODEL
                configure(assetPath, WeaponStageView.Mode.VIEWMODEL, 0f, 158f, -10f, 1f, false, fov)
            }
        },
        update = { v ->
            v.configure(assetPath, WeaponStageView.Mode.VIEWMODEL, 0f, 158f, -10f, 1f, false, fov)
            v.setAiming(aiming)
            if (recoilSignal != lastSignal.intValue) {
                if (recoilSignal > lastSignal.intValue) v.kick(1f)
                lastSignal.intValue = recoilSignal
            }
        },
        onRelease = { v -> v.release() },
    )
}

/** Maps a weapon id from Weapons.kt to the bundled PBR model asset. */
fun weaponModelAsset(weaponId: String): String = when (weaponId) {
    "raptor" -> "models3d/raptor50.glb"
    "hornet" -> "models3d/hornet9.glb"
    else -> "models3d/mk17_pulse.glb"
}

/**
 * UI v3: restrained single-family accents. Ember marks the active/default weapon; the long rifle
 * reads bone and the SMG steel so the stage stays inside the ember-carbon palette.
 */
fun weaponAccent(weaponId: String): Color = when (weaponId) {
    "raptor" -> Color(0xFFE8E4DC)
    "hornet" -> Color(0xFF9B9EA4)
    else -> Color(0xFFFF6B1A)
}

/** Neutral bone stage light for the 3D pad (not a screen accent). */
val StageBone: Color = Color(0xFFFF8A42)
