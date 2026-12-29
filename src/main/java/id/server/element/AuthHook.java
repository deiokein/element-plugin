package id.server.element;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/** Integrasi AuthMe lewat reflection, jadi tidak perlu dependency AuthMe saat build. */
class AuthHook implements Listener {
    private final ElementPlugin plugin;

    AuthHook(ElementPlugin plugin) { this.plugin = plugin; }

    void register() {
        Plugin authMe = plugin.getServer().getPluginManager().getPlugin("AuthMe");
        if (authMe == null) {
            if (required()) {
                plugin.getLogger().warning("AuthMe tidak ditemukan! Menu tidak akan muncul. Pasang AuthMe atau set require-authme: false.");
            }
        } else {
            listen(authMe, "fr.xephi.authme.events.LoginEvent");
            listen(authMe, "fr.xephi.authme.events.RegisterEvent");
        }
        // Untuk server tanpa AuthMe, dan player yang auto-login lewat sesi.
        plugin.getServer().getPluginManager().registerEvent(PlayerJoinEvent.class, this, EventPriority.MONITOR,
                (l, e) -> plugin.onReady(((PlayerJoinEvent) e).getPlayer()), plugin);
    }

    private void listen(Plugin authMe, String className) {
        try {
            Class<? extends Event> type = Class.forName(className, true, authMe.getClass().getClassLoader())
                    .asSubclass(Event.class);
            plugin.getServer().getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (l, e) -> {
                if (!type.isInstance(e)) return;
                try {
                    plugin.onReady((Player) e.getClass().getMethod("getPlayer").invoke(e));
                } catch (ReflectiveOperationException ex) {
                    plugin.getLogger().warning("Gagal membaca event AuthMe: " + ex);
                }
            }, plugin);
        } catch (ClassNotFoundException ex) {
            plugin.getLogger().warning("Event AuthMe tidak ditemukan: " + className);
        }
    }

    private boolean required() { return plugin.getConfig().getBoolean("require-authme", true); }

    boolean isReady(Player p) {
        if (!required()) return true;
        Plugin authMe = plugin.getServer().getPluginManager().getPlugin("AuthMe");
        if (authMe == null || !authMe.isEnabled()) return false;
        try {
            Class<?> api = Class.forName("fr.xephi.authme.api.v3.AuthMeApi", true, authMe.getClass().getClassLoader());
            Object instance = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isAuthenticated", Player.class).invoke(instance, p);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Gagal cek status AuthMe: " + ex);
            return false;
        }
    }
}
