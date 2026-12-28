// The arithmetic of StudyLanguageModel, with the vector instructions of the phone's processor.
// Same arithmetic as the Kotlin version, which is used when this library cannot be loaded.
// Build: cpp/build.sh (the finished libraries are in src/main/jniLibs, so Gradle needs no NDK).
#include <jni.h>
#include <math.h>
#include <stdint.h>
#include <string.h>

#if defined(__ARM_NEON)
#include <arm_neon.h>
#elif defined(__SSE4_1__)
#include <smmintrin.h>
#endif
#if defined(__aarch64__)
#include <sys/auxv.h>
#endif

namespace {

constexpr int kMaxWords = 8;
constexpr int kMaxFrom = 1536;

/** One row of weights times one word. [n] is a multiple of 16. */
typedef void (*RowTimesWords)(const int8_t *row, const int8_t *words, int n, int count, int32_t *sums);

#if defined(__ARM_NEON)
inline int32_t total(int32x4_t v) {
#if defined(__aarch64__)
    return vaddvq_s32(v);
#else
    int32x2_t half = vadd_s32(vget_low_s32(v), vget_high_s32(v));
    return vget_lane_s32(vpadd_s32(half, half), 0);
#endif
}

// Two products of bytes always fit in 16 bits here, because no input byte is below -127.
inline int32x4_t add(int32x4_t sum, int8x16_t a, int8x16_t b) {
    int16x8_t p = vmull_s8(vget_low_s8(a), vget_low_s8(b));
    p = vmlal_s8(p, vget_high_s8(a), vget_high_s8(b));
    return vpadalq_s16(sum, p);
}

void plain(const int8_t *row, const int8_t *words, int n, int count, int32_t *sums) {
    int w = 0;
    for (; w + 4 <= count; w += 4) {
        const int8_t *b = words + (size_t) w * n;
        int32x4_t s0 = vdupq_n_s32(0), s1 = s0, s2 = s0, s3 = s0;
        for (int i = 0; i < n; i += 16) {
            int8x16_t a = vld1q_s8(row + i);
            s0 = add(s0, a, vld1q_s8(b + i));
            s1 = add(s1, a, vld1q_s8(b + n + i));
            s2 = add(s2, a, vld1q_s8(b + 2 * n + i));
            s3 = add(s3, a, vld1q_s8(b + 3 * n + i));
        }
        sums[w] = total(s0); sums[w + 1] = total(s1); sums[w + 2] = total(s2); sums[w + 3] = total(s3);
    }
    for (; w < count; w++) {
        const int8_t *b = words + (size_t) w * n;
        int32x4_t s = vdupq_n_s32(0);
        for (int i = 0; i < n; i += 16) s = add(s, vld1q_s8(row + i), vld1q_s8(b + i));
        sums[w] = total(s);
    }
}
#elif defined(__SSE4_1__)
void plain(const int8_t *row, const int8_t *words, int n, int count, int32_t *sums) {
    for (int w = 0; w < count; w++) {
        const int8_t *b = words + (size_t) w * n;
        __m128i s = _mm_setzero_si128();
        for (int i = 0; i < n; i += 8) {
            __m128i x = _mm_cvtepi8_epi16(_mm_loadl_epi64((const __m128i *) (row + i)));
            __m128i y = _mm_cvtepi8_epi16(_mm_loadl_epi64((const __m128i *) (b + i)));
            s = _mm_add_epi32(s, _mm_madd_epi16(x, y));
        }
        s = _mm_hadd_epi32(s, s);
        sums[w] = _mm_cvtsi128_si32(_mm_hadd_epi32(s, s));
    }
}
#else
void plain(const int8_t *row, const int8_t *words, int n, int count, int32_t *sums) {
    for (int w = 0; w < count; w++) {
        int32_t s = 0;
        for (int i = 0; i < n; i++) s += row[i] * words[(size_t) w * n + i];
        sums[w] = s;
    }
}
#endif

#if defined(__aarch64__)
// Phones from about 2018 on have an instruction for exactly this.
__attribute__((target("dotprod")))
void dot(const int8_t *row, const int8_t *words, int n, int count, int32_t *sums) {
    int w = 0;
    for (; w + 4 <= count; w += 4) {
        const int8_t *b = words + (size_t) w * n;
        int32x4_t s0 = vdupq_n_s32(0), s1 = s0, s2 = s0, s3 = s0;
        for (int i = 0; i < n; i += 16) {
            int8x16_t a = vld1q_s8(row + i);
            s0 = vdotq_s32(s0, a, vld1q_s8(b + i));
            s1 = vdotq_s32(s1, a, vld1q_s8(b + n + i));
            s2 = vdotq_s32(s2, a, vld1q_s8(b + 2 * n + i));
            s3 = vdotq_s32(s3, a, vld1q_s8(b + 3 * n + i));
        }
        sums[w] = vaddvq_s32(s0); sums[w + 1] = vaddvq_s32(s1);
        sums[w + 2] = vaddvq_s32(s2); sums[w + 3] = vaddvq_s32(s3);
    }
    for (; w < count; w++) {
        const int8_t *b = words + (size_t) w * n;
        int32x4_t s = vdupq_n_s32(0);
        for (int i = 0; i < n; i += 16) s = vdotq_s32(s, vld1q_s8(row + i), vld1q_s8(b + i));
        sums[w] = vaddvq_s32(s);
    }
}
#endif

RowTimesWords choose() {
#if defined(__aarch64__)
    if (getauxval(AT_HWCAP) & (1UL << 20)) return dot;  // HWCAP_ASIMDDP
#endif
    return plain;
}

const RowTimesWords rowTimesWords = choose();

/** Rounds one word's numbers to bytes, the largest to 127; gives the size of one step. */
float roundWord(const float *x, const float *scales, int n, int8_t *into) {
    float scaled[kMaxFrom];
    float top = 1e-9f;
    for (int i = 0; i < n; i++) scaled[i] = x[i] * scales[i];
    for (int i = 0; i < n; i++) { float a = fabsf(scaled[i]); top = a > top ? a : top; }
    const float step = top / 127.0f;
    for (int i = 0; i < n; i++) into[i] = (int8_t) (int32_t) floorf(scaled[i] / step + 0.5f);
    return step;
}

}  // namespace

