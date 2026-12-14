# LetterSurvival Plugin (v2.1.0 — Paper 1.21.11)

Features:
1. **Starter Tools:** Players receive `STONE_SWORD`, `STONE_PICKAXE`, and `STONE_AXE` on first join and respawn.
2. **5-Minute BossBar Countdown on `/ls start`:** Starts with a 5-minute countdown first; the BossBar stays visible from 5:00 down to 2:00, then hides for the last 2 minutes before spinning.
3. **Weighted Letter Spin (5 Easy : 5 Medium : 1 Hard, No Extreme):**
   - **Easy (10s, weight 5):** `B, C, D, G, O, S, T, W`
   - **Medium (20s, weight 5):** `A, F, I, L, M, P, R`
   - **Hard (30s, weight 1):** `E, H, J, K, N, V, Y`
   - **Extreme (weight 0 - disabled):** `Q, U, X, Z`
4. **Smooth Void Clearing & 10s Restore:** Clears a 10-block radius down to the void in smooth per-tick batches with particles (zero lag spike), keeping matching blocks intact, then restores everything smoothly after 10 seconds.
5. **Hourly Least-Deaths Leaderboard:** Every hour, announces the ranked leaderboard with `#1` going to the player with the fewest deaths.

## Commands
- `/ls start` — Available to all players (`lettersurvival.start`).
- `/ls stop` — Admin/OP only (`lettersurvival.admin`).
- `/ls spin` — Admin/OP only (`lettersurvival.admin`).
- `/ls reload` — Admin/OP only (`lettersurvival.admin`).
