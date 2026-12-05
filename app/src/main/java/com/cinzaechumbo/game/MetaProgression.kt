package com.cinzaechumbo.game

import android.content.Context

enum class HeroId {
    SCAVENGER,
    PYROMANCER,
    TECHNOPATH
}

data class HeroSpec(
    val id: HeroId,
    val name: String,
    val title: String,
    val bodyColor: Int,
    val visorColor: Int,
    val baseHp: Int,
    val baseShield: Int,
    val baseEnergy: Int,
    val handSize: Int,
    val skillName: String,
    val skillCooldown: Float,
    val skillDesc: String,
    val passiveDesc: String,
    val unlockCost: Int,
    val starterWeapons: List<Weapon>
)

object HeroCatalog {
    val heroes: List<HeroSpec> = listOf(
        HeroSpec(
            id = HeroId.SCAVENGER,
            name = "O SUCATEIRO",
            title = "Engenheiro de Fronteira",
            bodyColor = 0xFF26A69A.toInt(),
            visorColor = 0xFF80DEEA.toInt(),
            baseHp = 6,
            baseShield = 4,
            baseEnergy = 100,
            handSize = 4,
            skillName = "TORRETA",
            skillCooldown = 9.0f,
            skillDesc = "Implanta torreta automática por 8s",
            passiveDesc = "Passiva: +1 slot de carta na mão (4 cartas)",
            unlockCost = 0,
            starterWeapons = listOf(WeaponCatalog.pistol, WeaponCatalog.machete)
        ),
        HeroSpec(
            id = HeroId.PYROMANCER,
            name = "A PIROMANÍACA",
            title = "Incendiária das Cinzas",
            bodyColor = 0xFFFF5722.toInt(),
            visorColor = 0xFFFFEB3B.toInt(),
            baseHp = 7,
            baseShield = 3,
            baseEnergy = 90,
            handSize = 3,
            skillName = "IGNIÇÃO",
            skillCooldown = 7.0f,
            skillDesc = "Explosão térmica que incendeia área",
            passiveDesc = "Passiva: +35% dano em alvos queimando",
            unlockCost = 60,
            starterWeapons = listOf(WeaponCatalog.shotgun, WeaponCatalog.machete)
        ),
        HeroSpec(
            id = HeroId.TECHNOPATH,
            name = "O TECNOPATA",
            title = "Controlador de Arco",
            bodyColor = 0xFF7E57C2.toInt(),
            visorColor = 0xFF00E5FF.toInt(),
            baseHp = 5,
            baseShield = 6,
            baseEnergy = 120,
            handSize = 3,
            skillName = "ESTASE",
            skillCooldown = 8.5f,
            skillDesc = "Campo que congela balas e atordoa",
            passiveDesc = "Passiva: Jogar cartas restaura +1 Escudo",
            unlockCost = 90,
            starterWeapons = listOf(WeaponCatalog.arcCannon, WeaponCatalog.plasmaRifle)
        )
    )

    fun byId(id: HeroId): HeroSpec = heroes.first { it.id == id }
}

class MetaSaveManager(context: Context) {
    private val prefs = context.getSharedPreferences("cinza_e_chumbo_meta", Context.MODE_PRIVATE)

    var scrap: Int
        get() = prefs.getInt("scrap", 0)
        set(value) = prefs.edit().putInt("scrap", value.coerceAtLeast(0)).apply()

    var bestFloor: Int
        get() = prefs.getInt("best_floor", 1)
        set(value) {
            if (value > bestFloor) prefs.edit().putInt("best_floor", value).apply()
        }

    var totalKills: Int
        get() = prefs.getInt("total_kills", 0)
        set(value) = prefs.edit().putInt("total_kills", value).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean("sound_enabled", true)
        set(value) {
            prefs.edit().putBoolean("sound_enabled", value).apply()
            SoundEngine.enabled = value
        }

    var selectedHeroId: HeroId
        get() {
            val raw = prefs.getString("selected_hero", HeroId.SCAVENGER.name) ?: HeroId.SCAVENGER.name
            return runCatching { HeroId.valueOf(raw) }.getOrDefault(HeroId.SCAVENGER)
        }
        set(value) = prefs.edit().putString("selected_hero", value.name).apply()

    var hpUpgradeLevel: Int
        get() = prefs.getInt("upg_hp", 0)
        set(value) = prefs.edit().putInt("upg_hp", value.coerceIn(0, 5)).apply()

    var shieldUpgradeLevel: Int
        get() = prefs.getInt("upg_shield", 0)
        set(value) = prefs.edit().putInt("upg_shield", value.coerceIn(0, 5)).apply()

    var energyUpgradeLevel: Int
        get() = prefs.getInt("upg_energy", 0)
        set(value) = prefs.edit().putInt("upg_energy", value.coerceIn(0, 5)).apply()

    init {
        SoundEngine.enabled = soundEnabled
    }

    fun isHeroUnlocked(id: HeroId): Boolean {
        if (id == HeroId.SCAVENGER) return true
        return prefs.getBoolean("unlocked_${id.name}", false)
    }

    fun unlockHero(spec: HeroSpec): Boolean {
        if (isHeroUnlocked(spec.id)) return true
        if (scrap < spec.unlockCost) return false
        scrap -= spec.unlockCost
        prefs.edit().putBoolean("unlocked_${spec.id.name}", true).apply()
        return true
    }

    fun getUpgradeCost(level: Int): Int = 35 + level * 25
}
