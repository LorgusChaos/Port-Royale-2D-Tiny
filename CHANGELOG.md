# Changelog

## [0.4.6.3] - 2026-12-27

A living world, the other two parts of it (M17c and M17d): ships somebody could know by name, fights one can
see, and a siege that looks like one.

### Added
- **Every ship has a name and a temper**, both hers until she sinks. How bold her captain is says whom she falls
  on and when she breaks off, how persistent says how long she stays after a ship that runs. Her name and what
  sort of ship she is show under the cursor.
- **Fights between ships of the world take their time**: broadsides, smoke, a bar of what is left of each ship,
  and from afar a pair of crossed cutlasses. They are heard, louder the nearer the player is, at any speed.
- **Any ship may break off** and go to be mended: pirates to the lair, warships and merchantmen into harbour,
  the player's captains into the nearest one.
- **The player can take a pirate off a merchantman's hands**; her flag thinks the better of them for it.
- **Wrecks.** What a sunk ship had aboard floats for five minutes, for whoever comes first. A barrel among the
  planks says that there is something to be had; bare planks are only planks.
- **Famous pirates.** One who has sunk three ships is worth three times as much, and the taverns say who she is,
  what she is like and where she was last seen. They also tell who sank whom.
- **Pirates lie across the way in.** A town is besieged by five of them, each at a post of her own: an arc off a
  coast, a ring round a small island, two rows in a narrow bay. One goes out after whatever comes too near, and
  straight back; when one is lost the others close the gap.
- **The squadron comes together.** Two warships gather some way off and go in at the nearest pirate. Her
  neighbours come to help and the rest hold the entrance. A beaten warship is mended in another port of her flag.
- **The storm is fought out.** The pirates draw up before the town and fire on it, and its fort fires back, for
  half a minute to a minute. A bar over the roofs shows what is left of the walls. The harbour is no refuge for
  those who fight there: the player may take on any of the pirates, for the usual thanks.
- **A plundered town burns and smokes** until it has rebuilt.
- Warships put into harbour at either end of their rounds, and help a besieged town they are caught in.

### Changed
- **Enemies take notice of each other wherever they meet.** Those who come alongside fight, even on the way home
  or resting from a chase; the battered, the laden and the outnumbered give an enemy a wide berth; nobody goes
  alone for a whole band, and a band stands by one of its own.
- **Ships go round each other** instead of shoving past, and one at anchor stays where she is.
- **Slip away from a fight and you see it.** The player's ship makes off by herself for two or three hulls and goes
  on with her course, while the enemy sees to her rigging.
- Pirates and hostile warships come after the player and their captains round headlands and islands.
- A cautious pirate of the player's own class comes up and asks, "Fight" or "Sail On". The window was there
  before, and nobody had ever seen it.
- A lost ship is replaced after some minutes, out of a harbour, the lair or from beyond the chart, and not at once.
- Sinking a merchantman costs 12 in standing instead of 8, and pays 60 to 180 gold instead of 120 every time.
- A sailor picked up at sea wants to go to the home port of the ship that was lost.
- A save keeps all of it: names, fights, wrecks, the posts and the stage of a siege. Those of 0.4.6.2 open.

### Fixed
- Eight small islets were missing from the chart that ships sail by, four of them altogether, so that ships
  crossed them. They are land now.

### Removed
- The thirty random places at sea with a bottle, a chest or a castaway. What there is to find lies where a ship
  went down.

## [0.4.6.2] - 2026-12-24

A living world, the first two parts of it (M17a and M17b): trade that leaves traces, and raids with a
cause and a consequence.

### Added
- **Towns make and use goods of their own.** Every port has a store of every good, filled by what the
  town makes and emptied by what it uses, each going up and down by itself; what comes and goes by sea
  moves the same stores. Towns come in three sizes, and a big one swallows more before its price gives.
- **Merchantmen carry real cargo.** There is one to a port. Each takes a good from where it is cheap to
  where it is dear, turns in to the town and out of sight, lands it - the good rises over the roofs -
  and comes out with another. One that is sunk is a cargo that never arrives.
- **News in the tavern.** "Ask around" tells up to three true things: what the pirates are about, where
  something has run out, a glut, a bad year, a cargo that was lost.
- **Sieges.** Pirates go where trade has been brisk. They lie off a town until its warships drive them
  away, its own guns beat them back, or they carry off its three richest stores - and then it rebuilds,
  and pays the top price for wood until it has enough. Meanwhile nothing sails from there, and
  merchantmen on their way turn back.
- A ring round the ship the player is hunting.

### Changed
- **The world runs as a whole or stands as a whole.** In port, in the journal and under every window of
  the HUD the sea goes on, in port at 1x; in menus, on pause, in a fight and while there is a message to
  read, all of it stands.
- Two goods under each port on the map, the dearest and the cheapest; a bold frame says the store is
  nearly empty, or nearly full.
- Saving and loading is the same as pausing: a save made in port loads in port, unread messages and the
  game's speed come back.
- **The hunt goes round the land.** A ship sent after another is steered by the route finder like any
  other voyage, and is told when the prey has got away, reached port or been sunk by somebody else.
- A window tells of a raid only if it is the player's business: near by, on the route of one of their
  captains, or at a town where they keep a warehouse. The taverns tell of the rest.
- The land/sea mask is made from the painted map by a script (`tools/art/land_mask.py`), and a test
  compares the two.

### Fixed
- **Ships sailed over the beach.** The mask was a little smaller than the painted land along most of the
  coast, and the tip of every other cape was open water to a ship.
- Ships no longer lie against a harbour's shore, nor against a coast with the player near by.
- A pirate running from the player ran up against the edge of the map and crawled along it.
- A captain given another far port on the way home stays on the course he is on, instead of being
  somewhere else on the map in an instant.

## [0.4.6.1] - 2026-11-14

A full code review, worked through: 44 findings, each fixed with a test that failed on the old
code first. The details are in `docs/REVIEW.md` and `docs/REVIEW-CHECKLIST.md`.

### Added
- **The save holds the whole game.** Every AI ship is saved with what it was doing - its course,
  its chase, its flight - along with the raid at its stage and on its clock, the sea events where
  they lay, the player's course and hunt, the captains' detours and a castaway aboard. A load
  carries on from the same moment instead of opening on a fresh sea. A save from an earlier
  version still loads, around a fresh sea, and says so.
- Saves are written to a temporary file and moved into place, so a crash mid-write leaves the old
  save; the previous version is kept as a backup and used, with a word to the player, if the save
  itself is damaged. A save that cannot be read is explained on the load screen.
