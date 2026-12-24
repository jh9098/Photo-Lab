package com.photolab.personal

enum class PhotoScope { FULL, PARTIAL, DENIED }
object PermissionPolicy {
 fun resolve(sdk: Int, legacy: Boolean, images: Boolean, selected: Boolean): PhotoScope = when {
  sdk >= 33 && images -> PhotoScope.FULL
  sdk >= 34 && selected -> PhotoScope.PARTIAL
  sdk < 33 && legacy -> PhotoScope.FULL
  else -> PhotoScope.DENIED
 }
}
