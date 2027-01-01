package com.example.statbook;

import net.minecraft.client.Minecraft;

public class ClientHandler {
    public static void handle(Net.Stats data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BookScreen screen) {
            screen.setData(data);
        } else if (data.open()) {
            mc.setScreen(new BookScreen(data));
        }
    }
}