- The event message keeps a queue: a new message waits behind the open one, and a "Fight / Sail
  On" question stays until it is answered.
- Recalling a captain with cargo aboard asks first and says what would be written off.

### Changed
- The world simulation moved out of the game class into `world/GameWorld.kt` (no window, sound
  or textures), with its own tests on the real map; a new game and a load build a new world, so
  nothing from one game - a raid, a castaway, a hunt - carries into the next.
- Every player action checks its own terms: gold can no longer go negative because a captain
  spent it while a port screen was open, and a ship the hold does not fit cannot be bought (the
  shipyard says why).
- No saving during a fight, by hand or by autosave.
- The player's enemy comes to a fight with the hull it has and leaves with the damage done.
- A captain sheltering in port sails on after an hour of game time even if a threat stays near;
  a manoeuvre that cannot be laid no longer draws the ship through land.
- The market and fortress screens keep their numbers live while open.
- All randomness goes through one seeded source, so a session replays from its seed; a test now
  enforces it.
- The release workflow is read-only except for the release job, with actions pinned by commit.

### Fixed
- The game clock stopped advancing at normal speed after day 46.
- `Esc` with a captain window open froze the game until restart.
- A save name could reach outside the saves folder or be one Windows refuses.
- A ship could be sunk twice and paid for twice; a raid whose ships were sunk could hang for the
  rest of the session and block every raid after it.
- A Galleon (and a Brigantine after a ship under way) could not end a chase alongside its prize.
- AI ships started the game in harbour instead of under way.
- A chest of goods could overfill the hold; a second castaway overwrote the first.
- A course avoiding a threat the ship was already close to fell back to a course straight at it.
- One long frame at speed could carry the player's ship past a waypoint or over a strip of land.
- Fullscreen could read "On" without a matching display mode.
- A click beside an open message laid a course when the message closed.
- A pirate kept chasing a captain who had been lost; settings with an impossible value broke the
  volume; two diagnostics files in one second overwrote each other.

## [0.4.6.0] - 2026-10-29

### Added
- **The HUD is painted art.** Everything over the sea - the minimap in its lantern-hung frame, the
  gold board, the calendar board with the pause and speed controls set into it, the reputation
  panel with its four painted bars, the ship cards and the Property button - is a picture now,
  not a rectangle drawn in code with a border round it. The game had one painted window (the port
  hub) and a programmer-art HUD on top of it; the two no longer disagree.
- **Three more city windows have their own frames**: the market, the shipyard and the tavern, each
  a painted shopfront in place of the generic panel. The frames are described by `PortFrameArt`,
  which carries a measured content box per picture, so the interface is laid out inside whatever
  the painting left room for rather than the painting being stretched to fit a layout.
- **Coins instead of the word "gold".** Every balance, price and cost across the menus is a
  painted coin pile and a number. Cargo reads the same way, as a barrel.
- **Painted icons for all ten goods**, replacing the pixmaps the game used to draw for itself at
  startup. `IconFactory` no longer contains any procedural icon code at all.
- **The minimap is a control, not a readout.** Click anywhere on it and the view jumps there.
  A red dot marks the player's own ship and an orange dot every ship a hired captain is sailing,
  so the fleet is visible at a glance instead of only by hunting across the main map.
- **Ship cards down the left edge**, one per hull owned, each with its name, captain and condition
  bars; clicking one takes the camera to that ship. Five fit at 16:9, against the two the old
  top strip had room for.
- **A real pause.** Pause is held separately from the speed ladder rather than being a zeroth
  step on it, so releasing it returns the player to the speed they were running at instead of
  dropping them to 1x.
- **`Reference/`** - a reference layer for what the game currently contains: every hull with its
  stats and its appearance, the ten goods, how a price is computed, standing, warehouses, loans,
  captains. Its numeric tables are generated from the code they describe by
  `./gradlew.bat :core:reference`, which rewrites only the marked regions and leaves the
  hand-written prose around them alone. It exists because answering "how fast is a Brigantine" or
  "what does the Cutter look like" by reading source and opening sprites is slow and goes stale
  silently; `Project design/` stays what it was, the "why", not the "what is".
- Art pipeline: `art.py key --flood` cuts only the background the border can reach (a frame
  painted on black has black shadows, and keying those globally punched holes through the
  picture); `key --shade` clears the contact shadow a generator paints in a darkened version of
  the key colour, matched by hue rather than distance, because no distance threshold separates it
  from real art; `slice --equal` cuts every sprite on a sheet to a common box, so a button does
  not change size between its own states. Two new tools: `compose.py` places cut-out props onto
  a piece of art by coordinates, and `erase.py` takes an object out of a picture by cloning the
  surface it sits on, both without a model touching the base art.

### Changed
- **The window fills by width instead of letterboxing.** The world size is set from the window's
  own aspect ratio on every resize, so a wider window shows the same width of sea and loses rows
  top and bottom rather than growing black bars. `camera.viewportHeight` stays the truth about
  what is visible, which is what camera clamping reads.
- **The HUD hides itself entirely while a city window is open.** The painted frames are large and
  the HUD sat over their corners; dimming or shuffling either would have cost both of them.
- **The closest zoom step is gone** (minimum zoom 0.075 to 0.1). The last step in was close enough
  to turn the map's own brushwork into texture.
- `port_town.png` was re-cut: it had the generator's transparency checkerboard baked into it, a
  handful of grey squares floating beside the town, and had shipped that way.
- `AssetIntegrityTest` now also fails on a painted checkerboard left in a sprite, and knows which
  window frames are deliberately still uncut.

### Fixed
- **A crash when a hired captain's ship was lost while encounters were being swept.** The sweep
  iterated the captain list directly and the loss removed from it - a `ConcurrentModification`
  that needed a pirate to actually win to show up.
- The F3 diagnostic overlay ran off the bottom of the screen: seven lines in a box sized for less.
- Overlapping text on the tavern's captain cards - Scene2D does not clip a label to its cell, so
  the longest name simply wrote over its neighbour.

## [0.4.5.9] - 2026-08-12

### Added
- **A new hand-painted map**, and the split that made it safe to have one: the artwork the player
  looks at and the land/sea mask the game sails on are now two separate files. The picture can be
  painted in any style at all, because nothing in the game asks it where the water is.
