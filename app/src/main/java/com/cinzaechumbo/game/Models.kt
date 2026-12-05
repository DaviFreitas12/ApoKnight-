package com.cinzaechumbo.game

import android.graphics.RectF

enum class WeaponType {
    PISTOL,
    DRUM_SMG,
    SHOTGUN,
    FLAMETHROWER,
    PLASMA_RIFLE,
    ARC_CANNON,
    RAILGUN,
    MACHETE,
    HYDRAULIC_HAMMER
}

data class Weapon(
    val name: String,
    val type: WeaponType,
    val damage: Int,
    val cooldown: Float,
    val energyCost: Int,
    val bulletSpeed: Float = 0f,
    val range: Float = 900f,
    val color: Int
)

object WeaponCatalog {
    val pistol = Weapon("Pistola de Ferrolho", WeaponType.PISTOL, damage = 15, cooldown = 0.23f, energyCost = 0, bulletSpeed = 1220f, range = 950f, color = 0xFFFFC107.toInt())
    val machete = Weapon("Facão de Mola", WeaponType.MACHETE, damage = 28, cooldown = 0.33f, energyCost = 0, range = 148f, color = 0xFF4DD0E1.toInt())
    val hammer = Weapon("Marreta Hidráulica", WeaponType.HYDRAULIC_HAMMER, damage = 48, cooldown = 0.62f, energyCost = 0, range = 178f, color = 0xFFFF5252.toInt())

    val drumSmg = Weapon("Metralhadora Tambor", WeaponType.DRUM_SMG, damage = 10, cooldown = 0.11f, energyCost = 1, bulletSpeed = 1150f, range = 840f, color = 0xFFFFB74D.toInt())
    val flamethrower = Weapon("Lança-Chamas Sucata", WeaponType.FLAMETHROWER, damage = 8, cooldown = 0.09f, energyCost = 1, bulletSpeed = 690f, range = 370f, color = 0xFFFF5722.toInt())
    val shotgun = Weapon("Escopeta Serrada", WeaponType.SHOTGUN, damage = 11, cooldown = 0.56f, energyCost = 2, bulletSpeed = 1050f, range = 580f, color = 0xFFFF7043.toInt())
    val arcCannon = Weapon("Canhão de Arco", WeaponType.ARC_CANNON, damage = 22, cooldown = 0.42f, energyCost = 2, bulletSpeed = 1140f, range = 940f, color = 0xFF00E5FF.toInt())
    val plasmaRifle = Weapon("Rifle de Plasma", WeaponType.PLASMA_RIFLE, damage = 28, cooldown = 0.35f, energyCost = 3, bulletSpeed = 920f, range = 1060f, color = 0xFFE040FB.toInt())
    val railgun = Weapon("Rifle Railgun", WeaponType.RAILGUN, damage = 66, cooldown = 0.78f, energyCost = 4, bulletSpeed = 1980f, range = 1320f, color = 0xFF18FFFF.toInt())

    val allWeapons = listOf(pistol, drumSmg, machete, shotgun, flamethrower, plasmaRifle, arcCannon, railgun, hammer)

    fun randomChestWeapon(excludeNames: Set<String>): Weapon {
        val pool = allWeapons.filter { it.name !in excludeNames }
        return if (pool.isNotEmpty()) pool.random() else allWeapons.random()
    }
}

