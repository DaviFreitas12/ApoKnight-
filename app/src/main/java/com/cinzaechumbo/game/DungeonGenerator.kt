package com.cinzaechumbo.game

import android.graphics.RectF
import kotlin.math.abs

data class BiomeTheme(
    val name: String,
    val floorColor: Int,
    val floorAltColor: Int,
    val gridColor: Int,
    val wallColor: Int,
    val wallTopColor: Int,
    val coverFillColor: Int,
    val coverBorderColor: Int
)

object BiomeCatalog {
    val shelterBase = BiomeTheme(
        name = "O ABRIGO (BASE)",
        floorColor = 0xFF232931.toInt(),
        floorAltColor = 0xFF282F38.toInt(),
        gridColor = 0xFF1A1F26.toInt(),
        wallColor = 0xFF455A64.toInt(),
        wallTopColor = 0xFF607D8B.toInt(),
        coverFillColor = 0xFF37474F.toInt(),
        coverBorderColor = 0xFFFFCA28.toInt()
    )

    private val rustSector = BiomeTheme(
        name = "SETOR FERRUGEM",
        floorColor = 0xFF1E2229.toInt(),
        floorAltColor = 0xFF232830.toInt(),
        gridColor = 0xFF16191F.toInt(),
        wallColor = 0xFFB83B14.toInt(),
        wallTopColor = 0xFFE65100.toInt(),
        coverFillColor = 0xFF37474F.toInt(),
        coverBorderColor = 0xFFFF8F00.toInt()
    )

    private val toxicPlant = BiomeTheme(
        name = "USINA TÓXICA",
        floorColor = 0xFF19241E.toInt(),
        floorAltColor = 0xFF1E2B24.toInt(),
        gridColor = 0xFF121B16.toInt(),
        wallColor = 0xFF2E7D32.toInt(),
        wallTopColor = 0xFF4CAF50.toInt(),
        coverFillColor = 0xFF2E3B32.toInt(),
        coverBorderColor = 0xFF76FF03.toInt()
    )

    private val cryoCore = BiomeTheme(
        name = "NÚCLEO CRIOGÊNICO",
        floorColor = 0xFF161E29.toInt(),
        floorAltColor = 0xFF1B2533.toInt(),
        gridColor = 0xFF10161F.toInt(),
        wallColor = 0xFF00838F.toInt(),
        wallTopColor = 0xFF00BCD4.toInt(),
        coverFillColor = 0xFF283545.toInt(),
        coverBorderColor = 0xFF00E5FF.toInt()
    )

    fun forFloor(floorNumber: Int): BiomeTheme {
        return when ((floorNumber - 1) % 3) {
            0 -> rustSector
            1 -> toxicPlant
            else -> cryoCore
        }
    }
}

enum class RoomType(val label: String, val mapColor: Int) {
    START("INÍCIO", 0xFF26A69A.toInt()),
    COMBAT("COMBATE", 0xFFE53935.toInt()),
    CHEST("ARSENAL", 0xFFFFCA28.toInt()),
    TERMINAL("TERMINAL", 0xFF29B6F6.toInt()),
    BOSS("CHEFE", 0xFFAB47BC.toInt())
}

enum class Direction(val dx: Int, val dy: Int) {
    NORTH(0, -1),
    SOUTH(0, 1),
    WEST(-1, 0),
    EAST(1, 0);

    fun opposite(): Direction = when (this) {
        NORTH -> SOUTH
        SOUTH -> NORTH
        WEST -> EAST
        EAST -> WEST
    }
}

data class DungeonRoom(
    val id: Int,
    val gridX: Int,
    val gridY: Int,
    val type: RoomType,
    val rect: RectF,
    val doors: MutableSet<Direction> = mutableSetOf(),
    val covers: MutableList<CoverBlock> = mutableListOf(),
    var isDiscovered: Boolean = false,
    var isCleared: Boolean = false,
    var isLocked: Boolean = false
) {
    val centerX: Float get() = rect.centerX()
    val centerY: Float get() = rect.centerY()
}

data class Corridor(
    val rect: RectF,
    val isHorizontal: Boolean,
    val roomA: DungeonRoom,
    val roomB: DungeonRoom
)

data class DungeonFloor(
    val floorNumber: Int,
    val biome: BiomeTheme,
    val rooms: List<DungeonRoom>,
    val corridors: List<Corridor>,
    val startRoom: DungeonRoom,
    val bossRoom: DungeonRoom
)

object DungeonGenerator {
    const val ROOM_SPACING = 1750f
    const val DOOR_HALF_WIDTH = 115f

