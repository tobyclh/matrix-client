/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.paths

import java.io.File

data class SessionPaths(
    val fileDirectory: File,
    val cacheDirectory: File,
) {
    val snapshotDirectory get() = File(cacheDirectory, "conversation-snapshots-v1")

    fun clearSnapshots() = synchronized(snapshotLock) {
        snapshotDirectory.deleteRecursively()
        File(fileDirectory, "snapshot.key").delete()
        runCatching {
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                .deleteEntry("matrix.snapshot." + fileDirectory.name)
        }
        Unit
    }

    companion object {
        val snapshotLock = Any()
    }

    fun deleteRecursively() {
        clearSnapshots()
        fileDirectory.deleteRecursively()
        cacheDirectory.deleteRecursively()
    }
}
