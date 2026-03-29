package de.slotmachine;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class SlotMachine extends JavaPlugin {

    private SlotMachineListener listener;

    @Override
    public void onEnable() {
        listener = new SlotMachineListener(this);
        getServer().getPluginManager().registerEvents(listener, this);
        getLogger().info("SlotMachine aktiviert!");
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.closeAll();
        getLogger().info("SlotMachine deaktiviert!");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Nur für Spieler!");
            return true;
        }
        // Gibt dem Spieler eine Slot Machine (Dropper mit Custom-Name)
        org.bukkit.inventory.ItemStack machine = new org.bukkit.inventory.ItemStack(org.bukkit.Material.DROPPER);
        org.bukkit.inventory.meta.ItemMeta meta = machine.getItemMeta();
        meta.setDisplayName("§6§lDrehmaschine");
        meta.setLore(java.util.List.of("§7Rechtsklick zum Spielen"));
        machine.setItemMeta(meta);
        player.getInventory().addItem(machine);
        player.sendMessage("§6§lDrehmaschine §ferhalten! Platziere sie und Rechtsklick!");
        return true;
    }
}
