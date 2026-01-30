package org.lurix.battleroyal.game;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.lurix.battleroyal.Battleroyal;
import org.lurix.battleroyal.lobby.LobbyManager;
import org.lurix.battleroyal.Battleroyal.LocationUtil;
import org.lurix.battleroyal.Battleroyal.Region;

public class GameManager implements Listener {
    private static final int MAX_QUEUE = 20;
    private static final int MIN_START = 5;
    private static final int FAST_START = 10;

    private final Battleroyal plugin;
    private final LobbyManager lobbyManager;
    private final Set<UUID> queuedPlayers = new HashSet<>();
    private final Set<UUID> inGamePlayers = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, org.bukkit.boss.BossBar> killBars = new HashMap<>();
    private final Map<UUID, Location> deathLocations = new HashMap<>();
    private final org.bukkit.boss.BossBar queueBossBar;
    private BukkitRunnable queueTask;
    private BukkitRunnable zoneTask;
    private BukkitRunnable startCountdownTask;
    private GameState state = GameState.LOBBY;
    private final Random random = new Random();
    private List<BlockState> platformSnapshot = new ArrayList<>();
    private final Set<UUID> eliminatedPlayers = new HashSet<>();

    public GameManager(Battleroyal plugin, LobbyManager lobbyManager) {
        this.plugin = plugin;
        this.lobbyManager = lobbyManager;
        this.lobbyManager.setGameManager(this);
        this.queueBossBar = Bukkit.createBossBar(ChatColor.RED + "0/20 players", org.bukkit.boss.BarColor.RED, org.bukkit.boss.BarStyle.SOLID);
    }

    public boolean isInGame(Player player) {
        return inGamePlayers.contains(player.getUniqueId());
    }

    public void queuePlayer(Player player) {
        if (state == GameState.IN_GAME || state == GameState.STARTING) {
            player.sendMessage(ChatColor.RED + "Das Spiel läuft bereits.");
            return;
        }
        if (queuedPlayers.contains(player.getUniqueId())) {
            player.sendMessage(ChatColor.YELLOW + "Du bist bereits in der Warteschlange.");
            return;
        }
        if (queuedPlayers.size() >= MAX_QUEUE) {
            player.sendMessage(ChatColor.RED + "Die Warteschlange ist voll.");
            return;
        }
        queuedPlayers.add(player.getUniqueId());
        queueBossBar.addPlayer(player);
        lobbyManager.hideLobbyBossBar(player);
        updateQueueBossBar();
        checkQueueStart();
    }

    public void removeFromQueue(Player player) {
        queuedPlayers.remove(player.getUniqueId());
        queueBossBar.removePlayer(player);
        lobbyManager.showLobbyBossBar(player);
        updateQueueBossBar();
    }

    public void startGameForce() {
        if (queuedPlayers.isEmpty()) {
            return;
        }
        startGame();
    }

    public void shutdown() {
        queueBossBar.removeAll();
        for (org.bukkit.boss.BossBar bar : killBars.values()) {
            bar.removeAll();
        }
    }

    private void updateQueueBossBar() {
        queueBossBar.setTitle(ChatColor.RED + queuedPlayers.size() + "/" + MAX_QUEUE + " players");
    }

    private void checkQueueStart() {
        if (queuedPlayers.size() >= MAX_QUEUE) {
            startGame();
            return;
        }
        if (queuedPlayers.size() >= FAST_START) {
            startQueueCountdown(10);
            return;
        }
        if (queuedPlayers.size() >= MIN_START) {
            startQueueCountdown(60);
        }
    }

    private void startQueueCountdown(int seconds) {
        if (queueTask != null) {
            return;
        }
        state = GameState.QUEUE;
        queueTask = new BukkitRunnable() {
            int remaining = seconds;

            @Override
            public void run() {
                if (queuedPlayers.size() < MIN_START) {
                    cancelQueueTask();
                    return;
                }
                if (queuedPlayers.size() >= FAST_START && remaining > 10) {
                    remaining = 10;
                }
                if (queuedPlayers.size() >= MAX_QUEUE) {
                    startGame();
                    cancelQueueTask();
                    return;
                }
                if (remaining <= 0) {
                    startGame();
                    cancelQueueTask();
                    return;
                }
                Component actionBar = Component.text("Spiel startet in " + remaining + "s", NamedTextColor.YELLOW);
                for (UUID uuid : queuedPlayers) {
                    Player player = Bukkit.getPlayer(uuid);
                    if (player != null) {
                        player.sendActionBar(actionBar);
                    }
                }
                remaining--;
            }
        };
        queueTask.runTaskTimer(plugin, 0L, 20L);
    }

