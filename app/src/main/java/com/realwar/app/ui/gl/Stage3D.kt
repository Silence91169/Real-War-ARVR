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
import kotlin.math.tan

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
            il.intensity = 24000f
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

    // ---- VIEWMODEL animation state (gun-motion spec §10: reload keyframes, ADS, recoil, sway) ----
    // Reload keyframes: [p, dxW(+right), dyH(+up), rollDeg, pitchDeg, yawDeg, scale]
    private val reloadKeys = arrayOf(
        floatArrayOf(0.00f, 0.000f, 0.000f, 0f, 0f, 0f, 1.00f),
        floatArrayOf(0.04f, 0.102f, 0.196f, -24f, 12f, -14f, 1.20f),
        floatArrayOf(0.07f, 0.134f, 0.260f, -38f, 16f, -20f, 1.30f),
        floatArrayOf(0.10f, 0.127f, 0.259f, -40f, 16f, -20f, 1.30f),
        floatArrayOf(0.15f, 0.115f, 0.125f, -42f, 12f, -16f, 1.30f),
        floatArrayOf(0.20f, 0.098f, 0.135f, -42f, 10f, -12f, 1.30f),
        floatArrayOf(0.25f, 0.130f, 0.157f, -38f, 8f, -6f, 1.27f),
        floatArrayOf(0.30f, 0.195f, 0.055f, -32f, 6f, 6f, 1.24f),
        floatArrayOf(0.35f, 0.217f, -0.061f, -29f, 3f, 14f, 1.21f),
        floatArrayOf(0.43f, 0.231f, -0.134f, -28f, 2f, 18f, 1.20f),
        floatArrayOf(0.50f, 0.220f, -0.079f, -30f, 4f, 14f, 1.22f),
        floatArrayOf(0.60f, 0.130f, 0.049f, -34f, 10f, -4f, 1.28f),
        floatArrayOf(0.70f, 0.089f, 0.151f, -38f, 14f, -16f, 1.32f),
        floatArrayOf(0.80f, 0.035f, 0.056f, -36f, 12f, -12f, 1.34f),
        floatArrayOf(0.85f, 0.065f, 0.039f, -36f, 10f, -10f, 1.32f),
        floatArrayOf(0.89f, 0.088f, -0.095f, -26f, 4f, 2f, 1.22f),
        floatArrayOf(0.91f, 0.092f, -0.133f, -22f, 2f, 6f, 1.20f),
        floatArrayOf(0.95f, 0.040f, -0.116f, -14f, 0f, 2f, 1.10f),
        floatArrayOf(0.98f, 0.008f, -0.068f, -4f, -1f, 0f, 1.03f),
        floatArrayOf(1.00f, 0.000f, 0.000f, 0f, 0f, 0f, 1.00f),
    )
    // ---- Separate "magazine" node (12 of the 15 armory models have one): cosmetic drop/insert
    // synced to the reload stage fractions (MagazineChoreography). Models without the node, tube-fed
    // shotguns and the revolver keep the whole-gun choreography only.
    private var magEntity = 0
    private var magAction = com.realwar.core.combat.ReloadAction.MAGAZINE
    private val magRest = FloatArray(16)
    private val magWork = FloatArray(16)
    private var magDropM = 0f
    private var magLastDrop = -1f
    private var magLastVisible = true

    private fun setupMagazine(a: FilamentAsset, path: String) {
        magEntity = 0
        magLastDrop = -1f
        magLastVisible = true
        val e = runCatching { a.getFirstEntityByName("magazine") }.getOrDefault(0)
        if (e == 0) return
        val spec = com.realwar.app.data.Weapons.all.firstOrNull { weaponModelAsset(it.id) == path } ?: return
        if (spec.reloadAction != com.realwar.core.combat.ReloadAction.MAGAZINE &&
            spec.reloadAction != com.realwar.core.combat.ReloadAction.BOX_MAGAZINE) return
        val tm = engine.transformManager
        val ti = tm.getInstance(e)
        if (ti == 0) return
        tm.getTransform(ti, magRest)
        val rm = engine.renderableManager
        val ri = rm.getInstance(e)
        var height = 0.1f
        if (ri != 0) {
            val box = com.google.android.filament.Box()
            rm.getAxisAlignedBoundingBox(ri, box)
            height = box.halfExtent[1] * 2f
        }
        magDropM = maxOf(height * 1.4f + 0.03f, 0.12f)
        magAction = spec.reloadAction
        magEntity = e
    }

    private fun applyMagazine(reloadActive: Boolean, p: Float) {
        val e = magEntity
        if (e == 0) return
        val pose = com.realwar.core.combat.MagazineChoreography.pose(magAction, if (reloadActive) p else 0f)
        if (pose.drop == magLastDrop && pose.visible == magLastVisible) return
        val tm = engine.transformManager
        val ti = tm.getInstance(e)
        if (ti == 0) return
        System.arraycopy(magRest, 0, magWork, 0, 16)
        magWork[13] -= pose.drop * magDropM // column-major: [12..14] = translation; model is Y-up
        tm.setTransform(ti, magWork)
        if (pose.visible != magLastVisible) {
            val rm = engine.renderableManager
            val ri = rm.getInstance(e)
            if (ri != 0) rm.setLayerMask(ri, 0xff, if (pose.visible) 0xff else 0x00)
        }
        magLastDrop = pose.drop
        magLastVisible = pose.visible
    }

    private val vmRestX = 0.605f
    private val vmRestY = 0.705f
    private val vmBaseYawLeft = 18f
    private val vmBasePitchUp = 4f
    private val vmReloadDxMul = 0.88f
    private val vmReloadDyMul = 0.84f
    private val vmSample = FloatArray(6)
    private var vmReloadCfgStartMs = 0L
    private var vmReloadCfgDurMs = 0L
    private var vmReloadCfgEmpty = true
    private var vmReloadSignal = 0
    private var vmFallbackStartMs = 0L
    private var vmFallbackDurMs = 0L
    private var vmFallbackEmpty = true
    private var vmAiming = false
    private var vmAds = 0f
    private var vmAimMs = 150f
    private var vmAdsX = 0.50f
    private var vmAdsY = 0.66f
    private var vmAdsScale = 1.12f
    private var vmCooldownMs = 450L
    private var vmAutoFire = false
    private var vmRecoilScale = 1f
    private var vmEquipMs = 420L
    private var vmEquipStartMs = 0L
    private var vmKickPos = 0f; private var vmKickVel = 0f
    private var vmKickRot = 0f; private var vmKickRotVel = 0f
    private var vmKickYaw = 0f; private var vmKickYawVel = 0f
    private var vmKickScale = 0f; private var vmKickScaleVel = 0f
    private var vmLastKickMs = 0L
    private var vmBurstRamp = 1f
    private var vmShotCount = 0
    private var vmSwayX = 0f; private var vmSwayY = 0f
    private var vmSwayVX = 0f; private var vmSwayVY = 0f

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
            Triple(floatArrayOf(0.45f, -0.68f, -0.58f), floatArrayOf(1.0f, 0.98f, 0.94f), 48_000f),
            Triple(floatArrayOf(-0.68f, -0.18f, 0.65f), floatArrayOf(0.68f, 0.86f, 1.0f), 34_000f),
            Triple(floatArrayOf(-0.28f, 0.25f, -0.92f), floatArrayOf(1.0f, 0.60f, 0.28f), 46_000f),
            Triple(floatArrayOf(0.0f, -1.0f, 0.14f), floatArrayOf(0.88f, 0.95f, 1.0f), 28_000f),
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
            resetVmSprings()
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

    /**
     * Trigger recoil. VIEWMODEL uses the measured Light-Wars-style impulse spring
     * (ωn≈16.7 rad/s, ζ≈0.57 → peak ≈65–70 ms, 90% recovered ≈200–230 ms) plus a burst ramp for
     * full-auto fire, ADS attenuation (×0.72) and the per-weapon recoil multiplier.
     */
    fun kick(strength: Float = 1f) {
        if (mode != Mode.VIEWMODEL) {
            pulse = max(pulse, 1f)
            flingVel += 140f * strength
            return
        }
        val now = SystemClock.uptimeMillis()
        if (vmAutoFire && now - vmLastKickMs < vmCooldownMs * 1.6) {
            vmBurstRamp = (vmBurstRamp + 0.14f).coerceAtMost(1.45f)
        } else {
            vmBurstRamp = 1f
        }
        vmLastKickMs = now
        val equip = smooth(vmEquipProgress(now))
        val adsMul = if (vmAds > 0.5f) 0.72f else 1f
        val s = strength * vmBurstRamp * adsMul * vmRecoilScale * (0.35f + 0.65f * equip)
        vmKickVel += 11.5f * s
        vmKickRotVel += 12.5f * s
        vmKickYawVel += 3.0f * s * (if ((vmShotCount++ and 1) == 0) 1f else -1f)
        vmKickScaleVel += 5.0f * s
    }

    fun setAiming(on: Boolean) {
        vmAiming = on
    }

    /** Look-drag deltas feed the weapon sway spring (gun lags slightly behind the gaze). */
    fun onLookDelta(dxPx: Float, dyPx: Float) {
        if (mode != Mode.VIEWMODEL) return
        vmSwayVX -= dxPx * 0.030f
        vmSwayVY += dyPx * 0.030f
    }

    /** Compose-driven viewmodel configuration (called from update on every state change). */
    fun configureViewmodel(
        assetPath: String,
        fov: Double,
        aiming: Boolean,
        reloadSignal: Int,
        reloadStartedAtMs: Long,
        reloadDurationMs: Long,
        reloadEmpty: Boolean,
        aimMs: Long,
        cooldownMs: Long,
        autoFire: Boolean,
        recoilScale: Float,
        adsX: Float,
        adsY: Float,
        adsScale: Float,
        equipMs: Long,
    ) {
        if (released) return
        if (mode != Mode.VIEWMODEL) {
            mode = Mode.VIEWMODEL
            resetVmSprings()
        }
        if (fov != fovDeg) {
            fovDeg = fov
            applyProjection()
        }
        vmEquipMs = equipMs.coerceAtLeast(0L)
        if (assetPath != modelPath) {
            modelPath = assetPath
            loadModel(assetPath)
            vmEquipStartMs = SystemClock.uptimeMillis()
        }
        if (vmEquipMs > 0L && vmEquipStartMs == 0L) vmEquipStartMs = SystemClock.uptimeMillis()
        vmReloadCfgStartMs = if (reloadStartedAtMs > 0L) reloadStartedAtMs else 0L
        vmReloadCfgDurMs = reloadDurationMs.coerceAtLeast(0L)
        vmReloadCfgEmpty = reloadEmpty
        if (reloadStartedAtMs > 0L) {
            vmFallbackStartMs = 0L
        } else if (reloadDurationMs > 0L && reloadSignal != vmReloadSignal) {
            // Preview fallback: a reload trigger without explicit timestamps starts now.
            vmFallbackStartMs = SystemClock.uptimeMillis()
            vmFallbackDurMs = reloadDurationMs
            vmFallbackEmpty = reloadEmpty
        }
        vmReloadSignal = reloadSignal
        vmCooldownMs = cooldownMs.coerceAtLeast(1L)
        vmAutoFire = autoFire
        vmRecoilScale = recoilScale.coerceIn(0.05f, 3f)
        vmAimMs = aimMs.coerceAtLeast(1L).toFloat()
        vmAdsX = adsX; vmAdsY = adsY; vmAdsScale = adsScale
        vmAiming = aiming
    }

    private fun resetVmSprings() {
        vmKickPos = 0f; vmKickVel = 0f
        vmKickRot = 0f; vmKickRotVel = 0f
        vmKickYaw = 0f; vmKickYawVel = 0f
        vmKickScale = 0f; vmKickScaleVel = 0f
        vmSwayX = 0f; vmSwayY = 0f; vmSwayVX = 0f; vmSwayVY = 0f
        vmBurstRamp = 1f; vmShotCount = 0; vmAds = 0f
        vmReloadCfgStartMs = 0L; vmReloadCfgDurMs = 0L; vmFallbackStartMs = 0L
    }

    private fun smooth(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun vmEquipProgress(nowMs: Long): Float =
        if (vmEquipMs <= 0L) 1f else ((nowMs - vmEquipStartMs).toFloat() / vmEquipMs.toFloat()).coerceIn(0f, 1f)

    private class VmReloadState(val active: Boolean, val p: Float, val empty: Boolean)

    private fun vmReloadState(nowMs: Long): VmReloadState {
        var start = vmReloadCfgStartMs
        var dur = vmReloadCfgDurMs
        var empty = vmReloadCfgEmpty
        if (start <= 0L && vmFallbackStartMs > 0L) {
            start = vmFallbackStartMs; dur = vmFallbackDurMs; empty = vmFallbackEmpty
            if (nowMs - start >= dur) { vmFallbackStartMs = 0L; start = 0L }
        }
        if (start <= 0L || dur <= 0L) return VmReloadState(false, 0f, true)
        val p = ((nowMs - start).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        return VmReloadState(true, p, empty)
    }

    private fun vmReloadSample(p: Float, out: FloatArray) {
        var i = 1
        while (i < reloadKeys.size - 1 && reloadKeys[i][0] < p) i++
        val a = reloadKeys[i - 1]
        val b = reloadKeys[i]
        val span = (b[0] - a[0]).coerceAtLeast(1e-5f)
        val t = smooth((p - a[0]) / span)
        for (k in 0 until 6) out[k] = a[k + 1] + (b[k + 1] - a[k + 1]) * t
    }

    private fun loadModel(path: String) {
        readyFired = false
        Log.i("Stage3D", "loadModel $path mode=$mode size=${width}x${height}")
        val prev = asset
        if (prev != null) {
            scene.removeEntities(prev.entities)
            StageCore.destroyAsset(prev)
            asset = null
            magEntity = 0
        }
        val a = StageCore.createAsset(context, path)
        if (a == null) { Log.e("Stage3D", "createAsset returned null for $path"); return }
        asset = a
        if (mode == Mode.VIEWMODEL) setupMagazine(a, path) else magEntity = 0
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
        resetVmSprings()
        applyCamera()
    }

    private fun applyProjection() {
        if (width <= 0 || height <= 0) return
        aspect = width.toFloat() / height.toFloat()
        camera.setProjection(fovDeg, aspect.toDouble(), 0.04, 200.0, Camera.Fov.VERTICAL)
        view.viewport = Viewport(0, 0, width, height)
    }

    private data class VmBasis(val r: FloatArray, val u: FloatArray, val f: FloatArray)

    /** Camera basis for the viewmodel: forward = +Z, screen-right = -X, up = +Y, then yaw/pitch/roll. */
    private fun vmBasis(yawLeft: Float, pitchUp: Float, camRoll: Float): VmBasis {
        val y = Math.toRadians(yawLeft.toDouble())
        val p = Math.toRadians(pitchUp.toDouble())
        val f = floatArrayOf((-sin(y) * cos(p)).toFloat(), sin(p).toFloat(), (cos(y) * cos(p)).toFloat())
        // right = normalize(cross(f, worldUp)) with worldUp = (0, 1, 0)
        var rx = -f[2]; var ry = 0f; var rz = f[0]
        val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
        rx /= rl; ry /= rl; rz /= rl
        var ux = ry * f[2] - rz * f[1]
        var uy = rz * f[0] - rx * f[2]
        var uz = rx * f[1] - ry * f[0]
        if (camRoll != 0f) {
            val a = Math.toRadians(camRoll.toDouble())
            val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
            val r2x = rx * ca + ux * sa; val r2y = ry * ca + uy * sa; val r2z = rz * ca + uz * sa
            val u2x = -rx * sa + ux * ca; val u2y = -ry * sa + uy * ca; val u2z = -rz * sa + uz * ca
            rx = r2x; ry = r2y; rz = r2z; ux = u2x; uy = u2y; uz = u2z
        }
        return VmBasis(floatArrayOf(rx, ry, rz), floatArrayOf(ux, uy, uz), f)
    }

    private fun applyCamera() {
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
            applyViewmodelCamera()
            reportMuzzle()
        }
    }

    private val muzzleView = DoubleArray(16)
    private val muzzleProj = DoubleArray(16)

    /** Bore axis is model +Z through x = y = 0 (tools/ui3d); the muzzle is the front of the bbox. */
    private fun reportMuzzle() {
        val a = asset ?: return
        if (!running || released) return
        val bb = a.boundingBox
        val mz = (bb.center[2] + bb.halfExtent[2]).toDouble()
        camera.getViewMatrix(muzzleView)
        camera.getProjectionMatrix(muzzleProj)
        val s = com.realwar.app.combat.MuzzleTracker.project(muzzleView, muzzleProj, 0.0, 0.0, mz) ?: return
        com.realwar.app.combat.MuzzleTracker.report(s.first, s.second)
    }

    /**
     * First-person viewmodel camera. The gun's bounding-box centre is anchored to a screen fraction
     * and the camera is positioned/oriented around it, so every motion is expressed directly in the
     * measured screen-space channels from docs/LIGHT_WARS_GUN_MOTION_SPEC.md §10: anchor offset
     * (dx %W, dy %H), roll/pitch/yaw, scale. Calibrated so the rest pose spans ≈52–74 % W, 54–95 % H
     * on a 792×360 dp landscape screen.
     */
    private fun applyViewmodelCamera() {
        val now = SystemClock.uptimeMillis()
        val rl = vmReloadState(now)
        val p = if (rl.active) rl.p else 0f
        val adsEase = smooth(vmAds)
        val equipEase = smooth(vmEquipProgress(now))
        val adsMix = if (p > 0f) 0f else adsEase
        // Hip → ADS base pose.
        var ax = vmRestX + (vmAdsX - vmRestX) * adsMix
        var ay = vmRestY + (vmAdsY - vmRestY) * adsMix
        var sc = 1f + (vmAdsScale - 1f) * adsMix
        var rollG = 0f; var pitchG = 0f; var yawG = 0f
        // Quick-draw equip: rises from below with a counter-clockwise yaw/roll settle.
        if (equipEase < 1f) {
            val k = 1f - equipEase
            ay += 0.35f * k
            yawG += -25f * k
            rollG += -10f * k
        }
        // Reload choreography (normalised 0→1 over weapon.reloadMs): lift/canted hold at centre-right,
        // swing right-down near FIRE, back to centre for mag/rack work, second dip, upright settle.
        if (p > 0f) {
            vmReloadSample(p, vmSample)
            val blend = (p / 0.03f).coerceIn(0f, 1f)
            val tx = vmRestX + vmSample[0] * vmReloadDxMul
            val ty = vmRestY - vmSample[1] * vmReloadDyMul
            ax += (tx - ax) * blend
            ay += (ty - ay) * blend
            sc += (vmSample[5] - sc) * blend
            rollG += vmSample[2] * blend
            pitchG += vmSample[3] * blend
            yawG += vmSample[4] * blend
        }
        // Recoil (spring impulse peak kickPos≈0.43 → +15 % H up, pitch ≈14°, scale +11 %).
        val dyUp = 0.35f * vmKickPos
        val dx = 0.010f * vmKickPos
        pitchG += 30f * vmKickRot
        rollG += 5f * vmKickRot
        yawG += 18f * vmKickYaw
        sc *= (1f + 0.60f * vmKickScale)
        // Idle breathing + look-drag sway (halved in ADS, kept subtle during reload).
        val swayMul = (1f - 0.5f * adsEase) * (if (p > 0f) 0.2f else 1f)
        val idleX = sin(clock * 0.78f) * 0.0035f
        val idleY = sin(clock * 1.47f) * 0.0045f
        ax += dx + (vmSwayX + idleX) * swayMul
        ay -= dyUp + (vmSwayY + idleY) * swayMul
        sc = sc.coerceIn(0.55f, 2.2f)
        ax = ax.coerceIn(-0.40f, 1.40f)
        ay = ay.coerceIn(-0.35f, 1.40f)

        val b = vmBasis(vmBaseYawLeft - yawG, vmBasePitchUp - pitchG, rollG)
        val cx = center[0]; val cy = center[1]; val cz = center[2]
        val dRest = 3.65f * radius
        val d = (dRest / sc).coerceAtLeast(0.15f)
        val tanV = tan(Math.toRadians(fovDeg / 2.0)).toFloat()
        val xc = (2f * ax - 1f) * d * tanV * aspect   // camera-space right offset of the gun centre
        val yc = (1f - 2f * ay) * d * tanV            // camera-space up offset of the gun centre
        val ex = cx - xc * b.r[0] - yc * b.u[0] - d * b.f[0]
        val ey = cy - xc * b.r[1] - yc * b.u[1] - d * b.f[1]
        val ez = cz - xc * b.r[2] - yc * b.u[2] - d * b.f[2]
        camera.lookAt(
            ex.toDouble(), ey.toDouble(), ez.toDouble(),
            (ex + b.f[0]).toDouble(), (ey + b.f[1]).toDouble(), (ez + b.f[2]).toDouble(),
            b.u[0].toDouble(), b.u[1].toDouble(), b.u[2].toDouble(),
        )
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
                applyCamera()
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
            val now = SystemClock.uptimeMillis()
            val rl = vmReloadState(now)
            val reloading = rl.active && rl.p > 0f && rl.p < 1f
            applyMagazine(rl.active, rl.p)
            val equip = smooth(vmEquipProgress(now))
            val wantAds = vmAiming && !reloading && equip >= 0.6f
            if (wantAds) {
                vmAds = (vmAds + dt / (vmAimMs / 1000f)).coerceAtMost(1f)
            } else {
                // Exit at 0.75× enter speed; forced exit when a reload starts (≤ 80 ms).
                val exitSec = if (reloading) 0.08f else (vmAimMs / 1000f) * 0.75f
                vmAds = (vmAds - dt / exitSec.coerceAtLeast(0.01f)).coerceAtLeast(0f)
            }
            // spring-damper recoil: ωn≈16.7 rad/s, ζ≈0.57
            vmKickVel += (-280f * vmKickPos - 19f * vmKickVel) * dt
            vmKickPos += vmKickVel * dt
            vmKickRotVel += (-280f * vmKickRot - 19f * vmKickRotVel) * dt
            vmKickRot += vmKickRotVel * dt
            vmKickYawVel += (-280f * vmKickYaw - 19f * vmKickYawVel) * dt
            vmKickYaw += vmKickYawVel * dt
            vmKickScaleVel += (-280f * vmKickScale - 19f * vmKickScaleVel) * dt
            vmKickScale += vmKickScaleVel * dt
            // look sway spring: ω≈14 rad/s, ζ≈0.75
            vmSwayVX += (-196f * vmSwayX - 21f * vmSwayVX) * dt
            vmSwayX = (vmSwayX + vmSwayVX * dt).coerceIn(-0.035f, 0.035f)
            vmSwayVY += (-196f * vmSwayY - 21f * vmSwayVY) * dt
            vmSwayY = (vmSwayY + vmSwayVY * dt).coerceIn(-0.035f, 0.035f)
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
        if (mode == Mode.VIEWMODEL) com.realwar.app.combat.MuzzleTracker.clear()
        stopLoop()
        runCatching { uiHelper.detach() }
        swapChain?.let { runCatching { engine.destroySwapChain(it) } }
        swapChain = null
        val a = asset
        if (a != null) {
            runCatching { scene.removeEntities(a.entities) }
            StageCore.destroyAsset(a)
            asset = null
            magEntity = 0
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
            weaponIdForAsset(assetPath),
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
 * Per-screen handle for feeding look-drag deltas into the viewmodel sway spring (the same drag
 * handler that drives the controller look should call [onLookDelta]). Safe to call before the
 * AndroidView is attached; calls are ignored until the stage exists.
 */
class WeaponViewmodelHandle {
    @Volatile internal var view: WeaponStageView? = null

    fun onLookDelta(dxPx: Float, dyPx: Float) {
        view?.onLookDelta(dxPx, dyPx)
    }

    fun kick(strength: Float = 1f) {
        view?.kick(strength)
    }
}

/** ADS (aim-hold) anchor in screen fractions + viewmodel scale, per weapon (original baselines). */
data class WeaponAdsAnchor(val x: Float, val y: Float, val scale: Float)

fun weaponAdsAnchor(weaponId: String): WeaponAdsAnchor = when (weaponId) {
    "vx9", "bravo45", "kodiak" -> WeaponAdsAnchor(0.50f, 0.70f, 0.92f)
    "sentinel" -> WeaponAdsAnchor(0.50f, 0.645f, 1.16f)
    "raptor" -> WeaponAdsAnchor(0.50f, 0.645f, 1.16f)
    "hornet" -> WeaponAdsAnchor(0.51f, 0.67f, 1.10f)
    else -> WeaponAdsAnchor(0.50f, 0.66f, 1.12f)
}

/** Quick-draw equip duration in ms per weapon (original baseline). */
fun weaponEquipMs(weaponId: String): Long = when (weaponId) {
    "raptor", "sentinel", "anvil" -> 520L
    "hornet", "vespa", "warden" -> 340L
    "vx9", "bravo45", "kodiak" -> 280L
    else -> 420L
}

/**
 * First-person weapon viewmodel rendered over the Solo / AR HUD. Rendered full-screen and
 * transparent (the stage clears to alpha 0), with all motion driven inside [WeaponStageView]:
 *
 * - [recoilSignal] increments on every shot → impulse recoil spring (peak ≈65–70 ms, 90 % back by
 *   ≈200–230 ms; adds up on full-auto via [autoFire]/[cooldownMs] burst ramp; ADS ×0.72; ×[recoilScale]).
 * - [reloadSignal] / [reloadStartedAtMs] / [reloadDurationMs] / [reloadEmpty] drive the centre-reload
 *   choreography (lift → canted hold at centre-right → swing right-down → centre mag/rack work →
 *   second dip → upright settle); progress is derived per frame from uptime, so callers only need
 *   to pass the timestamps (no per-frame recomposition required).
 * - [aiming] blends to the ADS pose over [aimMs] (exit 0.75×; dropped quickly when a reload starts).
 * - Idle breathing + look-drag sway live inside the stage (see [WeaponViewmodelHandle.onLookDelta]).
 */
@Composable
fun WeaponViewmodel3D(
    assetPath: String,
    recoilSignal: Int,
    aiming: Boolean,
    modifier: Modifier = Modifier,
    fov: Double = 40.0,
    reloadSignal: Int = 0,
    reloadStartedAtMs: Long = 0L,
    reloadDurationMs: Long = 0L,
    reloadEmpty: Boolean = true,
    aimMs: Long = 150L,
    cooldownMs: Long = 450L,
    autoFire: Boolean = false,
    recoilScale: Float = 1f,
    adsX: Float = 0.50f,
    adsY: Float = 0.66f,
    adsScale: Float = 1.12f,
    equipMs: Long = 420L,
    handle: WeaponViewmodelHandle? = null,
) {
    val lastSignal = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(recoilSignal) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val available = remember { StageCore.ensure(context) }
    if (!available) {
        com.realwar.app.ui.components.WeaponThumb(
            weaponIdForAsset(assetPath),
            modifier = modifier,
        )
        return
    }
    val currentHandle by rememberUpdatedState(handle)
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WeaponStageView(ctx).apply {
                mode = WeaponStageView.Mode.VIEWMODEL
                configure(assetPath, WeaponStageView.Mode.VIEWMODEL, 0f, 158f, -10f, 1f, false, fov)
                configureViewmodel(
                    assetPath, fov, aiming, reloadSignal, reloadStartedAtMs, reloadDurationMs, reloadEmpty,
                    aimMs, cooldownMs, autoFire, recoilScale, adsX, adsY, adsScale, equipMs,
                )
                currentHandle?.view = this
            }
        },
        update = { v ->
            v.configureViewmodel(
                assetPath, fov, aiming, reloadSignal, reloadStartedAtMs, reloadDurationMs, reloadEmpty,
                aimMs, cooldownMs, autoFire, recoilScale, adsX, adsY, adsScale, equipMs,
            )
            if (recoilSignal != lastSignal.intValue) {
                if (recoilSignal > lastSignal.intValue) v.kick(1f)
                lastSignal.intValue = recoilSignal
            }
            if (currentHandle?.view == null) currentHandle?.view = v
        },
        onRelease = { v ->
            if (currentHandle?.view === v) currentHandle?.view = null
            v.release()
        },
    )
}

/** Reverse of [weaponModelAsset] for the no-GPU thumbnail fallback. */
fun weaponIdForAsset(assetPath: String): String =
    com.realwar.app.data.Weapons.all.firstOrNull { weaponModelAsset(it.id) == assetPath }?.id ?: "mk17"

/** Maps a weapon id from Weapons.kt to the bundled PBR model asset. */
fun weaponModelAsset(weaponId: String): String = when (weaponId) {
    "raptor" -> "models3d/raptor50.glb"
    "hornet" -> "models3d/hornet9.glb"
    "vx9" -> "models3d/vx9_sidearm.glb"
    "bravo45" -> "models3d/bravo45.glb"
    "kodiak" -> "models3d/kodiak50.glb"
    "vespa" -> "models3d/vespa_smg.glb"
    "warden" -> "models3d/warden10.glb"
    "ar556" -> "models3d/ar556_ranger.glb"
    "talon" -> "models3d/talon762.glb"
    "kestrel" -> "models3d/kestrel_bullpup.glb"
    "hammer12" -> "models3d/hammer12_pump.glb"
    "breacher" -> "models3d/breacher_auto12.glb"
    "sentinel" -> "models3d/sentinel_dmr.glb"
    "anvil" -> "models3d/anvil_lmg.glb"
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
