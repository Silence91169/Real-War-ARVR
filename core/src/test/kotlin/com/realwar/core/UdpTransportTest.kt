package com.realwar.core

import com.realwar.core.net.NetworkBenchmark
import com.realwar.core.net.ProbeEchoPacket
import com.realwar.core.net.ProbePacket
import com.realwar.core.net.Transport
import com.realwar.core.net.TransportListener
import com.realwar.core.net.TransportRole
import com.realwar.core.net.UdpTransport
import com.realwar.core.net.WireCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class UdpTransportTest {
    private fun freeUdpPort(): Int {
        val s = DatagramSocket(null)
        s.reuseAddress = true
        s.bind(java.net.InetSocketAddress("127.0.0.1", 0))
        val p = s.localPort
        s.close()
        return p
    }

    @Test fun addressNormalization() {
        assertEquals("192.168.1.5:47800", UdpTransport.normalizeAddress("192.168.1.5"))
        assertEquals("192.168.1.5:5000", UdpTransport.normalizeAddress(" 192.168.1.5:5000 "))
        assertNull(UdpTransport.normalizeAddress(""))
        assertNull(UdpTransport.normalizeAddress("host:notaport"))
        assertEquals("10.0.0.2" to 47800, UdpTransport.splitAddress("10.0.0.2"))
    }

    @Test fun clientAndHostExchangePacketsAndBroadcast() {
        val port = freeUdpPort()
        val host = UdpTransport(TransportRole.HOST, port)
        val client = UdpTransport(TransportRole.CLIENT, port, "127.0.0.1:$port")
        val hostFirst = CountDownLatch(1)
        val clientFirst = CountDownLatch(1)
        val hostSecond = CountDownLatch(1)
        val clientSecond = CountDownLatch(1)
        val fromRef = AtomicReference<String>()
        val receivedByClient = AtomicReference<ByteArray>()

        host.listener = object : TransportListener {
            override fun onPacket(data: ByteArray, fromAddress: String) {
                fromRef.set(fromAddress)
                val decoded = WireCodec.decode(data)
                if (decoded is ProbePacket && decoded.seq == 1) {
                    host.sendTo(fromAddress, WireCodec.encode(ProbeEchoPacket(decoded.senderId, decoded.seq, decoded.sentNs, 1, 2)))
                    hostFirst.countDown()
                } else if (decoded is ProbePacket && decoded.seq == 2) {
                    host.broadcast(WireCodec.encode(ProbeEchoPacket(decoded.senderId, decoded.seq, decoded.sentNs, 3, 4)))
                    hostSecond.countDown()
                }
            }
            override fun onError(message: String) { error("host: $message") }
        }
        client.listener = object : TransportListener {
            override fun onPacket(data: ByteArray, fromAddress: String) {
                receivedByClient.set(data)
                val echo = WireCodec.decode(data) as ProbeEchoPacket
                if (echo.seq == 1) clientFirst.countDown() else clientSecond.countDown()
            }
            override fun onError(message: String) { error("client: $message") }
        }
        try {
            host.start()
            client.start()
            assertTrue(host.label.contains("UDP host"))
            assertTrue(client.label.contains("127.0.0.1:$port"))
            assertTrue(client.sendToHost(WireCodec.encode(ProbePacket(2, 1, 111L))))
            assertTrue(hostFirst.await(2, TimeUnit.SECONDS))
            assertTrue(clientFirst.await(2, TimeUnit.SECONDS))
            assertTrue(fromRef.get()!!.startsWith("127.0.0.1:"))
            val first = WireCodec.decode(receivedByClient.get()) as ProbeEchoPacket
            assertEquals(1, first.seq)
            assertEquals(1L, first.hostReceiveNs)

            assertTrue(client.sendToHost(WireCodec.encode(ProbePacket(2, 2, 222L))))
            assertTrue(hostSecond.await(2, TimeUnit.SECONDS))
            assertTrue(clientSecond.await(2, TimeUnit.SECONDS))
            val second = WireCodec.decode(receivedByClient.get()) as ProbeEchoPacket
            assertEquals(2, second.seq)
            assertEquals(3L, second.hostReceiveNs)
        } finally {
            client.stop()
            host.stop()
        }
    }

    @Test fun localhostUdpBenchmarkAt30Hz() {
        val port = freeUdpPort()
        val host = UdpTransport(TransportRole.HOST, port)
        val client = UdpTransport(TransportRole.CLIENT, port, "127.0.0.1:$port")
        val bench = NetworkBenchmark(senderId = 2, rateHz = 30)
        host.listener = object : TransportListener {
            override fun onPacket(data: ByteArray, fromAddress: String) {
                val p = WireCodec.decode(data)
                if (p is ProbePacket) {
                    val echo = ProbeEchoPacket(p.senderId, p.seq, p.sentNs, System.nanoTime(), System.nanoTime())
                    host.sendTo(fromAddress, WireCodec.encode(echo))
                }
            }
        }
        client.listener = object : TransportListener {
            override fun onPacket(data: ByteArray, fromAddress: String) {
                val p = WireCodec.decode(data)
                if (p is ProbeEchoPacket) bench.onEcho(p, System.nanoTime())
            }
        }
        try {
            host.start(); client.start()
            bench.start()
            val end = System.nanoTime() + 2_000_000_000L
            while (System.nanoTime() < end) {
                val probe = bench.poll()
                if (probe != null) client.sendToHost(WireCodec.encode(probe))
                Thread.sleep(3)
            }
            Thread.sleep(80) // let tail echoes arrive
            val s = bench.stats()
            println("UDP_LOCALHOST_BENCH rate=30Hz duration=2s sent=${s.sent} recv=${s.received} loss=${s.lossRate} p50=${s.p50Ms} p95=${s.p95Ms} p99=${s.p99Ms} jitter=${s.jitterMs} min=${s.minMs} max=${s.maxMs}")
            assertTrue(s.sent >= 50)
            assertTrue("loss=${s.lossRate}", s.lossRate <= 0.05f)
            assertTrue("p95=${s.p95Ms}", s.p95Ms < 30f)
            assertTrue(s.minMs >= 0f)
            assertTrue(s.p50Ms >= 0f)
        } finally {
            bench.stop(); client.stop(); host.stop()
        }
    }
}
