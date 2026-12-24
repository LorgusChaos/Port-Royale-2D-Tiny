package com.portroyale.tiny.economy

import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.factions.GOLD_PER_REPUTATION_POINT
import com.portroyale.tiny.factions.REPUTATION_MAX
import com.portroyale.tiny.factions.REPUTATION_MIN
import com.portroyale.tiny.factions.RIVAL_PENALTY_RATIO
import com.portroyale.tiny.factions.ReputationTier
import com.portroyale.tiny.factions.STANDING_FOR_REBUILDING
import com.portroyale.tiny.factions.reputationTier
import com.portroyale.tiny.ships.ShipCondition
import com.portroyale.tiny.ships.ShipType
import com.portroyale.tiny.ships.ShipTypes
import com.portroyale.tiny.ships.effectiveMaxDamage
import com.portroyale.tiny.ships.effectiveManeuverability
import com.portroyale.tiny.ships.effectiveMinDamage
import com.portroyale.tiny.ships.effectiveSpeed

/** What adding up many small parts of a point of standing may be short by. */
private const val ROUNDING = 0.001f

// TODO balance: bumped for testing so Brigantine/Galleon are affordable without a long grind;
// revisit for real economy balance once the core loop is confirmed working.
class Player(var gold: Int = 10000) {
    var ship: ShipType = ShipTypes.SLOOP
        private set

    /** Every hull the player owns, including the one currently being sailed (see [activeShipId]
     *  and OwnedShip) - a fleet roster, distinct from [ship] which stays a plain ShipType/
     *  ShipCondition pair so the many existing call sites reading player.ship didn't need to
     *  change when fleet ownership was added. */
    val ownedShips = mutableListOf(OwnedShip(1, "Sloop", ShipTypes.SLOOP, ""))
    var activeShipId: Int = 1
        private set

    /** Stands in for [condition] only while [activeShipId] points at no real hull - i.e. after
     *  [castAdrift], which leaves the player with no OwnedShip to carry it. */
    private val longboatCondition = ShipCondition(ShipTypes.LONGBOAT.maxHull)

    /** Wear and upgrades of the hull being sailed right now - deliberately a *view* onto the
     *  active OwnedShip's own ShipCondition, not a second object holding the same kind of data.
     *  While the two were separate, upgrades bought here never reached the hull (so a captain
     *  later given that ship sailed it unupgraded), and boarding reset them to zero while also
     *  silently handing out a free full repair and hull scrub. One condition per hull means the
     *  two can no longer disagree - the invariant OwnedShip's own docs already claimed. */
    val condition: ShipCondition
        get() = ownedShips.find { it.id == activeShipId }?.condition ?: longboatCondition

    val cargo = linkedMapOf<Good, Int>().apply {
        Good.entries.forEach { put(it, 0) }
    }

    val reputation = mutableMapOf<Faction, Int>().apply {
        Faction.entries.forEach { put(it, 0) }
    }

    /** Sub-point reputation carried between sales - see [recordSale]. Always in (-1, 1); kept
     *  apart from [reputation] so the visible number stays a plain Int for the UI and for every
     *  save written so far. */
    val reputationRemainder = mutableMapOf<Faction, Float>()

    /** Only ports the player has actually bought a warehouse in get an entry - see
     *  [warehouseAt]/[buyWarehouse]. */
    val warehouses = mutableMapOf<String, Warehouse>()

    /** At most one outstanding loan at a time - see economy/Loan.kt and FortressUI. */
    var loan: Loan? = null

    /** Hired captains running their own A<->B trade routes - see economy/Captain.kt,
     *  FleetSimulation, and TavernUI. */
    val captains = mutableListOf<Captain>()

    val cargoCapacity: Int get() = ship.cargoCapacity
    val cargoUsed: Int get() = cargo.values.sum()

