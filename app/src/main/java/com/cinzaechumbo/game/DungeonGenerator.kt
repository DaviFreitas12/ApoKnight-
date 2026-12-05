package com.cinzaechumbo.game

import android.graphics.RectF
import kotlin.math.abs
import kotlin.random.Random

data class BiomeTheme(
    val name: String,
    val floorColor: Int,
    val floorAltColor: Int,
    val crackColor: Int,
    val mossColor: Int,
    val wallFrontColor: Int,
    val wallTopColor: Int,
    val wallTrimColor: Int
)

object BiomeCatalog {
    // Acampamento no Ermo (Madeira, pedra, terra batida e musgo)
    val shelterBase = BiomeTheme(
        name = "ACAMPAMENTO DO ERMO",
        floorColor = 0xFF3A312A.toInt(),
        floorAltColor = 0xFF423830.toInt(),
        crackColor = 0xFF29221D.toInt(),
        mossColor = 0xFF4D7C0F.toInt(),
        wallFrontColor = 0xFF44403C.toInt(),
        wallTopColor = 0xFF57534E.toInt(),
        wallTrimColor = 0xFFD97706.toInt()
    )

    // Bioma 1: Ruínas de Terracota & Cinzas
    private val ashRuins = BiomeTheme(
        name = "RUÍNAS DAS CINZAS",
        floorColor = 0xFF332A24.toInt(),
        floorAltColor = 0xFF3B3029.toInt(),
        crackColor = 0xFF211B17.toInt(),
        mossColor = 0xFF65A30D.toInt(),
        wallFrontColor = 0xFF7C2D12.toInt(),
        wallTopColor = 0xFF9A3412.toInt(),
        wallTrimColor = 0xFFF59E0B.toInt()
    )

    // Bioma 2: Pântano Mutante / Floresta Contaminada
    private val mutantSwamp = BiomeTheme(
        name = "FLORESTA MUTANTE",
        floorColor = 0xFF243025.toInt(),
        floorAltColor = 0xFF2B382C.toInt(),
        crackColor = 0xFF182119.toInt(),
        mossColor = 0xFF84CC16.toInt(),
        wallFrontColor = 0xFF365314.toInt(),
        wallTopColor = 0xFF4D7C0F.toInt(),
        wallTrimColor = 0xFFA3E635.toInt()
    )

    // Bioma 3: Cratera de Obsidiana & Cinza Vulcânica
    private val obsidianCrater = BiomeTheme(
        name = "CRATERA DE OBSIDIANA",
        floorColor = 0xFF292524.toInt(),
        floorAltColor = 0xFF322D2B.toInt(),
        crackColor = 0xFF1C1917.toInt(),
        mossColor = 0xFFEA580C.toInt(),
        wallFrontColor = 0xFF44403C.toInt(),
        wallTopColor = 0xFF57534E.toInt(),
        wallTrimColor = 0xFFEF4444.toInt()
    )

    fun forFloor(floorNumber: Int): BiomeTheme {
        return when ((floorNumber - 1) % 3) {
            0 -> ashRuins
            1 -> mutantSwamp
            else -> obsidianCrater
        }
    }
}

enum class RoomType(val label: String, val mapColor: Int) {
    START("INÍCIO", 0xFF84CC16.toInt()),
    COMBAT("COMBATE", 0xFFEF4444.toInt()),
    CHEST("ARSENAL", 0xFFF59E0B.toInt()),
    TERMINAL("TOTEM", 0xFF38BDF8.toInt()),
    BOSS("CHEFE", 0xFFA855F7.toInt())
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

        val styles = listOf(CoverStyle.CRATE_STACK, CoverStyle.RUINED_PILLAR, CoverStyle.BARREL_CLUSTER)
        room.covers.add(CoverBlock(RectF(cx - ox - 58f, cy - oy - 42f, cx - ox + 58f, cy - oy + 42f), styles[Random.nextInt(styles.size)]))
        room.covers.add(CoverBlock(RectF(cx + ox - 58f, cy - oy - 42f, cx + ox + 58f, cy - oy + 42f), styles[Random.nextInt(styles.size)]))
        room.covers.add(CoverBlock(RectF(cx - ox - 58f, cy + oy - 42f, cx - ox + 58f, cy + oy + 42f), styles[Random.nextInt(styles.size)]))
        room.covers.add(CoverBlock(RectF(cx + ox - 58f, cy + oy - 42f, cx + ox + 58f, cy + oy + 42f), styles[Random.nextInt(styles.size)]))
    }
}
