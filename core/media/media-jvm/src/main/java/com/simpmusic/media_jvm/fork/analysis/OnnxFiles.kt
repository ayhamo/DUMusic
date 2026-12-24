/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.analysis

import ai.onnxruntime.OrtEnvironment
import com.maxrave.logger.Logger
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * ONNX Runtime's own libraries, kept in a folder of ours. Left alone it unpacks them into a new temporary folder at every
 * start, which Windows can't delete while they are loaded: 20 MB stayed behind each time.
 */
internal object OnnxFiles {
    /** One library inside the jar. */
    class Packed(val name: String, val size: Long, val crc: Long, val open: () -> InputStream)

    private const val TAG = "OnnxFiles"

    /** Where ONNX Runtime looks first, read once when it starts. */
    private const val PATH = "onnxruntime.native.path"
    private val OURS = Regex("[0-9a-f]{8}(-[0-9a-f]{8})+")

    /** To be called before the first model is opened. When it can't be done, ONNX Runtime unpacks them its own way. */
    @Synchronized
    fun keepIn(parent: File) {
        if (System.getProperty(PATH) != null) return
        try {
            val files = packed()
            if (files.isNotEmpty()) System.setProperty(PATH, unpack(files, parent).absolutePath)
        } catch (e: IOException) {
            Logger.w(TAG, "not kept: $e")
        }
    }

    /** The libraries for this PC; empty when they are not in the jar as expected. */
    fun packed(): List<Packed> {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        val folder =
            when {
                "mac" in os -> "osx"
                "win" in os -> "win"
                "nux" in os -> "linux"
                else -> return emptyList()
            } + if (arch == "amd64" || arch == "x86_64") "-x64" else "-$arch"

        fun find(library: String): Packed? {
            val name = System.mapLibraryName(library)
            val url = OrtEnvironment::class.java.getResource("/ai/onnxruntime/native/$folder/$name") ?: return null
            val entry = (url.openConnection() as? JarURLConnection)?.jarEntry ?: return null
            return Packed(name, entry.size, entry.crc) { url.openStream() }
        }
        val needed = listOf("onnxruntime", "onnxruntime4j_jni").map { find(it) ?: return emptyList() }
        return needed + listOfNotNull(find("onnxruntime_providers_shared")) // only Windows has it
    }

    /**
     * The folder with all of [files]. Its name is what is in them, so an update gets another one and never meets a file in
     * use. Each file appears whole or not at all, so two instances may do this at the same time.
     */
    fun unpack(files: List<Packed>, parent: File): File {
        val dir = File(parent, files.joinToString("-") { "%08x".format(it.crc) })
        Files.createDirectories(dir.toPath())
        for (file in files) {
            val target = File(dir, file.name)
            if (target.length() == file.size) continue
            val part = File.createTempFile(file.name, ".part", dir)
            try {
                part.outputStream().use { out ->
                    file.open().use { it.copyTo(out) }
                    out.fd.sync()
                }
                if (part.length() != file.size) throw IOException("${file.name} is not whole")
                try {
                    Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (e: IOException) {
                    if (target.length() != file.size) throw e // else the other instance was faster and has it loaded
                }
            } finally {
                part.delete()
            }
        }
        parent.listFiles { f -> f.isDirectory && f != dir && OURS.matches(f.name) }?.forEach(::deleteUnused)
        return dir
    }

    /** An older version's folder. Windows refuses for a loaded file; the rest is then left too. */
    private fun deleteUnused(dir: File) {
        if (dir.listFiles().orEmpty().sortedBy { it.name }.all { it.delete() }) dir.delete()
    }
}
