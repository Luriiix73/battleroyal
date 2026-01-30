package org.lurix.battleroyal.lobby;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.lurix.battleroyal.Battleroyal;
import org.lurix.battleroyal.game.GameManager;
import org.lurix.battleroyal.Battleroyal.LocationUtil;
import org.lurix.battleroyal.Battleroyal.Region;

public class LobbyManager implements Listener {
    private final Battleroyal plugin;
    private final Set<UUID> lobbyPlayers = new HashSet<>();
    private final BossBar lobbyBossBar;
    private GameManager gameManager;

    public LobbyManager(Battleroyal plugin) {
        this.plugin = plugin;
        this.lobbyBossBar = Bukkit.createBossBar("Beta realease", BarColor.GREEN, BarStyle.SOLID);
    }

    public void setGameManager(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void startLobbyBossBar() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            lobbyBossBar.addPlayer(player);
        }
    }

    public void shutdown() {
        lobbyBossBar.removeAll();
    }

    public void showLobbyBossBar(Player player) {
        lobbyBossBar.addPlayer(player);
    }

    public void hideLobbyBossBar(Player player) {
        lobbyBossBar.removePlayer(player);
    }

    public void setLobbyPos(int index, Location location) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lobby");
        if (section == null) {
            section = plugin.getConfig().createSection("lobby");
        }
        ConfigurationSection posSection = section.createSection("pos" + index);
        LocationUtil.saveLocation(posSection, location);
        plugin.saveConfig();
    }

    public void setLobbySpawn(Location location) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lobby");
        if (section == null) {
            section = plugin.getConfig().createSection("lobby");
        }
        ConfigurationSection spawnSection = section.createSection("spawn");
        LocationUtil.saveLocation(spawnSection, location);
        plugin.saveConfig();
    }

    public Location getLobbySpawn() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("lobby.spawn");
        return LocationUtil.loadLocation(section);
    }

    public Region getLobbyRegion() {
        ConfigurationSection pos1Section = plugin.getConfig().getConfigurationSection("lobby.pos1");
        ConfigurationSection pos2Section = plugin.getConfig().getConfigurationSection("lobby.pos2");
        Location pos1 = LocationUtil.loadLocation(pos1Section);
        Location pos2 = LocationUtil.loadLocation(pos2Section);
        if (pos1 == null || pos2 == null) {
            return null;
        }
        return new Region(pos1, pos2);
    }

    public boolean isInLobby(Player player) {
        if (player == null) {
            return false;
        }
        Region region = getLobbyRegion();
        return region != null && region.contains(player.getLocation());
    }

    public void teleportToLobby(Player player) {
        Location lobbySpawn = getLobbySpawn();
        if (lobbySpawn != null) {
            player.teleport(lobbySpawn, PlayerTeleportEvent.TeleportCause.PLUGIN);
        }
    }

    public void spawnMatchNpc(String skinName, Location location) {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        if (citizens == null || !citizens.isEnabled()) {
            return;
        }
        NPC existing = null;
        int npcId = plugin.getConfig().getInt("lobby.npc.id", -1);
        if (npcId != -1) {
            existing = CitizensAPI.getNPCRegistry().getById(npcId);
        }
        if (existing != null) {
            existing.destroy();
        }
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(org.bukkit.entity.EntityType.PLAYER, "Battle Royale");
        npc.getOrAddTrait(net.citizensnpcs.trait.SkinTrait.class).setSkinName(skinName);
        npc.spawn(location);
        plugin.getConfig().set("lobby.npc.id", npc.getId());
        plugin.saveConfig();
    }

    public boolean isMatchNpc(int npcId) {
        return plugin.getConfig().getInt("lobby.npc.id", -1) == npcId;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        lobbyPlayers.add(player.getUniqueId());
        lobbyBossBar.addPlayer(player);
        if (getLobbySpawn() != null) {
            teleportToLobby(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lobbyPlayers.remove(event.getPlayer().getUniqueId());
        lobbyBossBar.removePlayer(event.getPlayer());
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (isInLobby(player) && !gameManager.isInGame(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (isInLobby(player) && !gameManager.isInGame(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (isInLobby(player) && !gameManager.isInGame(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (isInLobby(player) && !gameManager.isInGame(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onNpcClick(NPCRightClickEvent event) {
        if (gameManager == null) {
            return;
        }
        if (!isMatchNpc(event.getNPC().getId())) {
            return;
        }
        Player player = event.getClicker();
        if (!isInLobby(player)) {
            return;
        }
        gameManager.queuePlayer(player);
    }
}
