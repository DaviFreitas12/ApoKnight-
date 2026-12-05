package com.cinzaechumbo.game

enum class CardCategory(val label: String, val accentColor: Int) {
    AMMO("MUNIÇÃO", 0xFFFF9800.toInt()),
    TACTICAL("TÁTICA", 0xFF29B6F6.toInt()),
    TECH("TECNOLOGIA", 0xFFAB47BC.toInt()),
    SURVIVAL("SOBREVIVÊNCIA", 0xFF66BB6A.toInt())
}

enum class CardEffectId {
    INCENDIARY_ROUNDS,
    SHRAPNEL_SHOT,
    TRIPLE_BARREL,
    PIERCING_CORE,
    CRYO_ROUNDS,
    BERSERK_FURY,
    SONIC_SLASH,
    OVERCLOCK,
    EMP_PULSE,
    SCRAP_BARRIER,
    MIRROR_SHIELD,
    PROXIMITY_MINE,
    BLOOD_SIPHON,
    SCRAP_MAGNET,
    QUICK_CYCLE,
    ENERGY_SIPHON,
    BULLET_NOVA,
    UNSTABLE_NOVA
}

data class DeckCard(
    val id: CardEffectId,
    val name: String,
    val cost: Int,
    val category: CardCategory,
    val shortDesc: String
)

object CardCatalog {
    val allCards: List<DeckCard> = listOf(
        DeckCard(CardEffectId.INCENDIARY_ROUNDS, "Chumbo Incendiário", 20, CardCategory.AMMO, "12 tiros queimam inimigos"),
        DeckCard(CardEffectId.SHRAPNEL_SHOT, "Estilhaço", 25, CardCategory.AMMO, "8 tiros soltam 3 fragmentos"),
        DeckCard(CardEffectId.TRIPLE_BARREL, "Disparo Triplo", 30, CardCategory.AMMO, "7 ataques em leque triplo"),
        DeckCard(CardEffectId.PIERCING_CORE, "Núcleo Perfurante", 20, CardCategory.AMMO, "10 tiros atravessam alvos"),
        DeckCard(CardEffectId.CRYO_ROUNDS, "Chumbo Criogênico", 20, CardCategory.AMMO, "10 tiros congelam e retardam"),
        DeckCard(CardEffectId.BERSERK_FURY, "Fúria Bélica", 30, CardCategory.AMMO, "+55% de dano por 5.5s"),
        DeckCard(CardEffectId.SONIC_SLASH, "Lâmina Sônica", 25, CardCategory.TACTICAL, "5 golpes lançam onda cortante"),
        DeckCard(CardEffectId.OVERCLOCK, "Sobrecarga", 30, CardCategory.TECH, "+80% cadência e vel. por 5s"),
        DeckCard(CardEffectId.EMP_PULSE, "Pulso PEM", 35, CardCategory.TECH, "Atordoa área e limpa balas"),
        DeckCard(CardEffectId.SCRAP_BARRIER, "Barreira de Sucata", 25, CardCategory.SURVIVAL, "+2 Escudo e 2 placas orbitais"),
        DeckCard(CardEffectId.MIRROR_SHIELD, "Escudo Espelho", 30, CardCategory.SURVIVAL, "Reflete balas inimigas por 4.5s"),
        DeckCard(CardEffectId.PROXIMITY_MINE, "Mina de Sucata", 20, CardCategory.TACTICAL, "Planta mina explosiva no chão"),
        DeckCard(CardEffectId.BLOOD_SIPHON, "Sifão Vital", 30, CardCategory.SURVIVAL, "Abates curam +1 HP por 6s"),
        DeckCard(CardEffectId.SCRAP_MAGNET, "Garimpo Bélico", 25, CardCategory.SURVIVAL, "Abates rendem +3 Sucata por 8s"),
        DeckCard(CardEffectId.QUICK_CYCLE, "Recarga Tática", 15, CardCategory.TACTICAL, "Troca a mão e zera Dash"),
        DeckCard(CardEffectId.ENERGY_SIPHON, "Dreno de Escudo", 10, CardCategory.TECH, "-2 Escudo por +45 Energia"),
        DeckCard(CardEffectId.BULLET_NOVA, "Chuva de Chumbo", 35, CardCategory.TACTICAL, "Dispara espiral de 18 projéteis"),
        DeckCard(CardEffectId.UNSTABLE_NOVA, "Nova Instável", 40, CardCategory.TECH, "Explosão massiva ao redor")
    )

    fun createStarterDeck(heroId: HeroId): MutableList<DeckCard> {
        val base = mutableListOf(
            allCards.first { it.id == CardEffectId.INCENDIARY_ROUNDS },
            allCards.first { it.id == CardEffectId.SHRAPNEL_SHOT },
            allCards.first { it.id == CardEffectId.SCRAP_BARRIER },
            allCards.first { it.id == CardEffectId.EMP_PULSE },
            allCards.first { it.id == CardEffectId.OVERCLOCK },
            allCards.first { it.id == CardEffectId.SONIC_SLASH }
        )
        when (heroId) {
            HeroId.SCAVENGER -> base.add(allCards.first { it.id == CardEffectId.PROXIMITY_MINE })
            HeroId.PYROMANCER -> base.add(allCards.first { it.id == CardEffectId.UNSTABLE_NOVA })
            HeroId.TECHNOPATH -> base.add(allCards.first { it.id == CardEffectId.MIRROR_SHIELD })
        }
        return base
    }

    fun rollDraftOptions(count: Int = 3): List<DeckCard> {
        return allCards.shuffled().take(count)
    }
}
