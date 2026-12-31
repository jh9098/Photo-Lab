package com.photolab.personal.data

import kotlin.math.roundToInt

// DEV14: on-device photo categories. Pure Kotlin (no Android / ML Kit types) so JVM unit tests cover every rule.
// Classification is honest about limits: the bundled ML Kit label model has no age classifier, so
// BABY_CANDIDATE only appears when a baby/child label is confident enough (>= BABY_CONFIDENCE) and is always
// shown as a "label-based candidate" that may be wrong. SMILE_CLOSED_EYES is based on face eye-open probability.
enum class PhotoCategory(val label: String, val shortLabel: String) {
    PEOPLE("인물", "인물"),
    BABY_CANDIDATE("아이·아기 후보", "아이 후보"),
    SMILE_CLOSED_EYES("눈 감은 인물", "눈 감음"),
    LANDSCAPE("풍경", "풍경"),
    FOOD("음식", "음식"),
    PET("반려동물", "반려동물"),
    DOCUMENT("문서·영수증", "문서"),
    OBJECT("물건·일상", "물건"),
    SCREENSHOT("스크린샷", "스크린샷"),
    OTHER("기타", "기타")
}

data class PhotoLabel(val text: String, val confidence: Float)

data class CategoryPhoto(
    val id: String,
    val name: String,
    val relativePath: String,
    val bytes: Long,
    val takenAt: Long,
    val modifiedAt: Long,
    val categories: Set<PhotoCategory>,
    val labels: List<PhotoLabel> = emptyList(),
    val faceCount: Int = 0,
    val bothEyesClosed: Boolean = false
)

data class CategorySummary(
    val category: PhotoCategory,
    val count: Int,
    val bytes: Long,
    val coverId: String?
)

object PhotoCategoryRules {
    const val MIN_LABEL_CONFIDENCE = 0.5f
    const val BABY_CONFIDENCE = 0.55f
    const val EYE_CLOSED_THRESHOLD = 0.35f

    // Shown on the baby candidate card and in the lightbox (required honesty notice).
    const val BABY_HINT = "라벨 후보"
    const val DISCLAIMER = "기본 라벨 기반 후보이며 오탐이 있을 수 있어요"
    // Shown above the grid when the baby-candidate or closed-eyes filter is active.
    const val CANDIDATE_NOTICE = "기본 라벨·눈 확률 기반 후보입니다. 꼭 확인 후 선택하세요"

    private val PEOPLE_WORDS = setOf(
        "person", "people", "selfie", "portrait", "crowd", "human", "face",
        "man", "woman", "boy", "girl", "smile", "family", "friendship"
    )
    private val BABY_WORDS = setOf("baby", "toddler", "infant", "child", "newborn", "kid")
    private val LANDSCAPE_WORDS = setOf(
        "sky", "mountain", "beach", "sea", "nature", "sunset", "sunrise", "forest", "plant",
        "building", "cloud", "tree", "lake", "river", "ocean", "snow", "landscape", "flower",
        "garden", "grass", "field", "hill", "park", "waterfall", "island", "coast", "glacier"
    )
    private val FOOD_WORDS = setOf(
        "food", "meal", "dessert", "drink", "dish", "coffee", "fruit", "vegetable", "cake",
        "pizza", "bread", "beverage", "cuisine", "snack", "tea", "breakfast", "lunch", "dinner",
        "salad", "soup", "rice", "noodle", "sushi", "hamburger", "pasta", "bakery", "wine",
        "beer", "juice", "cheese", "meat", "seafood", "chocolate", "cookie", "sandwich", "taco",
        "ice cream", "fast food", "soft drink", "fried food", "baked goods"
    )
    private val PET_WORDS = setOf(
        "dog", "cat", "pet", "animal", "puppy", "kitten", "bird", "fish", "horse", "rabbit",
        "hamster", "wildlife", "mammal", "reptile"
    )
    private val DOCUMENT_WORDS = setOf(
        "document", "paper", "text", "receipt", "book", "poster", "handwriting", "letter",
        "invoice", "note", "page", "menu", "newspaper", "magazine", "certificate",
        "business card", "whiteboard"
    )
    private val OBJECT_WORDS = setOf(
        "furniture", "car", "product", "toy", "shoe", "bag", "clothing", "table", "chair",
        "vehicle", "watch", "phone", "smartphone", "computer", "laptop", "bottle", "cup", "box",
        "tool", "bicycle", "room", "interior", "machine", "device", "camera", "keyboard",
        "glasses", "hat", "dress", "shirt", "jacket", "sneaker", "handbag", "backpack", "sofa",
        "bed", "lamp", "clock", "vase", "kitchenware"
    )