    private void cancelQueueTask() {
        if (queueTask != null) {
            queueTask.cancel();
            queueTask = null;
            if (state == GameState.QUEUE) {
                state = GameState.LOBBY;
            }
        }
    }

    private void startGame() {
        cancelQueueTask();
        state = GameState.STARTING;
        Location spawn = getArenaSpawn();
        if (spawn == null) {
            broadcastQueueMessage(ChatColor.RED + "Arena Spawn ist nicht gesetzt.");
            state = GameState.LOBBY;
            return;
        }
        inGamePlayers.clear();
        kills.clear();
        eliminatedPlayers.clear();
        deathLocations.clear();
        for (UUID uuid : queuedPlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                inGamePlayers.add(uuid);
                player.teleport(spawn);
                player.setGameMode(GameMode.SURVIVAL);
                player.getInventory().clear();
                kills.put(uuid, 0);
                applyKillBar(player);
            }
        }
        queuedPlayers.clear();
        queueBossBar.removeAll();
        fillLootChests();
        startArenaCountdown();
    }

    private void startArenaCountdown() {
        startCountdownTask = new BukkitRunnable() {
            int countdown = 5;

            @Override
            public void run() {
                if (countdown <= 0) {
                    for (UUID uuid : inGamePlayers) {
                        Player player = Bukkit.getPlayer(uuid);
                        if (player != null) {
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.0f);
                        }
                    }
                    removePlatformAndGiveElytra();
                    startZoneCycle();
                    state = GameState.IN_GAME;
                    cancel();
                    return;
                }
                for (UUID uuid : inGamePlayers) {
                    Player player = Bukkit.getPlayer(uuid);
                    if (player != null) {
                        player.showTitle(org.bukkit.Title.title(
                                Component.text(countdown, NamedTextColor.GOLD),
                                Component.empty(),
                                org.bukkit.Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(900), Duration.ofMillis(100))
                        ));
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
                    }
                }
                countdown--;
            }
        };
        startCountdownTask.runTaskTimer(plugin, 0L, 20L);
    }

    private void removePlatformAndGiveElytra() {
        Region platformRegion = getPlatformRegion();
        if (platformRegion == null || !platformRegion.isValid()) {
            return;
        }
        platformSnapshot = new ArrayList<>();
        BoundingBox box = BoundingBox.of(platformRegion.getPos1(), platformRegion.getPos2());
        World world = platformRegion.getPos1().getWorld();
        for (int x = (int) box.getMinX(); x <= box.getMaxX(); x++) {
            for (int y = (int) box.getMinY(); y <= box.getMaxY(); y++) {
                for (int z = (int) box.getMinZ(); z <= box.getMaxZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    platformSnapshot.add(block.getState());
                    block.setType(Material.AIR, false);
                }
            }
        }
        ItemStack elytra = new ItemStack(Material.ELYTRA);
        ItemMeta meta = elytra.getItemMeta();
        meta.getPersistentDataContainer().set(plugin.getKey(), PersistentDataType.BYTE, (byte) 1);
        meta.setUnbreakable(true);
        elytra.setItemMeta(meta);
        for (UUID uuid : inGamePlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.getInventory().setChestplate(elytra);
            }
        }
        new BukkitRunnable() {
            @Override
            public void run() {
                restorePlatform();
            }
        }.runTaskLater(plugin, 20L * 20);
    }

    private void restorePlatform() {
        for (BlockState state : platformSnapshot) {
            state.update(true, false);
        }
        platformSnapshot.clear();
    }

    private void applyKillBar(Player player) {
        org.bukkit.boss.BossBar bar = Bukkit.createBossBar(ChatColor.RED + "0 kills", org.bukkit.boss.BarColor.RED, org.bukkit.boss.BarStyle.SOLID);
        bar.addPlayer(player);
        killBars.put(player.getUniqueId(), bar);
    }

    private void updateKillBar(Player player) {
        org.bukkit.boss.BossBar bar = killBars.get(player.getUniqueId());
        if (bar == null) {
            return;
        }
        int count = kills.getOrDefault(player.getUniqueId(), 0);
        bar.setTitle(ChatColor.RED + count + " kills");
    }

    private void startZoneCycle() {
        List<Integer> zones = getZones();
        if (zones.isEmpty()) {
            return;
        }
        Location spawn = getArenaSpawn();
        if (spawn == null) {
            return;
        }
        World world = spawn.getWorld();
        if (world == null) {
            return;
        }
        WorldBorder border = world.getWorldBorder();
        border.setCenter(spawn);
        border.setSize(zones.get(0) * 2D);
        if (zones.size() == 1) {
            return;
        }
        zoneTask = new BukkitRunnable() {
            int index = 1;

            @Override
            public void run() {
                if (index >= zones.size()) {
                    cancel();
                    return;
                }
                double targetSize = zones.get(index) * 2D;
                border.setSize(targetSize, 60);
                index++;
            }
        };
        zoneTask.runTaskTimer(plugin, 20L * 180, 20L * 240);
    }

    private void fillLootChests() {
        Region mapRegion = getMapRegion();
        if (mapRegion == null || !mapRegion.isValid()) {
            return;
        }
        List<ItemStack[]> lootPool = getLootPool();
        if (lootPool.isEmpty()) {
            return;
        }
        BoundingBox box = BoundingBox.of(mapRegion.getPos1(), mapRegion.getPos2());
        World world = mapRegion.getPos1().getWorld();
        for (int x = (int) box.getMinX(); x <= box.getMaxX(); x++) {
            for (int y = (int) box.getMinY(); y <= box.getMaxY(); y++) {
                for (int z = (int) box.getMinZ(); z <= box.getMaxZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getState() instanceof Chest chest) {
                        ItemStack[] loot = lootPool.get(random.nextInt(lootPool.size()));
                        chest.getBlockInventory().setContents(loot);
                    }
                }
            }
        }
    }

    private List<ItemStack[]> getLootPool() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lootpool");
        if (section == null) {
            return Collections.emptyList();
        }
        List<ItemStack[]> pool = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            List<?> items = section.getList(key, Collections.emptyList());
            for (Object entry : items) {
                if (entry instanceof List<?> list) {
                    ItemStack[] contents = list.stream()
                            .map(item -> item instanceof ItemStack stack ? stack : null)
                            .toArray(ItemStack[]::new);
                    pool.add(contents);
                }
            }
        }
        return pool;
    }

    public void addLootChestTemplate(int tier, Chest chest) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lootpool");
        if (section == null) {
            section = plugin.getConfig().createSection("lootpool");
        }
        String key = String.valueOf(tier);
        List<Object> items = new ArrayList<>(section.getList(key, new ArrayList<>()));
        List<ItemStack> contents = Arrays.asList(chest.getBlockInventory().getContents());
        items.add(contents);
        section.set(key, items);
        plugin.saveConfig();
    }

    public boolean removeLootChestTemplate(int tier, Chest chest) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lootpool");
        if (section == null) {
            return false;
        }
        String key = String.valueOf(tier);
        List<Object> items = new ArrayList<>(section.getList(key, new ArrayList<>()));
        List<ItemStack> contents = Arrays.asList(chest.getBlockInventory().getContents());
        boolean removed = items.removeIf(entry -> entry instanceof List<?> list && list.equals(contents));
        if (removed) {
            section.set(key, items);
            plugin.saveConfig();
        }
        return removed;
    }

    public void setArenaSpawn(Location location) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("arena");
        if (section == null) {
            section = plugin.getConfig().createSection("arena");
        }
        ConfigurationSection spawnSection = section.createSection("spawn");
        LocationUtil.saveLocation(spawnSection, location);
        plugin.saveConfig();
    }

    public Location getArenaSpawn() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("arena.spawn");
        return LocationUtil.loadLocation(section);
    }

    public void setPlatformPos(int index, Location location) {
        ConfigurationSection arena = plugin.getConfig().getConfigurationSection("arena");
        if (arena == null) {
            arena = plugin.getConfig().createSection("arena");
        }
        ConfigurationSection section = arena.getConfigurationSection("platform");
        if (section == null) {
            section = arena.createSection("platform");
        }
        ConfigurationSection posSection = section.createSection("pos" + index);
        LocationUtil.saveLocation(posSection, location);
        plugin.saveConfig();
    }

    public Region getPlatformRegion() {
        ConfigurationSection pos1Section = plugin.getConfig().getConfigurationSection("arena.platform.pos1");
        ConfigurationSection pos2Section = plugin.getConfig().getConfigurationSection("arena.platform.pos2");
        Location pos1 = LocationUtil.loadLocation(pos1Section);
        Location pos2 = LocationUtil.loadLocation(pos2Section);
        if (pos1 == null || pos2 == null) {
            return null;
        }
        return new Region(pos1, pos2);
    }

    public void setMapPos(String name, int index, Location location) {
        ConfigurationSection maps = plugin.getConfig().getConfigurationSection("maps");
        if (maps == null) {
            maps = plugin.getConfig().createSection("maps");
        }
        ConfigurationSection mapSection = maps.getConfigurationSection(name);
        if (mapSection == null) {
            mapSection = maps.createSection(name);
        }
        ConfigurationSection posSection = mapSection.createSection("pos" + index);
        LocationUtil.saveLocation(posSection, location);
        plugin.getConfig().set("maps.active", name);
        plugin.saveConfig();
    }

    private Region getMapRegion() {
        String active = plugin.getConfig().getString("maps.active");
        if (active == null) {
            return null;
        }
        ConfigurationSection mapSection = plugin.getConfig().getConfigurationSection("maps." + active);
        if (mapSection == null) {
            return null;
        }
        Location pos1 = LocationUtil.loadLocation(mapSection.getConfigurationSection("pos1"));
        Location pos2 = LocationUtil.loadLocation(mapSection.getConfigurationSection("pos2"));
        if (pos1 == null || pos2 == null) {
            return null;
        }
        return new Region(pos1, pos2);
    }

    public void setZone(int index, int radius) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("zones");
        if (section == null) {
            section = plugin.getConfig().createSection("zones");
        }
        section.set(String.valueOf(index), radius);
        plugin.saveConfig();
    }

    public void previewZone(Player player, int radius) {
        Location center = getArenaSpawn();
        if (center == null) {
            center = player.getLocation();
        }
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        WorldBorder preview = Bukkit.createWorldBorder();
        preview.setCenter(center);
        preview.setSize(radius * 2D);
        player.setWorldBorder(preview);
        new BukkitRunnable() {
            @Override
            public void run() {
                player.setWorldBorder(null);
            }
        }.runTaskLater(plugin, 20L * 5);
    }

    private List<Integer> getZones() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("zones");
        if (section == null) {
            return Collections.emptyList();
        }
        List<Integer> indexes = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            try {
                indexes.add(Integer.parseInt(key));
            } catch (NumberFormatException ignored) {
                // ignore invalid keys
            }
        }
        Collections.sort(indexes);
        return indexes.stream()
                .map(section::getInt)
                .collect(Collectors.toList());
    }

    private void broadcastQueueMessage(String message) {
        for (UUID uuid : queuedPlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.sendMessage(message);
            }
        }
    }

    private void checkForWinner() {
        if (state != GameState.IN_GAME) {
            return;
        }
        List<Player> alive = inGamePlayers.stream()
                .map(Bukkit::getPlayer)
                .filter(player -> player != null && player.getGameMode() == GameMode.SURVIVAL)
                .collect(Collectors.toList());
        if (alive.size() == 1) {
            endGame(alive.get(0));
        }
    }

    private void endGame(Player winner) {
        state = GameState.ENDING;
        for (UUID uuid : inGamePlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.setWalkSpeed(0);
                player.setFlySpeed(0);
                player.showTitle(org.bukkit.Title.title(
                        Component.text(winner.getName(), NamedTextColor.GREEN),
                        Component.text("won the game!", NamedTextColor.GOLD),
                        org.bukkit.Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(200))
                ));
            }
        }
        List<Map.Entry<UUID, Integer>> top = kills.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(3)
                .toList();
        StringBuilder chatMessage = new StringBuilder(ChatColor.GOLD + "Top 3 Kills:\n");
        for (int i = 0; i < top.size(); i++) {
            Player player = Bukkit.getPlayer(top.get(i).getKey());
            String name = player != null ? player.getName() : "Unknown";
            chatMessage.append(ChatColor.YELLOW).append(i + 1).append(". ")
                    .append(ChatColor.WHITE).append(name).append(" - ")
                    .append(ChatColor.RED).append(top.get(i).getValue()).append(" kills\n");
        }
        for (UUID uuid : inGamePlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.sendMessage(chatMessage.toString());
            }
        }
        new BukkitRunnable() {
            @Override
            public void run() {
                resetGame();
            }
        }.runTaskLater(plugin, 20L * 5);
    }

    private void resetGame() {
        for (UUID uuid : inGamePlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.setWalkSpeed(0.2f);
                player.setFlySpeed(0.1f);
                player.setGameMode(GameMode.SURVIVAL);
                player.getInventory().clear();
                player.setAllowFlight(false);
                player.setFlying(false);
                lobbyManager.teleportToLobby(player);
                lobbyManager.showLobbyBossBar(player);
                org.bukkit.boss.BossBar bar = killBars.remove(uuid);
                if (bar != null) {
                    bar.removeAll();
                }
            }
        }
        inGamePlayers.clear();
        kills.clear();
        eliminatedPlayers.clear();
        state = GameState.LOBBY;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        removeFromQueue(player);
        inGamePlayers.remove(player.getUniqueId());
        kills.remove(player.getUniqueId());
        eliminatedPlayers.remove(player.getUniqueId());
        deathLocations.remove(player.getUniqueId());
        org.bukkit.boss.BossBar bar = killBars.remove(player.getUniqueId());
        if (bar != null) {
            bar.removeAll();
        }
        checkForWinner();
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!isInGame(player)) {
            return;
        }
        eliminatedPlayers.add(player.getUniqueId());
        deathLocations.put(player.getUniqueId(), player.getLocation());
        Player killer = player.getKiller();
        if (killer != null && isInGame(killer)) {
            kills.put(killer.getUniqueId(), kills.getOrDefault(killer.getUniqueId(), 0) + 1);
            updateKillBar(killer);
            Component action = Component.text(killer.getName(), NamedTextColor.AQUA)
                    .append(Component.text(" killed ", NamedTextColor.WHITE))
                    .append(Component.text(player.getName(), NamedTextColor.RED));
            for (UUID uuid : inGamePlayers) {
                Player target = Bukkit.getPlayer(uuid);
                if (target != null) {
                    target.sendActionBar(action);
                    target.sendMessage(ChatColor.AQUA + killer.getName() + ChatColor.WHITE + " killed " + ChatColor.RED + player.getName());
                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            target.sendActionBar(Component.empty());
                        }
                    }.runTaskLater(plugin, 20L * 3);
                }
            }
        }
        checkForWinner();
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!isInGame(player)) {
            return;
        }
        Location deathLocation = deathLocations.get(player.getUniqueId());
        if (deathLocation != null) {
            event.setRespawnLocation(deathLocation);
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.setGameMode(GameMode.ADVENTURE);
            player.setAllowFlight(true);
            player.setFlying(true);
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY, 20 * 999, 1, false, false, false));
        });
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!isInGame(player)) {
            return;
        }
        if (eliminatedPlayers.contains(player.getUniqueId())) {
            Location to = event.getTo();
            if (to != null && to.getBlock().getType().isSolid()) {
                event.setCancelled(true);
                player.teleport(event.getFrom());
                return;
            }
        }
        ItemStack chestplate = player.getInventory().getChestplate();
        if (chestplate != null && chestplate.getType() == Material.ELYTRA) {
            ItemMeta meta = chestplate.getItemMeta();
            if (meta != null) {
                PersistentDataContainer container = meta.getPersistentDataContainer();
                if (container.has(plugin.getKey(), PersistentDataType.BYTE)) {
                    if (player.isOnGround() || event.getTo() != null && event.getTo().getBlock().getType().isSolid()) {
                        player.getInventory().setChestplate(null);
                    }
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!isInGame(player)) {
            return;
        }
        if (event.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR
                && event.getSlot() == 38) {
            ItemStack chestplate = player.getInventory().getChestplate();
            if (chestplate != null && chestplate.getType() == Material.ELYTRA) {
                ItemMeta meta = chestplate.getItemMeta();
                if (meta != null && meta.getPersistentDataContainer().has(plugin.getKey(), PersistentDataType.BYTE)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!isInGame(event.getPlayer())) {
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getHand() == EquipmentSlot.HAND) {
            if (event.getClickedBlock() != null && event.getClickedBlock().getType() == Material.CHEST) {
                return;
            }
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!isInGame(player)) {
            return;
        }
        if (state == GameState.STARTING) {
            event.setCancelled(true);
        }
    }

    public enum GameState {
        LOBBY,
        QUEUE,
        STARTING,
        IN_GAME,
        ENDING
    }
}
