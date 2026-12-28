package com.momo.assistant.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class MomoTerminalEngineTest {

    @Test
    fun blocksDangerousCommandsAndAllowsSafeOnes() {
        assertTrue(MomoTerminalEngine.isDangerousCommand("rm -rf /"))
        assertTrue(MomoTerminalEngine.isDangerousCommand("su -c id"))
        assertTrue(MomoTerminalEngine.isDangerousCommand("reboot"))
        assertFalse(MomoTerminalEngine.isDangerousCommand("ls -la"))
        assertFalse(MomoTerminalEngine.isDangerousCommand("cat index.html"))
    }

    @Test
    fun enforcesWorkspaceSandboxForCdAndFileWrites() {
        val root = Files.createTempDirectory("momo_term_test").toFile()
        try {
            val sub = MomoTerminalEngine.writeWorkspaceFile(root, "web/index.html", "<h1>MOMO</h1>")
                .getOrThrow()
            assertTrue(sub.exists())
            assertEquals("web/index.html", sub.relativeTo(root).path)

            val allowedDir = MomoTerminalEngine.resolveSafeCdTarget(root, root, "web")
            assertEquals(sub.parentFile.canonicalFile, allowedDir)
            assertEquals("~/momo_workspace/web", MomoTerminalEngine.formatRelativeCwd(root, allowedDir!!))

            val escapedDir = MomoTerminalEngine.resolveSafeCdTarget(root, root, "../..")
            assertNull(escapedDir)
        } finally {
            root.deleteRecursively()
        }
    }
}
