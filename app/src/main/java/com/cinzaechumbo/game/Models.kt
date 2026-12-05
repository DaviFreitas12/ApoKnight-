package com.cinzaechumbo.game

import android.graphics.RectF

enum class WeaponType {
    PISTOL,
    MACHETE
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

data class Player(
    var x: Float,
    var y: Float,
    val radius: Float = 28f,
    var hp: Int = 6,
    val maxHp: Int = 6,
    var shield: Float = 4f,
    val maxShield: Float = 4f,
    var shieldRegenDelay: Float = 0f,
    var aimAngle: Float = 0f,
    var invulnTimer: Float = 0f,
    var dashTimer: Float = 0f,
    var dashCooldown: Float = 0f,
    var dashDirX: Float = 1f,
    var dashDirY: Float = 0f,
    var attackCooldown: Float = 0f,
    var slashAnimTimer: Float = 0f,
    var slashAngle: Float = 0f,
    val weapons: List<Weapon> = listOf(
        Weapon("Pistola de Ferrolho", WeaponType.PISTOL, damage = 14, cooldown = 0.24f, bulletSpeed = 1150f, range = 950f, color = 0xFFFFC107.toInt()),
        Weapon("Facão de Mola", WeaponType.MACHETE, damage = 26, cooldown = 0.36f, range = 135f, color = 0xFF4DD0E1.toInt())
    ),
    var currentWeaponIndex: Int = 0
) {
    val currentWeapon: Weapon get() = weapons[currentWeaponIndex]
}

enum class EnemyKind {
    CRAWLER,
    GUNNER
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
    var hitFlash: Float = 0f
)

data class Bullet(
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float,
    val damage: Int,
    val fromPlayer: Boolean,
    val color: Int,
    var life: Float = 2.2f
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
    var life: Float = 0.65f
)

data class CoverBlock(
    val rect: RectF
)
