package com.varlanv.koop.host

enum class HostOs {
    LINUX,
    MAC,
    WINDOWS,
    ;

    companion object {
        private val detected: HostOs? = detect()

        val current: HostOs
            get() = detected ?: throw UnsupportedOperationException("OS `${osName()}` is not supported by koop")

        fun isSupported(): Boolean = detected != null

        fun osName(): String = System.getProperty("os.name")

        private fun detect(): HostOs? {
            val name = osName().lowercase()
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
