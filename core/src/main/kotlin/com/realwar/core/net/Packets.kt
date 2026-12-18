package com.realwar.core.net

import com.realwar.core.hit.Verdict
import com.realwar.core.math.Quat
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.int
import com.realwar.core.telemetry.str
import java.nio.ByteBuffer

sealed interface Packet {
    val senderId: Int
}

/** High-rate pose packet. Wire size: 48 bytes. */
data class PosePacket(
    override val senderId: Int,
    val seq: Int,
    val timeNs: Long,
    val position: Vec3,
    val rotation: Quat,
    val tracking: TrackingState = TrackingState.TRACKING,
    val confidence: Float = 1f,
    val driftFlag: Boolean = false,
) : Packet {
    fun toPoseRecord(): PoseRecord = PoseRecord(seq, timeNs, position, rotation, tracking, confidence, driftFlag)
}

data class ClockPingPacket(
    override val senderId: Int,
    val pingId: Int,
    val t0Ns: Long,
) : Packet

data class ClockPongPacket(
    override val senderId: Int,
    val pingId: Int,
    val t0Ns: Long,
    val t1Ns: Long,
    val t2Ns: Long,
) : Packet

/** Round-trip probe for the network benchmark. hostReceiveNs/hostSendNs are host-local. */
data class ProbePacket(override val senderId: Int, val seq: Int, val sentNs: Long) : Packet

data class ProbeEchoPacket(
    override val senderId: Int,
    val seq: Int,
    val sentNs: Long,
    val hostReceiveNs: Long,
    val hostSendNs: Long,
) : Packet

data class ShotEventPacket(
    override val senderId: Int,
    val seq: Int,
    val frameTimeNs: Long,
    val origin: Vec3,
    val direction: Vec3,
    val weaponId: Int,
) : Packet

data class HitClaimPacket(
    override val senderId: Int,
    val targetId: Int,
    val shotSeq: Int,
    val frameTimeNs: Long,
    val origin: Vec3,
    val direction: Vec3,
    val weaponId: Int,
    val verdict: Verdict,
    val evidenceFlags: Int,
    val distanceMeters: Float,
) : Packet

data class HitAckPacket(
    override val senderId: Int,
    val targetId: Int,
    val shotSeq: Int,
    val accepted: Boolean,
    val damage: Int,
    val targetHealth: Int,
    /** Who fired the acknowledged shot (host is the senderId of the ack, not necessarily the shooter). */
    val shooterId: Int = senderId,
) : Packet

/** Low-rate control packet: 1 type byte + UTF-8 JSON object with "from" and "kind". */
data class ControlPacket(
    override val senderId: Int,
    val kind: String,
    val data: Map<String, Any?> = emptyMap(),
) : Packet

object PacketTypes {
    const val POSE = 1
    const val CLOCK_PING = 2
    const val CLOCK_PONG = 3
    const val PROBE = 4
    const val PROBE_ECHO = 5
    const val SHOT_EVENT = 6
    const val HIT_CLAIM = 7
    const val HIT_ACK = 8
    const val CONTROL = 0x20
}

object WireCodec {
    const val MAGIC_0: Byte = 0x52 // 'R'
    const val MAGIC_1: Byte = 0x57 // 'W'
    const val VERSION = 1
    const val MAX_PACKET_BYTES = 1400
    /** One byte control type + JSON must fit inside [MAX_PACKET_BYTES] and the 4096-byte UDP receive buffer. */
    const val MAX_CONTROL_JSON_BYTES = 1390

    fun encode(packet: Packet): ByteArray = when (packet) {
        is PosePacket -> encodePose(packet)
        is ClockPingPacket -> encodeClockPing(packet)
        is ClockPongPacket -> encodeClockPong(packet)
        is ProbePacket -> encodeProbe(packet)
        is ProbeEchoPacket -> encodeProbeEcho(packet)
        is ShotEventPacket -> encodeShotEvent(packet)
        is HitClaimPacket -> encodeHitClaim(packet)
        is HitAckPacket -> encodeHitAck(packet)
        is ControlPacket -> encodeControl(packet)
    }

