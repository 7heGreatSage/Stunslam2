package com.mcstnslm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;

public class McStnSlmClient implements ClientModInitializer {
    public static final String MOD_ID = "mcstnslm";

    @Override
    public void onInitializeClient() {
        StunSlamManager manager = new StunSlamManager();

        AttackEntityCallback.EVENT.register(manager::onAttackEntity);
        ClientTickEvents.END_CLIENT_TICK.register(manager::onClientTick);
    }
}