/** Words first until first + words of x (each [from] numbers) times the weights, into out. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_app_domain_model_StudyMath_multiply(
        JNIEnv *env, jobject, jobject weights, jfloatArray scales, jfloatArray bias,
        jfloatArray x, jfloatArray out, jint from, jint to, jint first, jint words) {
    if (words < 1 || words > kMaxWords || from > kMaxFrom || from % 16 != 0 || first < 0) return JNI_FALSE;
    const auto *rows = (const int8_t *) env->GetDirectBufferAddress(weights);
    if (rows == nullptr || env->GetDirectBufferCapacity(weights) < (jlong) from * to) return JNI_FALSE;
    if (env->GetArrayLength(scales) < from || env->GetArrayLength(bias) < to ||
        env->GetArrayLength(x) < (first + words) * from || env->GetArrayLength(out) < (first + words) * to) return JNI_FALSE;

    alignas(16) int8_t rounded[kMaxWords * kMaxFrom];
    float steps[kMaxWords];
    auto *s = (float *) env->GetPrimitiveArrayCritical(scales, nullptr);
    auto *b = (float *) env->GetPrimitiveArrayCritical(bias, nullptr);
    auto *in = (float *) env->GetPrimitiveArrayCritical(x, nullptr);
    auto *result = (float *) env->GetPrimitiveArrayCritical(out, nullptr);
    const bool ready = s && b && in && result;
    if (ready) {
        for (int w = 0; w < words; w++) {
            steps[w] = roundWord(in + (size_t) (first + w) * from, s, from, rounded + (size_t) w * from);
        }
        int32_t sums[kMaxWords];
        for (int j = 0; j < to; j++) {
            rowTimesWords(rows + (size_t) j * from, rounded, from, words, sums);
            for (int w = 0; w < words; w++) result[(size_t) (first + w) * to + j] = b[j] + steps[w] * (float) sums[w];
        }
    }
    if (result) env->ReleasePrimitiveArrayCritical(out, result, 0);
    if (in) env->ReleasePrimitiveArrayCritical(x, in, JNI_ABORT);
    if (b) env->ReleasePrimitiveArrayCritical(bias, b, JNI_ABORT);
    if (s) env->ReleasePrimitiveArrayCritical(scales, s, JNI_ABORT);
    return ready ? JNI_TRUE : JNI_FALSE;
}

namespace {

/** The numbers of a Java array while in scope. No other JNI call may be made meanwhile. */
struct Numbers {
    JNIEnv *env; jfloatArray array; jint mode; float *at;
    Numbers(JNIEnv *env, jfloatArray array, jint mode)
        : env(env), array(array), mode(mode), at((float *) env->GetPrimitiveArrayCritical(array, nullptr)) {}
    ~Numbers() { if (at) env->ReleasePrimitiveArrayCritical(array, at, mode); }
};

}  // namespace

