package dev.oivoid.broadvoice;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BroadVoice extends JavaPlugin implements Listener {
    public record Control(UUID npc, boolean global) {}

    private final Map<UUID, Player> online = new ConcurrentHashMap<>();
    private final Set<UUID> broadcasters = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Control> controls = new ConcurrentHashMap<>();
    private final Map<UUID, String> npcs = new ConcurrentHashMap<>();
    private VoiceHook hook;
    private File npcFile;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        npcFile = new File(getDataFolder(), "npcs.yml");
        loadNpcs();

        BukkitVoicechatService svc = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (svc == null) {
            getLogger().severe("Simple Voice Chat não encontrado! Desativando BroadVoice.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        hook = new VoiceHook(this);
        svc.registerPlugin(hook);

        for (Player p : Bukkit.getOnlinePlayers()) online.put(p.getUniqueId(), p);
        getServer().getPluginManager().registerEvents(this, this);
        BroadVoiceCommand cmd = new BroadVoiceCommand(this);
        PluginCommand pc = getCommand("broadvoice");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }
        getServer().getScheduler().runTaskTimer(this, this::actionbars, 20L, 20L);
        getLogger().info("BroadVoice ativado - by oiVoid");
    }

    @Override
    public void onDisable() {
        saveNpcs();
    }

    // ---------- estado ----------
    public Map<UUID, Player> online() { return online; }
    public Map<UUID, String> npcs() { return npcs; }
    public VoiceHook hook() { return hook; }
    public boolean isBroadcasting(UUID id) { return broadcasters.contains(id); }
    public Control control(UUID id) { return controls.get(id); }

    public void setBroadcast(UUID id, boolean on) {
        if (on) broadcasters.add(id);
        else broadcasters.remove(id);
    }

    public void startControl(UUID controller, Control c) { controls.put(controller, c); }

    public boolean stopControl(UUID controller) {
        hook.clearControl(controller);
        return controls.remove(controller) != null;
    }

    /** Chamado pela thread de voz quando o NPC controlado ficou offline. */
    public void endControlAsync(UUID controller) {
        Bukkit.getScheduler().runTask(this, () -> {
            if (stopControl(controller)) {
                Player p = online.get(controller);
                if (p != null) send(p, "control-ended");
            }
        });
    }

    public void removeNpc(UUID id) {
        npcs.remove(id);
        for (Map.Entry<UUID, Control> e : controls.entrySet())
            if (e.getValue().npc().equals(id)) stopControl(e.getKey());
        saveNpcs();
    }

    public void addNpc(UUID id, String name) {
        npcs.put(id, name);
        saveNpcs();
    }

    private void loadNpcs() {
        npcs.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(npcFile);
        ConfigurationSection s = y.getConfigurationSection("npcs");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            try { npcs.put(UUID.fromString(k), s.getString(k, k)); } catch (IllegalArgumentException ignored) {}
        }
    }

    private void saveNpcs() {
        YamlConfiguration y = new YamlConfiguration();
        npcs.forEach((id, name) -> y.set("npcs." + id, name));
        try { y.save(npcFile); } catch (IOException e) { getLogger().severe("Falha ao salvar npcs.yml: " + e.getMessage()); }
    }

    public void reload() {
        reloadConfig();
        loadNpcs();
    }

    private void actionbars() {
        for (UUID id : broadcasters) {
            Player p = online.get(id);
            if (p != null && !controls.containsKey(id)) p.sendActionBar(Util.mm(raw("bar-broadcast")));
        }
        for (Map.Entry<UUID, Control> e : controls.entrySet()) {
            Player p = online.get(e.getKey());
            if (p != null) p.sendActionBar(Util.mm(raw("bar-npc", "npc", npcs.getOrDefault(e.getValue().npc(), "?"))));
        }
    }

    // ---------- eventos ----------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) { online.put(e.getPlayer().getUniqueId(), e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        online.remove(id);
        broadcasters.remove(id);
        stopControl(id);
        hook.clearPlayer(id);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { hook.clearReceiver(e.getPlayer().getUniqueId()); }

    // ---------- mensagens ----------
    public String raw(String key, String... kv) {
        String s = getConfig().getString("messages." + key, "<red>Mensagem ausente: " + key);
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        return s;
    }

    public Component msg(String key, String... kv) {
        return Util.mm(getConfig().getString("prefix", "") + raw(key, kv));
    }

    public void send(CommandSender s, String key, String... kv) { s.sendMessage(msg(key, kv)); }
}