    fun decode(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Packet? {
        if (length <= 0 || offset < 0 || offset + length > bytes.size) return null
        return try {
            if ((bytes[offset].toInt() and 0xFF) == PacketTypes.CONTROL) {
                return decodeControl(bytes, offset, length)
            }
            if (length < 5) return null
            if (bytes[offset] != MAGIC_0 || bytes[offset + 1] != MAGIC_1) return null
            if ((bytes[offset + 2].toInt() and 0xFF) != VERSION) return null
            val buf = ByteBuffer.wrap(bytes, offset, length)
            buf.position(offset + 3)
            val type = buf.get().toInt() and 0xFF
            val sender = buf.get().toInt() and 0xFF
            when (type) {
                PacketTypes.POSE -> decodePose(buf, sender, length)
                PacketTypes.CLOCK_PING -> decodeClockPing(buf, sender)
                PacketTypes.CLOCK_PONG -> decodeClockPong(buf, sender)
                PacketTypes.PROBE -> decodeProbe(buf, sender)
                PacketTypes.PROBE_ECHO -> decodeProbeEcho(buf, sender)
                PacketTypes.SHOT_EVENT -> decodeShotEvent(buf, sender)
                PacketTypes.HIT_CLAIM -> decodeHitClaim(buf, sender)
                PacketTypes.HIT_ACK -> decodeHitAck(buf, sender)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun header(type: Int, bodyBytes: Int): ByteBuffer =
        ByteBuffer.allocate(4 + bodyBytes).apply {
            put(MAGIC_0); put(MAGIC_1); put(VERSION.toByte()); put(type.toByte())
        }

    // ----- Pose (48 bytes) -----
    private fun encodePose(p: PosePacket): ByteArray {
        val b = header(PacketTypes.POSE, 44)
        b.put(p.senderId.toByte())
        b.putInt(p.seq)
        b.putLong(p.timeNs)
        b.putFloat(p.position.x); b.putFloat(p.position.y); b.putFloat(p.position.z)
        b.putFloat(p.rotation.x); b.putFloat(p.rotation.y); b.putFloat(p.rotation.z); b.putFloat(p.rotation.w)
        b.put(p.tracking.ordinal.toByte())
        b.put((p.confidence.coerceIn(0f, 1f) * 255f).toInt().toByte())
        b.put((if (p.driftFlag) 1 else 0).toByte())
        return b.array()
    }

    private fun decodePose(buf: ByteBuffer, sender: Int, length: Int): Packet? {
        if (length < 48) return null
        val seq = buf.int
        val time = buf.long
        val pos = Vec3(buf.float, buf.float, buf.float)
        val rot = Quat(buf.float, buf.float, buf.float, buf.float)
        // Reject corrupted packets containing non-finite / degenerate pose data at the wire boundary.
        if (!finite(pos) || !finite(rot.x, rot.y, rot.z, rot.w)) return null
        if (rot.x * rot.x + rot.y * rot.y + rot.z * rot.z + rot.w * rot.w <= 1e-8f) return null
        val tracking = TrackingState.entries.getOrElse(buf.get().toInt() and 0xFF) { TrackingState.LOST }
        val conf = (buf.get().toInt() and 0xFF) / 255f
        val flags = buf.get().toInt() and 0xFF
        return PosePacket(sender, seq, time, pos, rot, tracking, conf, (flags and 1) != 0)
    }

    // ----- Clock sync -----
    private fun encodeClockPing(p: ClockPingPacket): ByteArray =
        header(PacketTypes.CLOCK_PING, 13).put(p.senderId.toByte()).putInt(p.pingId).putLong(p.t0Ns).array()

    private fun decodeClockPing(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 12) return null
        return ClockPingPacket(sender, buf.int, buf.long)
    }

    private fun encodeClockPong(p: ClockPongPacket): ByteArray =
        header(PacketTypes.CLOCK_PONG, 29).put(p.senderId.toByte()).putInt(p.pingId)
            .putLong(p.t0Ns).putLong(p.t1Ns).putLong(p.t2Ns).array()

    private fun decodeClockPong(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 28) return null
        return ClockPongPacket(sender, buf.int, buf.long, buf.long, buf.long)
    }

    // ----- Benchmark probes -----
    private fun encodeProbe(p: ProbePacket): ByteArray =
        header(PacketTypes.PROBE, 13).put(p.senderId.toByte()).putInt(p.seq).putLong(p.sentNs).array()

    private fun decodeProbe(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 12) return null
        return ProbePacket(sender, buf.int, buf.long)
    }

    private fun encodeProbeEcho(p: ProbeEchoPacket): ByteArray =
        header(PacketTypes.PROBE_ECHO, 29).put(p.senderId.toByte()).putInt(p.seq)
            .putLong(p.sentNs).putLong(p.hostReceiveNs).putLong(p.hostSendNs).array()

    private fun decodeProbeEcho(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 28) return null
        return ProbeEchoPacket(sender, buf.int, buf.long, buf.long, buf.long)
    }

    // ----- Shot / hit -----
    private fun encodeShotEvent(p: ShotEventPacket): ByteArray {
        val b = header(PacketTypes.SHOT_EVENT, 38)
        b.put(p.senderId.toByte()); b.putInt(p.seq); b.putLong(p.frameTimeNs)
        b.putFloat(p.origin.x); b.putFloat(p.origin.y); b.putFloat(p.origin.z)
        b.putFloat(p.direction.x); b.putFloat(p.direction.y); b.putFloat(p.direction.z)
        b.put(p.weaponId.toByte())
        return b.array()
    }

