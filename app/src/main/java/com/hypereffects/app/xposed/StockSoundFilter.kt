package com.hypereffects.app.xposed

/** Recognises the phone's own charging sounds from the file or resource being played. */
object StockSoundFilter {
    private val systemRoots = listOf("/system", "/product", "/vendor", "/odm", "/oem", "/my_", "/mi_ext", "/prism", "/optics", "/apex", "/data/system")
    private val charging = Regex("charg(e|er|ing)|wireless_?connect|power_?(connect|plug|unplug|disconnect)|plug_?(in|out)|usb_?(connect|disconnect)", RegexOption.IGNORE_CASE)

    fun matches(source: String?, keywords: List<String> = emptyList()): Boolean {
        if (source.isNullOrEmpty()) return false
        val path = source.removePrefix("file://")
        if (keywords.any { path.contains(it, ignoreCase = true) }) return true
        // Only files that ship with the phone; a song called "Recharge" must keep its sound.
        val stock = path.startsWith("android.resource://") || path.startsWith("res:") || systemRoots.any { path.startsWith(it) }
        return stock && charging.containsMatchIn(path.substringAfterLast('/'))
    }
}
