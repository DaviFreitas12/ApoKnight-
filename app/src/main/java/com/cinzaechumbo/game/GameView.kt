package com.cinzaechumbo.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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

enum class GameLocation {
    SHELTER_BASE,
    DUNGEON_RUN
}

enum class BaseSpotType {
    HERO_NPC,
    WORKBENCH,
    BASE_CHEST,
    DUNGEON_PORTAL
}

data class BaseSpot(
    val type: BaseSpotType,
    val x: Float,
    val y: Float,
    val heroSpec: HeroSpec? = null
)

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private var gameThread: Thread? = null
    @Volatile private var isRunning = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val metaSave = MetaSaveManager(context)
    private val sprites = SpriteBank(context)

    private var location = GameLocation.SHELTER_BASE
    private var screenW = 1280f
    private var screenH = 720f

    private var camX = 0f
    private var camY = 0f
    private var camZoom = 1.62f
    private var shakeTimer = 0f
    private var shakeIntensity = 0f
    private var worldTime = 0f

    // Sala Interativa da Base (Acampamento no Ermo)
    private val baseRect = RectF(-540f, -380f, 540f, 380f)
    private val baseSpots = mutableListOf<BaseSpot>()
    private var nearestBaseSpot: BaseSpot? = null
    private var baseChestOpened = false
    private val dummyPosX = 360f
    private val dummyPosY = 175f
    private var dummyHitFlash = 0f

    // Modal da Oficina na Base
    private var isWorkbenchOpen = false
    private val upgHpRect = RectF()
    private val upgShieldRect = RectF()
    private val upgEnergyRect = RectF()
    private val closeWorkbenchRect = RectF()

    // Modal do Deck de Passivas
    private var isDeckModalOpen = false
    private val deckHudBtnRect = RectF()
    private val closeDeckModalRect = RectF()

    // Pausa
    private var isPaused = false
    private val pauseBtnRect = RectF()
    private val resumeBtnRect = RectF()
    private val pauseSoundBtnRect = RectF()
    private val abandonBtnRect = RectF()

    private lateinit var player: Player
    private lateinit var dungeon: DungeonFloor
    private var activeCombatRoom: DungeonRoom? = null

    private val enemies = mutableListOf<Enemy>()
    private val bullets = mutableListOf<Bullet>()
    private val energyOrbs = mutableListOf<EnergyOrb>()
    private val mines = mutableListOf<ProximityMine>()
    private val turrets = mutableListOf<AutoTurret>()
    private val stasisFields = mutableListOf<StasisField>()
    private val shockwaves = mutableListOf<ShockwaveRing>()
    private val lightningArcs = mutableListOf<LightningArc>()
    private val chests = mutableListOf<WeaponChest>()
    private val terminals = mutableListOf<DataTerminal>()
    private var floorPortal: FloorPortal? = null

    private val particles = mutableListOf<Particle>()
    private val ambientDust = mutableListOf<AmbientDust>()
    private val floatingTexts = mutableListOf<FloatingText>()

    // Draft de Cartas Passivas
    private var isDrafting = false
    private var draftAdvanceFloorAfter = false
    private var draftOptions: List<PassiveCard> = emptyList()
    private val draftOptionRects = mutableListOf<RectF>()
    private val skipDraftRect = RectF()

    private var floorNum = 1
    private var kills = 0
    private var runScrapEarned = 0
    private var bannerText = ""
    private var bannerTimer = 0f
    private var isGameOver = false
    private val backToHubRect = RectF()

    // Controles Touch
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
    private val fireBtnR = 84f

    private var dashBtnX = 0f
    private var dashBtnY = 0f
    private val dashBtnR = 56f

    private var skillBtnX = 0f
    private var skillBtnY = 0f
    private val skillBtnR = 60f

    private var switchBtnX = 0f
    private var switchBtnY = 0f
    private val switchBtnR = 52f

    init {
        holder.addCallback(this)
        isFocusable = true
        for (i in 0 until 28) {
            ambientDust.add(
                AmbientDust(
                    x = Random.nextFloat() * 1400f,
                    y = Random.nextFloat() * 800f,
                    vx = (Random.nextFloat() - 0.5f) * 18f,
                    vy = -10f - Random.nextFloat() * 18f,
                    alpha = 35 + Random.nextInt(55),
                    size = 2f + Random.nextFloat() * 3f
                )
            )
        }
        enterShelterBase()
    }

    private fun buildPlayerFromHero(heroSpec: HeroSpec, x: Float, y: Float): Player {
        val bonusHp = metaSave.hpUpgradeLevel
        val bonusShield = metaSave.shieldUpgradeLevel.toFloat()
        val bonusEnergy = metaSave.energyUpgradeLevel * 15f

        val totalHp = heroSpec.baseHp + bonusHp
        val totalShield = heroSpec.baseShield + bonusShield
        val totalEnergy = heroSpec.baseEnergy + bonusEnergy

        val p = Player(
            x = x,
            y = y,
            hero = heroSpec,
            hp = totalHp,
            maxHp = totalHp,
            shield = totalShield,
            maxShield = totalShield,
            energy = totalEnergy,
            maxEnergy = totalEnergy,
            weapons = heroSpec.starterWeapons.toMutableList()
        )
        grantPassiveCard(p, heroSpec.starterPassiveCard, silent = true)
        return p
    }

    private fun enterShelterBase() {
        location = GameLocation.SHELTER_BASE
        enemies.clear()
        bullets.clear()
        energyOrbs.clear()
        mines.clear()
        turrets.clear()
        stasisFields.clear()
        shockwaves.clear()
        lightningArcs.clear()
        chests.clear()
        terminals.clear()
        floorPortal = null
        activeCombatRoom = null

        isGameOver = false
        isDrafting = false
        isPaused = false
        isWorkbenchOpen = false
        isDeckModalOpen = false
        baseChestOpened = false
        movePointerId = -1
        inputDirX = 0f
        inputDirY = 0f
        isFiring = false
        firePointerId = -1

        val currentHero = HeroCatalog.byId(metaSave.selectedHeroId)
        player = buildPlayerFromHero(currentHero, 0f, 120f)
        camX = player.x
        camY = player.y

        baseSpots.clear()
        baseSpots.add(BaseSpot(BaseSpotType.DUNGEON_PORTAL, 0f, -265f))
        baseSpots.add(BaseSpot(BaseSpotType.HERO_NPC, -240f, -45f, HeroCatalog.byId(HeroId.SCAVENGER)))
        baseSpots.add(BaseSpot(BaseSpotType.HERO_NPC, -115f, -115f, HeroCatalog.byId(HeroId.PYROMANCER)))
        baseSpots.add(BaseSpot(BaseSpotType.HERO_NPC, 115f, -115f, HeroCatalog.byId(HeroId.TECHNOPATH)))
        baseSpots.add(BaseSpot(BaseSpotType.WORKBENCH, -350f, 175f))
        baseSpots.add(BaseSpot(BaseSpotType.BASE_CHEST, 265f, -45f))

        showBanner("ACAMPAMENTO DO ERMO — PREPARE SEU EQUIPAMENTO")
    }

    private fun startDungeonRun() {
        val currentWeapons = player.weapons.toMutableList()
        val heroSpec = HeroCatalog.byId(metaSave.selectedHeroId)
        player = buildPlayerFromHero(heroSpec, 0f, 0f)
        player.weapons.clear()
        player.weapons.addAll(currentWeapons)

        floorNum = 1
        kills = 0
        runScrapEarned = 0
        isGameOver = false
        isDrafting = false
        isPaused = false
        isDeckModalOpen = false
        location = GameLocation.DUNGEON_RUN
        loadFloor(floorNum)
    }

    private fun loadFloor(level: Int) {
        enemies.clear()
        bullets.clear()
        energyOrbs.clear()
        mines.clear()
        turrets.clear()
        stasisFields.clear()
        shockwaves.clear()
        lightningArcs.clear()
        chests.clear()
        terminals.clear()
        floorPortal = null
        activeCombatRoom = null

        dungeon = DungeonGenerator.generateFloor(level)
        player.x = dungeon.startRoom.centerX
        player.y = dungeon.startRoom.centerY
        camX = player.x
        camY = player.y

        for (room in dungeon.rooms) {
            when (room.type) {
                RoomType.CHEST -> chests.add(WeaponChest(room.centerX, room.centerY))
                RoomType.TERMINAL -> terminals.add(DataTerminal(room.centerX, room.centerY))
                else -> {}
            }
        }

        showBanner("ANDAR $level — ${dungeon.biome.name}")
    }

    private fun showBanner(text: String, duration: Float = 2.2f) {
        bannerText = text
        bannerTimer = duration
    }

    private fun grantPassiveCard(targetPlayer: Player, cardId: PassiveCardId, silent: Boolean = false) {
        val card = PassiveCardCatalog.byId(cardId)
        val prev = targetPlayer.passiveDeck[cardId] ?: 0
        val next = min(card.maxLevel, prev + 1)
        targetPlayer.passiveDeck[cardId] = next

        if (cardId == PassiveCardId.MIRROR_SHIELD) {
            targetPlayer.orbitalShields = min(3, next)
        }
        if (cardId == PassiveCardId.ENERGY_REACTOR && next > prev) {
            targetPlayer.maxEnergy += 35f
            targetPlayer.energy = min(targetPlayer.maxEnergy, targetPlayer.energy + 35f)
        }

        if (!silent) {
            floatingTexts.add(
                FloatingText(
                    targetPlayer.x,
                    targetPlayer.y - 52f,
                    "PASSIVA: ${card.name} Nv.$next",
                    card.category.accentColor
                )
            )
            spawnParticles(targetPlayer.x, targetPlayer.y, 16, card.category.accentColor, 220f)
        }
    }

    private fun triggerHeroSkill() {
        if (player.skillCooldown > 0f) return
        player.skillCooldown = player.hero.skillCooldown
        floatingTexts.add(FloatingText(player.x, player.y - 54f, "${player.hero.skillName}!", player.hero.accentColor))

        when (player.hero.id) {
            HeroId.SCAVENGER -> {
                SoundEngine.play(SfxType.PICKUP)
                turrets.add(AutoTurret(player.x, player.y, life = 8.0f))
                shockwaves.add(ShockwaveRing(player.x, player.y, 16f, 110f, 0xFF84CC16.toInt()))
                spawnParticles(player.x, player.y, 14, 0xFF84CC16.toInt(), 200f)
            }
            HeroId.PYROMANCER -> {
                SoundEngine.play(SfxType.EXPLOSION)
                player.invulnTimer = max(player.invulnTimer, 0.45f)
                val blastR = 290f
                shockwaves.add(ShockwaveRing(player.x, player.y, 25f, blastR, 0xFFFF5722.toInt()))
                spawnParticles(player.x, player.y, 26, 0xFFFF5722.toInt(), 320f)
                triggerShake(0.18f, 13f)

                val eIter = enemies.iterator()
                while (eIter.hasNext()) {
                    val e = eIter.next()
                    if (hypot(e.x - player.x, e.y - player.y) <= blastR) {
                        e.burnTimer = 4.5f
                        damageEnemy(e, 34, eIter, 0xFFFF5722.toInt())
                    }
                }
            }
            HeroId.TECHNOPATH -> {
                SoundEngine.play(SfxType.SHOOT_PLASMA)
                stasisFields.add(StasisField(player.x, player.y, radius = 285f, life = 5.5f))
                shockwaves.add(ShockwaveRing(player.x, player.y, 25f, 285f, 0xFF38BDF8.toInt()))
                spawnParticles(player.x, player.y, 20, 0xFF38BDF8.toInt(), 240f)
            }
        }
    }

    private fun checkRoomTriggers() {
        for (room in dungeon.rooms) {
            if (!room.isDiscovered && room.rect.contains(player.x, player.y)) {
                room.isDiscovered = true
                if (room.type == RoomType.CHEST) showBanner("DEPÓSITO DE ARMAS ENCONTRADO")
                if (room.type == RoomType.TERMINAL) showBanner("TOTEM DE PASSIVAS ENCONTRADO")
            }

            if (!room.isCleared && !room.isLocked) {
                val inner = RectF(
                    room.rect.left + 85f,
                    room.rect.top + 85f,
                    room.rect.right - 85f,
                    room.rect.bottom - 85f
                )
                if (inner.contains(player.x, player.y)) {
                    room.isLocked = true
                    activeCombatRoom = room
                    triggerShake(0.14f, 10f)
                    if (room.type == RoomType.BOSS) {
                        showBanner("ALERTA: O DEVORADOR DAS CINZAS DESPERTOU!")
                        spawnBossInRoom(room)
                    } else {
                        showBanner("EMBOSCADA — ELIMINE OS MUTANTES!")
                        spawnEnemiesInRoom(room)
                    }
                }
            }
        }
    }

    private fun spawnEnemiesInRoom(room: DungeonRoom) {
        val count = 4 + floorNum * 2 + Random.nextInt(2)
        for (i in 0 until count) {
            var sx: Float
            var sy: Float
            var attempts = 0
            do {
                sx = room.rect.left + 90f + Random.nextFloat() * (room.rect.width() - 180f)
                sy = room.rect.top + 90f + Random.nextFloat() * (room.rect.height() - 180f)
                attempts++
            } while (attempts < 15 && hypot(sx - player.x, sy - player.y) < 260f)

            val roll = Random.nextFloat()
            when {
                roll < 0.22f -> {
                    val hp = 72 + floorNum * 18
                    enemies.add(Enemy(sx, sy, EnemyKind.BRUTE, 32f, hp, hp, 138f, 2.0f))
                }
                roll < 0.56f -> {
                    val hp = 36 + floorNum * 10
                    enemies.add(Enemy(sx, sy, EnemyKind.GUNNER, 24f, hp, hp, 162f, 1.2f + Random.nextFloat()))
                }
                else -> {
                    val hp = 28 + floorNum * 8
                    enemies.add(Enemy(sx, sy, EnemyKind.CRAWLER, 22f, hp, hp, 245f + min(floorNum * 12f, 95f), 0f))
                }
            }
            spawnParticles(sx, sy, 8, 0xFFFF5252.toInt(), 150f)
        }
    }

    private fun spawnBossInRoom(room: DungeonRoom) {
        val bossHp = 480 + floorNum * 180
        enemies.add(
            Enemy(
                x = room.centerX,
                y = room.centerY - 140f,
                kind = EnemyKind.BOSS_REACTOR,
                radius = 54f,
                hp = bossHp,
                maxHp = bossHp,
                speed = 115f,
                shootTimer = 1.6f,
                specialTimer = 4.2f
            )
        )
        shockwaves.add(ShockwaveRing(room.centerX, room.centerY - 140f, 30f, 280f, 0xFFEF4444.toInt()))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        resume()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        screenW = width.toFloat()
        screenH = height.toFloat()
        camZoom = (screenH / 460f).coerceIn(1.35f, 1.95f)

        fireBtnX = screenW - 125f
        fireBtnY = screenH - 135f
        skillBtnX = screenW - 295f
        skillBtnY = screenH - 110f
        dashBtnX = screenW - 275f
        dashBtnY = screenH - 255f
        switchBtnX = screenW - 120f
        switchBtnY = screenH - 295f

        updateUILayoutRects()
    }

    private fun updateUILayoutRects() {
        pauseBtnRect.set(410f, 18f, 505f, 64f)
        deckHudBtnRect.set(410f, 74f, 540f, 120f)

        val wW = (screenW - 260f) / 3f
        val wTop = screenH * 0.34f
        val wH = 140f
        upgHpRect.set(100f, wTop, 100f + wW, wTop + wH)
        upgShieldRect.set(130f + wW, wTop, 130f + wW * 2f, wTop + wH)
        upgEnergyRect.set(160f + wW * 2f, wTop, 160f + wW * 3f, wTop + wH)
        closeWorkbenchRect.set(screenW / 2f - 170f, wTop + wH + 40f, screenW / 2f + 170f, wTop + wH + 102f)

        resumeBtnRect.set(screenW / 2f - 210f, screenH * 0.44f, screenW / 2f + 210f, screenH * 0.44f + 66f)
        pauseSoundBtnRect.set(screenW / 2f - 210f, screenH * 0.57f, screenW / 2f + 210f, screenH * 0.57f + 66f)
        abandonBtnRect.set(screenW / 2f - 210f, screenH * 0.70f, screenW / 2f + 210f, screenH * 0.70f + 66f)

        closeDeckModalRect.set(screenW / 2f - 180f, screenH - 88f, screenW / 2f + 180f, screenH - 24f)

        draftOptionRects.clear()
        val dW = 290f
        val dH = 240f
        val dGap = 28f
        val dTotal = dW * 3 + dGap * 2
        val dStartX = (screenW - dTotal) / 2f
        val dTop = screenH * 0.30f
        for (i in 0 until 3) {
            val l = dStartX + i * (dW + dGap)
            draftOptionRects.add(RectF(l, dTop, l + dW, dTop + dH))
        }
        skipDraftRect.set(screenW / 2f - 195f, dTop + dH + 26f, screenW / 2f + 195f, dTop + dH + 82f)

        backToHubRect.set(screenW / 2f - 220f, screenH * 0.64f, screenW / 2f + 220f, screenH * 0.64f + 72f)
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
        worldTime += dt
        updateAmbientDust(dt)

        if (isPaused || isWorkbenchOpen || isDeckModalOpen) return

        if (shakeTimer > 0f) shakeTimer = max(0f, shakeTimer - dt)
        if (bannerTimer > 0f) bannerTimer = max(0f, bannerTimer - dt)
        if (dummyHitFlash > 0f) dummyHitFlash = max(0f, dummyHitFlash - dt)

        updateParticles(dt)
        updateFloatingTexts(dt)
        updateShockwaves(dt)
        updateLightningArcs(dt)

        if (isGameOver || isDrafting) return

        updatePlayer(dt)
        updateTurrets(dt)
        updateStasisFields(dt)
        updateMines(dt)
        updateEnergyOrbs(dt)

        if (location == GameLocation.SHELTER_BASE) {
            updateBaseProximity()
            updateBulletsInBase(dt)
            if (Random.nextFloat() < 0.35f) {
                val bx = if (Random.nextBoolean()) -260f else 260f
                spawnParticles(bx, -255f, 1, 0xFFFF9800.toInt(), 55f)
            }
            camX += (player.x - camX) * min(1f, dt * 8.5f)
            camY += (player.y - camY) * min(1f, dt * 8.5f)
            return
        }

        checkRoomTriggers()
        updateInteractables(dt)
        updateEnemies(dt)
        updateBullets(dt)

        camX += (player.x - camX) * min(1f, dt * 8.5f)
        camY += (player.y - camY) * min(1f, dt * 8.5f)

        val combatRoom = activeCombatRoom
        if (combatRoom != null && enemies.isEmpty()) {
            combatRoom.isLocked = false
            combatRoom.isCleared = true
            activeCombatRoom = null
            player.shield = min(player.maxShield, player.shield + 2f)

            val roomBonus = 10 + floorNum * 4
            runScrapEarned += roomBonus
            metaSave.scrap += roomBonus

            if (combatRoom.type == RoomType.BOSS) {
                SoundEngine.play(SfxType.PICKUP)
                showBanner("CHEFE DERROTADO! +$roomBonus SUCATA — PORTAL ABERTO!")
                floorPortal = FloorPortal(combatRoom.centerX, combatRoom.centerY)
                chests.add(WeaponChest(combatRoom.centerX - 130f, combatRoom.centerY))
                terminals.add(DataTerminal(combatRoom.centerX + 130f, combatRoom.centerY))
            } else {
                showBanner("SALA LIMPA! +$roomBonus SUCATA")
            }
        }
    }

    private fun updateAmbientDust(dt: Float) {
        for (d in ambientDust) {
            d.x += d.vx * dt
            d.y += d.vy * dt
            if (d.y < 0f) {
                d.y = screenH
                d.x = Random.nextFloat() * screenW
            }
            if (d.x < 0f) d.x = screenW
            if (d.x > screenW) d.x = 0f
        }
    }

    private fun updateBaseProximity() {
        var best: BaseSpot? = null
        var bestDist = 110f
        for (spot in baseSpots) {
            val d = hypot(player.x - spot.x, player.y - spot.y)
            if (d < bestDist) {
                bestDist = d
                best = spot
            }
        }
        nearestBaseSpot = best

        val portal = baseSpots.firstOrNull { it.type == BaseSpotType.DUNGEON_PORTAL }
        if (portal != null && hypot(player.x - portal.x, player.y - portal.y) < 54f) {
            SoundEngine.play(SfxType.PICKUP)
            startDungeonRun()
        }
    }

    private fun interactWithBaseSpot(spot: BaseSpot) {
        when (spot.type) {
            BaseSpotType.HERO_NPC -> {
                val spec = spot.heroSpec ?: return
                if (metaSave.isHeroUnlocked(spec.id)) {
                    if (metaSave.selectedHeroId != spec.id) {
                        metaSave.selectedHeroId = spec.id
                        SoundEngine.play(SfxType.CARD_PLAY)
                        val px = player.x
                        val py = player.y
                        player = buildPlayerFromHero(spec, px, py)
                        floatingTexts.add(FloatingText(player.x, player.y - 54f, "EQUIPADO: ${spec.name}", spec.accentColor))
                    }
                } else {
                    if (metaSave.unlockHero(spec)) {
                        metaSave.selectedHeroId = spec.id
                        SoundEngine.play(SfxType.PICKUP)
                        val px = player.x
                        val py = player.y
                        player = buildPlayerFromHero(spec, px, py)
                        floatingTexts.add(FloatingText(player.x, player.y - 54f, "DESBLOQUEADO: ${spec.name}!", spec.accentColor))
                    } else {
                        floatingTexts.add(FloatingText(spot.x, spot.y - 54f, "PRECISA DE ${spec.unlockCost} SUCATA", 0xFFEF5350.toInt()))
                    }
                }
            }
            BaseSpotType.WORKBENCH -> {
                SoundEngine.play(SfxType.CARD_PLAY)
                isWorkbenchOpen = true
                isFiring = false
                firePointerId = -1
                movePointerId = -1
                inputDirX = 0f
                inputDirY = 0f
            }
            BaseSpotType.BASE_CHEST -> {
                if (!baseChestOpened) {
                    baseChestOpened = true
                    SoundEngine.play(SfxType.PICKUP)
                    val owned = player.weapons.map { it.name }.toSet()
                    val w = WeaponCatalog.randomChestWeapon(owned)
                    player.weapons[player.currentWeaponIndex] = w
                    spawnParticles(spot.x, spot.y, 18, w.color, 230f)
                    floatingTexts.add(FloatingText(player.x, player.y - 52f, "BAÚ DA BASE: ${w.name}", w.color))
                }
            }
            BaseSpotType.DUNGEON_PORTAL -> {
                SoundEngine.play(SfxType.PICKUP)
                startDungeonRun()
            }
        }
    }

    private fun updateBulletsInBase(dt: Float) {
        val iter = bullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            b.prevX = b.x
            b.prevY = b.y
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt

            if (b.fromPlayer && hypot(b.x - dummyPosX, b.y - dummyPosY) < b.radius + 30f) {
                dummyHitFlash = 0.12f
                val critTag = if (b.isCrit) " CRÍTICO!" else ""
                floatingTexts.add(FloatingText(dummyPosX, dummyPosY - 42f, "-${b.damage}$critTag", b.color))
                spawnParticles(b.x, b.y, 6, b.color, 180f)
                iter.remove()
                continue
            }

            if (b.life <= 0f || !baseRect.contains(b.x, b.y)) {
                spawnParticles(b.x, b.y, 4, b.color, 120f)
                iter.remove()
            }
        }
    }

    private fun updateTurrets(dt: Float) {
        val iter = turrets.iterator()
        while (iter.hasNext()) {
            val t = iter.next()
            t.life -= dt
            if (t.life <= 0f) {
                spawnParticles(t.x, t.y, 10, 0xFF84CC16.toInt(), 160f)
                iter.remove()
                continue
            }
            val target = findNearestEnemy(t.x, t.y, 720f)
            if (target != null) {
                t.aimAngle = atan2(target.y - t.y, target.x - t.x)
                t.shootTimer -= dt
                if (t.shootTimer <= 0f) {
                    t.shootTimer = 0.28f
                    SoundEngine.play(SfxType.SHOOT_PISTOL)
                    val sx = t.x + cos(t.aimAngle) * 24f
                    val sy = t.y + sin(t.aimAngle) * 24f
                    bullets.add(
                        Bullet(
                            x = sx, y = sy, prevX = sx, prevY = sy,
                            vx = cos(t.aimAngle) * 1050f,
                            vy = sin(t.aimAngle) * 1050f,
                            radius = 7f,
                            damage = 11 + floorNum * 2,
                            fromPlayer = true,
                            color = 0xFF4DD0E1.toInt(),
                            life = 1.2f
                        )
                    )
                }
            }
        }
    }

    private fun updateStasisFields(dt: Float) {
        val iter = stasisFields.iterator()
        while (iter.hasNext()) {
            val sf = iter.next()
            sf.life -= dt
            if (sf.life <= 0f) {
                iter.remove()
                continue
            }
            for (e in enemies) {
                if (hypot(e.x - sf.x, e.y - sf.y) <= sf.radius) {
                    e.stunTimer = max(e.stunTimer, 0.25f)
                }
            }
        }
    }

    private fun updateEnergyOrbs(dt: Float) {
        val magnetLv = player.passiveLevel(PassiveCardId.SCRAP_MAGNET)
        val pullRadius = 155f + magnetLv * 110f

        val iter = energyOrbs.iterator()
        while (iter.hasNext()) {
            val orb = iter.next()
            orb.life -= dt
            if (orb.life <= 0f) {
                iter.remove()
                continue
            }
            val dx = player.x - orb.x
            val dy = player.y - orb.y
            val dist = hypot(dx, dy)
            if (dist < pullRadius && dist > 1f) {
                val pullSpeed = 520f + magnetLv * 120f
                orb.vx = (dx / dist) * pullSpeed
                orb.vy = (dy / dist) * pullSpeed
            } else {
                orb.vx *= 0.88f
                orb.vy *= 0.88f
            }
            orb.x += orb.vx * dt
            orb.y += orb.vy * dt

            if (dist < player.radius + 20f) {
                player.energy = min(player.maxEnergy, player.energy + orb.amount)
                floatingTexts.add(FloatingText(player.x, player.y - 36f, "+${orb.amount} EN", 0xFF38BDF8.toInt()))
                iter.remove()
            }
        }
    }

    private fun updateInteractables(dt: Float) {
        for (chest in chests) {
            chest.bobPhase += dt * 4f
            if (hypot(player.x - chest.x, player.y - chest.y) < player.radius + 44f) {
                if (!chest.isOpened) {
                    chest.isOpened = true
                    SoundEngine.play(SfxType.PICKUP)
                    val owned = player.weapons.map { it.name }.toSet()
                    val w = WeaponCatalog.randomChestWeapon(owned)
                    chest.droppedWeapon = w
                    player.weapons[player.currentWeaponIndex] = w
                    spawnParticles(chest.x, chest.y, 20, w.color, 250f)
                    floatingTexts.add(FloatingText(player.x, player.y - 52f, "BAÚ: ${w.name.uppercase()}!", w.color))
                }
            }
        }

        for (term in terminals) {
            term.pulsePhase += dt * 4f
            if (!term.isUsed && hypot(player.x - term.x, player.y - term.y) < player.radius + 44f) {
                term.isUsed = true
                openPassiveDraft(advanceFloorAfter = false)
            }
        }

        val portal = floorPortal
        if (portal != null) {
            portal.pulsePhase += dt * 5f
            if (hypot(player.x - portal.x, player.y - portal.y) < player.radius + 42f) {
                openPassiveDraft(advanceFloorAfter = true)
            }
        }
    }

    private fun openPassiveDraft(advanceFloorAfter: Boolean) {
        val options = PassiveCardCatalog.rollDraftOptions(player.passiveDeck, 3)
        if (options.isEmpty()) {
            if (advanceFloorAfter) advanceToNextFloor()
            return
        }
        SoundEngine.play(SfxType.CARD_PLAY)
        isFiring = false
        firePointerId = -1
        movePointerId = -1
        inputDirX = 0f
        inputDirY = 0f
        draftAdvanceFloorAfter = advanceFloorAfter
        draftOptions = options
        isDrafting = true
    }

    private fun finishPassiveDraft(selected: PassiveCard?) {
        SoundEngine.play(SfxType.CARD_PLAY)
        if (selected != null) {
            grantPassiveCard(player, selected.id)
        } else {
            player.hp = min(player.maxHp, player.hp + 1)
            player.shield = player.maxShield
            floatingTexts.add(FloatingText(player.x, player.y - 50f, "+1 HP & ESCUDO CHEIO", 0xFF66BB6A.toInt()))
        }
        isDrafting = false
        if (draftAdvanceFloorAfter) {
            draftAdvanceFloorAfter = false
            advanceToNextFloor()
        }
    }

    private fun advanceToNextFloor() {
        SoundEngine.play(SfxType.PICKUP)
        floorNum++
        metaSave.bestFloor = floorNum
        player.hp = min(player.maxHp, player.hp + 1)
        player.shield = player.maxShield
        loadFloor(floorNum)
    }

    private fun updatePlayer(dt: Float) {
        if (player.invulnTimer > 0f) player.invulnTimer = max(0f, player.invulnTimer - dt)
        if (player.dashCooldown > 0f) player.dashCooldown = max(0f, player.dashCooldown - dt)
        if (player.skillCooldown > 0f) player.skillCooldown = max(0f, player.skillCooldown - dt)
        if (player.attackCooldown > 0f) player.attackCooldown = max(0f, player.attackCooldown - dt)
        if (player.muzzleFlashTimer > 0f) player.muzzleFlashTimer = max(0f, player.muzzleFlashTimer - dt)
        if (player.slashAnimTimer > 0f) player.slashAnimTimer = max(0f, player.slashAnimTimer - dt)

        player.energy = min(player.maxEnergy, player.energy + 3.0f * dt)

        val mirrorLv = player.passiveLevel(PassiveCardId.MIRROR_SHIELD)
        if (mirrorLv > 0) {
            player.orbitalAngle += 3.5f * dt
            if (player.orbitalShields < mirrorLv) {
                player.orbitalRegenTimer -= dt
                if (player.orbitalRegenTimer <= 0f) {
                    player.orbitalShields++
                    player.orbitalRegenTimer = 6.5f
                }
            }
        }

        val mineLv = player.passiveLevel(PassiveCardId.PROXIMITY_LAYER)
        if (mineLv > 0 && enemies.isNotEmpty()) {
            player.autoMineTimer -= dt
            if (player.autoMineTimer <= 0f) {
                player.autoMineTimer = max(2.2f, 5.2f - mineLv * 0.9f)
                mines.add(ProximityMine(player.x, player.y))
            }
        }

        val reactorLv = player.passiveLevel(PassiveCardId.ENERGY_REACTOR)
        val shieldRegenRate = 1.4f * (1f + reactorLv * 0.45f)
        if (player.shieldRegenDelay > 0f) {
            player.shieldRegenDelay = max(0f, player.shieldRegenDelay - dt)
        } else if (player.shield < player.maxShield) {
            player.shield = min(player.maxShield, player.shield + shieldRegenRate * dt)
        }

        val moving = hypot(inputDirX, inputDirY) > 0.1f
        if (moving) {
            player.walkAnimTimer += dt * 10f
        } else {
            player.walkAnimTimer = 0f
        }

        if (player.dashTimer > 0f) {
            player.dashTimer = max(0f, player.dashTimer - dt)
            val dashSpeed = 980f
            player.x += player.dashDirX * dashSpeed * dt
            player.y += player.dashDirY * dashSpeed * dt
            spawnParticles(player.x, player.y, 1, player.hero.accentColor, 90f)
        } else {
            val moveSpeed = 365f
            player.x += inputDirX * moveSpeed * dt
            player.y += inputDirY * moveSpeed * dt
        }

        if (location == GameLocation.SHELTER_BASE) {
            player.x = player.x.coerceIn(baseRect.left + player.radius + 16f, baseRect.right - player.radius - 16f)
            player.y = player.y.coerceIn(baseRect.top + player.radius + 16f, baseRect.bottom - player.radius - 16f)
        } else {
            val resolved = constrainEntityToDungeon(player.x, player.y, player.radius)
            player.x = resolved.first
            player.y = resolved.second
        }

        if (location == GameLocation.SHELTER_BASE) {
            if (hypot(player.x - dummyPosX, player.y - dummyPosY) < 380f) {
                player.aimAngle = atan2(dummyPosY - player.y, dummyPosX - player.x)
            } else if (moving) {
                player.aimAngle = atan2(inputDirY, inputDirX)
            }
        } else {
            val target = findNearestEnemy(player.x, player.y, 940f)
            if (target != null) {
                player.aimAngle = atan2(target.y - player.y, target.x - player.x)
            } else if (moving) {
                player.aimAngle = atan2(inputDirY, inputDirX)
            }
        }

        if (isFiring && player.attackCooldown <= 0f) {
            performAttack()
        }
    }

    private fun constrainEntityToDungeon(ex: Float, ey: Float, r: Float): Pair<Float, Float> {
        var x = ex
        var y = ey
        val dh = DungeonGenerator.DOOR_HALF_WIDTH

        for (room in dungeon.rooms) {
            val expanded = RectF(room.rect.left - r, room.rect.top - r, room.rect.right + r, room.rect.bottom + r)
            if (expanded.contains(x, y)) {
                val canNorth = !room.isLocked && Direction.NORTH in room.doors && abs(x - room.centerX) <= dh - r
                val canSouth = !room.isLocked && Direction.SOUTH in room.doors && abs(x - room.centerX) <= dh - r
                val canWest = !room.isLocked && Direction.WEST in room.doors && abs(y - room.centerY) <= dh - r
                val canEast = !room.isLocked && Direction.EAST in room.doors && abs(y - room.centerY) <= dh - r

                if (!canNorth && y < room.rect.top + r) y = room.rect.top + r
                if (!canSouth && y > room.rect.bottom - r) y = room.rect.bottom - r
                if (!canWest && x < room.rect.left + r) x = room.rect.left + r
                if (!canEast && x > room.rect.right - r) x = room.rect.right - r

                for (cover in room.covers) {
                    resolveCircleRect(x, y, r, cover.rect) { nx, ny ->
                        x = nx
                        y = ny
                    }
                }
                return x to y
            }
        }

        for (cor in dungeon.corridors) {
            if (cor.rect.contains(x, y)) {
                if (cor.isHorizontal) {
                    y = y.coerceIn(cor.rect.top + r, cor.rect.bottom - r)
                } else {
                    x = x.coerceIn(cor.rect.left + r, cor.rect.right - r)
                }
                return x to y
            }
        }

        val nearest = dungeon.rooms.minByOrNull { hypot(it.centerX - x, it.centerY - y) } ?: dungeon.startRoom
        x = x.coerceIn(nearest.rect.left + r, nearest.rect.right - r)
        y = y.coerceIn(nearest.rect.top + r, nearest.rect.bottom - r)
        return x to y
    }

    private fun isPointWalkable(px: Float, py: Float): Boolean {
        for (room in dungeon.rooms) {
            if (room.rect.contains(px, py)) {
                for (cover in room.covers) {
                    if (cover.rect.contains(px, py)) return false
                }
                return true
            }
        }
        for (cor in dungeon.corridors) {
            if (cor.rect.contains(px, py)) {
                if (cor.roomA.isLocked || cor.roomB.isLocked) return false
                return true
            }
        }
        return false
    }

    private fun performAttack() {
        val weapon = player.currentWeapon

        if (location == GameLocation.DUNGEON_RUN && weapon.energyCost > 0) {
            if (player.energy < weapon.energyCost) {
                floatingTexts.add(FloatingText(player.x, player.y - 45f, "SEM ENERGIA! TROQUE DE ARMA", 0xFFFF5252.toInt()))
                player.attackCooldown = 0.25f
                return
            }
            player.energy -= weapon.energyCost
        }

        val rapidLv = player.passiveLevel(PassiveCardId.RAPID_TRIGGER)
        val fireRateMult = 1f / (1f + rapidLv * 0.18f)
        player.attackCooldown = weapon.cooldown * fireRateMult

        val fireLv = player.passiveLevel(PassiveCardId.INCENDIARY_AMMO)
        val cryoLv = player.passiveLevel(PassiveCardId.CRYO_AMMO)
        val shrapnelLv = player.passiveLevel(PassiveCardId.SHRAPNEL_ROUNDS)
        val splitLv = player.passiveLevel(PassiveCardId.SPLIT_BARREL)
        val pierceLv = player.passiveLevel(PassiveCardId.PIERCING_ROUNDS)
        val arcLv = player.passiveLevel(PassiveCardId.ARC_CONDUCTOR)
        val critLv = player.passiveLevel(PassiveCardId.LETHAL_CRIT)
        val sonicLv = player.passiveLevel(PassiveCardId.SONIC_BLADE)

        val applyFire = weapon.type == WeaponType.FLAMETHROWER || (fireLv > 0 && Random.nextFloat() < (0.35f + fireLv * 0.2f))
        val applyCryo = cryoLv > 0 && Random.nextFloat() < (0.30f + cryoLv * 0.2f)
        val applyShrapnel = shrapnelLv > 0
        val applyArc = weapon.type == WeaponType.ARC_CANNON || (arcLv > 0 && Random.nextFloat() < (0.30f + arcLv * 0.22f))
        val isCrit = critLv > 0 && Random.nextFloat() < (critLv * 0.18f)
        val dmgMult = if (isCrit) 2.0f else 1.0f

        val bulletColor = when {
            isCrit -> 0xFFFFEA00.toInt()
            applyCryo -> 0xFF80DEEA.toInt()
            applyFire -> 0xFFFF5722.toInt()
            else -> weapon.color
        }

        when (weapon.type) {
            WeaponType.PISTOL, WeaponType.DRUM_SMG, WeaponType.PLASMA_RIFLE, WeaponType.ARC_CANNON, WeaponType.RAILGUN -> {
                val sfx = when (weapon.type) {
                    WeaponType.RAILGUN -> SfxType.SHOOT_RAILGUN
                    WeaponType.PLASMA_RIFLE, WeaponType.ARC_CANNON -> SfxType.SHOOT_PLASMA
                    else -> SfxType.SHOOT_PISTOL
                }
                SoundEngine.play(sfx)
                player.muzzleFlashTimer = 0.06f

                val extraShots = splitLv
                val totalShots = 1 + extraShots
                val spreadStep = 0.13f
                val startAngle = player.aimAngle - spreadStep * (totalShots - 1) / 2f

                val basePierce = when (weapon.type) {
                    WeaponType.RAILGUN -> 6
                    WeaponType.PLASMA_RIFLE -> 2
                    else -> 0
                } + pierceLv

                val bRadius = when (weapon.type) {
                    WeaponType.RAILGUN -> 13f
                    WeaponType.PLASMA_RIFLE -> 11f
                    else -> 7.5f
                }

                for (s in 0 until totalShots) {
                    val jitter = if (weapon.type == WeaponType.DRUM_SMG) (Random.nextFloat() - 0.5f) * 0.12f else 0f
                    val ang = startAngle + s * spreadStep + jitter
                    val muzzleDist = player.radius + 20f
                    val bx = player.x + cos(ang) * muzzleDist
                    val by = player.y + sin(ang) * muzzleDist
                    bullets.add(
                        Bullet(
                            x = bx, y = by, prevX = bx, prevY = by,
                            vx = cos(ang) * weapon.bulletSpeed,
                            vy = sin(ang) * weapon.bulletSpeed,
                            radius = bRadius,
                            damage = (weapon.damage * dmgMult).toInt(),
                            fromPlayer = true,
                            color = bulletColor,
                            isIncendiary = applyFire,
                            isCryo = applyCryo,
                            isShrapnel = applyShrapnel,
                            isArcChain = applyArc,
                            isCrit = isCrit,
                            pierceRemaining = basePierce
                        )
                    )
                }
                spawnParticles(
                    player.x + cos(player.aimAngle) * (player.radius + 20f),
                    player.y + sin(player.aimAngle) * (player.radius + 20f),
                    if (weapon.type == WeaponType.RAILGUN) 10 else 4,
                    bulletColor,
                    180f
                )
                triggerShake(if (weapon.type == WeaponType.RAILGUN) 0.14f else 0.04f, if (weapon.type == WeaponType.RAILGUN) 11f else 4f)
            }

            WeaponType.SHOTGUN, WeaponType.FLAMETHROWER -> {
                val isFlame = weapon.type == WeaponType.FLAMETHROWER
                SoundEngine.play(if (isFlame) SfxType.MELEE_SLASH else SfxType.SHOOT_SHOTGUN)
                player.muzzleFlashTimer = 0.07f
                val pellets = (if (isFlame) 2 else 5) + splitLv * 2
                val spread = if (isFlame) 0.34f else 0.44f
                val basePierce = (if (isFlame) 2 else 0) + pierceLv
                val lifeTime = if (isFlame) 0.45f else 0.55f

                for (i in 0 until pellets) {
                    val offset = -spread / 2f + (spread * i / max(1, pellets - 1)) + (Random.nextFloat() - 0.5f) * 0.08f
                    val ang = player.aimAngle + offset
                    val bx = player.x + cos(ang) * (player.radius + 20f)
                    val by = player.y + sin(ang) * (player.radius + 20f)
                    bullets.add(
                        Bullet(
                            x = bx, y = by, prevX = bx, prevY = by,
                            vx = cos(ang) * weapon.bulletSpeed * (0.9f + Random.nextFloat() * 0.2f),
                            vy = sin(ang) * weapon.bulletSpeed * (0.9f + Random.nextFloat() * 0.2f),
                            radius = if (isFlame) 11f else 7f,
                            damage = (weapon.damage * dmgMult).toInt(),
                            fromPlayer = true,
                            color = bulletColor,
                            life = lifeTime,
                            isIncendiary = applyFire,
                            isCryo = applyCryo,
                            isShrapnel = applyShrapnel,
                            isArcChain = applyArc,
                            isCrit = isCrit,
                            pierceRemaining = basePierce
                        )
                    )
                }
                if (!isFlame) triggerShake(0.11f, 9f)
            }

            WeaponType.MACHETE, WeaponType.HYDRAULIC_HAMMER -> {
                val isHammer = weapon.type == WeaponType.HYDRAULIC_HAMMER
                SoundEngine.play(SfxType.MELEE_SLASH)
                player.slashAnimTimer = if (isHammer) 0.24f else 0.18f
                player.slashAngle = player.aimAngle
                triggerShake(if (isHammer) 0.16f else 0.08f, if (isHammer) 13f else 8f)

                if (isHammer) {
                    shockwaves.add(
                        ShockwaveRing(
                            player.x + cos(player.aimAngle) * 65f,
                            player.y + sin(player.aimAngle) * 65f,
                            20f,
                            weapon.range,
                            0xFFFF5252.toInt()
                        )
                    )
                }

                if (sonicLv > 0) {
                    val sx = player.x + cos(player.aimAngle) * 40f
                    val sy = player.y + sin(player.aimAngle) * 40f
                    bullets.add(
                        Bullet(
                            x = sx, y = sy, prevX = sx, prevY = sy,
                            vx = cos(player.aimAngle) * 950f,
                            vy = sin(player.aimAngle) * 950f,
                            radius = 18f + sonicLv * 4f,
                            damage = (weapon.damage * (0.55f + sonicLv * 0.2f)).toInt(),
                            fromPlayer = true,
                            color = 0xFF38BDF8.toInt(),
                            life = 0.75f,
                            isIncendiary = applyFire,
                            isCryo = applyCryo,
                            pierceRemaining = 2 + sonicLv,
                            isSonicWave = true
                        )
                    )
                }

                val bulletIter = bullets.iterator()
                var deflectedAny = false
                while (bulletIter.hasNext()) {
                    val b = bulletIter.next()
                    if (!b.fromPlayer) {
                        val dist = hypot(b.x - player.x, b.y - player.y)
                        val angleDiff = normalizeAngle(atan2(b.y - player.y, b.x - player.x) - player.aimAngle)
                        if (dist <= weapon.range + b.radius && abs(angleDiff) <= 1.3f) {
                            deflectedAny = true
                            spawnParticles(b.x, b.y, 7, 0xFF4DD0E1.toInt(), 240f)
                            if (sonicLv >= 2) {
                                b.fromPlayer = true
                                b.vx = -b.vx * 1.5f
                                b.vy = -b.vy * 1.5f
                                b.damage = 24
                                b.color = 0xFF38BDF8.toInt()
                                floatingTexts.add(FloatingText(b.x, b.y - 12f, "REFLETIDO!", 0xFF38BDF8.toInt()))
                            } else {
                                floatingTexts.add(FloatingText(b.x, b.y - 12f, "BLOQUEADO!", 0xFF4DD0E1.toInt()))
                                bulletIter.remove()
                            }
                        }
                    }
                }
                if (deflectedAny) SoundEngine.play(SfxType.DEFLECT)

                if (location == GameLocation.SHELTER_BASE) {
                    val dist = hypot(dummyPosX - player.x, dummyPosY - player.y)
                    val angleDiff = normalizeAngle(atan2(dummyPosY - player.y, dummyPosX - player.x) - player.aimAngle)
                    if (dist <= weapon.range + 30f && abs(angleDiff) <= 1.3f) {
                        dummyHitFlash = 0.14f
                        val dmg = (weapon.damage * dmgMult).toInt()
                        floatingTexts.add(FloatingText(dummyPosX, dummyPosY - 42f, "-$dmg", weapon.color))
                    }
                    return
                }

                val enemyIter = enemies.iterator()
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    val dist = hypot(e.x - player.x, e.y - player.y)
                    val angleDiff = normalizeAngle(atan2(e.y - player.y, e.x - player.x) - player.aimAngle)
                    if (dist <= weapon.range + e.radius && abs(angleDiff) <= 1.3f) {
                        if (applyFire) e.burnTimer = 3.5f
                        if (applyCryo) e.chillTimer = 3.5f
                        if (isHammer && e.kind != EnemyKind.BOSS_REACTOR) e.stunTimer = max(e.stunTimer, 1.1f)
                        damageEnemy(e, (weapon.damage * dmgMult).toInt(), enemyIter)
                        if (e.kind != EnemyKind.BOSS_REACTOR) {
                            val kb = if (isHammer) 65f else 34f
                            e.x += cos(player.aimAngle) * kb
                            e.y += sin(player.aimAngle) * kb
                        }
                    }
                }
            }
        }
    }

    private fun triggerDash() {
        if (player.dashCooldown > 0f || player.dashTimer > 0f) return
        SoundEngine.play(SfxType.DASH)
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
        spawnParticles(player.x, player.y, 10, player.hero.accentColor, 220f)

        val dashNovaLv = player.passiveLevel(PassiveCardId.DASH_NOVA)
        if (dashNovaLv > 0) {
            val r = 160f + dashNovaLv * 45f
            shockwaves.add(ShockwaveRing(player.x, player.y, 20f, r, 0xFF38BDF8.toInt()))
            val bIter = bullets.iterator()
            while (bIter.hasNext()) {
                val b = bIter.next()
                if (!b.fromPlayer && hypot(b.x - player.x, b.y - player.y) <= r) {
                    bIter.remove()
                }
            }
            val eIter = enemies.iterator()
            while (eIter.hasNext()) {
                val e = eIter.next()
                if (hypot(e.x - player.x, e.y - player.y) <= r) {
                    e.stunTimer = max(e.stunTimer, 1.2f)
                    damageEnemy(e, 14 * dashNovaLv, eIter, 0xFF38BDF8.toInt())
                }
            }
        }
    }

    private fun switchWeapon() {
        if (player.weapons.size <= 1) return
        SoundEngine.play(SfxType.CARD_PLAY)
        player.currentWeaponIndex = (player.currentWeaponIndex + 1) % player.weapons.size
        floatingTexts.add(
            FloatingText(player.x, player.y - 42f, player.currentWeapon.name, player.currentWeapon.color)
        )
    }

    private fun updateMines(dt: Float) {
        val mIter = mines.iterator()
        while (mIter.hasNext()) {
            val m = mIter.next()
            m.pulsePhase += dt * 8f
            if (m.armTimer > 0f) {
                m.armTimer = max(0f, m.armTimer - dt)
                continue
            }
            var triggered = false
            for (e in enemies) {
                if (hypot(e.x - m.x, e.y - m.y) < e.radius + 55f) {
                    triggered = true
                    break
                }
            }
            if (triggered) {
                SoundEngine.play(SfxType.EXPLOSION)
                val blastRadius = 235f
                shockwaves.add(ShockwaveRing(m.x, m.y, 15f, blastRadius, 0xFFFF5722.toInt()))
                spawnParticles(m.x, m.y, 24, 0xFFFF7043.toInt(), 340f)
                triggerShake(0.2f, 14f)

                val eIter = enemies.iterator()
                while (eIter.hasNext()) {
                    val e = eIter.next()
                    if (hypot(e.x - m.x, e.y - m.y) <= blastRadius) {
                        e.burnTimer = 3.0f
                        damageEnemy(e, 52, eIter, 0xFFFF5722.toInt())
                    }
                }
                mIter.remove()
            }
        }
    }

    private fun updateEnemies(dt: Float) {
        val newlySpawnedEnemies = mutableListOf<Enemy>()
        val iter = enemies.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.hitFlash > 0f) e.hitFlash = max(0f, e.hitFlash - dt)
            if (e.chillTimer > 0f) e.chillTimer = max(0f, e.chillTimer - dt)

            if (e.burnTimer > 0f) {
                e.burnTimer = max(0f, e.burnTimer - dt)
                e.burnTickTimer -= dt
                if (e.burnTickTimer <= 0f) {
                    e.burnTickTimer = 0.55f
                    val fireBonus = 6 + player.passiveLevel(PassiveCardId.INCENDIARY_AMMO) * 3
                    spawnParticles(e.x, e.y - 10f, 3, 0xFFFF5722.toInt(), 90f)
                    damageEnemy(e, fireBonus, iter, 0xFFFF7043.toInt())
                    if (e.hp <= 0) continue
                }
            }

            if (e.stunTimer > 0f) {
                e.stunTimer = max(0f, e.stunTimer - dt)
                continue
            }

            val chillScale = if (e.chillTimer > 0f) 0.50f else 1.0f
            val dx = player.x - e.x
            val dy = player.y - e.y
            val dist = max(1f, hypot(dx, dy))
            val dirX = dx / dist
            val dirY = dy / dist

            when (e.kind) {
                EnemyKind.CRAWLER -> {
                    e.x += dirX * e.speed * chillScale * dt
                    e.y += dirY * e.speed * chillScale * dt
                }
                EnemyKind.GUNNER -> {
                    if (dist > 460f) {
                        e.x += dirX * e.speed * chillScale * dt
                        e.y += dirY * e.speed * chillScale * dt
                    } else if (dist < 280f) {
                        e.x -= dirX * e.speed * 0.8f * chillScale * dt
                        e.y -= dirY * e.speed * 0.8f * chillScale * dt
                    }

                    e.shootTimer -= dt * chillScale
                    if (e.shootTimer <= 0f) {
                        e.shootTimer = 1.75f
                        val aim = atan2(dy, dx)
                        val bx = e.x + cos(aim) * (e.radius + 10f)
                        val by = e.y + sin(aim) * (e.radius + 10f)
                        bullets.add(
                            Bullet(
                                x = bx, y = by, prevX = bx, prevY = by,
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
                EnemyKind.BRUTE -> {
                    e.x += dirX * e.speed * chillScale * dt
                    e.y += dirY * e.speed * chillScale * dt
                    e.shootTimer -= dt * chillScale
                    if (e.shootTimer <= 0f) {
                        e.shootTimer = 2.5f
                        val baseAim = atan2(dy, dx)
                        for (spread in listOf(-0.26f, 0f, 0.26f)) {
                            val a = baseAim + spread
                            val bx = e.x + cos(a) * (e.radius + 12f)
                            val by = e.y + sin(a) * (e.radius + 12f)
                            bullets.add(
                                Bullet(
                                    x = bx, y = by, prevX = bx, prevY = by,
                                    vx = cos(a) * 410f,
                                    vy = sin(a) * 410f,
                                    radius = 12f,
                                    damage = 1,
                                    fromPlayer = false,
                                    color = 0xFFFF1744.toInt(),
                                    life = 3.0f
                                )
                            )
                        }
                    }
                }
                EnemyKind.BOSS_REACTOR -> {
                    if (e.dashTime > 0f) {
                        e.dashTime = max(0f, e.dashTime - dt)
                        e.x += e.dashVx * chillScale * dt
                        e.y += e.dashVy * chillScale * dt
                        spawnParticles(e.x, e.y, 2, 0xFFEF4444.toInt(), 140f)
                    } else {
                        e.x += dirX * e.speed * chillScale * dt
                        e.y += dirY * e.speed * chillScale * dt
                    }

                    e.shootTimer -= dt * chillScale
                    if (e.shootTimer <= 0f) {
                        e.shootTimer = if (e.hp < e.maxHp / 2) 1.45f else 2.0f
                        val spokes = if (e.hp < e.maxHp / 2) 12 else 8
                        val offset = Random.nextFloat() * PI.toFloat()
                        for (s in 0 until spokes) {
                            val ang = offset + s * (2f * PI.toFloat() / spokes)
                            val bx = e.x + cos(ang) * (e.radius + 12f)
                            val by = e.y + sin(ang) * (e.radius + 12f)
                            bullets.add(
                                Bullet(
                                    x = bx, y = by, prevX = bx, prevY = by,
                                    vx = cos(ang) * 390f,
                                    vy = sin(ang) * 390f,
                                    radius = 12f,
                                    damage = 1,
                                    fromPlayer = false,
                                    color = 0xFFFF7043.toInt(),
                                    life = 3.2f
                                )
                            )
                        }
                    }

                    e.specialTimer -= dt * chillScale
                    if (e.specialTimer <= 0f) {
                        e.specialTimer = 4.6f
                        if (enemies.size <= 2 && Random.nextBoolean()) {
                            shockwaves.add(ShockwaveRing(e.x, e.y, 30f, 180f, 0xFFFFCA28.toInt()))
                            newlySpawnedEnemies.add(Enemy(e.x - 80f, e.y, EnemyKind.CRAWLER, 22f, 32, 32, 260f, 0f))
                            newlySpawnedEnemies.add(Enemy(e.x + 80f, e.y, EnemyKind.CRAWLER, 22f, 32, 32, 260f, 0f))
                        } else {
                            e.dashTime = 0.42f
                            e.dashVx = dirX * 660f
                            e.dashVy = dirY * 660f
                            triggerShake(0.15f, 11f)
                        }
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

            val resolved = constrainEntityToDungeon(e.x, e.y, e.radius)
            e.x = resolved.first
            e.y = resolved.second

            if (hypot(player.x - e.x, player.y - e.y) < player.radius + e.radius) {
                damagePlayer(1)
            }
        }
        if (newlySpawnedEnemies.isNotEmpty()) {
            enemies.addAll(newlySpawnedEnemies)
        }
    }

    private fun updateBullets(dt: Float) {
        val newlySpawned = mutableListOf<Bullet>()
        val shrapnelLv = player.passiveLevel(PassiveCardId.SHRAPNEL_ROUNDS)
        val arcLv = player.passiveLevel(PassiveCardId.ARC_CONDUCTOR)

        val iter = bullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            b.prevX = b.x
            b.prevY = b.y
            var speedScale = 1f
            if (!b.fromPlayer) {
                for (sf in stasisFields) {
                    if (hypot(b.x - sf.x, b.y - sf.y) <= sf.radius) {
                        speedScale = 0.16f
                        break
                    }
                }
            }
            b.x += b.vx * speedScale * dt
            b.y += b.vy * speedScale * dt
            b.life -= dt

            if (b.life <= 0f || !isPointWalkable(b.x, b.y)) {
                spawnParticles(b.x, b.y, 4, b.color, 130f)
                iter.remove()
                continue
            }

            if (b.fromPlayer) {
                val enemyIter = enemies.iterator()
                var removeBullet = false
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    if (e in b.hitEnemies) continue
                    if (hypot(b.x - e.x, b.y - e.y) < b.radius + e.radius) {
                        b.hitEnemies.add(e)
                        if (b.isIncendiary) e.burnTimer = 3.5f
                        if (b.isCryo) e.chillTimer = 3.5f
                        damageEnemy(e, b.damage, enemyIter, if (b.isCrit) 0xFFFFEA00.toInt() else 0xFFFFEE58.toInt())
                        spawnParticles(b.x, b.y, 6, b.color, 200f)

                        if (b.isArcChain) {
                            var chainTarget: Enemy? = null
                            var bestChainDist = 260f + arcLv * 45f
                            for (other in enemies) {
                                if (other === e || other in b.hitEnemies) continue
                                val d = hypot(other.x - e.x, other.y - e.y)
                                if (d < bestChainDist) {
                                    bestChainDist = d
                                    chainTarget = other
                                }
                            }
                            if (chainTarget != null) {
                                lightningArcs.add(LightningArc(e.x, e.y, chainTarget.x, chainTarget.y))
                                spawnParticles(chainTarget.x, chainTarget.y, 8, 0xFF38BDF8.toInt(), 210f)
                                val arcDmg = max(8, (b.damage * (0.65f + arcLv * 0.15f)).toInt())
                                chainTarget.hp -= arcDmg
                                chainTarget.hitFlash = 0.1f
                                floatingTexts.add(
                                    FloatingText(chainTarget.x, chainTarget.y - chainTarget.radius, "-$arcDmg", 0xFF38BDF8.toInt())
                                )
                            }
                        }

                        if (b.isShrapnel) {
                            val baseAng = atan2(b.vy, b.vx)
                            val fragCount = 1 + shrapnelLv
                            for (f in 0 until fragCount) {
                                val fa = baseAng + (Random.nextFloat() - 0.5f) * 1.4f
                                newlySpawned.add(
                                    Bullet(
                                        x = b.x, y = b.y, prevX = b.x, prevY = b.y,
                                        vx = cos(fa) * 820f,
                                        vy = sin(fa) * 820f,
                                        radius = 5f,
                                        damage = max(5, b.damage / 2),
                                        fromPlayer = true,
                                        color = 0xFFFFCA28.toInt(),
                                        life = 0.35f,
                                        hitEnemies = mutableSetOf(e)
                                    )
                                )
                            }
                        }

                        if (b.pierceRemaining > 0) {
                            b.pierceRemaining--
                        } else {
                            removeBullet = true
                            break
                        }
                    }
                }
                if (removeBullet) iter.remove()
            } else {
                var blockedByOrbital = false
                if (player.orbitalShields > 0) {
                    val orbDist = player.radius + 30f
                    for (s in 0 until player.orbitalShields) {
                        val ang = player.orbitalAngle + s * (2f * PI.toFloat() / player.orbitalShields)
                        val ox = player.x + cos(ang) * orbDist
                        val oy = player.y + sin(ang) * orbDist
                        if (hypot(b.x - ox, b.y - oy) < b.radius + 16f) {
                            SoundEngine.play(SfxType.DEFLECT)
                            player.orbitalShields--
                            player.orbitalRegenTimer = 6.5f
                            spawnParticles(ox, oy, 12, 0xFF84CC16.toInt(), 240f)
                            if (player.passiveLevel(PassiveCardId.MIRROR_SHIELD) >= 2) {
                                b.fromPlayer = true
                                b.vx = -b.vx * 1.6f
                                b.vy = -b.vy * 1.6f
                                b.damage = 26
                                b.color = 0xFF38BDF8.toInt()
                                floatingTexts.add(FloatingText(ox, oy - 14f, "REFLETIDO!", 0xFF38BDF8.toInt()))
                            } else {
                                floatingTexts.add(FloatingText(ox, oy - 14f, "BLOQUEADO!", 0xFF84CC16.toInt()))
                                blockedByOrbital = true
                            }
                            break
                        }
                    }
                }
                if (blockedByOrbital) {
                    iter.remove()
                    continue
                }

                if (hypot(b.x - player.x, b.y - player.y) < b.radius + player.radius) {
                    damagePlayer(b.damage)
                    spawnParticles(b.x, b.y, 8, b.color, 220f)
                    iter.remove()
                }
            }
        }
        if (newlySpawned.isNotEmpty()) {
            bullets.addAll(newlySpawned)
        }

        val cleanupIter = enemies.iterator()
        while (cleanupIter.hasNext()) {
            val e = cleanupIter.next()
            if (e.hp <= 0) {
                registerKill(e)
                cleanupIter.remove()
            }
        }
    }

    private fun damageEnemy(e: Enemy, amount: Int, iter: MutableIterator<Enemy>, textColor: Int = 0xFFFFEE58.toInt()) {
        var mult = 1.0f
        if (player.hero.id == HeroId.PYROMANCER && e.burnTimer > 0f) mult *= 1.35f

        val finalDamage = (amount * mult).toInt()
        e.hp -= finalDamage
        e.hitFlash = 0.1f
        floatingTexts.add(FloatingText(e.x, e.y - e.radius, "-$finalDamage", textColor))
        if (e.hp <= 0) {
            registerKill(e)
            iter.remove()
        }
    }

    private fun registerKill(e: Enemy) {
        kills++
        metaSave.totalKills++
        val baseScrap = if (e.kind == EnemyKind.BOSS_REACTOR) 35 else if (e.kind == EnemyKind.BRUTE) 5 else 2
        val bonusScrap = player.passiveLevel(PassiveCardId.SCRAP_MAGNET) * 2
        val scrapGain = baseScrap + bonusScrap
        runScrapEarned += scrapGain
        metaSave.scrap += scrapGain

        val orbCount = if (e.kind == EnemyKind.BOSS_REACTOR) 6 else if (e.kind == EnemyKind.BRUTE) 2 else 1
        for (i in 0 until orbCount) {
            val a = Random.nextFloat() * 2f * PI.toFloat()
            energyOrbs.add(EnergyOrb(e.x, e.y, cos(a) * 140f, sin(a) * 140f, amount = 14))
        }

        val vampLv = player.passiveLevel(PassiveCardId.VAMPIRIC_CORE)
        if (vampLv > 0 && player.hp < player.maxHp && Random.nextFloat() < (vampLv * 0.12f)) {
            player.hp++
            floatingTexts.add(FloatingText(player.x, player.y - 44f, "+1 HP (SIFÃO)", 0xFF84CC16.toInt()))
        }

        spawnParticles(e.x, e.y, 20, 0xFFB91C1C.toInt(), 300f)
        triggerShake(0.08f, 7f)
    }

    private fun damagePlayer(amount: Int) {
        if (player.invulnTimer > 0f || isGameOver) return

        SoundEngine.play(SfxType.HIT_PLAYER)
        player.invulnTimer = 0.78f
        player.shieldRegenDelay = 3.0f
        triggerShake(0.18f, 14f)

        val empArmorLv = player.passiveLevel(PassiveCardId.REACTIVE_ARMOR)
        if (empArmorLv > 0) {
            val r = 210f + empArmorLv * 50f
            shockwaves.add(ShockwaveRing(player.x, player.y, 20f, r, 0xFF38BDF8.toInt()))
            val bIter = bullets.iterator()
            while (bIter.hasNext()) {
                val b = bIter.next()
                if (!b.fromPlayer && hypot(b.x - player.x, b.y - player.y) <= r) bIter.remove()
            }
            for (e in enemies) {
                if (hypot(e.x - player.x, e.y - player.y) <= r) {
                    e.stunTimer = max(e.stunTimer, 1.5f + empArmorLv * 0.5f)
                }
            }
        }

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
            metaSave.bestFloor = floorNum
            spawnParticles(player.x, player.y, 32, 0xFFEF5350.toInt(), 360f)
        }
    }

    private fun updateShockwaves(dt: Float) {
        val iter = shockwaves.iterator()
        while (iter.hasNext()) {
            val s = iter.next()
            s.radius += (s.maxRadius - s.radius) * min(1f, dt * 11f) + 180f * dt
            s.alpha = (s.alpha - (420f * dt).toInt()).coerceAtLeast(0)
            if (s.alpha <= 0 || s.radius >= s.maxRadius) iter.remove()
        }
    }

    private fun updateLightningArcs(dt: Float) {
        val iter = lightningArcs.iterator()
        while (iter.hasNext()) {
            val arc = iter.next()
            arc.life -= dt
            if (arc.life <= 0f) iter.remove()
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
            canvas.drawColor(0xFF14110E.toInt())

            val shakeX = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f
            val shakeY = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f

            canvas.save()
            canvas.translate(screenW / 2f + shakeX, screenH / 2f + shakeY)
            canvas.scale(camZoom, camZoom)
            canvas.translate(-camX, -camY)

            if (location == GameLocation.SHELTER_BASE) {
                drawShelterBaseWorld(canvas)
            } else {
                drawDungeon(canvas)
                drawInteractables(canvas)
            }

            drawStasisFields(canvas)
            drawMines(canvas)
            drawTurrets(canvas)
            drawEnergyOrbs(canvas)
            drawShockwaves(canvas)
            drawEnemies(canvas)
            if (!isGameOver) drawPlayer(canvas)
            drawBullets(canvas)
            drawLightningArcs(canvas)
            drawParticles(canvas)
            drawFloatingTexts(canvas)

            canvas.restore()

            drawAtmosphereOverlay(canvas)

            drawHUD(canvas)
            if (location == GameLocation.DUNGEON_RUN) {
                drawMinimap(canvas)
                drawBossBar(canvas)
            }
            drawControls(canvas)

            if (isWorkbenchOpen) {
                drawWorkbenchModal(canvas)
            } else if (isDeckModalOpen) {
                drawDeckModal(canvas)
            } else if (isPaused) {
                drawPauseOverlay(canvas)
            } else if (isDrafting) {
                drawDraftOverlay(canvas)
            } else if (isGameOver) {
                drawGameOver(canvas)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    private fun drawAtmosphereOverlay(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFB74D.toInt()
        for (d in ambientDust) {
            paint.alpha = d.alpha
            canvas.drawCircle(d.x, d.y, d.size, paint)
        }
        paint.alpha = 255

        val vignette = RadialGradient(
            screenW / 2f,
            screenH / 2f,
            max(screenW, screenH) * 0.68f,
            intArrayOf(0x00000000, 0x66000000),
            floatArrayOf(0.55f, 1.0f),
            Shader.TileMode.CLAMP
        )
        paint.shader = vignette
        canvas.drawRect(0f, 0f, screenW, screenH, paint)
        paint.shader = null
    }

    // Piso orgânico de terra batida, lajes de pedra rachadas e tufos de musgo
    private fun drawOrganicGround(canvas: Canvas, rect: RectF, biome: BiomeTheme) {
        val tileSize = 64f
        var y = rect.top
        var row = 0
        while (y < rect.bottom) {
            var x = rect.left
            var col = 0
            while (x < rect.right) {
                val r = min(x + tileSize, rect.right)
                val b = min(y + tileSize, rect.bottom)
                val isAlt = (row + col) % 2 == 0

                paint.style = Paint.Style.FILL
                paint.color = if (isAlt) biome.floorColor else biome.floorAltColor
                canvas.drawRect(x, y, r, b, paint)

                val hash = ((x.toInt() * 73856093) xor (y.toInt() * 19349663)) and 31
                if (r - x > 28f && b - y > 28f) {
                    when {
                        // Rachadura natural na pedra/terra
                        hash in 0..2 -> {
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 2f
                            paint.color = biome.crackColor
                            canvas.drawLine(x + 12f, y + 18f, x + 28f, y + 32f, paint)
                            canvas.drawLine(x + 28f, y + 32f, x + 46f, y + 26f, paint)
                        }
                        // Tufo orgânico de musgo / cinza
                        hash in 3..5 -> {
                            paint.style = Paint.Style.FILL
                            paint.color = biome.mossColor
                            paint.alpha = 110
                            canvas.drawCircle(x + 22f, y + 24f, 6f, paint)
                            canvas.drawCircle(x + 29f, y + 27f, 4f, paint)
                            paint.alpha = 255
                        }
                        // Pedrinhas soltas no chão
                        hash in 6..8 -> {
                            paint.style = Paint.Style.FILL
                            paint.color = biome.crackColor
                            canvas.drawCircle(x + 18f, y + 42f, 3.5f, paint)
                            canvas.drawCircle(x + 44f, y + 20f, 2.5f, paint)
                        }
                    }
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f
                paint.color = biome.crackColor
                paint.alpha = 90
                canvas.drawRect(x, y, r, b, paint)
                paint.alpha = 255

                x += tileSize
                col++
            }
            y += tileSize
            row++
        }
    }

    private fun draw25DWallSegment(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, biome: BiomeTheme) {
        val thickness = 26f
        val left = min(x1, x2) - thickness / 2f
        val top = min(y1, y2) - thickness / 2f
        val right = max(x1, x2) + thickness / 2f
        val bottom = max(y1, y2) + thickness / 2f

        paint.style = Paint.Style.FILL
        paint.color = biome.wallFrontColor
        canvas.drawRect(left, top, right, bottom + 14f, paint)

        paint.color = biome.wallTopColor
        canvas.drawRect(left, top, right, bottom, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = biome.wallTrimColor
        canvas.drawRect(left + 2f, top + 2f, right - 2f, bottom - 2f, paint)
    }

    private fun drawShelterBaseWorld(canvas: Canvas) {
        val biome = BiomeCatalog.shelterBase
        drawOrganicGround(canvas, baseRect, biome)

        // Tapete de couro e tecido gasto no centro do acampamento
        val rugRect = RectF(-220f, -180f, 220f, 195f)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF4E342E.toInt()
        canvas.drawRoundRect(rugRect, 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = 0xFFD97706.toInt()
        canvas.drawRoundRect(rugRect, 14f, 14f, paint)
        paint.strokeWidth = 2f
        paint.color = 0xFF8D6E63.toInt()
        canvas.drawRoundRect(RectF(rugRect.left + 10f, rugRect.top + 10f, rugRect.right - 10f, rugRect.bottom - 10f), 10f, 10f, paint)

        // Trilha de terra batida até o Portal ao norte
        paint.style = Paint.Style.FILL
        paint.color = 0xFF2E2620.toInt()
        canvas.drawRect(-75f, -380f, 75f, -180f, paint)

        // Muralha de pedra do Acampamento
        draw25DWallSegment(canvas, baseRect.left, baseRect.top, baseRect.right, baseRect.top, biome)
        draw25DWallSegment(canvas, baseRect.left, baseRect.bottom, baseRect.right, baseRect.bottom, biome)
        draw25DWallSegment(canvas, baseRect.left, baseRect.top, baseRect.left, baseRect.bottom, biome)
        draw25DWallSegment(canvas, baseRect.right, baseRect.top, baseRect.right, baseRect.bottom, biome)

        // Caixotes, rochas e barris do acampamento
        val decorCrates = listOf(-470f to -300f, -415f to -300f, 470f to -300f, -470f to 310f)
        for ((dx, dy) in decorCrates) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(RectF(dx - 24f, dy + 14f, dx + 24f, dy + 28f), paint)
            sprites.drawSprite(canvas, sprites.getCrateSprite(), dx, dy, 54f, 54f)
        }

        val decorBarrels = listOf(415f to -300f, 470f to 310f)
        for ((bx, by) in decorBarrels) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(RectF(bx - 22f, by + 14f, bx + 22f, by + 28f), paint)
            sprites.drawSprite(canvas, sprites.getBarrelSprite(), bx, by, 50f, 50f)
        }

        // Tochas/Fogueiras de pedra iluminando o Portal
        for (bx in listOf(-260f, 260f)) {
            val by = -255f
            val flicker = 58f + sin(worldTime * 14f + bx) * 6f
            paint.style = Paint.Style.FILL
            paint.color = 0x26FF9800
            canvas.drawCircle(bx, by, flicker, paint)
            sprites.drawSprite(canvas, sprites.getBrazierSprite(), bx, by, 54f, 54f)
        }

        // Boneco de Treino
        paint.style = Paint.Style.FILL
        paint.color = 0x66000000
        canvas.drawOval(RectF(dummyPosX - 24f, dummyPosY + 18f, dummyPosX + 24f, dummyPosY + 34f), paint)
        sprites.drawSprite(canvas, sprites.getDummySprite(), dummyPosX, dummyPosY, 64f, 64f)
        if (dummyHitFlash > 0f) {
            paint.color = 0x77FFFFFF
            canvas.drawCircle(dummyPosX, dummyPosY, 26f, paint)
        }
        drawWorldLabel(canvas, "ALVO DE TREINO", dummyPosX, dummyPosY - 40f, Color.LTGRAY)

        // Estações Interativas
        for (spot in baseSpots) {
            val isNear = (spot === nearestBaseSpot)
            when (spot.type) {
                BaseSpotType.DUNGEON_PORTAL -> {
                    val glowR = 64f + sin(worldTime * 5f) * 6f
                    paint.style = Paint.Style.FILL
                    paint.color = 0x3384CC16
                    canvas.drawCircle(spot.x, spot.y, glowR, paint)
                    sprites.drawSprite(canvas, sprites.getPortalGateSprite(), spot.x, spot.y, 92f, 92f)
                    drawWorldLabel(canvas, "FENDA DA ZONA CONTAMINADA", spot.x, spot.y - 56f, 0xFFA3E635.toInt())
                }
                BaseSpotType.HERO_NPC -> {
                    val hero = spot.heroSpec ?: continue
                    val unlocked = metaSave.isHeroUnlocked(hero.id)
                    val isSelected = (metaSave.selectedHeroId == hero.id)

                    paint.style = Paint.Style.FILL
                    paint.color = 0x66000000
                    canvas.drawOval(RectF(spot.x - 24f, spot.y + 18f, spot.x + 24f, spot.y + 34f), paint)

                    if (isNear || isSelected) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 2.5f
                        paint.color = if (isSelected) 0xFFA3E635.toInt() else 0xFFFFCA28.toInt()
                        canvas.drawOval(RectF(spot.x - 32f, spot.y + 12f, spot.x + 32f, spot.y + 38f), paint)
                    }

                    sprites.drawSprite(canvas, sprites.getHeroSprite(hero.id, 0), spot.x, spot.y, 64f, 64f)

                    val nameColor = if (isSelected) 0xFFA3E635.toInt() else if (unlocked) Color.WHITE else 0xFFFFCA28.toInt()
                    drawWorldLabel(canvas, hero.name, spot.x, spot.y - 42f, nameColor)

                    val status = when {
                        isSelected -> "[ ATIVO ]"
                        unlocked -> "Toque USAR"
                        else -> "${hero.unlockCost} Sucata"
                    }
                    drawWorldLabel(canvas, status, spot.x, spot.y + 50f, Color.LTGRAY, 13f)
                }
                BaseSpotType.WORKBENCH -> {
                    paint.style = Paint.Style.FILL
                    paint.color = 0x66000000
                    canvas.drawOval(RectF(spot.x - 32f, spot.y + 18f, spot.x + 32f, spot.y + 34f), paint)
                    sprites.drawSprite(canvas, sprites.getWorkbenchSprite(), spot.x, spot.y, 74f, 74f)
                    drawWorldLabel(canvas, "OFICINA", spot.x, spot.y - 42f, 0xFFFFCA28.toInt())
                }
                BaseSpotType.BASE_CHEST -> {
                    paint.style = Paint.Style.FILL
                    paint.color = 0x66000000
                    canvas.drawOval(RectF(spot.x - 26f, spot.y + 18f, spot.x + 26f, spot.y + 34f), paint)
                    sprites.drawSprite(canvas, sprites.getChestSprite(baseChestOpened), spot.x, spot.y, 64f, 64f)
                    drawWorldLabel(
                        canvas,
                        if (baseChestOpened) "ABERTO" else "BAÚ INICIAL",
                        spot.x,
                        spot.y - 40f,
                        if (baseChestOpened) Color.GRAY else 0xFFFFCA28.toInt()
                    )
                }
            }
        }
    }

    private fun drawWorldLabel(canvas: Canvas, text: String, x: Float, y: Float, color: Int, size: Float = 15f) {
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        val w = paint.measureText(text)
        paint.color = 0xAA120F0D.toInt()
        canvas.drawRoundRect(RectF(x - w / 2f - 8f, y - size, x + w / 2f + 8f, y + 5f), 6f, 6f, paint)
        paint.color = color
        canvas.drawText(text, x, y, paint)
    }

    private fun drawDungeon(canvas: Canvas) {
        val dh = DungeonGenerator.DOOR_HALF_WIDTH
        val biome = dungeon.biome

        for (cor in dungeon.corridors) {
            drawOrganicGround(canvas, cor.rect, biome)
            if (cor.isHorizontal) {
                draw25DWallSegment(canvas, cor.rect.left, cor.rect.top, cor.rect.right, cor.rect.top, biome)
                draw25DWallSegment(canvas, cor.rect.left, cor.rect.bottom, cor.rect.right, cor.rect.bottom, biome)
            } else {
                draw25DWallSegment(canvas, cor.rect.left, cor.rect.top, cor.rect.left, cor.rect.bottom, biome)
                draw25DWallSegment(canvas, cor.rect.right, cor.rect.top, cor.rect.right, cor.rect.bottom, biome)
            }
        }

        for (room in dungeon.rooms) {
            drawOrganicGround(canvas, room.rect, biome)

            if (Direction.NORTH in room.doors) {
                draw25DWallSegment(canvas, room.rect.left, room.rect.top, room.centerX - dh, room.rect.top, biome)
                draw25DWallSegment(canvas, room.centerX + dh, room.rect.top, room.rect.right, room.rect.top, biome)
            } else {
                draw25DWallSegment(canvas, room.rect.left, room.rect.top, room.rect.right, room.rect.top, biome)
            }

            if (Direction.SOUTH in room.doors) {
                draw25DWallSegment(canvas, room.rect.left, room.rect.bottom, room.centerX - dh, room.rect.bottom, biome)
                draw25DWallSegment(canvas, room.centerX + dh, room.rect.bottom, room.rect.right, room.rect.bottom, biome)
            } else {
                draw25DWallSegment(canvas, room.rect.left, room.rect.bottom, room.rect.right, room.rect.bottom, biome)
            }

            if (Direction.WEST in room.doors) {
                draw25DWallSegment(canvas, room.rect.left, room.rect.top, room.rect.left, room.centerY - dh, biome)
                draw25DWallSegment(canvas, room.rect.left, room.centerY + dh, room.rect.left, room.rect.bottom, biome)
            } else {
                draw25DWallSegment(canvas, room.rect.left, room.rect.top, room.rect.left, room.rect.bottom, biome)
            }

            if (Direction.EAST in room.doors) {
                draw25DWallSegment(canvas, room.rect.right, room.rect.top, room.rect.right, room.centerY - dh, biome)
                draw25DWallSegment(canvas, room.rect.right, room.centerY + dh, room.rect.right, room.rect.bottom, biome)
            } else {
                draw25DWallSegment(canvas, room.rect.right, room.rect.top, room.rect.right, room.rect.bottom, biome)
            }

            // Estacas / espinhos de bloqueio quando trancada
            if (room.isLocked) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 8f
                paint.color = 0xEEEF4444.toInt()
                if (Direction.NORTH in room.doors) canvas.drawLine(room.centerX - dh, room.rect.top, room.centerX + dh, room.rect.top, paint)
                if (Direction.SOUTH in room.doors) canvas.drawLine(room.centerX - dh, room.rect.bottom, room.centerX + dh, room.rect.bottom, paint)
                if (Direction.WEST in room.doors) canvas.drawLine(room.rect.left, room.centerY - dh, room.rect.left, room.centerY + dh, paint)
                if (Direction.EAST in room.doors) canvas.drawLine(room.rect.right, room.centerY - dh, room.rect.right, room.centerY + dh, paint)
            }

            // Coberturas orgânicas (caixotes, barris e rochas quebradas)
            for (cover in room.covers) {
                paint.style = Paint.Style.FILL
                paint.color = 0x66000000
                canvas.drawRoundRect(
                    RectF(cover.rect.left + 6f, cover.rect.top + 10f, cover.rect.right + 6f, cover.rect.bottom + 14f),
                    8f, 8f, paint
                )
                when (cover.style) {
                    CoverStyle.CRATE_STACK -> {
                        sprites.drawSprite(canvas, sprites.getCrateSprite(), cover.rect.left + 30f, cover.rect.centerY(), 58f, 58f)
                        sprites.drawSprite(canvas, sprites.getCrateSprite(), cover.rect.right - 30f, cover.rect.centerY(), 58f, 58f)
                    }
                    CoverStyle.BARREL_CLUSTER -> {
                        sprites.drawSprite(canvas, sprites.getBarrelSprite(), cover.rect.left + 30f, cover.rect.centerY(), 54f, 54f)
                        sprites.drawSprite(canvas, sprites.getCrateSprite(), cover.rect.right - 30f, cover.rect.centerY(), 56f, 56f)
                    }
                    CoverStyle.RUINED_PILLAR -> {
                        sprites.drawSprite(canvas, sprites.getRockSprite(), cover.rect.left + 32f, cover.rect.centerY(), 62f, 62f)
                        sprites.drawSprite(canvas, sprites.getRockSprite(), cover.rect.right - 32f, cover.rect.centerY(), 58f, 58f)
                    }
                }
            }
        }
    }

    private fun drawInteractables(canvas: Canvas) {
        for (chest in chests) {
            val bob = sin(chest.bobPhase) * 3f
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(RectF(chest.x - 28f, chest.y + 18f, chest.x + 28f, chest.y + 34f), paint)
            sprites.drawSprite(canvas, sprites.getChestSprite(chest.isOpened), chest.x, chest.y + bob, 68f, 68f)

            val label = if (chest.isOpened) (chest.droppedWeapon?.name ?: "ABERTO") else "BAÚ DE ARMA"
            drawWorldLabel(canvas, label, chest.x, chest.y - 40f + bob, if (chest.isOpened) Color.LTGRAY else 0xFFFFCA28.toInt())
        }

        for (term in terminals) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(RectF(term.x - 26f, term.y + 20f, term.x + 26f, term.y + 36f), paint)
            sprites.drawSprite(canvas, sprites.getTerminalSprite(term.isUsed), term.x, term.y, 70f, 70f)

            drawWorldLabel(
                canvas,
                if (term.isUsed) "TOTEM USADO" else "TOTEM DE PASSIVAS",
                term.x,
                term.y - 44f,
                if (term.isUsed) Color.GRAY else 0xFF38BDF8.toInt()
            )
        }

        val portal = floorPortal
        if (portal != null) {
            val pulse = 54f + sin(portal.pulsePhase) * 7f
            paint.style = Paint.Style.FILL
            paint.color = 0x4484CC16
            canvas.drawCircle(portal.x, portal.y, pulse, paint)
            sprites.drawSprite(canvas, sprites.getPortalGateSprite(), portal.x, portal.y, 92f, 92f)
            drawWorldLabel(canvas, "FENDA: ANDAR ${floorNum + 1}", portal.x, portal.y - 58f, 0xFFA3E635.toInt())
        }
    }

    private fun drawEnergyOrbs(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (orb in energyOrbs) {
            paint.color = 0x5538BDF8
            canvas.drawCircle(orb.x, orb.y, 12f, paint)
            paint.color = 0xFF7DD3FC.toInt()
            canvas.drawCircle(orb.x, orb.y, 6.5f, paint)
        }
    }

    private fun drawStasisFields(canvas: Canvas) {
        for (sf in stasisFields) {
            paint.style = Paint.Style.FILL
            paint.color = 0x2638BDF8
            canvas.drawCircle(sf.x, sf.y, sf.radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0xAA38BDF8.toInt()
            canvas.drawCircle(sf.x, sf.y, sf.radius, paint)
        }
    }

    private fun drawTurrets(canvas: Canvas) {
        for (t in turrets) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(RectF(t.x - 18f, t.y + 12f, t.x + 18f, t.y + 24f), paint)
            paint.color = 0xFF57534E.toInt()
            canvas.drawCircle(t.x, t.y, 19f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = 0xFF84CC16.toInt()
            canvas.drawCircle(t.x, t.y, 19f, paint)

            paint.strokeWidth = 7f
            paint.color = 0xFFD97706.toInt()
            canvas.drawLine(t.x, t.y, t.x + cos(t.aimAngle) * 28f, t.y + sin(t.aimAngle) * 28f, paint)
        }
    }

    private fun drawMines(canvas: Canvas) {
        for (m in mines) {
            val pulse = (sin(m.pulsePhase) + 1f) * 0.5f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = 0x55FF5722
            canvas.drawCircle(m.x, m.y, 55f, paint)

            paint.style = Paint.Style.FILL
            paint.color = 0xFF455A64.toInt()
            canvas.drawCircle(m.x, m.y, 15f, paint)

            paint.color = if (pulse > 0.5f) 0xFFFF1744.toInt() else 0xFF880E4F.toInt()
            canvas.drawCircle(m.x, m.y, 6.5f, paint)
        }
    }

    private fun drawShockwaves(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        for (s in shockwaves) {
            paint.color = s.color
            paint.alpha = s.alpha
            canvas.drawCircle(s.x, s.y, s.radius, paint)
        }
        paint.alpha = 255
    }

    private fun drawLightningArcs(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4.5f
        paint.color = 0xFF38BDF8.toInt()
        for (arc in lightningArcs) {
            val midX = (arc.x1 + arc.x2) / 2f + (Random.nextFloat() - 0.5f) * 24f
            val midY = (arc.y1 + arc.y2) / 2f + (Random.nextFloat() - 0.5f) * 24f
            canvas.drawLine(arc.x1, arc.y1, midX, midY, paint)
            canvas.drawLine(midX, midY, arc.x2, arc.y2, paint)
        }
    }

    private fun drawPlayer(canvas: Canvas) {
        if (location == GameLocation.DUNGEON_RUN) {
            val target = findNearestEnemy(player.x, player.y, 940f)
            if (target != null) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f
                paint.color = 0xFFFFC107.toInt()
                canvas.drawCircle(target.x, target.y, target.radius + 11f, paint)
            }
        }

        if (player.slashAnimTimer > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 16f
            paint.color = 0xAA4DD0E1.toInt()
            val r = player.currentWeapon.range
            val oval = RectF(player.x - r, player.y - r, player.x + r, player.y + r)
            val startDeg = Math.toDegrees(player.slashAngle.toDouble()).toFloat() - 65f
            canvas.drawArc(oval, startDeg, 130f, false, paint)
        }

        if (player.orbitalShields > 0) {
            val orbDist = player.radius + 30f
            for (s in 0 until player.orbitalShields) {
                val ang = player.orbitalAngle + s * (2f * PI.toFloat() / player.orbitalShields)
                val ox = player.x + cos(ang) * orbDist
                val oy = player.y + sin(ang) * orbDist
                paint.style = Paint.Style.FILL
                paint.color = 0xFF84CC16.toInt()
                canvas.drawCircle(ox, oy, 10f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.WHITE
                canvas.drawCircle(ox, oy, 10f, paint)
            }
        }

        if (player.invulnTimer > 0f && ((player.invulnTimer * 20).toInt() % 2 == 0)) return

        paint.style = Paint.Style.FILL
        paint.color = 0x66000000
        canvas.drawOval(RectF(player.x - 22f, player.y + 18f, player.x + 22f, player.y + 32f), paint)

        val frame = (player.walkAnimTimer.toInt()) % 2
        val facingLeft = cos(player.aimAngle) < 0f
        sprites.drawSprite(canvas, sprites.getHeroSprite(player.hero.id, frame), player.x, player.y, 64f, 64f, facingLeft)

        val wBmp = sprites.getWeaponSprite(player.currentWeapon.type)
        val isMelee = player.currentWeapon.type == WeaponType.MACHETE || player.currentWeapon.type == WeaponType.HYDRAULIC_HAMMER
        val wLen = if (isMelee) 58f else 52f
        sprites.drawWeapon(
            canvas,
            wBmp,
            player.x,
            player.y + 6f,
            player.aimAngle,
            wLen,
            if (isMelee) 30f else 26f
        )

        if (player.muzzleFlashTimer > 0f && !isMelee) {
            val mx = player.x + cos(player.aimAngle) * (wLen + 4f)
            val my = player.y + 6f + sin(player.aimAngle) * (wLen + 4f)
            paint.style = Paint.Style.FILL
            paint.color = 0xFFFFF59D.toInt()
            canvas.drawCircle(mx, my, 12f, paint)
        }
    }

    private fun drawEnemies(canvas: Canvas) {
        for (e in enemies) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000
            canvas.drawOval(
                RectF(e.x - e.radius * 0.9f, e.y + e.radius * 0.6f, e.x + e.radius * 0.9f, e.y + e.radius * 1.15f),
                paint
            )

            if (e.burnTimer > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3.5f
                paint.color = 0xCCFF5722.toInt()
                canvas.drawCircle(e.x, e.y, e.radius + 6f, paint)
            }

            if (e.chillTimer > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3.5f
                paint.color = 0xCC80DEEA.toInt()
                canvas.drawCircle(e.x, e.y, e.radius + 9f, paint)
            }

            val size = if (e.kind == EnemyKind.BOSS_REACTOR) 124f else if (e.kind == EnemyKind.BRUTE) 76f else 60f
            val facingLeft = player.x < e.x
            sprites.drawSprite(canvas, sprites.getEnemySprite(e.kind), e.x, e.y, size, size, facingLeft)

            if (e.hitFlash > 0f) {
                paint.style = Paint.Style.FILL
                paint.color = 0x88FFFFFF.toInt()
                canvas.drawCircle(e.x, e.y, e.radius, paint)
            }

            if (e.stunTimer > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = 0xFF38BDF8.toInt()
                canvas.drawCircle(e.x, e.y, e.radius + 4f, paint)
            }

            if (e.kind != EnemyKind.BOSS_REACTOR) {
                val barW = e.radius * 2f
                val barH = 5f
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
    }

    private fun drawBullets(canvas: Canvas) {
        for (b in bullets) {
            if (b.isSonicWave) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 6f
                paint.color = b.color
                canvas.drawCircle(b.x, b.y, b.radius, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = b.radius * 1.3f
                paint.color = b.color
                paint.alpha = 125
                canvas.drawLine(b.prevX, b.prevY, b.x, b.y, paint)
                paint.alpha = 255

                paint.style = Paint.Style.FILL
                canvas.drawCircle(b.x, b.y, b.radius, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(b.x, b.y, b.radius * 0.45f, paint)
            }
        }
    }

    private fun drawParticles(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (p in particles) {
            paint.color = p.color
            paint.alpha = ((p.life / p.maxLife) * 255).toInt().coerceIn(0, 255)
            canvas.drawRect(p.x - p.size / 2f, p.y - p.size / 2f, p.x + p.size / 2f, p.y + p.size / 2f, paint)
        }
        paint.alpha = 255
    }

    private fun drawFloatingTexts(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.textSize = 20f
        paint.textAlign = Paint.Align.CENTER
        for (ft in floatingTexts) {
            paint.color = ft.color
            canvas.drawText(ft.text, ft.x, ft.y, paint)
        }
    }

    private fun drawHUD(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xCC14110E.toInt()
        canvas.drawRoundRect(RectF(20f, 16f, 395f, 164f), 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0xFF57534E.toInt()
        canvas.drawRoundRect(RectF(20f, 16f, 395f, 164f), 14f, 14f, paint)

        paint.style = Paint.Style.FILL
        paint.color = 0xFF331111.toInt()
        canvas.drawRoundRect(RectF(36f, 30f, 375f, 54f), 7f, 7f, paint)
        paint.color = 0xFFEF5350.toInt()
        val hpRatio = (player.hp.toFloat() / player.maxHp).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 30f, 36f + 339f * hpRatio, 54f), 7f, 7f, paint)

        paint.color = 0xFF102538.toInt()
        canvas.drawRoundRect(RectF(36f, 62f, 375f, 84f), 7f, 7f, paint)
        paint.color = 0xFF42A5F5.toInt()
        val shRatio = (player.shield / player.maxShield).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 62f, 36f + 339f * shRatio, 84f), 7f, 7f, paint)

        paint.color = 0xFF0A2938.toInt()
        canvas.drawRoundRect(RectF(36f, 92f, 375f, 114f), 7f, 7f, paint)
        paint.color = 0xFF38BDF8.toInt()
        val enRatio = (player.energy / player.maxEnergy).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 92f, 36f + 339f * enRatio, 114f), 7f, 7f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 18f
        paint.color = Color.WHITE
        canvas.drawText("HP ${player.hp}/${player.maxHp}", 46f, 48f, paint)
        canvas.drawText("ESC ${player.shield.toInt()}/${player.maxShield.toInt()}", 46f, 79f, paint)
        canvas.drawText("ENERGIA ${player.energy.toInt()}/${player.maxEnergy.toInt()}", 46f, 109f, paint)

        val costTag = if (player.currentWeapon.energyCost == 0) "0 EN" else "${player.currentWeapon.energyCost} EN"
        paint.color = player.currentWeapon.color
        canvas.drawText("${player.currentWeapon.name} [$costTag]", 36f, 144f, paint)

        drawHudChip(canvas, pauseBtnRect, "PAUSA", Color.GRAY)
        drawHudChip(canvas, deckHudBtnRect, "PASSIVAS (${player.passiveDeck.size})", 0xFF38BDF8.toInt())

        if (location == GameLocation.SHELTER_BASE) {
            paint.textAlign = Paint.Align.RIGHT
            paint.textSize = 26f
            paint.color = 0xFFFFB300.toInt()
            canvas.drawText("SUCATA: ${metaSave.scrap}", screenW - 28f, 46f, paint)
            paint.textSize = 18f
            paint.color = Color.LTGRAY
            canvas.drawText("Recorde: Andar ${metaSave.bestFloor} • Abates: ${metaSave.totalKills}", screenW - 28f, 74f, paint)
        }

        var badgeX = 24f
        val badgeY = 178f
        for ((cardId, lv) in player.passiveDeck) {
            val card = PassiveCardCatalog.byId(cardId)
            val badgeRect = RectF(badgeX, badgeY, badgeX + 135f, badgeY + 32f)
            paint.style = Paint.Style.FILL
            paint.color = 0xCC161B22.toInt()
            canvas.drawRoundRect(badgeRect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = card.category.accentColor
            canvas.drawRoundRect(badgeRect, 6f, 6f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 13f
            paint.color = Color.WHITE
            val shortName = if (card.name.length > 13) card.name.take(12) + "." else card.name
            canvas.drawText("$shortName Nv.$lv", badgeX + 7f, badgeY + 21f, paint)
            badgeX += 142f
            if (badgeX > screenW * 0.62f) break
        }

        if (bannerTimer > 0f && !isGameOver && !isDrafting && !isPaused) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 31f
            paint.color = 0xFFFFCA28.toInt()
            canvas.drawText(bannerText, screenW / 2f, screenH * 0.24f, paint)
        }
    }

    private fun drawHudChip(canvas: Canvas, rect: RectF, label: String, borderColor: Int) {
        paint.style = Paint.Style.FILL
        paint.color = 0xCC14110E.toInt()
        canvas.drawRoundRect(rect, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = borderColor
        canvas.drawRoundRect(rect, 10f, 10f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 16f
        paint.color = Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + 6f, paint)
    }

    private fun drawMinimap(canvas: Canvas) {
        val boxW = 230f
        val boxH = 190f
        val boxLeft = screenW - boxW - 20f
        val boxTop = 16f

        paint.style = Paint.Style.FILL
        paint.color = 0xCC14110E.toInt()
        canvas.drawRoundRect(RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH), 12f, 12f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0xFF57534E.toInt()
        canvas.drawRoundRect(RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH), 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 17f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("ANDAR $floorNum", boxLeft + 12f, boxTop + 22f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.LTGRAY
        canvas.drawText("SUCATA: ${metaSave.scrap}", boxLeft + boxW - 12f, boxTop + 22f, paint)

        val mapCenterX = boxLeft + boxW / 2f
        val mapCenterY = boxTop + boxH / 2f + 12f
        val cellSize = 24f
        val cellStep = 32f

        val playerGridX = player.x / DungeonGenerator.ROOM_SPACING
        val playerGridY = player.y / DungeonGenerator.ROOM_SPACING

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = 0xFF78716C.toInt()
        for (cor in dungeon.corridors) {
            if (!cor.roomA.isDiscovered && !cor.roomB.isDiscovered) continue
            val ax = mapCenterX + (cor.roomA.gridX - playerGridX) * cellStep
            val ay = mapCenterY + (cor.roomA.gridY - playerGridY) * cellStep
            val bx = mapCenterX + (cor.roomB.gridX - playerGridX) * cellStep
            val by = mapCenterY + (cor.roomB.gridY - playerGridY) * cellStep
            if (ax in (boxLeft + 12f)..(boxLeft + boxW - 12f) && ay in (boxTop + 30f)..(boxTop + boxH - 12f)) {
                canvas.drawLine(ax, ay, bx, by, paint)
            }
        }

        for (room in dungeon.rooms) {
            val neighborDiscovered = dungeon.rooms.any {
                it.isDiscovered && abs(it.gridX - room.gridX) + abs(it.gridY - room.gridY) == 1 &&
                    ((it.gridX < room.gridX && Direction.EAST in it.doors) ||
                     (it.gridX > room.gridX && Direction.WEST in it.doors) ||
                     (it.gridY < room.gridY && Direction.SOUTH in it.doors) ||
                     (it.gridY > room.gridY && Direction.NORTH in it.doors))
            }
            if (!room.isDiscovered && !neighborDiscovered) continue

            val rx = mapCenterX + (room.gridX - playerGridX) * cellStep
            val ry = mapCenterY + (room.gridY - playerGridY) * cellStep
            if (rx < boxLeft + 16f || rx > boxLeft + boxW - 16f || ry < boxTop + 34f || ry > boxTop + boxH - 16f) continue

            val rRect = RectF(rx - cellSize / 2f, ry - cellSize / 2f, rx + cellSize / 2f, ry + cellSize / 2f)
            paint.style = Paint.Style.FILL
            paint.color = when {
                !room.isDiscovered -> 0xFF44403C.toInt()
                room.type == RoomType.START -> RoomType.START.mapColor
                room.type == RoomType.CHEST -> RoomType.CHEST.mapColor
                room.type == RoomType.TERMINAL -> RoomType.TERMINAL.mapColor
                room.type == RoomType.BOSS -> RoomType.BOSS.mapColor
                room.isCleared -> 0xFF78716C.toInt()
                else -> RoomType.COMBAT.mapColor
            }
            canvas.drawRoundRect(rRect, 4f, 4f, paint)

            if (room.rect.contains(player.x, player.y)) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f
                paint.color = Color.WHITE
                canvas.drawRoundRect(rRect, 4f, 4f, paint)
            }
        }
    }

    private fun drawBossBar(canvas: Canvas) {
        val boss = enemies.firstOrNull { it.kind == EnemyKind.BOSS_REACTOR } ?: return
        val barW = 460f
        val barH = 22f
        val left = (screenW - barW) / 2f
        val top = 26f

        paint.style = Paint.Style.FILL
        paint.color = 0xCC111111.toInt()
        canvas.drawRoundRect(RectF(left - 6f, top - 6f, left + barW + 6f, top + barH + 6f), 8f, 8f, paint)

        paint.color = 0xFFDC2626.toInt()
        val ratio = (boss.hp.toFloat() / boss.maxHp).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(left, top, left + barW * ratio, top + barH), 6f, 6f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 17f
        paint.color = Color.WHITE
        canvas.drawText("O DEVORADOR DAS CINZAS — ${boss.hp} / ${boss.maxHp}", screenW / 2f, top + 17f, paint)
    }

    private fun drawWorkbenchModal(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xE614110E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 36f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("OFICINA DO ACAMPAMENTO — SUCATA: ${metaSave.scrap}", screenW / 2f, screenH * 0.20f, paint)

        drawUpgradeCard(canvas, upgHpRect, "VIGOR (+1 HP)", metaSave.hpUpgradeLevel, 0xFFEF5350.toInt())
        drawUpgradeCard(canvas, upgShieldRect, "PROTEÇÃO (+1 ESCUDO)", metaSave.shieldUpgradeLevel, 0xFF42A5F5.toInt())
        drawUpgradeCard(canvas, upgEnergyRect, "FÔLEGO (+15 ENERGIA)", metaSave.energyUpgradeLevel, 0xFF38BDF8.toInt())

        drawMenuButton(canvas, closeWorkbenchRect, "FECHAR OFICINA", 0xFF44403C.toInt())
    }

    private fun drawUpgradeCard(canvas: Canvas, rect: RectF, title: String, level: Int, color: Int) {
        val isMax = level >= 5
        val cost = metaSave.getUpgradeCost(level)

        paint.style = Paint.Style.FILL
        paint.color = 0xFF1C1917.toInt()
        canvas.drawRoundRect(rect, 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = color
        canvas.drawRoundRect(rect, 14f, 14f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 19f
        paint.color = Color.WHITE
        canvas.drawText(title, rect.centerX(), rect.top + 42f, paint)

        paint.textSize = 18f
        paint.color = color
        canvas.drawText("Nível $level / 5", rect.centerX(), rect.top + 78f, paint)

        paint.textSize = 18f
        paint.color = if (isMax) 0xFFA3E635.toInt() else if (metaSave.scrap >= cost) 0xFFFFCA28.toInt() else Color.GRAY
        canvas.drawText(if (isMax) "MÁXIMO" else "Melhorar: $cost Sucata", rect.centerX(), rect.bottom - 24f, paint)
    }

    private fun drawDeckModal(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xE614110E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 34f
        paint.color = 0xFF38BDF8.toInt()
        canvas.drawText("DECK DE HABILIDADES PASSIVAS — ${player.hero.name}", screenW / 2f, 58f, paint)

        val entries = player.passiveDeck.entries.toList()
        val cols = 3
        val cardW = (screenW - 140f) / cols
        val cardH = 105f
        for (i in entries.indices) {
            val (id, lv) = entries[i]
            val card = PassiveCardCatalog.byId(id)
            val row = i / cols
            val col = i % cols
            val left = 40f + col * (cardW + 30f)
            val top = 96f + row * (cardH + 18f)
            if (top + cardH > screenH - 105f) break

            val r = RectF(left, top, left + cardW, top + cardH)
            paint.style = Paint.Style.FILL
            paint.color = 0xFF1C1917.toInt()
            canvas.drawRoundRect(r, 12f, 12f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = card.category.accentColor
            canvas.drawRoundRect(r, 12f, 12f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 18f
            paint.color = Color.WHITE
            canvas.drawText("${card.name} [Nv.$lv/${card.maxLevel}]", r.left + 14f, r.top + 32f, paint)

            paint.textSize = 14f
            paint.color = 0xFFCFD8DC.toInt()
            canvas.drawText(card.shortDesc, r.left + 14f, r.top + 64f, paint)
        }

        drawMenuButton(canvas, closeDeckModalRect, "FECHAR DECK", 0xFF44403C.toInt())
    }

    private fun drawPauseOverlay(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xDD14110E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 44f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("JOGO PAUSADO", screenW / 2f, screenH * 0.24f, paint)

        drawMenuButton(canvas, resumeBtnRect, "CONTINUAR", 0xFF65A30D.toInt())
        drawMenuButton(
            canvas,
            pauseSoundBtnRect,
            if (metaSave.soundEnabled) "EFEITOS SONOROS: LIGADO" else "EFEITOS SONOROS: DESLIGADO",
            0xFF44403C.toInt()
        )
        if (location == GameLocation.DUNGEON_RUN) {
            drawMenuButton(canvas, abandonBtnRect, "VOLTAR AO ACAMPAMENTO", 0xFFC2410C.toInt())
        }
    }

    private fun drawMenuButton(canvas: Canvas, rect: RectF, label: String, fillColor: Int) {
        paint.style = Paint.Style.FILL
        paint.color = fillColor
        canvas.drawRoundRect(rect, 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.WHITE
        canvas.drawRoundRect(rect, 14f, 14f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 21f
        paint.color = Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + 7f, paint)
    }

    private fun drawDraftOverlay(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xE614110E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 36f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("ESCOLHA 1 CARTA PASSIVA PARA O SEU DECK", screenW / 2f, screenH * 0.16f, paint)

        paint.textSize = 19f
        paint.color = Color.LTGRAY
        canvas.drawText("Habilidades passivas ficam ativas permanentemente durante toda a partida", screenW / 2f, screenH * 0.23f, paint)

        for (i in 0 until min(3, draftOptions.size)) {
            val card = draftOptions[i]
            val rect = draftOptionRects[i]
            val currentLv = player.passiveLevel(card.id)

            paint.style = Paint.Style.FILL
            paint.color = 0xFF1C1917.toInt()
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            paint.color = card.category.accentColor
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 16f
            paint.color = card.category.accentColor
            canvas.drawText(card.category.label, rect.left + 18f, rect.top + 32f, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = 0xFFA3E635.toInt()
            canvas.drawText("Nv.${currentLv + 1}/${card.maxLevel}", rect.right - 18f, rect.top + 32f, paint)

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 23f
            paint.color = Color.WHITE
            canvas.drawText(card.name, rect.centerX(), rect.top + 92f, paint)

            paint.textSize = 16f
            paint.color = 0xFFCFD8DC.toInt()
            canvas.drawText(card.shortDesc, rect.centerX(), rect.top + 144f, paint)

            paint.textSize = 17f
            paint.color = 0xFFFFCA28.toInt()
            canvas.drawText("[ TOQUE PARA EQUIPAR PASSIVA ]", rect.centerX(), rect.bottom - 22f, paint)
        }

        drawMenuButton(canvas, skipDraftRect, "Pular Carta (+1 HP & Escudo)", 0xFF292524.toInt())
    }

    private fun drawControls(canvas: Canvas) {
        if (isDrafting || isPaused || isWorkbenchOpen || isDeckModalOpen) return

        if (movePointerId != -1) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0x66FFFFFF
            canvas.drawCircle(joyBaseX, joyBaseY, joyMaxRadius, paint)

            paint.style = Paint.Style.FILL
            paint.color = 0x994DD0E1.toInt()
            canvas.drawCircle(joyKnobX, joyKnobY, 44f, paint)
        }

        val nearSpot = if (location == GameLocation.SHELTER_BASE) nearestBaseSpot else null
        paint.style = Paint.Style.FILL
        paint.color = if (nearSpot != null) 0xCC65A30D.toInt() else if (isFiring) 0xCCFF8F00.toInt() else 0x88EA580C.toInt()
        canvas.drawCircle(fireBtnX, fireBtnY, fireBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = if (nearSpot != null) 0xFFA3E635.toInt() else 0xFFFFCA28.toInt()
        canvas.drawCircle(fireBtnX, fireBtnY, fireBtnR, paint)

        val skillReady = player.skillCooldown <= 0f
        paint.style = Paint.Style.FILL
        paint.color = if (skillReady) 0xAA7C2D12.toInt() else 0x55292524.toInt()
        canvas.drawCircle(skillBtnX, skillBtnY, skillBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = if (skillReady) player.hero.accentColor else Color.GRAY
        canvas.drawCircle(skillBtnX, skillBtnY, skillBtnR, paint)

        val dashReady = player.dashCooldown <= 0f
        paint.style = Paint.Style.FILL
        paint.color = if (dashReady) 0x880284C7.toInt() else 0x5544403C.toInt()
        canvas.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = if (dashReady) 0xFF38BDF8.toInt() else Color.GRAY
        canvas.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)

        paint.style = Paint.Style.FILL
        paint.color = 0x8857534E.toInt()
        canvas.drawCircle(switchBtnX, switchBtnY, switchBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        canvas.drawCircle(switchBtnX, switchBtnY, switchBtnR, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.WHITE
        paint.textSize = if (nearSpot != null) 18f else 20f
        canvas.drawText(if (nearSpot != null) "USAR" else "ATACAR", fireBtnX, fireBtnY + 7f, paint)
        paint.textSize = 16f
        val skillText = if (skillReady) player.hero.skillName else "${player.skillCooldown.toInt() + 1}s"
        canvas.drawText(skillText, skillBtnX, skillBtnY + 6f, paint)
        paint.textSize = 17f
        canvas.drawText("DASH", dashBtnX, dashBtnY + 6f, paint)
        canvas.drawText("ARMA", switchBtnX, switchBtnY + 6f, paint)
    }

    private fun drawGameOver(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xDD000000.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.color = 0xFFEF5350.toInt()
        paint.textSize = 54f
        canvas.drawText("VOCÊ CAIU NA ZONA MORTA", screenW / 2f, screenH * 0.34f, paint)

        paint.color = Color.WHITE
        paint.textSize = 26f
        canvas.drawText(
            "Herói: ${player.hero.name}   •   Andar: $floorNum   •   Abates: $kills",
            screenW / 2f,
            screenH * 0.45f,
            paint
        )

        paint.color = 0xFFFFB300.toInt()
        paint.textSize = 25f
        canvas.drawText(
            "Sucata coletada: +$runScrapEarned  (Total no Acampamento: ${metaSave.scrap})",
            screenW / 2f,
            screenH * 0.53f,
            paint
        )

        drawMenuButton(canvas, backToHubRect, "VOLTAR AO ACAMPAMENTO", 0xFFC2410C.toInt())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)

        if (isWorkbenchOpen) {
            if (action == MotionEvent.ACTION_DOWN) {
                when {
                    upgHpRect.contains(x, y) && metaSave.hpUpgradeLevel < 5 -> {
                        val cost = metaSave.getUpgradeCost(metaSave.hpUpgradeLevel)
                        if (metaSave.scrap >= cost) {
                            metaSave.scrap -= cost
                            metaSave.hpUpgradeLevel++
                            SoundEngine.play(SfxType.PICKUP)
                            player = buildPlayerFromHero(player.hero, player.x, player.y)
                        }
                    }
                    upgShieldRect.contains(x, y) && metaSave.shieldUpgradeLevel < 5 -> {
                        val cost = metaSave.getUpgradeCost(metaSave.shieldUpgradeLevel)
                        if (metaSave.scrap >= cost) {
                            metaSave.scrap -= cost
                            metaSave.shieldUpgradeLevel++
                            SoundEngine.play(SfxType.PICKUP)
                            player = buildPlayerFromHero(player.hero, player.x, player.y)
                        }
                    }
                    upgEnergyRect.contains(x, y) && metaSave.energyUpgradeLevel < 5 -> {
                        val cost = metaSave.getUpgradeCost(metaSave.energyUpgradeLevel)
                        if (metaSave.scrap >= cost) {
                            metaSave.scrap -= cost
                            metaSave.energyUpgradeLevel++
                            SoundEngine.play(SfxType.PICKUP)
                            player = buildPlayerFromHero(player.hero, player.x, player.y)
                        }
                    }
                    closeWorkbenchRect.contains(x, y) -> isWorkbenchOpen = false
                }
            }
            return true
        }

        if (isDeckModalOpen) {
            if (action == MotionEvent.ACTION_DOWN && closeDeckModalRect.contains(x, y)) {
                isDeckModalOpen = false
            }
            return true
        }

        if (isPaused) {
            if (action == MotionEvent.ACTION_DOWN) {
                when {
                    resumeBtnRect.contains(x, y) -> isPaused = false
                    pauseSoundBtnRect.contains(x, y) -> {
                        metaSave.soundEnabled = !metaSave.soundEnabled
                        if (metaSave.soundEnabled) SoundEngine.play(SfxType.CARD_PLAY)
                    }
                    abandonBtnRect.contains(x, y) && location == GameLocation.DUNGEON_RUN -> {
                        isPaused = false
                        metaSave.bestFloor = floorNum
                        enterShelterBase()
                    }
                }
            }
            return true
        }

        if (isGameOver) {
            if (action == MotionEvent.ACTION_DOWN && backToHubRect.contains(x, y)) {
                enterShelterBase()
            }
            return true
        }

        if (isDrafting) {
            if (action == MotionEvent.ACTION_DOWN) {
                for (i in draftOptionRects.indices) {
                    if (draftOptionRects[i].contains(x, y) && i < draftOptions.size) {
                        finishPassiveDraft(draftOptions[i])
                        return true
                    }
                }
                if (skipDraftRect.contains(x, y)) {
                    finishPassiveDraft(null)
                    return true
                }
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pauseBtnRect.contains(x, y)) {
                    isPaused = true
                    isFiring = false
                    firePointerId = -1
                    movePointerId = -1
                    inputDirX = 0f
                    inputDirY = 0f
                    return true
                }

                if (deckHudBtnRect.contains(x, y)) {
                    isDeckModalOpen = true
                    isFiring = false
                    firePointerId = -1
                    movePointerId = -1
                    inputDirX = 0f
                    inputDirY = 0f
                    return true
                }

                if (x < screenW * 0.45f && movePointerId == -1) {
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
                            val spot = if (location == GameLocation.SHELTER_BASE) nearestBaseSpot else null
                            if (spot != null) {
                                interactWithBaseSpot(spot)
                            } else {
                                isFiring = true
                                firePointerId = pointerId
                            }
                        }
                        hypot(x - skillBtnX, y - skillBtnY) <= skillBtnR * 1.3f -> {
                            triggerHeroSkill()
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
