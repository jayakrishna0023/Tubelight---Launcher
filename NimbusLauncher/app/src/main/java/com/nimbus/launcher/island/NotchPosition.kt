package com.nimbus.launcher.island

/** Keep the camera as the anchor while allowing wide content to grow inward. */
internal fun notchStart(left: Int, right: Int, anchor: Int, width: Int, margin: Int): Int {
    val room = (right - left - width).coerceAtLeast(0)
    val edge = minOf(margin, room / 2)
    return (anchor - width / 2).coerceIn(left + edge, left + room - edge)
}

// RMX3395 reports a padded rectangle from the screen edge. The lens spans x=69..141.
internal fun cameraCenter(model: String, width: Int, left: Int, right: Int, bottom: Int): Int =
    if (model == "RMX3395" && width == 1080 && left == 0 && right == 150 && bottom == 115) 105
    else (left + right) / 2