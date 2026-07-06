package com.axiomodyssey.axiomlib.client.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraftforge.client.event.GuiOpenEvent;

import com.axiomodyssey.axiomlib.client.gui.world.GuiWorldSelectAxiom;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Перехватывает открытие ванильного {@link GuiSelectWorld} и подменяет его нашим
 * современным {@link GuiWorldSelectAxiom}. Регистрируется на {@code MinecraftForge.EVENT_BUS}
 * в ClientProxy.
 */
@SideOnly(Side.CLIENT)
public class WorldSelectHandler {

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        if (event.gui instanceof GuiSelectWorld) {
            // Родитель (главное меню) — текущий экран на момент открытия.
            event.gui = new GuiWorldSelectAxiom(Minecraft.getMinecraft().currentScreen);
        }
    }
}