    // Multi-tag mapping: e.g. "Person" label -> PEOPLE, face + closed eyes -> PEOPLE + SMILE_CLOSED_EYES,
    // "Baby" >= BABY_CONFIDENCE -> BABY_CANDIDATE + PEOPLE. Confident labels that match no specific
    // category fall into OBJECT (물건·일상); when nothing is recognized at all the photo is OTHER.
    fun classify(
        labels: List<Pair<String, Float>>,
        faceCount: Int,
        bothEyesClosed: Boolean,
        isScreenshot: Boolean
    ): Set<PhotoCategory> {
        val out = LinkedHashSet<PhotoCategory>()
        val confident = labels.filter { it.second >= MIN_LABEL_CONFIDENCE && it.first.isNotBlank() }
        var recognized = false

        if (faceCount > 0) {
            out.add(PhotoCategory.PEOPLE)
            recognized = true
        }
        if (faceCount > 0 && bothEyesClosed) {
            out.add(PhotoCategory.SMILE_CLOSED_EYES)
            recognized = true
        }
        if (isScreenshot) {
            out.add(PhotoCategory.SCREENSHOT)
        }
        for ((raw, confidence) in confident) {
            val label = normalize(raw)
            if (label.isEmpty()) continue
            if (confidence >= BABY_CONFIDENCE && matchesLabel(label, BABY_WORDS)) {
                out.add(PhotoCategory.BABY_CANDIDATE)
                out.add(PhotoCategory.PEOPLE)
                recognized = true
            }
            if (matchesLabel(label, PEOPLE_WORDS)) {
                out.add(PhotoCategory.PEOPLE)
                recognized = true
            }
            if (matchesLabel(label, LANDSCAPE_WORDS)) {
                out.add(PhotoCategory.LANDSCAPE)
                recognized = true
            }
            if (matchesLabel(label, FOOD_WORDS)) {
                out.add(PhotoCategory.FOOD)
                recognized = true
            }
            if (matchesLabel(label, PET_WORDS)) {
                out.add(PhotoCategory.PET)
                recognized = true
            }
            if (matchesLabel(label, DOCUMENT_WORDS)) {
                out.add(PhotoCategory.DOCUMENT)
                recognized = true
            }
            if (matchesLabel(label, OBJECT_WORDS)) {
                out.add(PhotoCategory.OBJECT)
                recognized = true
            }
        }
        // Confident but unrecognized labels -> OBJECT (unless the file itself is a screenshot).
        if (!recognized && !isScreenshot && confident.isNotEmpty()) {
            out.add(PhotoCategory.OBJECT)
        }
        if (out.isEmpty()) {
            out.add(PhotoCategory.OTHER)
        }
        // Stable order: enum declaration order.
        return PhotoCategory.values().filter { it in out }.toCollection(LinkedHashSet())
    }

    fun isScreenshot(name: String, relativePath: String): Boolean {
        val text = (relativePath + " " + name).lowercase()
        return text.contains("screenshot") ||
            text.contains("스크린샷") ||
            text.contains("screen_shot") ||
            text.contains("screen-shot") ||
            text.contains("screencap")
    }

    fun isCandidate(category: PhotoCategory): Boolean =
        category == PhotoCategory.BABY_CANDIDATE || category == PhotoCategory.SMILE_CLOSED_EYES

    fun countMap(photos: List<CategoryPhoto>): Map<PhotoCategory, Int> {
        val out = HashMap<PhotoCategory, Int>()
        for (p in photos) for (c in p.categories) out[c] = (out[c] ?: 0) + 1
        return out
    }

    fun bytesMap(photos: List<CategoryPhoto>): Map<PhotoCategory, Long> {
        val out = HashMap<PhotoCategory, Long>()
        for (p in photos) for (c in p.categories) out[c] = (out[c] ?: 0L) + p.bytes.coerceAtLeast(0L)
        return out
    }

    fun totalBytes(photos: List<CategoryPhoto>): Long = photos.sumOf { it.bytes.coerceAtLeast(0L) }

