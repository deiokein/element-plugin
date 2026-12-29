package id.server.element;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

class Menus implements Listener {
    private final ElementPlugin plugin;

    Menus(ElementPlugin plugin) { this.plugin = plugin; }

    /** pending == null: menu pilih. Selain itu: menu konfirmasi ganti elemen. */
    private static class Holder implements InventoryHolder {
        final String pending;
        Inventory inv;
        Holder(String pending) { this.pending = pending; }
        @Override public Inventory getInventory() { return inv; }
    }

    private Inventory create(String pending, String title) {
        Holder h = new Holder(pending);
        h.inv = Bukkit.createInventory(h, 27, ElementPlugin.color(title));
        return h.inv;
    }

    private ItemStack item(Material type, String name, List<String> lore) {
        ItemStack it = new ItemStack(type);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ElementPlugin.color(name));
        meta.setLore(lore.stream().map(ElementPlugin::color).toList());
        it.setItemMeta(meta);
        return it;
    }

    void openSelect(Player p) {
        String current = plugin.getElement(p);
        Inventory inv = create(null, current == null ? "&8Pilih Elemenmu" : "&8Ganti Elemen");
        ConfigurationSection all = plugin.getConfig().getConfigurationSection("elements");
        if (all == null) return;
        for (String id : all.getKeys(false)) {
            ConfigurationSection e = all.getConfigurationSection(id);
            Material icon = Material.matchMaterial(e.getString("icon", "PAPER"));
            List<String> lore = new ArrayList<>(e.getStringList("lore"));
            lore.add("");
            if (current == null) lore.add("&aKlik untuk memilih (gratis)");
            else if (current.equals(id)) lore.add("&eElemenmu saat ini");
            else lore.add("&cBiaya ganti: &f" + price());
            inv.setItem(e.getInt("slot"), item(icon == null ? Material.PAPER : icon, e.getString("name", id), lore));
        }
        p.openInventory(inv);
    }

    private String price() {
        double cost = plugin.getConfig().getDouble("change-cost");
        Economy eco = plugin.economy();
        return eco == null ? String.format("%,.0f", cost) : eco.format(cost);
    }

    private void openConfirm(Player p, String id) {
        Inventory inv = create(id, "&8Konfirmasi Ganti Elemen");
        inv.setItem(11, item(Material.LIME_CONCRETE, "&a&lYA, GANTI", List.of("&7Biaya: &f" + price())));
        inv.setItem(15, item(Material.RED_CONCRETE, "&c&lBATAL", List.of()));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        // Buka/tutup inventory harus di tick berikutnya.
        Bukkit.getScheduler().runTask(plugin, () -> {
            // Abaikan klik ganda: menu yang diklik harus masih terbuka.
            if (p.getOpenInventory().getTopInventory().getHolder() != h) return;
            if (h.pending == null) select(p, slot);
            else if (slot == 11) change(p, h.pending);
            else if (slot == 15) openSelect(p);
        });
    }

    private void select(Player p, int slot) {
        ConfigurationSection all = plugin.getConfig().getConfigurationSection("elements");
        if (all == null) return;
        for (String id : all.getKeys(false)) {
            if (all.getInt(id + ".slot") != slot) continue;
            String current = plugin.getElement(p);
            if (current == null) apply(p, id);
            else if (!current.equals(id)) openConfirm(p, id);
            return;
        }
    }

    private void change(Player p, String id) {
        Economy eco = plugin.economy();
        double cost = plugin.getConfig().getDouble("change-cost");
        p.closeInventory();
        if (!plugin.getConfig().isConfigurationSection("elements." + id)) return;
        if (eco == null) {
            plugin.msg(p, "&cSistem ekonomi tidak tersedia. Hubungi admin.");
        } else if (!eco.has(p, cost)) {
            plugin.msg(p, "&cUangmu tidak cukup. Butuh " + price() + ".");
        } else if (!eco.withdrawPlayer(p, cost).transactionSuccess()) {
            plugin.msg(p, "&cPembayaran gagal, coba lagi.");
        } else {
            apply(p, id);
        }
    }

    private void apply(Player p, String id) {
        plugin.setElement(p, id);
        plugin.weapons().give(p);
        p.closeInventory();
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        plugin.msg(p, "Kamu sekarang memiliki " + plugin.getConfig().getString("elements." + id + ".name") + "&7!");
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    /** Player baru wajib memilih: buka lagi jika ditutup. */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder) || !(e.getPlayer() instanceof Player p)) return;
        if (plugin.getElement(p) != null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && plugin.getElement(p) == null && plugin.auth().isReady(p)
                    && !(p.getOpenInventory().getTopInventory().getHolder() instanceof Holder)) {
                openSelect(p);
            }
        }, 10L);
    }

    /** Kebal selagi memilih elemen pertama. */
    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && plugin.getElement(p) == null
                && p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