- Harbour towns are drawn as painted colonial towns rather than a marker built in code. This one
  is a placeholder - being isometric on a map drawn from directly above, it reads as stuck on,
  and M16 records the plan to have the towns painted together with the map so their projection
  and palette agree by construction.

### Changed
- Water and land are read from a dedicated mask - white is sea - instead of being guessed from
  the artwork with the rule "blue channel at least as large as green".
- The map texture is mipmapped and linearly filtered. libGDX defaults every texture to Nearest,
  so the map had been breaking into hard squares the moment anyone zoomed in: the pixels were
  being magnified as pixels rather than blended. This is also why the minimap shimmered.
- Harbour icons are larger (44 world units) and drawn to their own proportions rather than
  squeezed into a square, and seated on the coast rather than centred on it.

### Fixed
- **Rivers were open sea.** On the old relief map rivers are drawn in blue, and blue was exactly
  what the game read as water - so the Mississippi and the Orinoco were navigable, hundreds of
  miles inland. 9,498 pixels of river connected to the ocean.
- **277 pockets of water with no way out** - places a ship could be put and could never leave,
  which is the whole class of bug the "work loose" rescue code had been papering over. The new
  mask is the single connected ocean and nothing else, so a trap cannot exist by construction.
- **12,046 pixels of land slivers** acting as invisible reefs in open water.
- Every one of the 28 harbours verified to have both sea and land at hand; Providencia, five
  pixels across and dwarfed by its own town icon, given a larger island with the town seated on
  its shore.
- **A warship that reached its home anchor could never leave again.** Homeward, its destination is
  that anchor; having arrived, the destination was rejected as somewhere it already was, and the
  leg only turned over on a successfully laid course - so it never turned over. The rescue code
  then nudged the hull a step off its anchor and a step back, for ever. The watchdog stayed silent
  throughout, because ships in harbour are deliberately not reported.

## [0.4.5.8] - 2026-08-11

### Added
- **Standing rules of engagement (M11d/M11e).** Every ship decides for itself whether to attack
  what it sees. Fighting power is the hull it has left times the damage it deals, and the decision
  is a roll against the odds that ratio gives rather than a threshold - so a heavy pirate is
  usually, not always, willing to take on a frigate, and a light one is occasionally reckless.
  Pirates prey on merchantmen and deal with the navies sent after them; navies hunt pirates
  wherever they find them; merchantmen run for harbour.
- This replaces the rule the milestone was planned around - "NPC versus NPC fighting happens only
  inside an active event". Built that way it gave the map two different physics: a pirate inside
  the red circle hunted merchantmen, and an identical pirate fifty units outside it sailed politely
  past them. The population problem that rule existed to prevent is now solved where it actually
  lives, in the cruise and the chase below.
- **Pirates sail cruises**: out to a stretch of busy water, work it for four to eight minutes, then
  home to the lair. Only a pirate on station starts on shipping - one stopping for every sail it
  passed on the way out never got anywhere, which is why the whole fleet used to brawl outside its
  own front door while the rest of the map stayed empty.
- **Regional raids with a naval response.** A band gathers at the lair, sails out in line astern
  and works a corridor between two ports. Each power musters independently from its own harbour and
  reinforces after losses. Ships that go down leave a mark on the water until the raid ends.
- **Damage that lasts.** A hull carries its wear from one fight into the next and heals only in
  home waters. Fights used to be resolved from full hull every time, which made navies effectively
  unsinkable and the escalating-wave rule unreachable; a squadron that has been fighting all
  afternoon is now one pirates start fancying their chances against.
- **A helm.** Course changes take time, set by the class's manoeuvrability - a statistic that
  already existed and was only used in combat. A Cutter puts about in four seconds, a Galleon in
  nine, and every ship loses way while coming round, exactly as one does in reality.
- **Line astern by wake.** Followers steer along water the leader has actually sailed through
  rather than along the route it is about to take.
- **WorldScale**: what a world unit actually is, in kilometres and in ship lengths, so thresholds
  stop being numbers picked by eye.
- Diagnostics: a stable identity per hull, and a fleet-size invariant that says so in the log if
  the seas ever start quietly emptying.

### Changed
- **Combat begins at 24 units instead of 52** - about eight tenths of a hull length. Merchantmen
  used to die with a clear gap of open sea between them and the pirate that supposedly boarded
  them, wider than the mark left on the water where they sank.
- **One sight range for everyone**, 180 units. There were three, invented per role: hunters saw
  360, merchantmen 420, and a pirate noticed the player at 140. A lookout sees what there is to
  see, and not further because of what his ship does for a living. Symmetrical sighting also makes
  escapes honest - both ships spot each other at once, and speed and handling settle the rest.
- **Every chase ends**: on a clock, and on the hunter noticing the range has stopped shrinking,
  which means the ship ahead is simply faster. There was no limit at all before, so a pirate that
  could not catch a merchantman followed it indefinitely - which is why chases looked like two
  ships jinking pointlessly back and forth, and why the chase consumed the entire voyage.
- Chases and flights are laid as routes and refreshed periodically, not steered frame by frame.
- Hulls are kept a full Galleon length apart, since clearance shorter than the longest ship on the
  map meant the biggest ships were the ones seen overlapping.
- Raids carry no combat logic of their own any more; they supply the pirates and the reason a navy
  sails out, and the standing rules do the rest.
- No more notification for every NPC sinking. They are logged, not announced.

### Fixed
- **Pathfinding rewritten without per-cell allocation** - 30 cross-map routes in 15 ms, where the
  old version allocated a position object, a node and several hash entries for every cell it
  touched. Invisible while ships wanted a route once every half-minute; once chases, flights and
  formation-keeping all began re-laying courses every second or two it dropped the whole game to a
  visible stutter.
- Course requests are now rationed per drawn frame and the ration comes round to every ship in
  turn. Every cooldown in the AI is counted in game time while the cost is paid in real seconds, so
  at 20x speed the world wanted twenty times as many courses per second as at 1x.
- Raid phases ran on real time while the world ran on game time, so at speed they advanced twenty
  times slower than the ships around them - the first raid turned up anywhere between three and
  eight minutes into a session instead of after the minute it is set to.
- A merchantman could be marked as fleeing before it had anywhere to flee to, and would then spend
  the whole encounter believing it was already running - sailing its trading route into the pirate.
- Ships pinned themselves bow-first to shorelines once turning took time, and a ship refused a
  route was left with none at all, which parked it for the rest of the session.
- Separation was switched off for essentially every moving ship (the docking exemption tested the
  next waypoint, and routes are laid on a 10-unit grid), and its drift rate was nearly twice the
  speed of the slowest hull, so once fixed it shoved crowded ships to a standstill.
