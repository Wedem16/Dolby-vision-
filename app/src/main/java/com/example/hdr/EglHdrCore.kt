package com.example.hdr

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Offscreen EGL14 + OpenGL ES 3.0 encoder surface renderer supporting
 * 10-bit RGBA1010102 configs when offered by the GPU driver (falling back to RGBA8)
 * and executing the real BT.709 -> BT.2020 + PQ/HLG GLSL shader.
 */
class EglHdrCore(
    outputSurface: Surface,
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val useExternalOes: Boolean,
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId: Int = 0
    private var vertexBuffer: FloatBuffer
    private var texBuffer: FloatBuffer

    private var aPositionLoc = 0
    private var aTexCoordLoc = 0
    private var uTexMatrixLoc = 0
    private var uMvpMatrixLoc = 0
    private var uTextureLoc = 0
    private var uPeakNitsLoc = 0
    private var uDiffuseWhiteNitsLoc = 0
    private var uHighlightStrengthLoc = 0
    private var uSaturationBoostLoc = 0
    private var uTexelSizeLoc = 0
    private var uSharpnessLoc = 0
    private var uExposureMulLoc = 0
    private var uContrastLoc = 0
    private var uVibranceLoc = 0
    private var uTemperatureLoc = 0
    private var uTintLoc = 0
    private var uShadowsLoc = 0
    private var uTransferModeLoc = 0

    var externalTextureId: Int = 0
        private set
    private var bitmapTextureId: Int = 0

    var bitDepthLabel: String = "8-bit RGBA8"
        private set

    init {
        val quadCoords = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )
        val texCoords = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f,
        )
        vertexBuffer = ByteBuffer.allocateDirect(quadCoords.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(quadCoords)
                position(0)
            }
        texBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(texCoords)
                position(0)
            }

        initEgl(outputSurface)
        initGl()
    }

    private fun initEgl(outputSurface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        require(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to acquire EGL14 display" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            "Unable to initialize EGL14"
        }

        val eglRecordable = 0x3142
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)

        // Attempt 10-bit RGBA1010102 config first for genuine 10-bit shader-to-encoder precision
        val attr10Bit = intArrayOf(
            EGL14.EGL_RED_SIZE, 10,
            EGL14.EGL_GREEN_SIZE, 10,
            EGL14.EGL_BLUE_SIZE, 10,
            EGL14.EGL_ALPHA_SIZE, 2,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            eglRecordable, 1,
            EGL14.EGL_NONE,
        )
        val got10Bit = EGL14.eglChooseConfig(eglDisplay, attr10Bit, 0, configs, 0, 1, numConfigs, 0) &&
            numConfigs[0] > 0 && configs[0] != null

        val chosenConfig = if (got10Bit) {
            bitDepthLabel = "10-bit RGBA1010102"
            configs[0]!!
        } else {
            val attr8Bit = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                eglRecordable, 1,
                EGL14.EGL_NONE,
            )
            check(EGL14.eglChooseConfig(eglDisplay, attr8Bit, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0) {
                "No suitable EGL ES3 recordable config found"
            }
            bitDepthLabel = "8-bit RGBA8 (driver fallback)"
            configs[0]!!
        }

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE,
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, chosenConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Failed to create EGL ES3 context" }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, chosenConfig, outputSurface, surfaceAttribs, 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "Failed to create EGL window surface" }

        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            "eglMakeCurrent failed"
        }
    }

    private fun initGl() {
        val vShader = compileShader(GLES30.GL_VERTEX_SHADER, HdrColorMath.VERTEX_SHADER_QUAD)
        val fShader = compileShader(
            GLES30.GL_FRAGMENT_SHADER,
            HdrColorMath.buildHdrFragmentShader(useExternalOes),
        )
        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vShader)
        GLES30.glAttachShader(programId, fShader)
        GLES30.glLinkProgram(programId)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(programId)
            GLES30.glDeleteProgram(programId)
            error("GLSL link failed: $log")
        }
        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)

        aPositionLoc = GLES30.glGetAttribLocation(programId, "aPosition")
        aTexCoordLoc = GLES30.glGetAttribLocation(programId, "aTexCoord")
        uTexMatrixLoc = GLES30.glGetUniformLocation(programId, "uTexMatrix")
        uMvpMatrixLoc = GLES30.glGetUniformLocation(programId, "uMvpMatrix")
        uTextureLoc = GLES30.glGetUniformLocation(programId, "uTexture")
        uPeakNitsLoc = GLES30.glGetUniformLocation(programId, "uPeakNits")
        uDiffuseWhiteNitsLoc = GLES30.glGetUniformLocation(programId, "uDiffuseWhiteNits")
        uHighlightStrengthLoc = GLES30.glGetUniformLocation(programId, "uHighlightStrength")
        uSaturationBoostLoc = GLES30.glGetUniformLocation(programId, "uSaturationBoost")
        uTexelSizeLoc = GLES30.glGetUniformLocation(programId, "uTexelSize")
        uSharpnessLoc = GLES30.glGetUniformLocation(programId, "uSharpness")
        uExposureMulLoc = GLES30.glGetUniformLocation(programId, "uExposureMul")
        uContrastLoc = GLES30.glGetUniformLocation(programId, "uContrast")
        uVibranceLoc = GLES30.glGetUniformLocation(programId, "uVibrance")
        uTemperatureLoc = GLES30.glGetUniformLocation(programId, "uTemperature")
        uTintLoc = GLES30.glGetUniformLocation(programId, "uTint")
        uShadowsLoc = GLES30.glGetUniformLocation(programId, "uShadows")
        uTransferModeLoc = GLES30.glGetUniformLocation(programId, "uTransferMode")

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        if (useExternalOes) {
            externalTextureId = texIds[0]
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTextureId)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        } else {
            bitmapTextureId = texIds[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bitmapTextureId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        }
    }

    fun uploadBitmap(bitmap: Bitmap) {
        check(!useExternalOes) { "uploadBitmap requires sampler2D mode" }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bitmapTextureId)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
    }

    fun drawFrame(
        texMatrix: FloatArray,
        mvpMatrix: FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) },
        peakNits: Float,
        diffuseWhiteNits: Float = 203f,
        highlightStrength: Float = 1.0f,
        saturationBoost: Float = 1.08f,
        grade: ColorGradeParams = ColorGradeParams(
            highlightStrength = highlightStrength,
            saturationBoost = saturationBoost,
        ),
        isHlg: Boolean,
        presentationTimeNs: Long,
    ) {
        GLES30.glViewport(0, 0, outputWidth, outputHeight)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        GLES30.glUseProgram(programId)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        if (useExternalOes) {
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTextureId)
        } else {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bitmapTextureId)
        }
        val expMul = Math.pow(2.0, grade.exposureEv.toDouble()).toFloat()
        GLES30.glUniform1i(uTextureLoc, 0)
        GLES30.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform2f(uTexelSizeLoc, 1f / outputWidth.coerceAtLeast(1), 1f / outputHeight.coerceAtLeast(1))
        GLES30.glUniform1f(uPeakNitsLoc, peakNits)
        GLES30.glUniform1f(uDiffuseWhiteNitsLoc, diffuseWhiteNits)
        GLES30.glUniform1f(uHighlightStrengthLoc, highlightStrength)
        GLES30.glUniform1f(uSaturationBoostLoc, saturationBoost)
        GLES30.glUniform1f(uSharpnessLoc, grade.sharpness)
        GLES30.glUniform1f(uExposureMulLoc, expMul)
        GLES30.glUniform1f(uContrastLoc, grade.contrast)
        GLES30.glUniform1f(uVibranceLoc, grade.vibrance)
        GLES30.glUniform1f(uTemperatureLoc, grade.temperature)
        GLES30.glUniform1f(uTintLoc, grade.tint)
        GLES30.glUniform1f(uShadowsLoc, grade.shadows)
        GLES30.glUniform1i(uTransferModeLoc, if (isHlg) 1 else 0)

        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glVertexAttribPointer(aPositionLoc, 2, GLES30.GL_FLOAT, false, 0, vertexBuffer)
        GLES30.glEnableVertexAttribArray(aTexCoordLoc)
        GLES30.glVertexAttribPointer(aTexCoordLoc, 2, GLES30.GL_FLOAT, false, 0, texBuffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glDisableVertexAttribArray(aPositionLoc)
        GLES30.glDisableVertexAttribArray(aTexCoordLoc)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error("GLSL compile error: $log")
        }
        return shader
    }

    fun release() {
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
        val ids = intArrayOf(externalTextureId, bitmapTextureId).filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) {
            GLES30.glDeleteTextures(ids.size, ids, 0)
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }
}
