package com.example.app.domain.model

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A small transformer that reads a whole title and its channel, in English, Bangla, Hindi or a mix,
 * and says how much it reads like a lesson. It was fine-tuned on well over 100,000 real video
 * titles. It runs on the phone in plain Kotlin: no extra library, and no title is sent anywhere.
 *
 * The weights are bytes, in the app and in memory.
 */
internal class StudyLanguageModel private constructor(input: DataInputStream) {
    private val layerCount: Int
    private val size: Int
    private val heads: Int
    private val tokenizer: StudyTitleTokenizer
    private val pieceScales: FloatArray
    private val pieceValues: ByteArray
    private val positions: FloatArray
    private val inputNorm: Norm
    private val layers: List<Layer>
    private val output: FloatArray
    private val outputBias: Float

    init {
        require(input.readInt() == MAGIC)
        layerCount = input.readInt()
        size = input.readInt()
        heads = input.readInt()
        val inner = input.readInt()
        val maxLength = input.readInt()
        val pieceCount = input.readInt()
        val pieces = HashMap<String, Int>(pieceCount * 2)
        val scores = FloatArray(pieceCount)
        for (i in 0 until pieceCount) {
            val text = ByteArray(input.readUnsignedShort()).also(input::readFully)
            pieces[String(text, Charsets.UTF_8)] = i
            scores[i] = input.readFloat()
        }
        // The first four are markers, not text.
        tokenizer = StudyTitleTokenizer(HashMap(pieces.filterValues { it > 3 }), scores)
        pieceScales = input.readFloats(pieceCount)
        pieceValues = ByteArray(pieceCount * size).also(input::readFully)
        positions = input.readFloats(maxLength * size)
        inputNorm = Norm(input, size)
        layers = List(layerCount) { Layer(input, size, inner) }
        output = input.readFloats(size)
        outputBias = input.readFloat()
        require(input.readInt() == MAGIC)
    }

    /** Above 0: more likely a lesson. Below 0: more likely something else. */
    fun score(title: String, channel: String): Float = run(encode(title, channel))

    internal fun encode(title: String, channel: String): IntArray = tokenizer.encode(title, channel)

    internal fun run(ids: IntArray): Float {
        val count = ids.size
        var x = FloatArray(count * size)
        for (t in 0 until count) {
            val scale = pieceScales[ids[t]]
            val piece = ids[t] * size
            val at = t * size
            for (i in 0 until size) x[at + i] = pieceValues[piece + i] * scale + positions[at + i]
        }
        inputNorm.apply(x)
        for (layer in layers) x = layer.run(x, count)
        var sum = 0f
        for (i in 0 until size) {
            var mean = 0f
            for (t in 0 until count) mean += x[t * size + i]
            sum += mean / count * output[i]
        }
        return sum + outputBias
    }

    private inner class Layer(input: DataInputStream, size: Int, inner: Int) {
        private val query = Dense(input, size, size)
        private val key = Dense(input, size, size)
        private val value = Dense(input, size, size)
        private val mix = Dense(input, size, size)
        private val mixNorm = Norm(input, size)
        private val widen = Dense(input, size, inner)
        private val narrow = Dense(input, inner, size)
        private val outNorm = Norm(input, size)

        fun run(x: FloatArray, count: Int): FloatArray {
            val attended = mix.apply(attend(query.apply(x, count), key.apply(x, count), value.apply(x, count), count), count)
            for (i in x.indices) attended[i] += x[i]
            mixNorm.apply(attended)
            val wide = widen.apply(attended, count)
            if (!StudyMath.available || !StudyMath.curve(wide, geluTable, GELU_LIMIT, GELU_STEPS)) {
                for (i in wide.indices) wide[i] = gelu(wide[i])
            }
            val out = narrow.apply(wide, count)
            for (i in out.indices) out[i] += attended[i]
            outNorm.apply(out)
            return out
        }

        private fun attend(q: FloatArray, k: FloatArray, v: FloatArray, count: Int): FloatArray {
            val out = FloatArray(count * size)
            if (StudyMath.available && StudyMath.attend(q, k, v, out, count, size, heads)) return out
            val width = size / heads
            val scale = 1f / sqrt(width.toFloat())
            inParallel(heads) { head ->
                val weights = FloatArray(count)
                val offset = head * width
                for (t in 0 until count) {
                    val from = t * size + offset
                    var top = Float.NEGATIVE_INFINITY
                    for (s in 0 until count) {
                        val to = s * size + offset
                        var dot = 0f
                        for (i in 0 until width) dot += q[from + i] * k[to + i]
                        weights[s] = dot * scale
                        if (weights[s] > top) top = weights[s]
                    }
                    var total = 0f
                    for (s in 0 until count) {
                        weights[s] = exp(weights[s] - top)
                        total += weights[s]
                    }
                    for (s in 0 until count) {
                        val weight = weights[s] / total
                        val to = s * size + offset
                        for (i in 0 until width) out[from + i] += weight * v[to + i]
                    }
                }
            }
            return out
        }
    }

    /**
     * Weights stay the bytes they are stored as, one row per output value, and each word's input is
     * rounded to bytes as well. Multiplying bytes is the fastest thing the small cores of a phone can
     * do, and it needs a quarter of the memory. [StudyMath] does it several times faster still.
     */
    private class Dense(input: DataInputStream, private val from: Int, private val to: Int) {
        private val scales = input.readFloats(from)
        private val rows: Array<ByteArray>
        private val nativeRows: ByteBuffer?
        private val bias: FloatArray