    // Category cards: only categories with at least one photo, most populated first, ties in enum order.
    // coverId is the newest photo in the category (used as the card's representative thumbnail).
    fun summarize(photos: List<CategoryPhoto>): List<CategorySummary> {
        if (photos.isEmpty()) return emptyList()
        val counts = countMap(photos)
        val bytes = bytesMap(photos)
        return PhotoCategory.values()
            .filter { (counts[it] ?: 0) > 0 }
            .map { cat ->
                val cover = photos.filter { cat in it.categories }.maxByOrNull { it.takenAt }?.id
                CategorySummary(cat, counts[cat] ?: 0, bytes[cat] ?: 0L, cover)
            }
            .sortedWith(compareByDescending<CategorySummary> { it.count }.thenBy { it.category.ordinal })
    }

    // null = 전체. Newest first, stable tie-break on modified time then id.
    fun filter(photos: List<CategoryPhoto>, category: PhotoCategory?): List<CategoryPhoto> {
        val list = if (category == null) photos else photos.filter { category in it.categories }
        return list.sortedWith(
            compareByDescending<CategoryPhoto> { it.takenAt }
                .thenByDescending { it.modifiedAt }
                .thenBy { it.id }
        )
    }

    fun selectedBytes(photos: List<CategoryPhoto>, selected: Set<String>): Long =
        photos.filter { it.id in selected }.sumOf { it.bytes.coerceAtLeast(0L) }

    fun percent(confidence: Float): Int = (confidence.coerceIn(0f, 1f) * 100f).roundToInt()

    // Highest label confidence that supports this category, or null when the category came from a face /
    // file name rather than a label (PEOPLE with faces, SMILE_CLOSED_EYES, SCREENSHOT).
    fun confidenceFor(photo: CategoryPhoto, category: PhotoCategory): Float? {
        val words = keywordsFor(category) ?: return null
        val min = if (category == PhotoCategory.BABY_CANDIDATE) BABY_CONFIDENCE else MIN_LABEL_CONFIDENCE
        return photo.labels
            .filter { it.confidence >= min && matchesLabel(normalize(it.text), words) }
            .maxOfOrNull { it.confidence }
    }

    // Lightbox tag text with confidence, e.g. "풍경 83%", "아이 후보 62%", "인물 · 얼굴 2개".
    fun tagText(photo: CategoryPhoto, category: PhotoCategory): String {
        val conf = confidenceFor(photo, category)
        return when (category) {
            PhotoCategory.PEOPLE -> when {
                photo.faceCount > 0 -> "인물 · 얼굴 ${photo.faceCount}개" + (conf?.let { " · 라벨 ${percent(it)}%" } ?: "")
                conf != null -> "인물 ${percent(conf)}%"
                else -> "인물"
            }
            PhotoCategory.BABY_CANDIDATE -> "아이 후보" + (conf?.let { " ${percent(it)}%" } ?: "")
            PhotoCategory.SMILE_CLOSED_EYES -> "눈 감음 · 얼굴 ${photo.faceCount}개"
            PhotoCategory.SCREENSHOT -> "스크린샷 · 파일명 기준"
            else -> category.label + (conf?.let { " ${percent(it)}%" } ?: "")
        }
    }

    private fun keywordsFor(category: PhotoCategory): Set<String>? = when (category) {
        PhotoCategory.PEOPLE -> PEOPLE_WORDS
        PhotoCategory.BABY_CANDIDATE -> BABY_WORDS
        PhotoCategory.LANDSCAPE -> LANDSCAPE_WORDS
        PhotoCategory.FOOD -> FOOD_WORDS
        PhotoCategory.PET -> PET_WORDS
        PhotoCategory.DOCUMENT -> DOCUMENT_WORDS
        PhotoCategory.OBJECT -> OBJECT_WORDS
        else -> null
    }

    private fun normalize(raw: String): String = raw.trim().lowercase()

    // Exact label, whole token, or a multi-word keyword inside a longer label ("Fast food restaurant").
    private fun matchesLabel(label: String, keywords: Set<String>): Boolean {
        if (label in keywords) return true
        val tokens = label.split(' ', '-', '/', ',', '_', '.', '(', ')')
        if (tokens.any { it in keywords }) return true
        return keywords.any { it.contains(' ') && label.contains(it) }
    }
}
