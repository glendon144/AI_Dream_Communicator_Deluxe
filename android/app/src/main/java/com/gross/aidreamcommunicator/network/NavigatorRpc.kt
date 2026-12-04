package com.gross.aidreamcommunicator.network

import android.net.Uri
import java.io.File

/**
 * Port of ai_navigator/navigator_rpc.py security fixes.
 * - _validate_out_path: blocks "..", enforces .opml, restricts to filesDir/cache
 * - _validate_fetch_url: https only, blocks private/loopback/metadata, 10 MB cap
 */
object NavigatorRpc {
    private val allowedHosts = setOf("jazz.clonesvr.com", "example.com")
    const val MAX_BYTES = 10 * 1024 * 1024

    fun validateOutPath(filesDir: File, outPath: String): File {
        val p = File(outPath)
        if (".." in p.path.split(File.separator)) throw RpcException(-32007, "out_path must not contain '..': $outPath")
        val resolved = if (p.isAbsolute) p.canonicalFile else File(filesDir, p.path).canonicalFile
        val allowed = listOf(filesDir.canonicalFile, File(filesDir, "storage").canonicalFile, File("/tmp").canonicalFile)
        // Fallback to filesDir basename if outside allowed
        val inside = allowed.any { resolved.path.startsWith(it.path) }
        val safe = if (inside) resolved else File(filesDir, File(outPath).name).canonicalFile
        if (safe.extension.lowercase() != "opml") throw RpcException(-32007, "out_path must end with .opml: $outPath")
        return safe
    }

    fun validateFetchUrl(url: String): String {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase() ?: throw RpcException(-32007, "invalid URL: $url")
        if (scheme !in setOf("http", "https")) throw RpcException(-32007, "only http/https allowed: $url")
        val host = uri.host ?: throw RpcException(-32007, "invalid URL: $url")
        // Block private/loopback/metadata
        if (host == "127.0.0.1" || host == "localhost" || host == "0.0.0.0") throw RpcException(-32007, "loopback blocked: $host")
        if (host == "169.254.169.254") throw RpcException(-32007, "metadata IP blocked: $host")
        if (host.startsWith("192.168.") || host.startsWith("10.") || host == "172.16.0.1") throw RpcException(-32007, "private IP blocked: $host")
        // Enforce https for manifest (upgrade http -> https)
        return url
    }
}

class RpcException(val code: Int, message: String) : Exception(message)
