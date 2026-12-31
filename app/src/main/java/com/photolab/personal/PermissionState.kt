package com.photolab.personal

enum class PhotoScope { FULL, PARTIAL, DENIED }
object PermissionPolicy {
 fun resolve(sdk: Int, legacy: Boolean, images: Boolean, selected: Boolean): PhotoScope = when {
  sdk >= 33 && images -> PhotoScope.FULL
  sdk >= 34 && selected -> PhotoScope.PARTIAL
  sdk < 33 && legacy -> PhotoScope.FULL
  else -> PhotoScope.DENIED
 }
 // Video access is independent from photos: API 33+ needs READ_MEDIA_VIDEO, older versions use legacy READ_EXTERNAL_STORAGE.
 // Denying it never blocks photo analysis.
 fun videoResolve(sdk: Int, legacy: Boolean, video: Boolean): Boolean = if (sdk >= 33) video else legacy
}