    val effectiveMaxHull: Int get() = ship.maxHull
    val effectiveMinDamage: Int get() = effectiveMinDamage(ship, condition)
    val effectiveMaxDamage: Int get() = effectiveMaxDamage(ship, condition)
    val effectiveManeuverability: Int get() = effectiveManeuverability(ship, condition)
    val effectiveSpeed: Float get() = effectiveSpeed(ship, condition)

    // Every action below checks its own `can...` and answers whether it went through, changing
    // nothing when it did not. A port screen checks when it is drawn and acts when a button is
    // pressed - possibly much later, after a captain has spent from the same purse - so the
    // check on the screen is only a hint; this is the rule (REVIEW.md, finding 17).

    fun canBuy(price: Int): Boolean = gold >= price && cargoUsed < cargoCapacity

    fun buy(good: Good, price: Int): Boolean {
        if (!canBuy(price)) return false
        gold -= price
        cargo[good] = (cargo[good] ?: 0) + 1
        return true
    }

    fun canSell(good: Good): Boolean = (cargo[good] ?: 0) > 0

    fun sell(good: Good, price: Int): Boolean {
        if (!canSell(good)) return false
        gold += price
        cargo[good] = (cargo[good] ?: 0) - 1
        return true
    }

    /** Takes up to [units] of [good] aboard as far as the hold has room, and answers how many
     *  went aboard - a find at sea is not paid for, so what does not fit is simply left
     *  (REVIEW.md, finding 8). */
    fun takeAboard(good: Good, units: Int): Int {
        val taken = units.coerceAtMost(cargoCapacity - cargoUsed).coerceAtLeast(0)
        if (taken > 0) cargo[good] = (cargo[good] ?: 0) + taken
        return taken
    }

    /** Affordable, and the hold fits the new hull - cargo lives on the player, so a smaller ship
     *  would sail with more aboard than it can carry; the same rule as [canBoardShip]
     *  (REVIEW.md, finding 3). */
    fun canBuyShip(shipType: ShipType): Boolean = gold >= shipType.price && cargoFitsOn(shipType)

    private fun nextShipId(): Int = (ownedShips.maxOfOrNull { it.id } ?: 0) + 1

    /** Buys a new hull and boards it immediately - the ship being left behind is NOT discarded,
     *  it docks here instead (see FleetDockUI for renaming/re-crewing it later). The new hull
     *  arrives pristine because it is a brand new OwnedShip carrying its own fresh condition,
     *  not because anything is reset here. */
    fun buyShip(shipType: ShipType, name: String, currentPort: String): Boolean {
        if (!canBuyShip(shipType)) return false
        gold -= shipType.price
        ownedShips.find { it.id == activeShipId }?.dockedAt = currentPort
        val newShip = OwnedShip(nextShipId(), name.ifBlank { shipType.name }, shipType, currentPort)
        ownedShips.add(newShip)
        activeShipId = newShip.id
        ship = shipType
        return true
    }

    /** Whether the hold would still fit if the player moved onto this class of ship - see
     *  [canBoardShip]. Exposed so the dock can say WHY a swap is refused. */
    fun cargoFitsOn(shipType: ShipType): Boolean = cargoUsed <= shipType.cargoCapacity

    /** Swaps which owned ship the player is actively sailing - only valid for a ship idle and
     *  docked at [currentPort] (see FleetDockUI), and only when the hold actually fits: cargo
     *  lives on the player, not the hull, so boarding a smaller ship with a full hold would
     *  otherwise leave more cargo aboard than the ship can carry. Refusing is deliberate -
     *  quietly throwing the excess overboard would destroy goods the player paid for. */
    fun canBoardShip(shipId: Int, currentPort: String): Boolean {
        if (shipId == activeShipId) return false
        val target = ownedShips.find { it.id == shipId } ?: return false
        if (target.dockedAt != currentPort) return false
        return cargoFitsOn(target.shipType)
    }

