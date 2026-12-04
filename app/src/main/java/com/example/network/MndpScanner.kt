package com.example.network

import com.example.model.MndpDevice
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

object MndpScanner {

  private const val MNDP_PORT = 5678
  private const val SOCKET_READ_TIMEOUT_MS = 1200

  fun scanStream(durationMs: Long = 12_000L): Flow<List<MndpDevice>> =
    flow {
      val discovered = LinkedHashMap<String, MndpDevice>()
      var socket: DatagramSocket? = null
      try {
        socket =
          DatagramSocket(MNDP_PORT).apply {
            reuseAddress = true
            broadcast = true
            soTimeout = SOCKET_READ_TIMEOUT_MS
          }

        // Send lightweight MNDP probe packet to encourage immediate neighbor reply
        try {
          val probe = byteArrayOf(0, 0, 0, 0)
          val broadcastAddr = InetAddress.getByName("255.255.255.255")
          socket.send(DatagramPacket(probe, probe.size, broadcastAddr, MNDP_PORT))
        } catch (_: Throwable) {
          // Passive listening continues even if broadcast send is restricted
        }

        val buf = ByteArray(2048)
        val deadline = System.currentTimeMillis() + durationMs
        emit(emptyList())

        while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
          val packet = DatagramPacket(buf, buf.size)
          try {
            socket.receive(packet)
            val payload = packet.data.copyOf(packet.length)
            val sourceIp = packet.address?.hostAddress ?: "0.0.0.0"
            val device = parseMndpPacket(payload, sourceIp)
            if (device != null) {
              val key = device.macAddress.ifBlank { device.ipv4Address }
              discovered[key] = device
              emit(discovered.values.toList())
            }
          } catch (_: SocketTimeoutException) {
            // Keep waiting until scan window closes
          }
        }
      } finally {
        try {
          socket?.close()
        } catch (_: Throwable) {}
      }
    }
      .flowOn(Dispatchers.IO)

  fun parseMndpPacket(data: ByteArray, sourceIp: String): MndpDevice? {
    // Minimum valid MNDP packet: 4-byte header + at least one 4-byte TLV header
    if (data.size < 8) return null

    var macAddress = ""
    var identity = ""
    var version = ""
    var platform = ""
    var boardName = ""
    var ipv4Address = ""
    var interfaceName = ""
    var uptimeSeconds: Long? = null

    var offset = 4
    while (offset + 4 <= data.size) {
      val type = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
      val length =
        ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)
      offset += 4
      if (length < 0 || offset + length > data.size) break

      val valueBytes = data.copyOfRange(offset, offset + length)
      offset += length

      when (type) {
        1 -> {
          if (valueBytes.size == 6) {
            macAddress = valueBytes.joinToString(":") { b -> "%02X".format(b) }
          }
        }
        5 -> identity = valueBytes.toString(Charsets.UTF_8).trimEnd('\u0000')
        7 -> version = valueBytes.toString(Charsets.UTF_8).trimEnd('\u0000')
        8 -> platform = valueBytes.toString(Charsets.UTF_8).trimEnd('\u0000')
        10 -> {
          if (valueBytes.size == 4) {
            uptimeSeconds =
              ByteBuffer.wrap(valueBytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and
                0xFFFFFFFFL
          }
        }
        12 -> boardName = valueBytes.toString(Charsets.UTF_8).trimEnd('\u0000')
        16 -> interfaceName = valueBytes.toString(Charsets.UTF_8).trimEnd('\u0000')
        17 -> {
          if (valueBytes.size == 4) {
            ipv4Address = valueBytes.joinToString(".") { b -> (b.toInt() and 0xFF).toString() }
          }
        }
      }
    }

    if (macAddress.isBlank() && identity.isBlank()) return null

    return MndpDevice(
      macAddress = macAddress.ifBlank { "Unknown MAC" },
      identity = identity.ifBlank { "MikroTik Device" },
      version = version.ifBlank { "Unknown" },
      platform = platform.ifBlank { "MikroTik" },
      boardName = boardName.ifBlank { platform.ifBlank { "RouterBOARD" } },
      ipv4Address = ipv4Address.ifBlank { sourceIp },
      interfaceName = interfaceName.ifBlank { "—" },
      uptimeSeconds = uptimeSeconds,
    )
  }
}
