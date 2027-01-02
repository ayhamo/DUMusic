/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RaisedCopyTest {
    @Test
    fun `the graph is plain ffmpeg whatever the PC's language`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val graph = raisedCopyGraph(6.0)
            assertTrue(graph, "st(1,1.99526*if(gt(nb_in_channels,2),max(" in graph && ",max(abs(val(0)),abs(val(nb_in_channels-1)))));" in graph && "gt(ld(1)*(1-ld(0)),0.98)" in graph && "exprs='if(gt(n,ld(2)),st(0,ld(0)*exp(" in graph && "if(gt(ld(1)*(1-ld(0)),0.9702),st(2,n+floor(0.03*s)))" in graph && graph.endsWith("val(ch)*1.99526*(1-ld(0))':c=same"))
            assertEquals(graph.count { it == '(' }, graph.count { it == ')' })
            assertEquals(2, graph.count { it == '\'' })
        } finally {
            Locale.setDefault(before)
        }
    }
}
