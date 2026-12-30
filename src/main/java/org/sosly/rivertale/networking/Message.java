package org.sosly.rivertale.networking;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public interface Message extends CustomPacketPayload {
    void handleClient();
}
