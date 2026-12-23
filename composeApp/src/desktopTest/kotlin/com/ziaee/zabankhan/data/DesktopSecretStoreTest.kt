package com.ziaee.zabankhan.data

import com.github.javakeyring.BackendNotSupportedException
import java.nio.file.Files
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class DesktopSecretStoreTest {
    @Test fun persistsAndRemovesSecretsWithOwnerOnlyPermissions() {
        val directory = Files.createTempDirectory("zabankhan-secrets-")
        try {
            val store = desktopSecretStore(directory) { throw BackendNotSupportedException("No keyring") }
            assertNull(store.get("absent"))
            store.set("account", "token\nفارسی")
            store.set("empty", "")
            val reopened = desktopSecretStore(directory) { error("Existing fallback must be reused") }
            assertEquals("token\nفارسی", reopened.get("account"))
            assertEquals("", reopened.get("empty"))
            val file = directory.resolve("desktop-secrets.properties")
            if (Files.getFileAttributeView(file, PosixFileAttributeView::class.java) != null) {
                assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(file))
            } else {
                val acl = assertNotNull(Files.getFileAttributeView(file, AclFileAttributeView::class.java))
                assertEquals(setOf(acl.owner), acl.acl.map { it.principal() }.toSet())
            }
            reopened.remove("account")
            reopened.remove("missing")
            assertNull(reopened.get("account"))
            assertEquals("", reopened.get("empty"))
        } finally { directory.toFile().deleteRecursively() }
    }
}
