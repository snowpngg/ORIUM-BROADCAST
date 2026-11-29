package dev.oivoid.broadvoice;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Integração com o Simple Voice Chat. Os eventos de microfone rodam fora da thread principal. */
public final class VoiceHook implements VoicechatPlugin {
    private record EntityChan(Player npc, EntityAudioChannel channel) {}

    private final BroadVoice plugin;
    private volatile VoicechatServerApi api;
    /** receptor -> (fonte -> canal estático) */
    private final Map<UUID, Map<UUID, StaticAudioChannel>> staticCache = new ConcurrentHashMap<>();
    /** controlador -> canal de entidade do NPC */
    private final Map<UUID, EntityChan> entityCache = new ConcurrentHashMap<>();

    public VoiceHook(BroadVoice plugin) { this.plugin = plugin; }

    @Override
    public String getPluginId() { return "broadvoice"; }

    @Override
    public void initialize(VoicechatApi a) {
        if (a instanceof VoicechatServerApi s) api = s;
    }

    @Override
    public void registerEvents(EventRegistration reg) {
        reg.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        reg.registerEvent(MicrophonePacketEvent.class, this::onMic);
    }

    public boolean hasVoice(UUID id) {
        VoicechatServerApi a = api;
        return a != null && a.getConnectionOf(id) != null;
    }

    private void onMic(MicrophonePacketEvent e) {
        VoicechatServerApi a = api;
        VoicechatConnection con = e.getSenderConnection();
        if (a == null || con == null) return;
        UUID sender = con.getPlayer().getUuid();
        byte[] data = e.getPacket().getOpusEncodedData();

        BroadVoice.Control c = plugin.control(sender);
        if (c != null) {
            Player npc = plugin.online().get(c.npc());
            if (npc == null) {
                plugin.endControlAsync(sender);
                return;
            }
            e.cancel();
            if (c.global()) {
                sendToAll(a, c.npc(), sender, data);
            } else {
                EntityChan ec = entityCache.get(sender);
                if (ec == null || ec.npc() != npc) {
                    EntityAudioChannel ch = a.createEntityAudioChannel(c.npc(), a.fromEntity(npc));
                    if (ch == null) return;
                    ch.setDistance((float) plugin.getConfig().getDouble("npc-radius", 48));
                    ec = new EntityChan(npc, ch);
                    entityCache.put(sender, ec);
                }
                ec.channel().send(data);
            }
            return;
        }

        if (plugin.isBroadcasting(sender)) {
            e.cancel();
            sendToAll(a, sender, sender, data);
        }
    }

    private void sendToAll(VoicechatServerApi a, UUID source, UUID exclude, byte[] data) {
        for (Player p : plugin.online().values()) {
            UUID rid = p.getUniqueId();
            if (rid.equals(exclude)) continue;
            VoicechatConnection rc = a.getConnectionOf(rid);
            if (rc == null) continue;
            Map<UUID, StaticAudioChannel> m = staticCache.computeIfAbsent(rid, k -> new ConcurrentHashMap<>());
            StaticAudioChannel ch = m.get(source);
            if (ch == null) {
                ch = a.createStaticAudioChannel(source, a.fromServerLevel(p.getWorld()), rc);
                if (ch == null) continue;
                m.put(source, ch);
            }
            ch.send(data);
        }
    }

    public void clearReceiver(UUID receiver) { staticCache.remove(receiver); }

    public void clearControl(UUID controller) { entityCache.remove(controller); }

    public void clearPlayer(UUID id) {
        staticCache.remove(id);
        staticCache.values().forEach(m -> m.remove(id));
        entityCache.remove(id);
    }
}
