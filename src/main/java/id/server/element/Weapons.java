package id.server.element;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Membuat senjata elemen dan menjaganya tetap terikat ke player (anti drop/dupe). */
class Weapons implements Listener {
    private final ElementPlugin plugin;
    private final NamespacedKey key;

    Weapons(ElementPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "element");
    }

    boolean isWeapon(ItemStack it) {
        return it != null && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    // Ganti bagian ini nanti kalau senjata custom sudah siap.
    private ItemStack build(String id) {
        ItemStack it = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ElementPlugin.color(plugin.getConfig().getString("elements." + id + ".weapon-name", id)));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    void removeAll(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isWeapon(inv.getItem(i))) inv.setItem(i, null);
        }
        if (isWeapon(p.getItemOnCursor())) p.setItemOnCursor(null);
        // Grid crafting 2x2 milik player
        if (p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
            var top = p.getOpenInventory().getTopInventory();
            for (int i = 0; i < top.getSize(); i++) {
                if (isWeapon(top.getItem(i))) top.setItem(i, null);
            }
        }
    }

    /** Hapus senjata lama lalu beri satu yang sesuai elemen. */
    void give(Player p) {
        String id = plugin.getElement(p);
        if (id == null || p.isDead()) return;
        removeAll(p);
        PlayerInventory inv = p.getInventory();
        int slot = inv.firstEmpty();
        if (slot == -1) { // penuh: item di slot 9 (hotbar terakhir) dijatuhkan
            slot = 8;
            p.getWorld().dropItemNaturally(p.getLocation(), inv.getItem(slot));
            plugin.msg(p, "&eInventory penuh, satu item dijatuhkan di dekatmu.");
        }
        inv.setItem(slot, build(id));
    }

    /** Saat join: beri lagi jika hilang atau tidak cocok dengan elemen. */
    void sync(Player p) {
        String id = plugin.getElement(p);
        int count = 0;
        boolean wrong = false;
        for (ItemStack it : p.getInventory().getContents()) {
            if (!isWeapon(it)) continue;
            count++;
            wrong |= !it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING).equals(id);
        }
        if (count != 1 || wrong) give(p);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isWeapon(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isWeapon);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && plugin.auth().isReady(p)) give(p);
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        ItemStack current = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        ItemStack swap = null;
        if (e.getClick() == ClickType.NUMBER_KEY) swap = e.getWhoClicked().getInventory().getItem(e.getHotbarButton());
        if (e.getClick() == ClickType.SWAP_OFFHAND) swap = e.getWhoClicked().getInventory().getItemInOffHand();
        if (!isWeapon(current) && !isWeapon(cursor) && !isWeapon(swap)) return;

        // Bundle
        if ((current != null && current.getType().name().endsWith("BUNDLE"))
                || (cursor != null && cursor.getType().name().endsWith("BUNDLE"))) {
            e.setCancelled(true);
            return;
        }
        // Chest, ender chest, anvil, dll. (CRAFTING = inventory player sendiri)
        if (e.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        boolean inTop = e.getRawSlot() >= 0 && e.getRawSlot() < e.getView().getTopInventory().getSize();
        if (inTop || (e.isShiftClick() && isWeapon(current))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!isWeapon(e.getOldCursor()) || e.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        int size = e.getView().getTopInventory().getSize();
        if (e.getRawSlots().stream().anyMatch(s -> s < size)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent e) {
        if ((e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof Allay)
                && isWeapon(e.getPlayer().getInventory().getItem(e.getHand()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (isWeapon(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onPot(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b != null
                && b.getType() == Material.DECORATED_POT && isWeapon(e.getItem())) {
            e.setCancelled(true);
        }
    }
}
