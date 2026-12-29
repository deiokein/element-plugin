package id.server.element;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

public class ElementPlugin extends JavaPlugin {
    private File dataFile;
    private YamlConfiguration data;
    private AuthHook auth;
    private Weapons weapons;
    private Menus menus;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        weapons = new Weapons(this);
        menus = new Menus(this);
        auth = new AuthHook(this);
        getServer().getPluginManager().registerEvents(weapons, this);
        getServer().getPluginManager().registerEvents(menus, this);
        auth.register();
        Bukkit.getOnlinePlayers().forEach(this::onReady);
    }

    /** Dipanggil saat player join / login / register. */
    void onReady(Player p) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || !auth.isReady(p)) return;
            if (getElement(p) == null) menus.openSelect(p);
            else weapons.sync(p);
        }, 20L);
    }

    /** Elemen player, atau null jika belum memilih / elemennya sudah dihapus dari config. */
    String getElement(Player p) {
        String id = data.getString(p.getUniqueId().toString());
        return id != null && getConfig().isConfigurationSection("elements." + id) ? id : null;
    }

    void setElement(Player p, String id) {
        data.set(p.getUniqueId().toString(), id);
        save();
    }

    private void save() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Gagal menyimpan data.yml: " + e.getMessage());
        }
    }

    Economy economy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return null;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : rsp.getProvider();
    }

    AuthHook auth() { return auth; }
    Weapons weapons() { return weapons; }

    static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    void msg(CommandSender s, String text) {
        s.sendMessage(color("&8[&bElemen&8] &7" + text));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        if (sub.equals("reload") || sub.equals("reset")) {
            if (!sender.hasPermission("element.admin")) {
                msg(sender, "&cKamu tidak punya izin.");
            } else if (sub.equals("reload")) {
                reloadConfig();
                msg(sender, "&aConfig dimuat ulang.");
            } else {
                Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null) {
                    msg(sender, "&cGunakan: /elemen reset <player yang online>");
                } else {
                    setElement(target, null);
                    weapons.removeAll(target);
                    target.closeInventory();
                    onReady(target);
                    msg(sender, "&aElemen " + target.getName() + " direset.");
                }
            }
            return true;
        }
        if (!(sender instanceof Player p)) return true;
        if (!auth.isReady(p)) {
            msg(p, "&cSilakan login/register dulu.");
        } else if (sub.equals("ambil") && getElement(p) != null) {
            weapons.give(p);
            msg(p, "&aSenjata elemenmu sudah dikembalikan.");
        } else {
            menus.openSelect(p);
        }
        return true;
    }
}
