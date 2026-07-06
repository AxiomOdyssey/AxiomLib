package com.axiomodyssey.axiomlib.client.gui.world;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * Загружает и кэширует превью миров ({@code saves/<папка>/icon.png}) как динамические
 * текстуры — по образу новых версий Minecraft. Если превью нет, вернёт {@code null}
 * (экран нарисует плейсхолдер-планету).
 */
public final class WorldIconManager {

    public static final WorldIconManager INSTANCE = new WorldIconManager();

    private final Map<String, ResourceLocation> loaded = new HashMap<String, ResourceLocation>();
    private final Set<String> missing = new HashSet<String>();

    private WorldIconManager() {}

    public ResourceLocation get(String folder) {
        if (this.loaded.containsKey(folder)) {
            return this.loaded.get(folder);
        }
        if (this.missing.contains(folder)) {
            return null;
        }
        Minecraft mc = Minecraft.getMinecraft();
        File file = new File(new File(new File(mc.mcDataDir, "saves"), folder), "icon.png");
        if (!file.isFile()) {
            this.missing.add(folder);
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(file);
            if (image == null) {
                this.missing.add(folder);
                return null;
            }
            ResourceLocation rl = mc.getTextureManager()
                .getDynamicTextureLocation("axiom_world_" + folder.hashCode(), new DynamicTexture(image));
            this.loaded.put(folder, rl);
            return rl;
        } catch (IOException e) {
            this.missing.add(folder);
            return null;
        }
    }

    /** Сбросить пометки «нет превью», чтобы заново проверить файлы (напр. после захвата). */
    public void reset() {
        this.missing.clear();
    }

    /** Забыть кэш конкретного мира (после обновления его icon.png). */
    public void invalidate(String folder) {
        this.loaded.remove(folder);
        this.missing.remove(folder);
    }
}
