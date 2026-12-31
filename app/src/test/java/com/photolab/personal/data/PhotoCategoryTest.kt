package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCategoryTest {

    private fun classifyOne(vararg labels: Pair<String, Float>): Set<PhotoCategory> =
        PhotoCategoryRules.classify(labels.toList(), faceCount = 0, bothEyesClosed = false, isScreenshot = false)

    private fun photo(
        id: String,
        cats: Set<PhotoCategory>,
        bytes: Long = 1000L,
        takenAt: Long = 100L,
        modifiedAt: Long = takenAt,
        labels: List<PhotoLabel> = emptyList(),
        faceCount: Int = 0,
        bothEyesClosed: Boolean = false,
        name: String = "$id.jpg",
        path: String = "DCIM/Camera/"
    ) = CategoryPhoto(
        id = id,
        name = name,
        relativePath = path,
        bytes = bytes,
        takenAt = takenAt,
        modifiedAt = modifiedAt,
        categories = cats,
        labels = labels,
        faceCount = faceCount,
        bothEyesClosed = bothEyesClosed
    )

    @Test fun thresholdsMatchTheHonestContract() {
        assertEquals(0.5f, PhotoCategoryRules.MIN_LABEL_CONFIDENCE, 0.0001f)
        assertEquals(0.55f, PhotoCategoryRules.BABY_CONFIDENCE, 0.0001f)
        assertEquals(0.35f, PhotoCategoryRules.EYE_CLOSED_THRESHOLD, 0.0001f)
    }

    @Test fun faceDetectionAloneClassifiesAsPeople() {
        assertEquals(setOf(PhotoCategory.PEOPLE), PhotoCategoryRules.classify(emptyList(), 1, false, false))
        assertEquals(setOf(PhotoCategory.PEOPLE), PhotoCategoryRules.classify(emptyList(), 3, false, false))
        // No face and no label -> nothing recognized -> OTHER.
        assertEquals(setOf(PhotoCategory.OTHER), PhotoCategoryRules.classify(emptyList(), 0, false, false))
    }

    @Test fun peopleLabelsClassifyAsPeopleWithoutAFace() {
        for (word in listOf("Person", "Selfie", "Portrait", "Crowd", "People", "Human", "Face")) {
            assertEquals("label=$word", setOf(PhotoCategory.PEOPLE), classifyOne(word to 0.9f))
        }
        // Below the label confidence floor -> not recognized -> OTHER.
        assertEquals(setOf(PhotoCategory.OTHER), classifyOne("Person" to 0.49f))
        // Exactly at the floor is accepted.
        assertEquals(setOf(PhotoCategory.PEOPLE), classifyOne("Person" to 0.5f))
    }

    @Test fun closedEyesRequireAFaceAndAddASecondTag() {
        assertEquals(
            setOf(PhotoCategory.PEOPLE, PhotoCategory.SMILE_CLOSED_EYES),
            PhotoCategoryRules.classify(emptyList(), 1, true, false)
        )
        // bothEyesClosed without any detected face cannot produce the tag.
        assertEquals(setOf(PhotoCategory.OTHER), PhotoCategoryRules.classify(emptyList(), 0, true, false))
        // Face with open eyes -> only PEOPLE.
        assertEquals(setOf(PhotoCategory.PEOPLE), PhotoCategoryRules.classify(emptyList(), 2, false, false))
    }

    @Test fun babyCandidateNeedsConfidenceAtLeastTheBabyThreshold() {
        // 0.54 is confident enough to be a label but below the 0.55 baby threshold -> no baby tag.
        val below = PhotoCategoryRules.classify(listOf("Baby" to 0.54f), 0, false, false)
        assertFalse(below.contains(PhotoCategory.BABY_CANDIDATE))
        assertTrue(below.contains(PhotoCategory.OBJECT))

        // Exactly 0.55 -> baby candidate + people.
        val at = PhotoCategoryRules.classify(listOf("Baby" to 0.55f), 0, false, false)
        assertEquals(setOf(PhotoCategory.PEOPLE, PhotoCategory.BABY_CANDIDATE), at)

        // Well above the threshold -> candidate.
        val high = PhotoCategoryRules.classify(listOf("Toddler" to 0.9f), 0, false, false)
        assertEquals(setOf(PhotoCategory.PEOPLE, PhotoCategory.BABY_CANDIDATE), high)

        // Below the general label floor -> ignored -> OTHER.
        assertEquals(setOf(PhotoCategory.OTHER), classifyOne("Baby" to 0.49f))

        for (word in listOf("Baby", "Toddler", "Infant", "Child", "Newborn", "Kid")) {
            val res = classifyOne(word to 0.62f)
            assertTrue("word=$word", res.contains(PhotoCategory.BABY_CANDIDATE))
            assertTrue("word=$word also people", res.contains(PhotoCategory.PEOPLE))
        }
    }

    @Test fun babyCandidateIsAlwaysAlsoPeople() {
        val res = PhotoCategoryRules.classify(listOf("baby" to 0.8f), faceCount = 0, bothEyesClosed = false, isScreenshot = false)
        assertEquals(2, res.size)
        assertTrue(res.contains(PhotoCategory.PEOPLE))
        assertTrue(res.contains(PhotoCategory.BABY_CANDIDATE))
        // Enum declaration order: PEOPLE first, BABY_CANDIDATE second.
        assertEquals(listOf(PhotoCategory.PEOPLE, PhotoCategory.BABY_CANDIDATE), res.toList())
    }

    @Test fun landscapeLabelsClassify() {
        for (word in listOf("Sky", "Mountain", "Beach", "Sea", "Nature", "Sunset", "Sunrise", "Forest", "Plant", "Building", "Lake", "Snow")) {
            assertEquals("label=$word", setOf(PhotoCategory.LANDSCAPE), classifyOne(word to 0.8f))
        }
    }

    @Test fun foodLabelsClassify() {
        for (word in listOf("Food", "Meal", "Dessert", "Drink", "Dish", "Coffee", "Pizza", "Bread", "Tea")) {
            assertEquals("label=$word", setOf(PhotoCategory.FOOD), classifyOne(word to 0.8f))
        }
        // Multi-word keywords match inside a longer label.
        assertEquals(setOf(PhotoCategory.FOOD), classifyOne("Fast food restaurant" to 0.8f))
        assertEquals(setOf(PhotoCategory.FOOD), classifyOne("Ice cream" to 0.8f))
    }

    @Test fun petLabelsClassify() {
        for (word in listOf("Dog", "Cat", "Pet", "Animal", "Puppy", "Kitten")) {
            assertEquals("label=$word", setOf(PhotoCategory.PET), classifyOne(word to 0.8f))
        }
    }

    @Test fun documentLabelsClassify() {
        for (word in listOf("Document", "Paper", "Text", "Receipt", "Book", "Poster", "Letter", "Invoice")) {
            assertEquals("label=$word", setOf(PhotoCategory.DOCUMENT), classifyOne(word to 0.8f))
        }
        assertEquals(setOf(PhotoCategory.DOCUMENT), classifyOne("Business card" to 0.8f))
        // Whole-token matching: "Notebook" is not "book".
        assertEquals(setOf(PhotoCategory.OBJECT), classifyOne("Notebook" to 0.8f))
    }

    @Test fun objectLabelsClassify() {
        for (word in listOf("Furniture", "Car", "Product", "Toy", "Shoe", "Bag", "Clothing", "Table", "Chair", "Smartphone")) {
            assertEquals("label=$word", setOf(PhotoCategory.OBJECT), classifyOne(word to 0.8f))
        }
    }

    @Test fun confidentButUnrecognizedLabelsFallIntoObject() {
        assertEquals(setOf(PhotoCategory.OBJECT), classifyOne("Blur" to 0.8f))
        assertEquals(setOf(PhotoCategory.OBJECT), classifyOne("Colorfulness" to 0.7f))
    }

    @Test fun lowConfidenceOrEmptyLabelsYieldOther() {
        assertEquals(setOf(PhotoCategory.OTHER), classifyOne("Dog" to 0.4f))
        assertEquals(setOf(PhotoCategory.OTHER), classifyOne())
        assertEquals(setOf(PhotoCategory.OTHER), classifyOne("" to 0.9f))
    }

    @Test fun screenshotRuleUsesFolderOrFileName() {
        assertTrue(PhotoCategoryRules.isScreenshot("Screenshot_20260101-101010.png", "Pictures/Screenshots/"))
        assertTrue(PhotoCategoryRules.isScreenshot("whatever.png", "DCIM/Screenshots/"))
        assertTrue(PhotoCategoryRules.isScreenshot("Screenshot_2026.jpg", "DCIM/Camera/"))
        assertTrue(PhotoCategoryRules.isScreenshot("image.png", "Pictures/스크린샷/"))
        assertTrue(PhotoCategoryRules.isScreenshot("스크린샷_2026-01-01.png", "Pictures/"))
        assertTrue(PhotoCategoryRules.isScreenshot("Screen_Shot_2026.png", "Download/"))
        assertTrue(PhotoCategoryRules.isScreenshot("screen-shot-1.png", "Download/"))
        assertFalse(PhotoCategoryRules.isScreenshot("IMG_20260101.jpg", "DCIM/Camera/"))
        assertFalse(PhotoCategoryRules.isScreenshot("KakaoTalk_20260101.jpg", "Pictures/KakaoTalk/"))
    }

    @Test fun screenshotAddsTagWithoutBecomingObject() {
        assertEquals(setOf(PhotoCategory.SCREENSHOT), PhotoCategoryRules.classify(emptyList(), 0, false, true))
        assertEquals(setOf(PhotoCategory.SCREENSHOT), PhotoCategoryRules.classify(listOf("Colorfulness" to 0.8f), 0, false, true))
        // A screenshot can also carry a real category.
        assertEquals(setOf(PhotoCategory.PET, PhotoCategory.SCREENSHOT), PhotoCategoryRules.classify(listOf("Dog" to 0.9f), 0, false, true))
    }

    @Test fun multiTagCombinesFaceLabelsAndScreenshot() {
        val res = PhotoCategoryRules.classify(
            labels = listOf("Sky" to 0.8f, "Dog" to 0.9f, "Baby" to 0.9f),
            faceCount = 1,
            bothEyesClosed = true,
            isScreenshot = false
        )
        assertEquals(
            setOf(
                PhotoCategory.PEOPLE,
                PhotoCategory.BABY_CANDIDATE,
                PhotoCategory.SMILE_CLOSED_EYES,
                PhotoCategory.LANDSCAPE,
                PhotoCategory.PET
            ),
            res
        )
        // Result order is the enum declaration order.
        assertEquals(
            listOf(
                PhotoCategory.PEOPLE,
                PhotoCategory.BABY_CANDIDATE,
                PhotoCategory.SMILE_CLOSED_EYES,
                PhotoCategory.LANDSCAPE,
                PhotoCategory.PET
            ),
            res.toList()
        )
    }

    @Test fun countMapCountsMultiTagPhotosInEveryMatchingCategory() {
        val photos = listOf(
            photo("p1", setOf(PhotoCategory.PEOPLE, PhotoCategory.SMILE_CLOSED_EYES)),
            photo("p2", setOf(PhotoCategory.PEOPLE)),
            photo("p3", setOf(PhotoCategory.LANDSCAPE)),
            photo("p4", setOf(PhotoCategory.PEOPLE, PhotoCategory.BABY_CANDIDATE))
        )
        val counts = PhotoCategoryRules.countMap(photos)
        assertEquals(3, counts[PhotoCategory.PEOPLE])
        assertEquals(1, counts[PhotoCategory.SMILE_CLOSED_EYES])
        assertEquals(1, counts[PhotoCategory.BABY_CANDIDATE])
        assertEquals(1, counts[PhotoCategory.LANDSCAPE])
        assertNull(counts[PhotoCategory.FOOD])
        assertEquals(emptyMap<PhotoCategory, Int>(), PhotoCategoryRules.countMap(emptyList()))
    }

    @Test fun bytesMapSumsCapacityPerCategoryAndTotal() {
        val photos = listOf(
            photo("p1", setOf(PhotoCategory.PEOPLE, PhotoCategory.LANDSCAPE), bytes = 1000L),
            photo("p2", setOf(PhotoCategory.LANDSCAPE), bytes = 2500L),
            photo("p3", setOf(PhotoCategory.FOOD), bytes = 0L)
        )
        val bytes = PhotoCategoryRules.bytesMap(photos)
        assertEquals(1000L, bytes[PhotoCategory.PEOPLE])
        assertEquals(3500L, bytes[PhotoCategory.LANDSCAPE])
        assertEquals(0L, bytes[PhotoCategory.FOOD])
        assertEquals(3500L, PhotoCategoryRules.totalBytes(photos))
        assertEquals(0L, PhotoCategoryRules.totalBytes(emptyList()))
    }

    @Test fun summarizeSortsByCountThenEnumAndPicksNewestCover() {
        val photos = listOf(
            photo("l1", setOf(PhotoCategory.LANDSCAPE), bytes = 200L, takenAt = 300L),
            photo("l2", setOf(PhotoCategory.LANDSCAPE), bytes = 400L, takenAt = 500L),
            photo("p1", setOf(PhotoCategory.PEOPLE), bytes = 100L, takenAt = 100L),
            photo("p2", setOf(PhotoCategory.PEOPLE), bytes = 300L, takenAt = 400L),
            photo("f1", setOf(PhotoCategory.FOOD), bytes = 900L, takenAt = 250L)
        )
        val summary = PhotoCategoryRules.summarize(photos)
        assertEquals(3, summary.size)
        // PEOPLE and LANDSCAPE both have 2 photos -> enum order (PEOPLE first); FOOD (1) last.
        assertEquals(listOf(PhotoCategory.PEOPLE, PhotoCategory.LANDSCAPE, PhotoCategory.FOOD), summary.map { it.category })
        val people = summary[0]
        assertEquals(2, people.count)
        assertEquals(400L, people.bytes)
        assertEquals("p2", people.coverId) // newest takenAt among PEOPLE
        val landscape = summary[1]
        assertEquals(2, landscape.count)
        assertEquals(600L, landscape.bytes)
        assertEquals("l2", landscape.coverId)
        val food = summary[2]
        assertEquals("f1", food.coverId)
        // Zero-count categories are never listed.
        assertTrue(summary.none { it.category == PhotoCategory.PET })
        assertEquals(emptyList<CategorySummary>(), PhotoCategoryRules.summarize(emptyList()))
    }

    @Test fun filterSelectsCategoryOrAllNewestFirst() {
        val photos = listOf(
            photo("a", setOf(PhotoCategory.PEOPLE), takenAt = 100L),
            photo("b", setOf(PhotoCategory.PEOPLE, PhotoCategory.PET), takenAt = 300L),
            photo("c", setOf(PhotoCategory.LANDSCAPE), takenAt = 200L),
            photo("d", setOf(PhotoCategory.PEOPLE), takenAt = 300L, modifiedAt = 900L)
        )
        // null = 전체, newest first (tie on takenAt -> modifiedAt desc).
        assertEquals(listOf("d", "b", "c", "a"), PhotoCategoryRules.filter(photos, null).map { it.id })
        assertEquals(listOf("d", "b", "a"), PhotoCategoryRules.filter(photos, PhotoCategory.PEOPLE).map { it.id })
        assertEquals(listOf("b"), PhotoCategoryRules.filter(photos, PhotoCategory.PET).map { it.id })
        assertEquals(listOf("c"), PhotoCategoryRules.filter(photos, PhotoCategory.LANDSCAPE).map { it.id })
        assertEquals(emptyList<CategoryPhoto>(), PhotoCategoryRules.filter(photos, PhotoCategory.FOOD))
    }

    @Test fun selectedBytesSumsOnlySelectedExistingPhotos() {
        val photos = listOf(
            photo("a", setOf(PhotoCategory.PEOPLE), bytes = 100L),
            photo("b", setOf(PhotoCategory.PEOPLE), bytes = 250L),
            photo("c", setOf(PhotoCategory.PET), bytes = 400L)
        )
        assertEquals(350L, PhotoCategoryRules.selectedBytes(photos, setOf("a", "b")))
        assertEquals(400L, PhotoCategoryRules.selectedBytes(photos, setOf("c", "missing")))
        assertEquals(0L, PhotoCategoryRules.selectedBytes(photos, emptySet()))
    }

    @Test fun confidenceForReturnsHighestSupportingLabelOrNull() {
        val nature = photo(
            "n",
            setOf(PhotoCategory.LANDSCAPE),
            labels = listOf(PhotoLabel("Mountain", 0.62f), PhotoLabel("Sky", 0.83f), PhotoLabel("Dog", 0.9f))
        )
        assertEquals(0.83f, PhotoCategoryRules.confidenceFor(nature, PhotoCategory.LANDSCAPE) ?: 0f, 0.0001f)
        assertEquals(0.9f, PhotoCategoryRules.confidenceFor(nature, PhotoCategory.PET) ?: 0f, 0.0001f)
        assertNull(PhotoCategoryRules.confidenceFor(nature, PhotoCategory.PEOPLE))
        assertNull(PhotoCategoryRules.confidenceFor(nature, PhotoCategory.SCREENSHOT))
        assertNull(PhotoCategoryRules.confidenceFor(nature, PhotoCategory.SMILE_CLOSED_EYES))

        // Baby confidence must clear the 0.55 baby threshold to support the tag.
        val borderline = photo("b", setOf(PhotoCategory.BABY_CANDIDATE), labels = listOf(PhotoLabel("Baby", 0.54f)))
        assertNull(PhotoCategoryRules.confidenceFor(borderline, PhotoCategory.BABY_CANDIDATE))
        val candidate = photo("c", setOf(PhotoCategory.BABY_CANDIDATE), labels = listOf(PhotoLabel("Baby", 0.54f), PhotoLabel("Toddler", 0.7f)))
        assertEquals(0.7f, PhotoCategoryRules.confidenceFor(candidate, PhotoCategory.BABY_CANDIDATE) ?: 0f, 0.0001f)
    }

    @Test fun tagTextShowsConfidenceOrFaceDetails() {
        val faceNoLabel = photo("f", setOf(PhotoCategory.PEOPLE), faceCount = 2)
        assertEquals("인물 · 얼굴 2개", PhotoCategoryRules.tagText(faceNoLabel, PhotoCategory.PEOPLE))

        val faceWithLabel = photo("fl", setOf(PhotoCategory.PEOPLE), faceCount = 1, labels = listOf(PhotoLabel("Person", 0.9f)))
        assertEquals("인물 · 얼굴 1개 · 라벨 90%", PhotoCategoryRules.tagText(faceWithLabel, PhotoCategory.PEOPLE))

        val labelOnly = photo("lo", setOf(PhotoCategory.PEOPLE), labels = listOf(PhotoLabel("Selfie", 0.87f)))
        assertEquals("인물 87%", PhotoCategoryRules.tagText(labelOnly, PhotoCategory.PEOPLE))

        val baby = photo("b", setOf(PhotoCategory.PEOPLE, PhotoCategory.BABY_CANDIDATE), labels = listOf(PhotoLabel("Toddler", 0.62f)))
        assertEquals("아이 후보 62%", PhotoCategoryRules.tagText(baby, PhotoCategory.BABY_CANDIDATE))

        val landscape = photo("l", setOf(PhotoCategory.LANDSCAPE), labels = listOf(PhotoLabel("Sky", 0.83f)))
        assertEquals("풍경 83%", PhotoCategoryRules.tagText(landscape, PhotoCategory.LANDSCAPE))

        val doc = photo("d", setOf(PhotoCategory.DOCUMENT), labels = listOf(PhotoLabel("Receipt", 0.91f)))
        assertEquals("문서·영수증 91%", PhotoCategoryRules.tagText(doc, PhotoCategory.DOCUMENT))

        val closed = photo("e", setOf(PhotoCategory.PEOPLE, PhotoCategory.SMILE_CLOSED_EYES), faceCount = 1, bothEyesClosed = true)
        assertEquals("눈 감음 · 얼굴 1개", PhotoCategoryRules.tagText(closed, PhotoCategory.SMILE_CLOSED_EYES))

        val shot = photo("s", setOf(PhotoCategory.SCREENSHOT), name = "Screenshot_1.png", path = "Pictures/Screenshots/")
        assertEquals("스크린샷 · 파일명 기준", PhotoCategoryRules.tagText(shot, PhotoCategory.SCREENSHOT))
    }

    @Test fun percentRoundsAndClamps() {
        assertEquals(0, PhotoCategoryRules.percent(0f))
        assertEquals(50, PhotoCategoryRules.percent(0.5f))
        assertEquals(56, PhotoCategoryRules.percent(0.556f))
        assertEquals(100, PhotoCategoryRules.percent(1f))
        assertEquals(100, PhotoCategoryRules.percent(1.5f))
        assertEquals(0, PhotoCategoryRules.percent(-0.2f))
    }

    @Test fun candidateFlagIsOnlyForBabyAndClosedEyes() {
        assertTrue(PhotoCategoryRules.isCandidate(PhotoCategory.BABY_CANDIDATE))
        assertTrue(PhotoCategoryRules.isCandidate(PhotoCategory.SMILE_CLOSED_EYES))
        for (cat in PhotoCategory.values()) {
            if (cat == PhotoCategory.BABY_CANDIDATE || cat == PhotoCategory.SMILE_CLOSED_EYES) continue
            assertFalse("category=$cat", PhotoCategoryRules.isCandidate(cat))
        }
    }

    @Test fun labelsAndNoticesMatchTheProductWording() {
        assertEquals(10, PhotoCategory.values().size)
        assertEquals("인물", PhotoCategory.PEOPLE.label)
        assertEquals("아이·아기 후보", PhotoCategory.BABY_CANDIDATE.label)
        assertEquals("눈 감은 인물", PhotoCategory.SMILE_CLOSED_EYES.label)
        assertEquals("풍경", PhotoCategory.LANDSCAPE.label)
        assertEquals("음식", PhotoCategory.FOOD.label)
        assertEquals("반려동물", PhotoCategory.PET.label)
        assertEquals("문서·영수증", PhotoCategory.DOCUMENT.label)
        assertEquals("물건·일상", PhotoCategory.OBJECT.label)
        assertEquals("스크린샷", PhotoCategory.SCREENSHOT.label)
        assertEquals("기타", PhotoCategory.OTHER.label)

        // Short labels used by the filter chips.
        assertEquals(listOf("인물", "아이 후보", "눈 감음", "풍경", "음식", "반려동물", "문서", "물건", "스크린샷", "기타"), PhotoCategory.values().map { it.shortLabel })

        assertEquals("라벨 후보", PhotoCategoryRules.BABY_HINT)
        assertTrue(PhotoCategoryRules.DISCLAIMER.contains("기본 라벨"))
        assertTrue(PhotoCategoryRules.DISCLAIMER.contains("오탐"))
        assertTrue(PhotoCategoryRules.CANDIDATE_NOTICE.contains("꼭 확인 후 선택"))
    }
}
