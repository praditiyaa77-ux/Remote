package id.nexus.shared

/** Konstanta yang dipakai bersama oleh Controller dan Client. */
object NexusInfo {
    const val APP_NAME = "NEXUS Remote"
    const val PROTOCOL_VERSION = 1
}

enum class DeviceRole { CONTROLLER, CLIENT }
