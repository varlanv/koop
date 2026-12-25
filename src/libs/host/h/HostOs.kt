package com.varlanv.koop.host

/** The operating systems that koop supports. */
enum class HostOs {
    LINUX,
    MAC,
    WINDOWS,
    ;

    companion object {
        val osName: String = System.getProperty("os.name")
        private val detected: HostOs? = detect()
        val isSupported: Boolean = detected != null

        val current: HostOs
            get() = detected ?: throw UnsupportedOperationException("OS `$osName` is not supported by koop")

        private fun detect(): HostOs? {
            val name = osName.lowercase()
            if (name.startsWith("linux")) {
                return LINUX
            }
            if (name.startsWith("mac") || name.startsWith("darwin")) {
                return MAC
            }
            if (name.startsWith("windows")) {
                return WINDOWS
            }
            return null
        }
    }
}
