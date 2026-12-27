# Raids

What the pirates do as a band, what comes of it, and what the game says about it. The code is
`world/Raids.kt`, and for sieges `world/Siege.kt`, `world/Cordon.kt` and `world/Fort.kt`; the book kept on
one raid is `world/PirateRaid.kt`. Hand-written: the numbers are the constants at the top of those files.

## When and where

One raid at a time. The quiet between two of them is drawn at random, five minutes on average, and
wears away faster the bolder the pirates are. Counting the time it takes to gather and get there,
one reaches its place every 20 minutes or so, and every other one is a siege.

**Where** depends on trade: the more goods have changed hands at a port in the last half hour, the
likelier it is to be chosen. The player's own trade is not counted. A town that is rebuilding is
left alone, and one with new walls is chosen half as often.

**How bold they are** (`Raids.daring`, 1 is ordinary) decides how soon they come again and what for:
at 1 seven raids in ten are on a town, and between two and eight and a half in ten at the ends of
the scale. A town plundered makes them bolder, a beating the reverse, and it wears off in an hour. For a
town they wait up to three minutes until five of them are fit for it, then go with four, and if there are
not four after seven minutes they go to sea instead. Whoever is lost while they gather is replaced.

| Kind | Who comes | What they do | How long |
| --- | --- | --- | --- |
| Siege | the 5 stoutest pirates | lie across the way into one town, then storm it | 3 to 7 minutes, then the storm |
| Lane | the 3 fastest | hunt merchantmen between two ports | 8 to 12 minutes, or until they have taken 3 |

Pirates on a lane do not pick a fight with a warship, but get one: word of a raid at sea reaches the owners
of the two ports in five to nine minutes, and they send one ship apiece, or two if both ports are one
power's. More come the next time if these are lost.

## A siege

**The cordon.** Each of the five has a post of her own and lies there. The posts are 110 to 155 units from the
quay *by water*, at least 44 apart and outside every harbour: first on the way most ships come, then wherever
the ways in are worst watched. Off a coast or in a bay that makes an arc, round a small island (Nassau,
Providencia, St John's, Grenada) a ring, drawn in to 86 to 95 units from the town so that each can come to the
help of the others, and in the narrows before Port-au-Prince and Demerara two rows.
However a ship comes in she passes within 110 units of a post. When one of them is lost the others close the gap,
and it is the least important post that stays empty.

**Whom they go out for.** Whoever comes within 120 units of a post is met by one of them, the nearest:

| Who comes | What happens |
| --- | --- |
| A merchantman, a captain of the player's, the player | one goes after them, no further than 130 units from her post, and straight back |
| A warship of any flag | the nearest fights her, and the neighbours come to help, two to a warship at most |
| Anybody they have no business with | pirates who are not of the band and warships nobody has sent for sail round |

One who has just let the player go, or is no match for them, leaves it to the next.

A merchantman bound for the town turns back in sight of them, all but the boldest tenth, who try to slip
through. One gets in every fifth siege.

**The squadron.** The town sends for the two nearest warships of its flag 45 seconds to two minutes after the
cordon closes; for three if the last two were beaten. They gather some 300 units off, the first waits up to two
and a half minutes for the second, and they go in together at the nearest pirate, as a rule three minutes into
the siege. On the way in they turn aside for nobody, though an enemy of their flag who comes alongside has a fight
on their hands. One who has had enough is mended in *another* port of her flag and has done with this siege. The
last of them does not fight on against three. There is no second squadron. A warship in the harbour stays
there and helps the fort.

**The storm.** When the time is up, and nobody is fighting (or a minute later all the same), the pirates draw up
off the town and fire on it. The fort answers:

| Town | Walls | Batteries |
| --- | --- | --- |
| Small | 500 | 1 |
| Middling | 550 | 2 |
| Large | 600 | 3 |
| With new walls | half as much again | one more |
| For each warship in the harbour | | one more |

A battery fires every 4 seconds at one of them, whichever it likes, takes 4 to 9 off her and misses one time in
five. The pirates fire their ordinary broadsides. For those who fight there, the squadron and a player who goes
after one of them, the harbour is no safe water while it lasts; for everybody else it is. With the walls down
one goes alongside and loads for ten seconds, and that is the plundering.

## How it ends

| | Ends when | What is left |
| --- | --- | --- |
| **Driven off** | no pirate is left; off a town, fewer than three, or fewer than three in a storm the squadron had a hand in | nothing; the pirates lose heart |
| **Beaten back** (siege) | fewer than three can fight on before the walls, or 70 seconds have passed | the raiders go home with the fort's shot in them |
| **Plundered** (siege) | the walls are down | see below; the raiders ride low and are worth three times the gold until they reach their lair |
| **Laden** (lane) | their holds are full, or the time is up and they have taken something | the same, and the cargoes they took never arrive |
| **Empty-handed** (lane) | the time is up | nothing |

If fewer than three get as far as the town there is no siege, and nobody hears of it. In two hundred hours
with nobody at the keyboard, 282 sieges: not quite half were driven off, a third ended in plunder, and the rest
of the towns held. A siege lasts four or five minutes and a storm half a
minute to fifty seconds. Of raids at sea seven in ten were driven off.

## A plundered town

- **Its three richest stores are empty**: richest by what was in them, so a sugar town loses its sugar.
- **It wants wood**: 15 units in a small town, 25 in a middling one, 40 in a large. Until it has them
  it pays the top of its price for wood and parts with none, and all its stores fill three times as
  slowly. Merchantmen bring it in about 25 minutes; one good load from the player does it at once.
  With nobody bringing any it finds the wood by itself in two hours, a logging town much sooner.
- **It smokes** until then, from three places at first and from one in the end.
- **Then it has new walls** for two hours.

## While pirates lie off a town

No merchantman, warship or captain leaves it, or leaves for it. A merchantman on its way there already turns
back in sight of the pirates and sells its cargo somewhere else; a captain of the player's sails on.
Nobody runs into it for shelter. The player is free to come and go. In port nothing can happen to the
player's ship, hold or warehouse.

## What the player gets for helping

Standing with the town's owner: 3 for each raider sunk at the place, and up to 5 for the wood, by
the share of it brought - by the player or by a captain.

## What the game says

A window at the start, when the storm begins and at the end, and only if it is the player's business: they are less than a
minute's sail away, a captain's route goes there, or, for a siege, they keep a warehouse in the town.
Otherwise it is on the map (red round the town, or over the stretch of sea; "Under siege", and "Storm!"
with what is left of the walls) and in the taverns, which tell of a raid before anything else.
