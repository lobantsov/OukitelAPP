package dev.oukitelmon.protocol

/** Protocol constants for Quectel/Acceleronix based Oukitel stations (productKey p11wN7 = P2001E Plus). */
object Cmd {
    const val DISCOVERY_PROBE = 28720 // p0
    const val DISCOVERY_REPLY = 28721 // p1
    const val HELLO = 28722 // p2
    const val NONCE = 28723 // p3
    const val LOGIN = 28724 // p4
    const val LOGIN_RESULT = 28725 // p5
    const val WRITE_ACK = 28726 // p6
    const val PING = 28727 // p7
    const val PONG = 28728 // p8
    const val HEARTBEAT = 28729 // p9
    const val READ = 17
    const val WRITE = 19
    const val REPORT = 20
}

object Ports {
    const val DISCOVERY = 6606
    const val CONTROL = 6607
}

/** Known property tags (from the product thing-model). */
object Tag {
    const val BATTERY_PERCENT = 1
    const val REMAINING_MINUTES = 2
    const val CHARGING_MINUTES = 3
    const val INPUT_POWER = 4
    const val OUTPUT_POWER = 5
    const val AC_INFO = 6 // struct: 2 = AC power W, 3 = AC voltage V
    const val USB_INFO = 7 // struct: 2 = QC1 W, 3 = QC2 W
    const val TYPEC_INFO = 8 // struct: 2, 5, 6, 7 = Type-C 1..4 W
    const val DC_INFO = 9 // struct: 2 = car port W, 3 = V, 4 = A
    const val LED_MODE = 10
    const val AC_INPUT_POWER = 11
    const val SOLAR_INPUT_POWER = 12
    const val TEMPERATURE = 14
    const val AC_CHARGE_LIMIT = 20
    const val OUTPUT_FREQUENCY = 27
    const val OUTPUT_VOLTAGE = 28
    const val INVERTER_VERSION = 31
    const val BMS_VERSION = 34
    const val AC_OUTPUT = 43
    const val USB_OUTPUT = 44
    const val DC_OUTPUT = 46
    const val HF_REPORTING = 100

    /** Value for [HF_REPORTING]: LAN + Wi-Fi high-frequency reporting. */
    const val HF_LAN_WIFI = 3

    /** The read list the official app sends on the P2001E Plus. */
    val READ_LIST = intArrayOf(2, 8, 9, 6, 31, 7, 28, 27, 14, 12, 11, 5, 4, 3, 1, 34, 20, 100, 43, 44, 46)
}
