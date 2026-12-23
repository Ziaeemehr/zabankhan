package com.ziaee.zabankhan.data

import com.github.javakeyring.BackendNotSupportedException
import com.github.javakeyring.Keyring
import com.github.javakeyring.PasswordAccessException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.EnumSet
import java.util.Properties

private const val SECRETS_FILE = "desktop-secrets.properties"
private const val service = "com.ziaee.zabankhan"
private val storeLock = Any()
// shortcut: macOS ties Keychain items to the app signature, and unsigned builds change it every release, so each
// update would block startup with one password prompt per item. Use the Keychain once builds have a Developer ID.
private val desktopSecrets by lazy {
    if (DesktopOs.current == DesktopOs.MAC) FileSecretStore(DesktopDirs.data.resolve(SECRETS_FILE).toPath())
    else desktopSecretStore(DesktopDirs.data.toPath()) { Keyring.create() }
}
actual fun createSecretStore(): SecretStore = desktopSecrets

internal fun desktopSecretStore(directory: Path, openKeyring: () -> Keyring): SecretStore {
    val fallback = directory.resolve(SECRETS_FILE)
    // Once a profile falls back, keep its credentials in one store across restarts.
    if (Files.exists(fallback, NOFOLLOW_LINKS)) return FileSecretStore(fallback)
    val keyring = try { openKeyring() }
    catch (_: BackendNotSupportedException) { return FileSecretStore(fallback) }
    catch (_: LinkageError) { return FileSecretStore(fallback) }
    return object : SecretStore {
        override fun get(name: String): String? = synchronized(storeLock) {
            try { keyring.getPassword(service, name) }
            catch (e: PasswordAccessException) { if (e.isMissing()) null else throw e }
        }
        override fun set(name: String, value: String) = synchronized(storeLock) { keyring.setPassword(service, name, value) }
        override fun remove(name: String) = synchronized(storeLock) {
            try { keyring.deletePassword(service, name) }
            catch (e: PasswordAccessException) { if (!e.isMissing()) throw e }
        }
    }
}

private fun PasswordAccessException.isMissing(): Boolean {
    val text = message.orEmpty().lowercase(java.util.Locale.ROOT)
    return "not found" in text || "no matching" in text || "no such item" in text ||
        text.startsWith("no stored credentials match ") || text.startsWith("no password to delete. no stored credentials match ") ||
        text == "password is not in wallet" || text == "password cannot be deleted, it is not in wallet" ||
        text == "error code 1168" || "-25300" in text
}

internal class FileSecretStore(private val path: Path) : SecretStore {
    override fun get(name: String): String? = synchronized(storeLock) { read().getProperty(name) }
    override fun set(name: String, value: String) = synchronized(storeLock) {
        save(read().apply { setProperty(name, value) })
    }
    override fun remove(name: String) = synchronized(storeLock) {
        val values = read()
        if (values.remove(name) != null) save(values)
    }

    private fun read(): Properties = Properties().also { values ->
        try {
            restrict(path)
            Files.newInputStream(path, NOFOLLOW_LINKS).use { values.load(it) }
        } catch (_: NoSuchFileException) { }
    }

    private fun save(values: Properties) {
        val parent = Files.createDirectories(path.parent)
        val permissions = PosixFilePermissions.fromString("rw-------")
        val temporary = if (Files.getFileAttributeView(parent, PosixFileAttributeView::class.java) != null)
            Files.createTempFile(parent, ".desktop-secrets-", ".tmp", PosixFilePermissions.asFileAttribute(permissions))
        else Files.createTempFile(parent, ".desktop-secrets-", ".tmp")
        try {
            restrict(temporary)
            Files.newOutputStream(temporary).use { values.store(it, null) }
            Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary) }
    }

    private fun restrict(file: Path) {
        check(Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes::class.java, NOFOLLOW_LINKS).isRegularFile) {
            "The credential path must be a regular file."
        }
        val posix = Files.getFileAttributeView(file, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
        if (posix != null) {
            posix.setPermissions(PosixFilePermissions.fromString("rw-------"))
            return
        }
        val acl = checkNotNull(Files.getFileAttributeView(file, AclFileAttributeView::class.java, NOFOLLOW_LINKS)) {
            "The credential file requires POSIX permissions or a Windows ACL."
        }
        acl.acl = listOf(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.owner)
            .setPermissions(EnumSet.allOf(AclEntryPermission::class.java)).build())
    }
}
