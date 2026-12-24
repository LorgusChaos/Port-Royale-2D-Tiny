# Raids

What the pirates do as a band, what comes of it, and what the game says about it. The code is
`world/Raids.kt`; the book kept on one raid is `world/PirateRaid.kt`. Hand-written: the numbers are
the constants at the top of those files.

## When and where

One raid at a time. The quiet between two of them is drawn at random, five minutes on average, and
wears away faster the bolder the pirates are. Counting the time it takes to gather and get there,
one reaches its place every 20 minutes or so: rarely sooner than 10, now and then after 50.

**Where** depends on trade: the more goods have changed hands at a port in the last half hour, the
likelier it is to be chosen. The player's own trade is not counted. A town that is rebuilding is
left alone, and one with new walls is chosen half as often.

**How bold they are** (`Raids.daring`, 1 is ordinary) decides how soon they come again and what for:
at 1 seven raids in ten are on a town, and between two and eight and a half in ten at the ends of
the scale. A town plundered makes them bolder, a beating the reverse, and it wears off in an hour.

| Kind | Who comes | What they do | How long |
| --- | --- | --- | --- |
| Siege | the 4 stoutest pirates | lie off one town, then go into its harbour | 3 to 7 minutes, then the storm |
| Lane | the 3 fastest | hunt merchantmen between two ports | 8 to 12 minutes, or until they have taken 3 |

A pirate on a raid does not pick a fight with a warship, but gets one: the town's owner sends its
two nearest after a minute and a half to three minutes, more next time if they are lost. Word of a
raid at sea takes three times as long, and two powers with a port each on the lane send one apiece.

## How it ends

| | Ends when | What is left |
| --- | --- | --- |
| **Driven off** | no pirate is left, or a single one off a town | nothing; the pirates lose heart |
| **Beaten back** (siege) | the town's guns are too much for whoever got into the harbour | the raiders go home with half their hulls |
| **Plundered** (siege) | they are not | see below; the raiders ride low and are worth three times the gold until they reach their lair |
| **Laden** (lane) | their holds are full, or the time is up and they have taken something | the same, and the cargoes they took never arrive |
| **Empty-handed** (lane) | the time is up | nothing |

The storm is a throw between the raiders in the harbour, a whole hull counting 1 and a battered one
less, and the town's guns: 1.1 for a small town, 1.8 for a middling one, 2.6 for a large, and 2 more
for new walls. In ninety hours with nobody at the keyboard four sieges in ten were driven off, three
beaten back, and one in four ended in plunder; of raids at sea every other one was driven off.

## A plundered town

- **Its three richest stores are empty**: richest by what was in them, so a sugar town loses its sugar.
- **It wants wood**: 15 units in a small town, 25 in a middling one, 40 in a large. Until it has them
  it pays the top of its price for wood and parts with none, and all its stores fill three times as
  slowly. Merchantmen bring it in about 25 minutes; one good load from the player does it at once.
  With nobody bringing any it finds the wood by itself in two hours, a logging town much sooner.
- **Then it has new walls** for two hours.

## While pirates lie off a town

No merchantman and no captain leaves it, or leaves for it. A merchantman on its way there already turns
back in sight of the pirates and sells its cargo somewhere else; a captain of the player's sails on.
Nobody runs into it for shelter. The player is free to come and go. In port nothing can happen to the
player's ship, hold or warehouse.

## What the player gets for helping

Standing with the town's owner: 3 for each raider sunk at the place, and up to 5 for the wood, by
the share of it brought - by the player or by a captain.

## What the game says

A window at the start and at the end, and only if it is the player's business: they are less than a
minute's sail away, a captain's route goes there, or, for a siege, they keep a warehouse in the town.
Otherwise it is on the map (red round the town, or over the stretch of sea) and in the taverns,
which tell of a raid before anything else.
