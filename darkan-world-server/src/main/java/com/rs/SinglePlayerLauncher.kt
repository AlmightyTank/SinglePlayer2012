package com.rs

import java.net.InetSocketAddress
import java.net.Socket
import java.io.File
import com.rs.game.content.world.npcs.simulatedPlayerAccount
import kotlin.system.exitProcess

/** Starts the local world and matching client in one JVM. */
object SinglePlayerLauncher {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.contains("--smoke-test")) {
            smokeTest()
            return
        }
        System.setProperty("darkan.singlePlayer", "true")
        try {
            // Resolve the client before starting server executors.
            val client = Class.forName("com.rs.Loader", false, javaClass.classLoader)
            val clientMain = client.getMethod("main", Array<String>::class.java)
            Launcher.main(emptyArray())
            System.setProperty("darkan.world.port", Settings.getConfig().worldInfo.port().toString())
            waitForWorld(Settings.getConfig().worldInfo.port())
            Runtime.getRuntime().addShutdownHook(Thread({
                try {
                    Launcher.finishSinglePlayer()
                } catch (error: Throwable) {
                    System.err.println("Final save failed; preserve existing saves and inspect the log.")
                    error.printStackTrace()
                }
            }, "single-player-final-save"))
            clientMain.invoke(null, arrayOf("127.0.0.1"))
        } catch (error: Throwable) {
            System.err.println("Single-player startup failed: ${error.message ?: error.javaClass.simpleName}")
            error.printStackTrace()
            // Do not leave server worker threads running after a failed startup.
            exitProcess(1)
        }
    }

    private fun smokeTest() {
        val javaVersion = try {
            // Runtime.version() is Java 9+ and absent on Android; use reflection.
            val m = Runtime::class.java.getMethod("version")
            val v = m.invoke(null)
            v.javaClass.getMethod("feature").invoke(v) as Int
        } catch (_: Throwable) {
            System.getProperty("java.specification.version")?.substringBefore('.')?.toIntOrNull() ?: 0
        }
        check(javaVersion >= 24) { "Java 24 or newer is required" }
        val cache = File(System.getProperty("darkan.cache.path", "../darkan-cache"))
        check(File(cache, "main_file_cache.dat2").isFile) { "Cache is missing from ${cache.absolutePath}" }
        check(Settings.dataFile("npcs/simulated-players.json").isFile) { "Simulated-player configuration is missing" }
        Class.forName("com.rs.Launcher", false, javaClass.classLoader)
        Class.forName("com.rs.Loader", false, javaClass.classLoader)
        check(simulatedPlayerAccount("Smoke Bot").rights != null) {
            "Simulated players cannot encode private or clan chat"
        }
        println("SMOKE TEST PASSED: Java $javaVersion, cache, world, client, and bot configuration")
    }

    private fun waitForWorld(port: Int) {
        repeat(100) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 100) }
                return
            } catch (_: Exception) {
                Thread.sleep(100)
            }
        }
        error("The local world did not open port $port.")
    }
}
