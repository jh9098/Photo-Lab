package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import kotlin.math.sqrt

// DEV17: pure JVM tests for the face grouping core (normalization, cosine, greedy centroid
// clustering, person names, revision cache rules, int8 quantization and the JSON cache codec).
class FaceClusterCoreTest {

    // ---- helpers ----

    // Builds a 256-dim unit vector with the given components on the first axes (rest zero).
    private fun unit(vararg parts: Float): FloatArray {
        val v = FloatArray(FACE_EMBEDDING_DIM)
        for (i in parts.indices) v[i] = parts[i]
        return FaceClusterCore.l2Normalize(v)
    }

    // Unit vector close to `base` at the given cosine similarity (adds a small orthogonal component).
    private fun near(base: FloatArray, similarity: Float, seed: Int): FloatArray {
        // noise stays on high axes (16+) so it never overlaps the low-axis identity bases used by tests
        val noise = FloatArray(FACE_EMBEDDING_DIM)
        val idx = 16 + (seed % (FACE_EMBEDDING_DIM - 16))
        noise[idx] = 1f
        // cos = a / sqrt(a^2 + b^2) -> choose a = similarity, b = sqrt(1 - similarity^2)
        val a = similarity
        val b = sqrt((1f - similarity * similarity).coerceAtLeast(0f))
        val v = FloatArray(FACE_EMBEDDING_DIM) { i -> base[i] * a + noise[i] * b }
        return FaceClusterCore.l2Normalize(v)
    }

    private fun embedding(vector: FloatArray, left: Float = 0.2f, top: Float = 0.2f, right: Float = 0.4f, bottom: Float = 0.4f): FaceEmbedding =
        FaceEmbedding(vector, left, top, right, bottom)

    private fun photo(id: String, vararg vectors: FloatArray, rev: String = "rev-$id"): FacePhotoFaces =
        FacePhotoFaces(id, rev, vectors.map { embedding(it) })

    // ---- normalization / similarity ----

    @Test fun l2NormalizeProducesUnitVectorAndKeepsDirection() {
        val v = floatArrayOf(3f, 4f, 0f, 0f)
        val n = FaceClusterCore.l2Normalize(v)
        assertEquals(4, n.size)
        assertEquals(1f, sqrt(n.sumOf { (it * it).toDouble() }).toFloat(), 1e-5f)
        assertEquals(0.6f, n[0], 1e-6f)
        assertEquals(0.8f, n[1], 1e-6f)
        assertEquals(0f, n[2], 0f)
        // zero vector stays zero (never NaN)
        val z = FaceClusterCore.l2Normalize(floatArrayOf(0f, 0f, 0f))
        assertTrue(z.all { it == 0f })
    }

    @Test fun cosineMatchesKnownAnglesAndIsSafeOnDegenerateInput() {
        val a = unit(1f, 0f)
        val b = unit(0f, 1f)
        val c = unit(-1f, 0f)
        assertEquals(1f, FaceClusterCore.cosine(a, a), 1e-5f)
        assertEquals(0f, FaceClusterCore.cosine(a, b), 1e-5f)
        assertEquals(-1f, FaceClusterCore.cosine(a, c), 1e-5f)
        assertEquals(0.6f, FaceClusterCore.cosine(a, unit(0.6f, 0.8f)), 1e-5f)
        assertEquals(0f, FaceClusterCore.cosine(FloatArray(0), a), 0f)
        assertEquals(0f, FaceClusterCore.cosine(a, FloatArray(3)), 0f)
        assertEquals(0f, FaceClusterCore.cosine(FloatArray(FACE_EMBEDDING_DIM), a), 0f)
        // unnormalized input still yields the true cosine
        assertEquals(1f, FaceClusterCore.cosine(floatArrayOf(5f, 0f), floatArrayOf(2f, 0f)), 1e-5f)
    }

