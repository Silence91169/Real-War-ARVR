package com.realwar.core.telemetry

import com.realwar.core.depth.DepthSample
import com.realwar.core.depth.DepthVetoPolicy
import com.realwar.core.hit.BodyCalibration
import com.realwar.core.hit.HitPolicy
import com.realwar.core.hit.HitResolution
import com.realwar.core.hit.HitResolver
import com.realwar.core.hit.PeerHitInput
import com.realwar.core.hit.ShotRequest
import com.realwar.core.hit.Verdict
import com.realwar.core.math.CameraIntrinsics
import com.realwar.core.math.CameraModel
import com.realwar.core.math.NormPoint
import com.realwar.core.math.NormRect
import com.realwar.core.math.Pose
import com.realwar.core.math.Quat
import com.realwar.core.math.RoiCrop
import com.realwar.core.math.Vec3
import com.realwar.core.pose.PoseRecord
import com.realwar.core.pose.TrackingState
import com.realwar.core.vision.Detection
import com.realwar.core.vision.DetectorFrame
import com.realwar.core.vision.DetectorVetoPolicy
import com.realwar.core.vision.NoDetectionPolicy

/** Complete, replayable evidence for one shot: inputs + policy + logged outcome. */
data class ShotLogRecord(
    val wallTimeMs: Long,
    val sessionId: String,
    val phoneModel: String,
    val localFrameTimeNs: Long,
    val hostFrameTimeNs: Long,
    val shot: ShotRequest,
    val peers: List<PeerHitInput>,
    val policy: HitPolicy,
    val resolution: HitResolution,
    val feedbackMs: Float? = null,
    val verdictLatencyMs: Float? = null,
    val extra: Map<String, Any?> = emptyMap(),
) {
    fun toMap(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        m["kind"] = "shot"
        m["wallTimeMs"] = wallTimeMs
        m["sessionId"] = sessionId
        m["phoneModel"] = phoneModel
        m["localFrameTimeNs"] = localFrameTimeNs
        m["hostFrameTimeNs"] = hostFrameTimeNs
        m["shot"] = shotToMap(shot)
        m["peers"] = peers.map { peerToMap(it) }
        m["policy"] = policyToMap(policy)
        m["resolution"] = resolutionToMap(resolution)
        if (feedbackMs != null) m["feedbackMs"] = feedbackMs
        if (verdictLatencyMs != null) m["verdictLatencyMs"] = verdictLatencyMs
        if (extra.isNotEmpty()) m["extra"] = extra
        return m
    }

    fun toJsonLine(): String = MiniJson.stringify(toMap())

    companion object {
        fun fromMap(m: Map<String, Any?>): ShotLogRecord? {
            if (m.str("kind", "shot") != "shot") return null
            val shot = shotFromMap(m.obj("shot")) ?: return null
            val peers = m.list("peers").mapNotNull { peerFromMap(it.asJsonMap()) }
            val policy = policyFromMap(m.obj("policy"))
            val resMap = m.obj("resolution")
            val verdict = enumOrNull<Verdict>(resMap.str("verdict")) ?: return null
            val targetId = if (resMap["targetId"] == null) null else resMap.int("targetId")
            val distance = if (resMap["targetDistanceMeters"] == null) null else resMap.float("targetDistanceMeters")
            val resolution = HitResolution(
                verdict = verdict,
                targetId = targetId,
                targetDistanceMeters = distance,
                candidates = emptyList(),
                detectorVeto = null,
                depthVeto = null,
                rayOrigin = Vec3.ZERO,
                rayDirection = Vec3.FORWARD,
                evidenceFlags = resMap.int("evidenceFlags"),
                detectorFrameAgeMs = if (resMap["detectorFrameAgeMs"] == null) null else resMap.long("detectorFrameAgeMs"),
                summary = resMap.str("summary"),
            )
            return ShotLogRecord(
                wallTimeMs = m.long("wallTimeMs"),
                sessionId = m.str("sessionId"),
                phoneModel = m.str("phoneModel"),
                localFrameTimeNs = m.long("localFrameTimeNs"),
                hostFrameTimeNs = m.long("hostFrameTimeNs"),
                shot = shot,
                peers = peers,
                policy = policy,
                resolution = resolution,
                feedbackMs = if (m["feedbackMs"] == null) null else m.float("feedbackMs"),
                verdictLatencyMs = if (m["verdictLatencyMs"] == null) null else m.float("verdictLatencyMs"),
                extra = m.obj("extra"),
            )
        }

        fun shotToMap(s: ShotRequest): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            m["shooterId"] = s.shooterId
            m["shooterTeam"] = s.shooterTeam
            m["shotSeq"] = s.shotSeq
            m["frameTimeNs"] = s.frameTimeNs
            m["weaponId"] = s.weaponId
            m["aimX"] = s.aimPoint.x
            m["aimY"] = s.aimPoint.y
            m["camera"] = mapOf(
                "w" to s.camera.intrinsics.width, "h" to s.camera.intrinsics.height,
                "fx" to s.camera.intrinsics.fx, "fy" to s.camera.intrinsics.fy,
                "cx" to s.camera.intrinsics.cx, "cy" to s.camera.intrinsics.cy,
                "pose" to poseToList(s.camera.pose),
            )
            m["detector"] = s.detectorFrame?.let { detectorToMap(it) }
            m["depth"] = s.depthSample?.let { depthToMap(it) }
            return m
        }

        fun shotFromMap(m: Map<String, Any?>): ShotRequest? {
            if (m.isEmpty()) return null
            val cam = m.obj("camera")
            val intr = CameraIntrinsics(
                fx = cam.float("fx"), fy = cam.float("fy"), cx = cam.float("cx"), cy = cam.float("cy"),
                width = cam.int("w"), height = cam.int("h"),
            )
            val pose = poseFromList(cam.list("pose")) ?: return null
            return ShotRequest(
                shooterId = m.int("shooterId"),
                shooterTeam = m.int("shooterTeam"),
                shotSeq = m.int("shotSeq"),
                frameTimeNs = m.long("frameTimeNs"),
                camera = CameraModel(pose, intr),
                weaponId = m.int("weaponId"),
                aimPoint = NormPoint(m.float("aimX", 0.5f), m.float("aimY", 0.5f)),
                detectorFrame = if (m["detector"] == null) null else detectorFromMap(m.obj("detector")),
                depthSample = if (m["depth"] == null) null else depthFromMap(m.obj("depth")),
            )
        }

        private fun detectorToMap(f: DetectorFrame): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            m["timestampNs"] = f.timestampNs
            m["imageWidth"] = f.imageWidth
            m["imageHeight"] = f.imageHeight
            m["latencyMs"] = f.latencyMs
            m["detector"] = f.detector
            if (f.visionFps != null) m["visionFps"] = f.visionFps
            f.crop?.let { m["crop"] = listOf(it.left, it.top, it.width, it.height, it.sourceWidth, it.sourceHeight) }
            m["detections"] = f.detections.map { d ->
                mapOf("box" to d.box.toList(), "score" to d.score, "classId" to d.classId)
            }
            return m
        }

        private fun detectorFromMap(m: Map<String, Any?>): DetectorFrame? {
            if (m.isEmpty()) return null
            val cropList = m.list("crop")
            val crop = if (cropList.size >= 6) {
                RoiCrop(
                    cropList[0].asInt(), cropList[1].asInt(), cropList[2].asInt(), cropList[3].asInt(),
                    cropList[4].asInt(), cropList[5].asInt(),
                )
            } else null
            val detections = m.list("detections").mapNotNull { raw ->
                val dm = raw.asJsonMap()
                val box = dm.list("box").map { (it as? Number)?.toFloat() ?: 0f }
                if (box.size < 4) return@mapNotNull null
                Detection(NormRect.fromList(box), dm.float("score"), dm.int("classId"))
            }
            return DetectorFrame(
                timestampNs = m.long("timestampNs"),
                imageWidth = m.int("imageWidth"),
                imageHeight = m.int("imageHeight"),
                detections = detections,
                latencyMs = m.float("latencyMs"),
                crop = crop,
                detector = m.str("detector", "yolo26n"),
                visionFps = if (m["visionFps"] == null) null else m.float("visionFps"),
            )
        }

        private fun depthToMap(d: DepthSample): Map<String, Any?> = mapOf(
            "distanceMeters" to d.distanceMeters, "confidence" to d.confidence, "valid" to d.valid,
            "timestampNs" to d.timestampNs, "source" to d.source, "width" to d.width, "height" to d.height,
        )

        private fun depthFromMap(m: Map<String, Any?>): DepthSample? {
            if (m.isEmpty()) return null
            return DepthSample(
                distanceMeters = m.float("distanceMeters"), confidence = m.float("confidence"),
                valid = m.bool("valid"), timestampNs = m.long("timestampNs"),
                source = m.str("source", "arcore_depth"), width = m.int("width"), height = m.int("height"),
            )
        }

        private fun peerToMap(p: PeerHitInput): Map<String, Any?> = mapOf(
            "playerId" to p.playerId,
            "team" to p.team,
            "alive" to p.alive,
            "calibration" to listOf(
                p.calibration.backOffsetMeters, p.calibration.downOffsetMeters,
                p.calibration.heightMeters, p.calibration.radiusMeters,
            ),
            "samples" to p.samples.map { s ->
                listOf(
                    s.seq, s.timeNs, s.position.x, s.position.y, s.position.z,
                    s.rotation.x, s.rotation.y, s.rotation.z, s.rotation.w,
                    s.tracking.ordinal, s.confidence, if (s.driftFlag) 1 else 0,
                )
            },
        )

        private fun peerFromMap(m: Map<String, Any?>): PeerHitInput? {
            if (m.isEmpty()) return null
            val cal = m.list("calibration").map { (it as? Number)?.toFloat() ?: 0f }
            val calibration = if (cal.size >= 4) BodyCalibration(cal[0], cal[1], cal[2], cal[3]) else BodyCalibration.DEFAULT
            val samples = m.list("samples").mapNotNull { raw ->
                val v = raw as? List<*> ?: return@mapNotNull null
                if (v.size < 12) return@mapNotNull null
                fun f(i: Int) = (v[i] as? Number)?.toFloat() ?: 0f
                fun l(i: Int) = (v[i] as? Number)?.toLong() ?: 0L
                PoseRecord(
                    seq = (v[0] as? Number)?.toInt() ?: 0,
                    timeNs = l(1),
                    position = Vec3(f(2), f(3), f(4)),
                    rotation = Quat(f(5), f(6), f(7), f(8)),
                    tracking = TrackingState.entries.getOrElse((v[9] as? Number)?.toInt() ?: 0) { TrackingState.LOST },
                    confidence = f(10),
                    driftFlag = ((v[11] as? Number)?.toInt() ?: 0) != 0,
                )
            }
            return PeerHitInput(m.int("playerId"), m.int("team"), calibration, m.bool("alive", true), samples)
        }

        fun policyToMap(p: HitPolicy): Map<String, Any?> = mapOf(
            "friendlyFire" to p.friendlyFire,
            "maxDetectorAgeNs" to p.maxDetectorAgeNs,
            "verdictWindowMs" to p.verdictWindowMs,
            "baseRadiusSlackMeters" to p.baseRadiusSlackMeters,
            "angularSlackRadians" to p.angularSlackRadians,
            "maxAngularSlackMeters" to p.maxAngularSlackMeters,
            "driftSlackMeters" to p.driftSlackMeters,
            "lowConfidenceSlackMeters" to p.lowConfidenceSlackMeters,
            "lowConfidenceThreshold" to p.lowConfidenceThreshold,
            "lenientMinPoseConfidence" to p.lenientMinPoseConfidence,
            "minTargetDistanceMeters" to p.minTargetDistanceMeters,
            "maxTargetDistanceMeters" to p.maxTargetDistanceMeters,
            "detector" to mapOf(
                "noDetectionPolicy" to p.detector.noDetectionPolicy.name,
                "strictNoDetectionDistanceMeters" to p.detector.strictNoDetectionDistanceMeters,
                "iouGate" to p.detector.iouGate,
                "centerGate" to p.detector.centerGate,
                "centerCostWeight" to p.detector.centerCostWeight,
                "sizeRatioGate" to p.detector.sizeRatioGate,
                "sizeCostWeight" to p.detector.sizeCostWeight,
                "lenientMinPoseConfidence" to p.detector.lenientMinPoseConfidence,
            ),
            "depth" to mapOf(
                "baseMarginMeters" to p.depth.baseMarginMeters,
                "quadraticMargin" to p.depth.quadraticMargin,
                "maxMarginMeters" to p.depth.maxMarginMeters,
                "minConfidence" to p.depth.minConfidence,
                "minValidDepthMeters" to p.depth.minValidDepthMeters,
                "maxSampleAgeNs" to p.depth.maxSampleAgeNs,
            ),
        )

        fun policyFromMap(m: Map<String, Any?>): HitPolicy {
            val d = HitPolicy()
            if (m.isEmpty()) return d
            val dm = m.obj("detector")
            val dep = m.obj("depth")
            val detector = DetectorVetoPolicy(
                noDetectionPolicy = enumOrNull<NoDetectionPolicy>(dm.str("noDetectionPolicy")) ?: d.detector.noDetectionPolicy,
                strictNoDetectionDistanceMeters = dm.float("strictNoDetectionDistanceMeters", d.detector.strictNoDetectionDistanceMeters),
                iouGate = dm.float("iouGate", d.detector.iouGate),
                centerGate = dm.float("centerGate", d.detector.centerGate),
                centerCostWeight = dm.float("centerCostWeight", d.detector.centerCostWeight),
                sizeRatioGate = dm.float("sizeRatioGate", d.detector.sizeRatioGate),
                sizeCostWeight = dm.float("sizeCostWeight", d.detector.sizeCostWeight),
                lenientMinPoseConfidence = dm.float("lenientMinPoseConfidence", d.detector.lenientMinPoseConfidence),
            )
            val depth = DepthVetoPolicy(
                baseMarginMeters = dep.float("baseMarginMeters", d.depth.baseMarginMeters),
                quadraticMargin = dep.float("quadraticMargin", d.depth.quadraticMargin),
                maxMarginMeters = dep.float("maxMarginMeters", d.depth.maxMarginMeters),
                minConfidence = dep.float("minConfidence", d.depth.minConfidence),
                minValidDepthMeters = dep.float("minValidDepthMeters", d.depth.minValidDepthMeters),
                maxSampleAgeNs = dep.long("maxSampleAgeNs", d.depth.maxSampleAgeNs),
            )
            return HitPolicy(
                detector = detector,
                depth = depth,
                friendlyFire = m.bool("friendlyFire", d.friendlyFire),
                maxDetectorAgeNs = m.long("maxDetectorAgeNs", d.maxDetectorAgeNs),
                verdictWindowMs = m.int("verdictWindowMs", d.verdictWindowMs),
                baseRadiusSlackMeters = m.float("baseRadiusSlackMeters", d.baseRadiusSlackMeters),
                angularSlackRadians = m.float("angularSlackRadians", d.angularSlackRadians),
                maxAngularSlackMeters = m.float("maxAngularSlackMeters", d.maxAngularSlackMeters),
                driftSlackMeters = m.float("driftSlackMeters", d.driftSlackMeters),
                lowConfidenceSlackMeters = m.float("lowConfidenceSlackMeters", d.lowConfidenceSlackMeters),
                lowConfidenceThreshold = m.float("lowConfidenceThreshold", d.lowConfidenceThreshold),
                lenientMinPoseConfidence = m.float("lenientMinPoseConfidence", d.lenientMinPoseConfidence),
                minTargetDistanceMeters = m.float("minTargetDistanceMeters", d.minTargetDistanceMeters),
                maxTargetDistanceMeters = m.float("maxTargetDistanceMeters", d.maxTargetDistanceMeters),
            )
        }

        private fun resolutionToMap(r: HitResolution): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            m["verdict"] = r.verdict.name
            m["targetId"] = r.targetId
            m["targetDistanceMeters"] = r.targetDistanceMeters
            m["evidenceFlags"] = r.evidenceFlags
            m["detectorFrameAgeMs"] = r.detectorFrameAgeMs
            m["summary"] = r.summary
            m["candidates"] = r.candidates.map {
                mapOf(
                    "playerId" to it.playerId, "distanceMeters" to it.distanceMeters,
                    "effectiveRadiusMeters" to it.effectiveRadiusMeters, "confidence" to it.confidence,
                    "extrapolated" to it.extrapolated, "driftFlag" to it.driftFlag,
                )
            }
            r.detectorVeto?.let { d ->
                m["detectorVeto"] = mapOf(
                    "status" to d.status.name, "blocking" to d.blocking, "reason" to d.reason,
                    "associatedTargetIndex" to d.associatedTargetIndex,
                    "blockingDetectionIndex" to d.blockingDetectionIndex,
                    "crosshairDetectionIndices" to d.crosshairDetectionIndices,
                )
            }
            r.depthVeto?.let { d ->
                m["depthVeto"] = mapOf(
                    "status" to d.status.name, "blocking" to d.blocking, "reason" to d.reason,
                    "sampledDepthMeters" to d.sampledDepthMeters, "confidence" to d.confidence,
                    "marginMeters" to d.marginMeters,
                )
            }
            return m
        }

        fun poseToList(p: Pose): List<Float> = listOf(
            p.position.x, p.position.y, p.position.z,
            p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w,
        )

        fun poseFromList(v: List<Any?>): Pose? {
            if (v.size < 7) return null
            val f = v.map { (it as? Number)?.toFloat() ?: 0f }
            return Pose(Vec3(f[0], f[1], f[2]), Quat(f[3], f[4], f[5], f[6]).normalized())
        }

        fun vecToMap(v: Vec3): List<Float> = listOf(v.x, v.y, v.z)

        fun vecFromList(v: List<Any?>): Vec3 {
            if (v.size < 3) return Vec3.ZERO
            return Vec3(v[0].asFloat(), v[1].asFloat(), v[2].asFloat())
        }

        private fun Any?.asInt(): Int = (this as? Number)?.toInt() ?: 0
        private fun Any?.asFloat(): Float = (this as? Number)?.toFloat() ?: 0f

        inline fun <reified T : Enum<T>> enumOrNull(name: String): T? =
            enumValues<T>().firstOrNull { it.name == name }
    }
}

