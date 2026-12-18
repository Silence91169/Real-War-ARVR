package com.realwar.app.ar

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.realwar.core.math.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

data class RenderCapsule(
    val baseAr: Vec3,
    val radius: Float,
    val height: Float,
    val color: FloatArray, // rgba 0..1
)

/**
 * Minimal ARCore renderer: OES camera background + translucent fresnel capsules for friends.
 * No game engine; all geometry is the unit cylinder/sphere scaled to each body capsule.
 */
class ArRenderer(
    private val renderCallback: (ArRenderer) -> Unit,
    private val surfaceChangedCallback: (Int, Int) -> Unit,
    private val cameraTextureReady: (Int) -> Unit,
) : GLSurfaceView.Renderer {
    private var bgProgram = 0
    private var capsuleProgram = 0
    private var cameraTextureId = 0
    private var bgPos = 0; private var bgTex = 0
    private var uMvp = 0; private var uModel = 0; private var uCamPos = 0; private var uColor = 0
    private var aPos = 0; private var aNormal = 0

    private val bgQuad: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texCoords = FloatArray(8)
    private val texCoordBuf: FloatBuffer = floatBuffer(FloatArray(8))
    private val mvp = FloatArray(16)
    private val model = FloatArray(16)
    private val tmp = FloatArray(16)
    private val proj = FloatArray(16)
    private val view = FloatArray(16)

    private lateinit var cylinderPos: FloatBuffer
    private lateinit var cylinderNrm: FloatBuffer
    private lateinit var cylinderIdx: ShortBuffer
    private lateinit var spherePos: FloatBuffer
    private lateinit var sphereNrm: FloatBuffer
    private lateinit var sphereIdx: ShortBuffer
    private var cylinderIndexCount = 0
    private var sphereIndexCount = 0

    var surfaceWidth = 0; private set
    var surfaceHeight = 0; private set

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.02f, 0.03f, 0.05f, 1f)
        bgProgram = buildProgram(BG_VERT, BG_FRAG)
        capsuleProgram = buildProgram(CAPSULE_VERT, CAPSULE_FRAG)
        bgPos = GLES20.glGetAttribLocation(bgProgram, "a_Position")
        bgTex = GLES20.glGetAttribLocation(bgProgram, "a_TexCoord")
        uMvp = GLES20.glGetUniformLocation(capsuleProgram, "u_Mvp")
        uModel = GLES20.glGetUniformLocation(capsuleProgram, "u_Model")
        uCamPos = GLES20.glGetUniformLocation(capsuleProgram, "u_CamPos")
        uColor = GLES20.glGetUniformLocation(capsuleProgram, "u_Color")
        aPos = GLES20.glGetAttribLocation(capsuleProgram, "a_Position")
        aNormal = GLES20.glGetAttribLocation(capsuleProgram, "a_Normal")
        buildMeshes()

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        cameraTextureId = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        cameraTextureReady(cameraTextureId)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width; surfaceHeight = height
        GLES20.glViewport(0, 0, width, height)
        surfaceChangedCallback(width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        renderCallback(this)
    }

    /** Draws the ARCore camera texture as a full-screen quad using ARCore's display-aware UV transform. */
    fun drawBackground(frame: Frame) {
        if (bgProgram == 0) return
        frame.transformCoordinates2d(
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f),
            Coordinates2d.TEXTURE_NORMALIZED,
            texCoords,
        )
        texCoordBuf.position(0); texCoordBuf.put(texCoords); texCoordBuf.position(0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(bgProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(bgProgram, "sTexture"), 0)
        bgQuad.position(0)
        GLES20.glEnableVertexAttribArray(bgPos)
        GLES20.glVertexAttribPointer(bgPos, 2, GLES20.GL_FLOAT, false, 0, bgQuad)
        texCoordBuf.position(0)
        GLES20.glEnableVertexAttribArray(bgTex)
        GLES20.glVertexAttribPointer(bgTex, 2, GLES20.GL_FLOAT, false, 0, texCoordBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(bgPos)
        GLES20.glDisableVertexAttribArray(bgTex)
    }

    /** Draws friend ghost capsules in AR world coordinates (base in AR space, Y up). */
    fun drawCapsules(frame: Frame, capsules: List<RenderCapsule>) {
        if (capsuleProgram == 0 || capsules.isEmpty()) return
        frame.camera.getProjectionMatrix(proj, 0, 0.1f, 100f)
        frame.camera.getViewMatrix(view, 0)
        val cam = frame.camera.pose.translation
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(capsuleProgram)
        GLES20.glUniform3f(uCamPos, cam[0], cam[1], cam[2])
        for (c in capsules) {
            if (c.height <= 0.1f || c.radius <= 0.01f) continue
            GLES20.glUniform4f(uColor, c.color[0], c.color[1], c.color[2], c.color[3])
            val r = c.radius.coerceAtMost(c.height * 0.5f)
            val segLen = (c.height - 2f * r).coerceAtLeast(0.01f)
            // Cylinder body (unit cylinder from y=0..1)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, c.baseAr.x, c.baseAr.y + r, c.baseAr.z)
            Matrix.scaleM(model, 0, r, segLen, r)
            drawMesh(frame, model, cylinderPos, cylinderNrm, cylinderIdx, cylinderIndexCount)
            // Bottom and top sphere caps
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, c.baseAr.x, c.baseAr.y + r, c.baseAr.z)
            Matrix.scaleM(model, 0, r, r, r)
            drawMesh(frame, model, spherePos, sphereNrm, sphereIdx, sphereIndexCount)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, c.baseAr.x, c.baseAr.y + c.height - r, c.baseAr.z)
            Matrix.scaleM(model, 0, r, r, r)
            drawMesh(frame, model, spherePos, sphereNrm, sphereIdx, sphereIndexCount)
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawMesh(frame: Frame, modelMatrix: FloatArray, pos: FloatBuffer, nrm: FloatBuffer, idx: ShortBuffer, count: Int) {
        Matrix.multiplyMM(tmp, 0, view, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvp, 0, proj, 0, tmp, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        pos.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, pos)
        nrm.position(0)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 0, nrm)
        idx.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_SHORT, idx)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun buildMeshes() {
        // Unit cylinder radius 1, y in [0,1], 28 segments.
        val seg = 28
        val cPos = ArrayList<Float>(); val cNrm = ArrayList<Float>(); val cIdx = ArrayList<Short>()
        for (i in 0..seg) {
            val a = i * 2.0 * Math.PI / seg
            val x = cos(a).toFloat(); val z = sin(a).toFloat()
            cPos.add(x); cPos.add(0f); cPos.add(z); cNrm.add(x); cNrm.add(0f); cNrm.add(z)
            cPos.add(x); cPos.add(1f); cPos.add(z); cNrm.add(x); cNrm.add(0f); cNrm.add(z)
        }
        for (i in 0 until seg) {
            val b = (i * 2).toShort()
            cIdx.add(b); cIdx.add((b + 1).toShort()); cIdx.add((b + 2).toShort())
            cIdx.add((b + 2).toShort()); cIdx.add((b + 1).toShort()); cIdx.add((b + 3).toShort())
        }
        cylinderPos = floatBuffer(cPos.toFloatArray()); cylinderNrm = floatBuffer(cNrm.toFloatArray())
        cylinderIdx = shortBuffer(cIdx.toShortArray()); cylinderIndexCount = cIdx.size

        // Unit sphere radius 1, lat/long.
        val stacks = 12; val slices = 24
        val sPos = ArrayList<Float>(); val sNrm = ArrayList<Float>(); val sIdx = ArrayList<Short>()
        for (st in 0..stacks) {
            val phi = Math.PI * st / stacks
            val y = cos(phi).toFloat(); val r = sin(phi).toFloat()
            for (sl in 0..slices) {
                val theta = 2.0 * Math.PI * sl / slices
                val x = r * cos(theta).toFloat(); val z = r * sin(theta).toFloat()
                sPos.add(x); sPos.add(y); sPos.add(z); sNrm.add(x); sNrm.add(y); sNrm.add(z)
            }
        }
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = (st * (slices + 1) + sl).toShort()
                val b = (a + (slices + 1)).toShort()
                sIdx.add(a); sIdx.add(b); sIdx.add((a + 1).toShort())
                sIdx.add((a + 1).toShort()); sIdx.add(b); sIdx.add((b + 1).toShort())
            }
        }
        spherePos = floatBuffer(sPos.toFloatArray()); sphereNrm = floatBuffer(sNrm.toFloatArray())
        sphereIdx = shortBuffer(sIdx.toShortArray()); sphereIndexCount = sIdx.size
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f); GLES20.glLinkProgram(p)
        val status = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES20.glGetProgramInfoLog(p)}")
            GLES20.glDeleteProgram(p)
            return 0
        }
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES20.glGetShaderInfoLog(s)}")
            GLES20.glDeleteShader(s)
        }
        return s
    }

    private fun floatBuffer(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    private fun shortBuffer(a: ShortArray): ShortBuffer =
        ByteBuffer.allocateDirect(a.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(a); position(0) }

    companion object {
        private const val TAG = "RealWarGL"
        private const val BG_VERT = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """
        private const val BG_FRAG = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES sTexture;
            varying vec2 v_TexCoord;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """
        private const val CAPSULE_VERT = """
            uniform mat4 u_Mvp;
            uniform mat4 u_Model;
            uniform vec3 u_CamPos;
            attribute vec3 a_Position;
            attribute vec3 a_Normal;
            varying vec3 v_Normal;
            varying vec3 v_ViewDir;
            varying float v_Height;
            void main() {
                vec4 world = u_Model * vec4(a_Position, 1.0);
                v_Normal = mat3(u_Model) * a_Normal;
                v_ViewDir = u_CamPos - world.xyz;
                v_Height = a_Position.y;
                gl_Position = u_Mvp * vec4(a_Position, 1.0);
            }
        """
        private const val CAPSULE_FRAG = """
            precision mediump float;
            uniform vec4 u_Color;
            varying vec3 v_Normal;
            varying vec3 v_ViewDir;
            varying float v_Height;
            void main() {
                vec3 n = normalize(v_Normal);
                vec3 v = normalize(v_ViewDir);
                float rim = pow(1.0 - abs(dot(n, v)), 2.2);
                float scan = 0.82 + 0.18 * sin(v_Height * 46.0 + 1.5);
                float alpha = clamp(u_Color.a * (0.22 + 0.78 * rim) * scan, 0.0, 0.92);
                gl_FragColor = vec4(u_Color.rgb + rim * 0.28, alpha);
            }
        """
    }
}