    @Test fun isUsableFaceRejectsTinyBackgroundFaces() {
        // 6% of a 1024px thumbnail = 61px, and the absolute minimum is 32px
        assertFalse(FaceClusterCore.isUsableFace(40, 40, 1024, 1024))
        assertFalse(FaceClusterCore.isUsableFace(60, 60, 1024, 1024))
        assertTrue(FaceClusterCore.isUsableFace(62, 62, 1024, 1024))
        assertTrue(FaceClusterCore.isUsableFace(300, 280, 1024, 768))
        // small thumbnail: the absolute 32px floor applies
        assertTrue(FaceClusterCore.isUsableFace(32, 32, 200, 200))
        assertFalse(FaceClusterCore.isUsableFace(31, 40, 200, 200))
        // invalid boxes / images
        assertFalse(FaceClusterCore.isUsableFace(0, 100, 1000, 1000))
        assertFalse(FaceClusterCore.isUsableFace(100, 100, 0, 1000))
        assertFalse(FaceClusterCore.isUsableFace(-5, 100, 1000, 1000))
    }

    @Test fun thresholdPresetsKeepDocumentedDefault() {
        assertEquals(0.58f, FaceThreshold.DEFAULT.value, 0f)
        assertTrue(FaceThreshold.LOOSE.value < FaceThreshold.DEFAULT.value)
        assertTrue(FaceThreshold.STRICT.value > FaceThreshold.DEFAULT.value)
        assertEquals(FaceThreshold.DEFAULT, FaceThreshold.fromName("DEFAULT"))
        assertEquals(FaceThreshold.LOOSE, FaceThreshold.fromName("LOOSE"))
        assertEquals(FaceThreshold.STRICT, FaceThreshold.fromName("STRICT"))
        assertEquals(FaceThreshold.DEFAULT, FaceThreshold.fromName("not-a-name"))
        assertEquals(FaceThreshold.DEFAULT, FaceThreshold.fromName(null))
        assertEquals(listOf("넓게", "기본", "엄격"), FaceThreshold.values().map { it.label })
    }

    // ---- clustering ----

    @Test fun emptyInputYieldsNoClusters() {
        assertTrue(FaceClusterCore.cluster(emptyList(), FaceThreshold.DEFAULT.value).isEmpty())
        assertTrue(FaceClusterCore.cluster(listOf(photo("p1")), FaceThreshold.DEFAULT.value).isEmpty())
    }

    @Test fun singleFaceStartsOneClusterWithUnitCentroid() {
        val v = unit(1f, 2f, 3f)
        val clusters = FaceClusterCore.cluster(listOf(photo("p1", v)), 0.58f)
        assertEquals(1, clusters.size)
        val c = clusters[0]
        assertEquals(1, c.id)
        assertEquals(1, c.faceCount)
        assertEquals(1, c.photoCount)
        assertEquals("p1", c.photoIds.single())
        assertEquals(1f, sqrt(c.centroid.sumOf { (it * it).toDouble() }).toFloat(), 1e-5f)
        assertEquals(1f, FaceClusterCore.cosine(c.centroid, v), 1e-5f)
        assertEquals("p1#0", c.members[0].key)
        assertEquals(0, c.members[0].faceIndex)
        assertEquals(0.04f, c.members[0].embedding.boxArea, 1e-4f)
    }