/** A per-second telemetry snapshot written as one JSON line (poses, rates, thermal, clock, peers). */
data class TelemetrySecond(
    val wallTimeMs: Long,
    val sessionId: String,
    val phoneModel: String,
    val hostTimeNs: Long,
    val localElapsedNs: Long,
    val tracking: String,
    val trackingReason: String? = null,
    val fps: Float,
    val frameCount: Long,
    val cameraSharedPose: Pose? = null,
    val depthEnabled: Boolean = false,
    val depthAvailable: Boolean = false,
    val depthSampleMeters: Float? = null,
    val depthConfidence: Float? = null,
    val thermalStatus: String = "UNKNOWN",
    val thermalHeadroom: Float? = null,
    val thermalLabel: String = "NOMINAL",
    val governorLevel: String = "NORMAL",
    val detectorHz: Float? = null,
    val detectorLatencyMsP50: Float? = null,
    val detectorLatencyMsP95: Float? = null,
    val clockSynced: Boolean = false,
    val clockOffsetMs: Float? = null,
    val clockRttMs: Float? = null,
    val peersTracked: Int = 0,
    val peersTotal: Int = 0,
    val peerPoseAgesMs: Map<Int, Long> = emptyMap(),
    val rttP50Ms: Float? = null,
    val rttP95Ms: Float? = null,
    val lossRate: Float? = null,
    val sharedFrameCalibrated: Boolean = false,
    val sharedFrameAnchor: String? = null,
    val sharedFrameCorrectionM: Float? = null,
    val batteryPct: Int? = null,
    val batteryTempC: Float? = null,
    val extra: Map<String, Any?> = emptyMap(),
) {
    fun toMap(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        m["kind"] = "telemetry"
        m["wallTimeMs"] = wallTimeMs
        m["sessionId"] = sessionId
        m["phoneModel"] = phoneModel
        m["hostTimeNs"] = hostTimeNs
        m["localElapsedNs"] = localElapsedNs
        m["tracking"] = tracking
        if (trackingReason != null) m["trackingReason"] = trackingReason
        m["fps"] = fps
        m["frameCount"] = frameCount
        if (cameraSharedPose != null) m["cameraSharedPose"] = ShotLogRecord.poseToList(cameraSharedPose)
        m["depthEnabled"] = depthEnabled
        m["depthAvailable"] = depthAvailable
        if (depthSampleMeters != null) m["depthSampleMeters"] = depthSampleMeters
        if (depthConfidence != null) m["depthConfidence"] = depthConfidence
        m["thermalStatus"] = thermalStatus
        if (thermalHeadroom != null) m["thermalHeadroom"] = thermalHeadroom
        m["thermalLabel"] = thermalLabel
        m["governorLevel"] = governorLevel
        if (detectorHz != null) m["detectorHz"] = detectorHz
        if (detectorLatencyMsP50 != null) m["detectorLatencyMsP50"] = detectorLatencyMsP50
        if (detectorLatencyMsP95 != null) m["detectorLatencyMsP95"] = detectorLatencyMsP95
        m["clockSynced"] = clockSynced
        if (clockOffsetMs != null) m["clockOffsetMs"] = clockOffsetMs
        if (clockRttMs != null) m["clockRttMs"] = clockRttMs
        m["peersTracked"] = peersTracked
        m["peersTotal"] = peersTotal
        if (peerPoseAgesMs.isNotEmpty()) m["peerPoseAgesMs"] = peerPoseAgesMs.mapKeys { it.key.toString() }
        if (rttP50Ms != null) m["rttP50Ms"] = rttP50Ms
        if (rttP95Ms != null) m["rttP95Ms"] = rttP95Ms
        if (lossRate != null) m["lossRate"] = lossRate
        m["sharedFrameCalibrated"] = sharedFrameCalibrated
        if (sharedFrameAnchor != null) m["sharedFrameAnchor"] = sharedFrameAnchor
        if (sharedFrameCorrectionM != null) m["sharedFrameCorrectionM"] = sharedFrameCorrectionM
        if (batteryPct != null) m["batteryPct"] = batteryPct
        if (batteryTempC != null) m["batteryTempC"] = batteryTempC
        if (extra.isNotEmpty()) m["extra"] = extra
        return m
    }

    fun toJsonLine(): String = MiniJson.stringify(toMap())

    companion object {
        fun fromJsonLine(line: String): TelemetrySecond? {
            val m = try { MiniJson.parseObject(line) } catch (_: Exception) { return null }
            if (m.str("kind") != "telemetry") return null
            return TelemetrySecond(
                wallTimeMs = m.long("wallTimeMs"), sessionId = m.str("sessionId"), phoneModel = m.str("phoneModel"),
                hostTimeNs = m.long("hostTimeNs"), localElapsedNs = m.long("localElapsedNs"),
                tracking = m.str("tracking"), trackingReason = m["trackingReason"] as? String,
                fps = m.float("fps"), frameCount = m.long("frameCount"),
                cameraSharedPose = if (m["cameraSharedPose"] == null) null else ShotLogRecord.poseFromList(m.list("cameraSharedPose")),
                depthEnabled = m.bool("depthEnabled"), depthAvailable = m.bool("depthAvailable"),
                depthSampleMeters = if (m["depthSampleMeters"] == null) null else m.float("depthSampleMeters"),
                depthConfidence = if (m["depthConfidence"] == null) null else m.float("depthConfidence"),
                thermalStatus = m.str("thermalStatus", "UNKNOWN"),
                thermalHeadroom = if (m["thermalHeadroom"] == null) null else m.float("thermalHeadroom"),
                thermalLabel = m.str("thermalLabel", "NOMINAL"), governorLevel = m.str("governorLevel", "NORMAL"),
                detectorHz = if (m["detectorHz"] == null) null else m.float("detectorHz"),
                detectorLatencyMsP50 = if (m["detectorLatencyMsP50"] == null) null else m.float("detectorLatencyMsP50"),
                detectorLatencyMsP95 = if (m["detectorLatencyMsP95"] == null) null else m.float("detectorLatencyMsP95"),
                clockSynced = m.bool("clockSynced"),
                clockOffsetMs = if (m["clockOffsetMs"] == null) null else m.float("clockOffsetMs"),
                clockRttMs = if (m["clockRttMs"] == null) null else m.float("clockRttMs"),
                peersTracked = m.int("peersTracked"), peersTotal = m.int("peersTotal"),
                peerPoseAgesMs = m.obj("peerPoseAgesMs").entries.associate { (it.key.toIntOrNull() ?: 0) to ((it.value as? Number)?.toLong() ?: 0L) },
                rttP50Ms = if (m["rttP50Ms"] == null) null else m.float("rttP50Ms"),
                rttP95Ms = if (m["rttP95Ms"] == null) null else m.float("rttP95Ms"),
                lossRate = if (m["lossRate"] == null) null else m.float("lossRate"),
                sharedFrameCalibrated = m.bool("sharedFrameCalibrated"),
                sharedFrameAnchor = m["sharedFrameAnchor"] as? String,
                sharedFrameCorrectionM = if (m["sharedFrameCorrectionM"] == null) null else m.float("sharedFrameCorrectionM"),
                batteryPct = if (m["batteryPct"] == null) null else m.int("batteryPct"),
                batteryTempC = if (m["batteryTempC"] == null) null else m.float("batteryTempC"),
                extra = m.obj("extra"),
            )
        }
    }
}

data class ReplayOutcome(
    val record: ShotLogRecord,
    val recomputed: HitResolution,
    val verdictMatches: Boolean,
    val targetMatches: Boolean,
)

/** Offline replayer: re-runs HitResolver on logged shot records with optional policy overrides. */
object ReplayEngine {
    fun replay(record: ShotLogRecord, policyOverride: HitPolicy = record.policy): ReplayOutcome {
        val re = HitResolver.resolve(record.shot, record.peers, policyOverride)
        return ReplayOutcome(
            record = record,
            recomputed = re,
            verdictMatches = re.verdict == record.resolution.verdict,
            targetMatches = re.targetId == record.resolution.targetId,
        )
    }
}
