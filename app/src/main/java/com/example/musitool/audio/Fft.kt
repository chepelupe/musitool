package com.example.musitool.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object Fft {
    /** FFT radix-2 en el lugar. El tamaño debe ser potencia de 2. */
    fun transform(re: FloatArray, im: FloatArray) {
        val n = re.size

        // Reordenamiento por inversión de bits
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        // Mariposas
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wRe = cos(angle)
            val wIm = sin(angle)
            val half = len / 2
            var i = 0
            while (i < n) {
                var curRe = 1.0
                var curIm = 0.0
                for (k in 0 until half) {
                    val a = i + k
                    val b = a + half
                    val tRe = (re[b] * curRe - im[b] * curIm).toFloat()
                    val tIm = (re[b] * curIm + im[b] * curRe).toFloat()
                    re[b] = re[a] - tRe
                    im[b] = im[a] - tIm
                    re[a] += tRe
                    im[a] += tIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}