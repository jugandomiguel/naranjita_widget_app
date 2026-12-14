package com.miguel.parejawidget

import com.miguel.parejawidget.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class OldApksTest {
    @Test
    fun soloBorraLosDeLaVersionInstaladaOAnteriores() {
        val dir = Files.createTempDirectory("apks").toFile()
        listOf("update-9.apk", "update-20.apk", "update-21.apk", "otro.apk").forEach { dir.resolve(it).writeText("x") }
        Updater.deleteOldApks(dir, 20)
        assertEquals(listOf("otro.apk", "update-21.apk"), dir.list()!!.sorted())
        dir.deleteRecursively()
    }
}
