package com.cinzaechumbo.game

enum class CardCategory(val label: String, val accentColor: Int) {
    OFFENSE("OFENSIVA", 0xFFFF9800.toInt()),
    ELEMENTAL("ELEMENTAL", 0xFF29B6F6.toInt()),
    DEFENSE("DEFESA", 0xFF66BB6A.toInt()),
    UTILITY("UTILIDADE", 0xFFAB47BC.toInt())
}

enum class PassiveCardId {
    INCENDIARY_AMMO,     // Chance de incendiar inimigos em todos os ataques
    CRYO_AMMO,           // Chance de congelar/retardar inimigos
    SHRAPNEL_ROUNDS,     // Tiros soltam estilhaços ao atingir
    SPLIT_BARREL,        // Adiciona projéteis extras em leque
    PIERCING_ROUNDS,     // Projéteis atravessam múltiplos inimigos
    ARC_CONDUCTOR,       // Ataques saltam raios elétricos para inimigos próximos
    RAPID_TRIGGER,       // +18% cadência de tiro por nível
    LETHAL_CRIT,         // +18% chance de dano crítico duplo por nível
    SONIC_BLADE,         // Armas corpo-a-corpo disparam ondas cortantes e refletem balas
    MIRROR_SHIELD,       // Escudo orbital permanente que bloqueia e reflete balas
    REACTIVE_ARMOR,      // Libera pulso PEM automático ao perder escudo
    DASH_NOVA,           // Esquivar (Dash) solta explosão/onda atordoante
    VAMPIRIC_CORE,       // Chance de curar +1 HP ao abater inimigos
    SCRAP_MAGNET,        // Atrai orbes de energia de longe e gera +Sucata
    ENERGY_REACTOR,      // +30 Energia Máxima e +50% regeneração de escudo
    PROXIMITY_LAYER      // Planta mina automática a cada 4 segundos em combate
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
