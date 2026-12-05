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
    val bulletSpeed: Float = 0f,
    val range: Float = 900f,
    val color: Int
)

object WeaponCatalog {
    val pistol = Weapon("Pistola de Ferrolho", WeaponType.PISTOL, damage = 15, cooldown = 0.23f, bulletSpeed = 1200f, range = 950f, color = 0xFFFFC107.toInt())
    val drumSmg = Weapon("Metralhadora de Tambor", WeaponType.DRUM_SMG, damage = 9, cooldown = 0.11f, bulletSpeed = 1140f, range = 820f, color = 0xFFFFB74D.toInt())
    val machete = Weapon("Facão de Mola", WeaponType.MACHETE, damage = 28, cooldown = 0.34f, range = 145f, color = 0xFF4DD0E1.toInt())
    val shotgun = Weapon("Escopeta Serrada", WeaponType.SHOTGUN, damage = 11, cooldown = 0.60f, bulletSpeed = 1040f, range = 560f, color = 0xFFFF7043.toInt())
    val flamethrower = Weapon("Lança-Chamas Sucata", WeaponType.FLAMETHROWER, damage = 7, cooldown = 0.09f, bulletSpeed = 680f, range = 360f, color = 0xFFFF5722.toInt())
    val plasmaRifle = Weapon("Rifle de Plasma", WeaponType.PLASMA_RIFLE, damage = 25, cooldown = 0.36f, bulletSpeed = 900f, range = 1050f, color = 0xFFE040FB.toInt())
    val arcCannon = Weapon("Canhão de Arco", WeaponType.ARC_CANNON, damage = 20, cooldown = 0.44f, bulletSpeed = 1120f, range = 920f, color = 0xFF00E5FF.toInt())
    val railgun = Weapon("Rifle Railgun", WeaponType.RAILGUN, damage = 58, cooldown = 0.85f, bulletSpeed = 1950f, range = 1300f, color = 0xFF18FFFF.toInt())
    val hammer = Weapon("Marreta Hidráulica", WeaponType.HYDRAULIC_HAMMER, damage = 46, cooldown = 0.65f, range = 175f, color = 0xFFFF5252.toInt())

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
    val radius: Float = 28f,
    var hp: Int,
    val maxHp: Int,
    var shield: Float,
    val maxShield: Float,
    var shieldRegenDelay: Float = 0f,
    var energy: Float,
    val maxEnergy: Float,
    var aimAngle: Float = 0f,
    var invulnTimer: Float = 0f,
    var dashTimer: Float = 0f,
    var dashCooldown: Float = 0f,
    var dashDirX: Float = 1f,
    var dashDirY: Float = 0f,
    var skillCooldown: Float = 0f,
    var attackCooldown: Float = 0f,
    var slashAnimTimer: Float = 0f,
    var slashAngle: Float = 0f,

    // Buffs das cartas do Deck
    var incendiaryCharges: Int = 0,
    var cryoCharges: Int = 0,
    var shrapnelCharges: Int = 0,
    var tripleShotCharges: Int = 0,
    var piercingCharges: Int = 0,
    var sonicSlashCharges: Int = 0,
    var overclockTimer: Float = 0f,
    var berserkTimer: Float = 0f,
    var mirrorShieldTimer: Float = 0f,
    var scrapMagnetTimer: Float = 0f,
    var siphonTimer: Float = 0f,
    var orbitalShields: Int = 0,
    var orbitalAngle: Float = 0f,

    val weapons: MutableList<Weapon>,
    var currentWeaponIndex: Int = 0
) {
    val currentWeapon: Weapon get() = weapons[currentWeaponIndex]
}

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

data class FloatingText(
    var x: Float,
    var y: Float,
    val text: String,
    val color: Int,
    var life: Float = 0.72f
)

data class CoverBlock(
    val rect: RectF
)
