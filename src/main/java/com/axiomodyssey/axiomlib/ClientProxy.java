package com.axiomodyssey.axiomlib;

import net.minecraftforge.common.MinecraftForge;

import com.axiomodyssey.axiomlib.client.event.WorldIconCapture;
import com.axiomodyssey.axiomlib.client.event.WorldSelectHandler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;

public class ClientProxy extends CommonProxy {

    // Override CommonProxy methods here, if you want a different behaviour on the client (e.g. registering renders).
    // Don't forget to call the super methods as well.

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        // Подменяем ванильный экран выбора миров нашим современным.
        MinecraftForge.EVENT_BUS.register(new WorldSelectHandler());
        // Захват превью миров (icon.png) как в новых версиях.
        FMLCommonHandler.instance()
            .bus()
            .register(new WorldIconCapture());
    }
}
