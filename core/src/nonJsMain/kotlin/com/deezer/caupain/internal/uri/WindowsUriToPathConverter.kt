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

package com.deezer.caupain.internal.uri

import com.deezer.caupain.internal.absolute
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

// Extracted from https://github.com/saveourtool/okio-extras

internal object WindowsUriToPathConverter : UriToPathConverter {
    private const val UNC_PATH_PREFIX = "\\\\"
    private const val IPV6_LITERAL_SUFFIX = ".ipv6-literal.net"

    private fun toUri(
        absolutePath: String,
        isUnc: Boolean,
        addTrailingSlash: Boolean
    ): Uri {
        var uriHost: String
        var uriPath: String
        if (isUnc) {
            val backslashIndex = absolutePath.indexOf(BACKSLASH, startIndex = 2)
            uriHost = absolutePath.substring(2, backslashIndex)
            uriPath = absolutePath.substring(backslashIndex).slashify()

            // handle IPv6 literal addresses
            // 1. drop .ivp6-literal.net
            // 2. replace "-" with ":"
            // 3. replace "s" with "%" (zone/scopeID delimiter)
            if (uriHost.endsWith(IPV6_LITERAL_SUFFIX)) {
                uriHost = uriHost
                    .substring(0, uriHost.length - IPV6_LITERAL_SUFFIX.length)
                    .replace('-', ':')
                    .replace('s', '%')
            }
        } else {
            uriHost = ""
            uriPath = SLASH + absolutePath.slashify()
        }

        // append slash if known to be directory
        if (addTrailingSlash) {
            uriPath += SLASH
        }

        // return `file:///C:/My%20Documents` or `file://server/share/foo`
        return try {
            Uri(uriHost, uriPath)
        } catch (iae: IllegalArgumentException) {
            // if we get here it means we've got a UNC with reserved characters
            // in the server name. The authority component cannot contain escaped
            // octets so fallback to encoding the server name into the URI path
            // component.
            if (isUnc) {
                uriPath = URI_UNC_PATH_PREFIX + absolutePath.slashify()
                if (addTrailingSlash) {
                    uriPath += SLASH
                }
                Uri(null, uriPath)
            } else {
                throw iae
            }
        }
    }

    override fun Path.toFileUri(fileSystem: FileSystem): Uri {
        val absolutePath = absolute(fileSystem).toString()

        // trailing slash will be added if file is a directory. Skip check if
        // already have trailing space
        val addTrailingSlash = !absolutePath.endsWith(BACKSLASH) &&
                fileSystem.metadataOrNull(this)?.isDirectory == true

        return toUri(
            absolutePath = absolutePath,
            isUnc = isUnc(),
            addTrailingSlash = addTrailingSlash,
        )
    }

    override fun Uri.toLocalPath(): Path {
        require(isAbsolute) {
            "URI is not absolute"
        }
        var uriPath = path
        requireNotNull(uriPath) {
            "URI is not hierarchical"
        }
        requireSchemeIs(SCHEME_FILE)
        require(uriPath.isNotEmpty()) {
            "URI path component is empty"
        }

        // UNC
        val auth = authority
        if (!auth.isNullOrEmpty()) {
            var host = host
            requireNotNull(host) {
                "URI authority component has undefined host"
            }

            // IPv6 literal
            // 1. drop enclosing brackets
            // 2. replace ":" with "-"
            // 3. replace "%" with "s" (zone/scopeID delimiter)
            // 4. Append .ivp6-literal.net
            if (host.startsWith("[")) {
                host = host.substring(1, host.length - 1)
                    .replace(':', '-')
                    .replace('%', 's')
                host += IPV6_LITERAL_SUFFIX
            }

            // reconstitute the UNC
            uriPath = UNC_PATH_PREFIX + host + uriPath
        } else {
            if (uriPath.length > 2 && uriPath[2] == ':') {
                // "/c:/foo" --> "c:/foo"
                uriPath = uriPath.substring(1)
            }
        }
        return uriPath.backslashify().toPath()
    }

    private fun Path.isUnc(): Boolean = toString().startsWith(UNC_PATH_PREFIX)
}
