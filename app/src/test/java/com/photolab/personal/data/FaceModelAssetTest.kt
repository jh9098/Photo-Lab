package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

// DEV17: CI check that the bundled face embedding model asset is present, unmodified and matches the
// SHA-256 recorded in MODEL_LICENSE.md (Apache-2.0, Intel face-reidentification-retail-0095).
class FaceModelAssetTest {

    private fun modelFile(): File? {
        val candidates = listOf(
            File("src/main/assets", FACE_MODEL_ASSET_PATH),
            File("app/src/main/assets", FACE_MODEL_ASSET_PATH)
        )
        return candidates.firstOrNull { it.isFile }
    }

    @Test fun bundledFaceModelMatchesRecordedSha256AndSize() {
        val file = modelFile()
        assertNotNull("bundled model asset ${FACE_MODEL_ASSET_PATH} not found", file)
        val bytes = file!!.readBytes()
        assertEquals(FACE_MODEL_BYTES, bytes.size)
        val hex = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { b ->
            (b.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
        assertEquals(FACE_MODEL_SHA256, hex)
        assertEquals("0dd1addf3b165e61b1f1a1a957eeeaf1b9ce0c33472d48faa52b92a4fc9a83a0", hex)
        // TFLite flatbuffer files start with the root table offset + "TFL3" file identifier at bytes 4..7.
        assertEquals("TFL3", String(bytes, 4, 4, Charsets.US_ASCII))
    }

    @Test fun modelLicenseDocumentRecordsTheSameHash() {
        val doc = listOf(File("MODEL_LICENSE.md"), File("../MODEL_LICENSE.md")).firstOrNull { it.isFile }
        assertNotNull("MODEL_LICENSE.md not found", doc)
        val text = doc!!.readText(Charsets.UTF_8)
        assertTrue(text.contains(FACE_MODEL_SHA256))
        assertTrue(text.contains("Apache License 2.0"))
        assertTrue(text.contains("face-reidentification-retail-0095"))
    }
}