    /** Boards [shipId], carrying that hull's OWN wear and upgrades with it - see [condition].
     *  Nothing is reset: a battered ship is still battered, an upgraded one still upgraded. */
    fun boardShip(shipId: Int, currentPort: String): Boolean {
        if (!canBoardShip(shipId, currentPort)) return false
        val target = ownedShips.find { it.id == shipId } ?: return false
        ownedShips.find { it.id == activeShipId }?.dockedAt = currentPort
        activeShipId = target.id
        ship = target.shipType
        return true
    }

    fun canRenameShip(shipId: Int): Boolean = ownedShips.any { it.id == shipId }
    fun renameShip(shipId: Int, name: String) {
        if (name.isBlank()) return
        ownedShips.find { it.id == shipId }?.name = name
    }

    /**
     * Strips the player to the ship's boat after a lost battle: the hull is gone from the fleet
     * outright, the hold is empty and the purse is empty.
     *
     * Everything personal, in other words - and nothing else. Warehouses keep what was stored in
     * them and the rest of the fleet goes on trading, which is deliberate: a merchant's standing
     * capital is not aboard whichever ship he happens to be sailing, and pirates in open water
     * cannot rob a warehouse in Havana. What that leaves is a game whose late-game stake sits
     * with the fleet rather than with the player's own hull - see
     * Project design/10-game-vision.md §12.2.
     *
     * See ShipTypes.LONGBOAT and PortRoyaleGame.finishCombat's DEFEAT handling.
     */
    fun castAdrift() {
        gold = 0
        Good.entries.forEach { cargo[it] = 0 }
        ownedShips.removeAll { it.id == activeShipId }
        activeShipId = -1
        ship = ShipTypes.LONGBOAT
        longboatCondition.resetFor(ship.maxHull)
    }

    fun canUpgradeCannons(): Boolean = condition.cannonUpgradeCost()?.let { gold >= it } ?: false
    fun upgradeCannons(): Boolean {
        if (!canUpgradeCannons()) return false
        val cost = condition.cannonUpgradeCost() ?: return false
        gold -= cost
        condition.cannonLevel++
        return true
    }

    fun canUpgradeOars(): Boolean = condition.oarUpgradeCost()?.let { gold >= it } ?: false
    fun upgradeOars(): Boolean {
        if (!canUpgradeOars()) return false
        val cost = condition.oarUpgradeCost() ?: return false
        gold -= cost
        condition.oarLevel++
        return true
    }

    fun canUpgradeSails(): Boolean = condition.sailUpgradeCost()?.let { gold >= it } ?: false
    fun upgradeSails(): Boolean {
        if (!canUpgradeSails()) return false
        val cost = condition.sailUpgradeCost() ?: return false
        gold -= cost
        condition.sailLevel++
        return true
    }

    fun canCleanHull(): Boolean = condition.fouling > 0f && gold >= condition.cleanCost()
    fun cleanHull(): Boolean {
        if (!canCleanHull()) return false
        gold -= condition.cleanCost()
        condition.fouling = 0f
        return true
    }

    fun canRepair(): Boolean = condition.currentHull < effectiveMaxHull && gold >= condition.repairCost(effectiveMaxHull)
    fun repair(): Boolean {
        if (!canRepair()) return false
        gold -= condition.repairCost(effectiveMaxHull)
        condition.currentHull = effectiveMaxHull
        return true
    }

    fun warehouseAt(portName: String): Warehouse? = warehouses[portName]

    fun canBuyWarehouse(portName: String): Boolean = warehouses[portName] == null && gold >= WAREHOUSE_PURCHASE_PRICE
    fun buyWarehouse(portName: String): Boolean {
        if (!canBuyWarehouse(portName)) return false
        gold -= WAREHOUSE_PURCHASE_PRICE
        warehouses[portName] = Warehouse()
        return true
    }

    fun canExpandWarehouse(portName: String): Boolean {
        val cost = warehouses[portName]?.expansionCost() ?: return false
        return gold >= cost
    }
    fun expandWarehouse(portName: String): Boolean {
        if (!canExpandWarehouse(portName)) return false
        val warehouse = warehouses[portName] ?: return false
        val cost = warehouse.expansionCost() ?: return false
        gold -= cost
        warehouse.level++
        return true
    }

