package com.optimind.vto_glasses.augmentedfaces

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import android.view.View
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.*
import com.google.ar.core.exceptions.UnavailableException
import com.optimind.vto_glasses.common.helpers.DisplayRotationHelper
import com.optimind.vto_glasses.common.rendering.BackgroundRenderer
import com.optimind.vto_glasses.common.rendering.ObjectRenderer
import com.optimind.vto_glasses.common.rendering.ObjOccluderRenderer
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
        private const val TAG = "AugmentedFacesView"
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
    // private val headOccluder = ObjOccluderRenderer("models/headOccluder.obj")
    private val headOccluder = ObjOccluderRenderer("models/head_occluder.obj")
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
                Log.e(TAG, "Device not compatible / ARCore not available", e)
                return false
            } catch (e: Exception) {
                Log.e(TAG, "Session start error", e)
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
                Log.e(TAG, "Failed to change model in view", e)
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
            headOccluder.createOnGlThread(appContext)
            
            // === OCCLUDER SETTINGS ===
            // Set to true to see the occluder mesh (for debugging)
            headOccluder.setDebugMode(false) // Change to true to visualize
            
            // Set occluder color (only visible in debug mode)
            // RGBA: Red, Green, Blue, Alpha (0.0 - 1.0)
            headOccluder.setColor(
                0.0f,  // Red
                1.0f,  // Green  
                0.0f,  // Blue
                1.0f   // Alpha (transparency)
            )
            
            val obj = initialObjPath
            val tex = initialTexPath
            if (obj != null && tex != null) {
                glassesObject.createOnGlThread(appContext, obj, tex)
            }
            glassesObject.setMaterialProperties(0.3f, 1.0f, 0.5f, 1000.0f)
            glassesObject.setBlendMode(ObjectRenderer.BlendMode.AlphaBlending)
        } catch (e: Exception) {
            Log.e(TAG, "Surface create error", e)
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
            
            // Get projection and view matrices
            val projection = FloatArray(16)
            val view = FloatArray(16)
            camera.getProjectionMatrix(projection, 0, 0.1f, 100.0f)
            camera.getViewMatrix(view, 0)
            
            // Draw camera background
            backgroundRenderer.draw(frame)
            
            // Process all detected faces
            val faces = sess.getAllTrackables(AugmentedFace::class.java)
            for (face in faces) {
                if (face.trackingState != TrackingState.TRACKING) continue
                
                // Get face center pose
                face.centerPose.toMatrix(glassesMatrix, 0)
                
                // === RENDER HEAD OCCLUDER (DEPTH-ONLY) ===
                renderHeadOccluder(projection, view, glassesMatrix)
                
                // === RENDER GLASSES (WITH COLOR) ===
                renderGlasses(view, projection, frame)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Draw error", e)
        }
    }
    
    /**
     * Renders the head occluder mesh to write depth buffer only.
     * This prevents the head from appearing through the glasses.
     */
    private fun renderHeadOccluder(projection: FloatArray, view: FloatArray, faceMatrix: FloatArray) {
        val headMatrix = FloatArray(16)
        System.arraycopy(faceMatrix, 0, headMatrix, 0, 16)
        
        // Transform occluder to cover the entire head volume
        // These values are optimized for a typical head mesh
        
        // Move slightly back and up to cover the head volume
        // Z: positive moves into the face (back of head)
        // Y: positive moves up
        // X: positive moves right
        Matrix.translateM(headMatrix, 0, 
            0.0f,      // X: centered
            // 0.003f,     // Y: slightly up to cover forehead
            0.005f,     // Y: slightly up to cover forehead
            // 0.12f      // Z: slightly back to cover skull
            -0.005f      // Z: slightly back to cover skull
        )
        
        // Scale to cover full head including hair and ears
        // Make it large enough to prevent glasses from clipping through
        Matrix.scaleM(headMatrix, 0,
            // 0.0085f,     // X: wider to cover ears
            // 0.010f,     // Y: taller to cover top of head/hair
            // 0.015f      // Z: deeper to cover back of head
            0.95f, 
            1.095f,
            -0.925f,
        )
        
        // Calculate Model-View-Projection matrix
        val mvp = FloatArray(16)
        val modelView = FloatArray(16)
        Matrix.multiplyMM(modelView, 0, view, 0, headMatrix, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0)
        
        // Draw occluder (depth-only, no color)
        headOccluder.draw(mvp)
    }
    
    /**
     * Renders the glasses object with proper lighting and blending.
     */
    private fun renderGlasses(view: FloatArray, projection: FloatArray, frame: Frame) {
        // Update glasses model matrix with current scale
        glassesObject.updateModelMatrix(glassesMatrix, currentScale)
        
        // Get light estimation
        val colorCorrection = FloatArray(4)
        frame.lightEstimate.getColorCorrection(colorCorrection, 0)
        
        // Apply a warm tint to match skin tones
        val tint = floatArrayOf(1.0f, 0.95f, 0.90f, 1.0f)
        
        // Draw glasses with lighting and blending
        glassesObject.draw(view, projection, colorCorrection, tint)
    }
}