package com.forgeandfable.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FileProviderSharingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val authority = "${context.packageName}.fileprovider"
    private val fixtureDirectory = "fileprovider-test-${UUID.randomUUID()}"
    private val fixtureDirectories = mutableSetOf<File>()
    private val symlinks = mutableSetOf<File>()

    @After
    fun removeFixtures() {
        symlinks.forEach { Files.deleteIfExists(it.toPath()) }
        fixtureDirectories.forEach { it.deleteRecursively() }
    }

    @Test
    fun providerIsNotExportedButSupportsUriGrants() {
        val provider = checkNotNull(context.packageManager.resolveContentProvider(authority, 0))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
    }

    @Test
    fun importedAndDownloadedFilesResolveWithNamesAndContentsIntact() {
        val roots = listOf(
            ManagedStorageRoots.imports(context.filesDir),
            ManagedStorageRoots.downloads(context.filesDir),
        )
        roots.forEach { root ->
            val book = fixture(root, "A book \u2013 ${root.name}.pdf")
            val uri = shareUri(book)
            assertEquals(ContentResolver.SCHEME_CONTENT, uri.scheme)
            assertEquals(authority, uri.authority)
            assertEquals("application/pdf", context.contentResolver.getType(uri))

            val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            checkNotNull(context.contentResolver.query(uri, columns, null, null, null)).use { metadata ->
                assertTrue(metadata.moveToFirst())
                assertEquals(book.name, metadata.getString(0))
                assertEquals(book.length(), metadata.getLong(1))
            }
            val content = checkNotNull(context.contentResolver.openInputStream(uri))
                .bufferedReader().use { it.readText() }
            assertEquals(book.readText(), content)
        }
    }

    @Test
    fun artworkSnapshotsAndCacheCannotBeShared() {
        val privateRoots = listOf(
            ManagedStorageRoots.artwork(context.filesDir),
            File(context.filesDir, "library-snapshot"),
            context.filesDir,
            context.cacheDir,
        )
        privateRoots.forEach { root ->
            val file = fixture(root, "private.pdf")
            assertThrows(file.path, IllegalArgumentException::class.java) { shareUri(file) }
        }
    }

    @Test
    fun pathTraversalOutsideManagedRootsIsRejected() {
        fixture(ManagedStorageRoots.artwork(context.filesDir), "private.pdf")
        listOf(
            ManagedStorageRoots.imports(context.filesDir),
            ManagedStorageRoots.downloads(context.filesDir),
        ).forEach { root ->
            val escape = File(root, "../artwork/$fixtureDirectory/private.pdf")
            assertThrows(escape.path, IllegalArgumentException::class.java) { shareUri(escape) }
        }
    }

    @Test
    fun symlinkEscapeOutsideManagedRootsIsRejected() {
        val artwork = ManagedStorageRoots.artwork(context.filesDir)
        val privateFile = fixture(artwork, "private.pdf")
        listOf(
            ManagedStorageRoots.imports(context.filesDir),
            ManagedStorageRoots.downloads(context.filesDir),
        ).forEach { root ->
            check(root.isDirectory || root.mkdirs())
            val link = File(root, "escape-$fixtureDirectory")
            createSymlinkOrSkip(link, artwork)
            symlinks += link
            val escaped = File(link, "${fixtureDirectory}/private.pdf")
            assertTrue("Expected fixture through symlink at ${escaped.path}", escaped.isFile)
            assertEquals(privateFile.canonicalPath, escaped.canonicalPath)
            assertThrows(escaped.path, IllegalArgumentException::class.java) { shareUri(escaped) }
        }
    }

    // 34+: executeShellCommandRwe exists from API 31, but the cross-UID content read probe is only verified on API 34+.
    @Test
    @SdkSuppress(minSdkVersion = 34)
    fun externalUidCanReadOnlyTheGrantedUriUntilRevoked() {
        val imports = ManagedStorageRoots.imports(context.filesDir)
        val book = fixture(imports, "shared.pdf")
        val uri = shareUri(book)
        val unsharedUri = shareUri(fixture(imports, "unshared.pdf"))
        val shellPackage = "com.android.shell"
        val readFlag = Intent.FLAG_GRANT_READ_URI_PERMISSION

        assertReadDenied(uri)
        context.grantUriPermission(shellPackage, uri, readFlag)
        try {
            val (contents, errors) = shellRead(uri)
            assertEquals("", errors)
            assertEquals(book.readText(), contents)
            assertReadDenied(unsharedUri)
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                context.checkUriPermission(uri, -1, Process.getUidForName("shell"), Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
            )
        } finally {
            context.revokeUriPermission(shellPackage, uri, readFlag)
        }
        assertReadDenied(uri)
    }

    private fun fixture(root: File, name: String): File {
        val directory = File(root, fixtureDirectory)
        fixtureDirectories += directory
        check(directory.isDirectory || directory.mkdirs())
        return File(directory, name).apply { writeText("FileProvider fixture: $name") }
    }

    private fun createSymlinkOrSkip(link: File, target: File) {
        try {
            Files.createSymbolicLink(link.toPath(), target.toPath())
        } catch (error: UnsupportedOperationException) {
            Assume.assumeNoException("Filesystem does not support symbolic links", error)
        } catch (error: IOException) {
            Assume.assumeNoException("Filesystem does not support symbolic links", error)
        }
    }

    private fun shareUri(file: File): Uri = FileProvider.getUriForFile(context, authority, file)

    @androidx.annotation.RequiresApi(34)
    private fun assertReadDenied(uri: Uri) {
        val (contents, errors) = shellRead(uri)
        assertEquals("", contents)
        assertTrue(
            "Expected permission denial for $uri, got: $errors",
            errors.contains("SecurityException") ||
                errors.contains("Permission Denial") ||
                (errors.isNotEmpty() && errors.contains(uri.toString())),
        )
    }

    @androidx.annotation.RequiresApi(34)
    private fun shellRead(uri: Uri): Pair<String, String> {
        val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe("content read --uri $uri")
        stdin.close()
        return readOutput(stdout) to readOutput(stderr)
    }

    private fun readOutput(descriptor: ParcelFileDescriptor): String =
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
}
