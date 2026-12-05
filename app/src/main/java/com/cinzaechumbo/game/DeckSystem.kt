package com.cinzaechumbo.game

enum class CardCategory(val label: String, val accentColor: Int) {
    OFFENSE("OFENSIVA", 0xFFFF9800.toInt()),
    ELEMENTAL("ELEMENTAL", 0xFF29B6F6.toInt()),
    DEFENSE("DEFESA", 0xFF66BB6A.toInt()),
    UTILITY("UTILIDADE", 0xFFAB47BC.toInt())
}

enum class PassiveCardId {
    INCENDIARY_AMMO,
    CRYO_AMMO,
    SHRAPNEL_ROUNDS,
    SPLIT_BARREL,
    PIERCING_ROUNDS,
    ARC_CONDUCTOR,
    RAPID_TRIGGER,
    LETHAL_CRIT,
    SONIC_BLADE,
    MIRROR_SHIELD,
    REACTIVE_ARMOR,
    DASH_NOVA,
    VAMPIRIC_CORE,
    SCRAP_MAGNET,
    ENERGY_REACTOR,
    PROXIMITY_LAYER
}

data class PassiveCard(
    val id: PassiveCardId,
    val name: String,
    val category: CardCategory,
    val shortDesc: String,
    val maxLevel: Int = 3
)

object PassiveCardCatalog {
    val allCards: List<PassiveCard> = listOf(
        PassiveCard(PassiveCardId.INCENDIARY_AMMO, "Chumbo Incendiário", CardCategory.ELEMENTAL, "Ataques aplicam queimadura contínua (+25%/nv)"),
        PassiveCard(PassiveCardId.CRYO_AMMO, "Núcleo Criogênico", CardCategory.ELEMENTAL, "Ataques congelam e reduzem vel. inimiga"),
        PassiveCard(PassiveCardId.SHRAPNEL_ROUNDS, "Munição Fragmentada", CardCategory.OFFENSE, "Impactos soltam 2 a 4 estilhaços"),
        PassiveCard(PassiveCardId.SPLIT_BARREL, "Cano Dividido", CardCategory.OFFENSE, "Adiciona +1 projétil extra por disparo"),
        PassiveCard(PassiveCardId.PIERCING_ROUNDS, "Projétil Perfurante", CardCategory.OFFENSE, "Tiros atravessam +1 inimigo por nível"),
        PassiveCard(PassiveCardId.ARC_CONDUCTOR, "Bobina de Arco", CardCategory.ELEMENTAL, "Ataques disparam raios em cadeia"),
        PassiveCard(PassiveCardId.RAPID_TRIGGER, "Gatilho Leve", CardCategory.OFFENSE, "+18% velocidade de ataque por nível"),
        PassiveCard(PassiveCardId.LETHAL_CRIT, "Mira Letal", CardCategory.OFFENSE, "+18% chance de crítico (2x dano) por nível"),
        PassiveCard(PassiveCardId.SONIC_BLADE, "Lâmina Sônica", CardCategory.OFFENSE, "Golpes melee lançam ondas cortantes"),
        PassiveCard(PassiveCardId.MIRROR_SHIELD, "Placas Orbitais", CardCategory.DEFENSE, "Gera até 3 escudos orbitais regenerativos"),
        PassiveCard(PassiveCardId.REACTIVE_ARMOR, "Armadura PEM", CardCategory.DEFENSE, "Solta pulso atordoante ao sofrer dano"),
        PassiveCard(PassiveCardId.DASH_NOVA, "Propulsor de Choque", CardCategory.UTILITY, "Dash libera onda de choque e corta balas"),
        PassiveCard(PassiveCardId.VAMPIRIC_CORE, "Sifão Vital", CardCategory.DEFENSE, "Abates têm chance de restaurar +1 HP"),
        PassiveCard(PassiveCardId.SCRAP_MAGNET, "Imã de Sucata", CardCategory.UTILITY, "Puxa energia de longe e dá +Sucata por abate"),
        PassiveCard(PassiveCardId.ENERGY_REACTOR, "Reator Auxiliar", CardCategory.UTILITY, "+35 Energia Máx. e recarga de escudo rápida"),
        PassiveCard(PassiveCardId.PROXIMITY_LAYER, "Dispensador de Minas", CardCategory.UTILITY, "Planta minas explosivas automaticamente")
    )

    fun byId(id: PassiveCardId): PassiveCard = allCards.first { it.id == id }

    fun rollDraftOptions(currentLevels: Map<PassiveCardId, Int>, count: Int = 3): List<PassiveCard> {
        val available = allCards.filter { (currentLevels[it.id] ?: 0) < it.maxLevel }
        return available.shuffled().take(count)
    }
}