/** Every word looks at every word: out = softmax(q * k) * v, for each head on its own. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_app_domain_model_StudyMath_attend(
        JNIEnv *env, jobject, jfloatArray query, jfloatArray key, jfloatArray value, jfloatArray out,
        jint count, jint size, jint heads) {
    constexpr int kMaxCount = 512;
    if (count < 1 || count > kMaxCount || heads < 1 || size < heads || size % heads != 0) return JNI_FALSE;
    const jint need = count * size;
    if (env->GetArrayLength(query) < need || env->GetArrayLength(key) < need ||
        env->GetArrayLength(value) < need || env->GetArrayLength(out) < need) return JNI_FALSE;
    Numbers q(env, query, JNI_ABORT), k(env, key, JNI_ABORT), v(env, value, JNI_ABORT), o(env, out, 0);
    if (!q.at || !k.at || !v.at || !o.at) return JNI_FALSE;
    const int width = size / heads;
    const float scale = 1.0f / sqrtf((float) width);
    float weights[kMaxCount];
    memset(o.at, 0, sizeof(float) * need);
    for (int h = 0; h < heads; h++) {
        for (int t = 0; t < count; t++) {
            const float *from = q.at + (size_t) t * size + h * width;
            float *into = o.at + (size_t) t * size + h * width;
            float top = -1e30f;
            for (int s = 0; s < count; s++) {
                const float *to = k.at + (size_t) s * size + h * width;
                float dot = 0;
                for (int i = 0; i < width; i++) dot += from[i] * to[i];
                weights[s] = dot * scale;
                top = weights[s] > top ? weights[s] : top;
            }
            float all = 0;
            for (int s = 0; s < count; s++) { weights[s] = expf(weights[s] - top); all += weights[s]; }
            for (int s = 0; s < count; s++) {
                const float weight = weights[s] / all;
                const float *to = v.at + (size_t) s * size + h * width;
                for (int i = 0; i < width; i++) into[i] += weight * to[i];
            }
        }
    }
    return JNI_TRUE;
}

/** x = (x - mean) / spread * scale + shift, for each word. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_app_domain_model_StudyMath_norm(
        JNIEnv *env, jobject, jfloatArray x, jfloatArray scale, jfloatArray shift, jint size) {
    const jint length = env->GetArrayLength(x);
    if (size < 1 || length % size != 0 || env->GetArrayLength(scale) < size || env->GetArrayLength(shift) < size) return JNI_FALSE;
    Numbers a(env, x, 0), s(env, scale, JNI_ABORT), b(env, shift, JNI_ABORT);
    if (!a.at || !s.at || !b.at) return JNI_FALSE;
    for (int at = 0; at < length; at += size) {
        float *w = a.at + at;
        float mean = 0, spread = 0;
        for (int i = 0; i < size; i++) mean += w[i];
        mean /= (float) size;
        for (int i = 0; i < size; i++) spread += (w[i] - mean) * (w[i] - mean);
        const float factor = 1.0f / sqrtf(spread / (float) size + 1e-12f);
        for (int i = 0; i < size; i++) w[i] = (w[i] - mean) * factor * s.at[i] + b.at[i];
    }
    return JNI_TRUE;
}

/** The curve from StudyLanguageModel.gelu, read from the same table. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_app_domain_model_StudyMath_curve(
        JNIEnv *env, jobject, jfloatArray x, jfloatArray table, jfloat limit, jint steps) {
    const jint length = env->GetArrayLength(x);
    if (env->GetArrayLength(table) < (jint) (limit * 2 * steps) + 2) return JNI_FALSE;
    Numbers a(env, x, 0), t(env, table, JNI_ABORT);
    if (!a.at || !t.at) return JNI_FALSE;
    for (int i = 0; i < length; i++) {
        const float v = a.at[i];
        if (v >= limit) continue;
        if (!(v > -limit)) { a.at[i] = 0; continue; }
        const float at = (v + limit) * (float) steps;
        const int index = (int) at;
        a.at[i] = t.at[index] + (t.at[index + 1] - t.at[index]) * (at - (float) index);
    }
    return JNI_TRUE;
}
