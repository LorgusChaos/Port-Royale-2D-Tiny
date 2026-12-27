# Names, tempers, fights and wrecks

Who the ships of the world are, how they fight, and what is left of them. The code is `world/SeaFights.kt`,
`world/Temper.kt`, `world/ShipNames.kt`, `world/Wreckage.kt` and `world/Newcomers.kt`. Hand-written: the
numbers are constants in those files. For raids see [raids.md](raids.md).

## A ship and her captain

Every ship has a name of her flag, or a pirate's, that nobody else afloat bears, and two traits from 0 to 1,
rolled apart when she is fitted out:

| | At 0 | At 1 |
| --- | --- | --- |
| **Boldness**: breaks off a fight at | half her hull | a fifth of it |
| **Boldness**: the odds she sees for herself | half of what they are | half as much again |
| **Persistence**: stays after a ship that runs | 30 seconds | 2 minutes |

A pirate on a raid is half way from her own boldness to the greatest. One of the player's own class whose
boldness is under 0.4 does not attack the player: she comes up to 40 units and asks, "Fight" or "Sail On".

## A fight

- It begins when a hunter comes within 40 units of her prey, outside harbour water. Each ship fires at an
  enemy of her own choosing, the nearest, and no more than two at one. A broadside every 4 seconds carries
  58 units. The damage and the chance to miss are those of the player's own fights.
- **Breaking off.** Whoever is down to her limit makes for home and gets one more broadside after her: a
  pirate goes to the lair and stays until she has nine tenths of her hull, a warship to the nearest port of
  her flag, a merchantman into any harbour, a captain of the player's into the nearest one, at the player's
  cost. A full repair takes 150 seconds.
- A ship at her limit attacks nobody, and a pirate like that runs from the player whatever the classes.
- Whoever stays is not to be had for another fight for 20 to 40 seconds.
- **Taking a pirate off a merchantman** is worth 2 with her flag when the pirate is sunk. Sinking a merchantman
  costs 12, a warship 15.

In fifty hours with nobody at the keyboard some 85 fights an hour were counted, a quarter of a minute each
as a rule, and one in five ended with somebody on the bottom. A pirate lives about 25 minutes.

## What is left

| Sunk | On the water |
| --- | --- |
| Merchantman | 1 to 3 units of her cargo; one in three a sailor who pays 300 to 700 to be taken home |
| Pirate | every other time 1 or 2 units of some good |
| Warship | planks |
| A captain of the player's | up to 3 units of the cargo |

It floats for five minutes. Sail over it to take it. After the first minute any ship that passes within 10
units may have it, except the one that sank her and the player's captains.

**The next one** comes in the place of a pirate after 3 to 5 minutes, from the lair or over the edge of the
chart, and of anybody else after 5 to 10, out of a harbour of the same flag.

## Fame

A pirate who has sunk three ships is famous. The taverns name her, say what she is like and which port she is
nearest to at that moment, and she is worth three times her ordinary price; five times with a raid's plunder
aboard. Failing that they tell who sank whom last, for twenty minutes.
