package com.realwar.app.net

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.realwar.core.net.Transport
import com.realwar.core.net.TransportListener
import com.realwar.core.net.TransportRole
import java.util.concurrent.ConcurrentHashMap

/**
 * Nearby Connections P2P_STAR backend (spec 5.2 / M3). Host advertises; clients discover and
 * connect to the first host; payloads are bytes frames handled by RoomNode. No internet required.
 * All Play services callbacks arrive on the main thread; sendPayload is marshalled to main too.
 */
class NearbyTransport(
    context: Context,
    val role: TransportRole,
    private val endpointName: String,
) : Transport {
    override val kind: String = "nearby"
    override var listener: TransportListener? = null
    private val client: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())
    private val peers = ConcurrentHashMap<String, String>() // endpointId -> endpointName
    @Volatile private var hostEndpointId: String? = null
    @Volatile private var started = false
    @Volatile private var connecting = false

    override val label: String
        get() = if (role == TransportRole.HOST) "Nearby STAR host · ${endpointName}" else "Nearby STAR client · ${endpointName}"

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            listener?.onPacket(bytes, endpointId)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            client.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { listener?.onError("Nearby accept failed: ${it.message}") }
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            connecting = false
            if (resolution.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                if (role == TransportRole.HOST) {
                    val name = peers.put(endpointId, endpointId) // endpoint name not exposed on result; use id
                    listener?.onPeerConnected(endpointId, name ?: endpointId)
                } else {
                    hostEndpointId = endpointId
                    listener?.onPeerConnected(endpointId, "HOST")
                }
            } else {
                listener?.onError("Nearby connection failed: ${resolution.status.statusMessage ?: resolution.status.statusCode}")
                if (role == TransportRole.CLIENT) scheduleRestartDiscovery()
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (role == TransportRole.HOST) {
                peers.remove(endpointId)
            } else if (hostEndpointId == endpointId) {
                hostEndpointId = null
                scheduleRestartDiscovery()
            }
            listener?.onPeerDisconnected(endpointId)
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (connecting || hostEndpointId != null) return
            connecting = true
            client.requestConnection(endpointName, endpointId, lifecycle)
                .addOnFailureListener {
                    connecting = false
                    listener?.onError("Nearby request failed: ${it.message}")
                    scheduleRestartDiscovery()
                }
        }

        override fun onEndpointLost(endpointId: String) {}
    }

    /** Discovery does not re-report an endpoint after a failed request, so restart it after a short delay. */
    private fun scheduleRestartDiscovery() {
        if (role != TransportRole.CLIENT) return
        main.postDelayed({
            if (!started || hostEndpointId != null) return@postDelayed
            connecting = false
            runCatching { client.stopDiscovery() }
            client.startDiscovery(
                SERVICE_ID, discovery,
                DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
            ).addOnFailureListener { listener?.onError("Nearby discovery retry failed: ${it.message}") }
        }, 700L)
    }

    override fun start() {
        if (started) return
        started = true
        main.post {
            val optionsStrategy = Strategy.P2P_STAR
            if (role == TransportRole.HOST) {
                client.startAdvertising(
                    endpointName,
                    SERVICE_ID,
                    lifecycle,
                    AdvertisingOptions.Builder().setStrategy(optionsStrategy).build(),
                ).addOnFailureListener {
                    listener?.onError("Nearby advertising failed: ${it.message}")
                }
            } else {
                client.startDiscovery(
                    SERVICE_ID,
                    discovery,
                    DiscoveryOptions.Builder().setStrategy(optionsStrategy).build(),
                ).addOnFailureListener {
                    listener?.onError("Nearby discovery failed: ${it.message}")
                }
            }
        }
    }

    override fun stop() {
        if (!started) return
        started = false
        main.post {
            runCatching { client.stopAllEndpoints() }
            runCatching { client.stopAdvertising() }
            runCatching { client.stopDiscovery() }
        }
        peers.clear()
        hostEndpointId = null
        connecting = false
    }

    override fun sendToHost(data: ByteArray): Boolean {
        if (role == TransportRole.HOST) return false
        val host = hostEndpointId ?: return false
        return send(host, data)
    }

    override fun sendTo(address: String, data: ByteArray): Boolean = send(address, data)

    private fun send(endpointId: String, data: ByteArray): Boolean {
        if (!started) return false
        val payload = Payload.fromBytes(data)
        main.post {
            client.sendPayload(endpointId, payload)
                .addOnFailureListener { listener?.onError("Nearby send failed: ${it.message}") }
        }
        return true
    }

    override fun broadcast(data: ByteArray): Int {
        val targets = if (role == TransportRole.HOST) peers.keys.toList() else listOfNotNull(hostEndpointId)
        targets.forEach { send(it, data) }
        return targets.size
    }

    override fun peerAddresses(): List<String> =
        if (role == TransportRole.HOST) peers.keys.toList() else listOfNotNull(hostEndpointId)

    companion object {
        const val SERVICE_ID = "com.realwar.app.nearby.STAR.v1"
    }
}