    @Test fun similarFacesMergeDistantFacesSplitByThreshold() {
        val base = unit(1f, 0f)
        // second face has cosine 0.80 with the first
        val similar = near(base, 0.80f, 1)
        assertEquals(0.80f, FaceClusterCore.cosine(base, similar), 1e-4f)

        // default 0.58 merges them into one person
        val merged = FaceClusterCore.cluster(listOf(photo("p1", base), photo("p2", similar)), 0.58f)
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].faceCount)
        assertEquals(listOf("p1", "p2"), merged[0].photoIds)

        // a stricter threshold above their similarity keeps them apart
        val split = FaceClusterCore.cluster(listOf(photo("p1", base), photo("p2", similar)), 0.85f)
        assertEquals(2, split.size)
        assertEquals(listOf(1, 2), split.map { it.id })
        assertEquals(1, split[0].faceCount)
        assertEquals(1, split[1].faceCount)
    }

    @Test fun differentPeopleAreSeparatedAtDefaultThreshold() {
        // four orthogonal identities, each with a noisy second photo (cosine 0.75 with its base)
        val bases = listOf(unit(1f, 0f, 0f, 0f), unit(0f, 1f, 0f, 0f), unit(0f, 0f, 1f, 0f), unit(0f, 0f, 0f, 1f))
        val photos = ArrayList<FacePhotoFaces>()
        for ((i, b) in bases.withIndex()) {
            photos.add(photo("a$i", b))
            photos.add(photo("b$i", near(b, 0.75f, i + 1)))
        }
        val clusters = FaceClusterCore.cluster(photos, 0.58f)
        assertEquals(4, clusters.size)
        assertTrue(clusters.all { it.photoCount == 2 })
        // every cluster holds one identity (a_i together with b_i)
        for (c in clusters) {
            val ids = c.photoIds.sorted()
            assertEquals(ids[0].drop(1), ids[1].drop(1))
        }
        // no cross-identity mixing: every cross pair is well below threshold
        for (i in bases.indices) for (j in bases.indices) if (i != j) {
            assertTrue(FaceClusterCore.cosine(bases[i], bases[j]) < 0.1f)
        }
    }

    @Test fun greedyCentroidKeepsGrowingWithEachMemberAndComparesToCentroid() {
        val base = unit(1f, 0f)
        // three faces: 0.9, 0.9, then 0.9 vs centroid (the centroid of the first two is close to base)
        val a = near(base, 0.92f, 1)
        val b = near(base, 0.92f, 2)
        val c = near(base, 0.92f, 3)
        val clusters = FaceClusterCore.cluster(listOf(photo("p1", a, b), photo("p2", c)), 0.58f)
        assertEquals(1, clusters.size)
        assertEquals(3, clusters[0].faceCount)
        // centroid = normalized mean of all three unit vectors
        val mean = FloatArray(FACE_EMBEDDING_DIM) { i -> (a[i] + b[i] + c[i]) / 3f }
        assertEquals(1f, FaceClusterCore.cosine(clusters[0].centroid, mean), 1e-5f)
        // face indexes are preserved for multi-face photos
        assertEquals(listOf("p1#0", "p1#1", "p2#0"), clusters[0].members.map { it.key })
    }

    @Test fun multiFacePhotoContributesToSeveralPeopleButCountsOnce() {
        val alice = unit(1f, 0f)
        val bob = unit(0f, 1f)
        val photos = listOf(
            photo("group", alice, bob),
            photo("alice2", near(alice, 0.9f, 1)),
            photo("bob2", near(bob, 0.9f, 2))
        )
        val clusters = FaceClusterCore.cluster(photos, 0.58f)
        assertEquals(2, clusters.size)
        assertEquals(listOf("group", "alice2"), clusters[0].photoIds)
        assertEquals(listOf("group", "bob2"), clusters[1].photoIds)
        assertEquals(2, clusters[0].faceCount)
        assertEquals(2, clusters[1].faceCount)
        // the group photo is counted once per cluster (distinct photo ids)
        assertEquals(2, clusters[0].photoIds.distinct().size)
    }

    @Test fun invalidVectorsAreSkipped() {
        val bad = FaceEmbedding(FloatArray(3), 0f, 0f, 1f, 1f) // wrong dimension
        val zero = FaceEmbedding(FloatArray(FACE_EMBEDDING_DIM), 0f, 0f, 1f, 1f) // zero norm
        val good = unit(1f, 0f)
        val p = FacePhotoFaces("p1", "r", listOf(bad, zero, embedding(good)))
        val clusters = FaceClusterCore.cluster(listOf(p), 0.58f)
        assertEquals(1, clusters.size)
        assertEquals(1, clusters[0].faceCount)
        // the surviving member keeps its original face index (2) so labels stay attached to the right face
        assertEquals("p1#2", clusters[0].members[0].key)
    }

    @Test fun representativePrefersLargestFaceBox() {
        val p = FacePhotoFaces(
            "p1", "r",
            listOf(
                FaceEmbedding(unit(1f, 0f), 0.1f, 0.1f, 0.2f, 0.2f),
                FaceEmbedding(unit(1f, 0f, 0f), 0.3f, 0.3f, 0.7f, 0.7f),
                FaceEmbedding(unit(1f, 0f, 0f, 0f), 0.0f, 0.0f, 0.1f, 0.1f)
            )
        )
        val c = FaceClusterCore.cluster(listOf(p), 0.58f).single()
        assertEquals(1, c.representative.faceIndex)
        assertEquals(0.16f, c.representative.embedding.boxArea, 1e-5f)
    }

    // ---- person names (labels) ----

    @Test fun displayNamesUsesSavedNameOrUnnamedOrdinal() {
        val clusters = listOf(
            FaceCluster(1, unit(1f), listOf(FaceMember("p1", 0, embedding(unit(1f))))),
            FaceCluster(2, unit(0f, 1f), listOf(FaceMember("p2", 0, embedding(unit(0f, 1f))))),
            FaceCluster(3, unit(0f, 0f, 1f), listOf(FaceMember("p3", 0, embedding(unit(0f, 0f, 1f)))))
        )
        // nothing named -> 이름 없음 1..3
        assertEquals(mapOf(1 to "이름 없음 1", 2 to "이름 없음 2", 3 to "이름 없음 3"), FaceClusterCore.displayNames(clusters, emptyMap()))
        // name the middle cluster: unnamed ordinals count only the unnamed ones
        val labels = mapOf("p2#0" to "하은")
        assertEquals(mapOf(1 to "이름 없음 1", 2 to "하은", 3 to "이름 없음 2"), FaceClusterCore.displayNames(clusters, labels))
        assertEquals("하은", FaceClusterCore.nameForCluster(clusters[1], labels))
        assertNull(FaceClusterCore.nameForCluster(clusters[0], labels))
    }

    @Test fun labelClusterAssignsRenamesAndClearsEveryMember() {
        val c = FaceCluster(
            1, unit(1f),
            listOf(
                FaceMember("p1", 0, embedding(unit(1f))),
                FaceMember("p2", 1, embedding(unit(1f))),
                FaceMember("p3", 0, embedding(unit(1f)))
            )
        )
        val named = FaceClusterCore.labelCluster(c, "  하은 ", emptyMap())
        assertEquals(mapOf("p1#0" to "하은", "p2#1" to "하은", "p3#0" to "하은"), named)
        assertEquals("하은", FaceClusterCore.nameForCluster(c, named))

        // other people's labels are untouched when renaming this cluster
        val withOther = named + ("p9#0" to "엄마")
        val renamed = FaceClusterCore.labelCluster(c, "엄마", withOther)
        assertEquals("엄마", FaceClusterCore.nameForCluster(c, renamed))
        assertEquals("엄마", renamed["p1#0"])
        assertEquals("엄마", renamed["p9#0"])
        assertEquals("p9#0", renamed.keys.last()) // existing order preserved for untouched keys

        // blank name clears every member of the cluster -> back to 이름 없음
        val cleared = FaceClusterCore.labelCluster(c, "   ", renamed)
        assertNull(FaceClusterCore.nameForCluster(c, cleared))
        assertFalse(cleared.containsKey("p1#0"))
    }

    @Test fun nameForClusterUsesMajorityVote() {
        val c = FaceCluster(
            1, unit(1f),
            listOf(
                FaceMember("p1", 0, embedding(unit(1f))),
                FaceMember("p2", 0, embedding(unit(1f))),
                FaceMember("p3", 0, embedding(unit(1f)))
            )
        )
        val labels = mapOf("p1#0" to "하은", "p2#0" to "하은", "p3#0" to "엄마")
        assertEquals("하은", FaceClusterCore.nameForCluster(c, labels))
        // tie -> the label seen first in member order wins
        val tie = mapOf("p1#0" to "엄마", "p2#0" to "하은")
        assertEquals("엄마", FaceClusterCore.nameForCluster(c, tie))
    }

    @Test fun namesFollowThePersonAfterReclusteringAndNewPhotos() {
        val alice = unit(1f, 0f)
        val bob = unit(0f, 1f)
        val photos = listOf(photo("a1", alice), photo("b1", bob))
        val clusters = FaceClusterCore.cluster(photos, 0.58f)
        val labels = FaceClusterCore.labelCluster(clusters[0], "하은", emptyMap())

        // a new photo of the same person joins the cluster -> inherits the name
        val grown = FaceClusterCore.cluster(photos + photo("a2", near(alice, 0.9f, 1)), 0.58f)
        assertEquals(2, grown.size)
        assertEquals("하은", FaceClusterCore.nameForCluster(grown[0], labels))
        assertNull(FaceClusterCore.nameForCluster(grown[1], labels))

        // the photo a1 is removed (trash): the cluster still holds a2 which inherited "하은"
        val labelsAfterRemove = FaceClusterCore.pruneLabels(labels, photos + photo("a2", near(alice, 0.9f, 1)))
        assertEquals("하은", FaceClusterCore.nameForCluster(grown[0], labelsAfterRemove))

        // with only a1 named and a1 gone from the cache, the label is pruned
        assertEquals(emptyMap<String, String>(), FaceClusterCore.pruneLabels(labels, listOf(photo("b1", bob))))
    }

    @Test fun pruneLabelsAndWithoutPhotosDropStaleEntries() {
        val photos = listOf(photo("p1", unit(1f), unit(0f, 1f)), photo("p2", unit(0f, 0f, 1f)))
        val labels = mapOf("p1#0" to "하은", "p1#1" to "엄마", "p2#0" to "아빠", "p1#5" to "유령", "p3#0" to "없는사진", "p2#0 " to "공백키")
        val pruned = FaceClusterCore.pruneLabels(labels, photos)
        assertEquals(mapOf("p1#0" to "하은", "p1#1" to "엄마", "p2#0" to "아빠"), pruned)

        val data = FaceCacheData(photos, labels, savedAt = 123L)
        val reduced = FaceClusterCore.withoutPhotos(data, setOf("p2"))
        assertEquals(listOf("p1"), reduced.photos.map { it.photoId })
        assertEquals(mapOf("p1#0" to "하은", "p1#1" to "엄마"), reduced.labels)
        assertEquals(123L, reduced.savedAt)
    }

    // ---- revision based cache reuse ----

    @Test fun reusablePhotoRequiresMatchingRevision() {
        val cached = FaceCacheData(listOf(photo("p1", unit(1f), rev = "100:200"), photo("p2", unit(0f, 1f), rev = "300:400")))
        val index = FaceClusterCore.cacheIndex(cached)
        assertEquals("p1", FaceClusterCore.reusablePhoto(index, "p1", "100:200")?.photoId)
        assertNull(FaceClusterCore.reusablePhoto(index, "p1", "100:201")) // file changed
        assertNull(FaceClusterCore.reusablePhoto(index, "p3", "1:2")) // new photo
        assertTrue(FaceClusterCore.cacheIndex(null).isEmpty())
    }

    // ---- quantization ----

    @Test fun int8QuantizationRoundTripsWithHighCosineSimilarity() {
        val v = FloatArray(FACE_EMBEDDING_DIM) { i -> ((i * 37 % 101) - 50) / 25f }
        val unitV = FaceClusterCore.l2Normalize(v)
        val bytes = FaceClusterCore.quantize(v)
        assertEquals(FACE_EMBEDDING_DIM, bytes.size)
        assertTrue(bytes.all { it >= -127 && it <= 127 })
        val back = FaceClusterCore.dequantize(bytes)
        assertEquals(FACE_EMBEDDING_DIM, back.size)
        val sim = FaceClusterCore.cosine(unitV, back)
        assertTrue("cosine after roundtrip was $sim", sim > 0.999f)
        assertEquals(1f, sqrt(back.sumOf { (it * it).toDouble() }).toFloat(), 1e-5f)
    }

    // ---- cache codec ----

    @Test fun cacheRoundTripPreservesPhotosFacesLabelsAndMetadata() {
        val v1 = FaceClusterCore.l2Normalize(FloatArray(FACE_EMBEDDING_DIM) { i -> ((i * 13 % 29) - 14) / 9f })
        val v2 = FaceClusterCore.l2Normalize(FloatArray(FACE_EMBEDDING_DIM) { i -> ((i * 7 % 17) - 8) / 5f })
        val data = FaceCacheData(
            photos = listOf(
                FacePhotoFaces("external_primary:42", "1000:2048", listOf(FaceEmbedding(v1, 0.125f, 0.25f, 0.375f, 0.5f))),
                FacePhotoFaces("external_primary:43", "2000:4096", emptyList()),
                FacePhotoFaces("external_primary:44", "3000:1024", listOf(FaceEmbedding(v2, 0f, 0f, 1f, 1f), FaceEmbedding(v1, 0.5f, 0.5f, 0.75f, 0.75f)))
            ),
            labels = mapOf(
                "external_primary:42#0" to "하은",
                "external_primary:44#0" to "엄마 \"최\"",
                "external_primary:44#1" to "아빠\\줄\n바꿈"
            ),
            savedAt = 1_700_000_000_000L
        )
        val text = FaceClusterCore.encodeCache(data)
        assertTrue(text.startsWith("{\"format\":\"" + FACE_CACHE_FORMAT + "\""))
        val decoded = FaceClusterCore.decodeCache(text)
        assertNotNull(decoded)
        val out = decoded!!
        assertEquals(1_700_000_000_000L, out.savedAt)
        assertEquals(listOf("external_primary:42", "external_primary:43", "external_primary:44"), out.photos.map { it.photoId })
        assertEquals(listOf("1000:2048", "2000:4096", "3000:1024"), out.photos.map { it.revision })
        assertEquals(0, out.photos[1].faces.size)
        assertEquals(2, out.photos[2].faces.size)

        val f = out.photos[0].faces[0]
        assertEquals(0.125f, f.left, 1e-6f)
        assertEquals(0.25f, f.top, 1e-6f)
        assertEquals(0.375f, f.right, 1e-6f)
        assertEquals(0.5f, f.bottom, 1e-6f)
        assertTrue(FaceClusterCore.cosine(v1, f.vector) > 0.998f)
        assertTrue(FaceClusterCore.cosine(v2, out.photos[2].faces[0].vector) > 0.998f)
        assertTrue(FaceClusterCore.cosine(v1, out.photos[2].faces[1].vector) > 0.998f)
        assertEquals(data.labels, out.labels)
    }

    @Test fun decodeCacheRejectsForeignOrCorruptedData() {
        assertNull(FaceClusterCore.decodeCache(null))
        assertNull(FaceClusterCore.decodeCache(""))
        assertNull(FaceClusterCore.decodeCache("not json"))
        assertNull(FaceClusterCore.decodeCache("[]"))
        assertNull(FaceClusterCore.decodeCache("{\"format\":\"other\",\"version\":1,\"photos\":[]}"))
        assertNull(FaceClusterCore.decodeCache("{\"format\":\"$FACE_CACHE_FORMAT\",\"version\":99,\"photos\":[]}"))
        assertNull(FaceClusterCore.decodeCache("{\"format\":\"$FACE_CACHE_FORMAT\",\"version\":1}"))
        // duplicate photo id
        val dup = FaceClusterCore.encodeCache(FaceCacheData(listOf(photo("p1", unit(1f)), photo("p1", unit(0f, 1f)))))
        assertNull(FaceClusterCore.decodeCache(dup))
        // wrong embedding length (128 bytes instead of 256)
        val shortVec = Base64.getEncoder().encodeToString(ByteArray(128))
        val badLen = "{\"format\":\"$FACE_CACHE_FORMAT\",\"version\":1,\"savedAt\":0,\"photos\":[{\"id\":\"p1\",\"rev\":\"r\",\"faces\":[{\"box\":[0,0,1,1],\"vec\":\"$shortVec\"}]}],\"labels\":{}}"
        assertNull(FaceClusterCore.decodeCache(badLen))
        // invalid base64 / invalid box
        val badB64 = "{\"format\":\"$FACE_CACHE_FORMAT\",\"version\":1,\"savedAt\":0,\"photos\":[{\"id\":\"p1\",\"rev\":\"r\",\"faces\":[{\"box\":[0,0,1,1],\"vec\":\"@@@\"}]}],\"labels\":{}}"
        assertNull(FaceClusterCore.decodeCache(badB64))
        val badBox = "{\"format\":\"$FACE_CACHE_FORMAT\",\"version\":1,\"savedAt\":0,\"photos\":[{\"id\":\"p1\",\"rev\":\"r\",\"faces\":[{\"box\":[0,0,1],\"vec\":\"$shortVec\"}]}],\"labels\":{}}"
        assertNull(FaceClusterCore.decodeCache(badBox))
        // trailing content after a valid document
        val ok = FaceClusterCore.encodeCache(FaceCacheData(listOf(photo("p1", unit(1f)))))
        assertNull(FaceClusterCore.decodeCache(ok + " trailing"))
        // an empty photo list is valid (fresh library)
        val empty = FaceClusterCore.decodeCache(FaceClusterCore.encodeCache(FaceCacheData(emptyList(), emptyMap(), 5L)))
        assertNotNull(empty)
        assertEquals(0, empty!!.photos.size)
        assertEquals(5L, empty.savedAt)
    }

    @Test fun labelsSurviveCacheRoundTripAfterReclusterAndRename() {
        // end-to-end core flow: cluster -> name -> encode -> decode -> re-cluster -> display
        val alice = unit(1f, 0f)
        val bob = unit(0f, 1f)
        val photos = listOf(photo("a1", alice), photo("b1", bob), photo("a2", near(alice, 0.9f, 1)))
        val clusters = FaceClusterCore.cluster(photos, FaceThreshold.DEFAULT.value)
        val labels = FaceClusterCore.labelCluster(clusters[0], "하은", emptyMap())
        val restored = FaceClusterCore.decodeCache(FaceClusterCore.encodeCache(FaceCacheData(photos, labels)))
        assertNotNull(restored)
        val reclustered = FaceClusterCore.cluster(restored!!.photos, FaceThreshold.DEFAULT.value)
        val names = FaceClusterCore.displayNames(reclustered, restored.labels)
        assertEquals("하은", names[reclustered[0].id])
        assertTrue(names.values.contains("이름 없음 1"))
        // re-clustering with a stricter threshold keeps the name on the cluster that still holds a named face
        val strict = FaceClusterCore.cluster(restored.photos, FaceThreshold.STRICT.value)
        val strictNames = FaceClusterCore.displayNames(strict, restored.labels)
        assertTrue(strictNames.values.contains("하은"))
    }
}
