package com.optimind.vto_glasses.common.rendering

import android.opengl.GLES20
import android.util.Log
import com.google.ar.core.AugmentedFace
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Minimal face-mesh occluder. Draws the ARCore face mesh depth-only to occlude objects behind it.
 */
class FaceMeshOccluderRenderer {
    private var program = 0
    private var positionAttribute = 0
    private var mvpUniform = 0

    private var vertexBuffer: FloatBuffer? = null
    private var indexBuffer: ShortBuffer? = null
    private var indexCount: Int = 0

    private val vertexShader = """
        attribute vec3 a_Position;
        uniform mat4 u_MVP;
        void main() {
          gl_Position = u_MVP * vec4(a_Position, 1.0);
        }
    """

    private val fragmentShader = """
        precision mediump float;
        void main() {
          // No color output; we'll disable color writes in the pipeline
        }
    """

    private var polygonOffsetFactor: Float = 0.0f
    private var polygonOffsetUnits: Float = 0.0f

    fun setDepthOffset(factor: Float, units: Float) {
        polygonOffsetFactor = factor
        polygonOffsetUnits = units
    }

    fun createOnGlThread() {
        val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexShader)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e("Occluder", "Could not link program: " + GLES20.glGetProgramInfoLog(program))
            GLES20.glDeleteProgram(program)
            program = 0
            return
        }
        positionAttribute = GLES20.glGetAttribLocation(program, "a_Position")
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MVP")
    }

    fun updateMeshFromFace(face: AugmentedFace) {
        val vertices = face.meshVertices
        val indices = face.meshTriangleIndices

        if (vertexBuffer == null || vertexBuffer!!.capacity() / 3 != vertices.limit() / 3) {
            vertexBuffer = ByteBuffer.allocateDirect(vertices.limit() * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }
        vertexBuffer!!.rewind()
        vertexBuffer!!.put(vertices)
        vertexBuffer!!.position(0)

        if (indexBuffer == null || indexBuffer!!.capacity() != indices.limit()) {
            indexBuffer = ByteBuffer.allocateDirect(indices.limit() * 2)
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
        }
        indexBuffer!!.rewind()
        indexBuffer!!.put(indices)
        indexBuffer!!.position(0)
        indexCount = indices.limit()
    }

    fun draw(mvpMatrix: FloatArray) {
        val vb = vertexBuffer ?: return
        val ib = indexBuffer ?: return
        if (program == 0 || indexCount == 0) return

        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(positionAttribute)
        GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, 3 * 4, vb)
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvpMatrix, 0)

        // Depth-only: disable color writes and push depth slightly back
        GLES20.glColorMask(false, false, false, false)
        // Ensure depth writes enabled
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        // Push occluder a bit farther to avoid cutting front of glasses (nose bridge)
        GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL)
        GLES20.glPolygonOffset(polygonOffsetFactor, polygonOffsetUnits)

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, ib)

        // Restore color writes
        GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL)
        GLES20.glColorMask(true, true, true, true)
        GLES20.glDisableVertexAttribArray(positionAttribute)
        GLES20.glUseProgram(0)
    }

    private fun loadShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("Occluder", "Could not compile shader: " + GLES20.glGetShaderInfoLog(shader))
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}


