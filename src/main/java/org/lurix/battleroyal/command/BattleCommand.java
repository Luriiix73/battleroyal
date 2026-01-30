package org.lurix.battleroyal.command;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.bukkit.ChatColor;
import org.bukkit.block.Chest;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.lurix.battleroyal.Battleroyal;
import org.lurix.battleroyal.game.GameManager;
import org.lurix.battleroyal.lobby.LobbyManager;

public class BattleCommand implements CommandExecutor, TabCompleter {
    private final Battleroyal plugin;
    private final LobbyManager lobbyManager;
    private final GameManager gameManager;

    public BattleCommand(Battleroyal plugin, LobbyManager lobbyManager, GameManager gameManager) {
        this.plugin = plugin;
        this.lobbyManager = lobbyManager;
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Nur Spieler können diesen Befehl nutzen.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "/battle lobby pos1|pos2 set");
            sender.sendMessage(ChatColor.YELLOW + "/battle lobbyspawn set");
            sender.sendMessage(ChatColor.YELLOW + "/battle npc match set <skinname>");
            sender.sendMessage(ChatColor.YELLOW + "/battle setspawn");
            sender.sendMessage(ChatColor.YELLOW + "/battle startarena pos1|pos2");
            sender.sendMessage(ChatColor.YELLOW + "/battle lootchest add|remove <tier>");
            sender.sendMessage(ChatColor.YELLOW + "/battle map <name> pos1|pos2");
            sender.sendMessage(ChatColor.YELLOW + "/battle zone <radius> <index>");
            sender.sendMessage(ChatColor.YELLOW + "/battle start");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "lobby" -> handleLobby(player, args);
            case "lobbyspawn" -> handleLobbySpawn(player, args);
            case "npc" -> handleNpc(player, args);
            case "setspawn" -> handleArenaSpawn(player);
            case "startarena" -> handleArenaPlatform(player, args);
            case "lootchest" -> handleLootChest(player, args);
            case "map" -> handleMap(player, args);
            case "zone" -> handleZone(player, args);
            case "start" -> handleStart(player);
            default -> player.sendMessage(ChatColor.RED + "Unbekannter Befehl.");
        }
        return true;
    }

    private void handleLobby(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 3 || !"set".equalsIgnoreCase(args[2])) {
            player.sendMessage(ChatColor.YELLOW + "/battle lobby pos1|pos2 set");
            return;
        }
        String pos = args[1].toLowerCase(Locale.ROOT);
        if (pos.equals("pos1")) {
            lobbyManager.setLobbyPos(1, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Lobby Pos1 gesetzt.");
        } else if (pos.equals("pos2")) {
            lobbyManager.setLobbyPos(2, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Lobby Pos2 gesetzt.");
        } else {
            player.sendMessage(ChatColor.RED + "Nutze pos1 oder pos2.");
        }
    }

    private void handleLobbySpawn(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 2 || !"set".equalsIgnoreCase(args[1])) {
            player.sendMessage(ChatColor.YELLOW + "/battle lobbyspawn set");
            return;
        }
        lobbyManager.setLobbySpawn(player.getLocation());
        player.sendMessage(ChatColor.GREEN + "Lobby Spawn gesetzt.");
    }

    private void handleNpc(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 4 || !"match".equalsIgnoreCase(args[1]) || !"set".equalsIgnoreCase(args[2])) {
            player.sendMessage(ChatColor.YELLOW + "/battle npc match set <skinname>");
            return;
        }
        String skin = args[3];
        lobbyManager.spawnMatchNpc(skin, player.getLocation());
        player.sendMessage(ChatColor.GREEN + "Match NPC gesetzt.");
    }

    private void handleArenaSpawn(Player player) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        gameManager.setArenaSpawn(player.getLocation());
        player.sendMessage(ChatColor.GREEN + "Arena Spawn gesetzt.");
    }

    private void handleArenaPlatform(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(ChatColor.YELLOW + "/battle startarena pos1|pos2");
            return;
        }
        String pos = args[1].toLowerCase(Locale.ROOT);
        if (pos.equals("pos1")) {
            gameManager.setPlatformPos(1, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Arena Pos1 gesetzt.");
        } else if (pos.equals("pos2")) {
            gameManager.setPlatformPos(2, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Arena Pos2 gesetzt.");
        } else {
            player.sendMessage(ChatColor.RED + "Nutze pos1 oder pos2.");
        }
    }

    private void handleLootChest(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(ChatColor.YELLOW + "/battle lootchest add|remove <tier>");
            return;
        }
        var targetBlock = player.getTargetBlockExact(5);
        if (targetBlock == null || !(targetBlock.getState() instanceof Chest chest)) {
            player.sendMessage(ChatColor.RED + "Bitte auf eine Chest schauen.");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        int tier;
        try {
            tier = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            player.sendMessage(ChatColor.RED + "Tier muss eine Zahl sein.");
            return;
        }
        if ("add".equals(action)) {
            gameManager.addLootChestTemplate(tier, chest);
            player.sendMessage(ChatColor.GREEN + "Loot Chest hinzugefügt.");
        } else if ("remove".equals(action)) {
            boolean removed = gameManager.removeLootChestTemplate(tier, chest);
            player.sendMessage(removed ? ChatColor.GREEN + "Loot Chest entfernt." : ChatColor.RED + "Nicht gefunden.");
        } else {
            player.sendMessage(ChatColor.RED + "Nutze add oder remove.");
        }
    }

    private void handleMap(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(ChatColor.YELLOW + "/battle map <name> pos1|pos2");
            return;
        }
        String name = args[1];
        String pos = args[2].toLowerCase(Locale.ROOT);
        if (pos.equals("pos1")) {
            gameManager.setMapPos(name, 1, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Map Pos1 gesetzt.");
        } else if (pos.equals("pos2")) {
            gameManager.setMapPos(name, 2, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Map Pos2 gesetzt.");
        } else {
            player.sendMessage(ChatColor.RED + "Nutze pos1 oder pos2.");
        }
    }

    private void handleZone(Player player, String[] args) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(ChatColor.YELLOW + "/battle zone <radius> <index>");
            return;
        }
        int radius;
        int index;
        try {
            radius = Integer.parseInt(args[1]);
            index = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            player.sendMessage(ChatColor.RED + "Radius und Index müssen Zahlen sein.");
            return;
        }
        gameManager.setZone(index, radius);
        gameManager.previewZone(player, radius);
        player.sendMessage(ChatColor.GREEN + "Zone " + index + " gesetzt.");
    }

    private void handleStart(Player player) {
        if (!player.hasPermission("battleroyal.admin")) {
            player.sendMessage(ChatColor.RED + "Keine Rechte.");
            return;
        }
        gameManager.startGameForce();
        player.sendMessage(ChatColor.GREEN + "Spiel gestartet.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("lobby", "lobbyspawn", "npc", "setspawn", "startarena", "lootchest", "map", "zone", "start");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("lobby")) {
            return Arrays.asList("pos1", "pos2");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("npc")) {
            return Collections.singletonList("match");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("npc")) {
            return Collections.singletonList("set");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("startarena")) {
            return Arrays.asList("pos1", "pos2");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("lootchest")) {
            return Arrays.asList("add", "remove");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("map")) {
            return Arrays.asList("pos1", "pos2");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("lobbyspawn")) {
            return Collections.singletonList("set");
        }
        return Collections.emptyList();
    }
}
