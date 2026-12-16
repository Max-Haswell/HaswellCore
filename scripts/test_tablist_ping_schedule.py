import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PATCH = ROOT / "patches/net/minecraft/server/management/ServerConfigurationManager.java.patch"
CONFIG = ROOT / "src/main/java/io/github/haswellcore/HaswellCoreConfigs.java"


def patched_hunks(path):
    """Return the source text produced by each patch hunk (context plus additions)."""
    hunks = []
    current = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("@@"):
            if current is not None:
                hunks.append("\n".join(current))
            current = []
        elif current is not None:
            if line.startswith("+") and not line.startswith("+++"):
                current.append(line[1:])
            elif line.startswith(" "):
                current.append(line[1:])
    if current is not None:
        hunks.append("\n".join(current))
    return hunks


def scheduled_players(player_count, cycle_ticks, cycles=2):
    """Model the bucket boundaries used by sendPlayerInfoToAllPlayers."""
    times_by_player = [[] for _ in range(player_count)]
    bucket_sizes = []
    player_ping_index = 0
    for tick in range(cycle_ticks * cycles):
        player_ping_index += 1
        if player_ping_index >= cycle_ticks:
            player_ping_index = 0
        first_player = player_ping_index * player_count // cycle_ticks
        after_last_player = (player_ping_index + 1) * player_count // cycle_ticks
        bucket_sizes.append(after_last_player - first_player)
        for player in range(first_player, after_last_player):
            times_by_player[player].append(tick)
    return times_by_player, bucket_sizes


class TabListPingScheduleTests(unittest.TestCase):
    def test_patch_buckets_players_across_the_whole_interval(self):
        hunk = next(hunk for hunk in patched_hunks(PATCH) if "sendPlayerInfoToAllPlayers()" in hunk)

        self.assertIn("long requestedCycleTicks", hunk)
        self.assertIn("int cycleTicks = (int) Math.min(requestedCycleTicks, Integer.MAX_VALUE);", hunk)
        self.assertIn("long firstPlayer = (long) this.playerPingIndex * playerCount / cycleTicks;", hunk)
        self.assertIn("long afterLastPlayer = (long) (this.playerPingIndex + 1) * playerCount / cycleTicks;", hunk)
        self.assertNotIn("index += cycleTicks", hunk)
        self.assertNotIn("this.playerPingIndex < this.playerEntityList.size()", hunk)

    def test_default_interval_is_five_seconds(self):
        config = CONFIG.read_text(encoding="utf-8")
        self.assertIn("public int haswell_tabListPingInterval = 5;", config)

    def test_small_player_count_is_evenly_spaced_and_each_player_updates_once_per_cycle(self):
        cycle_ticks = 100  # five seconds at twenty ticks per second
        times, bucket_sizes = scheduled_players(player_count=20, cycle_ticks=cycle_ticks)

        self.assertEqual([2] * 20, [len(player_times) for player_times in times])
        self.assertTrue(all(player_times[1] - player_times[0] == cycle_ticks for player_times in times))
        first_cycle = bucket_sizes[:cycle_ticks]
        active_ticks = [tick for tick, count in enumerate(first_cycle) if count]
        self.assertEqual(20, len(active_ticks))
        self.assertEqual([5] * 19, [b - a for a, b in zip(active_ticks, active_ticks[1:])])
        self.assertEqual(1, max(first_cycle))

    def test_large_player_count_spreads_updates_evenly_over_five_seconds(self):
        cycle_ticks = 100
        times, bucket_sizes = scheduled_players(player_count=1000, cycle_ticks=cycle_ticks)

        self.assertEqual([2] * 1000, [len(player_times) for player_times in times])
        first_cycle = bucket_sizes[:cycle_ticks]
        self.assertEqual(1000, sum(first_cycle))
        self.assertEqual({10}, set(first_cycle))

    def test_nonpositive_interval_disables_pings_before_division(self):
        hunk = next(hunk for hunk in patched_hunks(PATCH) if "sendPlayerInfoToAllPlayers()" in hunk)

        self.assertIn("if (requestedCycleTicks <= 0L)", hunk)
        self.assertLess(hunk.index("if (requestedCycleTicks <= 0L)"), hunk.index("/ cycleTicks"))


if __name__ == "__main__":
    unittest.main()
