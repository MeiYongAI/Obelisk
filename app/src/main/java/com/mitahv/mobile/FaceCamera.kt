package com.mitahv.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Accepts the first confident single-face result from the active capture session.
 * @param score Int? confidence, null when no face or several faces are present.
 * @return Boolean indicating an immediate match. Callers: FaceCheck.onCaptureCompleted, FacePresenceTest.
 */
internal fun hasConfidentFace(score: Int?): Boolean = score != null && score in 50..100

internal class FaceCamera(val manager: CameraManager, val id: String, val mode: Int, val size: Size)

/** Selects face detection without requesting tracking when SIMPLE is available.
 * @param modes IntArray? of advertised Camera2 modes. @param maxFaces Int? maximum detectable faces.
 * @return Int? supported mode, or null when detection is unavailable. Callers: findFaceCamera, FacePresenceTest.
 */
internal fun faceMode(modes: IntArray?, maxFaces: Int?): Int? = when {
    modes == null || maxFaces == null || maxFaces <= 0 -> null
    CameraMetadata.STATISTICS_FACE_DETECT_MODE_SIMPLE in modes -> CameraMetadata.STATISTICS_FACE_DETECT_MODE_SIMPLE
    CameraMetadata.STATISTICS_FACE_DETECT_MODE_FULL in modes -> CameraMetadata.STATISTICS_FACE_DETECT_MODE_FULL
    else -> null
}

/** Reads front-camera capabilities off the UI thread without opening the device.
 * @param context Context providing the camera service.
 * @return FaceCamera? usable low-resolution configuration. Callers: FacePresenceSetting, detectPresence.
 */
internal suspend fun findFaceCamera(context: Context): FaceCamera? = withContext(Dispatchers.IO) {
    val manager = context.getSystemService(CameraManager::class.java) ?: return@withContext null
    cameraAccess {
        manager.cameraIdList.firstNotNullOfOrNull { id ->
            val info = manager.getCameraCharacteristics(id)
            if (info[CameraCharacteristics.LENS_FACING] != CameraMetadata.LENS_FACING_FRONT) return@firstNotNullOfOrNull null
            val mode = faceMode(info[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES],
                info[CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT]) ?: return@firstNotNullOfOrNull null
            val size = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
                ?.getOutputSizes(ImageFormat.YUV_420_888)?.minByOrNull { it.width * it.height }
                ?: return@firstNotNullOfOrNull null
            FaceCamera(manager, id, mode, size)
        }
    }
}

/** Converts synchronous camera-service failures into a failed check for the caller to report.
 * @param block Synchronous Camera2 operation returning T.
 * @return T? result, or null on loss of permission, device or session. Callers: findFaceCamera, FaceCheck.
 */
private inline fun <T> cameraAccess(block: () -> T): T? = try {
    block()
} catch (e: CameraAccessException) {
    Log.w("FacePresence", "Camera service unavailable", e)
    null
} catch (e: SecurityException) {
    Log.w("FacePresence", "Camera permission unavailable", e)
    null
} catch (e: IllegalArgumentException) {
    Log.w("FacePresence", "Camera or stream configuration unavailable", e)
    null
} catch (e: IllegalStateException) {
    Log.w("FacePresence", "Camera session closed", e)
    null
}

/** Runs one authorized round check. Device callbacks and cancellation share the main looper.
 * @param context Context with CAMERA permission checked by the battle observer.
 * @return Boolean indicating a confirmed face; false reports camera failure. Callers: ObserveFacePresence.
 */
internal suspend fun detectPresence(context: Context): Boolean = withContext(Dispatchers.Main.immediate) {
    val camera = findFaceCamera(context) ?: return@withContext false
    FaceCheck(camera).awaitPresence()
}

private class FaceCheck(private val camera: FaceCamera) : CameraCaptureSession.CaptureCallback() {
    private val handler = Handler(Looper.getMainLooper())
    private val result = CompletableDeferred<Boolean>()
    private val reader = ImageReader.newInstance(camera.size.width, camera.size.height, ImageFormat.YUV_420_888, 2)
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null

    /** Owns the stream until confirmation, failure or cancellation, including during asynchronous setup.
     * No parameters. @return Boolean indicating successful detection. Callers: detectPresence.
     */
    @SuppressLint("MissingPermission") // ObserveFacePresence checks before each round; revocation fails the check.
    suspend fun awaitPresence(): Boolean {
        try {
            // Camera2 requires an output surface. Release buffers immediately without reading pixels.
            reader.setOnImageAvailableListener({ if (result.isActive) it.acquireLatestImage()?.close() }, handler)
            cameraAccess { camera.manager.openCamera(camera.id, deviceCallback, handler) } ?: return false
            return result.await()
        } finally {
            result.cancel()
            reader.setOnImageAvailableListener(null, null)
            session?.close()
            device?.close()
            reader.close()
        }
    }

    private val deviceCallback = object : CameraDevice.StateCallback() {
        /** Configures the single output, closing a late device instead of reactivating a cancelled check.
         * @param camera Opened CameraDevice. @return Unit. Callers: CameraManager.
         */
        @Suppress("DEPRECATION") // Handler-based session creation also supports Android 8.
        override fun onOpened(camera: CameraDevice) {
            if (!result.isActive) return camera.close()
            device = camera
            cameraAccess { camera.createCaptureSession(listOf(reader.surface), sessionCallback, handler) }
                ?: result.complete(false)
        }

        /** Ends detection when the camera is lost. @param camera Disconnected CameraDevice.
         * @return Unit. Callers: CameraManager.
         */
        override fun onDisconnected(camera: CameraDevice) {
            camera.close()
            result.complete(false)
        }

        /** Releases a failed camera and rejects the round. @param camera Failed CameraDevice.
         * @param error Int Camera2 error code. @return Unit. Callers: CameraManager.
         */
        override fun onError(camera: CameraDevice, error: Int) {
            Log.w("FacePresence", "Front camera error: $error")
            camera.close()
            result.complete(false)
        }
    }

    private val sessionCallback = object : CameraCaptureSession.StateCallback() {
        /** Requests system face metadata for this round only. @param session Configured CameraCaptureSession.
         * @return Unit. Callers: CameraDevice.
         */
        override fun onConfigured(session: CameraCaptureSession) {
            if (!result.isActive) return session.close()
            this@FaceCheck.session = session
            cameraAccess {
                val request = session.device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(reader.surface)
                    set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, camera.mode)
                }.build()
                session.setRepeatingRequest(request, this@FaceCheck, handler)
            } ?: result.complete(false)
        }

        /** Rejects an unsupported stream. @param session Failed CameraCaptureSession.
         * @return Unit. Callers: CameraDevice.
         */
        override fun onConfigureFailed(session: CameraCaptureSession) {
            result.complete(false)
        }
    }

    /** Checks detection metadata from the current session, never pixels or face identity.
     * @param session Source CameraCaptureSession. @param request Completed CaptureRequest.
     * @param result TotalCaptureResult with face metadata. @return Unit. Callers: CameraCaptureSession.
     */
    override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
        if (!this.result.isActive || session !== this.session) return
        val score = result[CaptureResult.STATISTICS_FACES]?.singleOrNull()?.score
        if (hasConfidentFace(score)) this.result.complete(true)
    }
}
