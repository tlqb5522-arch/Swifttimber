# Swift Timber

Fabric mod for Minecraft 26.3. Chop one log of a natural tree with an axe and the whole tree comes down at once.

- The tree is every connected log of the same wood (Oak Log, Oak Wood and their stripped versions count as one), from the cut upward: cut mid-trunk and the stump stays.
- Only natural trees: the logs must touch leaves the game generated (not placed by a player), so log houses and pillars are safe. Nether stems count with their Wart Blocks.
- Every log breaks in the same tick through the game's own block-breaking for players: axe wear per log, Fortune / Silk Touch, hunger, stats and claim/protection mods all work as if you chopped each one.
- Leaves that no longer have a log within 6 blocks drop right away (Saplings, Apples, Sticks as usual); a neighbouring tree keeps its leaves.
- Drops and experience are gathered at your feet. Stops before your axe breaks. Sneak to chop a single log.
- Server-side: clients don't need it.

Config: `config/swifttimber.json` (`maxLogs`, `sneakToChopOne`, `requireAxe`, `minLeaves`, `breakLeaves`, `gatherDrops`, `keepDurability`, `inCreative`).

License: MIT.
