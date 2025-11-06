package com.optimind.vto_glasses

import android.content.Intent
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
// ⬇️ Tambahkan import ini agar bisa akses AugmentedFacesActivity
import com.optimind.vto_glasses.augmentedfaces.AugmentedFacesActivity
import com.optimind.vto_glasses.augmentedfaces.AugmentedFacesViewFactory
import com.optimind.vto_glasses.augmentedfaces.AugmentedFacesPlatformView

class MainActivity : FlutterActivity() {

    private val CHANNEL = "com.optimind.vto_glasses/ar_channel"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        // Register PlatformView for embedded AR camera
        flutterEngine.platformViewsController.registry.registerViewFactory(
            "augmented_faces_view",
            AugmentedFacesViewFactory(this)
        )

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "startAR" -> {
                        val objPath: String? = call.argument("objPath")
                        val texPath: String? = call.argument("texPath")

                        val intent = Intent(this, AugmentedFacesActivity::class.java)
                        intent.putExtra("OBJ_PATH", objPath)
                        intent.putExtra("TEX_PATH", texPath)

                        startActivity(intent)
                        result.success("AR activity started")
                    }
                    "initARInView" -> {
                        val objPath: String? = call.argument("objPath")
                        val texPath: String? = call.argument("texPath")
                        val scale: Double? = call.argument("scale")
                        if (objPath != null && texPath != null) {
                            AugmentedFacesPlatformView.requestInit(objPath, texPath, scale?.toFloat())
                            result.success("OK")
                        } else {
                            result.error("BAD_ARGS", "objPath/texPath required", null)
                        }
                    }
                    "changeGlasses" -> {
                        val objPath: String? = call.argument("objPath")
                        val texPath: String? = call.argument("texPath")
                        val scale: Double? = call.argument("scale")
                        if (objPath == null || texPath == null) {
                            result.error("BAD_ARGS", "objPath/texPath required", null)
                        } else {
                            // Try platform view first, fallback to Activity
                            val okView = AugmentedFacesPlatformView.requestChangeGlasses(objPath, texPath, scale?.toFloat())
                            if (okView) {
                                result.success("OK")
                            } else {
                                val okAct = AugmentedFacesActivity.requestChangeGlasses(objPath, texPath)
                                if (okAct) result.success("OK") else result.error("NO_TARGET", "No AR target available", null)
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }
}
