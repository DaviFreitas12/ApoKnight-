package com.cinzaechumbo.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private var gameThread: Thread? = null
    @Volatile private var isRunning = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val arenaWidth = 2200f
    private val arenaHeight = 1500f
    private var screenW = 1280f
    private var screenH = 720f

    private var camX = arenaWidth / 2f
    private var camY = arenaHeight / 2f
    private var shakeTimer = 0f
    private var shakeIntensity = 0f

    private lateinit var player: Player
    private val enemies = mutableListOf<Enemy>()
    private val bullets = mutableListOf<Bullet>()
    private val particles = mutableListOf<Particle>()
    private val floatingTexts = mutableListOf<FloatingText>()
    private val covers = mutableListOf<CoverBlock>()

    private var wave = 1
    private var kills = 0
    private var waveBannerTimer = 2.0f
    private var isGameOver = false

    private var movePointerId = -1
    private var joyBaseX = 0f
    private var joyBaseY = 0f
    private var joyKnobX = 0f
    private var joyKnobY = 0f
    private val joyMaxRadius = 115f
    private var inputDirX = 0f
    private var inputDirY = 0f

    private var isFiring = false
    private var firePointerId = -1

    private var fireBtnX = 0f
    private var fireBtnY = 0f
    private val fireBtnR = 88f

    private var dashBtnX = 0f
    private var dashBtnY = 0f
    private val dashBtnR = 62f

    private var switchBtnX = 0f
    private var switchBtnY = 0f
    private val switchBtnR = 58f

    init {
        holder.addCallback(this)
        isFocusable = true
        resetGame()
    }

    private fun resetGame() {
        player = Player(x = arenaWidth / 2f, y = arenaHeight / 2f)
        enemies.clear()
        bullets.clear()
        particles.clear()
        floatingTexts.clear()
        covers.clear()

        covers.add(CoverBlock(RectF(520f, 360f, 700f, 480f)))
        covers.add(CoverBlock(RectF(1500f, 360f, 1680f, 480f)))
        covers.add(CoverBlock(RectF(520f, 1020f, 700f, 1140f)))
        covers.add(CoverBlock(RectF(1500f, 1020f, 1680f, 1140f)))
        covers.add(CoverBlock(RectF(1010f, 690f, 1190f, 810f)))

        wave = 1
        kills = 0
        isGameOver = false
        camX = player.x
        camY = player.y
        spawnWave(wave)
    }

    private fun spawnWave(waveNum: Int) {
        waveBannerTimer = 2.0f
        val totalEnemies = 4 + waveNum * 2
        for (i in 0 until totalEnemies) {
            var sx: Float
            var sy: Float
            do {
                when (Random.nextInt(4)) {
                    0 -> { sx = Random.nextFloat() * (arenaWidth - 160f) + 80f; sy = 90f }
                    1 -> { sx = Random.nextFloat() * (arenaWidth - 160f) + 80f; sy = arenaHeight - 90f }
                    2 -> { sx = 90f; sy = Random.nextFloat() * (arenaHeight - 160f) + 80f }
                    else -> { sx = arenaWidth - 90f; sy = Random.nextFloat() * (arenaHeight - 160f) + 80f }
                }
            } while (hypot(sx - player.x, sy - player.y) < 420f)

            val isGunner = waveNum >= 2 && Random.nextFloat() < 0.38f
            if (isGunner) {
                val hp = 36 + waveNum * 8
                enemies.add(
                    Enemy(
                        x = sx, y = sy,
                        kind = EnemyKind.GUNNER,
                        radius = 26f,
                        hp = hp, maxHp = hp,
                        speed = 155f,
                        shootTimer = 1.2f + Random.nextFloat() * 1.2f
                    )
                )
            } else {
                val hp = 28 + waveNum * 6
                enemies.add(
                    Enemy(
                        x = sx, y = sy,
                        kind = EnemyKind.CRAWLER,
                        radius = 24f,
                        hp = hp, maxHp = hp,
                        speed = 245f + min(waveNum * 8f, 90f),
                        shootTimer = 0f
                    )
                )
            }
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        resume()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        screenW = width.toFloat()
        screenH = height.toFloat()
        fireBtnX = screenW - 145f
        fireBtnY = screenH - 145f
        dashBtnX = screenW - 325f
        dashBtnY = screenH - 115f
        switchBtnX = screenW - 135f
        switchBtnY = screenH - 320f
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        pause()
    }

    fun resume() {
        if (isRunning) return
        isRunning = true
        gameThread = Thread(this).apply { start() }
    }

    fun pause() {
        isRunning = false
        try {
            gameThread?.join(500)
        } catch (_: InterruptedException) {
        }
        gameThread = null
    }

    override fun run() {
        var lastTime = System.nanoTime()
        while (isRunning) {
            val now = System.nanoTime()
            val dt = min((now - lastTime) / 1_000_000_000f, 0.05f)
            lastTime = now

            update(dt)
            render()
        }
    }

    private fun update(dt: Float) {
        if (shakeTimer > 0f) shakeTimer = max(0f, shakeTimer - dt)
        if (waveBannerTimer > 0f) waveBannerTimer = max(0f, waveBannerTimer - dt)

        updateParticles(dt)
        updateFloatingTexts(dt)

        if (isGameOver) return

        updatePlayer(dt)
        updateEnemies(dt)
        updateBullets(dt)

        camX += (player.x - camX) * min(1f, dt * 8f)
        camY += (player.y - camY) * min(1f, dt * 8f)

        if (enemies.isEmpty()) {
            wave++
            player.shield = min(player.maxShield, player.shield + 1f)
            spawnWave(wave)
        }
    }

    private fun updatePlayer(dt: Float) {
        if (player.invulnTimer > 0f) player.invulnTimer = max(0f, player.invulnTimer - dt)
        if (player.dashCooldown > 0f) player.dashCooldown = max(0f, player.dashCooldown - dt)
        if (player.attackCooldown > 0f) player.attackCooldown = max(0f, player.attackCooldown - dt)
        if (player.slashAnimTimer > 0f) player.slashAnimTimer = max(0f, player.slashAnimTimer - dt)

        if (player.shieldRegenDelay > 0f) {
            player.shieldRegenDelay = max(0f, player.shieldRegenDelay - dt)
        } else if (player.shield < player.maxShield) {
            player.shield = min(player.maxShield, player.shield + 1.4f * dt)
        }

        if (player.dashTimer > 0f) {
            player.dashTimer = max(0f, player.dashTimer - dt)
            val dashSpeed = 980f
            player.x += player.dashDirX * dashSpeed * dt
            player.y += player.dashDirY * dashSpeed * dt
            spawnParticles(player.x, player.y, 1, 0xFF4DD0E1.toInt(), 90f)
        } else {
            val moveSpeed = 350f
            player.x += inputDirX * moveSpeed * dt
            player.y += inputDirY * moveSpeed * dt
        }

        player.x = player.x.coerceIn(player.radius + 20f, arenaWidth - player.radius - 20f)
        player.y = player.y.coerceIn(player.radius + 20f, arenaHeight - player.radius - 20f)
        for (cover in covers) {
            resolveCircleRect(player.x, player.y, player.radius, cover.rect) { nx, ny ->
                player.x = nx
                player.y = ny
            }
        }

        val target = findNearestEnemy(player.x, player.y, 920f)
        if (target != null) {
            player.aimAngle = atan2(target.y - player.y, target.x - player.x)
        } else if (hypot(inputDirX, inputDirY) > 0.1f) {
            player.aimAngle = atan2(inputDirY, inputDirX)
        }

        if (isFiring && player.attackCooldown <= 0f) {
            performAttack()
        }
    }

    private fun performAttack() {
        val weapon = player.currentWeapon
        player.attackCooldown = weapon.cooldown

        when (weapon.type) {
            WeaponType.PISTOL -> {
                val muzzleDist = player.radius + 16f
                val bx = player.x + cos(player.aimAngle) * muzzleDist
                val by = player.y + sin(player.aimAngle) * muzzleDist
                bullets.add(
                    Bullet(
                        x = bx,
                        y = by,
                        vx = cos(player.aimAngle) * weapon.bulletSpeed,
                        vy = sin(player.aimAngle) * weapon.bulletSpeed,
                        radius = 8f,
                        damage = weapon.damage,
                        fromPlayer = true,
                        color = weapon.color
                    )
                )
                spawnParticles(bx, by, 4, weapon.color, 180f)
                triggerShake(0.05f, 5f)
            }

            WeaponType.MACHETE -> {
                player.slashAnimTimer = 0.18f
                player.slashAngle = player.aimAngle
                triggerShake(0.08f, 8f)

                val bulletIter = bullets.iterator()
                while (bulletIter.hasNext()) {
                    val b = bulletIter.next()
                    if (!b.fromPlayer) {
                        val dist = hypot(b.x - player.x, b.y - player.y)
                        val angleDiff = normalizeAngle(atan2(b.y - player.y, b.x - player.x) - player.aimAngle)
                        if (dist <= weapon.range + b.radius && abs(angleDiff) <= 1.25f) {
                            spawnParticles(b.x, b.y, 7, 0xFF4DD0E1.toInt(), 240f)
                            floatingTexts.add(FloatingText(b.x, b.y - 12f, "BLOQUEADO!", 0xFF4DD0E1.toInt()))
                            bulletIter.remove()
                        }
                    }
                }

                val enemyIter = enemies.iterator()
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    val dist = hypot(e.x - player.x, e.y - player.y)
                    val angleDiff = normalizeAngle(atan2(e.y - player.y, e.x - player.x) - player.aimAngle)
                    if (dist <= weapon.range + e.radius && abs(angleDiff) <= 1.25f) {
                        damageEnemy(e, weapon.damage, enemyIter)
                        e.x += cos(player.aimAngle) * 32f
                        e.y += sin(player.aimAngle) * 32f
                    }
                }
            }
        }
    }

    private fun triggerDash() {
        if (player.dashCooldown > 0f || player.dashTimer > 0f) return
        player.dashTimer = 0.16f
        player.dashCooldown = 1.15f
        player.invulnTimer = 0.28f

        if (hypot(inputDirX, inputDirY) > 0.15f) {
            val len = hypot(inputDirX, inputDirY)
            player.dashDirX = inputDirX / len
            player.dashDirY = inputDirY / len
        } else {
            player.dashDirX = cos(player.aimAngle)
            player.dashDirY = sin(player.aimAngle)
        }
        spawnParticles(player.x, player.y, 10, 0xFF4DD0E1.toInt(), 220f)
    }

    private fun switchWeapon() {
        player.currentWeaponIndex = (player.currentWeaponIndex + 1) % player.weapons.size
        floatingTexts.add(
            FloatingText(player.x, player.y - 42f, player.currentWeapon.name, player.currentWeapon.color)
        )
    }

    private fun updateEnemies(dt: Float) {
        val iter = enemies.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.hitFlash > 0f) e.hitFlash = max(0f, e.hitFlash - dt)

            val dx = player.x - e.x
            val dy = player.y - e.y
            val dist = max(1f, hypot(dx, dy))
            val dirX = dx / dist
            val dirY = dy / dist

            when (e.kind) {
                EnemyKind.CRAWLER -> {
                    e.x += dirX * e.speed * dt
                    e.y += dirY * e.speed * dt
                }
                EnemyKind.GUNNER -> {
                    if (dist > 480f) {
                        e.x += dirX * e.speed * dt
                        e.y += dirY * e.speed * dt
                    } else if (dist < 300f) {
                        e.x -= dirX * e.speed * 0.8f * dt
                        e.y -= dirY * e.speed * 0.8f * dt
                    }

                    e.shootTimer -= dt
                    if (e.shootTimer <= 0f) {
                        e.shootTimer = 1.85f
                        val aim = atan2(dy, dx)
                        bullets.add(
                            Bullet(
                                x = e.x + cos(aim) * (e.radius + 10f),
                                y = e.y + sin(aim) * (e.radius + 10f),
                                vx = cos(aim) * 460f,
                                vy = sin(aim) * 460f,
                                radius = 10f,
                                damage = 1,
                                fromPlayer = false,
                                color = 0xFFFF5252.toInt(),
                                life = 3.0f
                            )
                        )
                    }
                }
            }

            for (other in enemies) {
                if (other === e) continue
                val ox = e.x - other.x
                val oy = e.y - other.y
                val od = hypot(ox, oy)
                val minDist = e.radius + other.radius
                if (od > 0.1f && od < minDist) {
                    val push = (minDist - od) * 0.5f
                    e.x += (ox / od) * push
                    e.y += (oy / od) * push
                }
            }

            e.x = e.x.coerceIn(e.radius + 20f, arenaWidth - e.radius - 20f)
            e.y = e.y.coerceIn(e.radius + 20f, arenaHeight - e.radius - 20f)
            for (cover in covers) {
                resolveCircleRect(e.x, e.y, e.radius, cover.rect) { nx, ny ->
                    e.x = nx
                    e.y = ny
                }
            }

            if (hypot(player.x - e.x, player.y - e.y) < player.radius + e.radius) {
                damagePlayer(1)
            }
        }
    }

    private fun updateBullets(dt: Float) {
        val iter = bullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt

            if (b.life <= 0f || b.x < 20f || b.x > arenaWidth - 20f || b.y < 20f || b.y > arenaHeight - 20f) {
                spawnParticles(b.x, b.y, 4, b.color, 130f)
                iter.remove()
                continue
            }

            var hitCover = false
            for (cover in covers) {
                if (cover.rect.contains(b.x, b.y)) {
                    hitCover = true
                    break
                }
            }
            if (hitCover) {
                spawnParticles(b.x, b.y, 6, b.color, 160f)
                iter.remove()
                continue
            }

            if (b.fromPlayer) {
                val enemyIter = enemies.iterator()
                var hit = false
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    if (hypot(b.x - e.x, b.y - e.y) < b.radius + e.radius) {
                        damageEnemy(e, b.damage, enemyIter)
                        spawnParticles(b.x, b.y, 6, b.color, 200f)
                        hit = true
                        break
                    }
                }
                if (hit) iter.remove()
            } else {
                if (hypot(b.x - player.x, b.y - player.y) < b.radius + player.radius) {
                    damagePlayer(b.damage)
                    spawnParticles(b.x, b.y, 8, b.color, 220f)
                    iter.remove()
                }
            }
        }
    }

    private fun damageEnemy(e: Enemy, amount: Int, iter: MutableIterator<Enemy>) {
        e.hp -= amount
        e.hitFlash = 0.1f
        floatingTexts.add(FloatingText(e.x, e.y - e.radius, "-$amount", 0xFFFFEE58.toInt()))
        if (e.hp <= 0) {
            kills++
            spawnParticles(e.x, e.y, 16, 0xFFFF7043.toInt(), 280f)
            triggerShake(0.08f, 7f)
            iter.remove()
        }
    }

    private fun damagePlayer(amount: Int) {
        if (player.invulnTimer > 0f || isGameOver) return
        player.invulnTimer = 0.75f
        player.shieldRegenDelay = 3.2f
        triggerShake(0.18f, 14f)

        var remaining = amount.toFloat()
        if (player.shield > 0f) {
            val absorbed = min(player.shield, remaining)
            player.shield -= absorbed
            remaining -= absorbed
            floatingTexts.add(FloatingText(player.x, player.y - 36f, "-${absorbed.toInt()} ESC", 0xFF42A5F5.toInt()))
        }
        if (remaining > 0f) {
            player.hp = max(0, player.hp - remaining.toInt())
            floatingTexts.add(FloatingText(player.x, player.y - 54f, "-${remaining.toInt()} HP", 0xFFEF5350.toInt()))
        }

        if (player.hp <= 0) {
            isGameOver = true
            spawnParticles(player.x, player.y, 30, 0xFFEF5350.toInt(), 360f)
        }
    }

    private fun updateParticles(dt: Float) {
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.92f
            p.vy *= 0.92f
            p.life -= dt
            if (p.life <= 0f) iter.remove()
        }
    }

    private fun updateFloatingTexts(dt: Float) {
        val iter = floatingTexts.iterator()
        while (iter.hasNext()) {
            val ft = iter.next()
            ft.y -= 55f * dt
            ft.life -= dt
            if (ft.life <= 0f) iter.remove()
        }
    }

    private fun spawnParticles(x: Float, y: Float, count: Int, color: Int, speed: Float) {
        for (i in 0 until count) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val spd = speed * (0.3f + Random.nextFloat() * 0.7f)
            val life = 0.2f + Random.nextFloat() * 0.25f
            particles.add(
                Particle(
                    x = x, y = y,
                    vx = cos(angle) * spd,
                    vy = sin(angle) * spd,
                    life = life, maxLife = life,
                    size = 4f + Random.nextFloat() * 5f,
                    color = color
                )
            )
        }
    }

    private fun triggerShake(duration: Float, intensity: Float) {
        shakeTimer = max(shakeTimer, duration)
        shakeIntensity = max(shakeIntensity, intensity)
    }

    private fun findNearestEnemy(x: Float, y: Float, maxRange: Float): Enemy? {
        var best: Enemy? = null
        var bestDist = maxRange
        for (e in enemies) {
            val d = hypot(e.x - x, e.y - y)
            if (d < bestDist) {
                bestDist = d
                best = e
            }
        }
        return best
    }

    private fun resolveCircleRect(cx: Float, cy: Float, r: Float, rect: RectF, onResolved: (Float, Float) -> Unit) {
        val closestX = cx.coerceIn(rect.left, rect.right)
        val closestY = cy.coerceIn(rect.top, rect.bottom)
        val dx = cx - closestX
        val dy = cy - closestY
        val distSq = dx * dx + dy * dy
        if (distSq < r * r) {
            val dist = hypot(dx, dy)
            if (dist > 0.001f) {
                val overlap = r - dist
                onResolved(cx + (dx / dist) * overlap, cy + (dy / dist) * overlap)
            } else {
                onResolved(cx, rect.top - r)
            }
        }
    }

    private fun normalizeAngle(a: Float): Float {
        var angle = a
        while (angle > PI) angle -= (2.0 * PI).toFloat()
        while (angle < -PI) angle += (2.0 * PI).toFloat()
        return angle
    }

    private fun render() {
        if (!holder.surface.isValid) return
        val canvas: Canvas = holder.lockCanvas() ?: return
        try {
            canvas.drawColor(0xFF141619.toInt())

            val shakeX = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f
            val shakeY = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f
            val offsetX = screenW / 2f - camX + shakeX
            val offsetY = screenH / 2f - camY + shakeY

            canvas.save()
            canvas.translate(offsetX, offsetY)

            drawArena(canvas)
            drawCovers(canvas)
            drawEnemies(canvas)
            if (!isGameOver) drawPlayer(canvas)
            drawBullets(canvas)
            drawParticles(canvas)
            drawFloatingTexts(canvas)

            canvas.restore()

            drawHUD(canvas)
            drawControls(canvas)

            if (isGameOver) {
                drawGameOver(canvas)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    private fun drawArena(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1E2227.toInt()
        canvas.drawRect(0f, 0f, arenaWidth, arenaHeight, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0xFF282D34.toInt()
        val gridSize = 110f
        var gx = 0f
        while (gx <= arenaWidth) {
            canvas.drawLine(gx, 0f, gx, arenaHeight, paint)
            gx += gridSize
        }
        var gy = 0f
        while (gy <= arenaHeight) {
            canvas.drawLine(0f, gy, arenaWidth, gy, paint)
            gy += gridSize
        }

        paint.strokeWidth = 14f
        paint.color = 0xFFD84315.toInt()
        canvas.drawRect(7f, 7f, arenaWidth - 7f, arenaHeight - 7f, paint)
    }

    private fun drawCovers(canvas: Canvas) {
        for (cover in covers) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF37474F.toInt()
            canvas.drawRoundRect(cover.rect, 12f, 12f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0xFFFF8F00.toInt()
            canvas.drawRoundRect(cover.rect, 12f, 12f, paint)
        }
    }

    private fun drawPlayer(canvas: Canvas) {
        val target = findNearestEnemy(player.x, player.y, 920f)
        if (target != null) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = 0xFFFFC107.toInt()
            canvas.drawCircle(target.x, target.y, target.radius + 12f, paint)
        }

        if (player.slashAnimTimer > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 18f
            paint.color = 0xAA4DD0E1.toInt()
            val r = player.currentWeapon.range
            val oval = RectF(player.x - r, player.y - r, player.x + r, player.y + r)
            val startDeg = Math.toDegrees(player.slashAngle.toDouble()).toFloat() - 65f
            canvas.drawArc(oval, startDeg, 130f, false, paint)
        }

        if (player.invulnTimer > 0f && ((player.invulnTimer * 20).toInt() % 2 == 0)) return

        paint.style = Paint.Style.FILL
        paint.color = 0xFF26A69A.toInt()
        canvas.drawCircle(player.x, player.y, player.radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.WHITE
        canvas.drawCircle(player.x, player.y, player.radius, paint)

        val gunLen = if (player.currentWeapon.type == WeaponType.PISTOL) 38f else 46f
        paint.strokeWidth = 9f
        paint.color = player.currentWeapon.color
        canvas.drawLine(
            player.x,
            player.y,
            player.x + cos(player.aimAngle) * gunLen,
            player.y + sin(player.aimAngle) * gunLen,
            paint
        )
    }

    private fun drawEnemies(canvas: Canvas) {
        for (e in enemies) {
            paint.style = Paint.Style.FILL
            paint.color = when {
                e.hitFlash > 0f -> Color.WHITE
                e.kind == EnemyKind.CRAWLER -> 0xFFE53935.toInt()
                else -> 0xFF8E24AA.toInt()
            }
            canvas.drawCircle(e.x, e.y, e.radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = 0xFF111111.toInt()
            canvas.drawCircle(e.x, e.y, e.radius, paint)

            val barW = 46f
            val barH = 6f
            val bx = e.x - barW / 2f
            val by = e.y - e.radius - 14f
            paint.style = Paint.Style.FILL
            paint.color = 0x99000000.toInt()
            canvas.drawRect(bx, by, bx + barW, by + barH, paint)
            paint.color = 0xFFEF5350.toInt()
            val ratio = (e.hp.toFloat() / e.maxHp).coerceIn(0f, 1f)
            canvas.drawRect(bx, by, bx + barW * ratio, by + barH, paint)
        }
    }

    private fun drawBullets(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (b in bullets) {
            paint.color = b.color
            canvas.drawCircle(b.x, b.y, b.radius, paint)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (p in particles) {
            paint.color = p.color
            paint.alpha = ((p.life / p.maxLife) * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
        paint.alpha = 255
    }

    private fun drawFloatingTexts(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.textSize = 24f
        paint.textAlign = Paint.Align.CENTER
        for (ft in floatingTexts) {
            paint.color = ft.color
            canvas.drawText(ft.text, ft.x, ft.y, paint)
        }
    }

    private fun drawHUD(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xAA0D0F12.toInt()
        canvas.drawRoundRect(RectF(24f, 20f, 390f, 155f), 14f, 14f, paint)

        paint.color = 0xFF331111.toInt()
        canvas.drawRoundRect(RectF(42f, 38f, 360f, 64f), 8f, 8f, paint)
        paint.color = 0xFFEF5350.toInt()
        val hpRatio = (player.hp.toFloat() / player.maxHp).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(42f, 38f, 42f + 318f * hpRatio, 64f), 8f, 8f, paint)

        paint.color = 0xFF102538.toInt()
        canvas.drawRoundRect(RectF(42f, 74f, 360f, 96f), 8f, 8f, paint)
        paint.color = 0xFF42A5F5.toInt()
        val shRatio = (player.shield / player.maxShield).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(42f, 74f, 42f + 318f * shRatio, 96f), 8f, 8f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 20f
        paint.color = Color.WHITE
        canvas.drawText("HP ${player.hp}/${player.maxHp}", 52f, 58f, paint)
        canvas.drawText("ESC ${player.shield.toInt()}/${player.maxShield.toInt()}", 52f, 92f, paint)

        paint.color = player.currentWeapon.color
        canvas.drawText("ARMA: ${player.currentWeapon.name}", 42f, 134f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = 26f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("ONDA $wave", screenW - 32f, 52f, paint)
        paint.textSize = 21f
        paint.color = Color.LTGRAY
        canvas.drawText("ABATES: $kills  |  RESTANTES: ${enemies.size}", screenW - 32f, 84f, paint)

        if (waveBannerTimer > 0f && !isGameOver) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 44f
            paint.color = 0xFFFFCA28.toInt()
            canvas.drawText("ONDA $wave INICIADA", screenW / 2f, screenH * 0.24f, paint)
        }
    }

    private fun drawControls(canvas: Canvas) {
        if (movePointerId != -1) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0x66FFFFFF
            canvas.drawCircle(joyBaseX, joyBaseY, joyMaxRadius, paint)

            paint.style = Paint.Style.FILL
            paint.color = 0x994DD0E1.toInt()
            canvas.drawCircle(joyKnobX, joyKnobY, 44f, paint)
        }

        paint.style = Paint.Style.FILL
        paint.color = if (isFiring) 0xCCFF8F00.toInt() else 0x88FF6F00.toInt()
        canvas.drawCircle(fireBtnX, fireBtnY, fireBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawCircle(fireBtnX, fireBtnY, fireBtnR, paint)

        val dashReady = player.dashCooldown <= 0f
        paint.style = Paint.Style.FILL
        paint.color = if (dashReady) 0x8800ACC1.toInt() else 0x5537474F.toInt()
        canvas.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = if (dashReady) 0xFF4DD0E1.toInt() else Color.GRAY
        canvas.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)

        paint.style = Paint.Style.FILL
        paint.color = 0x88455A64.toInt()
        canvas.drawCircle(switchBtnX, switchBtnY, switchBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        canvas.drawCircle(switchBtnX, switchBtnY, switchBtnR, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.WHITE
        paint.textSize = 22f
        canvas.drawText("ATACAR", fireBtnX, fireBtnY + 8f, paint)
        paint.textSize = 19f
        canvas.drawText("DASH", dashBtnX, dashBtnY + 7f, paint)
        canvas.drawText("ARMA", switchBtnX, switchBtnY + 7f, paint)
    }

    private fun drawGameOver(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xCC000000.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.color = 0xFFEF5350.toInt()
        paint.textSize = 58f
        canvas.drawText("VOCÊ CAIU NA ZONA MORTA", screenW / 2f, screenH * 0.42f, paint)

        paint.color = Color.WHITE
        paint.textSize = 28f
        canvas.drawText("Onda alcançada: $wave   •   Abates: $kills", screenW / 2f, screenH * 0.53f, paint)

        paint.color = 0xFFFFCA28.toInt()
        paint.textSize = 26f
        canvas.drawText("Toque na tela para reiniciar", screenW / 2f, screenH * 0.65f, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)

        if (isGameOver) {
            if (action == MotionEvent.ACTION_DOWN) {
                resetGame()
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (x < screenW * 0.48f && movePointerId == -1) {
                    movePointerId = pointerId
                    joyBaseX = x
                    joyBaseY = y
                    joyKnobX = x
                    joyKnobY = y
                    inputDirX = 0f
                    inputDirY = 0f
                } else {
                    when {
                        hypot(x - fireBtnX, y - fireBtnY) <= fireBtnR * 1.25f -> {
                            isFiring = true
                            firePointerId = pointerId
                        }
                        hypot(x - dashBtnX, y - dashBtnY) <= dashBtnR * 1.3f -> {
                            triggerDash()
                        }
                        hypot(x - switchBtnX, y - switchBtnY) <= switchBtnR * 1.3f -> {
                            switchWeapon()
                        }
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    if (event.getPointerId(i) == movePointerId) {
                        val mx = event.getX(i)
                        val my = event.getY(i)
                        val dx = mx - joyBaseX
                        val dy = my - joyBaseY
                        val dist = hypot(dx, dy)
                        if (dist > joyMaxRadius) {
                            joyKnobX = joyBaseX + (dx / dist) * joyMaxRadius
                            joyKnobY = joyBaseY + (dy / dist) * joyMaxRadius
                            inputDirX = dx / dist
                            inputDirY = dy / dist
                        } else {
                            joyKnobX = mx
                            joyKnobY = my
                            inputDirX = dx / joyMaxRadius
                            inputDirY = dy / joyMaxRadius
                        }
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (pointerId == movePointerId) {
                    movePointerId = -1
                    inputDirX = 0f
                    inputDirY = 0f
                }
                if (pointerId == firePointerId) {
                    isFiring = false
                    firePointerId = -1
                }
            }
        }
        return true
    }
}