    fun canStoreGood(portName: String, good: Good): Boolean {
        val warehouse = warehouses[portName] ?: return false
        return (cargo[good] ?: 0) > 0 && warehouse.goodsUsed < warehouse.capacity
    }
    fun storeGood(portName: String, good: Good): Boolean {
        if (!canStoreGood(portName, good)) return false
        val warehouse = warehouses[portName] ?: return false
        cargo[good] = (cargo[good] ?: 0) - 1
        warehouse.goods[good] = (warehouse.goods[good] ?: 0) + 1
        return true
    }

    fun canWithdrawGood(portName: String, good: Good): Boolean {
        val warehouse = warehouses[portName] ?: return false
        return (warehouse.goods[good] ?: 0) > 0 && cargoUsed < cargoCapacity
    }
    fun withdrawGood(portName: String, good: Good): Boolean {
        if (!canWithdrawGood(portName, good)) return false
        val warehouse = warehouses[portName] ?: return false
        warehouse.goods[good] = (warehouse.goods[good] ?: 0) - 1
        cargo[good] = (cargo[good] ?: 0) + 1
        return true
    }

    fun canStoreGold(portName: String, amount: Int): Boolean =
        warehouses[portName] != null && gold >= amount
    fun storeGold(portName: String, amount: Int): Boolean {
        if (!canStoreGold(portName, amount)) return false
        val warehouse = warehouses[portName] ?: return false
        gold -= amount
        warehouse.gold += amount
        return true
    }

    fun canWithdrawGold(portName: String, amount: Int): Boolean = (warehouses[portName]?.gold ?: 0) >= amount
    fun withdrawGold(portName: String, amount: Int): Boolean {
        if (!canWithdrawGold(portName, amount)) return false
        val warehouse = warehouses[portName] ?: return false
        warehouse.gold -= amount
        gold += amount
        return true
    }

    fun canTakeLoan(): Boolean = loan == null
    fun takeLoan(offer: LoanOffer, faction: Faction, currentGameMinutes: Float): Boolean {
        if (!canTakeLoan()) return false
        gold += offer.principal
        loan = Loan(
            faction = faction,
            principal = offer.principal,
            repayAmount = offer.repayAmount,
            takenAtGameMinutes = currentGameMinutes,
            deadlineGameMinutes = currentGameMinutes + offer.termGameMinutes
        )
        return true
    }

    /**
     * The overdue rule: once the deadline has passed, the debt doubles - once - and the lender's
     * navy turns on the player. Answers the loan at the moment it goes overdue, so the game can
     * say so, and null every other time. Moved here out of PortRoyaleGame so the rule has a test
     * (REVIEW.md, finding 42).
     */
    fun checkLoanDeadline(currentGameMinutes: Float): Loan? {
        val current = loan ?: return null
        if (current.overdue || currentGameMinutes < current.deadlineGameMinutes) return null
        current.overdue = true
        current.repayAmount *= 2
        reputation[current.faction] = REPUTATION_MIN
        return current
    }

    fun canRepayLoan(): Boolean {
        val current = loan ?: return false
        return gold >= current.repayAmount
    }
    fun repayLoan(): Boolean {
        if (!canRepayLoan()) return false
        val current = loan ?: return false
        gold -= current.repayAmount
        loan = null
        return true
    }

    fun reputationTier(faction: Faction): ReputationTier = reputationTier(reputation[faction] ?: 0)

    fun adjustReputation(faction: Faction, delta: Int) {
        val current = reputation[faction] ?: 0
        reputation[faction] = (current + delta).coerceIn(REPUTATION_MIN, REPUTATION_MAX)
    }

