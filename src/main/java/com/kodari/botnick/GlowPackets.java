package com.kodari.botnick;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedDataValue;

import java.util.ArrayList;
import java.util.List;

/**
 * ProtocolLib hook for team glow. Keeps the glowing bit set on every entity metadata packet
 * for bots that team glow manages.
 */
final class GlowPackets extends PacketAdapter {
    private final GlowTeams glow;

    GlowPackets(BotNick plugin, GlowTeams glow) {
        super(plugin, ListenerPriority.HIGH, PacketType.Play.Server.ENTITY_METADATA);
        this.glow = glow;
    }

    void register() {
        ProtocolLibrary.getProtocolManager().addPacketListener(this);
    }

    void unregister() {
        try {
            ProtocolLibrary.getProtocolManager().removePacketListener(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onPacketSending(PacketEvent event) {
        try {
            PacketContainer packet = event.getPacket();
            int entityId = packet.getIntegers().read(0);
            if (!glow.isGlowId(entityId)) return;
            PacketContainer copy = packet.deepClone();
            List<WrappedDataValue> source = copy.getDataValueCollectionModifier().read(0);
            if (source == null || source.isEmpty()) return;
            List<WrappedDataValue> values = new ArrayList<>(source);
            boolean changed = false;
            for (WrappedDataValue value : values) {
                if (value == null) continue;
                if (value.getIndex() == 0 && value.getValue() instanceof Byte) {
                    byte flags = (Byte) value.getValue();
                    if ((flags & 0x40) == 0) {
                        value.setValue((byte) (flags | 0x40));
                        changed = true;
                    }
                }
            }
            if (changed) {
                copy.getDataValueCollectionModifier().write(0, values);
                event.setPacket(copy);
            }
        } catch (Throwable ignored) {
        }
    }
}