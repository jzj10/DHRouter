package cn.router.dh.roadbook

import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStop
import cn.router.dh.transit.TransitStopSelection
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32

/** Versioned local snapshot format. No API credentials or search cache are represented here. */
object RoadbookBinaryCodec {
    private const val MAGIC = 0x44485242 // DHRB
    const val CURRENT_VERSION = 1
    private const val MAX_ITEMS = 100_000
    private const val MAX_STRING_BYTES = 1_048_576

    fun encode(roadbook: Roadbook): ByteArray {
        validate(roadbook)
        val body = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(CURRENT_VERSION)
                output.writeString(roadbook.id)
                output.writeNullableString(roadbook.name)
                output.writeString(roadbook.destination.name)
                output.writePoint(roadbook.destination.location)
                output.writeString(roadbook.status.name)
                output.writeLong(roadbook.createdAtEpochMillis)
                output.writeLong(roadbook.updatedAtEpochMillis)
                output.writeCount(roadbook.confirmedPlans.size)
                roadbook.confirmedPlans.forEach { confirmed ->
                    output.writeString(confirmed.id)
                    output.writeInt(confirmed.order)
                    output.writePlan(confirmed.plan)
                }
            }
            bytes.toByteArray()
        }
        val checksum = CRC32().apply { update(body) }.value.toInt()
        return ByteArrayOutputStream(body.size + Int.SIZE_BYTES).use { bytes ->
            bytes.write(body)
            DataOutputStream(bytes).use { it.writeInt(checksum) }
            bytes.toByteArray()
        }
    }

    fun decode(bytes: ByteArray): Roadbook {
        try {
            if (bytes.size < 12) throw IOException("Roadbook file is too short")
            val header = DataInputStream(ByteArrayInputStream(bytes, 0, 8))
            if (header.readInt() != MAGIC) throw IOException("Invalid roadbook file")
            val version = header.readInt()
            if (version != CURRENT_VERSION) throw UnsupportedRoadbookVersionException(version)

            val bodySize = bytes.size - Int.SIZE_BYTES
            val expectedChecksum = DataInputStream(
                ByteArrayInputStream(bytes, bodySize, Int.SIZE_BYTES),
            ).use { it.readInt() }
            val actualChecksum = CRC32().apply { update(bytes, 0, bodySize) }.value.toInt()
            if (actualChecksum != expectedChecksum) throw IOException("Roadbook checksum mismatch")

            val roadbook = DataInputStream(ByteArrayInputStream(bytes, 0, bodySize)).use { input ->
                if (input.readInt() != MAGIC) throw IOException("Invalid roadbook file")
                input.readInt() // Already checked above.
                val id = input.readString()
                val name = input.readNullableString()
                val destination = RoadbookDestination(input.readString(), input.readPoint())
                val status = input.readEnum<RoadbookStatus>()
                val createdAt = input.readLong()
                val updatedAt = input.readLong()
                val count = input.readCount()
                val confirmedPlans = List(count) {
                    ConfirmedRoutePlan(
                        id = input.readString(),
                        order = input.readInt(),
                        plan = input.readPlan(),
                    )
                }
                if (input.available() != 0) throw IOException("Unexpected trailing roadbook data")
                Roadbook(id, name, destination, status, confirmedPlans, createdAt, updatedAt)
            }
            validate(roadbook)
            return roadbook
        } catch (error: UnsupportedRoadbookVersionException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("Roadbook data is invalid", error)
        }
    }

    private fun validate(roadbook: Roadbook) {
        require(roadbook.id.isNotBlank())
        require(roadbook.destination.name.isNotBlank())
        require(roadbook.createdAtEpochMillis >= 0)
        require(roadbook.updatedAtEpochMillis >= roadbook.createdAtEpochMillis)
        require(roadbook.confirmedPlans.size <= MAX_ITEMS)
        require(roadbook.confirmedPlans.map { it.id }.distinct().size == roadbook.confirmedPlans.size)
        roadbook.confirmedPlans.forEachIndexed { index, confirmed ->
            require(confirmed.id.isNotBlank())
            require(confirmed.order == index)
            require(confirmed.plan.isValid)
            require(confirmed.plan.destination == roadbook.destination)
        }
        require(roadbook.status != RoadbookStatus.COMPLETED || roadbook.confirmedPlans.isNotEmpty())
    }

    private fun DataOutputStream.writePlan(plan: RoutePlan) {
        writeString(plan.id)
        writeStopSelection(plan.origin)
        writeString(plan.destination.name)
        writePoint(plan.destination.location)
        writeInt(plan.totalDurationSeconds)
        writeNullableInt(plan.walkingDistanceMeters)
        writeNullableInt(plan.transferCount)
        writeNullableInt(plan.fareMinorUnits)
        writeNullableLong(plan.dataUpdatedAtEpochMillis)
        writeNullableString(plan.dataSourceLabel)
        writeBoolean(plan.isDevelopmentData)
        writeCount(plan.steps.size)
        plan.steps.forEach { step ->
            writeString(step.kind.name)
            writeString(step.title)
            writeNullableString(step.detail)
            writeNullableString(step.lineName)
            writeNullableString(step.fromStop)
            writeNullableString(step.toStop)
            writeNullableInt(step.distanceMeters)
            writeNullableInt(step.durationSeconds)
        }
    }

    private fun DataInputStream.readPlan(): RoutePlan {
        val id = readString()
        val origin = readStopSelection()
        val destination = RoadbookDestination(readString(), readPoint())
        val totalDuration = readInt()
        val walkingDistance = readNullableInt()
        val transferCount = readNullableInt()
        val fare = readNullableInt()
        val updatedAt = readNullableLong()
        val dataSourceLabel = readNullableString()
        val isDevelopmentData = readBoolean()
        val steps = List(readCount()) {
            RoutePlanStep(
                kind = readEnum(),
                title = readString(),
                detail = readNullableString(),
                lineName = readNullableString(),
                fromStop = readNullableString(),
                toStop = readNullableString(),
                distanceMeters = readNullableInt(),
                durationSeconds = readNullableInt(),
            )
        }
        return RoutePlan(
            id = id,
            origin = origin,
            destination = destination,
            totalDurationSeconds = totalDuration,
            steps = steps,
            walkingDistanceMeters = walkingDistance,
            transferCount = transferCount,
            fareMinorUnits = fare,
            dataUpdatedAtEpochMillis = updatedAt,
            dataSourceLabel = dataSourceLabel,
            isDevelopmentData = isDevelopmentData,
        )
    }

    private fun DataOutputStream.writeStopSelection(selection: TransitStopSelection) {
        val stop = selection.stop
        writeNullableString(stop.id)
        writeString(stop.city)
        writeString(stop.name)
        writeNullablePoint(stop.location)
        writeNullableString(stop.direction)
        writeCount(stop.routeNames.size)
        stop.routeNames.forEach { writeString(it) }
        writeNullableString(selection.routeId)
        writeNullableString(selection.routeName)
        writeNullableString(selection.directionId)
        writeNullableString(selection.directionName)
    }

    private fun DataInputStream.readStopSelection(): TransitStopSelection {
        val stop = TransitStop(
            id = readNullableString(),
            city = readString(),
            name = readString(),
            location = readNullablePoint(),
            direction = readNullableString(),
            routeNames = List(readCount()) { readString() },
        )
        return TransitStopSelection(
            stop = stop,
            routeId = readNullableString(),
            routeName = readNullableString(),
            directionId = readNullableString(),
            directionName = readNullableString(),
        )
    }

    private fun DataOutputStream.writePoint(point: GeoPoint) {
        writeDouble(point.latitude)
        writeDouble(point.longitude)
    }

    private fun DataInputStream.readPoint(): GeoPoint = GeoPoint(readDouble(), readDouble())

    private fun DataOutputStream.writeNullablePoint(point: GeoPoint?) {
        writeBoolean(point != null)
        if (point != null) writePoint(point)
    }

    private fun DataInputStream.readNullablePoint(): GeoPoint? = if (readBoolean()) readPoint() else null

    private fun DataOutputStream.writeNullableString(value: String?) {
        writeBoolean(value != null)
        if (value != null) writeString(value)
    }

    private fun DataInputStream.readNullableString(): String? = if (readBoolean()) readString() else null

    private fun DataOutputStream.writeString(value: String) {
        val encoded = value.toByteArray(Charsets.UTF_8)
        if (encoded.size > MAX_STRING_BYTES) throw IOException("Roadbook text field is too large")
        writeInt(encoded.size)
        write(encoded)
    }

    private fun DataInputStream.readString(): String {
        val size = readInt()
        if (size !in 0..MAX_STRING_BYTES || size > available()) {
            throw IOException("Invalid roadbook text field")
        }
        val encoded = ByteArray(size)
        readFully(encoded)
        return encoded.toString(Charsets.UTF_8)
    }

    private fun DataOutputStream.writeCount(count: Int) {
        if (count !in 0..MAX_ITEMS) throw IOException("Invalid roadbook item count")
        writeInt(count)
    }

    private fun DataInputStream.readCount(): Int = readInt().also {
        if (it !in 0..MAX_ITEMS) throw IOException("Invalid roadbook item count")
    }

    private fun DataOutputStream.writeNullableInt(value: Int?) {
        writeBoolean(value != null)
        if (value != null) writeInt(value)
    }

    private fun DataInputStream.readNullableInt(): Int? = if (readBoolean()) readInt() else null

    private fun DataOutputStream.writeNullableLong(value: Long?) {
        writeBoolean(value != null)
        if (value != null) writeLong(value)
    }

    private fun DataInputStream.readNullableLong(): Long? = if (readBoolean()) readLong() else null

    private inline fun <reified T : Enum<T>> DataInputStream.readEnum(): T {
        val name = readString()
        return enumValues<T>().firstOrNull { it.name == name }
            ?: throw IOException("Unknown roadbook enum value")
    }
}

class UnsupportedRoadbookVersionException(val version: Int) :
    IOException("Unsupported roadbook version: $version")
