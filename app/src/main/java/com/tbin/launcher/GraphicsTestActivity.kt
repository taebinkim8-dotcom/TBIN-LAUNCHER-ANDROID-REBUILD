package com.tbin.launcher

import android.app.Activity
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.view.Gravity
import android.view.WindowManager
import android.graphics.Typeface
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Device-only GLES3 surface and input smoke test. This is not the Minecraft GLFW renderer. */
class GraphicsTestActivity : Activity(), GLSurfaceView.Renderer {
    private lateinit var glSurface: GLSurfaceView
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.rgb(18, 4, 8)
        glSurface = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause = true
            setRenderer(this@GraphicsTestActivity)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
            setOnTouchListener { _, event ->
                statusView.text = "GLES3 surface active\nTouch: action=${event.actionMasked} x=${event.x.toInt()} y=${event.y.toInt()}\nThis is a renderer smoke test, not Minecraft."
                true
            }
        }
        statusView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setPadding(18, 16, 18, 16)
            setBackgroundColor(0xCC16070B.toInt())
            text = "Initializing OpenGL ES 3…\nTouch the screen or connect a keyboard/mouse."
        }
        val root = FrameLayout(this)
        root.addView(glSurface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(statusView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
        setContentView(root)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val version = GLES30.glGetString(GLES30.GL_VERSION) ?: "unknown"
        val renderer = GLES30.glGetString(GLES30.GL_RENDERER) ?: "unknown"
        val vendor = GLES30.glGetString(GLES30.GL_VENDOR) ?: "unknown"
        runOnUiThread { statusView.text = "OpenGL ES surface: READY\n$version\nGPU: $renderer\nVendor: $vendor\nInput: tap, keyboard or mouse\nMinecraft GLFW bridge: NOT CONNECTED" }
        GLES30.glClearColor(0.055f, 0.008f, 0.018f, 1f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)
        statusView.text = "OpenGL ES surface: READY\nKeyboard event received\nKey code: $keyCode\nMinecraft input bridge: NOT CONNECTED"
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            statusView.text = "OpenGL ES surface: READY\nMouse event received\nX=${event.x.toInt()} Y=${event.y.toInt()}\nMinecraft input bridge: NOT CONNECTED"
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onPause() {
        glSurface.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::glSurface.isInitialized) glSurface.onResume()
    }
}
