package com.shilapi.xcertplay.xpeng

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Runs under app_process with shell identity (the same privilege CarLog's VHAL probe used) and
 * answers one sample per stdin line: `TS:<0|1> G:<gear>` then `done`. The vendor properties are
 * gated behind CAR_VENDOR_EXTENSION (signature|privileged), which an ordinary app cannot hold but
 * the shell can. Ids from the verified 2026-10-19 watch session (g9-carlog Props.java): the left
 * stalk, the hazard switch, and gear (1 D, 2 N, 3 R, 4 P).
 *
 * Only the LEFT signal counts: the map window sits over the left card rectangle, so only the left
 * camera can cover it. Hazards light the left lamp too, so they stay in the trigger.
 */
object XpengVehicleStateTool {
    private const val TURN_L_SW = 0x21401DEE
    private const val HAZARD_ON = 0x21401DF5
    private const val GEAR = 0x2140123C

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size != 1 || args[0] != "--stdin") return
        val reader = BufferedReader(InputStreamReader(System.`in`))
        while (true) {
            if (reader.readLine() == null) return
            val blinker = readInt(TURN_L_SW) > 0 || readInt(HAZARD_ON) > 0
            println("TS:" + (if (blinker) 1 else 0) + " G:" + readInt(GEAR))
            println("done")
            System.out.flush()
        }
    }

    /** Reflection over ServiceManager -> ICar -> ICarProperty, as the research VHAL probe used. */
    private fun readInt(id: Int): Int = runCatching {
        val raw = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "car_service")
        val car = Class.forName("android.car.ICar\$Stub")
            .getMethod("asInterface", android.os.IBinder::class.java).invoke(null, raw)
        val prop = Class.forName("android.car.ICar")
            .getMethod("getCarService", String::class.java).invoke(car, "property")
        val service = Class.forName("android.car.hardware.property.ICarProperty\$Stub")
            .getMethod("asInterface", android.os.IBinder::class.java).invoke(null, prop)
        val value = Class.forName("android.car.hardware.property.ICarProperty")
            .getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .invoke(service, id, 0)
        if (value == null) return 0
        val status = value.javaClass.getMethod("getStatus").invoke(value) as Int
        if (status != 0) return 0
        (value.javaClass.getMethod("getValue").invoke(value) as Number).toInt()
    }.getOrDefault(0)
}
