package de.slotmachine;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class SlotMachineListener implements Listener {

    // ═══════════════════════════════════════
    //  Konfiguration
    // ═══════════════════════════════════════
    /** Mögliche Gewinne – was durch die Maschine rollen kann */
    private static final ItemStack[] ITEMS = {
        new ItemStack(Material.DIAMOND,        1),
        new ItemStack(Material.EMERALD,        2),
        new ItemStack(Material.GOLD_INGOT,     3),
        new ItemStack(Material.IRON_INGOT,     5),
        new ItemStack(Material.REDSTONE,       8),
        new ItemStack(Material.LAPIS_LAZULI,   6),
        new ItemStack(Material.AMETHYST_SHARD, 4),
        new ItemStack(Material.QUARTZ,         4),
        new ItemStack(Material.COAL,          10),
        new ItemStack(Material.EXPERIENCE_BOTTLE, 1),
        new ItemStack(Material.ENDER_PEARL,    1),
        new ItemStack(Material.BLAZE_ROD,      2),
        new ItemStack(Material.GOLDEN_APPLE,   1),
        new ItemStack(Material.NETHER_STAR,    1),
    };

    // Tick-Delays für die Animation: von schnell → langsam
    // Jeder Eintrag = wie viele Ticks bis zum nächsten Shift
    private static final int[] SPEED_CURVE = {
        1, 1, 1, 1, 1,   // sehr schnell
        2, 2, 2, 2,       // schnell
        3, 3, 3,          // mittel
        4, 4,             // langsamer
        5, 5,             // noch langsamer
        6, 7, 8,          // fast am Ende
        10, 12, 15        // Stop-Phase
    };

    // Dekor: schwarze Glasscheiben
    private static final ItemStack GLASS = makeGlass();

    private static ItemStack makeGlass() {
        ItemStack g = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    // ═══════════════════════════════════════
    private final SlotMachine plugin;
    private final Random random = new Random();

    /** Spieler UUID → laufende SpinSession */
    private final Map<UUID, SpinSession> sessions = new HashMap<>();
    /** Inventar → UUID (damit wir OnClose erkennen) */
    private final Map<Inventory, UUID> invMap = new HashMap<>();

    public SlotMachineListener(SlotMachine plugin) {
        this.plugin = plugin;
    }

    // ════════════════════════════════════════════════════════════
    //  Rechtsklick auf platzierten Dropper mit Name "Drehmaschine"
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.DROPPER) return;

        // Prüfen ob es unser benannter Dropper ist
        org.bukkit.block.Dropper dropper = (org.bukkit.block.Dropper) block.getState();
        String name = dropper.getCustomName();
        if (name == null || !name.equals("§6§lDrehmaschine")) return;

        e.setCancelled(true);
        Player player = e.getPlayer();
        if (sessions.containsKey(player.getUniqueId())) return; // läuft schon

        openSlotMachine(player);
    }

    // ════════════════════════════════════════════════════════════
    //  Inventar öffnen & Spin starten
    // ════════════════════════════════════════════════════════════
    private void openSlotMachine(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, "§8§l✦ §6§lDrehmaschine §8§l✦");

        // Obere Reihe (0-8): schwarze Glasscheiben
        for (int i = 0; i <= 8; i++)  inv.setItem(i, GLASS.clone());
        // Untere Reihe (18-26): schwarze Glasscheiben
        for (int i = 18; i <= 26; i++) inv.setItem(i, GLASS.clone());
        // Mittlere Reihe (9-17): zufällige Start-Items
        for (int i = 9; i <= 17; i++)  inv.setItem(i, randomItem());

        player.openInventory(inv);

        // Gewinner-Item VORHER festlegen (fair & deterministisch)
        ItemStack winItem = randomItem().clone();

        SpinSession session = new SpinSession(player, inv, winItem);
        sessions.put(player.getUniqueId(), session);
        invMap.put(inv, player.getUniqueId());

        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.5f, 1.5f);

        // Spin-Animation starten
        startSpin(session);
    }

    // ════════════════════════════════════════════════════════════
    //  Animation: Items rollen von links nach rechts
    // ════════════════════════════════════════════════════════════
    private void startSpin(SpinSession session) {
        session.speedIndex = 0;
        scheduleNextShift(session);
    }

    private void scheduleNextShift(SpinSession session) {
        if (session.finished) return;

        int delay = SPEED_CURVE[Math.min(session.speedIndex, SPEED_CURVE.length - 1)];

        session.task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (session.finished) return;

            boolean isLastShift = (session.speedIndex >= SPEED_CURVE.length - 1);

            if (isLastShift) {
                // Letzter Shift: Gewinner-Item in die Mitte (Slot 13) bringen
                doFinalShift(session);
            } else {
                // Normaler Shift: alles eine Position nach rechts
                doShift(session, randomItem());
                session.speedIndex++;

                // Sound: wird langsamer → Pitch sinkt
                float pitch = Math.max(0.5f, 1.5f - (session.speedIndex * 0.04f));
                session.player.playSound(
                    session.player.getLocation(),
                    Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, pitch
                );

                scheduleNextShift(session);
            }
        }, delay);
    }

    /**
     * Schiebt alle Items in der mittleren Reihe eine Position nach rechts.
     * Slot 17 fällt raus, Slot 9 bekommt newItem.
     */
    private void doShift(SpinSession session, ItemStack newItem) {
        Inventory inv = session.inventory;
        // Von rechts nach links verschieben (17←16←15←...←9)
        for (int i = 17; i > 9; i--) {
            inv.setItem(i, inv.getItem(i - 1));
        }
        inv.setItem(9, newItem);
    }

    /**
     * Letzter Shift: berechnet wie viele weitere Shifts nötig sind,
     * damit das Gewinner-Item exakt in Slot 13 (Mitte) landet.
     * Dann führt diese Shifts durch und zeigt das Ergebnis.
     */
    private void doFinalShift(SpinSession session) {
        // Wir wollen das winItem in Slot 13. Dazu müssen wir 4 weitere Shifts machen
        // (weil 13 - 9 = 4, d.h. das neue Item braucht 4 Shifts um von Slot 9 zu Slot 13 zu kommen).
        // Wir befüllen die letzten Shifts so:
        // Shift 1: Slot 9 = random, Shift 2: Slot 9 = random, Shift 3: Slot 9 = random,
        // Shift 4: Slot 9 = winItem → landet in Slot 13 nach 4 Shifts.
        // Die Maschine macht genau 4 langsame End-Shifts.

        session.finished = true;

        // 4 Finale Shifts mit steigendem Delay
        int[] finalDelays = {15, 18, 22, 28};
        ItemStack[] finalItems = {
            randomItem(), randomItem(), randomItem(), session.winItem
        };

        scheduleFinalShifts(session, finalItems, finalDelays, 0);
    }

    private void scheduleFinalShifts(SpinSession session, ItemStack[] items, int[] delays, int index) {
        if (index >= items.length) {
            // Alle finalen Shifts fertig → Ergebnis zeigen
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> showResult(session), 10L);
            return;
        }

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            doShift(session, items[index]);

            // Tickendes Geräusch immer langsamer
            float pitch = 0.5f - (index * 0.08f);
            session.player.playSound(
                session.player.getLocation(),
                Sound.BLOCK_NOTE_BLOCK_HAT, 1f, Math.max(0.1f, pitch)
            );

            scheduleFinalShifts(session, items, delays, index + 1);
        }, delays[index]);
    }

    // ════════════════════════════════════════════════════════════
    //  Ergebnis anzeigen
    // ════════════════════════════════════════════════════════════
    private void showResult(SpinSession session) {
        Player player = session.player;
        if (!player.isOnline()) { cleanup(player.getUniqueId()); return; }

        // Slot 13 = Mitte der mittleren Reihe
        ItemStack result = session.inventory.getItem(13);

        // Alles außer Slot 13 mit grünem Glas einfärben (Highlight)
        ItemStack greenGlass = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta gm = greenGlass.getItemMeta();
        gm.setDisplayName(" ");
        greenGlass.setItemMeta(gm);

        for (int i = 9; i <= 17; i++) {
            if (i != 13) session.inventory.setItem(i, greenGlass);
        }

        // Gewinn-Sound
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);

        // Partikel
        player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,
            player.getLocation().add(0, 1, 0), 40, 0.5, 0.5, 0.5, 0.3);

        // Nach 2 Sekunden: Item geben (egal ob Inventar offen oder zu)
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Inventar schließen falls noch offen
            if (player.getOpenInventory().getTopInventory().equals(session.inventory)) {
                player.closeInventory();
            }

            // Item direkt ins Spieler-Inventar
            if (result != null && result.getType() != Material.AIR) {
                HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(result.clone());
                // Wenn kein Platz: auf den Boden droppen
                leftover.values().forEach(item ->
                    player.getWorld().dropItemNaturally(player.getLocation(), item));

                player.sendMessage("§6§l✦ GEWONNEN! §r§fDu hast §e" +
                    result.getAmount() + "x " +
                    formatName(result.getType()) + " §fgewonnen!");
            }

            session.finished = true;
            cleanup(player.getUniqueId());
        }, 40L); // 2 Sekunden
    }

    // ════════════════════════════════════════════════════════════
    //  Inventar-Events
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        // Klicks im Slot-Machine-Inventar sperren
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (!sessions.containsKey(player.getUniqueId())) return;
        SpinSession session = sessions.get(player.getUniqueId());
        if (e.getInventory().equals(session.inventory)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player player)) return;
        UUID uuid = player.getUniqueId();
        SpinSession session = sessions.get(uuid);
        if (session == null) return;
        if (!e.getInventory().equals(session.inventory)) return;

        // Spin läuft weiter – Spieler darf das Inventar schließen!
        // Nur aufräumen wenn der Spin schon fertig war
        if (session.finished) {
            cleanup(uuid);
        }
        // Sonst: session bleibt bestehen, spin läuft im Hintergrund weiter
    }

    // ════════════════════════════════════════════════════════════
    //  Hilfsmethoden
    // ════════════════════════════════════════════════════════════
    private ItemStack randomItem() {
        return ITEMS[random.nextInt(ITEMS.length)].clone();
    }

    private String formatName(Material mat) {
        // GOLDEN_APPLE → Golden Apple
        String name = mat.name().replace('_', ' ');
        StringBuilder sb = new StringBuilder();
        for (String word : name.split(" ")) {
            sb.append(Character.toUpperCase(word.charAt(0)))
              .append(word.substring(1).toLowerCase())
              .append(" ");
        }
        return sb.toString().trim();
    }

    private void cleanup(UUID uuid) {
        SpinSession session = sessions.remove(uuid);
        if (session != null) {
            invMap.remove(session.inventory);
            if (session.task != null && !session.task.isCancelled()) session.task.cancel();
        }
    }

    public void closeAll() {
        new HashSet<>(sessions.keySet()).forEach(uuid -> {
            SpinSession s = sessions.get(uuid);
            if (s != null && s.player.isOnline()) s.player.closeInventory();
            cleanup(uuid);
        });
    }

    // ════════════════════════════════════════════════════════════
    //  Inner Class: Session-Zustand
    // ════════════════════════════════════════════════════════════
    private static class SpinSession {
        final Player    player;
        final Inventory inventory;
        final ItemStack winItem;     // Vorher festgelegter Gewinner
        BukkitTask task;
        int  speedIndex = 0;
        boolean finished = false;

        SpinSession(Player p, Inventory inv, ItemStack win) {
            this.player    = p;
            this.inventory = inv;
            this.winItem   = win;
        }
    }
}