    /**
     * Books a completed sale of [revenue] gold in a port owned by [sellerFaction]: that faction
     * gains standing, the other three lose a [RIVAL_PENALTY_RATIO]-times smaller amount. This is
     * the whole of M14's faction conflict - selling to one power is, by itself, trading against
     * the others, so no record of where a good was *bought* is needed anywhere.
     *
     * Reputation is driven by gold, not by units, so a cargo of silver counts for more than the
     * same hold full of wood. Buying moves nothing: only a sale takes a side.
     *
     * Called by the market screen for the player's own sales and by FleetSimulation for a hired
     * captain's, so delegating trade cannot be used to dodge its consequences.
     */
    fun recordSale(sellerFaction: Faction?, revenue: Int) {
        if (revenue <= 0) return
        val gain = revenue / GOLD_PER_REPUTATION_POINT
        val penalty = gain / RIVAL_PENALTY_RATIO
        for (faction in Faction.entries) {
            applyReputationDelta(faction, if (faction == sellerFaction) gain else -penalty)
        }
    }

    /**
     * Books the player's part in rebuilding a plundered town: [share] of all the wood it asked for,
     * as [MarketState.onSell] reports it. The town's owner is the better disposed for it, and nobody
     * else minds.
     */
    fun recordHelp(owner: Faction?, share: Float) {
        if (owner == null || share <= 0f) return
        applyReputationDelta(owner, share * STANDING_FOR_REBUILDING)
    }

    /** Applies a fractional reputation change, carrying the leftover to the next sale. Without
     *  this a 500g sale would round to zero and small hand-made trades would count for nothing
     *  at all, while a captain's bulk sale counted fully. */
    private fun applyReputationDelta(faction: Faction, delta: Float) {
        val carried = (reputationRemainder[faction] ?: 0f) + delta
        // Truncates toward zero, so the remainder keeps delta's sign - but a hair short of a whole
        // point is a whole point, or twenty-five parts of five would come to four.
        val whole = (carried + if (carried > 0f) ROUNDING else -ROUNDING).toInt()
        reputationRemainder[faction] = carried - whole
        if (whole != 0) adjustReputation(faction, whole)
    }

    /** Resets to a fresh captain's starting state, for New Game. */
    fun reset() {
        gold = 10000
        ship = ShipTypes.SLOOP
        Good.entries.forEach { cargo[it] = 0 }
        Faction.entries.forEach { reputation[it] = 0 }
        reputationRemainder.clear()
        warehouses.clear()
        loan = null
        captains.clear()
        ownedShips.clear()
        // The replacement Sloop brings its own pristine condition, which [condition] then
        // resolves to - there is nothing left over from the old hull to reset.
        ownedShips.add(OwnedShip(1, "Sloop", ShipTypes.SLOOP, ""))
        activeShipId = 1
        longboatCondition.resetFor(ShipTypes.LONGBOAT.maxHull)
    }

    /** Overwrites state from a loaded save, bypassing the buy/sell gold accounting. Ship
     *  condition (hull/fouling/upgrades) and reputation are restored separately by the caller,
     *  since they come from the same save data but aren't part of this method's existing
     *  parameter shape. Condition specifically must be restored AFTER [loadFleet] - it now
     *  lives on the active OwnedShip (see [condition]), which does not exist until the roster
     *  is in place. */
    fun loadState(gold: Int, ship: ShipType, cargo: Map<Good, Int>) {
        this.gold = gold
        this.ship = ship
        Good.entries.forEach { this.cargo[it] = cargo[it] ?: 0 }
        Faction.entries.forEach { reputation[it] = 0 }
        reputationRemainder.clear()
    }

    /** Restores the fleet roster from a save - see SaveManager.resolveOwnedShips. Falls back to
     *  a single Sloop matching [ship] if the save predates fleet ownership (or somehow ends up
     *  with no ship at all), so an old save can't leave the player with no hull to stand on. */
    fun loadFleet(ownedShips: List<OwnedShip>, activeShipId: Int) {
        this.ownedShips.clear()
        if (ownedShips.isEmpty()) {
            this.ownedShips.add(OwnedShip(1, ship.name, ship, ""))
            this.activeShipId = 1
        } else {
            this.ownedShips.addAll(ownedShips)
            this.activeShipId = activeShipId
        }
    }
}
