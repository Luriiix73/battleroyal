package org.lurix.battleroyal;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;
import org.lurix.battleroyal.command.BattleCommand;
import org.lurix.battleroyal.game.GameManager;
import org.lurix.battleroyal.lobby.LobbyManager;

public class Battleroyal extends JavaPlugin {
    private LobbyManager lobbyManager;
    private GameManager gameManager;
    private org.bukkit.NamespacedKey key;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        key = new org.bukkit.NamespacedKey(this, "br_elytra");
        lobbyManager = new LobbyManager(this);
        gameManager = new GameManager(this, lobbyManager);

        BattleCommand battleCommand = new BattleCommand(this, lobbyManager, gameManager);
        if (getCommand("battle") != null) {
            getCommand("battle").setExecutor(battleCommand);
            getCommand("battle").setTabCompleter(battleCommand);
        }

        Bukkit.getPluginManager().registerEvents(lobbyManager, this);
        Bukkit.getPluginManager().registerEvents(gameManager, this);
        lobbyManager.registerCitizensListener();

        lobbyManager.startLobbyBossBar();
    }

    @Override
    public void onDisable() {
        lobbyManager.shutdown();
        gameManager.shutdown();
        saveConfig();
    }

    public org.bukkit.NamespacedKey getKey() {
        return key;
    }

    public static final class LocationUtil {
        private LocationUtil() {
        }

        public static void saveLocation(ConfigurationSection section, Location location) {
            if (section == null || location == null) {
                return;
            }
            section.set("world", location.getWorld() != null ? location.getWorld().getName() : null);
            section.set("x", location.getX());
            section.set("y", location.getY());
            section.set("z", location.getZ());
            section.set("yaw", location.getYaw());
            section.set("pitch", location.getPitch());
        }

        public static Location loadLocation(ConfigurationSection section) {
            if (section == null) {
                return null;
            }
            String worldName = section.getString("world");
            World world = worldName != null ? Bukkit.getWorld(worldName) : null;
            if (world == null) {
                return null;
            }
            double x = section.getDouble("x");
            double y = section.getDouble("y");
            double z = section.getDouble("z");
            float yaw = (float) section.getDouble("yaw");
            float pitch = (float) section.getDouble("pitch");
            return new Location(world, x, y, z, yaw, pitch);
        }
    }

    public static class Region {
        private final Location pos1;
        private final Location pos2;

        public Region(Location pos1, Location pos2) {
            this.pos1 = pos1;
            this.pos2 = pos2;
        }

        public Location getPos1() {
            return pos1;
        }

        public Location getPos2() {
            return pos2;
        }

        public boolean isValid() {
            return pos1 != null && pos2 != null && pos1.getWorld() != null && pos1.getWorld().equals(pos2.getWorld());
        }

        public boolean contains(Location location) {
            if (!isValid() || location == null || location.getWorld() == null || !location.getWorld().equals(pos1.getWorld())) {
                return false;
            }
            double minX = Math.min(pos1.getX(), pos2.getX());
            double maxX = Math.max(pos1.getX(), pos2.getX());
            double minY = Math.min(pos1.getY(), pos2.getY());
            double maxY = Math.max(pos1.getY(), pos2.getY());
            double minZ = Math.min(pos1.getZ(), pos2.getZ());
            double maxZ = Math.max(pos1.getZ(), pos2.getZ());
            return location.getX() >= minX && location.getX() <= maxX
                    && location.getY() >= minY && location.getY() <= maxY
                    && location.getZ() >= minZ && location.getZ() <= maxZ;
        }
    }
}
