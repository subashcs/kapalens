package com.kapalens.app.data

import androidx.exifinterface.media.ExifInterface
import androidx.exifinterface.media.ExifInterface.*
import java.io.File

/**
 * Copies what the camera recorded about a photo. The orientation and thumbnail are never copied: both describe the unedited file.
 * Neither is location: without a permission, Android blanks it before the app gets the photo, and a copy would read as 0, 0.
 */
object CameraDetails {
    private val CAMERA = listOf(
        TAG_DATETIME, TAG_DATETIME_ORIGINAL, TAG_DATETIME_DIGITIZED,
        TAG_OFFSET_TIME, TAG_OFFSET_TIME_ORIGINAL, TAG_OFFSET_TIME_DIGITIZED,
        TAG_SUBSEC_TIME, TAG_SUBSEC_TIME_ORIGINAL, TAG_SUBSEC_TIME_DIGITIZED,
        TAG_MAKE, TAG_MODEL, TAG_LENS_MAKE, TAG_LENS_MODEL, TAG_LENS_SPECIFICATION,
        TAG_EXPOSURE_TIME, TAG_F_NUMBER, TAG_PHOTOGRAPHIC_SENSITIVITY, TAG_SENSITIVITY_TYPE,
        TAG_SHUTTER_SPEED_VALUE, TAG_APERTURE_VALUE, TAG_MAX_APERTURE_VALUE, TAG_BRIGHTNESS_VALUE,
        TAG_EXPOSURE_BIAS_VALUE, TAG_EXPOSURE_PROGRAM, TAG_EXPOSURE_MODE, TAG_METERING_MODE,
        TAG_WHITE_BALANCE, TAG_LIGHT_SOURCE, TAG_FLASH, TAG_FOCAL_LENGTH, TAG_FOCAL_LENGTH_IN_35MM_FILM,
        TAG_DIGITAL_ZOOM_RATIO, TAG_SUBJECT_DISTANCE, TAG_SCENE_CAPTURE_TYPE,
        TAG_ARTIST, TAG_COPYRIGHT,
    )
    fun copy(from: File, to: File, width: Int, height: Int) {
        val old = ExifInterface(from)
        val found = CAMERA.mapNotNull { tag -> old.getAttribute(tag)?.let { tag to it } }
        if (found.isEmpty()) return
        val new = ExifInterface(to)
        found.forEach { (tag, value) -> new.setAttribute(tag, value) }
        new.setAttribute(TAG_ORIENTATION, ORIENTATION_NORMAL.toString())
        for (tag in listOf(TAG_IMAGE_WIDTH, TAG_PIXEL_X_DIMENSION)) new.setAttribute(tag, width.toString())
        for (tag in listOf(TAG_IMAGE_LENGTH, TAG_PIXEL_Y_DIMENSION)) new.setAttribute(tag, height.toString())
        new.saveAttributes()
    }
}