- A raid could be sited inland, between two ports on opposite coasts of the same island; the band
  gathered, was given a destination in the middle of Hispaniola, and never set out.
- The pirate lair was a point on the shore; it is now an anchorage four Galleon lengths across in
  open water under the fog, and pirates spawn and return to berths spread across it.
- Pirates spawned and respawned at the lair no matter where they died, which filled the map's
  north-west corner and left the rest untroubled. They now start and reappear on a cruising ground.
- Screenshots were saved upside down.
- Sinking a ship inside the movement loop could bring the world down with a
  ConcurrentModificationException.

## [0.4.5.7] - 2026-08-10

### Added
- Home waters (M11c): the sea has regions now. Every ship lives around an *anchor* - its home
  port, or the lair for pirates - and weights where it sails next by distance from that anchor
  rather than from wherever it currently is. That distinction is the whole mechanic: weighting
  from the current position gives short hops but an unbounded walk, which is aimless wandering at
  a slower pace, while a fixed anchor produces an orbit, and an orbit is what reads as territory.
  Spanish colours now dominate the Main, the Lesser Antilles are French, Dutch and English, and a
  long crossing visibly changes company.
- It stays a leaning rather than a border: roughly one voyage in eight ignores the flag entirely,
  so a ship of any power can turn up anywhere - just not in equal numbers.
- **The Sea of Pirates** - the northern Gulf of Mexico, fogged and named on the map, where no port
  stands. Pirates sortie from it to prowl a harbour's outskirts and then sail home again. The
  placement is the point: a lair on a shipping crossroads is not a source of danger but a
  permanent blockade of the trade passing through it, and this was the one large stretch of map
  doing nothing at all. Measured against the alternatives - the classic havens all turned out to
  sit *between* ports, and Tortuga is inside Cap-Francais's safe-harbour radius.
- Warships patrol out from their home port and back, instead of hopping port to port
  indistinguishably from traders.
- Pirates now turn back at the edge of a port's safe water rather than sailing into it. They used
  to finish every leg somewhere they could do nothing by rule - half a pirate's patrol spent being
  harmless.
- The world is already in motion when a game begins: ships start partway through voyages, half of
  the warships and pirates on the way back rather than out. Previously all thirty-six cast off
  from harbour on the first frame, which read as a simulation being switched on.

### Fixed
- Ships no longer run aground. A ship counts as arrived anywhere within sixteen units of a
  waypoint, but around a coastal port only about half of that circle is actually sea - so ships
  routinely finished a leg on the beach and sat there. Ships pushed sideways by crowding could
  also cut a corner over a headland on the way to the next waypoint. Route movement now refuses to
  enter land and asks for a fresh route instead. This was invisible until the watchdog added in
  0.4.5.6 reported it dozens of times in a ten-minute session.
- A ship that somehow ends up ashore is put back on the water and logged, rather than being stuck
  for the rest of the session: the pathfinder refuses to plan a route that *starts* on land, so a
  beached ship could neither move nor be given anywhere to go.
- Ships converging on the same harbour no longer block each other out of it. Separation holds
  ships a full sprite apart, which is more than twice the distance at which arrival counts, so
  several ships heading for one port shoved each other out of range and milled about outside.
  A ship on final approach is now exempt - crowding is cosmetic, arriving is not.

## [0.4.5.6] - 2026-08-10

### Added
- World expansion (M14b): twenty-eight ports instead of twelve, and a per-faction split of
  9/8/6/5 instead of 7/3/1/1. The split is the point - M14's reputation runs off each power's
  share of your sales, so a faction holding a single harbour could only be courted by pushing a
  quarter of all trade through that one port, which sank France and the Netherlands structurally
  rather than by anything the player chose.
- The empty western third of the map is filled: Campeche, Trujillo, Belize Town, Roatan,
  Bluefields and Old Providence. Not with Spain alone, though the region historically was
  Spanish - the Bay Islands, the Mosquito Coast and the Old Providence colony were real English
  footholds in Spain's own sea, which makes the west a contested place rather than merely a
  populated one.
- More ships at sea to match the bigger map: four traders and three warships per faction, eight
  pirates. Roughly the same density per port as before.
- A diagnostics folder, `PortRoyaleTiny/diagnostics/` next to your saves, holding everything the
  game records about itself - session logs, crash reports and screenshots. One folder to zip and
  send.
- Crash reports that are worth reading: the machine (including GPU and driver version), the state
  of the world at that instant, the full exception chain, and the last events logged before it.
- `F3` toggles a developer overlay - frames per second, the session's random seed, and the nearest
  AI ship's real state (pursuing, patrolling, or blocked and for how long). `F12` saves a
  screenshot; one is also attempted automatically when the game crashes.
- A watchdog that notices the world entering states it should not: a ship aground, a ship that has
  stopped moving away from port, a coordinate gone non-finite, a captain holding cargo that is not
  any good. Each is reported once rather than every sweep.
- All randomness now runs through a single seeded generator, and the seed is written to the log
  and shown in the overlay. A fight or a spawn that went strangely can be replayed instead of
  reconstructed from a description.
- `./gradlew.bat :core:simulate` - runs the trading economy headless for thirty hours of simulated
  play in about a second and prints where wealth and standing end up. Built for the balance pass:
  changing a constant and seeing the whole curve move beats playing for an hour and going on how
  it felt.

### Fixed
- Port labels no longer disappear for good after minimising the window. A minimised window reports
  a zero size, which divided by zero when working out on-screen text scale; the resulting infinity
  reached the font's scale, and because that call is relative to the previous scale, a single bad
  frame corrupted the font's metrics permanently.
- A pursuing ship can no longer freeze in place. Pursuit steers in a straight line with no route
  around obstacles, and on meeting land it reported the move as handled - which also skipped the
  ship's ordinary patrol movement, leaving it stuck forever chasing something it could not reach.
  It now falls back to its patrol route and abandons the chase if the way stays blocked, and it
  breaks off outright once its quarry reaches the safety of a port.
- Ships no longer pile up on the same spot. Several pursuers converging on one target used to end
  up at identical coordinates, drawn on top of each other and jittering; they now ease apart.
- Clicking the game-speed button no longer also lays in a new course. Map clicks were read by
  polling the mouse in the render loop, which cannot know a click has already been spent on a
  button.
- The Dutch ports no longer crowd each other on the map: Bonaire is replaced by Tucacas, a real
  Dutch contraband settlement on the Venezuelan mainland.

