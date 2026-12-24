package com.madhesh.watchlink.phone

import android.annotation.SuppressLint
import android.content.*
import android.graphics.*
import android.hardware.camera2.*
import android.media.ImageReader
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.util.Size
import android.view.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * The phone's camera, for photos taken from the watch. Works only while its page is open.
 * Everything runs on the main thread, except that photos are written on a thread of their own.
 */
@Suppress("DEPRECATION")
class Shooter(private val context: Context, private val said: (problem: String?, saved: Uri?) -> Unit) {
    private val service = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val writer = HandlerThread("photos").apply { start() }
    private val writing = Handler(writer.looper)
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var view: Surface? = null
    private var texture: SurfaceTexture? = null
    private var closed = false
    private var shooting = false
    private var tilt = 0
    var front = false; private set

    private val turned = object : OrientationEventListener(context) {
        override fun onOrientationChanged(degrees: Int) { if (degrees != ORIENTATION_UNKNOWN) tilt = (degrees + 45) / 90 * 90 % 360 }
    }

    private fun find(wantFront: Boolean) = service.cameraIdList.firstOrNull {
        service.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == if (wantFront) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
    }
    fun hasBoth() = try { find(true) != null && find(false) != null } catch (_: CameraAccessException) { false }

    /** The largest 4:3 size, which is the whole sensor on nearly every phone. */
    private fun largest(all: Array<Size>, most: Int) = all.filter { it.width <= most && it.width * 3 == it.height * 4 }.maxByOrNull { it.width } ?: all.filter { it.width <= most }.maxByOrNull { it.width.toLong() * it.height } ?: all.first()

    @SuppressLint("MissingPermission") // The page asks first.
    fun open(on: SurfaceTexture, wantFront: Boolean = front) {
        close(); closed = false; texture = on; front = wantFront
        try {
            val id = find(front) ?: service.cameraIdList.firstOrNull() ?: return said("This phone has no camera.", null)
            val sizes = service.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
            val preview = largest(sizes.getOutputSizes(SurfaceTexture::class.java), 1920)
            val photo = largest(sizes.getOutputSizes(ImageFormat.JPEG), 5000)
            on.setDefaultBufferSize(preview.width, preview.height)
            val r = ImageReader.newInstance(photo.width, photo.height, ImageFormat.JPEG, 2)
            r.setOnImageAvailableListener({ from ->
                val bytes = try { from.acquireNextImage()?.use { val b = it.planes[0].buffer; ByteArray(b.remaining()).also(b::get) } } catch (_: IllegalStateException) { null }
                if (bytes != null) save(bytes)
            }, writing)
            reader = r
            val screen = Surface(on); view = screen
            turned.enable()
            service.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) { if (closed || reader !== r) return d.close(); camera = d; begin(d, screen, r) }
                override fun onDisconnected(d: CameraDevice) { d.close(); if (camera === d) { camera = null; said("Another app took the camera. Open this page again.", null) } }
                override fun onError(d: CameraDevice, code: Int) { d.close(); if (camera === d || camera == null) { camera = null; said("The camera could not be opened.", null) } }
            }, main)
        } catch (_: CameraAccessException) { said("The camera could not be opened.", null) } catch (_: SecurityException) { said("Watch Link may not use the camera.", null) }
    }

    private fun begin(d: CameraDevice, screen: Surface, r: ImageReader) = try {
        d.createCaptureSession(listOf(screen, r.surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) {
                if (camera !== d) return
                session = s
                try { s.setRepeatingRequest(d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(screen); focus(this) }.build(), null, main) }
                catch (_: CameraAccessException) { said("The camera could not be opened.", null) } catch (_: IllegalStateException) { }
            }
            override fun onConfigureFailed(s: CameraCaptureSession) = said("The camera could not be opened.", null)
        }, main)
    } catch (_: CameraAccessException) { said("The camera could not be opened.", null) }

    private fun focus(r: CaptureRequest.Builder) = r.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)

    /** False when the camera is not ready or still busy with the last photo. */
    fun shoot(): Boolean {
        val d = camera ?: return false
        val s = session ?: return false
        val r = reader ?: return false
        if (shooting) return false
        return try {
            val sensor = service.getCameraCharacteristics(d.id).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            s.capture(d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(r.surface); focus(this)
                set(CaptureRequest.JPEG_ORIENTATION, if (front) (sensor - tilt + 360) % 360 else (sensor + tilt) % 360)
                set(CaptureRequest.JPEG_QUALITY, 95)
            }.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(s: CameraCaptureSession, q: CaptureRequest, t: TotalCaptureResult) { shooting = false }
                override fun onCaptureFailed(s: CameraCaptureSession, q: CaptureRequest, f: CaptureFailure) { shooting = false; said("The photo did not work. Try again.", null) }
            }, main)
            shooting = true
            true
        } catch (_: CameraAccessException) { false } catch (_: IllegalStateException) { false }
    }

    private fun save(photo: ByteArray) {
        val all = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = "Watch_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date()) + ".jpg"
        val row = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Watch Link"); put(MediaStore.Images.Media.IS_PENDING, 1) }
        }
        var at: Uri? = null
        val fine = try {
            at = context.contentResolver.insert(all, row)
            context.contentResolver.openOutputStream(at!!)!!.use { it.write(photo) }
            if (Build.VERSION.SDK_INT >= 29) context.contentResolver.update(at, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (_: Exception) { at?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) { } }; false }
        main.post { if (fine) said(null, at) else said("The photo could not be saved. Is the phone's storage full?", null) }
    }

    fun flip() { texture?.let { open(it, !front) } }

    fun close() {
        closed = true; shooting = false
        turned.disable()
        session = null
        camera?.close(); camera = null
        reader?.close(); reader = null
        view?.release(); view = null
    }

    /** After this the camera cannot be used again. A photo that is being written is finished first. */
    fun end() { close(); writer.quitSafely() }
}
