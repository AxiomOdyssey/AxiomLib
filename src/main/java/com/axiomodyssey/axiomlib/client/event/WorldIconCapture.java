package com.axiomodyssey.axiomlib.client.event;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.server.integrated.IntegratedServer;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.axiomodyssey.axiomlib.AxiomLib;
import com.axiomodyssey.axiomlib.client.gui.world.WorldIconManager;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Делает превью мира как в новых версиях: спустя пару секунд после входа в
 * одиночный мир захватывает кадр экрана и сохраняет уменьшенную копию в
 * {@code saves/<папка>/icon.png}. Один снимок за сессию мира.
 */
public class WorldIconCapture {

    private static final int DELAY_TICKS = 80; // ~ несколько секунд после входа
    private int ticks;
    private String capturedFolder;
    private boolean hidingGui; // интерфейс временно скрыт для чистого снимка
    private boolean prevHideGui;

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || !mc.isSingleplayer()) {
            this.ticks = 0;
            this.capturedFolder = null;
            return;
        }
        IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        String folder = server.getFolderName();
        if (folder == null || folder.equals(this.capturedFolder)) {
            return;
        }
        if (mc.currentScreen != null) {
            return; // ждём, пока не будет открытых меню
        }

        // Кадр с уже скрытым интерфейсом — снимаем и возвращаем интерфейс.
        if (this.hidingGui) {
            try {
                capture(mc, folder);
                WorldIconManager.INSTANCE.invalidate(folder);
            } catch (Exception e) {
                AxiomLib.LOG.warn("Не удалось сделать превью мира", e);
            } finally {
                mc.gameSettings.hideGUI = this.prevHideGui;
                this.hidingGui = false;
                this.capturedFolder = folder;
                this.ticks = 0;
            }
            return;
        }

        if (++this.ticks >= DELAY_TICKS) {
            // Прячем интерфейс — снимок сделаем на следующем кадре.
            this.prevHideGui = mc.gameSettings.hideGUI;
            mc.gameSettings.hideGUI = true;
            this.hidingGui = true;
        }
    }

    private void capture(Minecraft mc, String folder) throws Exception {
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        ByteBuffer buffer = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glReadBuffer(GL11.GL_FRONT);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);

        BufferedImage full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = (x + (h - 1 - y) * w) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                full.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }

        // весь кадр в квадрат — чтобы вид (включая руку) попадал в превью
        BufferedImage icon = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = icon.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(full, 0, 0, 64, 64, null);
        g2.dispose();

        File dir = new File(new File(mc.mcDataDir, "saves"), folder);
        if (dir.isDirectory()) {
            ImageIO.write(icon, "png", new File(dir, "icon.png"));
        }
    }
}