### Internal
- `PortReachabilityTest` checks against the real map image that every port has a water approach
  and that the whole network is one connected sea. This was an unreported failure mode: a port
  placed too far inland silently falls back to a dry-land position and no route is ever built to
  it - no crash, no log, just a harbour nobody can visit. It found two immediately (Belize behind
  its reef, and the Maracaibo the design doc suggested, which is an enclosed basin).

## [0.4.5.5] - 2026-08-10

### Added
- Faction conflict (M14): you can no longer be everyone's friend. Selling in a port raises your
  standing with the faction that owns it and lowers it with the other three, three times more
  gently - so every sale takes a side, whether or not you meant it to. Buying is neutral; only
  selling commits you.
- The share of your sales revenue a faction needs before its standing starts climbing works out
  to 25%, which is what caps the number of powers you can keep friendly at three of the four.
  That ceiling is not a rule written anywhere in the code - it falls out of the ratio between the
  gain and the penalty, and the tests hold it there so a later balance pass cannot break it by
  accident.
- Reputation bars in the HUD: one horizontal bar per colonial power, running from hostile through
  neutral to allied, notched at each tier boundary, so a sale's trade-off is visible as it
  happens instead of being a number you go and look up afterwards. Collapsible - four permanent
  bars is a lot of screen to give up while sailing.
- A notification when standing crosses a tier boundary in either direction, since that is the
  moment prices change and navies change their minds.
- Navies now react in three steps rather than one. Indifferent while your standing is neutral or
  better; an unfriendly power picks fights it thinks it wins (the same judgement pirates already
  make) but lets a well-armed ship pass; only an outright hostile one attacks regardless and
  keeps coming back after a failed attempt.
- Hired captains' sales move reputation exactly like your own, so putting a fleet between you and
  the market is not a way to trade without answering for it.

### Changed
- Reputation is now driven by the gold value of a sale rather than by one point per unit traded,
  so a hold of silver counts for more than the same hold of wood. Sub-point amounts are carried
  over rather than rounded away, so small hand-made trades still count for something.
- Buying no longer raises reputation at all. It used to, which meant stocking up in a rival's
  port quietly improved your standing with them.

### Internal
- Saves gain the carried sub-point reputation; saves written before this version load with none,
  which is simply a clean start on that one field.
- The M14 design doc (`Project design/05-factions-reputation-conflict.md`) describes a mechanism
  keyed to where each good was *bought* - that was rejected during design, because cargo carries
  no record of its origin and adding one would have meant changing the cargo, warehouse and save
  structures. The doc now says so up front, and the roadmap entry records what was built instead.
- M14b picks up a requirement from this milestone: new ports must even out the per-faction roster
  (today 7/3/1/1), because reputation running off share of revenue makes France and the
  Netherlands sink structurally rather than by the player's choice.

## [0.4.5.4] - 2026-08-09

### Fixed
- Upgrades bought for a ship (cannons, oars, sails) no longer vanish the moment you sail a
  different one. The player's hull condition and the ship's own condition were two separate
  objects: upgrades landed on one, the hull kept the other, and swapping ships at the docks reset
  the first to zero. They are now one object per hull, so upgrades, damage and fouling belong to
  the ship that earned them and stay there. A captain given one of your upgraded ships now
  actually sails it upgraded, instead of at stock speed and firepower.
- Swapping ships at the docks and back no longer repairs and scrubs a battered hull for free. The
  same reset that wiped upgrades also restored full hull and cleared fouling, which quietly
  undercut the shipyard's repair and cleaning fees entirely.
- Sinking a tougher opponent now pays better than sinking a weak one for hired captains too - a
  captain's prize was a flat random sum, so a tier-5 pirate was worth the same as a lightly armed
  trader. Both the player's own fights and a captain's now pay out the defeated ship's own worth.
- A victory no longer pays twice. The combat screen awarded a random salvage sum and the world
  then added the enemy's reward on top, so the amount that reached the purse never matched the
  amount the victory message quoted. There is now one payout, and the message states it.
- Hired captains sharp enough to read a market (`tradeSense`) now buy *cheaper* as well as sell
  dearer. The buying price used to move the wrong way, so a good captain overpaid on the way in
  and only came out ahead because the selling side made up for it.
- Boarding a smaller ship with a hold that will not fit is now refused, with the dock saying why,
  instead of leaving you carrying 160 units of cargo in a 50-unit hold.
- Storing gold is no longer offered in a port where you own no warehouse (the action silently did
  nothing).
- A saved captain carrying a good the game no longer recognises now has that hold emptied along
  with it. Left as-is, the captain could never sell (no good) and never restock (the hold read as
  full), and would sail their route forever without trading again.

### Changed
- Hired captains now trade at honest prices. A captain used to buy or sell an entire hold at the
  price on the board, then move the market by the full amount afterwards - so one captain could
  drain a port's stock to the floor and still pay the untouched price for all of it, something no
  player buying through the market screen could do. Each unit is now priced as it is traded.
- Following from that, captains size a load to what the route can actually absorb rather than
  always filling the hold, and decide whether to sell on what the sale would really fetch rather
  than on a single quoted price. A weaker captain now buys a smaller, sensible load instead of
  overbuying into cargo they cannot unload at a profit. Net effect: profit per leg is lower than
  before, and the gap between a sharp captain and a poor one is much wider - hiring a good one
  matters now.

### Internal
- Added a unit test suite (306 tests) for the pure game logic: economy, ship condition and
  upgrades, combat maths, fleet simulation, save compatibility, and map pathfinding. The
  Scene2D/rendering layer is deliberately not covered - it needs a live GL context and is checked
  by running the game.
- Added CI (`.github/workflows/release.yml`): tests run on every push to `main`, and bumping
  `appVersion` additionally builds the Windows exe, tags the commit and publishes a GitHub
  Release with the portable zip and the jar.
- Added a real `.gitignore` covering build output, packaged distributables, IDE files and logs.

## [0.4.5.3] - 2026-08-08

### Added
- Pursuit (M11): a hostile ship (pirate, or a faction's military once reputation with them has
  soured enough) that spots the player or a fleet captain's ship from a distance breaks off its
  patrol and actually sails after it, instead of danger only ever being a matter of who happens
  to sail past whom. Catching up ends in an attack with no warning; a ship that was never
  pursuing instead offers a real choice - a "Fight / Sail On" popup - the first time the two
  cross paths.
