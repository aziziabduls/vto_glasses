package com.optimind.vto_glasses.common.rendering

import android.content.Context
import android.opengl.GLES20
import android.util.Log
import de.javagl.obj.ObjData
import de.javagl.obj.ObjReader
import de.javagl.obj.ObjUtils
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Renders a 3D OBJ model as an occluder.
 * Can render as depth-only (default) or with visible color for debugging.
 */
class ObjOccluderRenderer(private val objAssetPath: String) {
    companion object {
        private const val TAG = "ObjOccluderRenderer"
        
        // Vertex shader with color support
        private const val VERTEX_SHADER = """
            uniform mat4 u_ModelViewProjection;
            uniform vec4 u_Color;
            attribute vec4 a_Position;
            varying vec4 v_Color;
            
            void main() {
                gl_Position = u_ModelViewProjection * a_Position;
                v_Color = u_Color;
            }
        """
        
        // Fragment shader that can output color
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec4 v_Color;
            
            void main() {
                gl_FragColor = v_Color;
            }
        """
    }
    
    private var program = 0
    private var positionAttribute = 0
    private var modelViewProjectionUniform = 0
    private var colorUniform = 0
    
    private var vertexBuffer: FloatBuffer? = null
    private var indexBuffer: ShortBuffer? = null
    private var vertexCount = 0
    private var indexCount = 0
    
    // Occluder properties
    private var debugMode = false
    private val occluderColor = floatArrayOf(1.0f, 0.0f, 0.0f, 0.5f) // Red semi-transparent for debug
    
    /**
     * Set whether to render occluder visibly (for debugging)
     * @param enabled true to show occluder with color, false for depth-only
     */
    fun setDebugMode(enabled: Boolean) {
        debugMode = enabled
    }
    
    /**
     * Set the color of the occluder when in debug mode
     * @param r Red component (0.0-1.0)
     * @param g Green component (0.0-1.0)
     * @param b Blue component (0.0-1.0)
     * @param a Alpha component (0.0-1.0)
     */
    fun setColor(r: Float, g: Float, b: Float, a: Float) {
        occluderColor[0] = r
        occluderColor[1] = g
        occluderColor[2] = b
        occluderColor[3] = a
    }
    
    /**
     * Allocates and initializes OpenGL resources needed by the occluder renderer.
     * Must be called on the OpenGL thread.
     */
    @Throws(IOException::class)
    fun createOnGlThread(context: Context) {
        // Load and compile shaders
        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertexShader)
        GLES20.glAttachShader(program, fragmentShader)
        GLES20.glLinkProgram(program)
        GLES20.glUseProgram(program)
        
        checkGLError("Program creation")
        
        // Get shader attribute and uniform locations
        positionAttribute = GLES20.glGetAttribLocation(program, "a_Position")
        modelViewProjectionUniform = GLES20.glGetUniformLocation(program, "u_ModelViewProjection")
        colorUniform = GLES20.glGetUniformLocation(program, "u_Color")
        
        checkGLError("Program parameters")
        
        // Load OBJ file
        loadObjModel(context)
    }
    
    /**
     * Loads the OBJ model from assets and prepares vertex/index buffers
     */
    private fun loadObjModel(context: Context) {
        try {
            context.assets.open(objAssetPath).use { inputStream ->
                // Read and process OBJ file
                var obj = ObjReader.read(inputStream)
                
                // Convert to renderable format (triangulate if needed)
                obj = ObjUtils.convertToRenderable(obj)
                
                // Get vertex positions
                val objVertices = ObjData.getVertices(obj)
                val objIndices = ObjData.getFaceVertexIndices(obj)
                
                vertexCount = objVertices.limit() / 3
                indexCount = objIndices.limit()
                
                Log.d(TAG, "Loaded OBJ: $vertexCount vertices, $indexCount indices")
                
                // Create vertex buffer (positions only)
                vertexBuffer = ByteBuffer
                    .allocateDirect(objVertices.limit() * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .apply {
                        put(objVertices)
                        position(0)
                    }
                
                // Create index buffer
                indexBuffer = ByteBuffer
                    .allocateDirect(objIndices.limit() * 2)
                    .order(ByteOrder.nativeOrder())
                    .asShortBuffer()
                    .apply {
                        // Convert int indices to short
                        val shortIndices = ShortArray(objIndices.limit()) { i ->
                            objIndices.get(i).toShort()
                        }
                        put(shortIndices)
                        position(0)
                    }
                
                checkGLError("OBJ buffer creation")
            }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to load OBJ file: $objAssetPath", e)
            throw e
        }
    }
    
    /**
     * Draws the occluder mesh.
     * In normal mode: renders depth-only (no color output)
     * In debug mode: renders with visible color
     * 
     * @param modelViewProjection the combined MVP matrix
     */
    fun draw(modelViewProjection: FloatArray) {
        if (vertexBuffer == null || indexBuffer == null) {
            Log.w(TAG, "Buffers not initialized, skipping draw")
            return
        }
        
        GLES20.glUseProgram(program)
        
        // Enable depth testing and writing
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LESS)
        GLES20.glDepthMask(true)
        
        if (debugMode) {
            // DEBUG MODE: Render with color
            GLES20.glColorMask(true, true, true, true)
            
            // Enable blending for semi-transparent debug view
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            
            // Set debug color
            GLES20.glUniform4fv(colorUniform, 1, occluderColor, 0)
        } else {
            // NORMAL MODE: Depth-only (no color output)
            GLES20.glColorMask(false, false, false, false)
            
            // Set transparent color (won't be visible anyway)
            GLES20.glUniform4f(colorUniform, 0.0f, 0.0f, 0.0f, 0.0f)
        }
        
        // Enable back-face culling
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        
        // Set MVP matrix
        GLES20.glUniformMatrix4fv(modelViewProjectionUniform, 1, false, modelViewProjection, 0)
        
        // Bind vertex positions
        GLES20.glEnableVertexAttribArray(positionAttribute)
        vertexBuffer?.position(0)
        GLES20.glVertexAttribPointer(
            positionAttribute,
            3, // xyz
            GLES20.GL_FLOAT,
            false,
            0,
            vertexBuffer
        )
        
        // Draw the mesh
        indexBuffer?.position(0)
        GLES20.glDrawElements(
            GLES20.GL_TRIANGLES,
            indexCount,
            GLES20.GL_UNSIGNED_SHORT,
            indexBuffer
        )
        
        // Restore states
        if (debugMode) {
            GLES20.glDisable(GLES20.GL_BLEND)
        } else {
            GLES20.glColorMask(true, true, true, true)
        }
        
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisableVertexAttribArray(positionAttribute)
        
        checkGLError("ObjOccluder draw")
    }
    
    /**
     * Compiles a shader from source code
     */
    private fun loadShader(type: Int, shaderCode: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, shaderCode)
        GLES20.glCompileShader(shader)
        
        // Check compilation status
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val info = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Shader compilation failed: $info")
        }
        
        return shader
    }
    
    /**
     * Checks for OpenGL errors and logs them
     */
    private fun checkGLError(label: String) {
        var error: Int
        while (GLES20.glGetError().also { error = it } != GLES20.GL_NO_ERROR) {
            Log.e(TAG, "$label: glError $error")
            throw RuntimeException("$label: glError $error")
        }
    }
}