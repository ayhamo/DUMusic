/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

package org.simpmusic.fork.sources.smb

import com.hierynomus.smb.SMBPacket
import com.hierynomus.smb.SMBPacketData
import com.hierynomus.protocol.transport.PacketHandlers
import com.hierynomus.protocol.transport.PacketReceiver
import com.hierynomus.protocol.transport.TransportLayer
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.transport.TransportLayerFactory
import com.hierynomus.smbj.transport.tcp.direct.DirectTcpTransportFactory
import java.io.IOException

/**
 * Hangs up as soon as the server has. By itself smbj then still says goodbye on the dead connection and waits for the
 * answer until its timeout, and so does whoever reads a file meanwhile: a server that drops idle connections made the
 * next song wait 20 seconds.
 */
internal object PromptTransport : TransportLayerFactory<SMBPacketData<*>, SMBPacket<*, *>> {
    private val direct = DirectTcpTransportFactory<SMBPacketData<*>, SMBPacket<*, *>>()

    override fun createTransportLayer(
        handlers: PacketHandlers<SMBPacketData<*>, SMBPacket<*, *>>,
        config: SmbConfig,
    ): TransportLayer<SMBPacket<*, *>> {
        lateinit var transport: TransportLayer<SMBPacket<*, *>>
        val receiver = object : PacketReceiver<SMBPacketData<*>> {
            override fun handle(packet: SMBPacketData<*>) = handlers.receiver.handle(packet)

            override fun handleError(error: Throwable) {
                try {
                    transport.disconnect()
                } catch (_: IOException) {
                    // It was gone already.
                }
                handlers.receiver.handleError(error)
            }
        }
        transport = direct.createTransportLayer(PacketHandlers(handlers.serializer, receiver, handlers.packetFactory), config)
        return transport
    }
}
