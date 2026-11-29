package dev.oivoid.broadvoice;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public final class BroadVoiceCommand implements CommandExecutor, TabCompleter {
    private final BroadVoice plugin;

    public BroadVoiceCommand(BroadVoice plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "", "on", "ligar", "off", "desligar", "toggle" -> toggle(s, sub);
            case "npc" -> npc(s, a);
            case "reload" -> {
                if (!s.isOp()) { plugin.send(s, "op-only"); break; }
                plugin.reload();
                plugin.send(s, "reloaded");
            }
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        for (String l : plugin.getConfig().getStringList("messages.help")) s.sendMessage(Util.mm(l));
    }

    private void toggle(CommandSender s, String mode) {
        if (!(s instanceof Player p)) { plugin.send(s, "player-only"); return; }
        if (!p.hasPermission("broadvoice.use")) { plugin.send(s, "no-permission"); return; }
        UUID id = p.getUniqueId();
        boolean enable = switch (mode) {
            case "on", "ligar" -> true;
            case "off", "desligar" -> false;
            default -> !plugin.isBroadcasting(id);
        };
        if (enable && !plugin.hook().hasVoice(id)) { plugin.send(s, "no-voice"); return; }
        plugin.setBroadcast(id, enable);
        plugin.send(s, enable ? "on" : "off");
    }

    private void npc(CommandSender s, String[] a) {
        if (a.length < 2) { help(s); return; }
        String sub = a[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set", "remove" -> {
                // Somente OP pode setar/remover NPCs (permissões comuns não bastam).
                if (!s.isOp()) { plugin.send(s, "op-only"); return; }
                if (a.length < 3) { help(s); return; }
                OfflinePlayer t = find(a[2]);
                if (t == null) { plugin.send(s, "player-not-found"); return; }
                String name = t.getName() == null ? a[2] : t.getName();
                UUID id = t.getUniqueId();
                if (sub.equals("set")) {
                    if (plugin.npcs().containsKey(id)) { plugin.send(s, "npc-already", "player", name); return; }
                    plugin.addNpc(id, name);
                    plugin.send(s, "npc-set", "player", name);
                } else {
                    if (!plugin.npcs().containsKey(id)) { plugin.send(s, "npc-not", "player", name); return; }
                    plugin.removeNpc(id);
                    plugin.send(s, "npc-removed", "player", name);
                }
            }
            case "list" -> {
                if (!canControl(s)) { plugin.send(s, "no-permission"); return; }
                if (plugin.npcs().isEmpty()) { plugin.send(s, "npc-list-empty"); return; }
                plugin.send(s, "npc-list-header", "total", String.valueOf(plugin.npcs().size()));
                plugin.npcs().forEach((id, name) -> s.sendMessage(Util.mm(plugin.raw("npc-list-entry", "player", name,
                        "status", plugin.raw(plugin.online().containsKey(id) ? "status-online" : "status-offline")))));
            }
            case "controlar" -> {
                if (!(s instanceof Player p)) { plugin.send(s, "player-only"); return; }
                if (!canControl(s)) { plugin.send(s, "no-permission"); return; }
                if (a.length < 3) { help(s); return; }
                if (!plugin.hook().hasVoice(p.getUniqueId())) { plugin.send(s, "no-voice"); return; }
                Player npc = Bukkit.getPlayerExact(a[2]);
                UUID npcId = npc != null ? npc.getUniqueId() : null;
                if (npcId == null) {
                    OfflinePlayer off = find(a[2]);
                    if (off != null && plugin.npcs().containsKey(off.getUniqueId())) { plugin.send(s, "control-offline"); return; }
                    plugin.send(s, "player-not-found");
                    return;
                }
                if (!plugin.npcs().containsKey(npcId)) { plugin.send(s, "npc-not", "player", npc.getName()); return; }
                if (npcId.equals(p.getUniqueId())) { plugin.send(s, "control-self"); return; }
                boolean global = a.length > 3 && a[3].equalsIgnoreCase("global");
                plugin.hook().clearControl(p.getUniqueId());
                plugin.startControl(p.getUniqueId(), new BroadVoice.Control(npcId, global));
                String modo = global ? plugin.raw("mode-global")
                        : plugin.raw("mode-radius", "raio", String.valueOf((int) plugin.getConfig().getDouble("npc-radius", 48)));
                plugin.send(s, "control-start", "npc", npc.getName(), "modo", modo);
            }
            case "parar" -> {
                if (!(s instanceof Player p)) { plugin.send(s, "player-only"); return; }
                plugin.send(s, plugin.stopControl(p.getUniqueId()) ? "control-stop" : "control-none");
            }
            default -> help(s);
        }
    }

    private boolean canControl(CommandSender s) {
        return s.isOp() || s.hasPermission("broadvoice.npc.control");
    }

    private OfflinePlayer find(String name) {
        Player o = Bukkit.getPlayerExact(name);
        if (o != null) return o;
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("on", "off", "npc"));
            if (s.isOp()) out.add("reload");
        } else if (a[0].equalsIgnoreCase("npc")) {
            if (a.length == 2) {
                if (canControl(s)) out.addAll(List.of("controlar", "parar", "list"));
                if (s.isOp()) out.addAll(List.of("set", "remove"));
            } else if (a.length == 3) {
                String sub = a[1].toLowerCase(Locale.ROOT);
                if (sub.equals("set")) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                else if ((sub.equals("remove") || sub.equals("controlar")))
                    plugin.npcs().forEach((id, n) -> out.add(n));
            } else if (a.length == 4 && a[1].equalsIgnoreCase("controlar")) out.add("global");
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        Collections.sort(out);
        return out;
    }
}