    fun generateFloor(floorNumber: Int): DungeonFloor {
        val targetRooms = 7
        val occupied = mutableMapOf<Pair<Int, Int>, DungeonRoom>()

        val startRoom = createRoom(0, 0, 0, RoomType.START).apply {
            isDiscovered = true
            isCleared = true
        }
        occupied[0 to 0] = startRoom

        var nextId = 1
        while (occupied.size < targetRooms) {
            val base = occupied.values.random()
            val dir = Direction.values().random()
            val nx = base.gridX + dir.dx
            val ny = base.gridY + dir.dy
            val coord = nx to ny
            if (coord !in occupied) {
                val newRoom = createRoom(nextId++, nx, ny, RoomType.COMBAT)
                occupied[coord] = newRoom
                base.doors.add(dir)
                newRoom.doors.add(dir.opposite())
            }
        }

        val furthest = occupied.values
            .filter { it.id != 0 }
            .maxByOrNull { abs(it.gridX) + abs(it.gridY) }!!

        val bossRoom = createRoom(furthest.id, furthest.gridX, furthest.gridY, RoomType.BOSS).apply {
            doors.addAll(furthest.doors)
        }
        occupied[bossRoom.gridX to bossRoom.gridY] = bossRoom

        val candidates = occupied.values
            .filter { it.id != 0 && it.id != bossRoom.id }
            .shuffled()
            .toMutableList()

        if (candidates.isNotEmpty()) {
            val chestBase = candidates.removeAt(0)
            val chestRoom = createRoom(chestBase.id, chestBase.gridX, chestBase.gridY, RoomType.CHEST).apply {
                doors.addAll(chestBase.doors)
                isCleared = true
            }
            occupied[chestRoom.gridX to chestRoom.gridY] = chestRoom
        }

        if (candidates.isNotEmpty()) {
            val termBase = candidates.removeAt(0)
            val termRoom = createRoom(termBase.id, termBase.gridX, termBase.gridY, RoomType.TERMINAL).apply {
                doors.addAll(termBase.doors)
                isCleared = true
            }
            occupied[termRoom.gridX to termRoom.gridY] = termRoom
        }

        val finalRooms = occupied.values.toList()
        for (room in finalRooms) {
            populateRoomCovers(room)
        }

        val corridors = mutableListOf<Corridor>()
        val createdPairs = mutableSetOf<Pair<Int, Int>>()

        for (room in finalRooms) {
            for (dir in room.doors) {
                val neighbor = occupied[(room.gridX + dir.dx) to (room.gridY + dir.dy)] ?: continue
                val key = minOf(room.id, neighbor.id) to maxOf(room.id, neighbor.id)
                if (key in createdPairs) continue
                createdPairs.add(key)

                val corRect = when (dir) {
                    Direction.EAST -> RectF(
                        room.rect.right - 20f,
                        room.centerY - DOOR_HALF_WIDTH,
                        neighbor.rect.left + 20f,
                        room.centerY + DOOR_HALF_WIDTH
                    )
                    Direction.WEST -> RectF(
                        neighbor.rect.right - 20f,
                        room.centerY - DOOR_HALF_WIDTH,
                        room.rect.left + 20f,
                        room.centerY + DOOR_HALF_WIDTH
                    )
                    Direction.SOUTH -> RectF(
                        room.centerX - DOOR_HALF_WIDTH,
                        room.rect.bottom - 20f,
                        room.centerX + DOOR_HALF_WIDTH,
                        neighbor.rect.top + 20f
                    )
                    Direction.NORTH -> RectF(
                        room.centerX - DOOR_HALF_WIDTH,
                        neighbor.rect.bottom - 20f,
                        room.centerX + DOOR_HALF_WIDTH,
                        room.rect.top + 20f
                    )
                }
                val isHoriz = (dir == Direction.EAST || dir == Direction.WEST)
                corridors.add(Corridor(corRect, isHoriz, room, neighbor))
            }
        }

        return DungeonFloor(
            floorNumber = floorNumber,
            biome = BiomeCatalog.forFloor(floorNumber),
            rooms = finalRooms,
            corridors = corridors,
            startRoom = startRoom,
            bossRoom = bossRoom
        )
    }

    private fun createRoom(id: Int, gx: Int, gy: Int, type: RoomType): DungeonRoom {
        val cx = gx * ROOM_SPACING
        val cy = gy * ROOM_SPACING
        val halfW = if (type == RoomType.BOSS) 680f else 540f
        val halfH = if (type == RoomType.BOSS) 520f else 410f
        return DungeonRoom(
            id = id,
            gridX = gx,
            gridY = gy,
            type = type,
            rect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        )
    }

    private fun populateRoomCovers(room: DungeonRoom) {
        if (room.type != RoomType.COMBAT && room.type != RoomType.BOSS) return
        val cx = room.centerX
        val cy = room.centerY
        val ox = if (room.type == RoomType.BOSS) 320f else 240f
        val oy = if (room.type == RoomType.BOSS) 230f else 170f

        room.covers.add(CoverBlock(RectF(cx - ox - 65f, cy - oy - 45f, cx - ox + 65f, cy - oy + 45f)))
        room.covers.add(CoverBlock(RectF(cx + ox - 65f, cy - oy - 45f, cx + ox + 65f, cy - oy + 45f)))
        room.covers.add(CoverBlock(RectF(cx - ox - 65f, cy + oy - 45f, cx - ox + 65f, cy + oy + 45f)))
        room.covers.add(CoverBlock(RectF(cx + ox - 65f, cy + oy - 45f, cx + ox + 65f, cy + oy + 45f)))
    }
}
