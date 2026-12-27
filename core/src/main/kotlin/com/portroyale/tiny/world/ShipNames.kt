package com.portroyale.tiny.world

import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.factions.Faction

/**
 * What ships are called: each flag's merchantmen and warships by the names they really bore, or might
 * have, and pirates by theirs.
 *
 * Plain letters only, like the names of the ports. No name begins with an article, because the game
 * speaks of "the Santa Rosa" and "the Belle Etoile" alike. No name is in two lists: when one is told of
 * in a tavern, it says by itself what sort of ship it was.
 */
object ShipNames {

    private val MERCHANTMEN = mapOf(
        Faction.SPAIN to listOf(
            "Santa Rosa", "San Felipe", "Santa Ana", "San Cristobal", "Santa Barbara", "San Antonio", "Santa Lucia",
            "San Nicolas", "Santa Clara", "San Pedro", "Santa Teresa", "San Rafael", "Santa Catalina", "San Miguel",
            "Paloma", "Golondrina", "Esperanza", "Buena Fortuna", "Santa Ines", "San Lorenzo", "Santo Tomas",
            "Santa Margarita", "San Esteban", "San Andres", "Santa Cruz", "San Geronimo", "Santa Isabel", "San Marcos"
        ),
        Faction.ENGLAND to listOf(
            "Speedwell", "Swallow", "Hopewell", "Mary Ann", "Good Intent", "Elizabeth", "Prosperity", "Endeavour",
            "Sarah", "Unity", "Patience", "Rebecca", "Bonaventure", "Friendship", "Charming Molly", "Olive Branch",
            "Primrose", "Margaret", "Nightingale", "Dolphin", "Betsy", "Industry", "Experiment", "Susannah",
            "Good Hope", "Happy Return", "Providence", "Two Sisters"
        ),
        Faction.FRANCE to listOf(
            "Esperance", "Fortune", "Saint Louis", "Marie Anne", "Belle Etoile", "Colombe", "Sirene", "Aimable Rose",
            "Saint Jean", "Jeanne Elisabeth", "Bonne Aventure", "Saint Michel", "Hirondelle", "Perle", "Angelique",
            "Concorde", "Marguerite", "Saint Paul", "Abeille", "Aurore", "Deux Freres", "Jeune Marie", "Constance",
            "Bon Voyage"
        ),
        Faction.NETHERLANDS to listOf(
            "Eendracht", "Liefde", "Vrijheid", "Goede Hoop", "Gouden Leeuw", "Halve Maan", "Witte Zwaan",
            "Juffrouw Anna", "Vrede", "Trouw", "Hollandia", "Rozenboom", "Zeepaard", "Maria Elisabeth", "Bruinvis",
            "Groene Draak", "Blauwe Duif", "Jonge Willem", "Vergulde Zon", "Vogel Struis", "Zeelust", "Bonte Koe"
        )
    )

    private val WARSHIPS = mapOf(
        Faction.SPAIN to listOf(
            "San Martin", "Santiago", "Conquistador", "Santisimo Sacramento", "Rey Carlos", "San Jose", "Glorioso",
            "Invencible", "Real Felipe", "Princesa", "Galicia", "San Juan Bautista", "Castilla", "Leon"
        ),
        Faction.ENGLAND to listOf(
            "Assistance", "Falcon", "Jersey", "Kingfisher", "Lion", "Tiger", "Swiftsure", "Defiance", "Foresight",
            "Greyhound", "Dreadnought", "Hampshire", "Monmouth", "Centurion"
        ),
        Faction.FRANCE to listOf(
            "Soleil Royal", "Hardi", "Foudroyant", "Triomphant", "Intrepide", "Superbe", "Terrible", "Vaillant",
            "Dauphin", "Courageux", "Tonnant", "Renommee", "Hermine", "Fougueux"
        ),
        Faction.NETHERLANDS to listOf(
            "Zeven Provincien", "Wapen van Utrecht", "Hollandse Tuin", "Gelderland", "Dordrecht", "Brederode",
            "Walcheren", "Overijssel", "Prins Maurits", "Oranje", "Staten Generaal", "Stad Haarlem", "Zeeridder", "Leiden"
        )
    )

    private val PIRATES = listOf(
        "Raven", "Black Joke", "Revenge", "Ranger", "Fancy", "Royal Fortune", "Whydah", "Flying Dragon",
        "Night Rambler", "Red Hand", "Sea Wolf", "Widowmaker", "Merry Christmas", "Rover", "Barracuda", "Black Swan",
        "Vulture", "Storm Petrel", "Scorpion", "Satisfaction", "Bachelor's Delight", "Happy Delivery", "Golden Fleece",
        "Vengeance", "Cormorant", "Sea Devil", "Gallows Bird", "Harpy", "Sea Serpent", "Tempest", "Grey Ghost",
        "Last Penny", "Hangman's Due", "Black Rose"
    )

    internal val ALL: List<String> get() = MERCHANTMEN.values.flatten() + WARSHIPS.values.flatten() + PIRATES

    private fun poolFor(role: AiShipRole, flag: Faction?): List<String> = when (role) {
        AiShipRole.PIRATE -> PIRATES
        AiShipRole.TRADE -> MERCHANTMEN[flag] ?: PIRATES
        AiShipRole.MILITARY -> WARSHIPS[flag] ?: PIRATES
    }

    /** A name for a new ship that none of [taken] bears. With every name of her kind afloat at once she is
     *  the second to bear hers, or the third. */
    fun pick(role: AiShipRole, flag: Faction?, taken: Set<String>): String {
        val pool = poolFor(role, flag)
        var number = 1
        while (true) {
            val free = pool.map { if (number == 1) it else "$it ${"I".repeat(number)}" }.filter { it !in taken }
            if (free.isNotEmpty()) return GameRandom.pick(free)
            number++
        }
    }
}
