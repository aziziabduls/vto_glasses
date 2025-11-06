package com.optimind.vto_glasses.augmentedfaces

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.View
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.*
import com.google.ar.core.exceptions.UnavailableException
import com.optimind.vto_glasses.common.helpers.DisplayRotationHelper
import com.optimind.vto_glasses.common.rendering.BackgroundRenderer
import com.optimind.vto_glasses.common.rendering.ObjectRenderer
import com.optimind.vto_glasses.common.rendering.FaceMeshOccluderRenderer
import com.optimind.vto_glasses.common.rendering.BoxOccluderRenderer
import io.flutter.plugin.common.StandardMessageCodec
import io.flutter.plugin.platform.PlatformView
import io.flutter.plugin.platform.PlatformViewFactory
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class AugmentedFacesViewFactory(private val activity: Activity) : PlatformViewFactory(StandardMessageCodec.INSTANCE) {
    override fun create(context: Context, id: Int, args: Any?): PlatformView {
        return AugmentedFacesPlatformView(activity)
    }
}

class AugmentedFacesPlatformView(private val activity: Activity) : PlatformView, GLSurfaceView.Renderer {
    companion object {
        private const val CAMERA_PERMISSION_CODE = 2002

        @Volatile
        private var instance: AugmentedFacesPlatformView? = null

        @Volatile
        private var pendingInitObj: String? = null
        @Volatile
        private var pendingInitTex: String? = null
        @Volatile
        private var pendingInitScale: Float? = null
        @Volatile
        private var pendingChangeObj: String? = null
        @Volatile
        private var pendingChangeTex: String? = null
        @Volatile
        private var pendingChangeScale: Float? = null

        fun requestInit(objPath: String, texPath: String, scale: Float?): Boolean {
            val v = instance
            return if (v == null) {
                pendingInitObj = objPath
                pendingInitTex = texPath
                pendingInitScale = scale
                true
            } else {
                v.queueInit(objPath, texPath, scale)
                true
            }
        }

        fun requestChangeGlasses(objPath: String, texPath: String, scale: Float?): Boolean {
            val v = instance
            return if (v == null) {
                pendingChangeObj = objPath
                pendingChangeTex = texPath
                pendingChangeScale = scale
                true
            } else {
                v.queueChange(objPath, texPath, scale)
                true
            }
        }
    }

    private val appContext: Context = activity.applicationContext
    private val surfaceView: GLSurfaceView = GLSurfaceView(activity)
    private var session: Session? = null
    private val displayRotationHelper: DisplayRotationHelper = DisplayRotationHelper(activity)
    private val backgroundRenderer = BackgroundRenderer()
    private val glassesObject = ObjectRenderer()
    private val faceOccluder = FaceMeshOccluderRenderer()
    private val sideOccluder = BoxOccluderRenderer()
    private val backOccluder = BoxOccluderRenderer()
    private val glassesMatrix = FloatArray(16)
    @Volatile
    private var currentScale: Float = 1.0f

    private var initialObjPath: String? = null
    private var initialTexPath: String? = null

