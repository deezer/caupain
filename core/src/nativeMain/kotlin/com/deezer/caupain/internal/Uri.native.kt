/*
 * MIT License
 *
 * Copyright (c) 2026 Deezer
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 *
 * This file incorporates work covered by the following copyright and permission notice:
 *
 * The MIT License
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.deezer.caupain.internal

import com.deezer.caupain.internal.uri.H_PATH
import com.deezer.caupain.internal.uri.H_REG_NAME
import com.deezer.caupain.internal.uri.H_SERVER
import com.deezer.caupain.internal.uri.L_ESCAPED
import com.deezer.caupain.internal.uri.L_PATH
import com.deezer.caupain.internal.uri.L_REG_NAME
import com.deezer.caupain.internal.uri.L_SERVER
import com.deezer.caupain.internal.uri.SCHEME_FILE
import com.deezer.caupain.internal.uri.SLASH
import com.deezer.caupain.internal.uri.UriBuilder
import com.deezer.caupain.internal.uri.UriParser
import com.deezer.caupain.internal.uri.UriToPathConverter
import com.deezer.caupain.internal.uri.appendEscape
import com.deezer.caupain.internal.uri.isAscii
import com.deezer.caupain.internal.uri.isSpaceCharOrIsoControl
import com.deezer.caupain.internal.uri.match
import okio.Buffer
import okio.FileSystem
import okio.Path

// Extracted from https://github.com/saveourtool/okio-extras

internal actual class Uri(
    val scheme: String?,
    val rawAuthority: String?,
    val host: String?,
    val rawPath: String?,
    rawSchemeSpecificPart: String? = null,
) {
    constructor(builder: UriBuilder) : this(
        scheme = builder.scheme,
        rawAuthority = builder.rawAuthority,
        host = builder.host,
        rawPath = builder.rawPath,
        rawSchemeSpecificPart = builder.rawSchemeSpecificPart,
    )

    actual constructor(
        uri: String
    ) : this(UriParser(uri).parseToBuilder(false))

    private val rawSchemeSpecificPart: String = rawSchemeSpecificPart ?: run {
        StringBuilder()
            .apply {
                appendSchemeSpecificPart(authority, host, path)
            }
            .toString()
    }

    val isFile: Boolean
        get() = scheme == SCHEME_FILE

    val isAbsolute: Boolean
        get() = scheme != null

    val authority: String?
        get() = rawAuthority?.let(::decode)

    val path: String?
        get() = rawPath?.let(::decode)

    actual fun isAbsolute() = isAbsolute

    actual fun getAuthority() = authority

    actual fun getPath() = path

    @Suppress("NestedBlockDepth")
    override fun toString(): String =
        StringBuilder()
            .apply {
                if (scheme != null) {
                    append(scheme)
                    append(':')
                }
                if (rawPath == null) {
                    append(rawSchemeSpecificPart)
                } else {
                    when {
                        host != null -> {
                            append("//")
                            val needBrackets = (host.indexOf(':') >= 0
                                    && !host.startsWith("[")
                                    && !host.endsWith("]"))
                            if (needBrackets) {
                                append('[')
                            }
                            append(host)
                            if (needBrackets) {
                                append(']')
                            }
                        }

                        rawAuthority != null -> {
                            append("//")
                            append(rawAuthority)
                        }
                    }

                    append(rawPath)
                }
            }
            .toString()

    companion object {
        operator fun invoke(rawUri: String): Uri =
            UriParser(rawUri).parse(requireServerAuthority = false)

        operator fun invoke(
            host: String?,
            path: String?,
        ): Uri {
            val rawUri = rawUri(host, path)
            require(!path.isNullOrEmpty() && path[0] == SLASH) {
                "Relative path in absolute URI: $rawUri"
            }
            return UriParser(rawUri).parse(requireServerAuthority = true)
        }

        private fun rawUri(host: String?, path: String?): String =
            StringBuilder()
                .apply {
                    append(SCHEME_FILE)
                    append(':')
                    appendSchemeSpecificPart(
                        authority = null,
                        host = host,
                        path = path
                    )
                }
                .toString()

        @Suppress("NestedBlockDepth")
        private fun StringBuilder.appendAuthority(
            authority: String?,
            host: String?
        ) {
            when {
                host != null -> {
                    append("//")
                    val needBrackets = host.indexOf(':') >= 0
                            && !host.startsWith("[")
                            && !host.endsWith("]")
                    if (needBrackets) {
                        append('[')
                    }
                    append(host)
                    if (needBrackets) {
                        append(']')
                    }
                }

                authority != null -> {
                    append("//")

                    if (authority.startsWith("[")) {
                        // authority should (but may not) contain an embedded IPv6 address
                        val endIndex = authority.indexOf(']')
                        var doquote = authority
                        var dontquote = ""

                        if (endIndex != -1 && authority.indexOf(':') != -1) {
                            // the authority contains an IPv6 address
                            if (endIndex == authority.length) {
                                dontquote = authority
                                doquote = ""
                            } else {
                                dontquote = authority.substring(0, endIndex + 1)
                                doquote = authority.substring(endIndex + 1)
                            }
                        }

                        append(dontquote)
                        append(doquote.quote(L_REG_NAME or L_SERVER, H_REG_NAME or H_SERVER))
                    } else {
                        append(
                            authority.quote(
                                L_REG_NAME or L_SERVER,
                                H_REG_NAME or H_SERVER
                            )
                        )
                    }
                }
            }
        }

        private fun StringBuilder.appendSchemeSpecificPart(
            authority: String?,
            host: String?,
            path: String?
        ) {
            appendAuthority(authority, host)
            if (path != null) {
                append(path.quote(L_PATH, H_PATH))
            }
        }

        @Suppress("MagicNumber")
        private fun StringBuilder.appendEncoded(char: Char) {
            val bytes = char.toString().encodeToByteArray()
            bytes.forEach { signedByte ->
                val byte = signedByte.toInt() and 0xff
                if (byte >= 0x80) appendEscape(byte.toByte()) else append(byte.toChar())
            }
        }

        @Suppress("NestedBlockDepth")
        private fun String.quote(lowMask: Long, highMask: Long): String {
            var buffer: StringBuilder? = null
            val allowNonAscii = lowMask and L_ESCAPED != 0L

            for (index in indices) {
                val char = this[index]
                when {
                    char.isAscii() -> if (match(char, lowMask, highMask)) {
                        buffer?.append(char)
                    } else {
                        if (buffer == null) {
                            buffer = StringBuilder()
                            buffer.append(this, 0, index)
                        }
                        buffer.appendEscape(char.code.toByte())
                    }

                    allowNonAscii && char.isSpaceCharOrIsoControl() -> {
                        if (buffer == null) {
                            buffer = StringBuilder()
                            buffer.append(this, 0, index)
                        }
                        buffer.appendEncoded(char)
                    }

                    else -> buffer?.append(char)
                }
            }

            return buffer?.toString() ?: this
        }

        @Suppress("MagicNumber")
        private fun decode(c: Char): Int =
            when (c) {
                in '0'..'9' -> c.code - '0'.code
                in 'a'..'f' -> c.code - 'a'.code + 10
                in 'A'..'F' -> c.code - 'A'.code + 10
                else -> {
                    check(false)
                    -1
                }
            }

        @Suppress("MagicNumber")
        private fun decode(c1: Char, c2: Char): Byte =
            (decode(c1) and 0xf shl 4 or
                    (decode(c2) and 0xf shl 0)).toByte()

        @Suppress("CyclomaticComplexMethod")
        private fun decode(raw: String): String {
            if (raw.indexOf('%') < 0) {
                return raw
            }

            val length = raw.length
            val buffer = StringBuilder(length)
            val bytes = Buffer()
            var char = raw[0]
            var betweenBrackets = false
            var index = 0

            @Suppress("LoopWithTooManyJumpStatements")
            while (index < length) {
                // Loop invariant
                check(char == raw[index])

                when {
                    char == '[' -> betweenBrackets = true
                    betweenBrackets && char == ']' -> betweenBrackets = false
                }

                if (char != '%' || betweenBrackets) {
                    buffer.append(char)
                    if (++index >= length) {
                        break
                    }
                    char = raw[index]
                    continue
                }

                bytes.clear()

                while (true) {
                    check(length - index >= 2)
                    val decoded: Byte = decode(raw[++index], raw[++index])
                    bytes.writeByte(decoded.toInt())
                    if (++index >= length) {
                        break
                    }
                    char = raw[index]
                    if (char != '%') {
                        break
                    }
                }

                buffer.append(bytes.readUtf8())
            }

            return buffer.toString()
        }
    }
}

internal actual val Uri.isFile: Boolean
    get() = isFile

internal actual fun Path.toFileUri(fileSystem: FileSystem): Uri =
    with(UriToPathConverter) { toFileUri(fileSystem) }

internal actual fun Uri.toLocalPath(): Path =
    with(UriToPathConverter) { toLocalPath() }
