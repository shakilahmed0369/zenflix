package com.zenflix.core.network.manga

import okhttp3.HttpUrl
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * Request signer and `x-enc: 3` response decryptor for the Comix API (`comix.li`).
 *
 * Comix signs API requests with `_=<kid>~<base64url>` derived from a double SHA-256 compression
 * using site-specific initialization vectors and XORs/deflates encrypted JSON bodies against a
 * 1024-byte mask. [BUILTIN] holds the active site key material and [parseCaptured] parses keys
 * extracted dynamically from `secure-*.js` when a built-in key retires.
 */
class ComixSiteKey private constructor(
    val id: String,
    private val inner: IntArray,
    private val outer: IntArray,
    private val mask: ByteArray
) {

    fun sign(url: HttpUrl): String {
        val payload = (SIGNED_PREFIX + canonical(url)).toByteArray(Charsets.UTF_8)
        val digest = compress(outer, compress(inner, payload))
        val encoded = digest.toByteString(0, 12).base64Url().trimEnd('=')
        return "$id~$encoded"
    }

    fun decrypt(data: ByteArray): String {
        require(data.size >= 2) { "Encrypted Comix response is too short" }
        val start = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        val rotation = start % MASK_SIZE
        val deflated = ByteArray(data.size - 2) { i ->
            (data[i + 2].toInt() xor mask[(rotation + i) % MASK_SIZE].toInt()).toByte()
        }
        return inflateRaw(deflated).toString(Charsets.UTF_8)
    }

    private class Param(
        val base: String,
        val nested: String,
        val index: Int,
        val text: String
    )

    companion object {
        private const val MASK_SIZE = 1024
        private const val IV_BYTES = 32
        const val MATERIAL_SIZE = IV_BYTES * 2 + MASK_SIZE
        private const val SIGNED_PREFIX = "z|"

        private const val BUILTIN_KID = "byd"
        private const val BUILTIN_MATERIAL_B64 =
            "Px9W+m+muSDaSdZ43OKJmV3CE0hSLqDzAhfeftgzTNpHDfDnGr3gqKa0HhYDYZl1I4TIejfbSnKTogTyJaTF" +
                "vlpuKv18AiPniuYwM/DQgLO07HKOwa0g66y5eUhN/YPSUfztp/9oLY+hDqyEqrMiuktLP1ns3JewsnZx" +
                "eOg1M4SlpT144S8oSvWVp6M64gFimAzWu+tQWOtzV/cywZrXPHqLplMNpTFVoVXmG3tBN+YAbJ2LNj/UZ" +
                "3N/lOdWfLSY5m+2xYThhsMMfcgf0e/KDV7OPeqAj1eoFnAkv0aMgLUM//d7qN8fzRHeGaLAG/tMqc665" +
                "rUGXdsO+3Vmhtwnsk/yXRka1fYQAGIoxK5McdadFIrqSulHDgAZfkRBOiJz5nX5AGRQIvRZFKvUi6cqTA" +
                "bCJdJwOU4OF0M1YSWpL1FJBXFtKZ14R+e8T4moT9eP4uXfJcexdW7DI+ijB4ubnjS8OOfwzA/LidsL0A" +
                "Tg2AgNdiV8KU6vI1foZdRh/SlsgIdxmwnF7789QK+7rF/FUXJAEAgNAZ5uCmAtJn1WDuGrh3Ye6Gnjew" +
                "c5FuXg47rL89tteiSwg0Lj7gnzsPbV2RkYT+ES6pGo/lC/Bp8ep8EdZtqzNojFMlwhAEuiCBwoSbQaqx" +
                "84P2cAANhI2NwV4ACMmjojv2C7o2FrygXyb7cvMAtlvXv+0ZiyDWffSkJcm4cmMNgdshJxE6kpnG8I+R" +
                "97JQqhF8EOSzfBvaRoJqZRDPPQoqLT/8A5ceUXaecA2vBjpc2loYTGCg2PbbXDBUz6t8RR3igl+pRI5Q" +
                "udY4WlC/5PyPDuht0HsFg50NW7lDbJR7fo9com98rbaw97dyhDbjGI45lu/t9Kjic32GKcHgRZ9tSNLQ" +
                "DWiQXOpDGfFpUdVDwdLlohGKdg/eYXsAYkrtEAGQ0zuRH3aFKKKNpRnafExyqR2/uAGkckbr1y7FdSJX" +
                "ZcS8B0qU6tsRpC+Thh6j+dNSNVUgvMef0myZYGjRdhtoCGe/E9JSX28s8Tuo6VZuI5xDEyPaK5bv6sG7" +
                "0hjNP3Ip/b8FgOZYMBbCgAt5oEDbfWhOMH0zKR6S+pMHrfQU11+BVD5/Z9AhSTTnMTtz4FtxGNtQmZRq" +
                "PDepG6hshStKA8hrOaaeobvaFIx8ePS8dZZJshdAc3oBYlNKCmz+VguuG0GEGNDDXxBt9k0ak8a9AIIy" +
                "RSxN9yp+xrd5zqUxd4rH7U6t76q+8deDNTOr9vydvo5i5cjFEKaALLaVbdTzIZ9kGIMyn6Lr/ryga7h9" +
                "uDIKHKjrgiP7ps7ZxCVjCAvI4LkNmpMKiD50YEdu+azB+MUGIxeidj+DrhY0S+nZ7k4QDJzC2lq7Crkg" +
                "NqUvtrgjNBzhtw8QyHgMxZrHMAlFjFmSlXoejECrUbWxUOztKGb3EnBd3sG8iQFEvsN5XRvcYnP3zA8c" +
                "qjH9M="

        val BUILTIN: ComixSiteKey by lazy {
            val material = BUILTIN_MATERIAL_B64.decodeBase64()?.toByteArray()
                ?: error("Invalid built-in Comix site key material")
            of(BUILTIN_KID, material)
        }

        fun of(id: String, material: ByteArray): ComixSiteKey {
            require(id.isNotBlank()) { "Comix site key id must not be blank" }
            require(material.size >= MATERIAL_SIZE) {
                "Expected $MATERIAL_SIZE bytes of Comix site key material, got ${material.size}"
            }
            val words = { from: Int -> IntArray(8) { readIntBigEndian(material, from + it * 4) } }
            return ComixSiteKey(
                id = id,
                inner = words(0),
                outer = words(IV_BYTES),
                mask = material.copyOfRange(IV_BYTES * 2, MATERIAL_SIZE)
            )
        }

        fun parseCaptured(payload: String): ComixSiteKey? {
            val parts = payload.split(',')
            if (parts.size != MATERIAL_SIZE + 1) return null
            val kid = parts.first().trim().takeIf { it.isNotEmpty() } ?: return null
            val bytes = ByteArray(MATERIAL_SIZE)
            for (i in 0 until MATERIAL_SIZE) {
                val value = parts[i + 1].trim().toIntOrNull() ?: return null
                bytes[i] = value.toByte()
            }
            return of(kid, bytes)
        }

        private fun canonical(url: HttpUrl): String {
            val path = url.encodedPath.removePrefix("/api/v1")
            val indexes = HashMap<String, Int>()
            val params = (0 until url.querySize)
                .filter { url.queryParameterName(it) != "_" }
                .map { i ->
                    val name = url.queryParameterName(i)
                    val value = url.queryParameterValue(i).orEmpty()
                    val base = name.substringBefore('[')
                    if (name.endsWith("[]")) {
                        val index = indexes[base] ?: 0
                        indexes[base] = index + 1
                        Param(base, "", index, "$base[$index]=$value")
                    } else {
                        Param(base, name.removePrefix(base), 0, "$name=$value")
                    }
                }
                .sortedWith(compareBy(Param::base, Param::nested, Param::index))
            if (params.isEmpty()) return path
            return "$path?${params.joinToString("&") { it.text }}"
        }

        private fun compress(iv: IntArray, message: ByteArray): ByteArray {
            val blocks = (message.size + 8) / 64 + 1
            val padded = message.copyOf(blocks * 64)
            padded[message.size] = 0x80.toByte()
            val bitLength = (message.size.toLong() + 64L) * 8L
            for (i in 0 until 8) {
                padded[padded.size - 1 - i] = (bitLength ushr (8 * i)).toByte()
            }

            val h = iv.copyOf()
            val w = IntArray(64)
            for (block in 0 until blocks) {
                val offset = block * 64
                for (i in 0 until 16) {
                    w[i] = readIntBigEndian(padded, offset + i * 4)
                }
                for (i in 16 until 64) {
                    val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
                    val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
                    w[i] = w[i - 16] + s0 + w[i - 7] + s1
                }

                var a = h[0]
                var b = h[1]
                var c = h[2]
                var d = h[3]
                var e = h[4]
                var f = h[5]
                var g = h[6]
                var hh = h[7]
                for (i in 0 until 64) {
                    val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                    val t1 = hh + s1 + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
                    val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                    val t2 = s0 + ((a and b) xor (a and c) xor (b and c))
                    hh = g
                    g = f
                    f = e
                    e = d + t1
                    d = c
                    c = b
                    b = a
                    a = t1 + t2
                }
                h[0] += a
                h[1] += b
                h[2] += c
                h[3] += d
                h[4] += e
                h[5] += f
                h[6] += g
                h[7] += hh
            }

            return ByteArray(32) { (h[it / 4] ushr (24 - 8 * (it % 4))).toByte() }
        }

        private fun readIntBigEndian(bytes: ByteArray, offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)

        private fun inflateRaw(compressed: ByteArray): ByteArray {
            val inflater = Inflater(true)
            return try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream(compressed.size * 2)
                val buffer = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buffer)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buffer, 0, count)
                    }
                }
                out.toByteArray()
            } finally {
                inflater.end()
            }
        }

        private val K = longArrayOf(
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
        ).let { constants -> IntArray(constants.size) { constants[it].toInt() } }
    }
}