    init {
        instance = this

        surfaceView.preserveEGLContextOnPause = true
        surfaceView.setEGLContextClientVersion(2)
        surfaceView.setRenderer(this)
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        // Apply any pending init after view created
        pendingInitObj?.let { obj ->
            val tex = pendingInitTex
            val scale = pendingInitScale
            if (tex != null) {
                queueInit(obj, tex, scale)
                pendingInitObj = null
                pendingInitTex = null
                pendingInitScale = null
            }
        }
        // Apply pending change if any
        pendingChangeObj?.let { obj ->
            val tex = pendingChangeTex
            val scale = pendingChangeScale
            if (tex != null) {
                queueChange(obj, tex, scale)
                pendingChangeObj = null
                pendingChangeTex = null
                pendingChangeScale = null
            }
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCameraPermission() {
        ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_CODE)
    }

    private fun ensureSession(): Boolean {
        if (!hasCameraPermission()) {
            requestCameraPermission()
            return false
        }
        if (session == null) {
            try {
                session = Session(appContext)
                val filter = CameraConfigFilter(session)
                filter.setFacingDirection(CameraConfig.FacingDirection.FRONT)
                val configs = session!!.getSupportedCameraConfigs(filter)
                if (configs.isNotEmpty()) {
                    session!!.cameraConfig = configs[0]
                }
                val config = Config(session)
                config.augmentedFaceMode = Config.AugmentedFaceMode.MESH3D
                session!!.configure(config)
                session!!.resume()
            } catch (e: UnavailableException) {
                Log.e("ARCore", "Device not compatible / ARCore not available", e)
                return false
            } catch (e: Exception) {
                Log.e("ARCore", "Session start error", e)
                return false
            }
        }
        return true
    }

    fun queueInit(objPath: String, texPath: String, scale: Float?) {
        initialObjPath = objPath
        initialTexPath = texPath
        if (scale != null) currentScale = scale
        // Renderer init happens in onSurfaceCreated
    }

    fun queueChange(objPath: String, texPath: String, scale: Float?) {
        if (scale != null) currentScale = scale
        surfaceView.queueEvent {
            try {
                glassesObject.createOnGlThread(appContext, objPath, texPath)
            } catch (e: Exception) {
                Log.e("ARCore", "Failed to change model in view", e)
            }
        }
    }

    override fun getView(): View {
        return surfaceView
    }

    override fun dispose() {
        if (instance === this) instance = null
        try {
            session?.pause()
        } catch (_: Exception) {}
        session = null
    }

    // GLSurfaceView.Renderer
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.1f, 0.1f, 0.1f, 1.0f)
        if (!ensureSession()) return
        try {
            backgroundRenderer.createOnGlThread(appContext)
            faceOccluder.createOnGlThread()
            faceOccluder.setDepthOffset(6.0f, 6.0f)
            sideOccluder.createOnGlThread()
            backOccluder.createOnGlThread()
            val obj = initialObjPath
            val tex = initialTexPath
            if (obj != null && tex != null) {
                glassesObject.createOnGlThread(appContext, obj, tex)
            }
            glassesObject.setMaterialProperties(0.3f, 1.0f, 0.5f, 1000.0f)
            glassesObject.setBlendMode(ObjectRenderer.BlendMode.AlphaBlending)
        } catch (e: Exception) {
            Log.e("ARCore", "Surface create error (view)", e)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        displayRotationHelper.onSurfaceChanged(width, height)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val sess = session ?: return
        displayRotationHelper.updateSessionIfNeeded(sess)
        try {
            sess.setCameraTextureName(backgroundRenderer.textureId)
            val frame = sess.update()
            val camera = frame.camera
            val proj = FloatArray(16)
            val view = FloatArray(16)
            camera.getProjectionMatrix(proj, 0, 0.1f, 100.0f)
            camera.getViewMatrix(view, 0)
            backgroundRenderer.draw(frame)
            val faces = sess.getAllTrackables(AugmentedFace::class.java)
            for (face in faces) {
                if (face.trackingState == TrackingState.TRACKING) {
                    face.centerPose.toMatrix(glassesMatrix, 0)
                    // 1) Occluder depth-only draw
                    val occluderMatrix = FloatArray(16)
                    System.arraycopy(glassesMatrix, 0, occluderMatrix, 0, 16)
                    // Dorong sedikit ke dalam wajah (z positif) dan kecilkan XY untuk menghindari interseksi dengan bridge
                    android.opengl.Matrix.translateM(occluderMatrix, 0, 0f, 0f, 4.012f)
                    android.opengl.Matrix.scaleM(occluderMatrix, 0, 0.985f, 0.985f, 1.0f)
                    val mvp = FloatArray(16)
                    multiplyMMTemp(mvp, proj, view, occluderMatrix)
                    faceOccluder.updateMeshFromFace(face)
                    faceOccluder.draw(mvp)
                    // 2) Tambah occluder sisi & belakang untuk menutup gagang
                    try {
                        val leftRegion = face.getRegionPose(AugmentedFace.RegionType.FOREHEAD_LEFT)
                        val leftM = FloatArray(16)
                        leftRegion.toMatrix(leftM, 0)
                        android.opengl.Matrix.translateM(leftM, 0, -0.01f, -0.01f, -0.32f)
                        android.opengl.Matrix.scaleM(leftM, 0, 0.05f, 0.12f, 0.08f)
                        val leftMvp = FloatArray(16)
                        multiplyMMTemp(leftMvp, proj, view, leftM)
                        sideOccluder.draw(leftMvp)

                        val rightRegion = face.getRegionPose(AugmentedFace.RegionType.FOREHEAD_RIGHT)
                        val rightM = FloatArray(16)
                        rightRegion.toMatrix(rightM, 0)
                        android.opengl.Matrix.translateM(rightM, 0, 0.01f, -0.01f, -0.32f)
                        android.opengl.Matrix.scaleM(rightM, 0, 0.05f, 0.12f, 0.08f)
                        val rightMvp = FloatArray(16)
                        multiplyMMTemp(rightMvp, proj, view, rightM)
                        sideOccluder.draw(rightMvp)
                    } catch (_: Exception) {}

                    val backM = FloatArray(16)
                    System.arraycopy(glassesMatrix, 0, backM, 0, 16)
                    android.opengl.Matrix.translateM(backM, 0, 0f, 0.02f, -0.10f)
                    android.opengl.Matrix.scaleM(backM, 0, 0.18f, 0.20f, 0.18f)
                    val backMvp = FloatArray(16)
                    multiplyMMTemp(backMvp, proj, view, backM)
                    backOccluder.draw(backMvp)

                    // 3) Glasses
                    glassesObject.updateModelMatrix(glassesMatrix, currentScale)
                    val light = FloatArray(4)
                    frame.lightEstimate.getColorCorrection(light, 0)
                    glassesObject.draw(view, proj, light, floatArrayOf(1.0f, 0.715f, 0.55f, 1.0f))
                }
            }
        } catch (e: Exception) {
            Log.e("ARCore", "Draw error (view)", e)
        }
    }

    private fun multiplyMMTemp(out: FloatArray, proj: FloatArray, view: FloatArray, model: FloatArray) {
        val pv = FloatArray(16)
        android.opengl.Matrix.multiplyMM(pv, 0, proj, 0, view, 0)
        android.opengl.Matrix.multiplyMM(out, 0, pv, 0, model, 0)
    }
}