        init {
            val read = Array(to) { ByteArray(from) }
            val column = ByteArray(to)
            for (i in 0 until from) {
                input.readFully(column)
                for (j in 0 until to) read[j][i] = column[j]
            }
            // Only one of the two copies is kept.
            nativeRows = if (StudyMath.available && from % 16 == 0) {
                ByteBuffer.allocateDirect(from * to).also { buffer -> read.forEach(buffer::put) }
            } else null
            rows = if (nativeRows == null) read else emptyArray()
            bias = input.readFloats(to)
        }

        /** Each row of weights is used for a whole group of words before the next one is fetched. */
        fun apply(x: FloatArray, count: Int): FloatArray {
            val out = FloatArray(count * to)
            inParallel((count + WORDS_TOGETHER - 1) / WORDS_TOGETHER) { group ->
                val first = group * WORDS_TOGETHER
                val words = minOf(WORDS_TOGETHER, count - first)
                if (nativeRows != null) {
                    check(StudyMath.multiply(nativeRows, scales, bias, x, out, from, to, first, words))
                    return@inParallel
                }
                val steps = FloatArray(words)
                val rounded = Array(words) { ByteArray(from) }
                for (w in 0 until words) steps[w] = round(x, (first + w) * from, rounded[w])
                for (j in 0 until to) {
                    val row = rows[j]
                    for (w in 0 until words) {
                        out[(first + w) * to + j] = bias[j] + steps[w] * multiply(row, rounded[w])
                    }
                }
            }
            return out
        }

        private fun round(x: FloatArray, at: Int, into: ByteArray): Float {
            var top = 1e-9f
            for (i in 0 until from) top = maxOf(top, abs(x[at + i] * scales[i]))
            val step = top / 127f
            for (i in 0 until from) into[i] = (x[at + i] * scales[i] / step).roundToInt().toByte()
            return step
        }

        private fun multiply(a: ByteArray, b: ByteArray): Int {
            var sum = 0
            for (i in 0 until from) sum += a[i] * b[i]
            return sum
        }
    }

    private class Norm(input: DataInputStream, private val size: Int) {
        private val scale = input.readFloats(size)
        private val shift = input.readFloats(size)

        fun apply(x: FloatArray) {
            if (StudyMath.available && StudyMath.norm(x, scale, shift, size)) return
            for (at in x.indices step size) {
                var mean = 0f
                for (i in 0 until size) mean += x[at + i]
                mean /= size
                var spread = 0f
                for (i in 0 until size) spread += (x[at + i] - mean) * (x[at + i] - mean)
                val factor = 1f / sqrt(spread / size + 1e-12f)
                for (i in 0 until size) x[at + i] = (x[at + i] - mean) * factor * scale[i] + shift[i]
            }
        }
    }

    companion object {
        private const val MAGIC = 0x53474C4D
        private const val WORDS_TOGETHER = 8

        fun load(stream: InputStream): StudyLanguageModel =
            DataInputStream(stream.buffered(1 shl 16)).use(::StudyLanguageModel)

        /** Each index writes its own part of the result, so in Kotlin the phone's cores can share them. */
        private inline fun inParallel(count: Int, crossinline work: (Int) -> Unit) {
            // With the vector instructions one core is done before the others have even started.
            if (StudyMath.available) {
                for (i in 0 until count) work(i)
            } else {
                IntStream.range(0, count).parallel().forEach { work(it) }
            }
        }

        private fun DataInputStream.readFloats(count: Int): FloatArray {
            val bytes = ByteArray(count * 4).also(::readFully)
            return FloatArray(count).also { ByteBuffer.wrap(bytes).asFloatBuffer().get(it) }
        }

        // x * Φ(x), read from a table; outside it the curve is flat or straight.
        private const val GELU_LIMIT = 6f
        private const val GELU_STEPS = 256
        private val geluTable = FloatArray((GELU_LIMIT * 2 * GELU_STEPS).toInt() + 2) {
            val x = it / GELU_STEPS.toDouble() - GELU_LIMIT
            (x * 0.5 * (1 + erf(x / sqrt(2.0)))).toFloat()
        }

        private fun gelu(x: Float): Float {
            if (x >= GELU_LIMIT) return x
            if (x <= -GELU_LIMIT) return 0f
            val at = (x + GELU_LIMIT) * GELU_STEPS
            val index = at.toInt()
            return geluTable[index] + (geluTable[index + 1] - geluTable[index]) * (at - index)
        }

        /** Numerical Recipes erfc approximation, good to 1.2e-7. */
        private fun erf(x: Double): Double {
            val t = 1 / (1 + 0.5 * abs(x))
            val c = doubleArrayOf(
                -1.26551223, 1.00002368, 0.37409196, 0.09678418, -0.18628806,
                0.27886807, -1.13520398, 1.48851587, -0.82215223, 0.17087277
            )
            var sum = 0.0
            for (i in c.indices.reversed()) sum = sum * t + c[i]
            val erfc = t * exp(-x * x + sum)
            return if (x >= 0) 1 - erfc else erfc - 1
        }
    }
}
