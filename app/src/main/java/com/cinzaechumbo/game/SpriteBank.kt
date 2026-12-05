package com.cinzaechumbo.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.cos

class SpriteBank(context: Context) {
    private val res = context.resources
    private val pkg = context.packageName
    private val cache = mutableMapOf<String, Bitmap>()
    private val srcRect = Rect()
    private val dstRect = RectF()

    val pixelPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }

    private fun load(name: String): Bitmap {
        return cache.getOrPut(name) {
            val id = res.getIdentifier(name, "drawable", pkg)
            val opts = BitmapFactory.Options().apply { inScaled = false }
            BitmapFactory.decodeResource(res, id, opts)
        }
    }

    fun getHeroSprite(heroId: HeroId, frame: Int): Bitmap {
        val f = frame % 2
        val key = when (heroId) {
            HeroId.SCAVENGER -> "hero_scavenger_$f"
            HeroId.PYROMANCER -> "hero_pyro_$f"
            HeroId.TECHNOPATH -> "hero_techno_$f"
        }
        return load(key)
    }

    fun getEnemySprite(kind: EnemyKind): Bitmap {
        val key = when (kind) {
            EnemyKind.CRAWLER -> "enemy_crawler"
            EnemyKind.GUNNER -> "enemy_gunner"
            EnemyKind.BRUTE -> "enemy_brute"
            EnemyKind.BOSS_REACTOR -> "boss_reactor"
        }
        return load(key)
    }

    fun getWeaponSprite(type: WeaponType): Bitmap {
        val key = when (type) {
            WeaponType.PISTOL -> "weapon_pistol"
            WeaponType.DRUM_SMG -> "weapon_smg"
            WeaponType.SHOTGUN -> "weapon_shotgun"
            WeaponType.FLAMETHROWER -> "weapon_flame"
            WeaponType.PLASMA_RIFLE -> "weapon_plasma"
            WeaponType.ARC_CANNON -> "weapon_arc"
            WeaponType.RAILGUN -> "weapon_railgun"
            WeaponType.MACHETE -> "weapon_machete"
            WeaponType.HYDRAULIC_HAMMER -> "weapon_hammer"
        }
        return load(key)
    }

    fun getChestSprite(opened: Boolean): Bitmap = load(if (opened) "chest_open" else "chest_closed")
    fun getTerminalSprite(used: Boolean): Bitmap = load(if (used) "terminal_used" else "terminal_active")
    fun getWorkbenchSprite(): Bitmap = load("workbench")
    fun getDummySprite(): Bitmap = load("training_dummy")
    fun getCrateSprite(): Bitmap = load("prop_crate")
    fun getBarrelSprite(): Bitmap = load("prop_barrel")
    fun getBrazierSprite(): Bitmap = load("prop_brazier")
    fun getRockSprite(): Bitmap = load("prop_rock")
    fun getPortalGateSprite(): Bitmap = load("portal_gate")

    fun drawSprite(canvas: Canvas, bmp: Bitmap, cx: Float, cy: Float, width: Float, height: Float, flipX: Boolean = false) {
        srcRect.set(0, 0, bmp.width, bmp.height)
        canvas.save()
        canvas.translate(cx, cy)
        if (flipX) {
            canvas.scale(-1f, 1f)
        }
        dstRect.set(-width / 2f, -height / 2f, width / 2f, height / 2f)
        canvas.drawBitmap(bmp, srcRect, dstRect, pixelPaint)
        canvas.restore()
    }

    fun drawWeapon(canvas: Canvas, bmp: Bitmap, cx: Float, cy: Float, aimAngle: Float, width: Float, height: Float) {
        srcRect.set(0, 0, bmp.width, bmp.height)
        val deg = Math.toDegrees(aimAngle.toDouble()).toFloat()
        val facingLeft = cos(aimAngle) < 0f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(deg)
        if (facingLeft) {
            canvas.scale(1f, -1f)
        }
        dstRect.set(2f, -height / 2f, 2f + width, height / 2f)
        canvas.drawBitmap(bmp, srcRect, dstRect, pixelPaint)
        canvas.restore()
    }
}