    private fun decodeShotEvent(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 37) return null
        val seq = buf.int; val time = buf.long
        val origin = Vec3(buf.float, buf.float, buf.float)
        val dir = Vec3(buf.float, buf.float, buf.float)
        val weapon = buf.get().toInt() and 0xFF
        if (!finite(origin) || !finite(dir)) return null
        return ShotEventPacket(sender, seq, time, origin, dir, weapon)
    }

    private fun encodeHitClaim(p: HitClaimPacket): ByteArray {
        // body = target1 + seq4 + time8 + origin12 + dir12 + weapon1 + verdict1 + flags2 + dist4 = 45
        val b = header(PacketTypes.HIT_CLAIM, 46)
        b.put(p.senderId.toByte()); b.put(p.targetId.toByte()); b.putInt(p.shotSeq); b.putLong(p.frameTimeNs)
        b.putFloat(p.origin.x); b.putFloat(p.origin.y); b.putFloat(p.origin.z)
        b.putFloat(p.direction.x); b.putFloat(p.direction.y); b.putFloat(p.direction.z)
        b.put(p.weaponId.toByte()); b.put(p.verdict.ordinal.toByte()); b.putShort((p.evidenceFlags and 0xFFFF).toShort())
        b.putFloat(p.distanceMeters)
        return b.array()
    }

    private fun decodeHitClaim(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 45) return null
        val target = buf.get().toInt() and 0xFF
        val seq = buf.int; val time = buf.long
        val origin = Vec3(buf.float, buf.float, buf.float)
        val dir = Vec3(buf.float, buf.float, buf.float)
        val weapon = buf.get().toInt() and 0xFF
        val verdict = Verdict.entries.getOrElse(buf.get().toInt() and 0xFF) { Verdict.MISS }
        val flags = buf.short.toInt() and 0xFFFF
        val dist = buf.float
        if (!finite(origin) || !finite(dir)) return null
        return HitClaimPacket(sender, target, seq, time, origin, dir, weapon, verdict, flags, dist)
    }

    private fun encodeHitAck(p: HitAckPacket): ByteArray =
        header(PacketTypes.HIT_ACK, 12).put(p.senderId.toByte()).put(p.targetId.toByte()).putInt(p.shotSeq)
            .put((if (p.accepted) 1 else 0).toByte()).putShort(p.damage.toShort()).putShort(p.targetHealth.toShort())
            .put(p.shooterId.toByte()).array()

    private fun decodeHitAck(buf: ByteBuffer, sender: Int): Packet? {
        if (buf.remaining() < 11) return null
        val target = buf.get().toInt() and 0xFF
        val seq = buf.int
        val accepted = buf.get().toInt() != 0
        val damage = buf.short.toInt()
        val health = buf.short.toInt()
        val shooter = buf.get().toInt() and 0xFF
        return HitAckPacket(sender, target, seq, accepted, damage, health, shooter)
    }

    private fun finite(v: Vec3): Boolean = v.x.isFinite() && v.y.isFinite() && v.z.isFinite()
    private fun finite(a: Float, b: Float, c: Float, d: Float): Boolean =
        a.isFinite() && b.isFinite() && c.isFinite() && d.isFinite()

    // ----- Control JSON -----
    private fun encodeControl(p: ControlPacket): ByteArray {
        val root = LinkedHashMap<String, Any?>()
        root.putAll(p.data)
        root["from"] = p.senderId
        root["kind"] = p.kind
        val json = MiniJson.stringify(root).toByteArray(Charsets.UTF_8)
        require(json.size <= MAX_CONTROL_JSON_BYTES) { "Control packet too large: ${json.size}" }
        val out = ByteArray(1 + json.size)
        out[0] = PacketTypes.CONTROL.toByte()
        System.arraycopy(json, 0, out, 1, json.size)
        return out
    }

    private fun decodeControl(bytes: ByteArray, offset: Int, length: Int): Packet? {
        if (length - 1 > MAX_CONTROL_JSON_BYTES) return null
        val text = String(bytes, offset + 1, length - 1, Charsets.UTF_8)
        val root = MiniJson.parseObject(text)
        val from = root.int("from", 0)
        val kind = root.str("kind", "")
        if (kind.isEmpty()) return null
        val data = LinkedHashMap<String, Any?>()
        for ((k, v) in root) if (k != "from" && k != "kind") data[k] = v
        return ControlPacket(from, kind, data)
    }
}
