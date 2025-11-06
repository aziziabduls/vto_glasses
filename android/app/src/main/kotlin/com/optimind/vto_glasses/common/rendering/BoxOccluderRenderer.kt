package com.optimind.vto_glasses.common.rendering

import android.opengl.GLES20
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/** Depth-only box occluder. Draw color-masked so it only writes depth. */
class BoxOccluderRenderer {
    private var program = 0
    private var positionAttribute = 0
    private var mvpUniform = 0

    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var indexBuffer: ShortBuffer
    private var indexCount = 0

    private val vertexShader = """
        attribute vec3 a_Position;
        uniform mat4 u_MVP;
        void main(){
          gl_Position = u_MVP * vec4(a_Position, 1.0);
        }
    """

    private val fragmentShader = """
        precision mediump float;
        void main(){ }
    """

    fun createOnGlThread() {
        // Unit cube centered at origin, size 1
        val verts = floatArrayOf(
            -0.5f,-0.5f,-0.5f,  0.5f,-0.5f,-0.5f,  0.5f, 0.5f,-0.5f, -0.5f, 0.5f,-0.5f, // back
            -0.5f,-0.5f, 0.5f,  0.5f,-0.5f, 0.5f,  0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f  // front
        )
        val idx = shortArrayOf(
            0,1,2, 0,2,3, // back
            4,6,5, 4,7,6, // front
            0,4,5, 0,5,1, // bottom
            3,2,6, 3,6,7, // top
            0,3,7, 0,7,4, // left
            1,5,6, 1,6,2  // right
        )

        vertexBuffer = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vertexBuffer.put(verts).position(0)
        indexBuffer = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        indexBuffer.put(idx).position(0)
        indexCount = idx.size

        val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexShader)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val link = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, link, 0)
        if (link[0] == 0) {
            Log.e("BoxOcc", "link fail: " + GLES20.glGetProgramInfoLog(program))
            GLES20.glDeleteProgram(program)
            program = 0
        }
        positionAttribute = GLES20.glGetAttribLocation(program, "a_Position")
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MVP")
    }

    fun draw(mvp: FloatArray) {
        if (program == 0) return
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(positionAttribute)
        GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, 3 * 4, vertexBuffer)
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvp, 0)

        // depth-only
        GLES20.glColorMask(false, false, false, false)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL)
        GLES20.glPolygonOffset(2.0f, 2.0f)

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer)

        GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL)
        GLES20.glColorMask(true, true, true, true)
        GLES20.glDisableVertexAttribArray(positionAttribute)
        GLES20.glUseProgram(0)
    }

    private fun loadShader(type: Int, code: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, code)
        GLES20.glCompileShader(s)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("BoxOcc", "compile fail: " + GLES20.glGetShaderInfoLog(s))
            GLES20.glDeleteShader(s)
            return 0
        }
        return s
    }
}


