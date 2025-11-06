package com.optimind.vto_glasses.augmentedfaces

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import com.google.ar.core.*
import com.google.ar.core.exceptions.UnavailableException
import com.optimind.vto_glasses.R
// PENTING: import helper dan rendering dari package lokal (sesuaikan path jika kamu taruh di tempat lain)
import com.optimind.vto_glasses.common.helpers.DisplayRotationHelper
import com.optimind.vto_glasses.common.rendering.BackgroundRenderer
import com.optimind.vto_glasses.common.rendering.ObjectRenderer
import com.optimind.vto_glasses.common.rendering.FaceMeshOccluderRenderer
import com.optimind.vto_glasses.common.rendering.BoxOccluderRenderer
import java.io.IOException
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.widget.Toast
import io.flutter.embedding.engine.FlutterEngineCache
import io.flutter.plugin.common.MethodChannel

class AugmentedFacesActivity : AppCompatActivity(), GLSurfaceView.Renderer {
    companion object {
        private const val CAMERA_PERMISSION_CODE = 1001

        // ===== Occluder tuning constants (meters) =====
        // Face-mesh occluder: push depth slightly to avoid cutting glasses bridge
        private const val FACE_OCCLUDER_PUSH_Z = 0.012f
        // Slight XY shrink so occluder doesn't intersect outer frame
        private const val FACE_OCCLUDER_SCALE_XY = 0.985f

        // Side (temple) occluders anchored to FOREHEAD_LEFT/RIGHT
        // X offsets per side (left negative, right positive)
        private const val SIDE_LEFT_OFFSET_X = -0.01f
        private const val SIDE_RIGHT_OFFSET_X = 0.01f
        // Y offset (downwards a little towards temple)
        private const val SIDE_OFFSET_Y = -0.01f
        // Z offset (backwards into head). Increase magnitude to hide more temple length
        private const val SIDE_OFFSET_Z = -0.12f
        // Scale (X=thickness from side, Y=height, Z=length backwards)
        private const val SIDE_SCALE_X = 0.05f
        private const val SIDE_SCALE_Y = 0.12f
        private const val SIDE_SCALE_Z = 0.08f

        // Back-of-head occluder to hide temple wrap
        private const val BACK_OFFSET_X = 0.0f
        private const val BACK_OFFSET_Y = 0.02f
        private const val BACK_OFFSET_Z = -0.10f
        private const val BACK_SCALE_X = 0.18f
        private const val BACK_SCALE_Y = 0.20f
        private const val BACK_SCALE_Z = 0.18f

        @Volatile
        private var currentInstance: AugmentedFacesActivity? = null

        @Volatile
        private var pendingObjPath: String? = null
        @Volatile
        private var pendingTexPath: String? = null

        // Dipanggil dari MainActivity untuk meminta ganti kacamata saat Activity aktif
        fun requestChangeGlasses(objPath: String, texPath: String): Boolean {
            val activity = currentInstance
            return if (activity == null) {
                // Queue request until activity ready
                pendingObjPath = objPath
                pendingTexPath = texPath
                true
            } else {
                activity.surfaceView.queueEvent {
                    try {
                        activity.glassesObject.createOnGlThread(activity, objPath, texPath)
                    } catch (e: Exception) {
                        Log.e("ARCore", "Gagal ganti kacamata via requestChangeGlasses", e)
                    }
                }
                true
            }
        }
    }

    private lateinit var surfaceView: GLSurfaceView
    private var session: Session? = null
    private lateinit var displayRotationHelper: DisplayRotationHelper
    private lateinit var methodChannel: MethodChannel

    // helper classes (harus ada di project kamu, lihat catatan di atas)
    private val backgroundRenderer = BackgroundRenderer()
    private val glassesObject = ObjectRenderer()
    private val faceOccluder = FaceMeshOccluderRenderer()
    private val sideOccluder = BoxOccluderRenderer()
    private val backOccluder = BoxOccluderRenderer()

    private val glassesMatrix = FloatArray(16)
    private val GOLD_COLOR = floatArrayOf(1.0f, 0.715f, 0.55f, 1.0f)

    private var objPath: String? = null
    private var texPath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        surfaceView = findViewById(R.id.surfaceview)
        currentInstance = this
        // Apply pending change if any
        val pObj = pendingObjPath
        val pTex = pendingTexPath
        if (pObj != null && pTex != null) {
            surfaceView.queueEvent {
                try {
                    glassesObject.createOnGlThread(this, pObj, pTex)
                } catch (e: Exception) {
                    Log.e("ARCore", "Gagal apply pending ganti kacamata", e)
                } finally {
                    pendingObjPath = null
                    pendingTexPath = null
                }
            }
        }