data class Player(
    var x: Float,
    var y: Float,
    val hero: HeroSpec,
    val radius: Float = 24f,
    var hp: Int,
    var maxHp: Int,
    var shield: Float,
    var maxShield: Float,
    var shieldRegenDelay: Float = 0f,
    var energy: Float,
    var maxEnergy: Float,
    var aimAngle: Float = 0f,
    var invulnTimer: Float = 0f,
    var dashTimer: Float = 0f,
    var dashCooldown: Float = 0f,
    var dashDirX: Float = 1f,
    var dashDirY: Float = 0f,
    var skillCooldown: Float = 0f,
    var attackCooldown: Float = 0f,
    var muzzleFlashTimer: Float = 0f,
    var slashAnimTimer: Float = 0f,
    var slashAngle: Float = 0f,
    var walkAnimTimer: Float = 0f,

    val passiveDeck: MutableMap<PassiveCardId, Int> = mutableMapOf(),
    var orbitalShields: Int = 0,
    var orbitalRegenTimer: Float = 0f,
    var orbitalAngle: Float = 0f,
    var autoMineTimer: Float = 3.5f,

    val weapons: MutableList<Weapon>,
    var currentWeaponIndex: Int = 0
) {
    val currentWeapon: Weapon get() = weapons[currentWeaponIndex]
    fun passiveLevel(id: PassiveCardId): Int = passiveDeck[id] ?: 0
}

data class EnergyOrb(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val amount: Int = 12,
    var life: Float = 18f
)

data class AutoTurret(
    val x: Float,
    val y: Float,
    var life: Float = 8.0f,
    var shootTimer: Float = 0.25f,
    var aimAngle: Float = 0f
)

data class StasisField(
    val x: Float,
    val y: Float,
    val radius: Float = 270f,
    var life: Float = 5.5f
)

enum class EnemyKind {
    CRAWLER,
    GUNNER,
    BRUTE,
    BOSS_REACTOR
}

data class Enemy(
    var x: Float,
    var y: Float,
    val kind: EnemyKind,
    val radius: Float,
    var hp: Int,
    val maxHp: Int,
    val speed: Float,
    var shootTimer: Float,
    var specialTimer: Float = 3.5f,
    var dashVx: Float = 0f,
    var dashVy: Float = 0f,
    var dashTime: Float = 0f,
    var hitFlash: Float = 0f,
    var burnTimer: Float = 0f,
    var burnTickTimer: Float = 0f,
    var chillTimer: Float = 0f,
    var stunTimer: Float = 0f
)

data class Bullet(
    var x: Float,
    var y: Float,
    var prevX: Float,
    var prevY: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    var damage: Int,
    var fromPlayer: Boolean,
    var color: Int,
    var life: Float = 2.2f,
    val isIncendiary: Boolean = false,
    val isCryo: Boolean = false,
    val isShrapnel: Boolean = false,
    val isArcChain: Boolean = false,
    val isCrit: Boolean = false,
    var pierceRemaining: Int = 0,
    val isSonicWave: Boolean = false,
    val hitEnemies: MutableSet<Enemy> = mutableSetOf()
)

data class ProximityMine(
    val x: Float,
    val y: Float,
    var armTimer: Float = 0.45f,
    var pulsePhase: Float = 0f
)

data class ShockwaveRing(
    val x: Float,
    val y: Float,
    var radius: Float,
    val maxRadius: Float,
    val color: Int,
    var alpha: Int = 220
)

data class LightningArc(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    var life: Float = 0.16f
)

data class WeaponChest(
    val x: Float,
    val y: Float,
    var isOpened: Boolean = false,
    var droppedWeapon: Weapon? = null,
    var bobPhase: Float = 0f
)

data class DataTerminal(
    val x: Float,
    val y: Float,
    var isUsed: Boolean = false,
    var pulsePhase: Float = 0f
)

data class FloorPortal(
    val x: Float,
    val y: Float,
    var pulsePhase: Float = 0f
)

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val size: Float,
    val color: Int
)

data class AmbientDust(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var alpha: Int,
    val size: Float
)

data class FloatingText(
    var x: Float,
    var y: Float,
    val text: String,
    val color: Int,
    var life: Float = 0.72f
)

enum class CoverStyle {
    CRATE_STACK,
    BARREL_CLUSTER,
    RUINED_PILLAR
}

data class CoverBlock(
    val rect: RectF,
    val style: CoverStyle = CoverStyle.RUINED_PILLAR
)