- Fleet captains now try to avoid trouble before it finds them: spotting a threat early, a
  captain either makes a run for whichever port (any of them, not just their own route's two) is
  closer than the danger itself, waits it out there, and resumes the same voyage once it's safe,
  or - if no port is close enough - steers around the threat the same way ships already steer
  around land, and carries on toward where they were going.
- A captain who's actually caught now fights for real - the exact same combat math as the
  player's own turn-based fights (miss chance, damage rolls, a chance to break off), just
  resolved instantly instead of one click at a time. Three outcomes instead of two: winning (the
  threat is sunk, prize money goes to the captain's lifetime profit) joins fleeing and losing.
- Every ship in the fleet now has its own hull condition and hull fouling, exactly like the
  player's own active ship - so a captain who's taken damage or gone too long between hull
  cleanings is honestly slower and weaker, not reset to pristine every leg. Captains look after
  this themselves: arriving at any port, they pay for a repair or a scrub from the shared purse
  when it's actually worth it, the same upkeep judgment call a player paying attention would make
  - never upgrades, those stay the player's own call.
- The HUD's fleet quick-jump camera zoom is now a closer 90% (was 30%), so the ship itself is the
  clear focus when you jump to it.

### Internal
- Combat's core formulas (miss chance, flee chance, damage rolls) moved out of the player-only
  `CombatState` into shared constants, so the player's fights and a captain's can never quietly
  drift apart.
- `WorldMap.findPath` can now be asked to temporarily treat a circle around a point as
  impassable, for a captain steering around a live threat - falls back to the direct route if
  avoiding leaves no path at all, rather than freezing the ship in place.
- Save games now carry each fleet ship's hull/fouling/upgrades and a sheltering captain's status,
  so neither is lost across a save/load round-trip.

## [0.4.5.2] - 2026-08-07

### Added
- Hired captains (M10a): the Tavern now actually works. Hiring offers a choice of three rolled
  candidates (name, portrait, trade sense, and caution), or lets you re-crew an already-hired
  captain who's currently idle for free; either way requires a free ship of your own docked at
  the current port. The player only sets the ship and the two ports on the route - what to
  actually carry is the captain's own call each leg: they buy whichever good looks most
  profitable by today's prices at both ends (the same market/reputation pricing the player
  themselves would get), and refuse to ever sell at a loss, holding cargo and trying the other
  end of the route instead if the price isn't there yet.
- Docks screen: lists every ship you own that's currently in port, lets you rename any of them,
  and swap which one you're personally sailing (you count as a captain too) or hand one to a
  hired captain.
- Buying a new ship at the Shipyard now adds it to your fleet instead of replacing the one
  you're sailing - you're prompted to name it at purchase.
- Fleet ships appear on the sailing map as real moving icons, following the same sailable A*
  route (around islands, hugging the coast) the player's own autopilot uses, at a leg duration
  derived from real distance and that ship's own speed - not a placeholder timer. Clicking one
  (or its quick-jump icon in the HUD - see below) opens a status popup: ship and cargo, route,
  lifetime profit, and a way to redirect the destination (only while the captain is inbound to
  home port, so a change can't retarget a leg already under way) or recall them.
- A captain's danger is now a real thing happening in the world, not a hidden dice roll: their
  ship can run into any of the same hostile AI ships the player can, using the same rules
  (pirates by relative strength, faction military by reputation). Escape chance depends on the
  captain's own ship speed against the threat's, plus their caution stat; failing to escape is
  a full, permanent loss of the ship, captain, and cargo - same as the player's own combat
  losses.
- A game-speed control in the HUD (clock icon, top-left): cycles 1x/2x/5x/10x/20x, speeding up
  or slowing down ship movement (the player's, the fleet's, and every AI ship's), the game
  clock, hull fouling, market drift, and sea-event timers together. Camera controls, UI
  animation, and the autosave interval deliberately stay real-time regardless of the setting.
- The HUD also now shows the in-game calendar date and gold balance (top-left), and a small
  portrait icon per active captain (top-right) that snaps the camera straight to that ship's
  current position at a close zoom.
- A warehouse's first-ever purchase shows a one-time popup tip explaining that supply/prices
  drift back over time (M9b); the market screen now shows a small framed icon on any good
  that's notably cheap or expensive at the current port, reusing the same surplus/shortage
  language already used on the map.

### Changed
- Every ship in the game - the player's, a hired captain's, and every roaming AI trader/
  warship/pirate - now draws its sailing speed from the same underlying ship-type table,
  instead of AI ships using a separate, hand-picked number disconnected from ship type. All
  base ship speeds were also reduced 10x, since honoring real distance made the old numbers
  cross the map implausibly fast.

### Fixed
- Toast notifications (sea events, combat results, loan-overdue, the new warehouse tip) could
  render underneath, and not receive clicks on, every port and combat sub-screen - they now
  always draw on top and share input with whatever screen is open.
- A fleet ship's rendered route could cut straight across land - pathfinding was using a port's
  raw map marker position instead of the water-adjacent point next to it (the same fix the
  player's own autopilot already relied on).
- The HUD's captain quick-jump icons could silently drop a click - the icon row was being
  rebuilt from scratch every single frame, which could tear down the exact button a click had
  just started on before its release landed. Now only rebuilt when the active-captain list
  actually changes.

### Internal
- Save games now carry the full fleet (every owned ship and hired captain, including a
  captain's current cargo/route/lifetime profit) so it survives a save/load round-trip.

## [0.4.5.1] - 2026-08-06

### Internal
- Added `Project design/`: working design docs (design pillars, progression ceilings, fleet/
  captains, a unified combat threat model, warehouse speculation, faction reputation conflict,
  route safety, world expansion, and a project-scope/hardware-requirements estimate) plus a
  roadmap-integration pass tying them to concrete milestones. Root `README.md`'s Roadmap section
  now reflects the full M9-M15b breakdown instead of the earlier flat M9-M15 stub list. No
  gameplay or code changes.

## [0.4.5] - 2026-08-04

### Changed
- Port hub redesign: the city menu now lays out directly over a new AI-generated frame background
  (a wooden shopfront with a nameplate banner) instead of a generic Scene2D panel. The port name
  and gold/cargo status are centered in the nameplate; each destination's name is overlaid on its
  own icon's board instead of a separate label underneath; a close (X) control in the frame
  replaces the old "Set Sail" text button. Overlay text uses a larger, bolder independent font so
  it stays legible at smaller window sizes, and the icon + its name now scale together on hover
  instead of the name visibly detaching from a growing icon.

### Fixed
- The frame's background-removal pass was treating some near-black decorative details (fine
  crack linework in the wood) as background, punching stray transparent holes straight through to
  the sea behind. Background removal now requires a solid, several-pixels-thick dark region
  (a morphological opening) before treating it as removable, so thin dark linework survives.

### Internal
- Roadmap expanded with the next several planned milestones (city sub-menu buildout, a crew/
  boarding combat rework, chase-mechanic and ship-balance polish, expanded Commandant/faction
  logic, economy balance) - no gameplay changes yet.

## [0.4.4] - 2026-08-04

### Added
- New ship sprite art (5 tiers x 6 colors, AI-generated) replacing Kenney's Pirate Pack sprites
  for every ship in the game: white sails for the player, black for pirates, and one distinct
  color per colonial faction (Spain/England/France/Netherlands).
- New hand-painted city-menu icon art (Market/Shipyard/Warehouse/Commandant), plus a Tavern
  building added to the port hub menu as a placeholder - no functionality behind it yet.
- Warehouses: buy one in a port, expand it as an upgrade, and store both goods and gold there via
  a Market-like transfer screen.
- A "Property" menu (icon under the minimap) listing everything the player has stored, by city -
  cities with nothing stored are omitted.
- An Exit button on the main menu.
- Autosave every 10 minutes (overwrites a single autosave file); the save/load lists now show the
  date and time of each save.
- A combat-result notification on victory showing the gold reward, reusing the same dismissible
  toast used for random sea events.
- A defeat rework: losing a fight now costs the player all cargo and gold aboard, leaving them
  with a "Wreck" - the smallest hull in the game, no sail, the lowest speed and cargo capacity of
  any ship, zero combat capability, and immunity from NPC attacks - just enough to limp to a port.
- An in-game clock running 10x faster than real time, currently used to denominate loan terms.
- A loan system at the Commandant's Office: three fixed sums with interest and a repayment term
  (roughly scaled to how long that sum would realistically take to earn back by trading). Missing
  the deadline doubles the debt and turns the lending faction's ships hostile toward the player.
  A debt icon above the minimap fills red as the deadline approaches, with a countdown beneath it.
- Pirate variety: pirates now spawn at a random tier (1-5, matching hull size/sprite) with stats
  and reward scaled accordingly, and a fight-or-flee AI - a pirate significantly weaker than the
  ship it meets flees instead of engaging, and vice versa.

### Fixed
- Clicking water near a port could be misread as clicking the port itself; the port click radius
  is now tighter.
- Ships rendered backwards after the new sprite set was installed (its bow points toward the top
  of the source image, opposite the old Kenney convention) - rotation fixed to match.

### Changed
- The autopilot route line is no longer drawn on the map.

## [0.4.3.1] - 2026-08-04

### Internal
- Added Gradle packaging: `./gradlew :lwjgl3:shadowJar` now produces a single self-contained
  runnable JAR (`lwjgl3/build/libs/port-royale-2d-tiny-<version>.jar`, all dependencies and
  LWJGL/GDX natives bundled in) for sharing a build without requiring Gradle or a source
  checkout - only a JDK 17+ to run it. No gameplay or code changes.

## [0.4.3] - 2026-08-04

### Added
- Random sea events: 30 invisible locations scattered across the water, each a one-time trigger
  (respawning elsewhere after 45-120s) for a classic genre encounter - a flavor-text bottle, a
  gold or goods chest, or a castaway who needs a lift to a random port for a reward. Results show
  in a new centered, dismissible notification (with a reward icon and a close button) - the
  game's first non-modal notification mechanism. Sailing, AI ships, and encounters all pause
  while a notification is open, so nothing can happen unseen behind it.
- Shipyard restructure: the primary shipyard screen is now Ship Status (condition/upgrades/
  maintenance) instead of the ship-buying list; buying a ship is now a "Buy a Ship" sub-screen,
  laid out as a single horizontal row of cards instead of a column, so it fits without scrolling.

### Fixed
- A click near a passing ship while plotting a course could be silently hijacked into chase mode
  (straight-line pursuit, no obstacle avoidance) - the hunt-trigger radius is now much smaller
  and separate from the port-click radius.

## [0.4.2] - 2026-08-03

### Fixed
- Ships (player and AI) rendered rotated 180° from their actual heading - the sprite art's bow
  points toward the bottom of the source image, not the top, so they always appeared to sail
  stern-first.

### Added
- Three new purchasable ship classes - Cutter (cheap, fast, low cargo - a genuine sidegrade
  rather than a strict upgrade), Barque, and Man-of-War - each with its own distinct hull
  livery, for six total ship tiers instead of three.

### Changed
- Brigantine and Galleon now use their own distinct ship liveries instead of reused/reskinned
  sprites (Brigantine no longer looks pre-damaged; Galleon no longer shares the Sloop's sprite).
  AI warships also got a cleaner, non-damaged-looking hull for the same reason.

## [0.4.1.1] - 2026-08-03

### Internal
- Added `CLAUDE.md`: build/run commands, the testing-verification discipline, the release-file
  checklist, and a handful of rendering-code gotchas (ShapeRenderer projection matrix reset, the
  zoom-compensation formula, UiScale, font generation) - no gameplay or code changes.

## [0.4.1] - 2026-08-03

### Added
- A living market: each port/good has a supply level that the player's own trades nudge (buying
  depletes it and raises the price, selling floods it and lowers the price) and that drifts back
  to neutral over about ten minutes on its own - a light illusion of a "background economy"
  without a full production/consumption simulation. Goods notably cheap or scarce at a port now
  show as small icons under its name on the map (green frame = surplus, red frame = shortage),
  dimming when the player's own ship sprite passes over them and showing a name tooltip on hover.
- Ships now visibly dock: arriving at a port makes the ship disappear from the map and the port
  glow with a slow purple pulse, so it's clear where the ship is at a glance; it reappears only
  once you actually set off toward a new destination.
- The market screen was restructured to a classic trading-game layout - a boxed buy price, the
  good's icon, and a boxed sell price in a row - instead of one combined sentence, and prices no
  longer carry a redundant currency letter.

### Changed
- Replaced the UI's pixel font with *Cormorant Garamond*, a smoother period-appropriate serif,
  and switched the panel background to a lighter parchment tone with black text to match.
- The UI now scales responsively to the actual window size (still fits at the default windowed
  launch size) instead of a single fixed multiplier that could overflow smaller windows.
- Map port-name labels and market-surplus/shortage icons now render at a constant on-screen size
  regardless of camera zoom, instead of shrinking to unreadable at full zoom-out.
- The minimap has a solid border frame, and its current-view rectangle is now red instead of
  gold, for better contrast against the border.

## [0.4.0] - 2026-08-03

### Added
- Ship upgrades and condition: cannons/extra oars/extra sails (3 levels each, persistent),
  hull fouling that slows the ship over time at sea (cleanable), and hull damage that now
  persists between fights instead of resetting (repairable) - all managed from a new Ship
  Status screen in the shipyard, alongside a full stat readout including a new maneuverability
  stat (improves flee chance and evasion in combat).
- Historical factions - Spain, England, France, the Netherlands - assigned to each port by its
  real 17th/18th-century colonial owner, and a reputation system (-100 to +100, five tiers)
  that shifts Market prices and determines whether a faction's warships are hostile on sight.
  The Commandant's Office now shows real content: standing with each power.
- Roaming AI ships, visible on the map and faction-tinted: trade and military ships patrol
  between their own faction's ports, pirates wander between any port. Pirates and
  hostile-reputation military ships engage the player on approach; peaceful ships can be
  deliberately hunted down (click to pursue) for gold at the cost of reputation. Replaces the
  old invisible random-encounter timer entirely. Ports (and the water right around them) are a
  safe harbor where no encounter can trigger.
- Visual pass: a real pixel font (Kenney Pixel, via FreeType) and bordered panel/button chrome
  replace the default placeholder look everywhere; every icon now gets an automatic outline for
  a more consistent "pixel art" read; the port marker on the map is a proper watchtower icon
  instead of a plain dot. The whole UI also renders 1.5x bigger.
- Settings: a Fullscreen toggle; Resolution now only applies while Fullscreen is on, so windowed
  mode is always freely resizable by dragging the window instead of being tied to a preset list.
- Right-click-drag camera panning (1:1 with the cursor), alongside the existing edge-of-screen
  panning.
- The world map is twice its previous size and sailing speeds are substantially slower across
  the board, so a voyage between ports takes real time instead of a few seconds.

### Fixed
- A port-icon rendering change had silently dropped a required projection-matrix reset, so the
  rejected-click marker and the autopilot route line were drawing in the minimap's coordinate
  space instead of the main view's - looked exactly like clicks landing in the wrong place.
- Clicking a new destination while chasing a ship didn't cancel the chase, leaving the ship
  "stuck" following the old target in a straight line with no obstacle avoidance instead of
  respecting the new course.
- Water/land collision sampling assumed world coordinates matched the map image's pixels 1:1;
  broke once the world was resized independent of the source image's resolution, now scales
  correctly. Single-port factions (France, the Netherlands) could also get stuck endlessly
  re-targeting their own only port instead of patrolling.

## [0.3.0] - 2026-08-03

### Added
- Background music: a rotating playlist of three sailing tracks, a dedicated combat track, and a
  port-arrival cue, switching automatically with what the player is doing (sailing/in port/
  fighting).
- Master volume slider and mute toggle (Settings) affecting both music and sound effects; new SFX
  for entering the market and the shipyard, on top of the existing cannon fire/hit/coins/click.
- Port screen redesign: arriving at a port now opens a city hub with icon buttons for **Market**,
  **Shipyard**, and a **Commandant's Office** (a stub reserved for future quests) instead of one
  combined panel. Goods have hand-drawn icons in the market; ships have sprite thumbnails in the
  shipyard.
- Main menu / title screen: **New Game** (captain name entry), **Load**, **Save**, and
  **Settings** (volume, mute, window resolution, and a "check for updates" placeholder). `Esc`
  opens the same menu as a pause screen during play and resumes exactly where play left off,
  including mid-port or mid-combat.
- Save/load: game state (captain name, gold, ship, cargo, position) persists to JSON files under
  the user's home directory, independent of wherever the game is installed/run from; settings
  persist the same way.
- Combat visuals: ship sprites for both sides, animated cannonball flights, a hit flash, a miss
  chance, wider ship spacing, and the combat screen is now centered instead of anchored top-left.
- Five more ports - Santiago de Cuba, Bridgetown, Willemstad, Veracruz, Portobelo (12 total) -
  and four more tradeable goods - Coffee, Cacao, Cloth, Silver (10 total) - with per-port price
  specialties reflecting real Caribbean-era trade patterns.

### Changed
- Player starting gold raised to make ship upgrades easier to reach for testing; economy balance
  is still a known open item.

## [0.2.0] - 2026-08-02

### Added
- Port screen: a market (buy/sell 6 goods, prices differ per port) and a shipyard (3 ship tiers -
  Sloop, Brigantine, Galleon - with real speed/cargo/combat differences, purchasable with gold).
- Turn-based combat: random encounters while sailing, Fire Cannons / Attempt to Flee, with
  victory/defeat/flee outcomes affecting gold and cargo.
- Ship sprite art from Kenney's Pirate Pack (CC0) replacing the placeholder triangle; sprite
  scales and tints per ship tier.
- Camera zoom (mouse wheel), edge-of-screen panning while sailing (clamped to map bounds), and a
  minimap (top-right) showing the current view as a rectangle.
- Port name labels on the map.
- Visual feedback (a brief red X) when clicking land or an otherwise invalid destination, instead
  of silently doing nothing.

### Fixed
- The GL viewport rectangle (letterbox bars) wasn't being reliably re-applied every frame, which
  desynced rendering from mouse click coordinates - most noticeable the more the window's aspect
  ratio diverged from the map's. Now re-applied every frame, for both the main view and the
  port/combat UI screens.
- Port click-detection radius was too small to reliably hit the small port markers; increased,
  and the markers themselves are slightly larger.

## [0.1.0] - 2026-08-02

### Added
- Project scaffold: Gradle multi-module libGDX project (`core` + `lwjgl3`), Kotlin, JDK 17.
- World map built from real-world relief map data covering the Caribbean basin and surrounding
  coasts, used as the actual playing field.
- Water/land collision sampled directly from the map image's pixels, so the sailable area always
  matches what's drawn.
- Manual sailing (WASD/arrow keys) with coastline collision.
- Click-to-set-course autopilot with A* pathfinding around islands; any manual input cancels
  autopilot and returns direct control.
- Seven placeholder ports (Havana, Port Royal, Santo Domingo, San Juan, Cartagena, Nassau,
  Port-au-Prince), clickable to set a course.