        // dapatkan path model dari intent (dikirim dari Flutter via MethodChannel)
        // jika null, gunakan nama asset default (langsung di assets/ root)
        objPath = intent.getStringExtra("OBJ_PATH") ?: "glasses.obj"
        texPath = intent.getStringExtra("TEX_PATH") ?: "trigrid.png"

        displayRotationHelper = DisplayRotationHelper(this)

        // konfigurasi GLSurfaceView
        surfaceView.preserveEGLContextOnPause = true
        surfaceView.setEGLContextClientVersion(2)
        surfaceView.setRenderer(this)
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        // Catatan: sekarang pergantian kacamata diteruskan via MainActivity -> requestChangeGlasses
    }

    override fun onDestroy() {
        super.onDestroy()
        if (currentInstance === this) currentInstance = null
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }
    private fun requestCameraPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.CAMERA),
            CAMERA_PERMISSION_CODE
        )
    }

    override fun onResume() {
        super.onResume()
        if (!hasCameraPermission()) {
            requestCameraPermission()
            return
        }
        try {
            if (session == null) {
                // Buat session ARCore
                session = Session(this)

                // Filter supaya pakai kamera depan (selfie)
                val filter = CameraConfigFilter(session)
                filter.setFacingDirection(CameraConfig.FacingDirection.FRONT)

                val configs = session!!.getSupportedCameraConfigs(filter)
                if (configs.isNotEmpty()) {
                    // pilih konfigurasi kamera yang paling cocok
                    session!!.cameraConfig = configs[0]
                }

                // Konfigurasi face mesh 3D
                val config = Config(session)
                config.augmentedFaceMode = Config.AugmentedFaceMode.MESH3D
                session!!.configure(config)
            }

            session!!.resume()
            surfaceView.onResume()
            displayRotationHelper.onResume()
        } catch (e: UnavailableException) {
            Log.e("ARCore", "Device not compatible / ARCore not available", e)
        } catch (e: Exception) {
            Log.e("ARCore", "Session start error", e)
        }
    }

    override fun onPause() {
        super.onPause()
        session?.let {
            displayRotationHelper.onPause()
            surfaceView.onPause()
            it.pause()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                onResume() // Retry if granted
            } else {
                Toast.makeText(this, "Izin kamera dibutuhkan untuk AR", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    // Dibuat di GL thread
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.1f, 0.1f, 0.1f, 1.0f)
        try {
            // Inisialisasi renderer background (video kamera)
            backgroundRenderer.createOnGlThread(this)
            faceOccluder.createOnGlThread()
            faceOccluder.setDepthOffset(6.0f, 6.0f)
            sideOccluder.createOnGlThread()
            backOccluder.createOnGlThread()

            // Inisialisasi model kacamata.
            // PERINGATAN: createOnGlThread harus mendukung menerima `objPath`/`texPath`.
            // Jika helper kamu mengharapkan nama asset (di assets/), pass nama asset seperti "models/glasses.obj".
            // Jika helper mendukung file path (fs path), pastikan kamu mengirim path file absolute dari Flutter.
            glassesObject.createOnGlThread(this, objPath, texPath)

            glassesObject.setMaterialProperties(0.3f, 1.0f, 0.5f, 1000.0f)
            glassesObject.setBlendMode(ObjectRenderer.BlendMode.AlphaBlending)
        } catch (e: IOException) {
            Log.e("ARCore", "Failed to load model", e)
        } catch (e: Exception) {
            Log.e("ARCore", "Surface create error", e)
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
            // Bind texture kamera ke backgroundRenderer
            sess.setCameraTextureName(backgroundRenderer.textureId)

            // Ambil frame terbaru
            val frame = sess.update()
            val camera = frame.camera

            val proj = FloatArray(16)
            val view = FloatArray(16)
            camera.getProjectionMatrix(proj, 0, 0.1f, 100.0f)
            camera.getViewMatrix(view, 0)

            // Gambar background video
            backgroundRenderer.draw(frame)

            // Ambil semua wajah yang terdeteksi
            val faces = sess.getAllTrackables(AugmentedFace::class.java)
            for (face in faces) {
                if (face.trackingState == TrackingState.TRACKING) {
                    // Model matrix dari pose wajah
                    face.centerPose.toMatrix(glassesMatrix, 0)
                    // 1) Gambar occluder depth-only (pakai mesh wajah)
                    //    Dorong sedikit ke dalam wajah (z positif) dan kecilkan sedikit XY
                    val occluderMatrix = FloatArray(16)
                    System.arraycopy(glassesMatrix, 0, occluderMatrix, 0, 16)
                    // Push occluder slightly deeper and shrink XY (see constants above)
                    android.opengl.Matrix.translateM(occluderMatrix, 0, 0f, 0f, FACE_OCCLUDER_PUSH_Z)
                    android.opengl.Matrix.scaleM(occluderMatrix, 0, FACE_OCCLUDER_SCALE_XY, FACE_OCCLUDER_SCALE_XY, 1.0f)
                    val mvp = FloatArray(16)
                    // mvp = proj * view * (model + offset)
                    multiplyMMTemp(mvp, proj, view, occluderMatrix)
                    faceOccluder.updateMeshFromFace(face)
                    faceOccluder.draw(mvp)

                    // Tambah occluder sisi kiri/kanan dan belakang kepala (depth-only)
                    // Anchor ke pose region FOREHEAD_LEFT / FOREHEAD_RIGHT agar proporsional saat nengok
                    try {
                        val leftRegion = face.getRegionPose(AugmentedFace.RegionType.FOREHEAD_LEFT)
                        val leftM = FloatArray(16)
                        leftRegion.toMatrix(leftM, 0)
                        // Side-left occluder: X inward, Y down, Z backward
                        android.opengl.Matrix.translateM(leftM, 0, SIDE_LEFT_OFFSET_X, SIDE_OFFSET_Y, SIDE_OFFSET_Z)
                        android.opengl.Matrix.scaleM(leftM, 0, SIDE_SCALE_X, SIDE_SCALE_Y, SIDE_SCALE_Z)
                        val leftMvp = FloatArray(16)
                        multiplyMMTemp(leftMvp, proj, view, leftM)
                        sideOccluder.draw(leftMvp)

                        val rightRegion = face.getRegionPose(AugmentedFace.RegionType.FOREHEAD_RIGHT)
                        val rightM = FloatArray(16)
                        rightRegion.toMatrix(rightM, 0)
                        // Side-right occluder: mirror of left
                        android.opengl.Matrix.translateM(rightM, 0, SIDE_RIGHT_OFFSET_X, SIDE_OFFSET_Y, SIDE_OFFSET_Z)
                        android.opengl.Matrix.scaleM(rightM, 0, SIDE_SCALE_X, SIDE_SCALE_Y, SIDE_SCALE_Z)
                        val rightMvp = FloatArray(16)
                        multiplyMMTemp(rightMvp, proj, view, rightM)
                        sideOccluder.draw(rightMvp)
                    } catch (_: Exception) {}

                    // Belakang kepala (sedikit elips)
                    val backM = FloatArray(16)
                    System.arraycopy(glassesMatrix, 0, backM, 0, 16)
                    // Back-of-head occluder (ellipse-ish box)
                    android.opengl.Matrix.translateM(backM, 0, BACK_OFFSET_X, BACK_OFFSET_Y, BACK_OFFSET_Z)
                    android.opengl.Matrix.scaleM(backM, 0, BACK_SCALE_X, BACK_SCALE_Y, BACK_SCALE_Z)
                    val backMvp = FloatArray(16)
                    multiplyMMTemp(backMvp, proj, view, backM)
                    backOccluder.draw(backMvp)

                    // 2) Gambar kacamata
                    glassesObject.updateModelMatrix(glassesMatrix, 1.0f)
                    val light = FloatArray(4)
                    frame.lightEstimate.getColorCorrection(light, 0)
                    glassesObject.draw(view, proj, light, GOLD_COLOR)
                }
            }
        } catch (e: Exception) {
            Log.e("ARCore", "Draw error", e)
        }
    }

    private fun multiplyMMTemp(out: FloatArray, proj: FloatArray, view: FloatArray, model: FloatArray) {
        val pv = FloatArray(16)
        android.opengl.Matrix.multiplyMM(pv, 0, proj, 0, view, 0)
        android.opengl.Matrix.multiplyMM(out, 0, pv, 0, model, 0)
    }
}
