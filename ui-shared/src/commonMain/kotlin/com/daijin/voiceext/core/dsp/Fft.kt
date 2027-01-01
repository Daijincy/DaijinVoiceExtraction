package com.daijin.voiceext.core.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 纯 Kotlin FFT，支持 2^k 与 3·2^k 长度（覆盖 MDX 的 n_fft=6144）。
 * 非 2 幂长度用 radix-3 首级分解 + 3 路 2 幂 FFT 组合，避免 Bluestein 的高开销。
 */
object Fft {

    /**
     * radix-3 旋转因子缓存：table[2r][k]=cos、table[2r+1][k]=sin，按长度 n 缓存。
     * 实际只用到 6144 这一档；单槽缓存引用赋值原子，偶发并发重复计算无害。
     */
    private var cachedRadix3: Pair<Int, Array<DoubleArray>>? = null

    private fun radix3Table(n: Int): Array<DoubleArray> {
        cachedRadix3?.let { if (it.first == n) return it.second }
        val t = Array(6) { DoubleArray(n) }
        for (r in 0 until 3) {
            for (k in 0 until n) {
                val ang = -2.0 * PI * r * k / n
                t[2 * r][k] = cos(ang)
                t[2 * r + 1][k] = sin(ang)
            }
        }
        cachedRadix3 = n to t
        return t
    }

    /** 原地正向 FFT。 */
    fun forward(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n == im.size && n > 0) { "bad size" }
        if (n and (n - 1) == 0) {
            pow2(re, im)
            return
        }
        if (n % 3 == 0) {
            val m = n / 3
            require(m and (m - 1) == 0) { "unsupported FFT size $n" }
            radix3(re, im, m)
            return
        }
        throw IllegalArgumentException("unsupported FFT size $n")
    }

    /** 原地逆 FFT（共轭法），含 1/N 归一。 */
    fun inverse(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        for (i in 0 until n) im[i] = -im[i]
        forward(re, im)
        val inv = 1.0 / n
        for (i in 0 until n) {
            re[i] *= inv
            im[i] = -im[i] * inv
        }
    }

    private fun pow2(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        if (n == 1) return
        // 位反转变换
        var j = 0
        for (i in 0 until n - 1) {
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
            var k = n shr 1
            while (k <= j) {
                j -= k
                k = k shr 1
            }
            j += k
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var curR = 1.0
                var curI = 0.0
                for (k in 0 until half) {
                    val aR = re[i + k]
                    val aI = im[i + k]
                    val bR = re[i + k + half] * curR - im[i + k + half] * curI
                    val bI = re[i + k + half] * curI + im[i + k + half] * curR
                    re[i + k] = aR + bR
                    im[i + k] = aI + bI
                    re[i + k + half] = aR - bR
                    im[i + k + half] = aI - bI
                    val nextR = curR * wr - curI * wi
                    curI = curR * wi + curI * wr
                    curR = nextR
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** DIT radix-3：X[k] = Σ_r W_N^{rk} · FFT_m(x[3j+r])[k mod m] */
    private fun radix3(re: DoubleArray, im: DoubleArray, m: Int) {
        val n = re.size
        val ar = Array(3) { DoubleArray(m) }
        val ai = Array(3) { DoubleArray(m) }
        for (r in 0 until 3) {
            for (j in 0 until m) {
                ar[r][j] = re[3 * j + r]
                ai[r][j] = im[3 * j + r]
            }
            pow2(ar[r], ai[r])
        }
        val tw = radix3Table(n)
        for (k in 0 until n) {
            val km = k % m
            var sr = 0.0
            var si = 0.0
            for (r in 0 until 3) {
                val wr = tw[2 * r][k]
                val wi = tw[2 * r + 1][k]
                sr += wr * ar[r][km] - wi * ai[r][km]
                si += wr * ai[r][km] + wi * ar[r][km]
            }
            re[k] = sr
            im[k] = si
        }
    }
}