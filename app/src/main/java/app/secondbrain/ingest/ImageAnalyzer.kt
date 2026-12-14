package app.secondbrain.ingest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Category
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageclassifier.ImageClassifier
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class ImageAnalysis(
    /** Everything read, so any word can be searched for. */
    val text: String?,
    val labels: List<String>,
    val failed: Boolean,
    /** The part of [text] worth showing and tagging. */
    val keyText: String = text.orEmpty(),
) {
    companion object {
        private const val MAX_LABELS = 30

        /** Several photos read as one post. */
        fun combine(all: List<ImageAnalysis>): ImageAnalysis {
            fun join(parts: List<String>) = parts.filter { it.isNotBlank() }.distinct().joinToString("\n")
            // Taken in turns, so a later photo is not crowded out by the first.
            val longest = all.maxOfOrNull { it.labels.size } ?: 0
            val labels = (0 until longest).flatMap { i -> all.mapNotNull { it.labels.getOrNull(i) } }
            return ImageAnalysis(
                text = join(all.mapNotNull { it.text }).ifEmpty { null },
                labels = labels.distinct().take(MAX_LABELS),
                failed = all.any { it.failed },
                keyText = join(all.map { it.keyText }),
            )
        }
    }
}

/**
 * On-device reading of a photo with bundled models, all small and discriminative (nothing generative,
 * no network): ML Kit for text and broad labels, and MediaPipe for locating objects (such as a book
 * in a hand) and naming them from a much longer list.
 */
@Singleton
class ImageAnalyzer @Inject constructor(@ApplicationContext private val context: Context) {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val labeler by lazy {
        ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build())
    }
    private val detector by lazy {
        ObjectDetector.createFromOptions(
            context,
            ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(OBJECTS_MODEL).build())
                .setScoreThreshold(0.3f)
                .setMaxResults(10)
                .build(),
        )
    }
    private val classifier by lazy {
        ImageClassifier.createFromOptions(
            context,
            ImageClassifier.ImageClassifierOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(SCENES_MODEL).build())
                // Below this it guesses: a concert poster passes for a book jacket.
                .setScoreThreshold(0.4f)
                .setMaxResults(5)
                .build(),
        )
    }

    /** The MediaPipe tasks are not safe to call from two threads at once. */
    private val vision = Mutex()

    suspend fun analyze(path: String): ImageAnalysis = withContext(Dispatchers.Default) {
        val bitmap = decode(path) ?: return@withContext ImageAnalysis(null, emptyList(), failed = true)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            var failed = false
            suspend fun <T> attempt(block: suspend () -> T): T? = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Includes a native library that won't load: fewer tags, never a lost capture.
                failed = true
                null
            }

            val read = attempt { recognizer.process(image).await() }
            val general = attempt { labeler.process(image).await().map { Seen(it.text, it.confidence) } }.orEmpty()
            val (objects, scenes) = attempt { vision.withLock { look(bitmap) } } ?: (emptyList<Seen>() to emptyList())
            ImageAnalysis(
                text = read?.text?.trim()?.takeIf { it.isNotEmpty() },
                labels = PhotoLabels.merge(objects, scenes, general),
                failed = failed,
                keyText = read?.let { PhotoText.pick(lines(it)) }.orEmpty(),
            )
        } finally {
            bitmap.recycle()
        }
    }

    /** Finds objects, then names the whole photo and a close-up of each of the largest finds. */
    private fun look(bitmap: Bitmap): Pair<List<Seen>, List<Seen>> {
        val found = detector.detect(BitmapImageBuilder(bitmap).build()).detections()
        // A book half hidden by a hand scores low, so books are believed sooner than other things.
        val objects = found.mapNotNull { it.categories().firstOrNull()?.toSeen() }
            .filter { it.name == "book" || it.confidence >= OBJECT_CONFIDENCE }

        val scenes = classify(bitmap).toMutableList()
        found.filter { it.categories().firstOrNull()?.categoryName() != "person" }
            .sortedByDescending { it.boundingBox().width() * it.boundingBox().height() }
            .take(CLOSE_UPS)
            .forEach { detection ->
                val box = detection.boundingBox()
                val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
                val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
                val width = box.width().toInt().coerceAtMost(bitmap.width - left)
                val height = box.height().toInt().coerceAtMost(bitmap.height - top)
                if (width < MIN_CLOSE_UP || height < MIN_CLOSE_UP) return@forEach
                val crop = Bitmap.createBitmap(bitmap, left, top, width, height)
                scenes += classify(crop)
                if (crop !== bitmap) crop.recycle()
            }
        return objects to scenes
    }

    private fun classify(bitmap: Bitmap): List<Seen> =
        classifier.classify(BitmapImageBuilder(bitmap).build()).classificationResult()
            .classifications().firstOrNull()?.categories().orEmpty().map { it.toSeen() }

    private fun Category.toSeen() = Seen(categoryName(), score())

    private fun lines(text: Text): List<ReadLine> = text.textBlocks.flatMap { it.lines }.map { line ->
        // The left edge of the corner points gives the lettering height even when the line is tilted.
        val corners = line.cornerPoints
        val height = if (corners != null && corners.size == 4) {
            hypot((corners[3].x - corners[0].x).toFloat(), (corners[3].y - corners[0].y).toFloat())
        } else {
            line.boundingBox?.height()?.toFloat() ?: 0f
        }
        ReadLine(line.text, height, line.confidence)
    }

    private fun decode(path: String): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            // MediaPipe only takes this layout.
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(path, options) ?: return null
        val degrees = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
    }.getOrNull()

    private companion object {
        const val MAX_SIDE = 2048
        const val OBJECTS_MODEL = "models/objects.tflite"
        const val SCENES_MODEL = "models/scenes.tflite"
        const val CLOSE_UPS = 3
        const val MIN_CLOSE_UP = 64
        const val OBJECT_CONFIDENCE = 0.4f
    }
}
