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

enum class GameScreenState {
    SHELTER_HUB,
    IN_RUN
}

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private var gameThread: Thread? = null
    @Volatile private var isRunning = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val metaSave = MetaSaveManager(context)

    private var screenState = GameScreenState.SHELTER_HUB
    private var screenW = 1280f
    private var screenH = 720f

    // Áreas clicáveis do Hub (O Abrigo)
    private val heroCardRects = mutableListOf<RectF>()
    private val upgradeHpRect = RectF()
    private val upgradeShieldRect = RectF()
    private val upgradeEnergyRect = RectF()
    private val enterZoneBtnRect = RectF()
    private val hubSoundBtnRect = RectF()

    // Pausa durante a partida
    private var isPaused = false
    private val pauseBtnRect = RectF()
    private val resumeBtnRect = RectF()
    private val pauseSoundBtnRect = RectF()
    private val abandonBtnRect = RectF()

    // Câmera & Shake
    private var camX = 0f
    private var camY = 0f
    private var shakeTimer = 0f
    private var shakeIntensity = 0f

    // Estado da Run
    private lateinit var player: Player
    private lateinit var dungeon: DungeonFloor
    private var activeCombatRoom: DungeonRoom? = null

    private val enemies = mutableListOf<Enemy>()
    private val bullets = mutableListOf<Bullet>()
    private val mines = mutableListOf<ProximityMine>()
    private val turrets = mutableListOf<AutoTurret>()
    private val stasisFields = mutableListOf<StasisField>()
    private val shockwaves = mutableListOf<ShockwaveRing>()
    private val lightningArcs = mutableListOf<LightningArc>()
    private val chests = mutableListOf<WeaponChest>()
    private val terminals = mutableListOf<DataTerminal>()
    private var floorPortal: FloorPortal? = null

    private val particles = mutableListOf<Particle>()
    private val floatingTexts = mutableListOf<FloatingText>()

    // Sistema de Deck em Tempo Real
    private val fullDeck = mutableListOf<DeckCard>()
    private val drawPile = mutableListOf<DeckCard>()
    private val discardPile = mutableListOf<DeckCard>()
    private val handCards = mutableListOf<DeckCard>()
    private val handCardRects = mutableListOf<RectF>()

    // Draft nos Terminais
    private var isDrafting = false
    private var draftOptions: List<DeckCard> = emptyList()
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
    }

    private fun startNewRun() {
        val heroSpec = HeroCatalog.byId(metaSave.selectedHeroId)
        val bonusHp = metaSave.hpUpgradeLevel
        val bonusShield = metaSave.shieldUpgradeLevel.toFloat()
        val bonusEnergy = metaSave.energyUpgradeLevel * 15f

        val totalHp = heroSpec.baseHp + bonusHp
        val totalShield = heroSpec.baseShield + bonusShield
        val totalEnergy = heroSpec.baseEnergy + bonusEnergy

        player = Player(
            x = 0f,
            y = 0f,
            hero = heroSpec,
            hp = totalHp,
            maxHp = totalHp,
            shield = totalShield,
            maxShield = totalShield,
            energy = totalEnergy * 0.75f,
            maxEnergy = totalEnergy,
            weapons = heroSpec.starterWeapons.toMutableList()
        )

        fullDeck.clear()
        fullDeck.addAll(CardCatalog.createStarterDeck(heroSpec.id))
        drawPile.clear()
        discardPile.clear()
        handCards.clear()
        drawPile.addAll(fullDeck.shuffled())
        refillHand()

        floorNum = 1
        kills = 0
        runScrapEarned = 0
        isGameOver = false
        isDrafting = false
        isPaused = false
        movePointerId = -1
        inputDirX = 0f
        inputDirY = 0f
        isFiring = false
        firePointerId = -1

        updateUILayoutRects()
        loadFloor(floorNum)
        screenState = GameScreenState.IN_RUN
    }

    private fun loadFloor(level: Int) {
        enemies.clear()
        bullets.clear()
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

    private fun showBanner(text: String, duration: Float = 2.1f) {
        bannerText = text
        bannerTimer = duration
    }

    private fun refillHand() {
        val targetHand = if (::player.isInitialized) player.hero.handSize else 3
        while (handCards.size < targetHand) {
            if (drawPile.isEmpty()) {
                if (discardPile.isEmpty()) break
                drawPile.addAll(discardPile.shuffled())
                discardPile.clear()
            }
            handCards.add(drawPile.removeAt(0))
        }
    }

    private fun playHandCard(index: Int) {
        if (index !in handCards.indices) return
        val card = handCards[index]
        if (player.energy < card.cost) {
            floatingTexts.add(FloatingText(player.x, player.y - 45f, "SEM ENERGIA!", 0xFFFF5252.toInt()))
            return
        }

        player.energy -= card.cost
        handCards.removeAt(index)
        discardPile.add(card)
        refillHand()
        SoundEngine.play(SfxType.CARD_PLAY)

        if (player.hero.id == HeroId.TECHNOPATH && player.shield < player.maxShield) {
            player.shield = min(player.maxShield, player.shield + 1f)
        }

        applyCardEffect(card)
    }

    private fun applyCardEffect(card: DeckCard) {
        floatingTexts.add(FloatingText(player.x, player.y - 48f, card.name.uppercase(), card.category.accentColor))
        spawnParticles(player.x, player.y, 14, card.category.accentColor, 230f)

        when (card.id) {
            CardEffectId.INCENDIARY_ROUNDS -> player.incendiaryCharges += 12
            CardEffectId.CRYO_ROUNDS -> player.cryoCharges += 10
            CardEffectId.SHRAPNEL_SHOT -> player.shrapnelCharges += 8
            CardEffectId.TRIPLE_BARREL -> player.tripleShotCharges += 7
            CardEffectId.PIERCING_CORE -> player.piercingCharges += 10
            CardEffectId.BERSERK_FURY -> {
                player.berserkTimer = max(player.berserkTimer, 5.5f)
                shockwaves.add(ShockwaveRing(player.x, player.y, 20f, 150f, 0xFFFF5252.toInt()))
            }
            CardEffectId.SONIC_SLASH -> player.sonicSlashCharges += 5
            CardEffectId.OVERCLOCK -> {
                player.overclockTimer = max(player.overclockTimer, 5.0f)
                shockwaves.add(ShockwaveRing(player.x, player.y, 20f, 140f, 0xFFAB47BC.toInt()))
            }
            CardEffectId.EMP_PULSE -> {
                val empRadius = 340f
                shockwaves.add(ShockwaveRing(player.x, player.y, 25f, empRadius, 0xFF29B6F6.toInt()))
                triggerShake(0.16f, 12f)
                SoundEngine.play(SfxType.EXPLOSION)

                val bIter = bullets.iterator()
                while (bIter.hasNext()) {
                    val b = bIter.next()
                    if (!b.fromPlayer && hypot(b.x - player.x, b.y - player.y) <= empRadius) {
                        spawnParticles(b.x, b.y, 5, 0xFF29B6F6.toInt(), 180f)
                        bIter.remove()
                    }
                }
                val eIter = enemies.iterator()
                while (eIter.hasNext()) {
                    val e = eIter.next()
                    if (hypot(e.x - player.x, e.y - player.y) <= empRadius) {
                        e.stunTimer = max(e.stunTimer, 2.5f)
                        damageEnemy(e, 15, eIter, 0xFF29B6F6.toInt())
                    }
                }
            }
            CardEffectId.SCRAP_BARRIER -> {
                player.shield = min(player.maxShield, player.shield + 2f)
                player.orbitalShields = min(4, player.orbitalShields + 2)
                shockwaves.add(ShockwaveRing(player.x, player.y, 20f, 120f, 0xFF66BB6A.toInt()))
            }
            CardEffectId.MIRROR_SHIELD -> {
                player.mirrorShieldTimer = max(player.mirrorShieldTimer, 4.5f)
                shockwaves.add(ShockwaveRing(player.x, player.y, 24f, 130f, 0xFF00E5FF.toInt()))
            }
            CardEffectId.PROXIMITY_MINE -> mines.add(ProximityMine(player.x, player.y))
            CardEffectId.BLOOD_SIPHON -> player.siphonTimer = max(player.siphonTimer, 6.0f)
            CardEffectId.SCRAP_MAGNET -> player.scrapMagnetTimer = max(player.scrapMagnetTimer, 8.0f)
            CardEffectId.QUICK_CYCLE -> {
                discardPile.addAll(handCards)
                handCards.clear()
                refillHand()
                player.dashCooldown = 0f
                player.energy = min(player.maxEnergy, player.energy + 10f)
            }
            CardEffectId.ENERGY_SIPHON -> {
                val sacrificed = min(player.shield, 2f)
                player.shield -= sacrificed
                player.energy = min(player.maxEnergy, player.energy + 45f)
                shockwaves.add(ShockwaveRing(player.x, player.y, 18f, 110f, 0xFFFFB300.toInt()))
            }
            CardEffectId.BULLET_NOVA -> {
                SoundEngine.play(SfxType.SHOOT_SHOTGUN)
                val count = 18
                for (i in 0 until count) {
                    val ang = i * (2f * PI.toFloat() / count)
                    bullets.add(
                        Bullet(
                            x = player.x + cos(ang) * 32f,
                            y = player.y + sin(ang) * 32f,
                            vx = cos(ang) * 980f,
                            vy = sin(ang) * 980f,
                            radius = 8f,
                            damage = 22,
                            fromPlayer = true,
                            color = 0xFFFFCA28.toInt(),
                            life = 1.1f
                        )
                    )
                }
            }
            CardEffectId.UNSTABLE_NOVA -> {
                val novaRadius = 380f
                shockwaves.add(ShockwaveRing(player.x, player.y, 30f, novaRadius, 0xFFFF7043.toInt()))
                triggerShake(0.24f, 16f)
                SoundEngine.play(SfxType.EXPLOSION)
                val eIter = enemies.iterator()
                while (eIter.hasNext()) {
                    val e = eIter.next()
                    if (hypot(e.x - player.x, e.y - player.y) <= novaRadius) {
                        val pushAngle = atan2(e.y - player.y, e.x - player.x)
                        e.x += cos(pushAngle) * 65f
                        e.y += sin(pushAngle) * 65f
                        damageEnemy(e, 42, eIter, 0xFFFF7043.toInt())
                    }
                }
            }
        }
    }

    private fun triggerHeroSkill() {
        if (player.skillCooldown > 0f) return
        player.skillCooldown = player.hero.skillCooldown
        floatingTexts.add(FloatingText(player.x, player.y - 54f, "${player.hero.skillName}!", player.hero.visorColor))

        when (player.hero.id) {
            HeroId.SCAVENGER -> {
                SoundEngine.play(SfxType.PICKUP)
                turrets.add(AutoTurret(player.x, player.y, life = 8.0f))
                shockwaves.add(ShockwaveRing(player.x, player.y, 16f, 110f, 0xFF26A69A.toInt()))
                spawnParticles(player.x, player.y, 14, 0xFF26A69A.toInt(), 200f)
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
                shockwaves.add(ShockwaveRing(player.x, player.y, 25f, 285f, 0xFF00E5FF.toInt()))
                spawnParticles(player.x, player.y, 20, 0xFF00E5FF.toInt(), 240f)
            }
        }
    }

    private fun checkRoomTriggers() {
        for (room in dungeon.rooms) {
            if (!room.isDiscovered && room.rect.contains(player.x, player.y)) {
                room.isDiscovered = true
                if (room.type == RoomType.CHEST) showBanner("SALA DE ARSENAL ENCONTRADA")
                if (room.type == RoomType.TERMINAL) showBanner("TERMINAL DE DADOS ENCONTRADO")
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
                        showBanner("ALERTA: REATOR COLOSSAL DETECTADO!")
                        spawnBossInRoom(room)
                    } else {
                        showBanner("PORTAS TRANCADAS — ELIMINE OS MUTANTES!")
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
                    enemies.add(Enemy(sx, sy, EnemyKind.BRUTE, 33f, hp, hp, 138f, 2.0f))
                }
                roll < 0.56f -> {
                    val hp = 36 + floorNum * 10
                    enemies.add(Enemy(sx, sy, EnemyKind.GUNNER, 25f, hp, hp, 162f, 1.2f + Random.nextFloat()))
                }
                else -> {
                    val hp = 28 + floorNum * 8
                    enemies.add(Enemy(sx, sy, EnemyKind.CRAWLER, 23f, hp, hp, 245f + min(floorNum * 12f, 95f), 0f))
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
                radius = 56f,
                hp = bossHp,
                maxHp = bossHp,
                speed = 115f,
                shootTimer = 1.6f,
                specialTimer = 4.2f
            )
        )
        shockwaves.add(ShockwaveRing(room.centerX, room.centerY - 140f, 30f, 280f, 0xFFAB47BC.toInt()))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        resume()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        screenW = width.toFloat()
        screenH = height.toFloat()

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
        // Hub (O Abrigo)
        heroCardRects.clear()
        val hW = (screenW - 140f) / 3f
        val hH = screenH * 0.44f
        val hTop = screenH * 0.17f
        for (i in 0 until 3) {
            val l = 40f + i * (hW + 30f)
            heroCardRects.add(RectF(l, hTop, l + hW, hTop + hH))
        }

        val upgTop = hTop + hH + 22f
        val upgH = 74f
        val upgW = (screenW - 140f) / 3f
        upgradeHpRect.set(40f, upgTop, 40f + upgW, upgTop + upgH)
        upgradeShieldRect.set(70f + upgW, upgTop, 70f + upgW * 2f, upgTop + upgH)
        upgradeEnergyRect.set(100f + upgW * 2f, upgTop, 100f + upgW * 3f, upgTop + upgH)

        enterZoneBtnRect.set(screenW / 2f - 230f, screenH - 92f, screenW / 2f + 230f, screenH - 22f)
        hubSoundBtnRect.set(screenW - 410f, 22f, screenW - 270f, 68f)

        // Botão Pausa em partida
        pauseBtnRect.set(420f, 18f, 515f, 66f)
        resumeBtnRect.set(screenW / 2f - 210f, screenH * 0.44f, screenW / 2f + 210f, screenH * 0.44f + 66f)
        pauseSoundBtnRect.set(screenW / 2f - 210f, screenH * 0.57f, screenW / 2f + 210f, screenH * 0.57f + 66f)
        abandonBtnRect.set(screenW / 2f - 210f, screenH * 0.70f, screenW / 2f + 210f, screenH * 0.70f + 66f)

        // Mão de cartas
        handCardRects.clear()
        val slots = if (::player.isInitialized) player.hero.handSize else 3
        val cardW = if (slots == 4) 142f else 166f
        val cardH = 92f
        val gap = 10f
        val totalW = cardW * slots + gap * (slots - 1)
        val startX = (screenW - totalW) / 2f - 55f
        val topY = screenH - cardH - 16f
        for (i in 0 until slots) {
            val left = startX + i * (cardW + gap)
            handCardRects.add(RectF(left, topY, left + cardW, topY + cardH))
        }

        // Draft
        draftOptionRects.clear()
        val dW = 280f
        val dH = 230f
        val dGap = 28f
        val dTotal = dW * 3 + dGap * 2
        val dStartX = (screenW - dTotal) / 2f
        val dTop = screenH * 0.32f
        for (i in 0 until 3) {
            val l = dStartX + i * (dW + dGap)
            draftOptionRects.add(RectF(l, dTop, l + dW, dTop + dH))
        }
        skipDraftRect.set(screenW / 2f - 190f, dTop + dH + 28f, screenW / 2f + 190f, dTop + dH + 84f)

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
        if (screenState == GameScreenState.SHELTER_HUB || isPaused) return

        if (shakeTimer > 0f) shakeTimer = max(0f, shakeTimer - dt)
        if (bannerTimer > 0f) bannerTimer = max(0f, bannerTimer - dt)

        updateParticles(dt)
        updateFloatingTexts(dt)
        updateShockwaves(dt)
        updateLightningArcs(dt)

        if (isGameOver || isDrafting) return

        updatePlayer(dt)
        checkRoomTriggers()
        updateInteractables(dt)
        updateTurrets(dt)
        updateStasisFields(dt)
        updateMines(dt)
        updateEnemies(dt)
        updateBullets(dt)

        camX += (player.x - camX) * min(1f, dt * 8.5f)
        camY += (player.y - camY) * min(1f, dt * 8.5f)

        val combatRoom = activeCombatRoom
        if (combatRoom != null && enemies.isEmpty()) {
            combatRoom.isLocked = false
            combatRoom.isCleared = true
            activeCombatRoom = null
            player.shield = min(player.maxShield, player.shield + 1.5f)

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

    private fun updateTurrets(dt: Float) {
        val iter = turrets.iterator()
        while (iter.hasNext()) {
            val t = iter.next()
            t.life -= dt
            if (t.life <= 0f) {
                spawnParticles(t.x, t.y, 10, 0xFF26A69A.toInt(), 160f)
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
                    bullets.add(
                        Bullet(
                            x = t.x + cos(t.aimAngle) * 24f,
                            y = t.y + sin(t.aimAngle) * 24f,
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
                SoundEngine.play(SfxType.CARD_PLAY)
                isFiring = false
                firePointerId = -1
                draftOptions = CardCatalog.rollDraftOptions(3)
                isDrafting = true
            }
        }

        val portal = floorPortal
        if (portal != null) {
            portal.pulsePhase += dt * 5f
            if (hypot(player.x - portal.x, player.y - portal.y) < player.radius + 42f) {
                SoundEngine.play(SfxType.PICKUP)
                floorNum++
                metaSave.bestFloor = floorNum
                player.hp = min(player.maxHp, player.hp + 1)
                player.shield = player.maxShield
                loadFloor(floorNum)
            }
        }
    }

    private fun finishDraftWithCard(selected: DeckCard?) {
        SoundEngine.play(SfxType.CARD_PLAY)
        if (selected != null) {
            fullDeck.add(selected)
            discardPile.add(selected)
            refillHand()
            floatingTexts.add(FloatingText(player.x, player.y - 50f, "+1 ${selected.name}", selected.category.accentColor))
        } else {
            player.hp = min(player.maxHp, player.hp + 1)
            player.shield = player.maxShield
            floatingTexts.add(FloatingText(player.x, player.y - 50f, "+1 HP & ESCUDO CHEIO", 0xFF66BB6A.toInt()))
        }
        isDrafting = false
    }

    private fun updatePlayer(dt: Float) {
        if (player.invulnTimer > 0f) player.invulnTimer = max(0f, player.invulnTimer - dt)
        if (player.dashCooldown > 0f) player.dashCooldown = max(0f, player.dashCooldown - dt)
        if (player.skillCooldown > 0f) player.skillCooldown = max(0f, player.skillCooldown - dt)
        if (player.attackCooldown > 0f) player.attackCooldown = max(0f, player.attackCooldown - dt)
        if (player.slashAnimTimer > 0f) player.slashAnimTimer = max(0f, player.slashAnimTimer - dt)
        if (player.overclockTimer > 0f) player.overclockTimer = max(0f, player.overclockTimer - dt)
        if (player.berserkTimer > 0f) player.berserkTimer = max(0f, player.berserkTimer - dt)
        if (player.mirrorShieldTimer > 0f) player.mirrorShieldTimer = max(0f, player.mirrorShieldTimer - dt)
        if (player.scrapMagnetTimer > 0f) player.scrapMagnetTimer = max(0f, player.scrapMagnetTimer - dt)
        if (player.siphonTimer > 0f) player.siphonTimer = max(0f, player.siphonTimer - dt)

        player.energy = min(player.maxEnergy, player.energy + 7.5f * dt)

        if (player.orbitalShields > 0) {
            player.orbitalAngle += 3.6f * dt
        }

        if (player.shieldRegenDelay > 0f) {
            player.shieldRegenDelay = max(0f, player.shieldRegenDelay - dt)
        } else if (player.shield < player.maxShield) {
            player.shield = min(player.maxShield, player.shield + 1.4f * dt)
        }

        val speedMult = if (player.overclockTimer > 0f) 1.28f else 1.0f

        if (player.dashTimer > 0f) {
            player.dashTimer = max(0f, player.dashTimer - dt)
            val dashSpeed = 980f
            player.x += player.dashDirX * dashSpeed * dt
            player.y += player.dashDirY * dashSpeed * dt
            spawnParticles(player.x, player.y, 1, player.hero.visorColor, 90f)
        } else {
            val moveSpeed = 365f * speedMult
            player.x += inputDirX * moveSpeed * dt
            player.y += inputDirY * moveSpeed * dt
        }

        val resolved = constrainEntityToDungeon(player.x, player.y, player.radius)
        player.x = resolved.first
        player.y = resolved.second

        val target = findNearestEnemy(player.x, player.y, 940f)
        if (target != null) {
            player.aimAngle = atan2(target.y - player.y, target.x - player.x)
        } else if (hypot(inputDirX, inputDirY) > 0.1f) {
            player.aimAngle = atan2(inputDirY, inputDirX)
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
        val fireRateMult = if (player.overclockTimer > 0f) 0.56f else 1.0f
        player.attackCooldown = weapon.cooldown * fireRateMult

        val useIncendiary = player.incendiaryCharges > 0 || weapon.type == WeaponType.FLAMETHROWER
        val useCryo = player.cryoCharges > 0
        val useShrapnel = player.shrapnelCharges > 0
        val useTriple = player.tripleShotCharges > 0
        val usePiercing = player.piercingCharges > 0

        if (player.incendiaryCharges > 0) player.incendiaryCharges--
        if (useCryo) player.cryoCharges--
        if (useShrapnel) player.shrapnelCharges--
        if (useTriple) player.tripleShotCharges--
        if (usePiercing) player.piercingCharges--

        val bulletColor = when {
            useCryo -> 0xFF80DEEA.toInt()
            player.incendiaryCharges > 0 -> 0xFFFF5722.toInt()
            useShrapnel -> 0xFFFFCA28.toInt()
            usePiercing -> 0xFF00E5FF.toInt()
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

                val angles = if (useTriple) {
                    listOf(player.aimAngle - 0.18f, player.aimAngle, player.aimAngle + 0.18f)
                } else {
                    val jitter = if (weapon.type == WeaponType.DRUM_SMG) (Random.nextFloat() - 0.5f) * 0.14f else 0f
                    listOf(player.aimAngle + jitter)
                }
                val basePierce = when (weapon.type) {
                    WeaponType.RAILGUN -> 6
                    WeaponType.PLASMA_RIFLE -> 2
                    else -> 0
                } + (if (usePiercing) 3 else 0)

                val bRadius = when (weapon.type) {
                    WeaponType.RAILGUN -> 14f
                    WeaponType.PLASMA_RIFLE -> 12f
                    else -> 8f
                }

                for (ang in angles) {
                    val muzzleDist = player.radius + 16f
                    val bx = player.x + cos(ang) * muzzleDist
                    val by = player.y + sin(ang) * muzzleDist
                    bullets.add(
                        Bullet(
                            x = bx, y = by,
                            vx = cos(ang) * weapon.bulletSpeed,
                            vy = sin(ang) * weapon.bulletSpeed,
                            radius = bRadius,
                            damage = weapon.damage,
                            fromPlayer = true,
                            color = bulletColor,
                            isIncendiary = useIncendiary,
                            isCryo = useCryo,
                            isShrapnel = useShrapnel,
                            isArcChain = (weapon.type == WeaponType.ARC_CANNON),
                            pierceRemaining = basePierce
                        )
                    )
                }
                spawnParticles(
                    player.x + cos(player.aimAngle) * (player.radius + 16f),
                    player.y + sin(player.aimAngle) * (player.radius + 16f),
                    if (weapon.type == WeaponType.RAILGUN) 10 else 4,
                    bulletColor,
                    180f
                )
                triggerShake(if (weapon.type == WeaponType.RAILGUN) 0.14f else 0.05f, if (weapon.type == WeaponType.RAILGUN) 11f else 5f)
            }

            WeaponType.SHOTGUN, WeaponType.FLAMETHROWER -> {
                val isFlame = weapon.type == WeaponType.FLAMETHROWER
                SoundEngine.play(if (isFlame) SfxType.MELEE_SLASH else SfxType.SHOOT_SHOTGUN)
                val pellets = if (isFlame) (if (useTriple) 4 else 2) else (if (useTriple) 8 else 5)
                val spread = if (isFlame) 0.32f else 0.42f
                val basePierce = (if (isFlame) 2 else 0) + (if (usePiercing) 2 else 0)
                val lifeTime = if (isFlame) 0.45f else 0.55f

                for (i in 0 until pellets) {
                    val offset = -spread / 2f + (spread * i / max(1, pellets - 1)) + (Random.nextFloat() - 0.5f) * 0.08f
                    val ang = player.aimAngle + offset
                    val bx = player.x + cos(ang) * (player.radius + 16f)
                    val by = player.y + sin(ang) * (player.radius + 16f)
                    bullets.add(
                        Bullet(
                            x = bx, y = by,
                            vx = cos(ang) * weapon.bulletSpeed * (0.9f + Random.nextFloat() * 0.2f),
                            vy = sin(ang) * weapon.bulletSpeed * (0.9f + Random.nextFloat() * 0.2f),
                            radius = if (isFlame) 11f else 7f,
                            damage = weapon.damage,
                            fromPlayer = true,
                            color = bulletColor,
                            life = lifeTime,
                            isIncendiary = useIncendiary,
                            isCryo = useCryo,
                            isShrapnel = useShrapnel,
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

                if (player.sonicSlashCharges > 0) {
                    player.sonicSlashCharges--
                    bullets.add(
                        Bullet(
                            x = player.x + cos(player.aimAngle) * 40f,
                            y = player.y + sin(player.aimAngle) * 40f,
                            vx = cos(player.aimAngle) * 950f,
                            vy = sin(player.aimAngle) * 950f,
                            radius = 22f,
                            damage = weapon.damage,
                            fromPlayer = true,
                            color = 0xFF29B6F6.toInt(),
                            life = 0.85f,
                            isIncendiary = useIncendiary,
                            isCryo = useCryo,
                            pierceRemaining = 4,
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
                            floatingTexts.add(FloatingText(b.x, b.y - 12f, "BLOQUEADO!", 0xFF4DD0E1.toInt()))
                            player.energy = min(player.maxEnergy, player.energy + 4f)
                            bulletIter.remove()
                        }
                    }
                }
                if (deflectedAny) SoundEngine.play(SfxType.DEFLECT)

                val enemyIter = enemies.iterator()
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    val dist = hypot(e.x - player.x, e.y - player.y)
                    val angleDiff = normalizeAngle(atan2(e.y - player.y, e.x - player.x) - player.aimAngle)
                    if (dist <= weapon.range + e.radius && abs(angleDiff) <= 1.3f) {
                        if (useIncendiary) e.burnTimer = 3.5f
                        if (useCryo) e.chillTimer = 3.5f
                        if (isHammer && e.kind != EnemyKind.BOSS_REACTOR) e.stunTimer = max(e.stunTimer, 1.1f)
                        damageEnemy(e, weapon.damage, enemyIter)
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
        spawnParticles(player.x, player.y, 10, player.hero.visorColor, 220f)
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
                        damageEnemy(e, 50, eIter, 0xFFFF5722.toInt())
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
                    spawnParticles(e.x, e.y - 10f, 3, 0xFFFF5722.toInt(), 90f)
                    damageEnemy(e, 6, iter, 0xFFFF7043.toInt())
                    if (e.hp <= 0) continue
                }
            }

            if (e.stunTimer > 0f) {
                e.stunTimer = max(0f, e.stunTimer - dt)
                continue
            }

            val chillScale = if (e.chillTimer > 0f) 0.52f else 1.0f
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
                EnemyKind.BRUTE -> {
                    e.x += dirX * e.speed * chillScale * dt
                    e.y += dirY * e.speed * chillScale * dt
                    e.shootTimer -= dt * chillScale
                    if (e.shootTimer <= 0f) {
                        e.shootTimer = 2.5f
                        val baseAim = atan2(dy, dx)
                        for (spread in listOf(-0.26f, 0f, 0.26f)) {
                            val a = baseAim + spread
                            bullets.add(
                                Bullet(
                                    x = e.x + cos(a) * (e.radius + 12f),
                                    y = e.y + sin(a) * (e.radius + 12f),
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
                        spawnParticles(e.x, e.y, 2, 0xFFAB47BC.toInt(), 140f)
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
                            bullets.add(
                                Bullet(
                                    x = e.x + cos(ang) * (e.radius + 12f),
                                    y = e.y + sin(ang) * (e.radius + 12f),
                                    vx = cos(ang) * 390f,
                                    vy = sin(ang) * 390f,
                                    radius = 12f,
                                    damage = 1,
                                    fromPlayer = false,
                                    color = 0xFFE040FB.toInt(),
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
        val iter = bullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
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
                        damageEnemy(e, b.damage, enemyIter)
                        spawnParticles(b.x, b.y, 6, b.color, 200f)

                        if (b.isArcChain) {
                            var chainTarget: Enemy? = null
                            var bestChainDist = 260f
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
                                spawnParticles(chainTarget.x, chainTarget.y, 8, 0xFF00E5FF.toInt(), 210f)
                                val arcDmg = max(8, (b.damage * 0.7f).toInt())
                                chainTarget.hp -= arcDmg
                                chainTarget.hitFlash = 0.1f
                                floatingTexts.add(
                                    FloatingText(chainTarget.x, chainTarget.y - chainTarget.radius, "-$arcDmg", 0xFF00E5FF.toInt())
                                )
                            }
                        }

                        if (b.isShrapnel) {
                            val baseAng = atan2(b.vy, b.vx)
                            for (fragOff in listOf(-0.55f, 0f, 0.55f)) {
                                val fa = baseAng + fragOff + PI.toFloat() * 0.12f
                                newlySpawned.add(
                                    Bullet(
                                        x = b.x, y = b.y,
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
                // Carta Escudo Espelho: reflete projéteis inimigos de volta!
                if (player.mirrorShieldTimer > 0f && hypot(b.x - player.x, b.y - player.y) < b.radius + player.radius + 18f) {
                    SoundEngine.play(SfxType.DEFLECT)
                    b.fromPlayer = true
                    b.vx = -b.vx * 1.6f
                    b.vy = -b.vy * 1.6f
                    b.damage = 28
                    b.color = 0xFF00E5FF.toInt()
                    b.life = 1.6f
                    spawnParticles(b.x, b.y, 10, 0xFF00E5FF.toInt(), 220f)
                    floatingTexts.add(FloatingText(b.x, b.y - 16f, "REFLETIDO!", 0xFF00E5FF.toInt()))
                    continue
                }

                var blockedByOrbital = false
                if (player.orbitalShields > 0) {
                    val orbDist = player.radius + 32f
                    for (s in 0 until player.orbitalShields) {
                        val ang = player.orbitalAngle + s * (2f * PI.toFloat() / player.orbitalShields)
                        val ox = player.x + cos(ang) * orbDist
                        val oy = player.y + sin(ang) * orbDist
                        if (hypot(b.x - ox, b.y - oy) < b.radius + 16f) {
                            SoundEngine.play(SfxType.DEFLECT)
                            player.orbitalShields--
                            spawnParticles(ox, oy, 12, 0xFF66BB6A.toInt(), 240f)
                            floatingTexts.add(FloatingText(ox, oy - 14f, "ESCUDO BLOQUEOU!", 0xFF66BB6A.toInt()))
                            blockedByOrbital = true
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
        if (player.berserkTimer > 0f) mult *= 1.55f

        val finalDamage = (amount * mult).toInt()
        e.hp -= finalDamage
        e.hitFlash = 0.1f
        player.energy = min(player.maxEnergy, player.energy + 2.5f)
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
        val bonusScrap = if (player.scrapMagnetTimer > 0f) 3 else 0
        val scrapGain = baseScrap + bonusScrap
        runScrapEarned += scrapGain
        metaSave.scrap += scrapGain

        player.energy = min(player.maxEnergy, player.energy + 8f)
        if (player.siphonTimer > 0f && player.hp < player.maxHp) {
            player.hp++
            floatingTexts.add(FloatingText(player.x, player.y - 44f, "+1 HP (SIFÃO)", 0xFF66BB6A.toInt()))
        }
        spawnParticles(e.x, e.y, 20, 0xFFFF7043.toInt(), 300f)
        triggerShake(0.08f, 7f)
    }

    private fun damagePlayer(amount: Int) {
        if (player.invulnTimer > 0f || isGameOver) return

        if (player.orbitalShields > 0) {
            SoundEngine.play(SfxType.DEFLECT)
            player.orbitalShields--
            player.invulnTimer = 0.55f
            spawnParticles(player.x, player.y, 14, 0xFF66BB6A.toInt(), 250f)
            floatingTexts.add(FloatingText(player.x, player.y - 42f, "PLACA ABSORVEU!", 0xFF66BB6A.toInt()))
            return
        }

        SoundEngine.play(SfxType.HIT_PLAYER)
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
            if (screenState == GameScreenState.SHELTER_HUB) {
                drawShelterHub(canvas)
                return
            }

            canvas.drawColor(0xFF0C0E11.toInt())

            val shakeX = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f
            val shakeY = if (shakeTimer > 0f) (Random.nextFloat() - 0.5f) * 2f * shakeIntensity else 0f
            val offsetX = screenW / 2f - camX + shakeX
            val offsetY = screenH / 2f - camY + shakeY

            canvas.save()
            canvas.translate(offsetX, offsetY)

            drawDungeon(canvas)
            drawInteractables(canvas)
            drawStasisFields(canvas)
            drawMines(canvas)
            drawTurrets(canvas)
            drawShockwaves(canvas)
            drawEnemies(canvas)
            if (!isGameOver) drawPlayer(canvas)
            drawBullets(canvas)
            drawLightningArcs(canvas)
            drawParticles(canvas)
            drawFloatingTexts(canvas)

            canvas.restore()

            drawHUD(canvas)
            drawMinimap(canvas)
            drawBossBar(canvas)
            drawHandDeck(canvas)
            drawControls(canvas)

            if (isPaused) {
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

    private fun drawShelterHub(canvas: Canvas) {
        canvas.drawColor(0xFF101318.toInt())

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 34f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("CINZA & CHUMBO — O ABRIGO", 40f, 52f, paint)

        paint.textSize = 18f
        paint.color = Color.LTGRAY
        canvas.drawText("Recorde: Andar ${metaSave.bestFloor}   •   Abates Totais: ${metaSave.totalKills}", 40f, 82f, paint)

        // Botão Áudio no Hub
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1E2630.toInt()
        canvas.drawRoundRect(hubSoundBtnRect, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = if (metaSave.soundEnabled) 0xFF00E676.toInt() else Color.GRAY
        canvas.drawRoundRect(hubSoundBtnRect, 10f, 10f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 18f
        paint.color = Color.WHITE
        canvas.drawText(if (metaSave.soundEnabled) "SOM: ON" else "SOM: OFF", hubSoundBtnRect.centerX(), hubSoundBtnRect.centerY() + 6f, paint)

        // Saldo de Sucata
        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = 28f
        paint.color = 0xFFFFB300.toInt()
        canvas.drawText("SUCATA: ${metaSave.scrap}", screenW - 40f, 56f, paint)

        // Cards dos 3 Personagens
        val selectedId = metaSave.selectedHeroId
        for (i in HeroCatalog.heroes.indices) {
            val hero = HeroCatalog.heroes[i]
            val rect = heroCardRects[i]
            val unlocked = metaSave.isHeroUnlocked(hero.id)
            val isSelected = (hero.id == selectedId)

            paint.style = Paint.Style.FILL
            paint.color = if (isSelected) 0xFF1C2530.toInt() else 0xFF161A20.toInt()
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (isSelected) 5f else 2.5f
            paint.color = if (isSelected) hero.bodyColor else if (unlocked) 0xFF455A64.toInt() else 0xFF263238.toInt()
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            val avatarX = rect.left + 58f
            val avatarY = rect.top + 62f
            paint.style = Paint.Style.FILL
            paint.color = if (unlocked) hero.bodyColor else 0xFF37474F.toInt()
            canvas.drawCircle(avatarX, avatarY, 30f, paint)
            paint.color = if (unlocked) hero.visorColor else Color.GRAY
            canvas.drawCircle(avatarX + 12f, avatarY, 10f, paint)

            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 21f
            paint.color = if (unlocked) Color.WHITE else Color.GRAY
            canvas.drawText(hero.name, rect.left + 104f, rect.top + 52f, paint)

            paint.textSize = 15f
            paint.color = hero.visorColor
            canvas.drawText(hero.title, rect.left + 104f, rect.top + 76f, paint)

            paint.textSize = 16f
            paint.color = 0xFFCFD8DC.toInt()
            canvas.drawText(
                "HP: ${hero.baseHp}   |   ESC: ${hero.baseShield}   |   EN: ${hero.baseEnergy}",
                rect.left + 22f,
                rect.top + 124f,
                paint
            )

            paint.textSize = 15f
            paint.color = 0xFFFFCA28.toInt()
            canvas.drawText("Ativa [${hero.skillName}]: ${hero.skillDesc}", rect.left + 22f, rect.top + 158f, paint)

            paint.color = 0xFF80DEEA.toInt()
            canvas.drawText(hero.passiveDesc, rect.left + 22f, rect.top + 188f, paint)

            paint.color = 0xFFB0BEC5.toInt()
            val wNames = hero.starterWeapons.joinToString(" + ") { it.name }
            canvas.drawText("Arsenal: $wNames", rect.left + 22f, rect.top + 218f, paint)

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 18f
            when {
                isSelected -> {
                    paint.color = 0xFF00E676.toInt()
                    canvas.drawText("[ SELECIONADO ]", rect.centerX(), rect.bottom - 18f, paint)
                }
                unlocked -> {
                    paint.color = Color.WHITE
                    canvas.drawText("Toque para selecionar", rect.centerX(), rect.bottom - 18f, paint)
                }
                else -> {
                    paint.color = if (metaSave.scrap >= hero.unlockCost) 0xFFFFCA28.toInt() else 0xFFEF5350.toInt()
                    canvas.drawText("DESBLOQUEAR: ${hero.unlockCost} SUCATA", rect.centerX(), rect.bottom - 18f, paint)
                }
            }
        }

        drawUpgradeBox(canvas, upgradeHpRect, "BLINDAGEM (+1 HP)", metaSave.hpUpgradeLevel, 0xFFEF5350.toInt())
        drawUpgradeBox(canvas, upgradeShieldRect, "GERADOR (+1 ESCUDO)", metaSave.shieldUpgradeLevel, 0xFF42A5F5.toInt())
        drawUpgradeBox(canvas, upgradeEnergyRect, "BATERIA (+15 ENERGIA)", metaSave.energyUpgradeLevel, 0xFFFFB300.toInt())

        paint.style = Paint.Style.FILL
        paint.color = 0xFFD84315.toInt()
        canvas.drawRoundRect(enterZoneBtnRect, 16f, 16f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawRoundRect(enterZoneBtnRect, 16f, 16f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 25f
        paint.color = Color.WHITE
        canvas.drawText("ENTRAR NA ZONA CONTAMINADA", enterZoneBtnRect.centerX(), enterZoneBtnRect.centerY() + 9f, paint)
    }

    private fun drawUpgradeBox(canvas: Canvas, rect: RectF, title: String, level: Int, color: Int) {
        val isMax = level >= 5
        val cost = metaSave.getUpgradeCost(level)

        paint.style = Paint.Style.FILL
        paint.color = 0xFF171C22.toInt()
        canvas.drawRoundRect(rect, 12f, 12f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = color
        canvas.drawRoundRect(rect, 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 17f
        paint.color = Color.WHITE
        canvas.drawText("$title  [Nv.$level/5]", rect.left + 16f, rect.top + 30f, paint)

        paint.textSize = 16f
        paint.color = if (isMax) 0xFF00E676.toInt() else if (metaSave.scrap >= cost) 0xFFFFCA28.toInt() else Color.GRAY
        val sub = if (isMax) "NÍVEL MÁXIMO" else "Melhorar: $cost Sucata"
        canvas.drawText(sub, rect.left + 16f, rect.top + 56f, paint)
    }

    private fun drawDungeon(canvas: Canvas) {
        val dh = DungeonGenerator.DOOR_HALF_WIDTH
        val biome = dungeon.biome

        for (cor in dungeon.corridors) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF181C21.toInt()
            canvas.drawRect(cor.rect, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = biome.coverFillColor
            if (cor.isHorizontal) {
                canvas.drawLine(cor.rect.left, cor.rect.top, cor.rect.right, cor.rect.top, paint)
                canvas.drawLine(cor.rect.left, cor.rect.bottom, cor.rect.right, cor.rect.bottom, paint)
            } else {
                canvas.drawLine(cor.rect.left, cor.rect.top, cor.rect.left, cor.rect.bottom, paint)
                canvas.drawLine(cor.rect.right, cor.rect.top, cor.rect.right, cor.rect.bottom, paint)
            }
        }

        for (room in dungeon.rooms) {
            paint.style = Paint.Style.FILL
            paint.color = biome.floorColor
            canvas.drawRect(room.rect, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = biome.gridColor
            val grid = 105f
            var gx = room.rect.left + grid
            while (gx < room.rect.right) {
                canvas.drawLine(gx, room.rect.top, gx, room.rect.bottom, paint)
                gx += grid
            }
            var gy = room.rect.top + grid
            while (gy < room.rect.bottom) {
                canvas.drawLine(room.rect.left, gy, room.rect.right, gy, paint)
                gy += grid
            }

            paint.strokeWidth = 10f
            paint.color = if (room.type == RoomType.BOSS) 0xFFAB47BC.toInt() else biome.wallColor

            if (Direction.NORTH in room.doors) {
                canvas.drawLine(room.rect.left, room.rect.top, room.centerX - dh, room.rect.top, paint)
                canvas.drawLine(room.centerX + dh, room.rect.top, room.rect.right, room.rect.top, paint)
            } else {
                canvas.drawLine(room.rect.left, room.rect.top, room.rect.right, room.rect.top, paint)
            }

            if (Direction.SOUTH in room.doors) {
                canvas.drawLine(room.rect.left, room.rect.bottom, room.centerX - dh, room.rect.bottom, paint)
                canvas.drawLine(room.centerX + dh, room.rect.bottom, room.rect.right, room.rect.bottom, paint)
            } else {
                canvas.drawLine(room.rect.left, room.rect.bottom, room.rect.right, room.rect.bottom, paint)
            }

            if (Direction.WEST in room.doors) {
                canvas.drawLine(room.rect.left, room.rect.top, room.rect.left, room.centerY - dh, paint)
                canvas.drawLine(room.rect.left, room.centerY + dh, room.rect.left, room.rect.bottom, paint)
            } else {
                canvas.drawLine(room.rect.left, room.rect.top, room.rect.left, room.rect.bottom, paint)
            }

            if (Direction.EAST in room.doors) {
                canvas.drawLine(room.rect.right, room.rect.top, room.rect.right, room.centerY - dh, paint)
                canvas.drawLine(room.rect.right, room.centerY + dh, room.rect.right, room.rect.bottom, paint)
            } else {
                canvas.drawLine(room.rect.right, room.rect.top, room.rect.right, room.rect.bottom, paint)
            }

            if (room.isLocked) {
                paint.strokeWidth = 9f
                paint.color = 0xEEFF1744.toInt()
                if (Direction.NORTH in room.doors) canvas.drawLine(room.centerX - dh, room.rect.top, room.centerX + dh, room.rect.top, paint)
                if (Direction.SOUTH in room.doors) canvas.drawLine(room.centerX - dh, room.rect.bottom, room.centerX + dh, room.rect.bottom, paint)
                if (Direction.WEST in room.doors) canvas.drawLine(room.rect.left, room.centerY - dh, room.rect.left, room.centerY + dh, paint)
                if (Direction.EAST in room.doors) canvas.drawLine(room.rect.right, room.centerY - dh, room.rect.right, room.centerY + dh, paint)
            }

            for (cover in room.covers) {
                paint.style = Paint.Style.FILL
                paint.color = biome.coverFillColor
                canvas.drawRoundRect(cover.rect, 10f, 10f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = biome.coverBorderColor
                canvas.drawRoundRect(cover.rect, 10f, 10f, paint)
            }
        }
    }

    private fun drawInteractables(canvas: Canvas) {
        for (chest in chests) {
            val bob = sin(chest.bobPhase) * 4f
            val r = RectF(chest.x - 32f, chest.y - 24f + bob, chest.x + 32f, chest.y + 24f + bob)
            paint.style = Paint.Style.FILL
            paint.color = if (chest.isOpened) 0xFF455A64.toInt() else 0xFFFFA000.toInt()
            canvas.drawRoundRect(r, 8f, 8f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = if (chest.isOpened) Color.GRAY else 0xFFFFECB3.toInt()
            canvas.drawRoundRect(r, 8f, 8f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 18f
            paint.color = if (chest.isOpened) Color.LTGRAY else 0xFFFFCA28.toInt()
            val label = if (chest.isOpened) (chest.droppedWeapon?.name ?: "ABERTO") else "BAÚ DE ARMA"
            canvas.drawText(label, chest.x, chest.y - 34f + bob, paint)
        }

        for (term in terminals) {
            val r = RectF(term.x - 28f, term.y - 32f, term.x + 28f, term.y + 32f)
            paint.style = Paint.Style.FILL
            paint.color = if (term.isUsed) 0xFF263238.toInt() else 0xFF0288D1.toInt()
            canvas.drawRoundRect(r, 10f, 10f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = if (term.isUsed) Color.GRAY else 0xFF80DEEA.toInt()
            canvas.drawRoundRect(r, 10f, 10f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 18f
            paint.color = if (term.isUsed) Color.GRAY else 0xFF29B6F6.toInt()
            canvas.drawText(if (term.isUsed) "TERMINAL USADO" else "TERMINAL DE CARTAS", term.x, term.y - 42f, paint)
        }

        val portal = floorPortal
        if (portal != null) {
            val pulse = 44f + sin(portal.pulsePhase) * 8f
            paint.style = Paint.Style.FILL
            paint.color = 0x5526A69A
            canvas.drawCircle(portal.x, portal.y, pulse + 12f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = 0xFF00E676.toInt()
            canvas.drawCircle(portal.x, portal.y, pulse, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 20f
            paint.color = 0xFF00E676.toInt()
            canvas.drawText("PORTAL: ANDAR ${floorNum + 1}", portal.x, portal.y - 62f, paint)
        }
    }

    private fun drawStasisFields(canvas: Canvas) {
        for (sf in stasisFields) {
            paint.style = Paint.Style.FILL
            paint.color = 0x2600E5FF
            canvas.drawCircle(sf.x, sf.y, sf.radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0xAA00E5FF.toInt()
            canvas.drawCircle(sf.x, sf.y, sf.radius, paint)
        }
    }

    private fun drawTurrets(canvas: Canvas) {
        for (t in turrets) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF37474F.toInt()
            canvas.drawCircle(t.x, t.y, 20f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = 0xFF26A69A.toInt()
            canvas.drawCircle(t.x, t.y, 20f, paint)

            paint.strokeWidth = 7f
            paint.color = 0xFF80DEEA.toInt()
            canvas.drawLine(t.x, t.y, t.x + cos(t.aimAngle) * 30f, t.y + sin(t.aimAngle) * 30f, paint)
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
            canvas.drawCircle(m.x, m.y, 16f, paint)

            paint.color = if (pulse > 0.5f) 0xFFFF1744.toInt() else 0xFF880E4F.toInt()
            canvas.drawCircle(m.x, m.y, 7f, paint)
        }
    }

    private fun drawShockwaves(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        for (s in shockwaves) {
            paint.color = s.color
            paint.alpha = s.alpha
            canvas.drawCircle(s.x, s.y, s.radius, paint)
        }
        paint.alpha = 255
    }

    private fun drawLightningArcs(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = 0xFF00E5FF.toInt()
        for (arc in lightningArcs) {
            val midX = (arc.x1 + arc.x2) / 2f + (Random.nextFloat() - 0.5f) * 26f
            val midY = (arc.y1 + arc.y2) / 2f + (Random.nextFloat() - 0.5f) * 26f
            canvas.drawLine(arc.x1, arc.y1, midX, midY, paint)
            canvas.drawLine(midX, midY, arc.x2, arc.y2, paint)
        }
    }

    private fun drawPlayer(canvas: Canvas) {
        val target = findNearestEnemy(player.x, player.y, 940f)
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

        if (player.orbitalShields > 0) {
            val orbDist = player.radius + 32f
            for (s in 0 until player.orbitalShields) {
                val ang = player.orbitalAngle + s * (2f * PI.toFloat() / player.orbitalShields)
                val ox = player.x + cos(ang) * orbDist
                val oy = player.y + sin(ang) * orbDist
                paint.style = Paint.Style.FILL
                paint.color = 0xFF66BB6A.toInt()
                canvas.drawCircle(ox, oy, 11f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.WHITE
                canvas.drawCircle(ox, oy, 11f, paint)
            }
        }

        if (player.mirrorShieldTimer > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0xCC00E5FF.toInt()
            canvas.drawCircle(player.x, player.y, player.radius + 18f, paint)
        }

        if (player.invulnTimer > 0f && ((player.invulnTimer * 20).toInt() % 2 == 0)) return

        if (player.overclockTimer > 0f || player.berserkTimer > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = if (player.berserkTimer > 0f) 0xAAFF5252.toInt() else 0xAAAB47BC.toInt()
            canvas.drawCircle(player.x, player.y, player.radius + 9f, paint)
        }

        val backX = player.x - cos(player.aimAngle) * 18f
        val backY = player.y - sin(player.aimAngle) * 18f
        paint.style = Paint.Style.FILL
        paint.color = 0xFF37474F.toInt()
        canvas.drawCircle(backX, backY, 15f, paint)

        paint.color = player.hero.bodyColor
        canvas.drawCircle(player.x, player.y, player.radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.WHITE
        canvas.drawCircle(player.x, player.y, player.radius, paint)

        val visorX = player.x + cos(player.aimAngle) * 12f
        val visorY = player.y + sin(player.aimAngle) * 12f
        paint.style = Paint.Style.FILL
        paint.color = player.hero.visorColor
        canvas.drawCircle(visorX, visorY, 9f, paint)

        val gunLen = if (player.currentWeapon.type == WeaponType.MACHETE || player.currentWeapon.type == WeaponType.HYDRAULIC_HAMMER) 50f else 42f
        paint.strokeWidth = 9f
        paint.color = player.currentWeapon.color
        canvas.drawLine(
            player.x + cos(player.aimAngle) * 14f,
            player.y + sin(player.aimAngle) * 14f,
            player.x + cos(player.aimAngle) * gunLen,
            player.y + sin(player.aimAngle) * gunLen,
            paint
        )
    }

    private fun drawEnemies(canvas: Canvas) {
        for (e in enemies) {
            if (e.burnTimer > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = 0xCCFF5722.toInt()
                canvas.drawCircle(e.x, e.y, e.radius + 6f, paint)
            }

            if (e.chillTimer > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = 0xCC80DEEA.toInt()
                canvas.drawCircle(e.x, e.y, e.radius + 9f, paint)
            }

            paint.style = Paint.Style.FILL
            paint.color = when {
                e.hitFlash > 0f -> Color.WHITE
                e.chillTimer > 0f -> 0xFF4DD0E1.toInt()
                e.kind == EnemyKind.CRAWLER -> 0xFFE53935.toInt()
                e.kind == EnemyKind.GUNNER -> 0xFF8E24AA.toInt()
                e.kind == EnemyKind.BRUTE -> 0xFFD84315.toInt()
                else -> 0xFF6A1B9A.toInt()
            }
            canvas.drawCircle(e.x, e.y, e.radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (e.kind == EnemyKind.BOSS_REACTOR) 6f else 3f
            paint.color = if (e.stunTimer > 0f) 0xFF29B6F6.toInt() else if (e.kind == EnemyKind.BOSS_REACTOR) 0xFFFFCA28.toInt() else 0xFF111111.toInt()
            canvas.drawCircle(e.x, e.y, e.radius, paint)

            val ang = atan2(player.y - e.y, player.x - e.x)
            paint.style = Paint.Style.FILL
            paint.color = if (e.stunTimer > 0f) 0xFF29B6F6.toInt() else 0xFFFFEB3B.toInt()
            canvas.drawCircle(
                e.x + cos(ang) * (e.radius * 0.45f),
                e.y + sin(ang) * (e.radius * 0.45f),
                if (e.kind == EnemyKind.BOSS_REACTOR) 14f else 6f,
                paint
            )

            if (e.kind != EnemyKind.BOSS_REACTOR) {
                val barW = e.radius * 2f
                val barH = 6f
                val bx = e.x - barW / 2f
                val by = e.y - e.radius - 14f
                paint.color = 0x99000000.toInt()
                canvas.drawRect(bx, by, bx + barW, by + barH, paint)
                paint.color = 0xFFEF5350.toInt()
                val ratio = (e.hp.toFloat() / e.maxHp).coerceIn(0f, 1f)
                canvas.drawRect(bx, by, bx + barW * ratio, by + barH, paint)
            }
        }
    }

    private fun drawBullets(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (b in bullets) {
            paint.color = b.color
            if (b.isSonicWave) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 7f
                canvas.drawCircle(b.x, b.y, b.radius, paint)
                paint.style = Paint.Style.FILL
            } else {
                canvas.drawCircle(b.x, b.y, b.radius, paint)
            }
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
        paint.textSize = 23f
        paint.textAlign = Paint.Align.CENTER
        for (ft in floatingTexts) {
            paint.color = ft.color
            canvas.drawText(ft.text, ft.x, ft.y, paint)
        }
    }

    private fun drawHUD(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xBB0D0F12.toInt()
        canvas.drawRoundRect(RectF(20f, 16f, 405f, 184f), 14f, 14f, paint)

        paint.color = 0xFF331111.toInt()
        canvas.drawRoundRect(RectF(36f, 30f, 385f, 54f), 7f, 7f, paint)
        paint.color = 0xFFEF5350.toInt()
        val hpRatio = (player.hp.toFloat() / player.maxHp).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 30f, 36f + 349f * hpRatio, 54f), 7f, 7f, paint)

        paint.color = 0xFF102538.toInt()
        canvas.drawRoundRect(RectF(36f, 62f, 385f, 84f), 7f, 7f, paint)
        paint.color = 0xFF42A5F5.toInt()
        val shRatio = (player.shield / player.maxShield).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 62f, 36f + 349f * shRatio, 84f), 7f, 7f, paint)

        paint.color = 0xFF2B2108.toInt()
        canvas.drawRoundRect(RectF(36f, 92f, 385f, 114f), 7f, 7f, paint)
        paint.color = 0xFFFFB300.toInt()
        val enRatio = (player.energy / player.maxEnergy).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(36f, 92f, 36f + 349f * enRatio, 114f), 7f, 7f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 18f
        paint.color = Color.WHITE
        canvas.drawText("HP ${player.hp}/${player.maxHp}", 46f, 48f, paint)
        canvas.drawText("ESC ${player.shield.toInt()}/${player.maxShield.toInt()}", 46f, 79f, paint)
        canvas.drawText("ENERGIA ${player.energy.toInt()}/${player.maxEnergy.toInt()}", 46f, 109f, paint)

        paint.color = player.currentWeapon.color
        canvas.drawText("ARMA: ${player.currentWeapon.name}", 36f, 140f, paint)

        paint.textSize = 16f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("SUCATA: ${metaSave.scrap} (+$runScrapEarned)", 36f, 166f, paint)

        // Botão Pausa
        paint.style = Paint.Style.FILL
        paint.color = 0xBB0D0F12.toInt()
        canvas.drawRoundRect(pauseBtnRect, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = Color.GRAY
        canvas.drawRoundRect(pauseBtnRect, 10f, 10f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 17f
        paint.color = Color.WHITE
        canvas.drawText("PAUSA", pauseBtnRect.centerX(), pauseBtnRect.centerY() + 6f, paint)

        if (bannerTimer > 0f && !isGameOver && !isDrafting && !isPaused) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 35f
            paint.color = 0xFFFFCA28.toInt()
            canvas.drawText(bannerText, screenW / 2f, screenH * 0.24f, paint)
        }
    }

    private fun drawMinimap(canvas: Canvas) {
        val boxW = 230f
        val boxH = 190f
        val boxLeft = screenW - boxW - 20f
        val boxTop = 16f

        paint.style = Paint.Style.FILL
        paint.color = 0xCC0D0F12.toInt()
        canvas.drawRoundRect(RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH), 12f, 12f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0xFF455A64.toInt()
        canvas.drawRoundRect(RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH), 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 17f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("ANDAR $floorNum", boxLeft + 12f, boxTop + 22f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.LTGRAY
        canvas.drawText("ABATES: $kills", boxLeft + boxW - 12f, boxTop + 22f, paint)

        val mapCenterX = boxLeft + boxW / 2f
        val mapCenterY = boxTop + boxH / 2f + 12f
        val cellSize = 24f
        val cellStep = 32f

        val playerGridX = player.x / DungeonGenerator.ROOM_SPACING
        val playerGridY = player.y / DungeonGenerator.ROOM_SPACING

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = 0xFF546E7A.toInt()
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
                !room.isDiscovered -> 0xFF37474F.toInt()
                room.type == RoomType.START -> RoomType.START.mapColor
                room.type == RoomType.CHEST -> RoomType.CHEST.mapColor
                room.type == RoomType.TERMINAL -> RoomType.TERMINAL.mapColor
                room.type == RoomType.BOSS -> RoomType.BOSS.mapColor
                room.isCleared -> 0xFF607D8B.toInt()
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

        paint.color = 0xFFAB47BC.toInt()
        val ratio = (boss.hp.toFloat() / boss.maxHp).coerceIn(0f, 1f)
        canvas.drawRoundRect(RectF(left, top, left + barW * ratio, top + barH), 6f, 6f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 17f
        paint.color = Color.WHITE
        canvas.drawText("REATOR COLOSSAL — ${boss.hp} / ${boss.maxHp}", screenW / 2f, top + 17f, paint)
    }

    private fun drawHandDeck(canvas: Canvas) {
        val count = min(handCardRects.size, handCards.size)
        for (i in 0 until count) {
            val card = handCards[i]
            val rect = handCardRects[i]
            val canAfford = player.energy >= card.cost

            paint.style = Paint.Style.FILL
            paint.color = if (canAfford) 0xE6161B22.toInt() else 0xAA121417.toInt()
            canvas.drawRoundRect(rect, 12f, 12f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (canAfford) 4f else 2f
            paint.color = if (canAfford) card.category.accentColor else 0xFF455A64.toInt()
            canvas.drawRoundRect(rect, 12f, 12f, paint)

            paint.style = Paint.Style.FILL
            paint.color = if (canAfford) 0xFFFFB300.toInt() else 0xFF455A64.toInt()
            canvas.drawCircle(rect.right - 20f, rect.top + 19f, 14f, paint)

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 15f
            paint.color = Color.BLACK
            canvas.drawText("${card.cost}", rect.right - 20f, rect.top + 24f, paint)

            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 15f
            paint.color = if (canAfford) Color.WHITE else Color.GRAY
            canvas.drawText(card.name, rect.left + 9f, rect.top + 24f, paint)

            paint.textSize = 12f
            paint.color = if (canAfford) 0xFFB0BEC5.toInt() else Color.DKGRAY
            canvas.drawText(card.shortDesc, rect.left + 9f, rect.top + 50f, paint)

            paint.textSize = 11f
            paint.color = card.category.accentColor
            canvas.drawText(card.category.label, rect.left + 9f, rect.bottom - 9f, paint)
        }
    }

    private fun drawPauseOverlay(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = 0xDD090B0E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 44f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("EXPEDIÇÃO PAUSADA", screenW / 2f, screenH * 0.24f, paint)

        paint.textSize = 21f
        paint.color = Color.LTGRAY
        canvas.drawText(
            "${player.hero.name}  •  Andar $floorNum (${dungeon.biome.name})  •  Deck: ${fullDeck.size} cartas",
            screenW / 2f,
            screenH * 0.34f,
            paint
        )

        drawMenuButton(canvas, resumeBtnRect, "CONTINUAR EXPEDIÇÃO", 0xFF26A69A.toInt())
        drawMenuButton(
            canvas,
            pauseSoundBtnRect,
            if (metaSave.soundEnabled) "EFEITOS SONOROS: LIGADO" else "EFEITOS SONOROS: DESLIGADO",
            0xFF37474F.toInt()
        )
        drawMenuButton(canvas, abandonBtnRect, "ABANDONAR E VOLTAR AO ABRIGO", 0xFFD84315.toInt())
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
        paint.color = 0xDD090B0E.toInt()
        canvas.drawRect(0f, 0f, screenW, screenH, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 38f
        paint.color = 0xFFFFCA28.toInt()
        canvas.drawText("TERMINAL DE DADOS — ESCOLHA 1 CARTA PARA O DECK", screenW / 2f, screenH * 0.18f, paint)

        paint.textSize = 20f
        paint.color = Color.LTGRAY
        canvas.drawText("Adicione uma carta permanente ao seu baralho desta partida", screenW / 2f, screenH * 0.25f, paint)

        for (i in 0 until min(3, draftOptions.size)) {
            val card = draftOptions[i]
            val rect = draftOptionRects[i]

            paint.style = Paint.Style.FILL
            paint.color = 0xFF1A2029.toInt()
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            paint.color = card.category.accentColor
            canvas.drawRoundRect(rect, 16f, 16f, paint)

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 17f
            paint.color = card.category.accentColor
            canvas.drawText(card.category.label, rect.left + 18f, rect.top + 32f, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = 0xFFFFB300.toInt()
            canvas.drawText("CUSTO: ${card.cost}", rect.right - 18f, rect.top + 32f, paint)

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 24f
            paint.color = Color.WHITE
            canvas.drawText(card.name, rect.centerX(), rect.top + 92f, paint)

            paint.textSize = 18f
            paint.color = 0xFFCFD8DC.toInt()
            canvas.drawText(card.shortDesc, rect.centerX(), rect.top + 142f, paint)

            paint.textSize = 17f
            paint.color = 0xFF66BB6A.toInt()
            canvas.drawText("[ TOQUE PARA ADICIONAR ]", rect.centerX(), rect.bottom - 22f, paint)
        }

        paint.style = Paint.Style.FILL
        paint.color = 0xFF263238.toInt()
        canvas.drawRoundRect(skipDraftRect, 12f, 12f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.GRAY
        canvas.drawRoundRect(skipDraftRect, 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 20f
        paint.color = Color.WHITE
        canvas.drawText("Pular Carta (+1 HP & Escudo)", skipDraftRect.centerX(), skipDraftRect.centerY() + 7f, paint)
    }

    private fun drawControls(canvas: Canvas) {
        if (isDrafting || isPaused) return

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

        val skillReady = player.skillCooldown <= 0f
        paint.style = Paint.Style.FILL
        paint.color = if (skillReady) 0xAA6A1B9A.toInt() else 0x55263238.toInt()
        canvas.drawCircle(skillBtnX, skillBtnY, skillBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.color = if (skillReady) player.hero.visorColor else Color.GRAY
        canvas.drawCircle(skillBtnX, skillBtnY, skillBtnR, paint)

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
        paint.textSize = 20f
        canvas.drawText("ATACAR", fireBtnX, fireBtnY + 7f, paint)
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
            "Sucata coletada na run: +$runScrapEarned  (Total no Abrigo: ${metaSave.scrap})",
            screenW / 2f,
            screenH * 0.53f,
            paint
        )

        drawMenuButton(canvas, backToHubRect, "VOLTAR AO ABRIGO", 0xFFD84315.toInt())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)

        if (screenState == GameScreenState.SHELTER_HUB) {
            if (action == MotionEvent.ACTION_DOWN) {
                if (hubSoundBtnRect.contains(x, y)) {
                    metaSave.soundEnabled = !metaSave.soundEnabled
                    if (metaSave.soundEnabled) SoundEngine.play(SfxType.CARD_PLAY)
                    return true
                }

                for (i in heroCardRects.indices) {
                    if (heroCardRects[i].contains(x, y)) {
                        val hero = HeroCatalog.heroes[i]
                        if (metaSave.isHeroUnlocked(hero.id)) {
                            metaSave.selectedHeroId = hero.id
                            SoundEngine.play(SfxType.CARD_PLAY)
                        } else if (metaSave.unlockHero(hero)) {
                            metaSave.selectedHeroId = hero.id
                            SoundEngine.play(SfxType.PICKUP)
                        }
                        return true
                    }
                }

                if (upgradeHpRect.contains(x, y) && metaSave.hpUpgradeLevel < 5) {
                    val cost = metaSave.getUpgradeCost(metaSave.hpUpgradeLevel)
                    if (metaSave.scrap >= cost) {
                        metaSave.scrap -= cost
                        metaSave.hpUpgradeLevel++
                        SoundEngine.play(SfxType.PICKUP)
                    }
                    return true
                }
                if (upgradeShieldRect.contains(x, y) && metaSave.shieldUpgradeLevel < 5) {
                    val cost = metaSave.getUpgradeCost(metaSave.shieldUpgradeLevel)
                    if (metaSave.scrap >= cost) {
                        metaSave.scrap -= cost
                        metaSave.shieldUpgradeLevel++
                        SoundEngine.play(SfxType.PICKUP)
                    }
                    return true
                }
                if (upgradeEnergyRect.contains(x, y) && metaSave.energyUpgradeLevel < 5) {
                    val cost = metaSave.getUpgradeCost(metaSave.energyUpgradeLevel)
                    if (metaSave.scrap >= cost) {
                        metaSave.scrap -= cost
                        metaSave.energyUpgradeLevel++
                        SoundEngine.play(SfxType.PICKUP)
                    }
                    return true
                }

                if (enterZoneBtnRect.contains(x, y)) {
                    SoundEngine.play(SfxType.PICKUP)
                    startNewRun()
                    return true
                }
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
                    abandonBtnRect.contains(x, y) -> {
                        isPaused = false
                        metaSave.bestFloor = floorNum
                        screenState = GameScreenState.SHELTER_HUB
                    }
                }
            }
            return true
        }

        if (isGameOver) {
            if (action == MotionEvent.ACTION_DOWN && backToHubRect.contains(x, y)) {
                screenState = GameScreenState.SHELTER_HUB
            }
            return true
        }

        if (isDrafting) {
            if (action == MotionEvent.ACTION_DOWN) {
                for (i in draftOptionRects.indices) {
                    if (draftOptionRects[i].contains(x, y) && i < draftOptions.size) {
                        finishDraftWithCard(draftOptions[i])
                        return true
                    }
                }
                if (skipDraftRect.contains(x, y)) {
                    finishDraftWithCard(null)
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

                for (i in handCardRects.indices) {
                    if (handCardRects[i].contains(x, y)) {
                        playHandCard(i)
                        return true
                    }
                }

                if (x < screenW * 0.40f && movePointerId == -1) {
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
