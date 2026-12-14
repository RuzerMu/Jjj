package com.example.lettersurvival;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class ChallengeManager implements Listener {

    public enum MatchMode {
        ANY_WORD,
        STARTS_WITH
    }

    public enum Difficulty {
        EASY("Easy", ChatColor.GREEN),
        MEDIUM("Medium", ChatColor.YELLOW),
        HARD("Hard", ChatColor.RED),
        EXTREME("Extreme", ChatColor.DARK_PURPLE);

        final String label;
        final ChatColor color;

        Difficulty(String label, ChatColor color) {
            this.label = label;
            this.color = color;
        }
    }

    private static class SavedBlock {
        final World world;
        final int x;
        final int y;
        final int z;
        final BlockData data;

        SavedBlock(World world, int x, int y, int z, BlockData data) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.data = data;
        }
    }

    private final LetterSurvivalPlugin plugin;
    private final Random random = new Random();

    private boolean running = false;
    private boolean roundActive = false;

    private BukkitTask activeTask;
    private BukkitTask blockAnimationTask;
    private BukkitTask leaderboardTask;
    private BossBar waitBossBar;

    private final List<SavedBlock> savedBlocks = new ArrayList<>();
    private final Map<UUID, Integer> deathCounts = new HashMap<>();
    private final Map<UUID, String> knownNames = new HashMap<>();

    private boolean giveStarterTools;
    private int spinDurationTicks;
    private int spinIntervalTicks;
    private int restoreAfterSeconds;
    private int delayBetweenRoundsSeconds;
    private int bossbarHideAtSeconds;
    private int blocksPerTickClear;
    private int blocksPerTickRestore;
    private int horizontalRadius;
    private int clearHeightAbove;
    private boolean removeBedrock;
    private MatchMode matchMode;
    private int leaderboardIntervalSeconds;
    private boolean resetDeathsHourly;
    private Set<String> enabledWorlds;

    private final Map<Difficulty, Integer> difficultyTimeMap = new HashMap<>();
    private final Map<Difficulty, Integer> tierWeights = new HashMap<>();
    private final Map<Difficulty, List<Character>> tierLetters = new HashMap<>();
    private final Map<Character, Difficulty> letterDifficultyMap = new HashMap<>();

    public ChallengeManager(LetterSurvivalPlugin plugin) {
        this.plugin = plugin;
        this.waitBossBar = Bukkit.createBossBar("LetterSurvival", BarColor.BLUE, BarStyle.SOLID);
        this.waitBossBar.setVisible(false);

        for (Player player : Bukkit.getOnlinePlayers()) {
            deathCounts.putIfAbsent(player.getUniqueId(), 0);
            knownNames.put(player.getUniqueId(), player.getName());
            waitBossBar.addPlayer(player);
        }

        reloadSettings();
        startLeaderboardTask();
    }

    public void reloadSettings() {
        this.giveStarterTools = plugin.getConfig().getBoolean("give-starter-tools", true);
        this.spinDurationTicks = Math.max(10, plugin.getConfig().getInt("spin-duration-ticks", 40));
        this.spinIntervalTicks = Math.max(1, plugin.getConfig().getInt("spin-interval-ticks", 2));
        this.restoreAfterSeconds = Math.max(1, plugin.getConfig().getInt("restore-after-seconds", 10));
        this.delayBetweenRoundsSeconds = Math.max(1, plugin.getConfig().getInt("delay-between-rounds-seconds", 300));
        this.bossbarHideAtSeconds = Math.max(0, plugin.getConfig().getInt("bossbar-hide-at-seconds", 120));
        this.blocksPerTickClear = Math.max(100, plugin.getConfig().getInt("blocks-per-tick-clear", 1200));
        this.blocksPerTickRestore = Math.max(100, plugin.getConfig().getInt("blocks-per-tick-restore", 2000));
        this.horizontalRadius = Math.max(1, plugin.getConfig().getInt("horizontal-radius", 10));
        this.clearHeightAbove = Math.max(0, plugin.getConfig().getInt("clear-height-above", 10));
        this.removeBedrock = plugin.getConfig().getBoolean("remove-bedrock", true);
        this.leaderboardIntervalSeconds = Math.max(60, plugin.getConfig().getInt("leaderboard-interval-seconds", 3600));
        this.resetDeathsHourly = plugin.getConfig().getBoolean("reset-deaths-hourly", false);

        String modeStr = plugin.getConfig().getString("match-mode", "STARTS_WITH").toUpperCase();
        try {
            this.matchMode = MatchMode.valueOf(modeStr);
        } catch (IllegalArgumentException e) {
            this.matchMode = MatchMode.STARTS_WITH;
        }

        difficultyTimeMap.clear();
        difficultyTimeMap.put(Difficulty.EASY, Math.max(5, plugin.getConfig().getInt("difficulty-times.easy", 10)));
        difficultyTimeMap.put(Difficulty.MEDIUM, Math.max(5, plugin.getConfig().getInt("difficulty-times.medium", 20)));
        difficultyTimeMap.put(Difficulty.HARD, Math.max(5, plugin.getConfig().getInt("difficulty-times.hard", 30)));
        difficultyTimeMap.put(Difficulty.EXTREME, Math.max(5, plugin.getConfig().getInt("difficulty-times.extreme", 40)));

        tierWeights.clear();
        tierWeights.put(Difficulty.EASY, Math.max(0, plugin.getConfig().getInt("tier-weights.easy", 5)));
        tierWeights.put(Difficulty.MEDIUM, Math.max(0, plugin.getConfig().getInt("tier-weights.medium", 5)));
        tierWeights.put(Difficulty.HARD, Math.max(0, plugin.getConfig().getInt("tier-weights.hard", 1)));
        tierWeights.put(Difficulty.EXTREME, Math.max(0, plugin.getConfig().getInt("tier-weights.extreme", 0)));

        tierLetters.clear();
        letterDifficultyMap.clear();
        loadTier("letter-tiers.easy", Difficulty.EASY);
        loadTier("letter-tiers.medium", Difficulty.MEDIUM);
        loadTier("letter-tiers.hard", Difficulty.HARD);
        loadTier("letter-tiers.extreme", Difficulty.EXTREME);

        this.enabledWorlds = new HashSet<>(plugin.getConfig().getStringList("enabled-worlds"));
        startLeaderboardTask();
    }

    private void loadTier(String path, Difficulty difficulty) {
        List<Character> list = new ArrayList<>();
        for (String s : plugin.getConfig().getStringList(path)) {
            if (s != null && !s.isEmpty()) {
                char c = Character.toUpperCase(s.charAt(0));
                list.add(c);
                letterDifficultyMap.put(c, difficulty);
            }
        }
        tierLetters.put(difficulty, list);
    }

    public boolean isRunning() {
        return running;
    }

    public void startLoop() {
        stopLoop();
        running = true;
        // Start with the 5-minute countdown first before spinning
        startWaitCountdownBeforeSpin();
    }

    public void stopLoop() {
        running = false;
        roundActive = false;
        if (activeTask != null) {
            activeTask.cancel();
            activeTask = null;
        }
        if (blockAnimationTask != null) {
            blockAnimationTask.cancel();
            blockAnimationTask = null;
        }
        waitBossBar.setVisible(false);
        restoreSavedBlocksSync(false);
    }

    public void shutdown() {
        stopLoop();
        if (leaderboardTask != null) {
            leaderboardTask.cancel();
            leaderboardTask = null;
        }
        waitBossBar.removeAll();
    }

    public void triggerSingleRound() {
        if (roundActive) {
            return;
        }
        waitBossBar.setVisible(false);
        if (activeTask != null) {
            activeTask.cancel();
            activeTask = null;
        }
        startSpinPhase();
    }

    private void startWaitCountdownBeforeSpin() {
        if (!running) {
            return;
        }
        final int totalWait = delayBetweenRoundsSeconds;

        activeTask = new BukkitRunnable() {
            int secondsLeft = totalWait;

            @Override
            public void run() {
                if (!running) {
                    waitBossBar.setVisible(false);
                    cancel();
                    return;
                }

                if (secondsLeft > 0) {
                    // Show BossBar from 5m down to 2m; hide at <= 2m (120s)
                    if (secondsLeft > bossbarHideAtSeconds) {
                        waitBossBar.setTitle(ChatColor.AQUA + "Next Spin in " + ChatColor.WHITE + formatTime(secondsLeft));
                        waitBossBar.setProgress(Math.max(0.0, Math.min(1.0, (double) secondsLeft / totalWait)));
                        waitBossBar.setVisible(true);
                    } else {
                        waitBossBar.setVisible(false);
                    }
                    secondsLeft--;
                } else {
                    waitBossBar.setVisible(false);
                    cancel();
                    startSpinPhase();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void startSpinPhase() {
        roundActive = true;
        final int totalSteps = Math.max(1, spinDurationTicks / spinIntervalTicks);

        activeTask = new BukkitRunnable() {
            int step = 0;
            char currentLetter = pickWeightedLetter();

            @Override
            public void run() {
                if (!roundActive) {
                    cancel();
                    return;
                }

                currentLetter = pickWeightedLetter();
                String title = ChatColor.WHITE + "" + ChatColor.BOLD + currentLetter;
                String subtitle = ChatColor.WHITE + "Spinning...";

                for (Player player : getEligiblePlayers()) {
                    player.sendTitle(title, subtitle, 0, 10, 0);
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.3f);
                }

                step++;
                if (step >= totalSteps) {
                    cancel();
                    startSearchCountdownPhase(currentLetter);
                }
            }
        }.runTaskTimer(plugin, 0L, spinIntervalTicks);
    }

    private void startSearchCountdownPhase(char targetLetter) {
        Difficulty diff = letterDifficultyMap.getOrDefault(targetLetter, Difficulty.MEDIUM);
        int searchSeconds = difficultyTimeMap.getOrDefault(diff, 20);

        activeTask = new BukkitRunnable() {
            int secondsLeft = searchSeconds;

            @Override
            public void run() {
                if (!roundActive) {
                    cancel();
                    return;
                }

                if (secondsLeft > 0) {
                    String formattedTime = formatTime(secondsLeft);
                    String actionBar = ChatColor.WHITE + "" + ChatColor.BOLD + targetLetter
                            + ChatColor.GRAY + " [" + diff.color + diff.label + ChatColor.GRAY + "] | "
                            + ChatColor.GOLD + "Gone in " + formattedTime;

                    boolean showTitle = (secondsLeft == searchSeconds)
                            || (secondsLeft <= 10);

                    for (Player player : getEligiblePlayers()) {
                        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(actionBar));
                        if (showTitle) {
                            player.sendTitle(
                                    ChatColor.WHITE + "" + ChatColor.BOLD + targetLetter,
                                    diff.color + diff.label + ChatColor.GOLD + " - Gone in " + formattedTime,
                                    0, 25, 5
                            );
                            float pitch = secondsLeft <= 3 ? 1.5f : 1.0f;
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, pitch);
                        }
                    }
                    secondsLeft--;
                } else {
                    cancel();
                    executeSmoothVoidPhase(targetLetter);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void executeSmoothVoidPhase(char targetLetter) {
        for (Player player : getEligiblePlayers()) {
            player.sendTitle(
                    ChatColor.WHITE + "" + ChatColor.BOLD + "Gone!",
                    ChatColor.RED + "Restoring in " + restoreAfterSeconds + "s",
                    0, 40, 10
            );
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.7f);
        }

        // Collect all non-matching blocks sorted top-to-bottom for a lively crumbling effect without lag
        savedBlocks.clear();
        List<Block> blocksToClear = new ArrayList<>();
        Set<String> visitedCoords = new HashSet<>();

        for (Player player : getEligiblePlayers()) {
            World world = player.getWorld();
            Location loc = player.getLocation();

            int centerX = loc.getBlockX();
            int centerY = loc.getBlockY();
            int centerZ = loc.getBlockZ();

            int minX = centerX - horizontalRadius;
            int maxX = centerX + horizontalRadius;
            int minZ = centerZ - horizontalRadius;
            int maxZ = centerZ + horizontalRadius;
            int minY = world.getMinHeight();
            int maxY = Math.min(world.getMaxHeight() - 1, centerY + clearHeightAbove);

            for (int y = maxY; y >= minY; y--) {
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                            continue;
                        }
                        String key = coordKey(world, x, y, z);
                        if (!visitedCoords.add(key)) {
                            continue;
                        }

                        Block block = world.getBlockAt(x, y, z);
                        Material type = block.getType();
                        if (isAir(type)) {
                            continue;
                        }
                        if (!removeBedrock && type == Material.BEDROCK) {
                            continue;
                        }
                        if (matchesLetter(type, targetLetter)) {
                            continue;
                        }

                        savedBlocks.add(new SavedBlock(world, x, y, z, block.getBlockData().clone()));
                        blocksToClear.add(block);
                    }
                }
            }
        }

        // Clear blocks smoothly in batches per tick so it looks lively and avoids server lag
        blockAnimationTask = new BukkitRunnable() {
            int index = 0;

            @Override
            public void run() {
                if (!roundActive || index >= blocksToClear.size()) {
                    cancel();
                    return;
                }

                int end = Math.min(index + blocksPerTickClear, blocksToClear.size());
                for (int i = index; i < end; i++) {
                    Block block = blocksToClear.get(i);
                    BlockData oldData = block.getBlockData();
                    block.setType(Material.AIR, false);

                    // Spawn subtle block break particles on occasional surface blocks for lively visual
                    if (i % 18 == 0) {
                        Location pLoc = block.getLocation().add(0.5, 0.5, 0.5);
                        block.getWorld().spawnParticle(Particle.BLOCK, pLoc, 2, 0.25, 0.25, 0.25, oldData);
                    }
                }
                index = end;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        // Schedule block restoration after restore-after-seconds (default 10s)
        activeTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (blockAnimationTask != null) {
                    blockAnimationTask.cancel();
                    blockAnimationTask = null;
                }
                restoreSavedBlocksSmoothly();
            }
        }.runTaskLater(plugin, restoreAfterSeconds * 20L);
    }

    private void restoreSavedBlocksSmoothly() {
        if (savedBlocks.isEmpty()) {
            finishRound();
            return;
        }

        final List<SavedBlock> toRestore = new ArrayList<>(savedBlocks);
        savedBlocks.clear();

        blockAnimationTask = new BukkitRunnable() {
            // Restore from bottom to top (reverse order of top-to-bottom collection)
            int index = toRestore.size() - 1;

            @Override
            public void run() {
                int processed = 0;
                while (index >= 0 && processed < blocksPerTickRestore) {
                    SavedBlock saved = toRestore.get(index);
                    Block block = saved.world.getBlockAt(saved.x, saved.y, saved.z);
                    if (isAir(block.getType())) {
                        block.setBlockData(saved.data, false);
                    }
                    index--;
                    processed++;
                }

                if (index < 0) {
                    cancel();
                    finishRound();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void finishRound() {
        for (Player player : getEligiblePlayers()) {
            player.sendTitle(ChatColor.GREEN + "Restored!", "", 0, 30, 10);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
        }
        roundActive = false;
        if (running) {
            startWaitCountdownBeforeSpin();
        }
    }

    private void restoreSavedBlocksSync(boolean notify) {
        if (!savedBlocks.isEmpty()) {
            for (SavedBlock saved : savedBlocks) {
                Block block = saved.world.getBlockAt(saved.x, saved.y, saved.z);
                if (isAir(block.getType())) {
                    block.setBlockData(saved.data, false);
                }
            }
            savedBlocks.clear();
        }
        if (notify) {
            for (Player player : getEligiblePlayers()) {
                player.sendTitle(ChatColor.GREEN + "Restored!", "", 0, 30, 10);
            }
        }
    }

    private void startLeaderboardTask() {
        if (leaderboardTask != null) {
            leaderboardTask.cancel();
            leaderboardTask = null;
        }
        long ticks = leaderboardIntervalSeconds * 20L;
        leaderboardTask = new BukkitRunnable() {
            @Override
            public void run() {
                broadcastHourlyLeaderboard();
            }
        }.runTaskTimer(plugin, ticks, ticks);
    }

    private void broadcastHourlyLeaderboard() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            deathCounts.putIfAbsent(player.getUniqueId(), 0);
            knownNames.put(player.getUniqueId(), player.getName());
        }
        if (deathCounts.isEmpty()) {
            return;
        }

        List<Map.Entry<UUID, Integer>> entries = new ArrayList<>(deathCounts.entrySet());
        entries.sort(Comparator.comparingInt(Map.Entry::getValue));

        Bukkit.broadcastMessage(ChatColor.GOLD + "=== Hourly Survival Leaderboard (Least Deaths) ===");
        int rank = 1;
        for (Map.Entry<UUID, Integer> entry : entries) {
            if (rank > 10) {
                break;
            }
            String name = knownNames.getOrDefault(entry.getKey(), "Unknown");
            int deaths = entry.getValue();
            ChatColor rankColor = (rank == 1) ? ChatColor.GREEN : ChatColor.YELLOW;
            String crown = (rank == 1) ? ChatColor.GOLD + " [TOP #1]" : "";
            Bukkit.broadcastMessage(rankColor + "#" + rank + " " + ChatColor.WHITE + name
                    + ChatColor.GRAY + " - " + ChatColor.AQUA + deaths + " deaths" + crown);
            rank++;
        }

        if (resetDeathsHourly) {
            for (UUID id : deathCounts.keySet()) {
                deathCounts.put(id, 0);
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        deathCounts.putIfAbsent(player.getUniqueId(), 0);
        knownNames.put(player.getUniqueId(), player.getName());
        waitBossBar.addPlayer(player);

        if (giveStarterTools && !player.hasPlayedBefore()) {
            giveStarterToolsTo(player);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        waitBossBar.removePlayer(event.getPlayer());
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        if (giveStarterTools) {
            Player player = event.getPlayer();
            Bukkit.getScheduler().runTaskLater(plugin, () -> giveStarterToolsTo(player), 1L);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        knownNames.put(player.getUniqueId(), player.getName());
        deathCounts.merge(player.getUniqueId(), 1, Integer::sum);
    }

    private void giveStarterToolsTo(Player player) {
        PlayerInventory inv = player.getInventory();
        if (!inv.contains(Material.STONE_SWORD)) {
            inv.addItem(new ItemStack(Material.STONE_SWORD));
        }
        if (!inv.contains(Material.STONE_PICKAXE)) {
            inv.addItem(new ItemStack(Material.STONE_PICKAXE));
        }
        if (!inv.contains(Material.STONE_AXE)) {
            inv.addItem(new ItemStack(Material.STONE_AXE));
        }
    }

    private char pickWeightedLetter() {
        List<Difficulty> weightedPool = new ArrayList<>();
        for (Difficulty diff : Difficulty.values()) {
            int weight = tierWeights.getOrDefault(diff, 0);
            List<Character> letters = tierLetters.get(diff);
            if (weight > 0 && letters != null && !letters.isEmpty()) {
                for (int i = 0; i < weight; i++) {
                    weightedPool.add(diff);
                }
            }
        }
        if (weightedPool.isEmpty()) {
            return 'C';
        }
        Difficulty chosenTier = weightedPool.get(random.nextInt(weightedPool.size()));
        List<Character> letters = tierLetters.get(chosenTier);
        return letters.get(random.nextInt(letters.size()));
    }

    private boolean matchesLetter(Material material, char letter) {
        char upper = Character.toUpperCase(letter);
        String name = material.name();

        if (matchMode == MatchMode.STARTS_WITH) {
            return !name.isEmpty() && name.charAt(0) == upper;
        }

        String[] parts = name.split("_");
        for (String part : parts) {
            if (!part.isEmpty() && part.charAt(0) == upper) {
                return true;
            }
        }
        return false;
    }

    private boolean isAir(Material type) {
        return type == Material.AIR || type == Material.CAVE_AIR || type == Material.VOID_AIR;
    }

    private String coordKey(World world, int x, int y, int z) {
        return world.getName() + ":" + x + ":" + y + ":" + z;
    }

    private String formatTime(int totalSeconds) {
        int mins = totalSeconds / 60;
        int secs = totalSeconds % 60;
        if (mins > 0) {
            return String.format("%dm %02ds", mins, secs);
        }
        return secs + "s";
    }

    private List<Player> getEligiblePlayers() {
        List<Player> list = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (enabledWorlds.isEmpty() || enabledWorlds.contains(player.getWorld().getName())) {
                list.add(player);
            }
        }
        return list;
    }
}
